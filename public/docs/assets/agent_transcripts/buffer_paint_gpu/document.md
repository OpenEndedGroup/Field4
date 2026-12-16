# Field Document: buffer_paint_gpu

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="bpg_renderer" index="0" -->

```edn [field-box id="bpg_renderer" role="properties"]
{"id" "bpg_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["bpg_sim"] "properties" {"children" #{#afield/box "bpg_sim"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bpg_renderer_code_.kt" "lines" 12 "characters" 264 "sha256" "4c83f494b0aca0e17c76bf11d825d1ef8383df8b43bf86a7bce1eba1e0d6ea5a"}]}
```

```kotlin [field-property box="bpg_renderer" name="code" path="bpg_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
Options.profiling = false
once.renderer {
    window = Window("buffer paint")
    Renderer(window)
}
println("renderer ready")
start(renderer::run)
```

## 2. Gray-Scott on the GPU, paintable

<!-- field-box id="bpg_sim" index="1" -->

```edn [field-box id="bpg_sim" role="properties"]
{"id" "bpg_sim" "index" 1 "name" "Gray-Scott on the GPU, paintable" "parents" ["root" "bpg_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "bpg_renderer"} "name" "Gray-Scott on the GPU, paintable" "_tombstone" false "frame" #afield/rect [40.0 200.0 340.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bpg_sim_code_.kt" "lines" 99 "characters" 4174 "sha256" "59f13d419338929f4038b73c2cc9249740b0ead3be8d78f7475fdd241bcaff6a"}]}
```

```kotlin [field-property box="bpg_sim" name="code" path="bpg_sim_code_.kt"]
val W = 256
val H = 256

// The engine's own Gray-Scott: two storage buffers it steps between, and a draw into the window.
// Re-running this box makes a new engine and releases the last one's buffers.
val rd = ReactionDiffusionGpu(RD_GRAY_SCOTT, width = W, height = H, name = "rd-buffer-paint")
rd.preset("worms")
rd.substeps = 8
rd.upload(FloatArray(W * H * 4) { if (it % 4 == 0) 1f else 0f }) // u = 1, v = 0 everywhere
rd.installInto()
prop<ReactionDiffusionGpu>(bpEngine) = rd

/*
Editing the live state. rd.edit { } queues an edit; the engine pauses stepping until every
frame that might still use its buffers has finished, maps the buffer the shader reads, runs
the edit on a BufferCanvas over that memory (four floats a cell: u, v, unused, unused),
copies it into the other half, and steps on from the edited cells.
*/
fun edit(op: BufferCanvas.() -> Unit) = rd.edit(op)
edit { paint(128.0, 128.0, radius = 6.0, value = floatArrayOf(0.5f, 0.25f), hardness = 1.0) }

/*
The drawing layer. A frame on the canvas stands for the buffer, two world units per cell,
and a space maps it to cell coordinates. Gestures become edits.
*/
val pad = 2.0 * W
notation {
    frame("gpu buffer", frame.x + frame.w + 460, frame.y, pad, 2.0 * H)
}
val cells = notation.space("gpu buffer", x = 0.0..W.toDouble(), y = 0.0..H.toDouble())
fun cellRect(m: Mark): CellRect {
    val a = cells.toSpace(vec(m.bounds.x, m.bounds.y))
    val b = cells.toSpace(vec(m.bounds.x + m.bounds.w, m.bounds.y + m.bounds.h))
    return CellRect(a.x.toInt(), a.y.toInt(), maxOf(1, (b.x - a.x).toInt()), maxOf(1, (b.y - a.y).toInt()))
}
val log = mutableListOf<String>()
fun note(s: String) {
    log += s
    markdown("gestures", log.takeLast(8).joinToString("\n\n"))
}

// A freehand stroke paints: v = 0.25 under the brush, which the reaction grows.
notation.onStroke { s ->
    val path = s.points.map { cells.toSpace(it).let { p -> p.x.toDouble() to p.y.toDouble() } }
    edit { stroke(path, radius = 3.0, value = floatArrayOf(0.5f, 0.25f), opacity = 0.8) }
    note("stroke: painted ${path.size} points")
}
// A rectangle blurs what is under it, an ellipse erases it back to u = 1, v = 0.
val handled = mutableSetOf<String>()
notation.onChange { e ->
    for (m in e.added + e.updated) {
        if (m.id in handled || m.box != null) continue
        val r = cellRect(m)
        if (r.w < 3 || r.h < 3) continue
        when (m.kind) {
            MarkType.RECTANGLE -> {
                handled += m.id
                edit { blur(r, sigma = 3.0) }
                note("rectangle: blurred $r")
            }
            MarkType.ELLIPSE -> {
                handled += m.id
                edit { fill(r, floatArrayOf(1f, 0f, 0f, 0f)) }
                note("ellipse: erased $r")
            }
            else -> {}
        }
    }
}
// An arrow from inside a rectangle copies that rectangle to the arrow's end.
notation.onArrow { a ->
    val start = a.start ?: return@onArrow
    val end = a.end ?: return@onArrow
    val source = notation.marks.firstOrNull {
        it.kind == MarkType.RECTANGLE &&
            start.x in it.bounds.x..(it.bounds.x + it.bounds.w) &&
            start.y in it.bounds.y..(it.bounds.y + it.bounds.h)
    } ?: return@onArrow
    val r = cellRect(source)
    val to = cells.toSpace(end)
    edit { clone(r, to.x.toInt() - r.w / 2, to.y.toInt() - r.h / 2) }
    note("arrow: copied $r to (${to.x.toInt()}, ${to.y.toInt()})")
}

// Edits from code go through the same queue: two seeds that will meet.
edit { paint(60.0, 60.0, radius = 5.0, value = floatArrayOf(0.5f, 0.25f), hardness = 1.0) }
edit { paint(200.0, 190.0, radius = 5.0, value = floatArrayOf(0.5f, 0.25f), hardness = 1.0) }

// A readback of the same buffer every two seconds, v drawn unscaled over 0..0.5.
frames {
    while (true) {
        val s = snapshot(rd)
        val view = bufferCanvas(s.field("v").data, width = W)
        view.map = ValueMap.Linear(0.0, 0.5)
        val row60 = (48..72 step 4).joinToString(" ") { x -> view[x, 60].f3 }
        display("state", view.toHTML() + "<pre>${s.steps} steps\nv along row 60, x = 48..72 step 4: $row60</pre>")
        repeat(120) { frame() }
    }
}
```

