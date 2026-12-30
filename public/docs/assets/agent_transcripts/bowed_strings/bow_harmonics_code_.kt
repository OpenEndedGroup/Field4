// The open G, then a finger resting lightly on its middle. The finger stops every mode that
// moves there, and the note jumps an octave.
val touch = Param(0f).also { p -> p.supplier = { if (time < 2f) 0f else 0.5f } }
val fiddle = BowedStrings(
    speed = Param(0.3f),
    force = Param(0.35f),
    position = Param(0.09f),
    pitch = Param(55f),
    touch = touch,
    touchAt = Param(0.5f),
    room = Param(0f),
)
val r = bowedRender(4.0, fiddle)
fun spectrum(from: Double) = pianoSpectrumDb(r.mono, startSample = (from * 48_000).toInt(), fftSize = 32_768).take(820).map {
    max(it.toDouble(), -30.0)
}
val open = spectrum(1.0)
showSignals(
    "open G" to open,
    "finger at the middle" to spectrum(3.0),
    x = open.indices.map { it * 48_000.0 / 32_768 },
    channel = "spectrum",
    title = "An open G and its first harmonic",
    xTitle = "Hz",
    yTitle = "dB",
    width = 600,
    height = 320,
)
showAudio(r, "sound")
displayOpen("spectrum")
displayOpen("sound")
