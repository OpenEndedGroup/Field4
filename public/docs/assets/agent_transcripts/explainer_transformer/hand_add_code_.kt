// An adder with nothing to carry. Each dial knows only a remainder; together they point at one seat of 1001.
var first = 347.0
var second = 486.0
var touched = false
val used = [true, true, true].toMutableList()
var wrap = true

var sliders: List<ControlValueHandle<Double>> = []
controlGroup(columns = 2) {
    sliders = [
        slider("first number", 0.0, 500.0, step = 1.0, initialValue = 347.0) {
            first = it
            touched = true
        },
        slider("second number", 0.0, 500.0, step = 1.0, initialValue = 486.0) {
            second = it
            touched = true
        },
    ]
    checkbox("dial of 7", initialValue = true) { used[0] = it }
    checkbox("dial of 11", initialValue = true) { used[1] = it }
    checkbox("dial of 13", initialValue = true) { used[2] = it }
    checkbox("take off full turns", initialValue = true) { wrap = it }
}
// Setting up a control calls it with the value it had last time. Only what you do from here on counts.
touched = false

val W = 860.0
val H = 470.0
val primes = [7, 11, 13]
val inks = [vec(1.0, 0.42, 0.62, 1.0), vec(1.0, 0.76, 0.32, 1.0), vec(0.38, 0.80, 1.0, 1.0)]
val stage = vec(600, 235)

fun Vec4.faded(a: Double) = vec(x, y, z, a)

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "middle") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = ink.faded(0.0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "alphabetic")
}

fun disc(at: Vec2, r: Double, ink: Vec4) = fline {
    circle(at.x, at.y, r)
    filled = true
    stroked = false
    color = ink
}

fun around(middle: Vec2, r: Double, turn: Double) = middle + vec(sin(2 * PI * turn), -cos(2 * PI * turn)) * r

// Answer n sits on spoke n mod 77 and in row n mod 13. No two of the 1001 answers share a seat.
fun seat(n: Int) = around(stage, 78 + 11.2 * (n % 13), (n % 77) / 77.0)

// Two hands end to end. When they go past the top they climb onto a second turn.
fun hand(middle: Vec2, from: Double, to: Double, ink: Vec4, wide: Double) = fline {
    for (k in 0..40) {
        val turn = from + (to - from) * k / 40
        around(middle, 34 + 9 * turn, turn).let { if (k == 0) moveTo(it) else lineTo(it) }
    }
    color = ink
    thickness = wide
}

fun picture(a: Int, b: Int): List<FLine> {
    val drawn: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            stroked = false
            color = vec(0.035, 0.04, 0.085, 1.0)
        },
    ]
    val on = primes.indices.filter { used[it] }
    if (on.isEmpty()) return drawn + words("no dials, no answer", W / 2, H / 2, 24.0, vec(1, 1, 1, 0.7))
    val chances = Circuits.adding(on.map { primes[it] }, wrap).predict([a, Circuits.PLUS, b, Circuits.EQUALS]).last()
    val said = chances.indices.maxBy { chances[it] }
    fun fits(n: Int) = chances[n] > chances[said] / 2

    for ((d, p) in primes.withIndex()) {
        val middle = vec(100, 88 + 147 * d)
        val live = used[d]
        val ink = inks[d].faded(if (live) 1.0 else 0.18)
        val sum = a % p + b % p
        for (k in 0 until p) {
            val here = live && k == sum % p
            drawn +=
                disc(
                    around(middle, 62.0, k / p.toDouble()),
                    if (here) 9.5 else 1.6,
                    if (here) ink else ink.faded(0.6 * ink.w),
                )
            drawn +=
                words(
                    "$k",
                    around(middle, 62.0, k / p.toDouble()).x.d,
                    around(middle, 62.0, k / p.toDouble()).y + if (here) 4.0 else -5.0,
                    if (here) 12.0 else 9.0,
                    if (here) vec(0.04, 0.05, 0.1, 1.0) else vec(1, 1, 1, if (live) 0.5 else 0.15),
                )
        }
        if (live) {
            for ((wide, alpha) in [9.0 to 0.14, 3.0 to 1.0]) {
                drawn += hand(middle, 0.0, (a % p) / p.toDouble(), ink.faded(alpha), wide)
                drawn += hand(middle, (a % p) / p.toDouble(), sum / p.toDouble(), vec(1, 1, 1, 1).faded(alpha), wide)
            }
        }
        drawn += words("$p", middle.x.d, middle.y + 7.0, 21.0, ink)
        // A ribbon from the dial to the stage.
        if (live) {
            drawn += fline {
                moveTo(middle.x + 76, middle.y)
                cubicTo(
                    middle.x + 190,
                    middle.y,
                    stage.x - 330,
                    stage.y + 40 * (d - 1),
                    stage.x - 226,
                    stage.y + 22 * (d - 1),
                )
                color = ink.faded(0.35)
                thickness = 1.4
            }
        }
    }
    // Seats lit by the same dials share a colour, so each such set is drawn as one shape.
    fun lights(n: Int) = on.filter { n % primes[it] == (a + b) % primes[it] }
    fun row(n: Int) = 0.75 + 0.05 * (n % 13)
    val (best, others) = (0..1000).partition { fits(it) }
    for ((agree, seats) in others.groupBy { lights(it) }.toList().sortedBy { it.first.size }) {
        drawn += fline {
            for (n in seats) {
                circle(seat(n).x, seat(n).y, row(n) * if (agree.isEmpty()) 1.5 else 1.9 + 0.9 * agree.size)
            }
            filled = true
            stroked = false
            val mixed = agree.fold(vec(0.0, 0.0, 0.0, 0.0)) { mix, d -> mix + inks[d] } * (1.0 / max(agree.size, 1))
            color =
                if (agree.isEmpty()) vec(0.55, 0.6, 0.9, 0.30)
                else vec(mixed.x, mixed.y, mixed.z, if (agree.size > 1) 1.0 else 0.8)
        }
    }
    for (n in best) {
        for ((grow, alpha) in [4.6 to 0.10, 3.0 to 0.20, 1.7 to 0.9]) {
            drawn += disc(seat(n), 5.2 * grow * chances[n].d.pow(0.25), vec(1, 1, 0.94, alpha))
        }
    }
    val sure = chances[said] > 0.5f
    val right = said == a + b
    val tied = chances.indices.count { fits(it) }
    drawn +=
        words(
            if (sure) "$said" else "?",
            stage.x.d,
            stage.y + 14.0,
            50.0,
            if (sure && !right) vec(1.0, 0.36, 0.45, 1.0) else vec(1, 1, 0.94, 1.0),
        )
    drawn +=
        words(
            if (!sure) "$tied answers fit" else if (right) "the only fit" else "wrong",
            stage.x.d,
            stage.y + 36.0,
            12.0,
            vec(1, 1, 1, 0.6),
        )
    drawn += words("$a", 262.0, 46.0, 28.0, vec(1, 1, 1, 0.95), "end")
    drawn += words("coloured hand", 262.0, 64.0, 11.0, vec(1, 1, 1, 0.5), "end")
    drawn += words("white hand", 288.0, 64.0, 11.0, vec(1, 1, 1, 0.5), "start")
    drawn += words("+ $b", 270.0, 46.0, 28.0, vec(1, 1, 1, 0.95), "start")
    return drawn
}

// Sums to do until you move a slider.
val sums = [[347, 486], [347, 120], [58, 120], [58, 499], [424, 499], [424, 77]]
val began = AnimationClock.nowSeconds()

var a = first
var b = second
var last = ""
var before = began
loop {
    val time = AnimationClock.nowSeconds()
    if (!touched) {
        val (x, y) = sums[((time - began) / 2.5).toInt() % sums.size]
        first = x.d
        second = y.d
        sliders[0].show(first)
        sliders[1].show(second)
    }
    // The numbers run to where the sliders are, so that you can see the dials turn.
    val part = 1 - exp((before - time) * 3)
    before = time
    a = if (abs(first - a) < 0.6) first else a + (first - a) * part
    b = if (abs(second - b) < 0.6) second else b + (second - b) * part
    val now = "${a.roundToInt()} ${b.roundToInt()} $used $wrap"
    if (now != last) {
        last = now
        lines(
            picture(a.roundToInt(), b.roundToInt()),
            channel = "picture",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
        )
    }
}
