package afield.geometry.spatial

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The walls of a [PointConstraint] as line segments: the open border of a mesh, or the outline of a
 * drawn region. It answers the two questions a constraint has about its walls, the nearest point on
 * one and the [mirrors] near a point, through a grid over the segments.
 *
 * @param ends six doubles per segment, `ax, ay, az, bx, by, bz`.
 * @param across three doubles per segment: a unit vector perpendicular to it and lying in the
 *   surface, the mirror's normal for a point that is exactly on the wall. Either sign will do.
 */
internal class WallSegments(private val ends: DoubleArray, private val across: DoubleArray) {
    /** How many segments there are. */
    val count = ends.size / 6

    private val cell: Double
    private val grid = HashMap<Long, IntArray>()
    private val low = DoubleArray(3) { Double.MAX_VALUE }
    private val high = DoubleArray(3) { -Double.MAX_VALUE }

    // Which query last visited each segment, so one spanning several cells is looked at once.
    private val seen = IntArray(count)
    private var query = 0

    init {
        for (i in ends.indices) {
            low[i % 3] = min(low[i % 3], ends[i])
            high[i % 3] = max(high[i % 3], ends[i])
        }
        var length = 0.0
        for (s in 0 until count) length += length(s)
        val diagonal = if (count == 0) 1.0 else (0..2).maxOf { high[it] - low[it] }
        cell = max(max(diagonal / 64, 2 * length / max(1, count)), 1e-9)
        val lists = HashMap<Long, MutableList<Int>>()
        for (s in 0 until count) {
            // Every cell the segment passes through: stepping it by half a cell cannot skip more
            // than a corner, and the queries search one extra cell all round.
            val steps = (length(s) / (0.5 * cell)).toInt() + 1
            var last = Long.MIN_VALUE
            for (k in 0..steps) {
                val u = k.toDouble() / steps
                val key = key(at(s, 0, u), at(s, 1, u), at(s, 2, u))
                if (key == last) continue
                last = key
                val list = lists.getOrPut(key) { ArrayList() }
                if (list.lastOrNull() != s) list.add(s)
            }
        }
        for ((k, v) in lists) grid[k] = v.toIntArray()
    }

    private fun length(s: Int): Double {
        val dx = ends[6 * s + 3] - ends[6 * s]
        val dy = ends[6 * s + 4] - ends[6 * s + 1]
        val dz = ends[6 * s + 5] - ends[6 * s + 2]
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    private fun at(s: Int, axis: Int, u: Double) = ends[6 * s + axis] + u * (ends[6 * s + 3 + axis] - ends[6 * s + axis])

    private fun cellOf(v: Double) = floor(v / cell).toInt()

    private fun key(i: Int, j: Int, k: Int): Long =
        ((i + 0x100000).toLong() shl 42) or ((j + 0x100000).toLong() shl 21) or (k + 0x100000).toLong()

    private fun key(x: Double, y: Double, z: Double) = key(cellOf(x), cellOf(y), cellOf(z))

    /** Every segment that may come within [reach] of the point, once each. */
    private inline fun forNear(x: Double, y: Double, z: Double, reach: Double, block: (Int) -> Unit) {
        // Nothing beyond the walls' own bounds, so a flat outline is searched in one layer.
        val i0 = cellOf(max(x - reach, low[0])) - 1
        val i1 = cellOf(min(x + reach, high[0])) + 1
        val j0 = cellOf(max(y - reach, low[1])) - 1
        val j1 = cellOf(min(y + reach, high[1])) + 1
        val k0 = cellOf(max(z - reach, low[2])) - 1
        val k1 = cellOf(min(z + reach, high[2])) + 1
        query++
        for (i in i0..i1) for (j in j0..j1) for (k in k0..k1) {
            val list = grid[key(i, j, k)] ?: continue
            for (s in list) {
                if (seen[s] == query) continue
                seen[s] = query
                block(s)
            }
        }
    }

    /** The parameter along segment [s] of its nearest point to `(x, y, z)`, unclamped. */
    private fun foot(s: Int, x: Double, y: Double, z: Double): Double {
        val dx = ends[6 * s + 3] - ends[6 * s]
        val dy = ends[6 * s + 4] - ends[6 * s + 1]
        val dz = ends[6 * s + 5] - ends[6 * s + 2]
        val l2 = dx * dx + dy * dy + dz * dz
        if (l2 < 1e-300) return 0.0
        return ((x - ends[6 * s]) * dx + (y - ends[6 * s + 1]) * dy + (z - ends[6 * s + 2]) * dz) / l2
    }

    /** The nearest point on any wall, into [out]; the search widens from [reach] until it finds one. False with no walls. */
    fun nearest(x: Double, y: Double, z: Double, reach: Double, out: DoubleArray): Boolean {
        if (count == 0) return false
        var r = max(reach, cell)
        while (true) {
            var best = Double.MAX_VALUE
            forNear(x, y, z, r) { s ->
                val u = foot(s, x, y, z).coerceIn(0.0, 1.0)
                val px = at(s, 0, u)
                val py = at(s, 1, u)
                val pz = at(s, 2, u)
                val d = (px - x) * (px - x) + (py - y) * (py - y) + (pz - z) * (pz - z)
                if (d < best) {
                    best = d
                    out[0] = px
                    out[1] = py
                    out[2] = pz
                }
            }
            // Only a hit inside the searched radius is certain to be the nearest.
            if (best <= r * r) return true
            r *= 2
        }
    }

    private val candidate = DoubleArray(5 * MAX_CANDIDATES)

    /**
     * The mirror planes within [reach] of a point, in [PointConstraint.mirrors]' format. A wall
     * counts where its distance to the point is a local minimum: the foot of a perpendicular onto a
     * segment, or a corner that is nearer than both segments it joins. Of two whose normals are
     * within 45 degrees only the nearer is kept, so a finely flattened curve is one wall and a
     * square corner is two.
     */
    fun mirrors(x: Double, y: Double, z: Double, reach: Double, out: DoubleArray): Int {
        if (count == 0) return 0
        var n = 0
        forNear(x, y, z, reach) { s ->
            val u = foot(s, x, y, z)
            val c = u.coerceIn(0.0, 1.0)
            val dx = at(s, 0, c) - x
            val dy = at(s, 1, c) - y
            val dz = at(s, 2, c) - z
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d < reach && n < MAX_CANDIDATES && (u == c || isCorner(s, if (u < 0) 0 else 1, x, y, z))) {
                val on = d < 1e-6 * reach
                candidate[5 * n] = d
                candidate[5 * n + 1] = if (on) across[3 * s] else dx / d
                candidate[5 * n + 2] = if (on) across[3 * s + 1] else dy / d
                candidate[5 * n + 3] = if (on) across[3 * s + 2] else dz / d
                candidate[5 * n + 4] = candidate[5 * n + 1] * at(s, 0, c) + candidate[5 * n + 2] * at(s, 1, c) + candidate[5 * n + 3] * at(s, 2, c)
                n++
            }
        }
        var kept = 0
        while (kept < PointConstraint.MAX_MIRRORS) {
            var best = -1
            for (i in 0 until n) {
                if (candidate[5 * i] == Double.MAX_VALUE) continue
                if (best < 0 || candidate[5 * i] < candidate[5 * best]) best = i
            }
            if (best < 0) break
            val nx = candidate[5 * best + 1]
            val ny = candidate[5 * best + 2]
            val nz = candidate[5 * best + 3]
            out[4 * kept] = nx
            out[4 * kept + 1] = ny
            out[4 * kept + 2] = nz
            out[4 * kept + 3] = candidate[5 * best + 4]
            kept++
            for (i in 0 until n) {
                val dot = nx * candidate[5 * i + 1] + ny * candidate[5 * i + 2] + nz * candidate[5 * i + 3]
                // On the wall itself the sign of a normal is arbitrary, so there -n is the same wall.
                val same = if (min(candidate[5 * i], candidate[5 * best]) < 1e-6 * reach) abs(dot) else dot
                if (i == best || same > SAME_WALL) candidate[5 * i] = Double.MAX_VALUE
            }
        }
        return kept
    }

    /** True when the end [end] of segment [s] is nearer the point than anything else on the walls meeting there. */
    private fun isCorner(s: Int, end: Int, x: Double, y: Double, z: Double): Boolean {
        val px = at(s, 0, end.toDouble())
        val py = at(s, 1, end.toDouble())
        val pz = at(s, 2, end.toDouble())
        val list = grid[key(px, py, pz)] ?: return true
        for (o in list) {
            if (o == s) continue
            for (e in 0..1) {
                val same = abs(at(o, 0, e.toDouble()) - px) + abs(at(o, 1, e.toDouble()) - py) + abs(at(o, 2, e.toDouble()) - pz) < 1e-9 * cell
                if (!same) continue
                val u = foot(o, x, y, z)
                if (if (e == 0) u > 0 else u < 1) return false
            }
        }
        return true
    }

    private companion object {
        const val MAX_CANDIDATES = 64
        const val SAME_WALL = 0.7
    }
}
