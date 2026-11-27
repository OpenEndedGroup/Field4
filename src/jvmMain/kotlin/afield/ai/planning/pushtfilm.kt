@file:afield.runtime.completion.CompletionCategory("Machine learning")

package afield.ai.planning

import afield.geometry.path.FLine

/**
 * One frame of a recorded Push-T episode: the world as the planner saw it, the fan of rollouts to
 * draw from it (cheapest first), and how strongly to draw the non-elite samples.
 */
class PushTFrame(
    val state: DoubleArray,
    val fan: List<DoubleArray>,
    val horizon: Int,
    val elites: Int,
    val fade: Double,
    val trail: List<DoubleArray>,
    val caption: String,
)

/**
 * Plans one closed-loop episode with [model] and keeps it for replay.
 *
 * Every decision becomes one frame: the world the planner decided from, with the fan of its final
 * cross-entropy round. Every [collapseEvery]-th decision is also slowed down: each of its rounds is
 * held for [framesPerRound] frames, from the wide first fan to the narrow last one, with the
 * discarded samples fading. The film is planned first and played afterwards, so its timing is the
 * simulation's (0.1 s per decision) however long the planning took. The final pose is held for
 * [hold] frames.
 */
fun pushTFilm(
    task: PushTTask,
    model: PlanningModel,
    maxSteps: Int = 80,
    collapseEvery: Int = 15,
    framesPerRound: Int = 6,
    fanCount: Int = 50,
    hold: Int = 15,
    seed: Int = 1,
    label: String = "",
): List<PushTFrame> {
    val frames = ArrayList<PushTFrame>()
    var before = task.start.state.copyOf()
    val trail = arrayListOf(before)
    var decision = 0
    val result = runEpisode(task, model, useSubgoals = false, maxSteps = maxSteps, seed = seed) { world, _, planner ->
        val h = planner.options.horizon
        val e = planner.options.elites
        val t = trail.toList()
        val time = "%s  t = %.1f s".format(label, decision * PushT.CONTROL_DT)
        if (decision % collapseEvery == 0) {
            val rounds = planner.lastIterations
            for ((k, round) in rounds.withIndex()) {
                val fade = 1.0 - 0.75 * k / (rounds.size - 1).coerceAtLeast(1)
                repeat(framesPerRound) {
                    frames += PushTFrame(before, round.take(fanCount), h, e, fade, t, "$time   (planning, round ${k + 1} of ${rounds.size})")
                }
            }
        }
        frames += PushTFrame(before, planner.lastFan.take(fanCount), h, e, 0.6, t, time)
        before = world.state.copyOf()
        trail += before
        decision++
    }
    val end = "%s  t = %.1f s  %s".format(label, decision * PushT.CONTROL_DT, if (result.success) "on target" else "not solved")
    repeat(hold) { frames += PushTFrame(before, emptyList(), 0, 0, 1.0, trail.toList(), end) }
    return frames
}

/** The FLines of one [PushTFrame] towards [goal]. */
fun pushTScene(frame: PushTFrame, goal: DoubleArray): List<FLine> =
    pushTScene(PushT(frame.state.copyOf()), goal, frame.fan, frame.horizon, frame.elites, frame.trail, fade = frame.fade)
