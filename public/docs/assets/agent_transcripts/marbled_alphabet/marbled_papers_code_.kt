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

/** A font on marbled paper: [before] is done to the inks alone, [after] to the inks and the letters. */
fun marbledFont(
    name: String,
    paper: String,
    inks: List<Pair<FLine, String>>,
    before: List<MarblingMap>,
    after: List<MarblingMap>,
    letters: String,
    keys: Iterable<Char> = ' '..'~',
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

        fun letter(key: Char, k: Int): FLine {
            val at = vec(k * cell, 800)
            return (face.glyph(key).outline + at).marbled(after, tolerance = 1.0).copy { color = hexColor(letters) } -
                at
        }

        // every glyph brings the paper for the letter after it, and the first on a line its own as well
        val next = List(cells) { k -> paper((k + 1) % cells, cell) }
        val own = paper(0, 0.0)
        val typed =
            keys.map { glyph(it, own + next[0] + letter(it, 0), cell, plain = letter(it, 0)) }.reduce { a, b -> a or b }
        val version =
            List(cells) { k ->
                keys
                    .map { glyph("$it $k", next[k] + letter(it, k), cell, plain = letter(it, k)) }
                    .reduce { a, b -> a or b }
            }
        step("take turns") {
            typed becomes version[1] after typed
            for (k in 0 until cells) typed becomes version[(k + 1) % cells] after version[k]
        }
    }
}

/** Level stripes of ink, one [every] so many units down the sheet. */
fun stripes(every: Double, thickness: Double, from: Double = 0.0) = fline {
    for (n in -20..(2 * tall / every).toInt()) rect(-wide, from + n * every, 3 * wide, thickness)
}
// a wide comb, there and back again
val thereAndBack: List<MarblingMap> =
    [Comb(vec(420, 0), spacing = tall / 3), Comb(vec(-420, 0), spacing = tall / 3, through = vec(0, tall / 6))]

val lower = ('a'..'z') + ' '
val nonpareil = marbledFont(
    "Nonpareil",
    paper = "#f6efdf",
    inks = [
        spots(16, 190.0, 1) to "#2f7f78",
        spots(16, 170.0, 2) to "#e9b63a",
        spots(14, 150.0, 3) to "#f6efdf",
        spots(16, 110.0, 4) to "#c8402f",
    ],
    before = thereAndBack,
    after = [Comb(vec(0, 100), spacing = wide / 25)], // twenty-five tines to five letters
    letters = "#14233f",
    keys = lower,
)
val shell = marbledFont(
    "Shell",
    paper = "#f3dfc1",
    inks = [spots(18, 200.0, 5) to "#e8a07c", spots(18, 160.0, 6) to "#f6efdf", spots(20, 100.0, 7) to "#7fb5b0"],
    before = thereAndBack,
    after = [Comb(vec(0, 130), spacing = wide / 22), Wave(vec(80, 0), length = tall)],
    letters = "#3b1530",
    keys = lower,
)
val water = marbledFont(
    "Water",
    paper = "#eef1ea",
    inks = [stripes(60.0, 16.0) to "#6f8f9f"],
    before = [Wave(vec(0, 90), wide / 2), Wave(vec(120, 0), tall), Wave(vec(0, 60), wide / 3, phase = 0.3)],
    after = [Wave(vec(0, 50), wide / 4), Wave(vec(60, 0), tall / 2)],
    letters = "#c23b2a",
    keys = lower,
)
val taffy = marbledFont(
    "Taffy",
    paper = "#f6efdf",
    inks = [
        stripes(200.0, 100.0) to "#e9b63a",
        stripes(200.0, 50.0, from = 100.0) to "#d9826b",
        stripes(400.0, 50.0) to "#2f7f78",
    ],
    before = [Comb(vec(0, 260), spacing = wide / 5)],
    after = [Comb(vec(0, -120), spacing = wide / 10), Wave(vec(50, 0), tall / 2)],
    letters = "#14233f",
    keys = lower,
)
showFigure(
    typeTester(
        nonpareil to "a comb goes down",
        shell to "then the bath sways",
        water to "ink lies on still water",
        taffy to "pulled down and back up",
        size = 70,
        lineHeight = 1.2,
    ),
    channel = "type here",
    width = 1040,
    height = 570,
)
for (font in [nonpareil, shell, water, taffy]) println(font)
