import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformMix
import afield.examples.audio.WaveformMorphStudies

// Also try cello/voice and trumpet/clarinet.
val first = "flute"
val second = "cello"
val amount = 0.5
val fit = WaveformMorphStudies.instrumentPair(first, second)
val morph = BakedWaveformMorph.bake(fit, WaveformMix.pair(amount))
val rate = WaveformMorphStudies.sampleRate
displayAudioSamples(morph.render(rate), rate, label = "$first and $second")
