import afield.examples.audio.WaveformMorphStudies

val residualGain = 0.25
val whiten = true
val rate = WaveformMorphStudies.sampleRate
val donor = WaveformMorphStudies.surface("flute")
val attack = donor.attack()
val residual = donor.residual()
val dry = WaveformMorphStudies.surface("cello").periodic()
val carrier = SamplesSignal(FloatArray(dry.size) { attack[it] + residual[it] })
val signal = if (whiten) carrier / LpcWhiten(order = 20, frameSize = 512, hop = 128) else carrier
val remainder = renderSignalsOffline(dry.size.toDouble() / rate, signal, sampleRate = rate)[0]
val dryEnergy = dry.sumOf { it.toDouble() * it }
val residueEnergy = remainder.sumOf { it.toDouble() * it }
val gain = residualGain * sqrt(dryEnergy / residueEnergy.coerceAtLeast(1e-8))
val transferred = FloatArray(dry.size) { (dry[it] + gain * remainder[it]).toFloat() }
displayAudioSamples(transferred, rate, label = "Cello with flute remainder")
