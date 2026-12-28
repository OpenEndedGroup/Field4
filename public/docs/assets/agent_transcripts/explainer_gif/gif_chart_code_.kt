val w = 320
val h = 180
val cloud =
    smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b ->
        a + 0.4f * b - 0.7f
    }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c =
            mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) +
                vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }

// Eight frames, 320 × 180. Quality is measured after a small blur, as an eye a little way off would see it.
val frames = 8 { lanterns(it / 30.0) }
val soft = frames.map { it.gaussianBlur(1.0) }

fun measured(colors: Int, bitPrice: Double): Pair<Double, Double> {
    val gif = frames.toGif(fps = 12.0, colors = colors, bitPrice = bitPrice)
    val quality = frames.indices.map { gif.frame(it).gaussianBlur(1.0).psnr(soft[it]) }.average()
    return gif.bytes.size / 1000.0 / frames.size to quality
}

val fewer = [12, 24, 48, 90, 128, 180, 255].map { measured(it, 0.0) }
val dearer = [0.0, 0.1, 0.3, 1.0, 3.0, 8.0, 20.0, 60.0].map { measured(255, it) }

showChart(
    Chart(title = "size against quality, eight frames", xLabel = "kB a frame", yLabel = "PSNR after blur, dB")
        .line("fewer colours, price 0", fewer.map { it.first }, fewer.map { it.second })
        .points("fewer colours, price 0", fewer.map { it.first }, fewer.map { it.second })
        .line("255 colours, price 0 to 60", dearer.map { it.first }, dearer.map { it.second })
        .points("255 colours, price 0 to 60", dearer.map { it.first }, dearer.map { it.second }),
)
print("fewer colours: " + fewer.joinToString { "${it.first.f1} kB ${it.second.f1} dB" })
print("a dearer bit: " + dearer.joinToString { "${it.first.f1} kB ${it.second.f1} dB" })
