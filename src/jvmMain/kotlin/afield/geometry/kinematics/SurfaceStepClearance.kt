package afield.geometry.kinematics

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Bounds a linear step of an initially embedded triangle mesh. The closest points of two
 * disjoint features cannot approach faster than the largest relative vertex displacement.
 * First contact is a vertex/face or edge/edge event. Features that already share vertices
 * are omitted, while the opposite features of adjacent faces are still checked.
 */
internal class SurfaceStepClearance(positions: DoubleArray, private val indices: IntArray) {
    private val tree = TriangleTree(positions, indices)
    private val boxes = DoubleArray(tree.nodeCount * 6)
    private val aPoints = DoubleArray(9)
    private val bPoints = DoubleArray(9)
    private val closestA = DoubleArray(3)
    private val closestB = DoubleArray(3)

    private val swept = DoubleArray(indices.size * 2)

    fun fraction(positions: DoubleArray, delta: DoubleArray, local: DoubleArray? = null): Double {
        val margin = 2e-6
        for (face in indices.indices step 3) for (axis in 0..2) {
            val a = indices[face] * 3 + axis
            val b = indices[face + 1] * 3 + axis
            val c = indices[face + 2] * 3 + axis
            swept[face * 2 + axis] = minOf(
                minOf(positions[a], positions[b], positions[c]),
                minOf(positions[a] + delta[a], positions[b] + delta[b], positions[c] + delta[c]),
            )
            swept[face * 2 + 3 + axis] = maxOf(
                maxOf(positions[a], positions[b], positions[c]),
                maxOf(positions[a] + delta[a], positions[b] + delta[b], positions[c] + delta[c]),
            )
        }
        // Refit with the actual swept extents of each subtree.
        for (node in tree.nodeCount - 1 downTo 0) {
            val offset = node * 6
            if (tree.isLeaf(node)) {
                val begin = tree.first(node)
                val end = begin + tree.count(node)
                for (axis in 0..2) {
                    var low = Double.POSITIVE_INFINITY
                    var high = Double.NEGATIVE_INFINITY
                    for (i in begin until end) {
                        val face = tree.order[i] * 6
                        low = minOf(low, swept[face + axis])
                        high = maxOf(high, swept[face + axis + 3])
                    }
                    boxes[offset + axis] = low
                    boxes[offset + axis + 3] = high
                }
            } else {
                val left = tree.left(node) * 6
                val right = tree.right(node) * 6
                for (axis in 0..2) {
                    boxes[offset + axis] = minOf(boxes[left + axis], boxes[right + axis])
                    boxes[offset + axis + 3] = maxOf(boxes[left + axis + 3], boxes[right + axis + 3])
                }
            }
        }
        var safe = 1.0

        fun restrict(gap: Double, travel: Double, a: Int, b: Int, c: Int, d: Int = -1) {
            if (travel == 0.0) return
            val allowed = 0.8 * gap.coerceAtLeast(0.0) / travel
            safe = min(safe, allowed)
            if (local != null && allowed < 1.0) {
                local[a] = min(local[a], allowed)
                local[b] = min(local[b], allowed)
                local[c] = min(local[c], allowed)
                if (d >= 0) local[d] = min(local[d], allowed)
            }
        }
        for (a in 0 until indices.size / 3) {
            val start = a * 3
            for (i in 0..2) positions.copyInto(aPoints, i * 3, indices[start + i] * 3, indices[start + i] * 3 + 3)

            val first = difference(aPoints, 1, 0)
            val second = difference(aPoints, 2, 0)
            val changeA = difference(delta, indices[start + 1], indices[start])
            val changeB = difference(delta, indices[start + 2], indices[start])
            // The normal is quadratic in time: n(t) = n0 + t·m + t²·k. Its component along n0
            // must keep a tenth of |n0|², so the triangle can never pass through zero area.
            val n0 = cross(first, second)
            val m = cross(first, changeB).also { val other = cross(changeA, second); for (i in 0..2) it[i] += other[i] }
            val k = cross(changeA, changeB)
            val quadratic = k[0] * n0[0] + k[1] * n0[1] + k[2] * n0[2]
            val linear = m[0] * n0[0] + m[1] * n0[1] + m[2] * n0[2]
            val constant = 0.9 * (n0[0] * n0[0] + n0[1] * n0[1] + n0[2] * n0[2])
            val flip = firstPositiveRoot(quadratic, linear, constant)
            if (flip < 1.25) restrict(flip, 1.0, indices[start], indices[start + 1], indices[start + 2])

            fun compare(b: Int) {
                val other = b * 3
                for (axis in 0..2) {
                    if (swept[start * 2 + axis] > swept[other * 2 + 3 + axis] + margin ||
                        swept[other * 2 + axis] > swept[start * 2 + 3 + axis] + margin
                    ) return
                }
                for (i in 0..2) positions.copyInto(bPoints, i * 3, indices[other + i] * 3, indices[other + i] * 3 + 3)
                fun vertexFace(vertex: Int, triangle: Int, points: DoubleArray) {
                    if ((0..2).any { indices[triangle + it] == vertex }) return
                    val travel = (0..2).maxOf { squaredDifference(delta, vertex, indices[triangle + it]) }
                    if (travel == 0.0) return
                    val v = vertex * 3
                    val gap = sqrt(TriangleQuery.pointTriangle(positions[v], positions[v + 1], positions[v + 2], points, closestA))
                    restrict(gap - margin, sqrt(travel), vertex, indices[triangle], indices[triangle + 1], indices[triangle + 2])
                }
                for (i in 0..2) {
                    vertexFace(indices[start + i], other, bPoints)
                    vertexFace(indices[other + i], start, aPoints)
                }
                for (i in 0..2) for (j in 0..2) {
                    val ni = (i + 1) % 3
                    val nj = (j + 1) % 3
                    val u = indices[start + i]
                    val v = indices[start + ni]
                    val w = indices[other + j]
                    val x = indices[other + nj]
                    if (u == w || u == x || v == w || v == x) continue
                    val travel = maxOf(
                        squaredDifference(delta, u, w), squaredDifference(delta, u, x),
                        squaredDifference(delta, v, w), squaredDifference(delta, v, x),
                    )
                    if (travel == 0.0) continue
                    val gap = sqrt(TriangleQuery.segmentSegment(aPoints, i, ni, bPoints, j, nj, closestA, closestB))
                    restrict(gap - margin, sqrt(travel), u, v, w, x)
                }
            }

            fun visit(node: Int) {
                val box = node * 6
                for (axis in 0..2) {
                    val low = swept[start * 2 + axis]
                    val high = swept[start * 2 + 3 + axis]
                    if (boxes[box + axis] > high + margin ||
                        boxes[box + axis + 3] < low - margin
                    ) return
                }
                if (tree.isLeaf(node)) {
                    val begin = tree.first(node)
                    for (i in begin until begin + tree.count(node)) {
                        val b = tree.order[i]
                        if (b > a) compare(b)
                    }
                } else {
                    visit(tree.left(node))
                    visit(tree.right(node))
                }
            }
            visit(0)
        }
        return safe
    }

    /** Smallest t > 0 with a·t² + b·t + c = 0 for c > 0, or infinity when there is none. */
    private fun firstPositiveRoot(a: Double, b: Double, c: Double): Double {
        if (abs(a) < 1e-300) return if (b < 0.0) -c / b else Double.POSITIVE_INFINITY
        val discriminant = b * b - 4.0 * a * c
        if (discriminant < 0.0) return Double.POSITIVE_INFINITY
        val root = sqrt(discriminant)
        val small = (-b - root) / (2.0 * a)
        val large = (-b + root) / (2.0 * a)
        return listOf(small, large).filter { it > 0.0 }.minOrNull() ?: Double.POSITIVE_INFINITY
    }

    private fun squaredDifference(values: DoubleArray, a: Int, b: Int): Double =
        (0..2).sumOf { axis ->
            val difference = values[a * 3 + axis] - values[b * 3 + axis]
            difference * difference
        }

    private fun difference(values: DoubleArray, a: Int, b: Int) =
        DoubleArray(3) { axis -> values[a * 3 + axis] - values[b * 3 + axis] }

    private fun cross(a: DoubleArray, b: DoubleArray) = doubleArrayOf(
        a[1] * b[2] - a[2] * b[1],
        a[2] * b[0] - a[0] * b[2],
        a[0] * b[1] - a[1] * b[0],
    )

}
