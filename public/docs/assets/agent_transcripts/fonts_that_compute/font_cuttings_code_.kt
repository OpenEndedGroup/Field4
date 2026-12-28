val sans = typeface("SansSerif", bold = true)
val serif = typeface("Serif", 1000, italic = true)
val mono = typeface("Monospaced", 1000, bold = true)

val cuttings = makeFont("Cuttings") {
    val letters = ('a'..'z') + ('A'..'Z')
    val plain = take(sans, letters)
    take(sans, " .,;:!?'-")

    val italic = glyphs("italic", letters.size) { serif.glyph(letters[it]).outline }
    val tile =
        glyphs("tile", letters.size, advance = 760) { i ->
            val letter = mono.glyph(letters[i])
            val slab = fline {
                data("m l+", [vec(20, 230), vec(735, 200), vec(745, -800), vec(35, -780), vec(20, 230)])
            }
            slab.byDifferenceWith(letter.outline.transform { p -> vec(p.x + 380 - letter.bounds.cx, p.y, 0) })
        }

    step("take turns") {
        plain becomes italic after plain
        plain becomes tile after italic
    }
}
val line = "Mississippi bookkeeper,\nno letter looks like the last"
showFigure(typeTester(cuttings to line, size = 60), channel = "type here", width = 1000, height = 240)
