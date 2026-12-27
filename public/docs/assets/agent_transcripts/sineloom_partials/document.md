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

```edn [field-box id="sineloom_measured_spectrum" role="properties"]
{"id" "sineloom_measured_spectrum" "index" 1 "name" "3 - SineLoom measured morph spectrum" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 - SineLoom measured morph spectrum" "_tombstone" false "frame" #afield/rect [1660.0 60.0 900.0 150.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "sineloom_measured_spectrum_code_.kt" "lines" 104 "characters" 3472 "sha256" "57d3a5cd4b428b9dce28653648ca416a9b7670449f9135de13ae42e003329286"}]}
```

```kotlin [field-property box="sineloom_measured_spectrum" name="code" path="sineloom_measured_spectrum_code_.kt"]
import afield.audio.synth.SineLoomDocs.MeasuredPeak
import space.kscience.dataforge.meta.*
import space.kscience.dataforge.names.asName
import space.kscience.plotly.*
import space.kscience.plotly.models.*

typealias Peak = MeasuredPeak
// Measure all signed partials in held windows of the real render.
val m = SineLoomDocs.measurePartials()
val early = m.early.filter { it.audible }
val late = m.late.filter { it.audible }
fun xs(p: List<Peak>) = p.flatMap { listOf(it.hz, it.hz, Double.NaN) }
fun ys(p: List<Peak>) = p.flatMap { listOf(-60.0, it.db, Double.NaN) }
val dn = "domain".asName()
fun Axis.domain(a: Double, b: Double) = meta.set(dn, ListValue(a, b))
fun Axis.logFrequency() {
    type = AxisType.log
    range = 0.0..log10(820.0)
    tickvals([10, 30, 100, 300, 800])
    gridcolor("#334155")
    color("#cbd5e1")
}
fun Axis.magnitude() {
    range = -60.0..3.0
    tickvals([-60, -40, -20, 0])
    gridcolor("#283442")
    linecolor("#000000")
    zerolinecolor("#283442")
    color("#aaaaaa")
    zerolinewidth = 3
}
fun hz(value: Double) = value.f2
val movement =
    listOf(1, 10).joinToString(" · ") { p ->
        val i = p + 50
        "+$p ${hz(m.early[i].hz)}→${hz(m.late[i].hz)} Hz"
    }
val clip = "${m.clippedArithmeticVoices} clipped"
val spectrum =
    Plotly.plot {
            scatter {
                x.set(xs(early))
                y.set(ys(early))
                mode = ScatterMode.lines
                line.color("#57b8ff")
                line.width = 1.2
            }
            scatter {
                x.set(xs(late))
                y.set(ys(late))
                mode = ScatterMode.lines
                line.color("#ff9f43")
                line.width = 1.2
                meta["xaxis".asName()] = "x2".asValue()
                yaxis = "y2"
            }
            layout {
                title = "101 partials · $movement · $clip"
                width = 1000
                height = 620
                showlegend = false
                xaxis {
                    logFrequency()
                    showticklabels = false
                }
                yaxis {
                    title = "0.25–0.93 s · geometric · dB"
                    magnitude()
                    domain(0.56, 1.0)
                }
                yaxis(2) {
                    title = "7.00–7.68 s · arithmetic · dB"
                    magnitude()
                    anchor = "x2"
                    domain(0.0, 0.42)
                }
                meta["xaxis2"] =
                    Axis()
                        .apply {
                            logFrequency()
                            anchor = "y2"
                            title = "frequency (Hz, log scale)"
                        }
                        .toMeta()
                for (p in [0, 1, 50]) {
                    val peak = m.late[p + 50]
                    annotation {
                        text = if (p == 0) "root" else "+$p"
                        xref = "x2"
                        yref = "y2"
                        position(log10(peak.hz), peak.db)
                        ax = (if (p == 1) 42 else -38).asValue()
                        ay = (-42).asValue()
                        showarrow = true
                    }
                }
            }
        }
        .darkMode()
spectrum.layout.margin.t = 75
spectrum.layout.margin.b = 60
spectrum.layout.margin.l = 85
spectrum.layout.margin.r = 30
display("main", spectrum)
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

