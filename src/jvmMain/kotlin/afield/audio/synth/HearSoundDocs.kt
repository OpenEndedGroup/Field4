package afield.audio.synth

import afield.audio.engine.WavFloatArrayWriter
import kotlin.math.roundToInt

/**
 * The listening clips for "A recording's words" on `spectral_examples.md`, rendered offline from the
 * page's recording: Cori Samuel reading "Jabberwocky" for LibriVox (public domain), whose word times
 * are kept beside it, so no speech model is needed. The docs runner calls [renderWav].
 *
 * - `reading`: the first two stanzas as read, the soundtrack of the lettering film.
 * - `piano`: the second stanza with [Piano] playing the pitch of each word, as the page's box does.
 */
object HearSoundDocs {
    /** The scenes, in page order. */
    val SCENES = listOf("reading", "piano")

    private const val RECORDING = "public/docs/assets/spectral_examples/jabberwocky_carroll_cs_64kb.mp3"

    /** The whole reading, with the poem's words and lines. */
    fun reading(): Speech = hear(RECORDING)

    /** The film's soundtrack: from 0.6 s before the first word to just before the third stanza. */
    fun twoStanzas(): Speech = reading().let { said ->
        said.clip(said.words[0].start - 0.6, said.lines[8][0].start - 0.7)
    }

    /** The page's "piano that follows the reader" mix, at 44.1 kHz. */
    fun pianoMix(): FloatArray {
        val said = reading()
        val verse = said.clip(said.lines[4][0].start - 0.2, said.lines[7].last().end + 1.2)
        val tune = verse.pattern { word ->
            val hz = (0..20).mapNotNull { verse.pitchAt(word.start + word.duration * it / 20) }.sorted()
            if (hz.isEmpty()) "~" else patHzToMidi(hz[hz.size / 2]).roundToInt().toString()
        }
        val piano = pianoRender(verse.seconds) { play(tune, cps = 1 / verse.seconds, startFrame = 0) }.mono
        val voice = verse.resampled(44_100)
        return FloatArray(voice.size) { voice[it] + piano.getOrElse(it) { 0f } }
    }

    /** Render scene [name] to a mono WAV at [outPath]. */
    fun renderWav(name: String, outPath: String) {
        val (samples, rate) = when (name) {
            "reading" -> twoStanzas().let { it.samples to it.sampleRate }
            "piano" -> pianoMix() to 44_100
            else -> error("unknown HearSoundDocs scene '$name'; known: $SCENES")
        }
        require(samples.all { it.isFinite() } && samples.any { it != 0f }) { "scene '$name' rendered silence or NaN" }
        WavFloatArrayWriter.writeMono16(outPath, samples, rate, normalizePeak = 0.9f)
    }
}
