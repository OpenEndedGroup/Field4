@file:afield.runtime.completion.CompletionCategory("Machine learning")

package afield.ai.planning

import afield.app.protocol.Rect
import afield.geometry.path.FLine
import afield.geometry.path.catmullRomCentripetal
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.thickness
import afield.math.linalg.Vec2
import afield.math.linalg.Vec4
import afield.math.linalg.vec
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * One frame of a recorded Push-T episode: the world as the planner saw it, the rollouts to draw
 * from it, and a caption.
 *
 * [samples] is a cross-entropy population, cheapest first, the first [elites] of them its elites;
 * it is drawn at [weight] (0 invisible, 1 full), and [previous], the round before, at
 * `1 - weight`, so one round cross-fades into the next. [plan] is the plan the decision settled
 * on, drawn glowing at [planWeight]. [trail] is every state the real T and pusher have passed
 * through, at the simulation's substep rate. Every trace is [PlanningModel.traceSize] long.
 */
class PushTFrame(
    val state: DoubleArray,
    val horizon: Int,
    val trail: List<DoubleArray>,
    val caption: String,
    val samples: List<DoubleArray> = emptyList(),
    val elites: Int = 0,
    val weight: Double = 1.0,
    val previous: List<DoubleArray> = emptyList(),
    val plan: DoubleArray? = null,
    val planWeight: Double = 1.0,
)

/**
 * A recorded episode: its frames at 0.1 s each, a [window] that frames the T's start, the goal and
 * everything the pusher and the T did, and whether it ended on target.
 */
class PushTFilm(val frames: List<PushTFrame>, val goal: DoubleArray, val window: Rect, val success: Boolean) {
    val size: Int get() = frames.size
    operator fun get(i: Int): PushTFrame = frames[i]
}

/**
 * Plans one closed-loop episode with [model] and keeps it for replay.
 *
 * Every decision becomes one frame of 0.1 s, the simulation's own control step, showing the plan
 * the planner settled on. Every [collapseEvery]-th decision is also slowed down to show the
 * cross-entropy rounds behind it: each round's whole population, shaded by cost, held for a number
 * of frames taken from [framesPerRound] (the n-th slowed decision uses its n-th entry, or the
 * last) and cross-faded from the round before, then the plan the last round refits, for as long
 * again. The rollouts are the ones the planner really sampled. The executed path is recorded at
 * every physics substep by replaying each executed move from the state before it, which reproduces
 * the step exactly (checked against the world after it). The film is planned first and played
 * afterwards, so its timing does not depend on how long planning took. The final pose is held for
 * [hold] frames.
 */
fun pushTFilm(
    task: PushTTask,
    model: PlanningModel,
    maxSteps: Int = 120,
    collapseEvery: Int = 15,
    framesPerRound: List<Int> = listOf(10, 6, 3),
    hold: Int = 20,
    seed: Int = 1,
    label: String = "",
): PushTFilm {
    val frames = ArrayList<PushTFrame>()
    var before = task.start.state.copyOf()
    val trail = arrayListOf(before)
    var decision = 0
    var collapses = 0
    fun stamp(t: Double) = "%s · %.1f s".format(label, t)
    val result = runEpisode(task, model, useSubgoals = false, maxSteps = maxSteps, seed = seed) { world, _, planner ->
        val h = planner.options.horizon
        val e = planner.options.elites
        val t = trail.toList()
        val time = stamp(decision * PushT.CONTROL_DT)
        val plan = planner.lastPlan.copyOf()
        if (collapseEvery > 0 && decision % collapseEvery == 0 && framesPerRound.isNotEmpty()) {
            val held = framesPerRound[min(collapses, framesPerRound.size - 1)]
            val fade = max(1, held / 2)
            val rounds = planner.lastRounds
            var previous = emptyList<DoubleArray>()
            for ((k, round) in rounds.withIndex()) {
                val caption = "%s · round %d of %d · σ %.3f".format(time, k + 1, rounds.size, round.sigma)
                for (f in 0 until held) {
                    val w = smooth(min(1.0, (f + 1).toDouble() / fade))
                    frames += PushTFrame(before, h, t, caption, round.samples, e, w, previous)
                }
                previous = round.samples
            }
            for (f in 0 until held) {
                val w = smooth(min(1.0, (f + 1).toDouble() / fade))
                frames += PushTFrame(before, h, t, "$time · plan", elites = e, previous = previous, weight = w, plan = plan, planWeight = w)
            }
            collapses++
        }
        frames += PushTFrame(before, h, t, time, plan = plan)
        trail += substeps(before, world.state)
        before = world.state.copyOf()
        decision++
    }
    val end = "%s · %s".format(stamp(decision * PushT.CONTROL_DT), if (result.success) "on target" else "not solved")
    val last = PushTFrame(before, 0, trail.toList(), end)
    repeat(hold) { frames += last }
    return PushTFilm(frames, task.goal.copyOf(), filmWindow(trail, task.goal), result.success)
}

private fun smooth(x: Double) = x * x * (3 - 2 * x)

/**
 * The states at every physics substep of the control step from [from] to [to], ending with [to].
 * The move is recovered from the pusher's displacement and replayed; if the replay does not land on
 * [to] (a move clamped at the table's edge mid-step), just [to].
 */
private fun substeps(from: DoubleArray, to: DoubleArray): List<DoubleArray> {
    val replay = PushT(from.copyOf())
    val out = ArrayList<DoubleArray>()
    replay.step(to[6] - from[6], to[7] - from[7]) { out += it.copyOf() }
    val exact = replay.state.indices.all { abs(replay.state[it] - to[it]) < 1e-9 }
    return if (exact && out.isNotEmpty()) out.also { it[it.size - 1] = to.copyOf() } else listOf(to.copyOf())
}

/** A square window around every pose in [trail] (T outline and pusher) and the [goal] outline, with [margin]. */
fun filmWindow(trail: List<DoubleArray>, goal: DoubleArray, margin: Double = 0.07): Rect {
    var x0 = Double.POSITIVE_INFINITY
    var y0 = Double.POSITIVE_INFINITY
    var x1 = Double.NEGATIVE_INFINITY
    var y1 = Double.NEGATIVE_INFINITY
    fun take(x: Double, y: Double) { x0 = min(x0, x); y0 = min(y0, y); x1 = max(x1, x); y1 = max(y1, y) }
    fun outline(x: Double, y: Double, a: Double) {
        val p = PushT.outline(x, y, a)
        for (i in 0 until p.size / 2) take(p[2 * i], p[2 * i + 1])
    }
    outline(goal[0], goal[1], goal[2])
    for (s in trail) {
        outline(s[0], s[1], s[2])
        take(s[6] - PushT.PUSHER_RADIUS, s[7] - PushT.PUSHER_RADIUS)
        take(s[6] + PushT.PUSHER_RADIUS, s[7] + PushT.PUSHER_RADIUS)
    }
    val side = max(x1 - x0, y1 - y0) + 2 * margin
    val cx = (x0 + x1) / 2
    val cy = (y0 + y1) / 2
    return Rect(cx - side / 2, cy - side / 2, side, side)
}

/** The smallest square window holding every one of [films]' windows, so their panels line up. */
fun sharedWindow(vararg films: PushTFilm): Rect {
    val x0 = films.minOf { it.window.x }
    val y0 = films.minOf { it.window.y }
    val x1 = films.maxOf { it.window.x + it.window.w }
    val y1 = films.maxOf { it.window.y + it.window.h }
    val side = max(x1 - x0, y1 - y0)
    return Rect((x0 + x1 - side) / 2, (y0 + y1 - side) / 2, side, side)
}

private fun outlineLine(x: Double, y: Double, angle: Double, color: Vec4, width: Double, fill: Boolean = false): FLine {
    val p = PushT.outline(x, y, angle)
    return FLine().apply {
        moveTo(p[0], p[1])
        for (i in 1 until p.size / 2) lineTo(p[2 * i], p[2 * i + 1])
        lineTo(p[0], p[1])
        this.color = color
        thickness = width
        filled = fill
    }
}

private fun curve(points: List<Vec2>, color: Vec4, width: Double): FLine =
    catmullRomCentripetal(points).also { it.color = color; it.thickness = width }

private fun pusherPoints(from: PushT, trace: DoubleArray, horizon: Int): List<Vec2> =
    listOf(vec(from.pusherX, from.pusherY)) + (0 until horizon).map { k -> vec(trace[4 * k + 2], trace[4 * k + 3]) }

private fun bodyPoints(from: PushT, trace: DoubleArray, horizon: Int): List<Vec2>? =
    if (trace[0].isNaN()) null else listOf(vec(from.x, from.y)) + (0 until horizon).map { k -> vec(trace[4 * k], trace[4 * k + 1]) }

private fun ghost(trace: DoubleArray, horizon: Int, color: Vec4, width: Double): FLine? {
    if (trace.size < PlanningModel.traceSize(horizon) || trace[4 * horizon + 2].isNaN()) return null
    return outlineLine(trace[4 * horizon], trace[4 * horizon + 1], trace[4 * horizon + 2], color, width)
}

private fun dot(cx: Double, cy: Double, r: Double, color: Vec4): FLine = FLine().apply {
    for (i in 0..24) {
        val a = 2 * PI * i / 24
        val x = cx + r * cos(a)
        val y = cy + r * sin(a)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    this.color = color
    filled = true
    thickness = 0.8
}

/** One population, shaded by cost rank: the cheapest bright and cool white, the dearest dim and blue-grey. */
private fun population(out: MutableList<FLine>, world: PushT, samples: List<DoubleArray>, elites: Int, h: Int, weight: Double) {
    if (weight <= 0.0 || samples.isEmpty()) return
    val n = samples.size
    // the dearest first, so the elites are drawn on top
    for (r in n - 1 downTo 0) {
        val s = samples[r]
        val t = 1.0 - r.toDouble() / n // 1 for the cheapest
        val elite = r < elites
        val a = if (elite) 0.95 else 0.02 + 0.13 * t * t
        val c = if (elite) vec(0.78, 0.93, 1.0, a * weight) else vec(0.28 + 0.2 * t, 0.36 + 0.26 * t, 0.55 + 0.3 * t, a * weight)
        val pts = pusherPoints(world, s, h)
        if (elite) {
            out += curve(pts, vec(0.5, 0.78, 1.0, 0.06 * weight), 7.0)
            out += curve(pts, vec(0.55, 0.82, 1.0, 0.16 * weight), 3.5)
        }
        out += curve(pts, c, if (elite) 1.6 else 0.4 + 0.3 * t)
        out += dot(s[4 * h - 2], s[4 * h - 1], if (elite) 0.004 else 0.0022, vec(c.x, c.y, c.z, min(1.0, a * 1.5) * weight))
    }
    for (r in 0 until min(elites, n)) ghost(samples[r], h, vec(1.0, 0.68, 0.42, 0.12 * weight), 0.8)?.let { out += it }
}

/**
 * The FLines of one [PushTFrame] towards [goal]: the goal outline; the paths the T's centre and the
 * pusher have really followed; the sampled population shaded by cost (cross-fading from the round
 * before), each sample a smooth curve through its imagined pusher positions with a dot where it
 * ends and, for the elites, a faint outline of the T pose it imagines there; the chosen plan as a
 * glowing curve with the imagined T's path and end pose as a soft ghost; then the T and the pusher.
 * Imagined paths are centripetal Catmull–Rom curves through the planner's 0.1 s steps; the real
 * ones pass through every physics substep.
 */
fun pushTScene(frame: PushTFrame, goal: DoubleArray): List<FLine> {
    val world = PushT(frame.state.copyOf())
    val h = frame.horizon
    val out = ArrayList<FLine>()
    out += outlineLine(goal[0], goal[1], goal[2], vec(0.3, 0.85, 0.4, 0.95), 2.0)
    if (frame.trail.size > 1) {
        out += curve(frame.trail.map { vec(it[6], it[7]) }, vec(0.55, 0.72, 1.0, 0.3), 0.9)
        out += curve(frame.trail.map { vec(it[0], it[1]) }, vec(0.98, 0.78, 0.35, 0.7), 1.4)
    }
    population(out, world, frame.previous, frame.elites, h, 1.0 - frame.weight)
    population(out, world, frame.samples, frame.elites, h, frame.weight)
    frame.plan?.let { p ->
        val w = frame.planWeight
        bodyPoints(world, p, h)?.let { pts ->
            out += curve(pts, vec(1.0, 0.7, 0.4, 0.12 * w), 6.0)
            out += curve(pts, vec(1.0, 0.75, 0.45, 0.55 * w), 1.2)
        }
        ghost(p, h, vec(1.0, 0.72, 0.42, 0.42 * w), 1.4)?.let { out += it }
        val pts = pusherPoints(world, p, h)
        out += curve(pts, vec(0.5, 0.75, 1.0, 0.07 * w), 10.0)
        out += curve(pts, vec(0.6, 0.82, 1.0, 0.18 * w), 5.0)
        out += curve(pts, vec(0.9, 0.97, 1.0, 0.95 * w), 2.0)
    }
    out += outlineLine(world.x, world.y, world.angle, vec(0.93, 0.56, 0.26, 0.92), 1.4, fill = true)
    out += dot(world.pusherX, world.pusherY, PushT.PUSHER_RADIUS, vec(0.32, 0.62, 1.0, 1.0))
    return out
}
