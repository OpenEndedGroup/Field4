import afield.examples.audio.WaveformMorphStudies

// At 2.5 the shared fundamental cancels and the octave comes through.
val shape = 2.5
val phaseStretch = 2.2
val pitch = 165f
val rate = WaveformMorphStudies.sampleRate
val row = WaveformMorphStudies.extrapolationRow(shape, phaseStretch)
val note = renderSignalsOffline(1.7, WavetableOsc(row, Param(pitch)) * 0.25f, sampleRate = rate)[0]
displayAudioSamples(note, rate, label = "Extrapolated cycle")
