@file:afield.runtime.completion.CompletionCategory("Animation")

package afield.animation.mocap

import afield.geometry.path.FLine
import afield.io.mocap.Bvh
import afield.math.linalg.Vec3
import afield.media.video.ParticleFrame

/** Stable keys for a full pose. Filter by name to choose the leaves. */
fun MotionPose.trackedPoints(skeleton: MotionSkeleton): Map<String, Vec3> {
    require(size == skeleton.size)
    return skeleton.names.indices.associate { skeleton.names[it] to position(it) }
}

/**
 * World positions keyed by BVH joint name, including end sites. Set [center] to follow the root
 * horizontally while keeping the dancer's turns and vertical motion. [scale] converts file units to
 * drawing units. Filter keys before passing a subset to a motion tree.
 */
fun Bvh.trackedPoints(frame: Int, scale: Double = 1.0, center: Boolean = false): Map<String, Vec3> {
    require(scale.isFinite() && scale > 0)
    val pose = positions(frame)
    val x = if (center) pose[0][0] else 0.0
    val z = if (center) pose[0][2] else 0.0
    val points =
        joints.indices.associate { i ->
            val p = pose[i]
            joints[i].name to
                Vec3(
                    ((p[0] - x) * scale).toFloat(),
                    (p[1] * scale).toFloat(),
                    ((p[2] - z) * scale).toFloat(),
                )
        }
    require(points.size == joints.size) { "Tracking by name requires unique BVH joint names" }
    return points
}

/** Pixel coordinates, Y down. Select a sparse subset before growing a tree. */
fun ParticleFrame.trackedPoints(): Map<Long, Vec3> = samples.associate {
    it.id to it.position
}

/**
 * Age in seconds, velocity in world units per second, presence from zero to one. A leaf reports its
 * filtered observation velocity. A junction reports its actual displacement rate.
 */
data class MotionTreePoint(
    val id: Long,
    val position: Vec3,
    val velocity: Vec3,
    val age: Double,
    val presence: Double,
    val vestigial: Boolean,
)

/** Undirected edge. Tension follows the weaker endpoint as a leaf arrives or fades. */
data class MotionBranch(val a: MotionTreePoint, val b: MotionTreePoint, val tension: Double) {
    fun at(fraction: Double): Vec3 = Vec3(a.position).lerp(b.position, fraction.toFloat())
}

/** A point along a branch, with fraction zero at a and one at b. */
data class MotionTreeHit(
    val branch: MotionBranch,
    val fraction: Double,
    val position: Vec3,
    val distance: Double,
)

/** Track another tree's active junctions. Only the source tree waits for missing observations. */
fun MotionTree<Long>.update(frame: MotionTreeFrame<*>, dt: Double): MotionTreeFrame<Long> =
    advance(frame.trackedPoints(), dt, retireMissing = true)

/** Detached snapshot. Treat vectors as read-only within the frame. IDs belong to one tree. */
class MotionTreeFrame<K : Any>
internal constructor(
    val terminalIds: Map<K, Long>,
    val vertices: Map<Long, MotionTreePoint>,
    val edges: List<MotionBranch>,
    val ghosts: List<MotionTreePoint>,
    val events: List<MotionTreeEvent>,
) {
    val junctions: List<MotionTreePoint> =
        terminalIds.values.toHashSet().let { leaves -> vertices.values.filter { it.id !in leaves } }

    /** Active junction positions keyed by ID. Pass the frame itself to a downstream tree. */
    fun trackedPoints(): Map<Long, Vec3> = junctions.associate { it.id to it.position }

    /** Draw in world coordinates. With grow, shorten weak branches towards the stronger end. */
    fun branches(grow: Boolean = false): FLine =
        FLine().apply {
            for (e in edges) {
                val start = if (grow && e.a.presence < e.b.presence) e.b else e.a
                val end = if (start === e.a) e.b else e.a
                moveTo(start.position)
                lineTo(
                    if (grow) Vec3(start.position).lerp(end.position, e.tension.toFloat())
                    else end.position,
                )
            }
        }

    /** Axis crosses in world units, shrinking as a vestige fades. */
    fun marks(radius: Double, points: Iterable<MotionTreePoint> = junctions): FLine =
        FLine().apply {
            require(radius.isFinite() && radius >= 0)
            for (point in points) {
                val p = point.position
                val r = radius * point.presence
                moveTo(p.x - r, p.y, p.z).lineTo(p.x + r, p.y, p.z)
                moveTo(p.x, p.y - r, p.z).lineTo(p.x, p.y + r, p.z)
                moveTo(p.x, p.y, p.z - r).lineTo(p.x, p.y, p.z + r)
            }
        }

    /** Nearest point on the full segments, including coincident ends. Empty for a singleton. */
    fun closestBranch(query: Vec3, minTension: Double = 0.0): MotionTreeHit? {
        require(query.isFinite() && minTension in 0.0..1.0)
        var best: MotionTreeHit? = null
        for (e in edges) {
            if (e.tension < minTension) continue
            val a = e.a.position
            val d = Vec3(e.b.position).sub(a)
            val length2 = d.lengthSquared()
            val t =
                if (length2 == 0f) 0.0
                else (Vec3(query).sub(a).dot(d) / length2).toDouble().coerceIn(0.0, 1.0)
            val p = e.at(t)
            val distance = p.distance(query).toDouble()
            if (best == null || distance < best.distance) best = MotionTreeHit(e, t, p, distance)
        }
        return best
    }
}

/** Fixed-length junction traces. A retired track shrinks from its tail until empty. */
class MotionTreeTrails(val frames: Int = 30) {
    init {
        require(frames >= 2)
    }

    private val paths = mutableMapOf<Long, ArrayDeque<Vec3>>()

    fun reset() = paths.clear()

    fun update(frame: MotionTreeFrame<*>, includeGhosts: Boolean = false): FLine {
        val points = if (includeGhosts) frame.junctions + frame.ghosts else frame.junctions
        val live = points.mapTo(hashSetOf()) { it.id }
        for (p in points) paths.getOrPut(p.id) { ArrayDeque() }.addLast(Vec3(p.position))
        val line = FLine()
        paths.entries.removeIf { (id, path) ->
            if (path.size > frames || id !in live) path.removeFirst()
            if (path.size >= 2)
                path.forEachIndexed { i, p -> if (i == 0) line.moveTo(p) else line.lineTo(p) }
            path.isEmpty()
        }
        return line
    }
}

/** Target state after a sample. ENTER and EXIT last one update each. */
enum class MotionContact {
    ENTER,
    HOLD,
    EXIT,
    OUTSIDE,
}

/** One spherical target per instance. Release beyond the outer radius to avoid boundary chatter. */
class MotionTreeTarget(val radius: Double, val releaseRadius: Double = radius * 1.15) {
    init {
        require(radius > 0 && releaseRadius.isFinite() && releaseRadius >= radius)
    }

    var touching = false
        private set

    fun reset() {
        touching = false
    }

    fun update(frame: MotionTreeFrame<*>, center: Vec3, minTension: Double = 0.0): MotionContact {
        val before = touching
        val distance = frame.closestBranch(center, minTension)?.distance ?: Double.POSITIVE_INFINITY
        touching = distance <= if (before) releaseRadius else radius
        return when {
            touching && !before -> MotionContact.ENTER
            touching -> MotionContact.HOLD
            before -> MotionContact.EXIT
            else -> MotionContact.OUTSIDE
        }
    }
}
