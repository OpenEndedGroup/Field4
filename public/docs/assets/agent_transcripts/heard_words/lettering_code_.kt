val said = hear("public/docs/assets/spectral_examples/jabberwocky_carroll_cs_64kb.mp3")

// The melody of the voice: semitones above its middle pitch, averaged over about a syllable of a word.
val middle = said.words.mapNotNull { said.pitchAt((it.start + it.end) / 2) }.sorted().let { it[it.size / 2] }
fun melody(t: Double, word: SpokenWord): Double {
    val near = (-14..14).map { t + it * 0.01 }.filter { it in word.start..word.end }.mapNotNull { said.pitchAt(it) }
    return if (near.isEmpty()) 0.0 else near.map { 12 * log2(it / middle) }.average().coerceIn(-5.0, 5.0)
}

// One letter: when it is said, and how the voice sets it.
class Letter(val glyph: PlacedGlyph, val at: Double, val x: Double, val y: Double, val turn: Double, val size: Double)
class Stanza(val from: Double, val print: TextLayout, val letters: List<Letter>)

val face = typeface("Serif", 64.0)
val across = 390.0 // units per second
val stanzas =
    said.lines.chunked(4).map { lines ->
        val text = lines.joinToString("\n") { line -> line.joinToString(" ") { it.written } }
        val print = layoutText(text, face, lineSpacing = 2.3)
        val glyphs = print.glyphs.filter { !it.text.isBlank() }.iterator()
        val letters = lines.flatMap { line ->
            line.flatMap { word ->
                val mine = List(word.written.length) { glyphs.next() }
                val width = mine.sumOf { it.glyph.advance }
                val room = word.duration * across * 0.9 // the rest is the space after it
                var along = 0.0
                mine.map { g ->
                    val part = (along + g.glyph.advance / 2) / width
                    along += g.glyph.advance
                    val t = word.start + word.duration * 0.9 * part
                    val size = min(0.55 + 1.6 * said.levelAt(t, 0.12), 1.15 * room / width)
                    val slope = melody(t + 0.05, word) - melody(t - 0.05, word)
                    Letter(g, t, (t - line[0].start) * across, -11 * melody(t, word), -atan(slope / 4), size)
                }
            }
        }
        Stanza(lines[0][0].start, print, letters)
    }

val ink = vec(0.92, 0.92, 0.88, 1.0)
val ember = vec(1.0, 0.6, 0.15, 1.0)

/** The stanza being said at [clock]: printed faintly, each letter flying to its place as it is spoken. */
fun page(clock: Double): List<FLine> {
    val stanza = stanzas.lastOrNull { it.from - 0.6 <= clock } ?: stanzas[0]
    for (l in stanza.letters) with(l.glyph) {
        val since = clock - l.at
        val k = ((since + 0.1) / 0.35).coerceIn(0.0, 1.0).smoothstep()
        val hot = if (since < -0.1) 0.0 else exp(-3 * max(0.0, since))
        val swell = (1 - k) + k * l.size * (1 + 0.5 * hot)
        pivot = vec(glyph.advance / 2, 0.0)
        scale = vec(swell, swell)
        rotation = k * l.turn
        offset = vec(k * (l.x - origin.x - glyph.advance / 2), k * l.y)
        color = (ink * (1 - hot) + ember * hot) * vec(1, 1, 1, 0.2 + 0.8 * k)
    }
    return stanza.print.toFLines(filled = true, stroked = false)
}
val frame = LinesFraming.fixed(-30.0, -105.0, 1320.0, 660.0)

var clock = 0.0
displayAudioSamples(
    said.samples,
    said.sampleRate,
    channel = "voice",
    options = AudioVisualizerOptions(onTime = { clock = it }),
)
displayOpen("voice")
loop { lines(page(clock), channel = "page", w = 1320.0, h = 660.0, framing = frame) }
