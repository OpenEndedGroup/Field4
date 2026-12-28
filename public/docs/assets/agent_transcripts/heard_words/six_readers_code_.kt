val face = typeface("Serif", 60.0)
val across = 400.0 // units per second

/** A reading in type: each letter stands where it was said, lifted by the pitch and sized by the level. */
fun setByVoice(said: Speech, baseline: Double, ink: Vector4f): List<FLine> {
    val middle = said.words.mapNotNull { said.pitchAt((it.start + it.end) / 2) }.average()
    return said.words.flatMap { word ->
        // Semitones above the reader's middle pitch, averaged over about a syllable of this word.
        fun melody(t: Double): Double {
            val near = (-14..14).map { t + it * 0.01 }.filter { it in word.start..word.end }
            val hz = near.mapNotNull { said.pitchAt(it) }
            return if (hz.isEmpty()) 0.0 else (12 * log2(hz.average() / middle)).coerceIn(-5.0, 5.0)
        }
        val print = layoutText(word.written, face)
        val room = word.duration * across * 0.9 // the rest is the space after it
        print.eachGlyph {
            val part = (origin.x + glyph.advance / 2) / print.advanceWidth
            val t = word.start + word.duration * 0.9 * part
            val size = min(0.55 + 1.6 * said.levelAt(t, 0.12), 1.15 * room / print.advanceWidth)
            pivot = vec(glyph.advance / 2, 0.0)
            scale = vec(size, size)
            rotation = -atan((melody(t + 0.05) - melody(t - 0.05)) / 4)
            offset = vec((t - said.words[0].start) * across - origin.x - glyph.advance / 2, baseline - 9 * melody(t))
            color = ink
        }
        print.toFLines(filled = true, stroked = false)
    }
}

val inks = [vec(0.92, 0.92, 0.88, 1.0), vec(1.0, 0.65, 0.25, 1.0)]
val readers = ["cs", "gmh", "apc", "add1", "ce", "jcj"]
val specimens = readers.mapIndexed { row, who ->
    val said = hear(
        "public/docs/assets/spectral_examples/jabberwocky_readers/$who.mp3",
        text = "The jaws that bite, the claws that catch!",
    )
    setByVoice(said, row * 180.0, inks[row % 2])
}
lines(specimens.flatten(), w = 1100.0, h = 550.0, fitToSize = true)
