// Ten digits and two signs, each drawn as one or two strokes.
fun pen(draw: FLine.() -> Unit) = fline(draw).also { it.thickness = 64.0 }
fun loop(y: Double, rx: Double, ry: Double) = textCircle(1).transform { p -> vec(250 + p.x * rx, y + p.y * ry, 0) }
fun six() = pen {
    moveTo(350, -665)
    cubicTo(200, -560, 80, -380, 80, -220)
    cubicTo(80, 28, 420, 28, 420, -220)
    cubicTo(420, -460, 130, -470, 85, -250)
}
val strokes: List<FLine> = [
    loop(-350.0, 170.0, 315.0),
    pen {
        moveTo(130, -560)
        lineTo(280, -665)
        lineTo(280, -35)
    },
    pen {
        moveTo(90, -500)
        cubicTo(90, -725, 410, -725, 410, -500)
        cubicTo(410, -330, 120, -200, 85, -35)
        lineTo(420, -35)
    },
    pen {
        moveTo(95, -665)
        lineTo(395, -665)
        lineTo(235, -410)
        cubicTo(480, -410, 480, -35, 235, -35)
        cubicTo(150, -35, 100, -75, 80, -130)
    },
    pen {
        moveTo(340, -35)
        lineTo(340, -665)
        lineTo(65, -205)
        lineTo(440, -205)
    },
    pen {
        moveTo(390, -665)
        lineTo(130, -665)
        lineTo(110, -375)
        cubicTo(200, -460, 420, -430, 420, -230)
        cubicTo(420, 25, 130, 10, 80, -115)
    },
    six(),
    pen {
        moveTo(75, -665)
        lineTo(420, -665)
        cubicTo(300, -480, 215, -280, 195, -35)
    },
    loop(-510.0, 140.0, 155.0).also { it.nodes += loop(-195.0, 170.0, 160.0).nodes },
    six().transform { p -> vec(500 - p.x, -700 - p.y, 0) },
].map { line -> line.copy { thickness = 64.0 } }

val places = 3
val sum = makeFont("Sum") {
    val digit = glyphs('0'..'9', advance = 540) { strokes[it - '0'] }
    val plus = glyph('+', advance = 560) {
        moveTo(90, -300)
        lineTo(470, -300)
        moveTo(280, -490)
        lineTo(280, -110)
        thickness = 64.0
    }
    val equals = glyph('=', advance = 560) {
        moveTo(90, -390)
        lineTo(470, -390)
        moveTo(90, -210)
        lineTo(470, -210)
        thickness = 64.0
    }

    val slot = blank("slot")
    val pad = blank("pad")
    val total =
        glyphs("sum", 19) { typeface("SansSerif", 600).layout("$it").toFLine(filled = true, stroked = false) }
    val done = digit.again("done")
    val carry = digit.again("carry")
    val hidden = blank("hidden")

    step("make room for the answer") {
        // Leave a first number that is too long alone. It would give a wrong answer.
        for (n in 0..places) leave(equals) after digit * (places + 1) + plus + digit * n
        for (n in 1..places) equals becomes equals + slot * (places + 1) after digit + plus + digit * n
    }
    step("line up the columns") {
        for (n in 1 until places) plus becomes plus + pad * (places - n) before digit * n + equals + slot
    }
    step("copy the second number") {
        slot becomes total[0] after equals
        for (place in 0 until places) {
            val between = (digit or pad) * place + equals + total * (places - place)
            for (n in digit.indices) slot becomes total[n] after digit[n] + between
            slot becomes total[0] after pad + between
        }
    }
    step("add the first number") {
        for (place in 0 until places) for (n in 1..9) {
            total[0..9] becomes
                total[n..n + 9] after
                digit[n] + digit * place + plus + (digit or pad) * places + equals + total * (places - place)
        }
    }
    step("carry, from the right", fromEnd = true) {
        val result = done or carry
        total[0..18] becomes result[1..19] before carry
        total becomes result[0..18]
    }
    step("drop the leading zeros") {
        done[0] becomes hidden after (equals or hidden) before (done or carry)
    }
}
showFigure(typeTester(sum to "27+58=\n999+1=\n0+0="), channel = "type here", width = 900, height = 330)
showTrace(sum.trace("27+58="))
