package afield.data.collections

/**
 * Union-find over `0 until size`. [union] always hangs the root of its first argument under the root of
 * its second, so which element ends up naming a set depends only on the order of the calls.
 */
internal class DisjointSets(size: Int) {
    private val parent = IntArray(size) { it }

    /** The root naming the set that holds [x]; the path walked is pointed straight at it. */
    fun find(x: Int): Int {
        var root = x
        while (parent[root] != root) root = parent[root]
        var walk = x
        while (parent[walk] != root) {
            val next = parent[walk]
            parent[walk] = root
            walk = next
        }
        return root
    }

    /** Joins the sets holding [a] and [b]; the root of [b]'s set names the result. */
    fun union(a: Int, b: Int) {
        val rootA = find(a)
        val rootB = find(b)
        parent[rootA] = rootB
    }
}

/**
 * Union-find over `0 until size`, joined by rank: the shallower tree hangs under the deeper, and on a tie
 * the second argument's root goes under the first's.
 */
internal class RankedDisjointSets(size: Int) {
    private val parent = IntArray(size) { it }
    private val rank = IntArray(size)

    /** The root naming the set that holds [x]; the path walked is pointed straight at it. */
    fun find(x: Int): Int {
        if (parent[x] != x) parent[x] = find(parent[x])
        return parent[x]
    }

    /** Joins the sets holding [a] and [b], and says whether they were separate. */
    fun union(a: Int, b: Int): Boolean {
        val rootA = find(a)
        val rootB = find(b)
        if (rootA == rootB) return false
        when {
            rank[rootA] < rank[rootB] -> parent[rootA] = rootB
            rank[rootA] > rank[rootB] -> parent[rootB] = rootA
            else -> {
                parent[rootB] = rootA
                rank[rootA]++
            }
        }
        return true
    }
}
