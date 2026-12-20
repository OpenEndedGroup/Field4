package afield.ui.notation

import afield.app.protocol.Rect
import afield.app.server.SessionInformation
import afield.document.graph.Box
import afield.document.graph.doResync
import afield.document.graph.registerStopHook
import afield.math.linalg.Vec2
import afield.math.linalg.vec
import afield.runtime.lifecycle.Frames
import afield.runtime.lifecycle.end
import afield.runtime.lifecycle.loop
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.dyn4j.dynamics.Body
import org.dyn4j.dynamics.BodyFixture
import org.dyn4j.dynamics.joint.DistanceJoint
import org.dyn4j.dynamics.joint.Joint
import org.dyn4j.geometry.Convex
import org.dyn4j.geometry.Geometry
import org.dyn4j.geometry.MassType
import org.dyn4j.geometry.Vector2
import org.dyn4j.geometry.decompose.Bayazit
import org.dyn4j.world.World
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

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
 * A drawing as a rigid-body world. Pure: it reads a [NotationScene] (and the frames of any boxes the
 * scene's arrows are anchored to) once, steps on [step], and [applyTo] writes poses into a scene. It
 * neither reads nor writes the document itself; [DrawingGravity] does that.
 */
class DrawingPhysics(
    scene: NotationScene,
    boxFrames: Map<String, Rect> = emptyMap(),
    val options: DrawingGravityOptions = DrawingGravityOptions(),
) {
    /** One element (or box) that moves: where it started, and where its centre started. */
    private class Item(val id: String, val body: Body, val c0: Vec2, val angle0: Double, val isBox: Boolean, val origin: JsonObject?, val frame0: Rect?) {
        /** The element's bounding-box centre in the body's frame: Excalidraw turns a mark about that point, not its centre of mass. */
        val localC: Vector2 = body.getLocalPoint(Vector2(c0.x * S, c0.y * S))
        fun centreNow(): Vec2 = body.getWorldPoint(localC).let { vec(it.x / S, it.y / S) }
    }

    /** One rope: the arrow's two ends, each on a body (local point, metres) or nailed in the world. */
    private class Rope(val arrowId: String, val joint: Joint<Body>?, val a: End, val b: End, val drawn: Boolean)
    private class End(val item: Item?, val local: Vector2?, val world: Vector2?)

    val world: World<Body> = World<Body>().also { it.gravity = Vector2(0.0, options.gravity) }
    private val items = LinkedHashMap<String, Item>()
    private val ropes = LinkedHashMap<String, Rope>()
    private val riders = ArrayList<Pair<String, String>>() // text id → container id
    private val original: Map<String, JsonObject> = scene.live.associateBy { it.string("id") ?: "" }

    /** Ids of the elements that became bodies. */
    val bodies: Set<String> get() = items.values.filter { !it.isBox }.map { it.id }.toSet()
    /** Ids of the boxes that became bodies. */
    val boxBodies: Set<String> get() = items.values.filter { it.isBox }.map { it.id }.toSet()
    /** Ids of the arrows that are ropes. */
    val ropeIds: Set<String> get() = ropes.keys
    /** Ids of the marks that stand still. */
    val staticIds: Set<String> get() = items.values.filter { it.body.mass.isInfinite }.map { it.id }.toSet()

    init {
        val live = scene.live
        val arrows = live.filter { MarkType.of(it.string("type")) == MarkType.ARROW && isBoundArrow(it) }
        val arrowIds = arrows.mapNotNull { it.string("id") }.toSet()
        for (e in live) {
            val id = e.string("id") ?: continue
            if (id in arrowIds) continue
            val container = e.string("containerId")
            if (MarkType.of(e.string("type")) == MarkType.TEXT && container != null) { riders += id to container; continue }
            bodyFor(e)?.let { items[id] = it }
        }
        if (options.boxes) {
            val boxIds = arrows.flatMap { listOf(boxEnd(it, "fieldStart"), boxEnd(it, "fieldEnd")) }.filterNotNull().toSet()
            for (bid in boxIds) {
                val f = boxFrames[bid] ?: continue
                items["box:$bid"] = boxBody(bid, f)
            }
        }
        for (a in arrows) rope(a)?.let { ropes[it.arrowId] = it }
        floorY(live)?.let { y ->
            val ground = Body()
            ground.addFixture(Geometry.createRectangle(1000.0, 1.0)).apply { friction = options.friction }
            ground.translate(0.0, y * S + 0.5)
            ground.setMass(MassType.INFINITE)
            world.addBody(ground)
        }
    }

    /** Advances the world [dt] seconds, in steps of at most 1/120 s. */
    fun step(dt: Double) {
        var left = dt.coerceIn(0.0, 0.1)
        while (left > 1e-9) {
            val h = min(left, 1.0 / 120)
            world.step(1, h)
            left -= h
        }
    }

    /** Forgets every body and rope whose element is gone from [scene]: deleting an arrow drops what it held. */
    fun sync(scene: NotationScene) {
        for (id in ropes.keys.toList()) {
            if (scene[id]?.isDeletedElement() != false) ropes.remove(id)?.joint?.let { world.removeJoint(it) }
        }
        for (id in items.keys.toList()) {
            if (id.startsWith("box:")) continue
            if (scene[id]?.isDeletedElement() != false) {
                val it = items.remove(id) ?: continue
                for (r in ropes.values.filter { r -> r.a.item === it || r.b.item === it }) {
                    ropes.remove(r.arrowId); r.joint?.let { j -> world.removeJoint(j) }
                }
                world.removeBody(it.body)
            }
        }
    }

    /** Where element [id]'s centre is now, in drawing units, and its angle; null if it is not a body. */
    fun pose(id: String): Triple<Double, Double, Double>? {
        val it = items[id] ?: return null
        val c = it.centreNow()
        return Triple(c.x.toDouble(), c.y.toDouble(), it.body.transform.rotationAngle)
    }

    /** Rope [arrowId]'s two ends now, in drawing units. */
    fun ropeEnds(arrowId: String): Pair<Vec2, Vec2>? = ropes[arrowId]?.let { endPoint(it.a) to endPoint(it.b) }

    /** The frames the moving boxes should have now. */
    fun boxFrames(): Map<String, Rect> = items.values.filter { it.isBox }.associate { item ->
        val c = item.centreNow()
        val f = item.frame0!!
        item.id.removePrefix("box:") to Rect(c.x - f.w / 2, c.y - f.h / 2, f.w, f.h)
    }

    /** [scene] with every body's mark, every rope and every riding text moved to where the world has them. */
    fun applyTo(scene: NotationScene): NotationScene {
        val out = ArrayList<JsonObject>()
        val moved = HashMap<String, Pair<Vec2, Double>>() // id → (centre displacement, rotation)
        for (item in items.values) {
            if (item.isBox || item.body.mass.isInfinite) continue
            val e = scene[item.id]?.takeIf { !it.isDeletedElement() } ?: continue
            val c = item.centreNow()
            val d = vec(c.x - item.c0.x, c.y - item.c0.y)
            val rot = item.body.transform.rotationAngle - item.angle0
            moved[item.id] = d to rot
            val o = item.origin!!
            out += e.with(
                "x" to JsonPrimitive((o.finite("x") ?: 0.0) + d.x),
                "y" to JsonPrimitive((o.finite("y") ?: 0.0) + d.y),
                "angle" to JsonPrimitive(item.angle0 + rot),
            )
        }
        for (r in ropes.values) {
            if (!r.drawn) continue
            val e = scene[r.arrowId]?.takeIf { !it.isDeletedElement() } ?: continue
            val a = endPoint(r.a); val b = endPoint(r.b)
            out += e.withWorldPoints(listOf(a, b)).with("angle" to JsonPrimitive(0.0))
            moved[r.arrowId] = vec((a.x + b.x) / 2, (a.y + b.y) / 2) to Double.NaN
        }
        for ((textId, containerId) in riders) {
            val t = scene[textId]?.takeIf { !it.isDeletedElement() } ?: continue
            val t0 = original[textId] ?: continue
            val (d, rot) = moved[containerId] ?: continue
            val tc0 = centre(t0)
            val (nx, ny, angle) = if (rot.isNaN()) {
                Triple(d.x.toDouble(), d.y.toDouble(), 0.0) // on a rope: d is the rope's midpoint
            } else {
                val cc = items[containerId]?.c0 ?: continue
                val ox = (tc0.x - cc.x).toDouble(); val oy = (tc0.y - cc.y).toDouble()
                Triple((cc.x + d.x) + ox * cos(rot) - oy * sin(rot), (cc.y + d.y) + ox * sin(rot) + oy * cos(rot), (t0.finite("angle") ?: 0.0) + rot)
            }
            val w = t0.finite("width") ?: 0.0; val h = t0.finite("height") ?: 0.0
            out += t.with("x" to JsonPrimitive(nx - w / 2), "y" to JsonPrimitive(ny - h / 2), "angle" to JsonPrimitive(angle))
        }
        return scene.withElements(out)
    }

    /** [scene] with every element this world touched put back as it was when the world was made. */
    fun restore(scene: NotationScene): NotationScene {
        val touched = (items.values.filter { !it.isBox }.map { it.id } + ropes.keys + riders.map { it.first }).toSet()
        return scene.withElements(touched.mapNotNull { id ->
            val now = scene[id]?.takeIf { !it.isDeletedElement() } ?: return@mapNotNull null
            original[id]?.let { o -> JsonObject(now + o.filterKeys { it in POSE_KEYS }) }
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

    private fun bodyFor(e: JsonObject): Item? {
        val id = e.string("id") ?: return null
        val kind = MarkType.of(e.string("type"))
        val c0 = centre(e)
        val angle0 = e.finite("angle") ?: 0.0
        val convexes: List<Convex> = when (kind) {
            MarkType.RECTANGLE, MarkType.TEXT, MarkType.IMAGE -> {
                val b = e.worldBounds()
                if (b.w < 1 || b.h < 1) return null
                listOf(Geometry.createRectangle(b.w * S, b.h * S))
            }
            MarkType.ELLIPSE -> {
                val b = e.worldBounds()
                if (b.w < 1 || b.h < 1) return null
                listOf(Geometry.createPolygonalEllipse(24, b.w * S, b.h * S))
            }
            MarkType.DIAMOND -> {
                val b = e.worldBounds()
                if (b.w < 1 || b.h < 1) return null
                val hw = b.w * S / 2; val hh = b.h * S / 2
                listOf(Geometry.createPolygon(Vector2(0.0, -hh), Vector2(hw, 0.0), Vector2(0.0, hh), Vector2(-hw, 0.0)))
            }
            MarkType.LINE, MarkType.ARROW, MarkType.STROKE -> linearShapes(e, c0, kind)
            else -> emptyList()
        }
        if (convexes.isEmpty()) return null
        val body = Body()
        for (c in convexes) body.addFixture(BodyFixture(c).apply { density = 1.0; friction = options.friction; restitution = options.bounce })
        // Shapes are built unrotated about the element's centre, then turned by the element's own angle.
        body.translate(c0.x * S, c0.y * S)
        if (angle0 != 0.0) body.rotate(angle0, c0.x * S, c0.y * S)
        body.setMass(if (isStatic(e)) MassType.INFINITE else MassType.NORMAL)
        body.linearDamping = 0.05
        body.angularDamping = 0.2
        world.addBody(body)
        return Item(id, body, c0, angle0, false, e, null)
    }

    /** A stroke's outline: a polygon when it closes on itself, else a bar per (simplified) segment. */
    private fun linearShapes(e: JsonObject, c0: Vec2, kind: MarkType): List<Convex> {
        val pts = simplify(e.worldPoints(), 24).map { Vector2((it.x - c0.x) * S, (it.y - c0.y) * S) }
        if (pts.size < 2) return emptyList()
        val span = hypot(pts.last().x - pts.first().x, pts.last().y - pts.first().y)
        val extent = pts.maxOf { hypot(it.x, it.y) }
        if (kind != MarkType.ARROW && pts.size >= 4 && span < extent * 0.25) {
            try {
                val loop = pts.dropLast(1).let { if (signedArea(it) < 0) it.reversed() else it }
                val parts = Bayazit().decompose(*loop.toTypedArray())
                if (parts.isNotEmpty()) return parts
            } catch (_: Exception) {
                // falls through to bars
            }
        }
        val thick = max((e.finite("strokeWidth") ?: 2.0) * 2, 6.0) * S
        return pts.zipWithNext().mapNotNull { (a, b) ->
            val len = hypot(b.x - a.x, b.y - a.y)
            if (len < 1e-4) return@mapNotNull null
            Geometry.createRectangle(len + thick, thick).also {
                it.rotate(atan2(b.y - a.y, b.x - a.x))
                it.translate((a.x + b.x) / 2, (a.y + b.y) / 2)
            }
        }
    }

    private fun boxBody(bid: String, f: Rect): Item {
        val body = Body()
        body.addFixture(BodyFixture(Geometry.createRectangle(f.w * S, f.h * S)).apply { density = 1.0; friction = options.friction; restitution = options.bounce })
        val c = vec(f.x + f.w / 2, f.y + f.h / 2)
        body.translate(c.x * S, c.y * S)
        body.setMass(if (bid in options.pinnedBoxes) MassType.INFINITE else MassType.FIXED_ANGULAR_VELOCITY)
        world.addBody(body)
        return Item("box:$bid", body, c, 0.0, true, null, f)
    }

    private fun rope(a: JsonObject): Rope? {
        val id = a.string("id") ?: return null
        val pts = a.worldPoints()
        if (pts.size < 2) return null
        var s = pts.first(); var t = pts.last()
        var endA = end(a, "startBinding", "fieldStart", s)
        var endB = end(a, "endBinding", "fieldEnd", t)
        // Excalidraw binds an arrow a gap short of the shape's box, which for a diamond or an ellipse is
        // in thin air: move each bound end onto the shape itself, so the rope pulls on what it is drawn to.
        endA.item?.takeIf { !it.isBox }?.let { s = onto(it.body, s); endA = end(a, "startBinding", "fieldStart", s) }
        endB.item?.takeIf { !it.isBox }?.let { t = onto(it.body, t); endB = end(a, "endBinding", "fieldEnd", t) }
        val drawn = boxEnd(a, "fieldStart") == null && boxEnd(a, "fieldEnd") == null
        if (endA.item == null && endB.item == null) return null
        val bodyA = endA.item?.body ?: nail(s)
        val bodyB = endB.item?.body ?: nail(t)
        if (bodyA === bodyB) return Rope(id, null, endA, endB, drawn)
        val joint = DistanceJoint(bodyA, bodyB, Vector2(s.x * S, s.y * S), Vector2(t.x * S, t.y * S))
        val len = hypot(t.x - s.x, t.y - s.y) * S
        joint.restDistance = len
        joint.setLimits(0.0, len)
        joint.setLowerLimitEnabled(false)
        joint.setUpperLimitEnabled(true)
        // Shapes a rope joins start a binding gap apart; letting them collide makes the solver shove them
        // apart violently, and the chain is flung over its nail.
        joint.isCollisionAllowed = false
        world.addJoint(joint)
        return Rope(id, joint, endA, endB, drawn)
    }

    private fun end(a: JsonObject, binding: String, boxKey: String, p: Vec2): End {
        val item = a.obj(binding)?.string("elementId")?.let { items[it] }
            ?: boxEnd(a, boxKey)?.let { items["box:$it"] }
        val w = Vector2(p.x * S, p.y * S)
        return if (item != null) End(item, item.body.getLocalPoint(w), null) else End(null, null, w)
    }

    /** The first point of [body] on the way from [p] to its centre ([p] itself when it is already on it). */
    private fun onto(body: Body, p: Vec2): Vec2 {
        val c = body.worldCenter
        for (k in 0..40) {
            val f = k / 40.0
            val q = Vector2(p.x * S + (c.x - p.x * S) * f, p.y * S + (c.y - p.y * S) * f)
            if (body.contains(q)) return vec(q.x / S, q.y / S)
        }
        return p
    }

    private fun nail(p: Vec2): Body {
        val b = Body()
        b.addFixture(BodyFixture(Geometry.createCircle(0.01)).apply { isSensor = true })
        b.translate(p.x * S, p.y * S)
        b.setMass(MassType.INFINITE)
        world.addBody(b)
        return b
    }

    private fun endPoint(e: End): Vec2 {
        val w = if (e.item != null) e.item.body.getWorldPoint(e.local) else e.world!!
        return vec(w.x / S, w.y / S)
    }

    private fun floorY(live: List<JsonObject>): Double? {
        options.floor?.let { return it }
        if (!options.autoFloor || items.values.any { it.body.mass.isInfinite }) return null
        val bottoms = live.map { it.worldBounds().let { b -> b.y + b.h } }
        return (bottoms.maxOrNull() ?: return null) + 40.0
    }

    private fun isBoundArrow(e: JsonObject): Boolean =
        e.obj("startBinding")?.string("elementId") != null || e.obj("endBinding")?.string("elementId") != null ||
            (options.boxes && (boxEnd(e, "fieldStart") != null || boxEnd(e, "fieldEnd") != null))

    private fun boxEnd(e: JsonObject, key: String): String? = e.custom(key)?.asObject()?.string("box")

    companion object {
        /** Metres per drawing unit. */
        const val S = 0.01
        private val POSE_KEYS = setOf("x", "y", "angle", "points", "width", "height")

        internal fun centre(e: JsonObject): Vec2 {
            val b = e.worldBounds()
            return vec(b.x + b.w / 2, b.y + b.h / 2)
        }

        private fun signedArea(p: List<Vector2>): Double =
            p.indices.sumOf { i -> val a = p[i]; val b = p[(i + 1) % p.size]; a.x * b.y - b.x * a.y } / 2

        /** At most [n] points, evenly spread by index, ends kept. */
        private fun simplify(p: List<Vec2>, n: Int): List<Vec2> {
            if (p.size <= n) return p
            return List(n) { i -> p[(i * (p.size - 1)) / (n - 1)] }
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
