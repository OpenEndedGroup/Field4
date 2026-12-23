# Field Document: crosslight_hull_shadows

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="agent_graphics_context" index="0" -->

```edn [field-box id="agent_graphics_context" role="properties"]
{"id" "agent_graphics_context" "index" 0 "name" "renderer" "parents" ["root"] "children" ["crosslight_field"] "properties" {"children" #{#afield/box "crosslight_field"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "agent_graphics_context_code_.kt" "lines" 15 "characters" 275 "sha256" "e90393b044932ad7e022f5505bec768466f0d819aaa553c877bfe061d981c6d2"}]}
```

```kotlin [field-property box="agent_graphics_context" name="code" path="agent_graphics_context_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
Options.profiling = false

once.renderer {
    window = Window("Field")
    Renderer(window)
}

println("agent graphics renderer ready")
start(renderer::run)
```

## 2. crosslight hull field

<!-- field-box id="crosslight_field" index="1" -->

```edn [field-box id="crosslight_field" role="properties"]
{"id" "crosslight_field" "index" 1 "name" "crosslight hull field" "parents" ["root" "agent_graphics_context"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "agent_graphics_context"} "name" "crosslight hull field" "_tombstone" false "frame" #afield/rect [40.0 180.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "crosslight_field_code_.kt" "lines" 35 "characters" 1286 "sha256" "94c74313b2cbf959e1bfd1e94822b77995156e83079c1a99d813ef6bc33017b8"}]}
```

```kotlin [field-property box="crosslight_field" name="code" path="crosslight_field_code_.kt"]
import afield.graphics.scene.fabricated.*

// The docs' field of pillars, built with the Crosslight Hull.
val bundle = StandardRendererDocsHarness.crosslightBundle()
val hull = bundle.crosslightShadows!!
val scene = bundle.scene

fun sun(azimuthDegrees: Double, elevationDegrees: Double) {
    val az = Math.toRadians(azimuthDegrees)
    val el = Math.toRadians(elevationDegrees)
    scene.lightDirection.set(
        Vector3f((-cos(el) * sin(az)).toFloat(), (-sin(el)).toFloat(), (-cos(el) * cos(az)).toFloat()).normalize(),
    )
}
var azimuth = 30.0
var elevation = 25.0
sun(azimuth, elevation)

slider("Sun azimuth (degrees)", min = -180.0, max = 180.0, initialValue = azimuth) {
    azimuth = it
    sun(azimuth, elevation)
}
slider("Sun elevation (degrees)", min = 3.0, max = 85.0, initialValue = elevation) {
    elevation = it
    sun(azimuth, elevation)
}
slider("Warp knee s (m)", min = 0.0, max = 60.0, initialValue = scene.crosslightKnee.toDouble()) {
    scene.crosslightKnee = it.toFloat()
}
slider("Debug view (0 off, 1 faces, 2 atlas)", min = 0.0, max = 2.0, initialValue = 2.0) {
    hull.debugView = Math.round(it).toInt()
}
checkbox("Crosslight Hull (off: plain shadow map)", initialValue = true) { scene.crosslight = it }
hull.debugView = 2
println(hull.describe())
```

