package afield.audio.analysis.waveform

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.round
import kotlin.math.sin

private const val MaxPhaseRotation = 1e6
private const val MaxLogSpeedMagnitude = 12.0

/**
 * A degree-one map of the phase circle. Phase and [rotation] are measured in cycles.
 *
 * The derivative is proportional to exp(sum of Fourier modes), so local speed is positive.
 * Coefficients alternate cosine and sine starting at harmonic one. [phaseMap] integrates
 * the speed into a piecewise-linear lookup table suitable for resampling and inversion.
 */
class PhaseWarp(val rotation: Double = 0.0, coefficients: DoubleArray = DoubleArray(0)) {
    private val modes = coefficients.copyOf()
    val coefficients: DoubleArray get() = modes.copyOf()
    private val logSpeedMagnitude = modes.sumOf { abs(it) }

    /**
     * Largest magnitude that [scaled] can take before rotation or log speed reaches its bound.
     * The identity has no bound. When ranging over many rows, use their minimum and leave a small
     * margin for floating-point rounding at the endpoint.
     */
    val maxStretchMagnitude: Double
        get() = minOf(MaxPhaseRotation / abs(rotation), MaxLogSpeedMagnitude / logSpeedMagnitude)

    init {
        require(rotation.isFinite() && abs(rotation) <= MaxPhaseRotation)
        require(modes.size % 2 == 0 && modes.all { it.isFinite() })
        require(logSpeedMagnitude <= MaxLogSpeedMagnitude) { "Log-speed coefficient budget exceeded" }
    }

    /** Scale the unwrapped rotation and the log-speed modes before integrating. */
    fun scaled(amount: Double): PhaseWarp =
        PhaseWarp(rotation * amount, DoubleArray(modes.size) { modes[it] * amount })

    fun phaseMap(resolution: Int = 256): PhaseMap {
        require(resolution >= 4)
        val speed = DoubleArray(resolution) { i ->
            val angle = 2 * PI * i / resolution
            exp(modes.indices.step(2).sumOf { k ->
                val harmonic = (k / 2 + 1) * angle
                modes[k] * cos(harmonic) + modes[k + 1] * sin(harmonic)
            })
        }
        return integrateSpeed(speed, rotation)
    }
}

/** A strictly increasing lookup table sampled at equally spaced input phases, including both endpoints. */
class PhaseMap internal constructor(private val values: DoubleArray) {
    private val size = values.lastIndex

    /** Evaluate the unwrapped map at any phase. Advancing one cycle advances the output one cycle. */
    fun at(phase: Double): Double {
        val turn = floor(phase)
        val x = (phase - turn) * size
        val index = x.toInt().coerceAtMost(size - 1)
        return turn + mix(values[index], values[index + 1], x - index)
    }

    /** Invert the unwrapped map by binary search and linear interpolation. */
    fun inverse(phase: Double): Double {
        val turn = floor(phase - values[0])
        val target = phase - turn
        var lo = 0
        var hi = size
        while (hi - lo > 1) {
            val middle = (hi + lo) / 2
            if (values[middle] <= target) lo = middle else hi = middle
        }
        return turn + (lo + (target - values[lo]) / (values[hi] - values[lo])) / size
    }
}

private fun integrateSpeed(speed: DoubleArray, rotation: Double): PhaseMap {
    val integral = DoubleArray(speed.size + 1)
    for (i in speed.indices) integral[i + 1] = integral[i] + (speed[i] + speed[(i + 1) % speed.size]) * 0.5
    val total = integral.last()
    for (i in integral.indices) integral[i] = rotation + integral[i] / total
    return PhaseMap(integral)
}

/** Fit a circular shift to one pair of equal-length tables by least squares. Returns cycles. */
fun circularWaveformShift(reference: FloatArray, moving: FloatArray): Double {
    require(reference.size == moving.size && reference.size >= 4)
    val n = reference.size
    val errors = DoubleArray(n) { shift ->
        var error = 0.0
        for (i in reference.indices) {
            val difference = reference[i].toDouble() - moving[(i + shift) % n]
            error += difference * difference
        }
        error
    }
    val best = errors.indices.minBy { errors[it] }
    val before = errors[(best + n - 1) % n]
    val after = errors[(best + 1) % n]
    val curvature = before + after - 2 * errors[best]
    val fraction = if (curvature > 1e-12) ((before - after) / (2 * curvature)).coerceIn(-0.5, 0.5) else 0.0
    val shift = (best + fraction) / n
    return shift - round(shift)
}

/**
 * Fit [moving] to [reference] with circular alignment followed by coarse-to-fine coordinate
 * descent over a small Fourier series. [previous] supplies a temporal prior for adjacent rows;
 * [regularization] trades sample error against strong compression and high Fourier modes.
 */
fun fitPhaseWarp(
    reference: FloatArray,
    moving: FloatArray,
    harmonics: Int = 4,
    regularization: Double = 0.02,
    previous: PhaseWarp? = null,
    continuity: Double = 0.10,
): PhaseWarp {
    require(reference.size == moving.size && reference.size >= 8)
    require(harmonics in 0..minOf(12, reference.size / 4))
    require(regularization.isFinite() && regularization >= 0 && continuity.isFinite() && continuity >= 0)
    val count = reference.size
    val prior = previous?.coefficients
    require(prior == null || prior.size == harmonics * 2)
    val coeff = prior?.copyOf() ?: DoubleArray(2 * harmonics)
    var rotation = circularWaveformShift(reference, moving)
    if (previous != null) rotation += round(previous.rotation - rotation)
    val basis = Array(coeff.size) { k ->
        DoubleArray(count) { i ->
            val angle = 2 * PI * (k / 2 + 1) * i / count
            if (k % 2 == 0) cos(angle) else sin(angle)
        }
    }
    val speed = DoubleArray(count)
    fun loss(): Double {
        if (coeff.sumOf { abs(it) } > 6.0) return Double.POSITIVE_INFINITY
        for (i in speed.indices) {
            var velocity = 0.0
            for (k in coeff.indices) velocity += coeff[k] * basis[k][i]
            speed[i] = exp(velocity)
        }
        val map = integrateSpeed(speed, rotation)
        var error = 0.0
        var energy = 1e-9
        for (i in reference.indices) {
            val expected = reference[i].toDouble()
            val delta = expected - periodicSample(moving, map.at(i.toDouble() / count))
            energy += expected * expected
            error += delta * delta
        }
        val stretch = coeff.indices.sumOf { k -> coeff[k] * coeff[k] * (1.0 + k / 2) }
        val change = if (prior == null) 0.0 else {
            val dr = rotation - previous.rotation
            16 * dr * dr + coeff.indices.sumOf { k -> (coeff[k] - prior[k]) * (coeff[k] - prior[k]) }
        }
        return error / energy + regularization * stretch + continuity * change
    }

    var best = loss()
    repeat(8) { pass ->
        val step = 0.35 * exp(-pass * 0.48)
        for (k in -1 until coeff.size) {
            val original = if (k < 0) rotation else coeff[k]
            val delta = if (k < 0) step * 0.18 else step
            var chosen = original
            for (sign in -1..1 step 2) {
                val candidate = original + sign * delta
                if (k < 0) rotation = candidate else coeff[k] = candidate
                val score = loss()
                if (score < best) {
                    best = score
                    chosen = candidate
                }
            }
            if (k < 0) rotation = chosen else coeff[k] = chosen
        }
    }
    return PhaseWarp(rotation, coeff)
}

/**
 * Blend periodic waveforms by interpolating their values and their registered phase positions
 * independently. [shapeMix] may extrapolate sample values; [phaseMix] must be convex.
 * [phaseStretch] scales the placement map while preserving which samples are paired.
 */
fun elasticWaveform(
    first: FloatArray,
    second: FloatArray,
    warp: PhaseWarp,
    shapeMix: Double,
    phaseMix: Double = shapeMix,
    phaseStretch: Double = 1.0,
): FloatArray {
    require(first.size == second.size && first.size >= 4)
    require(phaseMix in 0.0..1.0 && shapeMix.isFinite())
    val identity = PhaseWarp().phaseMap(first.size)
    val maps = listOf(identity, warp.phaseMap(first.size))
    val placement = if (phaseStretch == 1.0) maps else listOf(identity, warp.scaled(phaseStretch).phaseMap(first.size))
    return blendWaveforms(listOf(first, second), maps,
        doubleArrayOf(1 - shapeMix, shapeMix), doubleArrayOf(1 - phaseMix, phaseMix), placement)
}

internal fun blendWaveforms(
    rows: List<FloatArray>,
    maps: List<PhaseMap>,
    amplitude: DoubleArray,
    geometry: DoubleArray,
    placement: List<PhaseMap> = maps,
): FloatArray {
    val size = rows[0].size
    val combined = PhaseMap(DoubleArray(size + 1) { i ->
        placement.indices.sumOf { k -> geometry[k] * placement[k].at(i.toDouble() / size) }
    })
    return FloatArray(size) { i ->
        val u = combined.inverse(i.toDouble() / size)
        maps.indices.sumOf { k -> amplitude[k] * periodicSample(rows[k], maps[k].at(u)) }.toFloat()
    }
}

internal fun periodicSample(data: FloatArray, phase: Double): Double {
    val x = (phase - floor(phase)) * data.size
    val index = x.toInt() % data.size
    return mix(data[index].toDouble(), data[(index + 1) % data.size].toDouble(), x - floor(x))
}

internal fun mix(a: Double, b: Double, t: Double): Double = a + (b - a) * t
