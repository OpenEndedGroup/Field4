package afield.audio.synth

import afield.audio.engine.WavFloatArrayWriter
import kotlin.math.sqrt

/** Offline sound for the SineLoom section of `spectral_examples.md`. */
object SineLoomDocs {
    const val SR = 48_000
    const val MORPH_SECONDS = 8.0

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
