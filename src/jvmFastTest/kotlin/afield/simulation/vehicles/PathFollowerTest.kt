package afield.simulation.vehicles

import afield.geometry.path.FLine
import afield.geometry.path.planning.*
import kotlin.math.*
import kotlin.test.*

class PathFollowerTest {
    private fun wall(x0: Double, y0: Double, x1: Double, y1: Double) =
        FLine().moveTo(x0, y0).lineTo(x1, y0).lineTo(x1, y1).lineTo(x0, y1).also { it.close() }

    /** The Pacejka car drives a flat-output plan through walls and stays close to it. */
    @Test
    fun carTracksAFlatPlanThroughWalls() {
        val walls = [wall(25.0, 0.0, 28.0, 30.0), wall(52.0, 18.0, 55.0, 48.0)]
        val world = FlatWorld(walls, 0.0, 0.0, 80.0, 48.0, clearance = 2.5)
        val bare = FlatWorld(walls, 0.0, 0.0, 80.0, 48.0)
        val start = CarState(5.0, 5.0, 0.0, 5.0)
        val goal = CarState(72.0, 42.0, PI / 2, 5.0)
        val plan = planFlat(start, goal, world, r = 3, rho = 300.0, seed = 3L, iterations = 6000, maxEdge = 16.0,
            minSpeed = 3.0, maxSpeed = 7.0, speedLimit = 9.0, curvatureLimit = 1.0 / 5, lateralAccelerationLimit = 4.0)
        assertTrue(plan.found, "no plan; tree ${plan.tree.size} edges, furthest x ${plan.tree.maxOfOrNull { it.end.x }}, y ${plan.tree.maxOfOrNull { it.end.y }}")
        val path = plan.toFLine(64)
        val follower = PathFollower(path)
        val car = Car()
        car.place(start.x, start.y, start.heading, start.speed)
        var worst = 0.0
        var sumSq = 0.0
        var n = 0
        var hit = -1.0
        while (!follower.finished && car.time < plan.duration * 2 + 10) {
            follower.drive(car, car.dt)
            car.step()
            val e = follower.distanceTo(car.x, car.y)
            worst = max(worst, e); sumSq += e * e; n++
            if (hit < 0 && !bare.free(car.x, car.y)) hit = car.time
        }
        val rms = sqrt(sumSq / n)
        println("plan ${plan.path.size} legs ${plan.duration} s, driven ${car.time} s, worst ${worst} m, rms ${rms} m, top speed ${path.nodes.maxOf { it.flatSpeed!! }}")
        assertTrue(hit < 0, "car hit a wall at t=$hit")
        assertTrue(follower.finished, "did not reach the end in ${car.time} s")
        assertTrue(worst < 1.0, "worst tracking error $worst m")
        assertTrue(rms < 0.3, "rms tracking error $rms m")
    }

    /** Shortcutting never makes a plan dearer and keeps the ends. */
    @Test
    fun shortcutKeepsEndsAndLowersCost() {
        val world = FlatWorld([wall(3.0, 0.0, 3.6, 7.0)], 0.0, 0.0, 10.0, 10.0, clearance = 0.3)
        val start = CarState(1.0, 1.0, PI / 2, 0.5)
        val goal = CarState(9.0, 9.0, PI / 2, 0.5)
        val raw = planFlat(start, goal, world, seed = 11L, iterations = 1500, maxEdge = 2.5, shortcut = false)
        val cut = planFlat(start, goal, world, seed = 11L, iterations = 1500, maxEdge = 2.5, shortcut = true)
        assertTrue(raw.found && cut.found)
        assertTrue(cut.cost <= raw.cost + 1e-9, "shortcut ${cut.cost} vs ${raw.cost}")
        assertTrue(cut.path.size <= raw.path.size)
        assertEquals(start, cut.path.first().start)
        assertEquals(goal, cut.path.last().end)
    }
}
