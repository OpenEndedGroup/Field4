// One string, in units. The tension in B3 is free: the sheet moves it until B7 holds,
// so it answers "how hard must this string pull to sound A3?". Change B7 to
// =B6 eq (440 | Hz) and the tension quadruples; make B1 =0.7 | m and it rises again.
sheet(height = 300) {
    rows = 8
    cols = 2
    columnWidth("A", 170)
    columnWidth("B", 170)
    this["A1"] = "speaking length"
    formula("B1", "0.62 | m")
    this["A2"] = "mass per length"
    formula("B2", "0.0071 | kg/m")
    this["A3"] = "tension (free, N)"
    formula("B3", "free(500)")
    this["A4"] = "tension"
    formula("B4", "B3 | N")
    this["A5"] = "wave speed"
    formula("B5", "sqrt(B4 / B2)")
    this["A6"] = "frequency"
    formula("B6", "(B5 / (2 * B1)).to(Hz)")
    this["A7"] = "tuned to A3"
    formula("B7", "B6 eq (220 | Hz)")
    this["A8"] = "as a hanging weight"
    formula("B8", "(B4 / (9.80665 | m / s / s)).to(kg)")
}

// The box reads the solved sheet back, and plays the note it was tuned to.
val hz = sheetCell("B6").d
markdown("A3 needs **${sheetCell("B3").d.f1} N** of tension: the pull of ${sheetCell("B8").d.f1} kg hanging from it.")
check(kotlin.math.abs(hz - 220.0) < 0.01) { "the sheet should solve to 220 Hz, read $hz" }
val r = pianoRender(4.0, Piano(sampleRate = 44_100, room = Param(0f))) { noteOn(57, 0.6, 0) }
showPianoAudio(r, "a3")
displayOpen("a3")
