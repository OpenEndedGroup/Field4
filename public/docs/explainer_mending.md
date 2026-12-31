# Pictures that mend themselves

<div data-field-transcript-gallery hidden></div>

Scribble on a photograph, and what you covered comes back: not a guess at it, but every byte as it was. Then you cover a
little too much, and it doesn't. This talk makes the arithmetic that does it, out of sixteen numbers and then out of bytes, and hands you
the pen.

[Open →](offline.html?file=assets/agent_transcripts/explainer_mending/metadata.edn)

Follow the talk figure by figure on this page. Each figure is a box in the document: you'll see its code and what it
draws. **Open →** shows the whole document beside the page; **Open in Field·4** imports a copy you can scribble on. To give the
talk, run its `deck` box in Field's desktop app.
[Live figures beside prose](presentation_studio.md#live-figures-beside-prose) shows how to build a deck like this one.

If you only want to scribble, go [straight there](#now-scribble). If you want spares for something of your own, [that is four
lines](#in-a-box-of-your-own).

## Sixteen numbers

<figure class="field-margin-figure" markdown>
![The slide “Sixteen numbers”: its prose on the left, and on the right a coloured times table of sixteen numbers, with 6 times 7 is 1 picked out.](assets/explainer_mending/slides/tables.png)
</figure>

A computer keeps numbers in boxes of a fixed size. Suppose there were only sixteen of them, 0 to 15. You can still have an
arithmetic in which you add, take away, multiply and divide, and always land on one of the sixteen:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="explainer-mending-tables" screenshot="assets/explainer_mending/tables.png" wait="2" w="860" padding="12" alt="A table of sixteen rows and columns, each number with a colour of its own. Row 6 is lit: 0, 6, 12, 10, 11, 13, 7, 1, 5, 3, 9, 15, 14, 8, 2, 4. Below, the same answers in order are all of the numbers from 0 to 15. It says 6 times 7 is 1, and each number once."}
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

:::fold the picture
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
:::endfold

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

Press any square. Below the table are all the answers in its row, sorted: every number is there, once. So if I tell you I
multiplied something by 6 and got 1, there is only one thing it can have been. You can divide.

Now tick **the ordinary way, and start again at 16**, which is how a clock with sixteen hours would multiply:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" timeout="300" embed=true macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mending_after.yaml" capture-box="mending_tables" name="mending-tables-ordinary" hidden=true screenshot="assets/explainer_mending/tables_ordinary.png" wait="4" w="860" padding="12" alt="The same table by ordinary multiplication, starting again at 16. Row 6 has only even numbers, and several zeros stand in the table away from its edge. The sorted answers have gaps, and it says only 8 of the 16."}
// The box above, one step on: explainer_mending_after.yaml runs a line in it.
```

Half the numbers are missing from row 6, and 6 × 8 is nothing at all. There is no way back from that.

The table that works is a *field*, and the ones with a finite number of members are called Galois fields. In Field they are
[`GF16`](reference/math.md#galoisfield-kt--gf16) and [`GF256`](reference/math.md#galoisfield-kt--gf256):

```diffstatic {data-lang=kotlin}
GF16.times(6, 7) // 1
GF16.over(1, 6) // 7
```

## A byte is a number too

<figure class="field-margin-figure" markdown>
![The slide “A byte is a number too”: its prose on the left, and on the right two square quilts, one of every sum of two bytes and one of every product.](assets/explainer_mending/slides/quilt.png)
</figure>

The same works for 256 numbers, which is how many a byte can be. Here are all the sums and all the products of two bytes, one
pixel each:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="explainer-mending-quilt" screenshot="assets/explainer_mending/quilt.png" wait="2" w="860" padding="12" alt="Two square pictures side by side. The sums make squares within squares, with a black line from corner to corner where a number is added to itself. The products make a fine woven texture, coarser at the top left, with a cross running through its middle."}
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

To add, compare the bits of the two bytes and write a 1 wherever they differ. Nothing is carried, and anything added to itself is 0,
so taking away is the same as adding. To double, move the bits up one place. If a 1 falls off the end, change four of the
others:

```diffstatic {data-lang=kotlin}
fun plus(a: Int, b: Int) = a xor b
fun double(a: Int) = if (a < 128) a shl 1 else (a shl 1) xor 0x11D
```

Every other multiplication is doubling and adding. `0x11D` says which bits change. Sixteen recipes make doubling go everywhere, and
the slider runs through them. This is the first, and it's the one QR codes use.

## Round and round

<figure class="field-margin-figure" markdown>
![The slide “Keep doubling”: its prose on the left, and on the right 255 dots round a circle, joined by coloured lines in the order that doubling visits them.](assets/explainer_mending/slides/wheel.png)
</figure>

Start at 1 and keep doubling. Where do you go?

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="explainer-mending-wheel" video="assets/explainer_mending/wheel.mp4" duration="19" fps="20" restart-target=true w="860" padding="12" alt="A circle of 255 dots. Lines jump from dot to dot, and between them they build a bright curve like the light in the bottom of a cup, until every dot is lit. Then it clears, and a sparser figure is drawn that lights only 51 of the dots."}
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

:::fold the picture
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
:::endfold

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

By 2 you visit every byte except 0, and after 255 steps you are home. By 3 you are home after 51, and the other 204 never saw
you. Slide to 10, which takes five, or 214, which takes three. The arrow keys move a slider by one.

Now tick **put the bytes in the order that 2 visits them**, and doubling is one step round the ring. That is how the code
multiplies: it looks up how many steps each byte is from 1, adds the steps, and looks up where that is.

## A photograph times a number

<figure class="field-margin-figure" markdown>
![The slide “A photograph times 87”: its prose on the left, and on the right a cat turned to coloured noise, and the same cat again.](assets/explainer_mending/slides/times.png)
</figure>

Here is what being able to divide buys you. Multiply every byte of a photograph by 87, and then divide by 87:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="explainer-mending-times" screenshot="assets/explainer_mending/times.png" scale="1.8" wait="3" w="860" padding="12" alt="On the left, a photograph multiplied by 87: coloured noise with a few faint streaks. On the right, the same bytes divided by 87: a tabby cat on a red railing. Below: every one of the 523,776 bytes is back."}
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

It isn't *nearly* the same photograph. Drag **times** and watch the right-hand picture not move. Then tick the box for the ordinary way at 88:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" timeout="300" embed=true macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mending_after.yaml" capture-box="mending_times" name="mending-times-ordinary" hidden=true screenshot="assets/explainer_mending/times_ordinary.png" scale="1.8" wait="4" w="860" padding="12" alt="By ordinary multiplication and starting again at 256, the right-hand picture is almost black, with faint edges where the cat was."}
// The box above, one step on: explainer_mending_after.yaml runs a line in it.
```

Any even number does this. Two different bytes give the same answer, and then nobody can say which it was. (The odd ones come back even the
ordinary way. In our field you never have to ask.)

The file is on the first line, so try it with a photograph of yours.

## First, notice

<figure class="field-margin-figure" markdown>
![The slide “First, notice”: its prose on the left, and on the right the bits of a message with two letters swapped; the sum saw nothing and the remainder caught it.](assets/explainer_mending/slides/checksum.png)
</figure>

Before you can mend anything, you have to know that it broke. So send a little extra with the message, worked out from it:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="explainer-mending-checksum" screenshot="assets/explainer_mending/checksum.png" wait="2" w="860" padding="12" alt="The bits of the words a tac on the rail, in columns of eight squares, with the changed ones orange. Below, the sum was 223 and still is: it saw nothing. The remainder was f52e56a4 and is now e3396673: it caught it."}
import java.util.zip.CRC32

// Two ways to notice that something changed. Press a square to flip that bit.
val sent = "a cat on the rail".toByteArray()
var came = "a tac on the rail".toByteArray()

// Add up the bytes, and keep the last one.
fun sum(b: ByteArray) = b.sumOf { it.toInt() and 255 } % 256

// Divide the whole message, as one long number without carries, and keep what is left over.
fun crc(b: ByteArray) = CRC32().apply { update(b) }.value

:::fold the picture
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
:::endfold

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

The sum of the letters is a check, but turn *cat* into *tac* and it is the same sum. Below it is the *remainder*: read the whole message
as one long number, divide, and keep what is left over. The division takes no carries, like our adding. This one is CRC-32, and every Zip file and
PNG has them in it.

Press squares to flip bits, and try to fool either. The sum is easy: flip a bit up in one letter and the same bit down in another.

Knowing is not mending, though. The remainder says that something is wrong and has no idea what.

## A curve remembers

<figure class="field-margin-figure" markdown>
![The slide “A curve remembers”: its prose on the left, and on the right a curve with two bends through seven dots, some white and some blue.](assets/explainer_mending/slides/curve.png)
</figure>

Two points settle a straight line. Four settle a curve with two bends. So take four numbers you care about, draw the curve through them,
and read off three more places along it. Those are your **spares**:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="explainer-mending-curve" screenshot="assets/explainer_mending/curve.png" wait="2" w="860" padding="12" alt="A blue curve that rises, falls and rises again through seven places. Five have solid dots and two have empty rings on the curve, where the lost points were. Below: 5 points left, any four of them draw the same curve."}
// Four points settle a cubic. Three more on the same curve are spare. Click a point to lose it; drag a white one to
// change it.
val places = [1.0, 3.0, 5.0, 7.0]
val message = mutableMapOf(1.0 to 3.0, 3.0 to 7.0, 5.0 to 2.0, 7.0 to 6.0)
val lost = mutableSetOf(3.0, 4.0)

// The height at x of the one curve through these points with no more bends than it needs.
fun through(points: Map<Double, Double>, x: Double) =
    points.entries.sumOf { (xi, yi) -> points.keys.filter { it != xi }.fold(yi) { t, xj -> t * (x - xj) / (xi - xj) } }

:::fold the picture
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
:::endfold
draw()
```

Click a point to lose it. Lose any three, white or blue: whichever four are left draw the same curve, and the lost ones are still
sitting on it. Drag a white one to change the message, and the spares move to suit.

Lose a fourth, and this happens:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" timeout="300" embed=true macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mending_after.yaml" capture-box="mending_curve" name="mending-curve-fan" hidden=true screenshot="assets/explainer_mending/curve_fan.png" wait="4" w="860" padding="12" alt="Three dots are left. Dozens of orange curves pass through all three and spread apart everywhere else. The lost places have question marks."}
// The box above, one step on: explainer_mending_after.yaml runs a line in it.
```

They all go through the three points that are left. The message could be anything.

### The same with letters

<figure class="field-margin-figure" markdown>
![The slide “The same, with letters”: its prose below, and above that a row of letters with three missing, and the same row with cat put back.](assets/explainer_mending/slides/letters.png)
</figure>

The heights of a real curve are awkward, like 7.25, and they soon get enormous. But look at what `through` does with them: it
adds, takes away, multiplies and divides. We have an arithmetic of bytes that can do all four, and every height in it is a byte:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="explainer-mending-letters" screenshot="assets/explainer_mending/letters.png" wait="2" w="860" padding="12" alt="Two rows of coloured squares. In the upper row, a cat on the rail has question marks where cat should be, and six numbered spares follow it. In the lower row the letters c, a and t are back, brighter than the rest. It says 3 gone, 6 spare: all of it is back."}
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

:::fold the picture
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
:::endfold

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

Drag along the top row to lose letters, or spares. It makes no difference which, only how many. Type a message of your own, and give it
more spares, or fewer.

[`GF256.through`](reference/math.md#galoisfield-kt--galoisfield--through) is the same few lines as the curve's `through` above. This is a **Reed–Solomon
code**, and that is all there is to the idea.

### If nobody says which

<figure class="field-margin-figure" markdown>
![The slide “If nobody says which”: its prose below, and above that the words a cot on the rail, corrected to a cat on the rail.](assets/explainer_mending/slides/lies.png)
</figure>

A smudge is easy to see. A *wrong* letter looks like any other. Can the spares find it?

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="explainer-mending-lies" screenshot="assets/explainer_mending/lies.png" wait="2" w="860" padding="12" alt="The upper row reads a cot on the rail, with the o orange, and four spares after it. The lower row reads a cat on the rail with the a green. It says 1 wrong, and 4 spares find up to 2: put right."}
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

:::fold the picture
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
:::endfold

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

They can. The curve through most of the points misses the wrong ones. It costs one spare to find out where a mistake is and another to put
it right, so four spares mend two mistakes. [`ReedSolomon`](reference/math.md#reedsolomon-kt-reedsolomon) does this without trying every
curve, and takes any mixture:

> twice the mistakes, plus the holes, can be no more than the spares.

Press a third letter, and it usually sees that too much is wrong and gives up. It isn't bound to. **lie well** changes three things so
that another message is nearer than yours, and it mends the *cat* into a *cot* with complete confidence.

How often does that happen by accident? The last button spoils 5,000 long words with one mistake too many. With two spares, nearly all of them come back
as something nobody sent. With four it's about half, with eight about one in thirty, and with 32 it didn't happen once.

## A whole picture

A word can be only 255 bytes long, and a photograph has half a million. So it takes a lot of words, and it matters how you share the
bytes out.

### Deal it out

<figure class="field-margin-figure" markdown>
![The slide “Deal it out”: its prose on the left, and on the right a sound wave with an orange scratch through it, and the same wave mended.](assets/explainer_mending/slides/scratch.png)
</figure>

A scratch takes everything in one place. If a word is a run of neighbours, the scratch takes all of it. So deal the bytes out
like cards, one to each word in turn. Then a scratch takes a few from every word, and each of them can spare a few:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="explainer-mending-scratch" screenshot="assets/explainer_mending/scratch.png" wait="4" w="860" padding="12" alt="The waveform of a tune with a block of orange across it. Below it, a low even blue band just under a white line: every one of the 594 words has lost about the same few bytes. At the bottom, the waveform is whole. Two audio players are below, before and after."}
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

:::fold the picture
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
:::endfold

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

Drag the scratch along the tune, and play the two sounds, which start only when you press them. Then tick **one word after
another, not dealt out**. It's the same scratch, and the same number of spares:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" timeout="300" embed=true macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mending_after.yaml" capture-box="mending_scratch" name="mending-scratch-undealt" hidden=true screenshot="assets/explainer_mending/scratch_undealt.png" wait="4" w="860" padding="12" alt="The same scratch without dealing. The blue band is gone: a tall orange block shows a few dozen words with nearly every byte lost, far above the white line. The mended waveform still has the hole in it."}
// The box above, one step on: explainer_mending_after.yaml runs a line in it.
```

[`Interleaved`](reference/math.md#reedsolomon-kt-interleaved) is the dealer. A compact disc deals its bytes out too, through two of these
codes, and can lose [about two and a half millimetres](https://www.bramjacobse.nl/wordpress/wp-content/uploads/2021/03/PTechReview-40-1982-166.pdf) of its track
without a sound being wrong.

### Now scribble

<figure class="field-margin-figure" markdown>
![The slide “Now scribble”: its prose on the left, and on the right a photograph of a cat with an orange scribble across it, and below it the photograph mended.](assets/explainer_mending/slides/scribble.png)
</figure>

For a picture, cut it into tiles, and give each word one byte from the same place in every tile. Here there are twelve columns of
tiles for the photograph, and five more, on the right, for the spares:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="explainer-mending-scribble" video="assets/explainer_mending/scribble.mp4" duration="15" fps="20" restart-target=true video-width="1360" video-crf="26" w="860" padding="12" alt="An orange line scribbles over a photograph of a cat and the strip of noise beside it. The photograph below stays whole while a count climbs towards 75. Past 75 orange specks appear in it, and soon the whole scribble shows there too. Then it is wiped clean."}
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

:::fold the picture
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
:::endfold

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

Take the pen. The orange number is how many bytes the unluckiest word has lost, and the little map shows which tiles it lost them from. While
that number is no more than 75, **every byte is back**. Past it the first words go, and come through as specks, because the neighbours of a lost pixel are in other
words and those are still fine.

- The spares are only bytes. Scribble on them and it costs the same.
- How you cover it matters more than how much. The kindest scribble is one solid block, since a whole tile costs each word a single byte: you can lose 29% of
  the picture that way and get it all back. Thin stripes one tile apart hit the same few words every time.
- **columns of spares** at 1 leaves you 15. One stroke across half the picture is too much.

All 2,880 words are mended again each time you move the pen.

### There is no nearly

<figure class="field-margin-figure" markdown>
![The slide “There is no nearly”: its prose on the left, and on the right the cat with 75 tiles missing, and below it the whole cat.](assets/explainer_mending/slides/cliff.png)
</figure>

Take away whole tiles and every word loses the same number of bytes. So either all of them can be mended or none can:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="explainer-mending-cliff" screenshot="assets/explainer_mending/cliff.png" scale="2" wait="4" w="860" padding="12" alt="A photograph with 75 of its tiles black, scattered over the cat and over the strip of noise beside it. Below it the photograph is whole. It says 75 tiles gone, it can stand 75, every byte is back."}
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

:::fold the picture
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
:::endfold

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

And one more:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" timeout="300" embed=true macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mending_after.yaml" capture-box="mending_cliff" name="mending-cliff-over" hidden=true screenshot="assets/explainer_mending/cliff_over.png" scale="2" wait="4" w="860" padding="12" alt="76 tiles gone. The lower picture has the same black tiles as the upper one, and it says not one word mends."}
// The box above, one step on: explainer_mending_after.yaml runs a line in it.
```

Tick **nobody says which**, and the missing tiles are filled with noise. Nothing points them out. Now 37 is the most it can find: half as many, as with the
letters. It finds all 37.

At 38 something odd happens: about one word in seven still mends. Noise is right by luck one time in 256, so in those words only 37 of the bytes are wrong.

### On the drawing layer

Field has a [drawing layer](drawing_and_notation.md) over the whole canvas. Put the photograph under it, and any pen stroke is
damage. Press **Alt+D**, take the pencil, and draw across the cat:

```diffstatic {data-lang=kotlin name="explainer-mending-drawn"}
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

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="760x930" screenshot="assets/explainer_mending/drawn.png" macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mending_drawn.yaml" padding="0" wait="0" timeout="300" embed=true hidden=true name="mending-drawn-pen" alt="Two broad pale pencil strokes on Field's canvas cross a photograph of a cat and the noise beside it. Below, a second panel has the cat with no strokes on it, and says the word hit hardest has 49 holes, and 75 spares, and every byte is back."}
// Turn the drawing layer on, choose the pencil at its broadest, draw two strokes with the mouse, and turn the layer off
// again.
fun numbers(js: String) = Regex("-?[0-9.]+").findAll(ui.eval(js).toString()).map { it.value.toDouble() }.toList()
// Open the panels, and look again until the photograph has its full height.
for (i in 1..20) {
    ui.eval(
        "return window.fieldBackdoorPrepareBoxScreenshot({ uid: 'mending_drawn', openOutputs: true, expectOutputs: 'panel' });",
    )
    ui.pause(1500)
    val tall =
        "return Math.min(...[...document.querySelectorAll('.disclosure-content')].slice(0, 2).map(e => e.clientHeight));"
    if (numbers(tall)[0] > 350) break
    if (i == 20) error("the photograph's panel never opened")
}
ui.press("Alt+d")
ui.pause(1500)
ui.press("p")
ui.pause(500)
val widths = numbers(
    "return [...document.querySelectorAll('.excalidraw input[name=\"stroke-width\"]')].map(e => e.parentElement.getBoundingClientRect()).flatMap(r => [r.x + r.width / 2, r.y + r.height / 2]);",
)
ui.clickAt(widths[4], widths[5])
val (x, y) = numbers(
    "const r = document.querySelector('.afield-lines-output-viewport').getBoundingClientRect(); return [r.x, r.y];",
)
fun draw(points: List<Pair<Int, Int>>) {
    ui.moveMouse(x + points[0].first, y + points[0].second)
    ui.mouseDown()
    for ((px, py) in points.drop(1)) ui.moveMouse(x + px, y + py, steps = 14)
    ui.mouseUp()
    ui.pause(500)
}
draw([430 to 40, 60 to 90, 420 to 150, 80 to 210, 440 to 250, 90 to 320])
draw([640 to 60, 520 to 160, 650 to 220, 520 to 320])
ui.press("Alt+d")
ui.pause(2500)
```

[`notation.onChange`](drawing_and_notation.md) runs `mend` each time you finish a stroke, rub one out or undo it. If you
move the box, the strokes stay where they are and the damage moves.

## On every wall

<figure class="field-margin-figure" markdown>
![The slide “On every wall”: its prose on the left, and on the right a colourful QR code with a cat in the middle of it.](assets/explainer_mending/slides/qr.png)
</figure>

You have pointed a phone at one of these. It is a Reed–Solomon word in the same 256 numbers, drawn as squares:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="explainer-mending-qr" screenshot="assets/explainer_mending/qr.png" wait="3" w="860" padding="12" alt="A QR code of coloured squares with the dark head of a cat, with white eyes and whiskers, over its middle. Beside it: it says https://openendedgroup.com, and four rows of eight squares count the wrong bytes in each block, 6, 6, 1 and 3 of the 8 that each can stand."}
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

:::fold a cat to begin with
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
:::endfold

:::fold the picture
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
:::endfold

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

Each colour is one byte. Nearly two thirds of the bytes in this one are spare, so the cat is only damage. OpenCV's QR reader gets past it: it reads
this figure from a screenshot. Try your phone.

Type an address, and scribble on it. The bars count the wrong bytes. The reader here already knows where the squares are; a phone has to find
them, so it gives up sooner if you draw over the three big corners or the dotted lines that join them.

[`QrCode`](reference/math.md#qrcode-kt-qrcode) draws one as an `FLine`, so you can plot it, cut it or knit it:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="mending-qr-line" screenshot="assets/explainer_mending/qr_line.png" wait="2" w="420" padding="12" alt="A plain black and white QR code"}
import afield.math.coding.*

val code = QrCode.of("a cat on the rail", QrLevel.Q)
val paper = fline {
    rect(-24, -24, code.size * 8 + 48, code.size * 8 + 48)
    filled = true
    color = vec(1, 1, 1, 1)
}
lines([paper, code.toFLine(cell = 8.0).apply { color = vec(0, 0, 0, 1) }], w = 280.0, h = 280.0, sizePanel = true)
```

## In a box of your own

Give anything a few spares:

```diffstatic_runner {data-lang=kotlin capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" timeout="300" embed=true name="mending-own" screenshot="assets/explainer_mending/own.png" wait="2" w="560" padding="12" alt="Two lines of text: th* c*t s*t o* t*e *at, and then: the cat sat on the mat"}
import afield.math.coding.*

val code = ReedSolomon(spares = 6)
val sent = code.encode("the cat sat on the mat".toByteArray())

val holes = [2, 5, 9, 13, 16, 19]
for (i in holes) sent[i] = '*'.code.toByte()

val mended = code.mend(sent, holes.toIntArray())
markdown("main", "`${String(sent, 0, 22)}`\n\n`${mended?.let { String(it, 0, 22) } ?: "too much is gone"}`")
```

`mend` gives you `null` when there is too much damage. Leave out `holes` and it looks for the mistakes itself, and mends half as many. For more
than 255 bytes, use [`Interleaved`](reference/math.md#reedsolomon-kt-interleaved): `protect` a `ByteArray`, and `mend` it.

## Where it came from

Irving Reed and Gustave Solomon worked at MIT's Lincoln Laboratory when they wrote
[*Polynomial Codes over Certain Finite Fields*](https://sites.math.rutgers.edu/~zeilberg/akherim/ReedS1960.pdf) (*J. SIAM* 8, June 1960). It is five pages long. They make the
message into a curve, a little differently from here (the letters are the numbers in its formula, not points on it), and send its heights at every
number in the field. Their way to mend it was to take every set of points that settles a curve, and let the sets **vote**.

- [*Learn You Galois Fields for Great Good*](https://xorvoid.com/galois_fields_for_great_good_00.html), at xorvoid.com, set this talk off. It builds
  groups, fields, CRCs and Reed–Solomon codes from nothing, with exercises.
- H. Hoeve, J. Timmermans and L. B. Vries,
  [*Error correction and concealment in the Compact Disc system*](https://www.bramjacobse.nl/wordpress/wp-content/uploads/2021/03/PTechReview-40-1982-166.pdf),
  *Philips Technical Review* 40, 1982, has what a player does when even the spares run out.
- The photograph is [*Young tabby cat keeping watch*](https://commons.wikimedia.org/wiki/File:Young_tabby_cat_keeping_watch.jpg) by W.carter, CC0.

## Where to go next

- [Open the boxes on this page](agent_transcripts.md#explainer_mending) as one document, and scribble.
- [Files as pictures](files_as_pictures.md) breaks files on purpose, with nothing to mend them.
- [A sentence is one number](explainer_dasher.md) does the opposite of spares: it takes out everything that could have been guessed.
- [Where the bytes of a GIF go](explainer_gif.md) follows a picture's bytes through a format that has no spares.
- [Drawing and notation](drawing_and_notation.md) has more to do with pen strokes than mend them.
- Things to try: hide a message in the spares, since a few of them can be wrong; protect a drawing's points in place of its pixels, and rub out half of the
  file; give the face more spares than the background; or make damage the material, and let a dance decide which tiles go.
