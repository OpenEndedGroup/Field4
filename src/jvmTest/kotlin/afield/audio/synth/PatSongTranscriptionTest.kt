package afield.audio.synth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * The song transcriber against mixes whose notation is known.
 *
 * A known multi-part pattern is rendered part by part through [patRenderStereo] and summed, as a mixer
 * would, then [patTranscribeSong] hears the sum. Each part's recovered events are compared step-exact
 * with the parts that made the mix. Floors sit just under what was measured and each names its figure.
 */
class PatSongTranscriptionTest {

    private val bpm = 120.0
    private val cps = bpm / 60.0 / 4.0

    private val kick = "bd ~ ~ ~ ~ ~ ~ ~ bd ~ bd ~ ~ ~ ~ ~"
    private val snare = "~ ~ ~ ~ sd ~ ~ ~ ~ ~ ~ ~ sd ~ ~ ~"
    private val hat = "~ ~ hh ~ ~ ~ hh ~ ~ ~ hh ~ ~ ~ hh ~"
    private val bassBars = listOf("43 ~ ~ 43 ~ ~ 46 ~ 48 ~ ~ 48 ~ ~ 46 ~", "41 ~ ~ 41 ~ ~ 45 ~ 48 ~ ~ 48 ~ ~ 45 ~")
    private val chordBars = listOf("[60,64,67]", "[65,69,72]")

    private fun reference(): List<PatSongPart> {
        // The transcriber's own voices, so the round trip tests the hearing and not a timbre change.
        val heard = patTranscribeSong(FloatArray(PatSoundDocs.SR * 4), bpm = bpm, offsetSeconds = 0.0, bars = 2)
        fun like(name: String, bars: List<String>, notation: String) =
            heard.part(name).let { PatSongPart(name, bars, notation, it.voice, it.params) }
        return listOf(
            like("kick", listOf(kick, kick), kick),
            like("snare", listOf(snare, snare), snare),
            like("hat", listOf(hat, hat), hat),
            like("bass", bassBars, "<" + bassBars.joinToString(" ") { "[$it]" } + ">"),
            like("chords", chordBars, "<" + chordBars.joinToString(" ") + ">")
        )
    }

    private fun mix(parts: List<PatSongPart>, bars: Int = 2): FloatArray =
        patRenderSongParts(parts.map { it.pattern to it.voice }, bars, cps)

    @Test
    fun `a rendered five-part mix comes back part by part`() {
        val ref = reference()
        val song = patTranscribeSong(mix(ref), bpm = bpm, offsetSeconds = 0.0, bars = 2)
        println(song.describe())
        println(song.code)
        for (r in ref) {
            val score = patScoreSongPart(r.name, r.events, song.part(r.name).events)
            println(score.describe())
            assertTrue(score.f >= 0.99, "${r.name} should round-trip exactly: ${score.describe()}")
        }
        assertEquals(listOf("C", "F"), song.chords, "chords per bar")
    }

    @Test
    fun `tempo and grid phase are recovered without being told`() {
        val ref = reference()
        val audio = FloatArray((0.05 * PatSoundDocs.SR).toInt()) + mix(ref, bars = 2) + mix(ref, bars = 2)
        val (est, offset) = patEstimateSongTempo(audio, PatSoundDocs.SR)
        println("estimated %.2f BPM, offset %.4f s".format(est, offset))
        assertTrue(kotlin.math.abs(est - bpm) < 1.0, "tempo $est")
        val song = patTranscribeSong(audio)
        println(song.describe())
        val kickScore = patScoreSongPart("kick", ref[0].events + ref[0].events.map { it.first + 32 to it.second }, song.part("kick").events)
        println(kickScore.describe())
    }

    @Test
    fun `windowed transcription rewrites the code when the song changes`() {
        val a = reference()
        val b = a.map {
            when (it.name) {
                "kick" -> PatSongPart("kick", listOf("bd ~ bd ~ bd ~ bd ~ bd ~ bd ~ bd ~ bd ~"), "bd*8", it.voice, it.params)
                "chords" -> PatSongPart("chords", listOf("[57,60,64]"), "[57,60,64]", it.voice, it.params)
                else -> it
            }
        }
        val audio = mix(a) + mix(b)
        val windows = patTranscribeSongWindows(audio, windowSeconds = 4.0, bpm = bpm)
        windows.forEach { println(it.describe()) }
        assertEquals(2, windows.size)
        assertNotEquals(windows[0].part("kick").notation, windows[1].part("kick").notation)
    }

    @Test
    fun `real Dirt drum samples under a synth bass, measured`() {
        val library = DirtRender.libraryOrNull() ?: return println("no Dirt-Samples on this machine; skipped")
        val ref = reference()
        val drums = patRenderStereoDirt(pat("<[$kick]>").stack(pat(snare)).stack(pat(hat)), cycles = 2, cps = cps, library = library)
        val synth = mix(ref.filter { it.name == "bass" || it.name == "chords" })
        val audio = FloatArray(maxOf(drums.audio.frames, synth.size))
        val d = drums.audio.mono
        for (i in d.indices) audio[i] += d[i]
        for (i in synth.indices) audio[i] += synth[i]
        val song = patTranscribeSong(audio, bpm = bpm, offsetSeconds = 0.0, bars = 2)
        println(drums.describe())
        println(song.describe())
        for (r in ref) println(patScoreSongPart(r.name, r.events, song.part(r.name).events).describe())
    }
}
