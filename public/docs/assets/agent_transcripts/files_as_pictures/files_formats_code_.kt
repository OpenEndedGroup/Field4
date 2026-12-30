val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)

val files = mapOf(
    "BMP" to girl.toBmpBytes(),
    "PNG" to girl.toPngBytes(),
    "JPEG" to girl.toJpegBytes(0.9),
    "GIF" to girl.toGif(colors = 128).bytes,
)

// The same hand on each: 40 bytes, a third of the way in, turned to noise.
val broken = files.map { (name, bytes) ->
    val third = bytes.size * 35 / 100
    val picture = decodePicture(bytes.glitch(third until third + 40) { noise(1.0, seed = 5) })
    print("$name: ${bytes.size} bytes, ${picture.trouble}")
    name to picture.imageOr(408, 480)
}
showImgGrid(*broken.toTypedArray(), columns = 4, cellSide = 300)
displayOpen("main")
