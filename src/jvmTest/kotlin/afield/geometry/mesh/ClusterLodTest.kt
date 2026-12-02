package afield.geometry.mesh

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Invariants of the Nanite-style cluster DAG: locked borders, monotone error, crack-free exact cuts. */
class ClusterLodTest {
    private val mesh = ClusterLod.torus(96, 48)
    private val dag = ClusterLod.build(mesh.first, mesh.second)

    private fun edgeCounts(idx: IntArray): Map<Long, Int> {
        val m = HashMap<Long, Int>()
        for (t in 0 until idx.size / 3) for (e in 0 until 3) m.merge(ClusterLod.edgeKey(idx[3 * t + e], idx[3 * t + (e + 1) % 3]), 1, Int::plus)
        return m
    }

    @Test
    fun buildsSeveralLevels() {
        assertTrue(dag.levels >= 4, "levels ${dag.levels}")
        assertTrue(dag.clusters.filter { it.level == 0 }.all { it.triangleCount <= ClusterLod.MAX_TRIANGLES })
    }

    @Test
    fun groupBorderIsIdenticalBeforeAndAfterSimplification() {
        for (g in dag.groups) {
            val before = edgeCounts(g.members.flatMap { dag.clusters[it].indices.asIterable() }.toIntArray()).filterValues { it == 1 }.keys
            val after = edgeCounts(g.outputs.flatMap { dag.clusters[it].indices.asIterable() }.toIntArray()).filterValues { it == 1 }.keys
            assertEquals(before, after, "group ${g.id} border changed")
        }
    }

    @Test
    fun errorIsMonotoneUpTheDag() {
        for (c in dag.clusters) assertTrue(c.selfError <= c.parentError, "cluster ${c.id}")
        for (g in dag.groups) for (m in g.members) {
            assertTrue(dag.clusters[m].selfError <= g.error)
            val r = dag.clusters[m]
            val d = Math.sqrt((0..2).sumOf { ((r.center[it] - g.center[it]) * (r.center[it] - g.center[it])).toDouble() })
            assertTrue(d + r.radius <= g.radius + 1e-4, "group sphere encloses member ${r.id}")
        }
    }

    @Test
    fun everyCutIsClosedAndCoversOnce() {
        val thresholds = listOf(0f) + dag.groups.map { it.error }.distinct().sorted() + listOf(Float.MAX_VALUE)
        for (t in thresholds) for (tt in listOf(t, t * 1.0001f + 1e-7f)) checkClosed(dag.cut(tt), "t=$tt")
        // view-dependent cuts too
        for (z in listOf(1.5f, 3f, 8f)) for (px in listOf(0.5f, 2f, 10f)) checkClosed(dag.cutView(px, 0f, 0.4f, z, 800f), "view z=$z px=$px")
        assertEquals(mesh.second.size / 3, dag.cut(0f).sumOf { it.triangleCount })
        val (soupPos, soupCol) = dag.coloredSoup(dag.cut(0f))
        assertEquals(mesh.second.size * 3, soupPos.size)
        assertEquals(mesh.second.size * 4, soupCol.size)
    }

    private fun checkClosed(sel: List<LodCluster>, what: String) {
        // the torus is closed: a crack would leave an edge used once, an overlap an edge used more than twice
        val bad = edgeCounts(dag.indicesOf(sel)).values.count { it != 2 }
        assertEquals(0, bad, "$what: $bad non-manifold edges in ${sel.size} clusters")
        // every group is drawn as its members or its outputs, never both
        for (g in dag.groups) {
            val s = sel.map { it.id }.toSet()
            assertTrue(!(g.outputs.any { it in s } && g.members.any { it in s }), "$what group ${g.id} drawn twice")
        }
    }

    @Test
    fun gpuPackingMatchesTheDag() {
        val g = dag.gpu
        assertTrue(ClusterLod.available, ClusterLod.describe())
        assertEquals(dag.clusters.size, g.clusterCount)
        assertEquals(dag.clusters.sumOf { it.triangleCount }, g.triangleCount)
        for (c in dag.clusters) {
            val o = c.id * 16
            val first = g.clusters[o + 12].toInt()
            assertTrue(g.clusters[o + 13] <= ClusterLod.MAX_VERTICES)
            for (t in 0 until c.triangleCount) {
                for (k in 0..2) assertEquals(c.indices[3 * t + k], g.triangles[4 * (first + t) + k].toInt())
                assertEquals(c.id, g.triangles[4 * (first + t) + 3].toInt())
            }
        }
        // the shader's test agrees with cutView
        for (z in listOf(1.5f, 4f)) for (px in listOf(1f, 8f)) {
            val cpu = dag.cutView(px, 0f, 0.4f, z, 800f).map { it.id }.toSet()
            val shader = (0 until g.clusterCount).filter { g.selected(it, px, 0f, 0.4f, z, 800f) }.toSet()
            assertEquals(cpu, shader)
        }
    }

    @Test
    fun rockIsClosedAndBuildsADag() {
        val (p, idx) = ClusterLod.rock(24, seed = 3)
        assertEquals(12 * 24 * 24, idx.size / 3)
        assertEquals(0, edgeCounts(idx).values.count { it != 2 }, "rock has open or overused edges")
        val rockDag = ClusterLod.build(p, idx)
        assertTrue(rockDag.levels >= 3)
        // every cut is watertight: no edge used an odd number of times. Simplifying this lumpy surface
        // can pinch two sheets together along an edge (used four times); that is not a crack.
        for (t in rockDag.groups.map { it.error }.distinct()) {
            assertEquals(0, edgeCounts(rockDag.indicesOf(rockDag.cut(t))).values.count { it % 2 == 1 }, "crack at $t")
        }
    }

    @Test
    fun unlockedSimplificationCracksASeam() {
        // two halves of one grid simplified separately: unlocked, the shared seam disagrees; locked, it matches
        val (p, idx) = ClusterLod.torus(64, 32)
        val half = idx.size / 2
        val a = idx.copyOfRange(0, half); val b = idx.copyOfRange(half, idx.size)
        fun seamOk(lock: Boolean): Boolean {
            val sa = ClusterLod.simplify(p, a, a.size / 4 / 3 * 3, lock).first
            val sb = ClusterLod.simplify(p, b, b.size / 4 / 3 * 3, lock).first
            return edgeCounts(sa + sb).values.all { it == 2 }
        }
        assertTrue(seamOk(true))
        assertTrue(!seamOk(false))
    }
}
