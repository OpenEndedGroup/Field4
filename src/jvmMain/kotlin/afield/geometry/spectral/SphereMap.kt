@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.geometry.spectral

import afield.geometry.mesh.MeshTopology
import afield.geometry.mesh.TriMesh
import afield.geometry.mesh.barycentricVertexAreas
import afield.geometry.mesh.bvh
import afield.geometry.mesh.cotangentLaplacianMatrix
import afield.geometry.mesh.cotangentWeights
import afield.geometry.mesh.signedVolume
import afield.geometry.mesh.topology
import afield.math.linalg.Vec3
import org.ejml.data.DMatrixRMaj
import org.ejml.data.DMatrixSparseCSC
import org.ejml.interfaces.linsol.LinearSolverSparse
import org.ejml.sparse.FillReducing
import org.ejml.sparse.csc.CommonOps_DSCC
import org.ejml.sparse.csc.factory.LinearSolverFactory_DSCC
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.log2
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A one-to-one map between a closed, genus-0 mesh and the unit sphere. Each vertex has its own
 * [direction], and [surfacePoint] goes back from any direction to the surface.
 *
 * Make one with [TriMesh.sphereMap]. A conformal map (`areaWeight = 0`) keeps the angles of the
 * triangles and shrinks a long limb to a speck. [spreadArea] slides the vertices over the sphere to
 * give each limb room in proportion to its surface area, in exchange for stretched triangles.
 */
class SphereMap internal constructor(
    val mesh: TriMesh,
    private val topology: MeshTopology,
    private val directions: DoubleArray,
) {
    /** The mesh's connectivity with every vertex moved to its direction on the unit sphere. */
    val sphereMesh: TriMesh by lazy {
        val positions = FloatArray(directions.size) { directions[it].toFloat() }
        TriMesh(positions, mesh.indices.copyOf(), normals = positions)
    }
    private val sphereBvh by lazy { sphereMesh.bvh() }

    fun direction(vertex: Int): Vec3 =
        Vec3(directions[3 * vertex].toFloat(), directions[3 * vertex + 1].toFloat(), directions[3 * vertex + 2].toFloat())

    /** Triangles that landed on the sphere inside-out or with no area. */
    val flippedTriangles: Int
        get() = (0 until mesh.triangleCount).count { orientation(it) <= 0.0 }

    /**
     * How many times the mapped triangles cover the sphere, by signed solid angle. It is 1 for a
     * one-to-one map, which together with [flippedTriangles] being 0 is the whole condition.
     */
    val coverage: Double
        get() = (0 until mesh.triangleCount).sumOf(::solidAngle) / (4 * PI)

    private val isOneToOne get() = flippedTriangles == 0 && abs(coverage - 1) < 1e-6

    /**
     * For each vertex, the log₂ of its share of the sphere over its share of the surface: 0 where
     * area is preserved, −3 where the surface around it was squeezed to an eighth of its fair share.
     */
    fun areaDistortion(): DoubleArray {
        val sphere = DoubleArray(mesh.vertexCount)
        val surface = mesh.barycentricVertexAreas()
        for (t in 0 until mesh.triangleCount) {
            val third = solidAngle(t) / 3
            for (corner in 0..2) sphere[mesh.indices[3 * t + corner]] += third
        }
        val scale = surface.sum() / sphere.sum()
        return DoubleArray(mesh.vertexCount) { log2(sphere[it] * scale / surface[it]) }
    }

    /** The point of the surface that [direction] maps from. */
    fun surfacePoint(direction: Vec3): Vec3 {
        val unit = Vec3(direction).normalize()
        val hit = sphereBvh.raycast(Vec3(), unit)
        if (hit != null) return interpolate(hit.triangle, hit.u, hit.v)
        // A ray can slip between two triangles in single precision. The nearest one is the answer.
        val near = sphereBvh.closestPoint(unit)!!
        val t = near.triangle
        val a = sphereMesh.position(mesh.ia(t))
        val ab = sphereMesh.position(mesh.ib(t)).sub(a)
        val ac = sphereMesh.position(mesh.ic(t)).sub(a)
        val normal = Vec3(ab).cross(ac)
        val area = normal.lengthSquared()
        if (area == 0f) return mesh.position(mesh.ia(t))
        val offset = Vec3(near.point).sub(a)
        return interpolate(t, (Vec3(offset).cross(ac).dot(normal) / area).toDouble(),
            (Vec3(ab).cross(offset).dot(normal) / area).toDouble())
    }

    private fun interpolate(t: Int, u: Double, v: Double): Vec3 {
        val w = 1 - u - v
        val a = 3 * mesh.ia(t); val b = 3 * mesh.ib(t); val c = 3 * mesh.ic(t)
        fun axis(k: Int) = (w * mesh.positions[a + k] + u * mesh.positions[b + k] + v * mesh.positions[c + k]).toFloat()
        return Vec3(axis(0), axis(1), axis(2))
    }

    private fun orientation(t: Int) = determinant(directions, mesh, t)

    private fun solidAngle(t: Int): Double {
        val a = 3 * mesh.ia(t); val b = 3 * mesh.ib(t); val c = 3 * mesh.ic(t)
        fun dot(p: Int, q: Int) = (0..2).sumOf { directions[p + it] * directions[q + it] }
        return 2 * atan2(orientation(t), 1 + dot(a, b) + dot(b, c) + dot(c, a))
    }

    /**
     * Slide the vertices over the sphere to lower an energy that charges each triangle for lost
     * angle and, times [areaWeight], for area above or below its fair share. A triangle about to
     * flip costs infinitely much, so a map with no flipped triangles stays that way.
     *
     * Angle is `(σ₁² + σ₂²) / 2σ₁σ₂` and area `(σ₁σ₂ + 1/σ₁σ₂) / 2`, for the map's two principal
     * stretches σ, as in Degener, Meseth and Klein's adjustable parameterization. Both are 1 at best.
     * Weights well below 1 give the thinnest limbs most of the sphere, because what they lost under
     * the angle term alone costs the most.
     *
     * @param iterations stop here if the energy is still falling. It usually settles well before.
     *   A smaller number gives a map on the way there, itself one-to-one.
     */
    fun spreadArea(areaWeight: Double, iterations: Int = 4000): SphereMap {
        require(areaWeight.isFinite() && areaWeight >= 0.0 && iterations >= 0)
        if (areaWeight == 0.0 || iterations == 0) return this
        check(flippedTriangles == 0) { "Area can only be spread over a map with no flipped triangles" }
        return SphereMap(mesh, topology, SphereRelaxation(mesh, topology, areaWeight).run(directions, iterations))
    }

    /** The same directions for a surface with the same triangles, such as this one with its vertices moved. */
    fun withSurface(moved: TriMesh): SphereMap {
        require(moved.indices.contentEquals(mesh.indices) && moved.vertexCount == mesh.vertexCount) {
            "The moved surface needs the same triangles as the mapped one"
        }
        return SphereMap(moved, topology, directions)
    }

    companion object {
        /**
         * Conformal map by conformalized mean curvature flow (Kazhdan, Solomon and Ben-Chen): the
         * surface flows toward a sphere under the stiffness matrix of its original shape. What is
         * left of the freedom to choose the map goes on centring the surface's area in the ball.
         */
        internal fun conformal(mesh: TriMesh): SphereMap {
            val topology = mesh.topology()
            require(topology.isWatertight && topology.componentCount == 1 && topology.eulerCharacteristic == 2) {
                "A map to the sphere needs one closed surface without handles: $topology"
            }
            require(topology.isConsistentlyOriented) { "A map to the sphere needs consistently wound triangles" }
            val areas = mesh.barycentricVertexAreas()
            require(areas.all { it > 0 }) { "A map to the sphere needs a triangle with area at every vertex" }
            fun settle(directions: DoubleArray): SphereMap {
                untangle(directions, mesh, topology)
                centre(directions, mesh, areas)
                untangle(directions, mesh, topology)
                return SphereMap(mesh, topology, directions)
            }
            var map = settle(flowToSphere(mesh, topology, areas))
            if (!map.isOneToOne) {
                // The flow can stall on long sliver triangles. A flat embedding with positive weights
                // cannot fold (Tutte), so start from one and lower the angle energy instead.
                map = settle(embedInPlane(mesh, topology))
                if (map.isOneToOne) {
                    map = SphereMap(mesh, topology, SphereRelaxation(mesh, topology, 0.0).run(map.directions, 600))
                }
            }
            check(map.isOneToOne) {
                "The map to the sphere folds over itself: ${map.flippedTriangles} flipped triangles, coverage ${map.coverage}"
            }
            return map
        }
    }
}

/**
 * Map a closed, genus-0 mesh one-to-one onto the unit sphere. The mesh has to be welded and
 * consistently wound; `repaired().fillHoles().mesh` does both for a scan with holes.
 *
 * @param areaWeight 0 keeps angles. Larger values give each part of the surface room on the sphere
 *   closer to its share of the area. See [SphereMap.spreadArea].
 */
fun TriMesh.sphereMap(areaWeight: Double = 0.0): SphereMap {
    val outward = if (signedVolume() < 0) flipped() else this
    return SphereMap.conformal(outward).spreadArea(areaWeight)
}

/** Six times the volume of the tetrahedron from the origin: positive for an outward triangle. */
private fun determinant(p: DoubleArray, mesh: TriMesh, t: Int): Double {
    val a = 3 * mesh.ia(t); val b = 3 * mesh.ib(t); val c = 3 * mesh.ic(t)
    return p[a] * (p[b + 1] * p[c + 2] - p[b + 2] * p[c + 1]) +
        p[a + 1] * (p[b + 2] * p[c] - p[b] * p[c + 2]) +
        p[a + 2] * (p[b] * p[c + 1] - p[b + 1] * p[c])
}

private fun normalizeRows(p: DoubleArray) {
    for (i in p.indices step 3) {
        val length = sqrt(p[i] * p[i] + p[i + 1] * p[i + 1] + p[i + 2] * p[i + 2])
        check(length > 0) { "A vertex reached the centre of the sphere" }
        for (k in 0..2) p[i + k] /= length
    }
}

/**
 * Sparse Cholesky on systems with a mesh's connectivity. Numbering the vertices outward from one of
 * them (reverse Cuthill–McKee) keeps the factor narrow, where a scan's own order would fill it in.
 */
private class MeshSolver(topology: MeshTopology) {
    private val order: IntArray
    private val rank: IntArray

    init {
        val n = topology.mesh.vertexCount
        val neighbours = Array(n) { topology.neighbors(it) }
        val seen = BooleanArray(n)
        val visited = ArrayList<Int>(n)
        // The far end of one sweep starts the second, which makes the bands narrower.
        var start = 0
        repeat(2) {
            seen.fill(false)
            visited.clear()
            visited += start
            seen[start] = true
            var head = 0
            while (head < visited.size) {
                for (v in neighbours[visited[head++]].sortedBy { neighbours[it].size }) if (!seen[v]) {
                    seen[v] = true
                    visited += v
                }
            }
            start = visited.last()
        }
        order = visited.asReversed().toIntArray()
        rank = IntArray(n).also { for (i in order.indices) it[order[i]] = i }
    }

    /** Replace the system. False if it is not positive definite. */
    fun factor(matrix: DMatrixSparseCSC): Boolean {
        val permuted = DMatrixSparseCSC(matrix.numRows, matrix.numCols, matrix.nz_length)
        CommonOps_DSCC.permute(rank, matrix, order, permuted)
        permuted.sortIndices(null)
        solver = LinearSolverFactory_DSCC.cholesky(FillReducing.NONE)
        return solver!!.setA(permuted)
    }

    private var solver: LinearSolverSparse<DMatrixSparseCSC, DMatrixRMaj>? = null

    /** Solve for x, y and z at once, with [right] and the answer interleaved. */
    fun solve3(right: DoubleArray): DoubleArray {
        val b = DMatrixRMaj(order.size, 3)
        val x = DMatrixRMaj(order.size, 3)
        for (i in order.indices) for (k in 0..2) b.data[3 * i + k] = right[3 * order[i] + k]
        checkNotNull(solver).solve(b, x)
        return DoubleArray(right.size) { x.data[3 * rank[it / 3] + it % 3] }
    }
}

private fun flowToSphere(mesh: TriMesh, topology: MeshTopology, areas: DoubleArray): DoubleArray {
    val p = DoubleArray(mesh.positions.size) { mesh.positions[it].toDouble() }
    var mass = areas.copyOf()
    val weights = topology.cotangentWeights()
    val solver = MeshSolver(topology)
    repeat(120) {
        // Unit area and a centred surface at every step, so one time step suits any input scale.
        val total = mass.sum()
        val scale = 1 / sqrt(total)
        for (k in 0..2) {
            val mean = mass.indices.sumOf { mass[it] * p[3 * it + k] } / total
            for (i in mass.indices) p[3 * i + k] = (p[3 * i + k] - mean) * scale
        }
        for (i in mass.indices) mass[i] /= total
        check(solver.factor(topology.cotangentLaplacianMatrix(weights, mass, massScale = 1.0, lScale = 0.05))) {
            "The flow toward the sphere lost its positive definite system"
        }
        solver.solve3(DoubleArray(p.size) { p[it] * mass[it / 3] }).copyInto(p)
        mass = vertexAreas(p, mesh)
    }
    val total = mass.sum()
    for (k in 0..2) {
        val mean = mass.indices.sumOf { mass[it] * p[3 * it + k] } / total
        for (i in mass.indices) p[3 * i + k] -= mean
    }
    normalizeRows(p)
    return p
}

/** Tutte's embedding inside one triangle of the mesh, lifted to the sphere by stereographic projection. */
private fun embedInPlane(mesh: TriMesh, topology: MeshTopology): DoubleArray {
    val rim = listOf(mesh.ia(0), mesh.ib(0), mesh.ic(0))
    val right = DoubleArray(mesh.positions.size)
    for ((corner, v) in rim.withIndex()) {
        val x = cos(2 * PI * corner / 3)
        val y = sin(2 * PI * corner / 3)
        right[3 * v] = x
        right[3 * v + 1] = y
        for (n in topology.neighbors(v)) if (n !in rim) {
            right[3 * n] += x
            right[3 * n + 1] += y
        }
    }
    val solver = MeshSolver(topology)
    val weights = DoubleArray(topology.edgeCount) { 1.0 }
    check(solver.factor(topology.cotangentLaplacianMatrix(weights, fixed = rim.toSet()))) { "The flat embedding did not factor" }
    val p = solver.solve3(right)
    val middle = DoubleArray(2) { k -> (0 until mesh.vertexCount).map { p[3 * it + k] }.sorted()[mesh.vertexCount / 2] }
    val radii = (0 until mesh.vertexCount).map { hypot(p[3 * it] - middle[0], p[3 * it + 1] - middle[1]) }.sorted()
    val scale = 1 / radii[mesh.vertexCount / 2]
    for (i in p.indices step 3) {
        val x = (p[i] - middle[0]) * scale
        val y = (p[i + 1] - middle[1]) * scale
        val square = x * x + y * y
        p[i] = 2 * x / (square + 1)
        p[i + 1] = 2 * y / (square + 1)
        p[i + 2] = (square - 1) / (square + 1)
    }
    return p
}

private fun vertexAreas(p: DoubleArray, mesh: TriMesh): DoubleArray {
    val out = DoubleArray(mesh.vertexCount)
    for (t in 0 until mesh.triangleCount) {
        val a = 3 * mesh.ia(t); val b = 3 * mesh.ib(t); val c = 3 * mesh.ic(t)
        val ux = p[b] - p[a]; val uy = p[b + 1] - p[a + 1]; val uz = p[b + 2] - p[a + 2]
        val vx = p[c] - p[a]; val vy = p[c + 1] - p[a + 1]; val vz = p[c + 2] - p[a + 2]
        val nx = uy * vz - uz * vy; val ny = uz * vx - ux * vz; val nz = ux * vy - uy * vx
        val sixth = sqrt(nx * nx + ny * ny + nz * nz) / 6
        out[a / 3] += sixth; out[b / 3] += sixth; out[c / 3] += sixth
    }
    return out
}

/** Relax the neighbourhood of any flipped triangle toward the average of its neighbours. */
private fun untangle(p: DoubleArray, mesh: TriMesh, topology: MeshTopology) {
    val neighbours by lazy { Array(mesh.vertexCount) { topology.neighbors(it) } }
    for (round in 0 until 60) {
        var active = (0 until mesh.triangleCount).filter { determinant(p, mesh, it) <= 0.0 }
            .flatMap { listOf(mesh.ia(it), mesh.ib(it), mesh.ic(it)) }.toSet()
        if (active.isEmpty()) return
        repeat(round / 4) { active = active + active.flatMap { neighbours[it].asIterable() } }
        repeat(40) {
            for (v in active) {
                val sum = DoubleArray(3)
                for (n in neighbours[v]) for (k in 0..2) sum[k] += p[3 * n + k]
                val length = sqrt(sum.sumOf { it * it })
                if (length > 0) for (k in 0..2) p[3 * v + k] = sum[k] / length
            }
        }
    }
}

/** Möbius maps of the ball are the freedom a conformal map has. Use it to put the area's centroid at the origin. */
private fun centre(p: DoubleArray, mesh: TriMesh, areas: DoubleArray) {
    val total = areas.sum()
    fun centroid(q: DoubleArray) = DoubleArray(3) { k -> areas.indices.sumOf { areas[it] * q[3 * it + k] } / total }
    var c = centroid(p)
    for (iteration in 0 until 500) {
        val length = sqrt(c.sumOf { it * it })
        if (length < 1e-6) return
        var step = 0.8
        while (true) {
            val s = DoubleArray(3) { -c[it] * step }
            val moved = p.copyOf()
            val gap = 1 - s.sumOf { it * it }
            for (i in p.indices step 3) {
                val d = (0..2).sumOf { (p[i + it] + s[it]) * (p[i + it] + s[it]) }
                for (k in 0..2) moved[i + k] = gap * (p[i + k] + s[k]) / d + s[k]
            }
            normalizeRows(moved)
            val next = centroid(moved)
            if (sqrt(next.sumOf { it * it }) < length) {
                moved.copyInto(p)
                c = next
                break
            }
            step /= 2
            if (step < 1e-6) return
        }
    }
}

/** Preconditioned L-BFGS on the energy [SphereMap.spreadArea] documents, one tangent step at a time. */
private class SphereRelaxation(private val mesh: TriMesh, private val topology: MeshTopology, private val areaWeight: Double) {
    private val triangles = mesh.triangleCount
    private val area = DoubleArray(triangles)
    private val solver = MeshSolver(topology)

    /** Per corner, half the cotangent of the source triangle's angle there. */
    private val cotangent = DoubleArray(3 * triangles)

    init {
        for (t in 0 until triangles) area[t] = mesh.triangleArea(t)
        val scale = 4 * PI / area.sum()
        for (t in 0 until triangles) {
            val p = List(3) { mesh.position(mesh.indices[3 * t + it]) }
            for (corner in 0..2) {
                val u = Vec3(p[(corner + 1) % 3]).sub(p[corner])
                val v = Vec3(p[(corner + 2) % 3]).sub(p[corner])
                cotangent[3 * t + corner] = u.dot(v) / (4 * area[t].coerceAtLeast(1e-14))
            }
            area[t] = area[t].coerceAtLeast(1e-14) * scale
        }
    }

    private fun cosineSum(p: DoubleArray, t: Int): Double {
        val a = 3 * mesh.ia(t); val b = 3 * mesh.ib(t); val c = 3 * mesh.ic(t)
        var sum = 0.0
        for (k in 0..2) sum += p[a + k] * p[b + k] + p[b + k] * p[c + k] + p[c + k] * p[a + k]
        return sum
    }

    /** Energy, with its gradient added into [gradient] when one is given. Infinite for a flipped map. */
    private fun energy(p: DoubleArray, gradient: DoubleArray? = null): Double {
        gradient?.fill(0.0)
        var sum = 0.0
        for (t in 0 until triangles) {
            val det = determinant(p, mesh, t)
            if (det <= 0) return Double.POSITIVE_INFINITY
            // The stretch of area σ₁σ₂, and the Dirichlet energy ½∫|∇s|² = ½ area (σ₁² + σ₂²). The area
            // term measures the curved triangle on the sphere, which a large flat one falls short of.
            val stretch = det / (2 * area[t])
            val facing = 1 + cosineSum(p, t)
            val share = 2 * atan2(det, facing) / area[t]
            var dirichlet = 0.0
            for (corner in 0..2) {
                val i = 3 * mesh.indices[3 * t + (corner + 1) % 3]
                val j = 3 * mesh.indices[3 * t + (corner + 2) % 3]
                var square = 0.0
                for (k in 0..2) square += (p[i + k] - p[j + k]) * (p[i + k] - p[j + k])
                dirichlet += cotangent[3 * t + corner] * square
            }
            sum += dirichlet / stretch + areaWeight * area[t] * (share + 1 / share) / 2
            if (gradient == null) continue
            for (corner in 0..2) {
                val i = 3 * mesh.indices[3 * t + (corner + 1) % 3]
                val j = 3 * mesh.indices[3 * t + (corner + 2) % 3]
                val w = 2 * cotangent[3 * t + corner] / stretch
                for (k in 0..2) {
                    val g = w * (p[i + k] - p[j + k])
                    gradient[i + k] += g
                    gradient[j + k] -= g
                }
            }
            val perAngle = areaWeight * (1 - 1 / (share * share)) / (det * det + facing * facing)
            val slope = -dirichlet / (stretch * stretch) / (2 * area[t]) + perAngle * facing
            val turn = -perAngle * det
            for (corner in 0..2) {
                val o = 3 * mesh.indices[3 * t + corner]
                val a = 3 * mesh.indices[3 * t + (corner + 1) % 3]
                val b = 3 * mesh.indices[3 * t + (corner + 2) % 3]
                gradient[o] += slope * (p[a + 1] * p[b + 2] - p[a + 2] * p[b + 1]) + turn * (p[a] + p[b])
                gradient[o + 1] += slope * (p[a + 2] * p[b] - p[a] * p[b + 2]) + turn * (p[a + 1] + p[b + 1])
                gradient[o + 2] += slope * (p[a] * p[b + 1] - p[a + 1] * p[b]) + turn * (p[a + 2] + p[b + 2])
            }
        }
        return sum
    }

    /** A Laplacian that weights each triangle by how stiff its terms of the energy are at [p]. */
    private fun precondition(p: DoubleArray) {
        val weights = DoubleArray(topology.edgeCount)
        val mass = DoubleArray(mesh.vertexCount)
        for (t in 0 until triangles) {
            val stretch = determinant(p, mesh, t) / (2 * area[t])
            val stiffness = 1 / stretch + areaWeight * (1 + 1 / (stretch * stretch))
            for (corner in 0..2) {
                val i = mesh.indices[3 * t + (corner + 1) % 3]
                val j = mesh.indices[3 * t + (corner + 2) % 3]
                weights[topology.edgeOf(i, j)] += 2 * stiffness * cotangent[3 * t + corner].coerceAtLeast(0.02)
                mass[mesh.indices[3 * t + corner]] += area[t] * stiffness
            }
        }
        check(solver.factor(topology.cotangentLaplacianMatrix(weights, mass, massScale = 0.1)))
    }

    private fun tangent(v: DoubleArray, p: DoubleArray) {
        for (i in p.indices step 3) {
            val d = v[i] * p[i] + v[i + 1] * p[i + 1] + v[i + 2] * p[i + 2]
            for (k in 0..2) v[i + k] -= d * p[i + k]
        }
    }

    fun run(start: DoubleArray, iterations: Int): DoubleArray {
        var p = start.copyOf()
        var gradient = DoubleArray(p.size)
        var value = energy(p, gradient)
        tangent(gradient, p)
        precondition(p)
        val steps = ArrayDeque<Pair<DoubleArray, DoubleArray>>()
        var quiet = 0
        for (iteration in 1..iterations) {
            if (iteration % 10 == 0) {
                precondition(p)
                steps.clear()
            }
            val direction = descend(gradient, steps)
            tangent(direction, p)
            var slope = dot(direction, gradient)
            if (slope >= 0) {
                steps.clear()
                for (i in direction.indices) direction[i] = -gradient[i]
                slope = -dot(gradient, gradient)
            }
            // No vertex travels more than a third of a radian in one step.
            var longest = 0.0
            for (i in p.indices step 3) longest = maxOf(longest, (0..2).sumOf { direction[i + it] * direction[i + it] })
            var step = minOf(1.0, 0.33 / sqrt(longest).coerceAtLeast(1e-300))
            var next = p
            var nextValue = Double.POSITIVE_INFINITY
            while (step > 1e-14) {
                next = DoubleArray(p.size) { p[it] + step * direction[it] }
                normalizeRows(next)
                nextValue = energy(next)
                if (nextValue <= value + 1e-4 * step * slope) break
                step /= 2
            }
            if (nextValue >= value) {
                if (steps.isEmpty()) break
                steps.clear()
                continue
            }
            val nextGradient = DoubleArray(p.size)
            energy(next, nextGradient)
            tangent(nextGradient, next)
            val s = DoubleArray(p.size) { next[it] - p[it] }
            val y = DoubleArray(p.size) { nextGradient[it] - gradient[it] }
            if (dot(s, y) > 1e-12 * sqrt(dot(s, s) * dot(y, y))) steps.addLast(s to y)
            if (steps.size > 10) steps.removeFirst()
            quiet = if (value - nextValue < 1e-7 * value) quiet + 1 else 0
            p = next
            gradient = nextGradient
            value = nextValue
            if (quiet >= 5) break
        }
        return p
    }

    private fun descend(
        gradient: DoubleArray,
        steps: List<Pair<DoubleArray, DoubleArray>>,
    ): DoubleArray {
        val q = gradient.copyOf()
        val alpha = DoubleArray(steps.size)
        for (i in steps.indices.reversed()) {
            val (s, y) = steps[i]
            alpha[i] = dot(s, q) / dot(s, y)
            for (k in q.indices) q[k] -= alpha[i] * y[k]
        }
        val r = solver.solve3(q)
        for (i in steps.indices) {
            val (s, y) = steps[i]
            val beta = dot(y, r) / dot(s, y)
            for (k in r.indices) r[k] += s[k] * (alpha[i] - beta)
        }
        for (k in r.indices) r[k] = -r[k]
        return r
    }
}

private fun dot(a: DoubleArray, b: DoubleArray): Double {
    var sum = 0.0
    for (i in a.indices) sum += a[i] * b[i]
    return sum
}
