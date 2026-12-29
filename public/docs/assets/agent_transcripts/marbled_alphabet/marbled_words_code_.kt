import afield.geometry.marbling.*
import kotlin.random.Random

val cell = 600.0 // the width of every letter
val cells = 5 // the paper repeats after this many letters
val wide = cells * cell
val tall = 1200.0 // and after one line of type

/** Round spots of ink. What crosses one edge of the sheet comes in again at the opposite one. */
fun spots(count: Int, radius: Double, seed: Int) = fline {
    val random = Random(seed)
    repeat(count) {
        val x = random.nextDouble() * wide
        val y = random.nextDouble() * tall
        val r = radius * (0.6 + 0.8 * random.nextDouble())
        for (dx in [-wide, 0.0, wide]) for (dy in [-tall, 0.0, tall]) circle(x + dx, y + dy, r)
    }
}

/** A font on marbled paper, with [letters] a list of inks that the words take in turn. */
fun marbledFont(
    name: String,
    paper: String,
    inks: List<Pair<FLine, String>>,
    before: List<MarblingMap>,
    after: List<MarblingMap>,
    letters: List<String>,
    keys: List<Char> = ('a'..'z') + ' ',
): MadeFont {
    val bath = marbling(wide, tall, hexColor(paper)) {
        for ((shape, ink) in inks) ink(shape, hexColor(ink))
        steps += before + after
    }
    val face = typeface("Monospaced", 1000, bold = true)

    return makeFont(name, colour = true, tolerance = 1.0) {
        ascent = 800
        descent = tall - 800

        // one cell of the sheet, moved so that its left edge is at x
        fun paper(k: Int, x: Double) =
            bath.tile(Rect(k * cell, 0.0, cell, tall), lap = 60.0, tolerance = 1.0).map { it + vec(x - k * cell, -800) }

        fun letter(key: Char, k: Int, ink: String): FLine {
            val at = vec(k * cell, 800)
            return (face.glyph(key).outline + at).marbled(after, tolerance = 1.0).copy { color = hexColor(ink) } - at
        }
        val next = List(cells) { k -> paper((k + 1) % cells, cell) }
        val own = paper(0, 0.0)
        val typed =
            keys
                .map { glyph(it, own + next[0] + letter(it, 0, letters[0]), cell, plain = letter(it, 0, letters[0])) }
                .reduce { a, b -> a or b }
        // a version for every ink and every cell
        val version = letters.map { ink ->
            List(cells) { k ->
                keys
                    .map { glyph("$it $k $ink", next[k] + letter(it, k, ink), cell, plain = letter(it, k, ink)) }
                    .reduce { a, b -> a or b }
            }
        }
        val space = typed[keys.indexOf(' ')]
        step("take turns, and change ink at a space") {
            typed becomes version[0][1] after typed
            for (c in letters.indices) for (k in 0 until cells) {
                val then = (k + 1) % cells
                space becomes version[(c + 1) % letters.size][then][keys.indexOf(' ')] after version[c][k]
                typed becomes version[c][then] after version[c][k]
            }
        }
    }
}

val words = marbledFont(
    "Three Inks",
    paper = "#141a2b",
    inks = [
        spots(16, 190.0, seed = 1) to "#22406b",
        spots(18, 150.0, seed = 2) to "#2f7f78",
        spots(16, 120.0, seed = 3) to "#141a2b",
        spots(16, 80.0, seed = 4) to "#c8402f",
    ],
    // a wide comb, there and back again
    before =
        [Comb(vec(420, 0), spacing = tall / 3), Comb(vec(-420, 0), spacing = tall / 3, through = vec(0, tall / 6))],
    // a fine comb, then the whole bath swayed up and down and from side to side
    after =
        [Comb(vec(0, 90), spacing = wide / 16), Wave(vec(0, 60), length = wide / 2), Wave(vec(60, 0), length = tall)],
    letters = ["#f7e3a8", "#f0a35c", "#8fd3c7"],
)
showFigure(
    typeTester(words to "every word dips\nits pen in the\nnext ink along", size = 80, lineHeight = 1.2),
    channel = "type here",
    width = 1000,
    height = 370,
)
println(words)
