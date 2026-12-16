@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.geometry.mesh

import org.lwjgl.system.MemoryUtil
import org.lwjgl.util.meshoptimizer.MeshOptimizer
import org.lwjgl.util.meshoptimizer.MeshoptMeshlet
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A Nanite-style cluster level-of-detail DAG over one triangle mesh, and the error cut that picks
 * which clusters to draw.
 *
 * The method is the one Karis, Stubbe and Wihlidal describe in "Nanite: A Deep Dive" (SIGGRAPH
 * 2021). The mesh is cut into clusters of at most 128 triangles. Neighbouring clusters are grouped
 * four at a time, each group is simplified to half its triangles with its outer border *locked*,
 * and the simplified group is cut into clusters again. Repeating that builds a DAG rather than a
 * tree: a cluster's parents are the clusters its group turned into, and those are spread across
 * several groups at the next level.
 *
 * Every cluster carries two errors. [LodCluster.selfError] is the error of the simplification that
 * made it (zero for an original cluster), [LodCluster.parentError] the error of the simplification
 * its group went through (infinite when that never happened). A cluster is drawn when
 * `selfError <= t < parentError`. All the clusters of one group share one parent error, and the
 * clusters the group turned into share that same value as their own error, so for any threshold a
 * group is drawn either as its members or as its replacement, never both and never neither. Because
 * every group's border was locked, the two choices meet the neighbours along exactly the same
 * edges, and no crack opens.
 *
 * ```kotlin
 * val (pos, idx) = ClusterLod.torus(256, 128)
 * val dag = ClusterLod.build(pos, idx)
 * val drawn = dag.cut(0.01f)           // clusters to draw at that object-space error
 * ```
 *
 * Simplification and clustering are meshoptimizer's (`meshopt_simplify` with
 * `meshopt_SimplifyLockBorder`, `meshopt_buildMeshlets`) through LWJGL. meshoptimizer's native
 * library is an optional extra: first-run setup's **meshoptimizer**, or `./gradlew
 * prepareMeshoptimizer`. [describe] says whether it was found; [build] stops with that advice when it
 * was not.
 *
 * [ClusterDag.gpu] packs the whole DAG into arrays a shader can read, so a box beneath the renderer
 * can make the cut on the GPU, in a vertex shader or in a task shader.
 */
object ClusterLod {

    /** Maximum triangles per cluster, Nanite's 128. */
    const val MAX_TRIANGLES = 128

    /** Maximum vertices per cluster handed to `meshopt_buildMeshlets`. */
    const val MAX_VERTICES = 128

    /** Clusters per group before simplification. */
    const val GROUP_SIZE = 4

    private val nativeStatus: String? by lazy { loadNative() }

    /** True when meshoptimizer's native library loaded. */
    val available: Boolean get() = nativeStatus == null

    /** One line: where meshoptimizer came from, or why it is missing and how to prepare it. */
    fun describe(): String = nativeStatus ?: "meshoptimizer: loaded (${MeshoptimizerLibrary.location ?: "from the classpath"})"

    /** Throws with [describe]'s advice when meshoptimizer is missing. */
    fun requireNative() {
        nativeStatus?.let { throw IllegalStateException(it) }
    }

    private fun loadNative(): String? {
        // LWJGL's LibMeshOptimizer loads a fixed bundled name and reads no per-library override
        // (`org.lwjgl.meshoptimizer.libname` is ignored), so the prepared library's directory goes on
        // `org.lwjgl.librarypath`, which Library.loadSystem searches before the classpath. Configuration
        // snapshots its system property when LWJGL starts, so it is set through Configuration, not
        // System.setProperty.
        MeshoptimizerLibrary.location?.let { java.io.File(it).parent }?.let { dir ->
            val current = org.lwjgl.system.Configuration.LIBRARY_PATH.get()?.takeIf { it.isNotBlank() }
            if (current == null || dir !in current.split(java.io.File.pathSeparator))
                org.lwjgl.system.Configuration.LIBRARY_PATH.set(listOfNotNull(current, dir).joinToString(java.io.File.pathSeparator))
        }
        return try {
            val probe = MemoryUtil.memAllocFloat(3).put(floatArrayOf(0f, 0f, 0f)).flip()
            try { MeshOptimizer.meshopt_simplifyScale(probe, 1, 12) } finally { MemoryUtil.memFree(probe) }
            null
        } catch (t: Throwable) {
            "meshoptimizer: native library not found (${t.javaClass.simpleName}: ${t.message?.take(160)}). " +
                "Prepare it with first-run setup's meshoptimizer extra or ./gradlew prepareMeshoptimizer, " +
                "or point AFIELD_MESHOPTIMIZER_LIBRARY at liblwjgl_meshoptimizer."
        }
    }

    /**
     * Builds the cluster DAG over [positions] (x, y, z per vertex) and [indices] (three per
     * triangle). All levels index the same vertex array: simplification only collapses onto
     * existing vertices.
     */
    fun build(positions: FloatArray, indices: IntArray, maxLevels: Int = 16): ClusterDag {
        requireNative()
        val clusters = ArrayList<LodCluster>()
        val groups = ArrayList<LodGroup>()
        var current = splitClusters(positions, indices).map { tris ->
            val (c, r) = boundsOf(positions, tris)
            LodCluster(clusters.size, 0, tris, 0f, Float.POSITIVE_INFINITY, c, r, c, r, -1, -1).also { clusters += it }
        }
        var level = 0
        while (current.size > 1 && level < maxLevels) {
            level++
            val next = ArrayList<LodCluster>()
            for (memberList in groupClusters(current)) {
                val merged = memberList.flatMap { it.indices.asIterable() }.toIntArray()
                val target = (merged.size / 6) * 3
                val (simplified, simplifyErr) = simplify(positions, merged, target, lockBorder = true)
                if (memberList.size < 2 || simplified.size > merged.size * 0.85 || simplified.isEmpty()) {
                    continue // this group stops here; its members stay roots
                }
                val err = max(simplifyErr, memberList.maxOf { it.selfError })
                val (gc, gr) = enclosing(memberList)
                val gid = groups.size
                val outputs = splitClusters(positions, simplified).map { tris ->
                    LodCluster(clusters.size, level, tris, err, Float.POSITIVE_INFINITY, gc, gr, gc, gr, gid, -1)
                        .also { clusters += it; next += it }
                }
                for (m in memberList) {
                    m.parentError = err; m.parentCenter = gc; m.parentRadius = gr; m.memberOf = gid
                }
                groups += LodGroup(gid, level, memberList.map { it.id }.toIntArray(), outputs.map { it.id }.toIntArray(), err, gc, gr)
            }
            if (next.isEmpty()) break
            current = next
        }
        return ClusterDag(positions, indices, clusters, groups)
    }

    /**
     * Simplifies [indices] towards [targetIndexCount] indices with `meshopt_simplify`. With
     * [lockBorder], every vertex on an edge used by only one triangle of [indices] stays put: for a
     * cluster group, that is the group's outer border. Returns the new indices and the
     * simplification error in object space (meshoptimizer's relative error times the [meshScale] of
     * the vertices [indices] use).
     */
    fun simplify(positions: FloatArray, indices: IntArray, targetIndexCount: Int, lockBorder: Boolean, targetError: Float = 1f): Pair<IntArray, Float> {
        requireNative()
        val (local, localIndices, back) = compact(positions, indices)
        val (out, relErr) = simplifyCompact(local, localIndices, targetIndexCount, lockBorder, targetError)
        return IntArray(out.size) { back[out[it]] } to relErr * meshScale(local)
    }

    /**
     * The vertices [indices] use, copied into their own array: (positions, indices into them, and
     * for each local vertex its index in [positions]). meshoptimizer's cost scales with the vertex
     * count it is handed, so a group is simplified over its own few hundred vertices, not the mesh's.
     */
    private fun compact(positions: FloatArray, indices: IntArray): Triple<FloatArray, IntArray, IntArray> {
        val slot = HashMap<Int, Int>(indices.size)
        val back = ArrayList<Int>()
        val local = IntArray(indices.size) { i -> slot.getOrPut(indices[i]) { back += indices[i]; back.size - 1 } }
        val pos = FloatArray(back.size * 3)
        back.forEachIndexed { i, v -> for (k in 0..2) pos[3 * i + k] = positions[3 * v + k] }
        return Triple(pos, local, back.toIntArray())
    }

    private fun simplifyCompact(positions: FloatArray, indices: IntArray, targetIndexCount: Int, lockBorder: Boolean, targetError: Float): Pair<IntArray, Float> {
        val pos = MemoryUtil.memAllocFloat(positions.size).put(positions).flip()
        val idx = MemoryUtil.memAllocInt(indices.size).put(indices).flip()
        val dst = MemoryUtil.memAllocInt(indices.size)
        val err = MemoryUtil.memAllocFloat(1)
        try {
            val n = MeshOptimizer.meshopt_simplify(dst, idx, pos, (positions.size / 3).toLong(), 12, targetIndexCount.toLong(), targetError,
                if (lockBorder) MeshOptimizer.meshopt_SimplifyLockBorder else 0, err)
            return IntArray(n.toInt()) { dst.get(it) } to err.get(0)
        } finally {
            MemoryUtil.memFree(pos); MemoryUtil.memFree(idx); MemoryUtil.memFree(dst); MemoryUtil.memFree(err)
        }
    }

    /** meshoptimizer's scale for turning a relative simplification error into object space. */
    fun meshScale(positions: FloatArray): Float {
        requireNative()
        val pos = MemoryUtil.memAllocFloat(positions.size).put(positions).flip()
        try {
            return MeshOptimizer.meshopt_simplifyScale(pos, (positions.size / 3).toLong(), 12)
        } finally {
            MemoryUtil.memFree(pos)
        }
    }

    /** Cuts [indices] into clusters of at most [MAX_TRIANGLES] triangles with `meshopt_buildMeshlets`; each is returned as global indices. */
    fun splitClusters(positions: FloatArray, indices: IntArray): List<IntArray> {
        requireNative()
        if (indices.isEmpty()) return emptyList()
        if (positions.size / 3 > 4 * indices.size) {
            val (local, localIndices, back) = compact(positions, indices)
            return splitClusters(local, localIndices).map { c -> IntArray(c.size) { back[c[it]] } }
        }
        val vcount = (positions.size / 3).toLong()
        val bound = MeshOptimizer.meshopt_buildMeshletsBound(indices.size.toLong(), MAX_VERTICES.toLong(), MAX_TRIANGLES.toLong()).toInt()
        val meshlets = MeshoptMeshlet.calloc(bound)
        val mverts = MemoryUtil.memAllocInt(bound * MAX_VERTICES)
        val mtris = MemoryUtil.memAlloc(bound * MAX_TRIANGLES * 3)
        val idx = MemoryUtil.memAllocInt(indices.size).put(indices).flip()
        val pos = MemoryUtil.memAllocFloat(positions.size).put(positions).flip()
        try {
            val n = MeshOptimizer.meshopt_buildMeshlets(meshlets, mverts, mtris, idx, pos, vcount, 12, MAX_VERTICES.toLong(), MAX_TRIANGLES.toLong(), 0f).toInt()
            return List(n) { i ->
                val m = meshlets.get(i)
                IntArray(m.triangle_count() * 3) { k ->
                    val local = mtris.get(m.triangle_offset() + k).toInt() and 0xff
                    mverts.get(m.vertex_offset() + local)
                }
            }
        } finally {
            meshlets.free(); MemoryUtil.memFree(mverts); MemoryUtil.memFree(mtris); MemoryUtil.memFree(idx); MemoryUtil.memFree(pos)
        }
    }

    /**
     * Groups [clusters] into sets of about [GROUP_SIZE] that share edges, greedily: seed with the
     * cluster that has the fewest free neighbours, then add the neighbour sharing the most edges.
     * A cluster left alone joins the neighbouring group it shares most edges with.
     */
    fun groupClusters(clusters: List<LodCluster>): List<List<LodCluster>> {
        val edgeOwners = HashMap<Long, MutableList<Int>>()
        clusters.forEachIndexed { ci, c ->
            for (t in 0 until c.indices.size / 3) for (e in 0 until 3) {
                val a = c.indices[3 * t + e]; val b = c.indices[3 * t + (e + 1) % 3]
                edgeOwners.getOrPut(edgeKey(a, b)) { ArrayList(2) }.add(ci)
            }
        }
        val adj = Array(clusters.size) { HashMap<Int, Int>() }
        for (owners in edgeOwners.values) {
            val distinct = owners.distinct()
            for (i in distinct) for (j in distinct) if (i != j) adj[i].merge(j, 1, Int::plus)
        }
        val groupOf = IntArray(clusters.size) { -1 }
        val groups = ArrayList<MutableList<Int>>()
        while (true) {
            val seed = (clusters.indices).filter { groupOf[it] < 0 }.minByOrNull { c -> adj[c].keys.count { groupOf[it] < 0 } } ?: break
            val g = mutableListOf(seed); groupOf[seed] = groups.size
            while (g.size < GROUP_SIZE) {
                val best = g.flatMap { m -> adj[m].entries.filter { groupOf[it.key] < 0 }.map { it.key to it.value } }
                    .groupBy({ it.first }, { it.second }).maxByOrNull { it.value.sum() }?.key ?: break
                groupOf[best] = groups.size; g += best
            }
            groups += g
        }
        // fold singletons into their best neighbouring group
        for (gi in groups.indices) {
            val g = groups[gi]
            if (g.size != 1) continue
            val c = g[0]
            val target = adj[c].entries.filter { groupOf[it.key] != gi && groups[groupOf[it.key]].isNotEmpty() }.maxByOrNull { it.value }?.key ?: continue
            val tg = groupOf[target]
            groups[tg].add(c); groupOf[c] = tg; g.clear()
        }
        return groups.filter { it.isNotEmpty() }.map { g -> g.map { clusters[it] } }
    }

    /** A closed, bumpy torus grid for demos and tests: [nu] × [nv] quads, welded, as (positions, indices). */
    fun torus(nu: Int = 192, nv: Int = 96, major: Float = 1f, minor: Float = 0.38f, bumps: Float = 0.06f): Pair<FloatArray, IntArray> {
        val pos = FloatArray(nu * nv * 3)
        for (i in 0 until nu) for (j in 0 until nv) {
            val u = 2.0 * Math.PI * i / nu; val v = 2.0 * Math.PI * j / nv
            val r = minor * (1 + bumps * (sin(7 * u) * cos(5 * v) + 0.5 * sin(19 * u + 3 * v)))
            val k = 3 * (i * nv + j)
            pos[k] = ((major + r * cos(v)) * cos(u)).toFloat()
            pos[k + 1] = (r * sin(v)).toFloat()
            pos[k + 2] = ((major + r * cos(v)) * sin(u)).toFloat()
        }
        val idx = IntArray(nu * nv * 6)
        var w = 0
        for (i in 0 until nu) for (j in 0 until nv) {
            val a = i * nv + j; val b = ((i + 1) % nu) * nv + j
            val c = ((i + 1) % nu) * nv + (j + 1) % nv; val d = i * nv + (j + 1) % nv
            idx[w++] = a; idx[w++] = d; idx[w++] = b
            idx[w++] = b; idx[w++] = d; idx[w++] = c
        }
        return pos to idx
    }

    /**
     * A closed, lumpy rock for demos: a cube-sphere with [n] × [n] quads per face (12 n² triangles,
     * about a million at n = 290), welded along the cube's edges and pushed in and out by layered
     * value noise, ridged at the finest scales so the surface has detail at every size. [seed]
     * picks a different rock. Returns (positions, indices), centred on the origin, radius about 1.
     */
    fun rock(n: Int = 290, seed: Int = 1): Pair<FloatArray, IntArray> {
        val index = HashMap<Long, Int>()
        val pos = ArrayList<Float>()
        fun vertex(x: Int, y: Int, z: Int): Int = index.getOrPut((x.toLong() shl 42) or (y.toLong() shl 21) or z.toLong()) {
            var px = x - n / 2.0; var py = y - n / 2.0; var pz = z - n / 2.0
            val l = sqrt(px * px + py * py + pz * pz); px /= l; py /= l; pz /= l
            val r = 1.0 + rockNoise(px, py, pz, seed)
            pos += (px * r * 1.15).toFloat(); pos += (py * r * 0.8).toFloat(); pos += (pz * r).toFloat()
            pos.size / 3 - 1
        }
        val tris = ArrayList<Int>()
        for (axis in 0..2) for (side in 0..1) for (i in 0 until n) for (j in 0 until n) {
            fun corner(a: Int, b: Int): Int {
                val c = IntArray(3); c[axis] = side * n; c[(axis + 1) % 3] = a; c[(axis + 2) % 3] = b
                return vertex(c[0], c[1], c[2])
            }
            val q0 = corner(i, j); val q1 = corner(i + 1, j); val q2 = corner(i + 1, j + 1); val q3 = corner(i, j + 1)
            if (side == 1) { tris += q0; tris += q1; tris += q2; tris += q0; tris += q2; tris += q3 }
            else { tris += q0; tris += q2; tris += q1; tris += q0; tris += q3; tris += q2 }
        }
        return pos.toFloatArray() to tris.toIntArray()
    }

    private fun rockNoise(x: Double, y: Double, z: Double, seed: Int): Double {
        var sum = 0.0
        var amp = 0.22
        var f = 1.6
        for (o in 0 until 8) {
            val v = valueNoise(x * f, y * f, z * f, seed * 31 + o)
            sum += amp * (if (o >= 3) 1 - 2 * kotlin.math.abs(v) else v)
            amp *= 0.5; f *= 2.1
        }
        return sum
    }

    private fun valueNoise(x: Double, y: Double, z: Double, seed: Int): Double {
        val xi = kotlin.math.floor(x).toInt(); val yi = kotlin.math.floor(y).toInt(); val zi = kotlin.math.floor(z).toInt()
        fun s(t: Double) = t * t * (3 - 2 * t)
        val fx = s(x - xi); val fy = s(y - yi); val fz = s(z - zi)
        fun h(a: Int, b: Int, c: Int): Double {
            var k = a * 374761393 + b * 668265263 + c * 1440662683 + seed * 2246822519L.toInt()
            k = (k xor (k ushr 13)) * 1274126177
            return ((k xor (k ushr 16)) and 0xffff) / 32767.5 - 1.0
        }
        fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t
        return lerp(
            lerp(lerp(h(xi, yi, zi), h(xi + 1, yi, zi), fx), lerp(h(xi, yi + 1, zi), h(xi + 1, yi + 1, zi), fx), fy),
            lerp(lerp(h(xi, yi, zi + 1), h(xi + 1, yi, zi + 1), fx), lerp(h(xi, yi + 1, zi + 1), h(xi + 1, yi + 1, zi + 1), fx), fy),
            fz,
        )
    }

    internal fun edgeKey(a: Int, b: Int): Long = if (a < b) (a.toLong() shl 32) or b.toLong() else (b.toLong() shl 32) or a.toLong()

    private fun boundsOf(p: FloatArray, tris: IntArray): Pair<FloatArray, Float> {
        val c = FloatArray(3)
        val verts = tris.distinct()
        for (v in verts) for (k in 0..2) c[k] += p[3 * v + k] / verts.size
        var r = 0f
        for (v in verts) r = max(r, dist(c, p, 3 * v))
        return c to r
    }

    private fun enclosing(members: List<LodCluster>): Pair<FloatArray, Float> {
        val c = FloatArray(3)
        for (m in members) for (k in 0..2) c[k] += m.center[k] / members.size
        var r = 0f
        for (m in members) r = max(r, dist(c, m.center, 0) + m.radius)
        return c to r
    }

    private fun dist(a: FloatArray, b: FloatArray, o: Int): Float {
        val x = a[0] - b[o]; val y = a[1] - b[o + 1]; val z = a[2] - b[o + 2]
        return sqrt(x * x + y * y + z * z)
    }
}

/**
 * Where meshoptimizer's native library is, for [ClusterLod]: `AFIELD_MESHOPTIMIZER_LIBRARY`, else the
 * path `./gradlew prepareMeshoptimizer` recorded in `build/meshoptimizer.path`. Nothing is loaded
 * here; [ClusterLod.describe] says whether it loads.
 */
object MeshoptimizerLibrary : afield.runtime.NativeCapability {
    override val name = "meshoptimizer"
    override val title = "meshoptimizer (cluster level of detail)"
    override val area = afield.runtime.NativeArea.GEOMETRY
    override val docsPage = "afield_four_graphics.md"
    override val buildTask = "prepareMeshoptimizer"
    override val install: Map<String, List<String>> = mapOf(
        "macos" to listOf("./gradlew prepareMeshoptimizer"),
        "linux" to listOf("./gradlew prepareMeshoptimizer"),
        "windows" to listOf(".\\gradlew prepareMeshoptimizer"),
    )
    override val location: String?
        get() = (System.getenv("AFIELD_MESHOPTIMIZER_LIBRARY")?.takeIf { it.isNotBlank() }
            ?: java.io.File("build/meshoptimizer.path").takeIf { it.isFile }?.readText()?.trim())
            ?.let { java.io.File(it) }?.takeIf { it.isFile }?.absolutePath
    override val isAvailable: Boolean get() = location != null
    override fun describe(): String = location?.let { "meshoptimizer at $it" }
        ?: "meshoptimizer is optional: run ./gradlew prepareMeshoptimizer (first-run setup's meshoptimizer extra), or set AFIELD_MESHOPTIMIZER_LIBRARY."
}

/**
 * One cluster of the DAG: at most 128 triangles as global [indices].
 *
 * @property id index into [ClusterDag.clusters], also the colour key when drawing
 * @property level 0 for clusters of the original mesh, n for clusters made by the n-th round of simplification
 * @property selfError object-space error of the simplification that made this cluster
 * @property parentError error of the simplification this cluster's group went through; infinite for a root
 * @property center centre of the sphere [selfError] is measured against (the producing group's bounds)
 * @property radius radius of that sphere
 * @property parentCenter centre of the sphere [parentError] is measured against
 * @property parentRadius radius of that sphere
 * @property producedBy the group this cluster came out of, or -1 for an original cluster
 * @property memberOf the group this cluster went into, or -1 for a root
 */
class LodCluster(
    val id: Int,
    val level: Int,
    val indices: IntArray,
    val selfError: Float,
    var parentError: Float,
    val center: FloatArray,
    val radius: Float,
    var parentCenter: FloatArray,
    var parentRadius: Float,
    val producedBy: Int,
    var memberOf: Int,
) {
    /** Number of triangles in the cluster. */
    val triangleCount get() = indices.size / 3
}

/**
 * One group: the clusters that were simplified together, and the clusters they turned into.
 *
 * @property id index into [ClusterDag.groups]
 * @property level the round of simplification that made [outputs]
 * @property members cluster ids that went in
 * @property outputs cluster ids that came out
 * @property error object-space error shared by every output, at least every member's error
 * @property center centre of a sphere enclosing every member's sphere
 * @property radius radius of that sphere
 */
class LodGroup(val id: Int, val level: Int, val members: IntArray, val outputs: IntArray, val error: Float, val center: FloatArray, val radius: Float)

/**
 * The built DAG. [cut] selects clusters by an object-space error threshold; [cutView] by a
 * projected screen-space error for an eye position.
 *
 * @property positions the shared vertex array, x, y, z per vertex
 * @property indices the original triangles
 * @property clusters every cluster at every level
 * @property groups every group that was simplified
 */
class ClusterDag(val positions: FloatArray, val indices: IntArray, val clusters: List<LodCluster>, val groups: List<LodGroup>) {

    /** Distance from the origin to the farthest vertex. */
    val radius: Float by lazy {
        var r = 0f
        for (v in 0 until positions.size / 3) r = max(r, sqrt(positions[3 * v] * positions[3 * v] + positions[3 * v + 1] * positions[3 * v + 1] + positions[3 * v + 2] * positions[3 * v + 2]))
        r
    }

    /** Number of levels, counting the original clusters as one. */
    val levels get() = (clusters.maxOfOrNull { it.level } ?: 0) + 1

    /** Clusters with `selfError <= threshold < parentError`: the cut at that object-space error. */
    fun cut(threshold: Float): List<LodCluster> = clusters.filter { it.selfError <= threshold && it.parentError > threshold }

    /**
     * The cut at a projected error of [pixels], for an eye at ([ex], [ey], [ez]) and a projection
     * factor [projScale] (screen height in pixels over `2 tan(fov/2)`). Each error is divided by the
     * distance from the eye to the nearest point of its sphere; a parent sphere encloses its
     * children's, so the projected error still rises up the DAG and the cut stays consistent.
     */
    fun cutView(pixels: Float, ex: Float, ey: Float, ez: Float, projScale: Float): List<LodCluster> {
        fun proj(err: Float, c: FloatArray, r: Float): Float {
            if (err.isInfinite()) return Float.POSITIVE_INFINITY
            val dx = c[0] - ex; val dy = c[1] - ey; val dz = c[2] - ez
            val d = max(sqrt(dx * dx + dy * dy + dz * dz) - r, 1e-4f)
            return err / d * projScale
        }
        return clusters.filter { proj(it.selfError, it.center, it.radius) <= pixels && proj(it.parentError, it.parentCenter, it.parentRadius) > pixels }
    }

    /** All the triangle indices of [selection], concatenated. */
    fun indicesOf(selection: List<LodCluster>): IntArray {
        val out = IntArray(selection.sumOf { it.indices.size })
        var w = 0
        for (c in selection) { c.indices.copyInto(out, w); w += c.indices.size }
        return out
    }

    /**
     * Non-indexed triangle soup for drawing [selection] coloured by cluster id: positions and
     * RGBA colours, three vertices per triangle.
     */
    fun coloredSoup(selection: List<LodCluster>): Pair<FloatArray, FloatArray> {
        val n = selection.sumOf { it.indices.size }
        val p = FloatArray(n * 3); val col = FloatArray(n * 4)
        var w = 0
        for (c in selection) {
            val rgb = clusterColor(c.id)
            for (v in c.indices) {
                for (k in 0..2) p[3 * w + k] = positions[3 * v + k]
                for (k in 0..2) col[4 * w + k] = rgb[k]
                col[4 * w + 3] = 1f
                w++
            }
        }
        return p to col
    }

    /** The whole DAG packed for a shader; see [ClusterGpu]. Built once and cached. */
    val gpu: ClusterGpu by lazy { ClusterGpu.of(this) }

    /** A stable, saturated colour for cluster [id]. */
    fun clusterColor(id: Int): FloatArray {
        val h = ((id * 0.61803398875) % 1.0).toFloat() * 6f
        val s = 0.65f; val v = 0.55f + 0.4f * (((id * 7919) % 5) / 4f)
        val i = h.toInt() % 6; val f = h - h.toInt()
        val p = v * (1 - s); val q = v * (1 - s * f); val t = v * (1 - s * (1 - f))
        return when (i) { 0 -> floatArrayOf(v, t, p); 1 -> floatArrayOf(q, v, p); 2 -> floatArrayOf(p, v, t); 3 -> floatArrayOf(p, q, v); 4 -> floatArrayOf(t, p, v); else -> floatArrayOf(v, p, q) }
    }
}

/**
 * A [ClusterDag] packed into float arrays a shader reads as `vec4`s, so the cut can be made on the
 * GPU with the DAG uploaded once. Every array is four floats per entry; integers are stored as
 * floats (exact below 2^24).
 *
 * - [vertices]: `x, y, z, 1` per vertex.
 * - [clusters]: four `vec4`s per cluster: `center.xyz, radius`; `parentCenter.xyz, parentRadius`;
 *   `selfError, parentError, level, triangleCount`; `firstTriangle, vertexCount, 0, id`. An infinite parent error is stored as [INFINITE_ERROR].
 * - [triangles]: per triangle of every cluster at every level, `i0, i1, i2` (into [vertices]) and
 *   its cluster, each cluster's triangles contiguous from its `firstTriangle`. A vertex shader
 *   drawing `3 * triangleCount` vertices, or a mesh shader per cluster, reads it directly.
 *
 * @property vertices one vec4 per vertex
 * @property clusters four vec4s per cluster
 * @property triangles one vec4 per triangle, global indices and cluster id
 * @property clusterCount number of clusters
 * @property triangleCount number of triangles across every level
 */
class ClusterGpu(
    val vertices: FloatArray,
    val clusters: FloatArray,
    val triangles: FloatArray,
    val clusterCount: Int,
    val triangleCount: Int,
) {
    companion object {
        /** Stand-in for an infinite parent error, large enough to compare as infinite in a shader. */
        const val INFINITE_ERROR = 1e30f

        /** Packs [dag]. */
        fun of(dag: ClusterDag): ClusterGpu {
            val p = dag.positions
            val nv = p.size / 3
            val vertices = FloatArray(nv * 4) { i -> if (i % 4 == 3) 1f else p[3 * (i / 4) + i % 4] }
            val cs = dag.clusters
            val totalTris = cs.sumOf { it.triangleCount }
            val clusters = FloatArray(cs.size * 16)
            val triangles = FloatArray(totalTris * 4)
            var tri = 0
            for (c in cs) {
                val o = c.id * 16
                for (k in 0..2) { clusters[o + k] = c.center[k]; clusters[o + 4 + k] = c.parentCenter[k] }
                clusters[o + 3] = c.radius
                clusters[o + 7] = c.parentRadius
                clusters[o + 8] = c.selfError
                clusters[o + 9] = if (c.parentError.isInfinite()) INFINITE_ERROR else c.parentError
                clusters[o + 10] = c.level.toFloat()
                clusters[o + 11] = c.triangleCount.toFloat()
                clusters[o + 12] = tri.toFloat()
                clusters[o + 13] = c.indices.distinct().size.toFloat()
                clusters[o + 15] = c.id.toFloat()
                for (t in 0 until c.triangleCount) {
                    for (k in 0..2) triangles[4 * tri + k] = c.indices[3 * t + k].toFloat()
                    triangles[4 * tri + 3] = c.id.toFloat()
                    tri++
                }
            }
            return ClusterGpu(vertices, clusters, triangles, cs.size, totalTris)
        }
    }

    /**
     * The same test a shader makes, on the CPU: is cluster [c] in the cut at [pixels] for an eye at
     * ([ex], [ey], [ez]) and projection factor [projScale]? Matches [ClusterDag.cutView].
     */
    fun selected(c: Int, pixels: Float, ex: Float, ey: Float, ez: Float, projScale: Float): Boolean {
        val o = c * 16
        fun proj(err: Float, x: Float, y: Float, z: Float, r: Float): Float {
            if (err >= INFINITE_ERROR) return Float.POSITIVE_INFINITY
            val d = max(sqrt((x - ex) * (x - ex) + (y - ey) * (y - ey) + (z - ez) * (z - ez)) - r, 1e-4f)
            return err / d * projScale
        }
        return proj(clusters[o + 8], clusters[o], clusters[o + 1], clusters[o + 2], clusters[o + 3]) <= pixels &&
            proj(clusters[o + 9], clusters[o + 4], clusters[o + 5], clusters[o + 6], clusters[o + 7]) > pixels
    }
}
