@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.lang.solidsl

import afield.geometry.mesh.TriMesh
import afield.geometry.solid.manifold.ManifoldLibrary
import afield.math.linalg.Vec3
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Triangle meshes of a [SolidExpr] whose triangles know which face they are part of.
 *
 * ```kotlin
 * val labelled = plate.faceMesh()
 * three {
 *     for ((face, piece) in labelled.pieces()) mesh(piece, id = face.address, wireframe = false)
 * }
 * ```
 */

/**
 * A mesh with a face for every triangle.
 *
 * @property faceOf for each triangle its face's place in [SolidFaces.all], or -1.
 */
class SolidFaceMesh(val mesh: TriMesh, val faces: SolidFaces, val faceOf: IntArray) {

    /** The face triangle [triangle] is part of; a click's `ThreeSurfaceHit.faceIndex` is one of these. */
    fun faceOf(triangle: Int): SolidFace? = faces.all.getOrNull(faceOf.getOrElse(triangle) { -1 })

    /**
     * One mesh for each face that has any surface, in face order.
     *
     * Every vertex has the normal of the face it is on, so a round wall shades smoothly right up to a sharp edge.
     */
    fun pieces(): Map<SolidFace, TriMesh> =
        faceOf.indices.groupBy { faceOf[it] }.filterKeys { it >= 0 }.toSortedMap().entries.associate { (id, triangles) ->
            faces.all[id] to build(triangles, null)
        }

    /** The whole mesh with each face in the colour [color] gives it, and [pieces]' normals. */
    fun coloured(color: (SolidFace) -> Vec3): TriMesh = build(faceOf.indices.toList()) { t -> faceOf(t)?.let(color) ?: Vec3(0.5f, 0.5f, 0.5f) }

    private fun build(triangles: List<Int>, color: ((Int) -> Vec3)?): TriMesh {
        val whole = faces.solid.toField3()
        val positions = FloatArray(triangles.size * 9); val normals = FloatArray(triangles.size * 9)
        val colors = color?.let { FloatArray(triangles.size * 9) }
        triangles.forEachIndexed { n, t ->
            val p = List(3) { mesh.position(mesh.indices[t * 3 + it]) }
            val middle = Vec3((p[0].x + p[1].x + p[2].x) / 3, (p[0].y + p[1].y + p[2].y) / 3, (p[0].z + p[1].z + p[2].z) / 3)
            val flat = cross(p[0], p[1], p[2])
            // a blend curves as the whole solid does, anything else as its own face
            val face = faceOf(t)
            val blend = faces.nearest(middle.x.toDouble(), middle.y.toDouble(), middle.z.toDouble())?.isBlend ?: true
            val f = if (face == null || blend) whole else faces.fieldOf(face)
            val c = color?.invoke(t)
            for (k in 0..2) {
                val g = gradientOf(f, p[k].x.toDouble(), p[k].y.toDouble(), p[k].z.toDouble(), 1e-4)
                val l = sqrt(g.sumOf { it * it })
                val use = if (l > 1e-9 && g[0] * flat.x + g[1] * flat.y + g[2] * flat.z > 0) Vec3((g[0] / l).toFloat(), (g[1] / l).toFloat(), (g[2] / l).toFloat()) else flat
                val at = n * 9 + k * 3
                positions[at] = p[k].x; positions[at + 1] = p[k].y; positions[at + 2] = p[k].z
                normals[at] = use.x; normals[at + 1] = use.y; normals[at + 2] = use.z
                if (c != null && colors != null) { colors[at] = c.x; colors[at + 1] = c.y; colors[at + 2] = c.z }
            }
        }
        return TriMesh(positions, IntArray(triangles.size * 3) { it }, normals, null, colors)
    }

    private fun cross(a: Vec3, b: Vec3, c: Vec3): Vec3 {
        val ux = b.x - a.x; val uy = b.y - a.y; val uz = b.z - a.z
        val vx = c.x - a.x; val vy = c.y - a.y; val vz = c.z - a.z
        val n = Vec3(uy * vz - uz * vy, uz * vx - ux * vz, ux * vy - uy * vx)
        val l = sqrt(n.x * n.x + n.y * n.y + n.z * n.z)
        return if (l > 0) Vec3(n.x / l, n.y / l, n.z / l) else Vec3(0f, 0f, 1f)
    }
}

/**
 * This solid meshed, with a face for every triangle: Manifold's exact mesh when there is one, otherwise [marchFaces]
 * at [resolution].
 */
fun SolidExpr.faceMesh(quality: SolidQuality = SolidQuality(segments = 96), resolution: Int = 64): SolidFaceMesh {
    if (!ManifoldLibrary.isAvailable || exactRefusal() != null) return marchFaces(resolution)
    val mesh = buildSolid(quality).use { it.solid.toTriMesh() }
    val faces = faces()
    val f = toField3()
    // The flat triangles of a round wall lie a little inside it, so ask about the point of the surface nearest the middle.
    return SolidFaceMesh(mesh, faces, IntArray(mesh.triangleCount) { t ->
        val m = middleOf(mesh.positions, mesh.indices, t)
        val p = ontoSurface(f, m, 4)
        faces.idAt(p[0], p[1], p[2])
    })
}

/**
 * This solid marched, then its edges made sharp.
 *
 * Marching cubes cuts every edge off. Here each edge between two faces has vertices moved onto it, by solving for the
 * nearest point where both faces' [SolidFaces.fieldOf] are zero, and each corner has one where three are. A blend is
 * left as it is, since there is no edge in it. An edge finer than the grid can stay blunt.
 *
 * @param resolution cells along the longest axis.
 */
fun SolidExpr.marchFaces(resolution: Int = 64): SolidFaceMesh {
    val faces = faces()
    val marched = march(resolution, margin = bounds()?.size?.let { maxOf(it.x, it.y, it.z) * 1.5 / resolution } ?: 0.0)
    val n = marched.vertexCount
    val p = Array(n) { doubleArrayOf(marched.x(it).toDouble(), marched.y(it).toDouble(), marched.z(it).toDouble()) }
    val index = marched.indices
    if (n == 0) return SolidFaceMesh(marched, faces, IntArray(0))
    val field = toField3()
    val cell = bounds()!!.size.let { maxOf(it.x, it.y, it.z).toDouble() } / resolution
    val start = Array(n) { p[it].copyOf() }
    for (i in 0 until n) {
        val q = ontoSurface(field, p[i], 4)
        if (distance(q, p[i]) < cell) p[i] = q
    }
    val names = Array(n) { faces.nearest(p[it][0], p[it][1], p[it][2]) }
    val label = IntArray(n) { i -> names[i]?.let { faces.idOf(it.face) } ?: -1 }

    val touching = Array(n) { mutableListOf<Int>() }
    for (t in 0 until index.size / 3) for (k in 0..2) touching[index[t * 3 + k]] += t
    fun around(i: Int) = touching[i].flatMap { t -> (0..2).map { index[t * 3 + it] } }.distinct()

    val snapped = arrayOfNulls<Set<Int>>(n)

    /** Move vertex [i] to where all of [ids] are zero, if that is a sharp place on the surface close by. */
    fun snap(i: Int, ids: List<Int>): Boolean {
        val q = sharpPlace(ids, p[i], field, faces, cell, start[i]) ?: return false
        val before = touching[i].map { normal(p, index, it) }
        val was = p[i]
        p[i] = q
        val turned = touching[i].withIndex().any { (k, t) ->
            val now = normal(p, index, t)
            (0..2).sumOf { now[it] * before[k][it] } < 0
        }
        if (turned) { p[i] = was; return false }
        snapped[i] = ids.toSet()
        return true
    }

    // corners first: each takes the vertex nearest to it
    val corners = (0 until n).mapNotNull { i ->
        val ids = around(i).map { label[it] }.filter { it >= 0 }.distinct()
        if (ids.size < 3) null else i to ids
    }
    val taken = mutableListOf<DoubleArray>()
    val found = corners.flatMap { (i, ids) -> triples(ids).mapNotNull { three ->
        solveAll(three.map { faces.fieldOf(faces.all[it]) }, p[i])?.let { q -> Triple(i, three, q) }
    } }.sortedBy { (i, _, q) -> distance(p[i], q) }
    for ((i, three, q) in found) {
        if (snapped[i] != null || taken.any { distance(it, q) < 1e-3 * cell }) continue
        if (snap(i, three)) taken += q
    }

    // then every mesh edge that runs from one face to another gets one end put on the edge between them
    val crossing = (0 until index.size / 3).flatMap { t -> (0..2).map { index[t * 3 + it] to index[t * 3 + (it + 1) % 3] } }
        .filter { (a, b) -> a < b && label[a] != label[b] && label[a] >= 0 && label[b] >= 0 }
    fun marginOf(i: Int) = names[i]?.margin ?: 0.0
    for ((a, b) in crossing.sortedBy { (a, b) -> minOf(marginOf(a), marginOf(b)) }) {
        val ids = listOf(label[a], label[b])
        if (snapped[a]?.containsAll(ids) == true || snapped[b]?.containsAll(ids) == true) continue
        val order = if (marginOf(a) <= marginOf(b)) listOf(a, b) else listOf(b, a)
        order.firstOrNull { snapped[it] == null && snap(it, ids) }
    }

    // An edge still running across, because moving either end would have turned a triangle over, gets a vertex of its own
    val points = p.toMutableList()
    val on = MutableList(n) { snapped[it] ?: setOf(label[it]) }
    val split = splitAcross(points, on, index.toMutableList(), field, faces, cell)

    val positions = FloatArray(points.size * 3) { points[it / 3][it % 3].toFloat() }
    return SolidFaceMesh(TriMesh(positions, split), faces, IntArray(split.size / 3) { t ->
        val shared = (0..2).map { on[split[t * 3 + it]] }.reduce { a, b -> a intersect b }
        shared.singleOrNull() ?: ontoSurface(field, middleOf(positions, split, t), 3).let { faces.idAt(it[0], it[1], it[2]) }
    })
}

/**
 * Mend the triangles that still span two faces. Where a mesh edge crosses from one face to another it is turned to run
 * along the edge between them, or cut there; a triangle whose sides are on three faces gets the corner in its middle.
 *
 * @return the triangles afterwards; new vertices are added to [points] and their faces to [on].
 */
private fun splitAcross(points: MutableList<DoubleArray>, on: MutableList<Set<Int>>, index: MutableList<Int>, field: Field3, faces: SolidFaces, cell: Double): IntArray {
    fun corners(t: Int) = List(3) { index[t * 3 + it] }
    fun outward(t: List<Int>) = normalOf(points[t[0]], points[t[1]], points[t[2]])
    fun agrees(t: List<Int>, was: List<DoubleArray>): Boolean {
        val n = outward(t)
        val face = t.map { on[it] }.reduce { a, b -> a intersect b }.firstOrNull()
        val toward = if (face == null) was else {
            val m = DoubleArray(3) { c -> t.sumOf { points[it][c] } / 3 }
            // a cut's own field already points out of the solid
            listOf(gradientOf(faces.fieldOf(faces.all[face]), m[0], m[1], m[2]))
        }
        return toward.all { g -> (0..2).sumOf { n[it] * g[it] } >= 0 }
    }
    /** Put [made] in the place of the triangles [old], if none of them faces inwards. */
    fun replace(old: List<Int>, made: List<List<Int>>): Boolean {
        val was = old.map { outward(corners(it)) }
        if (!made.all { agrees(it, was) }) return false
        made.forEachIndexed { n, t -> if (n < old.size) t.forEachIndexed { k, v -> index[old[n] * 3 + k] = v } else index += t }
        return true
    }
    fun add(ids: List<Int>, q: DoubleArray): Int { points += q; on += ids.toSet(); return points.size - 1 }
    fun drop() { points.removeLast(); on.removeLast() }

    repeat(4) {
        val sides = mutableMapOf<Pair<Int, Int>, MutableList<Int>>()
        for (t in 0 until index.size / 3) for (k in 0..2) {
            val a = index[t * 3 + k]; val b = index[t * 3 + (k + 1) % 3]
            sides.getOrPut(minOf(a, b) to maxOf(a, b)) { mutableListOf() } += t
        }
        val changed = mutableSetOf<Int>(); val added = mutableSetOf<Pair<Int, Int>>()
        for ((ends, both) in sides) {
            val (a, b) = ends
            if (both.size != 2 || both.any { it in changed } || (on[a] intersect on[b]).isNotEmpty() || -1 in on[a] || -1 in on[b]) continue
            val (c, d) = both.map { t -> corners(t).first { it != a && it != b } }
            val along = minOf(c, d) to maxOf(c, d)
            if ((on[c] intersect on[d]).size > 1 && along !in sides && along !in added) {
                val turned = both.zip(listOf(d, c)).zip(listOf(b, a)).map { (x, from) -> corners(x.first).map { if (it == from) x.second else it } }
                if (replace(both, turned)) { changed += both; added += along; continue }
            }
            val middle = DoubleArray(3) { (points[a][it] + points[b][it]) / 2 }
            val (ids, q) = on[a].flatMap { i -> on[b].map { j -> listOf(i, j) } }
                .mapNotNull { ids -> sharpPlace(ids, middle, field, faces, cell)?.let { ids to it } }
                .minByOrNull { (_, q) -> distance(q, middle) } ?: continue
            val v = add(ids, q)
            val halves = listOf(a, b).flatMap { from -> both.map { t -> corners(t).map { if (it == from) v else it } } }
            if (replace(both, halves)) changed += both else drop()
        }
        for (t in 0 until index.size / 3) {
            if (t in changed) continue
            val c = corners(t); val ids = c.flatMap { on[it] }.distinct()
            if (-1 in ids || ids.size != 3 || c.any { on[it].size != 2 } || c.map { on[it] }.reduce { x, y -> x intersect y }.isNotEmpty()) continue
            val q = sharpPlace(ids, DoubleArray(3) { k -> c.sumOf { points[it][k] } / 3 }, field, faces, cell) ?: continue
            val v = add(ids, q)
            if (replace(listOf(t), List(3) { k -> List(3) { if (it == k) v else c[it] } })) changed += t else drop()
        }
        if (changed.isEmpty()) return index.toIntArray()
    }
    return index.toIntArray()
}

/** Where all of [ids] are zero near [from], if the faces meet at an angle there and it is on the surface. */
private fun sharpPlace(ids: List<Int>, from: DoubleArray, field: Field3, faces: SolidFaces, cell: Double, start: DoubleArray = from): DoubleArray? {
    val fs = ids.map { faces.fieldOf(faces.all[it]) }
    val q = solveAll(fs, from) ?: return null
    if (distance(q, start) > 1.2 * cell || abs(field.at(q[0], q[1], q[2])) > 1e-5 * (1 + cell)) return null
    val g = fs.map { f -> gradientOf(f, q[0], q[1], q[2]).let { v -> val l = max(sqrt(v.sumOf { it * it }), 1e-12); DoubleArray(3) { v[it] / l } } }
    for (a in g.indices) for (b in 0 until a) if (abs((0..2).sumOf { g[a][it] * g[b][it] }) > 0.996) return null
    return q
}

private fun triples(ids: List<Int>): List<List<Int>> =
    ids.indices.flatMap { a -> (a + 1 until ids.size).flatMap { b -> (b + 1 until ids.size).map { c -> listOf(ids[a], ids[b], ids[c]) } } }

private fun distance(a: DoubleArray, b: DoubleArray) = sqrt((0..2).sumOf { (a[it] - b[it]) * (a[it] - b[it]) })

private fun middleOf(p: FloatArray, index: IntArray, t: Int) =
    DoubleArray(3) { c -> (0..2).sumOf { p[index[t * 3 + it] * 3 + c].toDouble() } / 3 }

private fun normal(p: Array<DoubleArray>, index: IntArray, t: Int) = normalOf(p[index[t * 3]], p[index[t * 3 + 1]], p[index[t * 3 + 2]])

private fun normalOf(a: DoubleArray, b: DoubleArray, c: DoubleArray): DoubleArray {
    val u = DoubleArray(3) { b[it] - a[it] }; val v = DoubleArray(3) { c[it] - a[it] }
    return doubleArrayOf(u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0])
}

internal fun gradientOf(f: Field3, x: Double, y: Double, z: Double, h: Double = 1e-6) = doubleArrayOf(
    (f.at(x + h, y, z) - f.at(x - h, y, z)) / (2 * h),
    (f.at(x, y + h, z) - f.at(x, y - h, z)) / (2 * h),
    (f.at(x, y, z + h) - f.at(x, y, z - h)) / (2 * h),
)

/** [from] moved along the field's gradient until the field is zero. */
private fun ontoSurface(f: Field3, from: DoubleArray, steps: Int): DoubleArray {
    val p = from.copyOf()
    repeat(steps) {
        val v = f.at(p[0], p[1], p[2])
        if (abs(v) < 1e-12) return p
        val g = gradientOf(f, p[0], p[1], p[2]); val g2 = g.sumOf { it * it }
        if (g2 < 1e-6) return p
        for (i in 0..2) p[i] -= v * g[i] / g2
    }
    return p
}

/** The point near [from] where all of [fs] are zero: Newton's method, each step the shortest that would do it. */
private fun solveAll(fs: List<Field3>, from: DoubleArray): DoubleArray? {
    val p = from.copyOf()
    repeat(12) {
        val r = DoubleArray(fs.size) { fs[it].at(p[0], p[1], p[2]) }
        if (r.all { abs(it) < 1e-11 }) return p
        val g = fs.map { gradientOf(it, p[0], p[1], p[2]) }
        // (G Gᵀ) w = r, step = -Gᵀ w
        val m = Array(fs.size) { i -> DoubleArray(fs.size + 1) { j -> if (j == fs.size) r[i] else (0..2).sumOf { g[i][it] * g[j][it] } } }
        for (k in m.indices) {
            val pivot = (k until m.size).maxBy { abs(m[it][k]) }
            if (abs(m[pivot][k]) < 1e-9) return null
            m[k] = m[pivot].also { m[pivot] = m[k] }
            for (i in m.indices) if (i != k) { val s = m[i][k] / m[k][k]; for (j in k..fs.size) m[i][j] -= s * m[k][j] }
        }
        for (c in 0..2) p[c] -= m.indices.sumOf { g[it][c] * m[it][fs.size] / m[it][it] }
    }
    return p.takeIf { q -> fs.all { abs(it.at(q[0], q[1], q[2])) < 1e-8 } }
}
