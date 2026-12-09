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

    private fun errors(mesh: TriMesh, shape: Shape) = SdfReconstructionError.mesh(mesh, shape::sdf, shape.surface())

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
