package afield.examples.audio

import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformMorphGrid
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformRegistrationSettings
import afield.audio.analysis.waveform.bandlimit
import afield.audio.synth.Const
import afield.audio.synth.Delay
import afield.audio.synth.FFT
import afield.audio.synth.Line
import afield.audio.synth.Param
import afield.audio.synth.PatPattern
import afield.audio.synth.SamplesSignal
import afield.audio.synth.Signal
import afield.audio.synth.WavetableOsc
import afield.audio.synth.pat
import afield.audio.synth.patMidiToHz
import afield.audio.synth.renderSignalsOffline
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/** Short scores that play the waveform controls at note rate and within individual notes. */
object WaveformMorphMusic {
    private val rate = WaveformMorphStudies.sampleRate

    fun render(name: String): FloatArray = when (name) {
        "music-hammer-and-bow" -> hammerAndBow()
        "music-sung-strings" -> sungStrings()
        "music-octave-switches" -> octaveSwitches()
        else -> error("Unknown waveform score: $name")
    }

    private fun pair(x: Double) = doubleArrayOf(1 - x, x)

    private val preparedCello by lazy {
        val registration = WaveformRegistration.fit(
            listOf(WaveformMorphStudies.surface("cello"), WaveformMorphStudies.preparedPiano.second),
            WaveformRegistrationSettings(timeRows = 76, timeRadius = 0.12),
        )
        WaveformMorphGrid.bake(registration, resolution = 5, relativePitch = true, durationSeconds = 2.6) { x, y ->
            WaveformMix(
                shape = pair(x),
                deformation = pair(y),
                pitch = pair(0.0),
                envelope = pair(0.20),
                time = pair(0.35),
                attack = pair(0.85),
                residual = pair(y),
                phaseStretch = 1 + y * 0.65,
            )
        }
    }

    private fun hammerAndBow(): FloatArray {
        val duration = 11.6
        val score = FloatArray((duration * rate).roundToInt())
        val bank = preparedCello
        // D minor up to the ninth, then a descending answer. Prepared attack opens into a bowed body.
        play(score, pat("<50 [57 ~] 62 [60 57] 53 [57 55] 52 [48 ~]>"), cps = 0.88, gain = 0.8f, attack = 0.009) { hz, length, i ->
            val finalShape = if (i % 5 == 3) 0.68f else 0.16f
            val shape = Line(0.96f, finalShape, (length * 0.62).toFloat())
            val geometry = Line(0.25f, 0.83f, (length * 0.65).toFloat())
            bank.voice(shape, geometry, hz, attackGain = 1f, residualGain = 0.42f)
        }
        play(score, pat("<38 ~ 45 ~ 41 ~ 40 ~>"), cps = 0.88, gain = 0.52f, attack = 0.13) { hz, _, _ ->
            bank.voice(Const(0.20f), Const(0.15f), hz, attackGain = 0f, residualGain = 0.14f)
        }
        return finish(score, echo = 0.18f, delay = 0.29f)
    }

    private val bowedVowel by lazy {
        val registration = WaveformRegistration.fit(
            listOf(WaveformMorphStudies.surface("cello"), WaveformMorphStudies.surface("voice")),
            WaveformRegistrationSettings(timeRows = 84, timeRadius = 0.0),
        )
        WaveformMorphGrid.bake(registration, resolution = 5, relativePitch = true, durationSeconds = 2.6) { x, y ->
            WaveformMix(
                shape = pair(x),
                deformation = pair(y),
                pitch = pair(0.28),
                envelope = pair(0.42),
                time = pair(0.5),
                attack = pair(0.12),
                residual = pair(x),
                phaseStretch = 0.65 + 1.1 * y,
            )
        }
    }

    private fun sungStrings(): FloatArray {
        val duration = 13.8
        val score = FloatArray((duration * rate).roundToInt())
        val bank = bowedVowel
        // Alternating A and E above an open lower fifth. The voices move in opposing timbre directions.
        play(score, pat("<57 64 65 [62 60] 57 60 55 57>"), cps = 0.69, gain = 0.86f, attack = 0.08, tail = 0.47) { hz, length, i ->
            val start = if (i % 2 == 0) 0.06f else 0.93f
            val shape = Line(start, 1f - start, (length * 0.84).toFloat())
            val geometry = Line(0.18f, 0.90f, (length * 0.55).toFloat())
            bank.voice(shape, geometry, hz, attackGain = 0.22f, residualGain = 0.07f)
        }
        play(score, pat("<[45,52] [45,55] [41,53] [43,55]>"), cps = 0.345, gain = 0.24f, attack = 0.32, tail = 0.50) { hz, _, _ ->
            bank.voice(Line(0.12f, 0.45f, 2.3f), Const(0.28f), hz, attackGain = 0f, residualGain = 0.06f)
        }
        return finish(score, echo = 0.23f, delay = 0.37f)
    }

    private fun octaveSwitches(): FloatArray {
        val score = FloatArray((10.2 * rate).roundToInt())
        val inside = WaveformMorphStudies.extrapolationRow(0.65, 1.0)
        val outside = WaveformMorphStudies.extrapolationRow(2.5, 2.2)
        fun normalized(table: FloatArray): FloatArray {
            val limited = bandlimit(table, FFT(table.size))[4]
            val scale = 0.19 / kotlin.math.sqrt(limited.sumOf { it.toDouble() * it } / limited.size)
            return FloatArray(limited.size) { (limited[it] * scale).toFloat() }
        }
        val low = normalized(inside)
        val high = normalized(outside)
        // The central controls change which partial carries the riff. Both oscillators use the same pitch.
        play(score, pat("<[45 48 52 ~] [55 52 48 45] [48 ~ 52 57] [55 52 48 ~]>"), cps = 0.57, gain = 0.9f, attack = 0.015) { hz, length, i ->
            val pitch = Param(hz.toFloat())
            val share: Signal = when (i % 4) {
                0 -> Const(0f)
                1 -> Line(0f, 1f, (length * 0.40).toFloat())
                2 -> Const(1f)
                else -> Line(1f, 0f, (length * 0.72).toFloat())
            }
            WavetableOsc(low, pitch) * (Const(1f) - share) + WavetableOsc(high, pitch) * share
        }
        play(score, pat("<[33 ~ ~ 33] [36 ~ 31 ~] [29 ~ ~ 29] [31 ~ 33 ~]>"), cps = 0.57, gain = 0.52f, attack = 0.015, tail = 0.12) { hz, _, _ ->
            WavetableOsc(low, Param(hz.toFloat()))
        }
        return finish(score, echo = 0.27f, delay = 0.219f)
    }

    private fun play(
        score: FloatArray,
        pattern: PatPattern<String>,
        cps: Double,
        gain: Float,
        attack: Double,
        tail: Double = 0.07,
        voice: (hz: Double, duration: Double, index: Int) -> Signal,
    ) {
        val duration = score.size.toDouble() / rate
        for ((index, event) in pattern.scheduled(cps = cps, clock = null).takeWhile { it.start < duration - 0.40 }.withIndex()) {
            val key = event.value.toDoubleOrNull() ?: continue
            val length = (event.end - event.start + tail).coerceAtMost(2.6)
            val source = renderSignalsOffline(length, voice(patMidiToHz(key), length, index), sampleRate = rate)[0]
            val start = (event.start * rate).roundToInt()
            val count = min(score.size - start, source.size)
            val rise = (attack * rate).coerceAtLeast(1.0)
            val fall = (tail * rate).coerceAtLeast(1.0)
            for (i in 0 until count) {
                val edge = min(i / rise, (count - 1 - i) / fall).coerceIn(0.0, 1.0)
                val window = edge * edge * (3 - 2 * edge)
                score[start + i] += (gain * window * source[i]).toFloat()
            }
        }
    }

    private fun finish(score: FloatArray, echo: Float, delay: Float): FloatArray {
        val mix = SamplesSignal(score) / Delay(delayTime = Param(delay), feedback = Param(0.36f), mix = Param(echo))
        val result = renderSignalsOffline(score.size.toDouble() / rate, mix, sampleRate = rate)[0]
        val gain = 0.62f / result.maxOf { abs(it) }.coerceAtLeast(1e-5f)
        val fade = rate / 4
        return FloatArray(result.size) { i ->
            val tail = ((result.lastIndex - i).toFloat() / fade).coerceIn(0f, 1f)
            result[i] * gain * tail
        }
    }
}
