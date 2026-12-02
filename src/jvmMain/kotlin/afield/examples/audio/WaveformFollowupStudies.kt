package afield.examples.audio

import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformAnalysis
import afield.audio.analysis.waveform.WaveformLandmark
import afield.audio.analysis.waveform.WaveformMix
import afield.audio.analysis.waveform.WaveformReference
import afield.audio.analysis.waveform.WaveformRegistration
import afield.audio.analysis.waveform.WaveformRegistrationSettings
import afield.audio.analysis.waveform.WaveformSurface
import kotlin.math.sqrt

/** Listening comparisons using the same excerpts and settings as the editable Field boxes. */
internal object WaveformFollowupStudies {
    private val rate = WaveformMorphStudies.sampleRate

    fun render(name: String): FloatArray = when (name) {
        "row-straight" -> level(WaveformMorphStudies.recordedAsset(name))
        "row-vibrato" -> level(WaveformMorphStudies.recordedAsset(name))
        "row-auto" -> sungPhrase(landmarked = false, elastic = true)
        "row-landmarked-direct" -> sungPhrase(landmarked = true, elastic = false)
        "row-landmarked-elastic" -> sungPhrase(landmarked = true, elastic = true)
        "centre-flute-first" -> centre(WaveformReference.FIRST_SOURCE, reverse = false)
        "centre-clarinet-first" -> centre(WaveformReference.FIRST_SOURCE, reverse = true)
        "centre-shared" -> centre(WaveformReference.SHARED_TEMPLATE, reverse = false)
        else -> error("Unknown waveform study: $name")
    }

    private fun level(samples: FloatArray): FloatArray {
        val rms = sqrt(samples.sumOf { it.toDouble() * it } / samples.size)
        val gain = 0.10 / rms.coerceAtLeast(1e-6)
        return FloatArray(samples.size) { (samples[it] * gain).toFloat() }
    }

    private fun sungPhrase(landmarked: Boolean, elastic: Boolean): FloatArray {
        val settings = WaveformAnalysis(minHz = 195.0, maxHz = 620.0, attackSeconds = 0.16)
        val voices = ["row-straight", "row-vibrato"].map { name ->
            WaveformSurface.analyze(WaveformMorphStudies.recordedAsset(name), rate, settings)
        }
        val landmarks = [
            WaveformLandmark([0.47, 0.58]),  // Opening voiced onset
            WaveformLandmark([2.74, 2.62]),  // First step up from the repeated notes
            WaveformLandmark([5.36, 5.16]),  // "Stream"
            WaveformLandmark([6.96, 6.85]),  // First "merrily"
            WaveformLandmark([7.96, 7.66]),
            WaveformLandmark([8.74, 8.27]),
            WaveformLandmark([9.57, 9.10]),
            WaveformLandmark([12.19, 11.38]), // Last held note
            WaveformLandmark([13.39, 12.41]), // Release
        ]
        val alignment = WaveformRegistration.fit(
            voices, WaveformRegistrationSettings(timeRows = 184, timeRadius = 0.18, elastic = elastic),
            landmarks = if (landmarked) landmarks else [],
        )
        val selection = WaveformMix(
            shape = [0.50, 0.50].toDoubleArray(),
            pitch = [0.65, 0.35].toDoubleArray(),
            residual = [0.90, 0.10].toDoubleArray(),
            attack = [0.90, 0.10].toDoubleArray(),
        )
        val rendering = BakedWaveformMorph.bake(alignment, selection)
        return level(rendering.render(rate, attackGain = 0.60f, residualGain = 0.36f))
    }
    private fun centre(reference: WaveformReference, reverse: Boolean): FloatArray {
        val corners = ["flute", "cello", "trumpet", "clarinet"]
        val order = if (reverse) corners.reversed() else corners
        val sources = order.map(WaveformMorphStudies::surface)
        val settings = WaveformRegistrationSettings(timeRows = 102, timeRadius = 0.16, reference = reference)
        val fit = WaveformRegistration.fit(sources, settings)
        val weights = [0.25, 0.25, 0.25, 0.25].toDoubleArray()
        val blend = BakedWaveformMorph.bake(fit, WaveformMix(weights), relativePitch = true)
        return level(blend.render(rate, baseHz = 261.626, attackGain = 0.24f, residualGain = 0.12f))
    }

}
