/*
A dahlia. Every petal is the same closure with different numbers in it, so all of them share one
function in the shader. Change a number, or add petals, and run the box: nothing is recompiled.
*/
import afield.graphics.closures.*

// a petal from radius `from` to radius `to`, `width` across: what two overlapping discs have in common
fun petal(angle: Double, from: Double, to: Double, width: Double): (GVec2) -> GFloat {
    val half = (to - from) / 2
    val bulge = width / 2
    val radius = (half * half + bulge * bulge) / (2 * bulge)
    return { p ->
        val q = rotate(p, -angle) - vec((from + to) / 2, 0)
        max(length(q - vec(0, radius - bulge)), length(q + vec(0, radius - bulge))) - radius
    }
}

// from `base` near the middle to `tip`, darker along the crease
fun blush(angle: Double, from: Double, to: Double, base: Vec3, tip: Vec3): (GVec2) -> GVec3 = { p ->
    val q = rotate(p, -angle)
    val along = saturate((q.x - from) / (to - from))
    mix(base, tip, along * along) * (1 - 0.35 * exp(-abs(q.y) * 90))
}

val golden = PI * (3 - sqrt(5.0))
val deep = vec(0.20, 0.004, 0.05)
val rose = vec(0.88, 0.10, 0.20)
val cream = vec(1.0, 0.62, 0.42)

drawInto(garden, order = 1) {
    val seconds = renderer.frameCounter / 60.0
    val petals = 144
    // the outermost first, so each petal lies on the one behind it
    for (i in petals downTo 1) {
        val out = sqrt(i / petals.toDouble())
        val angle = i * golden + seconds * 0.03
        val breath = 1 + 0.05 * sin(seconds * 0.8 - out * 4)
        val from = 0.05 * out
        val to = (0.12 + 0.60 * out) * breath
        val shape = petal(angle, from, to, width = 0.05 + 0.13 * out)
        val tip = Vec3(cream).lerp(rose, out.toFloat())
        draw(shape, blush(angle, from, to, deep, tip), within = ball(vec(0, 0), to))
    }
}
