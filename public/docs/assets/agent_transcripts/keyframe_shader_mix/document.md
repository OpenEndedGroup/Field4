# Field Document: keyframe_shader_mix

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. shader_mix_plans

<!-- field-box id="shader_mix_plans" index="0" -->

### Narrative

From `code`

Two looks that differ only in numbers, a third that differs in structure.

```edn [field-box id="shader_mix_plans" role="properties"]
{"id" "shader_mix_plans" "index" 0 "name" "shader_mix_plans" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "shader_mix_plans" "_tombstone" false "frame" #afield/rect [40.0 200.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "shader_mix_plans_code_.kt" "lines" 29 "characters" 1649 "sha256" "d58a825c15c654de477e62acd2a8d139a3a40db8bebd203bc8c60fcb7044008d"}]}
```

```kotlin [field-property box="shader_mix_plans" name="code" path="shader_mix_plans_code_.kt"]
// Two looks that differ only in numbers, a third that differs in structure.
fun look(body: String, extra: String = "") =
    "#version 450\nlayout(location = 0) in vec2 uv;\nlayout(location = 0) out vec4 uFragColor;\n" +
        "layout(push_constant) uniform Controls { vec4 keyframeBlend; } pc;\n$extra\nvoid main() {\n$body\n}"
val narrow = look("    float s = step(0.5, fract(uv.x * 6.0));\n    uFragColor = vec4(s, s * 0.55, 0.1, 1.0);")
val wide = look("    float s = step(0.5, fract(uv.x * 2.0));\n    uFragColor = vec4(s * 0.2, s * 0.6, 1.0, 1.0);")
val disc = look("    float d = length(uv - vec2(0.5));\n    uFragColor = vec4(vec3(1.0 - step(0.3, d)), 1.0);")
val elsewhere = look("    uFragColor = vec4(normal, 1.0);", extra = "layout(location = 1) in vec3 normal;")

val rows = [
    Triple("narrow / wide", narrow, wide),
    Triple("narrow / disc", narrow, disc),
    Triple("narrow / elsewhere", narrow, elsewhere),
]
val modes = [CodeBlendMode.STATIC, CodeBlendMode.RUNTIME, CodeBlendMode.MIX]
val text =
    rows.joinToString("\n") { (label, a, b) ->
        label +
            "\n" +
            modes.joinToString("") { mode ->
                val plan = planGlslCodeBlend(a, b, CodeBlendOptions(mode = mode))
                "  " +
                    plan.describe().lines().first() +
                    "\n" +
                    (if (plan.downgraded) "    " + plan.downgradeReason + "\n" else "")
            }
    }
val runtime = planGlslCodeBlend(narrow, wide, CodeBlendOptions(mode = CodeBlendMode.RUNTIME)).runtimeSource
markdown("plans", "~~~\n$text~~~\n\nthe RUNTIME shader for narrow / wide:\n\n~~~\n$runtime\n~~~")
```

## 2. renderer

<!-- field-box id="agent_graphics_context" index="1" -->

```edn [field-box id="agent_graphics_context" role="properties"]
{"id" "agent_graphics_context" "index" 1 "name" "renderer" "parents" ["root"] "children" ["shader_mix"] "properties" {"children" #{#afield/box "shader_mix"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "agent_graphics_context_code_.kt" "lines" 15 "characters" 275 "sha256" "e90393b044932ad7e022f5505bec768466f0d819aaa553c877bfe061d981c6d2"}]}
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

## 3. shader_mix

<!-- field-box id="shader_mix" index="2" -->

### Narrative

From `code`

A quad over the whole window, drawn by this box's vertex and fragment.

```edn [field-box id="shader_mix" role="properties"]
{"id" "shader_mix" "index" 2 "name" "shader_mix" "parents" ["root" "agent_graphics_context"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "agent_graphics_context"} "name" "shader_mix" "_tombstone" false "frame" #afield/rect [380.0 200.0 300.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "shader_mix_vertex_.glsl" "lines" 9 "characters" 161 "sha256" "61a31d2981eda4519edc8cfa147f029a87a873e26ea24817dfb27e2b8648034b"} {"name" "fragment" "language" "glsl" "path" "shader_mix_fragment_.glsl" "lines" 10 "characters" 299 "sha256" "e77a4dbe2eb0ba568507d0991cfebb535985fabe66384e15d67692b0bf7f1860"} {"name" "code" "language" "kotlin" "path" "shader_mix_code_.kt" "lines" 37 "characters" 1666 "sha256" "860241016aa6cd4822afe6b02b09e2a1ab783a4091095edbd4656dbb22e0d3fe"}]}
```

```glsl [field-property box="shader_mix" name="vertex" path="shader_mix_vertex_.glsl"]
#version 450
layout(location = 0) in vec3 pos;
layout(location = 0) out vec2 uv;

void main()
{
    uv = pos.xy * 0.5 + 0.5;
    gl_Position = vec4(pos, 1.0);
}
```

```glsl [field-property box="shader_mix" name="fragment" path="shader_mix_fragment_.glsl"]
#version 450
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 uFragColor;
layout(push_constant) uniform Controls {
    vec4 keyframeBlend;
} pc;
void main() {
    float s = step(0.5, fract(uv.x * 6.0));
    uFragColor = vec4(mix(vec3(0.1, 0.04, 0.0), vec3(1.0, 0.55, 0.1), s), 1.0);
}
```

```kotlin [field-property box="shader_mix" name="code" path="shader_mix_code_.kt"]
// A quad over the whole window, drawn by this box's vertex and fragment.
val module = moduleHere { primitiveType = triangles }
val quad = Mesh()
module += "quad" to quad
renderer += module
quad.set(4, 6) {
    pos.add(-1, -1, 0, 1, -1, 0, 1, 1, 0, -1, 1, 0)
    tri.add(0, 1, 2, 0, 2, 3)
}

// The two looks share everything outside main(): the same in, out and push constant.
val head =
    "#version 450\nlayout(location = 0) in vec2 uv;\nlayout(location = 0) out vec4 uFragColor;\n" +
        "layout(push_constant) uniform Controls { vec4 keyframeBlend; } pc;\n"
val stripes =
    head +
        "void main() {\n    float s = step(0.5, fract(uv.x * 6.0));\n" +
        "    uFragColor = vec4(mix(vec3(0.1, 0.04, 0.0), vec3(1.0, 0.55, 0.1), s), 1.0);\n}\n"
val disc =
    head +
        "void main() {\n    float d = length(uv - vec2(0.5));\n" +
        "    float inside = 1.0 - smoothstep(0.28, 0.3, d);\n" +
        "    uFragColor = vec4(mix(vec3(0.0, 0.03, 0.12), vec3(0.2, 0.6, 1.0), inside), 1.0);\n}\n"

// Key this box's fragment, and the push constant a MIX reads t from.
val scope = KeyframeScope()
scope.shader(thisBox, "fragment")
// The push constant is bound per mesh, so the blend lane writes the quad's binding.
scope.target("keyframeBlend", get = { null }, set = { v -> quad.keyframeBlend = { v as Vector4f } })
scope.codeBlend = CodeBlendOptions(mode = CodeBlendMode.MIX)

val a = scope.Key("fragment" to GlslString(stripes))
val b = scope.Key("fragment" to GlslString(disc))
val half = scope.interpolate(a, b, 0.5)
half()
println(scope.codeBlendPlans(a, b).getValue("fragment").describe())
println("keyframeBlend = " + half["keyframeBlend"])
```

