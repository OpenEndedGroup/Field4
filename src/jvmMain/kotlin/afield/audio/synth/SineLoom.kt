@file:afield.runtime.completion.CompletionCategory("Synthesis")

package afield.audio.synth

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

/**
 * The frequency law shared by [SineLoom], its snapshots, and drawings of its partials.
 *
 * Partial zero is the root. At [morph] zero, adjacent partials have frequency ratio [spread]. At
 * one, their spacing is arithmetic, with the step chosen so partial +50 still has the same
 * frequency as it did in the geometric bank. Thus the root and highest partial stay fixed
 * throughout the morph. Arithmetic-side frequencies that would not be positive are silent; a
 * partially morphed voice keeps the positive, interpolated frequency.
 */
object SineLoomLaw {
    const val LOWEST_PARTIAL = -50
    const val HIGHEST_PARTIAL = 50
    const val VOICE_COUNT = HIGHEST_PARTIAL - LOWEST_PARTIAL + 1

    /** Frequency of signed [partial] in hertz, or zero when that voice is silent. */
    fun frequency(partial: Int, root: Double, spread: Double, morph: Double): Double {
        require(partial in LOWEST_PARTIAL..HIGHEST_PARTIAL) { "partial $partial is outside -50..50" }
        if (root <= 0.0 || spread <= 0.0 || !root.isFinite() || !spread.isFinite() || !morph.isFinite())
                return 0.0
        return frequency(partial, root, spread, morph.coerceIn(0.0, 1.0), spread.pow(HIGHEST_PARTIAL))
    }

    /** All 101 frequencies in signed-partial order, from -50 through +50. */
    fun frequencies(root: Double, spread: Double, morph: Double): DoubleArray {
        if (
                root <= 0.0 || spread <= 0.0 || !root.isFinite() || !spread.isFinite() || !morph.isFinite()
        ) {
            return DoubleArray(VOICE_COUNT)
        }
        val shape = morph.coerceIn(0.0, 1.0)
        val upperRatio = spread.pow(HIGHEST_PARTIAL)
        return DoubleArray(VOICE_COUNT) { index ->
            frequency(index + LOWEST_PARTIAL, root, spread, shape, upperRatio)
        }
    }

    /** Index of signed [partial] in the frequency and gain arrays. */
    fun index(partial: Int): Int {
        require(partial in LOWEST_PARTIAL..HIGHEST_PARTIAL) { "partial $partial is outside -50..50" }
        return partial - LOWEST_PARTIAL
    }

    internal fun frequency(
            partial: Int,
            root: Double,
            spread: Double,
            morph: Double,
            upperRatio: Double,
    ): Double {
        if (partial == 0) return root
        val geometric = root * spread.pow(partial)
        if (morph <= 0.0) return geometric.finitePositive()
        val arithmetic =
                (root + partial * (root * upperRatio - root) / HIGHEST_PARTIAL).coerceAtLeast(0.0)
        if (morph >= 1.0) return arithmetic.finitePositive()
        return ((1.0 - morph) * geometric + morph * arithmetic).finitePositive()
    }

    private fun Double.finitePositive() = if (isFinite() && this > 0.0) this else 0.0
}

/** The state published by a [SineLoom] after a real audio render, in signed-partial order. */
data class SineLoomSnapshot(
        val cycle: Long,
        val sampleRate: Double,
        val root: Double,
        val spread: Double,
        val morph: Double,
        val rollOff: Double,
        val frequencies: DoubleArray,
        /**
         * Signed gains after roll-off, normalization, and Nyquist fade. Their absolute sum is at most
         * one.
         */
        val gains: DoubleArray,
        /** Sum of absolute gains before Nyquist fade; zero when no voice is selected. */
        val normalization: Double,
) {
    init {
        require(frequencies.size == SineLoomLaw.VOICE_COUNT && gains.size == SineLoomLaw.VOICE_COUNT)
    }

    /** Number of voices whose rendered gain is not zero. */
    val audibleVoices: Int
        get() = gains.count { it != 0.0 }
}

/**
 * A free-running bank of 101 sine voices, signed partials -50 through +50 around a tuned root.
 *
 * Every voice owns a phase accumulator. Changing [root], [spread], or [morph] changes phase
 * velocity, never phase itself, so the spacing law can move continuously without resetting the
 * bank. [rollOff] sets the default gain law, `1 / (1 + abs(partial) * rollOff)`. An optional
 * 101-entry [gainMultipliers] array scales those gains per partial, and [phaseOffsetsRadians]
 * places their initial phases. [activePartials] can select one side or any other subset of the
 * signed bank; phase continues for deselected voices so reselecting them does not restart them.
 *
 * Output is normalized by the sum of absolute selected gains before Nyquist fade. It therefore
 * stays bounded as voices are selected or cross zero frequency, while the 85%..98%-of-Nyquist fade
 * remains audible. The bank is a source, not an effect: compose ordinary operations such as `loom *
 * adsr(...)`, `loom / lpf(...)`, or `loom / Waveshaper.tanh(...)` for gating and shaping.
 *
 * [snapshot] is published only by the render path. Read it from a display loop if needed, but never
 * call [render] from that loop: the audio graph owns and advances this signal.
 */
class SineLoom(
        val root: Param = Param(110f),
        val spread: Param = Param(1.04f),
        /** Zero is geometric spacing; one is arithmetic spacing with a fixed highest partial. */
        val morph: Param = Param(0f),
        val rollOff: Param = Param(0.08f),
        activePartials: IntRange = SineLoomLaw.LOWEST_PARTIAL..SineLoomLaw.HIGHEST_PARTIAL,
        gainMultipliers: DoubleArray? = null,
        phaseOffsetsRadians: DoubleArray = DoubleArray(SineLoomLaw.VOICE_COUNT),
) : Signal() {
    @Volatile
    var activePartials: IntRange = activePartials
        private set

    private val phases = DoubleArray(SineLoomLaw.VOICE_COUNT)
    private val phaseOffsets = phaseOffsetsRadians.copyOf()
    private val gainMultipliers =
            gainMultipliers?.copyOf() ?: DoubleArray(SineLoomLaw.VOICE_COUNT) { 1.0 }
    private val frequencyScratch = DoubleArray(SineLoomLaw.VOICE_COUNT)
    private val gainScratch = DoubleArray(SineLoomLaw.VOICE_COUNT)
    private val gains = DoubleArray(SineLoomLaw.VOICE_COUNT)
    private val gainSteps = DoubleArray(SineLoomLaw.VOICE_COUNT)
    private val phaseIncrements = DoubleArray(SineLoomLaw.VOICE_COUNT)
    private val phaseIncrementSteps = DoubleArray(SineLoomLaw.VOICE_COUNT)

    private var rootBuf = FloatArray(0)
    private var spreadBuf = FloatArray(0)
    private var morphBuf = FloatArray(0)
    private var rollOffBuf = FloatArray(0)
    private var normalization = 0.0
    private var normalizationStep = 0.0
    private var initialized = false

    @Volatile
    var snapshot: SineLoomSnapshot? = null
        private set

    init {
        requireSelection(activePartials)
        require(this.gainMultipliers.size == SineLoomLaw.VOICE_COUNT) {
            "gain multipliers must have 101 entries"
        }
        require(phaseOffsets.size == SineLoomLaw.VOICE_COUNT) { "phase offsets must have 101 entries" }
        require(this.gainMultipliers.all { it.isFinite() }) { "gain multipliers must be finite" }
        require(phaseOffsets.all { it.isFinite() }) { "phase offsets must be finite" }
    }

    /** Change the selection without resetting any voice's phase. */
    fun selectPartials(range: IntRange) {
        requireSelection(range)
        activePartials = range
    }

    /** The fixed gain multiplier for signed [partial]. */
    fun gainMultiplier(partial: Int): Double = gainMultipliers[SineLoomLaw.index(partial)]

    override fun generate(output: FloatArray, numFrames: Int, ctx: SynthContext) {
        if (numFrames == 0) return
        if (rootBuf.size < numFrames) {
            rootBuf = FloatArray(numFrames)
            spreadBuf = FloatArray(numFrames)
            morphBuf = FloatArray(numFrames)
            rollOffBuf = FloatArray(numFrames)
        }
        root.render(rootBuf, numFrames, ctx)
        spread.render(spreadBuf, numFrames, ctx)
        morph.render(morphBuf, numFrames, ctx)
        rollOff.render(rollOffBuf, numFrames, ctx)

        val invSr = ctx.inverseSampleRate.toDouble()
        val nyquist = ctx.nyquist.toDouble()
        val selection = activePartials
        val controlIndex = numFrames - 1
        val rootHz = rootBuf[controlIndex].toDouble().let { if (it.isFinite() && it > 0.0) it else 0.0 }
        val ratio =
                spreadBuf[controlIndex].toDouble().let { if (it.isFinite() && it > 0.0) it else 0.0 }
        val morphValue = morphBuf[controlIndex].toDouble()
        val shape = if (morphValue.isFinite()) morphValue.coerceIn(0.0, 1.0) else 0.0
        val falloff =
                rollOffBuf[controlIndex].toDouble().let { if (it.isFinite() && it > 0.0) it else 0.0 }
        val controlsValid = rootHz > 0.0 && ratio > 0.0 && morphValue.isFinite()
        val upperRatio = if (ratio > 0.0) ratio.pow(SineLoomLaw.HIGHEST_PARTIAL) else 0.0
        var targetNormalization = 0.0

        // Evaluate the law once at the block's control-rate target. The audio thread owns all of this
        // state; sample-linear increments and gains make parameter moves continuous without zippering.
        for (voice in 0 until SineLoomLaw.VOICE_COUNT) {
            val partial = voice + SineLoomLaw.LOWEST_PARTIAL
            val hz =
                    if (controlsValid) {
                        SineLoomLaw.frequency(partial, rootHz, ratio, shape, upperRatio)
                    } else 0.0
            frequencyScratch[voice] = hz
            val selected = partial in selection && hz > 0.0
            val baseGain =
                    if (selected) gainMultipliers[voice] / (1.0 + abs(partial) * falloff) else 0.0
            targetNormalization += abs(baseGain)
            val targetGain = baseGain * nyquistGain(hz, nyquist)
            gainScratch[voice] = targetGain
            val targetIncrement = 2.0 * PI * hz * invSr
            if (initialized) {
                phaseIncrementSteps[voice] = (targetIncrement - phaseIncrements[voice]) / numFrames
                gainSteps[voice] = (targetGain - gains[voice]) / numFrames
            } else {
                phaseIncrements[voice] = targetIncrement
                phaseIncrementSteps[voice] = 0.0
                gains[voice] = targetGain
                gainSteps[voice] = 0.0
            }
        }
        if (initialized) {
            normalizationStep = (targetNormalization - normalization) / numFrames
        } else {
            normalization = targetNormalization
            normalizationStep = 0.0
        }
        initialized = true

        for (i in 0 until numFrames) {
            var sum = 0.0
            for (voice in 0 until SineLoomLaw.VOICE_COUNT) {
                val phase = phases[voice]
                sum += gains[voice] * sin(phase + phaseOffsets[voice])
                var advanced = phase + phaseIncrements[voice]
                if (advanced >= 2.0 * PI) {
                    advanced -= 2.0 * PI
                    if (advanced >= 2.0 * PI) advanced %= 2.0 * PI
                }
                phases[voice] = advanced
                phaseIncrements[voice] += phaseIncrementSteps[voice]
                gains[voice] += gainSteps[voice]
            }
            output[i] = if (normalization > 0.0) (sum / normalization).toFloat() else 0.0f
            normalization += normalizationStep
        }

        snapshot =
                SineLoomSnapshot(
                        cycle = ctx.cycleId,
                        sampleRate = ctx.sampleRate.toDouble(),
                        root = rootHz,
                        spread = ratio,
                        morph = shape,
                        rollOff = falloff,
                        frequencies = frequencyScratch.copyOf(),
                        gains =
                                DoubleArray(SineLoomLaw.VOICE_COUNT) {
                                    if (targetNormalization > 0.0) gainScratch[it] / targetNormalization else 0.0
                                },
                        normalization = targetNormalization,
                )
    }
}

private fun requireSelection(range: IntRange) {
    require(range.first >= SineLoomLaw.LOWEST_PARTIAL && range.last <= SineLoomLaw.HIGHEST_PARTIAL) {
        "active partials $range must be within -50..50"
    }
}

private fun nyquistGain(frequencyHz: Double, nyquist: Double): Double {
    if (frequencyHz <= 0.0 || nyquist <= 0.0) return 0.0
    val x = frequencyHz / nyquist
    if (x <= 0.85) return 1.0
    if (x >= 0.98) return 0.0
    val t = ((x - 0.85) / (0.98 - 0.85)).coerceIn(0.0, 1.0)
    return 1.0 - t * t * (3.0 - 2.0 * t)
}
