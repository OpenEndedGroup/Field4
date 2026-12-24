import afield.geometry.marbling.*

val ink = hexColor("#26324a")
val water = hexColor("#f5f0e4")
val bath = marbling(640, 440, paper = water) {
    // two brushes, one with ink and one with clear resin, touched to the water in turn
    rings(210, 200, count = 44, radius = 210, colors = [ink, water])
    rings(470, 290, count = 36, radius = 170, colors = [ink, water])
    rings(420, 90, count = 18, radius = 70, colors = [hexColor("#a8432f"), water])
    // a breath across the surface
    add(Wave(vec(16, 26), length = 330.0))
    add(Wave(vec(-18, 12), length = 190.0, phase = 0.3))
    swirl(320, 230, angle = 1.1, radius = 170)
    swirl(560, 140, angle = -0.9, radius = 120)
}
showPlane(bath.lines(), window = bath.sheet, width = 640, height = 440, padding = 0.0)
