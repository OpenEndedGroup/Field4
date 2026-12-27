import afield.media.image.util.PngEncoder

// A photograph of a screen. The screen is made of red, green and blue stripes, and the camera of square light sensors.
val w = 280
val h = 240
var distance = 1.04 // how many of the screen's pixels fall on one of the camera's
var tilt = 1.0
var soft = 0.0 // how far the lens spreads the light of the stripes, in screen pixels; the scene itself stays sharp
var touched = false

// the picture on the screen.
// The colour of the scene at (x, y), both from -1 to 1: the sun going down behind hills.
val c = FloatArray(3)
fun scene(x: Double, y: Double) {
    fun set(r: Double, g: Double, b: Double) {
        c[0] = r.toFloat()
        c[1] = g.toFloat()
        c[2] = b.toFloat()
    }
    val hill = 0.42 + 0.13 * sin(2.4 * x + 0.6) + 0.05 * sin(5.3 * x)
    val near = 0.70 + 0.10 * sin(1.7 * x + 2.6)
    val high = (y + 1) / 1.5
    set(0.52 + 0.46 * high, 0.60 + 0.16 * high, 0.86 - 0.32 * high)
    // Each of these covers what is behind it, with an edge about one pixel wide.
    fun over(depth: Double, r: Double, g: Double, b: Double) {
        val a = (0.5 + depth * 100).coerceIn(0.0, 1.0)
        set(c[0] + a * (r - c[0]), c[1] + a * (g - c[1]), c[2] + a * (b - c[2]))
    }
    over(0.26 - hypot(x - 0.25, y - 0.02), 1.0, 0.93, 0.66)
    over(y - hill, 0.36, 0.46, 0.50)
    over(y - near, 0.16, 0.30, 0.22)
}

/*
The light of the screen's stripes at t, in screen pixels, each lit from 0 to `on` in every pixel. It is a sum of
waves. A sensor's
width and a blurred lens both flatten the waves, the fine ones most.
*/
fun sinc(x: Double) = sin(PI * x) / (PI * x)
val left = DoubleArray(4)
fun light(t: Double, on: Double): Double {
    var sum = 1.0
    for (n in 1..3) sum += 2 * sinc(n * on) * left[n] * cos(2 * PI * n * (t - on / 2))
    return sum
}

val pixels = IntArray(w * h)
fun photograph() {
    for (n in 1..3) left[n] = sinc(n * 0.85 * distance) * exp(-2 * (PI * n * soft).pow(2))
    val cosine = cos(tilt * PI / 180) * distance
    val sine = sin(tilt * PI / 180) * distance
    for (j in 0 until h) for (i in 0 until w) {
        val x = i - w / 2 + 0.5
        val y = j - h / 2 + 0.5
        // A lens bends straight lines a little, more towards the corners.
        val bulge = 1 + 0.015 * (x * x + y * y) / (w * w / 4)
        val u = (x * cosine - y * sine) * bulge
        val v = (x * sine + y * cosine) * bulge
        scene(u / 140, v / 120)
        val row = light(v, 0.8)
        var argb = 0xff
        for (k in 0..2) {
            // Red fills the first third of each screen pixel, green the second and blue the last.
            val stripe = light(u - k / 3.0, 0.33)
            argb = (argb shl 8) or (255 * (c[k] * row * stripe / 1.25).coerceIn(0.0, 1.0)).toInt()
        }
        pixels[j * w + i] = argb
    }
    // Each sensor is shown as a block of 2 × 2, so the browser adds no pattern of its own.
    val large = IntArray(4 * w * h) { pixels[it / (2 * w) / 2 * w + it % (2 * w) / 2] }
    display("photo", PngEncoder.encode(large, 2 * w, 2 * h))
}

photograph()
controlGroup {
    slider("distance", 0.5, 2.2, step = 0.005, initialValue = distance) {
        touched = true
        distance = it
    }
    slider("tilt", -10.0, 10.0, step = 0.1, initialValue = tilt) {
        touched = true
        tilt = it
    }
    slider("soft focus", 0.0, 1.0, step = 0.01, initialValue = 0.0) {
        touched = true
        soft = it
    }
}

var shown = [0.0]
val began = AnimationClock.nowSeconds()
loop {
    // Until you touch a slider, the camera moves in and out and tips from side to side, as in a hand.
    val t = AnimationClock.nowSeconds() - began
    if (!touched) {
        distance = 1.0 + 0.045 * sin(t * 0.4)
        tilt = 2.0 * sin(t * 0.31)
    }
    val now = [distance, tilt, soft]
    if (now != shown) photograph()
    shown = now
    markdown(
        "sensor",
        "One of the camera's sensors sees **${distance.f2}** of the screen's pixels" +
            if (soft > 0) ", through a lens that blurs by **${soft.f2}**." else ".",
    )
    delay(40)
}
