// Two levels down: size from Workshop, sides from Bench.
val question = "how big?"

val polygon = fline {
    breakNext()
    for (i in 0..sides) {
        val angle = 2 * PI * i / sides
        lineTo(110 + size * cos(angle), 110 + size * sin(angle))
    }
    color = vec(0.48, 0.85, 1.0, 1.0)
    thickness = 2.0
}
lines(polygon, w = 220.0, h = 220.0)

// Sketch A answers no Strings, nor does Bench: the question goes to Workshop.
go {
    val answer = thisBox.sendAndAwait<String, String>(question).getOrNull()
    markdown((answer ?: "nobody answered").md)
    check(answer == "Workshop heard '$question' from ${thisBox.name}") { "got $answer" }
}
