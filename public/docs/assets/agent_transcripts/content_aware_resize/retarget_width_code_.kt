val photo = imgFromFile("public/docs/assets/madp_tetra/bicycle.jpg", 3).scaleBy(0.5)

fun narrowTo(targetWidth: Int) {
    val carved = photo.seamCarve(targetWidth)
    val cut = photo.calligraphicCut(targetWidth)
    showImgGrid(
        "original ${photo.width} px" to photo,
        "seam carved to $targetWidth" to carved.image,
        "calligraphic cut to $targetWidth" to cut.image,
        "seams" to photo.drawFLines(carved.seams, thickness = 0.8),
        "cut axes" to photo.drawFLines(cut.seams, thickness = 0.8),
        columns = 3,
        cellSide = 260,
    )
}

slider("target width", 120.0, photo.width.toDouble(), 4.0, 196.0, channel = "width") {
    narrowTo(it.toInt())
}
narrowTo(196)
