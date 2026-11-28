@file:afield.runtime.completion.CompletionCategory("Machine learning")

package afield.ai.planning

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Settings for [CemPlanner]: how many plans to try, for how long, and how quickly to narrow. */
data class CemOptions(
    val horizon: Int = 20,
    val population: Int = 160,
    val elites: Int = 12,
    val iterations: Int = 5,
    /** Starting spread of each action, in table units per control step. */
    val sigma: Double = 0.05,
    val minSigma: Double = 0.004,
)

/**
 * What the planner imagines with. [Exact] rolls the real simulation forward; [Learned] rolls a
 * [LatentWorldModel] and scores latent distance to the encoded goal, never seeing a pose.
 */
sealed interface PlanningModel {
    /** Cost of the action sequence `actions[t*2], actions[t*2+1]` from [world] towards [goal]. */
    fun cost(world: PushT, actions: DoubleArray, horizon: Int, goal: DoubleArray, trace: DoubleArray?): Double

    /** A copy safe to use from another thread. */
    fun fork(): PlanningModel

    companion object {
        /**
         * Weight of the reach term both models share: the pusher's mean distance from where the T
         * is *now* (observed, not imagined). Without it a short horizon that starts out of contact
         * sees every plan score the same, and the sample mean wanders.
         */
        const val REACH = 0.15

        /** Within this distance of the T's centre the reach term is zero, so it never shoves a settled T. */
        const val REACH_FREE = 0.14

        /**
         * The length of a rollout trace for [horizon] steps: per step the imagined T centre and the
         * pusher (`x, y, px, py`), then the imagined T pose at the end (`x, y, angle`; NaN when
         * the model imagines no pose).
         */
        fun traceSize(horizon: Int) = 4 * horizon + 3

        internal fun endPose(trace: DoubleArray, horizon: Int, x: Double, y: Double, angle: Double) {
            if (trace.size < traceSize(horizon)) return
            trace[4 * horizon] = x; trace[4 * horizon + 1] = y; trace[4 * horizon + 2] = angle
        }

        internal fun reach(world: PushT, px: Double, py: Double, horizon: Int) =
            REACH * max(0.0, hypot(px - world.x, py - world.y) - REACH_FREE) / horizon
    }

    object Exact : PlanningModel {
        override fun cost(world: PushT, actions: DoubleArray, horizon: Int, goal: DoubleArray, trace: DoubleArray?): Double {
            val w = world.copy()
            var cost = 0.0
            for (t in 0 until horizon) {
                w.step(actions[2 * t], actions[2 * t + 1])
                val e = poseError(w.x, w.y, w.angle, goal)
                cost += (if (t == horizon - 1) e else 0.2 * e / horizon) + PlanningModel.reach(world, w.pusherX, w.pusherY, horizon)
                if (trace != null) {
                    trace[4 * t] = w.x; trace[4 * t + 1] = w.y; trace[4 * t + 2] = w.pusherX; trace[4 * t + 3] = w.pusherY
                    if (t == horizon - 1) endPose(trace, horizon, w.x, w.y, w.angle)
                }
            }
            return cost
        }

        override fun fork() = this
    }

    /**
     * Imagines with an [EnsembleDynamics]: every member rolls the plan out, the score is the
     * members' mean pose cost plus [disagreement] times their spread at the end, so plans that
     * only one member believes in are not chosen. The fan draws the ensemble-mean T.
     */
    class Ensemble(val model: EnsembleDynamics, val disagreement: Double = 1.0) : PlanningModel {
        private val scratch = model.Scratch()
        private val poses = Array(model.members.size) { DoubleArray(3) }
        private val vels = Array(model.members.size) { DoubleArray(3) }

        override fun cost(world: PushT, actions: DoubleArray, horizon: Int, goal: DoubleArray, trace: DoubleArray?): Double {
            val n = model.members.size
            for (m in 0 until n) {
                poses[m][0] = world.x; poses[m][1] = world.y; poses[m][2] = world.angle
                vels[m][0] = world.state[3]; vels[m][1] = world.state[4]; vels[m][2] = world.state[5]
            }
            var px = world.pusherX
            var py = world.pusherY
            var cost = 0.0
            for (t in 0 until horizon) {
                var dx = actions[2 * t]
                var dy = actions[2 * t + 1]
                val len = hypot(dx, dy)
                if (len > PushT.MAX_STEP) { dx *= PushT.MAX_STEP / len; dy *= PushT.MAX_STEP / len }
                var e = 0.0
                for (m in 0 until n) {
                    model.step(m, poses[m], vels[m], px, py, dx, dy, scratch)
                    e += poseError(poses[m][0], poses[m][1], poses[m][2], goal) / n
                }
                px = (px + dx).coerceIn(PushT.PUSHER_RADIUS, 1 - PushT.PUSHER_RADIUS)
                py = (py + dy).coerceIn(PushT.PUSHER_RADIUS, 1 - PushT.PUSHER_RADIUS)
                cost += (if (t == horizon - 1) e + disagreement * spread(poses) else 0.2 * e / horizon) +
                    reach(world, px, py, horizon)
                if (trace != null) {
                    trace[4 * t] = poses.sumOf { it[0] } / n; trace[4 * t + 1] = poses.sumOf { it[1] } / n
                    trace[4 * t + 2] = px; trace[4 * t + 3] = py
                    if (t == horizon - 1) endPose(
                        trace, horizon, trace[4 * t], trace[4 * t + 1],
                        atan2(poses.sumOf { sin(it[2]) }, poses.sumOf { cos(it[2]) }),
                    )
                }
            }
            return cost
        }

        override fun fork() = Ensemble(model, disagreement)
    }

    /**
     * [useProbe] scores by the pose the model's probe reads off each imagined latent (and lets the
     * fan draw where the model thinks the T goes); without it the score is raw latent distance.
     */
    class Learned(val model: LatentWorldModel, val useProbe: Boolean = model.probe != null) : PlanningModel {
        private val pose = DoubleArray(3)
        private var goalKey: DoubleArray? = null
        private var goalLatent = DoubleArray(model.latent)
        private val z = DoubleArray(model.latent)
        private val z0 = DoubleArray(model.latent)
        private var startKey: DoubleArray? = null

        override fun cost(world: PushT, actions: DoubleArray, horizon: Int, goal: DoubleArray, trace: DoubleArray?): Double {
            if (goalKey?.contentEquals(goal) != true) {
                goalLatent = model.encodeGoal(goal)
                goalKey = goal.copyOf()
            }
            if (startKey?.contentEquals(world.state) != true) {
                model.encode(world, z0)
                startKey = world.state.copyOf()
            }
            System.arraycopy(z0, 0, z, 0, z.size)
            // the frame the pusher is given in: the observed T, held through the rollout
            val anchor = world.state.copyOf(3)
            var px = world.pusherX
            var py = world.pusherY
            var cost = 0.0
            for (t in 0 until horizon) {
                var dx = actions[2 * t]
                var dy = actions[2 * t + 1]
                val len = hypot(dx, dy)
                if (len > PushT.MAX_STEP) { dx *= PushT.MAX_STEP / len; dy *= PushT.MAX_STEP / len }
                model.predict(z, anchor, px, py, dx, dy)
                px = (px + dx).coerceIn(PushT.PUSHER_RADIUS, 1 - PushT.PUSHER_RADIUS)
                py = (py + dy).coerceIn(PushT.PUSHER_RADIUS, 1 - PushT.PUSHER_RADIUS)
                var e = 0.0
                if (useProbe) {
                    model.readPose(z, pose)
                    e = poseError(pose[0], pose[1], pose[2], goal)
                } else {
                    for (i in z.indices) { val r = z[i] - goalLatent[i]; e += r * r }
                    e = sqrt(e)
                }
                cost += (if (t == horizon - 1) e else 0.2 * e / horizon) + PlanningModel.reach(world, px, py, horizon)
                if (trace != null) {
                    // the latent has no position to draw: trace the pusher, which the model is given
                    trace[4 * t] = if (useProbe) pose[0] else Double.NaN; trace[4 * t + 1] = if (useProbe) pose[1] else Double.NaN; trace[4 * t + 2] = px; trace[4 * t + 3] = py
                    if (t == horizon - 1) endPose(trace, horizon, trace[4 * t], trace[4 * t + 1], if (useProbe) pose[2] else Double.NaN)
                }
            }
            return cost
        }

        override fun fork() = Learned(model.fork(), useProbe)
    }
}

/**
 * One cross-entropy round as recorded for drawing: its population's rollout traces, cheapest first,
 * the mean spread it was sampled with, and the trace of the mean refitted to its elites (the centre
 * the next round samples around).
 */
class CemRound(val samples: List<DoubleArray>, val sigma: Double, val refit: DoubleArray)

/**
 * Model-predictive control by the cross-entropy method: sample [CemOptions.population] action
 * sequences from a Gaussian, score each with a [PlanningModel], refit the Gaussian to the best
 * [CemOptions.elites], repeat, then execute the first action and plan again from where the world
 * actually went. The mean is shifted forward one step between decisions (warm start).
 */
class CemPlanner(var model: PlanningModel, val options: CemOptions = CemOptions(), seed: Int = 1) {
    private val random = Random(seed)
    private val h = options.horizon
    private val mean = DoubleArray(2 * h)
    private val sigma = DoubleArray(2 * h) { options.sigma }

    /** The last decision's sampled pusher paths (and, for [PlanningModel.Exact], T paths), elites first. */
    var lastFan: List<DoubleArray> = emptyList()
        private set
    var lastCosts: DoubleArray = DoubleArray(0)
        private set

    /**
     * With `keepFan`, every cross-entropy round of the last decision: the whole population it
     * sampled as rollout traces (cheapest first, the first [CemOptions.elites] of them the elites),
     * and the mean spread it sampled with. Round by round, the fan narrowing onto the plan.
     */
    var lastRounds: List<CemRound> = emptyList()
        private set

    /** The rollout trace of the plan the last decision settled on (the refitted mean), whatever `keepFan` was. */
    var lastPlan: DoubleArray = DoubleArray(0)
        private set

    fun reset() {
        mean.fill(0.0)
        sigma.fill(options.sigma)
    }

    /** One decision: returns the action `(dx, dy)` to take now. Set [keepFan] to record rollouts for drawing. */
    fun act(world: PushT, goal: DoubleArray, keepFan: Boolean = false): DoubleArray {
        val pop = options.population
        val samples = Array(pop) { DoubleArray(2 * h) }
        val costs = DoubleArray(pop)
        val rounds = ArrayList<CemRound>()
        for (iter in 0 until options.iterations) {
            for (p in 0 until pop) {
                val a = samples[p]
                if (p == 0) System.arraycopy(mean, 0, a, 0, a.size)
                else for (i in a.indices) a[i] = mean[i] + sigma[i] * random.nextGaussian(1.0)
                costs[p] = model.cost(world, a, h, goal, null)
            }
            val order = costs.indices.sortedBy { costs[it] }
            val spread = sigma.average()
            val elite = order.take(options.elites)
            for (i in mean.indices) {
                val m = elite.sumOf { samples[it][i] } / elite.size
                val v = elite.sumOf { (samples[it][i] - m).let { d -> d * d } } / elite.size
                mean[i] = m
                sigma[i] = max(options.minSigma, sqrt(v))
            }
            if (keepFan) rounds += CemRound(
                order.map { p -> DoubleArray(PlanningModel.traceSize(h)).also { model.cost(world, samples[p], h, goal, it) } },
                spread,
                DoubleArray(PlanningModel.traceSize(h)).also { model.cost(world, mean, h, goal, it) },
            )
            if (keepFan && iter == options.iterations - 1) {
                lastFan = rounds.last().samples
                lastCosts = DoubleArray(pop) { costs[order[it]] }
            }
        }
        if (keepFan) lastRounds = rounds
        lastPlan = DoubleArray(PlanningModel.traceSize(h)).also { model.cost(world, mean, h, goal, it) }
        val action = doubleArrayOf(mean[0], mean[1])
        // warm start: shift the plan one step forward
        System.arraycopy(mean, 2, mean, 0, mean.size - 2)
        mean[mean.size - 2] = 0.0
        mean[mean.size - 1] = 0.0
        for (i in sigma.indices) sigma[i] = max(sigma[i], options.sigma * 0.5)
        return action
    }
}

/**
 * Waypoints from [start] to [goal], evenly spaced in pose, so no leg moves more than [maxStep]
 * table units or turns more than [maxTurn] radians. The last waypoint is [goal] itself.
 */
fun subgoals(start: DoubleArray, goal: DoubleArray, maxStep: Double = 0.12, maxTurn: Double = PI / 5): List<DoubleArray> {
    val turn = angleBetween(goal[2], start[2])
    val n = max(1, max(ceil(hypot(goal[0] - start[0], goal[1] - start[1]) / maxStep), ceil(abs(turn) / maxTurn)).toInt())
    return List(n) { i ->
        val f = (i + 1).toDouble() / n
        doubleArrayOf(start[0] + (goal[0] - start[0]) * f, start[1] + (goal[1] - start[1]) * f, start[2] + turn * f)
    }
}

/** One Push-T task: a start world and a goal pose. */
class PushTTask(val start: PushT, val goal: DoubleArray)

/**
 * A random task whose goal is [distance] table units and [turn] radians from the start (direction
 * and sign random), with the pusher placed just clear of the T on a random side.
 */
fun randomTask(random: Random, distance: Double, turn: Double): Pair<PushT, DoubleArray> {
    while (true) {
        val x = 0.3 + random.nextDouble() * 0.4
        val y = 0.3 + random.nextDouble() * 0.4
        val a = (random.nextDouble() * 2 - 1) * PI
        val dir = random.nextDouble() * 2 * PI
        val gx = x + cos(dir) * distance
        val gy = y + sin(dir) * distance
        if (gx !in 0.15..0.85 || gy !in 0.15..0.85) continue
        val ga = a + if (random.nextBoolean()) turn else -turn
        val side = random.nextDouble() * 2 * PI
        val px = x + cos(side) * 0.16
        val py = y + sin(side) * 0.16
        if (px !in 0.05..0.95 || py !in 0.05..0.95) continue
        val w = PushT.at(x, y, a, px, py)
        if (!w.pusherClear(0.01)) continue
        return w to doubleArrayOf(gx, gy, ga)
    }
}

/** How hard a batch of tasks is: translation and rotation from start to goal. */
data class PushTTier(val name: String, val distance: Double, val turn: Double)

/** The outcome of one episode. */
data class PushTEpisode(
    val success: Boolean,
    val steps: Int,
    val finalPositionError: Double,
    val finalAngleError: Double,
    val path: List<DoubleArray>,
)

/**
 * Runs one closed-loop episode: plan, act in the exact simulation, repeat, until the goal is within
 * [tolerance] or [maxSteps] pass. With [useSubgoals] the planner is aimed at each [subgoals]
 * waypoint in turn, moving on when it is within three times the tolerance. The waypoints come from
 * [graph] when one is given, and are straight-line [subgoals] otherwise.
 */
fun runEpisode(
    task: PushTTask,
    model: PlanningModel,
    useSubgoals: Boolean,
    options: CemOptions = CemOptions(),
    tolerance: PushTTolerance = PushTTolerance(),
    maxSteps: Int = 200,
    seed: Int = 1,
    graph: MemoryGraph? = null,
    onStep: ((PushT, DoubleArray, CemPlanner) -> Unit)? = null,
): PushTEpisode {
    val world = task.start.copy()
    val planner = CemPlanner(model, options, seed)
    val waypoints = if (!useSubgoals) listOf(task.goal) else graph?.subgoals(world.pose, task.goal) ?: subgoals(world.pose, task.goal)
    var next = 0
    val path = ArrayList<DoubleArray>()
    path += world.state.copyOf()
    var steps = 0
    while (steps < maxSteps && !tolerance.reached(world, task.goal)) {
        while (next < waypoints.size - 1 && tolerance.loosened(3.0).reached(world, waypoints[next])) next++
        val target = waypoints[next]
        val a = planner.act(world, target, keepFan = onStep != null)
        world.step(a[0], a[1])
        path += world.state.copyOf()
        steps++
        onStep?.invoke(world, target, planner)
    }
    return PushTEpisode(
        tolerance.reached(world, task.goal), steps,
        hypot(world.x - task.goal[0], world.y - task.goal[1]),
        abs(angleBetween(world.angle, task.goal[2])),
        path,
    )
}

/** One cell of a benchmark: a planner configuration on a tier, and how often it succeeded. */
data class PushTResult(val tier: String, val model: String, val subgoals: Boolean, val successes: Int, val tasks: Int, val meanSteps: Double, val medianPositionError: Double = 0.0, val medianAngleError: Double = 0.0) {
    val rate: Double get() = successes.toDouble() / tasks
}

/**
 * Measures success rates: [tasksPerTier] random tasks per tier (the same tasks for every
 * configuration), each planner model with and without subgoals (from [graph] when given).
 * Episodes run in parallel.
 */
fun pushTBenchmark(
    models: Map<String, PlanningModel>,
    tiers: List<PushTTier> = defaultTiers,
    tasksPerTier: Int = 20,
    options: CemOptions = CemOptions(),
    maxSteps: Int = 200,
    seed: Int = 11,
    graph: MemoryGraph? = null,
): List<PushTResult> {
    val random = Random(seed)
    val tasks = tiers.associateWith { t -> List(tasksPerTier) { randomTask(random, t.distance, t.turn).let { PushTTask(it.first, it.second) } } }
    val out = ArrayList<PushTResult>()
    for (tier in tiers) for ((name, model) in models) for (sub in listOf(false, true)) {
        val episodes = tasks.getValue(tier).withIndex().toList().parallelStream().map { (i, task) ->
            runEpisode(task, model.fork(), sub, options, maxSteps = maxSteps, seed = 100 + i, graph = graph)
        }.toList()
        out += PushTResult(tier.name, name, sub, episodes.count { it.success }, episodes.size, episodes.map { it.steps.toDouble() }.average(),
            episodes.map { it.finalPositionError }.sorted()[episodes.size / 2], episodes.map { it.finalAngleError }.sorted()[episodes.size / 2])
    }
    return out
}

val defaultTiers = listOf(
    PushTTier("near", 0.08, PI / 8),
    PushTTier("mid", 0.2, PI / 3),
    PushTTier("far", 0.35, 2 * PI / 3),
)
