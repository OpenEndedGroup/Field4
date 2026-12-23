@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.geometry.mesh

import afield.geometry.spatial.PointConstraint
import afield.geometry.spatial.WallSegments
import afield.math.linalg.Vec3
import java.util.PriorityQueue
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sqrt

/**
 * A [TriMesh] as a place points can be: the [PointConstraint] that [SurfacePoints] relaxes on and
 * [remesh] projects back to.
 *
 * - **Projection** is the nearest point of the mesh, through a [MeshBvh]. It fails when that is
 *   farther than the local spacing.
 * - **The normal** is interpolated between corner normals. A corner's normal averages the faces
 *   round its vertex by their angle there, but not across a *crease* (an edge whose faces differ by
 *   more than [creaseAngleDegrees]). So a tessellated curve turns smoothly, and a cube's face is
 *   flat up to its edge. Within a hundredth of a spacing of a crease the two sides are averaged, so
 *   that a point sitting on one can leave in either direction.
 * - **Open borders** are mirrors, as the rectangle's edges are for
 *   [afield.geometry.spatial.PlanePoints]: points settle about half a spacing inside one.
 *
 * The mesh should be welded; two vertices in one place are a border here.
 *
 * A sliver's own normal is noise, and marching cubes makes slivers wherever the surface passes close
 * to a grid corner. So a triangle thinner than a tenth of [spacing], and than a tenth of its
 * neighbour across its longest edge, takes that neighbour's normal and is part of its face.
 *
 * @param spacing the spacing the surface is wanted for, by position; it sets what is too thin to be a feature.
 */
internal class MeshSurface(val mesh: TriMesh, val creaseAngleDegrees: Double = 35.0, spacing: (Vec3) -> Double = { 0.0 }) : PointConstraint {
    val bvh: MeshBvh = mesh.bvh()
    val topology: MeshTopology = mesh.topology()

    /** One unit normal per triangle, a sliver's borrowed from its neighbour; zero for one with no area and no neighbour. */
    val faceNormals = DoubleArray(3 * mesh.triangleCount)

    /** True for a sliver that is part of its neighbour's face. */
    private val absorbed = BooleanArray(mesh.triangleCount)

    /** For each entry of [MeshTopology.edges]: whether its two faces turn by more than the crease angle. */
    val creased: BooleanArray

    // The edge opposite each corner, and three normals per triangle, one at each corner.
    private val oppositeEdge = IntArray(3 * mesh.triangleCount)
    private val cornerNormals = DoubleArray(9 * mesh.triangleCount)

    /** For each corner, which fan it is in: the triangles round a vertex on one side of every crease. */
    private val fanOf = IntArray(3 * mesh.triangleCount)
    private val walls: WallSegments

    init {
        val p = mesh.positions
        for (t in 0 until mesh.triangleCount) {
            val n = cross(p, mesh.ia(t), mesh.ib(t), mesh.ic(t))
            val l = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
            if (l > 0) for (a in 0..2) faceNormals[3 * t + a] = n[a] / l
            for (c in 0..2) oppositeEdge[3 * t + c] = topology.edgeOf(mesh.indices[3 * t + (c + 1) % 3], mesh.indices[3 * t + (c + 2) % 3])
        }
        absorbSlivers(spacing)
        val limit = cos(creaseAngleDegrees * PI / 180)
        creased = BooleanArray(topology.edgeCount) { e ->
            val faces = topology.edgeTriangles[e]
            faces.size == 2 && !flat(faces[0]) && !flat(faces[1]) && faceDot(faces[0], faces[1]) < limit
        }
        buildCornerNormals()
        walls = borderWalls()
    }

    private fun absorbSlivers(spacing: (Vec3) -> Double) {
        val host = IntArray(mesh.triangleCount) { t ->
            val lengths = DoubleArray(3) { c ->
                mesh.position(mesh.indices[3 * t + (c + 1) % 3]).distance(mesh.position(mesh.indices[3 * t + (c + 2) % 3])).toDouble()
            }
            val longest = (0..2).maxByOrNull { lengths[it] }!!
            val e = oppositeEdge[3 * t + longest]
            val faces = if (e < 0) return@IntArray t else topology.edgeTriangles[e]
            if (faces.size != 2) return@IntArray t
            val neighbour = if (faces[0] == t) faces[1] else faces[0]
            val area = mesh.triangleArea(t)
            val (a, b, c) = mesh.triangle(t)
            val wanted = spacing(Vec3((a.x + b.x + c.x) / 3, (a.y + b.y + c.y) / 3, (a.z + b.z + c.z) / 3))
            // They share a base, so the ratio of their areas is the ratio of their heights.
            if (2 * area / lengths[longest] < THIN * wanted && area < THIN * mesh.triangleArea(neighbour)) neighbour else t
        }
        val own = faceNormals.copyOf()
        for (t in host.indices) {
            // Each host has ten times the area of its guest, so this ends.
            var root = t
            while (host[root] != root) root = host[root]
            if (root == t) continue
            absorbed[t] = true
            for (a in 0..2) faceNormals[3 * t + a] = own[3 * root + a]
        }
    }

    /** True for a triangle with no area, which has no normal to compare. */
    private fun flat(t: Int) = faceNormals[3 * t] == 0.0 && faceNormals[3 * t + 1] == 0.0 && faceNormals[3 * t + 2] == 0.0

    private fun faceDot(s: Int, t: Int) =
        faceNormals[3 * s] * faceNormals[3 * t] + faceNormals[3 * s + 1] * faceNormals[3 * t + 1] + faceNormals[3 * s + 2] * faceNormals[3 * t + 2]

    private fun cornerOf(t: Int, v: Int) = if (mesh.ia(t) == v) 0 else if (mesh.ib(t) == v) 1 else 2

    private fun angleAt(t: Int, corner: Int): Double {
        val p = mesh.positions
        val v = 3 * mesh.indices[3 * t + corner]
        val a = 3 * mesh.indices[3 * t + (corner + 1) % 3]
        val b = 3 * mesh.indices[3 * t + (corner + 2) % 3]
        var uu = 0.0
        var ww = 0.0
        var uw = 0.0
        for (k in 0..2) {
            val u = p[a + k].toDouble() - p[v + k]
            val w = p[b + k].toDouble() - p[v + k]
            uu += u * u
            ww += w * w
            uw += u * w
        }
        if (uu <= 0 || ww <= 0) return 0.0
        return acos((uw / sqrt(uu * ww)).coerceIn(-1.0, 1.0))
    }

    /** Each vertex's faces fall into fans separated by creases and borders; every corner in a fan shares its normal. */
    private fun buildCornerNormals() {
        val done = BooleanArray(3 * mesh.triangleCount)
        val fan = ArrayList<Int>()
        var fans = 0
        for (start in done.indices) {
            if (done[start]) continue
            val v = mesh.indices[start]
            fan.clear()
            fan.add(start)
            done[start] = true
            var next = 0
            val sum = DoubleArray(3)
            while (next < fan.size) {
                val corner = fan[next++]
                val t = corner / 3
                val angle = angleAt(t, corner % 3)
                for (a in 0..2) sum[a] += angle * faceNormals[3 * t + a]
                // The two edges at v are the ones opposite the other two corners.
                for (k in 1..2) {
                    val e = oppositeEdge[3 * t + (corner % 3 + k) % 3]
                    if (e < 0 || creased[e]) continue
                    for (o in topology.edgeTriangles[e]) {
                        val c = 3 * o + cornerOf(o, v)
                        if (!done[c]) {
                            done[c] = true
                            fan.add(c)
                        }
                    }
                }
            }
            val l = sqrt(sum[0] * sum[0] + sum[1] * sum[1] + sum[2] * sum[2])
            for (corner in fan) fanOf[corner] = fans
            fans++
            for (corner in fan) for (a in 0..2) {
                cornerNormals[3 * corner + a] = if (l > 1e-12) sum[a] / l else faceNormals[3 * (corner / 3) + a]
            }
        }
    }

    private fun borderWalls(): WallSegments {
        val borders = topology.edgeTriangles.indices.filter { topology.edgeTriangles[it].size == 1 }
        val ends = DoubleArray(6 * borders.size)
        val across = DoubleArray(3 * borders.size)
        for ((i, e) in borders.withIndex()) {
            val (a, b) = topology.edges[e]
            val t = topology.edgeTriangles[e][0]
            for (k in 0..2) {
                ends[6 * i + k] = mesh.positions[3 * a + k].toDouble()
                ends[6 * i + 3 + k] = mesh.positions[3 * b + k].toDouble()
            }
            val dx = ends[6 * i + 3] - ends[6 * i]
            val dy = ends[6 * i + 4] - ends[6 * i + 1]
            val dz = ends[6 * i + 5] - ends[6 * i + 2]
            val nx = faceNormals[3 * t]
            val ny = faceNormals[3 * t + 1]
            val nz = faceNormals[3 * t + 2]
            val cx = dy * nz - dz * ny
            val cy = dz * nx - dx * nz
            val cz = dx * ny - dy * nx
            val l = sqrt(cx * cx + cy * cy + cz * cz).coerceAtLeast(1e-300)
            across[3 * i] = cx / l
            across[3 * i + 1] = cy / l
            across[3 * i + 2] = cz / l
        }
        return WallSegments(ends, across)
    }

    override fun project(x: Double, y: Double, z: Double, scale: Double, out: DoubleArray): Boolean =
        bvh.nearest(x, y, z, out, scale) >= 0

    // The side asked for, and its length.
    private val wantedSide = DoubleArray(4)
    private val onSide: (Int) -> Boolean = { t ->
        faceNormals[3 * t] * wantedSide[0] + faceNormals[3 * t + 1] * wantedSide[1] + faceNormals[3 * t + 2] * wantedSide[2] > -0.5 * wantedSide[3]
    }

    /**
     * The nearest point within [scale] on a part of the mesh that does not face away from [side], into
     * [out]; failing that, the nearest of all. In a thin wall the nearest can be on the far side.
     */
    fun projectFacing(x: Double, y: Double, z: Double, side: DoubleArray, scale: Double, out: DoubleArray) {
        for (a in 0..2) wantedSide[a] = side[a]
        wantedSide[3] = sqrt(side[0] * side[0] + side[1] * side[1] + side[2] * side[2])
        if (bvh.nearest(x, y, z, out, scale, onSide) < 0) bvh.nearest(x, y, z, out)
    }

    private val at = DoubleArray(3)
    private val weight = DoubleArray(3)

    override fun normal(x: Double, y: Double, z: Double, scale: Double, out: DoubleArray) {
        var t = bvh.nearest(x, y, z, at, 0.01 * scale)
        if (t < 0) t = bvh.nearest(x, y, z, at)
        out.fill(0.0, 0, 3)
        if (t < 0) return
        mesh.barycentric(t, at, weight)
        addCornerNormals(t, out)
        // On a crease, average with the other side.
        for (c in 0..2) {
            val e = oppositeEdge[3 * t + c]
            if (e < 0 || !creased[e] || heightOf(t, c) * weight[c] > 0.01 * scale) continue
            val faces = topology.edgeTriangles[e]
            val o = if (faces[0] == t) faces[1] else faces[0]
            for (a in 0..2) out[a] += faceNormals[3 * o + a]
        }
        val l = sqrt(out[0] * out[0] + out[1] * out[1] + out[2] * out[2])
        if (l > 1e-12) for (a in 0..2) out[a] /= l else for (a in 0..2) out[a] = faceNormals[3 * t + a]
    }

    private fun addCornerNormals(t: Int, out: DoubleArray) {
        for (c in 0..2) for (a in 0..2) out[a] += weight[c] * cornerNormals[9 * t + 3 * c + a]
    }

    /** Triangle [t]'s height above the edge opposite [corner]. */
    private fun heightOf(t: Int, corner: Int): Double {
        val b = mesh.indices[3 * t + (corner + 1) % 3]
        val c = mesh.indices[3 * t + (corner + 2) % 3]
        val dx = mesh.x(b).toDouble() - mesh.x(c)
        val dy = mesh.y(b).toDouble() - mesh.y(c)
        val dz = mesh.z(b).toDouble() - mesh.z(c)
        return 2 * mesh.triangleArea(t) / sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-300)
    }

    override fun mirrors(x: Double, y: Double, z: Double, reach: Double, out: DoubleArray): Int =
        // Within half a reach: the image of the point itself is then within the full reach.
        walls.mirrors(x, y, z, 0.5 * reach, out)

    /** The distance from a point to the mesh. */
    fun distance(p: Vec3): Double {
        val x = p.x.toDouble()
        val y = p.y.toDouble()
        val z = p.z.toDouble()
        val near = DoubleArray(3)
        if (bvh.nearest(x, y, z, near) < 0) return Double.MAX_VALUE
        return sqrt((near[0] - x) * (near[0] - x) + (near[1] - y) * (near[1] - y) + (near[2] - z) * (near[2] - z))
    }

    /** [values], one per vertex, interpolated at the mesh's nearest point to [p]. */
    fun interpolate(values: DoubleArray, p: Vec3): Double {
        val t = bvh.nearest(p.x.toDouble(), p.y.toDouble(), p.z.toDouble(), at)
        if (t < 0) return Double.NaN
        mesh.barycentric(t, at, weight)
        val total = weight[0] + weight[1] + weight[2]
        return (weight[0] * values[mesh.ia(t)] + weight[1] * values[mesh.ib(t)] + weight[2] * values[mesh.ic(t)]) / total
    }

    /**
     * `κ₁² + κ₂²` in each triangle: the change of the corner normals along its edges, as the squared
     * size of the second fundamental form (Rusinkiewicz's per-face estimate). Creases do not count
     * as curvature, since the normals do not turn across one.
     */
    fun squaredCurvatures(): DoubleArray = DoubleArray(mesh.triangleCount) { t ->
        if (flat(t) || absorbed[t]) return@DoubleArray 0.0
        val p = mesh.positions
        val n = 3 * t
        // An orthonormal frame in the triangle: the first edge, and its perpendicular.
        val v = IntArray(3) { 3 * mesh.indices[n + it] }
        val e1 = DoubleArray(3) { p[v[1] + it].toDouble() - p[v[0] + it] }
        val l = sqrt(e1[0] * e1[0] + e1[1] * e1[1] + e1[2] * e1[2])
        for (a in 0..2) e1[a] /= l
        val fx = faceNormals[n]
        val fy = faceNormals[n + 1]
        val fz = faceNormals[n + 2]
        val e2 = doubleArrayOf(fy * e1[2] - fz * e1[1], fz * e1[0] - fx * e1[2], fx * e1[1] - fy * e1[0])
        // Three edges give six equations II·(du, dv) = (dn·e1, dn·e2) for e, f and g.
        val ata = DoubleArray(9)
        val atb = DoubleArray(3)
        fun equation(ce: Double, cf: Double, cg: Double, rhs: Double) {
            val c = doubleArrayOf(ce, cf, cg)
            for (i in 0..2) {
                for (j in 0..2) ata[3 * i + j] += c[i] * c[j]
                atb[i] += c[i] * rhs
            }
        }
        for (k in 0..2) {
            val a = k
            val b = (k + 1) % 3
            var du = 0.0
            var dv = 0.0
            var nu = 0.0
            var nv = 0.0
            for (d in 0..2) {
                val edge = p[v[b] + d].toDouble() - p[v[a] + d]
                val turn = cornerNormals[9 * t + 3 * b + d] - cornerNormals[9 * t + 3 * a + d]
                du += edge * e1[d]
                dv += edge * e2[d]
                nu += turn * e1[d]
                nv += turn * e2[d]
            }
            equation(du, dv, 0.0, nu)
            equation(0.0, du, dv, nv)
        }
        val x = solve3(ata, atb) ?: return@DoubleArray 0.0
        x[0] * x[0] + 2 * x[1] * x[1] + x[2] * x[2]
    }

    /**
     * `√(κ₁² + κ₂²)` at each vertex, averaged over the triangles round it. Where a crease passes
     * through, each side is averaged on its own and the tighter one counts, or the flat face a
     * hole is drilled through would hide the bend of the hole.
     */
    fun vertexCurvatures(): DoubleArray {
        val squared = squaredCurvatures()
        val fans = (fanOf.maxOrNull() ?: -1) + 1
        val sum = DoubleArray(fans)
        val area = DoubleArray(fans)
        for (corner in fanOf.indices) {
            val w = mesh.triangleArea(corner / 3)
            sum[fanOf[corner]] += w * squared[corner / 3]
            area[fanOf[corner]] += w
        }
        val out = DoubleArray(mesh.vertexCount)
        for (corner in fanOf.indices) {
            val f = fanOf[corner]
            if (area[f] > 0) out[mesh.indices[corner]] = max(out[mesh.indices[corner]], sqrt(sum[f] / area[f]))
        }
        return out
    }

    private fun cross(p: FloatArray, a: Int, b: Int, c: Int): DoubleArray {
        val ux = p[3 * b].toDouble() - p[3 * a]
        val uy = p[3 * b + 1].toDouble() - p[3 * a + 1]
        val uz = p[3 * b + 2].toDouble() - p[3 * a + 2]
        val vx = p[3 * c].toDouble() - p[3 * a]
        val vy = p[3 * c + 1].toDouble() - p[3 * a + 1]
        val vz = p[3 * c + 2].toDouble() - p[3 * a + 2]
        return doubleArrayOf(uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx)
    }

    private companion object {
        /** A sliver's height, as a fraction of the spacing and of its neighbour's height. */
        const val THIN = 0.1
    }

    /** Solve the 3x3 system by Cramer's rule, or `null` when it is singular. */
    private fun solve3(m: DoubleArray, b: DoubleArray): DoubleArray? {
        fun det(a: DoubleArray) = a[0] * (a[4] * a[8] - a[5] * a[7]) - a[1] * (a[3] * a[8] - a[5] * a[6]) + a[2] * (a[3] * a[7] - a[4] * a[6])
        val d = det(m)
        val scale = max(m[0], max(m[4], m[8]))
        if (d <= 1e-14 * scale * scale * scale) return null
        return DoubleArray(3) { col -> det(DoubleArray(9) { if (it % 3 == col) b[it / 3] else m[it] }) / d }
    }
}

/** The barycentric weights in triangle [t] of the point in it nearest [at], into [weight]; thirds when it has no area. */
internal fun TriMesh.barycentric(t: Int, at: DoubleArray, weight: DoubleArray) {
    val p = positions
    val a = 3 * ia(t)
    val b = 3 * ib(t)
    val c = 3 * ic(t)
    var uu = 0.0
    var vv = 0.0
    var uv = 0.0
    var wu = 0.0
    var wv = 0.0
    for (k in 0..2) {
        val u = p[b + k].toDouble() - p[a + k]
        val v = p[c + k].toDouble() - p[a + k]
        val w = at[k] - p[a + k]
        uu += u * u
        vv += v * v
        uv += u * v
        wu += w * u
        wv += w * v
    }
    val det = uu * vv - uv * uv
    if (det <= 1e-30 * uu * vv || det <= 0) {
        weight.fill(1.0 / 3)
        return
    }
    weight[1] = ((vv * wu - uv * wv) / det).coerceIn(0.0, 1.0)
    weight[2] = ((uu * wv - uv * wu) / det).coerceIn(0.0, 1.0)
    weight[0] = (1 - weight[1] - weight[2]).coerceAtLeast(0.0)
}

/** This mesh welded, with the triangles the weld folded onto a line dropped, and its winding made consistent if it was not. */
internal fun TriMesh.weldedSurface(weldTolerance: Double): TriMesh {
    val welded = weld(weldTolerance)
    fun spans(t: Int) = welded.ia(t) != welded.ib(t) && welded.ib(t) != welded.ic(t) && welded.ia(t) != welded.ic(t)
    val surface = if ((0 until welded.triangleCount).all(::spans)) welded else welded.filterTriangles(::spans)
    return if (surface.topology().isConsistentlyOriented) surface else surface.fixWinding()
}

/**
 * A spacing field that shrinks where this mesh bends: `h = 1 / (sharpness · κ)` clamped to
 * `[hMin, hMax]`, where `κ = √(κ₁² + κ₂²)`, the mesh twin of the field's
 * [curvatureSpacing][afield.geometry.mesh.curvatureSpacing]. Pass it to [SurfacePoints] or [remesh].
 *
 * ```kotlin
 * val even = part.remesh(part.curvatureSpacing(hMin = 0.02, hMax = 0.1))
 * ```
 *
 * Curvature is measured from how the vertex normals turn across each triangle, averaged over the
 * triangles at a vertex, each side of a crease on its own. A crease does not count as a bend: a
 * cube gets [hMax] everywhere, and a hole drilled in it gets the spacing its radius asks for. The
 * result is then limited so that it never grows faster than [slope] per unit of distance along the
 * mesh's edges, which is what [gradedSpacing] does for a field on a grid. The field is defined
 * everywhere; away from the mesh it answers for the nearest point on it.
 *
 * @param hMin the smallest spacing, however tight the bend.
 * @param hMax the spacing on flat parts.
 * @param sharpness how many points per radius of curvature: larger is finer.
 * @param slope the fastest the spacing may change; smaller spreads fine regions wider.
 * @param creaseAngleDegrees an edge that turns more than this is a crease rather than a bend.
 */
fun TriMesh.curvatureSpacing(
    hMin: Double,
    hMax: Double,
    sharpness: Double = 4.0,
    slope: Double = 0.3,
    creaseAngleDegrees: Double = 35.0,
): (Vec3) -> Double {
    require(hMin > 0 && hMax >= hMin) { "need 0 < hMin <= hMax, got $hMin, $hMax" }
    require(slope > 0) { "slope must be positive, got $slope" }
    val surface = MeshSurface(weldedSurface(defaultWeldTolerance()), creaseAngleDegrees) { hMin }
    val mesh = surface.mesh
    val bend = surface.vertexCurvatures()
    val h = DoubleArray(mesh.vertexCount) { v ->
        (1 / (sharpness * bend[v]).coerceAtLeast(1e-9)).coerceIn(hMin, hMax)
    }
    // Dijkstra from the small values outwards: h may grow by at most slope times the edge length.
    val rings = Array(mesh.vertexCount) { surface.topology.neighbors(it) }
    val queue = PriorityQueue<Pair<Double, Int>>(compareBy { it.first })
    for (v in h.indices) queue.add(h[v] to v)
    while (queue.isNotEmpty()) {
        val (value, v) = queue.poll()
        if (value > h[v]) continue
        for (w in rings[v]) {
            val dx = mesh.x(v).toDouble() - mesh.x(w)
            val dy = mesh.y(v).toDouble() - mesh.y(w)
            val dz = mesh.z(v).toDouble() - mesh.z(w)
            val reached = value + slope * sqrt(dx * dx + dy * dy + dz * dz)
            if (reached < h[w]) {
                h[w] = reached
                queue.add(reached to w)
            }
        }
    }
    return { p -> surface.interpolate(h, p) }
}
