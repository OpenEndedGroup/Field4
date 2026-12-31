import afield.geometry.marbling.*
import afield.graphics.nile.*
import afield.simulation.flow.*

val sheet = Rect(0.0, 0.0, 760.0, 460.0)
val bank = fline {
    moveTo(60, 230)
    cubicTo(40, 60, 250, 20, 370, 80)
    cubicTo(520, 0, 740, 70, 715, 240)
    cubicTo(700, 440, 500, 440, 400, 390)
    cubicTo(250, 460, 80, 420, 60, 230)
    close()
    circle(450, 235, 55) // an island
    color = hexColor("#20160e")
    thickness = 4.0
}
val stroke = fline {
    moveTo(170, 310)
    cubicTo(60, 150, 260, 90, 360, 160)
    cubicTo(420, 200, 560, 60, 610, 190)
    cubicTo(650, 300, 540, 370, 430, 335)
}
val free = currentAlong(stroke, speed = 100, width = 40)
val kept = free.walledBy(bank)
print("crossing the bank, at most: ${free.crossing(bank).f3} before, ${kept.crossing(bank).f3} after")

val inks = [hexColor("#1d6f8a"), hexColor("#0f3b57"), hexColor("#e9b63a"), hexColor("#dfeee8")]
val water = marbling(760, 460, paper = hexColor("#8ec5c1")) {
    sprinkle(240, radius = 17, colors = inks, seed = 8)
}
// everything outside the bank, and the island, as one shape with a hole in it
val land = fline {
    rect(sheet)
    filled = true
    stroked = false
    color = hexColor("#d9c9a3")
}
land += bank
land.fillRule = FillRule.EVEN_ODD

val ink = marbling(760, 460, paper = water.paper) {
    steps += water.steps
    add(kept.carry(5.0))
}
showPlane(ink.lines() + land + bank, window = sheet, width = 760, height = 460, padding = 0.0)
