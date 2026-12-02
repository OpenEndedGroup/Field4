import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformMix
import afield.examples.audio.WaveformMorphStudies

// Set the radius to zero for proportionally scaled time.
val radius = 0.27
val fit = WaveformMorphStudies.longRegistration(radius)
val clocks = (0 until fit.timeRows).map(fit::sourceTimes)
val a = clocks.map { it[0] }
val b = clocks.map { it[1] }
showSignals("Clarinet clock" to b, x = a, xTitle = "Flute (s)", yTitle = "Clarinet (s)", channel = "Time")
val rate = WaveformMorphStudies.sampleRate
val morph = BakedWaveformMorph.bake(fit, WaveformMix.pair(0.5))
displayAudioSamples(morph.render(rate), rate, channel = "Listen")
