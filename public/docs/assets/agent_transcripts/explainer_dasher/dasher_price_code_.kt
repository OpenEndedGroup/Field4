import afield.math.coding.*

// How long is the number, and how surprising is the sentence? Letter by letter, they are the same.
propUp<ContextModel>(letters)

fun plot(text: String) {
    val ids = letters.idsOf(letters.tidy(text))
    val surprise = letters.prices(ids).runningFold(0.0) { sum, bits -> sum + bits }
    val length = (0..ids.size).map { letters.interval(ids.copyOf(it)).shortestBinary().length }
    showSignals(
        "surprise of the letters so far, in bits" to surprise,
        "binary digits in the shortest number" to length,
        channel = "price",
        xTitle = "letters",
        yTitle = "bits",
        width = 860,
        height = 380,
    )
    val gap = length.zip(surprise).maxOf { (l, s) -> l - s }
    markdown("gap", "The number is never more than **${gap.f2} bits** longer than the surprise.")
}

val opening = "a dead whale or a stove boat, and a quizzical zebra"
plot(opening)
controlGroup { text("sentence", opening, everyKey = true) { plot(it) } }
