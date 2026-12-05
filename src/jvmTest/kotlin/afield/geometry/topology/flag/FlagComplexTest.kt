package afield.geometry.topology.flag

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FlagComplexTest {
    @Test fun cycleHasOneLoopAndIsStuck() {
        val c4 = FlagGraph.cycle(4)
        assertEquals(listOf(1, 1), c4.homology(2))
        assertEquals(listOf(1, 1), c4.homology(3))
        assertFalse(c4.reducesToPoint())
        assertEquals(4, FlagReducer.reduce(c4).end.vertices.size)
    }

    @Test fun coneReduces() {
        val cone = FlagGraph.cone(FlagGraph.cycle(5))
        assertEquals(listOf(1, 0, 0), cone.homology())
        val trace = FlagReducer.reduce(cone)
        assertTrue(trace.reachedPoint)
        assertTrue(trace.steps.isNotEmpty())
    }

    @Test fun octahedronIsASphere() {
        val o = FlagGraph.octahedron()
        assertEquals(12, o.edges.size)
        assertEquals(listOf(1, 0, 1), o.homology(2))
        assertEquals(listOf(1, 0, 1), o.homology(3))
        assertFalse(o.reducesToPoint())
    }

    @Test fun tetrahedronCliquesAndPath() {
        val k4 = FlagGraph.of(4, listOf(0 to 1, 0 to 2, 0 to 3, 1 to 2, 1 to 3, 2 to 3))
        assertEquals(listOf(4, 6, 4, 1), k4.cliques().map { it.size })
        assertTrue(FlagGraph.of(4, listOf(0 to 1, 1 to 2, 2 to 3)).reducesToPoint())
        assertEquals(listOf(2, 0), FlagGraph.of(4, listOf(0 to 1, 2 to 3)).homology())
    }

    @Test fun g14aIsAcyclicButStuck() {
        val g = FlagExamples.g14a
        assertEquals(14, g.vertices.size)
        assertEquals(44, g.edges.size)
        assertTrue(g.isAcyclic(2))
        assertTrue(g.isAcyclic(3))
        assertTrue(FlagReducer.candidates(g).isEmpty())
        assertFalse(g.reducesToPoint())
    }

    @Test fun g14aPlusEdgeReducesToAPoint() {
        val g = FlagExamples.g14aPlus
        assertEquals(45, g.edges.size)
        assertEquals(listOf(5, 8, 10, 12, 13), g.edgeLink(0, 1).vertices)
        assertTrue(g.reducesToPoint())
    }

    @Test fun g13IsF2AcyclicWithF3Homology() {
        val g = FlagExamples.g13
        assertEquals(40, g.edges.size)
        assertTrue(g.isAcyclic(2))
        assertFalse(g.isAcyclic(3))
        assertEquals(1, g.homology(3)[1])
        assertFalse(g.reducesToPoint())
    }
}

class FlagReducerTraceTest {
    @Test fun traceStepsEndWhereTheySay() {
        val trace = FlagReducer.reduce(FlagExamples.g14aPlus)
        var g = trace.start
        for (s in trace.steps) { assertEquals(g, s.before); g = s.after }
        assertEquals(trace.end, g)
        println("g14a+01: ${trace.steps.size} steps, first ${trace.steps.first()}; greedy ends with ${FlagReducer.reduceGreedy(FlagExamples.g14aPlus).end}")
    }
}

class FlagRandomSweepTest {
    /** Below thirteen vertices an F2-acyclic clique complex is contractible and (below fourteen) reduces, per arXiv:2611.37649. */
    @Test fun smallRandomGraphsReduceExactlyWhenAcyclic() {
        val random = java.util.Random(7)
        for (n in 5..9) repeat(300) {
            val g = FlagGraph.random(n, 0.5, random)
            assertEquals(g.isAcyclic(2), g.reducesToPoint(), "n=$n ${g.edges}")
        }
    }
}
