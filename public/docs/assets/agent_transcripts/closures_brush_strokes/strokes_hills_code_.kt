/*
Three ridges, the furthest first. Nothing here moves, so `still = true` draws them once: after that they cost
no time on the CPU until the box is run again.
*/
import afield.graphics.closures.*

fun stroke(at: Vec2, angle: Double, long: Double, wide: Double): (GVec2) -> GFloat = { p ->
    val q = rotate(p - at, -angle)
    length(vec(max(abs(q.x) - long / 2, 0), q.y)) - wide / 2
}
fun bristles(at: Vec2, angle: Double, wide: Double, paint: Vec3, seed: Double): (GVec2) -> GVec3 = { p ->
    val q = rotate(p - at, -angle)
    paint * (0.95 + 0.17 * sin(q.y * (19 / wide) + seed) + q.y * (0.35 * cos(angle) / wide))
}

fun ridge(k: Int, x: Double) = 0.02 - 0.11 * k + 0.07 * sin(x * (1.7 + k) + k * 2.1) + 0.03 * sin(x * 5.3 + k)
val paints = [vec(0.035, 0.10, 0.20), vec(0.016, 0.06, 0.11), vec(0.010, 0.04, 0.045)]

drawInto(painting, order = 1, still = true) {
    for (k in 0 until 3) for (i in 0 until 900) {
        val x = (i * 0.618034) % 1.0 * 3.5 - 1.75
        val seed = (i * 0.7548777) % 1.0
        val at = vec(x, ridge(k, x) - 0.012 - 0.34 * i / 900)
        val angle = atan2(ridge(k, x + 0.01) - ridge(k, x - 0.01), 0.02) + 0.3 * (seed - 0.5)
        val paint = Vec3(paints[k]) * (0.75 + 0.6 * seed * seed).f
        draw(stroke(at, angle, 0.10, 0.02), bristles(at, angle, 0.02, paint, seed * 40), within = ball(at, 0.07))
    }
}
