val said = hear(
    "public/docs/assets/spectral_examples/jabberwocky_readers/cs.mp3",
    text = "The jaws that bite, the claws that catch!",
)
val times = List((said.seconds * 100).toInt()) { it * 0.01 }
showSignals(
    "level" to times.map { said.levelAt(it, 0.02) },
    x = times,
    marks = said.words.map { it.text to it.start },
    channel = "main",
    xTitle = "seconds",
)
said.words.forEach { println("%-6s %.2f to %.2f s".format(it.text, it.start, it.end)) }
