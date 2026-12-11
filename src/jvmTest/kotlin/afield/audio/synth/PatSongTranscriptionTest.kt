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
    fun `Dirt drum samples under a synth bass, measured`() {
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
     * The easy case: `public/docs/assets/audio_render_analysis/pat-dirt-study.wav` is not a recording but a
     * Field render through real Dirt samples, 7.5 s of drums only — twelve cycles of `{bd ~ sd ~, hh*8}` at
     * 1.6 cps (its `render-provenance.json` says so). One cycle is one beat at 96 BPM. Told 192 BPM, a bar
     * of sixteen steps is two cycles: kick on 0 and 8, snare on 4 and 12, a hat on every step.
     */
    @Test
    fun `a Field render through real Dirt samples, with a known pattern`() {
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

        // Drums only: no chord anywhere, so no key. It used to say "E minor".
        assertEquals("no key", told.key, "a drums-only file has no key")

        val tempo = patEstimateSongTempo(wav.samples, wav.sampleRate)
        println("untold: $tempo")
        val untold = patTranscribeSong(wav.samples, wav.sampleRate)
        println(untold.describe())
        // Measured 2026-12-11: 96.0 BPM with eight steps a beat. The grid alone said 192 (and before that
        // the autocorrelation said 120, a 5:4 error); a grid above 140 is now read as half the tempo with
        // thirty-second steps, so the hats still have somewhere to go.
        assertTrue(abs(tempo.bpm - 96.0) < 0.5, "tempo untold: $tempo")
        assertEquals(8, tempo.stepsPerBeat, "hats on every thirty-second need eight steps a beat")
        val untoldBars = untold.bars
        fun every32(vararg steps: Int, token: String) = (0 until untoldBars).flatMap { b -> steps.map { b * 32 + it to token } }
        val untoldScores = listOf(
            patScoreSongPart("kick", every32(0, 8, 16, 24, token = "bd"), untold.part("kick").events),
            patScoreSongPart("snare", every32(4, 12, 20, 28, token = "sd"), untold.part("snare").events),
            patScoreSongPart("hat", every32(*IntArray(32) { it }, token = "hh"), untold.part("hat").events)
        )
        untoldScores.forEach { println("untold " + it.describe()) }
        assertTrue(untoldScores[0].f >= 0.9 && untoldScores[1].f >= 0.9, untoldScores.joinToString { it.describe() })
    }

    /**
     * A real track: "hiphop1 85BPM C#min" by Jghoffman418 (freesound.org/people/Jghoffman418/sounds/710123,
     * CC BY 4.0), drums, 808 bass, piano chords and a xylophone line, stated 85 BPM in C♯ minor. There is
     * no ground truth for the parts, so only what is stated is asserted.
     */
    @Test
    fun `a CC BY hip-hop track, checked against its stated tempo and key`() {
        val wav = afield.audio.engine.WavFloatArrayLoader.loadWavToFloatArray(
            "public/docs/assets/audio_render_analysis/freesound-710123-hiphop1-85bpm.wav"
        )
        val tempo = patEstimateSongTempo(wav.samples, wav.sampleRate)
        val untold = patTranscribeSong(wav.samples, wav.sampleRate)
        val told = patTranscribeSong(wav.samples, wav.sampleRate, bpm = 85.0)
        println("untold tempo: $tempo")
        println(untold.describe())
        println(untold.code)
        println(told.describe())
        println(told.code)
        // Measured 2026-12-11: untold 85.02 BPM against the stated 85, four steps a beat. Key "C# major"
        // against the stated C# minor: the tonic is right and the mode is wrong (bars alternate C#m and C#,
        // and six of eight read major). Pinned as measured, the mode as a known miss.
        assertTrue(abs(tempo.bpm - 85.0) < 1.0, "tempo untold: $tempo, stated 85")
        assertTrue(untold.key.startsWith("C# "), "key ${untold.key}, stated C# minor")
    }

    /** A real-time Sonic Pi recording with no notation to compare against: reported, not scored. */
    @Test
    fun `a Sonic Pi recording, reported`() {
        val wav = afield.audio.engine.WavFloatArrayLoader.loadWavToFloatArray("public/docs/assets/audio_ai_muscriptor/source.wav")
        println(patTranscribeSong(wav.samples, wav.sampleRate).code)
    }

    /** The page's two clips: both sound, and the heard one is as long as the written one to within 10%. */
    @Test
    fun `the docs clips, written and heard, are both audible and comparable`() {
        val written = PatSongTranscriptionDocs.render("written")
        val heard = PatSongTranscriptionDocs.render("heard")
        fun rms(x: FloatArray) = kotlin.math.sqrt(x.sumOf { it.toDouble() * it } / x.size)
        println("written ${written.size} samples rms %.4f, heard ${heard.size} samples rms %.4f".format(rms(written), rms(heard)))
        assertTrue(rms(written) > 1e-3 && rms(heard) > 1e-3, "both clips must sound")
        assertTrue(abs(written.size - heard.size) <= written.size / 10, "lengths ${written.size} vs ${heard.size}")
    }
}
