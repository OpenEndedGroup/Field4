import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

// Launch once per impression. Freeze the same velocity grid the filter follows.
val fieldSample = FloatArray(128 * 64 * 4)
wind.read { get(fieldSample) }
check(fieldSample.any { abs(it) > 0.0001f }) { "Launch currents and give the flow some speed." }

fun velocityAt(x: Double, y: Double): Pair<Double, Double> {
    val u = (x * 0.128 - 0.5).coerceIn(0.0, 126.999)
    val v = (y * 0.096 - 0.5).coerceIn(0.0, 62.999)
    val i = 4 * (u.toInt() + 128 * v.toInt())
    val fx = u - u.toInt()
    val fy = v - v.toInt()
    fun row(j: Int) = fieldSample[j] * (1 - fx) + fieldSample[j + 4] * fx
    fun part(j: Int) = row(j) * (1 - fy) + row(j + 512) * fy
    return part(i) to part(i + 1)
}

fun trace(x0: Double, y0: Double, steps: Int): FLine {
    val path = FLine().moveTo(x0, y0)
    var x = x0
    var y = y0
    for (i in 0 until steps) {
        val d = velocityAt(x, y)
        val mid = velocityAt(x + 2 * d.first, y + 2 * d.second)
        x += 4 * mid.first
        y += 4 * mid.second
        if (x !in 24.0..976.0 || y !in 24.0..642.0) break
        path.lineTo(x, y)
    }
    return path
}

// The native brushes take about 20 s on an idle machine and several times that on a busy
// one: say how far along they are, and give up with a clear error rather than appear stuck.
fun progress(what: String, done: Int, of: Int) =
    display("status", "<p>$what, stroke ${done + 1} of $of. The brushes are slower when the machine is busy.</p>")

frames {
    val proof = try {
        withTimeout(300_000) {
            withContext(Dispatchers.Default) {
                val page = PaintCanvas.paper(630, aspect = 1.5, paper = Paper.ColdPress, sizeMm = 170.0, seed = 31)
                val broad = page.waterBrush(width = 60.0)
                val nib = page.waterBrush(width = 11.0)
                val random = kotlin.random.Random(18)
                try {
                    page.wet(FLine().rect(30, 30, 940, 606), microns = 10.0)
                    for (i in 0 until 15) {
                        ensureActive()
                        progress("Laying colour", i, 15)
                        val x = 120.0 + 760 * random.nextDouble()
                        val y = 105.0 + 450 * random.nextDouble()
                        val paint = when {
                            x + y * 0.4 < 495 -> Watercolors.phthaloBlue * 3.4
                            x + y * 0.4 < 730 -> Watercolors.cadmiumYellow * 5.0
                            else -> Watercolors.quinacridoneRose * 4.3
                        }
                        broad.load(paint)
                        page.wash(trace(x, y, 94), broad, pressure = [0.13, 0.86, 0.55, 0.04], speed = 275.0)
                    }
                    page.waitSeconds(0.65)
                    for (i in 0 until 16) {
                        ensureActive()
                        progress("Drawing with ink", i, 16)
                        val x = 130.0 + 730 * random.nextDouble()
                        val y = 125.0 + 410 * random.nextDouble()
                        nib.load(Watercolors.sumi * 8.0, fill = 0.86)
                        page.wash(trace(x, y, 128), nib, pressure = [0.12, 0.7, 0.18, 0.03], speed = 285.0)
                    }
                    page.waitSeconds(0.4)
                    page.png(wet = true)
                } finally {
                    broad.close()
                    nib.close()
                    page.close()
                }
            }
        }
    } catch (e: TimeoutCancellationException) {
            // A stroke already in the native brush finishes; the next one never starts.
            display(
                "status",
                "<p><b>Stopped after 5 minutes without a finished print.</b> The machine is too busy for the brushes; launch again when it is quiet.</p>",
            )
            return@frames
        }
    displayClear("status")
    display("impression", proof)
    displayOpen("impression")
}
