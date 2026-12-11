// The same two values, drawn as a star with twice as many points.
val innerRadiusRatio = 0.45
val question = "how many points?"

val star = fline {
    breakNext()
    for (i in 0..2 * sides) {
        val angle = PI * i / sides
        val radius = if (i % 2 == 0) size else size * innerRadiusRatio
        lineTo(110 + radius * cos(angle), 110 + radius * sin(angle))
    }
    color = vec(0.92, 0.59, 0.27, 1.0)
    thickness = 2.0
}
lines(star, w = 220.0, h = 220.0)

go {
    val answer = thisBox.sendAndAwait<String, String>(question).getOrNull()
    markdown((answer ?: "nobody answered").md)
    check(answer == "Workshop heard '$question' from ${thisBox.name}") { "got $answer" }
}
