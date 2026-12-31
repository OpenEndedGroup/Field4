# Field Document: explainer_mending

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 14 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. times

<!-- field-box id="mending_times" index="0" -->

```edn [field-box id="mending_times" role="properties"]
{"id" "mending_times" "index" 0 "name" "times" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "times" "_tombstone" false "frame" #afield/rect [2960.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mending_times_code_.kt" "lines" 48 "characters" 1819 "sha256" "78fecbb8f8125628d0102c508762ace208f93f134464a33e80fdd11f71208d34"}]}
```

```kotlin [field-property box="mending_times" name="code" path="mending_times_code_.kt"]
import afield.math.coding.*

// Multiply every byte of a photograph by the same number, and then divide it again.
val photo = imgFromFile("public/docs/assets/madp_tetra/tabby_cat.jpg")
val bytes = ByteArray(photo.data.size) { (photo.data[it] * 255).roundToInt().toByte() }

var by = 87
var ordinary = false

fun ByteArray.each(change: (Int) -> Int): ByteArray {
    val table = ByteArray(256) { change(it).toByte() }
    return ByteArray(size) { table[this[it].toInt() and 255] }
}

// A control can move while the last picture is still being drawn. They take turns, so the newest is the one that stays.
fun draw() = synchronized(photo) {
    val times: ByteArray
    val back: ByteArray
    if (ordinary) {
        times = bytes.each { it * by % 256 }
        // Several bytes can give the same answer. Which one was it? Take the first that fits.
        back = times.each { answer -> (0..255).firstOrNull { it * by % 256 == answer } ?: 0 }
    } else {
        times = bytes.each { GF256.times(it, by) }
        back = times.each { GF256.over(it, by) }
    }
    fun seen(b: ByteArray) = bytesToImg(b, photo.width * 3, look = ByteLook.RGB)
    showImgGrid("× $by" to seen(times), "÷ $by" to seen(back), channel = "photograph", columns = 2, cellSide = 512)
    val wrong = back.indices.count { back[it] != bytes[it] }
    markdown(
        "back",
        if (wrong == 0) "Every one of the ${"%,d".format(bytes.size)} bytes is back."
        else "**${"%,d".format(wrong)}** of the ${"%,d".format(bytes.size)} bytes came back wrong.",
    )
}

controlGroup {
    slider("times", 1.0, 255.0, step = 1.0, initialValue = by.d) {
        by = it.toInt()
        draw()
    }
    checkbox("the ordinary way, and start again at 256", ordinary) {
        ordinary = it
        draw()
    }
}
draw()
displayOpen("photograph")
```

## 2. tables

<!-- field-box id="mending_tables" index="1" -->

```edn [field-box id="mending_tables" role="properties"]
{"id" "mending_tables" "index" 1 "name" "tables" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "tables" "_tombstone" false "frame" #afield/rect [80.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mending_tables_code_.kt" "lines" 111 "characters" 3669 "sha256" "852a2a053663fadb77152cd6fa1a6122b0deefeb966d4f8428d9e0774cf73ca5"}]}
```

```kotlin [field-property box="mending_tables" name="code" path="mending_tables_code_.kt"]
import afield.math.coding.*

// The whole times table of a world with sixteen numbers in it. Press a square to see its sum, and its row.
var multiply = true
var ordinary = false
var row = 6
var column = 7

fun answer(a: Int, b: Int) = when {
    ordinary && multiply -> a * b % 16
    ordinary -> (a + b) % 16
    multiply -> GF16.times(a, b)
    else -> GF16.plus(a, b)
}

val cell = 34.0
val W = 17 * cell + 12
val H = 700.0

fun ink(v: Int) = if (v == 0) vec(0.13, 0.14, 0.18, 1.0) else okhsl(0.02 + v / 17.0, 0.75, 0.55)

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

fun draw() {
    val white = vec(1, 1, 1, 1)
    val out: MutableList<FLine> = [block(0.0, 0.0, W, H, vec(0.04, 0.05, 0.08, 1.0))]
    val sign = if (multiply) "×" else "+"
    out += words(sign, cell / 2 + 6, cell / 2 + 6, 20.0, white)
    for (i in 0..15) {
        out += words("$i", (i + 1.5) * cell + 6, cell / 2 + 6, 15.0, faded(white, if (i == column) 1.0 else 0.5))
        out += words("$i", cell / 2 + 6, (i + 1.5) * cell + 6, 15.0, faded(white, if (i == row) 1.0 else 0.5))
        for (j in 0..15) {
            val v = answer(i, j)
            val lit = i == row
            val x = (j + 1) * cell + 6
            val y = (i + 1) * cell + 6
            out += block(x + 1, y + 1, cell - 2, cell - 2, if (lit) ink(v) else faded(ink(v), 0.62))
            out += words("$v", x + cell / 2, y + cell / 2, 15.0, faded(white, if (lit) 1.0 else 0.8))
        }
    }
    out += fline {
        rect((column + 1) * cell + 6, (row + 1) * cell + 6, cell, cell)
        color = white
        thickness = 3.0
    }
    // The row again, put in order: which answers turn up in it, and which never do.
    val found = (0..15).map { answer(row, it) }.toSet()
    val top = 18.3 * cell
    out += words("the answers in row $row", cell + 8, 17.75 * cell, 15.0, faded(white, 0.6), "start")
    for (v in 0..15) {
        val x = (v + 1) * cell + 6
        if (v in found) {
            out += block(x + 1, top, cell - 2, cell - 2, ink(v))
            out += words("$v", x + cell / 2, top + cell / 2, 15.0, white)
        } else
            out += fline {
                rect(x + 4, top + 3, cell - 8, cell - 8)
                color = faded(white, 0.25)
            }
    }
    out += words("$row $sign $column = ${answer(row, column)}", cell + 8, 19.95 * cell, 22.0, white, "start")
    val said = if (found.size == 16) "each number once" else "only ${found.size} of the 16"
    out +=
        words(
            said,
            W - 8,
            19.95 * cell,
            17.0,
            if (found.size == 16) faded(white, 0.6) else vec(1.0, 0.6, 0.25, 1.0),
            "end",
        )
    lines(
        out,
        channel = "table",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
        onDrag = {
            column = ((it.x - 6) / cell - 1).toInt().coerceIn(0, 15)
            row = ((it.y - 6) / cell - 1).toInt().coerceIn(0, 15)
            draw()
        },
    )
}

controlGroup {
    checkbox("multiply", multiply) {
        multiply = it
        draw()
    }
    checkbox("the ordinary way, and start again at 16", ordinary) {
        ordinary = it
        draw()
    }
}
draw()
```

## 3. scribble

<!-- field-box id="mending_scribble" index="2" -->

```edn [field-box id="mending_scribble" role="properties"]
{"id" "mending_scribble" "index" 2 "name" "scribble" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "scribble" "_tombstone" false "frame" #afield/rect [1040.0 2480.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mending_scribble_code_.kt" "lines" 188 "characters" 6511 "sha256" "339da8379ec55266b14d1909cb9711209dd5d9b47fc6e17a4e45457adb66dc3d"}]}
```

```kotlin [field-property box="mending_scribble" name="code" path="mending_scribble_code_.kt"]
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
```

## 4. drawn

<!-- field-box id="mending_drawn" index="3" -->

```edn [field-box id="mending_drawn" role="properties"]
{"id" "mending_drawn" "index" 3 "name" "drawn" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "drawn" "_tombstone" false "frame" #afield/rect [4080.0 1280.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mending_drawn_code_.kt" "lines" 68 "characters" 2784 "sha256" "3fb521660d0c3f1c07adf9b7d910bc38524070f1b1af54c35591f20175a0994f"}]}
```

```kotlin [field-property box="mending_drawn" name="code" path="mending_drawn_code_.kt"]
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
```

## 5. letters

<!-- field-box id="mending_letters" index="4" -->

```edn [field-box id="mending_letters" role="properties"]
{"id" "mending_letters" "index" 4 "name" "letters" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "letters" "_tombstone" false "frame" #afield/rect [2000.0 1280.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mending_letters_code_.kt" "lines" 128 "characters" 4476 "sha256" "b5bfe4e27563d2d5e0918fd5ff0a9dcf32828faf3054e41cf52ed9bb5361f928"}]}
```

```kotlin [field-property box="mending_letters" name="code" path="mending_letters_code_.kt"]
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
```

## 6. deck

<!-- field-box id="mending_deck" index="5" -->

```edn [field-box id="mending_deck" role="properties"]
{"id" "mending_deck" "index" 5 "name" "deck" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "deck" "_tombstone" false "frame" #afield/rect [4080.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mending_deck_code_.kt" "lines" 307 "characters" 16323 "sha256" "36a6905cc3eb2b51ee65304af5ee8fd4e4ec1b1c1cdad811910360b919bf07e2"}]}
```

```kotlin [field-property box="mending_deck" name="code" path="mending_deck_code_.kt"]
import kotlinx.html.*

presentation(title = "Pictures that mend themselves") {
    step("Pictures that mend themselves", id = "opening") {
        audience {
            figureBeside("scribble", "scribble") {
                +"""
                    # Pictures that mend themselves

                    Somebody is scribbling on a photograph. The one below is worked out from what is left of it.

                    It isn't a guess, and nothing is being painted in. Every byte comes back **as it was**, until too much
                    is covered.

                    All it takes is a strip of spares down the side, and a new way to add and multiply.""".md
            }
        }
        control("scribble", "columns of spares", 5.0)
        control("scribble", "brush", 14.0)
        markdownNote(
            "Say nothing for a few seconds and let it run: it goes too far by itself, and starts again. Then ask what the noise down the right side is for. Every figure in this talk is live. [[next]]",
        )
    }

    section("A small world of numbers") {
        step("Sixteen numbers", id = "tables") {
            audience {
                figureBeside("tables", "table") {
                    +"""
                        ## Sixteen numbers

                        A computer keeps numbers in boxes of a fixed size. What if there were only sixteen of them, and
                        you could still add, take away, multiply **and divide**?

                        Here is the times table. Pick any row but the first: every number is in it, once.

                        So every multiplication can be undone. 6 × 7 is 1, which makes 7 the same thing as *one sixth*.""".md
                }
            }
            control("tables", "multiply", true)
            control("tables", "the ordinary way, and start again at 16", false)
            cue("The ordinary way") { control("tables", "the ordinary way, and start again at 16", true) }
            cue("Back again") { control("tables", "the ordinary way, and start again at 16", false) }
            cue("Adding") { control("tables", "multiply", false) }
            markdownNote(
                "Press squares and read a few aloud. Next shows ordinary multiplication, like a clock with sixteen hours: in row 6 whole colours are missing, and 6 times 8 is nothing at all, so there is no dividing by 6. Next goes back, and next again shows adding: every number added to itself is 0. [[back]] [[next]]",
            )
        }
        step("Two hundred and fifty-six", id = "quilt") {
            audience {
                figureBeside("quilt", "quilt") {
                    +"""
                        ## A byte is a number too

                        The same thing works with 256 numbers, and 256 is how many a **byte** can be. A pixel is three of
                        them.

                        Every sum, and every product, one dot each.

                        To add, compare the two bytes bit by bit, and write 1 where they differ. To double, move the bits
                        up one place. If one falls off the end, change four of the others.""".md
                }
            }
            control("quilt", "which field", 1.0)
            cue("Another recipe") { control("quilt", "which field", 9.0, glideMs = 2500) }
            markdownNote(
                "The left one is only adding. The black diagonal is every byte added to itself. The right one looks like cloth, but after the first row, which is all 0, no row has the same number twice. Which bits change when one falls off is a choice: there are sixteen that work with doubling, and next goes through some. We use the first. [[back]] [[next]]",
            )
        }
        step("Round and round", id = "wheel") {
            audience {
                figureBeside("wheel", "circle") {
                    +"""
                        ## Keep doubling

                        Start at 1 and keep multiplying by 2. You visit every byte there is, except 0, and after **255**
                        steps you are home.

                        That is how the code multiplies. It looks up how many steps each byte is from 1, and adds the
                        steps.

                        Not every number gets about so well. Some go round in a small circle and never see the rest.""".md
                }
            }
            control("wheel", "multiply by", 2.0)
            control("wheel", "put the bytes in the order that 2 visits them", false)
            cue("In that order") { control("wheel", "put the bytes in the order that 2 visits them", true) }
            cue("Times 3") { control("wheel", "multiply by", 3.0) }
            cue("A small circle") { control("wheel", "multiply by", 10.0) }
            markdownNote(
                "Next puts the bytes round the circle in the order that 2 visits them, and the tangle becomes a ring. Then 3, which is home again after 51 steps, and 10, which takes five. Drag the slider and look for shorter ones: 214 takes three. [[back]] [[next]]",
            )
        }
        step("A photograph times a number", id = "times") {
            audience {
                figureBeside("times", "photograph") {
                    +"""
                        ## A photograph times 87

                        Multiply every byte of a photograph by 87. You wouldn't know there had been a cat.

                        Divide by 87, and here it is again. Not nearly: every one of half a million bytes.

                        Ordinary multiplication can't promise that. By 88, two different bytes can give the same
                        answer, and then nobody can say which it was.""".md
                }
            }
            control("times", "times", 87.0)
            control("times", "the ordinary way, and start again at 256", false)
            cue("Times 88") { control("times", "times", 88.0) }
            cue("The ordinary way") { control("times", "the ordinary way, and start again at 256", true) }
            markdownNote(
                "Drag the slider while they watch the right hand picture: it never moves. Next is 88. Next again multiplies by 88 in the ordinary way and starts again at 256, and dividing cannot bring back the cat. Any even number does that; the odd ones do come back. [[back]] [[next]]",
            )
        }
    }

    section("Spares") {
        step("Noticing", id = "checksum") {
            audience {
                figureBeside("checksum", "bits") {
                    +"""
                        ## First, notice

                        Before you can mend anything you have to know that it broke. So send something extra.

                        You could send **the sum** of the letters. Swap two letters and it's the same.

                        Or read the whole message as one long number, divide, and send **the remainder**. Zip files and
                        PNGs do that. It takes no carries, as our adding did.

                        It says that something is wrong. It can't say what.""".md
                }
            }
            markdownNote(
                "The cat has already been turned round, and the sum has not noticed. Press squares to flip bits. Go to the box for Swap Two Letters, or flip the same bit up in one letter and down in another: the sum sees nothing. The remainder is CRC-32. [[back]] [[next]]",
            )
        }
        step("A curve remembers", id = "curve") {
            audience {
                figureBeside("curve", "curve") {
                    +"""
                        ## A curve remembers

                        Two points settle a line. Four settle a curve with two bends in it.

                        So take four numbers you care about (white), draw the curve through them, and read off three
                        **spares** (blue).

                        Now lose any three of the seven. The four that are left draw the same curve, and the lost ones are
                        still on it.

                        Lose a fourth, and it could be any of these.""".md
                }
            }
            markdownNote(
                "Click points to lose them and click again to bring them back. Lose the white ones: it does not matter which. Drag a white one to change the message, and the spares move with it. This is the whole idea. The rest is doing it with bytes. [[back]] [[next]]",
            )
        }
        step("The same with letters", id = "letters") {
            audience {
                +"## The same, with letters".md
                figure("letters", "letters", height = 690)
                +"""
                    A real curve has awkward heights, like 7.25, and they soon get enormous. In the world of bytes every height is
                    a byte. And you only needed adding, taking away, multiplying and dividing to draw it.""".md
            }
            control("letters", "spares", 6.0)
            cue("More spares") { control("letters", "spares", 12.0) }
            markdownNote(
                "Drag across the top row to lose letters. Bring some back, lose some spares instead: any six. Lose a seventh and it stops. Next doubles the spares. Irving Reed and Gustave Solomon published this in 1960, in five pages. [[back]] [[next]]",
            )
        }
        step("Nobody says which", id = "lies") {
            audience {
                +"## If nobody says which".md
                figure("lies", "lies", height = 690)
                +"""
                    A smudge you can see. A *wrong* letter you can't. Finding out where it is costs a spare, and putting it right costs
                    another, so four spares find two mistakes. Past that it usually gives up. Lie well, and it's sure of the
                    wrong thing.""".md
            }
            control("lies", "spares", 4.0)
            markdownNote(
                "Press letters to spoil them. One, two, and then a third. The button Lie Well, in the box, spoils three things on purpose so that another sentence is nearer: it mends the cat into a cot. Two spares with two mistakes are nearly always fooled; with 32 spares and one mistake too many, not once in 5,000 tries. [[back]] [[next]]",
            )
        }
    }

    section("A whole picture") {
        step("Deal it out", id = "scratch") {
            audience {
                figureBeside("scratch", "disc") {
                    +"""
                        ## Deal it out

                        A scratch isn't spread about. It takes everything in one place.

                        So deal the bytes out like cards, one to each word in turn. Now the scratch takes a few from **every**
                        word, and each can spare them.

                        This is why a compact disc plays on through a scratch along its track of up to two and a half
                        millimetres.""".md
                }
            }
            control("scratch", "one word after another, not dealt out", false)
            control("scratch", "how long a scratch", 0.1)
            cue("Not dealt out") { control("scratch", "one word after another, not dealt out", true) }
            cue("Dealt, but too long") {
                control("scratch", "one word after another, not dealt out", false)
                control("scratch", "how long a scratch", 0.15)
            }
            markdownNote(
                "Drag the scratch along the tune. Next stops dealing: the same scratch kills the words it falls on. Next deals again and makes the scratch longer than the spares: now all of them go at once. The box has players for before and after, if you want to hear it. [[back]] [[next]]",
            )
        }
        step("Scribble", id = "scribble") {
            audience {
                figureBeside("scribble", "scribble") {
                    +"""
                        ## Now scribble

                        The strip on the right is spares. The picture is dealt out into 2,880 words, and each has a byte in every
                        tile.

                        The little map is the word you have hurt most.

                        **Take the mouse.** Cover the cat. Cover the spares instead. How much can you take?""".md
                }
            }
            control("scribble", "columns of spares", 5.0)
            control("scribble", "brush", 14.0)
            cue("One column of spares") { control("scribble", "columns of spares", 1.0) }
            cue("A thick brush") {
                control("scribble", "columns of spares", 5.0)
                control("scribble", "brush", 30.0)
            }
            markdownNote(
                "Give somebody the mouse. Watch the orange number come up to the blue one. The first words go at the brush's edges, as pepper; then all of it goes. Wipe It Clean is in the box. Next leaves one column of spares, so 15, and one stroke across half the picture is too much. A solid block is the kindest scribble; stripes one tile apart are the cruellest. [[back]] [[next]]",
            )
        }
        step("The edge", id = "cliff") {
            audience {
                figureBeside("cliff", "cliff") {
                    +"""
                        ## There is no nearly

                        Seventy-five tiles gone, out of 255. Seventy-five spares. **Perfect.**

                        One more.

                        And if nobody says which tiles are wrong, 37 is the most it can find.""".md
                }
            }
            control("cliff", "nobody says which", false)
            control("cliff", "tiles gone", 75.0)
            cue("One more") { control("cliff", "tiles gone", 76.0) }
            cue("37 tiles, and nobody says which") {
                control("cliff", "tiles gone", 37.0)
                control("cliff", "nobody says which", true)
            }
            cue("And one more") { control("cliff", "tiles gone", 38.0) }
            markdownNote(
                "Wait before you press next. Count it down if you like. Then the same again with noise in place of holes: nothing tells it which tiles are noise, and it finds all 37. And one more. About one word in seven still mends at 38: noise is right by luck once in 256, so those words have only 37 mistakes. [[back]] [[next]]",
            )
        }
        step("On every wall", id = "qr") {
            audience {
                figureBeside("qr", "code") {
                    +"""
                        ## On every wall

                        You have pointed a phone at one of these. The same arithmetic is in it, with the same 256 numbers.

                        Nearly two thirds of this one is spare. The cat is simply **damage**, and it still says where to
                        go.

                        Try it. Then draw on it until your phone gives up.""".md
                }
            }
            markdownNote(
                "Get phones out. Each colour is one byte. The bars count the wrong bytes in each block. A stroke through a corner square or along a dotted line stops a phone sooner than the bars say, because the phone needs those to find the squares at all. [[back]] [[next]]",
            )
        }
    }

    step("Where it came from", id = "end") {
        audience {
            +"""
                ## Where it came from

                Irving Reed and Gustave Solomon worked at Lincoln Laboratory. *Polynomial Codes over Certain Finite Fields* is five
                pages long, from June 1960. Their way of mending was to try every set of points and let them **vote**.

                Évariste Galois, whose name these fields carry, was twenty when he died.

                Read: *Learn You Galois Fields for Great Good*, at **xorvoid.com**, which set this talk off. It builds all of
                this from nothing.

                What would you scratch, if you knew it would come back?""".md
            p(classes = "muted") {
                +"Photograph: Young tabby cat keeping watch, W.carter, Wikimedia Commons, CC0. Words and figures made in Field."
            }
        }
        markdownNote("The end. The page of the same name has the code of every figure. [[back]] [[finish]]")
    }
}.present()
```

## 7. scratch

<!-- field-box id="mending_scratch" index="6" -->

```edn [field-box id="mending_scratch" role="properties"]
{"id" "mending_scratch" "index" 6 "name" "scratch" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "scratch" "_tombstone" false "frame" #afield/rect [80.0 2480.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mending_scratch_code_.kt" "lines" 146 "characters" 5425 "sha256" "97487b0e791757e422ca4d11d724ac4f103cb262a5877e712b0434bed8eab9b7"}]}
```

```kotlin [field-property box="mending_scratch" name="code" path="mending_scratch_code_.kt"]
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
```

## 8. qr

<!-- field-box id="mending_qr" index="7" -->

```edn [field-box id="mending_qr" role="properties"]
{"id" "mending_qr" "index" 7 "name" "qr" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "qr" "_tombstone" false "frame" #afield/rect [2960.0 2480.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mending_qr_code_.kt" "lines" 172 "characters" 6003 "sha256" "57752f066aaac246c296001afa6a773339c3b57c14d408a68fcf038ca5d33d13"}]}
```

```kotlin [field-property box="mending_qr" name="code" path="mending_qr_code_.kt"]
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
```

## 9. wheel

<!-- field-box id="mending_wheel" index="8" -->

```edn [field-box id="mending_wheel" role="properties"]
{"id" "mending_wheel" "index" 8 "name" "wheel" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "wheel" "_tombstone" false "frame" #afield/rect [2000.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mending_wheel_code_.kt" "lines" 103 "characters" 3620 "sha256" "c3233e7fb966410e72032e674f512b667e1fdd63a5892493eb19a2920d3212a0"}]}
```

```kotlin [field-property box="mending_wheel" name="code" path="mending_wheel_code_.kt"]
import afield.math.coding.*

// Start at 1 and keep multiplying by the same byte. Where do you go, and when are you back?
var by = 2
var arranged = false
var walk = GF256.powersOf(by)
var began = AnimationClock.nowSeconds()
var turned = -10.0 // when the dots were last told to move
var touched = false

controlGroup {
    slider("multiply by", 2.0, 255.0, step = 1.0, initialValue = 2.0) {
        by = it.toInt()
        walk = GF256.powersOf(by)
        began = AnimationClock.nowSeconds()
        touched = true
    }
    checkbox("put the bytes in the order that 2 visits them", arranged) {
        if (it != arranged) turned = AnimationClock.nowSeconds()
        arranged = it
        touched = true
    }
}
// Setting up a control calls it once. Only what you do from here on counts.
touched = false
val tour = [2, 3, 7, 29, 98, 10, 14, 214]

val W = 720.0
val R = 320.0
fun ink(v: Int) = okhsl(v / 256.0, 0.85, 0.62)

// A byte's place on the circle: counting round from the top, or by which power of 2 it is.
fun place(v: Int, mixed: Double): Vec2 {
    val counted = (v - 1) / 255.0
    val visited = GF256.log(v) / 255.0
    val turn = (counted + (visited - counted) * mixed) * 2 * PI - PI / 2
    return vec(W / 2 + R * cos(turn), W / 2 + R * sin(turn))
}

fun picture(steps: Double, mixed: Double): List<FLine> {
    val out: MutableList<FLine> = [
        fline {
            rect(0, 0, W, W)
            filled = true
            color = vec(0.04, 0.05, 0.08, 1.0)
        },
    ]
    val whole = steps.toInt()
    fun chord(k: Int, much: Double) = fline {
        val a = place(walk[k], mixed)
        val b = place(walk[(k + 1) % walk.size], mixed)
        moveTo(a)
        lineTo(a + (b - a) * much.f)
        val c = ink(walk[k])
        color = vec(c.x, c.y, c.z, if (walk.size > 60) 0.55 else 0.9)
        thickness = if (walk.size > 60) 1.1 else 2.4
    }
    for (k in 0 until min(whole, walk.size)) out += chord(k, 1.0)
    if (whole < walk.size) out += chord(whole, steps - whole)
    val reached = walk.take(whole + 1).toSet()
    for (v in 1..255) out += fline {
        val p = place(v, mixed)
        circle(p.x, p.y, if (v in reached) 3.6 else 2.0)
        filled = true
        stroked = false
        color = if (v in reached) ink(v) else vec(1, 1, 1, 0.3)
    }
    return out
}

var drawn = Triple(0, -1.0, -1.0)
loop {
    val now = AnimationClock.nowSeconds()
    val long = min(9.0, 1.5 + walk.size * 0.06)
    // Until you choose, it goes from one byte to the next by itself.
    if (!touched && now - began > long + 2.5) {
        by = tour[(tour.indexOf(by) + 1) % tour.size]
        walk = GF256.powersOf(by)
        began = now
    }
    val steps = min(walk.size.d, walk.size * (now - began) / long)
    val slide = ((now - turned) / 2.0).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }
    val mixed = if (arranged) slide else 1 - slide
    if (Triple(by, steps, mixed) != drawn) {
        if (by != drawn.first)
            markdown(
                "walk",
                "1, ${walk.drop(1).take(9).joinToString()}${if (walk.size > 10) " …" else ""} and " +
                    if (walk.size == 255) "after **255** steps back to 1. It has been everywhere."
                    else "after **${walk.size}** steps back to 1. The other ${255 - walk.size} bytes never saw it.",
            )
        drawn = Triple(by, steps, mixed)
        lines(
            picture(steps, mixed),
            channel = "circle",
            w = W,
            h = W,
            framing = LinesFraming.fixed(0.0, 0.0, W, W),
            sizePanel = true,
        )
    }
    delay(50)
}
```

## 10. curve

<!-- field-box id="mending_curve" index="9" -->

### Narrative

From `code`

Four points settle a cubic. Three more on the same curve are spare. Click a point to lose it; drag a white one to
change it.

```edn [field-box id="mending_curve" role="properties"]
{"id" "mending_curve" "index" 9 "name" "curve" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "curve" "_tombstone" false "frame" #afield/rect [1040.0 1280.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mending_curve_code_.kt" "lines" 115 "characters" 4162 "sha256" "09b196edb50477d108b9928ab7e50ba883c3682d13d8950a2be4d72d6a685bf3"}]}
```

```kotlin [field-property box="mending_curve" name="code" path="mending_curve_code_.kt"]
// Four points settle a cubic. Three more on the same curve are spare. Click a point to lose it; drag a white one to
// change it.
val places = [1.0, 3.0, 5.0, 7.0]
val message = mutableMapOf(1.0 to 3.0, 3.0 to 7.0, 5.0 to 2.0, 7.0 to 6.0)
val lost = mutableSetOf(3.0, 4.0)

// The height at x of the one curve through these points with no more bends than it needs.
fun through(points: Map<Double, Double>, x: Double) =
    points.entries.sumOf { (xi, yi) -> points.keys.filter { it != xi }.fold(yi) { t, xj -> t * (x - xj) / (xi - xj) } }

val W = 760.0
val H = 460.0
fun px(x: Double) = 50 + (x - 0.5) * 94
fun py(y: Double) = H - 60 - y * 38

val cyan = vec(0.4, 0.9, 1.0, 1.0)
val orange = vec(1.0, 0.6, 0.2, 1.0)
fun faded(c: Vec4, a: Double) = vec(c.x, c.y, c.z, a)

fun curve(points: Map<Double, Double>, ink: Vec4, wide: Double) = polylineFrom(
    (0..200).map { vec(px(0.5 + it * 0.035), py(through(points, 0.5 + it * 0.035)).coerceIn(-60.0, H + 60)) },
).apply {
    color = ink
    thickness = wide
}

fun draw() {
    val all = places.associateWith { message.getValue(it) } + [2.0, 4.0, 6.0].associateWith { through(message, it) }
    val left = all.filterKeys { it !in lost }
    val out: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            color = vec(0.04, 0.05, 0.08, 1.0)
        },
    ]
    for (x in 1..7) out += seg(vec(px(x.d), 10), vec(px(x.d), H - 34)).apply { color = vec(1, 1, 1, 0.07) }
    if (left.size >= 4) out += curve(left.entries.take(4).associate { it.key to it.value }, cyan, 2.5)
    else {
        // Too few to settle it: every one of these goes through all the points that are left.
        val free = lost.sorted().take(4 - left.size)
        for (k in 0..40) {
            val guess = free.withIndex().associate { (i, x) -> x to 5 + 4.5 * sin(k * 0.153 * (i + 1) + i * 2) }
            out += curve(left + guess, faded(orange, 0.35), 1.2)
        }
    }
    for ((x, y) in all) out += fline {
        circle(px(x), py(y), 11.0)
        val mine = if (x in message) vec(1, 1, 1, 1) else cyan
        filled = x !in lost
        // A lost point is drawn only when the others say where it was.
        color = if (x !in lost) mine else if (left.size >= 4) faded(mine, 0.8) else vec(0, 0, 0, 0)
        thickness = 2.0
    }
    for (x in 1..7) out += fline {
        moveTo(px(x.d), H - 16)
        lineTo(px(x.d) + 0.1, H - 16)
        color = vec(0, 0, 0, 0)
        val name = if (x.d in lost && left.size < 4) "?" else all.getValue(x.d).f1
        caption = LineCaption(
            name,
            px(x.d),
            H - 16,
            size = 18.0,
            color = vec(1, 1, 1, if (x.d in lost) 1.0 else 0.6),
            anchor = "middle",
            baseline = "middle",
        )
    }
    lines(
        out,
        channel = "curve",
        w = W,
        h = H,
        framing = LinesFraming.fixed(0.0, 0.0, W, H),
        sizePanel = true,
        onDrag = ::touch,
    )
    markdown(
        "left",
        if (left.size >= 4)
            "**${left.size}** points left. Any four of them draw the same curve, so the rest are still there to be read off it."
        else
            "**${left.size}** ${if (left.size == 1) "point" else "points"} left. All of these curves go through what is left. The message could be anything.",
    )
}

var held: Double? = null
var from = vec(0, 0)
var moved = false
fun touch(e: LinesDragEvent) {
    val here = vec(e.x, e.y)
    when (e.phase) {
        LinesDragEvent.Phase.START -> {
            held = (1..7).map { it.d }.minBy { abs(px(it) - e.x) }
            from = here
            moved = false
        }
        LinesDragEvent.Phase.MOVE -> {
            val x = held ?: return
            if ((here - from).length() > 5 && x in message) {
                moved = true
                message[x] = ((H - 60 - e.y) / 38).coerceIn(0.0, 10.0)
                lost -= x
                draw()
            }
        }
        LinesDragEvent.Phase.END -> {
            val x = held ?: return
            if (!moved) if (x in lost) lost -= x else lost += x
            draw()
        }
    }
}
draw()
```

## 11. quilt

<!-- field-box id="mending_quilt" index="10" -->

```edn [field-box id="mending_quilt" role="properties"]
{"id" "mending_quilt" "index" 10 "name" "quilt" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "quilt" "_tombstone" false "frame" #afield/rect [1040.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mending_quilt_code_.kt" "lines" 33 "characters" 1164 "sha256" "ad4b8c9fdf44fa97c70ac000ceae7d6e5c7d711d9bd464e88899a9aba026aabc"}]}
```

```kotlin [field-property box="mending_quilt" name="code" path="mending_quilt_code_.kt"]
import afield.math.coding.*

// Every sum and every product of two bytes, one pixel each. The colour is the answer.
val made =
    [0x11D, 0x12B, 0x12D, 0x14D, 0x15F, 0x163, 0x165, 0x169, 0x171, 0x187, 0x18D, 0x1A9, 0x1C3, 0x1CF, 0x1E7, 0x1F5]

fun ink(v: Int) = if (v == 0) vec(0.02, 0.02, 0.05, 1.0) else okhsl(0.62 + v / 256.0, 0.85, 0.30 + 0.45 * v / 256)
val inks = (0..255).map { ink(it) }

fun picture(answer: (Int, Int) -> Int): Img {
    val out = Img(256, 256, 3, FloatArray(256 * 256 * 3))
    for (a in 0..255) for (b in 0..255) {
        val c = inks[answer(a, b)]
        out.data[(a * 256 + b) * 3] = c.x
        out.data[(a * 256 + b) * 3 + 1] = c.y
        out.data[(a * 256 + b) * 3 + 2] = c.z
    }
    return out
}

fun draw(which: Int) {
    val field = GaloisField(8, polynomial = made[which])
    showImgGrid(
        "a + b" to picture { a, b -> field.plus(a, b) },
        "a × b" to picture { a, b -> field.times(a, b) },
        channel = "quilt",
        columns = 2,
        cellSide = 512,
    )
}
controlGroup { slider("which field", 1.0, 16.0, step = 1.0, initialValue = 1.0) { draw(it.toInt() - 1) } }
draw(0)
displayOpen("quilt")
```

## 12. lies

<!-- field-box id="mending_lies" index="11" -->

```edn [field-box id="mending_lies" role="properties"]
{"id" "mending_lies" "index" 11 "name" "lies" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "lies" "_tombstone" false "frame" #afield/rect [2960.0 1280.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mending_lies_code_.kt" "lines" 148 "characters" 5445 "sha256" "e6782467959006f3dbd2b26f5eaf5e7fe17dc945c8504e80f8d605b45f0808ca"}]}
```

```kotlin [field-property box="mending_lies" name="code" path="mending_lies_code_.kt"]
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
```

## 13. checksum

<!-- field-box id="mending_checksum" index="12" -->

```edn [field-box id="mending_checksum" role="properties"]
{"id" "mending_checksum" "index" 12 "name" "checksum" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "checksum" "_tombstone" false "frame" #afield/rect [80.0 1280.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mending_checksum_code_.kt" "lines" 113 "characters" 3696 "sha256" "e7c247f5cd118fff3846f407559b150cf0a7df39c1ab19b6e158c8476b47a7af"}]}
```

```kotlin [field-property box="mending_checksum" name="code" path="mending_checksum_code_.kt"]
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
```

## 14. cliff

<!-- field-box id="mending_cliff" index="13" -->

```edn [field-box id="mending_cliff" role="properties"]
{"id" "mending_cliff" "index" 13 "name" "cliff" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "cliff" "_tombstone" false "frame" #afield/rect [2000.0 2480.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "mending_cliff_code_.kt" "lines" 88 "characters" 3302 "sha256" "1742340e251256cd51ae3e3b2e6592f7fb963c82b59645b26c69cceb8205e21e"}]}
```

```kotlin [field-property box="mending_cliff" name="code" path="mending_cliff_code_.kt"]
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
```

