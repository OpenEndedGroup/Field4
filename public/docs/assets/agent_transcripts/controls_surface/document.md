# Field Document: controls_surface

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 1 - A performer's surface

<!-- field-box id="surface" index="0" -->

```edn [field-box id="surface" role="properties"]
{"id" "surface" "index" 0 "name" "1 - A performer's surface" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 - A performer's surface" "_tombstone" false "frame" #afield/rect [60.0 60.0 260.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "surface_code_.kt" "lines" 63 "characters" 1665 "sha256" "03bd2bfbc2b6bd6b6115adbfa1171d57756fcb2b4de1b62981db74db23af017f"}]}
```

```kotlin [field-property box="surface" name="code" path="surface_code_.kt"]
val minCutoff = 20.0
val maxCutoff = 20000.0
var cutoff = 800.0
var orbit = Vector2f(0.3f, 0.2f)
var armed = true
var title = "orbit"
var tint = Vector4f(0.05f, 0.78f, 0.93f, 1f)

fun draw() {
    // Map the slider's log-frequency travel to a radius of 10..50 pixels.
    val travel = log10(cutoff / minCutoff) / log10(maxCutoff / minCutoff)
    val radius = 10 + 40 * travel
    val x = 150 + orbit.x * 120
    val y = 150 - orbit.y * 120
    val arm = fline {
        moveTo(150, 150)
        lineTo(x, y)
        color = vec(0.075, 0.38, 0.47, 1.0)
    }
    val disc = fline {
        circle(x, y, radius)
        filled = true
        stroked = false
        color = Vector4f(tint)
    }
    val figure: List<FLine> = if (armed) [arm, disc] else [arm]
    lines(
        figure,
        channel = "figure",
        w = 300.0,
        h = 300.0,
        framing = LinesFraming.fixed(0.0, 0.0, 300.0, 300.0),
    )
    markdown("caption", "**$title** · cutoff `${cutoff.toInt()} Hz`")
}

// Start from the values above; the group restores values from earlier runs.
controlGroup("controls") {
    slider("cutoff", min = minCutoff, max = maxCutoff, initialValue = cutoff, law = ControlLaw.LOGARITHMIC) {
        cutoff = it
        draw()
    }
    vec2Control("orbit", initialValue = orbit, step = 0.01) {
        orbit = it
        draw()
    }
    checkbox("armed", initialValue = armed) {
        armed = it
        draw()
    }
    stringInput("title", initialValue = title) {
        title = it
        draw()
    }
    colorPicker("tint", initialValue = tint) {
        tint = it
        draw()
    }
}

displayOpen("controls")
draw()
displayOpen("figure")
```

## 2. 2 - A slider that rebuilds itself mid-drag

<!-- field-box id="rerender" index="1" -->

### Narrative

From `code`

Drag "gain" from left to right. When it passes 0.5 the callback rebuilds this group,
replacing the slider's DOM under the pointer; the drag continues on the new one.

```edn [field-box id="rerender" role="properties"]
{"id" "rerender" "index" 1 "name" "2 - A slider that rebuilds itself mid-drag" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 - A slider that rebuilds itself mid-drag" "_tombstone" false "frame" #afield/rect [680.0 60.0 260.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rerender_code_.kt" "lines" 20 "characters" 652 "sha256" "a6e124793ea68ed4fe2b8140698612aa29c368ac2b5fdf209a839e9bd555bd38"}]}
```

```kotlin [field-property box="rerender" name="code" path="rerender_code_.kt"]
// Drag "gain" from left to right. When it passes 0.5 the callback rebuilds this group,
// replacing the slider's DOM under the pointer; the drag continues on the new one.
var rebuilt = 0
fun surface() {
    controlGroup("controls") {
        slider("gain", 0.0, 1.0, 0.01, 0.2) {
            display(
                "seen",
                "<div style='font:18px Iosevka,monospace;color:#0cc8ed'>gain ${it.f2}  rebuilt $rebuilt</div>",
            )
            if (it > 0.5 && rebuilt == 0) {
                rebuilt++
                surface()
            }
            if (it < 0.3) rebuilt = 0
        }
    }
}
surface()
displayOpen("controls")
```

