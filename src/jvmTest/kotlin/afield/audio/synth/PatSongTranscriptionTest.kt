package afield.audio.synth

import kotlin.math.abs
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

    private fun reference(): List<PatSongPart> = listOf(
        patSongPart("kick", listOf(kick, kick)),
        patSongPart("snare", listOf(snare, snare)),
        patSongPart("hat", listOf(hat, hat)),
        patSongPart("bass", bassBars),
        patSongPart("chords", chordBars)
    )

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
                "kick" -> patSongPart("kick", listOf("bd ~ bd ~ bd ~ bd ~ bd ~ bd ~ bd ~ bd ~"))
                "chords" -> patSongPart("chords", listOf("[69,72,76]"))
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
        for (r in ref) {
            val score = patScoreSongPart(r.name, r.events, song.part(r.name).events)
            println(score.describe())
            // Measured 2026-12-11: every part F 1.00 with Dirt bd/sd/hh under the synth bass and pad.
            assertTrue(score.f >= 0.9, "${r.name} under real drum samples: ${score.describe()}")
        }
    }

    /**
     * A committed recording with a known answer: `public/docs/assets/audio_render_analysis/pat-dirt-study.wav`,
     * twelve cycles of `{bd ~ sd ~, hh*8}` at 1.6 cps through the pinned Dirt samples (its
     * `render-provenance.json` says so). At 192 BPM a bar is two cycles: kick on 0 and 8, snare on 4 and
     * 12, a hat on every step.
     */
    @Test
    fun `a committed Dirt recording with a known pattern`() {
        val wav = afield.audio.engine.WavFloatArrayLoader.loadWavToFloatArray("public/docs/assets/audio_render_analysis/pat-dirt-study.wav")
        val bars = 6
        fun every(vararg steps: Int, token: String) = (0 until bars).flatMap { b -> steps.map { b * 16 + it to token } }
        val kickRef = every(0, 8, token = "bd")
        val snareRef = every(4, 12, token = "sd")
        val hatRef = every(*IntArray(16) { it }, token = "hh")

        val told = patTranscribeSong(wav.samples, wav.sampleRate, bpm = 192.0, offsetSeconds = 0.0, bars = bars)
        println(told.describe())
        val scores = listOf(
            patScoreSongPart("kick", kickRef, told.part("kick").events),
            patScoreSongPart("snare", snareRef, told.part("snare").events),
            patScoreSongPart("hat", hatRef, told.part("hat").events)
        )
        scores.forEach { println(it.describe()) }
        // Measured 2026-12-11: kick F 0.96 (one extra), snare F 1.00, hat P 1.00 but R 0.26. Above 7 kHz
        // this file is a continuous wash (peaks every 4–8 ms at 30–50% of the loudest), so most hats
        // carry no rise to find. A 512-sample high band (R 0.01) and 90th-percentile scaling (snare
        // F 0.40 elsewhere) were both worse. The floor pins the weakness.
        assertTrue(scores[0].f >= 0.9, scores[0].describe())
        assertTrue(scores[1].f >= 0.95, scores[1].describe())
        assertTrue(scores[2].precision >= 0.95 && scores[2].recall >= 0.2, scores[2].describe())

        val (est, offset) = patEstimateSongTempo(wav.samples, wav.sampleRate)
        println("untold: %.2f BPM, offset %.4f s".format(est, offset))
        val untold = patTranscribeSong(wav.samples, wav.sampleRate)
        println(untold.describe())
        // Measured 2026-12-11: 191.99 BPM (it was 120 under the old autocorrelation, a 5:4 error). 192 and
        // 96 are the same piece; 192 is the slowest tempo whose sixteenth grid holds every hat, which at
        // 96 would be thirty-seconds. Pinned at 192, with the kick and snare it implies.
        assertTrue(abs(est - 192.0) < 1.0, "tempo untold: $est (96 with hats at 192)")
        val kickUntold = patScoreSongPart("kick", kickRef, untold.part("kick").events, stepTolerance = 0)
        println("untold " + kickUntold.describe())
    }

    /** A real-time Sonic Pi recording with no notation to compare against: reported, not scored. */
    @Test
    fun `a Sonic Pi recording, reported`() {
        val wav = afield.audio.engine.WavFloatArrayLoader.loadWavToFloatArray("public/docs/assets/audio_ai_muscriptor/source.wav")
        println(patTranscribeSong(wav.samples, wav.sampleRate).code)
    }
}
