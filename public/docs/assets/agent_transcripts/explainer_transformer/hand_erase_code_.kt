// A Float keeps 24 binary digits in a row. Slide them up to make room for a huge number, and the small one falls off.
var held = 37.625
var power = 124.0
var touched = false

var powerSlider: ControlValueHandle<Double>? = null
controlGroup {
    slider("number", 0.0, 63.0, step = 0.125, initialValue = held) { held = it }
    powerSlider = slider("power of two", 0.0, 127.0, step = 1.0, initialValue = power) {
        power = it
        touched = true
    }
}
// Setting up a control calls it with the value it had last time. Only what you do from here on counts.
touched = false

val W = 860.0
val H = 450.0
val gold = vec(1.0, 0.80, 0.36, 1.0)
val mint = vec(0.36, 0.95, 0.82, 1.0)
val coral = vec(1.0, 0.36, 0.45, 1.0)

fun Vec4.faded(a: Double) = vec(x, y, z, a)

fun words(s: String, x: Double, y: Double, size: Double, ink: Vec4, anchor: String = "middle") = fline {
    moveTo(x, y)
    lineTo(x + 0.1, y)
    color = ink.faded(0.0)
    caption = LineCaption(s, x, y, size = size, color = ink, anchor = anchor, baseline = "alphabetic")
}

// A rectangle with round corners.
fun pill(r: Rect, round: Double, ink: Vec4, full: Boolean = true) = fline {
    val k = min(round, min(r.w, r.h) / 2)
    val c = k * 0.45
    val (right, low) = r.x + r.w to r.y + r.h
    moveTo(r.x + k, r.y)
    lineTo(right - k, r.y)
    cubicTo(right - c, r.y, right, r.y + c, right, r.y + k)
    lineTo(right, low - k)
    cubicTo(right, low - c, right - c, low, right - k, low)
    lineTo(r.x + k, low)
    cubicTo(r.x + c, low, r.x, low - c, r.x, low - k)
    lineTo(r.x, r.y + k)
    cubicTo(r.x, r.y + c, r.x + c, r.y, r.x + k, r.y)
    close()
    filled = full
    stroked = !full
    thickness = 1.4
    color = ink
}

fun disc(x: Double, y: Double, r: Double, ink: Vec4, full: Boolean = true) = fline {
    circle(x, y, r)
    filled = full
    stroked = !full
    thickness = 1.2
    color = ink
}

// Above, every binary place from 2^127 to 2^-6, to scale. Below, the eighteen from 2^11 to 2^-6, close up.
fun far(place: Double) = 832 - (place + 6) * 6.06
fun near(place: Double) = 818 - (place + 6) * 44.8

fun digit(x: Double, place: Int) = floor(x / 2.0.pow(place)).mod(2.0) == 1.0

fun picture(at: Double): List<FLine> {
    val drawn: MutableList<FLine> = [
        fline {
            rect(0, 0, W, H)
            filled = true
            stroked = false
            color = vec(0.035, 0.04, 0.085, 1.0)
        },
    ]
    val cells = Circuits.erasing(held.toFloat(), power.toInt()).streams([0]).map { it[0][1] }
    val lowest = at - 23.5 // half a place below the last digit the huge number can hold
    fun kept(place: Double) = place > lowest

    // The window of 24 digits, on both rulers.
    val frame = Rect(far(at + 0.5), 62.0, far(at - 23.5) - far(at + 0.5), 30.0)
    drawn += pill(frame, 8.0, gold.faded(0.12), true)
    drawn += pill(frame, 8.0, gold.faded(0.9), false)
    drawn +=
        words(
            "2^${power.toInt()} and the 23 places below it",
            (frame.x + frame.w / 2).coerceIn(150.0, 700.0),
            46.0,
            13.0,
            gold,
        )
    for (place in 127 downTo -6) {
        val on = place == power.toInt() && abs(at - power) < 0.5
        val small = held > 0 && digit(held, place)
        val ink = if (on) gold else if (small) (if (kept(place.d)) mint else coral) else vec(1, 1, 1, 0.22)
        drawn += disc(far(place.d), 77.0, if (on || small) 2.7 else 1.2, ink)
        if (place % 16 == 0) drawn += words("2^$place", far(place.d), 112.0, 10.0, vec(1, 1, 1, 0.45))
    }
    // The lower ruler opens out of the end of the upper one, like the beam of a lamp.
    drawn += fline {
        moveTo(far(11.5), 88)
        lineTo(far(-6.5), 88)
        lineTo(near(-6.5), 196)
        lineTo(near(11.5), 196)
        close()
        filled = true
        stroked = false
        color = vec(0.5, 0.6, 1.0, 0.055)
    }
    val edge = near(lowest)
    if (edge > near(11.5)) {
        val left = near(min(at, 11.0) + 0.5)
        val shelf = Rect(left, 202.0, min(edge, near(-6.5)) - left, 56.0)
        drawn += pill(shelf, 14.0, gold.faded(0.10), true)
        drawn += pill(shelf, 14.0, gold.faded(0.55), false)
    }
    for (place in 11 downTo -6) {
        val one = digit(held, place)
        // How far past the edge the window's end has gone decides how far the digit has fallen.
        val fall = ((lowest - place) / 3).coerceIn(0.0, 1.0).let { it * it }
        val y = 230 + 118 * fall
        val ink = if (kept(place.d)) mint else coral.faded(1 - 0.5 * fall)
        if (one)
            for ((grow, alpha) in [1.7 to 0.10, 1.35 to 0.16, 1.0 to 1.0]) drawn +=
                disc(near(place.d), y, 14 * grow, ink.faded(alpha * ink.w))
        else drawn += disc(near(place.d), 230.0, 4.0, vec(1, 1, 1, 0.28))
        if (one) drawn += words("1", near(place.d), y + 6, 17.0, vec(0.04, 0.05, 0.1, 1.0))
        val worth = if (place >= 0) "${1 shl place}" else "1/${1 shl -place}"
        drawn += words(worth, near(place.d), 182.0, 11.0, vec(1, 1, 1, 0.5))
    }
    fun plain(x: Float) = if (abs(x) < 1e6) x.toString().removeSuffix(".0") else "2^${power.toInt()}"
    val steps = [
        plain(cells[0]) to "in the cell",
        plain(cells[1]) to "add 2^${power.toInt()}",
        plain(cells[2]) to "take it away",
    ]
    steps.forEachIndexed { k, (number, what) ->
        val ink = if (k == 1) gold else if (k == 2 && cells[2] != cells[0]) coral else mint
        drawn += words(number, 170.0 + 260 * k, 412.0, 34.0, ink)
        drawn += words(what, 170.0 + 260 * k, 434.0, 12.0, vec(1, 1, 1, 0.6))
        if (k < 2) drawn += words("→", 300.0 + 260 * k, 410.0, 22.0, vec(1, 1, 1, 0.4))
    }
    return drawn
}

val began = AnimationClock.nowSeconds()
var at = 0.0
var last = ""
loop {
    // Until you move it, the huge number climbs to 2^124 and comes back, slowly where digits are falling.
    if (!touched) {
        val time = (AnimationClock.nowSeconds() - began) % 17
        at = when {
            time < 7 -> 17.6 + time * 2
            time < 9.5 -> 31.6 + (time - 7) * 36.96
            time < 11 -> 124.0
            time < 13.5 -> 124 - (time - 11) * 36.96
            else -> 31.6 - (time - 13.5) * 4
        }
        power = floor(at + 0.5)
        powerSlider?.show(power)
    } else at += (power - at) * 0.08
    if (abs(power - at) < 0.02) at = power
    val now = "$at $held"
    if (now != last) {
        last = now
        lines(
            picture(at),
            channel = "picture",
            w = W,
            h = H,
            framing = LinesFraming.fixed(0.0, 0.0, W, H),
            sizePanel = true,
        )
    }
}
