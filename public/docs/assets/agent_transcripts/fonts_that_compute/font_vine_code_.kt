val stem = vec(0.25, 0.55, 0.32, 1.0)
val green = vec(0.45, 0.75, 0.35, 1.0)
val red = vec(0.86, 0.24, 0.30, 1.0)
val gold = vec(0.98, 0.75, 0.25, 1.0)

fun leaf(x: Double, y: Double, angle: Double, length: Double) = fline {
    moveTo(0, 0)
    cubicTo(length * 0.25, -length * 0.42, length * 0.75, -length * 0.3, length, 0)
    cubicTo(length * 0.7, length * 0.22, length * 0.3, length * 0.2, 0, 0)
    color = green
}.transform { p -> vec(x + p.x * cos(angle) - p.y * sin(angle), y + p.x * sin(angle) + p.y * cos(angle), 0) }

// Every piece enters and leaves at the same height with the same slope, so any two of them join.
fun wave(side: Int) = fline {
    moveTo(0, -300)
    cubicTo(110, -300 - side * 230, 290, -300 - side * 230, 400, -300)
    color = stem
    thickness = 38.0
}

val vine = makeFont("Vine", colour = true) {
    val key = glyph('~', [wave(1)], advance = 400)
    val root = glyph(
        "root",
        [
            fline {
                moveTo(210, -330)
                cubicTo(130, -400, 60, -250, 170, -200)
                cubicTo(330, -140, 420, -420, 220, -480)
                cubicTo(20, -520, -60, -180, 130, -90)
                cubicTo(270, -30, 340, -175, 400, -300)
                color = stem
                thickness = 38.0
            },
        ],
        advance = 400,
    )
    val over =
        glyph("over", [wave(1), leaf(200.0, -480.0, -2.2, 260.0), leaf(215.0, -470.0, -0.75, 300.0)], advance = 400)
    val under =
        glyph("under", [wave(-1), leaf(200.0, -120.0, 2.2, 260.0), leaf(215.0, -130.0, 0.75, 300.0)], advance = 400)
    fun bloom(side: Int) = [
        fline {
            moveTo(0, -300)
            cubicTo(90, -300 - side * 190, 180, -300 - side * 160, 330, -300)
            color = stem
            thickness = 38.0
        },
    ] +
            List(8) { leaf(400.0, -300.0, it * PI / 4, 250.0).copy { color = red } } +
            textCircle(85, vec(400, -300)).copy { color = gold }
    val bloomOver = glyph("bloomOver", bloom(1), advance = 700)
    val bloomUnder = glyph("bloomUnder", bloom(-1), advance = 700)

    step("grow") {
        val rising = root or under
        key becomes over after rising before key
        key becomes under after over before key
        key becomes bloomOver after rising
        key becomes bloomUnder after over
        key becomes root before key
    }
}
showFigure(typeTester(vine to "~~~~~~~~\n~~~~\n~~", size = 72), channel = "type here", width = 900, height = 355)
