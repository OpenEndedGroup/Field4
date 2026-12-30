val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)
val raw = ByteArray(408 * 480 * 3) { (girl.data[it] * 255).roundToInt().toByte() }
val row = 408 * 3

fun seen(look: ByteLook) = "ByteLook.$look" to bytesToImg(raw, row, look = look).resize(408, 480)

showImgGrid(
    seen(ByteLook.RGB),
    seen(ByteLook.BGR),
    seen(ByteLook.Kind),
    seen(ByteLook.Entropy),
    seen(ByteLook.Above),
    seen(ByteLook.Bit7),
    seen(ByteLook.Bit4),
    seen(ByteLook.Bit1),
    columns = 4,
    cellSide = 300,
)
displayOpen("main")
