package afield.geometry.path

import afield.math.linalg.Vec3
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Where one handle of a [GaussianSkin] has been put: its bind point goes to [to], and the points
 * around it are turned and scaled by [linear], a 3x3 matrix stored row by row, about that point.
 * The identity moves the neighbourhood without turning it.
 */
class HandlePose(val to: Vec3, val linear: DoubleArray = doubleArrayOf(1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 1.0)) {
    init {
        require(linear.size == 9) { "A handle's linear part is a 3x3 matrix, nine numbers row by row" }
    }

    companion object {
        /** A handle moved to [to], turned by [turn] radians about Z and scaled evenly by [scale]. */
        fun turned(to: Vec3, turn: Double = 0.0, scale: Double = 1.0): HandlePose {
            val c = cos(turn) * scale
            val s = sin(turn) * scale
            return HandlePose(to, doubleArrayOf(c, -s, 0.0, s, c, 0.0, 0.0, 0.0, scale))
        }
    }
}

/** How a [GaussianSkin] shares each point among its handles. */
enum class SkinWeights {
    /** A Gaussian of the distance to each handle, `exp(-d² / 2w²)`, with each handle's width `w`. */
    GAUSSIAN,

    /**
     * One over the distance to each handle squared (Shepard's weights). Widths are ignored. A
     * point always belongs most to its nearest handle, but every handle keeps a share everywhere.
     */
    INVERSE_DISTANCE,
}

/**
 * Deforms points and FLines by any number of handles, each a point you can move, turn and scale.
 * Every point of a shape is shared among the handles by a weight that falls off with its distance
 * from each handle's bind point; posed, it goes to the weighted blend of where each handle's
 * own transform would take it (linear-blend skinning). With [SkinWeights.GAUSSIAN] the falloff
 * is a Gaussian kernel of width [widths], one per handle: a narrow kernel holds a small
 * neighbourhood rigidly, a wide one bends a large region smoothly.
 *
 * The weights at each point add up to one. Far from every handle, a Gaussian point follows the
 * handle whose kernel reaches it most, rather than staying where it was drawn.
 *
 * [pose] moves the nodes of an FLine, its curve control points included, so give a shape that
 * will bend a lot enough points (draw it as short segments) for the bend to show between them.
 */
class GaussianSkin(
    val handles: List<Vec3>,
    val widths: List<Double>,
    val weighting: SkinWeights = SkinWeights.GAUSSIAN,
) {
    /** A skin whose handles all have the same kernel [width]. */
    constructor(handles: List<Vec3>, width: Double, weighting: SkinWeights = SkinWeights.GAUSSIAN) :
        this(handles, List(handles.size) { width }, weighting)

    init {
        require(handles.isNotEmpty()) { "A skin needs at least one handle" }
        require(widths.size == handles.size) { "Give one width per handle: ${handles.size} handles, ${widths.size} widths" }
        require(widths.all { it > 0 }) { "Kernel widths must be positive" }
    }

    /** How much of the point [p] each handle owns, in handle order; the shares add up to one. */
    fun weights(p: Vec3): DoubleArray {
        val n = handles.size
        val out = DoubleArray(n)
        when (weighting) {
            SkinWeights.GAUSSIAN -> {
                // Normalised in log space so a point far from every kernel still gets weights.
                var top = Double.NEGATIVE_INFINITY
                for (i in 0 until n) {
                    out[i] = -distanceSquared(p, handles[i]) / (2 * widths[i] * widths[i])
                    if (out[i] > top) top = out[i]
                }
                for (i in 0 until n) out[i] = exp(out[i] - top)
            }
            SkinWeights.INVERSE_DISTANCE -> {
                for (i in 0 until n) {
                    val d = distanceSquared(p, handles[i])
                    if (d == 0.0) {
                        out.fill(0.0)
                        out[i] = 1.0
                        return out
                    }
                    out[i] = 1 / d
                }
            }
        }
        val total = out.sum()
        for (i in 0 until n) out[i] /= total
        return out
    }

    /** Where the point [p], drawn in the bind pose, goes when the handles are at [poses]. */
    fun deform(p: Vec3, poses: List<HandlePose>): Vec3 {
        require(poses.size == handles.size) { "Give one pose per handle: ${handles.size} handles, ${poses.size} poses" }
        val w = weights(p)
        var x = 0.0
        var y = 0.0
        var z = 0.0
        for (i in handles.indices) {
            if (w[i] == 0.0) continue
            val c = handles[i]
            val pose = poses[i]
            val m = pose.linear
            val rx = (p.x - c.x).toDouble()
            val ry = (p.y - c.y).toDouble()
            val rz = (p.z - c.z).toDouble()
            x += w[i] * (pose.to.x + m[0] * rx + m[1] * ry + m[2] * rz)
            y += w[i] * (pose.to.y + m[3] * rx + m[4] * ry + m[5] * rz)
            z += w[i] * (pose.to.z + m[6] * rx + m[7] * ry + m[8] * rz)
        }
        return Vec3(x.toFloat(), y.toFloat(), z.toFloat())
    }

    /** A copy of [shape], drawn in the bind pose, deformed by handles at [poses], with its style. */
    fun pose(shape: FLine, poses: List<HandlePose>): FLine = shape.transform { deform(it, poses) }

    /** [pose] for handles that are only moved, each to the matching point of [to]. */
    @JvmName("poseMoved")
    fun pose(shape: FLine, to: List<Vec3>): FLine = pose(shape, to.map { HandlePose(it) })

    /**
     * Circles of radius `width` about each handle's bind point (or about [at], where the handles
     * are now), so you can see how far each kernel reaches. For [SkinWeights.INVERSE_DISTANCE]
     * they are only markers.
     */
    fun kernels(at: List<Vec3> = handles, segments: Int = 48): List<FLine> = at.mapIndexed { i, c ->
        val r = widths[i]
        FLine().apply {
            for (k in 0..segments) {
                val a = 2 * Math.PI * k / segments
                val q = Vec3((c.x + r * cos(a)).toFloat(), (c.y + r * sin(a)).toFloat(), c.z)
                if (k == 0) moveTo(q) else lineTo(q)
            }
        }
    }

    /** The same handles with new kernel [widths]. */
    fun withWidths(widths: List<Double>) = GaussianSkin(handles, widths, weighting)

    /**
     * How far, summed and squared, the skin misses [examples]: each a set of poses and the points
     * [points] should reach under them, one target per point.
     */
    fun error(points: List<Vec3>, examples: List<Pair<List<HandlePose>, List<Vec3>>>): Double {
        var e = 0.0
        for ((poses, targets) in examples) {
            require(targets.size == points.size) { "Give one target per point" }
            for (k in points.indices) e += distanceSquared(deform(points[k], poses), targets[k])
        }
        return e
    }

    /**
     * Fits each handle's kernel width so the skin matches [examples] (see [error]) as closely as
     * it can: a target drawing for each of a few poses, say. It searches each width in turn, on a
     * log scale between [smallest] and [largest], and goes round the handles [rounds] times. The
     * handles and their poses stay as given; only the widths change.
     */
    fun fitWidths(
        points: List<Vec3>,
        examples: List<Pair<List<HandlePose>, List<Vec3>>>,
        smallest: Double = widths.min() / 20,
        largest: Double = widths.max() * 20,
        rounds: Int = 4,
    ): GaussianSkin {
        require(weighting == SkinWeights.GAUSSIAN) { "Only Gaussian kernels have widths to fit" }
        val fitted = widths.toMutableList()
        val golden = (sqrt(5.0) - 1) / 2
        repeat(rounds) {
            for (i in fitted.indices) {
                fun cost(logWidth: Double): Double {
                    val trial = fitted.toMutableList().also { it[i] = exp(logWidth) }
                    return withWidths(trial).error(points, examples)
                }
                var a = ln(smallest)
                var b = ln(largest)
                var c = b - golden * (b - a)
                var d = a + golden * (b - a)
                var fc = cost(c)
                var fd = cost(d)
                repeat(40) {
                    if (fc < fd) {
                        b = d; d = c; fd = fc; c = b - golden * (b - a); fc = cost(c)
                    } else {
                        a = c; c = d; fc = fd; d = a + golden * (b - a); fd = cost(d)
                    }
                }
                val best = (a + b) / 2
                if (cost(best) < cost(ln(fitted[i]))) fitted[i] = exp(best)
            }
        }
        return withWidths(fitted)
    }

    private companion object {
        fun distanceSquared(a: Vec3, b: Vec3): Double {
            val dx = (a.x - b.x).toDouble()
            val dy = (a.y - b.y).toDouble()
            val dz = (a.z - b.z).toDouble()
            return dx * dx + dy * dy + dz * dz
        }
    }
}
