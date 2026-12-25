/* Leaves behind the flower: long petals of our own, with veins. */
import afield.graphics.closures.*

fun leaf(angle: Double, length: Double, width: Double): (GVec2) -> GFloat = { p ->
    val q = rotate(p, -angle)
    val along = saturate(q.x / length)
    // half as wide as sin(pi t) says, narrowing to a point; 0.7 keeps the distance an underestimate
    (abs(q.y) - sin(along * PI) * (width / 2)) * 0.7 + max(q.x - length, 0) + max(-q.x, 0)
}

fun veined(angle: Double, colour: Vec3): (GVec2) -> GVec3 = { p ->
    val q = rotate(p, -angle)
    val veins = smoothstep(0.35, 0.5, abs(fract((q.x - abs(q.y) * 1.2) * 14) - 0.5))
    val spine = exp(-abs(q.y) * 160)
    colour * (0.75 + 0.35 * veins + 0.9 * spine)
}

drawInto(garden, order = 0) {
    val seconds = renderer.frameCounter / 60.0
    for (i in 0 until 9) {
        val angle = i * 2 * PI / 9 + 0.2 + 0.03 * sin(seconds + i)
        val length = 0.86 + 0.07 * sin(i * 2.4)
        val green = vec(0.02, 0.13 + 0.04 * (i % 3), 0.07)
        draw(leaf(angle, length, 0.26), veined(angle, green), within = ball(vec(0, 0), length))
    }
}
