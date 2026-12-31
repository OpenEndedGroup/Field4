import afield.math.coding.*

// The same photograph, lying under Field's drawing layer. Press Alt+D, take the pen, and scribble on it.
val photo = imgFromFile("public/docs/assets/madp_tetra/tabby_cat.jpg").crop(0, 0, 455, 341).resize(480, 360)
val words = 40 * 24 * 3
fun at(x: Int, y: Int) = (x / 40 * 15 + y / 24) * words + (y % 24 * 40 + x % 40) * 3
val code = Interleaved(ReedSolomon(75), words)
val sent = code.protect(
    ByteArray(code.room).also {
        for (y in 0..<360) for (x in 0..<480) for (c in 0..2) it[at(x, y) + c] =
            (photo.data[(y * 480 + x) * 3 + c] * 255).roundToInt().toByte()
    },
)

// The bytes as a picture again, `wide` pixels across, with black where they are lost.
fun seen(bytes: ByteArray, lost: BooleanArray?, wide: Int): Img {
    val out = Img(wide, 360, 3, FloatArray(wide * 360 * 3))
    for (y in 0..<360) for (x in 0..<wide) for (c in 0..2) {
        val i = at(x, y) + c
        out.data[(y * wide + x) * 3 + c] = if (lost?.get(i) == true) 0f else (bytes[i].toInt() and 255) / 255f
    }
    return out
}

fun show(picture: Img, channel: String) = lines(
    [],
    channel = channel,
    w = picture.width.d,
    h = 360.0,
    framing = LinesFraming.fixed(0.0, 0.0, picture.width.d, 360.0),
    sizePanel = true,
    under = picture,
)

fun mend() {
    // Where the photograph is on the canvas: the first panel under this box.
    val left = frame.x + 3
    val top = frame.y + frame.h + 32
    val holes = BooleanArray(code.size)
    for (stroke in notation.strokes) for ((a, b) in stroke.points.zipWithNext()) {
        // The pen is at most about four times as wide as its number says. Take a little more, to be sure of its edges.
        val r = 2.1 * stroke.strokeWidth + 1
        val steps = ((b - a).length() / 2).toInt() + 1
        for (k in 0..steps) {
            val p = a + (b - a) * (k.f / steps) - vec(left, top)
            for (y in (p.y - r).toInt()..(p.y + r).toInt()) for (x in (p.x - r).toInt()..(p.x + r).toInt()) if (
                x in 0..<680 && y in 0..<360 && (vec(x, y) - p).length() < r
            )
                for (c in 0..2) holes[at(x, y) + c] = true
        }
    }
    val came = ByteArray(code.size) { if (holes[it]) 0 else sent[it] }
    val mended = code.mend(came, holes)
    show(seen(mended.bytes, mended.lost, 480), "mended")
    markdown(
        "holes",
        if (mended.lostWords == 0)
            "The word hit hardest has **${mended.worst}** holes, and 75 spares. Every byte is back."
        else
            "The word hit hardest has **${mended.worst}** holes, and only 75 spares. ${mended.lostWords} of $words words are lost.",
    )
}

show(seen(sent, null, 680), "photograph")
mend()
displayOpen("photograph")
displayOpen("mended")
notation.onChange { mend() }
