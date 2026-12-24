@file:afield.runtime.completion.CompletionCategory("Machine learning")

package afield.ai.learning

import kotlin.math.exp
import kotlin.math.expm1
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.random.Random
import smile.util.function.TimeFunction

/**
 * A uniform physical-time grid for the split kinetic Langevin chain.
 *
 * Each of [steps] intervals runs a tangent Ornstein–Uhlenbeck refresh for `stepSize`, followed by
 * exact geodesic transport for the same duration. The score network sees splitting time `2 ·
 * physical time`; its training samples lie only in the first (OU) half of each interval. [noise] is
 * the stationary tangent standard deviation sigma, and [friction] is gamma.
 */
data class SplittingSchedule(
    val steps: Int = 20,
    val totalTime: Double = 3.0,
    val friction: Double = 1.0,
    val noise: Double = 1.0,
) {
  init {
    require(steps > 0) { "a splitting schedule needs at least one step, got $steps" }
    require(totalTime > 0.0 && totalTime.isFinite()) {
      "totalTime must be finite and positive, got $totalTime"
    }
    require(friction > 0.0 && friction.isFinite()) {
      "friction must be finite and positive, got $friction"
    }
    require(noise > 0.0 && noise.isFinite()) { "noise must be finite and positive, got $noise" }
  }

  /** Duration of both the OU and geodesic leg in each interval. */
  val stepSize: Double
    get() = totalTime / steps

  /** Physical time at a boundary index in `0..steps`. */
  fun time(boundary: Int): Double {
    require(boundary in 0..steps) { "boundary must be in 0..$steps, got $boundary" }
    return boundary * stepSize
  }
}

/**
 * One exact tangent OU transition: `v' = exp(-gamma dt) v + sigma sqrt(1-exp(-2 gamma dt)) eta`.
 * The base point does not move. This is the tractable kernel used for both forward simulation and
 * denoising labels.
 */
fun tangentOuStep(
    manifold: SplittingManifold,
    state: TangentState,
    friction: Double,
    time: Double,
    noise: Double,
    random: Random,
): TangentState {
  manifold.checkWidth(state.point, state.tangent)
  require(friction > 0.0 && friction.isFinite()) {
    "friction must be finite and positive, got $friction"
  }
  require(time >= 0.0 && time.isFinite()) { "OU time must be finite and nonnegative, got $time" }
  require(noise > 0.0 && noise.isFinite()) { "noise must be finite and positive, got $noise" }
  val x = manifold.canonical(state.point)
  val v = manifold.projectTangent(x, state.tangent)
  val decay = exp(-friction * time)
  val deviation = noise * sqrt(max(0.0, -expm1(-2.0 * friction * time)))
  val eta = manifold.randomTangent(x, random, deviation)
  return TangentState(x, DoubleArray(manifold.coordinateSize) { decay * v[it] + eta[it] })
}

/** Simulates a forward split trajectory from an explicit initial tangent-bundle [state]. */
fun forwardSplit(
    manifold: SplittingManifold,
    state: TangentState,
    schedule: SplittingSchedule = SplittingSchedule(),
    random: Random,
): List<TangentState> {
  var current =
      TangentState(
          manifold.canonical(state.point),
          manifold.projectTangent(state.point, state.tangent),
      )
  val path = arrayListOf(current)
  repeat(schedule.steps) {
    val refreshed =
        tangentOuStep(
            manifold,
            current,
            schedule.friction,
            schedule.stepSize,
            schedule.noise,
            random,
        )
    current = manifold.exp(refreshed.point, refreshed.tangent, schedule.stepSize)
    path += current
  }
  return path
}

/**
 * Starts with `v0 ~ N(0, sigma² I)` in the data point's tangent fibre and simulates [schedule]. The
 * returned list has `steps + 1` boundary states; OU substeps do not move the visible base point.
 */
fun forwardSplit(
    manifold: SplittingManifold,
    start: DoubleArray,
    schedule: SplittingSchedule = SplittingSchedule(),
    random: Random,
): List<TangentState> {
  val x = manifold.canonical(start)
  val initial = TangentState(x, manifold.randomTangent(x, random, schedule.noise))
  return forwardSplit(manifold, initial, schedule, random)
}

/** Which reverse OU leg [ManifoldDiffusionModel.sample] integrates. */
enum class ReverseSampler {
  /** The stochastic reverse SDE, including fresh tangent Brownian noise. */
  SDE,

  /** The deterministic probability-flow ODE on each fixed-base OU leg. */
  ODE,
}

/**
 * Training settings for [manifoldDiffusion]. Costs scale as `steps × batch × schedule.steps` for
 * the fresh forward trajectories, plus the same `steps × batch` network updates as [flowMatch].
 */
data class ManifoldDiffusionOptions(
    /** Gradient steps; the main quality and cost control. */
    val steps: Int = 4000,
    /** Independent trajectory/time/noise draws per gradient step. */
    val batch: Int = 48,
    /** Hidden widths of the reused [VectorMLP]. */
    val hidden: IntArray = intArrayOf(64, 64),
    /** Hidden activation accepted by Smile; `leaky` is a useful default for an unbounded field. */
    val activation: String = "leaky",
    /** Initial RMSProp learning rate. */
    val learningRate: Double = 5e-3,
    /** Linearly decayed final learning rate, or null for a constant rate. */
    val finalLearningRate: Double? = 2e-4,
    /** Momentum; as in [FlowMatchOptions], do not combine nonzero momentum with nonzero [rho]. */
    val momentum: Double = 0.0,
    /** RMSProp decay, or zero for plain SGD. */
    val rho: Double = 0.9,
    /** Fourier octaves for splitting time; six resolve the default twenty intervals. */
    val timeFeatures: Int = 6,
    /** Forward grid and OU constants shared by training and inference. */
    val schedule: SplittingSchedule = SplittingSchedule(),
    /**
     * Smallest fraction of an OU interval sampled during training, avoiding its zero-width label.
     */
    val minimumStepRatio: Double = 0.05,
    /**
     * Seed for target draws, tangent noise, times and Smile's initial weights; null is
     * unpredictable.
     */
    val seed: Long? = null,
    /** Progress callback invoked with step count and recent mean denoising loss. */
    val onProgress: ((Int, Double) -> Unit)? = null,
    /** Interval between [onProgress] calls. */
    val progressEvery: Int = 100,
) {
  /** Content equality, including [hidden], matching [FlowMatchOptions]'s array-safe convention. */
  override fun equals(other: Any?): Boolean =
      other is ManifoldDiffusionOptions && toString() == other.toString()

  /** Hash of the same printed content used by [equals]. */
  override fun hashCode(): Int = toString().hashCode()
}

/**
 * Trains denoising score matching on the tangent bundle of [manifold] from unordered [target]
 * points.
 *
 * Each training example draws a data point and an initial Gaussian velocity, advances a fresh split
 * trajectory to a random interval boundary, then applies one more OU transition of random width.
 * The network is fitted to `-eta`, where eta is the normalized tangent noise. If `q = sigma
 * sqrt(1-exp(-2 gamma delta))`, its output `e` estimates `q score`; [ManifoldDiffusionModel.score]
 * divides by q. Thus the ordinary noise-prediction MSE here is exactly the paper's weighted DSM
 * loss `||q s_theta + eta||²`, without ever needing a manifold heat kernel or a logarithm map.
 *
 * Lingkai Kong, Yuchen Zhu and Molei Tao, “Enabling Denoising Score Matching Type Training for
 * Manifold Diffusion Model via Momentum and Splitting,” arXiv:2612.02640 (2026), equations 10–13
 * and algorithm 3. Fresh trajectories replace the paper's optional trajectory-reuse optimization.
 */
fun manifoldDiffusion(
    manifold: SplittingManifold,
    target: List<DoubleArray>,
    options: ManifoldDiffusionOptions = ManifoldDiffusionOptions(),
): ManifoldDiffusionModel {
  require(target.isNotEmpty()) { "manifoldDiffusion needs at least one target point" }
  require(options.steps > 0) { "training needs at least one step, got ${options.steps}" }
  require(options.batch > 0) { "training needs a batch of at least one, got ${options.batch}" }
  require(options.timeFeatures >= 0) {
    "timeFeatures cannot be negative, got ${options.timeFeatures}"
  }
  require(options.minimumStepRatio > 0.0 && options.minimumStepRatio <= 1.0) {
    "minimumStepRatio must be in (0, 1], got ${options.minimumStepRatio}"
  }
  require(options.learningRate > 0.0) { "learningRate must be positive" }
  require(options.finalLearningRate == null || options.finalLearningRate > 0.0) {
    "finalLearningRate must be positive or null"
  }
  require(!(options.momentum > 0.0 && options.rho > 0.0)) {
    "momentum with RMSProp diverges in Smile; set rho = 0.0 or momentum = 0.0"
  }
  require(options.progressEvery > 0) { "progressEvery must be positive" }

  val points = target.map { manifold.canonical(it) }
  options.seed?.let { smile.math.MathEx.setSeed(it) }
  val random = options.seed?.let { Random(it) } ?: Random(Random.nextLong())
  val schedule = options.schedule
  val inputWidth = 2 * manifold.coordinateSize + 1 + 2 * options.timeFeatures
  val net =
      VectorMLP(
          inputs = inputWidth,
          outputs = manifold.coordinateSize,
          hidden = options.hidden.copyOf(),
          activation = options.activation,
      )
  val rate =
      options.finalLearningRate?.let {
        TimeFunction.linear(options.learningRate, options.steps.toDouble(), it)
      } ?: TimeFunction.constant(options.learningRate)
  net.configure(rate, options.momentum, options.rho)

  val losses = DoubleArray(options.steps)
  val h = schedule.stepSize
  for (step in 0 until options.steps) {
    var squaredError = 0.0
    repeat(options.batch) {
      val data = points[random.nextInt(points.size)]
      var state = TangentState(data, manifold.randomTangent(data, random, schedule.noise))
      val interval = random.nextInt(schedule.steps)
      repeat(interval) {
        val refreshed = tangentOuStep(manifold, state, schedule.friction, h, schedule.noise, random)
        state = manifold.exp(refreshed.point, refreshed.tangent, h)
      }

      val ratio = options.minimumStepRatio + (1.0 - options.minimumStepRatio) * random.nextDouble()
      val delta = h * ratio
      val decay = exp(-schedule.friction * delta)
      val q = schedule.noise * sqrt(max(0.0, -expm1(-2.0 * schedule.friction * delta)))
      val eta = manifold.randomTangent(state.point, random, 1.0)
      val noised = DoubleArray(manifold.coordinateSize) { decay * state.tangent[it] + q * eta[it] }
      val input =
          diffusionInput(
              manifold,
              state.point,
              noised,
              interval,
              delta,
              schedule,
              options.timeFeatures,
          )
      val denoisingTarget = DoubleArray(manifold.coordinateSize) { -eta[it] }
      squaredError += net.accumulate(input, denoisingTarget)
    }
    net.step(options.batch)
    losses[step] = squaredError / (options.batch * manifold.coordinateSize)
    if (options.onProgress != null && (step + 1) % options.progressEvery == 0) {
      val first = max(0, step - options.progressEvery + 1)
      var mean = 0.0
      for (i in first..step) mean += losses[i]
      options.onProgress.invoke(step + 1, mean / (step - first + 1))
    }
  }

  return ManifoldDiffusionModel(manifold, schedule, net, options.timeFeatures, losses)
}

/**
 * A learned vertical score on a tangent bundle, with manifold-safe forward and reverse transport.
 *
 * [sample] starts from the *exact* invariant law on these compact manifolds — uniform area and an
 * independent sigma-Gaussian tangent — rather than trusting a finite forward chain to have
 * equilibrated. Every interval then applies exact inverse geodesic transport and one or more
 * reverse OU updates. Network outputs are projected back into the tangent fibre before they can
 * affect a sample. Eight reverse refinements per interval are the default: two are cheaper but
 * visibly over-disperse the examples tested here, while eight reduce that integration bias.
 *
 * The denoising [losses] diagnose optimization only. Grade the result with [manifoldEnergyDistance]
 * against fresh held-out target draws and an exact [UniformManifoldTarget] baseline.
 */
class ManifoldDiffusionModel
internal constructor(
    /** Geometry used by every training and sampling step. */
    val manifold: SplittingManifold,
    /** The training grid, reused unchanged by inference. */
    val schedule: SplittingSchedule,
    private val net: VectorMLP,
    private val timeFeatures: Int,
    /** Mean weighted denoising MSE at every training step. */
    val losses: DoubleArray,
) {
  /** Last training loss. */
  val loss: Double
    get() = losses.last()

  /** Number of learned weights and biases. */
  val parameterCount: Int
    get() = net.parameterCount()

  /** Mean loss over up to the last [count] steps. */
  fun loss(count: Int): Double {
    require(count > 0) { "loss window must be positive, got $count" }
    val first = max(0, losses.size - count)
    var total = 0.0
    for (i in first until losses.size) total += losses[i]
    return total / (losses.size - first)
  }

  /**
   * Evaluates the learned vertical score at an OU-leg position. [interval] is zero-based and
   * [withinStep] is its positive elapsed OU time, no greater than the schedule's step size.
   */
  fun score(
      point: DoubleArray,
      tangent: DoubleArray,
      interval: Int,
      withinStep: Double,
  ): DoubleArray {
    require(interval in 0 until schedule.steps) { "interval must be in 0 until ${schedule.steps}" }
    require(withinStep > 0.0 && withinStep <= schedule.stepSize) {
      "withinStep must be in (0, ${schedule.stepSize}], got $withinStep"
    }
    val q = schedule.noise * sqrt(max(0.0, -expm1(-2.0 * schedule.friction * withinStep)))
    val input =
        diffusionInput(manifold, point, tangent, interval, withinStep, schedule, timeFeatures)
    val predicted = net.predict(input)
    val x = manifold.canonical(point)
    val unnormalised = DoubleArray(manifold.coordinateSize) { predicted[it] / q }
    return manifold.projectTangent(x, unnormalised)
  }

  /** Generates [count] points by reverse exact transport and the learned reverse OU field. */
  fun sample(
      count: Int,
      refinements: Int = 8,
      sampler: ReverseSampler = ReverseSampler.SDE,
      seed: Long? = null,
  ): List<DoubleArray> {
    require(count >= 0) { "cannot draw $count samples" }
    val random = seed?.let { Random(it) } ?: Random(Random.nextLong())
    return List(count) { reverseOne(random, refinements, sampler).last().point }
  }

  /** Full reverse boundary trajectories, including the exact uniform initial states. */
  fun reversePaths(
      count: Int,
      refinements: Int = 8,
      sampler: ReverseSampler = ReverseSampler.SDE,
      seed: Long? = null,
  ): List<List<TangentState>> {
    require(count >= 0) { "cannot draw $count paths" }
    val random = seed?.let { Random(it) } ?: Random(Random.nextLong())
    return List(count) { reverseOne(random, refinements, sampler) }
  }

  /** Forward trajectories of supplied data [points] under the model's schedule. */
  fun forwardPaths(points: List<DoubleArray>, seed: Long? = null): List<List<TangentState>> {
    val random = seed?.let { Random(it) } ?: Random(Random.nextLong())
    return points.map { forwardSplit(manifold, it, schedule, random) }
  }

  /**
   * [sample] mapped through [SplittingManifold.embed], ready for Field's three-dimensional drawing
   * APIs.
   */
  fun sampleEmbedded(
      count: Int,
      refinements: Int = 8,
      sampler: ReverseSampler = ReverseSampler.SDE,
      seed: Long? = null,
  ) = sample(count, refinements, sampler, seed).map { manifold.embed(it) }

  private fun reverseOne(
      random: Random,
      refinements: Int,
      sampler: ReverseSampler,
  ): List<TangentState> {
    require(refinements > 0) { "reverse sampling needs at least one refinement, got $refinements" }
    val x = manifold.sampleUniform(random)
    var state = TangentState(x, manifold.randomTangent(x, random, schedule.noise))
    val path = arrayListOf(state)
    val h = schedule.stepSize
    val dt = h / refinements

    for (interval in schedule.steps - 1 downTo 0) {
      val transported = manifold.inverseExp(state.point, state.tangent, h)
      val fixedPoint = transported.point
      var velocity = transported.tangent
      for (r in 0 until refinements) {
        val within = h - r * dt
        val score = score(fixedPoint, velocity, interval, within)
        val growth = exp(schedule.friction * dt)
        val scoreScale =
            when (sampler) {
              ReverseSampler.SDE -> 2.0 * schedule.noise * schedule.noise * (growth - 1.0)
              ReverseSampler.ODE -> schedule.noise * schedule.noise * (growth - 1.0)
            }
        val next =
            DoubleArray(manifold.coordinateSize) { growth * velocity[it] + scoreScale * score[it] }
        if (sampler == ReverseSampler.SDE) {
          val deviation = schedule.noise * sqrt(max(0.0, expm1(2.0 * schedule.friction * dt)))
          val noise = manifold.randomTangent(fixedPoint, random, deviation)
          for (d in next.indices) next[d] += noise[d]
        }
        velocity = manifold.projectTangent(fixedPoint, next)
      }
      state = TangentState(fixedPoint, velocity)
      path += state
    }
    return path
  }
}

private fun diffusionInput(
    manifold: SplittingManifold,
    point: DoubleArray,
    tangent: DoubleArray,
    interval: Int,
    withinStep: Double,
    schedule: SplittingSchedule,
    timeFeatures: Int,
): DoubleArray {
  manifold.checkWidth(point, tangent)
  val x = manifold.canonical(point)
  val v = manifold.projectTangent(x, tangent)
  val input = DoubleArray(2 * manifold.coordinateSize + 1 + 2 * timeFeatures)
  for (i in x.indices) input[i] = x[i]
  for (i in v.indices) input[x.size + i] = v[i]
  val splittingTime = 2.0 * schedule.time(interval) + withinStep
  encodeTime(
      input,
      2 * manifold.coordinateSize,
      splittingTime / (2.0 * schedule.totalTime),
      timeFeatures,
  )
  return input
}
