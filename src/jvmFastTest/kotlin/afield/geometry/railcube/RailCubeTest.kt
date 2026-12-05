package afield.geometry.railcube

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Rail Cube against the figures published at https://chen.cat/prolog/railcube/. */
class RailCubeTest {
    @Test
    fun theFortySevenPointTrefoilScoresAsPublished() {
        val layout = RailLayout.parse(RailCube.TREFOIL_47)
        assertTrue(layout.valid, layout.failure)
        val m = layout.metrics()
        println(m)
        assertEquals(32, m.closeCalls)
        assertEquals(15, m.orientations)
        assertEquals(1, m.repeats)
        assertEquals(9, m.longestSide)
        assertEquals(V3i(9, 7, 6), m.size)
        assertTrue(m.knot)
        assertEquals(listOf(1L, -1L, 1L), m.alexander, "a trefoil's Alexander polynomial is t^2 - t + 1")
        assertEquals(47, m.score)
    }

    @Test
    fun theCanonicalFormIsTheSameLayout() {
        // The page canonicalises the 47-point string to this one (a reversal and a different start).
        val m = RailLayout.parse("XSILISISOLILLSXSORRSRSOSSSISSIRSISIO").metrics()
        assertEquals(47, m.score)
    }

    @Test
    fun theArticleTrackIsValid() {
        val layout = RailLayout.parse(RailCube.ARTICLE_42)
        assertTrue(layout.valid, layout.failure)
        println(layout.metrics())
        assertEquals(42, layout.metrics().score)
    }

    @Test
    fun brokenTracksSayWhy() {
        val layout = RailLayout.parse("XSSSS")
        assertFalse(layout.valid)
        println(layout.failure)
    }
}

class RailCubeSearchTest {
    /** Small sets, each counted with and without pruning: the pruning must not lose a layout. */
    private val small = listOf(
        RailInventory(4, 3, 3, 0, 0),
        RailInventory(4, 3, 3, 0, 2),
        RailInventory(4, 3, 3, 2, 0),
        RailInventory(4, 1, 3, 4, 0),
        RailInventory(2, 3, 3, 2, 2),
    )

    @Test
    fun pruningLosesNoLayout() {
        for (inv in small) {
            val fast = RailCubeSearch(inv).also { it.runToEnd() }
            val slow = RailCubeSearch(inv, prune = false).also { it.runToEnd() }
            println("COUNT $inv ${fast.solutionCount} layouts, ${fast.nodes} nodes pruned vs ${slow.nodes} unpruned")
            assertEquals(slow.solutionCount, fast.solutionCount, "$inv")
            assertEquals(slow.solutions.map { it.route }.toSet(), fast.solutions.map { it.route }.toSet())
            for (f in fast.solutions) assertTrue(RailLayout.parse(f.route).valid, f.route)
        }
    }

    /** The search's own form of a track: starting at the cross pass after which the train returns heading +y. */
    private fun searchForm(track: String): String? {
        val xs = track.indices.filter { track[it] == 'X' }
        return xs.map { track.substring(it) + track.substring(0, it) }.firstOrNull { form ->
            val l = RailLayout.parse(form)
            l.valid && l.placed.last { it.piece == RailPiece.X }.entry.orientation.heading == V3i(0, 1, 0)
        }
    }

    @Test
    fun everyLayoutIsFoundInBothDirections() {
        // The page counts a layout and its reversal once; the search, walking from the cross, finds both
        // (one string when the layout is its own reversal, like the flat figure eight XSRRRSXSLLLS).
        for (inv in small) {
            val found = RailCubeSearch(inv).also { it.runToEnd() }.solutions.map { it.route }.toSet()
            // Reversal swaps left and right curves, so the reversed layouts use the swapped set.
            val swapped = RailCubeSearch(inv.copy(l = inv.r, r = inv.l)).also { it.runToEnd() }.solutions.map { it.route }.toSet()
            for (route in found) {
                val reversed = route.reversed().map { when (it) { 'L' -> 'R'; 'R' -> 'L'; else -> it } }.joinToString("")
                val form = searchForm(reversed)
                assertTrue(form != null && form in swapped, "$route reversed is $reversed")
            }
        }
    }

    @Test
    fun theSearchFindsTheTrefoilFromItsFirstHalf() {
        // The page's canonical form of the 47-point layout; the search completes it from 22 blocks.
        val canonical = "XSILISISOLILLSXSORRSRSOSSSISSIRSISIO"
        val search = RailCubeSearch(RailInventory.STANDARD, prefix = canonical.substring(1, 22))
        search.runToEnd()
        println("COMPLETIONS ${search.solutionCount} in ${search.nodes} nodes")
        assertTrue(search.solutions.any { it.route == canonical })
        val best = RailCubeSearch(RailInventory.STANDARD, mode = RailCubeSearch.Mode.BEST, prefix = canonical.substring(1, 22))
        best.runToEnd()
        println("BEST ${best.bestScore} ${best.solutions.map { it.route }}")
        assertEquals(47, best.bestScore)
    }
}
