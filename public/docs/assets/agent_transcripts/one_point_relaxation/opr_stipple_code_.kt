// A shaded sphere on a white floor, as an Img (y grows down); `lift` lightens the whole print.
fun sphere(lift: Double) =
    Img.generate(360, 270) { x, y ->
        val dx = (x - 165) / 105.0
        val dy = (y - 128) / 105.0
        val r2 = dx * dx + dy * dy
        val tone =
            if (r2 < 1.0) 0.1 + 0.9 * max(0.0, -0.45 * dx - 0.55 * dy + 0.7 * sqrt(1.0 - r2))
            else 1.0 - 0.6 * exp(-2.0 * ((x - 210) / 110.0).pow(2) - 2.0 * ((y - 238) / 22.0).pow(2))
        (1.0 - (1.0 - tone) * (1.0 - lift)).toFloat()
    }
val dark = sphere(0.0)
val light = sphere(0.5)

// Lloyd relaxation keeps the count it is told, whatever the picture.
val fixed = dark.stipple(3000, invert = true)
// Repulsion under a spacing field finds the count: 2.5 px apart where it is black, 30 px on white.
val adaptive = dark.stippleAdaptive(hMin = 2.5, hMax = 30.0, invert = true)
val lighter = light.stippleAdaptive(hMin = 2.5, hMax = 30.0, invert = true)

showImg(stipplesToImg(fixed, 360, 270), channel = "stipple(3000)")
showImg(stipplesToImg(adaptive, 360, 270), channel = "adaptive: ${adaptive.size} dots")
showImg(stipplesToImg(lighter, 360, 270), channel = "lighter print: ${lighter.size} dots")

// Try this: `lloyd = 10` polishes the adaptive dots with Stippler, keeping their count.
