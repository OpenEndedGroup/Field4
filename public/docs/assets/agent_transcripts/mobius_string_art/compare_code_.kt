val heart = fline {
    moveTo(0, -60)
    cubicTo(40, -140, 160, -80, 0, 90)
    cubicTo(-160, -80, -40, -140, 0, -60)
}
val colors = [
    vec(1.0, 0.45, 0.35, 0.2),
    vec(1.0, 0.8, 0.3, 0.2),
    vec(0.45, 0.9, 0.45, 0.2),
    vec(0.35, 0.8, 1.0, 0.2),
    vec(0.65, 0.5, 1.0, 0.2),
    vec(1.0, 0.5, 0.85, 0.2),
]

fun compare(budget: Int) {
    val greedy = heart.stringArt(strings = budget, pins = 160)
    val families = heart.stringArtGeneratrix(strings = budget, families = 6, pins = 160)
    val gap = vec(greedy.pins.maxOf { it.x } - greedy.pins.minOf { it.x } + 30.0, 0.0)
    lines(
        greedy.chordLines() +
            greedy.pinDots() +
            (families.chordLines(colors = colors) + families.pinDots()).map { it + gap },
        w = 640.0,
        h = 320.0,
        fitToSize = true,
    )
    markdown(
        "result",
        "$budget strings · greedy leaves **${(greedy.remaining * 100).f1}%** uncovered · six families leave **${(families.remaining * 100).f1}%**",
    )
}

slider("strings", min = 300.0, max = 1500.0, step = 100.0, initialValue = 900.0) {
    compare(it.toInt())
}
compare(900)
