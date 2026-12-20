# Field Document: one_point_relaxation

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. stipple — fixed count against adaptive count

<!-- field-box id="opr_stipple" index="0" -->

### Narrative

From `code`

A shaded sphere on a white floor, as an Img (y grows down); `lift` lightens the whole print.

```edn [field-box id="opr_stipple" role="properties"]
{"id" "opr_stipple" "index" 0 "name" "stipple — fixed count against adaptive count" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "stipple — fixed count against adaptive count" "_tombstone" false "frame" #afield/rect [80.0 80.0 340.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "opr_stipple_code_.kt" "lines" 25 "characters" 1293 "sha256" "2ae4276dd05b66ddaf20d15efd29d712deffdb5cc6f649592b4a38371b4b71e3"}]}
```

```kotlin [field-property box="opr_stipple" name="code" path="opr_stipple_code_.kt"]
// A shaded sphere on a white floor, as an Img (y grows down); `lift` lightens the whole print.
fun sphere(lift: Double) =
    Img.generate(360, 270) { x, y ->
        val dx = (x - 165) / 105.0
        val dy = (y - 128) / 105.0
        val r2 = dx * dx + dy * dy
        val tone =
            if (r2 < 1.0) 0.1 + 0.9 * max(0.0, -0.45 * dx - 0.55 * dy + 0.7 * sqrt(1.0 - r2))
            else 1.0 - 0.6 * exp(-2.0 * ((x - 210) / 110.0).pow(2) - 2.0 * ((y - 238) / 22.0).pow(2))
        (1.0 - (1.0 - tone) * (1.0 - lift)).toFloat()
    }
val dark = sphere(0.0)
val light = sphere(0.5)

// Lloyd relaxation keeps the count it is told, whatever the picture.
val fixed = dark.stipple(3000, invert = true)
// Repulsion under a spacing field finds the count: 2.5 px apart where it is black, 30 px on white.
val adaptive = dark.stippleAdaptive(hMin = 2.5, hMax = 30.0, invert = true)
val lighter = light.stippleAdaptive(hMin = 2.5, hMax = 30.0, invert = true)

showImg(stipplesToImg(fixed, 360, 270), channel = "stipple(3000)")
showImg(stipplesToImg(adaptive, 360, 270), channel = "adaptive: ${adaptive.size} dots")
showImg(stipplesToImg(lighter, 360, 270), channel = "lighter print: ${lighter.size} dots")

// Try this: `lloyd = 10` polishes the adaptive dots with Stippler, keeping their count.
```

## 2. surface points — torus to rounded cube

<!-- field-box id="opr_morph" index="1" -->

```edn [field-box id="opr_morph" role="properties"]
{"id" "opr_morph" "index" 1 "name" "surface points — torus to rounded cube" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "surface points — torus to rounded cube" "_tombstone" false "frame" #afield/rect [80.0 640.0 340.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "opr_morph_code_.kt" "lines" 41 "characters" 1600 "sha256" "74fb95dfc34bbb4ea9fec0a6cc49e76b3879bd12df3f3d2ae1766634fb6a2be1"}]}
```

```kotlin [field-property box="opr_morph" name="code" path="opr_morph_code_.kt"]
import afield.lang.solidsl.*

// Launch it (Alt-R). Points on a torus, relaxed and as many as a spacing of 0.06 asks for.
val window = boundsAround(radius = 1.3)
val torus = SurfacePoints(sdfTorus(0.8, 0.3), window, spacing = { 0.06 }).relax(150)

// The same number on a SolidSL rounded cube: choose its spacing from the cube's area,
// then hold the count still (adaptEvery = 0) so the two clouds can be paired one to one.
val cube = smoothUnion(cuboid(1.1, 1.1, 1.1), sphere(0.72), 0.15).toScalarField()
val estimate = SurfacePoints(cube, window, spacing = { 0.06 }).predictedCount
val h = 0.06 * sqrt(estimate.toDouble() / torus.count)
val cubePoints = SurfacePoints(cube, window, spacing = { h }, initialCount = torus.count, adaptEvery = 0).relax(150)

val from = torus.positions()
val to = cubePoints.positions()
val n = min(from.size, to.size)
val pairs = matchPointsExact(from.take(n), to.take(n))
println(
    "torus ${torus.count}, cube ${cubePoints.count}; matched $n, mean squared move %.4f"
        .format(pairs.meanSquaredDistance),
)

var frame = 0
loop {
    val t = 0.5 - 0.5 * cos(frame++ * 0.04)
    val dots = FLine()
    for (i in 0 until n) {
        val a = from[i]
        val b = to[pairs.targetOfSource[i]]
        dots.moveTo(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t)
    }
    dots.pointed = true
    dots.pointSize = 1.2
    dots.color = vec(1.0, 0.85, 0.6, 1.0)
    three(name = "morph", height = 380) {
        lines(dots)
        camera(yaw = 30.0, pitch = 35.0, distance = 3.6)
        background("#06080a")
        helpers(false)
    }
}
```

