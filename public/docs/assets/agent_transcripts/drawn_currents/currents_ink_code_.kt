import afield.geometry.marbling.*
import afield.simulation.flow.*

val river = fline {
    moveTo(60, 330)
    cubicTo(220, 20, 380, 60, 420, 240)
    cubicTo(450, 400, 620, 400, 700, 120)
}
val current = currentAlong(river, speed = 100, width = 44)

val inks = [hexColor("#16324f"), hexColor("#c8402f"), hexColor("#e9b63a"), hexColor("#f6efdf")]
val bath = marbling(760, 440, paper = hexColor("#f4ead2")) {
    sprinkle(260, radius = 17, colors = inks, seed = 3)
    add(current.carry(2.5))
}
showPlane(bath.lines(), window = bath.sheet, width = 760, height = 440, padding = 0.0)
