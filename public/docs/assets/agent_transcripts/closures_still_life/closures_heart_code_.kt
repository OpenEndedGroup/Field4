/* The dahlia's heart: a spiral of small gold discs. A second shape, and a second function. */
import afield.graphics.closures.*

fun disc(centre: Vec2, radius: Double): (GVec2) -> GFloat = { p -> length(p - centre) - radius }

fun bead(centre: Vec2, radius: Double, colour: Vec3): (GVec2) -> GVec3 = { p ->
    // lit from the upper left
    val light = saturate(0.6 + dot(p - centre, vec(-0.5, 0.7)) / radius)
    colour * (0.25 + 0.9 * light)
}

drawInto(garden, order = 2) {
    for (i in 0 until 40) {
        val angle = i * PI * (3 - sqrt(5.0)) - renderer.frameCounter / 600.0
        val centre = vec(cos(angle), sin(angle)) * (0.017 * sqrt(i + 0.5))
        val radius = 0.013 - 0.0001 * i
        draw(disc(centre, radius), bead(centre, radius, vec(1.0, 0.5, 0.06)), within = ball(centre, radius))
    }
}
