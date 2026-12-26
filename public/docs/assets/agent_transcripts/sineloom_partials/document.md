# Field Document: sineloom_partials

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 1 - SineLoom spacing law

<!-- field-box id="sineloom_law" index="0" -->

### Narrative

From `code`

Partial 0 stays at the root. Partial +50 stays at its highest
geometric frequency at every morph.

```edn [field-box id="sineloom_law" role="properties"]
{"id" "sineloom_law" "index" 0 "name" "1 - SineLoom spacing law" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 - SineLoom spacing law" "_tombstone" false "frame" #afield/rect [60.0 60.0 760.0 150.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "sineloom_law_code_.kt" "lines" 106 "characters" 2615 "sha256" "c5704bfcb94b53a63c5f354a907127e9dc0d0b6ca4672f7e04ad05975565b9de"}]}
```

```kotlin [field-property box="sineloom_law" name="code" path="sineloom_law_code_.kt"]
// Partial 0 stays at the root. Partial +50 stays at its highest
// geometric frequency at every morph.
val root = 110.0
val spread = 1.04
val left = 68.0
val right = 695.0
val top = 58.0
val bottom = 370.0
val maxHz = 820.0
fun x(partial: Int): Double {
    return left + (partial + 50) * (right - left) / 100
}
fun y(hz: Double): Double {
    return bottom - hz.coerceIn(0.0, maxHz) * (bottom - top) / maxHz
}
fun segment(
    x1: Double,
    y1: Double,
    x2: Double,
    y2: Double,
    color: Vec4,
) = FLine().moveTo(x1, y1).lineTo(x2, y2).also {
    it.color = color
    it.thickness = 1.0
}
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
val lines = mutableListOf<FLine>()
val grid = vec(0.40, 0.45, 0.55, 0.30)
for (hz in 0..800 step 200) {
    lines +=
        segment(
            left,
            y(hz.toDouble()),
            right,
            y(hz.toDouble()),
            grid,
        )
    lines +=
        label(
            "$hz Hz",
            left - 10,
            y(hz.toDouble()) - 5,
            anchor = "end",
        )
}
lines += segment(x(0), top, x(0), bottom, grid)
for (p in intArrayOf(-50, -25, 0, 25, 50)) {
    lines += label("$p", x(p), bottom + 12, anchor = "middle")
}
val styles = listOf(
    Triple(0.0, vec(0.25, 0.72, 1.0, 1.0), "geometric"),
    Triple(0.5, vec(0.65, 0.45, 1.0, 1.0), "halfway"),
    Triple(1.0, vec(1.0, 0.55, 0.20, 1.0), "arithmetic"),
)
for ((shape, color, name) in styles) {
    val law = FLine()
    for (p in -50..50) {
        val hz = SineLoomLaw.frequency(p, root, spread, shape)
        val point = vec(x(p), y(hz))
        if (p == -50) law.moveTo(point) else law.lineTo(point)
    }
    law.color = color
    law.thickness = 2.2
    lines += law
    val legendX =
        left +
            12 +
            styles.indexOfFirst {
                it.third == name
            } * 112
    lines += label(name, legendX, 24.0, color)
}
lines +=
    label(
        "signed partial",
        (left + right) / 2,
        bottom + 38,
        anchor = "middle",
    )
val rootNote = "Root 110 Hz; spread 1.04; "
val silenceNote = "negative arithmetic voices are silent."
showPlane(
    lines,
    title = "SineLoom: one law, three spacings",
    caption = rootNote + silenceNote,
    width = 720,
    height = 430,
    padding = 0.0,
    window = Rect(0.0, 0.0, 720.0, 430.0),
)
```

## 2. 3 - SineLoom measured morph spectrum

<!-- field-box id="sineloom_measured_spectrum" index="1" -->

### Narrative

From `code`

Measure peaks in the producer's actual eight-second render.

```edn [field-box id="sineloom_measured_spectrum" role="properties"]
{"id" "sineloom_measured_spectrum" "index" 1 "name" "3 - SineLoom measured morph spectrum" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 - SineLoom measured morph spectrum" "_tombstone" false "frame" #afield/rect [1660.0 60.0 760.0 150.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "sineloom_measured_spectrum_code_.kt" "lines" 206 "characters" 6207 "sha256" "926d524c9326fee970139b88dacfa312c8396c90e8b0f5b8892b4105a9d0f281"}]}
```

```kotlin [field-property box="sineloom_measured_spectrum" name="code" path="sineloom_measured_spectrum_code_.kt"]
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
```

## 3. 2 - SineLoom live phases and gains

<!-- field-box id="sineloom_live" index="2" -->

### Narrative

From `code`

Sliders own the raw Params. Smoothed copies change phase
velocity only; they never reset an accumulator.

```edn [field-box id="sineloom_live" role="properties"]
{"id" "sineloom_live" "index" 2 "name" "2 - SineLoom live phases and gains" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 - SineLoom live phases and gains" "_tombstone" false "frame" #afield/rect [860.0 60.0 760.0 180.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "sineloom_live_code_.kt" "lines" 152 "characters" 4132 "sha256" "67c3073f8ae3329e9d3fe2e4f2e38a6375c08a5b50aad05ea5342d42127d1dd3"}]}
```

```kotlin [field-property box="sineloom_live" name="code" path="sineloom_live_code_.kt"]
// Sliders own the raw Params. Smoothed copies change phase
// velocity only; they never reset an accumulator.
val rootControl = Param(110f)
val spreadControl = Param(1.04f)
val morphControl = Param(0f)
val rollOffControl = Param(0.08f)
slider(
    "root (Hz)",
    min = 55.0,
    max = 220.0,
    initialValue = 110.0,
) {
    rootControl.base = it.toFloat()
}
slider(
    "geometric ratio",
    min = 1.005,
    max = 1.06,
    initialValue = 1.04,
) {
    spreadControl.base = it.toFloat()
}
slider(
    "geometric to arithmetic",
    min = 0.0,
    max = 1.0,
    initialValue = 0.0,
) {
    morphControl.base = it.toFloat()
}
slider(
    "gain roll-off",
    min = 0.0,
    max = 0.25,
    initialValue = 0.08,
) {
    rollOffControl.base = it.toFloat()
}
val loom = SineLoom(
    rootControl.smoothed(0.04f),
    spreadControl.smoothed(0.04f),
    morphControl.smoothed(0.04f),
    rollOffControl.smoothed(0.04f),
)

val left = 68.0
val right = 695.0
val top = 58.0
val bottom = 370.0
fun snapshotLines(s: SineLoomSnapshot): List<FLine> {
    val out = mutableListOf<FLine>()
    val maxHz = maxOf(850.0, s.frequencies.max() * 1.08)
    fun x(p: Int): Double {
        return left + (p + 50) * (right - left) / 100
    }
    fun y(hz: Double): Double {
        val clamped = hz.coerceIn(0.0, maxHz)
        return bottom - clamped * (bottom - top) / maxHz
    }
    val grid = vec(0.40, 0.45, 0.55, 0.30)
    for (fraction in listOf(0.0, 0.5, 1.0)) {
        val yy = bottom - fraction * (bottom - top)
        out +=
            FLine().moveTo(left, yy).lineTo(right, yy).also {
                it.color = grid
                it.thickness = 1.0
            }
    }
    val largest = s.gains.maxOf { abs(it) }.coerceAtLeast(1e-9)
    val spine = FLine().moveTo(x(-50), y(s.frequencies[0]))
    for (voice in 0 until SineLoomLaw.VOICE_COUNT) {
        val p = voice - 50
        val hz = s.frequencies[voice]
        val relative = abs(s.gains[voice]) / largest
        val strength = sqrt(relative).coerceIn(0.0, 1.0)
        val color = vec(
            0.25 + 0.65 * s.morph,
            0.72 - 0.20 * s.morph,
            1.0 - 0.65 * s.morph,
            if (hz > 0.0) 0.12 + 0.88 * strength else 0.08,
        )
        out +=
            FLine().moveTo(x(p), bottom).lineTo(x(p), y(hz)).also {
                it.color = color
                it.thickness = 0.7 + 2.0 * strength
                it.pointed = true
                it.pointSize = 0.6 + strength
            }
        if (voice > 0) spine.lineTo(x(p), y(hz))
    }
    spine.color = vec(0.85, 0.88, 1.0, 0.55)
    spine.thickness = 1.2
    out += spine
    fun label(
        text: String,
        x: Double,
        y: Double,
        anchor: String,
    ): FLine {
        return FLine().moveTo(x, y).also {
            val ink = vec(0.72, 0.76, 0.84, 1.0)
            it.color = ink
            it.caption = LineCaption(
                text,
                x,
                y,
                14.0,
                ink,
                anchor = anchor,
            )
        }
    }
    out += label("0", left - 10, bottom - 5, "end")
    out +=
        label(
            "${(maxHz / 2).roundToInt()} Hz",
            left - 10,
            (top + bottom) / 2,
            "end",
        )
    out +=
        label(
            "${maxHz.roundToInt()} Hz",
            left - 10,
            top - 5,
            "end",
        )
    out +=
        label(
            "signed partial -50 ... 0 ... +50",
            (left + right) / 2,
            bottom + 24,
            "middle",
        )
    return out
}
loop {
    val published = loom.snapshot
    if (published != null) {
        val cycleNote = "Render cycle ${published.cycle}: "
        val sourceNote = "one audio-published snapshot."
        showPlane(
            snapshotLines(published),
            title = "SineLoom: ${published.audibleVoices} voices",
            caption = cycleNote + sourceNote,
            width = 720,
            height = 430,
            padding = 0.0,
            window = Rect(0.0, 0.0, 720.0, 430.0),
        )
    }
} + audio(loom * 0.4f, gain = 0.4f)
```

