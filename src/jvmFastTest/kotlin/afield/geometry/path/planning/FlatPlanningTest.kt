package afield.geometry.path.planning

import afield.geometry.path.FLine
import kotlin.math.*
import kotlin.test.*

class FlatPlanningTest {
    private val a = CarState(0.0, 0.0, 0.0, 1.0, 0.3, 0.2)
    private val b = CarState(4.0, 3.0, PI / 2, 1.5, -0.2, -0.4)

    @Test fun steeringMatchesEndpointsAndDerivatives() {
        for (r in 1..4) {
            val s = FlatPlanning.steer(a, b, 2.7, r)
            val da = a.flatDerivatives(r)
            val db = b.flatDerivatives(r)
            for (k in 0 until r) {
                val p0 = s.derivative(k, 0.0)
                val p1 = s.derivative(k, s.duration)
                for (c in 0..1) {
                    assertEquals(da[k][c], p0[c], 1e-9, "r=$r k=$k start")
                    assertEquals(db[k][c], p1[c], 1e-9, "r=$r k=$k end")
                }
            }
        }
    }

    @Test fun closedFormEffortMatchesNumericalIntegral() {
        for (r in 1..4) {
            val s = FlatPlanning.steer(a, b, 3.1, r)
            val n = 20000
            var sum = 0.0
            for (i in 0 until n) {
                val d = s.derivative(r, (i + 0.5) / n * s.duration)
                sum += (d[0] * d[0] + d[1] * d[1]) * s.duration / n
            }
            assertEquals(sum, s.effort, 1e-6 * max(1.0, sum), "r=$r")
        }
    }

    @Test fun optimalDurationIsAMinimumOfTheCost() {
        for (r in 1..4) for (rho in listOf(0.1, 1.0, 10.0)) {
            val t = FlatPlanning.optimalDuration(a, b, r, rho)
            val j = FlatPlanning.cost(a, b, r, rho, t)
            for (f in listOf(0.9, 0.99, 1.01, 1.1)) assertTrue(FlatPlanning.cost(a, b, r, rho, t * f) > j, "r=$r rho=$rho f=$f")
            // and the global one over a log grid
            for (i in -300..300) assertTrue(FlatPlanning.cost(a, b, r, rho, t * 10.0.pow(i / 100.0)) >= j - 1e-9)
        }
    }

    @Test fun rOneHasTheTextbookDuration() {
        val p = CarState(0.0, 0.0, 0.0, 0.0)
        val q = CarState(3.0, 4.0, 0.0, 0.0)
        assertEquals(5.0 / sqrt(4.0), FlatPlanning.optimalDuration(p, q, 1, 4.0), 1e-9)
    }

    @Test fun rootsOfAKnownPolynomial() {
        // (x-1)(x-2)(x+3) = x^3 - 7x + 6
        val roots = FlatPlanning.polynomialRoots(doubleArrayOf(6.0, -7.0, 0.0, 1.0)).map { it.first }.sorted()
        assertEquals(-3.0, roots[0], 1e-9); assertEquals(1.0, roots[1], 1e-9); assertEquals(2.0, roots[2], 1e-9)
    }

    @Test fun headingAndSpeedComeBackOut() {
        val s = FlatPlanning.steer(a, b, 3, 1.0)
        assertEquals(a.heading, s.heading(0.0), 1e-9)
        assertEquals(b.heading, s.heading(s.duration), 1e-9)
        assertEquals(b.speed, s.speed(s.duration), 1e-9)
        assertEquals(b.curvature, s.curvature(s.duration), 1e-9)
        val f = s.toFLine(20)
        assertEquals(21, f.nodes.size)
        assertEquals(s.duration, f.nodes.last().flatTravelTime!!, 1e-12)
    }

    @Test fun headingIsLostAtRest() {
        val east = CarState(0.0, 0.0, 0.0, 0.0)
        val west = CarState(0.0, 0.0, PI, 0.0)
        val goal = CarState(-3.0, 1.0, PI, 1.0)
        val s1 = FlatPlanning.steer(east, goal, 2, 1.0)
        val s2 = FlatPlanning.steer(west, goal, 2, 1.0)
        assertEquals(s1.duration, s2.duration, 1e-12)
        val h = s1.heading(0.0)
        assertEquals(h, s2.heading(0.0), 1e-9)
        assertTrue(abs(h) > 1.0, "a car at rest facing east still leaves westward")
    }

    private fun rect(x0: Double, y0: Double, x1: Double, y1: Double) =
        FLine().moveTo(x0, y0).lineTo(x1, y0).lineTo(x1, y1).lineTo(x0, y1).also { it.close() }

    @Test fun plannerFindsACollisionFreePathThroughAMaze() {
        val walls = listOf(rect(3.0, 0.0, 3.6, 7.0), rect(6.4, 3.0, 7.0, 10.0))
        val world = FlatWorld(walls, 0.0, 0.0, 10.0, 10.0, clearance = 0.3)
        val start = CarState(1.0, 1.0, PI / 2, 0.5)
        val goal = CarState(9.0, 9.0, PI / 2, 0.5)
        val plan = planFlat(start, goal, world, r = 3, rho = 1.0, seed = 7L, iterations = 3000, maxEdge = 2.5)
        assertTrue(plan.found, "no plan in ${plan.iterations} iterations, tree ${plan.tree.size}")
        val f = plan.toFLine(64)
        for (n in f.nodes) assertTrue(world.free(n.to.x.toDouble(), n.to.y.toDouble()), "node ${n.to} collides")
        val first = f.nodes.first().to
        val last = f.nodes.last().to
        assertEquals(1.0, first.x.toDouble(), 1e-5); assertEquals(9.0, last.y.toDouble(), 1e-5)
        // continuity between edges: heading and speed agree at each joint
        for ((p, q) in plan.path.zipWithNext()) {
            assertEquals(p.speed(p.duration), q.speed(0.0), 1e-9)
            assertEquals(p.heading(p.duration), q.heading(0.0), 1e-9)
        }
        val again = planFlat(start, goal, world, r = 3, rho = 1.0, seed = 7L, iterations = 3000, maxEdge = 2.5)
        assertEquals(plan.cost, again.cost, 0.0, "seeded runs agree")
    }
}
