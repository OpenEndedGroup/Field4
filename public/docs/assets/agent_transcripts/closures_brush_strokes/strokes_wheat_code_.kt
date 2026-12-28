/*
Six thousand stalks, the far ones first, so that the near ones cover them. `gust` bends them; make it 0.9
for a storm. One stalk in sixty is a poppy.
*/
import afield.graphics.closures.*

val stalks = 6000
val gust = 0.45
val gold = vec(0.90, 0.52, 0.07)
val pale = vec(1.0, 0.80, 0.34)
val umber = vec(0.30, 0.13, 0.03)
val poppy = vec(0.80, 0.05, 0.02)

// a blade from `foot`, leaning further the higher it goes and narrowing to a point
fun blade(foot: Vec2, tall: Double, wide: Double, lean: Double): (GVec2) -> GFloat = { p ->
    val q = p - foot
    val up = clamp(q.y / tall, 0, 1)
    length(vec(q.x - up * up * (lean * tall), q.y - up * tall)) - (1.05 - up) * (wide / 2)
}
fun straw(foot: Vec2, tall: Double, wide: Double, lean: Double, base: Vec3, tip: Vec3): (GVec2) -> GVec3 = { p ->
    val up = clamp((p.y - foot.y) / tall, 0, 1)
    val across = (p.x - foot.x - up * up * (lean * tall)) / wide
    mix(base, tip, up) * (0.95 + across * 0.5 + 0.12 * sin(across * 17))
}

drawInto(painting, order = 2) {
    val seconds = renderer.frameCounter / 60.0
    for (i in 0 until stalks) {
        val near = (i / stalks.toDouble()).pow(1.3) // more of them far away, where they are small
        val seed = (i * 0.7548777) % 1.0
        val foot = vec((i * 0.618034) % 1.0 * 3.6 - 1.8, -0.24 - 0.98 * near)
        val tall = (0.07 + 0.24 * near) * (0.8 + 0.5 * seed)
        val wide = 0.007 + 0.017 * near
        // the wind crosses the field in waves
        val wave = sin(foot.x * 2.4 + foot.y * 5 - seconds * 1.7) + 0.5 * sin(foot.x * 7 - seconds * 2.9 + seed * 2)
        val lean = gust * (0.5 + 0.45 * wave) + 0.35 * (seed - 0.5)
        val light = 0.35 + 0.5 * near
        val tip = Vec3(gold).lerp(pale, ((0.5 + 0.35 * wave) * seed).coerceIn(0.0, 1.0).f)
        draw(
            blade(foot, tall, wide, lean),
            straw(foot, tall, wide, lean, Vec3(umber) * light.f, Vec3(tip) * light.f),
            within = ball(foot + vec(lean * tall / 2, tall / 2), tall / 2 * sqrt(1 + lean * lean) + wide),
        )
        if ((i * 0.4142136) % 1.0 < 1 / 60.0) {
            val top = foot + vec(lean * tall, tall)
            val round = (0.010 + 0.022 * near) * (0.8 + 0.5 * seed)
            draw(
                { p -> length((p - top) * vec(1, 1.3)) - round },
                { p ->
                    Vec3(poppy) *
                        light.f *
                        (0.25 + 1.1 * smoothstep(0.1, 0.5, length(p - top) / round) + 14 * (p.y - top.y))
                },
                within = ball(top, round),
            )
        }
    }
}
