import afield.ai.planning.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

var gx = 0.62
var gy = 0.6
var ga = 1.2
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

val pushT = fromContextWithNameOrNull<PushTModels>("pushT") ?: error("connect this box beneath box 2")
val model = pushT.model ?: error("run box 2 first and wait for it to finish training")
val memory = pushT.memory
val world = PushT.at(0.4, 0.38, 0.0, 0.4, 0.2)
val planner = CemPlanner(PlanningModel.Learned(model))
val trail = ArrayList<DoubleArray>()

loop {
    val goal = doubleArrayOf(gx, gy, ga)
    if (changed) {
        changed = false
        planner.reset()
        trail.clear()
    }
    val done = PushTTolerance().reached(world, goal)
    if (!done) {
        val a = withContext(Dispatchers.Default) { planner.act(world, goal, keepFan = true) }
        world.step(a[0], a[1])
        trail += world.state.copyOf()
    }
    showPlane(
        pushTScene(world, goal, if (done) null else planner, trail),
        title = if (done) "on target" else "planning in the learned latent (pusher paths only)",
        width = 520,
        height = 520,
        window = Rect(0.0, 0.0, 1.0, 1.0),
        interactive = false,
        yUp = true,
    )
    delay(if (done) 200 else 30)
}
