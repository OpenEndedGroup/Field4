import java.util.zip.CRC32

// Two ways to notice that something changed. Press a square to flip that bit.
val sent = "a cat on the rail".toByteArray()
var came = "a tac on the rail".toByteArray()

// Add up the bytes, and keep the last one.
fun sum(b: ByteArray) = b.sumOf { it.toInt() and 255 } % 256

// Divide the whole message, as one long number without carries, and keep what is left over.
fun crc(b: ByteArray) = CRC32().apply { update(b) }.value

val W = 760.0
val s = 37.0
val left = 65.0
val H = 8 * s + 150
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
fun bit(b: ByteArray, x: Int, y: Int) = b[x].toInt() shr (7 - y) and 1

fun draw() {
    val out: MutableList<FLine> = [block(0.0, 0.0, W, H, vec(0.04, 0.05, 0.08, 1.0))]
    for (x in came.indices) {
        val c = (came[x].toInt() and 255).toChar()
        out +=
            words(
                if (c in ' '..'~') "$c" else "·",
                left + x * s + s / 2,
                26.0,
                28.0,
                if (came[x] == sent[x]) white else orange,
            )
        for (y in 0..7) {
            val on = bit(came, x, y) == 1
            val flipped = bit(came, x, y) != bit(sent, x, y)
            out +=
                block(
                    left + x * s,
                    46 + y * s,
                    s - 2,
                    s - 2,
                    if (flipped) faded(orange, if (on) 1.0 else 0.4) else vec(1, 1, 1, if (on) 0.75 else 0.09),
                )
        }
    }
    val changed = !came.contentEquals(sent)
    fun check(y: Double, name: String, before: String, now: String) {
        out += words(name, left, y, 20.0, faded(white, 0.6), "start")
        out += words(before, 260.0, y, 20.0, faded(white, 0.6), "start")
        out += words(now, 410.0, y, 20.0, if (now == before) white else orange, "start")
        out +=
            words(
                if (!changed) "" else if (now == before) "saw nothing" else "caught it",
                W - 20,
                y,
                20.0,
                if (now == before) faded(white, 0.6) else orange,
                "end",
            )
    }
    check(8 * s + 80, "the sum", "${sum(sent)}", "${sum(came)}")
    check(8 * s + 116, "the remainder", "%08x".format(crc(sent)), "%08x".format(crc(came)))
    lines(
        out,
        channel = "bits",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
        onDrag = {
            val x = floor((it.x - left) / s).toInt()
            val y = floor((it.y - 46) / s).toInt()
            if (it.phase == LinesDragEvent.Phase.START && x in came.indices && y in 0..7) {
                came[x] = (came[x].toInt() xor (128 shr y)).toByte()
                draw()
            }
        },
    )
}

controlGroup {
    button("swap two letters") {
        if (it) {
            val a = came.indices.random()
            val b = came.indices.filter { came[it] != came[a] }.random()
            came[a] = came[b].also { came[b] = came[a] }
            draw()
        }
    }
    button("as it was sent") {
        if (it) {
            came = sent.copyOf()
            draw()
        }
    }
}
draw()
