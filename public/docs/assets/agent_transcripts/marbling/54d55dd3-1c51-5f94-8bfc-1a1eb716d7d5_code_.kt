import afield.geometry.leaper.plotterSvg
import afield.geometry.marbling.*

val bath = marbling(297, 210, paper = hexColor("#ffffff")) {
    rings(110, 100, count = 22, radius = 100, colors = [hexColor("#16324f"), hexColor("#c8402f")])
    rings(215, 120, count = 16, radius = 70, colors = [hexColor("#16324f")])
    comb(vec(0, 40), spacing = 60)
    swirl(200, 90, 2.0, 60)
}
val pens = bath.outlines(thickness = 0.8)
val svg = plotterSvg(pens, widthMm = 297.0, heightMm = 210.0)
val file = java.io.File(System.getProperty("java.io.tmpdir"), "marbling.svg")
file.writeText(svg)
print("${pens.size} strokes in $file")

// the same strokes on screen
val white = fline {
    rect(bath.sheet)
    filled = true
    stroked = false
    color = bath.paper
}
showPlane([white] + pens, window = bath.sheet, width = 760, height = 537, padding = 0.0)
