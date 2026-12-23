# Field Document: rough_solids

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 5 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="rough_renderer" index="0" -->

```edn [field-box id="rough_renderer" role="properties"]
{"id" "rough_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["rough_live" "rough_sweep" "rough_coherence" "rough_check"] "properties" {"children" #{#afield/box "rough_live" #afield/box "rough_sweep" #afield/box "rough_coherence" #afield/box "rough_check"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rough_renderer_code_.kt" "lines" 11 "characters" 221 "sha256" "28077bcaa592cb33bd28f9766d01cd28c250a95459a24bb699a6f22996c2c310"}]}
```

```kotlin [field-property box="rough_renderer" name="code" path="rough_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
once.renderer {
    window = Window("Field · rough solids")
    Renderer(window)
}
start(renderer::run)
```

## 2. clay, stone, sand

<!-- field-box id="rough_live" index="1" -->

```edn [field-box id="rough_live" role="properties"]
{"id" "rough_live" "index" 1 "name" "clay, stone, sand" "parents" ["root" "rough_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "rough_renderer"} "name" "clay, stone, sand" "_tombstone" false "frame" #afield/rect [420.0 40.0 520.0 160.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rough_live_code_.kt" "lines" 26 "characters" 1236 "sha256" "2b14ce84dd4d01fdf9201f8595af7df9c68d04d82d7ca17d68c98adcd2053946"}]}
```

```kotlin [field-property box="rough_live" name="code" path="rough_live_code_.kt"]
import afield.lang.solidsl.*
import afield.lang.solidsl.study.*

val foot = cylinder(0.7, 0.75, 0.45).at(0.0, 0.0, 0.35)
val knob = smoothUnion(sphere(0.62).at(0.0, 0.0, 0.75), foot, 0.18)

val stone =
    knob.rough(amplitude = 0.03, lengthScale = 0.12).copy(coherence = 0.97, fineLengthScale = 0.025, waves = 384)

val tracer = RoughSolidTracer(renderer, stone, resolution = 256)
tracer.ground = 0.0
tracer.surfaces = 1
tracer.view = SolidView(yawDegrees = 25.0, pitchDegrees = 16.0, distance = 1.8)
tracer.install()
tracer.display()

// Every change starts the picture again.
controlGroup {
    slider("coherence", 0.0, 1.0, 0.005, 0.97) { tracer.rough = tracer.rough.copy(coherence = it) }
    slider("length scale", 0.03, 0.6, 0.005, 0.12) { tracer.rough = tracer.rough.copy(lengthScale = it) }
    slider("fine length scale", 0.02, 0.2, 0.005, 0.025) { tracer.rough = tracer.rough.copy(fineLengthScale = it) }
    slider("amplitude", 0.0, 0.15, 0.002, 0.03) { tracer.rough = tracer.rough.copy(amplitude = it) }
    slider("turn", -180.0, 180.0, 1.0, 25.0) { tracer.view = tracer.view.copy(yawDegrees = it) }
    checkbox("average over surfaces", false) { tracer.surfaces = if (it) Int.MAX_VALUE else 1 }
}
displayOpen("controls")
```

## 3. the GPU against the CPU

<!-- field-box id="rough_check" index="2" -->

```edn [field-box id="rough_check" role="properties"]
{"id" "rough_check" "index" 2 "name" "the GPU against the CPU" "parents" ["root" "rough_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "rough_renderer"} "name" "the GPU against the CPU" "_tombstone" false "frame" #afield/rect [1040.0 40.0 520.0 160.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rough_check_code_.kt" "lines" 35 "characters" 1418 "sha256" "a437c76e0b3a9fa2d331190a559f1f50d3914a2e041db18db30a913efee22764"}]}
```

```kotlin [field-property box="rough_check" name="code" path="rough_check_code_.kt"]
import afield.lang.solidsl.*
import afield.lang.solidsl.study.*

val block = (cuboid(1.6, 1.2, 0.5) - cylinder(2.0, 0.3)) + sphere(0.4).at(0.5, 0.2, 0.4)
val cases = [
    sphere(1.0).rough(0.03, 0.4),
    block.rough(0.05, 0.12),
    sphere(0.8).rough(0.2, 0.12),
    block.rough(0.05, 0.2).copy(coherence = 0.9, fineLengthScale = 0.08),
]

frames {
    val rows = mutableListOf<String>()
    for (rough in cases) {
        val tracer = RoughSolidTracer(renderer, rough, 320, 240, resolution = 96, name = "check")
        tracer.maxSamples = 1
        tracer.install()
        while (tracer.samples < 1) frame()
        frame()
        val a = tracer.compareWithCpu()
        rows +=
            "| ${rough.amplitude} | ${rough.lengthScale} | ${rough.coherence} | ${"%.1e".format(a.worstNode)} | " +
                "${a.hitOnBoth} | ${a.hitOnOne} | ${"%.1e".format(a.medianDistance)} | ${"%.1e".format(a.worstDistance)} |"
        tracer.close()
    }
    markdown(
        """
        GPU against CPU: the largest difference in the noise at the grid's nodes, how many camera rays hit
        the solid on both sides or on one, and the median and worst difference in distance.

        | amplitude | length | coherence | noise | both hit | one hits | distance | worst |
        | --: | --: | --: | --: | --: | --: | --: | --: |""".trimIndent() + "\n" + rows.joinToString("\n"),
    )
    println("check finished")
}
```

## 4. four length scales

<!-- field-box id="rough_sweep" index="3" -->

```edn [field-box id="rough_sweep" role="properties"]
{"id" "rough_sweep" "index" 3 "name" "four length scales" "parents" ["root" "rough_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "rough_renderer"} "name" "four length scales" "_tombstone" false "frame" #afield/rect [40.0 540.0 520.0 160.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rough_sweep_code_.kt" "lines" 26 "characters" 1119 "sha256" "0f6aa5ea473bd41f935f0d6055e43c175357c70d2f8c6b98e1aca4e22f2c0e9a"}]}
```

```kotlin [field-property box="rough_sweep" name="code" path="rough_sweep_code_.kt"]
import afield.lang.solidsl.*
import afield.lang.solidsl.study.*
import afield.media.image.*

val foot = cylinder(0.7, 0.75, 0.45).at(0.0, 0.0, 0.35)
val knob = smoothUnion(sphere(0.62).at(0.0, 0.0, 0.75), foot, 0.18)
val panels = mutableListOf<Pair<String, Img>>()

frames {
    for (surfaces in [1, Int.MAX_VALUE]) {
        for (lengthScale in [0.5, 0.2, 0.09, 0.04]) {
            val rough = knob.rough(amplitude = 0.03, lengthScale = lengthScale)
            val tracer = RoughSolidTracer(renderer, rough, 480, 480, resolution = 160, name = "sweep")
            tracer.ground = 0.0
            tracer.surfaces = surfaces
            tracer.view = SolidView(yawDegrees = 25.0, pitchDegrees = 16.0, distance = 1.9)
            tracer.install()
            while (tracer.samples < 256) frame()
            val what = if (surfaces == 1) "one surface" else "average of 256"
            panels += "$what, length scale $lengthScale" to tracer.readPicture()
            tracer.close()
        }
    }
    showImg(montage(panels, columns = 4, cellSide = 480, textScale = 3), maxSide = 2000)
    println("sweep finished")
}
```

## 5. four coherences

<!-- field-box id="rough_coherence" index="4" -->

```edn [field-box id="rough_coherence" role="properties"]
{"id" "rough_coherence" "index" 4 "name" "four coherences" "parents" ["root" "rough_renderer"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "rough_renderer"} "name" "four coherences" "_tombstone" false "frame" #afield/rect [1040.0 540.0 520.0 160.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "rough_coherence_code_.kt" "lines" 27 "characters" 1217 "sha256" "c3728f111a40856f1dd7cfa32940260b855feb40acbd277e213a9475e3b4564f"}]}
```

```kotlin [field-property box="rough_coherence" name="code" path="rough_coherence_code_.kt"]
import afield.lang.solidsl.*
import afield.lang.solidsl.study.*
import afield.media.image.*

val foot = cylinder(0.7, 0.75, 0.45).at(0.0, 0.0, 0.35)
val knob = smoothUnion(sphere(0.62).at(0.0, 0.0, 0.75), foot, 0.18)
val lumpy = knob.rough(amplitude = 0.03, lengthScale = 0.12).copy(waves = 256)
val fine = lumpy.copy(fineLengthScale = 0.025)
val panels = mutableListOf<Pair<String, Img>>()

frames {
    for ((what, rough, surfaces) in [Triple("average", lumpy, Int.MAX_VALUE), Triple("one, fine skin", fine, 1)]) {
        for (coherence in [0.0, 0.9, 0.97, 0.99]) {
            val held = rough.copy(coherence = coherence)
            val tracer = RoughSolidTracer(renderer, held, 480, 480, resolution = 192, name = "coherence")
            tracer.ground = 0.0
            tracer.surfaces = surfaces
            tracer.view = SolidView(yawDegrees = 25.0, pitchDegrees = 16.0, distance = 1.6)
            tracer.install()
            while (tracer.samples < 256) frame()
            panels += "$what, coherence $coherence" to tracer.readPicture()
            tracer.close()
        }
    }
    showImg(montage(panels, columns = 4, cellSide = 480, textScale = 3), maxSide = 2000)
    println("coherence finished")
}
```

