// Each sendAndAwait suspends this block until 5 has finished its glide and replied, so
// the four glides happen one after another, never at once.
val glider = thisBox.named("5 · glides when asked")
go {
    val corners = [vec(60.0, 60.0), vec(540.0, 60.0), vec(540.0, 190.0), vec(60.0, 190.0)]
    val counts = corners.map { glider.sendAndAwait<Vec2, Int>(it).getOrNull() ?: 0 }
    markdown("each glide took ${counts.joinToString(", ")} frames: as many as the loop ran in 0.6 s")
    check(counts.all { it > 1 }) { "a glide should take more than one frame: $counts" }
}
