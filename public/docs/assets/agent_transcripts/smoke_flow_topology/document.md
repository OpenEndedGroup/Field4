# Field Document: smoke_flow_topology

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="sft_renderer" index="0" -->

```edn [field-box id="sft_renderer" role="properties"]
{"id" "sft_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["sft_smoke"] "properties" {"children" #{#afield/box "sft_smoke"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "sft_renderer_code_.kt" "lines" 14 "characters" 472 "sha256" "7128bb26f9f4dfbc2e998a2649bd0cd90d9b33e59620611639fcfc1f2b9c582b"}]}
```

```kotlin [field-property box="sft_renderer" name="code" path="sft_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
Options.profiling = false
// once: re-running this box keeps the existing window and renderer
once.renderer {
    window = Window("Smoke flow topology", initialDimensions = Rect(80.0, 80.0, 512.0, 768.0))
    Renderer(window)
}
println("renderer ready")
// the frame loop runs as this box's coroutine; stopping the box stops rendering
start(renderer::run)
```

## 2. box of smoke

<!-- field-box id="sft_smoke" index="1" -->

### Narrative

From `code`

Smoke rising in a closed box. Every frame the velocity is carried along by itself,
pushed up by heat and down by the smoke's weight, and then made divergence-free by
a pressure solve: the Jacobi sweeps find the pressure whose gradient cancels every
cell's net inflow or outflow. Turn the sweeps down to 0 and the smoke stops
behaving like a fluid: nothing pushes back, so it piles up instead of rolling.
The grid is 256 x 384 cells, half the window's pixels on each side.

```edn [field-box id="sft_smoke" role="properties"]
{"id" "sft_smoke" "index" 1 "name" "box of smoke" "parents" ["root" "sft_renderer"] "children" ["sft_topology"] "properties" {"children" #{#afield/box "sft_topology"} "parents" #{#afield/box "root" #afield/box "sft_renderer"} "name" "box of smoke" "_tombstone" false "frame" #afield/rect [340.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "sft_smoke_code_.kt" "lines" 30 "characters" 1300 "sha256" "a951fac84ccc3d2e6f7e364b72d9f3bc7dd503b71e71721c0c2ceca332182ab0"}]}
```

```kotlin [field-property box="sft_smoke" name="code" path="sft_smoke_code_.kt"]
/*
Smoke rising in a closed box. Every frame the velocity is carried along by itself,
pushed up by heat and down by the smoke's weight, and then made divergence-free by
a pressure solve: the Jacobi sweeps find the pressure whose gradient cancels every
cell's net inflow or outflow. Turn the sweeps down to 0 and the smoke stops
behaving like a fluid: nothing pushes back, so it piles up instead of rolling.
The grid is 256 x 384 cells, half the window's pixels on each side.
*/
prop<ShaderSmokeSystem>(smoke) = ShaderSmokeSystem() {
    width = 256
    height = 384
    pressureIterations = 40
}

// this installs the editable velocity step in this box's fragment tab
smoke.installInto()

slider("pressure sweeps", min = 0.0, max = 200.0, step = 1.0, initialValue = 40.0) {
    smoke.settings.pressureIterations = it.toInt()
}
slider("buoyancy", min = 0.0, max = 0.05, step = 0.001, initialValue = 0.012) {
    smoke.settings.buoyancy = it.toFloat()
}
slider("vorticity confinement", min = 0.0, max = 1.0, step = 0.01, initialValue = 0.25) {
    smoke.settings.vorticity = it.toFloat()
}
// 0 smoke, 1 density, 2 temperature, 3 velocity, 4 pressure, 5 divergence, 6 curl
slider("view", min = 0.0, max = 6.0, step = 1.0, initialValue = 0.0) {
    smoke.settings.view = SmokeView.entries[it.toInt()]
}
```

## 3. topology of the plume

<!-- field-box id="sft_topology" index="2" -->

```edn [field-box id="sft_topology" role="properties"]
{"id" "sft_topology" "index" 2 "name" "topology of the plume" "parents" ["root" "sft_smoke"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "sft_smoke"} "name" "topology of the plume" "_tombstone" false "frame" #afield/rect [340.0 160.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "sft_topology_code_.kt" "lines" 50 "characters" 2401 "sha256" "4f2efffba436e77f77e16c75fa03e6ed78c7e264401a1a0426f8f5e59bcc89a0"}]}
```

```kotlin [field-property box="sft_topology" name="code" path="sft_topology_code_.kt"]
import afield.geometry.topology.vectorfield.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/*
The skeleton of the smoke's flow. The velocity is read back from the GPU as an image,
one pixel per cell, blurred, and VectorFieldTopology finds where it stops and the
separatrices between those points. Three moments of the projected flow as the plume rises, then
the same last moment before the pressure solve, which still has sources and sinks.
*/

fun panel(s: SmokeFlow): Pair<String, Img> {
    // the raw grid is full of cell-sized eddies; blurred, only the rolls of the plume remain
    val raw = VectorFieldTopology.compute(s.flow, minStrength = 0.03).criticalPoints.size
    val topology =
        VectorFieldTopology.compute(s.flow.gaussianBlur(3.0), minStrength = 0.01, maxLength = 400.0, minSpeed = 0.05)
    val counts = topology.criticalPoints.groupingBy { it.type }.eachCount()
    println(
        "frame ${s.frame} ${if (s.projected) "projected" else "before projection"}: " +
            "${topology.criticalPoints.size} points $counts (raw $raw), ${topology.separatrices.size} separatrices, " +
            "readback %.1f ms + %.1f ms".format(s.gpuMillis, s.convertMillis),
    )
    val smoke =
        Img.generateRGB(s.flow.width, s.flow.height) { x, y ->
            val d = s.density.at(x, y)
            val g = 0.6f * d / (0.4f + d)
            Triple(g, g, g)
        }
    val lines =
        topology.streamlines(spacing = 8.0, length = 12.0, minSpeed = 0.05) +
            topology.toFLines() +
            topology.criticalPointsFLine(4.0)
    // a caption longer than about 32 characters is cut off under a 512-pixel panel
    val n = topology.criticalPoints.size
    val label = if (s.projected) "frame ${s.frame}: $n points / $raw raw" else "frame ${s.frame} pre-solve: $n points"
    return label to smoke.drawFLines(lines, scale = 2.0)
}

frames {
    val reads = mutableListOf<SmokeFlow>()
    for (wait in [100, 100, 200]) {
        repeat(wait) { frame() }
        reads += smoke.readFlow().await()
        println("read frame ${reads.last().frame}")
    }
    reads += smoke.readFlow(projected = false).await()
    // the analysis takes seconds per frame, so it runs off the frame loop
    val panels = withContext(Dispatchers.Default) { reads.map { panel(it) } }
    showImgGrid(*panels.toTypedArray(), columns = 4, cellSide = 512)
}
```

