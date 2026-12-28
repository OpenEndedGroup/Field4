@file:afield.runtime.completion.CompletionCategory("Machine learning")

package afield.ai.learning

import afield.math.linalg.Vec3
import afield.math.linalg.vec
import afield.math.statistics.nextGaussian
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.expm1
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * A point and a tangent velocity in the small coordinate representation used by splitting
 * diffusion.
 *
 * A sphere uses three ambient coordinates for both arrays, with `point · tangent = 0`. A flat torus
 * uses two angle coordinates and two angular velocities. Implementations return fresh arrays, so a
 * caller can keep a trajectory without later steps rewriting its earlier states.
 */
data class TangentState(val point: DoubleArray, val tangent: DoubleArray) {
  init {
    require(point.size == tangent.size) {
      "a point and its tangent need the same coordinate width, got ${point.size} and ${tangent.size}"
    }
  }
}

/**
 * The geometry a splitting-diffusion process needs: exact geodesic transport and a Euclidean
 * tangent fibre at each point. This deliberately small interface is for manifolds with a
 * closed-form exponential map; it is not an abstraction over Field's triangle meshes.
 *
 * [exp] also parallel-transports the velocity along the geodesic. Its inverse is obtained by
 * integrating with the negated velocity, which is exact for the complete manifolds implemented
 * here. [log] is supplied for checks, distances and target construction, but the diffusion process
 * itself never needs it — that is the computational point of the splitting construction.
 */
interface SplittingManifold {
  /** Intrinsic dimension, used to interpret tangent noise and distribution metrics. */
  val dimension: Int

  /** Width of both the point and tangent coordinate arrays. */
  val coordinateSize: Int

  /** Total Riemannian area, used to normalize exact target densities. */
  val area: Double

  /** Follows the geodesic from [point] with initial [tangent] for [time], transporting both. */
  fun exp(point: DoubleArray, tangent: DoubleArray, time: Double = 1.0): TangentState

  /** A shortest tangent at [from] whose unit-time exponential reaches [to]. */
  fun log(from: DoubleArray, to: DoubleArray): DoubleArray

  /** A canonical representative of [point]: normalized on a sphere, wrapped on a torus. */
  fun canonical(point: DoubleArray): DoubleArray

  /** Orthogonally projects [tangent] onto the tangent fibre at [point]. */
  fun projectTangent(point: DoubleArray, tangent: DoubleArray): DoubleArray

  /**
   * Draws an isotropic tangent Gaussian with standard deviation [standardDeviation] per basis axis.
   */
  fun randomTangent(
      point: DoubleArray,
      random: Random,
      standardDeviation: Double = 1.0,
  ): DoubleArray

  /** Draws from the normalized Riemannian volume measure. */
  fun sampleUniform(random: Random): DoubleArray

  /** Maps intrinsic coordinates to a three-dimensional drawing position. */
  fun embed(point: DoubleArray): Vec3

  /** Relative distance from the manifold constraint; zero for an exactly valid point. */
  fun constraintError(point: DoubleArray): Double

  /** Reverses exact geodesic transport over [time], restoring both the prior point and tangent. */
  fun inverseExp(point: DoubleArray, tangent: DoubleArray, time: Double = 1.0): TangentState =
      exp(point, tangent, -time)

  /** Geodesic distance, computed through [log]. */
  fun distance(a: DoubleArray, b: DoubleArray): Double = vectorNorm(log(a, b))
}

/** The round sphere `S²` of [radius], represented by ambient points and tangent vectors in `R³`. */
class SphereManifold(val radius: Double = 1.0) : SplittingManifold {
  init {
    require(radius > 0.0 && radius.isFinite()) {
      "sphere radius must be finite and positive, got $radius"
    }
  }

  /** Two, regardless of the three ambient coordinates. */
  override val dimension: Int = 2

  /** Three ambient coordinates for a point and for its tangent. */
  override val coordinateSize: Int = 3

  /** `4 pi radius squared`. */
  override val area: Double = 4.0 * PI * radius * radius

  /**
   * Closed-form great-circle transport. If `s = |tangent|`, the angle is `s · time / radius`; both
   * the point norm and tangent norm are conserved.
   */
  override fun exp(point: DoubleArray, tangent: DoubleArray, time: Double): TangentState {
    checkWidth(point, tangent)
    require(time.isFinite()) { "geodesic time must be finite, got $time" }
    val x = canonical(point)
    val v = projectTangent(x, tangent)
    val speed = vectorNorm(v)
    if (speed < 1e-14 || time == 0.0) return TangentState(x, v)

    val angle = speed * time / radius
    // The series form avoids losing the small displacement to cancellation near the pole of the
    // sinc formula. The trigonometric form is used away from zero, including long geodesics.
    val rawX: DoubleArray
    val rawV: DoubleArray
    if (abs(angle) < 1e-7) {
      val a2 = angle * angle
      val cosA = 1.0 - a2 / 2.0
      val sinOverSpeed = time * (1.0 - a2 / 6.0) / radius
      rawX = DoubleArray(3) { cosA * x[it] + radius * sinOverSpeed * v[it] }
      rawV = DoubleArray(3) { -speed * angle / radius * x[it] + cosA * v[it] }
    } else {
      val c = cos(angle)
      val s = sin(angle)
      rawX = DoubleArray(3) { c * x[it] + radius * s / speed * v[it] }
      rawV = DoubleArray(3) { -speed / radius * s * x[it] + c * v[it] }
    }
    // One normalization prevents thousands of split steps from accumulating radial roundoff.
    val outX = canonical(rawX)
    return TangentState(outX, projectTangent(outX, rawV))
  }

  /**
   * Great-circle logarithm. Antipodal points have infinitely many shortest answers; this chooses a
   * deterministic perpendicular direction rather than returning NaN. Training and reverse sampling
   * do not call this method at a cut locus.
   */
  override fun log(from: DoubleArray, to: DoubleArray): DoubleArray {
    checkWidth(from, to)
    val a = canonical(from)
    val b = canonical(to)
    val cosine = (vectorDot(a, b) / (radius * radius)).coerceIn(-1.0, 1.0)
    val cross =
        doubleArrayOf(
            a[1] * b[2] - a[2] * b[1],
            a[2] * b[0] - a[0] * b[2],
            a[0] * b[1] - a[1] * b[0],
        )
    val sine = (vectorNorm(cross) / (radius * radius)).coerceIn(0.0, 1.0)
    val angle = atan2(sine, cosine)
    if (sine > 1e-12) {
      val scale = radius * angle / sine
      return DoubleArray(3) { scale * (b[it] - cosine * a[it]) / radius }
    }
    if (cosine > 0.0) return DoubleArray(3)

    // Pick the coordinate axis least aligned with a, then remove its normal component.
    val axis = (0 until 3).minBy { abs(a[it]) }
    val direction = DoubleArray(3) { if (it == axis) 1.0 else 0.0 }
    val perpendicular = projectTangent(a, direction)
    val length = vectorNorm(perpendicular)
    return DoubleArray(3) { radius * PI * perpendicular[it] / length }
  }

  /** Rescales a nonzero ambient point onto the sphere. */
  override fun canonical(point: DoubleArray): DoubleArray {
    checkWidth(point)
    val length = vectorNorm(point)
    require(length > 0.0 && length.isFinite()) { "a sphere point must be finite and nonzero" }
    return DoubleArray(3) { radius * point[it] / length }
  }

  /** Removes the radial component, leaving `point · tangent = 0`. */
  override fun projectTangent(point: DoubleArray, tangent: DoubleArray): DoubleArray {
    checkWidth(point, tangent)
    val x = canonical(point)
    val normalPart = vectorDot(x, tangent) / (radius * radius)
    return DoubleArray(3) { tangent[it] - normalPart * x[it] }
  }

  /** An ambient isotropic Gaussian projected onto the two-dimensional tangent plane. */
  override fun randomTangent(
      point: DoubleArray,
      random: Random,
      standardDeviation: Double,
  ): DoubleArray {
    require(standardDeviation >= 0.0 && standardDeviation.isFinite()) {
      "tangent standard deviation must be finite and nonnegative, got $standardDeviation"
    }
    val noise = DoubleArray(3) { standardDeviation * random.nextGaussian() }
    return projectTangent(point, noise)
  }

  /** Uniform area sampling: `z` is uniform and the azimuth is uniform. */
  override fun sampleUniform(random: Random): DoubleArray {
    val z = random.nextDouble(-1.0, 1.0)
    val phi = random.nextDouble(0.0, 2.0 * PI)
    val radial = sqrt(max(0.0, 1.0 - z * z))
    return doubleArrayOf(radius * radial * cos(phi), radius * radial * sin(phi), radius * z)
  }

  /** The ambient point itself, as a `Vec3`. */
  override fun embed(point: DoubleArray): Vec3 {
    val x = canonical(point)
    return vec(x[0], x[1], x[2])
  }

  /** `abs(|point| - radius) / radius`. */
  override fun constraintError(point: DoubleArray): Double {
    checkWidth(point)
    return abs(vectorNorm(point) - radius) / radius
  }
}

/**
 * The flat product torus `R² / (periodU Z × periodV Z)`, represented by two periodic coordinates.
 *
 * Geodesics are straight lines before wrapping, so both [exp] and [log] are exact and curvature is
 * zero. [embed] is the usual ring-torus drawing chart in `R³`; that chart bends the surface for
 * display and is not an isometry. The diffusion metric remains the flat angular metric.
 */
class FlatTorusManifold(
    val periodU: Double = 2.0 * PI,
    val periodV: Double = 2.0 * PI,
    val majorRadius: Double = 1.0,
    val minorRadius: Double = 0.35,
) : SplittingManifold {
  init {
    require(periodU > 0.0 && periodU.isFinite() && periodV > 0.0 && periodV.isFinite()) {
      "torus periods must be finite and positive, got $periodU and $periodV"
    }
    require(majorRadius > minorRadius && minorRadius > 0.0) {
      "a ring-torus drawing needs majorRadius > minorRadius > 0"
    }
  }

  /** Two intrinsic dimensions. */
  override val dimension: Int = 2

  /** Two periodic coordinates and two angular velocity components. */
  override val coordinateSize: Int = 2

  /** The product of the two coordinate periods. */
  override val area: Double = periodU * periodV

  /** Adds `time · tangent` and wraps; parallel transport leaves a flat tangent unchanged. */
  override fun exp(point: DoubleArray, tangent: DoubleArray, time: Double): TangentState {
    checkWidth(point, tangent)
    require(time.isFinite()) { "geodesic time must be finite, got $time" }
    val x = canonical(point)
    return TangentState(
        doubleArrayOf(
            wrap(x[0] + time * tangent[0], periodU),
            wrap(x[1] + time * tangent[1], periodV),
        ),
        tangent.copyOf(),
    )
  }

  /** The shortest wrapped displacement, independently in each circle coordinate. */
  override fun log(from: DoubleArray, to: DoubleArray): DoubleArray {
    checkWidth(from, to)
    val a = canonical(from)
    val b = canonical(to)
    return doubleArrayOf(wrap(b[0] - a[0], periodU), wrap(b[1] - a[1], periodV))
  }

  /** Wraps both coordinates into their half-open intervals centred on zero. */
  override fun canonical(point: DoubleArray): DoubleArray {
    checkWidth(point)
    require(point.all { it.isFinite() }) { "torus coordinates must be finite" }
    return doubleArrayOf(wrap(point[0], periodU), wrap(point[1], periodV))
  }

  /** Every vector in the two angle coordinates is already tangent. */
  override fun projectTangent(point: DoubleArray, tangent: DoubleArray): DoubleArray {
    checkWidth(point, tangent)
    return tangent.copyOf()
  }

  /** Two independent angular Gaussian components. */
  override fun randomTangent(
      point: DoubleArray,
      random: Random,
      standardDeviation: Double,
  ): DoubleArray {
    checkWidth(point)
    require(standardDeviation >= 0.0 && standardDeviation.isFinite()) {
      "tangent standard deviation must be finite and nonnegative, got $standardDeviation"
    }
    return doubleArrayOf(
        standardDeviation * random.nextGaussian(),
        standardDeviation * random.nextGaussian(),
    )
  }

  /** Independent uniform angles, hence uniform Riemannian area on the flat torus. */
  override fun sampleUniform(random: Random): DoubleArray =
      canonical(
          doubleArrayOf(
              random.nextDouble(-periodU / 2.0, periodU / 2.0),
              random.nextDouble(-periodV / 2.0, periodV / 2.0),
          ),
      )

  /**
   * Draws the angles on a ring torus; see the class note about this non-isometric display chart.
   */
  override fun embed(point: DoubleArray): Vec3 {
    val x = canonical(point)
    val u = x[0] * 2.0 * PI / periodU
    val v = x[1] * 2.0 * PI / periodV
    val ring = majorRadius + minorRadius * cos(v)
    return vec(ring * cos(u), ring * sin(u), minorRadius * sin(v))
  }

  /** Every finite pair of angle coordinates represents a torus point, so this is zero. */
  override fun constraintError(point: DoubleArray): Double {
    checkWidth(point)
    require(point.all { it.isFinite() }) { "torus coordinates must be finite" }
    return 0.0
  }

  private fun wrap(value: Double, period: Double): Double {
    val shifted = (value + period / 2.0) % period
    return (if (shifted < 0.0) shifted + period else shifted) - period / 2.0
  }
}

/** A target law that can be sampled exactly and evaluated for diagnostics on a known manifold. */
interface ManifoldTarget {
  /** The manifold on which [draw] and [density] are defined. */
  val manifold: SplittingManifold

  /** One exact draw, using [random] for every stochastic choice. */
  fun draw(random: Random): DoubleArray

  /**
   * Density with respect to normalized Riemannian surface measure, up to that measure's constant.
   */
  fun density(point: DoubleArray): Double

  /** [count] independent exact draws, useful for training and disjoint held-out evaluation sets. */
  fun samples(count: Int, seed: Long): List<DoubleArray> {
    require(count >= 0) { "cannot draw $count target samples" }
    val random = Random(seed)
    return List(count) { draw(random) }
  }
}

/** The exact normalized-volume law, useful as a baseline that a learned model must improve upon. */
class UniformManifoldTarget(override val manifold: SplittingManifold) : ManifoldTarget {
  /** Delegates to [SplittingManifold.sampleUniform]. */
  override fun draw(random: Random): DoubleArray = manifold.sampleUniform(random)

  /** Constant density with respect to Riemannian surface area. */
  override fun density(point: DoubleArray): Double {
    manifold.canonical(point)
    return 1.0 / manifold.area
  }
}

/**
 * One spherical von Mises–Fisher component: centre, concentration, and unnormalised mixture
 * [weight].
 */
data class SphereMode(val center: DoubleArray, val concentration: Double, val weight: Double = 1.0)

/** An exactly samplable mixture of von Mises–Fisher laws on a [SphereManifold]. */
class SphereMixtureTarget(
    override val manifold: SphereManifold,
    modes: List<SphereMode>,
) : ManifoldTarget {
  /** The modes with canonical centres, retained for inspection. */
  val modes: List<SphereMode> = modes.map {
    require(it.concentration >= 0.0 && it.concentration.isFinite()) {
      "von Mises–Fisher concentration must be finite and nonnegative, got ${it.concentration}"
    }
    SphereMode(manifold.canonical(it.center), it.concentration, it.weight)
  }
  private val weights = normalizedWeights(modes.map { it.weight }, "sphere mixture")

  init {
    require(modes.isNotEmpty()) { "a spherical mixture needs at least one mode" }
  }

  /** Samples a component, then its closed-form polar law and a uniform azimuth. */
  override fun draw(random: Random): DoubleArray {
    val mode = pick(modes, weights, random)
    val kappa = mode.concentration
    if (kappa == 0.0) return manifold.sampleUniform(random)

    val oneMinusQ = -expm1(-2.0 * kappa)
    val logA = Math.log1p(-(1.0 - random.nextDouble()) * oneMinusQ)
    val z = (1.0 + logA / kappa).coerceIn(-1.0, 1.0)
    val phi = random.nextDouble(0.0, 2.0 * PI)
    val radial = sqrt(max(0.0, 1.0 - z * z))
    val normal = DoubleArray(3) { mode.center[it] / manifold.radius }
    val seedAxis =
        if (abs(normal[2]) < 0.9) doubleArrayOf(0.0, 0.0, 1.0) else doubleArrayOf(0.0, 1.0, 0.0)
    val e1 =
        manifold.projectTangent(normal, seedAxis).let { v ->
          val length = vectorNorm(v)
          DoubleArray(3) { v[it] / length }
        }
    val e2 =
        doubleArrayOf(
            normal[1] * e1[2] - normal[2] * e1[1],
            normal[2] * e1[0] - normal[0] * e1[2],
            normal[0] * e1[1] - normal[1] * e1[0],
        )
    val c = cos(phi)
    val s = sin(phi)
    return DoubleArray(3) {
      manifold.radius * (z * normal[it] + radial * c * e1[it] + radial * s * e2[it])
    }
  }

  /** The normalized vMF surface density, including each component's finite-kappa normalizer. */
  override fun density(point: DoubleArray): Double {
    val x = manifold.canonical(point)
    var total = 0.0
    for ((index, mode) in modes.withIndex()) {
      val kappa = mode.concentration
      val cosine =
          (vectorDot(x, mode.center) / (manifold.radius * manifold.radius)).coerceIn(-1.0, 1.0)
      val component =
          if (kappa == 0.0) {
            1.0 / (4.0 * PI * manifold.radius * manifold.radius)
          } else {
            kappa * exp(kappa * (cosine - 1.0)) /
                (2.0 * PI * manifold.radius * manifold.radius * (-expm1(-2.0 * kappa)))
          }
      total += weights[index] * component
    }
    return total
  }
}

/**
 * One toroidal component with independent wrapped-normal angle laws. [deviation] holds the two
 * standard deviations in coordinate units; [weight] is unnormalised.
 */
data class TorusMode(val center: DoubleArray, val deviation: DoubleArray, val weight: Double = 1.0)

/** An exactly samplable mixture of products of wrapped normals on a [FlatTorusManifold]. */
class TorusMixtureTarget(
    override val manifold: FlatTorusManifold,
    modes: List<TorusMode>,
) : ManifoldTarget {
  /** The modes with canonical centres and validated deviation pairs. */
  val modes: List<TorusMode> = modes.map {
    require(it.center.size == 2 && it.deviation.size == 2) {
      "a torus mode needs two centres and two deviations"
    }
    require(it.deviation.all { d -> d > 0.0 && d.isFinite() }) {
      "wrapped-normal deviations must be finite and positive, got ${it.deviation.toList()}"
    }
    TorusMode(manifold.canonical(it.center), it.deviation.copyOf(), it.weight)
  }
  private val weights = normalizedWeights(modes.map { it.weight }, "torus mixture")

  init {
    require(modes.isNotEmpty()) { "a torus mixture needs at least one mode" }
  }

  /** Samples a component and wraps two independent normal draws. */
  override fun draw(random: Random): DoubleArray {
    val mode = pick(modes, weights, random)
    return manifold.canonical(
        doubleArrayOf(
            mode.center[0] + mode.deviation[0] * random.nextGaussian(),
            mode.center[1] + mode.deviation[1] * random.nextGaussian(),
        ),
    )
  }

  /** The exact wrapped-normal series, truncated only after its six-deviation tail. */
  override fun density(point: DoubleArray): Double {
    val x = manifold.canonical(point)
    var total = 0.0
    for ((index, mode) in modes.withIndex()) {
      val u = wrappedNormal(x[0], mode.center[0], mode.deviation[0], manifold.periodU)
      val v = wrappedNormal(x[1], mode.center[1], mode.deviation[1], manifold.periodV)
      total += weights[index] * u * v
    }
    return total
  }

  private fun wrappedNormal(
      value: Double,
      mean: Double,
      deviation: Double,
      period: Double,
  ): Double {
    val delta = value - mean
    val eitherSide = ceil(6.0 * deviation / period).toInt() + 2
    var total = 0.0
    for (k in -eitherSide..eitherSide) {
      val z = (delta + k * period) / deviation
      total += exp(-0.5 * z * z)
    }
    return total / (deviation * sqrt(2.0 * PI))
  }
}

/**
 * Geodesic energy distance between a generated cloud and an independent held-out target cloud.
 *
 * This is `2 E d(X,Y) - E d(X,X') - E d(Y,Y')`, estimated over every pair. Unlike training loss it
 * tests the distribution that actually comes out of the reverse sampler. Unlike Chamfer distance it
 * penalizes wrong mode weights as well as wrong support. Points are canonicalized before distance
 * evaluation; report [maximumConstraintError] separately when comparing an ambient Euclidean model.
 * The brute-force calculation is quadratic and intended for a few hundred evaluation points.
 */
fun manifoldEnergyDistance(
    manifold: SplittingManifold,
    generated: List<DoubleArray>,
    heldOut: List<DoubleArray>,
): Double {
  require(generated.isNotEmpty() && heldOut.isNotEmpty()) {
    "energy distance needs two non-empty clouds"
  }
  val a = generated.map { manifold.canonical(it) }
  val b = heldOut.map { manifold.canonical(it) }
  var cross = 0.0
  var withinA = 0.0
  var withinB = 0.0
  for (x in a) for (y in b) cross += manifold.distance(x, y)
  for (x in a) for (y in a) withinA += manifold.distance(x, y)
  for (x in b) for (y in b) withinB += manifold.distance(x, y)
  cross /= a.size * b.size
  withinA /= a.size * a.size
  withinB /= b.size * b.size
  return max(0.0, 2.0 * cross - withinA - withinB)
}

/**
 * Largest relative constraint residual in [points], useful for an unconstrained flat-space
 * baseline.
 */
fun maximumConstraintError(manifold: SplittingManifold, points: List<DoubleArray>): Double =
    points.maxOfOrNull { manifold.constraintError(it) } ?: 0.0

internal fun SplittingManifold.checkWidth(point: DoubleArray, tangent: DoubleArray? = null) {
  require(point.size == coordinateSize) {
    "expected $coordinateSize point coordinates, got ${point.size}"
  }
  require(tangent == null || tangent.size == coordinateSize) {
    "expected $coordinateSize tangent coordinates, got ${tangent?.size}"
  }
}

internal fun vectorNorm(v: DoubleArray): Double = sqrt(vectorDot(v, v))

internal fun vectorDot(a: DoubleArray, b: DoubleArray): Double {
  var total = 0.0
  for (i in a.indices) total += a[i] * b[i]
  return total
}

private fun normalizedWeights(weights: List<Double>, label: String): DoubleArray {
  require(weights.isNotEmpty()) { "$label needs at least one component" }
  require(weights.all { it > 0.0 && it.isFinite() }) {
    "$label weights must be finite and positive"
  }
  val total = weights.sum()
  return DoubleArray(weights.size) { weights[it] / total }
}

private fun <T> pick(values: List<T>, weights: DoubleArray, random: Random): T {
  var threshold = random.nextDouble()
  for (i in values.indices) {
    threshold -= weights[i]
    if (threshold <= 0.0) return values[i]
  }
  return values.last()
}
