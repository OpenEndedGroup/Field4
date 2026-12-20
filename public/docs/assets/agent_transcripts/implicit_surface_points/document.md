# Field Document: implicit_surface_points

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 1 - uniform and adaptive

<!-- field-box id="sp_torus" index="0" -->

### Narrative

From `code`

The same torus twice: one spacing everywhere, and a spacing that shrinks where it bends.

```edn [field-box id="sp_torus" role="properties"]
{"id" "sp_torus" "index" 0 "name" "1 - uniform and adaptive" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 - uniform and adaptive" "_tombstone" false "frame" #afield/rect [60.0 60.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "sp_torus_code_.kt" "lines" 23 "characters" 1049 "sha256" "56d1bf98f397f17083764010e518756c13f6a9b000daf0045ffa102072fc5dce"}]}
```

```kotlin [field-property box="sp_torus" name="code" path="sp_torus_code_.kt"]
// The same torus twice: one spacing everywhere, and a spacing that shrinks where it bends.
val left = sdfTorus(0.65, 0.35, center = vec(-1.1, 0.0, 0.0))
val right = sdfTorus(0.65, 0.35, center = vec(1.1, 0.0, 0.0))
val leftWindow = boundsAround(vec(-1.1, 0.0, 0.0), radius = 1.05)
val rightWindow = boundsAround(vec(1.1, 0.0, 0.0), radius = 1.05)
val uniform = SurfacePoints(left, leftWindow, spacing = { 0.055 })
val bendy = curvatureSpacing(right, hMin = 0.03, hMax = 0.09, sharpness = 4.5)
val adaptive = SurfacePoints(right, rightWindow, spacing = bendy)

// Each step pushes neighbours apart along the surface and projects them back onto it.
for (frame in 0 until 30) {
    uniform.relax(5)
    adaptive.relax(5)
    three(name = "torus_points", height = 400) {
        lines(uniform.dots(size = 0.9))
        lines(adaptive.dots(size = 0.9))
        camera(yaw = 0.0, pitch = 50.0, distance = 3.3)
        background("#06080a")
        helpers(false)
    }
}
println("uniform  " + uniform.summary())
println("adaptive " + adaptive.summary())
```

## 2. 2 - a SolidSL part

<!-- field-box id="sp_part" index="1" -->

```edn [field-box id="sp_part" role="properties"]
{"id" "sp_part" "index" 1 "name" "2 - a SolidSL part" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 - a SolidSL part" "_tombstone" false "frame" #afield/rect [60.0 200.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "sp_part_code_.kt" "lines" 35 "characters" 1639 "sha256" "442bc1726c5a6a24479b83a13d464588b0332246b43b993f637181a7202b3e03"}]}
```

```kotlin [field-property box="sp_part" name="code" path="sp_part_code_.kt"]
import afield.lang.solidsl.*

// A shape with no parametrisation: a SolidSL program, blended and drilled.
val body = smoothUnion(cuboid(1.4, 0.7, 0.7), sphere(0.62).at(0.55, 0.0, 0.25), 0.18)
val part = smoothDifference(body, cylinder(2.0, 0.22, 0.22).turned(90.0, 0.0, 0.0).at(-0.3, 0.0, 0.0), 0.06)
val field = part.toScalarField()
val window = boundsAround(radius = 1.25)

// Finer where it bends: the fillets, the edges and the drill's lip get the most points.
// gradedSpacing spreads the small spacing at a sharp edge into a band, so the points there can settle.
val bendy = curvatureSpacing(field, hMin = 0.025, hMax = 0.07, sharpness = 3.0)
val points = SurfacePoints(field, window, spacing = gradedSpacing(bendy, window, slope = 0.3))
val start = points.spacingRatios().toList()
points.relax(150, tolerance = 0.02)
println(points.summary())
println("largest move over the last 20 steps: %.3f h".format(points.moveHistory.takeLast(20).max()))

three(name = "part_points", height = 420) {
    lines(points.dots(size = 0.9))
    camera(yaw = 32.0, pitch = 28.0, distance = 3.0)
    background("#06080a")
    helpers(false)
}
showChart(
    Chart(title = "nearest neighbour / h", xLabel = "ratio", yLabel = "points")
        .histogram("seeded", start, bins = 40)
        .histogram("relaxed", points.spacingRatios().toList(), bins = 40),
    channel = "spacing",
)
showChart(
    Chart(title = "point count and largest move per step", xLabel = "step")
        .line("count / ${points.count}", points.countHistory.map { it.toDouble() / points.count })
        .line("largest move / h", points.moveHistory),
    channel = "history",
)
```

