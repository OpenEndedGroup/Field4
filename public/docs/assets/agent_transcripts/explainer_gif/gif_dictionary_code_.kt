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

// One lantern, 32 × 24 pixels in eight colours, coded without any dithering.
val small = lanterns(0.23).crop(119, 20, 96, 72).resize(32, 24).toGif(colors = 8, bitPrice = 0.0, dither = 0.0)
val picture = small.frames[0]
val codes = picture.stream.codes
val firstEntry = 8 + 2 // three-bit pixels take codes 0 to 7, then come "clear" and "end"

fun colour(rgb: Int, alpha: Double = 1.0) =
    vec((rgb shr 16) / 255.0, ((rgb shr 8) and 255) / 255.0, (rgb and 255) / 255.0, alpha)

fun square(x: Double, y: Double, side: Double, paint: Vec4) = fline {
    rect(x, y, side, side)
    filled = true
    stroked = false
    color = paint
}

// A run of pixels as a pen stroke through their middles, starting again on each new row.
fun thread(from: Int, count: Int, ink: Vec4, wide: Double) = fline {
    for (p in from until from + count) {
        val x = p % picture.width * 14 + 7.0
        val y = p / picture.width * 14 + 7.0
        if (p == from || p % picture.width == 0) moveTo(x - 3, y)
        lineTo(x + 3, y)
    }
    thickness = wide
    color = ink
}

fun draw(count: Int) {
    val drawn = mutableListOf<FLine>()
    val done = codes[count - 1].start + codes[count - 1].length
    picture.indices.forEachIndexed { p, index ->
        drawn +=
            square(
                p % picture.width * 14.0,
                p / picture.width * 14.0,
                13.4,
                colour(picture.palette[index], if (p < done) 1.0 else 0.22),
            )
    }
    // Every code so far, and the string each one added: its own pixels and the next.
    codes.take(count).forEachIndexed { k, code ->
        drawn += thread(code.start, code.length, vec(1, 1, 1, 0.55), 2.0)
        val row = k % 48
        val x = 470.0 + k / 48 * 94
        for (i in 0..code.length) picture.indices.getOrNull(code.start + i)?.let {
            drawn += square(x + i * 5, row * 7.0, 4.6, colour(picture.palette[it]))
        }
    }
    // The newest code, and where its string was first seen.
    val now = codes[count - 1]
    drawn += thread(now.start, now.length, vec(0.2, 0.95, 1.0, 1.0), 6.0)
    if (now.code >= firstEntry) {
        val k = now.code - firstEntry
        drawn += thread(codes[k].start, now.length, vec(1.0, 0.35, 0.8, 1.0), 6.0)
        drawn += fline {
            rect(470.0 + k / 48 * 94 - 2, k % 48 * 7.0 - 1.5, now.length * 5 + 3.4, 8.6)
            thickness = 1.6
            color = vec(1.0, 0.35, 0.8, 1.0)
        }
    }
    lines(drawn, channel = "picture", w = 860.0, h = 340.0, framing = LinesFraming.fixed(0.0, 0.0, 860.0, 340.0))
    markdown(
        "readout",
        "Code **$count** of ${codes.size}: number ${now.code}, written in ${now.bits} bits, paints **${now.length}** " +
            "pixel${if (now.length == 1) "" else "s"}. So far: $done of ${picture.indices.size} pixels in ${codes.take(count).sumOf { it.bits }} bits.",
    )
}

draw(150)
controlGroup {
    slider("codes written", 1.0, codes.size.toDouble(), step = 1.0, initialValue = 150.0) { draw(it.toInt()) }
}
