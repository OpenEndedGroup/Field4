/*
One string, in units. The tension in B3 is free: the sheet moves it until B7 holds,
so it answers "how hard must this string pull to sound A3?". Edit B7 in the sheet to
=B6 eq (440 | Hz) and the tension quadruples. Run the box again to hear the new note.
*/
sheet(height = 470) {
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
    this["A7"] = "tuning target"
    formula("B7", "B6 eq (220 | Hz)")
    this["A8"] = "as a hanging weight"
    formula("B8", "(B4 / (9.80665 | m / s / s)).to(kg)")
}

val frequencyHz = sheetCell("B6").d
val tensionNewtons = sheetCell("B3").d
val weightKg = sheetCell("B8").d
// The piano has fixed keys. Play the key nearest to the solved frequency.
val midiNote = frequencyToMidi(frequencyHz).roundToInt()
markdown(
    "**${frequencyHz.f1} Hz** needs **${tensionNewtons.f1} N** of tension, the pull of ${weightKg.f1} kg hanging from the string.",
)
val recording = pianoRender(4.0, Piano(sampleRate = 44_100, room = Param(0f))) { noteOn(midiNote, 0.6, 0) }
showPianoAudio(recording, "note")
displayOpen("note")
