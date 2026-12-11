package afield.math.functions

import afield.geometry.mesh.boundsAround
import afield.geometry.mesh.marchingCubes
import afield.geometry.path.generateIsoContours
import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Unions of two overlapping, rotated squares and cubes: shapes with concave corners and edges where
 * the two meet, as well as convex ones. Prints overall Hausdorff and the error in the concave zone
 * (true boundary points within [ZONE] of both shapes' surfaces) for marching squares / cubes and for
 * the RBF reconstruction, and asserts only the overall comparison.
 */
class RbfSdfUnionTest {

    /** A square or cube of half-size [half] at [c], turned [angle] radians about z. */
    private class Block(val c: DoubleArray, val half: Double, val angle: Double) {
        fun local(p: DoubleArray): DoubleArray {
            val x = p[0] - c[0]; val y = p[1] - c[1]
            val cs = cos(-angle); val sn = sin(-angle)
            return doubleArrayOf(cs * x - sn * y, sn * x + cs * y, if (p.size > 2) p[2] - c[2] else 0.0)
        }

        fun sdf(p: DoubleArray, dims: Int): Double {
            val l = local(p)
            val q = DoubleArray(dims) { abs(l[it]) - half }
            val outside = sqrt(q.sumOf { max(it, 0.0).let { v -> v * v } })
            return outside + min(q.max(), 0.0)
        }

        fun world(l: DoubleArray): DoubleArray {
            val cs = cos(angle); val sn = sin(angle)
            val out = doubleArrayOf(c[0] + cs * l[0] - sn * l[1], c[1] + sn * l[0] + cs * l[1])
            return if (l.size > 2) out + (c[2] + l[2]) else out
        }

        fun boundary2D(per: Int) = (0 until 4 * per).map { k ->
            val t = -half + 2 * half * (k % per) / per
            world(when (k / per) { 0 -> doubleArrayOf(t, -half); 1 -> doubleArrayOf(half, t); 2 -> doubleArrayOf(-t, half); else -> doubleArrayOf(-half, -t) })
        }

        fun surface3D(per: Int): List<DoubleArray> {
            val out = ArrayList<DoubleArray>()
            for (axis in 0..2) for (side in listOf(-1.0, 1.0)) for (a in 0..per) for (b in 0..per) {
                val l = DoubleArray(3)
                l[axis] = side * half
                l[(axis + 1) % 3] = -half + 2 * half * a / per
                l[(axis + 2) % 3] = -half + 2 * half * b / per
                out += world(l)
            }
            return out
        }
    }

    private val a2 = Block(doubleArrayOf(-0.22, -0.17), 0.42, 0.0)
    private val b2 = Block(doubleArrayOf(0.27, 0.21), 0.38, PI / 7)
    private fun union2(x: Double, y: Double) = min(a2.sdf(doubleArrayOf(x, y), 2), b2.sdf(doubleArrayOf(x, y), 2))

    private val a3 = Block(doubleArrayOf(-0.2, -0.16, -0.08), 0.4, 0.0)
    private val b3 = Block(doubleArrayOf(0.24, 0.2, 0.12), 0.36, PI / 7)
    private fun union3(x: Double, y: Double, z: Double) = min(a3.sdf(doubleArrayOf(x, y, z), 3), b3.sdf(doubleArrayOf(x, y, z), 3))

    private fun onUnion(points: List<DoubleArray>, sdf: (DoubleArray) -> Double) = points.filter { abs(sdf(it)) < 1e-7 }

    private fun concave(points: List<DoubleArray>, a: Block, b: Block, dims: Int) =
        points.filter { abs(a.sdf(it, dims)) < ZONE && abs(b.sdf(it, dims)) < ZONE }

    private fun backward2(contours: List<List<Vec2>>, points: List<DoubleArray>): Double {
        val segs = contours.flatMap { c -> c.indices.map { k -> c[k] to c[(k + 1) % c.size] } }
        return points.maxOf { p ->
            segs.minOf { (a, b) ->
                val ex = (b.x - a.x).toDouble(); val ey = (b.y - a.y).toDouble()
                val l = ex * ex + ey * ey
                val t = if (l == 0.0) 0.0 else (((p[0] - a.x) * ex + (p[1] - a.y) * ey) / l).coerceIn(0.0, 1.0)
                val dx = p[0] - a.x - t * ex; val dy = p[1] - a.y - t * ey
                sqrt(dx * dx + dy * dy)
            }
        }
    }

    @Test
    fun twoSquares() {
        val boundary = onUnion(a2.boundary2D(300) + b2.boundary2D(300)) { union2(it[0], it[1]) }
        val zone = concave(boundary, a2, b2, 2)
        val vecs = boundary.map { Vec2(it[0].toFloat(), it[1].toFloat()) }
        for (n in listOf(10, 16, 24, 32)) {
            val ms = generateIsoContours(::union2, -1.0, 1.0, -1.0, 1.0, n, n, 0.0)
            val rec = rbfSdfReconstruction2D(::union2, 1.0, n)
            val rc = generateIsoContours({ x, y -> rec(x, y) }, -1.0, 1.0, -1.0, 1.0, 8 * n, 8 * n, 0.0)
            val hm = SdfReconstructionError.hausdorff2D(ms, ::union2, vecs)
            val hr = SdfReconstructionError.hausdorff2D(rc, ::union2, vecs)
            println(
                "RBF-SDF-UNION2 n=$n hausdorff MS=${"%.5f".format(hm)} RBF=${"%.5f".format(hr)}" +
                    " concave-zone MS=${"%.5f".format(backward2(ms, zone))} RBF=${"%.5f".format(backward2(rc, zone))} zonePoints=${zone.size}",
            )
            assertTrue(hr < hm, "n=$n: rbf $hr should beat marching squares $hm overall")
        }
    }

    @Test
    fun twoCubes() {
        val surface = onUnion(a3.surface3D(36) + b3.surface3D(36)) { union3(it[0], it[1], it[2]) }
        val zone = concave(surface, a3, b3, 3)
        val bounds = boundsAround(Vec3(0f, 0f, 0f), 1.0)
        for (n in listOf(10, 16)) {
            val mc = marchingCubes({ p -> union3(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() }, bounds, n, n, n, vertexNormals = false)
            val rec = rbfSdfReconstruction3D(::union3, 1.0, n)
            val fine = marchingCubes({ p -> rec(p.x.toDouble(), p.y.toDouble(), p.z.toDouble()).toFloat() }, bounds, 4 * n, 4 * n, 4 * n, vertexNormals = false)
            val (hm, cm) = SdfReconstructionError.mesh(mc, ::union3, surface)
            val (hr, cr) = SdfReconstructionError.mesh(fine, ::union3, surface)
            val (zm, _) = SdfReconstructionError.meshBackward(mc, zone)
            val (zr, _) = SdfReconstructionError.meshBackward(fine, zone)
            println(
                "RBF-SDF-UNION3 n=$n hausdorff MC=${"%.5f".format(hm)} RBF=${"%.5f".format(hr)} chamfer MC=${"%.5f".format(cm)} RBF=${"%.5f".format(cr)}" +
                    " concave-zone MC=${"%.5f".format(zm)} RBF=${"%.5f".format(zr)} zonePoints=${zone.size}",
            )
            assertTrue(hr < hm, "n=$n: rbf $hr should beat marching cubes $hm overall")
        }
    }

    companion object {
        const val ZONE = 0.05
    }
}
