// The same two values, drawn as a star with twice as many points.
val star = fline {
    for (i in 0..2 * sides) {
        val a = PI * i / sides
        val r = if (i % 2 == 0) size else size * 0.45
        val p = vec(110 + r * cos(a), 110 + r * sin(a))
        if (i == 0) moveTo(p) else lineTo(p)
    }
    color = vec(0.92, 0.59, 0.27, 1.0)
    thickness = 2.0
}
lines(star, w = 220.0, h = 220.0)

go {
    val answer = thisBox.sendAndAwait<String, String>("how many points?").getOrNull()
    markdown("${answer ?: "nobody answered"}")
    check(answer == "Workshop heard 'how many points?' from Sketch B") { "got $answer" }
}
