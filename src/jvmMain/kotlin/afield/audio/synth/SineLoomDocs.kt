package afield.audio.synth

import afield.audio.analysis.Spectrum
import afield.audio.analysis.WindowType
import afield.audio.analysis.fft
import afield.audio.engine.WavFloatArrayWriter
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Offline sound for the SineLoom section of `spectral_examples.md`. */
object SineLoomDocs {
    const val SR = 48_000
    const val MORPH_SECONDS = 8.0
    private const val MEASUREMENT_FFT_SIZE = 32_768

    /** One law-indexed partial. Clipped arithmetic voices remain explicit, without a fake peak. */
    data class MeasuredPeak(val hz: Double, val db: Double, val audible: Boolean)

    /** The early geometric and late arithmetic spectra, measured against one shared dB reference. */
    data class MeasuredPartials(
            val early: List<MeasuredPeak>,
            val late: List<MeasuredPeak>,
    ) {
        val clippedArithmeticVoices: Int
            get() = late.count { !it.audible }
    }

    /**
     * The named scene used by the playable `morph` audio fence. Spacing stays geometric for two
     * seconds, moves continuously to arithmetic over the next five, then holds. The separate gate is
     * an ordinary Signal multiplication: SineLoom itself remains a free-running source.
     */
    fun scene(name: String): Signal =
            when (name) {
                "morph" -> {
                    val shape =
                            Param().also {
                                it.supplier = { smoothStep((time - 2.0f) / 5.0f) }
                            }
                    val loom = SineLoom(root = Param(110f), spread = Param(1.04f), morph = shape)
                    val gate =
                            Param().also {
                                it.supplier = {
                                    val fadeIn = (time / 0.08f).coerceIn(0f, 1f)
                                    val fadeOut = ((MORPH_SECONDS.toFloat() - time) / 0.12f).coerceIn(0f, 1f)
                                    smoothStep(fadeIn) * smoothStep(fadeOut)
                                }
                            }
                    loom * gate
                }

                else -> throw IllegalArgumentException("unknown SineLoom scene: $name")
            }

    /** Render a scene without peak normalization, for measurement as well as for the WAV writer. */
    fun renderSamples(name: String, seconds: Double = MORPH_SECONDS): FloatArray {
        require(name == "morph") { "unknown SineLoom scene: $name" }
        require(seconds == MORPH_SECONDS) { "the morph scene is exactly $MORPH_SECONDS seconds" }
        val samples = renderSignalsOffline(seconds, scene(name), sampleRate = SR, block = 256)[0]
        require(samples.all { it.isFinite() }) { "non-finite sample in SineLoom $name" }
        require(samples.any { it != 0f }) { "silent SineLoom scene: $name" }
        return samples
    }

    /** Measure all 101 signed partials in held geometric and arithmetic windows of the real render. */
    fun measurePartials(samples: FloatArray = renderSamples("morph")): MeasuredPartials {
        val n = MEASUREMENT_FFT_SIZE
        require(samples.size >= 7 * SR + n) { "the morph measurement needs the complete scene" }
        fun measured(start: Int) =
                fft(
                        DoubleArray(n) { samples[start + it].toDouble() },
                        WindowType.HANN,
                        SR.toDouble(),
                )
        val early = measured(12_000)
        val late = measured(7 * SR)
        val earlyM = early.magnitudeOneSided()
        val lateM = late.magnitudeOneSided()
        val reference = maxOf(earlyM.max(), lateM.max())
        return MeasuredPartials(
                peaks(early, earlyM, 0.0, reference),
                peaks(late, lateM, 1.0, reference),
        )
    }

    // The law chooses only the search window. Measured bins supply both coordinates.
    private fun peaks(
            spectrum: Spectrum,
            magnitude: DoubleArray,
            morph: Double,
            reference: Double,
    ): List<MeasuredPeak> {
        val n = MEASUREMENT_FFT_SIZE
        val law = SineLoomLaw.frequencies(110.0, 1.04, morph)
        return (-50..50).map { partial ->
            val expected = law[partial + 50]
            if (expected <= 0.0) {
                MeasuredPeak(0.0, -48.0, false)
            } else {
                val bin = expected * n / SR
                val center = bin.roundToInt().coerceIn(1, n / 2 - 1)
                var peakBin = center
                for (bin in center - 1..center + 1) {
                    if (magnitude[bin] > magnitude[peakBin]) peakBin = bin
                }
                val relative = magnitude[peakBin] / reference
                val db = 20 * log10(relative.coerceAtLeast(1e-6))
                MeasuredPeak(spectrum.binFrequency(peakBin), db, true)
            }
        }
    }

    /** Regenerate `public/docs/assets/sineloom/morph.wav` for scene `morph`. */
    fun renderWav(name: String, outPath: String) {
        val samples = renderSamples(name)
        val rms = sqrt(samples.map { it.toDouble() * it }.average())
        val peak = samples.maxOf { kotlin.math.abs(it.toDouble()) }
        require(rms > 0.0001 && peak > 0.001) { "invalid SineLoom render $name: rms=$rms peak=$peak" }
        WavFloatArrayWriter.writeMono16(outPath, samples, SR, normalizePeak = 0.72f)
    }

    /** Optional output path; the default is the committed documentation asset. */
    @JvmStatic
    fun main(args: Array<String>) {
        val out = args.firstOrNull() ?: "public/docs/assets/sineloom/morph.wav"
        renderWav("morph", out)
    }
}

private fun smoothStep(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
