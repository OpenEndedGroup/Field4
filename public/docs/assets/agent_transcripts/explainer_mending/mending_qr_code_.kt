import afield.math.coding.*

// A QR code is a word like the ones before, drawn as squares. Scribble on it, and it goes on saying the same thing.
var message = "https://openendedgroup.com"
var level = 4
var light = false
var tinted = true

// Everything painted on it is a fat line: from a to b, r wide each way, in squares of the code.
class Mark(val a: Vec2, val b: Vec2, val r: Double, val light: Boolean)

var code = QrCode.of(message)
val marks: MutableList<Mark> = []

// Look at the middle of each square, as a camera would. The last mark there is what shows.
fun seen(x: Int, y: Int): Boolean {
    val p = vec(x + 0.5, y + 0.5)
    val top =
        marks.lastOrNull { m ->
            val along = m.b - m.a
            val t = if (along.length() < 1e-6) 0f else (((p - m.a) dot along) / (along dot along)).coerceIn(0f, 1f)
            (m.a + along * t - p).length() < m.r
        } ?: return code[x, y]
    return !top.light
}

fun make() {
    code = QrCode.of(message, QrLevel.entries[level - 1])
    draw(QrCode.read(code.size) { x, y -> seen(x, y) })
}

fun cat() {
    val m = code.size / 2.0
    fun mark(ax: Double, ay: Double, bx: Double, by: Double, r: Double, light: Boolean = false) {
        marks += Mark(vec(m + ax, m + ay), vec(m + bx, m + by), r, light)
    }
    mark(-1.2, 0.6, 1.2, 0.6, 4.3)
    for (side in [-1.0, 1.0]) {
        mark(3.4 * side, -4.2, 3.0 * side, -1.0, 1.1)
        mark(2.0 * side, 0.0, 2.0 * side, 0.3, 0.95, light = true)
        mark(2.0 * side, 0.0, 2.0 * side, 0.3, 0.35)
        for (k in [-1, 1]) mark(2.4 * side, 2.4 + k * 0.2, 5.6 * side, 2.4 + k * 0.7, 0.09, light = true)
    }
    mark(0.0, 1.9, 0.0, 2.1, 0.4, light = true)
}

val W = 760.0
val H = 500.0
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
fun cell() = 480 / (code.size + 8.0)
fun at(p: Vec2) = vec(10 + (p.x + 4) * cell(), 10 + (p.y + 4) * cell())

fun draw(read: QrReading) {
    val s = cell()
    val night = vec(0.09, 0.06, 0.20, 1.0)
    val out: MutableList<FLine> = [
        block(0.0, 0.0, W, H, vec(0.04, 0.05, 0.08, 1.0)),
        block(10.0, 10.0, 480.0, 480.0, white),
    ]
    for (y in 0..<code.size) for (x in 0..<code.size) {
        val byte = code.byteAt(x, y)
        // Each byte of the code has a colour of its own, dark enough or light enough to read as black or white.
        val ink =
            if (!tinted || byte < 0) (if (code[x, y]) night else white)
            else okhsl(byte * 0.618 % 1.0, 0.8, if (code[x, y]) 0.28 else 0.9)
        if (code[x, y] || (tinted && byte >= 0)) out += block(10 + (x + 4) * s, 10 + (y + 4) * s, s + 0.3, s + 0.3, ink)
    }
    for (m in marks) {
        val ink = if (m.light) white else night
        for (p in [m.a, m.b]) out += fline {
            circle(at(p).x, at(p).y, m.r * s)
            filled = true
            stroked = false
            color = ink
        }
        out +=
            seg(at(m.a), at(m.b)).apply {
                color = ink
                thickness = 2 * m.r * s
            }
    }
    val x = 512.0
    out += words("it says", x, 30.0, 16.0, faded(white, 0.5), "start")
    val said = read.text ?: "nothing"
    for ((i, line) in said.chunked(27).take(4).withIndex()) out +=
        words(line, x, 58.0 + i * 24, 18.0, if (read.text == null) orange else white, "start")
    out += words("wrong bytes in each block", x, 180.0, 16.0, faded(white, 0.5), "start")
    for ((i, wrong) in read.blocks.withIndex()) {
        val w = min(16.0, 230.0 / read.limit)
        for (k in 0..<read.limit) out +=
            block(
                x + k * w,
                200.0 + i * 24,
                w - 3,
                16.0,
                if (wrong == null) faded(orange, 0.9)
                else if (k < wrong) vec(0.4, 0.9, 1.0, 1.0) else vec(1, 1, 1, 0.13),
            )
    }
    val y = 226.0 + read.blocks.size * 24
    out +=
        words(
            if (read.text == null) "too many" else "each can stand ${read.limit}",
            x,
            y,
            16.0,
            if (read.text == null) orange else faded(white, 0.5),
            "start",
        )
    out +=
        words("${code.size} by ${code.size} squares, ${code.bytes} bytes,", x, 440.0, 16.0, faded(white, 0.5), "start")
    out += words("and ${code.bytes - code.data} of them spare", x, 462.0, 16.0, faded(white, 0.5), "start")
    lines(
        out,
        channel = "code",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
        onDrag = {
            val here = vec((it.x - 10) / s - 4, (it.y - 10) / s - 4)
            if (it.phase == LinesDragEvent.Phase.START) last = here
            if ((here - last).length() > 0.3 || it.phase == LinesDragEvent.Phase.START) {
                marks += Mark(last, here, 0.8, light)
                last = here
                draw(QrCode.read(code.size) { x, y -> seen(x, y) })
            }
        },
    )
}
var last = vec(0, 0)

controlGroup {
    text("it says", message, everyKey = true) {
        message = it.take(100)
        make()
    }
    slider("how much is spare", 1.0, 4.0, step = 1.0, initialValue = level.d) {
        level = it.toInt()
        make()
    }
    checkbox("paint in white", light) { light = it }
    checkbox("a colour for each byte", tinted) {
        tinted = it
        make()
    }
    button("wipe it clean") {
        if (it) {
            marks.clear()
            make()
        }
    }
}
code = QrCode.of(message, QrLevel.H)
cat()
make()
