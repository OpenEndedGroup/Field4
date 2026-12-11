package afield.audio.synth

import afield.audio.engine.WavFloatArrayWriter

/**
 * The two audio clips beside the round trip in `public/docs/audio_render_analysis.md`, rendered offline
 * for the docs runner's `audio=` fence.
 *
 * It repeats the page's box. Five parts are written with [patSongPart] and rendered to one mix through
 * [patRenderSongParts]. That clip is `written`. The mix is then heard by [patTranscribeSong], with no tempo
 * given, and played back through [patRenderSong]. That clip is `heard`. Both go through the same
 * [patVoice] voices and are peak-normalised alike, so they can be compared by ear.
 */
object PatSongTranscriptionDocs {
    /** The clips, by `audio-spec`. */
    val CLIPS: List<String> = listOf("written", "heard")

    /** The page's five-part song: two bars at 120 BPM. */
    fun written(): List<PatSongPart> {
        val kick = "bd ~ ~ ~ ~ ~ ~ ~ bd ~ bd ~ ~ ~ ~ ~"
        val snare = "~ ~ ~ ~ sd ~ ~ ~ ~ ~ ~ ~ sd ~ ~ ~"
        val hat = "~ ~ hh ~ ~ ~ hh ~ ~ ~ hh ~ ~ ~ hh ~"
        return listOf(
            patSongPart("kick", listOf(kick, kick)),
            patSongPart("snare", listOf(snare, snare)),
            patSongPart("hat", listOf(hat, hat)),
            patSongPart("bass", listOf("43 ~ ~ 43 ~ ~ 46 ~ 48 ~ ~ 48 ~ ~ 46 ~", "41 ~ ~ 41 ~ ~ 45 ~ 48 ~ ~ 48 ~ ~ 45 ~")),
            patSongPart("chords", listOf("[60,64,67]", "[65,69,72]")),
        )
    }

    /** The mix the page's box transcribes: 50 ms of silence, then two bars at one cycle per bar. */
    fun mix(): FloatArray = FloatArray(2205) + patRenderSongParts(written().map { it.pattern to it.voice }, cycles = 2, cps = 0.5)

    /** Clip [name] as mono samples at [PatSoundDocs.SR]. */
    fun render(name: String): FloatArray = when (name) {
        "written" -> mix()
        "heard" -> patRenderSong(patTranscribeSong(mix()))
        else -> error("unknown song clip '$name'; known: $CLIPS")
    }

    /** Offline-render clip [name] and write a stereo 16-bit PCM WAV to [outPath]. */
    fun renderWav(name: String, outPath: String) {
        val audio = render(name)
        require(audio.any { it != 0f }) { "clip '$name' rendered silence" }
        WavFloatArrayWriter.writeStereo16(outPath, audio, audio, PatSoundDocs.SR, normalizePeak = 0.9f)
    }
}
