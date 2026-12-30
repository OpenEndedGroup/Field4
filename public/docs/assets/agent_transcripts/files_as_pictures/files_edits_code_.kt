val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)
val bmp = girl.toBmpBytes()
val row = 408 * 3
val body = 54 until bmp.size

fun hurt(edit: Glitch.() -> Unit) = decodePicture(bmp.glitch(body, edit)).imageOr(408, 480)

showImgGrid(
    "sort(300, 3)" to hurt { sort(run = 300, size = 3) },
    "shift(row * 90 + 400)" to hurt { shift(row * 90 + 400) },
    "repeat(row * 37)" to hurt { repeat(row * 37) },
    "shuffle(row * 24)" to hurt { shuffle(size = row * 24, seed = 3) },
    "reverse()" to hurt { reverse() },
    "noise(0.3)" to hurt { noise(0.3) },
    "add(90)" to hurt { add(90) },
    "paste(jpeg)" to hurt { paste(girl.toJpegBytes()) },
    columns = 4,
    cellSide = 300,
)
displayOpen("main")
