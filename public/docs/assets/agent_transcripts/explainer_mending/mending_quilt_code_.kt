import afield.math.coding.*

// Every sum and every product of two bytes, one pixel each. The colour is the answer.
val made =
    [0x11D, 0x12B, 0x12D, 0x14D, 0x15F, 0x163, 0x165, 0x169, 0x171, 0x187, 0x18D, 0x1A9, 0x1C3, 0x1CF, 0x1E7, 0x1F5]

fun ink(v: Int) = if (v == 0) vec(0.02, 0.02, 0.05, 1.0) else okhsl(0.62 + v / 256.0, 0.85, 0.30 + 0.45 * v / 256)
val inks = (0..255).map { ink(it) }

fun picture(answer: (Int, Int) -> Int): Img {
    val out = Img(256, 256, 3, FloatArray(256 * 256 * 3))
    for (a in 0..255) for (b in 0..255) {
        val c = inks[answer(a, b)]
        out.data[(a * 256 + b) * 3] = c.x
        out.data[(a * 256 + b) * 3 + 1] = c.y
        out.data[(a * 256 + b) * 3 + 2] = c.z
    }
    return out
}

fun draw(which: Int) {
    val field = GaloisField(8, polynomial = made[which])
    showImgGrid(
        "a + b" to picture { a, b -> field.plus(a, b) },
        "a × b" to picture { a, b -> field.times(a, b) },
        channel = "quilt",
        columns = 2,
        cellSide = 512,
    )
}
controlGroup { slider("which field", 1.0, 16.0, step = 1.0, initialValue = 1.0) { draw(it.toInt() - 1) } }
draw(0)
displayOpen("quilt")
