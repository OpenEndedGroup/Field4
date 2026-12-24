// Any closed line will do. These two characters have corners, thin parts and four holes.
val letters = layoutText("&8", typeface("Serif", 320.0))
val shape = letters.toFLine()
val even = PlanePoints(shape, spacing = { 6.0 }).relax()

// The spacing may vary: 4 at the top of the letters, 12 at the bottom.
val box = letters.bounds
val graded = PlanePoints(shape, spacing = { p -> 4.0 + 8.0 * (p.y - box.y) / box.h }).relax()
println(even.summary())
println(graded.summary())

val shift = vec(box.w + 60, 0)
lines(
    stipplesToFLine(even.points(), size = 0.6),
    stipplesToFLine(graded.points().map { it + shift }, size = 0.6),
)

// Try this: other characters, or your own closed FLine in place of `shape`.
