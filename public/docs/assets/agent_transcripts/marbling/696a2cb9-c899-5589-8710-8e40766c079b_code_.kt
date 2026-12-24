import afield.geometry.marbling.*

val green = hexColor("#12372f")
val bath = marbling(720, 440, paper = hexColor("#f6ecd9")) {
    sprinkle(120, radius = 22, colors = [green], seed = 1)
    sprinkle(130, radius = 22, colors = [hexColor("#d6402b")], seed = 2)
    sprinkle(100, radius = 18, colors = [hexColor("#c2287a")], seed = 3)
    sprinkle(130, radius = 16, colors = [hexColor("#e9cf4a")], seed = 4)
    sprinkle(100, radius = 11, colors = [hexColor("#fbf3dc"), green], seed = 5)
    // there and back sideways, then a fine comb down
    thereAndBack(vec(150, 0), spacing = 48)
    comb(vec(0, 30), spacing = 13)
    // and turned by hand
    for ((x, y, turn) in
        [
            Triple(120, 130, 1),
            Triple(330, 300, -1),
            Triple(540, 130, 1),
            Triple(690, 330, -1),
            Triple(60, 380, -1),
        ]) {
        swirl(x, y, angle = 1.6 * turn, radius = 150)
    }
}
showImg(bath.raster(1080, samples = 3), maxSide = 1080)
