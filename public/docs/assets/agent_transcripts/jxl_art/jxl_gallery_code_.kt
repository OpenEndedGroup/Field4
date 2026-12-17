val pieces = JxlArtGallery.pieces.take(9)

showImgGrid(
    *pieces
        .map { "${it.title.substringBefore(" with ").substringBefore(" in the ")}, ${it.bytes} B" to it.render() }
        .toTypedArray(),
    columns = 3,
    cellSide = 300,
)
println(pieces.joinToString("\n"))
