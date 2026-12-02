import afield.examples.audio.WaveformMorphStudies

val amount = 0.8
val rows = WaveformMorphStudies.topologyRows(101)
val phase = rows.first().indices.map { it.toDouble() / rows.first().size }
showSignals(
    "Start" to rows.first().toList(),
    "Blend" to rows[(100 * amount).toInt()].toList(),
    "End" to rows.last().toList(),
    x = phase,
    xTitle = "Phase (cycles)",
    channel = "Cycles",
)
val clip = WaveformMorphStudies.clip("02-topology")
displayAudioSamples(clip, WaveformMorphStudies.sampleRate, channel = "Listen")
