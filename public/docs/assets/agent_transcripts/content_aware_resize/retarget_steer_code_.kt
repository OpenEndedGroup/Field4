val photo = imgFromFile("public/docs/assets/madp_tetra/bicycle.jpg", 3).scaleBy(0.5)

// the medial axis, in the photo's pixels, y down, top to bottom: edit and re-run
val axis = fline {
    moveTo(125, 0)
    cubicTo(117, 50, 146, 92, 138, 125)
    lineTo(167, photo.height)
}
axis.color = Vec4(1f, 0.3f, 0.1f, 1f)

val cut = photo.calligraphicCutAlong(axis, removeWidth = 32.0)
showImgGrid(
    "axis" to photo.drawFLines([axis], thickness = 2.0),
    "32 px removed along it" to cut.image,
    columns = 2,
    cellSide = 300,
)
