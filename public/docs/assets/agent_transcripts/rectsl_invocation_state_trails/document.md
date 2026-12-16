# Field Document: rectsl_invocation_state_trails

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="rectsl_state_renderer" index="0" -->

```edn [field-box id="rectsl_state_renderer" role="properties"]
{"id" "rectsl_state_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["rectsl_state_trails"] "properties" {"children" #{#afield/box "rectsl_state_trails"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rectsl_state_renderer_code_.kt" "lines" 14 "characters" 419 "sha256" "7745d665a24721fb31ad0b1a435c64ac2dc095dd550edc6dfc783f4976b8387d"}]}
```

```kotlin [field-property box="rectsl_state_renderer" name="code" path="rectsl_state_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
Options.profiling = false
Options.maxFrameRate = 60.0
// once: re-running this box keeps the existing window and renderer
once.renderer {
    window = Window("RectSL state trails", initialDimensions = Rect(80.0, 80.0, 800.0, 450.0))
    Renderer(window)
}
println("renderer ready")
start(renderer::run)
```

## 2. rectsl trails

<!-- field-box id="rectsl_state_trails" index="1" -->

```edn [field-box id="rectsl_state_trails" role="properties"]
{"id" "rectsl_state_trails" "index" 1 "name" "rectsl trails" "parents" ["root" "rectsl_state_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "rectsl_state_renderer"} "name" "rectsl trails" "_tombstone" false "frame" #afield/rect [380.0 40.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rectsl_state_trails_code_.kt" "lines" 48 "characters" 1873 "sha256" "8cf9d6bc5bc8000ce702881dc9a346e510b9c067d4feae15c1ddc2a90f486c2c"}]}
```

```kotlin [field-property box="rectsl_state_trails" name="code" path="rectsl_state_trails_code_.kt"]
import afield.lang.rectsl.RectAnimationOracle
import afield.lang.rectsl.RectSLGlsl
import afield.lang.rectsl.RectSLSdfLook
import afield.lang.rectsl.RectSLSdfShader

// Six blades on closed-form tracks: nothing here keeps state.
val rectsl =
    """
#rectsl
->wall 16 9 abstract
->duration 6

"blade" rect  0.5 2.2 ->wh
  '( 0=0  6=6.28318 ) ->rot
  '( 0=-6  3=6  6=-6 ) tcb ->x
  '( 0=-2  1.5=2  3=-2  4.5=2  6=-2 ) tcb ->y
  6 '( ic 0.5 * 0 ->offset ) array
;
"""
val program = RectAnimationOracle.compile(rectsl).program

// The look's memory runs in every pixel every frame: `follow` lights at once where a blade
// covers the pixel and falls 4% of the way a frame after it has gone, so the blades leave trails.
val look = RectSLSdfLook.preset("fill").copy(name = "trail", memory = "input x 1 0.04 follow")

// One register per pixel, 40 bytes each: an 800x450 window at twice the pixel density is
// 1600 x 900 pixels, 55 MiB. Before moduleHere, so its fragment compiles against the block.
stateHere(capacity = 1_440_000, registers = 1)

once.vertex { RectSLSdfShader.VERTEX }
fragment = RectSLSdfShader.fragment(RectSLGlsl.emitSdf(program, "scene", look.emitOptions()), look)

val module = moduleHere {
    blend = false
    depthTest = false
    primitiveType = triangles
}
val mesh = fullscreenTriangle(module)
val startedAt = System.nanoTime()
mesh.push.bind("time") { (((System.nanoTime() - startedAt) / 1e9) % program.duration).toFloat() }
// The wall's height stays fixed and its width follows the window.
mesh.push.bind("wallWidth") { (program.wall.height * window.width / window.height.toDouble()).toFloat() }
mesh.push["wallHeight"] = program.wall.height.toFloat()
mesh.push["probeChannel"] = 0f
mesh.push["probeRange"] = 1f
module.current.meshes["blades"] = mesh
renderer += "rectsl state trails" to module
println("rectsl trails: memory '${look.memory}'")
```

