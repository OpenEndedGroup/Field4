/*
Nine thousand strokes that follow the wind. `lights` are the moon and the stars: the wind circles each of
them, and the paint near them is brighter. Add one, or move one, and run the box.
*/
import afield.graphics.closures.*

// a line `long` by `wide` through `at`, bent like a bow
fun stroke(at: Vec2, angle: Double, long: Double, wide: Double, bend: Double): (GVec2) -> GFloat = { p ->
    val q = rotate(p - at, -angle)
    length(vec(max(abs(q.x) - long / 2, 0), q.y + bend * q.x * q.x)) - wide / 2
}

// streaks along it where the bristles went, and more light on its upper edge
fun bristles(at: Vec2, angle: Double, wide: Double, paint: Vec3, seed: Double): (GVec2) -> GVec3 = { p ->
    val q = rotate(p - at, -angle)
    val hairs = sin(q.y * (19 / wide) + seed) * sin(q.y * (11 / wide) + q.x * 9 + seed * 3)
    paint * (0.95 + 0.17 * hairs + q.y * (0.35 * cos(angle) / wide))
}

class Light(val at: Vec2, val size: Double, val colour: Vec3, val turn: Double)
val lights = [
    Light(vec(1.08, 0.62), 0.22, vec(1.0, 0.55, 0.08), 1.0),
    Light(vec(-1.22, 0.70), 0.12, vec(0.95, 0.68, 0.20), -1.0),
    Light(vec(-0.62, 0.34), 0.09, vec(0.90, 0.80, 0.38), 1.0),
    Light(vec(-0.16, 0.80), 0.09, vec(0.95, 0.66, 0.20), -1.0),
    Light(vec(0.56, 0.20), 0.08, vec(0.85, 0.82, 0.42), -1.0),
]
val swirl = Light(vec(0.22, 0.52), 0.34, vec(0.16, 0.42, 0.55), 1.6)

// which way the wind goes at `at`
fun wind(at: Vec2): Vec2 {
    var x = 1.0
    var y = 0.35 * sin(at.x * 2.6 + 0.5)
    for (l in lights + swirl) {
        val dx = at.x.d - l.at.x
        val dy = at.y.d - l.at.y
        val pull = 5 * l.turn * exp(-(dx * dx + dy * dy) / (l.size * l.size * 1.6))
        x -= dy / l.size * pull
        y += dx / l.size * pull
    }
    return vec(x, y)
}

val midnight = vec(0.006, 0.014, 0.085)
val blue = vec(0.014, 0.065, 0.24)
val teal = vec(0.07, 0.24, 0.34)

fun skyColour(at: Vec2, seed: Double): Vec3 {
    val height = ((at.y + 0.3) / 1.3).coerceIn(0.0, 1.0)
    var c = Vec3(teal).lerp(blue, (height * 1.7).coerceAtMost(1.0).f).lerp(midnight, (height * height * 0.8).f)
    c = c.lerp(teal, (0.45 * seed * seed).f)
    for (l in lights + swirl) {
        val d = at.distance(l.at) / l.size
        // a bright middle, then rings
        val glow = exp(-d * d * 1.6) + 0.45 * exp(-(d - 1.35) * (d - 1.35) * 9)
        c = c.lerp(l.colour, (glow * (0.75 + 0.5 * seed)).coerceIn(0.0, 1.0).f)
    }
    return c
}

val strokes = 9000

drawInto(painting, order = 0) {
    val seconds = renderer.frameCounter / 60.0
    for (i in 0 until strokes) {
        // spread evenly, in no visible order
        val home = vec((i * 0.7548777) % 1.0 * 3.5 - 1.75, (i * 0.5698403) % 1.0 * 1.45 - 0.38)
        val seed = (i * 0.618034) % 1.0
        // each stroke is laid down, drifts with the wind and is painted over
        val age = (seconds * 0.10 + seed) % 1.0
        val way = wind(home)
        val angle = atan2(way.y, way.x).d
        val at = home + vec(cos(angle), sin(angle)) * (0.10 * (age - 0.5))
        val long = 0.085 + 0.05 * seed
        val wide = (0.016 + 0.008 * seed) * sqrt(sin(PI * age))
        val ahead = wind(at + vec(cos(angle), sin(angle)) * (long / 2))
        val bend = -sin(atan2(ahead.y, ahead.x).d - angle) / long
        draw(
            stroke(at, angle, long, wide, bend),
            bristles(at, angle, wide, skyColour(home, seed), seed * 40),
            within = ball(at, long / 2 + wide),
        )
    }
}
