@file:afield.runtime.completion.CompletionCategory("Machine learning")

package afield.ai.planning

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlin.random.Random

/**
 * A small dense `tanh` network with hand-written backpropagation over a batch.
 *
 * The scalar tape in `afield.math.autodiff` (what `trainDeepSets` uses) records one node per
 * multiply, which is right for a few thousand parameters seen once per sample but too slow for a
 * world model whose loss runs the predictor several steps deep over a batch. This is the same
 * network written as row-major arrays, so a training step is a handful of matrix loops.
 */
class Mlp(val widths: IntArray, seed: Int = 1) {
    val layers = widths.size - 1
    val weights: Array<DoubleArray> = Array(layers) { l ->
        val fanIn = widths[l]
        val fanOut = widths[l + 1]
        val limit = sqrt(6.0 / (fanIn + fanOut))
        val r = Random(seed * 7919 + l)
        DoubleArray(fanIn * fanOut) { (r.nextDouble() * 2 - 1) * limit }
    }
    val biases: Array<DoubleArray> = Array(layers) { DoubleArray(widths[it + 1]) }

    val parameterCount: Int get() = weights.sumOf { it.size } + biases.sumOf { it.size }

    /** One sample, no gradient: what the planner calls thousands of times. [scratch] avoids garbage. */
    fun apply(x: DoubleArray, out: DoubleArray, scratch: Array<DoubleArray> = scratchFor()): DoubleArray {
        var src = x
        for (l in 0 until layers) {
            val nIn = widths[l]
            val nOut = widths[l + 1]
            val dst = if (l == layers - 1) out else scratch[l]
            val w = weights[l]
            val b = biases[l]
            for (o in 0 until nOut) {
                var sum = b[o]
                val base = o * nIn
                for (i in 0 until nIn) sum += w[base + i] * src[i]
                dst[o] = if (l == layers - 1) sum else tanh(sum)
            }
            src = dst
        }
        return out
    }

    fun scratchFor(): Array<DoubleArray> = Array(layers - 1) { DoubleArray(widths[it + 1]) }

    /** The activations of a batch forward pass, kept for [backward]. */
    class Pass(val activations: Array<Array<DoubleArray>>)

    fun forward(batch: Array<DoubleArray>): Pass {
        val acts = Array(layers + 1) { Array(batch.size) { DoubleArray(0) } }
        acts[0] = batch
        for (l in 0 until layers) {
            val next = Array(batch.size) { DoubleArray(widths[l + 1]) }
            for (n in batch.indices) apply1(l, acts[l][n], next[n])
            acts[l + 1] = next
        }
        return Pass(acts)
    }

    private fun apply1(l: Int, src: DoubleArray, dst: DoubleArray) {
        val nIn = widths[l]
        val w = weights[l]
        val b = biases[l]
        for (o in dst.indices) {
            var sum = b[o]
            val base = o * nIn
            for (i in 0 until nIn) sum += w[base + i] * src[i]
            dst[o] = if (l == layers - 1) sum else tanh(sum)
        }
    }

    fun output(pass: Pass): Array<DoubleArray> = pass.activations[layers]

    /** Accumulates parameter gradients into [grads] and returns the gradient with respect to the input. */
    fun backward(pass: Pass, dOut: Array<DoubleArray>, grads: Gradients): Array<DoubleArray> {
        var delta = dOut
        for (l in layers - 1 downTo 0) {
            val nIn = widths[l]
            val nOut = widths[l + 1]
            val input = pass.activations[l]
            val out = pass.activations[l + 1]
            if (l != layers - 1) {
                delta = Array(delta.size) { n -> DoubleArray(nOut) { o -> delta[n][o] * (1 - out[n][o] * out[n][o]) } }
            }
            val gw = grads.weights[l]
            val gb = grads.biases[l]
            val w = weights[l]
            val dIn = Array(delta.size) { DoubleArray(nIn) }
            for (n in delta.indices) {
                val d = delta[n]
                val x = input[n]
                val di = dIn[n]
                for (o in 0 until nOut) {
                    val g = d[o]
                    if (g == 0.0) continue
                    gb[o] += g
                    val base = o * nIn
                    for (i in 0 until nIn) {
                        gw[base + i] += g * x[i]
                        di[i] += g * w[base + i]
                    }
                }
            }
            delta = dIn
        }
        return delta
    }

    inner class Gradients {
        val weights: Array<DoubleArray> = Array(layers) { DoubleArray(this@Mlp.weights[it].size) }
        val biases: Array<DoubleArray> = Array(layers) { DoubleArray(this@Mlp.biases[it].size) }
    }

    /** Adam state for this network. */
    inner class Adam(val beta1: Double = 0.9, val beta2: Double = 0.999) {
        private val m = Gradients()
        private val v = Gradients()
        private var t = 0
        fun step(g: Gradients, rate: Double) {
            t++
            val c1 = 1 - Math.pow(beta1, t.toDouble())
            val c2 = 1 - Math.pow(beta2, t.toDouble())
            fun upd(p: DoubleArray, gg: DoubleArray, mm: DoubleArray, vv: DoubleArray) {
                for (i in p.indices) {
                    mm[i] = beta1 * mm[i] + (1 - beta1) * gg[i]
                    vv[i] = beta2 * vv[i] + (1 - beta2) * gg[i] * gg[i]
                    p[i] -= rate * (mm[i] / c1) / (sqrt(vv[i] / c2) + 1e-8)
                }
            }
            for (l in 0 until layers) {
                upd(weights[l], g.weights[l], m.weights[l], v.weights[l])
                upd(biases[l], g.biases[l], m.biases[l], v.biases[l])
            }
        }
    }
}

/** Training settings for [trainLatentWorldModel]. */
data class LatentTrainingOptions(
    val latent: Int = 8,
    val encoderHidden: Int = 32,
    val predictorHidden: Int = 96,
    val episodes: Int = 600,
    val episodeLength: Int = 40,
    /** How many predictor steps each sample unrolls; >1 trains against compounding error. */
    val unroll: Int = 8,
    val batch: Int = 64,
    val steps: Int = 8000,
    val learningRate: Double = 2e-3,
    /** Weight of the anti-collapse term (latents pushed towards zero mean, identity covariance). */
    val regularizer: Double = 1.0,
    val seed: Int = 7,
    /**
     * Episodes of exact-planner pushing (with noise) mixed into the random play. Random play
     * rarely makes the sustained contact a plan needs; these are where the T actually moves.
     */
    val plannerEpisodes: Int = 80,
    /** Steps to fit the pose probe on the frozen encoder; 0 for none. */
    val probeSteps: Int = 3000,
    val onProgress: ((step: Int, prediction: Double, regularizer: Double) -> Unit)? = null,
)

/**
 * A learned world model for Push-T: an encoder from the T's state to a latent vector, and a
 * predictor from (latent, pusher, action) to the next latent.
 *
 * Built after the joint-embedding predictive architecture of LeWorldModel (Maes, Le Lidec,
 * Scieur, LeCun and Balestriero, arXiv 2603.19312, as explained by Haddy Alchaer,
 * https://haddyalchaer.com/jepa): the model is never asked to reconstruct the world, only to
 * predict its own encoding of the next step, and a regulariser that pulls the batch of latents
 * towards an isotropic Gaussian stops the encoder collapsing everything to one point. The paper
 * encodes pixels; this encodes the T's pose, and passes the pusher (the agent's own
 * body, which it knows exactly) beside the latent rather than through it. The regulariser here is
 * the first two moments of that Gaussian (mean 0, covariance I), not the paper's characteristic-
 * function test.
 */
class LatentWorldModel(val encoder: Mlp, val predictor: Mlp, val latent: Int, val probe: Mlp? = null) {
    private val probeOut = DoubleArray(4)
    private val probeScratch = probe?.scratchFor()

    /**
     * The pose `[x, y, θ]` a probe reads off a latent. The probe is a small network fitted after
     * training, on the frozen encoder, to say where the T is; it never shapes the latent.
     */
    fun readPose(z: DoubleArray, out: DoubleArray = DoubleArray(3)): DoubleArray {
        val p = probe ?: error("this model has no pose probe")
        p.apply(z, probeOut, probeScratch!!)
        out[0] = (probeOut[0] + 1) / 2
        out[1] = (probeOut[1] + 1) / 2
        out[2] = kotlin.math.atan2(probeOut[3], probeOut[2])
        return out
    }


    private val encScratch = encoder.scratchFor()
    private val predScratch = predictor.scratchFor()
    private val feat = DoubleArray(FEATURES)
    private val predIn = DoubleArray(latent + 4)
    private val delta = DoubleArray(latent)

    /** The latent of a world (only the T's pose is encoded). */
    fun encode(world: PushT, out: DoubleArray = DoubleArray(latent)): DoubleArray {
        features(world.state, feat)
        return encoder.apply(feat, out, encScratch)
    }

    /** The latent of the T resting at a goal pose. */
    fun encodeGoal(goal: DoubleArray): DoubleArray =
        encode(PushT.at(goal[0], goal[1], goal[2], 0.0, 0.0))

    /**
     * Advances [z] in place by one action from pusher `(px, py)`. The pusher and the action reach
     * the predictor in the frame of [anchor], the T pose observed when the imagined rollout began
     * (see [pusherInputs]). Re-anchoring every step on the probe's reading was tried and did
     * worse (4 of 30 against 5 of 30 at ten tasks per tier).
     */
    fun predict(z: DoubleArray, anchor: DoubleArray, px: Double, py: Double, dx: Double, dy: Double) {
        System.arraycopy(z, 0, predIn, 0, latent)
        pusherInputs(anchor, px, py, dx, dy, predIn, latent)
        predictor.apply(predIn, delta, predScratch)
        for (i in 0 until latent) z[i] += delta[i]
    }

    /** A copy with its own scratch buffers, for another thread. */
    fun fork() = LatentWorldModel(encoder, predictor, latent, probe)

    companion object {
        const val FEATURES = 4

        /**
         * The pusher position and action as the predictor sees them: relative to an anchor pose
         * `[x, y, θ]` and rotated into its frame, so the network does not have to rediscover
         * contact geometry at every place and angle on the table.
         */
        fun pusherInputs(anchor: DoubleArray, px: Double, py: Double, dx: Double, dy: Double, out: DoubleArray, at: Int) {
            val c = cos(anchor[2])
            val sn = sin(anchor[2])
            val rx = px - anchor[0]
            val ry = py - anchor[1]
            out[at] = (c * rx + sn * ry) * 5
            out[at + 1] = (-sn * rx + c * ry) * 5
            out[at + 2] = (c * dx + sn * dy) / PushT.MAX_STEP
            out[at + 3] = (-sn * dx + c * dy) / PushT.MAX_STEP
        }

        /**
         * `[x, y, cos θ, sin θ]`, scaled to roughly unit range. The velocities are left out: ground
         * friction takes 70% of a velocity away within one control step, so the pose alone is
         * nearly Markov, and a model asked to predict the velocities spends its capacity on a
         * quantity the planner's cost does not care about.
         */
        fun features(s: DoubleArray, out: DoubleArray) {
            out[0] = s[0] * 2 - 1
            out[1] = s[1] * 2 - 1
            out[2] = cos(s[2])
            out[3] = sin(s[2])
        }
    }
}

/** A random-play episode: a start pose near the middle and a pusher that keeps lunging at the T. */
fun randomPlay(random: Random, length: Int): Pair<List<DoubleArray>, List<DoubleArray>> {
    val w = randomTask(random, 0.0, 0.0).first
    val states = ArrayList<DoubleArray>(length + 1)
    val actions = ArrayList<DoubleArray>(length)
    states += w.state.copyOf()
    var tx = 0.0
    var ty = 0.0
    for (t in 0 until length) {
        if (t % 6 == 0) {
            if (random.nextDouble() < 0.75) {
                // aim through the T, from wherever the pusher is
                tx = w.x + (random.nextDouble() - 0.5) * 0.25
                ty = w.y + (random.nextDouble() - 0.5) * 0.25
            } else {
                tx = random.nextDouble()
                ty = random.nextDouble()
            }
        }
        val dx = (tx - w.pusherX).coerceIn(-PushT.MAX_STEP, PushT.MAX_STEP) + random.nextGaussian(0.01)
        val dy = (ty - w.pusherY).coerceIn(-PushT.MAX_STEP, PushT.MAX_STEP) + random.nextGaussian(0.01)
        w.step(dx, dy)
        actions += doubleArrayOf(dx, dy)
        states += w.state.copyOf()
    }
    return states to actions
}

internal fun Random.nextGaussian(sigma: Double): Double {
    val u = nextDouble().coerceAtLeast(1e-12)
    val v = nextDouble()
    return sigma * sqrt(-2 * kotlin.math.ln(u)) * cos(2 * PI * v)
}

/**
 * Trains a [LatentWorldModel] on random-play trajectories.
 *
 * Each sample is an unrolled window: encode the first state, run the predictor [LatentTrainingOptions.unroll]
 * steps on the recorded actions, and compare every predicted latent with the encoder's latent of
 * the state that actually followed. Gradient flows into both networks through both sides, the
 * target included (there is no stop-gradient or target encoder, as in the paper); the moment
 * regulariser on every encoded state is what keeps that from collapsing.
 */
fun trainLatentWorldModel(options: LatentTrainingOptions = LatentTrainingOptions()): LatentWorldModel {
    val random = Random(options.seed)
    val episodes = List(options.episodes) { randomPlay(random, options.episodeLength) } +
        plannerPlay(options.plannerEpisodes, options.episodeLength, options.seed)
    val d = options.latent
    val k = options.unroll
    val encoder = Mlp(intArrayOf(LatentWorldModel.FEATURES, options.encoderHidden, options.encoderHidden, d), options.seed)
    val predictor = Mlp(intArrayOf(d + 4, options.predictorHidden, options.predictorHidden, d), options.seed + 1)
    val encAdam = encoder.Adam()
    val predAdam = predictor.Adam()

    for (step in 0 until options.steps) {
        val b = options.batch
        // pick windows
        val windows = Array(b) {
            val e = episodes[random.nextInt(episodes.size)]
            val start = random.nextInt(e.second.size - k + 1)
            e to start
        }
        // encode all k+1 states of every window in one batch: row = n*(k+1)+t
        val rows = Array(b * (k + 1)) { r ->
            val (e, start) = windows[r / (k + 1)]
            DoubleArray(LatentWorldModel.FEATURES).also { LatentWorldModel.features(e.first[start + r % (k + 1)], it) }
        }
        val encPass = encoder.forward(rows)
        val z = encoder.output(encPass)
        val dZ = Array(z.size) { DoubleArray(d) }
        val encGrad = encoder.Gradients()
        val predGrad = predictor.Gradients()

        // unroll
        val passes = ArrayList<Mlp.Pass>(k)
        val current = Array(b) { z[it * (k + 1)].copyOf() }
        val trajectory = ArrayList<Array<DoubleArray>>()
        var predLoss = 0.0
        val scale = 1.0 / (b * k)
        val dPredicted = ArrayList<Array<DoubleArray>>()
        for (t in 0 until k) {
            val input = Array(b) { n ->
                val (e, start) = windows[n]
                val s = e.first[start + t]
                val a = e.second[start + t]
                val anchor = e.first[start]
                DoubleArray(d + 4).also {
                    System.arraycopy(current[n], 0, it, 0, d)
                    LatentWorldModel.pusherInputs(anchor, s[6], s[7], a[0], a[1], it, d)
                }
            }
            val pass = predictor.forward(input)
            passes += pass
            val out = predictor.output(pass)
            for (n in 0 until b) for (i in 0 until d) current[n][i] += out[n][i]
            trajectory += Array(b) { current[it].copyOf() }
            val dp = Array(b) { DoubleArray(d) }
            for (n in 0 until b) {
                val target = z[n * (k + 1) + t + 1]
                for (i in 0 until d) {
                    val r = current[n][i] - target[i]
                    predLoss += r * r * scale
                    dp[n][i] = 2 * r * scale
                    dZ[n * (k + 1) + t + 1][i] -= 2 * r * scale
                }
            }
            dPredicted += dp
        }
        // backprop through the unroll: dCurrent_t accumulates from later steps
        var carry = Array(b) { DoubleArray(d) }
        for (t in k - 1 downTo 0) {
            val dCur = Array(b) { n -> DoubleArray(d) { carry[n][it] + dPredicted[t][n][it] } }
            // current_{t+1} = current_t + out_t
            val dIn = predictor.backward(passes[t], dCur, predGrad)
            carry = Array(b) { n -> DoubleArray(d) { dCur[n][it] + dIn[n][it] } }
        }
        for (n in 0 until b) for (i in 0 until d) dZ[n * (k + 1)][i] += carry[n][i]

        // moment regulariser over all encoded rows: mean -> 0, covariance -> I
        val m = z.size
        val mean = DoubleArray(d) { i -> z.sumOf { it[i] } / m }
        val cov = Array(d) { i -> DoubleArray(d) { j -> z.sumOf { (it[i] - mean[i]) * (it[j] - mean[j]) } / m } }
        var reg = 0.0
        val g = Array(d) { DoubleArray(d) }
        for (i in 0 until d) {
            reg += mean[i] * mean[i]
            for (j in 0 until d) {
                val target = if (i == j) 1.0 else 0.0
                val r = cov[i][j] - target
                reg += r * r
                g[i][j] = 2 * r
            }
        }
        val lambda = options.regularizer
        for (row in 0 until m) for (i in 0 until d) {
            var s = 2 * mean[i] / m
            for (j in 0 until d) s += 2.0 / m * g[i][j] * (z[row][j] - mean[j])
            dZ[row][i] += lambda * s
        }
        encoder.backward(encPass, dZ, encGrad)

        val progress = step.toDouble() / options.steps
        val rate = options.learningRate * (0.1 + 0.9 * 0.5 * (1 + cos(PI * progress)))
        encAdam.step(encGrad, rate)
        predAdam.step(predGrad, rate)
        options.onProgress?.invoke(step, predLoss, reg)
    }
    val probe = if (options.probeSteps > 0) fitProbe(encoder, episodes, d, options.probeSteps, random) else null
    return LatentWorldModel(encoder, predictor, d, probe)
}

/** Exponential moving average, used to smooth a loss curve before plotting it. */
fun smooth(values: List<Double>, halfLife: Double = 20.0): List<Double> {
    val a = 1 - exp(-kotlin.math.ln(2.0) / halfLife)
    var s = values.firstOrNull() ?: 0.0
    return values.map { s += a * (it - s); s }
}

/** How good a trained model is, measured on fresh random play (see [worldModelDiagnostics]). */
data class WorldModelDiagnostics(
    /** Rank correlation between latent distance and [poseError] over random pairs of resting poses. */
    val distanceCorrelation: Double,
    /** Predicted-vs-encoded latent error after [horizon] steps, over how far the true latent moved. */
    val relativeRolloutError: Double,
    val horizon: Int,
)

/**
 * Two checks on a [LatentWorldModel]: does latent distance rank poses the way pose error does (the
 * planner's cost depends on it), and how far does an open-loop rollout drift from the encoding of
 * what really happened.
 */
fun worldModelDiagnostics(model: LatentWorldModel, samples: Int = 400, horizon: Int = 10, seed: Int = 99): WorldModelDiagnostics {
    val random = Random(seed)
    val latentD = DoubleArray(samples)
    val poseD = DoubleArray(samples)
    for (i in 0 until samples) {
        val a = doubleArrayOf(0.2 + random.nextDouble() * 0.6, 0.2 + random.nextDouble() * 0.6, (random.nextDouble() * 2 - 1) * PI)
        val b = doubleArrayOf(0.2 + random.nextDouble() * 0.6, 0.2 + random.nextDouble() * 0.6, (random.nextDouble() * 2 - 1) * PI)
        val za = model.encodeGoal(a)
        val zb = model.encodeGoal(b)
        latentD[i] = sqrt(za.indices.sumOf { (za[it] - zb[it]).let { d -> d * d } })
        poseD[i] = poseError(a[0], a[1], a[2], b)
    }
    fun ranks(v: DoubleArray): DoubleArray {
        val order = v.indices.sortedBy { v[it] }
        val r = DoubleArray(v.size)
        order.forEachIndexed { rank, i -> r[i] = rank.toDouble() }
        return r
    }
    val ra = ranks(latentD)
    val rb = ranks(poseD)
    val ma = ra.average()
    val mb = rb.average()
    val corr = ra.indices.sumOf { (ra[it] - ma) * (rb[it] - mb) } /
        sqrt(ra.sumOf { (it - ma) * (it - ma) } * rb.sumOf { (it - mb) * (it - mb) })

    var err = 0.0
    var moved = 0.0
    repeat(100) {
        val (states, actions) = randomPlay(random, horizon)
        val z = model.encode(PushT(states[0].copyOf()))
        val z0 = z.copyOf()
        for (t in 0 until horizon) model.predict(z, states[0], states[t][6], states[t][7], actions[t][0], actions[t][1])
        val truth = model.encode(PushT(states[horizon].copyOf()))
        err += sqrt(z.indices.sumOf { (z[it] - truth[it]).let { d -> d * d } })
        moved += sqrt(z.indices.sumOf { (z0[it] - truth[it]).let { d -> d * d } })
    }
    return WorldModelDiagnostics(corr, err / moved, horizon)
}


/**
 * Episodes of the exact planner pushing Ts to random goals, with Gaussian noise on every action:
 * contact-rich data of the kind a planner will ask the model about. The planner is cheap here
 * (horizon 10, 64 samples, 3 rounds), which is enough to push with purpose.
 */
fun plannerPlay(episodes: Int, length: Int, seed: Int): List<Pair<List<DoubleArray>, List<DoubleArray>>> =
    (0 until episodes).toList().parallelStream().map { e ->
        val random = Random(seed * 1000 + e)
        val tier = defaultTiers[e % defaultTiers.size]
        val (w, goal) = randomTask(random, tier.distance, tier.turn)
        val planner = CemPlanner(PlanningModel.Exact, CemOptions(horizon = 10, population = 64, elites = 8, iterations = 3), seed + e)
        val states = arrayListOf(w.state.copyOf())
        val actions = ArrayList<DoubleArray>()
        repeat(length) {
            val a = planner.act(w, goal)
            val dx = a[0] + random.nextGaussian(0.01)
            val dy = a[1] + random.nextGaussian(0.01)
            w.step(dx, dy)
            actions += doubleArrayOf(dx, dy)
            states += w.state.copyOf()
        }
        states as List<DoubleArray> to actions as List<DoubleArray>
    }.toList()

private fun fitProbe(encoder: Mlp, episodes: List<Pair<List<DoubleArray>, List<DoubleArray>>>, d: Int, steps: Int, random: Random): Mlp {
    val probe = Mlp(intArrayOf(d, 64, 4), 31)
    val adam = probe.Adam()
    val all = episodes.flatMap { it.first }
    val feat = DoubleArray(LatentWorldModel.FEATURES)
    val scratch = encoder.scratchFor()
    for (step in 0 until steps) {
        val batch = Array(64) { all[random.nextInt(all.size)] }
        val inputs = Array(64) { n -> LatentWorldModel.features(batch[n], feat); encoder.apply(feat, DoubleArray(d), scratch) }
        val pass = probe.forward(inputs)
        val out = probe.output(pass)
        val grad = Array(64) { n ->
            LatentWorldModel.features(batch[n], feat)
            DoubleArray(4) { i -> 2 * (out[n][i] - feat[i]) / 64 }
        }
        val g = probe.Gradients()
        probe.backward(pass, grad, g)
        adam.step(g, 2e-3 * (1 - 0.9 * step / steps))
    }
    return probe
}

/**
 * How far an open-loop latent rollout drifts, step by step: for each horizon `0..maxSteps`, the
 * probe's pose error (translation + 0.1 × turn) between the imagined and the real T, averaged over
 * planner-play windows. Entry 0 is the probe's own error on the encoded start. Needs a probe.
 */
fun rolloutPoseError(model: LatentWorldModel, maxSteps: Int = 20, windows: Int = 200, seed: Int = 5): DoubleArray {
    val data = plannerPlay(20, maxSteps + 1, seed)
    val random = Random(seed)
    val err = DoubleArray(maxSteps + 1)
    repeat(windows) {
        val (states, actions) = data[random.nextInt(data.size)]
        val z = model.encode(PushT(states[0].copyOf()))
        val p0 = model.readPose(z)
        err[0] += poseError(p0[0], p0[1], p0[2], doubleArrayOf(states[0][0], states[0][1], states[0][2])) / windows
        val anchor = states[0].copyOf(3)
        for (t in 0 until maxSteps) {
            model.predict(z, anchor, states[t][6], states[t][7], actions[t][0], actions[t][1])
            val p = model.readPose(z)
            val s = states[t + 1]
            err[t + 1] += poseError(p[0], p[1], p[2], doubleArrayOf(s[0], s[1], s[2])) / windows
        }
    }
    return err
}

/**
 * What a training box hands to the planner boxes connected beneath it: the world model and the
 * memory graph, filled in when training finishes. Children find it by name with
 * `fromContextWithNameOrNull<PushTModels>("pushT")`.
 */
class PushTModels {
    var model: LatentWorldModel? = null
    var memory: MemoryGraph? = null
}

/**
 * A contact-heavy play episode: the pusher repeatedly picks a point on the T's outline, comes in
 * from outside along that face's normal and pushes through it for a few steps, with noise. Almost
 * every step either touches the T or is on the way to touching it, which random play is not.
 */
fun contactPlay(random: Random, length: Int): Pair<List<DoubleArray>, List<DoubleArray>> {
    val w = randomTask(random, 0.0, 0.0).first
    val states = arrayListOf(w.state.copyOf())
    val actions = ArrayList<DoubleArray>()
    var tx = 0.0
    var ty = 0.0
    var phase = 0
    while (actions.size < length) {
        if (phase == 0) {
            // a point on the outline, and a target pushed through it
            val o = PushT.outline(w.x, w.y, w.angle)
            val k = random.nextInt(8)
            val f = random.nextDouble()
            val ax = o[2 * k] + (o[(2 * k + 2) % 16] - o[2 * k]) * f
            val ay = o[2 * k + 1] + (o[(2 * k + 3) % 16] - o[2 * k + 1]) * f
            val dx = ax - w.x
            val dy = ay - w.y
            val d = kotlin.math.hypot(dx, dy).coerceAtLeast(1e-6)
            tx = ax - dx / d * (0.05 + random.nextDouble() * 0.1)
            ty = ay - dy / d * (0.05 + random.nextDouble() * 0.1)
            phase = 1
        }
        val dx = (tx - w.pusherX).coerceIn(-PushT.MAX_STEP, PushT.MAX_STEP) + random.nextGaussian(0.008)
        val dy = (ty - w.pusherY).coerceIn(-PushT.MAX_STEP, PushT.MAX_STEP) + random.nextGaussian(0.008)
        w.step(dx, dy)
        actions += doubleArrayOf(dx, dy)
        states += w.state.copyOf()
        if (kotlin.math.hypot(tx - w.pusherX, ty - w.pusherY) < 0.01 || random.nextDouble() < 0.08) phase = 0
        // keep the T on the table
        if (w.x !in 0.12..0.88 || w.y !in 0.12..0.88) break
    }
    return states to actions
}
