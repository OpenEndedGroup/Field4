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
