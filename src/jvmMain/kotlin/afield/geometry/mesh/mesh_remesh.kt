@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.geometry.mesh

import afield.math.linalg.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * The same surface with new triangles: near-equilateral, and all about [spacing] on a side.
 *
 * Marching cubes leaves slivers wherever the surface grazes a grid corner, a Boolean leaves fans of
 * needles along its cut, and [decimate] takes what it can get. Anything that solves on the mesh
 * (geodesics, the cotangent Laplacian, a simulation) is only as good as its worst triangle. This
 * repairs the triangles and leaves the shape alone:
 *
 * ```kotlin
 * val rough = marchingCubes(field, boundsAround(radius = 1.5), 40)
 * val even = rough.remesh(0.08)
 * println("${rough.quality()}\n${even.quality()}\nmoved by at most ${maxDeviation(rough, even)}")
 * ```
 *
 * Each round splits edges longer than about 5/4 of the spacing, collapses those shorter than 3/4, flips
 * edges towards six neighbours a vertex, and slides every vertex to the middle of its triangles
 * and back onto the input surface (Botsch and Kobbelt's
 * [remeshing](https://doi.org/10.1145/1057432.1057457)). The last rounds flip for the
 * larger minimum angle instead.
 *
 * What it keeps:
 *
 *  - **The topology.** Every step is local and checked, so a closed mesh stays closed, and the
 *    Euler characteristic, the components and the number of borders do not change.
 *  - **Sharp edges.** An edge that turns more than [creaseAngleDegrees] is a crease: its vertices
 *    slide only along it, and the corners where creases meet or turn stay where they are. A patch
 *    of creases shorter in all than two spacings is taken for noise and smoothed over.
 *  - **Open borders**, in the same way.
 *
 * The vertices lie on the input's triangles, to within a twentieth of the spacing where the input has
 * edges that short, so the deviation is the sag of a chord, about `spacing² / 8r` on a curve of
 * radius `r`. Measure it with [maxDeviation], and compare the volumes as well when the mesh has
 * holes drilled through flat faces: the old rim then lies on the new flat face, at no distance. A hole
 * five times the spacing round comes out as a pentagon, so give one a smaller spacing
 * ([TriMesh.curvatureSpacing]). Where creases or corners are closer together than the spacing, the
 * triangles between them stay small or thin.
 *
 * Vertex colours are carried over. So are texture coordinates, unless the texture has a seam, where
 * one place on the surface has two of them; then they are dropped. Normals are recomputed.
 *
 * @param spacing the wanted edge length, the same quantity as [SurfacePoints]' spacing: the result
 *   has about `area / (0.866 spacing²)` vertices and twice as many triangles.
 * @param iterations rounds of split, collapse, flip and slide.
 * @param creaseAngleDegrees an edge that turns more than this is kept sharp; 180 keeps none.
 * @param weldTolerance absolute distance within which vertices are one vertex, as in [decimate].
 * @throws IllegalArgumentException if the welded mesh is not manifold (an edge with three
 *   triangles, or two surfaces touching at a vertex): [diagnose] says where and [repairToSolid] can help.
 */
fun TriMesh.remesh(
    spacing: Double,
    iterations: Int = 10,
    creaseAngleDegrees: Double = 35.0,
    weldTolerance: Double = defaultWeldTolerance(),
): TriMesh {
    require(spacing > 0 && spacing.isFinite()) { "spacing must be positive, got $spacing" }
    return remesh({ spacing }, iterations, creaseAngleDegrees, weldTolerance)
}

/**
 * [remesh] with a spacing that varies over the surface, for small triangles where they matter.
 * [TriMesh.curvatureSpacing] makes one that follows the bends:
 *
 * ```kotlin
 * val graded = rough.remesh(rough.curvatureSpacing(hMin = 0.03, hMax = 0.15))
 * ```
 *
 * The spacing should change gradually, by a third of the distance moved or less; across a jump the
 * triangles are stretched.
 *
 * @param spacing the wanted edge length at a point on the surface.
 * @param iterations rounds of split, collapse, flip and slide.
 * @param creaseAngleDegrees an edge that turns more than this is kept sharp; 180 keeps none.
 * @param weldTolerance absolute distance within which vertices are one vertex, as in [decimate].
 */
fun TriMesh.remesh(
    spacing: (Vec3) -> Double,
    iterations: Int = 10,
    creaseAngleDegrees: Double = 35.0,
    weldTolerance: Double = defaultWeldTolerance(),
): TriMesh {
    require(iterations >= 0) { "iterations must be >= 0, got $iterations" }
    if (triangleCount == 0) return this
    val welded = weldedSurface(weldTolerance)
    val topology = welded.topology()
    require(topology.isManifold) {
        "remesh needs a manifold surface; this one has ${topology.nonManifoldEdges.size} edge(s) with more than two " +
            "triangles and ${topology.nonManifoldVertices.size} vertex(es) where surfaces only touch. See diagnose() and repairToSolid()."
    }
    require(topology.isConsistentlyOriented) { "remesh needs a surface with two sides; this one cannot be wound consistently" }
    // Edges far shorter than the spacing go first: a marched or Boolean mesh can carry a strip of needles
    // a ten-thousandth wide, and its two sides would otherwise be kept as a pair of creases.
    val clean = Remesher(welded, null, spacing).withoutSpecks()
    val even = Remesher(clean, MeshSurface(clean, creaseAngleDegrees, spacing), spacing).run(iterations)
    return if (hasColors || hasUvs) even.paintedFrom(this, weldTolerance) else even
}

/**
 * This mesh with [source]'s colours at the nearest point of it, and its texture coordinates too,
 * unless they have a seam: one vertex of a shared surface cannot be at both sides of a texture.
 */
private fun TriMesh.paintedFrom(source: TriMesh, weldTolerance: Double): TriMesh {
    val colors = source.colors
    val uvs = source.uvs?.takeUnless { source.hasUvSeam(weldTolerance) }
    if (colors == null && uvs == null) return this
    val newColors = colors?.let { FloatArray(3 * vertexCount) }
    val newUvs = uvs?.let { FloatArray(2 * vertexCount) }
    val bvh = source.bvh()
    val at = DoubleArray(3)
    val weight = DoubleArray(3)
    fun blend(from: FloatArray, width: Int, t: Int, k: Int): Float {
        var sum = 0.0
        for (c in 0..2) sum += weight[c] * from[width * source.indices[3 * t + c] + k]
        return sum.toFloat()
    }
    for (v in 0 until vertexCount) {
        val t = bvh.nearest(x(v).toDouble(), y(v).toDouble(), z(v).toDouble(), at)
        source.barycentric(t, at, weight)
        if (newColors != null) for (k in 0..2) newColors[3 * v + k] = blend(colors, 3, t, k)
        if (newUvs != null) for (k in 0..1) newUvs[2 * v + k] = blend(uvs, 2, t, k)
    }
    return TriMesh(positions, indices, normals, newUvs, newColors)
}

/** True where two vertices in one place have different texture coordinates. */
private fun TriMesh.hasUvSeam(weldTolerance: Double): Boolean {
    val uvs = uvs ?: return false
    val (group, first) = weldGroups(weldTolerance)
    return (0 until vertexCount).any { v ->
        (0..1).any { k -> abs(uvs[2 * v + k] - uvs[2 * first[group[v]] + k]) > 1e-5f }
    }
}

/**
 * The working state of one [remesh]: triangles and vertices in growing arrays, dead ones marked.
 * With no [surface] to slide on it can only drop specks ([withoutSpecks]).
 */
private class Remesher(mesh: TriMesh, val surface: MeshSurface?, val spacing: (Vec3) -> Double) {
    private var p = DoubleArray(mesh.positions.size) { mesh.positions[it].toDouble() }
    private var h = DoubleArray(mesh.vertexCount)
    private var vertices = mesh.vertexCount
    private var tri = mesh.indices.copyOf()
    private var triangles = mesh.triangleCount

    /** The live triangles at each vertex; empty for a dead vertex. */
    private val around = ArrayList<IntBag>()

    /** The crease or border curve an edge lies on, by [key]; an edge not in here is free. */
    private val curveOf = HashMap<Long, Int>()

    /** Each curve's original segments, six doubles apiece, which its vertices slide along. */
    private val curves = ArrayList<DoubleArray>()

    /** Per vertex: [FREE], [PINNED], or the index of the one curve it slides along. */
    private val hold = IntBag()

    private val probe = Vec3()
    private val out = DoubleArray(3)
    private val normal = DoubleArray(3)
    private val side = DoubleArray(3)
    private val n0 = DoubleArray(3)
    private val n1 = DoubleArray(3)
    private val shared = IntArray(2)
    private val ringA = IntBag()
    private val ringB = IntBag()

    init {
        repeat(vertices) { around.add(IntBag()) }
        for (t in 0 until triangles) for (c in 0..2) around[tri[3 * t + c]].add(t)
        for (v in 0 until vertices) h[v] = spacingAt(v)
        if (surface != null) traceCurves(surface) else pinBorders()
    }

    private fun pinBorders() {
        repeat(vertices) { hold.add(FREE) }
        val all = edges()
        for (i in 0 until all.size step 2) if (facesOf(all[i], all[i + 1]) == 1) {
            hold[all[i]] = PINNED
            hold[all[i + 1]] = PINNED
        }
    }

    /** The nearest point to `(x, y, z)` on the side of the surface that faces along [side], into [out]. */
    private fun onSurface(x: Double, y: Double, z: Double, scale: Double) = surface!!.projectFacing(x, y, z, side, scale, out)

    /** Point [side] the way the triangles at [a], and at [b], face on average. */
    private fun faceSideOf(a: Int, b: Int) {
        side.fill(0.0)
        forStar(a, b, skipShared = false) { t ->
            val area = normalOf(tri[3 * t], tri[3 * t + 1], tri[3 * t + 2], n0)
            for (k in 0..2) side[k] += area * n0[k]
        }
    }

    private fun spacingAt(v: Int) = spacing(probe.set(p[3 * v].toFloat(), p[3 * v + 1].toFloat(), p[3 * v + 2].toFloat())).coerceAtLeast(1e-9)

    private fun key(a: Int, b: Int) = (min(a, b).toLong() shl 32) or max(a, b).toLong()

    private fun distance(a: Int, b: Int): Double {
        val dx = p[3 * a] - p[3 * b]
        val dy = p[3 * a + 1] - p[3 * b + 1]
        val dz = p[3 * a + 2] - p[3 * b + 2]
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    // --- creases and borders ------------------------------------------------------------------

    private fun traceCurves(surface: MeshSurface) {
        val topology = surface.topology
        val sharp = BooleanArray(topology.edgeCount) { surface.creased[it] || topology.edgeTriangles[it].size == 1 }
        dropShortCreases(topology, sharp)
        val at = Array(vertices) { IntBag() }
        for (e in sharp.indices) if (sharp[e]) {
            at[topology.edges[e].first].add(e)
            at[topology.edges[e].second].add(e)
        }
        val corners = cornersOf(surface, at)
        for (v in 0 until vertices) hold.add(if (at[v].size == 0) FREE else if (at[v].size != 2 || corners[v]) PINNED else SLIDES)
        val curve = IntArray(sharp.size) { -1 }
        for (start in sharp.indices) {
            if (!sharp[start] || curve[start] >= 0) continue
            val id = curves.size
            val members = IntBag()
            members.add(start)
            curve[start] = id
            var next = 0
            while (next < members.size) {
                val (a, b) = topology.edges[members[next++]]
                for (v in intArrayOf(a, b)) {
                    if (hold[v] == PINNED) continue
                    hold[v] = id
                    for (k in 0 until at[v].size) if (curve[at[v][k]] < 0) {
                        curve[at[v][k]] = id
                        members.add(at[v][k])
                    }
                }
            }
            curves.add(DoubleArray(6 * members.size) { i ->
                val (a, b) = topology.edges[members[i / 6]]
                p[3 * (if (i % 6 < 3) a else b) + i % 3]
            })
            for (k in 0 until members.size) topology.edges[members[k]].let { (a, b) -> curveOf[key(a, b)] = id }
        }
    }

    /** Un-mark creases whose connected patch is shorter in all than two spacings; borders stay. */
    private fun dropShortCreases(topology: MeshTopology, sharp: BooleanArray) {
        val at = HashMap<Int, IntBag>()
        for (e in sharp.indices) if (sharp[e]) {
            at.getOrPut(topology.edges[e].first) { IntBag() }.add(e)
            at.getOrPut(topology.edges[e].second) { IntBag() }.add(e)
        }
        val seen = BooleanArray(sharp.size)
        for (start in sharp.indices) {
            if (!sharp[start] || seen[start]) continue
            val patch = IntBag()
            patch.add(start)
            seen[start] = true
            var next = 0
            var excess = 0.0
            var border = false
            while (next < patch.size) {
                val e = patch[next++]
                val (a, b) = topology.edges[e]
                excess += distance(a, b) / (0.5 * (h[a] + h[b]))
                border = border || topology.edgeTriangles[e].size == 1
                for (v in intArrayOf(a, b)) {
                    val list = at.getValue(v)
                    for (k in 0 until list.size) if (!seen[list[k]]) {
                        seen[list[k]] = true
                        patch.add(list[k])
                    }
                }
            }
            if (!border && excess < 2) for (k in 0 until patch.size) sharp[patch[k]] = false
        }
    }

    /**
     * The vertices where a curve turns by more than the crease angle. The turn is taken between points
     * half a spacing along the curve each way, so the stairs a marched crease climbs are not corners;
     * of several vertices that near to one corner, the one that turns most is it.
     */
    private fun cornersOf(surface: MeshSurface, at: Array<IntBag>): BooleanArray {
        val dot = DoubleArray(vertices) { 1.0 }
        val end = IntArray(2)
        val passed = IntBag()
        fun walk(v: Int) {
            passed.size = 0
            for (side in 0..1) {
                var edge = at[v][side]
                var w = v
                do {
                    val e = surface.topology.edges[edge]
                    w = if (e.first == w) e.second else e.first
                    if (at[w].size != 2 || w == v) break
                    passed.add(w)
                    edge = if (at[w][0] == edge) at[w][1] else at[w][0]
                } while (distance(v, w) < 0.5 * h[v])
                end[side] = w
            }
        }
        for (v in 0 until vertices) {
            if (at[v].size != 2) continue
            walk(v)
            val (a, b) = end
            // A loop smaller than the walk has no direction to turn from.
            if (a == b || a == v || b == v) continue
            var d = 0.0
            for (k in 0..2) d += (p[3 * v + k] - p[3 * a + k]) * (p[3 * b + k] - p[3 * v + k])
            dot[v] = d / (distance(a, v) * distance(v, b)).coerceAtLeast(1e-300)
        }
        val limit = cos(surface.creaseAngleDegrees * PI / 180)
        return BooleanArray(vertices) { v ->
            if (at[v].size != 2 || dot[v] >= limit) return@BooleanArray false
            walk(v)
            (0 until passed.size).none { dot[passed[it]] < dot[v] || (dot[passed[it]] == dot[v] && passed[it] < v) }
        }
    }

    private fun nearestOnCurve(id: Int, x: Double, y: Double, z: Double) {
        val s = curves[id]
        var best = Double.MAX_VALUE
        for (i in s.indices step 6) {
            val dx = s[i + 3] - s[i]
            val dy = s[i + 4] - s[i + 1]
            val dz = s[i + 5] - s[i + 2]
            val l2 = dx * dx + dy * dy + dz * dz
            val u = if (l2 > 0) (((x - s[i]) * dx + (y - s[i + 1]) * dy + (z - s[i + 2]) * dz) / l2).coerceIn(0.0, 1.0) else 0.0
            val qx = s[i] + u * dx
            val qy = s[i + 1] + u * dy
            val qz = s[i + 2] + u * dz
            val d = (qx - x) * (qx - x) + (qy - y) * (qy - y) + (qz - z) * (qz - z)
            if (d < best) {
                best = d
                out[0] = qx
                out[1] = qy
                out[2] = qz
            }
        }
    }

    // --- local queries ------------------------------------------------------------------------

    private fun corner(t: Int, v: Int) = if (tri[3 * t] == v) 0 else if (tri[3 * t + 1] == v) 1 else 2

    private fun has(t: Int, v: Int) = tri[3 * t] == v || tri[3 * t + 1] == v || tri[3 * t + 2] == v

    private fun third(t: Int, a: Int, b: Int): Int {
        for (c in 0..2) if (tri[3 * t + c] != a && tri[3 * t + c] != b) return tri[3 * t + c]
        return -1
    }

    /** The triangles on edge `(a, b)` into [shared]; returns how many. */
    private fun facesOf(a: Int, b: Int): Int {
        var n = 0
        val bag = around[a]
        for (k in 0 until bag.size) if (has(bag[k], b) && n < 2) shared[n++] = bag[k]
        return n
    }

    private fun ring(v: Int, into: IntBag) {
        into.size = 0
        val bag = around[v]
        for (k in 0 until bag.size) for (c in 0..2) {
            val w = tri[3 * bag[k] + c]
            if (w != v && !into.contains(w)) into.add(w)
        }
    }

    /** Twice triangle `(a, b, c)`'s area, and its unit normal into [n]. */
    private fun normalOf(a: Int, b: Int, c: Int, n: DoubleArray): Double {
        val ux = p[3 * b] - p[3 * a]
        val uy = p[3 * b + 1] - p[3 * a + 1]
        val uz = p[3 * b + 2] - p[3 * a + 2]
        val vx = p[3 * c] - p[3 * a]
        val vy = p[3 * c + 1] - p[3 * a + 1]
        val vz = p[3 * c + 2] - p[3 * a + 2]
        n[0] = uy * vz - uz * vy
        n[1] = uz * vx - ux * vz
        n[2] = ux * vy - uy * vx
        val l = sqrt(n[0] * n[0] + n[1] * n[1] + n[2] * n[2])
        if (l > 0) for (k in 0..2) n[k] /= l
        return l
    }

    private fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

    /** `4√3 area / (sum of squared sides)`: 1 for an equilateral triangle, 0 for a flat one. */
    private fun shape(twiceArea: Double, a: Int, b: Int, c: Int): Double {
        val ab = distance(a, b)
        val bc = distance(b, c)
        val ca = distance(c, a)
        return 2 * SQRT3 * twiceArea / (ab * ab + bc * bc + ca * ca).coerceAtLeast(1e-300)
    }

    /** Every live edge once, as `(a, b)` pairs. */
    private fun edges(): IntBag {
        val list = IntBag()
        for (t in 0 until triangles) {
            if (tri[3 * t] < 0) continue
            for (c in 0..2) {
                val a = tri[3 * t + c]
                val b = tri[3 * t + (c + 1) % 3]
                // An interior edge is listed by the triangle that walks it upwards; a border edge by its only one.
                if (a < b || facesOf(a, b) == 1) {
                    list.add(a)
                    list.add(b)
                }
            }
        }
        return list
    }

    /** The edges whose length over the local spacing passes [keep], ordered by it. */
    private fun ranked(descending: Boolean, keep: (Double) -> Boolean): List<IntArray> {
        val all = edges()
        val picked = ArrayList<Pair<Double, IntArray>>()
        for (i in 0 until all.size step 2) {
            val r = relative(all[i], all[i + 1])
            if (keep(r)) picked.add(r to intArrayOf(all[i], all[i + 1]))
        }
        if (descending) picked.sortByDescending { it.first } else picked.sortBy { it.first }
        return picked.map { it.second }
    }

    private fun relative(a: Int, b: Int) = distance(a, b) / (0.5 * (h[a] + h[b]))

    // --- the four moves -----------------------------------------------------------------------

    private fun addVertex(x: Double, y: Double, z: Double, held: Int): Int {
        if (3 * vertices + 3 > p.size) {
            p = p.copyOf(max(3 * vertices + 3, 2 * p.size))
            h = h.copyOf(p.size / 3)
        }
        p[3 * vertices] = x
        p[3 * vertices + 1] = y
        p[3 * vertices + 2] = z
        h[vertices] = spacingAt(vertices)
        around.add(IntBag())
        hold.add(held)
        return vertices++
    }

    private fun addTriangle(a: Int, b: Int, c: Int) {
        if (3 * triangles + 3 > tri.size) tri = tri.copyOf(max(3 * triangles + 3, 2 * tri.size))
        tri[3 * triangles] = a
        tri[3 * triangles + 1] = b
        tri[3 * triangles + 2] = c
        around[a].add(triangles)
        around[b].add(triangles)
        around[c].add(triangles)
        triangles++
    }

    private fun splitLong() {
        repeat(MAX_SPLIT_ROUNDS) {
            val long = ranked(descending = true) { it > LONG }
            if (long.isEmpty()) return
            for ((a, b) in long) {
                val faces = facesOf(a, b)
                if (faces == 0) continue
                val f0 = shared[0]
                val f1 = shared[1]
                val x = 0.5 * (p[3 * a] + p[3 * b])
                val y = 0.5 * (p[3 * a + 1] + p[3 * b + 1])
                val z = 0.5 * (p[3 * a + 2] + p[3 * b + 2])
                val curve = curveOf.remove(key(a, b))
                if (curve != null) nearestOnCurve(curve, x, y, z) else {
                    // Only the two triangles on the edge: its ends' others may lie round a corner.
                    side.fill(0.0)
                    for (k in 0 until faces) {
                        val f = if (k == 0) f0 else f1
                        val area = normalOf(tri[3 * f], tri[3 * f + 1], tri[3 * f + 2], n0)
                        for (i in 0..2) side[i] += area * n0[i]
                    }
                    onSurface(x, y, z, 0.5 * distance(a, b))
                }
                val m = addVertex(out[0], out[1], out[2], curve ?: FREE)
                if (curve != null) {
                    curveOf[key(a, m)] = curve
                    curveOf[key(m, b)] = curve
                }
                for (k in 0 until faces) {
                    val f = if (k == 0) f0 else f1
                    val c = third(f, a, b)
                    // f keeps a's half, a new triangle takes b's, both wound as f was.
                    val i = corner(f, b)
                    val forwards = tri[3 * f + (corner(f, a) + 1) % 3] == b
                    tri[3 * f + i] = m
                    around[b].remove(f)
                    around[m].add(f)
                    if (forwards) addTriangle(m, b, c) else addTriangle(b, m, c)
                }
            }
        }
    }

    private fun collapseBelow(limit: Double) {
        for ((a, b) in ranked(descending = false) { it < limit }) {
            if (around[a].size == 0 || around[b].size == 0) continue
            if (facesOf(a, b) == 0 || relative(a, b) >= limit) continue
            if (!collapse(a, b)) collapse(b, a)
        }
    }

    /** Remove [gone] by merging it into [kept], if that leaves a sound surface. */
    private fun collapse(gone: Int, kept: Int): Boolean {
        val curve = curveOf[key(gone, kept)]
        // A corner goes only into another corner of the same crease that is almost in the same place.
        if (hold[gone] == PINNED && (hold[kept] != PINNED || curve == null || relative(gone, kept) > SAME_CORNER)) return false
        if (hold[gone] >= 0 && curve != hold[gone]) return false
        val faces = facesOf(gone, kept)
        val f0 = shared[0]
        val f1 = shared[1]

        // The link condition: the two share only the corners opposite their edge.
        ring(gone, ringA)
        ring(kept, ringB)
        var common = 0
        for (k in 0 until ringA.size) if (ringB.contains(ringA[k])) common++
        if (common != faces) return false
        for (k in 0 until faces) {
            val o = third(if (k == 0) f0 else f1, gone, kept)
            ring(o, ringB)
            // The opposite corner loses a neighbour; below three (two on a border) the surface folds shut.
            if (ringB.size <= if (ringB.size > around[o].size) 2 else 3) return false
            // Two curves cannot be merged into one edge.
            if (curveOf.containsKey(key(gone, o)) && curveOf.containsKey(key(kept, o))) return false
        }

        // Where the survivor goes: the middle, unless one end is held in place.
        val x = p[3 * kept]
        val y = p[3 * kept + 1]
        val z = p[3 * kept + 2]
        val gx = p[3 * gone]
        val gy = p[3 * gone + 1]
        val gz = p[3 * gone + 2]
        out[0] = x
        out[1] = y
        out[2] = z
        if (surface != null && hold[kept] == hold[gone] && hold[kept] != PINNED) {
            if (curve != null) nearestOnCurve(curve, 0.5 * (x + gx), 0.5 * (y + gy), 0.5 * (z + gz))
            else {
                faceSideOf(gone, kept)
                onSurface(0.5 * (x + gx), 0.5 * (y + gy), 0.5 * (z + gz), h[kept])
            }
        }
        val before = worstShape(gone, kept)
        val normals = keptNormals(gone, kept)
        place(gone, out[0], out[1], out[2])
        place(kept, out[0], out[1], out[2])
        // Dropping a speck may leave its neighbours a worse shape until the next one goes.
        val sound = facing(gone, kept, normals) &&
            (surface == null || (unstretched(kept) && worstShape(gone, kept, skipShared = true) > min(before, MIN_SHAPE)))
        if (!sound) {
            place(gone, gx, gy, gz)
            place(kept, x, y, z)
            return false
        }

        for (k in 0 until faces) {
            val f = if (k == 0) f0 else f1
            for (c in 0..2) around[tri[3 * f + c]].remove(f)
            for (c in 0..2) tri[3 * f + c] = -1
        }
        if (curve != null) curveOf.remove(key(gone, kept))
        for (k in 0 until ringA.size) {
            val w = ringA[k]
            if (w == kept) continue
            curveOf.remove(key(gone, w))?.let { curveOf[key(kept, w)] = it }
        }
        val bag = around[gone]
        for (k in 0 until bag.size) {
            tri[3 * bag[k] + corner(bag[k], gone)] = kept
            around[kept].add(bag[k])
        }
        bag.size = 0
        h[kept] = spacingAt(kept)
        return true
    }

    private fun place(v: Int, x: Double, y: Double, z: Double) {
        p[3 * v] = x
        p[3 * v + 1] = y
        p[3 * v + 2] = z
    }

    private inline fun forStar(a: Int, b: Int, skipShared: Boolean, block: (Int) -> Unit) {
        for (v in intArrayOf(a, b)) {
            val bag = around[v]
            for (k in 0 until bag.size) {
                val both = has(bag[k], a) && has(bag[k], b)
                if (both && (skipShared || v == b)) continue
                block(bag[k])
            }
        }
    }

    private fun worstShape(a: Int, b: Int, skipShared: Boolean = false): Double {
        var worst = 1.0
        forStar(a, b, skipShared) { t ->
            val area = normalOf(tri[3 * t], tri[3 * t + 1], tri[3 * t + 2], n0)
            worst = min(worst, shape(area, tri[3 * t], tri[3 * t + 1], tri[3 * t + 2]))
        }
        return worst
    }

    /** The worst [shape] of the triangles at [v]. */
    private fun starShape(v: Int): Double {
        var worst = 1.0
        val bag = around[v]
        for (k in 0 until bag.size) {
            val t = bag[k]
            val area = normalOf(tri[3 * t], tri[3 * t + 1], tri[3 * t + 2], n0)
            worst = min(worst, shape(area, tri[3 * t], tri[3 * t + 1], tri[3 * t + 2]))
        }
        return worst
    }

    /** False for a triangle whose normal is noise: a sliver, or one much smaller than the spacing. */
    private fun hasNormal(t: Int, twiceArea: Double): Boolean {
        val local = h[tri[3 * t]]
        return twiceArea > SPECK * local * local && shape(twiceArea, tri[3 * t], tri[3 * t + 1], tri[3 * t + 2]) > 0.02
    }

    /** The unit normals of the triangles a collapse keeps; zero for one with no normal of its own. */
    private fun keptNormals(a: Int, b: Int): DoubleArray {
        val list = DoubleArray(3 * (around[a].size + around[b].size))
        var i = 0
        forStar(a, b, true) { t ->
            val area = normalOf(tri[3 * t], tri[3 * t + 1], tri[3 * t + 2], n0)
            if (hasNormal(t, area)) for (k in 0..2) list[i + k] = n0[k]
            i += 3
        }
        return list
    }

    private fun facing(a: Int, b: Int, normals: DoubleArray): Boolean {
        var i = 0
        var good = true
        forStar(a, b, true) { t ->
            normalOf(tri[3 * t], tri[3 * t + 1], tri[3 * t + 2], n0)
            val sliver = normals[i] == 0.0 && normals[i + 1] == 0.0 && normals[i + 2] == 0.0
            if (!sliver && n0[0] * normals[i] + n0[1] * normals[i + 1] + n0[2] * normals[i + 2] < SAME_WAY) good = false
            i += 3
        }
        return good
    }

    /** True when no edge a collapse leaves is long enough to be split again. */
    private fun unstretched(kept: Int): Boolean {
        for (k in 0 until ringA.size) if (ringA[k] != kept && relative(kept, ringA[k]) > LONG) return false
        return true
    }

    /** Flip edges: towards even valence, or ([delaunay]) wherever the two angles facing an edge add up to more than 180°. */
    private fun flip(delaunay: Boolean): Int {
        var flips = 0
        val all = edges()
        for (i in 0 until all.size step 2) {
            val a = all[i]
            val b = all[i + 1]
            if (curveOf.containsKey(key(a, b)) || facesOf(a, b) != 2) continue
            // f walks a to b and g walks b to a.
            val first = tri[3 * shared[0] + (corner(shared[0], a) + 1) % 3] == b
            val f = if (first) shared[0] else shared[1]
            val g = if (first) shared[1] else shared[0]
            val c = third(f, a, b)
            val d = third(g, a, b)
            if (c == d || around[a].size <= 3 || around[b].size <= 3 || facesOf(c, d) != 0) continue
            val areaF = normalOf(a, b, c, n0)
            val areaG = normalOf(b, a, d, n1)
            val shapeBefore = min(shape(areaF, a, b, c), shape(areaG, b, a, d))
            val bent = dot(n0, n1)
            if (delaunay) {
                if (cotangent(a, b, c) + cotangent(a, b, d) >= -1e-6) continue
            } else {
                val gain = off(a, 0) + off(b, 0) + off(c, 0) + off(d, 0) - off(a, -1) - off(b, -1) - off(c, 1) - off(d, 1)
                if (gain <= 0) continue
            }
            for (k in 0..2) normal[k] = areaF * n0[k] + areaG * n1[k]
            val l = sqrt(dot(normal, normal))
            if (l <= 0) continue
            for (k in 0..2) normal[k] /= l
            val areaC = normalOf(a, d, c, n0)
            val areaD = normalOf(d, b, c, n1)
            if (dot(n0, normal) < FLAT_ENOUGH || dot(n1, normal) < FLAT_ENOUGH) continue
            // Never fold the pair more than it was, unless a sliver's meaningless normal said so.
            if (shapeBefore > 0.1 && dot(n0, n1) < min(bent, FLAT_ENOUGH)) continue
            val shapeAfter = min(shape(areaC, a, d, c), shape(areaD, d, b, c))
            if (shapeAfter < (if (delaunay) shapeBefore else min(shapeBefore, 0.5))) continue
            tri[3 * f + corner(f, b)] = d
            tri[3 * g + corner(g, a)] = c
            around[b].remove(f)
            around[a].remove(g)
            around[d].add(f)
            around[c].add(g)
            flips++
        }
        return flips
    }

    /** How far, squared, [v] would be from its ideal number of triangles with [change] more: six, or three on a border. */
    private fun off(v: Int, change: Int): Int {
        val bag = around[v]
        var border = false
        if (hold[v] != FREE) for (k in 0 until bag.size) for (c in 0..2) {
            val w = tri[3 * bag[k] + c]
            if (w != v && facesOf(v, w) == 1) border = true
        }
        val d = bag.size + change - if (border) 3 else 6
        return d * d
    }

    /** The cotangent of the angle at [c] in triangle `(a, b, c)`. */
    private fun cotangent(a: Int, b: Int, c: Int): Double {
        var dot = 0.0
        for (k in 0..2) dot += (p[3 * a + k] - p[3 * c + k]) * (p[3 * b + k] - p[3 * c + k])
        return dot / normalOf(a, b, c, normal).coerceAtLeast(1e-300)
    }

    /** Slide every vertex towards the centroid of its triangles, and back onto the surface or its curve. */
    private fun slide() {
        for (v in 0 until vertices) {
            val bag = around[v]
            if (bag.size == 0 || hold[v] == PINNED) continue
            val x = p[3 * v]
            val y = p[3 * v + 1]
            val z = p[3 * v + 2]
            var gx = 0.0
            var gy = 0.0
            var gz = 0.0
            var total = 0.0
            if (hold[v] != FREE) {
                // Along the curve: halfway between its two neighbours there, weighted by their spacing.
                ring(v, ringA)
                for (k in 0 until ringA.size) {
                    val w = ringA[k]
                    if (!curveOf.containsKey(key(v, w))) continue
                    val weight = 1 / (h[v] + h[w])
                    gx += weight * p[3 * w]
                    gy += weight * p[3 * w + 1]
                    gz += weight * p[3 * w + 2]
                    total += weight
                }
            } else {
                for (k in 0 until bag.size) {
                    val a = tri[3 * bag[k]]
                    val b = tri[3 * bag[k] + 1]
                    val c = tri[3 * bag[k] + 2]
                    val local = (h[a] + h[b] + h[c]) / (3 * h[v])
                    // Area times the point density squared: a centroidal cell's weight for a graded spacing.
                    val weight = normalOf(a, b, c, n0) / (local * local * local * local)
                    gx += weight * (p[3 * a] + p[3 * b] + p[3 * c]) / 3
                    gy += weight * (p[3 * a + 1] + p[3 * b + 1] + p[3 * c + 1]) / 3
                    gz += weight * (p[3 * a + 2] + p[3 * b + 2] + p[3 * c + 2]) / 3
                    total += weight
                }
            }
            if (total <= 0) continue
            var dx = gx / total - x
            var dy = gy / total - y
            var dz = gz / total - z
            if (hold[v] == FREE) {
                surface!!.normal(x, y, z, h[v], normal)
                for (k in 0..2) side[k] = normal[k]
                val along = dx * normal[0] + dy * normal[1] + dz * normal[2]
                dx -= along * normal[0]
                dy -= along * normal[1]
                dz -= along * normal[2]
            }
            val before = starShape(v)
            val normals = keptNormals(v)
            var step = 1.0
            for (attempt in 0..2) {
                if (hold[v] == FREE) onSurface(x + step * dx, y + step * dy, z + step * dz, h[v])
                else nearestOnCurve(hold[v], x + step * dx, y + step * dy, z + step * dz)
                place(v, out[0], out[1], out[2])
                if (stillFacing(v, normals) && starShape(v) >= min(before, MIN_SHAPE)) break
                place(v, x, y, z)
                step *= 0.5
            }
            h[v] = spacingAt(v)
        }
    }

    private fun keptNormals(v: Int): DoubleArray {
        val bag = around[v]
        val list = DoubleArray(3 * bag.size)
        for (k in 0 until bag.size) {
            val t = bag[k]
            val area = normalOf(tri[3 * t], tri[3 * t + 1], tri[3 * t + 2], n0)
            if (hasNormal(t, area)) for (a in 0..2) list[3 * k + a] = n0[a]
        }
        return list
    }

    private fun stillFacing(v: Int, normals: DoubleArray): Boolean {
        val bag = around[v]
        for (k in 0 until bag.size) {
            val t = bag[k]
            normalOf(tri[3 * t], tri[3 * t + 1], tri[3 * t + 2], n0)
            val sliver = normals[3 * k] == 0.0 && normals[3 * k + 1] == 0.0 && normals[3 * k + 2] == 0.0
            if (!sliver && n0[0] * normals[3 * k] + n0[1] * normals[3 * k + 1] + n0[2] * normals[3 * k + 2] < SAME_WAY) return false
        }
        return true
    }

    fun withoutSpecks(): TriMesh {
        repeat(3) { collapseBelow(SPECK_EDGE) }
        return build()
    }

    fun run(iterations: Int): TriMesh {
        for (round in 0 until iterations) {
            splitLong()
            collapseBelow(SHORT)
            flip(delaunay = false)
            slide()
        }
        if (iterations > 0) repeat(FINISHING_ROUNDS) {
            flip(delaunay = true)
            slide()
        }
        flip(delaunay = true)
        return build()
    }

    private fun build(): TriMesh {
        val index = IntArray(vertices) { -1 }
        val result = TriMeshBuilder()
        for (t in 0 until triangles) {
            if (tri[3 * t] < 0) continue
            for (c in 0..2) {
                val v = tri[3 * t + c]
                if (index[v] < 0) index[v] = result.vertex(p[3 * v].toFloat(), p[3 * v + 1].toFloat(), p[3 * v + 2].toFloat())
            }
            result.triangle(index[tri[3 * t]], index[tri[3 * t + 1]], index[tri[3 * t + 2]])
        }
        return result.build().withVertexNormals()
    }

    private class IntBag {
        var data = IntArray(8)
        var size = 0
        operator fun get(i: Int) = data[i]
        operator fun set(i: Int, v: Int) { data[i] = v }
        fun add(v: Int) {
            if (size == data.size) data = data.copyOf(2 * size)
            data[size++] = v
        }
        fun contains(v: Int): Boolean {
            for (i in 0 until size) if (data[i] == v) return true
            return false
        }
        fun remove(v: Int) {
            for (i in 0 until size) if (data[i] == v) {
                data[i] = data[--size]
                return
            }
        }
    }

    private companion object {
        const val FREE = -1
        const val PINNED = -2
        const val SLIDES = -3

        // Botsch and Kobbelt's 4/3 and 4/5, times 0.95: with those the mean edge comes out 5% over the
        // spacing, and with these at it.
        const val LONG = 0.95 * 4 / 3
        const val SHORT = 0.95 * 4 / 5
        const val MAX_SPLIT_ROUNDS = 24

        /** Edges shorter than this, in spacings, are merged before creases are looked for. */
        const val SPECK_EDGE = 0.05

        /** Twice the area, over the spacing squared, below which a triangle is a speck. */
        const val SPECK = 0.01

        /** Two corners nearer than this, in spacings, are one. */
        const val SAME_CORNER = 0.25
        const val FINISHING_ROUNDS = 4
        const val SQRT3 = 1.7320508075688772

        /** A collapse or a slide may not make a shape below this unless there was a worse one already. */
        const val MIN_SHAPE = 0.3

        /** The least cosine between a triangle's normals before and after a move. */
        const val SAME_WAY = 0.6

        /** The least cosine between the two triangles of a flip and the pair they replace. */
        const val FLAT_ENOUGH = 0.9
    }
}
