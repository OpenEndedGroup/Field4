import afield.math.coding.*

// Scribble on the top picture. The one below is worked out from whatever you have left of it.
val photo = imgFromFile("public/docs/assets/madp_tetra/tabby_cat.jpg").crop(0, 0, 455, 341).resize(480, 360)

// The picture is cut into tiles, 12 columns of 15, and the spare bytes make more columns to the right of it.
// A word is one byte from the same place in every tile, so there are as many words as a tile has bytes.
val tileW = 40
val tileH = 24
val words = tileW * tileH * 3
fun at(x: Int, y: Int) = (x / tileW * 15 + y / tileH) * words + (y % tileH * tileW + x % tileW) * 3

var columns = 5 // of spares
var brush = 14.0
var code = Interleaved(ReedSolomon(15 * columns), words, length = 15 * (12 + columns))
var sent = protected()
var painted = BooleanArray(680 * 360)
var changed = true
var touched = false

fun protected(): ByteArray {
    val bytes = ByteArray(code.room)
    for (y in 0..<360) for (x in 0..<480) for (c in 0..2) bytes[at(x, y) + c] =
        (photo.data[(y * 480 + x) * 3 + c] * 255).roundToInt().toByte()
    return code.protect(bytes)
}

fun wipe() {
    painted = BooleanArray(680 * 360)
    changed = true
}

fun paint(a: Vec2, b: Vec2) {
    val steps = ((b - a).length() / 3).toInt() + 1
    for (k in 0..steps) {
        val p = a + (b - a) * (k.f / steps)
        for (y in (p.y - brush).toInt()..(p.y + brush).toInt()) for (x in
            (p.x - brush).toInt()..(p.x + brush).toInt()) if (
            x in 0..<40 * (12 + columns) && y in 0..<360 && (vec(x, y) - p).length() < brush
        )
            painted[y * 680 + x] = true
    }
    changed = true
}

val W = 680.0
val H = 730.0
val under = 370
val orange = vec(1.0, 0.45, 0.1, 1.0)
val white = vec(1, 1, 1, 1)
fun faded(c: Vec4, a: Double) = vec(c.x, c.y, c.z, a)

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4) = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = vec(0, 0, 0, 0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = "start", baseline = "middle")
}

fun draw() {
    val wide = 40 * (12 + columns)
    val holes = BooleanArray(code.size)
    val came = sent.copyOf()
    for (y in 0..<360) for (x in 0..<wide) if (painted[y * 680 + x])
        for (c in 0..2) {
            holes[at(x, y) + c] = true
            came[at(x, y) + c] = 0
        }
    val mended = code.mend(came, holes)

    val out = Img(680, H.toInt(), 3, FloatArray(680 * H.toInt() * 3))
    fun put(x: Int, y: Int, r: Float, g: Float, b: Float) {
        val i = (y * 680 + x) * 3
        out.data[i] = r
        out.data[i + 1] = g
        out.data[i + 2] = b
    }
    fun light(v: Byte) = (v.toInt() and 255) / 255f
    for (y in 0..<360) for (x in 0..<680) {
        if (x >= wide) put(x, y, 0.04f, 0.05f, 0.08f)
        else if (painted[y * 680 + x]) put(x, y, 1f, 0.45f, 0.1f)
        else at(x, y).let { put(x, y, light(sent[it]), light(sent[it + 1]), light(sent[it + 2])) }
    }
    for (y in 0..<360) for (x in 0..<680) {
        if (x >= 480) put(x, y + under, 0.04f, 0.05f, 0.08f)
        else if (mended.lost[at(x, y)]) put(x, y + under, 1f, 0.45f, 0.1f)
        else
            at(x, y).let {
                put(x, y + under, light(mended.bytes[it]), light(mended.bytes[it + 1]), light(mended.bytes[it + 2]))
            }
    }
    for (y in 360..<370) for (x in 0..<680) put(x, y, 0.04f, 0.05f, 0.08f)

    // The word with the most holes: one dot from each tile, laid out as the tiles are.
    fun hole(tile: Int, o: Int) = painted[(tile % 15 * tileH + o / tileW) * 680 + tile / 15 * tileW + o % tileW]
    val worst = (0..<tileW * tileH).maxBy { o -> (0..<code.length).count { hole(it, o) } }
    val lines: MutableList<FLine> = []
    for (tile in 0..<code.length) lines += fline {
        rect(496 + tile / 15 * 10.4, 382 + tile % 15 * 10.4, 8.4, 8.4)
        filled = true
        stroked = false
        color = if (hole(tile, worst)) orange else if (tile < 180) vec(1, 1, 1, 0.35) else vec(0.4, 0.9, 1.0, 0.5)
    }
    val spares = 15 * columns
    val over = mended.worst > spares
    lines += words("the word hit hardest", 496.0, 556.0, 15.0, faded(white, 0.6))
    lines += words("${mended.worst} gone", 496.0, 584.0, 26.0, if (mended.worst == 0) faded(white, 0.4) else orange)
    lines += words("$spares spare", 496.0, 614.0, 26.0, vec(0.4, 0.9, 1.0, 1.0))
    lines +=
        words(
            if (mended.lostWords == 0) "every byte is back" else "${mended.lostWords} of $words lost",
            496.0,
            650.0,
            15.0,
            if (over) orange else white,
        )
    lines +=
        words(
            "${(100.0 * painted.indices.count { painted[it] && it % 680 < wide } / (wide * 360)).f1}% painted over",
            496.0,
            672.0,
            15.0,
            faded(white, 0.6),
        )
    lines(
        lines,
        channel = "scribble",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
        under = out,
        onDrag = ::touch,
    )
}

var last = vec(0, 0)
fun touch(e: LinesDragEvent) {
    val here = vec(e.x, e.y)
    if (!touched) wipe()
    touched = true
    if (e.phase == LinesDragEvent.Phase.START) last = here
    paint(last, here)
    last = here
}

controlGroup {
    slider("columns of spares", 1.0, 5.0, step = 1.0, initialValue = columns.d) {
        if (it.toInt() != columns) {
            columns = it.toInt()
            code = Interleaved(ReedSolomon(15 * columns), words, length = 15 * (12 + columns))
            sent = protected()
            changed = true
        }
    }
    slider("brush", 4.0, 30.0, initialValue = brush) { brush = it }
    button("wipe it clean") { down ->
        if (down) {
            touched = true
            wipe()
        }
    }
}

// Until you take over it scribbles by itself, goes too far, and starts again.
fun wander(t: Double) =
    vec(300 + 270 * sin(t * 0.9) + 40 * sin(t * 5.1), 180 + 150 * sin(t * 1.37 + 0.5) + 25 * cos(t * 6.3))
var began = AnimationClock.nowSeconds()
var pen = 0.0
loop {
    if (!touched) {
        val now = (AnimationClock.nowSeconds() - began) * 1.6
        if (now > 23) {
            began = AnimationClock.nowSeconds()
            pen = 0.0
            wipe()
        } else
            while (pen < min(now, 18.0)) {
                paint(wander(pen), wander(pen + 0.05))
                pen += 0.05
            }
    }
    if (changed) {
        changed = false
        draw()
    }
    delay(60)
}
