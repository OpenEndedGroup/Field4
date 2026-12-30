import afield.math.coding.*

// Type a sentence and watch the line from 0 to 1 close in on it.
propUp<ContextModel>(letters)

var sentence = "call me ishmael"
var touched = false
var shown = 0 // how many letters of it are on the page
var arrived = 0.0 // when the last of them came

controlGroup {
    text("sentence", sentence, everyKey = true) {
        sentence = it.take(70)
        shown = letters.tidy(sentence).length
        arrived = AnimationClock.nowSeconds()
        touched = true
    }
}
// Setting up a control calls it once. Only what you do from here on counts.
touched = false
shown = 1
arrived = AnimationClock.nowSeconds()

// One strip of the picture: the letter that came, the shares of the whole alphabet just before it, and the stretch
// of the line that is left once it is known.
class Strip(val letter: Int, val shares: IntArray, val left: CodeInterval)

fun strips(text: String): List<Strip> {
    val ids = letters.idsOf(text)
    var stretch = CodeInterval.ALL
    return ids.indices.map { i ->
        val shares = letters.shares(ids, i)
        stretch = stretch.narrow(shares, ids[i])
        Strip(ids[i], shares, stretch)
    }
}

val W = 860.0
val H = 470.0
val top = 12.0
val tall = 330.0
val tint = dasherColour(letters.symbols)

fun block(x: Double, y: Double, w: Double, h: Double, ink: Vec4) = fline {
    rect(x, y, w, h)
    filled = true
    stroked = false
    color = ink
}

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "start") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = vec(0, 0, 0, 0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "middle")
}

fun faded(c: Vec4, a: Double) = vec(c.x, c.y, c.z, a)

// Where letter `s` lies in its strip, from 0 at the top to 1.
fun Strip.span(s: Int) = (0 until s).sumOf { shares[it] } / WHOLE.d to (0..s).sumOf { shares[it] } / WHOLE.d

fun picture(strips: List<Strip>, now: Double): List<FLine> {
    val out: MutableList<FLine> = [block(0.0, 0.0, W, H, vec(0.04, 0.05, 0.08, 1.0))]
    val most = 14
    val seen = strips.takeLast(most)
    val pitch = min(92.0, (W - 30) / max(seen.size, 6))
    val wide = pitch * 0.5
    var y0 = top
    var y1 = top + tall
    for ((i, strip) in seen.withIndex()) {
        val x = 16 + i * pitch
        // The newest strip opens out of the letter before it.
        val open =
            if (i < seen.size - 1) 1.0 else ((now - arrived) / 0.35).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }
        val a = y0 + (top - y0) * open
        val b = y1 + (top + tall - y1) * open
        if (i > 0) {
            out +=
                polylineFrom(
                    [vec(x - pitch + wide, y0), vec(x, a), vec(x, b), vec(x - pitch + wide, y1)],
                    closed = true,
                ).apply {
                    filled = true
                    stroked = false
                    color = faded(tint(seen[i - 1].letter), 0.30)
                }
        }
        var at = a
        for (s in strip.shares.indices) {
            val h = (b - a) * strip.shares[s] / WHOLE
            val mine = s == strip.letter
            if (h > 0.4) out += block(x, at, wide, max(0.3, h - 0.6), faded(tint(s), if (mine) 1.0 else 0.38))
            if (h > 9 || mine) {
                val size = if (mine) max(15.0, min(30.0, h * 0.8)) else min(17.0, h * 0.8)
                val name = letters.symbols[s].replace(' ', '␣')
                // The letter that came stands beside the strip when its own box is too thin to hold it.
                if (mine && h < 15) out += words(name, x + wide + 4, at + h / 2, size, vec(1, 1, 1, 1))
                else out += words(name, x + wide / 2, at + h / 2, size, vec(1, 1, 1, if (mine) 1.0 else 0.5), "middle")
            }
            at += h
        }
        val (from, to) = strip.span(strip.letter)
        y0 = a + (b - a) * from
        y1 = a + (b - a) * to
    }
    if (strips.isEmpty()) return out
    // The two ends of the stretch, and the shortest number between them.
    val left = strips.last().left
    val say = left.shortestDecimal()
    val digits = min(80, say.length)
    val low = left.startDecimal(digits)
    val high = left.endDecimal(digits)
    val same = low.zip(high).takeWhile { it.first == it.second }.size
    val size = min(21.0, (W - 90) / (digits + 2) / 0.5)
    for ((row, line) in [Triple("from", low, 0.45), Triple("to", high, 0.45), Triple("say", say, 1.0)].withIndex()) {
        val y = 374.0 + row * 32
        val (name, number, light) = line
        out += words(name, 16.0, y, 17.0, vec(1, 1, 1, 0.5))
        // The digits the two ends share, up to x, and then the ones where they part.
        val x = 70 + same * size * 0.47
        val ink = if (row == 2) vec(1.0, 0.65, 0.25, 1.0) else vec(1, 1, 1, 0.95)
        out += words(number.take(same), x, y, size, ink, "end")
        out += words(number.drop(same), x, y, size, faded(ink, light))
    }
    return out
}

var drawn = -1 to 0.0
loop {
    val now = AnimationClock.nowSeconds()
    val clean = letters.tidy(sentence)
    // Until you type, it types by itself.
    if (!touched && now - arrived > if (shown < clean.length) 0.6 else 5.0) {
        shown = if (shown < clean.length) shown + 1 else 1
        arrived = now
    }
    // Nothing moves once the newest strip is open.
    if (shown to arrived != drawn || now - arrived < 0.5) {
        val strips = strips(clean.take(shown))
        lines(
            picture(strips, now),
            channel = "line",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
        )
        if (shown to arrived != drawn) {
            val left = strips.lastOrNull()?.left ?: CodeInterval.ALL
            val digits = left.shortestDecimal().length - 2
            markdown(
                "size",
                if (strips.isEmpty()) "Nothing typed yet, so it could be anywhere from 0 to 1."
                else
                    "${strips.size} letter${if (strips.size == 1) "" else "s"}: a surprise of **${left.bits.f1} bits**. The shortest number that says them has **${left.shortestBinary().length}** binary digits, or $digits decimal ones.",
            )
        }
        drawn = shown to arrived
    }
}
