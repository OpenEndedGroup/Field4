import afield.geometry.marbling.*

val cell = 600.0 // the width of every letter, in thousandths of the type size
val cells = 3 // the paper repeats after this many letters
val comb = Comb(vec(0, 100), spacing = cells * cell / 13)

// stripes of ink on cream paper, and one comb drawn down through them
val inks = [hexColor("#d9826b"), hexColor("#e9b63a"), hexColor("#7fb5b0")]
val bath = marbling(cells * cell, 1200, paper = hexColor("#f6efdf")) {
    for (n in -3..14) ink(fline { rect(-cell, n * 100, (cells + 2) * cell, 45) }, inks[(n + 3) % 3])
    add(comb)
}
// the sheet cut into cells, each moved so that its letter stands at 0, 0
val paper =
    List(cells) { k ->
        bath.tile(Rect(k * cell, 0.0, cell, 1200.0), lap = 60.0).map { it - vec(k * cell, 800) }
    }

// a letter as the comb leaves it in cell k
val face = typeface("Monospaced", 1000, bold = true)
fun letter(key: Char, k: Int): FLine {
    val at = vec(k * cell, 800)
    return comb(face.glyph(key).outline + at).copy {
        color = hexColor("#14233f")
        filled = true
        stroked = false
    } - at
}

val keys = ' '..'~'
val marbled = makeFont("Marbled", colour = true) {
    ascent = 800
    descent = 400
    val typed =
        keys.map { glyph(it, paper[0] + letter(it, 0), cell, plain = letter(it, 0)) }.reduce { a, b -> a or b }
    val second =
        keys.map { glyph("$it 2", paper[1] + letter(it, 1), cell, plain = letter(it, 1)) }.reduce { a, b -> a or b }
    val third =
        keys.map { glyph("$it 3", paper[2] + letter(it, 2), cell, plain = letter(it, 2)) }.reduce { a, b -> a or b }

    step("take turns") {
        typed becomes second after typed
        typed becomes third after second
    }
}
showFigure(
    typeTester(marbled to "Type here and\nthe sheet grows", size = 80, lineHeight = 1.2),
    channel = "type here",
    width = 1000,
    height = 270,
)
println(marbled)
