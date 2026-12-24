import afield.geometry.marbling.*
import afield.graphics.text.*

// the word as one filled line, holes and all, centred on the sheet
val word = layoutText("ebru", typeface("Serif", 330.0)).toFLine()
val b = word.fast2DBounds()
val centred = word + vec(360 - b.x - b.w / 2, 180 - b.y - b.h / 2)

val bath = marbling(720, 360, paper = hexColor("#f6efdf")) {
    sprinkle(130, radius = 26, colors = [hexColor("#c8402f")], seed = 7)
    sprinkle(140, radius = 17, colors = [hexColor("#e9b63a"), hexColor("#f6efdf")], seed = 8)
    ink(centred, hexColor("#16324f"))
    // a few pale drops push the letters about
    sprinkle(26, radius = 9, colors = [hexColor("#f6efdf")], seed = 9, margin = 0)
    comb(vec(0, 20), spacing = 20)
}
showPlane(bath.lines(), window = bath.sheet, width = 720, height = 360, padding = 0.0)
