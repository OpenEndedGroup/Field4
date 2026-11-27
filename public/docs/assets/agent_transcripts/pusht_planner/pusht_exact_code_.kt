import afield.ai.planning.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

// The goal pose. Move a slider while it runs and the planner replans from where the T is.
var gx = 0.62
var gy = 0.6
var ga = 1.2
var useSubgoals = false
var changed = true
slider("goal x", 0.15, 0.85, initialValue = gx) {
    gx = it
    changed = true
}
slider("goal y", 0.15, 0.85, initialValue = gy) {
    gy = it
    changed = true
}
slider("goal angle", -3.14, 3.14, initialValue = ga) {
    ga = it
    changed = true
}
checkbox("subgoals", useSubgoals) {
    useSubgoals = it
    changed = true
}

val world = PushT.at(0.4, 0.38, 0.0, 0.4, 0.2)
val planner = CemPlanner(PlanningModel.Exact)
val tolerance = PushTTolerance()
val trail = ArrayList<DoubleArray>()
var waypoints = listOf<DoubleArray>()
var next = 0

loop {
    val goal = doubleArrayOf(gx, gy, ga)
    if (changed) {
        changed = false
        planner.reset()
        trail.clear()
        waypoints = if (useSubgoals) subgoals(world.pose, goal) else listOf(goal)
        next = 0
    }
    val done = tolerance.reached(world, goal)
    if (!done) {
        while (next < waypoints.size - 1 && tolerance.loosened(3.0).reached(world, waypoints[next])) next++
        val target = waypoints[next]
        // a decision is tens of thousands of imagined steps: off the runloop
        val a = withContext(Dispatchers.Default) { planner.act(world, target, keepFan = true) }
        world.step(a[0], a[1])
        trail += world.state.copyOf()
    }
    showPlane(
        pushTScene(world, goal, if (done) null else planner, trail, if (useSubgoals) waypoints else listOf()),
        title = if (done) "on target" else "planning with the exact simulation",
        width = 520,
        height = 520,
        window = Rect(0.0, 0.0, 1.0, 1.0),
        interactive = false,
        yUp = true,
    )
    delay(if (done) 200 else 30)
}
