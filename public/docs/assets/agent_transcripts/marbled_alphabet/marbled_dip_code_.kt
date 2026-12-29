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

val night = marbledFont(
    "Night Marble",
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
    letters = "#f7e3a8",
)

// type as filled shapes, with blank paper all round it for the strokes to pull in
val words = ["", "  the bath", "remembers", "every hand", " put in it", ""]
val typed = night.toFLines(words.joinToString("\n") { "  " + it.padEnd(13) }, size = 100)
val sheet = marbling(660, 480, paper = hexColor("#141a2b")) {
    for (shape in typed) ink(shape + vec(-120, -40))
    // none of these repeat, so none of them could have gone into the font
    swirl(150, 60, angle = 2.4, radius = 60)
    drop(560, 236, 36, hexColor("#c8402f"))
    drop(560, 236, 24, hexColor("#f7e3a8"))
    swirl(590, 420, angle = -3.0, radius = 62)
    tine(352, 0, vec(0, 40), width = 12)
}
showImg(sheet.raster(1320, samples = 3), maxSide = 1320)
