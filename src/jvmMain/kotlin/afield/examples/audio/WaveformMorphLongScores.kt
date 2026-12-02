package afield.examples.audio

import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformMorphGrid
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformRegistrationSettings
import afield.audio.synth.Const
import afield.audio.synth.Delay
import afield.audio.synth.Line
import afield.audio.synth.MarfFieldClock
import afield.audio.synth.Param
import afield.audio.synth.SamplesSignal
import afield.audio.synth.Signal
import afield.audio.synth.SineOsc
import afield.audio.synth.StereoAudioSample
import afield.audio.synth.curves
import afield.audio.synth.marf
import afield.audio.synth.nums
import afield.audio.synth.pat
import afield.audio.synth.patHzToMidi
import afield.audio.synth.patMidiToHz
import afield.audio.synth.renderSignalsOffline
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt

/** Three extended scores whose blend controls have their own musical time. */
internal object WaveformMorphLongScores {
    private val rate = WaveformMorphStudies.sampleRate
    private const val controlRate = 240

    fun render(name: String): FloatArray = when (name) {
        "music-marf-lanterns" -> marfLanterns()
        "music-crosscurrent" -> crosscurrent()
        "music-faultline" -> faultline()
        else -> error("Unknown waveform score: $name")
    }

    private fun pair(x: Double) = [1 - x, x].toDoubleArray()

    private fun bank(first: String, second: String): WaveformMorphGrid {
        val sources = [first, second].map(WaveformMorphStudies::surface)
        val fit = WaveformRegistration.fit(sources, WaveformRegistrationSettings(timeRows = 74, timeRadius = 0.08))
        return WaveformMorphGrid.bake(fit, resolution = 7, relativePitch = true, durationSeconds = 3.1) { shape, phase ->
            WaveformMix(
                shape = pair(shape),
                deformation = pair(phase),
                pitch = pair(0.32),
                envelope = pair(0.4),
                time = pair(0.45),
                phaseStretch = 0.85 + 1.15 * phase,
            )
        }
    }

    private data class Note(val start: Double, val end: Double, val key: Double) {
        val hz get() = patMidiToHz(key)
    }

    private fun notes(source: String, cps: Double, bars: Int, offset: Double = 0.0): List<Note> =
        pat(source.trimIndent()).scheduled(cps = cps, clock = null)
            .takeWhile { it.start + offset < bars / cps }
            .mapNotNull { event ->
                event.value.toDoubleOrNull()?.let { Note(event.start + offset, min(event.end + offset, bars / cps), it) }
            }.toList()

    private fun contour(seconds: Double, value: (Double) -> Double): StereoAudioSample {
        val samples = FloatArray((seconds * controlRate).roundToInt() + 2) { i -> value(i.toDouble() / controlRate).toFloat() }
        return StereoAudioSample(samples, sampleRate = controlRate.toFloat())
    }

    // A note reads its own window of an arrangement-wide control lane.
    private fun lane(source: StereoAudioSample, start: Double, length: Double, low: Double = 0.0, high: Double = 1.0): Signal {
        val samples = FloatArray((length * rate).roundToInt() + 1) { i ->
            val t = start + i.toDouble() / rate
            (low + (high - low) * source.readLeft(t * controlRate)).toFloat()
        }
        return SamplesSignal(samples)
    }

    private fun add(
        score: FloatArray, note: Note, voice: Signal, level: Float,
        attack: Double = 0.025, release: Double = 0.12,
    ) {
        val length = (note.end - note.start + release).coerceAtMost(3.1)
        val buffer = renderSignalsOffline(length, voice, sampleRate = rate)[0]
        val start = (note.start * rate).roundToInt()
        val count = min(score.size - start, buffer.size)
        for (i in 0 until count) {
            val edge = min(i / (rate * attack), (count - 1 - i) / (rate * release)).coerceIn(0.0, 1.0)
            score[start + i] += (buffer[i] * level * edge * edge * (3 - 2 * edge)).toFloat()
        }
    }

    private fun tone(hz: Double, secondHarmonic: Float = 0f): Signal =
        SineOsc(Param(hz.toFloat())) + SineOsc(Param((hz * 2).toFloat())) * secondHarmonic

    private fun finish(score: FloatArray, delay: Float, wet: Float): FloatArray {
        val voice = SamplesSignal(score) / Delay(delayTime = Param(delay), feedback = Param(0.32f), mix = Param(wet))
        val result = renderSignalsOffline(score.size.toDouble() / rate, voice, sampleRate = rate)[0]
        val gain = 0.70f / result.maxOf { abs(it) }.coerceAtLeast(1e-5f)
        return FloatArray(result.size) { i ->
            val fade = ((result.lastIndex - i).toFloat() / (rate * 0.24f)).coerceIn(0f, 1f)
            result[i] * gain * fade
        }
    }

    private fun marfLanterns(): FloatArray {
        val cps = 0.70
        val bars = 36
        val seconds = bars / cps + 1.6
        val score = FloatArray((seconds * rate).roundToInt())
        val morph = bank("clarinet", "trumpet")

        val shape = marf(
            value = pat("<.08 .92 .34 .76 .17 .59 1 .12>").nums(),
            duration = pat("<1.5 .75 2.25 .5 1 1.75 .25 2>").nums(),
            curve = curves("<smooth exp:2 osc:0.5 linear exp:0.5 smooth linear osc:1>"),
            fields = MarfFieldClock.STAGES,
            initial = 0.10,
            name = "shape",
        )
        val deformation = marf(
            value = pat("<.22 .83 .06 .66 .32 1 .18>").nums(),
            duration = pat("<.75 1.25 .375 2.125 .5 1.875 .625>").nums(),
            curve = curves("<linear smooth linear exp:2 osc:0.5 smooth osc:1>"),
            fields = MarfFieldClock.STAGES,
            initial = 0.28,
            name = "phase",
        )
        val x = contour(seconds) { shape.atSeconds(it, cps).value }
        val y = contour(seconds) { deformation.atSeconds(it, cps).value }

        val lead = notes(
            """
            <
              [~ 69 72 74] 77 [76 72] [69 ~] [~ 67 69 72] 74 [72 67] ~
              [~ 69 72 74] [77 81] 79 [76 ~] [~ 74 72] 67 [69 72 69] ~
              74 [~ 77 81] 84 [81 77] [~ 76 74] 72 [69 67] 65
              [67 72] 76 [~ 77 76] 74 [~ 72 69] 67 [69 65] ~
              [~ 69 72 74] [77 72] 69 ~
            >
            """, cps, bars,
        )
        for ((index, note) in lead.withIndex()) {
            val length = note.end - note.start + 0.22
            val synth = morph.voice(lane(x, note.start, length), lane(y, note.start, length), note.hz, 0.08f, 0.12f)
            add(score, note, synth, if (index % 5 == 0) 0.75f else 0.58f, attack = 0.065, release = 0.22)
        }

        // The bass plays through the MARF reader's changes. The horn-like chords enter in the middle.
        val bass = notes(
            "<[38 ~] 38 [41 45] ~ [36 ~] 36 [43 41] ~ [38 ~] 38 [41 45] ~ [36 ~] 36 [43 41] ~ " +
                "[34 ~] 34 [41 45] ~ [36 ~] 36 [43 41] ~ [40 ~] 40 [43 47] ~ [38 ~] 38 [45 41] ~ 38 41 38 ~>",
            cps, bars,
        )
        for (note in bass) add(score, note, tone(note.hz, 0.18f), 0.13f, attack = 0.035, release = 0.18)
        val harmony = notes(
            "<~ ~ ~ ~ ~ ~ ~ ~ ~ ~ [53,60,64] ~ [52,57,62] ~ [55,60,65] ~ " +
                "[53,60,64] ~ [53,60,65] ~ [52,55,62] ~ [55,59,64] ~ [55,59,64] ~ [57,60,64] ~ [53,57,62] ~ [55,60,64] ~ ~ [53,57,62] ~ ~>",
            cps, bars,
        )
        for (note in harmony) {
            val length = note.end - note.start + 0.36
            val synth = morph.voice(lane(x, note.start, length, 0.16, 0.62), Const(0.26f), note.hz, 0f, 0.03f)
            add(score, note, synth, 0.20f, attack = 0.18, release = 0.36)
        }
        return finish(score, delay = (0.25 / cps).toFloat(), wet = 0.24f)
    }

    private fun crosscurrent(): FloatArray {
        val cps = 0.84
        val bars = 40
        val seconds = bars / cps + 1.5
        val score = FloatArray((seconds * rate).roundToInt())
        val morph = bank("cello", "trumpet")
        val accents = notes("<[1 ~ .5 ~ ~ .8 ~ .35] [1 ~ .4 ~ .8 ~ ~ .55]>", cps, bars)
        val counter = notes("<[~ .6 ~ 1 ~ .45] [~ .55 ~ .85 .4 ~]>", cps, bars, offset = 0.035)

        // Turn each rhythmic event into a 16 ms ramp followed by a decaying accent.
        fun rhythm(hits: List<Note>, decay: Double): StereoAudioSample {
            val samples = FloatArray((seconds * controlRate).roundToInt() + 2)
            val attack = 0.016
            for (hit in hits) {
                val first = (hit.start * controlRate).roundToInt()
                val frames = (decay * 4.8 * controlRate).roundToInt()
                for (i in 0 until min(frames, samples.size - first)) {
                    val t = i.toDouble() / controlRate
                    val pulse = if (t < attack) t / attack else exp(-(t - attack) / decay)
                    samples[first + i] = (samples[first + i] + pulse * hit.key).toFloat().coerceAtMost(1f)
                }
            }
            return StereoAudioSample(samples, sampleRate = controlRate.toFloat())
        }
        val shape = rhythm(accents, decay = 0.057)
        val deformation = rhythm(counter, decay = 0.118)

        val melody = notes(
            """
            <
              62 [65 69] 72 [69 67] 65 [~ 62 65] 69 [64 ~]
              62 [65 69] 74 [72 69] 67 [~ 65] 62 ~
              [~ 74] 77 [76 74] 72 [~ 69] 67 [64 65] 69
              [~ 76] 79 [77 74] 72 [~ 69] 65 [67 64] ~
              62 [65 69] 72 [74 69] 65 [67 64] 62 ~
            >
            """, cps, bars,
        )
        for (note in melody) {
            val length = note.end - note.start + 0.19
            // Ringing notes inherit every pulse of these two loops, even without a new onset.
            val brush = if (note.start * cps in 16.0..23.99) 0.38 else 0.11
            val x = lane(shape, note.start, length, brush, 0.97)
            val y = lane(deformation, note.start, length, 0.11, 0.91)
            add(score, note, morph.voice(x, y, note.hz, 0.03f, 0.07f), 0.79f, release = 0.19)
        }

        val bass = notes("<[38 ~ 38 ~] [~ 38 45 ~] [36 ~ 36 ~] [~ 36 43 ~] " +
            "[34 ~ 34 ~] [~ 34 41 ~] [36 ~ 36 ~] [~ 36 43 ~]>", cps, bars)
        for (note in bass) add(score, note, tone(note.hz, 0.22f), 0.14f, attack = 0.014, release = 0.09)
        for ((i, hit) in accents.withIndex()) {
            // Let the listener hear the rhythm as light wood ticks before it disappears into the melody.
            val at = hit.start * cps
            if (at in 8.0..15.99 || at in 24.0..31.99) continue
            val hz = if (i % 3 == 0) 468.0 else 742.0
            add(score, hit.copy(end = hit.start + 0.015), tone(hz, 0.22f), (hit.key * 0.049).toFloat(), 0.003, 0.039)
        }
        return finish(score, delay = (0.375 / cps).toFloat(), wet = 0.19f)
    }

    private fun faultline(): FloatArray {
        val cps = 0.78
        val bars = 40
        val seconds = bars / cps + 1.5
        val score = FloatArray((seconds * rate).roundToInt())
        val morph = bank("trumpet", "clarinet")
        val a = notes("<[62 65 69 72 69 65] [60 64 67 71 67 64] [58 62 65 69 65 62] [60 64 67 72 67 64]>", cps, bars)
        val b = notes("<[74 81 77 72 76] [76 79 74 71 72] [77 81 72 69 74] [79 83 76 72 74]>", cps, bars, offset = 0.054)
            .filterIndexed { index, note -> note.start * cps !in 20.0..27.99 || index % 2 == 0 }

        for ((index, note) in a.withIndex()) {
            val level = if (index % 6 == 0) 0.10f else 0.065f
            add(score, note.copy(end = note.start + 0.085), tone(note.hz, 0.21f), level, 0.012, 0.14)
        }
        for (note in b) {
            val osc = tone(note.hz, 0.08f) + tone(note.hz * 3.0) * 0.09f
            add(score, note.copy(end = note.start + 0.080), osc, 0.058f, 0.025, 0.18)
        }

        data class Strike(val note: Note, val side: Int)
        val strikes = (a.map { Strike(it, 0) } + b.map { Strike(it, 1) }).sortedBy { it.note.start }
        val sounding = arrayOfNulls<Note>(2)
        val scale = (28..47).filter { it % 12 in [0, 2, 4, 5, 7, 9, 11] }

        fun subKey(midi: Double): Double {
            var key = midi
            while (key > 45) key -= 12
            while (key < 32) key += 12
            return scale.minBy { abs(it - key) }.toDouble()
        }

        var index = 0
        var lastBass = -1.0
        while (index < strikes.size) {
            val start = strikes[index].note.start
            val struck = BooleanArray(2)
            var latest = strikes[index]
            // Fuse note starts within 65 ms. On the rest of the grid the newer arpeggio answers.
            while (index < strikes.size && strikes[index].note.start <= start + 0.065) {
                latest = strikes[index++]
                sounding[latest.side] = latest.note
                struck[latest.side] = true
            }
            val left = sounding[0] ?: continue
            val right = sounding[1] ?: continue
            val collision = struck[0] && struck[1]
            val bar = start * cps
            if (!collision && (bar < 4 || bar in 20.0..27.99 || bar > 36 || start - lastBass < 0.20)) continue
            if (!collision && min(left.end, right.end) + 0.095 < start) continue
            val difference = abs(left.hz - right.hz)
            val key = if (collision && difference >= 18.0) subKey(patHzToMidi(difference)) else subKey(latest.note.key)
            val note = Note(start, start + if (collision) 0.27 else 0.105, key)
            val from = if (collision) 0.93f else if (latest.side == 0) 0.16f else 0.56f
            val shape = Line(from, if (collision) 0.18f else from * 0.5f, if (collision) 0.21f else 0.09f)
            val phase = Line(if (collision) 0.95f else 0.38f, 0.14f, 0.16f)
            val voice = morph.voice(shape, phase, note.hz, 0.04f, 0.07f) * 0.62f + tone(note.hz, 0.12f) * 0.24f
            add(score, note, voice, if (collision) 0.89f else 0.52f, attack = 0.017, release = 0.115)
            lastBass = start
        }
        return finish(score, delay = (0.1875 / cps).toFloat(), wet = 0.14f)
    }
}
