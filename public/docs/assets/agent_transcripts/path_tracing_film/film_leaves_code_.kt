// The picture showing at this moment, with an edge drawn wherever two pixels belong to different pieces.
val picture = screen.picture
val leaves = picture.leaves
val scale = 3
val large = picture.image.resize(400 * scale, 252 * scale)
fun leafAt(x: Int, y: Int) = leaves.leafAt((x + 0.5f) / large.width, (y + 0.5f) / large.height)
val cut = large.mapIndexed { x, y, _, value ->
    val here = leafAt(x, y)
    val edge = here != leafAt(minOf(x + 1, large.width - 1), y) || here != leafAt(x, minOf(y + 1, large.height - 1))
    if (edge) 0.45f + 0.55f * value else value
}
display("leaves", cut)
println("${leaves.count} pieces")
