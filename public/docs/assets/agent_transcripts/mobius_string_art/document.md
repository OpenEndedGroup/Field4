# Field Document: mobius_string_art

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Families vs greedy at one budget

<!-- field-box id="compare" index="0" -->

```edn [field-box id="compare" role="properties"]
{"id" "compare" "index" 0 "name" "Families vs greedy at one budget" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Families vs greedy at one budget" "_tombstone" false "frame" #afield/rect [900.0 80.0 380.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "compare_code_.kt" "lines" 36 "characters" 1130 "sha256" "db38f95fb304d443641542b5d8050c2dab621392ea9e167ca92874d7d7fae4a5"}]}
```

```kotlin [field-property box="compare" name="code" path="compare_code_.kt"]
val heart = fline {
    moveTo(0, -60)
    cubicTo(40, -140, 160, -80, 0, 90)
    cubicTo(-160, -80, -40, -140, 0, -60)
}
val colors = [
    vec(1.0, 0.45, 0.35, 0.2),
    vec(1.0, 0.8, 0.3, 0.2),
    vec(0.45, 0.9, 0.45, 0.2),
    vec(0.35, 0.8, 1.0, 0.2),
    vec(0.65, 0.5, 1.0, 0.2),
    vec(1.0, 0.5, 0.85, 0.2),
]

fun compare(budget: Int) {
    val greedy = heart.stringArt(strings = budget, pins = 160)
    val families = heart.stringArtGeneratrix(strings = budget, families = 6, pins = 160)
    val gap = vec(greedy.pins.maxOf { it.x } - greedy.pins.minOf { it.x } + 30.0, 0.0)
    lines(
        greedy.chordLines() +
            greedy.pinDots() +
            (families.chordLines(colors = colors) + families.pinDots()).map { it + gap },
        w = 640.0,
        h = 320.0,
        fitToSize = true,
    )
    markdown(
        "result",
        "$budget strings · greedy leaves **${(greedy.remaining * 100).f1}%** uncovered · six families leave **${(families.remaining * 100).f1}%**",
    )
}

slider("strings", min = 300.0, max = 1500.0, step = 100.0, initialValue = 900.0) {
    compare(it.toInt())
}
compare(900)
```

## 2. Bend a generatrix

<!-- field-box id="generatrix" index="1" -->

```edn [field-box id="generatrix" role="properties"]
{"id" "generatrix" "index" 1 "name" "Bend a generatrix" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Bend a generatrix" "_tombstone" false "frame" #afield/rect [70.0 80.0 380.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "generatrix_code_.kt" "lines" 47 "characters" 1518 "sha256" "ff62aec4ab6c26a27fb7d605c0906a6e0c817c42ca1ef8c4d5304082bf8b9a87"}]}
```

```kotlin [field-property box="generatrix" name="code" path="generatrix_code_.kt"]
val pins = 160
val strings = 320
var family = Generatrix(offset = 0.0, multiplier = 2.0)

fun redraw() {
    val ring =
        (0 until pins).map { i ->
            val a = -PI / 2 + 2 * PI * i / pins
            vec(150 * cos(a), 150 * sin(a), 0.0)
        }
    val chords =
        family.chords(strings, pins).map { (a, b) ->
            FLine().moveTo(ring[a]).lineTo(ring[b]).also {
                it.color = vec(1.0, 1.0, 1.0, 0.25)
                it.thickness = 0.6
            }
        }
    val pinDots =
        FLine().also { f ->
            ring.forEach { f.moveTo(it) }
            f.stroked = false
            f.pointed = true
            f.pointSize = 0.8
            f.color = vec(1.0, 0.55, 0.25, 0.9)
        }
    val corner = vec(190.0, -150.0)
    val strip = pinPairStrip(width = 300.0, height = 300.0) + family.stripCurve(pins, 300.0, 300.0)
    lines(chords + pinDots + strip.map { it + corner }, w = 640.0, h = 300.0, fitToSize = true)
}

slider("multiplier", min = -3.0, max = 5.0, step = 0.05, initialValue = 2.0) {
    family = family.copy(multiplier = it)
    redraw()
}
slider("offset", min = 0.0, max = 160.0, step = 1.0, initialValue = 0.0) {
    family = family.copy(offset = it)
    redraw()
}
slider("amplitude", min = 0.0, max = 40.0, step = 0.5, initialValue = 0.0) {
    family = family.copy(amplitude = it, frequency = 3.0)
    redraw()
}
slider("span", min = 0.05, max = 1.0, step = 0.01, initialValue = 1.0) {
    family = family.copy(span = it)
    redraw()
}
redraw()
```

