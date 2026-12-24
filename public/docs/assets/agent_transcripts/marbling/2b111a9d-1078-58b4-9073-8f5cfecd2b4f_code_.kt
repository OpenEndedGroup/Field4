import afield.geometry.marbling.*

val bath = marbling(640, 440, paper = hexColor("#f3f1ea")) {
    // the first colour down is squeezed into veins by everything after it
    sprinkle(100, radius = 20, colors = [hexColor("#15151c")], seed = 1)
    sprinkle(140, radius = 27, colors = [hexColor("#8f3b30")], seed = 2)
    sprinkle(360, radius = 7.5, colors = [hexColor("#1f86c4")], variety = 0.6, seed = 3)
    sprinkle(420, radius = 6.5, colors = [hexColor("#f2d21b")], variety = 0.6, seed = 4)
}
showPlane(bath.lines(), window = bath.sheet, width = 640, height = 440, padding = 0.0)
