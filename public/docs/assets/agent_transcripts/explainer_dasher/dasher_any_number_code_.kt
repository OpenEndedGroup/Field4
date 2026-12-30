import afield.math.coding.*

// Any number says something. Here is what this model hears in it.
propUp<ContextModel>(letters)

var number = "1415926535897932384626433832795028841971693993751058209749445923078164062862089986280348253421170679"
var began = 0.0
var round = 0

fun say(digits: String) {
    number = digits.filter { it.isDigit() }.take(600)
    began = AnimationClock.nowSeconds()
    round++
}

controlGroup {
    text("0.", number, everyKey = true) { say(it) }
    button("another number") { say(400 { "${(0..9).random()}" }.joinToString("")) }
}

val W = 860.0
val H = 250.0

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4) = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = vec(0, 0, 0, 0)
    caption = LineCaption(s, x, y, size = size, color = ink, baseline = "middle")
}

// Break a text into rows of at most `most` letters, at the spaces.
fun rows(text: String, most: Int): List<String> {
    val out: MutableList<String> = []
    for (word in text.split(" ")) {
        if (out.isEmpty() || out.last().length + word.length + 1 > most) out += word
        else out += out.removeLast() + " " + word
    }
    return out
}

var drawn = "" to 0
loop {
    // Thirty digits a second come in, and a letter goes out as soon as it is certain.
    val digits = number.take(((AnimationClock.nowSeconds() - began) * 30).toInt())
    if (digits to round != drawn) {
        drawn = digits to round
        val text = letters.spell(letters.read(digits))
        val ground = fline {
            rect(0, 0, W, H)
            filled = true
            color = vec(0.04, 0.05, 0.08, 1.0)
        }
        val tail = "0." + digits.take(4) + if (digits.length > 82) "…" + digits.takeLast(76) else digits.drop(4)
        lines(
            [ground, words(tail, 18.0, 28.0, 19.0, vec(1.0, 0.65, 0.25, 1.0))] +
                rows(text, 62).takeLast(5).mapIndexed { i, row ->
                    words(row, 18.0, 74.0 + 32 * i, 26.0, vec(0.94, 0.95, 1.0, 1.0))
                },
            channel = "says",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
        )
    }
    delay(30)
}
