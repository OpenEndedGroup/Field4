package afield.geometry.railcube

import java.math.BigInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Knot detection for a closed rail: the Alexander polynomial of the rail's centreline.
 *
 * The centreline is sampled through every block at its real proportions (a cube is 20 units, the
 * rail rides 8 above the block floor, curves have radius 30, 22 and 11). At the cross the two passes
 * meet, so the second pass is lifted a little one way and then the other, and the track counts as
 * knotted if either resolution is. The polygon is projected along a few generic directions; the
 * projection with fewest crossings gives the knot diagram. Fewer than three crossings is the unknot.
 * Otherwise the Alexander matrix (one row per crossing) minus a row and a column has determinant
 * Δ(t); it is evaluated exactly at `t = 2^(2n)` with Bareiss elimination over [BigInteger] and the
 * coefficients read back as balanced base-`2^(2n)` digits, so no floating point decides the answer.
 *
 * A non-unit Δ(t) proves a knot. Some knots have Δ(t) = 1, and those go undetected, as on the source
 * page.
 */
object RailKnot {

    /** What [analyse] found. [alexander] is lowest power first, sign-normalised, `[1]` for the unknot. */
    data class Result(val knotted: Boolean, val alexander: List<Long>, val crossings: Int)

    /** The rail centreline in rail units (20 per cube), with the cross's second pass lifted by [lift]. */
    fun centreline(layout: RailLayout, lift: Double = 0.0, samplesPerPiece: Int = 8): List<DoubleArray> {
        val out = ArrayList<DoubleArray>()
        for (p in layout.placed) {
            val raise = if (p.piece == RailPiece.X && p.index > 0) lift else 0.0
            val o = p.entry.orientation
            val h = o.heading; val l = o.left; val u = o.up
            val base = p.entry.position
            for (n in 0 until samplesPerPiece) {
                val t = n.toDouble() / samplesPerPiece
                val (f, side, up0) = local(p.piece, t)
                val up = up0 + raise * 2 * sin(PI * t)
                out += doubleArrayOf(
                    20.0 * base.x + f * h.x + side * l.x + up * u.x,
                    20.0 * base.y + f * h.y + side * l.y + up * u.y,
                    20.0 * base.z + f * h.z + side * l.z + up * u.z,
                )
            }
        }
        return out
    }

    /** Point `t` in 0..1 along a block's rail, as (forward, left, up) from the entrance cube's centre. */
    fun local(piece: RailPiece, t: Double): Triple<Double, Double, Double> {
        val a = t * PI / 2
        return when (piece) {
            RailPiece.S, RailPiece.X -> Triple(-10 + 20 * t, 0.0, 8.0)
            RailPiece.L -> Triple(-10 + 30 * sin(a), 30 - 30 * cos(a), 8.0)
            RailPiece.R -> Triple(-10 + 30 * sin(a), -30 + 30 * cos(a), 8.0)
            RailPiece.I -> Triple(-10 + 22 * sin(a), 0.0, 30 - 22 * cos(a))
            RailPiece.O -> {
                // 7 along the top, a quarter circle of radius 11 over the edge, 7 down the far face.
                val arc = 11 * PI / 2
                val s = t * (14 + arc)
                when {
                    s <= 7 -> Triple(-10 + s, 0.0, 8.0)
                    s <= 7 + arc -> ((s - 7) / 11).let { Triple(-3 + 11 * sin(it), 0.0, -3 + 11 * cos(it)) }
                    else -> Triple(8.0, 0.0, -3 - (s - 7 - arc))
                }
            }
        }
    }

    /** Knotted if either resolution of the cross is knotted. */
    fun analyse(layout: RailLayout): Result {
        val over = polygonKnot(corners(centreline(layout, 1.0)))
        if (over.knotted) return over
        return polygonKnot(corners(centreline(layout, -1.0)))
    }

    /** Drop samples that lie on a straight run, so long straights are one segment. */
    private fun corners(points: List<DoubleArray>): List<DoubleArray> = points.indices.filter { k ->
        val p = points[k]; val a = points[(k - 1 + points.size) % points.size]; val b = points[(k + 1) % points.size]
        val u = sub(p, a); val v = sub(b, p)
        val c = doubleArrayOf(u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0])
        c[0] * c[0] + c[1] * c[1] + c[2] * c[2] > 1e-16
    }.map { points[it] }

    private fun sub(a: DoubleArray, b: DoubleArray) = doubleArrayOf(a[0] - b[0], a[1] - b[1], a[2] - b[2])

    /** Generic viewing directions: none parallel to a cube axis or a face diagonal. */
    private val VIEWS = (0 until 16).map { k ->
        // A spiral over the sphere with irrational steps.
        val z = 1 - (2 * k + 1) / 16.0 * 0.93
        val r = sqrt(1 - z * z)
        val phi = k * 2.399963229728653 + 0.3141
        doubleArrayOf(r * cos(phi), r * sin(phi), z)
    }

    private class Crossing(val a: Int, val b: Int, val s: Double, val t: Double, val aOver: Boolean, val sign: Int)

    /** The diagram with fewest crossings over [VIEWS], then its Alexander polynomial. */
    fun polygonKnot(points: List<DoubleArray>): Result {
        var best: List<Crossing>? = null
        for (v in VIEWS) {
            val c = project(points, v) ?: continue
            if (best == null || c.size < best.size) best = c
            if (c.size < 3) break
        }
        val diagram = best ?: error("no generic projection of the rail polygon")
        if (diagram.size < 3) return Result(false, listOf(1), diagram.size)
        val poly = alexander(diagram)
        val knotted = poly.size > 1 || abs(poly[0]) != 1L
        return Result(knotted, poly, diagram.size)
    }

    /** Crossings of the closed polygon seen along [view], or null when the view is degenerate. */
    private fun project(points: List<DoubleArray>, view: DoubleArray): List<Crossing>? {
        val w = view
        val ref = if (abs(w[2]) < 0.8) doubleArrayOf(0.0, 0.0, 1.0) else doubleArrayOf(1.0, 0.0, 0.0)
        val u = normalise(cross(w, ref)); val v = cross(w, u)
        val n = points.size
        val px = DoubleArray(n); val py = DoubleArray(n); val pz = DoubleArray(n)
        for (k in 0 until n) {
            val p = points[k]
            px[k] = dot(p, u); py[k] = dot(p, v); pz[k] = dot(p, w)
        }
        val out = ArrayList<Crossing>()
        for (i in 0 until n) for (j in i + 2 until n) {
            if (i == 0 && j == n - 1) continue
            val i1 = (i + 1) % n; val j1 = (j + 1) % n
            val ax = px[i1] - px[i]; val ay = py[i1] - py[i]
            val bx = px[j1] - px[j]; val by = py[j1] - py[j]
            if (maxOf(px[i], px[i1]) < minOf(px[j], px[j1]) || maxOf(px[j], px[j1]) < minOf(px[i], px[i1]) ||
                maxOf(py[i], py[i1]) < minOf(py[j], py[j1]) || maxOf(py[j], py[j1]) < minOf(py[i], py[i1])
            ) continue
            val det = ax * by - ay * bx
            val dx = px[j] - px[i]; val dy = py[j] - py[i]
            if (abs(det) < 1e-10) {
                if (abs(dx * ay - dy * ax) < 1e-8) return null // overlapping in projection
                continue
            }
            val s = (dx * by - dy * bx) / det
            val t = (dx * ay - dy * ax) / det
            if (s < -1e-8 || s > 1 + 1e-8 || t < -1e-8 || t > 1 + 1e-8) continue
            if (s < 1e-8 || s > 1 - 1e-8 || t < 1e-8 || t > 1 - 1e-8) return null // through a vertex
            val depth = (pz[i] + s * (pz[i1] - pz[i])) - (pz[j] + t * (pz[j1] - pz[j]))
            if (abs(depth) < 1e-8) return null // a real intersection
            val aOver = depth > 0
            val signed = if (aOver) det else -det
            out += Crossing(i, j, s, t, aOver, if (signed > 0) 1 else -1)
        }
        return out
    }

    private fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
    private fun cross(a: DoubleArray, b: DoubleArray) =
        doubleArrayOf(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0])
    private fun normalise(a: DoubleArray): DoubleArray { val l = sqrt(dot(a, a)); return doubleArrayOf(a[0] / l, a[1] / l, a[2] / l) }

    /**
     * Δ(t) for a diagram. Walking the curve, each under-passage ends one arc and starts the next, so
     * the n under-passages number n arcs. At crossing c (under-passage number c), with over-arc k:
     * `(1 - t)` in column k, and `t`, `-1` (or `-1`, `t` for a negative crossing) in the incoming and
     * outgoing under-arc columns. Deleting the last row and column leaves Δ(t) up to ±t^m.
     */
    private fun alexander(crossings: List<Crossing>): List<Long> {
        val n = crossings.size
        data class Event(val at: Double, val crossing: Int, val over: Boolean)
        val events = crossings.flatMapIndexed { id, c ->
            listOf(Event(c.a + c.s, id, c.aOver), Event(c.b + c.t, id, !c.aOver))
        }.sortedBy { it.at }
        val underRow = IntArray(n); val overArc = IntArray(n)
        var arc = n - 1; var row = 0
        for (e in events) {
            if (e.over) overArc[e.crossing] = arc
            else { arc = (arc + 1) % n; underRow[e.crossing] = row++ }
        }
        // Coefficients are bounded by 4^(n-1); base 4^n leaves room for balanced digits.
        val bits = 2 * (n - 1) + 2
        val base = BigInteger.ONE.shiftLeft(bits)
        val m = n - 1
        val matrix = Array(m) { Array(m) { BigInteger.ZERO } }
        for (id in 0 until n) {
            val r = underRow[id]
            if (r >= m) continue
            val prev = (r + n - 1) % n
            fun add(col: Int, v: BigInteger) { if (col < m) matrix[r][col] = matrix[r][col] + v }
            add(overArc[id], BigInteger.ONE - base)
            if (crossings[id].sign > 0) { add(prev, base); add(r, BigInteger.ONE.negate()) }
            else { add(prev, BigInteger.ONE.negate()); add(r, base) }
        }
        val value = bareiss(matrix)
        check(value.signum() != 0) { "zero Alexander minor: the diagram is not a knot diagram" }
        // Balanced digits of the determinant are Δ's coefficients, lowest power first.
        val coefficients = ArrayList<Long>()
        var rest = value
        val half = base.shiftRight(1)
        while (rest.signum() != 0) {
            var d = rest.mod(base)
            if (d > half) d -= base
            coefficients += d.toLong()
            rest = (rest - d).divide(base)
        }
        val trimmed = coefficients.dropWhile { it == 0L }.dropLastWhile { it == 0L }
        return if (trimmed.last() < 0) trimmed.map { -it } else trimmed
    }

    /** Fraction-free Gaussian elimination: every division is exact. */
    private fun bareiss(input: Array<Array<BigInteger>>): BigInteger {
        val a = input.map { it.copyOf() }.toTypedArray()
        val n = a.size
        if (n == 0) return BigInteger.ONE
        var sign = 1
        var previous = BigInteger.ONE
        for (k in 0 until n - 1) {
            if (a[k][k].signum() == 0) {
                val swap = (k + 1 until n).firstOrNull { a[it][k].signum() != 0 } ?: return BigInteger.ZERO
                val tmp = a[k]; a[k] = a[swap]; a[swap] = tmp; sign = -sign
            }
            for (i in k + 1 until n) {
                for (j in k + 1 until n) a[i][j] = (a[k][k] * a[i][j] - a[i][k] * a[k][j]).divide(previous)
            }
            previous = a[k][k]
        }
        return if (sign > 0) a[n - 1][n - 1] else a[n - 1][n - 1].negate()
    }
}
