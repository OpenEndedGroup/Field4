// one drop in a unit square, repeated over a flat wallpaper
val inks = [hexColor("#f2b134"), hexColor("#e4572e"), hexColor("#f6efdf"), hexColor("#2e86ab"), hexColor("#76b39d")]
val wallpaper =
    (-22..5).flatMap { i ->
        (0 until 14).map { j ->
            fline {
                moveTo(i + 0.06, j + 0.5)
                cubicTo(i + 0.2, j - 0.15, i + 0.98, j + 0.0, i + 0.98, j + 0.45)
                cubicTo(i + 0.98, j + 0.95, i + 0.4, j + 1.1, i + 0.06, j + 0.5)
                close()
                filled = true
                stroked = false
                color = inks[(i + 2 * j).mod(5)]
            }
        }
    }

var arms = 5
controlGroup("spiral") { slider("arms", min = -7.0, max = 7.0, step = 1.0, initialValue = 5.0) { arms = it.toInt() } }

val view = Rect(-1.0, -0.75, 2.0, 1.5)
val paper = fline {
    rect(view)
    filled = true
    stroked = false
    color = hexColor("#14213d")
}

loop {
    // 14 drops up and `arms` along make one whole turn, so the wallpaper meets itself all the way in
    val turn = Complexd(0.0, 2 * PI) / Complexd(arms, 14.0)
    // five drops along, the colours repeat: slide that far and start again
    val slide = (AnimationClock.nowSeconds() * 0.8) % 5.0
    val roll = complexMap { z -> ((z + slide) * turn).exp() }
    showPlane(
        [paper] + wallpaper.through(roll, within = view),
        window = view,
        width = 720,
        height = 540,
        padding = 0.0,
        interactive = false,
    )
}
