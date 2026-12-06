package afield.math.functions

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.math.min
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The edge wobble of [RbfSdfReconstruction2D] / [RbfSdfReconstruction3D], measured as `|field|` at points
 * of the true boundary at least one cell from every corner (or, in 3D, from every edge), with the
 * tangent-line snap off (`flatTolerance = 0`, the 2026-12-05 behaviour) and on (the default).
 * Measured numbers are in `dev_docs/geometry/RBF_SDF_CORNERS.md`.
 */
class RbfSdfEdgeErrorTest {
    private class Shape(val name: String, val sdf: (Double, Double) -> Double, val edgePoints: List<DoubleArray>, val corners: List<DoubleArray>)

    private fun polygon(name: String, xs: DoubleArray, ys: DoubleArray): Shape {
        val n = xs.size
        val f = { x: Double, y: Double ->
            var best = Double.MAX_VALUE; var inside = false
            for (i in 0 until n) {
                val j = (i + 1) % n
                val ex = xs[j] - xs[i]; val ey = ys[j] - ys[i]
                val t = (((x - xs[i]) * ex + (y - ys[i]) * ey) / (ex * ex + ey * ey)).coerceIn(0.0, 1.0)
                best = min(best, hypot(x - xs[i] - t * ex, y - ys[i] - t * ey))
                if ((ys[i] > y) != (ys[j] > y) && x < xs[i] + (y - ys[i]) / (ys[j] - ys[i]) * ex) inside = !inside
            }
            if (inside) -best else best
        }
        val pts = (0 until n).flatMap { i -> val j = (i + 1) % n; List(400) { k -> val t = k / 400.0; doubleArrayOf(xs[i] + t * (xs[j] - xs[i]), ys[i] + t * (ys[j] - ys[i])) } }
        return Shape(name, f, pts, (0 until n).map { doubleArrayOf(xs[it], ys[it]) })
    }

    private val shapes: List<Shape> by lazy {
        val star = DoubleArray(10) { k -> val r = if (k % 2 == 0) 0.8 else 0.42; r * cos(PI / 2 + k * PI / 5 + 0.05) + 0.03 } to
            DoubleArray(10) { k -> val r = if (k % 2 == 0) 0.8 else 0.42; r * sin(PI / 2 + k * PI / 5 + 0.05) - 0.02 }
        fun sq(cx: Double, cy: Double, h: Double, a: Double): Pair<DoubleArray, DoubleArray> {
            val l = listOf(-1.0 to -1.0, 1.0 to -1.0, 1.0 to 1.0, -1.0 to 1.0)
            return DoubleArray(4) { cx + h * (l[it].first * cos(a) - l[it].second * sin(a)) } to DoubleArray(4) { cy + h * (l[it].first * sin(a) + l[it].second * cos(a)) }
        }
        val a = polygon("a", sq(-0.22, -0.17, 0.42, 0.0).first, sq(-0.22, -0.17, 0.42, 0.0).second)
        val b = polygon("b", sq(0.27, 0.21, 0.38, PI / 7).first, sq(0.27, 0.21, 0.38, PI / 7).second)
        val uf = { x: Double, y: Double -> min(a.sdf(x, y), b.sdf(x, y)) }
        val upts = (a.edgePoints + b.edgePoints).filter { abs(uf(it[0], it[1])) < 1e-9 }
        // concave corners: points on both outlines
        val ucorners = a.corners + b.corners + upts.filter { abs(a.sdf(it[0], it[1])) < 2e-3 && abs(b.sdf(it[0], it[1])) < 2e-3 }
        listOf(
            polygon("square", doubleArrayOf(-0.53, 0.61, 0.61, -0.53), doubleArrayOf(-0.47, -0.47, 0.57, 0.57)),
            polygon("rectangle", doubleArrayOf(-0.53, 0.61, 0.61, -0.53), doubleArrayOf(-0.47, -0.47, 0.57, 0.57).map { it * 0.6 + 0.02 }.toDoubleArray()),
            polygon("star", star.first, star.second),
            Shape("union", uf, upts, ucorners),
        )
    }

    /** Max and mean `|field|` on true boundary points at least one cell from every corner. */
    private fun edgeError(shape: Shape, f: (Double, Double) -> Double, cell: Double): Pair<Double, Double> {
        val e = shape.edgePoints.filter { p -> shape.corners.all { hypot(p[0] - it[0], p[1] - it[1]) > cell } }.map { abs(f(it[0], it[1])) }
        return e.max() to e.average()
    }

    @Test
    fun snapNeverRaisesEdgeErrorIn2D() {
        for (n in listOf(10, 16, 24, 32)) for (s in shapes) {
            val cell = 2.0 / n
            val before = RbfSdfReconstruction2D(s.sdf, -1.0, 1.0, -1.0, 1.0, n, n, flatTolerance = 0.0)
            val after = rbfSdfReconstruction2D(s.sdf, 1.0, n)
            val (bm, ba) = edgeError(s, { x, y -> before(x, y) }, cell)
            val (am, aa) = edgeError(s, { x, y -> after(x, y) }, cell)
            val (gm, ga) = edgeError(s, { x, y -> after.bilinear(x, y) }, cell)
            println("RBF-SDF-EDGE ${s.name} n=$n bilinear max=${"%.5f".format(gm)} mean=${"%.6f".format(ga)} before max=${"%.5f".format(bm)} mean=${"%.6f".format(ba)} after max=${"%.5f".format(am)} mean=${"%.6f".format(aa)}")
            assertTrue(am <= bm * 1.02 + 1e-6, "${s.name} n=$n: max edge error rose from $bm to $am")
            assertTrue(aa <= ba * 1.05 + 1e-6, "${s.name} n=$n: mean edge error rose from $ba to $aa")
            PINNED_MEAN[s.name to n]?.let { assertTrue(aa <= it, "${s.name} n=$n: mean edge error $aa above the pinned $it") }
        }
    }

    /** Where the wobble lives: max `|field|` on the rectangle's edges binned by distance to the nearest corner, in cells. */
    @Test
    fun wobbleByDistanceFromCorner() {
        val s = shapes[1]
        val n = 16
        val cell = 2.0 / n
        val before = RbfSdfReconstruction2D(s.sdf, -1.0, 1.0, -1.0, 1.0, n, n, flatTolerance = 0.0)
        val after = rbfSdfReconstruction2D(s.sdf, 1.0, n)
        for (bin in 0 until 8) {
            val pts = s.edgePoints.filter { p -> val d = s.corners.minOf { hypot(p[0] - it[0], p[1] - it[1]) } / cell; d >= bin * 0.5 && d < (bin + 1) * 0.5 }
            if (pts.isEmpty()) continue
            println("RBF-SDF-EDGE-BIN ${bin * 0.5}..${(bin + 1) * 0.5} cells before=${"%.5f".format(pts.maxOf { abs(before(it[0], it[1])) })} after=${"%.5f".format(pts.maxOf { abs(after(it[0], it[1])) })}")
        }
    }

    private fun box(c: DoubleArray, e: DoubleArray) = { x: Double, y: Double, z: Double ->
        val qx = abs(x - c[0]) - e[0]; val qy = abs(y - c[1]) - e[1]; val qz = abs(z - c[2]) - e[2]
        sqrt(max(qx, 0.0).let { it * it } + max(qy, 0.0).let { it * it } + max(qz, 0.0).let { it * it }) + min(max(qx, max(qy, qz)), 0.0)
    }

    /** Points on a box's faces at least [margin] from every one of its edges. */
    private fun faceInterior(c: DoubleArray, e: DoubleArray, margin: Double, per: Int = 30): List<DoubleArray> {
        val out = ArrayList<DoubleArray>()
        for (axis in 0..2) for (sign in listOf(-1.0, 1.0)) for (a in 0..per) for (b in 0..per) {
            val u = (axis + 1) % 3; val v = (axis + 2) % 3
            val p = DoubleArray(3)
            p[axis] = c[axis] + sign * e[axis]
            p[u] = c[u] - e[u] + 2 * e[u] * a / per
            p[v] = c[v] - e[v] + 2 * e[v] * b / per
            if (abs(p[u] - c[u]) <= e[u] - margin && abs(p[v] - c[v]) <= e[v] - margin) out += p
        }
        return out
    }

    @Test
    fun snapNeverRaisesFaceErrorIn3D() {
        val cc = doubleArrayOf(0.03, 0.04, -0.02); val ce = doubleArrayOf(0.55, 0.55, 0.55)
        val b1c = doubleArrayOf(-0.13, -0.21, 0.02); val b1e = doubleArrayOf(0.62, 0.34, 0.43)
        val b2c = doubleArrayOf(0.21, 0.17, -0.05); val b2e = doubleArrayOf(0.31, 0.6, 0.36)
        val cube = box(cc, ce)
        val b1 = box(b1c, b1e); val b2 = box(b2c, b2e)
        val csg = { x: Double, y: Double, z: Double -> min(b1(x, y, z), b2(x, y, z)) }
        for (n in listOf(10, 12)) {
            val cell = 2.0 / n
            val cases = listOf(
                Triple("cube", cube, faceInterior(cc, ce, cell)),
                Triple("csg", csg, (faceInterior(b1c, b1e, cell) + faceInterior(b2c, b2e, cell)).filter { abs(csg(it[0], it[1], it[2])) < 1e-9 && abs(b1(it[0], it[1], it[2]) - b2(it[0], it[1], it[2])) > cell }),
            )
            for ((name, f, pts) in cases) {
                val before = RbfSdfReconstruction3D(f, -1.0, 1.0, n, flatTolerance = 0.0)
                val after = rbfSdfReconstruction3D(f, 1.0, n)
                val eb = pts.map { abs(before(it[0], it[1], it[2])) }
                val ea = pts.map { abs(after(it[0], it[1], it[2])) }
                println("RBF-SDF-FACE $name n=$n points=${pts.size} before max=${"%.5f".format(eb.max())} mean=${"%.6f".format(eb.average())} after max=${"%.5f".format(ea.max())} mean=${"%.6f".format(ea.average())}")
                assertTrue(ea.max() <= eb.max() * 1.02 + 1e-6, "$name n=$n: max face error rose from ${eb.max()} to ${ea.max()}")
                assertTrue(ea.average() <= eb.average() * 1.05 + 1e-6, "$name n=$n: mean face error rose")
            }
        }
    }

    companion object {
        /** Mean edge error with the snap on, measured 2026-12-06 and rounded up; a regression above these fails. */
        val PINNED_MEAN: Map<Pair<String, Int>, Double> = mapOf(
            ("square" to 10) to 0.000695,
            ("rectangle" to 10) to 0.001486,
            ("star" to 10) to 0.002807,
            ("union" to 10) to 0.000749,
            ("square" to 16) to 0.000308,
            ("rectangle" to 16) to 0.000437,
            ("star" to 16) to 0.000616,
            ("union" to 16) to 0.000980,
            ("square" to 24) to 0.000085,
            ("rectangle" to 24) to 0.000102,
            ("star" to 24) to 0.000148,
            ("union" to 24) to 0.000133,
            ("square" to 32) to 0.000060,
            ("rectangle" to 32) to 0.000060,
            ("star" to 32) to 0.000101,
            ("union" to 32) to 0.000070,
        )
    }
}
