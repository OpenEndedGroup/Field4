import afield.examples.audio.WaveformMorphStudies

val live = false
val baseHz = 261.626
if (live) {
    val x = Param(0.5f)
    val y = Param(0.5f)
    controlGroup("performance") {
        vec2Control(
            "Source position",
            hoverText = "Upper left flute, upper right cello. Lower left trumpet, lower right clarinet.",
        ) {
            x.base = 0.5f + 0.5f * it.x
            y.base = 0.5f - 0.5f * it.y
        }
    }
    val note = WaveformMorphStudies.fourWayGrid.voice(x, y, baseHz)
    audio(note, gain = 0.8f)
} else {
    val swept = WaveformMorphStudies.clip("08-four-way")
    displayAudioSamples(swept, WaveformMorphStudies.sampleRate, label = "Four-way sweep")
}
