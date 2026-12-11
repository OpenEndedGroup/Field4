# Field Document: four_barrier_timeline

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 6 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="bt_renderer" index="0" -->

```edn [field-box id="bt_renderer" role="properties"]
{"id" "bt_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["bt_scene" "bt_capture" "bt_timeline" "bt_carry"] "properties" {"children" #{#afield/box "bt_scene" #afield/box "bt_capture" #afield/box "bt_timeline" #afield/box "bt_carry"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bt_renderer_code_.kt" "lines" 12 "characters" 262 "sha256" "14f14fd87bcf7e8004fe4bb64ff7f32ffeffbcf3aff4ee6d31db577da7d49af7"}]}
```

```kotlin [field-property box="bt_renderer" name="code" path="bt_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
Options.profiling = false
once.renderer {
    window = Window("Pass chain")
    Renderer(window)
}
println("renderer ready")
start(renderer::run)
```

## 2. scene

<!-- field-box id="bt_scene" index="1" -->

### Narrative

From `code`

`afield.graphics.scene.fabricated` is not among a box's automatic imports, unlike `afield.graphics.scene`.

```edn [field-box id="bt_scene" role="properties"]
{"id" "bt_scene" "index" 1 "name" "scene" "parents" ["root" "bt_renderer"] "children" ["bt_chain"] "properties" {"children" #{#afield/box "bt_chain"} "parents" #{#afield/box "root" #afield/box "bt_renderer"} "name" "scene" "_tombstone" false "frame" #afield/rect [340.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bt_scene_code_.kt" "lines" 34 "characters" 1161 "sha256" "e08d8b0c1dd61542e55fda68ec938119c883d5fda1df47ecf8fad0622a22245c"}]}
```

```kotlin [field-property box="bt_scene" name="code" path="bt_scene_code_.kt"]
// `afield.graphics.scene.fabricated` is not among a box's automatic imports, unlike `afield.graphics.scene`.
import afield.graphics.scene.fabricated.StandardRenderer
import afield.graphics.scene.fabricated.applyScenePlan

prop<StandardRenderer.Bundle>(bundle)

once.bundle {
    val b = StandardRenderer.build(
        renderer,
        StandardRenderer.Config(
            renderWidth = 1024,
            renderHeight = 1024,
            backgroundColor = Vector3f(0.09f, 0.10f, 0.13f),
        ),
    )
    b.scene.camera.at.set(0f, 1.5f, -4.2f)
    b.scene.camera.target.set(0f, 0f, 0f)
    b.scene.lightDirection.set(Vector3f(-0.5f, -1f, -0.3f).normalize())
    b.scene.lightIntensity = 3.4f
    b.scene.shadowStrength = 1f
    b.scene.aoStrength = 0.8f

    for (ix in -2..2) {
        for (iz in -2..2) {
            b.registerSphere(name = "ball-$ix-$iz", radius = 0.3f, slices = 24, stacks = 24, renderer = renderer)
                .setModel(Matrix4f().translate(ix * 0.85f, 0f, iz * 0.85f))
        }
    }
    b.applyScenePlan()
    b.present(renderer = renderer)
    b.attachTo(renderer)
    b
}
println("scene ready: ${bundle.postStack.names()}")
```

## 3. pass chain

<!-- field-box id="bt_chain" index="2" -->

```edn [field-box id="bt_chain" role="properties"]
{"id" "bt_chain" "index" 2 "name" "pass chain" "parents" ["root" "bt_scene"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "bt_scene"} "name" "pass chain" "_tombstone" false "frame" #afield/rect [640.0 40.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bt_chain_code_.kt" "lines" 36 "characters" 1301 "sha256" "c9bd3f8c8827dfd67eb1689e9d5333a1d7c84032a1fa1e2a5d7a65347d3613e9"}]}
```

```kotlin [field-property box="bt_chain" name="code" path="bt_chain_code_.kt"]
import afield.graphics.scene.fabricated.FabricateBuiltChain
import afield.graphics.scene.fabricated.FabricatePassLibrary
import afield.graphics.scene.fabricated.addPassChain

prop<FabricateBuiltChain>(chain)

/*
Declared once. Five passes, each with its own resolution: reduce to a half, reduce to a
quarter, two aperture discs on the cheap quarter-resolution image, and a composite that
rejoins at full resolution while sampling the small blur. `printReport` prints the plan
— sizes, sampler wiring, shared targets, and the memory cost against one full-resolution
target per pass. Read it before believing the picture: a chain planned at the wrong
resolution renders something that looks perfectly plausible.
*/
once.chain {
    val c = bundle.addPassChain(
        FabricatePassLibrary.apertureChain(
            nearRadius = 4f,
            farRadius = 12f,
            taps = 40,
            blend = 0.92f,
        ),
        renderer = renderer,
        printReport = true,
    )
    bundle.attachTo(renderer)
    bundle.present(renderer = renderer)
    c
}

// ── live knobs. Edit a number, hit run. No rebuild, no reallocation. ──
chain.setPush("aperture-near", "radius", 4f)
chain.setPush("aperture-far", "radius", 14f)
chain.setPush("composite", "blend", 0.92f)

println(chain.plan.report())
```

## 4. capture

<!-- field-box id="bt_capture" index="3" -->

```edn [field-box id="bt_capture" role="properties"]
{"id" "bt_capture" "index" 3 "name" "capture" "parents" ["root" "bt_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "bt_renderer"} "name" "capture" "_tombstone" false "frame" #afield/rect [40.0 200.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bt_capture_code_.kt" "lines" 6 "characters" 284 "sha256" "8aaa305100b3b212e5a58729bdcabc1992d76f4dba641244d38d097aa9f9d497"}]}
```

```kotlin [field-property box="bt_capture" name="code" path="bt_capture_code_.kt"]
import afield.graphics.vulkan.device.BarrierRecorder

// Record every pipeline barrier the next three frames issue, and the work between them.
// Nothing is recorded until this runs; the next box reads what it caught.
BarrierRecorder.capture(frames = 3)
println("recording 3 frames")
```

## 5. carry

<!-- field-box id="bt_carry" index="4" -->

```edn [field-box id="bt_carry" role="properties"]
{"id" "bt_carry" "index" 4 "name" "carry" "parents" ["root" "bt_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "bt_renderer"} "name" "carry" "_tombstone" false "frame" #afield/rect [40.0 340.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bt_carry_code_.kt" "lines" 9 "characters" 566 "sha256" "31db1f693d6343e927eb77c1b6b0d416afccc358856307cac61a090fc12491a9"}]}
```

```kotlin [field-property box="bt_carry" name="code" path="bt_carry_code_.kt"]
import afield.graphics.vulkan.device.BarrierRecorder

// Hold each pass's closing transitions so the next pass's opening ones join them.
// Run again to flip it back. Then run timeline.
BarrierRecorder.carryPostRenderBarriers = !BarrierRecorder.carryPostRenderBarriers
BarrierRecorder.capture(frames = 3)
println("carry ${if (BarrierRecorder.carryPostRenderBarriers) "on" else "off"}, recording 3 frames")
// A batch asked to transition a subresource twice issues the first one early; this counts it.
println("split batches so far: ${BarrierRecorder.splitBatches}")
```

## 6. timeline

<!-- field-box id="bt_timeline" index="5" -->

```edn [field-box id="bt_timeline" role="properties"]
{"id" "bt_timeline" "index" 5 "name" "timeline" "parents" ["root" "bt_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "bt_renderer"} "name" "timeline" "_tombstone" false "frame" #afield/rect [340.0 200.0 620.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "bt_timeline_code_.kt" "lines" 20 "characters" 927 "sha256" "b883244bc610ecbe6fd5c9d698b46a7e0b01cf6d3ff765a7ce074a6a7cfb7ded"}]}
```

```kotlin [field-property box="bt_timeline" name="code" path="bt_timeline_code_.kt"]
import afield.graphics.vulkan.device.BarrierRecorder
import afield.graphics.vulkan.device.BarrierTimeline

val report = BarrierRecorder.analyze()
println(report.summary())
println("issued per site: ${report.bySite}")

/*
One frame, left to right: a column per barrier call, a square per barrier in it, coloured by
the code that issued it; grey rules are the work between. The strip underneath is a render
graph's schedule, one bar per call it would issue.
*/
lines(BarrierTimeline.lines(), w = 900.0, h = 160.0, fitToSize = true)

val legend =
    BarrierTimeline.siteColors(BarrierRecorder.entries()).entries.joinToString("") { (site, c) ->
        val rgb = "rgb(${(c.x * 255).toInt()},${(c.y * 255).toInt()},${(c.z * 255).toInt()})"
        "<span style='display:inline-block;width:10px;height:10px;background:$rgb;margin:0 4px 0 12px'></span>$site"
    }
display("legend", "<div style='font:12px monospace'>$legend</div>")
```

