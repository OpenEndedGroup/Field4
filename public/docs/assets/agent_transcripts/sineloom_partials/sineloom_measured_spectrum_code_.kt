// Measure peaks in the producer's actual eight-second render.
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

// The law only chooses a three-bin search window. Both the
// plotted frequency and magnitude come from the measured FFT.
fun peaks(
    spectrum: afield.audio.analysis.Spectrum,
    magnitude: DoubleArray,
    morph: Double,
): List<Pair<Double, Double>> {
    val law = SineLoomLaw.frequencies(110.0, 1.04, morph)
    return (0..50).map { partial ->
        val expected = law[partial + 50]
        val center = (expected * n / 48_000.0).roundToInt()
        var peakBin = center
        for (bin in center - 1..center + 1) {
            if (magnitude[bin] > magnitude[peakBin]) peakBin = bin
        }
        val relative = magnitude[peakBin] / reference
        val db = 20 * log10(relative.coerceAtLeast(1e-6))
        spectrum.binFrequency(peakBin) to db
    }
}
val earlyPeaks = peaks(early, earlyM, 0.0)
val latePeaks = peaks(late, lateM, 1.0)
val left = 72.0
val right = 724.0
val maxHz = 820.0
fun x(hz: Double) = left + hz * (right - left) / maxHz
fun y(db: Double, top: Double, bottom: Double): Double {
    return top + (-db).coerceIn(0.0, 48.0) * (bottom - top) / 48
}
val blue = vec(0.25, 0.72, 1.0, 0.78)
val orange = vec(1.0, 0.55, 0.20, 0.78)
val ink = vec(0.72, 0.76, 0.84, 1.0)
val grid = vec(0.40, 0.45, 0.55, 0.30)
val lines = mutableListOf<FLine>()
val captions = mutableListOf<LineCaption>()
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
): FLine {
    val caption = LineCaption(
        text,
        x,
        y,
        size,
        color,
        anchor = anchor,
    )
    captions += caption
    return FLine().moveTo(x, y).also {
        it.color = color
        it.caption = caption
    }
}
fun hz(peak: Pair<Double, Double>): String {
    return "${(peak.first * 10).roundToInt() / 10.0}"
}
fun panel(
    measured: List<Pair<Double, Double>>,
    title: String,
    top: Double,
    bottom: Double,
    color: Vec4,
) {
    for (db in [0, -24, -48]) {
        val py = y(db.toDouble(), top, bottom)
        lines += stroke(left, py, right, py, grid)
        lines += label("$db", left - 10, py - 5, anchor = "end")
    }
    lines += label(title, left, top - 28, color, size = 16.0)
    for ((partial, peak) in measured.withIndex()) {
        val px = x(peak.first)
        val py = y(peak.second, top, bottom)
        val emphasized = partial == 0 || partial == 1 || partial == 10 || partial == 50
        val thickness = if (emphasized) 2.0 else 1.0
        lines += stroke(px, bottom, px, py, color, thickness)
    }
    val root = measured[0]
    val first = measured[1]
    val highest = measured[50]
    lines +=
        label(
            "root  ${hz(root)} Hz",
            x(root.first) - 8,
            y(root.second, top, bottom) - 9,
            anchor = "end",
        )
    lines +=
        label(
            "+1  ${hz(first)} Hz",
            x(first.first) + 8,
            y(first.second, top, bottom) - 9,
        )
    lines +=
        label(
            "+50  ${hz(highest)} Hz",
            x(highest.first) - 8,
            y(highest.second, top, bottom) - 9,
            anchor = "end",
        )
}
val earlyTop = 92.0
val earlyBottom = 202.0
val lateTop = 300.0
val lateBottom = 410.0
for (tick in [110, 300, 500, 800]) {
    val px = x(tick.toDouble())
    lines += stroke(px, earlyTop, px, lateBottom, grid)
    lines += label("$tick", px, lateBottom + 24, anchor = "middle")
}
panel(
    earlyPeaks,
    "0.25-0.93 s   morph = 0   geometric",
    earlyTop,
    earlyBottom,
    blue,
)
panel(
    latePeaks,
    "7.00-7.68 s   morph = 1   arithmetic",
    lateTop,
    lateBottom,
    orange,
)
val firstMovement = "+1  ${hz(earlyPeaks[1])} -> ${hz(latePeaks[1])} Hz"
val tenthMovement = "+10  ${hz(earlyPeaks[10])} -> ${hz(latePeaks[10])} Hz"
lines +=
    label(
        "measured movement:   $firstMovement      $tenthMovement",
        (left + right) / 2,
        250.0,
        anchor = "middle",
        size = 15.0,
    )
lines += label("-48 dB", left - 10, lateBottom + 24, anchor = "end")
lines +=
    label(
        "frequency (Hz)",
        (left + right) / 2,
        454.0,
        anchor = "middle",
    )
val figure = planeFigureHtml(
    lines,
    title = "SineLoom: measured positive-partial peaks",
    caption = "32,768-sample Hann FFTs; shared magnitude reference",
    width = 760,
    height = 480,
    padding = 0.0,
    window = Rect(0.0, 0.0, 760.0, 480.0),
    interactive = false,
)
// Skia draws the stems but omits LineCaption. Put the same measured
// labels into this card's SVG, where the docs capture can see them.
fun rgba(color: Vec4): String {
    fun channel(v: Float) = (v.coerceIn(0f, 1f) * 255).roundToInt()
    val alpha = color.w.coerceIn(0f, 1f)
    return "rgba(${channel(color.x)},${channel(color.y)}," + "${channel(color.z)},$alpha)"
}
val svgLabels =
    captions.joinToString("") { caption ->
        val escaped = caption.text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        buildString {
            append("<text x='${caption.x}' y='${caption.y}' ")
            append("font-size='${caption.size}' ")
            append("fill='${rgba(caption.color ?: ink)}' ")
            append("text-anchor='${caption.anchor}' ")
            append("dominant-baseline='hanging' ")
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
