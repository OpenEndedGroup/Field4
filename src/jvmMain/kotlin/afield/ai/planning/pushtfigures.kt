@file:afield.runtime.completion.CompletionCategory("Machine learning")

package afield.ai.planning

import afield.geometry.path.FLine
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.thickness
import afield.math.linalg.Vec4
import afield.math.linalg.vec
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private fun tOutline(x: Double, y: Double, angle: Double, color: Vec4, fill: Boolean, width: Double = 1.6): FLine {
    val p = PushT.outline(x, y, angle)
    val line = FLine()
    line.moveTo(p[0], p[1])
    for (i in 1 until 8) line.lineTo(p[2 * i], p[2 * i + 1])
    line.lineTo(p[0], p[1])
    line.color = color
    line.thickness = width
    line.filled = fill
    return line
}

private fun disk(x: Double, y: Double, r: Double, color: Vec4, fill: Boolean): FLine {
    val line = FLine()
    for (i in 0..32) {
        val a = 2 * PI * i / 32
        if (i == 0) line.moveTo(x + r * cos(a), y + r * sin(a)) else line.lineTo(x + r * cos(a), y + r * sin(a))
    }
    line.color = color
    line.filled = fill
    line.thickness = 1.2
    return line
}

/**
 * The Push-T scene as FLines: the table, the goal pose (outline), the T (filled), the pusher, and,
 * when a [planner] has just decided with `keepFan = true`, the fan of sampled rollouts it scored.
 *
 * Each rollout is drawn as the pusher's imagined path, brightest for the cheapest; with the exact
 * model the T's imagined centre path is drawn too (the learned model imagines a latent, which has
 * no position to draw). [path] is the trail the T has actually followed. [subgoals] are drawn as
 * faint outlines.
 */
fun pushTScene(
    world: PushT,
    goal: DoubleArray,
    planner: CemPlanner? = null,
    path: List<DoubleArray> = emptyList(),
    subgoals: List<DoubleArray> = emptyList(),
    fanCount: Int = 60,
): List<FLine> = pushTScene(
    world, goal, planner?.lastFan.orEmpty(), planner?.options?.horizon ?: 0, planner?.options?.elites ?: 0,
    path, subgoals, fanCount,
)

/**
 * [pushTScene] with the fan given directly: [fan] is a list of rollout traces (cheapest first) of
 * [horizon] steps, the first [elites] of which are drawn bright. [fade] scales the opacity of the
 * non-elite samples, so a film can dim the samples the cross-entropy method is discarding.
 */
fun pushTScene(
    world: PushT,
    goal: DoubleArray,
    fan: List<DoubleArray>,
    horizon: Int,
    elites: Int,
    path: List<DoubleArray> = emptyList(),
    subgoals: List<DoubleArray> = emptyList(),
    fanCount: Int = 60,
    fade: Double = 1.0,
): List<FLine> {
    val out = ArrayList<FLine>()
    out += FLine().apply {
        moveTo(0.0, 0.0); lineTo(1.0, 0.0); lineTo(1.0, 1.0); lineTo(0.0, 1.0); lineTo(0.0, 0.0)
        color = vec(0.5, 0.5, 0.55, 0.6)
        thickness = 1.0
    }
    for (s in subgoals) out += tOutline(s[0], s[1], s[2], vec(0.35, 0.8, 0.45, 0.35), false, 1.0)
    out += tOutline(goal[0], goal[1], goal[2], vec(0.3, 0.85, 0.4, 1.0), false, 2.2)
    if (path.size > 1) out += FLine().apply {
        moveTo(path[0][0], path[0][1])
        for (s in path.drop(1)) lineTo(s[0], s[1])
        color = vec(0.95, 0.75, 0.3, 0.8)
        thickness = 1.4
    }
    val h = horizon
    val shown = fan.take(fanCount)
    for ((rank, trace) in shown.withIndex().reversed()) {
        val t = 1.0 - rank.toDouble() / shown.size
        val elite = rank < elites
        val pusher = FLine()
        pusher.moveTo(world.pusherX, world.pusherY)
        for (k in 0 until h) pusher.lineTo(trace[4 * k + 2], trace[4 * k + 3])
        pusher.color = if (elite) vec(0.35, 0.7, 1.0, 0.9) else vec(0.55, 0.6, 0.8, (0.12 + 0.25 * t) * fade)
        pusher.thickness = if (elite) 1.3 else 0.8
        out += pusher
        if (!trace[0].isNaN()) {
            val body = FLine()
            body.moveTo(world.x, world.y)
            for (k in 0 until h) body.lineTo(trace[4 * k], trace[4 * k + 1])
            body.color = if (elite) vec(1.0, 0.55, 0.35, 0.9) else vec(1.0, 0.6, 0.45, (0.08 + 0.2 * t) * fade)
            body.thickness = if (elite) 1.3 else 0.8
            out += body
        }
    }
    out += tOutline(world.x, world.y, world.angle, vec(0.92, 0.55, 0.25, 0.85), true)
    out += disk(world.pusherX, world.pusherY, PushT.PUSHER_RADIUS, vec(0.3, 0.6, 1.0, 1.0), true)
    return out
}
