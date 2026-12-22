@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.geometry.spatial

import afield.geometry.path.FLine
import afield.geometry.path.FLineFillRule
import afield.geometry.path.java2d.FLinesAndJavaShapes
import afield.math.linalg.Vec2
import afield.media.image.Img
import afield.media.image.luma
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Evenly spaced points in a `width x height` rectangle or inside a drawn shape, as many as a spacing
 * field asks for: the plane twin of [afield.geometry.mesh.SurfacePoints], on the same [PointRelaxation].
 *
 * ```kotlin
 * val pts = PlanePoints(480.0, 360.0, spacing = { p -> if (p.x < 240) 6.0 else 12.0 })
 * pts.relax(150)
 * println(pts.summary())          // about four times the points on the left
 * ```
 *
 * Where [Stippler] is told a count and spreads it by Lloyd relaxation, this one is told the
 * spacing `h(x)` and finds the count: points repel within `2h`, and a support measure inserts and
 * fuses until there are about `∫ dA / (0.866 h²)`. The rectangle's edges are mirrors, so points
 * near one feel their own reflections and sit about `h/2` from it instead of piling onto it.
 * Coordinates are [Stippler]'s: origin top-left, `y` down. [imageSpacing] turns an image into a
 * spacing field and [stippleAdaptive] does the whole stipple.
 *
 * Give it a closed [FLine] instead of a width and height and the points fill that shape, in the
 * line's own coordinates. Its outline is the mirror, holes included:
 *
 * ```kotlin
 * val ring = FLine().circle(200.0, 200.0, 150.0).circle(200.0, 200.0, 60.0)
 * ring.fillRule = FillRule.EVEN_ODD
 * val pts = PlanePoints(ring, spacing = { 8.0 }).relax().points()
 * ```
 *
 * @property width the width of the rectangle, or of the shape's bounds.
 * @property height the height of the rectangle, or of the shape's bounds.
 * @property spacing the wanted nearest-neighbour distance at a point.
 * @property adaptEvery steps between insert/fuse passes; 0 keeps the count.
 * @property maxAdaptPasses insert/fuse passes after which the count freezes regardless.
 */
class PlanePoints private constructor(
    val width: Double,
    val height: Double,
    private val region: PlaneRegion?,
    val spacing: (Vec2) -> Double,
    initialCount: Int?,
    seed: Int,
    val adaptEvery: Int,
    val maxAdaptPasses: Int,
) {
    /**
     * Points in a rectangle with its origin at the top left.
     *
     * @param width the rectangle's width; points have `x` in `0..width`.
     * @param height the rectangle's height.
     * @param spacing the wanted nearest-neighbour distance at a point.
     * @param initialCount how many points to start with; `null` estimates the converged count.
     * @param seed for the initial placement and the direction of inserted points.
     * @param adaptEvery steps between insert/fuse passes; 0 keeps the count.
     * @param maxAdaptPasses insert/fuse passes after which the count freezes regardless.
     */
    constructor(
        width: Double,
        height: Double,
        spacing: (Vec2) -> Double,
        initialCount: Int? = null,
        seed: Int = 1,
        adaptEvery: Int = 4,
        maxAdaptPasses: Int = 30,
    ) : this(width, height, null, spacing, initialCount, seed, adaptEvery, maxAdaptPasses)

    /**
     * Points inside a drawn shape.
     *
     * @param shape one or more contours in the xy plane, each treated as closed; curves are followed.
     * @param spacing the wanted nearest-neighbour distance at a point, in the line's coordinates.
     * @param rule which parts count as inside when contours nest or overlap. The default is the
     *   line's own `fillRule`, non-zero when it has none, as [contains2D][afield.geometry.path.contains2D] reads it.
     * @param initialCount how many points to start with; `null` estimates the converged count.
     * @param seed for the initial placement and the direction of inserted points.
     * @param adaptEvery steps between insert/fuse passes; 0 keeps the count.
     * @param maxAdaptPasses insert/fuse passes after which the count freezes regardless.
     */
    constructor(
        shape: FLine,
        spacing: (Vec2) -> Double,
        rule: FLineFillRule = shape.getPropertyRaw("fillRule") as? FLineFillRule ?: FLineFillRule.NON_ZERO,
        initialCount: Int? = null,
        seed: Int = 1,
        adaptEvery: Int = 4,
        maxAdaptPasses: Int = 30,
    ) : this(PlaneRegion(shape, rule), spacing, initialCount, seed, adaptEvery, maxAdaptPasses)

    private constructor(region: PlaneRegion, spacing: (Vec2) -> Double, initialCount: Int?, seed: Int, adaptEvery: Int, maxAdaptPasses: Int) :
        this(region.width, region.height, region, spacing, initialCount, seed, adaptEvery, maxAdaptPasses)

    private val rng = Random(seed)
    private val probe = Vec2()

    private val inside: PointConstraint = region ?: object : PointConstraint {
        override fun project(x: Double, y: Double, z: Double, scale: Double, out: DoubleArray): Boolean {
            out[0] = x.coerceIn(0.0, width)
            out[1] = y.coerceIn(0.0, height)
            out[2] = 0.0
            return true
        }

        override fun normal(x: Double, y: Double, z: Double, scale: Double, out: DoubleArray) {
            out[0] = 0.0
            out[1] = 0.0
            out[2] = 1.0
        }

        override fun mirrors(x: Double, y: Double, z: Double, reach: Double, out: DoubleArray): Int {
            var k = 0
            fun wall(nx: Double, ny: Double, c: Double) {
                out[4 * k] = nx
                out[4 * k + 1] = ny
                out[4 * k + 2] = 0.0
                out[4 * k + 3] = c
                k++
            }
            // Within half a reach: the image of the point itself is then within the full reach.
            if (x < reach * 0.5) wall(1.0, 0.0, 0.0)
            if (width - x < reach * 0.5) wall(1.0, 0.0, width)
            if (y < reach * 0.5) wall(0.0, 1.0, 0.0)
            if (height - y < reach * 0.5) wall(0.0, 1.0, height)
            return k
        }
    }

    /** The shared relaxation (repulsion, mirrors, insert/fuse) this class seeds and reads out. */
    val relaxation = PointRelaxation(
        inside,
        { x, y, _ -> spacing(probe.set(x.toFloat(), y.toFloat())) },
        rng,
        adaptEvery,
        maxAdaptPasses,
    )

    /** The count a hexagonal packing at [spacing] would give over the rectangle or the shape. */
    val predictedCount: Int

    init {
        require(width > 0 && height > 0) { "need a non-empty rectangle, got $width x $height" }
        val gx = 128
        val gy = max(1, (128 * height / width).toInt())
        val left = region?.left ?: 0.0
        val top = region?.top ?: 0.0
        val cw = width / gx
        val ch = height / gy
        val cumulative = DoubleArray(gx * gy)
        var total = 0.0
        for (j in 0 until gy) for (i in 0 until gx) {
            val h = spacing(probe.set((left + (i + 0.5) * cw).toFloat(), (top + (j + 0.5) * ch).toFloat())).coerceAtLeast(1e-6)
            val covered = region?.coverage(left + i * cw, top + j * ch, cw, ch) ?: 1.0
            total += covered * cw * ch / (PointRelaxation.HEX_AREA * h * h)
            cumulative[j * gx + i] = total
        }
        predictedCount = total.toInt()
        val want = (initialCount ?: predictedCount).coerceAtLeast(1)
        // One point per equal share of the wanted density, in row order, jittered within its cell.
        for (n in 0 until want) {
            val q = (n + rng.nextDouble()) * total / want
            var lo = 0
            var hi = cumulative.size - 1
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (cumulative[mid] < q) lo = mid + 1 else hi = mid
            }
            var x = left + ((lo % gx) + rng.nextDouble()) * cw
            var y = top + ((lo / gx) + rng.nextDouble()) * ch
            // A cell the outline crosses is only partly inside; try again there rather than let every
            // miss land on the outline.
            var tries = 0
            while (region != null && !region.contains(x, y) && tries++ < 16) {
                x = left + ((lo % gx) + rng.nextDouble()) * cw
                y = top + ((lo / gx) + rng.nextDouble()) * ch
            }
            relaxation.add(x, y, 0.0)
        }
        relaxation.markSeeded()
    }

    /** How many points there are now. */
    val count: Int get() = relaxation.count

    /** Steps taken so far. */
    val iterations: Int get() = relaxation.iterations

    /** The point count after each step, starting with the seeded count. */
    val countHistory: List<Int> get() = relaxation.countHistory

    /** The largest move of each step, in units of the local spacing. */
    val moveHistory: List<Double> get() = relaxation.moveHistory

    /** False once insert/fuse has gone quiet and the count is frozen. */
    val adapting: Boolean get() = relaxation.adapting

    /** One frame of repulsion, and every [adaptEvery] steps an insert/fuse pass. Returns the largest move over `h`. */
    fun step(): Double = relaxation.step()

    /** [step] until the largest move falls below [tolerance] with the count still, or [iterations] run out. */
    fun relax(iterations: Int = 150, tolerance: Double = 0.0): PlanePoints {
        relaxation.relax(iterations, tolerance)
        return this
    }

    /** The points: in [Stippler]'s pixel coordinates for a rectangle, in the line's own for a shape. */
    fun points(): List<Vec2> = List(count) { Vec2(relaxation.xs[it].toFloat(), relaxation.ys[it].toFloat()) }

    /** The spacing field's value at each point. */
    fun spacings(): DoubleArray = relaxation.hs.copyOf(count)

    /** Each point's nearest-neighbour distance over its wanted spacing; 1 is a perfect packing. */
    fun spacingRatios(): DoubleArray = relaxation.spacingRatios()

    /** Count, estimate, and mean and spread of [spacingRatios], in one line. */
    fun summary(): String {
        val r = spacingRatios().filter { !it.isNaN() }
        val mean = r.average()
        val sd = sqrt(r.sumOf { (it - mean) * (it - mean) } / r.size.coerceAtLeast(1))
        return "%d points (hex estimate %d) after %d steps; nearest/h mean %.3f, sd %.3f (%.1f%%)"
            .format(count, predictedCount, iterations, mean, sd, 100 * sd / mean)
    }
}

/**
 * The inside of a drawn shape as a [PointConstraint]: a point outside goes to the nearest point of
 * the outline, and the outline is the mirror.
 *
 * `java.awt.geom.Area` resolves the contours under [rule] into outlines that neither cross nor
 * overlap, flattened to a two-thousandth of the shape's size. So a contour that [rule] leaves
 * filled on both sides is not a wall, and what is left is inside by parity.
 */
internal class PlaneRegion(shape: FLine, rule: FLineFillRule) : PointConstraint {
    val left: Double
    val top: Double
    val width: Double
    val height: Double

    private val ends: DoubleArray
    private val walls: WallSegments

    // The segments crossing each of ROWS horizontal bands, for the parity test.
    private val rows: Array<IntArray>

    init {
        val path = FLinesAndJavaShapes.flineToJavaShape_notThickened(shape) as java.awt.geom.GeneralPath
        path.windingRule = if (rule == FLineFillRule.EVEN_ODD) java.awt.geom.Path2D.WIND_EVEN_ODD else java.awt.geom.Path2D.WIND_NON_ZERO
        val area = java.awt.geom.Area(path)
        val box = area.bounds2D
        require(!area.isEmpty && box.width > 0 && box.height > 0) { "the shape encloses no area under $rule" }
        left = box.minX
        top = box.minY
        width = box.width
        height = box.height
        val out = ArrayList<Double>()
        val c = DoubleArray(6)
        var startX = 0.0
        var startY = 0.0
        var x = 0.0
        var y = 0.0
        fun to(nx: Double, ny: Double) {
            if (nx != x || ny != y) out.addAll(listOf(x, y, 0.0, nx, ny, 0.0))
            x = nx
            y = ny
        }
        val it = area.getPathIterator(null, max(width, height) / 2000)
        while (!it.isDone) {
            when (it.currentSegment(c)) {
                java.awt.geom.PathIterator.SEG_MOVETO -> {
                    startX = c[0]
                    startY = c[1]
                    x = startX
                    y = startY
                }
                java.awt.geom.PathIterator.SEG_LINETO -> to(c[0], c[1])
                java.awt.geom.PathIterator.SEG_CLOSE -> to(startX, startY)
            }
            it.next()
        }
        ends = out.toDoubleArray()
        val n = ends.size / 6
        val across = DoubleArray(3 * n)
        for (s in 0 until n) {
            val dx = ends[6 * s + 3] - ends[6 * s]
            val dy = ends[6 * s + 4] - ends[6 * s + 1]
            val l = sqrt(dx * dx + dy * dy)
            across[3 * s] = dy / l
            across[3 * s + 1] = -dx / l
        }
        walls = WallSegments(ends, across)
        val lists = Array(ROWS) { ArrayList<Int>() }
        for (s in 0 until n) {
            for (r in rowOf(minOf(ends[6 * s + 1], ends[6 * s + 4]))..rowOf(maxOf(ends[6 * s + 1], ends[6 * s + 4]))) lists[r].add(s)
        }
        rows = Array(ROWS) { lists[it].toIntArray() }
    }

    private fun rowOf(y: Double) = ((y - top) / height * ROWS).toInt().coerceIn(0, ROWS - 1)

    /** Whether `(x, y)` is inside the shape. */
    fun contains(x: Double, y: Double): Boolean {
        if (x < left || y < top || x > left + width || y > top + height) return false
        var odd = false
        for (s in rows[rowOf(y)]) {
            val ay = ends[6 * s + 1]
            val by = ends[6 * s + 4]
            if ((ay <= y) == (by <= y)) continue
            if (ends[6 * s] + (y - ay) * (ends[6 * s + 3] - ends[6 * s]) / (by - ay) > x) odd = !odd
        }
        return odd
    }

    /** The fraction of a rectangle inside the shape, from a 4 x 4 grid of samples. */
    fun coverage(x: Double, y: Double, w: Double, h: Double): Double {
        var hits = 0
        for (j in 0..3) for (i in 0..3) if (contains(x + (i + 0.5) * w / 4, y + (j + 0.5) * h / 4)) hits++
        return hits / 16.0
    }

    override fun project(x: Double, y: Double, z: Double, scale: Double, out: DoubleArray): Boolean {
        out[2] = 0.0
        if (contains(x, y)) {
            out[0] = x
            out[1] = y
            return true
        }
        return walls.nearest(x, y, 0.0, 0.25 * scale, out)
    }

    override fun normal(x: Double, y: Double, z: Double, scale: Double, out: DoubleArray) {
        out[0] = 0.0
        out[1] = 0.0
        out[2] = 1.0
    }

    override fun mirrors(x: Double, y: Double, z: Double, reach: Double, out: DoubleArray): Int =
        walls.mirrors(x, y, 0.0, 0.5 * reach, out)

    private companion object {
        const val ROWS = 256
    }
}

/**
 * A spacing field from an image's brightness, for [PlanePoints]: point density goes as
 * `brightness^densityPower`, as in [Stippler], so the spacing is `hMin / √density`, clamped to
 * [hMax] where the image is dark. Brightness is read bilinearly between pixel centres; colour
 * images go through BT.709 luma.
 *
 * @param hMin spacing at full brightness, in pixels.
 * @param hMax the largest spacing, where the image is (nearly) black.
 * @param densityPower raise for more contrast.
 * @param invert follow darkness instead, for ink on paper.
 */
fun imageSpacing(image: Img, hMin: Double, hMax: Double = hMin * 8, densityPower: Float = 1f, invert: Boolean = false): (Vec2) -> Double {
    require(hMin > 0 && hMax >= hMin) { "need 0 < hMin <= hMax, got $hMin, $hMax" }
    val w = image.width
    val h = image.height
    val luma = image.luma().data
    val d = FloatArray(w * h) {
        val b = luma[it].coerceIn(0f, 1f)
        (if (invert) 1f - b else b).pow(densityPower)
    }
    val floor = (hMin / hMax).pow(2)
    return { p ->
        val fx = (p.x - 0.5).coerceIn(0.0, w - 1.0)
        val fy = (p.y - 0.5).coerceIn(0.0, h - 1.0)
        val x0 = fx.toInt().coerceAtMost(w - 1)
        val y0 = fy.toInt().coerceAtMost(h - 1)
        val x1 = (x0 + 1).coerceAtMost(w - 1)
        val y1 = (y0 + 1).coerceAtMost(h - 1)
        val tx = fx - x0
        val ty = fy - y0
        val v = (d[y0 * w + x0] * (1 - tx) + d[y0 * w + x1] * tx) * (1 - ty) +
            (d[y1 * w + x0] * (1 - tx) + d[y1 * w + x1] * tx) * ty
        hMin / sqrt(max(v, floor))
    }
}

/**
 * Stipple points whose *count* the image decides: [PlanePoints] over [imageSpacing], so a darker
 * photograph gets fewer dots at the same [hMin] instead of the same dots spread thinner. With
 * [lloyd] > 0 the result is then polished by that many rounds of [Stippler]'s Lloyd relaxation,
 * starting from these points and keeping their count.
 *
 * ```kotlin
 * val dots = imgFromFile("face.png").stippleAdaptive(hMin = 3.0)
 * ```
 *
 * @param hMin dot spacing at full brightness, in pixels.
 * @param hMax the largest spacing, where the image is dark; dark areas still get a sparse scatter.
 * @param iterations repulsion steps.
 * @param lloyd Lloyd rounds afterwards; 0 skips them.
 */
fun Img.stippleAdaptive(
    hMin: Double,
    hMax: Double = hMin * 8,
    densityPower: Float = 1f,
    invert: Boolean = false,
    seed: Int = 1,
    iterations: Int = 150,
    lloyd: Int = 0,
): List<Vec2> {
    val pts = PlanePoints(width.toDouble(), height.toDouble(), imageSpacing(this, hMin, hMax, densityPower, invert), seed = seed)
        .relax(iterations).points()
    if (lloyd <= 0 || pts.isEmpty()) return pts
    return Stippler(this, pts.size, densityPower, invert, seed, initialPoints = pts).relax(lloyd).points()
}
