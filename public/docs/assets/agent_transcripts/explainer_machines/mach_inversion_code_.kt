import afield.geometry.kinematics.*

// Q goes round the grey circle. P is on the ray from F through Q, placed so that FQ × FP is always k.
val f = vec(120, 190)
val k = 140.0 * 140.0
var centre = vec(255, 190)
var radius = 85.0
var touched = false

fun partner(q: Vec2) = f + (q - f) * (k / (q - f).lengthSquared())
fun onCircle(a: Double) = centre + vec(cos(a), sin(a)) * radius

// The path of P, leaving out what is far off the page.
fun path() = fline {
    var inside = false
    for (i in 0..720) {
        val p = partner(onCircle(2 * PI * (i + 0.5) / 720))
        val now = p.x.isFinite() && abs(p.x) < 900 && abs(p.y) < 900
        if (now) if (inside) lineTo(p) else moveTo(p)
        inside = now
    }
}

fun drag(e: LinesDragEvent) {
    touched = true
    if (e.handle == "centre") centre = vec(e.x, e.y)
    if (e.handle == "size") radius = max(12.0, abs(e.x - centre.x))
    // Close to passing through F, pass through F.
    val toF = centre.distance(f).d
    if (abs(toF - radius) < 5) radius = toF
}

val start = AnimationClock.nowSeconds()
loop {
    val t = AnimationClock.nowSeconds() - start
    // Until you take hold of it, the circle swells until it reaches F, waits there, and shrinks again.
    if (!touched) radius = 85.0 + 50.0 * (0.5 - 0.8 * cos(2 * PI * t / 12)).coerceIn(0.0, 1.0)
    val throughF = abs(radius - centre.distance(f)) < 1e-3
    val q = onCircle(t * 0.9)
    val p = partner(q)
    val grey = vec(0.62, 0.70, 0.80, 1.0)
    val ink = vec(1.0, 0.35, 0.45, 1.0)
    fun dot(at: Vec2, r: Double, c: Vec4, name: String) = fline {
        circle(at.x, at.y, r)
    }
        .apply {
            filled = true
            color = c
            caption = LineCaption(name, at.x + 10.0, at.y - 24.0, size = 18.0, color = vec(1, 1, 1, 1))
        }
    val circle = fline {
        circle(centre.x, centre.y, radius)
    }
        .apply {
            color = grey
            thickness = 3.0
        }
    val ray = fline {
        moveTo(f)
        lineTo(if (p.distance(f) > q.distance(f)) p else q)
    }.apply { color = vec(1.0, 1.0, 1.0, 0.4) }
    val grips =
        [centre, centre + vec(radius, 0)].map { at ->
            fline { circle(at.x, at.y, 6) }
                .apply {
                    color = grey
                    thickness = 1.5
                }
        }
    val dots = [dot(f, 6.0, vec(1, 1, 1, 1), "F"), dot(q, 7.0, vec(0.98, 0.56, 0.24, 1.0), "Q"), dot(p, 7.0, ink, "P")]
    val r = f + (centre - f) * 2.0
    val proof = MutableList(0) { fline {} }
    if (throughF) {
        proof +=
            fline {
                moveTo(f)
                lineTo(r)
                lineTo(q)
            }.apply { color = vec(1.0, 1.0, 1.0, 0.4) }
        proof += dot(r, 4.0, vec(1, 1, 1, 1), "R")
        proof += dot(partner(r), 4.0, vec(1, 1, 1, 1), "M")
    }
    lines(
        [
            path().apply {
                color = ink
                thickness = 3.0
            },
            circle,
            ray,
        ] + proof + grips + dots,
        channel = "inversion",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(85.0, -5.0, 455.0, 390.0),
        sizePanel = true,
        handles = [
            LinesHandle.xy("size", centre.x.d + radius, centre.y.d, priority = 1, radius = 14.0),
            LinesHandle.xy("centre", centre.x.d, centre.y.d, radius = 16.0),
        ],
        onDrag = ::drag,
    )
    markdown(
        "shape",
        if (throughF) "The circle goes **through F**, and P draws a straight line."
        else "The circle misses F, and P draws another circle.",
    )
    delay(16)
}
