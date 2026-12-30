class Dab(val stroke: Int, val at: Vec2, val wide: Double, val color: Vec4)

val start = BytePick(48, 22 * 700)

showBytes(
    "public/docs/assets/files_as_pictures/mystery.dat",
    offset = 48,
    pick = start,
    height = 220,
    panelWidth = 640,
) {
    // Every whole record the drag touched.
    val dabs = records {
        Dab(
            stroke = u16(20),
            at = vec(f32(4), f32(8)),
            wide = f32(12).toDouble(),
            color = vec(u8(16) / 255.0, u8(17) / 255.0, u8(18) / 255.0, 1.0),
        )
    }

    val strokes =
        dabs
            .groupBy { it.stroke }
            .values
            .map { stroke ->
                fline { stroke.forEachIndexed { i, dab -> if (i == 0) moveTo(dab.at) else lineTo(dab.at) } }
                    .apply {
                        color = stroke[0].color
                        thickness = stroke.maxOf { it.wide }
                    }
            }
    val paper = fline {
        rect(-30.0, -30.0, 604.0, 700.0)
    }
        .apply {
            color = vec(0.05, 0.05, 0.05, 1.0)
            filled = true
        }
    lines([paper] + strokes, channel = "drawing", w = 400.0, h = 464.0, fitToSize = true, sizePanel = true)
}
displayOpen("bytes")
displayOpen("drawing")
