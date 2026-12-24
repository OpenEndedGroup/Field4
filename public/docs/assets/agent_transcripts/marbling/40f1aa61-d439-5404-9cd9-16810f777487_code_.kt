import afield.geometry.marbling.*

val bath = marbling(300, 300, paper = hexColor("#f6efdf")) {
    sprinkle(60, radius = 20, colors = [hexColor("#16324f")], seed = 1)
    sprinkle(60, radius = 20, colors = [hexColor("#c8402f")], seed = 2)
    sprinkle(60, radius = 15, colors = [hexColor("#e9b63a"), hexColor("#f6efdf")], seed = 3)
    comb(vec(90, 0), spacing = 50)
    comb(vec(-90, 0), spacing = 50, offset = 0.5)
    comb(vec(0, 30), spacing = 15)
}
fun after(count: Int) = bath.upTo(count).lines()
showPlaneGrid(
    "one colour" to after(60),
    "a second pushes it aside" to after(120),
    "two more" to after(180),
    "a comb drawn right" to after(181),
    "and back, between" to after(182),
    "a finer comb, down" to after(183),
    columns = 3,
    cellWidth = 280,
    cellHeight = 280,
    padding = 0.0,
    window = bath.sheet,
)
