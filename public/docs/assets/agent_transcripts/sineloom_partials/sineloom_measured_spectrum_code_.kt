// Measure every audible signed partial in the producer's real render.
val samples = SineLoomDocs.renderSamples("morph")
val n = 32_768
fun measured(start: Int) = fft(
    DoubleArray(n) { samples[start + it].toDouble() },
    WindowType.HANN,
    48_000.0,
)
val early = measured(12_000)
val late = measured(7 * 48_000)
val earlyM = early.magnitudeOneSided()
val lateM = late.magnitudeOneSided()
val reference = maxOf(earlyM.max(), lateM.max())

data class MeasuredPeak(
    val hz: Double,
    val db: Double,
    val audible: Boolean,
)
data class FigureCaption(
    val caption: LineCaption,
    val rotation: Double = 0.0,
)

// The law chooses only the search window. Measured bins supply both
// coordinates; silent voices never become fake peaks.
fun peaks(
    spectrum: afield.audio.analysis.Spectrum,
    magnitude: DoubleArray,
    morph: Double,
): List<MeasuredPeak> {
    val law = SineLoomLaw.frequencies(110.0, 1.04, morph)
    return (-50..50).map { partial ->
        val expected = law[partial + 50]
        if (expected <= 0.0) {
            MeasuredPeak(0.0, -48.0, false)
        } else {
            val bin = expected * n / 48_000.0
            val center = bin.roundToInt().coerceIn(1, n / 2 - 1)
            var peakBin = center
            for (bin in center - 1..center + 1) {
                if (magnitude[bin] > magnitude[peakBin]) peakBin = bin
            }
            val relative = magnitude[peakBin] / reference
            val db = 20 * log10(relative.coerceAtLeast(1e-6))
            MeasuredPeak(spectrum.binFrequency(peakBin), db, true)
        }
    }
}
val earlyPeaks = peaks(early, earlyM, 0.0)
val latePeaks = peaks(late, lateM, 1.0)
val clippedCount = latePeaks.count { !it.audible }
val left = 112.0
val right = 880.0
val maxHz = 820.0
fun x(hz: Double): Double {
    val logHz = log10(hz.coerceAtLeast(1.0))
    return left + logHz * (right - left) / log10(maxHz)
}
fun y(db: Double, top: Double, bottom: Double): Double {
    return top + (-db).coerceIn(0.0, 48.0) * (bottom - top) / 48
}
val blue = vec(0.25, 0.72, 1.0, 0.78)
val orange = vec(1.0, 0.55, 0.20, 0.78)
val ink = vec(0.72, 0.76, 0.84, 1.0)
val grid = vec(0.40, 0.45, 0.55, 0.30)
val lines = mutableListOf<FLine>()
val captions = mutableListOf<FigureCaption>()
fun stroke(
    x1: Double,
    y1: Double,
    x2: Double,
    y2: Double,
    color: Vec4,
    thickness: Double = 1.0,
) = FLine().moveTo(x1, y1).lineTo(x2, y2).also {
    it.color = color
    it.thickness = thickness
}
fun label(
    text: String,
    x: Double,
    y: Double,
    color: Vec4 = ink,
    anchor: String = "start",
    size: Double = 14.0,
    rotation: Double = 0.0,
): FLine {
    val caption = LineCaption(
        text,
        x,
        y,
        size,
        color,
        anchor = anchor,
    )
    captions += FigureCaption(caption, rotation)
    return FLine().moveTo(x, y).also {
        it.color = color
        it.caption = caption
    }
}
fun peak(peaks: List<MeasuredPeak>, partial: Int): MeasuredPeak {
    return peaks[partial + 50]
}
fun hz(peak: MeasuredPeak) = "${(peak.hz * 10).roundToInt() / 10.0}"
fun panel(
    measured: List<MeasuredPeak>,
    title: String,
    top: Double,
    bottom: Double,
    color: Vec4,
    clipped: Int,
) {
    for (db in [0, -24, -48]) {
        val py = y(db.toDouble(), top, bottom)
        lines += stroke(left, py, right, py, grid)
        lines += label("$db", left - 10, py - 5, anchor = "end")
    }
    lines +=
        label(
            "magnitude (dB)",
            22.0,
            (top + bottom) / 2,
            anchor = "middle",
            rotation = -90.0,
        )
    lines += label(title, left, top - 92, color, size = 16.0)

    // A dedicated label rail keeps text off the ticks and every stem.
    val root = peak(measured, 0)
    val first = peak(measured, 1)
    val highest = peak(measured, 50)
    lines += label("root  ${hz(root)} Hz", left, top - 62)
    lines += label("+1  ${hz(first)} Hz", left + 235, top - 62)
    lines += label("+50  ${hz(highest)} Hz", left + 500, top - 62)
    val note = if (clipped == 0) {
        "signed partials -50...-1 below the root; none clipped"
    } else {
            "0 Hz rack: partials -50...-9; $clipped silent voices"
        }
    lines += label(note, left, top - 32, size = 13.0)

    for (partial in -50..50) {
        val measuredPeak = peak(measured, partial)
        if (!measuredPeak.audible) continue
        val px = x(measuredPeak.hz)
        val py = y(measuredPeak.db, top, bottom)
        val emphasized = partial in [0, 1, 10, 50]
        val thickness = if (emphasized) 1.8 else 0.9
        lines += stroke(px, bottom, px, py, color, thickness)
        // Retain measured peak locations below the -48 dB floor.
        lines += stroke(px - 1, bottom, px + 1, bottom, color)
    }

    // Zero is off the log axis. One small horizontal mark per clipped
    // voice shows the silent group without pretending it has dB.
    repeat(clipped) { index ->
        val cx = 42.0 + (index % 3) * 8
        val cy = top + 8 + (index / 3) * (bottom - top - 16) / 13
        lines += stroke(cx - 2, cy, cx + 2, cy, color, 1.4)
    }
    if (clipped > 0) {
        lines +=
            label(
                "0 Hz",
                50.0,
                bottom + 24,
                anchor = "middle",
                size = 12.0,
            )
    }
}
val earlyTop = 150.0
val earlyBottom = 280.0
val lateTop = 462.0
val lateBottom = 592.0
for (tick in [1, 3, 10, 30, 100, 300, 800]) {
    val px = x(tick.toDouble())
    lines += stroke(px, earlyTop, px, earlyBottom, grid)
    lines += stroke(px, lateTop, px, lateBottom, grid)
    lines += label("$tick", px, lateBottom + 24, anchor = "middle")
}
panel(
    earlyPeaks,
    "0.25-0.93 s   morph = 0   geometric",
    earlyTop,
    earlyBottom,
    blue,
    clipped = 0,
)
panel(
    latePeaks,
    "7.00-7.68 s   morph = 1   arithmetic",
    lateTop,
    lateBottom,
    orange,
    clippedCount,
)

// The movement comparison gets its own band, with a visible divider.
lines += stroke(left, 306.0, right, 306.0, grid)
lines += stroke(left, 344.0, right, 344.0, grid)
lines += label("measured movement", left, 318.0, size = 13.0)
val earlyFirst = hz(peak(earlyPeaks, 1))
val lateFirst = hz(peak(latePeaks, 1))
val earlyTenth = hz(peak(earlyPeaks, 10))
val lateTenth = hz(peak(latePeaks, 10))
val firstMovement = "+1  $earlyFirst → $lateFirst Hz"
val tenthMovement = "+10  $earlyTenth → $lateTenth Hz"
lines += label(firstMovement, left + 220, 318.0, size = 14.0)
lines += stroke(left + 460, 312.0, left + 460, 338.0, ink)
lines += label(tenthMovement, left + 500, 318.0, size = 14.0)
lines +=
    label(
        "frequency (Hz, log scale)",
        (left + right) / 2,
        648.0,
        anchor = "middle",
    )
val figure = planeFigureHtml(
    lines,
    title = "SineLoom: all 101 signed partials, measured audio",
    caption = "Hann FFTs; shared dB reference; separate 0 Hz rack",
    width = 900,
    height = 680,
    padding = 0.0,
    window = Rect(0.0, 0.0, 900.0, 680.0),
    interactive = false,
)
// Skia draws the stems but omits LineCaption. Put the same measured
// labels into this card's SVG, where the docs capture can see them.
fun rgba(color: Vec4): String {
    fun channel(v: Float) = (v.coerceIn(0f, 1f) * 255).roundToInt()
    val alpha = color.w.coerceIn(0f, 1f)
    val red = channel(color.x)
    val green = channel(color.y)
    val blue = channel(color.z)
    return "rgba($red,$green,$blue,$alpha)"
}
val svgLabels =
    captions.joinToString("") { spec ->
        val caption = spec.caption
        var escaped = caption.text.replace("&", "&amp;")
        escaped = escaped.replace("<", "&lt;").replace(">", "&gt;")
        buildString {
            append("<text x='${caption.x}' y='${caption.y}' ")
            append("font-size='${caption.size}' ")
            append("fill='${rgba(caption.color ?: ink)}' ")
            append("text-anchor='${caption.anchor}' ")
            append("dominant-baseline='hanging' ")
            if (spec.rotation != 0.0) {
                append("transform='rotate(")
                append("${spec.rotation} ${caption.x} ")
                append("${caption.y})' ")
            }
            append("font-family='Iosevka Web, monospace'>")
            append(escaped)
            append("</text>")
        }
    }
val labeledFigure = figure.replaceFirst(
    "</svg>",
    "$svgLabels</svg>",
)
display("main", labeledFigure)
