# Field Document: keyframe_rectsl_scene

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. rectsl_scene_plans

<!-- field-box id="rectsl_scene_plans" index="0" -->

### Narrative

From `code`

Two scenes that differ only in numbers and colours, and a third with one more rect.

```edn [field-box id="rectsl_scene_plans" role="properties"]
{"id" "rectsl_scene_plans" "index" 0 "name" "rectsl_scene_plans" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "rectsl_scene_plans" "_tombstone" false "frame" #afield/rect [40.0 200.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rectsl_scene_plans_code_.kt" "lines" 23 "characters" 1222 "sha256" "b146a4fe4920c6e3bd59c93ebffb81b20d29b7ef0d19091a7e701ed9acbfaec3"}]}
```

```kotlin [field-property box="rectsl_scene_plans" name="code" path="rectsl_scene_plans_code_.kt"]
// Two scenes that differ only in numbers and colours, and a third with one more rect.
fun scene(x: Double, w: Double, colour: String, count: Int) =
    "#rectsl\n->wall 16 9 meters\n\"bar\" rect\n  $x 0 ->xy\n  $w 4 ->wh\n  $colour solid ->fill\n;\n" +
        "$count '(\n  \"bar\" ->select clone\n    i 1.5 * $x + 0 ->xy\n) repeat\n"
val narrow = scene(-7.0, 0.4, "0xff3010", 3)
val wide = scene(-6.0, 1.2, "0x1060ff", 7)
val moon = wide + "\"moon\" rect 5 3 ->xy 1 ->square ;\n"

val modes = [CodeBlendMode.STATIC, CodeBlendMode.RUNTIME, CodeBlendMode.MIX]
val text = [Triple("narrow / wide", narrow, wide), Triple("narrow / wide + moon", narrow, moon)].joinToString("\n") {
    (label, a, b) ->
    label +
        "\n" +
        modes.joinToString("") { mode ->
            val plan = planRectSLCodeBlend(a, b, CodeBlendOptions(mode = mode))
            "  " +
                plan.describe().lines().first() +
                "\n" +
                (if (plan.downgraded) "    " + plan.downgradeReason + "\n" else "")
        }
}
val half = planRectSLCodeBlend(narrow, wide, CodeBlendOptions(mode = CodeBlendMode.STATIC)).bake(0.5)
markdown("plans", "~~~\n$text~~~\n\nthe STATIC scene at t = 0.5:\n\n~~~\n$half~~~")
```

## 2. renderer

<!-- field-box id="agent_graphics_context" index="1" -->

```edn [field-box id="agent_graphics_context" role="properties"]
{"id" "agent_graphics_context" "index" 1 "name" "renderer" "parents" ["root"] "children" ["rectsl_scene"] "properties" {"children" #{#afield/box "rectsl_scene"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "agent_graphics_context_code_.kt" "lines" 15 "characters" 275 "sha256" "e90393b044932ad7e022f5505bec768466f0d819aaa553c877bfe061d981c6d2"}]}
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

## 3. rectsl_scene

<!-- field-box id="rectsl_scene" index="2" -->

```edn [field-box id="rectsl_scene" role="properties"]
{"id" "rectsl_scene" "index" 2 "name" "rectsl_scene" "parents" ["root" "agent_graphics_context"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "agent_graphics_context"} "name" "rectsl_scene" "_tombstone" false "frame" #afield/rect [380.0 200.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rectsl_scene_code_.kt" "lines" 65 "characters" 2225 "sha256" "d63594987554f167381aecf46c4305cfb50d3fcb828cdbeb2e35a8ee1d3e519f"}]}
```

```kotlin [field-property box="rectsl_scene" name="code" path="rectsl_scene_code_.kt"]
import afield.lang.rectsl.RECT_ANIMATION_VERTEX_SHADER
import afield.lang.rectsl.RectAnimationOracle
import afield.lang.rectsl.rectMaterialShaderCode
import afield.lang.rectsl.worldToClip
import afield.lang.rectsl.writeFrameToMesh

// Two looks for one scene: the same rects, different numbers and colours.
fun scene(x: Double, w: Double, colour: String, count: Int) =
    "#rectsl\n->wall 16 9 meters\n\"bar\" rect\n  $x 0 ->xy\n  $w 4 ->wh\n  $colour solid ->fill\n;\n" +
        "$count '(\n  \"bar\" ->select clone\n    i 1.5 * $x + 0 ->xy\n) repeat\n"
val narrow = scene(-7.0, 0.4, "0xff3010", 3)
val wide = scene(-6.0, 1.2, "0x1060ff", 7)

// The scene this box draws, as a keyframe slot holding RectSL code.
var program = RectAnimationOracle.compile(narrow).program!!
val scope = KeyframeScope()
scope.target(
    "scene",
    get = { null },
    set = { v -> program = RectAnimationOracle.compile((v as RectSLString).value).program!! },
)
scope.codeBlend = CodeBlendOptions(mode = CodeBlendMode.STATIC)
val a = scope.Key("scene" to RectSLString(narrow))
val b = scope.Key("scene" to RectSLString(wide))
println(scope.codeBlendPlans(a, b).getValue("scene").describe())

// Neither scene has a material, so one fragment serves every t.
once.vertex { RECT_ANIMATION_VERTEX_SHADER }
fragment = rectMaterialShaderCode(program).exampleFragmentShader!!

//%-

val module = moduleHere {
    blend = true
    depthTest = false
    primitiveType = triangles
}
val m = Mesh()
module += "scene" to m
renderer += "rectsl_keys_" + id.take(8) to module
m.push["worldToClip"] = program.wall.worldToClip()
m.push["wallWidth"] = program.wall.width.toFloat()
m.push["wallHeight"] = program.wall.height.toFloat()

var t = 0.5
var sweep = false
var shown = -1.0
controlGroup("blend") {
    slider("t", min = 0.0, max = 1.0, step = 0.01, initialValue = t) { t = it }
    checkbox("sweep", initialValue = sweep) { sweep = it }
}

var clock = 0.0
loop {
    clock += 1.0 / 60.0
    if (sweep) t = 0.5 - 0.5 * cos(clock)
    // STATIC is a new scene per t, so compile only when t moves.
    if (t != shown) {
        scope.interpolate(a, b, t)()
        shown = t
    }
    m.push["time"] = 0f
    program.writeFrameToMesh(0.0, m)
    true
}
```

