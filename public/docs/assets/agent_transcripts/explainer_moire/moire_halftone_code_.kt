import afield.media.image.util.PngEncoder

// One picture in four inks. Each ink is a grid of dots, and the grids are turned apart by the angle on the slider.
val w = 560
val h = 480
val spacing = 8.0
var apart = 30.0
var touched = false

// the picture: an orange on a blue cloth.
fun ramp(a: Double, b: Double, x: Double) = ((x - a) / (b - a)).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

// Red, green and blue at a pixel.
fun scene(x: Int, y: Int): Vec3 {
    val dx = (x - 280) / 165.0
    val dy = (y - 230) / 165.0
    val d = hypot(dx, dy)
    val shade = 0.55 * ramp(1.35, 0.3, hypot((x - 325) / 215.0, (y - 385) / 62.0))
    val cloth = vec(0.55, 0.70, 0.84) * (1.0 - shade)
    if (d > 1) return cloth
    val z = sqrt(1 - d * d)
    val light = (-0.5 * dx - 0.6 * dy + 0.62 * z).coerceIn(0.0, 1.0)
    val shine = ramp(0.93, 1.0, light) * 0.6
    val fruit = vec(0.98, 0.60, 0.16) * (0.38 + 0.68 * light)
    return fruit * (1 - shine) + vec(1.0, 0.95, 0.85) * shine
}

// How much of each ink the picture wants: cyan, magenta, yellow, and black for what they share.
val wanted = 4 { FloatArray(w * h) }
for (y in 0 until h) for (x in 0 until w) {
    val c = scene(x, y)
    val need = [1 - c.x, 1 - c.y, 1 - c.z].map { it.coerceIn(0f, 1f) }
    val black = 0.6f * need.min()
    for (k in 0..2) wanted[k][y * w + x] = (need[k] - black) / (1 - black)
    wanted[3][y * w + x] = black
}

// What each ink lets through of red, green and blue.
val inks = [vec(0.0, 0.66, 0.92), vec(0.90, 0.10, 0.52), vec(1.0, 0.90, 0.05), vec(0.10, 0.10, 0.12)]

fun press() {
    // A printer's four angles when `apart` is 30: 15°, 75°, 0° and 45°. All the same when it is 0.
    val angles = [45 - apart, 45 + apart, 45 - 1.5 * apart, 45.0].map { it * PI / 180 }
    val pixels = IntArray(w * h)
    (0 until h).toList().parallelStream().forEach { y ->
        for (x in 0 until w) {
            var r = 0.99
            var g = 0.97
            var b = 0.93
            for (k in 0..3) {
                val c = cos(angles[k])
                val s = sin(angles[k])
                // High in the middle of a dot, low between dots. The more ink is wanted, the lower the level that
                // prints.
                val u = 2 * PI * (x * c + y * s) / spacing
                val v = 2 * PI * (y * c - x * s) / spacing
                val high = 0.5 + 0.25 * (cos(u) + cos(v))
                val dot = ((high - 1 + wanted[k][y * w + x]) * 5 + 0.5).coerceIn(0.0, 1.0)
                r *= 1 - dot * (1 - inks[k].x)
                g *= 1 - dot * (1 - inks[k].y)
                b *= 1 - dot * (1 - inks[k].z)
            }
            pixels[y * w + x] =
                (0xff shl 24) or ((255 * r).toInt() shl 16) or ((255 * g).toInt() shl 8) or (255 * b).toInt()
        }
    }
    display("dots", PngEncoder.encode(pixels, w, h))
}

press()
controlGroup {
    slider("apart", 0.0, 30.0, step = 0.1, initialValue = apart) {
        touched = true
        apart = it
    }
}

var shown = -1.0
val began = AnimationClock.nowSeconds()
loop {
    // Until you touch the slider, the grids open from a few degrees to thirty and close again.
    if (!touched) apart = 17 - 13.0 * cos((AnimationClock.nowSeconds() - began) * 0.4)
    if (apart != shown) press()
    shown = apart
    val blot = 1 / (2 * sin(max(apart, 0.01) * PI / 360))
    markdown("grids", "${apart.f1}° apart: blotches **${if (blot > 99) "over 99" else blot.f1} dots** wide.")
    delay(40)
}
