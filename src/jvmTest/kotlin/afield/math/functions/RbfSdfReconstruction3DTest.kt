package afield.math.functions

import afield.geometry.mesh.TriMesh
import afield.geometry.mesh.boundsAround
import afield.geometry.mesh.marchingCubes
import afield.math.linalg.Vec3
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The 3D claim in `RbfSdfReconstruction.kt`: from the same coarse grid of distance samples, the
 * reconstruction polygonized by `marchingCubes` on a finer grid is closer to a sharp-edged solid
 * than `marchingCubes` on the samples.
 */
class RbfSdfReconstruction3DTest {

    private class Box(val c: DoubleArray, val e: DoubleArray) {
        fun sdf(x: Double, y: Double, z: Double): Double {
            val qx = abs(x - c[0]) - e[0]; val qy = abs(y - c[1]) - e[1]; val qz = abs(z - c[2]) - e[2]
            val outside = sqrt(max(qx, 0.0).let { it * it } + max(qy, 0.0).let { it * it } + max(qz, 0.0).let { it * it })
            return outside + min(max(qx, max(qy, qz)), 0.0)
        }

        /** Points on the six faces, `per` along each side. */
        fun surface(per: Int): List<DoubleArray> {
            val out = ArrayList<DoubleArray>()
            for (axis in 0..2) for (sign in listOf(-1.0, 1.0)) for (a in 0..per) for (b in 0..per) {
                val p = DoubleArray(3)
                val u = (axis + 1) % 3; val v = (axis + 2) % 3
                p[axis] = c[axis] + sign * e[axis]
                p[u] = c[u] - e[u] + 2 * e[u] * a / per
                p[v] = c[v] - e[v] + 2 * e[v] * b / per
                out += p
            }
            return out
        }
    }

    private class Shape(val name: String, val boxes: List<Box>) {
        fun sdf(x: Double, y: Double, z: Double) = boxes.minOf { it.sdf(x, y, z) }
        fun surface() = boxes.flatMap { it.surface(40) }.filter { abs(sdf(it[0], it[1], it[2])) < 1e-9 }
    }

    private val cube = Shape("cube", listOf(Box(doubleArrayOf(0.03, 0.04, -0.02), doubleArrayOf(0.55, 0.55, 0.55))))
    private val csg = Shape(
        "CSG of two boxes",
        listOf(
            Box(doubleArrayOf(-0.13, -0.21, 0.02), doubleArrayOf(0.62, 0.34, 0.43)),
            Box(doubleArrayOf(0.21, 0.17, -0.05), doubleArrayOf(0.31, 0.6, 0.36)),
        ),
    )

    private fun closest(p: DoubleArray, a: DoubleArray, b: DoubleArray, c: DoubleArray): Double {
        fun sub(u: DoubleArray, v: DoubleArray) = doubleArrayOf(u[0] - v[0], u[1] - v[1], u[2] - v[2])
        fun dot(u: DoubleArray, v: DoubleArray) = u[0] * v[0] + u[1] * v[1] + u[2] * v[2]
        fun dist(q: DoubleArray) = sqrt(dot(sub(p, q), sub(p, q)))
        fun along(o: DoubleArray, d: DoubleArray, t: Double) = doubleArrayOf(o[0] + d[0] * t, o[1] + d[1] * t, o[2] + d[2] * t)
        val ab = sub(b, a); val ac = sub(c, a); val ap = sub(p, a)
        val d1 = dot(ab, ap); val d2 = dot(ac, ap)
        if (d1 <= 0 && d2 <= 0) return dist(a)
        val bp = sub(p, b); val d3 = dot(ab, bp); val d4 = dot(ac, bp)
        if (d3 >= 0 && d4 <= d3) return dist(b)
        val vc = d1 * d4 - d3 * d2
        if (vc <= 0 && d1 >= 0 && d3 <= 0) return dist(along(a, ab, d1 / (d1 - d3)))
        val cp = sub(p, c); val d5 = dot(ab, cp); val d6 = dot(ac, cp)
        if (d6 >= 0 && d5 <= d6) return dist(c)
        val vb = d5 * d2 - d1 * d6
        if (vb <= 0 && d2 >= 0 && d6 <= 0) return dist(along(a, ac, d2 / (d2 - d6)))
        val va = d3 * d6 - d5 * d4
        if (va <= 0 && (d4 - d3) >= 0 && (d5 - d6) >= 0) return dist(along(b, sub(c, b), (d4 - d3) / ((d4 - d3) + (d5 - d6))))
        val denom = 1.0 / (va + vb + vc)
        val v = vb * denom; val w = vc * denom
        return dist(doubleArrayOf(a[0] + ab[0] * v + ac[0] * w, a[1] + ab[1] * v + ac[1] * w, a[2] + ab[2] * v + ac[2] * w))
    }

    /** Hausdorff and Chamfer (mean of the two mean one-sided distances) between a mesh and a shape. */
    private fun errors(mesh: TriMesh, shape: Shape): Pair<Double, Double> {
        val pos = mesh.positions
        fun vertex(i: Int) = doubleArrayOf(pos[3 * i].toDouble(), pos[3 * i + 1].toDouble(), pos[3 * i + 2].toDouble())
        val tris = (0 until mesh.indices.size / 3).map { t -> Triple(vertex(mesh.indices[3 * t]), vertex(mesh.indices[3 * t + 1]), vertex(mesh.indices[3 * t + 2])) }
        var forwardMax = 0.0; var forwardSum = 0.0; var forwardCount = 0
        for ((a, b, c) in tris) for ((u, v) in listOf(0.0 to 0.0, 1.0 to 0.0, 0.0 to 1.0, 1.0 / 3 to 1.0 / 3, 0.5 to 0.0, 0.5 to 0.5, 0.0 to 0.5)) {
            val p = DoubleArray(3) { a[it] + (b[it] - a[it]) * u + (c[it] - a[it]) * v }
            val d = abs(shape.sdf(p[0], p[1], p[2]))
            forwardMax = max(forwardMax, d); forwardSum += d; forwardCount++
        }
        // bucket triangles by the cells their bounding boxes touch, so the backward pass stays local
        val cell = 0.1
        fun key(x: Double, y: Double, z: Double) = Triple(Math.floor(x / cell).toInt(), Math.floor(y / cell).toInt(), Math.floor(z / cell).toInt())
        val buckets = HashMap<Triple<Int, Int, Int>, MutableList<Int>>()
        tris.forEachIndexed { t, (a, b, c) ->
            val lo = key(minOf(a[0], b[0], c[0]), minOf(a[1], b[1], c[1]), minOf(a[2], b[2], c[2]))
            val hi = key(maxOf(a[0], b[0], c[0]), maxOf(a[1], b[1], c[1]), maxOf(a[2], b[2], c[2]))
            for (i in lo.first..hi.first) for (j in lo.second..hi.second) for (k in lo.third..hi.third) buckets.getOrPut(Triple(i, j, k)) { mutableListOf() } += t
        }
        var backwardMax = 0.0; var backwardSum = 0.0
        val surface = shape.surface()
        for (p in surface) {
            val k = key(p[0], p[1], p[2])
            var best = Double.MAX_VALUE
            var ring = 1
            while (true) {
                for (i in -ring..ring) for (j in -ring..ring) for (l in -ring..ring)
                    for (t in buckets[Triple(k.first + i, k.second + j, k.third + l)] ?: continue) {
                        val (a, b, c) = tris[t]
                        best = min(best, closest(p, a, b, c))
                    }
                if (best <= (ring - 0.5) * cell || ring >= 6) break
                ring++
            }
            backwardMax = max(backwardMax, best); backwardSum += best
        }
        return max(forwardMax, backwardMax) to 0.5 * (forwardSum / forwardCount + backwardSum / surface.size)
    }

    private fun compare(shape: Shape, n: Int): Pair<Double, Double> {
        val field: (Vec3) -> Float = { p -> shape.sdf(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() }
        val bounds = boundsAround(Vec3(0f, 0f, 0f), 1.0)
        val coarse = marchingCubes(field, bounds, n, n, n, vertexNormals = false)
        val t0 = System.nanoTime()
        val rec = rbfSdfReconstruction3D(shape::sdf, 1.0, n)
        val fine = marchingCubes({ p -> rec(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() }, bounds, 4 * n, 4 * n, 4 * n, vertexNormals = false)
        val seconds = (System.nanoTime() - t0) / 1e9
        val (mh, mc) = errors(coarse, shape)
        val (rh, rc) = errors(fine, shape)
        println(
            "RBF-SDF-3D ${shape.name} n=$n cell=${"%.4f".format(2.0 / n)} marchingCubes hausdorff=${"%.5f".format(mh)} chamfer=${"%.5f".format(mc)}" +
                " rbf hausdorff=${"%.5f".format(rh)} chamfer=${"%.5f".format(rc)} implied=${rec.impliedPoints.size} samples=${rec.bandSamples.size} time=${"%.1f".format(seconds)}s",
        )
        return mh to rh
    }

    @Test
    fun cubeEdgesAreSharperThanMarchingCubes() {
        for (n in listOf(8, 12, 16)) {
            val (mc, rbf) = compare(cube, n)
            assertTrue(rbf < mc, "n=$n: rbf $rbf should beat marching cubes $mc")
        }
    }

    @Test
    fun csgEdgesAreSharperThanMarchingCubes() {
        for (n in listOf(8, 12, 16)) {
            val (mc, rbf) = compare(csg, n)
            assertTrue(rbf < mc, "n=$n: rbf $rbf should beat marching cubes $mc")
        }
    }

}
