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
