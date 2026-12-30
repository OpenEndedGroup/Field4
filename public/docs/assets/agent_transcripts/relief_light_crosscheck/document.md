# Field Document: relief_light_crosscheck

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. path tracing renderer

<!-- field-box id="rl_renderer" index="0" -->

```edn [field-box id="rl_renderer" role="properties"]
{"id" "rl_renderer" "index" 0 "name" "path tracing renderer" "parents" ["root"] "children" ["rl_trace"] "properties" {"children" #{#afield/box "rl_trace"} "parents" #{#afield/box "root"} "name" "path tracing renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 220.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rl_renderer_code_.kt" "lines" 10 "characters" 226 "sha256" "67483624aeed9a94c303b73f92f3ecda2775efb5735dc5ec0759b61e5aede8a0"}]}
```

```kotlin [field-property box="rl_renderer" name="code" path="rl_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
once.renderer {
    window = Window("Field · Relief light check")
    Renderer(window)
}
start(renderer::run)
```

## 2. relief against the tracer

<!-- field-box id="rl_trace" index="1" -->

```edn [field-box id="rl_trace" role="properties"]
{"id" "rl_trace" "index" 1 "name" "relief against the tracer" "parents" ["root" "rl_renderer"] "children" ["rl_sweep"] "properties" {"children" #{#afield/box "rl_sweep"} "parents" #{#afield/box "root" #afield/box "rl_renderer"} "name" "relief against the tracer" "_tombstone" false "frame" #afield/rect [320.0 140.0 280.0 70.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rl_trace_code_.kt" "lines" 83 "characters" 3679 "sha256" "6765f2bd0dc91880dce7487f4242552aa1a9329e39a6d7b60d488da183a7cb9c"}]}
```

```kotlin [field-property box="rl_trace" name="code" path="rl_trace_code_.kt"]
import afield.geometry.terrain.*
import afield.graphics.scene.fabricated.PathTraceEnvironment
import afield.graphics.scene.fabricated.PathTraceMaterial
import afield.graphics.scene.fabricated.PathTraceScene
import afield.graphics.scene.fabricated.PathTracingRenderer
import afield.graphics.scene.fabricated.importTriMesh

prop<PathTracingRenderer>(reliefTracer)
prop<Relief>(checkedRelief)

val targetSamples = 1024

// the mountains round Monte Cinto at zoom 12, about 28 m a sample
val hills =
    Heightmap.terrariumArea(zoom = 12, west = 8.80, south = 42.33, east = 9.00, north = 42.47)
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()
// three times as steep as they are, a sun 25 degrees up in the north-west
val relief = Relief(
    hills,
    ReliefStyle(sunAzimuth = 315.0, sunAltitude = 25.0, zScale = hills.trueZScale(3.0), aoRadius = 80.0),
)
checkedRelief = relief
println(
    "map ${hills.width} x ${hills.height}, zScale %.3f, sun ${relief.style.sunSize} degrees wide"
        .format(relief.style.zScale),
)

// the same terrain as triangles, one vertex per sample
val scene = PathTraceScene()
val ground = scene.material(PathTraceMaterial.plastic(0.6f, 0.6f, 0.6f, 0.8f))
val added = scene.importTriMesh(hills.reliefBlock(relief.style.zScale), ground)
println("mesh: ${added.triangleCount} triangles, top at y = %.2f".format(added.boundsMax.y))

// one tracer pixel per map sample; the integrator casts straight down, so no camera to set
reliefTracer =
    PathTracingRenderer(renderer, scene, PathTraceEnvironment.constant(1f), hills.width, hills.height).install()
reliefTracer.samplesPerFrame = 8
val reload = reliefTracer.reloadIntegrator(
    reliefLightIntegrator(reliefTracer.integratorSource(), relief, top = added.boundsMax.y + 10.0),
)
println("integrator: $reload")
reliefTracer.blitToScreen()

frames {
    while (reliefTracer.samples < targetSamples) frame()
    val traced = relief.tracedLight(reliefTracer.readLinear())
    val w = hills.width
    val h = hills.height
    val shadow = compareLight(relief.shadows, traced.sun, w, h, margin = 2, hit = traced.hit)
    val skyAgreement =
        compareLight(relief.ambientOcclusion, traced.sky, w, h, tolerance = 0.05, margin = 2, hit = traced.hit)
    println("traced ${reliefTracer.samples} rays per sample")
    println("shadows vs traced sun: $shadow")
    println("ambient occlusion vs traced sky: $skyAgreement")
    fun row(name: String, a: ReliefAgreement) =
        "| $name | %.4f | %+.4f | %.1f%% | %.1f%% |"
            .format(a.meanAbsolute, a.bias, a.within * 100, a.classAgreement * 100)
    markdown(
        channel = "agreement",
        text = listOf(
            "| ${reliefTracer.samples} rays a sample | mean abs diff | bias | within tolerance | same side of 0.5 |",
            "|---|---|---|---|---|",
            row("shadows vs traced sun (tolerance 0.1)", shadow),
            row("occlusion vs traced sky (tolerance 0.05)", skyAgreement),
        ).joinToString("\n"),
    )
    // three panels a row, each about 600 pixels: the relief, the trace, and where they differ
    val shadows = besides(
        greyImage(relief.shadows, w, h),
        greyImage(traced.sun, w, h),
        lightDifferenceImage(relief.shadows, traced.sun, w, h),
    ).scaledTo(1824)
    showImage(shadows.pixels, shadows.width, shadows.height, "shadows")
    val sky = besides(
        greyImage(relief.ambientOcclusion, w, h),
        greyImage(traced.sky, w, h),
        lightDifferenceImage(relief.ambientOcclusion, traced.sky, w, h, full = 0.2),
    ).scaledTo(1824)
    showImage(sky.pixels, sky.width, sky.height, "sky")
    println("relief light check done")
}
```

## 3. sweep the sun and the sky

<!-- field-box id="rl_sweep" index="2" -->

```edn [field-box id="rl_sweep" role="properties"]
{"id" "rl_sweep" "index" 2 "name" "sweep the sun and the sky" "parents" ["root" "rl_trace"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "rl_trace"} "name" "sweep the sun and the sky" "_tombstone" false "frame" #afield/rect [2300.0 140.0 280.0 70.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rl_sweep_code_.kt" "lines" 44 "characters" 2213 "sha256" "ea72adba303b3b73442b5d17afb49a67716efef394dd4c6af24052a30ee7864b"}]}
```

```kotlin [field-property box="rl_sweep" name="code" path="rl_sweep_code_.kt"]
import afield.geometry.terrain.*
import afield.graphics.scene.fabricated.PathTracingRenderer

prop<PathTracingRenderer>(reliefTracer)
prop<Relief>(checkedRelief)

val samplesPerSun = 256
val base = checkedRelief
val cols = base.map.width
val rowsOfMap = base.map.height
val tracer = reliefTracer
val top = (base.map.data.max() - base.map.seaLevel) * base.style.zScale + 10.0

frames {
    // the transcript launches this box while the first is still tracing: let it finish
    while (tracer.samples < 1024) frame()
    repeat(3) { frame() }
    val rows = mutableListOf(
        "| sun altitude | sun width | shadow mean abs diff | bias | same side of 0.5 |",
        "|---|---|---|---|---|",
    )
    var last: ReliefTracedLight? = null
    for ((altitude, width) in listOf(10.0 to 2.0, 25.0 to 0.0, 25.0 to 2.0, 25.0 to 8.0, 45.0 to 2.0)) {
        val relief = Relief(base.map, base.style.copy(sunAltitude = altitude, sunSize = width), base.ambientOcclusion)
        tracer.reloadIntegrator(reliefLightIntegrator(tracer.integratorSource(), relief, top))
        frame()
        while (tracer.samples < samplesPerSun) frame()
        val traced = relief.tracedLight(tracer.readLinear())
        last = traced
        val a = compareLight(relief.shadows, traced.sun, cols, rowsOfMap, margin = 2, hit = traced.hit)
        rows +=
            "| $altitude° | $width° | %.4f | %+.4f | %.1f%% |".format(a.meanAbsolute, a.bias, a.classAgreement * 100)
    }
    markdown(channel = "sun sweep", text = rows.joinToString("\n"))
    val traced = last!!
    val aoRows = mutableListOf("| directions | radius | mean abs diff | bias | within 0.05 |", "|---|---|---|---|---|")
    for ((directions, radius) in listOf(16 to 30.0, 16 to 80.0, 16 to 400.0, 64 to 400.0)) {
        val ao = Relief(base.map, base.style.copy(aoDirections = directions, aoRadius = radius)).ambientOcclusion
        val a = compareLight(ao, traced.sky, cols, rowsOfMap, tolerance = 0.05, margin = 2, hit = traced.hit)
        aoRows += "| $directions | $radius | %.4f | %+.4f | %.1f%% |".format(a.meanAbsolute, a.bias, a.within * 100)
    }
    markdown(channel = "sky sweep", text = aoRows.joinToString("\n"))
    println("relief sweep done")
}
```

