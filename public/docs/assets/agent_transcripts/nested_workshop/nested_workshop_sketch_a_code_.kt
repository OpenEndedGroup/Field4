// Two levels down: size from Workshop, sides from Bench.
val polygon = fline {
    for (i in 0..sides) {
        val a = 2 * PI * i / sides
        val p = vec(110 + size * cos(a), 110 + size * sin(a))
        if (i == 0) moveTo(p) else lineTo(p)
    }
    color = vec(0.48, 0.85, 1.0, 1.0)
    thickness = 2.0
}
lines(polygon, w = 220.0, h = 220.0)

// Sketch A answers no Strings, nor does Bench: the question goes to Workshop.
go {
    val answer = thisBox.sendAndAwait<String, String>("how big?").getOrNull()
    markdown("${answer ?: "nobody answered"}")
    check(answer == "Workshop heard 'how big?' from Sketch A") { "got $answer" }
}
