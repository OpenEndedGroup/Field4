import afield.math.coding.*
import kotlin.random.Random

// Knock out whole tiles, one at a time. Up to the limit nothing shows. One more, and nothing comes back.
val photo = imgFromFile("public/docs/assets/madp_tetra/tabby_cat.jpg").crop(0, 0, 455, 341).resize(480, 360)

// The same tiles as before: 12 columns of picture and 5 of spares, 40 by 24 pixels each.
val words = 40 * 24 * 3
fun at(x: Int, y: Int) = (x / 40 * 15 + y / 24) * words + (y % 24 * 40 + x % 40) * 3
val code = Interleaved(ReedSolomon(75), words)
val sent = code.protect(
    ByteArray(code.room).also {
        for (y in 0..<360) for (x in 0..<480) for (c in 0..2) it[at(x, y) + c] =
            (photo.data[(y * 480 + x) * 3 + c] * 255).roundToInt().toByte()
    },
)

var gone = 75
var told = true
val order = (0..<255).shuffled(Random(4))

// A control can move while the last picture is still being drawn. They take turns, so the newest is the one that stays.
fun draw() = synchronized(sent) {
    val out = order.take(gone).toSet()
    val noise = Random(1).nextBytes(code.size)
    val came = ByteArray(code.size) { if (it / words in out) noise[it] else sent[it] }
    val mended = code.mend(came, if (told) BooleanArray(code.size) { it / words in out } else null)
    show(came, mended, if (told) 75 else 37)
}

val W = 680.0
val H = 730.0
val white = vec(1, 1, 1, 1)
val orange = vec(1.0, 0.45, 0.1, 1.0)
fun faded(c: Vec4, a: Double) = vec(c.x, c.y, c.z, a)
fun words(s: String, y: Double, size: Double, ink: Vec4) = fline {
    moveTo(500, y)
    lineTo(500.1, y)
    color = vec(0, 0, 0, 0)
    caption = LineCaption(s, 500.0, y, size = size, color = ink, anchor = "start", baseline = "middle")
}

fun show(came: ByteArray, mended: Repair, limit: Int) {
    val picture = Img(680, 730, 3, FloatArray(680 * 730 * 3))
    fun put(x: Int, y: Int, from: ByteArray?, i: Int) {
        for (c in 0..2) picture.data[(y * 680 + x) * 3 + c] =
            if (from == null) [0.04f, 0.05f, 0.08f][c] else (from[i + c].toInt() and 255) / 255f
    }
    for (y in 0..<360) for (x in 0..<680) {
        val i = at(x, y)
        // Where we are told which tiles are gone, they may as well be black.
        put(x, y, if (told && i / words in order.take(gone)) null else came, i)
        put(x, y + 370, if (x >= 480 || (told && mended.lost[i])) null else mended.bytes, i)
        if (y < 10) put(x, y + 360, null, 0)
    }
    val lines = [
        words("$gone tiles gone", 420.0, 24.0, orange),
        words(if (told) "it can stand $limit" else "it can find $limit", 452.0, 24.0, vec(0.4, 0.9, 1.0, 1.0)),
        words(
            if (mended.lostWords == 0) "every byte is back"
            else if (mended.lostWords == words) "not one word mends" else "${mended.lostWords} of $words lost",
            496.0,
            16.0,
            if (mended.lostWords == 0) white else orange,
        ),
    ]
    lines(
        lines,
        channel = "cliff",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
        under = picture,
    )
}

controlGroup {
    slider("tiles gone", 0.0, 100.0, step = 1.0, initialValue = gone.d) {
        gone = it.toInt()
        draw()
    }
    checkbox("nobody says which", !told) {
        told = !it
        draw()
    }
}
draw()
