// Measure the producer's actual eight-second render. These are
// FFT peaks, not frequencies drawn as a pretend spectrum.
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
val left = 68.0
val right = 695.0
val top = 58.0
val bottom = 370.0
val maxHz = 850.0
fun x(hz: Double): Double {
    return left + hz * (right - left) / maxHz
}
fun y(db: Double): Double {
    return top + (-db).coerceIn(0.0, 72.0) * (bottom - top) / 72
}
fun spectrumLine(
    spectrum: afield.audio.analysis.Spectrum,
    magnitude: DoubleArray,
    color: Vec4,
): FLine {
    val line = FLine().moveTo(x(0.0), y(-72.0))
    for (bin in 1 until spectrum.binCount) {
        val hz = spectrum.binFrequency(bin)
        if (hz > maxHz) break
        val relative = magnitude[bin] / reference
        val db = 20 * log10(relative.coerceAtLeast(1e-6))
        line.lineTo(x(hz), y(db))
    }
    line.color = color
    line.thickness = 1.5
    return line
}
val blue = vec(0.25, 0.72, 1.0, 1.0)
val orange = vec(1.0, 0.55, 0.20, 1.0)
val lines = mutableListOf(
    spectrumLine(early, earlyM, blue),
    spectrumLine(late, lateM, orange),
)
val grid = vec(0.40, 0.45, 0.55, 0.30)
fun label(
    text: String,
    x: Double,
    y: Double,
    color: Vec4 = vec(0.72, 0.76, 0.84, 1),
    anchor: String = "start",
) = FLine().moveTo(x, y).also {
    it.color = color
    it.caption = LineCaption(
        text,
        x,
        y,
        14.0,
        color,
        anchor = anchor,
    )
}
for (db in listOf(0, -24, -48, -72)) {
    lines +=
        FLine()
            .moveTo(
                left,
                y(db.toDouble()),
            )
            .lineTo(right, y(db.toDouble()))
            .also {
                it.color = grid
                it.thickness = 1.0
            }
    lines +=
        label(
            "$db dB",
            left - 10,
            y(db.toDouble()) - 5,
            anchor = "end",
        )
}
for (hz in listOf(0, 110, 250, 500, 750)) {
    lines +=
        label(
            "$hz",
            x(hz.toDouble()),
            bottom + 12,
            anchor = "middle",
        )
}
lines +=
    label(
        "geometric: held window",
        left + 12,
        24.0,
        blue,
    )
lines +=
    label(
        "arithmetic: held window",
        left + 220,
        24.0,
        orange,
    )
lines +=
    label(
        "frequency (Hz)",
        (left + right) / 2,
        bottom + 38,
        anchor = "middle",
    )
val fftNote = "32,768-sample Hann FFTs; "
val peakNote = "fixed endpoints, moving interior partials."
showPlane(
    lines,
    title = "SineLoom: measured spectra of the playable morph",
    caption = fftNote + peakNote,
    width = 720,
    height = 430,
    padding = 0.0,
    window = Rect(0.0, 0.0, 720.0, 430.0),
)
