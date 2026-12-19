val pieces = with(JxlArtGallery) {
    listOf(
        rift,
        sunInTheSky,
        flagOfSeychelles,
        minimalism,
        brugesLace,
        theOrgan,
        merryJxlMas,
        relativelyInteresting,
        theRocket,
        corruptionOfOrder,
        howToTameThisThing,
    )
}

fun switches(p: JxlArtProgram): String {
    return listOfNotNull(
        "Gaborish".takeIf { p.gaborish },
        "EPF ${p.epf}".takeIf { p.epf > 0 },
        p.colorTransform.name.replace("YCbCr", "CbYCr").takeIf { p.colorTransform != JxlColorTransform.None },
        "${p.hiddenChannels} hidden".takeIf { p.hiddenChannels > 0 },
        "Noise".takeIf { p.noise != null },
    ).joinToString(", ")
}

showImgGrid(
    *pieces.map { "${switches(it.program())}, ${it.bytes} B" to it.render() }.toTypedArray(),
    columns = 4,
    cellSide = 220,
)
println(pieces.joinToString("\n"))
