// A D bowed on the G string for two seconds. The open D string is tuned to it, and starts to
// ring without being touched.
val energy = List(4) { mutableListOf<Double>() }
val times = mutableListOf<Double>()
val r = bowedRender(
    4.0,
    BowedStrings(room = Param(0f)),
    blockFrames = 512,
    eachBlock = { b ->
        times += b.frame / 48_000.0
        b.energies.forEachIndexed { s, e -> energy[s] += 10 * log10(e + 1e-12) }
    },
) {
    noteOn(62, 0.7, atFrame = 0, onString = 0)
    noteOff(62, atFrame = 96_000)
}
showSignals(
    "G string, bowed" to energy[0],
    "open D" to energy[1],
    "open A" to energy[2],
    "open E" to energy[3],
    x = times,
    channel = "energy",
    title = "Energy in each string, a D bowed on the G",
    xTitle = "s",
    yTitle = "dB re 1 J",
    width = 520,
    height = 320,
)
showAudio(r, "sound")
displayOpen("energy")
displayOpen("sound")
