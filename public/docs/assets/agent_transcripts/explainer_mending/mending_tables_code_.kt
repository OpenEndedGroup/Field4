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
val H = 20.6 * cell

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
