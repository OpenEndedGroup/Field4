# Field Document: box_of_smoke

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="smoke_renderer" index="0" -->

```edn [field-box id="smoke_renderer" role="properties"]
{"id" "smoke_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["smoke_box"] "properties" {"children" #{#afield/box "smoke_box"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "smoke_renderer_code_.kt" "lines" 14 "characters" 465 "sha256" "3463f080c5fcd0d38344e48be4eaf166d7ab0142943b74e45dfa84f80b2b25b1"}]}
```

```kotlin [field-property box="smoke_renderer" name="code" path="smoke_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
Options.profiling = false
// once: re-running this box keeps the existing window and renderer
once.renderer {
    window = Window("Box of smoke", initialDimensions = Rect(80.0, 80.0, 512.0, 768.0))
    Renderer(window)
}
println("renderer ready")
// the frame loop runs as this box's coroutine; stopping the box stops rendering
start(renderer::run)
```

## 2. box of smoke

<!-- field-box id="smoke_box" index="1" -->

### Narrative

From `code`

Smoke rising in a closed box. Every frame the velocity is carried along by itself,
pushed up by heat and down by the smoke's weight, and then made divergence-free by
a pressure solve: the Jacobi sweeps find the pressure whose gradient cancels every
cell's net inflow or outflow. Turn the sweeps down to 0 and the smoke stops
behaving like a fluid: nothing pushes back, so it piles up instead of rolling.
The grid is 256 x 384 cells, half the window's pixels on each side.

```edn [field-box id="smoke_box" role="properties"]
{"id" "smoke_box" "index" 1 "name" "box of smoke" "parents" ["root" "smoke_renderer"] "children" ["smoke_measure" "smoke_solvers"] "properties" {"children" #{#afield/box "smoke_measure" #afield/box "smoke_solvers"} "parents" #{#afield/box "root" #afield/box "smoke_renderer"} "name" "box of smoke" "_tombstone" false "frame" #afield/rect [340.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "smoke_box_code_.kt" "lines" 34 "characters" 1528 "sha256" "9301ea1037a20389c0d3f22ad8645c7439c86b48996abb049b2453d3521ffec6"}]}
```

```kotlin [field-property box="smoke_box" name="code" path="smoke_box_code_.kt"]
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
// 0 Jacobi sweeps, 1 multigrid V-cycles (two per frame by default)
slider("pressure solver", min = 0.0, max = 1.0, step = 1.0, initialValue = 0.0) {
    smoke.settings.pressureSolver = SmokePressureSolver.entries[it.toInt()]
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

## 3. measure divergence

<!-- field-box id="smoke_measure" index="2" -->

### Narrative

From `code`

Measures the projection. For each sweep count, the solve starts from zero pressure
(no warm start), runs a few frames, and then one frame's velocity is read back
before and after the projection; the divergence of both is recomputed on the CPU.
The last row is the running setting, 40 sweeps starting from the previous frame's
pressure, which is what the picture uses.

```edn [field-box id="smoke_measure" role="properties"]
{"id" "smoke_measure" "index" 2 "name" "measure divergence" "parents" ["root" "smoke_box"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "smoke_box"} "name" "measure divergence" "_tombstone" false "frame" #afield/rect [340.0 160.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "smoke_measure_code_.kt" "lines" 35 "characters" 1307 "sha256" "24bb29a33fb6749b27c71136db546cb8cd1faabd12fa193e654ae849e76ca56e"}]}
```

```kotlin [field-property box="smoke_measure" name="code" path="smoke_measure_code_.kt"]
/*
Measures the projection. For each sweep count, the solve starts from zero pressure
(no warm start), runs a few frames, and then one frame's velocity is read back
before and after the projection; the divergence of both is recomputed on the CPU.
The last row is the running setting, 40 sweeps starting from the previous frame's
pressure, which is what the picture uses.
*/
val sweeps = [0, 1, 4, 16, 40, 160]
val running = smoke.settings.pressureIterations

frames {
    val rows = mutableListOf<SmokeDivergenceReport>()
    for (n in sweeps) {
        smoke.settings.warmStart = false
        smoke.settings.pressureIterations = n
        repeat(3) { frame() }
        rows += smoke.measureDivergence().await()
    }
    smoke.settings.warmStart = true
    smoke.settings.pressureIterations = running
    repeat(60) { frame() }
    rows += smoke.measureDivergence().await()

    rows.forEach { println("$it") }
    val table =
        rows.joinToString("\n") { r ->
            "| ${r.iterations}${if (r.warmStart) " warm" else ""} | %.2e | %.2e | %.0f× |"
                .format(r.rmsBefore, r.rmsAfter, r.reduction)
        }
    markdown(
        "divergence",
        "| sweeps | rms div before | rms div after | reduction |\n| --- | --- | --- | --- |\n$table",
    )
    displayOpen("divergence")
}
```

## 4. jacobi vs multigrid

<!-- field-box id="smoke_solvers" index="3" -->

### Narrative

From `code`

Compares the two pressure solvers at a cold start, where Jacobi is weakest: its sweeps
only pass information one cell per sweep, so the large-scale part of the divergence
lingers. A multigrid V-cycle smooths, hands the leftover error to a grid half the size,
and so on down to a few cells, then interpolates the corrections back up. For each
setting this measures the divergence left after one frame's projection, and the GPU time
of the pressure passes (sampled every 60 frames; the median of three), and plots one
against the other. Then, warm-started, it quadruples the buoyancy for one frame and
measures that frame, the case where last frame's pressure is the least help.

```edn [field-box id="smoke_solvers" role="properties"]
{"id" "smoke_solvers" "index" 3 "name" "jacobi vs multigrid" "parents" ["root" "smoke_box"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "smoke_box"} "name" "jacobi vs multigrid" "_tombstone" false "frame" #afield/rect [340.0 280.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "smoke_solvers_code_.kt" "lines" 61 "characters" 3015 "sha256" "243bf214b6edffcb5208583e8978d8e72df1db62f7b1e566c218b5be4512feed"}]}
```

```kotlin [field-property box="smoke_solvers" name="code" path="smoke_solvers_code_.kt"]
/*
Compares the two pressure solvers at a cold start, where Jacobi is weakest: its sweeps
only pass information one cell per sweep, so the large-scale part of the divergence
lingers. A multigrid V-cycle smooths, hands the leftover error to a grid half the size,
and so on down to a few cells, then interpolates the corrections back up. For each
setting this measures the divergence left after one frame's projection, and the GPU time
of the pressure passes (sampled every 60 frames; the median of three), and plots one
against the other. Then, warm-started, it quadruples the buoyancy for one frame and
measures that frame, the case where last frame's pressure is the least help.
*/
val jacobi = [10, 20, 40, 80, 160]
val cycles = [1, 2, 3, 4]
val s = smoke.settings
val running = s.pressureSolver to s.pressureIterations

frames {
    suspend fun measure(solver: SmokePressureSolver, n: Int): Pair<SmokeDivergenceReport, Double> {
        s.warmStart = false
        s.pressureSolver = solver
        if (solver == SmokePressureSolver.MULTIGRID) s.multigridCycles = n else s.pressureIterations = n
        repeat(65) { frame() }
        val ms = (1..3).map {
            repeat(61) { frame() }
            smoke.pressureMilliseconds ?: Double.NaN
        }
        return smoke.measureDivergence().await() to ms.sorted()[1]
    }
    val j = jacobi.map { measure(SmokePressureSolver.JACOBI, it) }
    val m = cycles.map { measure(SmokePressureSolver.MULTIGRID, it) }
    (j + m).forEach { (r, ms) -> println("$r; GPU %.2f ms".format(ms)) }

    s.warmStart = true
    for ((solver, n) in [SmokePressureSolver.JACOBI to 40, SmokePressureSolver.MULTIGRID to 2]) {
        s.pressureSolver = solver
        if (solver == SmokePressureSolver.MULTIGRID) s.multigridCycles = n else s.pressureIterations = n
        repeat(120) { frame() }
        val steady = smoke.measureDivergence().await()
        val buoyancy = s.buoyancy
        s.buoyancy = buoyancy * 4
        val jump = smoke.measureDivergence().await()
        s.buoyancy = buoyancy
        println(
            "warm ${solver.name.lowercase()} $n: steady ${"%.2e".format(steady.rmsAfter)}, buoyancy x4 ${"%.2e".format(jump.rmsAfter)}",
        )
    }
    s.pressureSolver = running.first
    s.pressureIterations = running.second

    val chart = Chart(
        title = "divergence left for the GPU time spent",
        xLabel = "pressure passes, GPU ms",
        yLabel = "rms divergence after",
        note = "cold start, 256 × 384",
    ).also { it.yKind = ScaleKind.LOG }
        .line("Jacobi, 10 to 160 sweeps", j.map { it.second }, j.map { it.first.rmsAfter.toDouble() })
        .points("Jacobi, 10 to 160 sweeps", j.map { it.second }, j.map { it.first.rmsAfter.toDouble() })
        .line("multigrid, 1 to 4 V-cycles", m.map { it.second }, m.map { it.first.rmsAfter.toDouble() })
        .points("multigrid, 1 to 4 V-cycles", m.map { it.second }, m.map { it.first.rmsAfter.toDouble() })
    display("solvers", chart)
    displayOpen("solvers")
}
```

