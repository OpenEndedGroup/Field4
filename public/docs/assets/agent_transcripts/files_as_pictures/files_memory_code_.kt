// Two sheets of water, as a simulation keeps them: a height and a speed for each point, both floats.
val across = 200
val down = 110
val water = FloatArray(across * down * 2)
val view =
    showBytes(water, width = across * 8, panelWidth = 960, height = 220, title = "heights and speeds, 4 bytes each")
displayOpen("bytes")

var frame = 0
eachFrame {
    if (frame++ % 40 == 0) {
        val x = (10 + random() * (across - 20)).toInt()
        val y = (10 + random() * (down - 20)).toInt()
        for (j in -5..5) for (i in -5..5) water[((y + j) * across + x + i) * 2] += exp(-(i * i + j * j) / 6.0).toFloat()
    }
    repeat(3) {
        for (y in 1 until down - 1) for (x in 1 until across - 1) {
            val at = (y * across + x) * 2
            val pull = water[at - 2] + water[at + 2] + water[at - across * 2] + water[at + across * 2] - 4 * water[at]
            water[at + 1] = (water[at + 1] + 0.2f * pull) * 0.995f
        }
        for (at in water.indices step 2) water[at] += water[at + 1]
    }
    view.update(water)
}
