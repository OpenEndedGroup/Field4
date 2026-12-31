import afield.audio.engine.WavFloatArrayWriter
import afield.math.coding.*

// Three seconds of a tune, and a scratch across it. Drag the scratch along the top one.
val rate = 22050
val notes = [0, 4, 7, 12, 16, 12, 7, 4, 2, 5, 9, 14, 17, 14, 9, 5, 0, 4, 7, 12, 16, 19, 24, 24]
val tune =
    FloatArray(3 * rate) { i ->
        val t = i / rate.d
        notes.indices
            .sumOf { k ->
                val since = t - k * 0.12
                if (since < 0 || since > 1.2) 0.0
                else
                    0.22 *
                        exp(-5 * since) *
                        sin(2 * PI * 261.6 * 2.0.pow(notes[k] / 12.0) * since) *
                        min(1.0, since * 200)
            }
            .f
    }

// Two bytes a sample, and words of 223 bytes with 32 spares.
val code = ReedSolomon(32)
val count = 2 * tune.size / 223 + 1
val sheet = Interleaved(code, count)

var dealt = true
var at = 0.42
var long = 0.10

// The place on the disc of each byte of each word. Dealt out, neighbours on the disc are in different words.
fun place(word: Int, k: Int) = if (dealt) word + k * count else word * 255 + k

fun play() {
    // Lay the sound along the disc, leaving out the places that are for spares.
    val room = sheet.room
    val inWord = IntArray(sheet.size).also { for (w in 0..<count) for (k in 0..254) it[place(w, k)] = w + k * count }
    val order = inWord.filter { it < room }.toIntArray()
    val samples = ShortArray(tune.size) { (tune[it] * 32767).toInt().coerceIn(-32768, 32767).toShort() }
    val data = ByteArray(room)
    for (i in 0..<2 * tune.size) data[order[i]] = (samples[i / 2].toInt() shr (8 * (i % 2))).toByte()

    val came = sheet.protect(data)
    val from = (at * sheet.size).toInt()
    val holes = BooleanArray(sheet.size)
    for (i in from..<min(sheet.size, from + (long * sheet.size).toInt())) {
        holes[inWord[i]] = true
        came[inWord[i]] = 0
    }
    val mended = sheet.mend(came, holes)

    // Back to samples. A sample with either of its bytes gone is silent.
    fun heard(bytes: ByteArray, gone: BooleanArray) = FloatArray(tune.size) {
        val low = order[2 * it]
        val high = order[2 * it + 1]
        if (gone[low] || gone[high]) Float.NaN
        else ((bytes[high].toInt() shl 8) or (bytes[low].toInt() and 255)) / 32767f
    }
    val before = heard(came, holes)
    val after = heard(mended.bytes, mended.lost)
    draw(before, after, IntArray(count) { w -> (0..254).count { holes[w + it * count] } })
    display("before", wav(before))
    display("after", wav(after))
}
fun wav(samples: FloatArray) =
    WavFloatArrayWriter.encodeMono16(FloatArray(samples.size) { if (samples[it].isNaN()) 0f else samples[it] }, rate)

val W = 760.0
val H = 440.0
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
val cyan = vec(0.4, 0.9, 1.0, 1.0)

fun draw(before: FloatArray, after: FloatArray, holes: IntArray) {
    val out: MutableList<FLine> = [block(0.0, 0.0, W, H, vec(0.04, 0.05, 0.08, 1.0))]
    val wide = W - 32
    fun wave(y: Double, samples: FloatArray) {
        val columns = 364
        for (c in 0..<columns) {
            val part = samples.slice(c * samples.size / columns..<(c + 1) * samples.size / columns)
            val x = 16 + c * wide / columns
            if (part.any { it.isNaN() }) out += block(x, y - 46, 2.05, 92.0, faded(orange, 0.85))
            else
                part.maxOf { abs(it) }.let { out += block(x, y - 1 - 60 * it, 1.4, 2 + 120.0 * it, faded(white, 0.85)) }
        }
    }
    out += words("what is left of it", 16.0, 18.0, 16.0, faded(white, 0.5), "start")
    wave(78.0, before)
    out += words("holes in each of the $count words", 16.0, 156.0, 16.0, faded(white, 0.5), "start")
    val floor = 282.0
    fun up(n: Int) = 100.0 * n / 255
    for ((w, n) in holes.withIndex()) if (n > 0)
        out += block(16 + w * wide / count, floor - up(n), wide / count + 0.1, up(n), if (n > 32) orange else cyan)
    out += block(16.0, floor, wide, 1.0, faded(white, 0.3))
    out += block(16.0, floor - up(32), wide, 1.0, white)
    out += words("the white line is 32, the most a word can stand", W - 16, 156.0, 16.0, faded(white, 0.5), "end")
    out += words("mended", 16.0, 316.0, 16.0, faded(white, 0.5), "start")
    wave(376.0, after)
    lines(
        out,
        channel = "disc",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
        onDrag = {
            at = ((it.x - 16) / wide - long / 2).coerceIn(0.0, 0.95)
            changed = true
        },
    )
}

var changed = true
controlGroup {
    slider("how long a scratch", 0.0, 0.3, initialValue = long) {
        long = it
        changed = true
    }
    checkbox("one word after another, not dealt out", !dealt) {
        dealt = !it
        changed = true
    }
}
loop {
    if (changed) {
        changed = false
        play()
    }
    delay(50)
}
