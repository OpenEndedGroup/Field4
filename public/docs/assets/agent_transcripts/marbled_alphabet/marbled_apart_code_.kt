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

// six letters with their cells of paper, pulled apart
showPlane(
    "marble"
        .flatMapIndexed { n, key -> (paper[n % cells] + letter(key, n % cells)).map { it + vec(n * (cell + 110), 0) } },
    width = 1000,
    height = 330,
)
