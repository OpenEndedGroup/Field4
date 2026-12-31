import afield.math.coding.*
import kotlin.random.Random

// Now nobody says which letters are wrong. Press one to change it, and see whether the mistake is found.
var message = "a cat on the rail"
var spares = 4
val wrong = mutableMapOf(3 to 'o'.code)

fun numbers(s: String) = IntArray(s.length) { s[it].code and 255 }

fun draw() {
    val code = ReedSolomon(spares)
    val sent = code.encode(numbers(message))
    val came = IntArray(sent.size) { wrong[it] ?: sent[it] }
    show(sent, came, code.mend(came))
}

// Spoil one byte more than can be found, in 5,000 words as long as a word can be, and count the ones that come back as
// something else.
fun fooled(): Int {
    val code = ReedSolomon(spares)
    return (0 until 5000)
        .toList()
        .parallelStream()
        .filter { n ->
            val random = Random(n)
            val sent = code.encode(IntArray(255 - spares) { random.nextInt(256) })
            val came = sent.copyOf()
            for (i in (0..254).shuffled(random).take(spares / 2 + 1)) came[i] = came[i] xor random.nextInt(1, 256)
            code.mend(came) != null
        }
        .count()
        .toInt()
}

val W = 760.0
val H = 330.0
fun block(x: Double, y: Double, w: Double, h: Double, ink: Vec4) = fline {
    rect(x, y, w, h)
    filled = true
    stroked = false
    color = ink
}

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "middle") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = vec(0, 0, 0, 0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "middle")
}

fun faded(c: Vec4, a: Double) = vec(c.x, c.y, c.z, a)

val white = vec(1, 1, 1, 1)
val orange = vec(1.0, 0.45, 0.1, 1.0)
val green = vec(0.35, 0.85, 0.5, 1.0)
fun wide() = min(64.0, (W - 32) / (message.length + spares))

fun show(sent: IntArray, came: IntArray, mended: Mended?) {
    val s = wide()
    val out: MutableList<FLine> = [block(0.0, 0.0, W, H, vec(0.04, 0.05, 0.08, 1.0))]
    fun row(y: Double, values: IntArray, ink: (Int) -> Vec4) {
        for (i in values.indices) {
            val x = 16 + i * s
            out += block(x, y, s - 3, 74.0, ink(i))
            if (i < message.length) {
                val c = values[i].toChar()
                out += words(if (c in ' '..'~') "$c" else "·", x + s / 2 - 1.5, y + 26, min(34.0, s * 0.8), white)
            }
            out += words("${values[i]}", x + s / 2 - 1.5, y + 58, min(17.0, s * 0.42), faded(white, 0.7))
        }
    }
    val dull = vec(1, 1, 1, 0.10)
    val sea = vec(0.4, 0.9, 1.0, 0.18)
    fun plain(i: Int) = if (i < message.length) dull else sea
    out += words("what came", 16.0, 24.0, 16.0, faded(white, 0.5), "start")
    row(42.0, came) { if (came[it] != sent[it]) faded(orange, 0.75) else plain(it) }
    out += words("what it makes of that", 16.0, 150.0, 16.0, faded(white, 0.5), "start")
    val bad = came.indices.count { came[it] != sent[it] }
    if (mended != null)
        row(168.0, mended.word) {
            if (mended.word[it] != sent[it]) faded(orange, 0.75)
            else if (it in mended.changed) faded(green, 0.6) else plain(it)
        }
    else out += words("too much is wrong", W / 2, 204.0, 30.0, faded(white, 0.35))
    val right = mended != null && mended.word.contentEquals(sent)
    out +=
        words(
            when {
                bad == 0 -> "nothing wrong"
                right -> "$bad wrong, and $spares spares find up to ${spares / 2}: put right"
                mended == null -> "$bad wrong, and $spares spares find up to ${spares / 2}: it gives up"
                else -> "$bad wrong, and it is sure of the wrong answer"
            },
            16.0,
            290.0,
            22.0,
            if (bad == 0 || right) white else orange,
            "start",
        )
    lines(
        out,
        channel = "lies",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
        onDrag = ::touch,
    )
}

fun touch(e: LinesDragEvent) {
    val i = ((e.x - 16) / wide()).toInt()
    if (i !in 0..<message.length + spares || e.phase != LinesDragEvent.Phase.START) return
    if (i in wrong) wrong -= i else wrong[i] = if (i < message.length) ('a'..'z').random().code else (0..255).random()
    draw()
}

controlGroup {
    text("message", message, everyKey = true) {
        message = it.take(28).ifEmpty { " " }
        draw()
    }
    slider("spares", 2.0, 12.0, step = 2.0, initialValue = spares.d) {
        spares = it.toInt()
        draw()
    }
    button("lie well") {
        if (it) {
            // Another sentence has spares of its own. Change this one half way into that one, and a little further.
            val sent = ReedSolomon(spares).encode(numbers(message))
            val other =
                ReedSolomon(spares)
                    .encode(numbers(message.replaceRange(3 % message.length, 3 % message.length + 1, "o")))
            wrong.clear()
            for (i in sent.indices.filter { sent[it] != other[it] }.take(spares / 2 + 1)) wrong[i] = other[i]
            draw()
        }
    }
    button("5,000 words with one mistake too many") {
        if (it)
            markdown(
                "fooled",
                "$spares spares, ${spares / 2 + 1} mistakes in each of 5,000 words: **${"%,d".format(fooled())}** came back as something that was never sent.",
            )
    }
}
draw()
