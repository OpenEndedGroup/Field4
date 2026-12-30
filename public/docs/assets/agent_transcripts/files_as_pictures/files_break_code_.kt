val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg")
val photo = girl.toJpegBytes(quality = 0.9)

// Drag across the bytes: the ones you touch turn to noise, and the photograph is opened again. Click to mend it.
fun mended() = showImg(girl, channel = "photograph", maxSide = 640)
showBytes(photo, width = 256, panelWidth = 640, height = 220, pick = BytePick(30_000, 60), onClear = { mended() }) {
    pick ->
    val opened = decodePicture(photo.glitch(pick) { noise(0.4, seed = 3) })
    showImg(opened.imageOr(544, 640), channel = "photograph", maxSide = 640)
    print(opened.trouble.joinToString().ifEmpty { "opened without a complaint" })
}
displayOpen("bytes")
displayOpen("photograph")
