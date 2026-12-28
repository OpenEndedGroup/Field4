import afield.geometry.marbling.*
import afield.graphics.text.*

// a word laid over rings of ink, then combed
val word = layoutText("ebru", typeface("Serif", 150.0)).toFLine()
val b = word.fast2DBounds()
val bath = marbling(297, 150, paper = hexColor("#ffffff")) {
    rings(150, 75, count = 34, radius = 190, colors = [hexColor("#16324f")])
    ink(word + vec(148 - b.x - b.w / 2, 75 - b.y - b.h / 2), hexColor("#c8402f"))
    comb(vec(0, 14), spacing = 26)
}
val white = fline {
    rect(bath.sheet)
    filled = true
    stroked = false
    color = bath.paper
}
showPlane([white] + bath.outlines(thickness = 0.8), window = bath.sheet, width = 760, height = 384, padding = 0.0)
