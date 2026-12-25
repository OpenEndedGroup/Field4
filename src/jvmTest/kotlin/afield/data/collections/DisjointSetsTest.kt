package afield.data.collections

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Which element names a set is observable in the order callers list their groups, so it is pinned here. */
class DisjointSetsTest {
    @Test
    fun theSecondArgumentsRootNamesTheSet() {
        val sets = DisjointSets(5)
        sets.union(0, 1)
        sets.union(2, 3)
        sets.union(1, 3)
        sets.union(3, 0)
        assertContentEquals(intArrayOf(3, 3, 3, 3, 4), IntArray(5) { sets.find(it) })
    }

    @Test
    fun byRankTheDeeperTreeNamesTheSetAndTiesGoToTheFirst() {
        val sets = RankedDisjointSets(5)
        assertTrue(sets.union(0, 1))
        assertTrue(sets.union(2, 0))
        assertTrue(sets.union(3, 4))
        assertTrue(sets.union(3, 2))
        assertFalse(sets.union(4, 1))
        assertContentEquals(intArrayOf(3, 3, 3, 3, 3), IntArray(5) { sets.find(it) })
    }
}
