package afield.geometry.topology.flag

import afield.geometry.path.FLine
import afield.math.linalg.Vec4
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Graphs read as flag (clique) complexes, Ivashchenko reductions, and homology over a prime field.
 *
 * The clique complex of a graph has a simplex for every set of mutually adjacent vertices: edges,
 * filled triangles, solid tetrahedra and so on. [FlagGraph.homology] counts its holes in each
 * dimension (Betti numbers over F2, F3 or any prime), by Gaussian elimination on the boundary
 * matrices. [FlagGraph.reducesToPoint] asks whether the graph can be shrunk to one vertex by
 * deleting, one at a time, a vertex whose neighbourhood itself reduces to a point, or an edge whose
 * endpoints' common neighbourhood does. Each such deletion keeps the clique complex's homotopy type,
 * so a graph that reduces to a point has a contractible clique complex; the converse fails, and
 * the smallest counterexamples have 14 vertices ([FlagExamples.g14a]). [FlagReducer.reduce] records
 * every deletion so it can be drawn. The worked account is `public/docs/flag_complexes.md`, after
 * Espinoza, Frías-Armenta, Hernández-Amador and Hernández-Hernández, "Graph reductions and the
 * topology of flag complexes" (arXiv:2611.37649, CC BY 4.0).
 */
class FlagGraph(vertices: Collection<Int>, edges: Collection<Pair<Int, Int>>) {
    /** The vertices, ascending. */
    val vertices: List<Int> = vertices.toSortedSet().toList()
    private val adjacency: Map<Int, Set<Int>>

    init {
        val adj = this.vertices.associateWith { mutableSetOf<Int>() }
        for ((a, b) in edges) {
            require(a != b) { "loop at $a" }
            require(a in adj && b in adj) { "edge $a-$b uses a vertex not in the graph" }
            adj.getValue(a).add(b); adj.getValue(b).add(a)
        }
        adjacency = adj
    }

    /** Every edge once, as (smaller, larger). */
    val edges: List<Pair<Int, Int>> get() = vertices.flatMap { a -> neighbours(a).filter { it > a }.sorted().map { a to it } }

    /** The vertices adjacent to [v]. */
    fun neighbours(v: Int): Set<Int> = adjacency[v] ?: emptySet()

    fun hasEdge(a: Int, b: Int) = b in neighbours(a)

    /** The subgraph induced on [keep]. */
    fun induced(keep: Collection<Int>): FlagGraph {
        val k = keep.toSet()
        return FlagGraph(k, k.flatMap { a -> neighbours(a).filter { it in k && it > a }.map { a to it } })
    }

    /** The link of [v]: the subgraph induced on its neighbours. */
    fun link(v: Int): FlagGraph = induced(neighbours(v))

    /** The link of the edge [a]-[b]: the subgraph induced on the vertices adjacent to both. */
    fun edgeLink(a: Int, b: Int): FlagGraph = induced(neighbours(a).intersect(neighbours(b)))

    fun minusVertex(v: Int) = FlagGraph(vertices - v, edges.filter { it.first != v && it.second != v })
    fun minusEdge(a: Int, b: Int) = FlagGraph(vertices, edges.filter { it != minOf(a, b) to maxOf(a, b) })
    fun plusEdge(a: Int, b: Int) = FlagGraph(vertices, edges + (minOf(a, b) to maxOf(a, b)))

    /** Every clique (simplex of the clique complex), each as an ascending list, grouped by dimension: index 0 holds the vertices. */
    fun cliques(): List<List<List<Int>>> {
        val out = mutableListOf<MutableList<List<Int>>>()
        fun grow(clique: List<Int>, candidates: List<Int>) {
            while (out.size < clique.size) out.add(mutableListOf())
            if (clique.isNotEmpty()) out[clique.size - 1].add(clique)
            candidates.forEachIndexed { i, c ->
                grow(clique + c, candidates.drop(i + 1).filter { hasEdge(c, it) })
            }
        }
        grow(emptyList(), vertices)
        return out
    }

    /**
     * Betti numbers of the clique complex over the field with [p] elements (p prime): index d is
     * the number of independent d-dimensional holes; index 0 counts the connected pieces.
     */
    fun homology(p: Int = 2): List<Int> {
        require(p >= 2 && (2 until p).none { p % it == 0 }) { "p must be prime, got $p" }
        val simplices = cliques()
        if (simplices.isEmpty()) return emptyList()
        // rank of the boundary map from dimension d to d-1, for d >= 1
        val ranks = IntArray(simplices.size + 1)
        for (d in 1 until simplices.size) {
            val index = simplices[d - 1].withIndex().associate { (i, s) -> s to i }
            val rows = simplices[d].map { s ->
                IntArray(simplices[d - 1].size).also { row ->
                    for (j in s.indices) {
                        val face = s.filterIndexed { k, _ -> k != j }
                        row[index.getValue(face)] = if (j % 2 == 0) 1 else p - 1
                    }
                }
            }
            ranks[d] = rankModP(rows, p)
        }
        return simplices.indices.map { d -> simplices[d].size - ranks[d] - ranks[d + 1] }
    }

    /** True when the clique complex has the homology of a point over F[p]. */
    fun isAcyclic(p: Int = 2): Boolean = homology(p).let { it.isNotEmpty() && it[0] == 1 && it.drop(1).all { b -> b == 0 } }

    /** True when deletions of vertices and edges with point-reducible links shrink the graph to a single vertex. See [FlagReducer]. */
    fun reducesToPoint(): Boolean = FlagReducer.reduce(this).reachedPoint

    override fun equals(other: Any?) = other is FlagGraph && other.vertices == vertices && other.edges == edges
    override fun hashCode() = vertices.hashCode() * 31 + edges.hashCode()
    override fun toString() = "FlagGraph(${vertices.size} vertices, ${edges.size} edges)"

    companion object {
        /** A graph on vertices 0 until [n]. */
        fun of(n: Int, edges: Collection<Pair<Int, Int>>) = FlagGraph((0 until n).toList(), edges)

        /** A graph from rows of "higher neighbours": row i lists the neighbours of i with labels greater than i, as in the paper's tables. */
        fun fromHigherNeighbours(rows: List<List<Int>>) = of(rows.size, rows.flatMapIndexed { i, r -> r.map { i to it } })

        /** The cycle on [n] vertices. */
        fun cycle(n: Int) = of(n, (0 until n).map { it to (it + 1) % n })

        /** The cone over [g]: a new vertex joined to every vertex of g. */
        fun cone(g: FlagGraph): FlagGraph {
            val apex = (g.vertices.maxOrNull() ?: -1) + 1
            return FlagGraph(g.vertices + apex, g.edges + g.vertices.map { it to apex })
        }

        /** The octahedron: three pairs of opposite vertices, every vertex joined to all but its opposite. Its clique complex is a sphere. */
        fun octahedron() = of(6, (0 until 6).flatMap { a -> (a + 1 until 6).filter { b -> b != a + 3 }.map { a to it } })

        /** An Erdős–Rényi graph on [n] vertices with edge probability [p]. */
        fun random(n: Int, p: Double, random: java.util.Random) =
            of(n, (0 until n).flatMap { a -> (a + 1 until n).filter { random.nextDouble() < p }.map { a to it } })

        private fun rankModP(rows: List<IntArray>, p: Int): Int {
            val m = rows.map { it.copyOf() }
            if (m.isEmpty()) return 0
            val cols = m[0].size
            var rank = 0
            for (c in 0 until cols) {
                val pivot = (rank until m.size).firstOrNull { m[it][c] != 0 } ?: continue
                val tmp = m[pivot]; (m as MutableList)[pivot] = m[rank]; m[rank] = tmp
                val inv = inverseModP(m[rank][c], p)
                for (k in 0 until cols) m[rank][k] = m[rank][k] * inv % p
                for (r in m.indices) if (r != rank && m[r][c] != 0) {
                    val f = m[r][c]
                    for (k in 0 until cols) m[r][k] = ((m[r][k] - f * m[rank][k]) % p + p) % p
                }
                rank++
                if (rank == m.size) break
            }
            return rank
        }

        private fun inverseModP(a: Int, p: Int): Int = (1 until p).first { a * it % p == 1 }
    }
}

/** One deletion made by [FlagReducer]: a vertex (when [edge] is null) or an edge, its link, and the graph it was deleted from. */
data class ReductionStep(val before: FlagGraph, val vertex: Int?, val edge: Pair<Int, Int>?, val link: FlagGraph) {
    /** The graph after the deletion. */
    val after: FlagGraph get() = if (vertex != null) before.minusVertex(vertex) else before.minusEdge(edge!!.first, edge.second)
    override fun toString() = if (vertex != null) "delete vertex $vertex (link ${link.vertices})" else "delete edge ${edge!!.first}-${edge.second} (link ${link.vertices})"
}

/** What [FlagReducer.reduce] did: every step, and the graph it ended on. */
data class ReductionTrace(val start: FlagGraph, val steps: List<ReductionStep>, val end: FlagGraph) {
    /** True when the reduction reached a single vertex. */
    val reachedPoint: Boolean get() = end.vertices.size == 1
}

/**
 * Ivashchenko-style reductions that only delete. A vertex can go when its link reduces to a point;
 * an edge can go when the link of the edge (the common neighbours of its endpoints) reduces to a
 * point. "Reduces to a point" is the same question asked of the smaller graph, so the check is
 * recursive; results are memoised by graph.
 *
 * [reduceGreedy] deletes the first deletable vertex (lowest label), else the first deletable
 * edge, and repeats until one vertex is left or nothing can go. Greedy can walk into a dead end:
 * deleting an edge can undo the very edge that made the graph reducible. [reduce] searches instead,
 * backing out of dead ends (remembered by graph), and returns a sequence to a point when one exists;
 * it does not search a graph with homology over F2, since no deletion can remove a hole.
 * Each deletion keeps the clique complex's homotopy type, so where the search gets stuck is a graph
 * with the same topology but no way down.
 */
object FlagReducer {
    private val memo = java.util.concurrent.ConcurrentHashMap<FlagGraph, Boolean>()
    private val deadEnds: MutableSet<FlagGraph> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /**
     * Search for a sequence of deletions that ends on a single vertex. When there is none, the
     * trace holds the greedy run ([reduceGreedy]) so it still shows where the reductions stop.
     */
    fun reduce(graph: FlagGraph): ReductionTrace {
        val path = mutableListOf<ReductionStep>()
        fun search(g: FlagGraph): Boolean {
            if (g.vertices.size == 1) return true
            if (g in deadEnds) return false
            for (step in candidates(g)) {
                path.add(step)
                if (search(step.after)) return true
                path.removeAt(path.size - 1)
            }
            deadEnds.add(g)
            return false
        }
        // Deletions keep the homotopy type, so a graph with homology cannot reach a point: skip the search.
        val found = graph.vertices.size == 1 || (graph.isAcyclic(2) && search(graph))
        return if (found) ReductionTrace(graph, path.toList(), path.lastOrNull()?.after ?: graph) else reduceGreedy(graph)
    }

    /** Reduce [graph] greedily, always taking [nextStep], recording each deletion. */
    fun reduceGreedy(graph: FlagGraph): ReductionTrace {
        val steps = mutableListOf<ReductionStep>()
        var g = graph
        while (g.vertices.size > 1) {
            val step = nextStep(g) ?: break
            steps.add(step)
            g = step.after
        }
        return ReductionTrace(graph, steps, g)
    }

    /** The first available deletion in [g], or null when there is none. */
    fun nextStep(g: FlagGraph): ReductionStep? {
        for (v in g.vertices) {
            val l = g.link(v)
            if (point(l)) return ReductionStep(g, v, null, l)
        }
        for ((a, b) in g.edges) {
            val l = g.edgeLink(a, b)
            if (point(l)) return ReductionStep(g, null, a to b, l)
        }
        return null
    }

    /** Every vertex and edge of [g] that could be deleted now. */
    fun candidates(g: FlagGraph): List<ReductionStep> =
        g.vertices.mapNotNull { v -> g.link(v).takeIf(::point)?.let { ReductionStep(g, v, null, it) } } +
            g.edges.mapNotNull { (a, b) -> g.edgeLink(a, b).takeIf(::point)?.let { ReductionStep(g, null, a to b, it) } }

    private fun point(g: FlagGraph): Boolean {
        if (g.vertices.isEmpty()) return false
        if (g.vertices.size == 1) return true
        if (g.vertices.any { g.neighbours(it).size == g.vertices.size - 1 }) return true // a cone
        memo[g]?.let { return it }
        val r = reduce(g).reachedPoint
        memo[g] = r
        return r
    }
}

/** The graphs from Table 1 of arXiv:2611.37649 (Espinoza, Frías-Armenta, Hernández-Amador, Hernández-Hernández; CC BY 4.0), as higher-neighbour lists. */
object FlagExamples {
    /** The 14-vertex graph G14a: contractible clique complex, but no vertex or edge can be deleted. */
    val g14a: FlagGraph = FlagGraph.fromHigherNeighbours(
        listOf(
            listOf(4, 5, 8, 10, 12, 13), listOf(5, 7, 8, 10, 12, 13), listOf(6, 7, 9, 12, 13), listOf(6, 9, 10, 12, 13),
            listOf(8, 9, 11, 13), listOf(9, 10, 11, 12), listOf(7, 10, 11, 12), listOf(8, 11, 13), listOf(11, 12),
            listOf(11, 12, 13), listOf(11, 13), listOf(), listOf(), listOf(),
        ),
    )

    /** G14a with the edge 0-1 added, after which the reductions run to a point. */
    val g14aPlus: FlagGraph = g14a.plusEdge(0, 1)

    /** The 13-vertex graph G13: acyclic over F2, but its first homology over F3 is not zero. */
    val g13: FlagGraph = FlagGraph.fromHigherNeighbours(
        listOf(
            listOf(4, 5, 9, 10, 11, 12), listOf(4, 6, 8, 9, 11, 12), listOf(5, 7, 8, 9, 10, 12), listOf(6, 7, 8, 10, 11, 12),
            listOf(8, 10, 12), listOf(8, 11, 12), listOf(9, 10, 12), listOf(9, 11, 12), listOf(10, 11), listOf(10, 11),
            listOf(), listOf(), listOf(),
        ),
    )
}

/**
 * Positions for drawing: vertex i of [g] evenly around a circle of [radius] centred on ([cx], [cy]),
 * in vertex order, starting at the top.
 */
fun circleLayout(g: FlagGraph, cx: Double, cy: Double, radius: Double): Map<Int, DoubleArray> =
    g.vertices.withIndex().associate { (i, v) ->
        val a = -PI / 2 + 2 * PI * i / g.vertices.size
        v to doubleArrayOf(cx + radius * cos(a), cy + radius * sin(a))
    }

/**
 * Draw [g] at [positions] as FLines: grey edges and white vertices, with the vertices and edges of
 * [highlight] (usually a link) in [highlightColor], and [mark] (the vertex or edge about to go) in
 * [markColor]. Vertices missing from [positions] are skipped.
 */
fun FlagGraph.toFLines(
    positions: Map<Int, DoubleArray>,
    highlight: FlagGraph? = null,
    mark: Collection<Int> = emptyList(),
    highlightColor: Vec4 = Vec4(0.3f, 0.75f, 1f, 1f),
    markColor: Vec4 = Vec4(1f, 0.45f, 0.2f, 1f),
    pointSize: Double = 9.0,
): List<FLine> {
    val out = mutableListOf<FLine>()
    val markEdge = mark.size == 2 && hasEdge(mark.first(), mark.last())
    for ((a, b) in edges) {
        val pa = positions[a] ?: continue
        val pb = positions[b] ?: continue
        val (c, t) = when {
            markEdge && setOf(a, b) == mark.toSet() -> markColor to 3.5
            highlight != null && highlight.hasEdge(a, b) -> highlightColor to 3.0
            else -> Vec4(0.6f, 0.6f, 0.6f, 0.7f) to 1.5
        }
        out.add(FLine().moveTo(pa[0], pa[1]).lineTo(pb[0], pb[1]).also { it.properties["color"] = c; it.properties["thickness"] = t })
    }
    for (v in vertices) {
        val p = positions[v] ?: continue
        val c = when {
            v in mark -> markColor
            highlight != null && v in highlight.vertices -> highlightColor
            else -> Vec4(0.95f, 0.95f, 0.95f, 1f)
        }
        out.add(FLine().moveTo(p[0], p[1]).also { it.properties["pointed"] = true; it.properties["pointSize"] = pointSize; it.properties["color"] = c })
    }
    return out
}
