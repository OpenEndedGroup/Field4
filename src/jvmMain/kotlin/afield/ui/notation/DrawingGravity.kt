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
 * The drawing under gravity: [DrawingPhysics] turns a [NotationScene] into dyn4j rigid bodies and
 * joints and writes their poses back into the scene, and [Notation.gravity] runs one on the runloop so
 * the drawing layer visibly falls, swings and settles.
 *
 * What becomes what:
 *
 *  - a rectangle, ellipse, diamond, image or free text is a solid body of that outline;
 *  - a stroke or line is a polygon when its ends meet, otherwise a chain of thin bars;
 *  - text bound inside a shape (or on an arrow) rides along with it and is never a body itself;
 *  - an arrow bound to a shape at either end is a rope from that point; an end bound to nothing is a nail
 *    where it was drawn, so an arrow from empty canvas to a shape hangs the shape there;
 *  - an arrow whose end is anchored to a Field box (`notation { arrow(from = boxA, to = boxB) }`, or an
 *    arrow drawn onto a box) makes that box a body too, and its `frame` is moved — boxes hang from boxes;
 *  - a mark that is locked in Excalidraw, pinned with [Notation.pin], or labelled "floor" or "ground"
 *    is static: things land on it and hang from it.
 *
 * Deleting an arrow while the drawing runs removes its rope, so whatever it held drops. Coordinates are
 * the drawing's own (y down, so gravity is +y); dyn4j works in metres, here 100 drawing units each.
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
        val isStill: Boolean get() = body.mass.isInfinite
        val angle0: Double = origin?.finite("angle") ?: 0.0
        val turned: Double get() = body.transform.rotationAngle
        fun now(drawn: Vec2): Vec2 = if (isStill) drawn else drawing(body.transform.getTransformed(metres(drawn)))
        fun centreNow(): Vec2 = now(centre)
    }

    /** An arrow's end: the mark it is on, if any, and where it was drawn. */
    private class End(val item: Item?, val drawn: Vec2) {
        val moves: Boolean get() = item?.isStill == false
        fun now(): Vec2 = item?.now(drawn) ?: drawn
    }

    /** One arrow as a rope. [limit] keeps its ends within its length, so no load stretches it. */
    private class Rope(val arrowId: String, val strand: Strand, val a: End, val b: End, val knots: List<SimdVerletDyn4jBridge.Knot>, val limit: SimdVerletDyn4jBridge.Knot?)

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
    private val riders = LinkedHashMap<String, String>() // text id → container id
    private val original = HashMap<String, JsonObject>()
    private var behind = 0.0

    /** Ids of the elements that became bodies. */
    val bodies: Set<String> get() = items.values.filter { !it.isBox }.map { it.id }.toSet()
    /** Ids of the boxes that became bodies. */
    val boxBodies: Set<String> get() = items.values.filter { it.isBox }.map { it.id }.toSet()
    /** Ids of the arrows that are ropes. */
    val ropeIds: Set<String> get() = ropes.keys
    /** Ids of the marks that stand still. */
    val staticIds: Set<String> get() = items.values.filter { it.isStill }.map { it.id }.toSet()

    init {
        val live = scene.live
        live.forEach { original[it.string("id") ?: ""] = it }
        val (arrows, marks) = live.partition { isRope(it) }
        marks.forEach(::addMark)
        if (options.boxes) {
            for (bid in arrows.flatMap { listOf(boxEnd(it, "fieldStart"), boxEnd(it, "fieldEnd")) }.filterNotNull().toSet()) {
                items["box:$bid"] = boxBody(bid, boxFrames[bid] ?: continue)
            }
        }
        arrows.forEach(::addRope)
        floorY(live)?.let { y ->
            val at = metres(vec(origin.x, y))
            bodies2D.addBody(DynBodyDef(DynBodyKind.STATIC, DynShapeDef.Box(1000.0, 1.0), at.x, at.y + 0.5, friction = options.friction))
        }
    }

    /** Advances the world by [dt] seconds. The steps are all [STEP] long, so what is left over waits for the next call. */
    fun step(dt: Double) {
        behind = (behind + dt).coerceIn(0.0, 0.1)
        while (behind > STEP - 1e-9) {
            bridge.step(STEP.toFloat(), damping = 0.995f, gravity = options.gravity.toFloat(), iterations = 1)
            behind -= STEP
        }
    }

    /** Forgets every body and rope whose element is gone from [scene]: deleting an arrow drops what it held. */
    fun sync(scene: NotationScene) {
        fun gone(id: String) = scene[id]?.isDeletedElement() != false
        ropes.keys.filter(::gone).forEach(::dropRope)
        for (item in items.values.filter { !it.isBox && gone(it.id) }) {
            items.remove(item.id)
            ropes.values.filter { it.a.item === item || it.b.item === item }.forEach { dropRope(it.arrowId) }
            bodies2D.removeBody(item.handle)
        }
    }

    private fun dropRope(id: String) {
        val rope = ropes.remove(id) ?: return
        rope.limit?.untie()
        rope.knots.forEach { it.untie() }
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

    /** Rope [arrowId]'s two ends now, in drawing units. */
    fun ropeEnds(arrowId: String): Pair<Vec2, Vec2>? = ropes[arrowId]?.let { it.a.now() to it.b.now() }

    /** The way rope [arrowId] runs now, in drawing units: two points when it is straight, else a point every [ROPE_POINT] or so. */
    fun ropePath(arrowId: String): List<Vec2>? = ropes[arrowId]?.let(::pathOf)

    private fun pathOf(rope: Rope): List<Vec2> {
        val a = rope.a.now()
        val b = rope.b.now()
        val strand = rope.strand
        val path = List(strand.count) { n ->
            if (n == 0) a else if (n == strand.count - 1) b else strand.position(n).let { drawing(Vector2(it.x.toDouble(), it.y.toDouble())) }
        }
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
        val f = item.frame0!!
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
            val e = live(rope.arrowId) ?: continue
            val path = pathOf(rope)
            var drawn = e.withWorldPoints(path).with("angle" to JsonPrimitive(0.0))
            // Excalidraw runs a smooth curve through the points of an arrow that has a roundness.
            if (path.size > 2) drawn = drawn.with("roundness" to CURVED)
            if (e.bool("elbowed") == true) drawn = drawn.with("elbowed" to JsonPrimitive(false))
            out += drawn
        }
        for ((textId, containerId) in riders) {
            val t = live(textId) ?: continue
            val t0 = original[textId] ?: continue
            val rope = ropes[containerId]
            val item = items[containerId]
            val at = when {
                rope != null -> pathOf(rope).resampleByLength(3)[1]
                item == null || item.isStill -> continue
                else -> item.now(centre(t0))
            }
            val angle = if (rope != null) 0.0 else (t0.finite("angle") ?: 0.0) + item!!.turned
            val w = t0.finite("width") ?: 0.0; val h = t0.finite("height") ?: 0.0
            out += t.with("x" to JsonPrimitive(at.x - w / 2), "y" to JsonPrimitive(at.y - h / 2), "angle" to JsonPrimitive(angle))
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
        val container = e.string("containerId")
        if (kind == MarkType.TEXT && container != null) { riders[id] = container; return }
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
        val closes = outline.closed || kind != MarkType.ARROW && meets(outline.paths.first(), max(b.w, b.h) / 8)
        // A scribble that goes out and straight back closes around nothing.
        val handle = if (!closes) body(shape) else try { body(shape.copy().close()) } catch (_: IllegalArgumentException) { body(shape) }
        items[id] = Item(id, handle, centre(e), e, null).also { it.body.linearDamping = 0.2; it.body.angularDamping = 0.2 }
    }

    /** Whether a stroke's ends come back together, so that it is the outline of something. */
    private fun meets(p: List<Vec2>, within: Double) =
        p.size >= 4 && hypot((p.last().x - p.first().x).toDouble(), (p.last().y - p.first().y).toDouble()) < within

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
        val a = end(e, "startBinding", "fieldStart", outline.first())
        val b = end(e, "endBinding", "fieldEnd", outline.last())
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
        val mass = max(if (tied != null) tied / 40 else heaviest / 10, 0.01).toFloat()
        val strand = sim.addStrand(
            count = nodes.size,
            spacing = max(length * S / (nodes.size - 1), 0.001).toFloat(),
            stiffness = (0.5 * mass / (STEP * STEP)).toFloat(),
            mass = mass,
            position = { n -> vec(nodes[n].x, nodes[n].y, 0.0) },
            restLengthFromLayout = length > 2,
            pinned = { n -> n == 0 && !a.moves || n == nodes.size - 1 && !b.moves },
        )
        // A rope collides with everything but other ropes, what it is tied to, and what it was drawn across.
        val under = items.values.filter { item ->
            item === a.item || item === b.item || nodes.any { item.body.contains(it) }
        }
        val radius = min(strand.spacing / 2, 0.03f)
        bridge.nominate(strand, BulletSpec(radius, friction = 0.4, bullet = false, group = this, passes = under.map { it.handle }.toSet()))
        val knots = listOfNotNull(
            if (a.moves) bridge.attach(strand[0], a.item!!.handle) else null,
            if (b.moves) bridge.attach(strand[nodes.size - 1], b.item!!.handle) else null,
        )
        ropes[id] = Rope(id, strand, a, b, knots, bridge.keepLength(strand))
    }

    /**
     * Excalidraw binds an arrow a gap short of the shape's box, which for a diamond or an ellipse is in
     * thin air. The rope starts on the shape itself, so that it pulls on what it is drawn to.
     */
    private fun end(a: JsonObject, binding: String, boxKey: String, p: Vec2): End {
        val item = a.obj(binding)?.string("elementId")?.let { items[it] }
            ?: return End(boxEnd(a, boxKey)?.let { items["box:$it"] }, p)
        return End(item, onto(item.body, p))
    }

    /** The first point of [body] on the way from [p] to its centre ([p] itself when it is already on it). */
    private fun onto(body: Body, p: Vec2): Vec2 {
        val from = metres(p)
        val c = body.worldCenter
        for (k in 0..40) {
            val q = Vector2(from.x + (c.x - from.x) * k / 40, from.y + (c.y - from.y) * k / 40)
            if (body.contains(q)) return if (k == 0) p else drawing(q)
        }
        return p
    }

    private fun floorY(live: List<JsonObject>): Double? {
        options.floor?.let { return it }
        if (!options.autoFloor || items.values.any { it.isStill }) return null
        val bottoms = live.map { it.worldBounds().let { b -> b.y + b.h } }
        return (bottoms.maxOrNull() ?: return null) + 40.0
    }

    private fun isRope(e: JsonObject): Boolean = MarkType.of(e.string("type")) == MarkType.ARROW &&
        (e.obj("startBinding")?.string("elementId") != null || e.obj("endBinding")?.string("elementId") != null ||
            (options.boxes && (boxEnd(e, "fieldStart") != null || boxEnd(e, "fieldEnd") != null)))

    private fun boxEnd(e: JsonObject, key: String): String? = e.custom(key)?.asObject()?.string("box")

    companion object {
        /** Metres per drawing unit. */
        const val S = 0.01

        /** Seconds in a step. A rope needs them all the same, and this short. */
        const val STEP = 1.0 / 240

        /** Drawing units between a rope's nodes, and between the points it is written with. */
        private const val NODE = 10.0
        const val ROPE_POINT = 25.0

        /** A rope this close to a straight line, in drawing units, is written as one. */
        private const val STRAIGHT = 0.75
        private val CURVED = JsonObject(mapOf("type" to JsonPrimitive(2)))
        private val POSE_KEYS = setOf("x", "y", "angle", "points", "width", "height", "roundness", "elbowed")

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

    /** The per-frame loop; return it from a box (`notation.gravity().run()`) and the drawing falls until the box stops. */
    fun run(): Frames {
        running = true
        var last = System.nanoTime()
        var n = 0
        return loop {
            if (!running) { frame(); return@loop }
            val now = System.nanoTime()
            physics.sync(NotationStore.scene(info))
            physics.step((now - last) / 1e9)
            last = now
            if (n++ % every == 0) write()
        }.end { finish() }
    }

    /** Stops the fall and keeps the drawing where it has got to: the settled result is the new drawing. */
    fun freeze() {
        if (!running && frozen) return
        frozen = true
        running = false
        write()
    }

    /** Stops the fall and puts every mark and box back where it was. */
    fun restore() {
        running = false
        frozen = false
        NotationStore.update(info) { physics.restore(it) }
        for ((id, f) in physics.originalBoxFrames()) info.boxes[id]?.frame = f
        doResync()
    }

    internal fun finish() {
        if (frozen || !running && !restoreOnStop) return
        if (restoreOnStop) restore() else running = false
    }

    private fun write() {
        NotationStore.update(info) { physics.applyTo(it) }
        for ((id, f) in physics.boxFrames()) {
            val b = info.boxes[id] ?: continue
            val o = b.frame
            if (abs(o.x - f.x) > 0.05 || abs(o.y - f.y) > 0.05) b.frame = f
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
): DrawingGravity {
    val i = info ?: error("notation.gravity() needs a box in a document")
    runningGravity.remove(i)?.let { if (it.running) it.restore() }
    val scene = NotationStore.scene(i)
    val frames = i.boxes.values.associate { it.id to it.frame }
    val options = DrawingGravityOptions(gravity, floor?.toDouble(), true, boxes, bounce, friction, setOf(box.id))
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

/** Makes [mark] static under [gravity]: things land on it and hang from it. */
fun Notation.pin(mark: MarkHandle, pinned: Boolean = true) {
    val i = info ?: return
    NotationStore.update(i) { scene ->
        val e = scene[mark.id] ?: return@update scene
        scene.withElement(e.withCustom("fieldStatic", if (pinned) JsonPrimitive(true) else null))
    }
}
