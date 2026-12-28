package afield.ui.notation

import afield.app.protocol.Rect
import afield.app.server.SessionInformation
import afield.document.graph.Box
import afield.document.graph.doResync
import afield.document.graph.registerStopHook
import afield.geometry.path.FLine
import afield.geometry.path.bySimplifying
import afield.geometry.path.catmullRomCentripetal
import afield.geometry.path.samplePoints
import afield.geometry.spatial.resampleByLength
import afield.graphics.render.rect
import afield.math.linalg.Vec2
import afield.math.linalg.vec
import afield.runtime.lifecycle.Frames
import afield.runtime.lifecycle.end
import afield.runtime.lifecycle.loop
import afield.simulation.physics.BulletSpec
import afield.simulation.physics.Dyn4jScene
import afield.simulation.physics.DynBodyDef
import afield.simulation.physics.DynBodyHandle
import afield.simulation.physics.DynBodyKind
import afield.simulation.physics.DynShapeDef
import afield.simulation.physics.SimdVerlet
import afield.simulation.physics.SimdVerletDyn4jBridge
import afield.simulation.physics.Strand
import afield.simulation.physics.addStrand
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.dyn4j.dynamics.Body
import org.dyn4j.geometry.MassType
import org.dyn4j.geometry.Vector2
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The drawing under gravity: [DrawingPhysics] turns a [NotationScene] into rigid bodies and ropes and
 * writes where they have got to back into the scene, and [Notation.gravity] runs one on the runloop so
 * the drawing layer visibly falls, swings and settles.
 *
 * What becomes what:
 *
 *  - a rectangle, ellipse, diamond, image or free text is a solid body of that outline;
 *  - a stroke or line is solid when its ends meet, otherwise a chain of thin bars;
 *  - text bound inside a shape (or on an arrow) rides along with it and is never a body itself;
 *  - an arrow bound to a shape at either end is a rope from that point; an end bound to nothing is a nail
 *    where it was drawn, so an arrow from empty canvas to a shape hangs the shape there;
 *  - an open pen stroke or line whose ends are on two different shapes is a rope between them;
 *  - an arrow whose end is anchored to a Field box (`notation { arrow(from = boxA, to = boxB) }`, or an
 *    arrow drawn onto a box) makes that box a body too, and its `frame` is moved — boxes hang from boxes;
 *  - a mark that is locked in Excalidraw, pinned with [Notation.pin], or labelled "floor" or "ground"
 *    is static: things land on it and hang from it.
 *
 * The bodies are a [Dyn4jScene]'s and each rope is a [Strand], joined by a [SimdVerletDyn4jBridge]. A rope
 * is as long as it was drawn, bends included. It sags when it is slack, and catches or runs over any mark it
 * meets. It passes through other ropes, through the marks it is tied to, and through any mark it was
 * drawn across.
 *
 * Deleting an arrow while the drawing runs removes its rope, so whatever it held drops, and a mark drawn
 * while it runs joins in. Coordinates are the drawing's own (y down, so gravity is +y); the physics works in
 * metres, 100 drawing units each, measured from the middle of the drawing.
 */

/** Settings for [DrawingPhysics]; see [Notation.gravity] for what each does. */
data class DrawingGravityOptions(
    val gravity: Double = 9.8,
    val floor: Double? = null,
    val autoFloor: Boolean = true,
    val boxes: Boolean = true,
    val bounce: Double = 0.25,
    val friction: Double = 0.6,
    /** Field boxes that stay put even when an arrow is anchored to them. */
    val pinnedBoxes: Set<String> = emptySet(),
    /** The tension, in newtons, at which a rope snaps. */
    val breakAt: Double = Double.POSITIVE_INFINITY,
)

/**
 * A drawing as a rigid-body scene with ropes in it. Pure: it reads a [NotationScene] (and the frames of
 * any boxes the scene's arrows are anchored to), steps on [step], and [applyTo] writes poses into a
 * scene. It neither reads nor writes the document itself; [DrawingGravity] does that.
 */
class DrawingPhysics(
    scene: NotationScene,
    boxFrames: Map<String, Rect> = emptyMap(),
    val options: DrawingGravityOptions = DrawingGravityOptions(),
) {
    /**
     * One element (or box) that is a body. The body is made where the mark is drawn, so its transform is
     * the mark's movement since. Excalidraw turns a mark about its bounding-box centre, not its centre of mass.
     */
    private inner class Item(val id: String, val handle: DynBodyHandle, val centre: Vec2, val origin: JsonObject?, val frame0: Rect?) {
        val body: Body = bodies2D.bodyOf(handle)!!
        val isBox: Boolean get() = frame0 != null

        /** A box's frame as it was last put somewhere by hand, and the time until which it is held there. */
        var frame: Rect? = frame0
        var heldAt: Vector2? = null
        var heldUntil = 0.0
        val isStill: Boolean get() = body.mass.isInfinite
        val angle0: Double = origin?.finite("angle") ?: 0.0
        val turned: Double get() = body.transform.rotationAngle
        fun centreNow(): Vec2 = if (isStill && !isBox) centre else drawing(body.getWorldPoint(metres(centre)))
    }

    /** A rope's end: the mark it is on, if any, and where it was drawn. */
    private inner class End(val item: Item?, val drawn: Vec2) {
        val moves: Boolean get() = item?.isStill == false

        /** Whether the end goes with a body. A box that does not fall can still be dragged. */
        val rides: Boolean get() = moves || item?.isBox == true
        private val local = item?.body?.getLocalPoint(metres(drawn))
        fun now(): Vec2 = if (rides) drawing(item!!.body.getWorldPoint(local)) else drawn
    }

    /** One arrow or stroke as a rope. [limit] keeps its ends within its length, so no load stretches it. */
    private class Rope(
        val id: String, val strand: Strand, val a: End, val b: End, val isStroke: Boolean,
        val knotA: SimdVerletDyn4jBridge.Knot?, val knotB: SimdVerletDyn4jBridge.Knot?, val limit: SimdVerletDyn4jBridge.Knot?,
    ) {
        /** The pull of what it carries, without its own weight, averaged over the last tenth of a second or so. */
        var pull = 0.0

        /** The weight it was given, and how much of that it has now: none once it carries something. */
        var weight = 0.0
        var lightness = 1.0

        /** The end that let go when it snapped. */
        var loose: End? = null
    }

    /** A text that goes where the mark or rope [container] goes, from where it was on it at first. */
    private inner class Rider(val container: String, text: JsonObject) {
        val w = text.finite("width") ?: 0.0
        val h = text.finite("height") ?: 0.0
        private val item = items[container]
        private val local = item?.body?.getLocalPoint(metres(centre(text)))
        private val angle = (text.finite("angle") ?: 0.0) - (item?.turned ?: 0.0)

        /** Its centre and its angle now, or null if it stays where it is. */
        fun now(): Pair<Vec2, Double>? {
            ropes[container]?.let { return pathOf(it).resampleByLength(3)[1] to 0.0 }
            if (item == null || item.isStill) return null
            return drawing(item.body.getWorldPoint(local)) to angle + item.turned
        }
    }

    /** The point the simulation calls zero. Particles are 32-bit, so it has to be near the drawing. */
    private val origin: Vec2 = scene.live.map { centre(it) }.let { c ->
        if (c.isEmpty()) vec(0, 0) else vec(c.sumOf { it.x.toDouble() } / c.size, c.sumOf { it.y.toDouble() } / c.size)
    }
    private fun metres(p: Vec2) = Vector2((p.x.toDouble() - origin.x) * S, (p.y.toDouble() - origin.y) * S)
    private fun drawing(p: Vector2): Vec2 = vec(p.x / S + origin.x, p.y / S + origin.y)

    private val bodies2D = Dyn4jScene()
    private val sim = SimdVerlet(SimdVerlet.State3.empty())
    private val bridge = SimdVerletDyn4jBridge(sim, bodies2D)
    private val items = LinkedHashMap<String, Item>()
    private val ropes = LinkedHashMap<String, Rope>()
    private val riders = LinkedHashMap<String, Rider>()
    private val original = HashMap<String, JsonObject>()
    private var behind = 0.0
    private var time = 0.0

    /** Marks drawn since the start that are not in it yet: the version last seen, and when it was first seen. */
    private val waiting = HashMap<String, Pair<Long, Double>>()

    /** Ids of the elements that became bodies. */
    val bodies: Set<String> get() = items.values.filter { !it.isBox }.map { it.id }.toSet()
    /** Ids of the boxes that became bodies. */
    val boxBodies: Set<String> get() = items.values.filter { it.isBox }.map { it.id }.toSet()
    /** Ids of the arrows and strokes that are ropes. */
    val ropeIds: Set<String> get() = ropes.keys
    /** Ids of the marks that stand still. */
    val staticIds: Set<String> get() = items.values.filter { it.isStill }.map { it.id }.toSet()

    init {
        val live = scene.live
        add(live) { boxFrames[it] }
        floorY(live)?.let { y ->
            val at = metres(vec(origin.x, y))
            bodies2D.addBody(DynBodyDef(DynBodyKind.STATIC, DynShapeDef.Box(1000.0, 1.0), at.x, at.y + 0.5, friction = options.friction))
        }
    }

    /** Puts [marks] into the world: the solid ones first, for the ropes to be tied to. */
    private fun add(marks: List<JsonObject>, frameOf: (String) -> Rect?) {
        marks.forEach { original[it.string("id") ?: return@forEach] = it }
        val (texts, others) = marks.partition { MarkType.of(it.string("type")) == MarkType.TEXT && it.string("containerId") != null }
        val (arrows, rest) = others.partition { isBoundArrow(it) }
        val (open, solid) = rest.partition { MarkType.of(it.string("type")).let { k -> k == MarkType.STROKE || k == MarkType.LINE } && !closes(it) }
        solid.forEach(::addMark)
        val (ties, bars) = open.partition { isTie(it) }
        bars.forEach(::addMark)
        if (options.boxes) {
            for (bid in arrows.flatMap { listOf(boxEnd(it, "fieldStart"), boxEnd(it, "fieldEnd")) }.filterNotNull().toSet()) {
                if ("box:$bid" !in items) items["box:$bid"] = boxBody(bid, frameOf(bid) ?: continue)
            }
        }
        (arrows + ties).forEach(::addRope)
        for (t in texts) riders[t.string("id") ?: continue] = Rider(t.string("containerId")!!, t)
    }

    /**
     * Advances the world by [dt] seconds. The steps are all of one length, so what is left over waits for the next
     * call. Once it [isSettled] this does nothing.
     */
    fun step(dt: Double) {
        behind = (behind + dt).coerceIn(0.0, 0.1)
        // Rigid bodies alone do as well with half as many.
        val h = if (ropes.isEmpty()) STEP * 2 else STEP
        while (behind > h - 1e-9) {
            behind -= h
            time += h
            if (isSettled) continue
            bridge.step(h.toFloat(), damping = 0.995f, gravity = options.gravity.toFloat(), iterations = 1) { state, _ -> lighten(state) }
            hold()
            for (rope in ropes.values) {
                val load = loadOn(rope)
                // It takes a twentieth of a second to change, so that a load does not jolt it.
                rope.lightness += ((1 - 8 * load / rope.weight).coerceIn(0.0, 1.0) - rope.lightness) * STEP / 0.05
                val own = rope.weight * rope.lightness
                rope.pull += ((if (load > 0) tensionOf(rope) * load / (load + own) else 0.0) - rope.pull) * STEP / 0.1
                if (rope.pull > options.breakAt && rope.loose == null) snap(rope)
            }
        }
        lookForRest()
    }

    /**
     * The nodes have to be heavy to hold a load or to run over a mark: light ones stretch, or are pushed through it.
     * It is only their inertia that does this, so a rope that carries something is let off its weight.
     */
    private fun lighten(state: SimdVerlet.State3) {
        val invMass = state.invMass ?: return
        for (rope in ropes.values) for (n in 0 until rope.strand.count) {
            val i = rope.strand[n]
            if (invMass[i] > 0f) state.ay[i] -= (options.gravity * (1 - rope.lightness) / invMass[i]).toFloat()
        }
    }

    /**
     * How hard the marks a rope meets push on it, and its limit pulls: nothing for one that hangs empty. A mark under
     * a rope between two fixed marks holds some of it up, and is not a load.
     */
    private fun loadOn(rope: Rope): Double {
        val between = !rope.a.moves && !rope.b.moves
        var load = rope.limit?.tension ?: 0.0
        for (n in 1 until rope.strand.count - 1) {
            val f = bridge.contactForce(rope.strand[n])
            if (!between || f.y * options.gravity >= 0) load += f.magnitude
        }
        return load
    }

    /**
     * Box [id] has been put at [frame] by hand. It is held there for a moment, and then falls or swings from where it
     * is: a drag is many of these. Ignored for a box that is not part of this.
     */
    fun moveBox(id: String, frame: Rect) {
        val item = items["box:$id"] ?: return
        val to = metres(vec(frame.x + frame.w / 2, frame.y + frame.h / 2))
        item.body.translate(to.difference(item.body.getWorldPoint(metres(item.centre))))
        item.frame = frame
        item.heldAt = item.body.transform.translation
        item.heldUntil = time + HOLD
        hold()
        wake()
    }

    /** Keeps the boxes in someone's hand where the hand is. */
    private fun hold() {
        for (item in items.values) {
            val at = item.heldAt ?: continue
            item.body.setLinearVelocity(0.0, 0.0)
            item.body.transform.setTranslation(at)
            bodies2D.world.isUpdateRequired = true
            if (time > item.heldUntil) item.heldAt = null
        }
    }

    /** Whether everything stopped a second or more ago. A settled drawing stands still until [wake], or [sync] finding a change. */
    var isSettled: Boolean = false
        private set

    /** Where everything was at [restSince]; nothing has moved [STILL] from there since. */
    private var restAt = DoubleArray(0)
    private var restSince = 0.0

    /** Sets a settled drawing going again. */
    fun wake() {
        restAt = DoubleArray(0)
        isSettled = false
    }

    private fun lookForRest() {
        if (isSettled) return
        val now = DoubleArray(items.size * 3 + ropes.size * 2)
        var k = 0
        for (item in items.values) {
            val c = item.body.worldCenter
            now[k++] = c.x
            now[k++] = c.y
            now[k++] = item.body.transform.rotationAngle * item.body.rotationDiscRadius
        }
        for (rope in ropes.values) {
            val p = rope.strand.position(rope.strand.count / 2)
            now[k++] = p.x.toDouble()
            now[k++] = p.y.toDouble()
        }
        if (now.size == restAt.size && now.indices.all { abs(now[it] - restAt[it]) < STILL * S }) {
            isSettled = time - restSince > 1.0
            return
        }
        restAt = now
        restSince = time
    }

    /**
     * What the rope pulls on the things it holds with. Its own weight makes that more at the top than at the
     * bottom, so this is the end that carries less.
     */
    private fun tensionOf(rope: Rope): Double {
        if (rope.loose != null) return 0.0
        val s = rope.strand
        // What the segment next to a nail pulls with, for an end that has no knot to ask.
        fun segment(n: Int): Double {
            val p = s.position(n); val q = s.position(n + 1)
            return s.stiffness * (hypot((q.x - p.x).toDouble(), (q.y - p.y).toDouble()) - s.constraints.r0[s[n]])
        }
        val limit = rope.limit?.force ?: Vector2()
        val a = rope.knotA?.force?.difference(limit)?.magnitude ?: (limit.magnitude + segment(0))
        val b = rope.knotB?.force?.sum(limit)?.magnitude ?: (limit.magnitude + segment(s.count - 2))
        return max(0.0, min(a, b))
    }

    /** The rope lets go of what it holds up, and hangs from its other end. */
    private fun snap(rope: Rope) {
        val end = if (rope.b.moves || !rope.a.moves) rope.b else rope.a
        rope.limit?.untie()
        (if (end === rope.b) rope.knotB else rope.knotA)?.untie()
        rope.strand.pin(if (end === rope.b) rope.strand.count - 1 else 0, false)
        rope.loose = end
    }

    /**
     * What rope [id] pulls with, in newtons, averaged over about the last tenth of a second. A square metre of
     * mark (100 by 100 drawing units) has a mass of 1, so it hangs with 9.8. The rope's own weight is left out, so
     * this is zero for one that hangs slack or empty, as it is for a broken one. Null for a mark that is not a rope.
     */
    fun tension(id: String): Double? = ropes[id]?.pull

    /**
     * Brings the world up to date with marks deleted from [scene] and drawn in it. Deleting an arrow drops what
     * it held. A new mark joins once it has been left alone for half a second, so not while it is being drawn.
     *
     * @param frameOf the frame of a Field box, for a new arrow anchored to one.
     */
    fun sync(scene: NotationScene, frameOf: (String) -> Rect? = { null }) {
        fun gone(id: String) = scene[id]?.isDeletedElement() != false
        ropes.keys.filter(::gone).forEach { dropRope(it); wake() }
        for (item in items.values.filter { !it.isBox && gone(it.id) }) {
            wake()
            items.remove(item.id)
            ropes.values.filter { it.a.item === item || it.b.item === item }.forEach { dropRope(it.id) }
            bodies2D.removeBody(item.handle)
        }
        original.keys.filter(::gone).forEach { original.remove(it) } // so that an undone deletion joins afresh
        val ready = scene.live.filter { e ->
            val id = e.string("id") ?: return@filter false
            if (id in original) return@filter false
            val version = e.long("version") ?: 0
            val seen = waiting[id]?.takeIf { it.first == version } ?: (version to time).also { waiting[id] = it }
            time - seen.second >= 0.5
        }
        if (ready.isEmpty()) return
        ready.forEach { waiting.remove(it.string("id")) }
        wake()
        add(ready, frameOf)
    }

    private fun dropRope(id: String) {
        val rope = ropes.remove(id) ?: return
        rope.limit?.untie()
        rope.knotA?.untie()
        rope.knotB?.untie()
        for (node in 0 until rope.strand.count) {
            bridge.unnominate(rope.strand[node])
            rope.strand.pin(node)
        }
        rope.strand.remove()
    }

    /** Where element [id]'s centre is now, in drawing units, and its angle; null if it is not a body. */
    fun pose(id: String): Triple<Double, Double, Double>? {
        val it = items[id] ?: return null
        val c = it.centreNow()
        return Triple(c.x.toDouble(), c.y.toDouble(), it.angle0 + it.turned)
    }

    /** Rope [id]'s two ends now, in drawing units. */
    fun ropeEnds(id: String): Pair<Vec2, Vec2>? = ropePath(id)?.let { it.first() to it.last() }

    /** The way rope [id] runs now, in drawing units: two points when it is straight, else a point every [ROPE_POINT] or so. */
    fun ropePath(id: String): List<Vec2>? = ropes[id]?.let(::pathOf)

    private fun pathOf(rope: Rope): List<Vec2> {
        val strand = rope.strand
        val path = List(strand.count) { n ->
            when {
                n == 0 && rope.loose !== rope.a -> rope.a.now()
                n == strand.count - 1 && rope.loose !== rope.b -> rope.b.now()
                else -> strand.position(n).let { drawing(Vector2(it.x.toDouble(), it.y.toDouble())) }
            }
        }
        if (rope.isStroke) return path // the pen's own smoothing works on closely spaced points
        val a = path.first()
        val b = path.last()
        val sx = (b.x - a.x).toDouble(); val sy = (b.y - a.y).toDouble()
        val span = hypot(sx, sy)
        val straight = path.all { p ->
            val px = (p.x - a.x).toDouble(); val py = (p.y - a.y).toDouble()
            val along = if (span > 0) (px * sx + py * sy) / span else 0.0
            along in -STRAIGHT..span + STRAIGHT && (if (span > 0) abs(px * sy - py * sx) / span else hypot(px, py)) < STRAIGHT
        }
        if (straight) return listOf(a, b)
        return path.resampleByLength((strand.restLength() / S / ROPE_POINT).roundToInt().coerceIn(4, 40) + 1)
    }

    /** The frames the moving boxes should have now. */
    fun boxFrames(): Map<String, Rect> = items.values.filter { it.isBox }.associate { item ->
        val c = item.centreNow()
        val f = item.frame!!
        item.id.removePrefix("box:") to Rect(c.x - f.w / 2, c.y - f.h / 2, f.w, f.h)
    }

    /** [scene] with every body's mark, every rope and every riding text moved to where the world has them. */
    fun applyTo(scene: NotationScene): NotationScene {
        val out = ArrayList<JsonObject>()
        fun live(id: String) = scene[id]?.takeIf { !it.isDeletedElement() }
        for (item in items.values) {
            if (item.isBox || item.isStill) continue
            val e = live(item.id) ?: continue
            val c = item.centreNow()
            out += e.with(
                "x" to JsonPrimitive((item.origin!!.finite("x") ?: 0.0) + c.x - item.centre.x),
                "y" to JsonPrimitive((item.origin.finite("y") ?: 0.0) + c.y - item.centre.y),
                "angle" to JsonPrimitive(item.angle0 + item.turned),
            )
        }
        for (rope in ropes.values) {
            val e = live(rope.id) ?: continue
            val path = pathOf(rope)
            var drawn = e.withWorldPoints(path).with("angle" to JsonPrimitive(0.0))
            if (path.size > 2 && !rope.isStroke) drawn = drawn.with("roundness" to CURVED_ARROW)
            if (e.bool("elbowed") == true) drawn = drawn.with("elbowed" to JsonPrimitive(false))
            val pressures = original[rope.id]?.get("pressures")?.asArray()
            if (!pressures.isNullOrEmpty()) drawn = drawn.with("pressures" to JsonArray(path.indices.map { pressures[it * (pressures.size - 1) / (path.size - 1)] }))
            // Excalidraw would pull the end of a bound arrow back to its mark.
            if (rope.loose != null) drawn = drawn.with((if (rope.loose === rope.b) "endBinding" else "startBinding") to JsonNull)
            out += drawn
        }
        for ((textId, rider) in riders) {
            val t = live(textId) ?: continue
            val (at, angle) = rider.now() ?: continue
            out += t.with("x" to JsonPrimitive(at.x - rider.w / 2), "y" to JsonPrimitive(at.y - rider.h / 2), "angle" to JsonPrimitive(angle))
        }
        return scene.withElements(out)
    }

    /** [scene] with every element this world touched put back as it was when the world was made. */
    fun restore(scene: NotationScene): NotationScene {
        val touched = items.values.filter { !it.isBox }.map { it.id } + ropes.keys + riders.keys
        return scene.withElements(touched.mapNotNull { id ->
            val now = scene[id]?.takeIf { !it.isDeletedElement() } ?: return@mapNotNull null
            original[id]?.let { o -> JsonObject(now - POSE_KEYS + o.filterKeys { it in POSE_KEYS }) }
        })
    }

    /** The frames the boxes had when the world was made. */
    fun originalBoxFrames(): Map<String, Rect> = items.values.filter { it.isBox }.associate { it.id.removePrefix("box:") to it.frame0!! }

    // ── building ───────────────────────────────────────────────────────────────────────────────

    private fun isStatic(e: JsonObject): Boolean {
        if (e.bool("locked") == true) return true
        if (e.custom("fieldStatic")?.let { (it as? JsonPrimitive)?.content == "true" } == true) return true
        val name = e.custom("fieldName")?.stringOrNull() ?: e.string("text")
            ?: (e["boundElements"] as? JsonArray)?.firstNotNullOfOrNull { b ->
                (b as? JsonObject)?.takeIf { it.string("type") == "text" }?.string("id")?.let { original[it]?.string("text") }
            }
        return name?.trim()?.lowercase() in setOf("floor", "ground")
    }

    private fun addMark(e: JsonObject) {
        val id = e.string("id") ?: return
        val kind = MarkType.of(e.string("type"))
        if (kind == MarkType.FRAME || kind == MarkType.OTHER) return
        val b = e.worldBounds()
        if (max(b.w, b.h) < 1 || !kind.isLinear && min(b.w, b.h) < 1) return
        val outline = MarkGeometry.of(e)
        val line = FLine()
        outline.paths.first().forEachIndexed { i, p -> metres(p).let { if (i == 0) line.moveTo(it.x, it.y) else line.lineTo(it.x, it.y) } }
        // A pen stroke has a point every pixel or two, and every one of them would be a corner.
        val shape = if (kind.isLinear) line.bySimplifying((max(b.w, b.h) / 200).coerceIn(1.0, 5.0).toFloat() * S.toFloat()) else line
        fun body(line: FLine) = bodies2D.addLine(
            line, if (isStatic(e)) DynBodyKind.STATIC else DynBodyKind.DYNAMIC, options.friction, options.bounce,
            thickness = max((e.finite("strokeWidth") ?: 2.0) * 2, 6.0) * S,
        )
        // A scribble that goes out and straight back closes around nothing.
        val handle = if (!closes(e)) body(shape) else try { body(shape.copy().close()) } catch (_: IllegalArgumentException) { body(shape) }
        items[id] = Item(id, handle, centre(e), e, null).also { it.body.linearDamping = 0.2; it.body.angularDamping = 0.2 }
    }

    /** Whether a mark is the outline of something: a shape, or a stroke whose ends come back together. */
    private fun closes(e: JsonObject): Boolean {
        val kind = MarkType.of(e.string("type"))
        if (!kind.isLinear || kind == MarkType.ARROW) return !kind.isLinear
        val b = e.worldBounds()
        val p = e.worldPoints()
        return p.size >= 4 && hypot((p.last().x - p.first().x).toDouble(), (p.last().y - p.first().y).toDouble()) < max(b.w, b.h) / 8
    }

    /** Whether an open stroke or line runs from one solid mark to another. */
    private fun isTie(e: JsonObject): Boolean {
        val p = MarkGeometry.of(e).paths.first()
        if (p.size < 2) return false
        val a = under(p.first())
        return a != null && under(p.last()).let { it != null && it !== a }
    }

    /** The solid mark at [p], or within a pen's slip of it. */
    private fun under(p: Vec2): Item? = items.values.lastOrNull { !it.isBox && closes(it.origin!!) && onto(it.body, p, 8.0) != null }

    private fun boxBody(bid: String, f: Rect): Item {
        val c = vec(f.x + f.w / 2, f.y + f.h / 2)
        val corner = metres(vec(f.x, f.y))
        val handle = bodies2D.addLine(FLine().rect(corner.x, corner.y, f.w * S, f.h * S), friction = options.friction, restitution = options.bounce)
        return Item("box:$bid", handle, c, null, f).also {
            // A frame has no angle.
            it.body.setMass(if (bid in options.pinnedBoxes) MassType.INFINITE else MassType.FIXED_ANGULAR_VELOCITY)
            it.body.linearDamping = 0.2
        }
    }

    private fun addRope(e: JsonObject) {
        val id = e.string("id") ?: return
        val outline = MarkGeometry.of(e).paths.first()
        if (outline.size < 2) return
        val isStroke = MarkType.of(e.string("type")) != MarkType.ARROW
        val a = end(e, "startBinding", "fieldStart", outline.first(), isStroke)
        val b = end(e, "endBinding", "fieldEnd", outline.last(), isStroke)
        if (a.item == null && b.item == null) return
        val bends = listOf(a.drawn) + outline.drop(1).dropLast(1) + b.drawn
        val curved = bends.size > 2 && e.obj("roundness") != null
        val path = if (curved) catmullRomCentripetal(bends).samplePoints(bends.size * 12).map { vec(it.x, it.y) } else bends
        val length = path.zipWithNext { p, q -> hypot((q.x - p.x).toDouble(), (q.y - p.y).toDouble()) }.sum()
        val nodes = path.resampleByLength((length / NODE).roundToInt().coerceIn(3, 80) + 1).map(::metres)

        // A heavier rope stretches less. One between two marks that move is light beside them, and leans on
        // its limit. One between two that stand still has only its own strength to catch things with.
        val tied = listOf(a, b).filter { it.moves }.maxOfOrNull { it.item!!.body.mass.mass }
        val heaviest = items.values.filter { !it.isStill }.maxOfOrNull { it.body.mass.mass } ?: 0.0
        val mass = max(if (tied != null) tied / 60 else heaviest / 15, 0.002).toFloat()

        // Its own weight stretches it by about this much, whatever it weighs. Made that much shorter, it is as
        // long as it was drawn once it hangs, and has no loose segments when it is pulled straight.
        val segment = length * S / (nodes.size - 1)
        val give = (nodes.size * abs(options.gravity) * STEP * STEP / segment).coerceAtMost(0.08)
        val strand = sim.addStrand(
            count = nodes.size,
            spacing = max(segment * (1 - give), 0.001).toFloat(),
            stiffness = (0.5 * mass / (STEP * STEP)).toFloat(),
            mass = mass,
            position = { n -> vec(nodes[n].x, nodes[n].y, 0.0) },
            pinned = { n -> n == 0 && !a.rides || n == nodes.size - 1 && !b.rides },
        )
        // A rope collides with everything but other ropes, what it is tied to, and what it was drawn across.
        val under = items.values.filter { item ->
            item === a.item || item === b.item || nodes.any { item.body.contains(it) }
        }
        val radius = min(strand.spacing / 2, 0.03f)
        bridge.nominate(strand, BulletSpec(radius, friction = 0.1, bullet = false, group = this, passes = under.map { it.handle }.toSet()))
        val knotA = if (a.rides) bridge.attach(strand[0], a.item!!.handle) else null
        val knotB = if (b.rides) bridge.attach(strand[nodes.size - 1], b.item!!.handle) else null
        ropes[id] = Rope(id, strand, a, b, isStroke, knotA, knotB, bridge.keepLength(strand, max(length * S, 0.001))).also { it.weight = max(nodes.size * mass * abs(options.gravity), 1e-9) }
    }

    /**
     * Excalidraw binds an arrow a gap short of the shape's box, which for a diamond or an ellipse is in
     * thin air. The rope starts on the shape itself, so that it pulls on what it is drawn to.
     */
    private fun end(e: JsonObject, binding: String, boxKey: String, p: Vec2, isStroke: Boolean): End {
        val item = (if (isStroke) under(p) else e.obj(binding)?.string("elementId")?.let { items[it] })
            ?: return End(boxEnd(e, boxKey)?.let { items["box:$it"] }, p)
        return End(item, onto(item.body, p) ?: p)
    }

    /** The first point of [body] on the way from [p] to its centre, if that is no more than [within] away. */
    private fun onto(body: Body, p: Vec2, within: Double = Double.POSITIVE_INFINITY): Vec2? {
        val from = metres(p)
        if (body.contains(from)) return p
        val way = body.worldCenter.difference(from)
        val steps = 80
        for (k in 1..steps) {
            if (way.magnitude * k / steps > within * S) return null
            val q = Vector2(from.x + way.x * k / steps, from.y + way.y * k / steps)
            if (body.contains(q)) return drawing(q)
        }
        return null
    }

    private fun floorY(live: List<JsonObject>): Double? {
        options.floor?.let { return it }
        if (!options.autoFloor || items.values.any { it.isStill }) return null
        val bottoms = live.map { it.worldBounds().let { b -> b.y + b.h } }
        return (bottoms.maxOrNull() ?: return null) + 40.0
    }

    private fun isBoundArrow(e: JsonObject): Boolean = MarkType.of(e.string("type")) == MarkType.ARROW &&
        (e.obj("startBinding")?.string("elementId") != null || e.obj("endBinding")?.string("elementId") != null ||
            (options.boxes && (boxEnd(e, "fieldStart") != null || boxEnd(e, "fieldEnd") != null)))

    private fun boxEnd(e: JsonObject, key: String): String? = e.custom(key)?.asObject()?.string("box")

    companion object {
        /** Metres per drawing unit. */
        const val S = 0.01

        /** Seconds in a step. A rope needs them all the same, and this short. */
        const val STEP = 1.0 / 240

        /** Drawing units between a rope's nodes, and between the points it is written with. */
        private const val NODE = 15.0
        const val ROPE_POINT = 25.0

        /** How long a box stays where a hand put it, in seconds: longer than the gap between two moves of a drag. */
        private const val HOLD = 0.2

        /** What moves less than this in a second, in drawing units, counts as still. */
        private const val STILL = 0.25

        /** A rope this close to a straight line, in drawing units, is written as one. */
        private const val STRAIGHT = 0.75
        private val POSE_KEYS = setOf("x", "y", "angle", "points", "width", "height", "roundness", "elbowed", "pressures", "startBinding", "endBinding")

        internal fun centre(e: JsonObject): Vec2 {
            val b = e.worldBounds()
            return vec(b.x + b.w / 2, b.y + b.h / 2)
        }
    }
}

/**
 * A running [DrawingPhysics] bound to one document: [run] steps it on the runloop and writes poses into
 * the drawing (and box frames) each frame; [freeze] keeps the result; [restore] puts everything back.
 */
class DrawingGravity internal constructor(
    private val info: SessionInformation,
    val physics: DrawingPhysics,
    private val restoreOnStop: Boolean,
    private val every: Int,
) {
    @Volatile var frozen: Boolean = false
        private set
    @Volatile var running: Boolean = false
        private set

    /** The scene as the last write left it, and the one everything came to rest in: neither needs writing again. */
    private var written: NotationScene? = null
    private var settledIn: NotationScene? = null

    /** The frame each hung box was last given here. Any other means that someone has dragged it. */
    private val placed = HashMap<String, Rect>()

    /** The per-frame loop; return it from a box (`notation.gravity().run()`) and the drawing falls until the box stops. */
    fun run(): Frames {
        running = true
        var last = System.nanoTime()
        var n = 0
        return loop {
            if (!running) { frame(); return@loop }
            val now = System.nanoTime()
            val scene = NotationStore.scene(info)
            if (scene !== written) physics.wake() // someone changed the drawing
            physics.sync(scene) { info.boxes[it]?.frame }
            for ((id, f) in physics.boxFrames()) {
                val b = info.boxes[id]?.frame ?: continue
                if (differ(b, placed[id] ?: f)) {
                    placed[id] = b
                    physics.moveBox(id, b)
                }
            }
            physics.step((now - last) / 1e9)
            last = now
            if (n++ % every == 0 && !(physics.isSettled && settledIn === scene)) {
                write()
                settledIn = if (physics.isSettled) written else null
            }
        }.end { finish() }
    }

    /** Stops the fall and keeps the drawing where it has got to: the settled result is the new drawing. */
    fun freeze() {
        if (!running && frozen) return
        frozen = true
        running = false
        write()
        NotationAnchors.falling.remove(info)
    }

    /** Stops the fall and puts every mark and box back where it was. */
    fun restore() {
        running = false
        frozen = false
        NotationStore.update(info) { physics.restore(it) }
        for ((id, f) in physics.originalBoxFrames()) info.boxes[id]?.frame = f
        NotationAnchors.falling.remove(info)
        doResync()
    }

    internal fun finish() {
        if (frozen || !running && !restoreOnStop) return
        if (restoreOnStop) return restore()
        running = false
        NotationAnchors.falling.remove(info)
    }

    private fun differ(a: Rect, b: Rect) = abs(a.x - b.x) > 0.05 || abs(a.y - b.y) > 0.05 || abs(a.w - b.w) > 0.05 || abs(a.h - b.h) > 0.05

    private fun write() {
        NotationAnchors.falling[info] = physics.ropeIds.toSet()
        NotationStore.update(info) { physics.applyTo(it) }
        written = NotationStore.scene(info)
        for ((id, f) in physics.boxFrames()) {
            val b = info.boxes[id] ?: continue
            val o = b.frame
            if (placed[id]?.let { differ(o, it) } == true) continue // dragged since: the next frame takes that up
            if (differ(o, f)) b.frame = f
            placed[id] = b.frame
        }
        // Property changes reach clients on a 500 ms sweep; a falling drawing needs every frame of it,
        // so flush now, as a box drag does.
        doResync()
    }
}

private val runningGravity = ConcurrentHashMap<SessionInformation, DrawingGravity>()

/**
 * Lets the drawing fall: every shape, stroke and text becomes a rigid body, arrows become ropes, and the
 * drawing layer moves as they fall, swing and pile up. Return the result from the box:
 *
 * ```
 * notation.gravity().run()
 * ```
 *
 * Stopping the box puts the drawing back (unless [restoreOnStop] is false); [Notation.freeze] keeps the
 * fallen drawing instead. A mark that is locked in Excalidraw, pinned with [Notation.pin], or labelled
 * "floor" or "ground" stays put. With none of those and no [floor], an invisible floor sits 40 units
 * below the lowest mark.
 *
 * @param gravity downward acceleration in m/s², at 100 drawing units to the metre.
 * @param floor the y of an invisible floor, in drawing units; null for the automatic one.
 * @param boxes whether arrows anchored to Field boxes hang those boxes too (the box running this stays put).
 * @param bounce restitution, 0 (dead) to 1 (superball).
 * @param friction surface friction.
 * @param breakAt the tension at which a rope snaps, in newtons, as [Notation.tension] reads it; null for ropes
 *   that never do. A mark 100 units square hangs with 9.8.
 * @param every write the drawing every this many frames. Each write sends the whole drawing to every
 *   window, so 0 (the default) picks one from the drawing's size: every frame up to 150 marks, every
 *   second frame up to 300, and so on.
 */
fun Notation.gravity(
    gravity: Double = 9.8,
    floor: Number? = null,
    boxes: Boolean = true,
    bounce: Double = 0.25,
    friction: Double = 0.6,
    restoreOnStop: Boolean = true,
    every: Int = 0,
    breakAt: Number? = null,
): DrawingGravity {
    val i = info ?: error("notation.gravity() needs a box in a document")
    runningGravity.remove(i)?.let { if (it.running) it.restore() }
    val scene = NotationStore.scene(i)
    val frames = i.boxes.values.associate { it.id to it.frame }
    val options = DrawingGravityOptions(gravity, floor?.toDouble(), true, boxes, bounce, friction, setOf(box.id), breakAt?.toDouble() ?: Double.POSITIVE_INFINITY)
    val stride = if (every > 0) every else 1 + scene.live.size / 150
    val g = DrawingGravity(i, DrawingPhysics(scene, frames, options), restoreOnStop, stride)
    runningGravity[i] = g
    box.registerStopHook { g.finish() }
    return g
}

/** Stops the document's falling drawing where it is and keeps it: the settled result becomes the drawing. */
fun Notation.freeze() {
    info?.let { runningGravity[it]?.freeze() }
}

/** Stops the document's falling drawing and puts every mark and box back where it started. */
fun Notation.restore() {
    info?.let { runningGravity[it]?.restore() }
}

/**
 * What the rope [mark] pulls with while the drawing falls, in newtons, averaged over about a tenth of a second.
 * A mark 100 units square has a mass of 1, so it hangs with 9.8. The rope's own weight is left out. Zero when
 * nothing is falling, for a rope that hangs slack or empty, and for a mark that is not a rope.
 */
fun Notation.tension(mark: MarkHandle): Double = info?.let { runningGravity[it] }?.takeIf { it.running }?.physics?.tension(mark.id) ?: 0.0

/** Makes [mark] static under [gravity]: things land on it and hang from it. */
fun Notation.pin(mark: MarkHandle, pinned: Boolean = true) {
    val i = info ?: return
    NotationStore.update(i) { scene ->
        val e = scene[mark.id] ?: return@update scene
        scene.withElement(e.withCustom("fieldStatic", if (pinned) JsonPrimitive(true) else null))
    }
}
