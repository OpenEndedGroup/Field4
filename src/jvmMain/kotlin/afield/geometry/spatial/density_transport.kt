@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.geometry.spatial

import afield.geometry.path.Bending
import afield.geometry.path.FLine
import afield.geometry.path.MapPoint
import afield.geometry.path.PlaneMap
import afield.geometry.path.through
import afield.math.linalg.Vec2
import afield.media.image.Img
import afield.media.image.luma
import java.util.stream.IntStream
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Optimal transport between two *pictures*: the smooth map that rearranges one brightness into another.
 *
 * The other solvers in this package move points. [transportDensity] moves a continuous density, so
 * its answer is a map defined everywhere: every place in one picture goes to a place in the other,
 * neighbours stay neighbours, nothing folds over, and the light in any patch of the first is exactly
 * the light in the patch it lands on. Of all the maps that do that it is the one with the least total
 * squared travel.
 *
 * #### Method
 *
 * Brenier's theorem says the best map is the gradient of a convex function, so there is one unknown
 * number per pixel instead of two and the map cannot swirl. Writing `S = ∇ψ` for the map that takes
 * the *target* picture back to the source, conservation of light is the Monge–Ampère equation
 *
 * `det(∇²ψ(y)) · from(∇ψ(y)) = to(y)`
 *
 * and it is solved in that direction on purpose: the sharp picture `to` is then a fixed right-hand
 * side sampled on its own pixels, instead of something the unknown map has to look up. For a uniform
 * source the left-hand side has no data in it at all.
 *
 * - **Discretisation.** `ψ` is a quadratic plus a cubic B-spline with one coefficient per pixel, and
 *   the equation holds at the pixel centres. The spline is C², so its gradient is a smooth map between
 *   the pixels as well as at them, and [DensityTransport.toTarget] can invert it by Newton's method.
 * - **Edges.** Reflecting the coefficients makes `∇ψ` run along each side of the rectangle, so sides go
 *   to sides and corners to corners, which is the optimal behaviour between two rectangles.
 * - **Solve.** Newton's method on the logarithm of the equation (Loeper and Rapetti 2005), coarse
 *   grid to fine. Each step is a linear elliptic equation, solved by BiCGStab behind a multigrid V-cycle. A step is
 *   shortened until the map has no fold at any pixel. Between pixels, where the picture jumps from black
 *   to white, the spline can still crease a little.
 *
 * A black region would need infinite stretching, so both pictures are lifted by a floor.
 *
 * #### As a map of the plane
 *
 * A `DensityTransport` is a [PlaneMap] from the source rectangle to the target's, so lines go `through` it, pictures do too, `then`
 * joins it to other maps, and `mapHere` gives it to a shader. Both rectangles have a corner at 0. Outside them there is nothing, and
 * a line that crosses the edge stops there. To put either rectangle somewhere else, join an `Affine2D` on that side.
 * [partWay] is the same map stopped early.
 *
 * ```kotlin
 * val face = transportDensity(photo)
 * rings.through(face)               // evenly spaced rings, now crowded where the photo is bright
 * rings.through(face then swirl)
 * rings.through(face.partWay(0.5))
 * ```
 */
class DensityTransport internal constructor(
    /** Pixels across the target picture, and the solver's grid. */
    val width: Int,
    /** Pixels down the target picture. */
    val height: Int,
    /** Width of the source rectangle; source positions run from 0 to this. */
    val fromWidth: Double,
    /** Height of the source rectangle. */
    val fromHeight: Double,
    /** Width of the target rectangle; target positions run from 0 to this. */
    val toWidth: Double,
    /** Height of the target rectangle. */
    val toHeight: Double,
    internal val coefficients: DoubleArray,
    /** The target density the map was solved for: `to` with its floor, scaled to a mean of 1. */
    val density: Img,
    /** The largest relative error left in the equation at any pixel. */
    val residual: Double,
    /** Newton steps taken on each grid, coarsest first. */
    val iterations: List<Int>,
    /** Wall-clock time of the solve. */
    val millis: Double,
) : PlaneMap {
    private val hx = toWidth / width
    private val hy = toHeight / height
    private val sx = fromWidth / toWidth
    private val sy = fromHeight / toHeight

    /**
     * Where the light arriving at ([x], [y]) in the target came from. Writes the source position to
     * `out[0], out[1]`, and, if there is room, its derivative `∂S₀/∂x, ∂S₀/∂y, ∂S₁/∂y` to `out[2..4]`.
     */
    fun toSource(x: Double, y: Double, out: DoubleArray) {
        val gx = x / hx - 0.5
        val gy = y / hy - 0.5
        val ix = floor(gx).toInt()
        val iy = floor(gy).toInt()
        val tx = gx - ix
        val ty = gy - iy
        var ux = 0.0
        var uy = 0.0
        var uxx = 0.0
        var uxy = 0.0
        var uyy = 0.0
        for (j in -1..2) {
            val row = mirror(iy + j, height) * width
            val by = bspline(ty - j)
            val dy = bspline1(ty - j)
            val ddy = bspline2(ty - j)
            var v = 0.0
            var v1 = 0.0
            var v2 = 0.0
            for (i in -1..2) {
                val c = coefficients[row + mirror(ix + i, width)]
                v += c * bspline(tx - i)
                v1 += c * bspline1(tx - i)
                v2 += c * bspline2(tx - i)
            }
            ux += v1 * by
            uxx += v2 * by
            uy += v * dy
            uxy += v1 * dy
            uyy += v * ddy
        }
        out[0] = sx * x + ux / hx
        out[1] = sy * y + uy / hy
        if (out.size >= 5) {
            out[2] = sx + uxx / (hx * hx)
            out[3] = uxy / (hx * hy)
            out[4] = sy + uyy / (hy * hy)
        }
    }

    /** Where the light arriving at ([x], [y]) in the target came from. */
    fun toSource(x: Number, y: Number): Vec2 {
        val o = DoubleArray(5)
        toSource(x.toDouble(), y.toDouble(), o)
        return Vec2(o[0].toFloat(), o[1].toFloat())
    }

    /**
     * Where the light leaving ([x], [y]) in the source lands. The start of the search is read from
     * `out[0], out[1]`, so a sweep that passes each answer on to its neighbour is quick; the answer is
     * written back there. Returns the distance left between ([x], [y]) and the source of the answer.
     */
    fun toTarget(x: Double, y: Double, out: DoubleArray, work: DoubleArray = DoubleArray(5)): Double = search(0.0, x, y, out, work)

    /**
     * The place `q` in the target that is at ([x], [y]) when its light has gone a fraction [t] of the way: `(1 − t) S(q) + t q = (x, y)`.
     * Reads the start of the search from [out], leaves `q` there and `S(q)` with its derivative in [work], and returns the distance left.
     */
    private fun search(t: Double, x: Double, y: Double, out: DoubleArray, work: DoubleArray): Double {
        val near = descend(t, x, y, out, work)
        if (near < 1e-3 * min(fromWidth / width, fromHeight / height)) return near
        // Across a hard edge the spline can crease between two pixels, and the search can stop there.
        // Start again from the pixel thereabouts that is nearest.
        val ci = (out[0] / hx).toInt()
        val cj = (out[1] / hy).toInt()
        val kept = doubleArrayOf(out[0], out[1])
        var best = Double.MAX_VALUE
        for (j in max(0, cj - 16)..min(height - 1, cj + 16)) for (i in max(0, ci - 16)..min(width - 1, ci + 16)) {
            val qx = (i + 0.5) * hx
            val qy = (j + 0.5) * hy
            toSource(qx, qy, work)
            val ex = (1 - t) * work[0] + t * qx - x
            val ey = (1 - t) * work[1] + t * qy - y
            val d = ex * ex + ey * ey
            if (d < best) { best = d; out[0] = qx; out[1] = qy }
        }
        val again = descend(t, x, y, out, work)
        if (again <= near) return again
        out[0] = kept[0]
        out[1] = kept[1]
        toSource(out[0], out[1], work)
        return near
    }

    private fun descend(t: Double, x: Double, y: Double, out: DoubleArray, work: DoubleArray): Double {
        // The potential is convex, so Newton with a backtracking step on the distance left cannot get lost.
        val r = 1 - t
        var px = out[0].coerceIn(0.0, toWidth)
        var py = out[1].coerceIn(0.0, toHeight)
        toSource(px, py, work)
        var ex = x - r * work[0] - t * px
        var ey = y - r * work[1] - t * py
        var e = ex * ex + ey * ey
        val done = 1e-22 * (fromWidth * fromWidth + fromHeight * fromHeight)
        var step = 0
        while (e > done && step++ < 60) {
            val xx = r * work[2] + t
            val xy = r * work[3]
            val yy = r * work[4] + t
            val det = xx * yy - xy * xy
            val dx = (yy * ex - xy * ey) / det
            val dy = (xx * ey - xy * ex) / det
            var s = 1.0
            var better = false
            while (s > 1e-4) {
                val qx = (px + s * dx).coerceIn(0.0, toWidth)
                val qy = (py + s * dy).coerceIn(0.0, toHeight)
                toSource(qx, qy, work)
                val fx = x - r * work[0] - t * qx
                val fy = y - r * work[1] - t * qy
                val f = fx * fx + fy * fy
                if (f < e) {
                    px = qx; py = qy; ex = fx; ey = fy; e = f
                    better = true
                    break
                }
                s *= 0.5
            }
            if (!better) {
                toSource(px, py, work)
                break
            }
        }
        out[0] = px
        out[1] = py
        return sqrt(e)
    }

    private val whole = Part(1.0, back = false)

    override val bending: Bending get() = whole.bending

    /** Moves [p] from the source to where its light lands. The derivative is exact. There is nothing outside the source rectangle. */
    override fun push(p: MapPoint) = whole.push(p)

    /** Moves [p] from the target back to the source, which is [toSource]. Nothing lands outside the target rectangle. */
    override fun pull(p: MapPoint): Boolean = whole.pull(p)

    override fun reversed(): PlaneMap = whole.reversed()

    /**
     * This map with every point stopped a fraction [t] of the way along its straight path: at 0 nothing has moved, and at 1 it is
     * the whole map. Lines carried through it lie on the picture [morph] makes for the same [t].
     */
    fun partWay(t: Double): PlaneMap {
        require(t in 0.0..1.0) { "t must be from 0 to 1, got $t" }
        return Part(t, back = false)
    }

    /** The map stopped at [t], from the source to there or, if [back], from there to the source. */
    internal inner class Part(val t: Double, val back: Boolean) : PlaneMap {
        val transport get() = this@DensityTransport

        /** The part of the way a point has come before this map moves it, and after. */
        val before get() = if (back) t else 0.0
        val after get() = if (back) 0.0 else t

        /** The rectangle this map starts from. */
        val startWidth = fromWidth + (toWidth - fromWidth) * before
        val startHeight = fromHeight + (toHeight - fromHeight) * before

        override val bending get() = Bending.HINTED

        override fun push(p: MapPoint) {
            if (!move(p, before, after)) {
                p.x = Double.NaN
                p.y = Double.NaN
            }
        }

        override fun pull(p: MapPoint): Boolean = move(p, after, before)

        override fun reversed(): PlaneMap = Part(t, !back)
    }

    /**
     * Move [p] from where it is when its light has gone a fraction [a] of the way to where it is at [b]. Returns false outside the picture.
     *
     * With `q` its place in the target, those are `(1 − a) S(q) + a q` and the same with [b]; the derivative comes from the chain rule.
     */
    private fun move(p: MapPoint, a: Double, b: Double): Boolean {
        val w = fromWidth + (toWidth - fromWidth) * a
        val h = fromHeight + (toHeight - fromHeight) * a
        // lines hold their points as floats, so one drawn along the edge may be a hair outside
        if (!(p.x >= -EDGE * w && p.x <= w * (1 + EDGE) && p.y >= -EDGE * h && p.y <= h * (1 + EDGE))) return false
        val x = p.x.coerceIn(0.0, w)
        val y = p.y.coerceIn(0.0, h)
        val q = doubleArrayOf(x / w * toWidth, y / h * toHeight)
        val s = DoubleArray(5)
        search(a, x, y, q, s)
        // Dividing by the first of these takes a direction at a to one in the target.
        var xx = (1 - a) * s[2] + a
        val xy = (1 - a) * s[3]
        var yy = (1 - a) * s[4] + a
        // In a crease between two pixels there is no slope. Lift the smaller eigenvalue so that there is one.
        val least = (xx + yy) / 2 - hypot((xx - yy) / 2, xy)
        val lift = CREASE * (sx + sy) - least
        if (lift > 0) {
            xx += lift
            yy += lift
        }
        val det = xx * yy - xy * xy
        val ux = (yy * p.dx - xy * p.dy) / det
        val uy = (xx * p.dy - xy * p.dx) / det
        // How closely to look: in pixels, since the spline has nothing finer in it, but only where it is rough.
        p.dx = ux / hx
        p.dy = uy / hy
        val col = min((q[0] / hx).toInt(), width - 1)
        val row = min((q[1] / hy).toInt(), height - 1)
        val wiggle = roughness[row * width + col] * ((1 - b) + b / max(least, CREASE * (sx + sy)))
        p.detail(wiggle, 1.0)
        p.detail(16 * wiggle, 4.0)
        p.detail(Double.MAX_VALUE, 16.0)
        p.dx = (1 - b) * (s[2] * ux + s[3] * uy) + b * ux
        p.dy = (1 - b) * (s[3] * ux + s[4] * uy) + b * uy
        p.x = (1 - b) * s[0] + b * q[0]
        p.y = (1 - b) * s[1] + b * q[1]
        return true
    }

    /** About how far `S` strays from a straight line within two pixels of each one, in source units. */
    private val roughness: FloatArray by lazy {
        val bend = FloatArray(width * height)
        fun c(i: Int, j: Int) = coefficients[mirror(j, height) * width + mirror(i, width)]
        for (j in 0 until height) for (i in 0 until width) {
            // third differences of the potential: how the slope of S changes from one pixel to the next
            val xxx = c(i + 2, j) - 2 * c(i + 1, j) + 2 * c(i - 1, j) - c(i - 2, j)
            val yyy = c(i, j + 2) - 2 * c(i, j + 1) + 2 * c(i, j - 1) - c(i, j - 2)
            val xxy = (c(i + 1, j + 1) - 2 * c(i, j + 1) + c(i - 1, j + 1)) - (c(i + 1, j - 1) - 2 * c(i, j - 1) + c(i - 1, j - 1))
            val xyy = (c(i + 1, j + 1) - 2 * c(i + 1, j) + c(i + 1, j - 1)) - (c(i - 1, j + 1) - 2 * c(i - 1, j) + c(i - 1, j - 1))
            bend[j * width + i] = (max(max(abs(xxx), abs(xxy)) / hx, max(abs(yyy), abs(xyy)) / hy) / 8).toFloat()
        }
        FloatArray(width * height) { k ->
            val i = k % width
            val j = k / width
            var most = 0f
            for (y in max(0, j - 2)..min(height - 1, j + 2)) for (x in max(0, i - 2)..min(width - 1, i + 2)) most = max(most, bend[y * width + x])
            most
        }
    }

    /**
     * The coefficients as a shader wants them: for each pixel, and two more beyond each edge, the steps to the next one across and down.
     * Steps are small numbers. The potential itself is so large that its second differences would be lost in 32-bit floats.
     */
    internal val steps: FloatArray by lazy {
        fun c(i: Int, j: Int) = coefficients[mirror(j, height) * width + mirror(i, width)]
        val out = FloatArray(2 * (width + 4) * (height + 4))
        var k = 0
        for (j in -2..height + 1) for (i in -2..width + 1) {
            out[k++] = (c(i + 1, j) - c(i, j)).toFloat()
            out[k++] = (c(i, j + 1) - c(i, j)).toFloat()
        }
        out
    }

    /** Where the light leaving ([x], [y]) in the source lands. */
    fun toTarget(x: Number, y: Number): Vec2 {
        val o = doubleArrayOf(x.toDouble() / sx, y.toDouble() / sy)
        toTarget(x.toDouble(), y.toDouble(), o)
        return Vec2(o[0].toFloat(), o[1].toFloat())
    }

    /**
     * The picture part-way through the move, [t] running from the source at 0 to the target at 1. Every
     * scrap of light travels in a straight line at constant speed, so this is a morph that carries
     * brightness instead of fading it. [width] and [height] are in pixels; the rectangle grows from the
     * source's size to the target's. The mean is 1.
     */
    fun morph(t: Double, width: Int = this.width, height: Int = this.height): Img {
        val w = fromWidth + (toWidth - fromWidth) * t
        val h = fromHeight + (toHeight - fromHeight) * t
        val splat = Splat(width, height)
        val o = DoubleArray(5)
        for (j in 0 until this.height) for (i in 0 until this.width) {
            toSource((i + 0.5) * hx, (j + 0.5) * hy, o)
            // enough samples that a stretched pixel leaves no holes
            val spanX = hx * ((1 - t) * (abs(o[2]) + abs(o[3])) + t) * width / w
            val spanY = hy * ((1 - t) * (abs(o[4]) + abs(o[3])) + t) * height / h
            val nx = ceil(2 * spanX).toInt().coerceIn(2, 40)
            val ny = ceil(2 * spanY).toInt().coerceIn(2, 40)
            val mass = density.data[j * this.width + i].toDouble() / (nx * ny)
            for (b in 0 until ny) for (a in 0 until nx) {
                val x = (i + (a + 0.5) / nx) * hx
                val y = (j + (b + 0.5) / ny) * hy
                toSource(x, y, o)
                splat.add(((1 - t) * o[0] + t * x) * width / w, ((1 - t) * o[1] + t * y) * height / h, mass)
            }
        }
        val scale = width.toDouble() * height / (this.width.toDouble() * this.height)
        return Img(width, height, 1, FloatArray(width * height) { (splat.sum[it] * scale).toFloat() })
    }

    /**
     * An even net of [columns] by [rows] cells laid over the source and carried a fraction [t] of the
     * way to the target. At `t = 1` every cell holds the same light, so the net crowds together where
     * the target is bright.
     *
     * @param tolerance how far the lines may stray from their true places, in target units; a quarter of a pixel by default.
     */
    fun net(columns: Int = 32, rows: Int = 32, t: Double = 1.0, tolerance: Double = min(hx, hy) / 4): List<FLine> {
        val across = (0..rows).map { r -> FLine().moveTo(0, r * fromHeight / rows).lineTo(fromWidth, r * fromHeight / rows) }
        val down = (0..columns).map { c -> FLine().moveTo(c * fromWidth / columns, 0).lineTo(c * fromWidth / columns, fromHeight) }
        return (across + down).through(partWay(t), tolerance)
    }

    /** The root-mean-square distance light travels, in target units. */
    val rmsTravel: Double by lazy {
        val o = DoubleArray(5)
        var sum = 0.0
        var mass = 0.0
        for (j in 0 until height) for (i in 0 until width) {
            val x = (i + 0.5) * hx
            val y = (j + 0.5) * hy
            toSource(x, y, o)
            val m = density.data[j * width + i].toDouble()
            sum += m * ((o[0] - x) * (o[0] - x) + (o[1] - y) * (o[1] - y))
            mass += m
        }
        sqrt(sum / mass)
    }

    /** The grid, the travel, what is left of the equation and the time. */
    override fun toString(): String =
        "DensityTransport(${width}x$height, rms travel %.4g, residual %.1e, steps $iterations, %.0f ms)"
            .format(rmsTravel, residual, millis)

    private companion object {
        /** How far outside its rectangle a point may be and still count as on the edge, as a fraction of the size. */
        const val EDGE = 1e-6

        /** The least the map back to the source is taken to stretch, as a fraction of what it does on average. */
        const val CREASE = 1e-4
    }

    /** Bilinear deposits into a grid; light past the edge goes into the edge pixels. */
    private class Splat(val w: Int, val h: Int) {
        val sum = DoubleArray(w * h)

        fun add(x: Double, y: Double, m: Double) {
            val gx = x - 0.5
            val gy = y - 0.5
            val ix = floor(gx).toInt()
            val iy = floor(gy).toInt()
            val tx = gx - ix
            val ty = gy - iy
            fun put(i: Int, j: Int, v: Double) { sum[j.coerceIn(0, h - 1) * w + i.coerceIn(0, w - 1)] += v }
            put(ix, iy, m * (1 - tx) * (1 - ty))
            put(ix + 1, iy, m * tx * (1 - ty))
            put(ix, iy + 1, m * (1 - tx) * ty)
            put(ix + 1, iy + 1, m * tx * ty)
        }
    }
}

/**
 * The optimal transport map that rearranges the brightness of [from] into the brightness of [to].
 *
 * ```kotlin
 * val even = transportDensity(imgFromFile("face.jpg").resize(256, 256))   // from an even sheet of light
 * even.toTarget(100, 80)                       // where the light at (100, 80) has to go
 * lines(even.net(40, 40))                      // the sheet, crowded where the face is bright
 * transportDensity(a, b).morph(0.5)            // halfway between two pictures
 * ```
 *
 * Colour pictures are read by their luma. Only the pattern of brightness matters: each picture is
 * scaled so that both hold the same light.
 *
 * @param to the picture to arrive at. The solve is on its pixels, so resize it to the detail you want:
 *   256 × 256 takes a second or so, and the time grows with the number of pixels.
 * @param from the picture to start from; an even sheet if null. Photographs are fine; stark black and
 *   white works better as [to], because the solver has to look [from] up at places it is still finding.
 * @param floor how much even light is mixed into both pictures, as a fraction of their mean. A black
 *   area has to be made by stretching a scrap of light over it, and the floor bounds the stretch.
 *   If no map can be found the call throws and suggests a higher one.
 * @param fromWidth size of the source rectangle; with [fromHeight], defaults to [from]'s pixels, or to
 *   the target's rectangle.
 * @param toWidth size of the target rectangle; with [toHeight], defaults to [to]'s pixels.
 */
fun transportDensity(
    to: Img,
    from: Img? = null,
    floor: Double = 0.05,
    fromWidth: Double? = null,
    fromHeight: Double? = null,
    toWidth: Double = to.width.toDouble(),
    toHeight: Double = to.height.toDouble(),
): DensityTransport = transportDensity(to, from, floor, fromWidth, fromHeight, toWidth, toHeight, near = null)

/** [transportDensity], starting from the map [near] of a slightly different picture of the same size. */
internal fun transportDensity(
    to: Img, from: Img?, floor: Double, fromWidth: Double?, fromHeight: Double?, toWidth: Double, toHeight: Double,
    near: DensityTransport?,
): DensityTransport {
    require(to.width >= 4 && to.height >= 4) { "transportDensity needs at least 4x4 pixels, got ${to.width}x${to.height}" }
    require(floor > 0.0) { "floor must be positive: a black area would need infinite stretching" }
    val fw = fromWidth ?: from?.width?.toDouble() ?: toWidth
    val fh = fromHeight ?: from?.height?.toDouble() ?: toHeight
    require(fw > 0 && fh > 0 && toWidth > 0 && toHeight > 0) { "the rectangles must have a positive size" }
    val t0 = System.nanoTime()
    val target = Density.of(to, floor)
    val source = from?.let { Density.of(it, floor) }
    val solve = MongeAmpere(target, source, fw, fh, toWidth, toHeight)
    val coefficients = solve.run(near?.coefficients)
    check(solve.residual < 1e-3) {
        "no fold-free map found at ${to.width}x${to.height} (error ${solve.residual}). " +
            "Raise floor from $floor, or soften the picture's hardest edges."
    }
    return DensityTransport(
        to.width, to.height, fw, fh, toWidth, toHeight, coefficients,
        Img(to.width, to.height, 1, FloatArray(target.v.size) { target.v[it].toFloat() }),
        solve.residual, solve.steps, (System.nanoTime() - t0) / 1e6,
    )
}

/** The cubic B-spline, its slope and its curvature, at distance [t] from the knot. */
internal fun bspline(t: Double): Double {
    val a = abs(t)
    return if (a < 1) 2.0 / 3 - a * a + a * a * a / 2 else if (a < 2) (2 - a) * (2 - a) * (2 - a) / 6 else 0.0
}

internal fun bspline1(t: Double): Double {
    val a = abs(t)
    val s = if (t < 0) -1.0 else 1.0
    return if (a < 1) s * (-2 * a + 1.5 * a * a) else if (a < 2) -s * (2 - a) * (2 - a) / 2 else 0.0
}

internal fun bspline2(t: Double): Double {
    val a = abs(t)
    return if (a < 1) -2 + 3 * a else if (a < 2) 2 - a else 0.0
}

/** Reflects index [i] about the outer edges of `0 until n`. */
internal fun mirror(i: Int, n: Int): Int {
    var k = i
    while (k < 0 || k >= n) k = if (k < 0) -1 - k else 2 * n - 1 - k
    return k
}

internal inline fun parallelRows(n: Int, crossinline body: (Int) -> Unit) {
    if (n < 128) for (j in 0 until n) body(j) else IntStream.range(0, n).parallel().forEach { body(it) }
}

/** A positive density of mean 1 on a grid. */
internal class Density(val w: Int, val h: Int, val v: DoubleArray) {
    /** Exact area averages onto a coarser (or equal) grid over the same rectangle. */
    fun resampled(nw: Int, nh: Int): Density {
        if (nw == w && nh == h) return this
        fun weights(n: Int, m: Int) = Array(m) { k ->
            val lo = k.toDouble() * n / m
            val hi = (k + 1.0) * n / m
            val first = floor(lo).toInt()
            val last = min(n - 1, ceil(hi).toInt() - 1)
            first to DoubleArray(last - first + 1) { (min(hi, first + it + 1.0) - max(lo, first + it.toDouble())) / (hi - lo) }
        }
        val wx = weights(w, nw)
        val wy = weights(h, nh)
        val out = DoubleArray(nw * nh)
        parallelRows(nh) { j ->
            val (y0, ys) = wy[j]
            for (i in 0 until nw) {
                val (x0, xs) = wx[i]
                var s = 0.0
                for (b in ys.indices) for (a in xs.indices) s += ys[b] * xs[a] * v[(y0 + b) * w + x0 + a]
                out[j * nw + i] = s
            }
        }
        return Density(nw, nh, out)
    }

    /**
     * Value and gradient (per unit of the 0..1 square) at a fractional position, through a cubic
     * B-spline with the pixels as its coefficients: positive like them, softened by about a pixel, and
     * smooth, which Newton's method needs of anything it looks up.
     */
    fun sample(x: Double, y: Double, out: DoubleArray) {
        val gx = (x * w - 0.5).coerceIn(-0.5, w - 0.5)
        val gy = (y * h - 0.5).coerceIn(-0.5, h - 0.5)
        val ix = floor(gx).toInt()
        val iy = floor(gy).toInt()
        val tx = gx - ix
        val ty = gy - iy
        var s = 0.0
        var dx = 0.0
        var dy = 0.0
        for (j in -1..2) {
            val row = mirror(iy + j, h) * w
            var r = 0.0
            var r1 = 0.0
            for (i in -1..2) {
                val c = v[row + mirror(ix + i, w)]
                r += c * bspline(tx - i)
                r1 += c * bspline1(tx - i)
            }
            s += r * bspline(ty - j)
            dx += r1 * bspline(ty - j)
            dy += r * bspline1(ty - j)
        }
        out[0] = s
        out[1] = dx * w
        out[2] = dy * h
    }

    /** Bilinear value at a fractional position in the 0..1 square. */
    fun bilinear(x: Double, y: Double): Double {
        val gx = (x * w - 0.5).coerceIn(0.0, w - 1.0)
        val gy = (y * h - 0.5).coerceIn(0.0, h - 1.0)
        val ix = min(gx.toInt(), w - 2)
        val iy = min(gy.toInt(), h - 2)
        val tx = gx - ix
        val ty = gy - iy
        val k = iy * w + ix
        return (v[k] * (1 - tx) + v[k + 1] * tx) * (1 - ty) + (v[k + w] * (1 - tx) + v[k + w + 1] * tx) * ty
    }

    companion object {
        fun of(img: Img, floor: Double): Density {
            val g = if (img.channels == 1) img else img.luma()
            require(g.data.all { it.isFinite() && it >= 0f }) { "a density must be finite and not negative" }
            val mean = g.data.sumOf { it.toDouble() } / g.data.size
            require(mean > 0) { "the picture is entirely black: there is no light to move" }
            return Density(g.width, g.height, DoubleArray(g.data.size) { (g.data[it] / mean + floor) / (1 + floor) })
        }
    }
}

/** The solver behind [transportDensity]: Newton on the log Monge–Ampère equation, coarse to fine. */
internal class MongeAmpere(
    private val target: Density,
    private val source: Density?,
    private val fromW: Double,
    private val fromH: Double,
    private val toW: Double,
    private val toH: Double,
) {
    var residual = Double.NaN
        private set
    val steps = ArrayList<Int>()

    private val sx = fromW / toW
    private val sy = fromH / toH

    fun run(near: DoubleArray? = null): DoubleArray {
        if (near != null) {
            val (u, ok) = newton(near, target, source?.let { Lookup(null, it, 1.0) }, true, 12)
            if (ok) return u
        }
        val sizes = ArrayList<Pair<Int, Int>>()
        var w = target.w
        var h = target.h
        while (true) {
            sizes.add(0, w to h)
            if (min(w, h) < 24) break
            w = (w + 1) / 2
            h = (h + 1) / 2
        }
        var u = DoubleArray(sizes[0].first * sizes[0].second)
        sizes.forEachIndexed { k, (n, m) ->
            if (k > 0) u = prolong(u, sizes[k - 1].first, sizes[k - 1].second, n, m)
            val g = target.resampled(n, m)
            val last = k == sizes.lastIndex
            if (source == null) {
                u = reach(u, g, last) { null }
                return@forEachIndexed
            }
            // Looking the source up is the nonlinear part, so its detail is faded in: this grid is first
            // solved against the source the grid before used, then against a mix that slides to its own.
            val coarse = if (k == 0) null else levelOf(source, sizes[k - 1])
            val fine = levelOf(source, n to m)
            var at = 0.0
            var step = 0.5
            u = reach(u, g, false) { Lookup(null, coarse ?: fine, if (coarse == null) 0.0 else it) }
            while (at < 1.0 && step > 1.0 / 256) {
                val next = min(1.0, at + step)
                val (v, ok) = newton(u, g, Lookup(coarse, fine, next), last && next == 1.0, 12)
                if (ok) { u = v; at = next; step *= 2 } else step /= 2
            }
        }
        return u
    }

    /**
     * Newton from [u0], or, if that stalls, from two even pictures whose contrast is brought up a little
     * at a time; [f] is the source at each stage of that, 0 to 1. Line art, all black but for a few hard
     * strokes, needs it; photographs do not.
     */
    private fun reach(u0: DoubleArray, g: Density, last: Boolean, f: (Double) -> Lookup?): DoubleArray {
        val (direct, ok) = newton(u0, g, f(1.0), last, 15)
        if (ok) return direct
        var u = DoubleArray(u0.size)
        var at = 0.0
        var step = 0.25
        while (at < 1.0 && step > 1.0 / 512) {
            val next = min(1.0, at + step)
            val (v, good) = newton(u, Density(g.w, g.h, DoubleArray(g.v.size) { g.v[it].pow(next) }), f(next), last && next == 1.0, 12)
            if (good) { u = v; at = next; step *= 1.5 } else step /= 2
        }
        return u
    }

    private fun levelOf(f: Density, size: Pair<Int, Int>) =
        f.resampled(min(size.first, f.w), min(size.second, f.h))

    /** The source density [mix] of the way from [coarse] (even light if null) to [fine]. */
    private class Lookup(val coarse: Density?, val fine: Density, val mix: Double) {
        fun sample(x: Double, y: Double, out: DoubleArray, work: DoubleArray) {
            fine.sample(x, y, out)
            if (mix >= 1.0) return
            if (coarse == null) { work[0] = 1.0; work[1] = 0.0; work[2] = 0.0 } else coarse.sample(x, y, work)
            for (k in 0..2) out[k] = mix * out[k] + (1 - mix) * work[k]
        }
    }

    /** Samples a coarse spline on a finer grid and refits it there. */
    private fun prolong(u: DoubleArray, w: Int, h: Int, nw: Int, nh: Int): DoubleArray {
        val out = DoubleArray(nw * nh)
        parallelRows(nh) { j ->
            val gy = (j + 0.5) * h / nh - 0.5
            val iy = floor(gy).toInt()
            for (i in 0 until nw) {
                val gx = (i + 0.5) * w / nw - 0.5
                val ix = floor(gx).toInt()
                var s = 0.0
                for (b in -1..2) {
                    val row = mirror(iy + b, h) * w
                    val by = bspline(gy - iy - b)
                    for (a in -1..2) s += by * bspline(gx - ix - a) * u[row + mirror(ix + a, w)]
                }
                out[j * nw + i] = s
            }
        }
        parallelRows(nh) { j -> splineFit(out, j * nw, 1, nw) }
        parallelRows(nw) { i -> splineFit(out, i, nw, nh) }
        return out
    }

    /** Values to cubic B-spline coefficients along one line, reflecting at the ends. */
    private fun splineFit(d: DoubleArray, at: Int, stride: Int, n: Int) {
        val z = sqrt(3.0) - 2
        var c = 0.0
        var p = 1.0
        for (k in 0 until 40) { c += p * d[at + stride * mirror(-k, n)]; p *= z }
        d[at] = c
        for (i in 1 until n) { c = d[at + stride * i] + z * c; d[at + stride * i] = c }
        c = z / (z - 1) * d[at + stride * (n - 1)]
        d[at + stride * (n - 1)] = c
        for (i in n - 2 downTo 0) { c = z * (c - d[at + stride * i]); d[at + stride * i] = c }
        for (i in 0 until n) d[at + stride * i] *= 6
    }

    private class State(n: Int) {
        val a = DoubleArray(n)
        val b = DoubleArray(n)
        val c = DoubleArray(n)
        val p = DoubleArray(n)
        val q = DoubleArray(n)
        val det = DoubleArray(n)
        val f = DoubleArray(n)
        var norm = 0.0
        var worst = 0.0
        var ok = false
    }

    private fun evaluate(u: DoubleArray, g: Density, f: Lookup?, s: State) {
        val n = g.w
        val m = g.h
        val hx = toW / n
        val hy = toH / m
        val base = ln(sx * sy)
        val mean = u.average()
        val bad = java.util.concurrent.atomic.AtomicBoolean(false)
        val sums = DoubleArray(m)
        val tops = DoubleArray(m)
        parallelRows(m) { j ->
            val up = mirror(j - 1, m) * n
            val here = j * n
            val dn = mirror(j + 1, m) * n
            val sampled = DoubleArray(3)
            val one = DoubleArray(3)
            val work = DoubleArray(3)
            for (i in 0 until n) {
                val l = if (i > 0) i - 1 else 0
                val r = if (i < n - 1) i + 1 else n - 1
                val a0 = u[up + l]; val a1 = u[up + i]; val a2 = u[up + r]
                val b0 = u[here + l]; val b1 = u[here + i]; val b2 = u[here + r]
                val c0 = u[dn + l]; val c1 = u[dn + i]; val c2 = u[dn + r]
                val xx = sx + ((a0 - 2 * a1 + a2) + 4 * (b0 - 2 * b1 + b2) + (c0 - 2 * c1 + c2)) / (6 * hx * hx)
                val yy = sy + ((a0 - 2 * b0 + c0) + 4 * (a1 - 2 * b1 + c1) + (a2 - 2 * b2 + c2)) / (6 * hy * hy)
                val xy = (a0 - a2 - c0 + c2) / (4 * hx * hy)
                val det = xx * yy - xy * xy
                val k = here + i
                if (!(det > 0 && xx > 0 && yy > 0)) { bad.set(true); return@parallelRows }
                s.a[k] = yy / (hx * hx)
                s.b[k] = xx / (hy * hy)
                s.c[k] = xy / (hx * hy)
                s.det[k] = det
                var e = ln(det) - base - ln(g.v[k]) + mean
                if (f != null) {
                    val x = sx * (i + 0.5) * hx + ((a2 - a0) + 4 * (b2 - b0) + (c2 - c0)) / (12 * hx)
                    val y = sy * (j + 0.5) * hy + ((c0 - a0) + 4 * (c1 - a1) + (c2 - a2)) / (12 * hy)
                    // the light the whole pixel draws on, not only its middle
                    sampled.fill(0.0)
                    var sxx = 0.0
                    var syy = 0.0
                    var sxy = 0.0
                    for (v in -1..1) for (w in -1..1) {
                        val ex = w * hx / 3
                        val ey = v * hy / 3
                        f.sample((x + xx * ex + xy * ey) / fromW, (y + xy * ex + yy * ey) / fromH, one, work)
                        for (d in 0..2) sampled[d] += one[d] / 9
                        sxx += one[1] / fromW * ex / 9
                        syy += one[2] / fromH * ey / 9
                        sxy += (one[1] / fromW * ey + one[2] / fromH * ex) / 9
                    }
                    // stretching the pixel changes what it draws on, too
                    s.a[k] += det * sxx / sampled[0] / (hx * hx)
                    s.b[k] += det * syy / sampled[0] / (hy * hy)
                    s.c[k] -= det * sxy / sampled[0] / (2 * hx * hy)
                    e += ln(sampled[0])
                    s.p[k] = det * sampled[1] / (sampled[0] * fromW) / hx
                    s.q[k] = det * sampled[2] / (sampled[0] * fromH) / hy
                }
                s.f[k] = e
                sums[j] += e * e
                tops[j] = max(tops[j], abs(e))
            }
        }
        s.ok = !bad.get()
        s.norm = sqrt(sums.sum() / (n * m))
        s.worst = tops.max()
    }

    /** Newton from [u0]; the second result says whether it reached its goal within [limit] steps. */
    private fun newton(u0: DoubleArray, g: Density, f: Lookup?, last: Boolean, limit: Int): Pair<DoubleArray, Boolean> {
        val size = g.w * g.h
        var u = u0
        var s = State(size)
        var trial = State(size)
        evaluate(u, g, f, s)
        if (!s.ok) {
            // the coarse answer folds on the fine grid: start flat instead
            u = DoubleArray(size)
            evaluate(u, g, f, s)
        }
        val goal = if (last) 1e-6 else 3e-3
        var count = 0
        while (s.worst > goal && count < limit) {
            count++
            val levels = Elliptic.hierarchy(g.w, g.h, s.a, s.b, s.c, if (f != null) s.p else null, if (f != null) s.q else null)
            val rhs = DoubleArray(size) { -s.det[it] * s.f[it] }
            val d = levels.solve(rhs, s.det, tolerance = min(0.1, max(1e-3, s.norm * 0.1)))
            var t = 1.0
            var accepted = false
            while (t > 1e-5) {
                val v = DoubleArray(size) { u[it] + t * d[it] }
                evaluate(v, g, f, trial)
                if (trial.ok && trial.norm < s.norm * (1 - 0.1 * t) && trial.worst < 1.1 * max(1.0, s.worst)) {
                    u = v
                    val swap = s; s = trial; trial = swap
                    accepted = true
                    break
                }
                t *= 0.5
            }
            // crawling: the caller has a better way in than another hundred tiny steps
            if (!accepted || t < 1.0 / 32) break
        }
        steps.add(count)
        residual = s.worst
        return u to (s.worst <= if (last) 1e-4 else 1e-2)
    }
}

/**
 * The linear elliptic operator `a·uxx + b·uyy − 2c·uxy + p·ux + q·uy` on spline coefficients with
 * reflecting edges, with a multigrid hierarchy of it. The spacings are folded into the coefficients.
 */
internal class Elliptic private constructor(
    private val w: Int,
    private val h: Int,
    private val a: DoubleArray,
    private val b: DoubleArray,
    private val c: DoubleArray,
    private val p: DoubleArray?,
    private val q: DoubleArray?,
    private val coarse: Elliptic?,
) {
    var iterations = 0
        private set
    private val x = DoubleArray(w * h)
    private val rhs = DoubleArray(w * h)
    private val res = DoubleArray(w * h)

    /** The operator at one pixel, without its centre term: that is `centre(k) * u[k]`. */
    private fun around(u: DoubleArray, i: Int, j: Int): Double {
        val up = (if (j > 0) j - 1 else 0) * w
        val here = j * w
        val dn = (if (j < h - 1) j + 1 else h - 1) * w
        val l = if (i > 0) i - 1 else 0
        val r = if (i < w - 1) i + 1 else w - 1
        val k = here + i
        val nw = u[up + l]; val n = u[up + i]; val ne = u[up + r]
        val ww = u[here + l]; val ee = u[here + r]
        val sw = u[dn + l]; val s = u[dn + i]; val se = u[dn + r]
        var v = a[k] * ((nw - 2 * n + ne) + 4 * (ww + ee) + (sw - 2 * s + se)) / 6 +
            b[k] * ((nw - 2 * ww + sw) + 4 * (n + s) + (ne - 2 * ee + se)) / 6 -
            c[k] * (nw - ne - sw + se) / 2
        if (p != null) v += p[k] * ((ne - nw) + 4 * (ee - ww) + (se - sw)) / 12
        if (q != null) v += q[k] * ((sw - nw) + 4 * (s - n) + (se - ne)) / 12
        return v
    }

    private fun centre(k: Int) = -4.0 / 3 * (a[k] + b[k])

    fun apply(u: DoubleArray, out: DoubleArray) = parallelRows(h) { j ->
        for (i in 0 until w) out[j * w + i] = around(u, i, j) + centre(j * w + i) * u[j * w + i]
    }

    /** Gauss–Seidel in four colours, so each colour can run in parallel. */
    private fun smooth(u: DoubleArray, f: DoubleArray, sweeps: Int, backwards: Boolean) {
        repeat(sweeps) {
            for (colour in if (backwards) 3 downTo 0 else 0..3) {
                val ox = colour and 1
                val oy = colour shr 1
                parallelRows((h - oy + 1) / 2) { jj ->
                    val j = jj * 2 + oy
                    var i = ox
                    while (i < w) {
                        val k = j * w + i
                        // reflected neighbours of an edge pixel include the pixel itself; around() counts
                        // them at the old value, which only makes the sweep a little lazier there
                        u[k] = (f[k] - around(u, i, j)) / centre(k)
                        i += 2
                    }
                }
            }
        }
    }

    private fun cycle(f: DoubleArray, u: DoubleArray) {
        u.fill(0.0)
        if (coarse == null) { smooth(u, f, 30, false); smooth(u, f, 30, true); return }
        smooth(u, f, 2, false)
        apply(u, res)
        val cw = coarse.w
        parallelRows(coarse.h) { j ->
            for (i in 0 until cw) {
                var s = 0.0
                var n = 0
                for (dy in 0..1) for (dx in 0..1) {
                    val y = 2 * j + dy
                    val xx = 2 * i + dx
                    if (y < h && xx < w) { s += f[y * w + xx] - res[y * w + xx]; n++ }
                }
                coarse.rhs[j * cw + i] = s / n
            }
        }
        coarse.cycle(coarse.rhs, coarse.x)
        val e = coarse.x
        parallelRows(h) { j ->
            val y0 = j / 2
            val y1 = (if (j % 2 == 0) y0 - 1 else y0 + 1).coerceIn(0, coarse.h - 1)
            for (i in 0 until w) {
                val x0 = i / 2
                val x1 = (if (i % 2 == 0) x0 - 1 else x0 + 1).coerceIn(0, cw - 1)
                u[j * w + i] += (9 * e[y0 * cw + x0] + 3 * e[y0 * cw + x1] + 3 * e[y1 * cw + x0] + e[y1 * cw + x1]) / 16
            }
        }
        smooth(u, f, 2, true)
    }

    /**
     * Solves `A x + weight · mean(x) = f` by BiCGStab, preconditioned by one V-cycle. The mean term
     * pins the constant that `A` cannot see.
     */
    fun solve(f: DoubleArray, weight: DoubleArray, tolerance: Double, limit: Int = 200): DoubleArray {
        val n = f.size
        val total = weight.sum()
        fun full(v: DoubleArray, out: DoubleArray) {
            apply(v, out)
            val mean = v.average()
            for (k in 0 until n) out[k] += weight[k] * mean
        }
        fun precondition(r: DoubleArray, out: DoubleArray) {
            val alpha = r.sum() / total
            for (k in 0 until n) rhs[k] = r[k] - alpha * weight[k]
            cycle(rhs, x)
            val shift = alpha - x.average()
            for (k in 0 until n) out[k] = x[k] + shift
        }
        fun dot(a: DoubleArray, b: DoubleArray): Double { var s = 0.0; for (k in 0 until n) s += a[k] * b[k]; return s }
        val out = DoubleArray(n)
        val r = f.copyOf()
        val r0 = f.copyOf()
        val pp = DoubleArray(n)
        val v = DoubleArray(n)
        val y = DoubleArray(n)
        val z = DoubleArray(n)
        val t = DoubleArray(n)
        val stop = tolerance * sqrt(dot(f, f))
        var rho = 1.0
        var alpha = 1.0
        var omega = 1.0
        iterations = 0
        while (iterations < limit && sqrt(dot(r, r)) > stop) {
            iterations++
            val next = dot(r0, r)
            if (abs(next) < 1e-300) break
            val beta = next / rho * (alpha / omega)
            rho = next
            for (k in 0 until n) pp[k] = r[k] + beta * (pp[k] - omega * v[k])
            precondition(pp, y)
            full(y, v)
            alpha = rho / dot(r0, v)
            for (k in 0 until n) r[k] -= alpha * v[k]
            precondition(r, z)
            full(z, t)
            omega = dot(t, r) / dot(t, t)
            for (k in 0 until n) { out[k] += alpha * y[k] + omega * z[k]; r[k] -= omega * t[k] }
        }
        return out
    }

    companion object {
        fun hierarchy(w: Int, h: Int, a: DoubleArray, b: DoubleArray, c: DoubleArray, p: DoubleArray?, q: DoubleArray?): Elliptic {
            if (min(w, h) < 8) return Elliptic(w, h, a, b, c, p, q, null)
            val cw = (w + 1) / 2
            val ch = (h + 1) / 2
            fun down(v: DoubleArray, k: Double) = DoubleArray(cw * ch) {
                val i = it % cw
                val j = it / cw
                val i1 = min(2 * i + 1, w - 1)
                val j1 = min(2 * j + 1, h - 1)
                k / 4 * (v[2 * j * w + 2 * i] + v[2 * j * w + i1] + v[j1 * w + 2 * i] + v[j1 * w + i1])
            }
            return Elliptic(
                w, h, a, b, c, p, q,
                hierarchy(cw, ch, down(a, 0.25), down(b, 0.25), down(c, 0.25), p?.let { down(it, 0.5) }, q?.let { down(it, 0.5) }),
            )
        }
    }
}
