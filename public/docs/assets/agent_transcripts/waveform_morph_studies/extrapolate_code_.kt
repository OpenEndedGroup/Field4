import afield.audio.analysis.waveform.BakedWaveformMorph
import afield.audio.analysis.waveform.WaveformMix
import afield.examples.audio.WaveformMorphStudies

val shape = 1.35
val phaseStretch = 1.7
val balance = doubleArrayOf(0.15, 0.85)
val fit = WaveformMorphStudies.instrumentPair("trumpet", "clarinet")
val weights = WaveformMix(
    shape = doubleArrayOf(1 - shape, shape),
    deformation = balance,
    pitch = balance,
    envelope = balance,
    time = balance,
    attack = balance,
    residual = balance,
    phaseStretch = phaseStretch,
)
val rate = WaveformMorphStudies.sampleRate
displayAudioSamples(BakedWaveformMorph.bake(fit, weights).render(rate), rate, label = "Extrapolated blend")
