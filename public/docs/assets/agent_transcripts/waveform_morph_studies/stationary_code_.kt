import afield.examples.audio.WaveformMorphStudies

// Try audio, waveform, fourier or elastic.
val method = "elastic"
val rate = WaveformMorphStudies.sampleRate
val blend = WaveformMorphStudies.clip("04-$method")
displayAudioSamples(blend, rate, label = method)
