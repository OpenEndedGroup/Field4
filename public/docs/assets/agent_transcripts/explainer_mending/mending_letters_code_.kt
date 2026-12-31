import afield.math.coding.*

// Every letter is a byte, a height on one curve. The spares are the same curve, read further along. Press a square to
// lose it.
var message = "a cat on the rail"
var spares = 6
val lost = mutableSetOf(2, 3, 4)

fun draw() {
    val sent = message.mapIndexed { x, c -> x to (c.code and 255) }.toMap()
    // The one curve through the letters, at the places after the last of them.
    val all = sent + (message.length until message.length + spares).associateWith { GF256.through(sent, it) }

    val left = all.filterKeys { it !in lost }
    val enough = left.size >= message.length
    // The same question, asked of whatever is left.
    val back =
        if (enough)
            all.keys.associateWith {
                left[it] ?: GF256.through(left.entries.take(message.length).associate { it.toPair() }, it)
            }
        else left
    show(all, back)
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

fun ink(v: Int) = okhsl(v / 256.0, 0.75, 0.55)

// A square's corner, and its size.
fun wide() = min(64.0, (W - 32) / (message.length + spares))
fun show(all: Map<Int, Int>, back: Map<Int, Int>) {
    val s = wide()
    val white = vec(1, 1, 1, 1)
    val out: MutableList<FLine> = [block(0.0, 0.0, W, H, vec(0.04, 0.05, 0.08, 1.0))]
    fun row(y: Double, values: Map<Int, Int>, mended: Boolean) {
        for (i in all.keys) {
            val x = 16 + i * s
            val v = values[i]
            if (v == null) {
                out += block(x, y, s - 3, 74.0, vec(1, 1, 1, 0.05))
                out += words("?", x + s / 2 - 1.5, y + 28, s * 0.5, faded(white, 0.25))
                continue
            }
            out += block(x, y, s - 3, 74.0, faded(ink(v), if (mended && i in lost) 1.0 else 0.55))
            // A spare has no letter: it is only ever a number.
            if (i < message.length)
                out += words(v.toChar().toString(), x + s / 2 - 1.5, y + 26, min(34.0, s * 0.8), white)
            out +=
                words(
                    "$v",
                    x + s / 2 - 1.5,
                    y + 58,
                    min(17.0, s * 0.42),
                    faded(white, if (i < message.length) 0.7 else 1.0),
                )
        }
    }
    out += words("what is left", 16.0, 24.0, 16.0, faded(white, 0.5), "start")
    out += words("spares", 16 + message.length * s, 24.0, 16.0, vec(0.4, 0.9, 1.0, 0.8), "start")
    row(42.0, all.filterKeys { it !in lost }, false)
    out += words("what the curve says", 16.0, 150.0, 16.0, faded(white, 0.5), "start")
    row(168.0, back, true)
    val gone = all.keys.count { it in lost }
    out +=
        words(
            when {
                gone == 0 -> "nothing gone"
                gone <= spares -> "$gone gone, $spares spare: all of it is back"
                else ->
                    "$gone gone, only $spares spare: ${all.size - gone} points, and the curve needs ${message.length}"
            },
            16.0,
            290.0,
            22.0,
            if (gone <= spares) white else vec(1.0, 0.45, 0.1, 1.0),
            "start",
        )
    lines(
        out,
        channel = "letters",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
        onDrag = ::touch,
    )
}

// Press a square to lose it or bring it back, and drag to do the same to its neighbours.
var losing = true
fun touch(e: LinesDragEvent) {
    val i = ((e.x - 16) / wide()).toInt()
    if (i !in 0..<message.length + spares || e.phase == LinesDragEvent.Phase.END) return
    if (e.phase == LinesDragEvent.Phase.START) losing = i !in lost
    if (losing == i !in lost) {
        if (losing) lost += i else lost -= i
        draw()
    }
}

controlGroup {
    text("message", message, everyKey = true) {
        message = it.take(28).ifEmpty { " " }
        draw()
    }
    slider("spares", 1.0, 12.0, step = 1.0, initialValue = spares.d) {
        spares = it.toInt()
        draw()
    }
}
draw()
