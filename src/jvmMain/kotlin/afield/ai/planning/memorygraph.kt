@file:afield.runtime.completion.CompletionCategory("Machine learning")

package afield.ai.planning

import java.util.PriorityQueue

/**
 * Subgoals found in remembered experience rather than drawn as a straight line.
 *
 * Every remembered trajectory becomes a chain of nodes (a T pose every [stride] steps), with an
 * edge of cost 1 from each to the next: "this has been done". Any two nodes whose poses are within
 * [jumpRadius] (by [poseError]) are also joined, at cost [jumpCost]: "these are close enough to
 * treat as the same place". A start and a goal join the graph by jumps to their nearest nodes.
 * The cheapest path from start to goal is a sequence of poses each of which some real push once
 * reached from the one before, and every [spacing]-th of them is a subgoal.
 *
 * This is the memory graph of the essay this page follows: plan the long way in a graph of
 * experience, plan each short leg with the model.
 */
class MemoryGraph(
    trajectories: List<List<DoubleArray>>,
    val stride: Int = 3,
    val jumpRadius: Double = 0.05,
    val jumpCost: Double = 3.0,
) {
    val nodes: List<DoubleArray>
    private val next: IntArray
    private val jumps: Array<IntArray>

    init {
        val poses = ArrayList<DoubleArray>()
        val nx = ArrayList<Int>()
        for (t in trajectories) {
            val start = poses.size
            var i = 0
            while (i < t.size) {
                poses += doubleArrayOf(t[i][0], t[i][1], t[i][2])
                i += stride
            }
            for (k in start until poses.size) nx += if (k + 1 < poses.size) k + 1 else -1
        }
        nodes = poses
        next = nx.toIntArray()
        jumps = Array(nodes.size) { a ->
            val list = ArrayList<Int>()
            for (b in nodes.indices) if (b != a && dist(nodes[a], nodes[b]) < jumpRadius) list += b
            list.toIntArray()
        }
    }

    private fun dist(a: DoubleArray, b: DoubleArray) = poseError(a[0], a[1], a[2], b)

    /**
     * Subgoal poses from [start] to [goal], ending with [goal]; just `[goal]` when the graph offers
     * no path that is cheaper than going straight.
     */
    fun subgoals(start: DoubleArray, goal: DoubleArray, spacing: Int = 4, entry: Int = 8): List<DoubleArray> {
        val n = nodes.size
        val nearestStart = nodes.indices.sortedBy { dist(start, nodes[it]) }.take(entry)
        val nearestGoal = nodes.indices.sortedBy { dist(goal, nodes[it]) }.take(entry).toSet()
        val cost = DoubleArray(n) { Double.MAX_VALUE }
        val from = IntArray(n) { -1 }
        val queue = PriorityQueue<Pair<Double, Int>>(compareBy { it.first })
        for (s in nearestStart) {
            cost[s] = jumpCost * dist(start, nodes[s]) / jumpRadius
            queue += cost[s] to s
        }
        var best = -1
        var bestCost = Double.MAX_VALUE
        while (queue.isNotEmpty()) {
            val (c, a) = queue.poll()
            if (c > cost[a]) continue
            if (a in nearestGoal) {
                val total = c + jumpCost * dist(goal, nodes[a]) / jumpRadius
                if (total < bestCost) { bestCost = total; best = a }
            }
            fun relax(b: Int, w: Double) {
                if (c + w < cost[b]) { cost[b] = c + w; from[b] = a; queue += cost[b] to b }
            }
            if (next[a] >= 0) relax(next[a], 1.0)
            for (b in jumps[a]) relax(b, jumpCost)
        }
        if (best < 0) return listOf(goal)
        val path = ArrayList<DoubleArray>()
        var k = best
        while (k >= 0) { path += nodes[k]; k = from[k] }
        path.reverse()
        val out = path.filterIndexed { i, _ -> i > 0 && i % spacing == 0 }.toMutableList()
        out += goal
        return out
    }

    companion object {
        /** A graph of the exact planner's own pushes: [episodes] random tasks across the tiers. */
        fun fromPlannerPlay(episodes: Int = 120, length: Int = 60, seed: Int = 21) =
            MemoryGraph(plannerPlay(episodes, length, seed).map { it.first })
    }
}
