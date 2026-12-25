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

Measure the producer's actual eight-second render. These are
FFT peaks, not frequencies drawn as a pretend spectrum.

```edn [field-box id="sineloom_measured_spectrum" role="properties"]
{"id" "sineloom_measured_spectrum" "index" 1 "name" "3 - SineLoom measured morph spectrum" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 - SineLoom measured morph spectrum" "_tombstone" false "frame" #afield/rect [1660.0 60.0 760.0 150.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "sineloom_measured_spectrum_code_.kt" "lines" 127 "characters" 3100 "sha256" "7b8b544f198f9a876043945315c8829ab86c30403404cc1ae2302e8d350335f4"}]}
```

```kotlin [field-property box="sineloom_measured_spectrum" name="code" path="sineloom_measured_spectrum_code_.kt"]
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

