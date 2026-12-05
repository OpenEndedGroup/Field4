package afield.math.functions

import afield.geometry.path.generateIsoContours
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The claim in `RbfSdfReconstruction.kt`: from the same coarse grid of distance samples, the RBF
 * field through the samples and their implied tangent points recovers sharp corners that marching
 * squares cuts off, so its contour is closer to the true shape in the Hausdorff sense.
 */
class RbfSdfReconstructionTest {

    /** A polygon's signed distance (negative inside) and a dense sampling of its boundary. */
    private class Polygon(val xs: DoubleArray, val ys: DoubleArray) {
        fun sdf(x: Double, y: Double): Double {
            var best = Double.MAX_VALUE
            var inside = false
            val n = xs.size
            for (i in 0 until n) {
                val j = (i + 1) % n
                val ex = xs[j] - xs[i]; val ey = ys[j] - ys[i]
                val t = (((x - xs[i]) * ex + (y - ys[i]) * ey) / (ex * ex + ey * ey)).coerceIn(0.0, 1.0)
                best = min(best, hypot(x - xs[i] - t * ex, y - ys[i] - t * ey))
                if ((ys[i] > y) != (ys[j] > y) && x < xs[i] + (y - ys[i]) / (ys[j] - ys[i]) * ex) inside = !inside
            }
            return if (inside) -best else best
        }

        fun boundary(perEdge: Int = 400): List<DoubleArray> = (xs.indices).flatMap { i ->
            val j = (i + 1) % xs.size
            List(perEdge) { k -> val t = k / perEdge.toDouble(); doubleArrayOf(xs[i] + t * (xs[j] - xs[i]), ys[i] + t * (ys[j] - ys[i])) }
        }
    }

    private fun square() = Polygon(doubleArrayOf(-0.53, 0.61, 0.61, -0.53), doubleArrayOf(-0.47, -0.47, 0.57, 0.57))

    private fun star(): Polygon {
        val xs = DoubleArray(10); val ys = DoubleArray(10)
        for (k in 0 until 10) {
            val r = if (k % 2 == 0) 0.8 else 0.42
            val a = PI / 2 + k * PI / 5 + 0.05
            xs[k] = r * cos(a) + 0.03; ys[k] = r * sin(a) - 0.02
        }
        return Polygon(xs, ys)
    }

    private fun hausdorff(contours: List<List<afield.math.linalg.Vec2>>, poly: Polygon) =
        SdfReconstructionError.hausdorff2D(contours, poly::sdf, poly.boundary().map { afield.math.linalg.Vec2(it[0].toFloat(), it[1].toFloat()) })

    private fun compare(name: String, poly: Polygon, n: Int): Pair<Double, Double> {
        val ms = generateIsoContours(poly::sdf, -1.0, 1.0, -1.0, 1.0, n, n, 0.0)
        val rec = rbfSdfReconstruction2D(poly::sdf, 1.0, n)
        val rc = generateIsoContours({ x, y -> rec(x, y) }, -1.0, 1.0, -1.0, 1.0, n * 8, n * 8, 0.0)
        val a = hausdorff(ms, poly)
        val b = hausdorff(rc, poly)
        println("RBF-SDF $name n=$n cell=${"%.4f".format(2.0 / n)} marchingSquares=${"%.5f".format(a)} rbf=${"%.5f".format(b)} implied=${rec.impliedPoints.size} samples=${rec.bandSamples.size}")
        return a to b
    }

    @Test
    fun squareCornersAreSharperThanMarchingSquares() {
        for (n in listOf(8, 12, 16, 24, 32)) {
            val (ms, rbf) = compare("square", square(), n)
            assertTrue(rbf < ms, "n=$n: rbf $rbf should beat marching squares $ms")
        }
    }

    @Test
    fun starCornersAreSharperThanMarchingSquares() {
        for (n in listOf(12, 16, 24, 32, 48)) {
            val (ms, rbf) = compare("star", star(), n)
            assertTrue(rbf < ms, "n=$n: rbf $rbf should beat marching squares $ms")
        }
    }

    @Test
    fun impliedPointsLandOnEveryConvexCorner() {
        val rec = rbfSdfReconstruction2D(square()::sdf, 1.0, 16)
        val corners = listOf(-0.53 to -0.47, 0.61 to -0.47, 0.61 to 0.57, -0.53 to 0.57)
        for ((cx, cy) in corners) {
            val nearest = rec.impliedPoints.minOf { sqrt((it.x - cx) * (it.x - cx) + (it.y - cy) * (it.y - cy)) }
            println("RBF-SDF corner ($cx, $cy) nearest implied point ${"%.5f".format(nearest)}")
            assertTrue(nearest < 0.1 * rec.hx, "corner ($cx, $cy) has no implied point within a tenth of a cell: $nearest")
        }
    }

    /** Kernel and band choices against the edge wobble, square and star at n=16; prints the numbers for the worklog. */
    @Test
    fun kernelAndBandComparison() {
        val kernels = listOf("cubic" to RbfKernels.cubic, "thinPlate" to RbfKernels.thinPlate, "linear" to RbfKernels.linear)
        for ((shapeName, poly) in listOf("square" to square(), "star" to star())) for ((name, k) in kernels) for (band in listOf(1.5, 2.5, 4.0)) {
            val rec = RbfSdfReconstruction2D(poly::sdf, -1.0, 1.0, -1.0, 1.0, 16, 16, bandCells = band, kernel = k)
            val rc = generateIsoContours({ x, y -> rec(x, y) }, -1.0, 1.0, -1.0, 1.0, 128, 128, 0.0)
            println("RBF-SDF-KERNEL $shapeName $name band=$band hausdorff=${"%.5f".format(hausdorff(rc, poly))}")
        }
    }
}
