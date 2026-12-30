val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)

// The same nine nicks, 60 bytes long, in the rows of a PNG under each of its five filters. png() packs it up properly
// again.
val names = ["none", "left", "above", "average", "Paeth"]
val shown = names.mapIndexed { filter, name ->
    val hurt =
        (1..9).fold(girl.pngRows(filter)) { rows, k ->
            val at = (k * 48 - 20) * rows.rowBytes + 100 + k * 97
            rows.glitch(at until at + 60) { add(70) }
        }
    name to decodePicture(hurt.png(), strict = true).imageOr(408, 480)
}
showImgGrid(*shown.toTypedArray(), columns = 5, cellSide = 300)
displayOpen("main")
