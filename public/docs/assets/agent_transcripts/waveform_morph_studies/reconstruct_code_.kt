import afield.audio.analysis.waveform.WaveformSurface
import afield.examples.audio.WaveformMorphStudies

val attackGain = 0f
val residualGain = 0f
val rate = WaveformMorphStudies.sampleRate
val original = WaveformMorphStudies.longSource(0)
val surface = WaveformSurface.analyze(original, rate, WaveformMorphStudies.analysis)
displayAudioSamples(original, rate, channel = "Original")
displayAudioSamples(surface.reconstruct(attackGain, residualGain), rate, channel = "Reconstructed")

val rows =
    List(144) { i ->
        surface.slice(i * surface.durationSeconds / 143).shape.toList()
    }
showHeatmap(rows, width = 640, height = 280, channel = "Cycle surface")
