val pieces = with(JxlArtGallery) {
    listOf(
        brachiosaurus,
        sierpinskiMeteorApocalypse,
        thunderboltsAndLightning,
        cyborgBrain,
        tablecloth,
        unexpectedMarbleAndGold,
        waterfallBrushes,
        peaceFlag,
        theSmilingFace,
    )
}

fun switches(p: JxlArtProgram): String {
    val f = p.frames.first()
    return listOfNotNull(
        "Upsample ${f.upsample}".takeIf { f.upsample > 1 },
        "Squeeze".takeIf { f.squeeze },
        "DeltaPalette".takeIf { f.deltaPalette },
        "${f.splines.size} splines".takeIf { f.splines.isNotEmpty() },
    ).joinToString(", ")
}

showImgGrid(
    *pieces.map { "${switches(it.program())}, ${it.bytes} B" to it.render() }.toTypedArray(),
    columns = 3,
    cellSide = 260,
)
println(pieces.joinToString("\n"))
