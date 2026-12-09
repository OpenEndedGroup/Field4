# Field Document: solidsl_structure_search

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 2 - Fitness by generation, bracket and plate

<!-- field-box id="curves" index="0" -->

```edn [field-box id="curves" role="properties"]
{"id" "curves" "index" 0 "name" "2 - Fitness by generation, bracket and plate" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 - Fitness by generation, bracket and plate" "_tombstone" false "frame" #afield/rect [1000.0 60.0 560.0 136.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "curves_code_.kt" "lines" 27 "characters" 989 "sha256" "0bb6e61bff120afcdcb54bc8f726e19d7705aa8e798f21a82b027bfcfcd7c959"}]}
```

```kotlin [field-property box="curves" name="code" path="curves_code_.kt"]
import afield.lang.solidsl.*

val bracket =
    cuboid(2.0, 1.0, 0.3).at(0.0, 0.0, 0.15) + cuboid(0.3, 1.0, 1.2).at(-0.85, 0.0, 0.6) -
        cylinder(0.8, 0.22).at(0.4, 0.0, 0.15)
val plate =
    cuboid(2.4, 1.4, 0.25).at(0.0, 0.0, 0.125) +
        cylinder(0.6, 0.25).at(-0.6, 0.0, 0.55) +
        cylinder(0.6, 0.25).at(0.6, 0.0, 0.55)

val b = bracket.sampleSurfaceField(count = 900, seed = 3).searchProgram()
val p = plate.sampleSurfaceField(count = 900, seed = 3).searchProgram()
println(b.report())
println()
println(p.report())

// Higher is better: minus the banded loss, minus a cost per feature. Generation 0 is the
// fitted detector seeds; everything after it is the discrete search.
showChart(
    "L-bracket" to b.history.map { it.bestFitness },
    "plate with two bosses" to p.history.map { it.bestFitness },
    x = b.history.map { it.generation },
    title = "best program per generation",
    xLabel = "generation",
    yLabel = "fitness",
    channel = "fitness",
)
```

## 2. 1 - Recover a plate with two bosses

<!-- field-box id="plate" index="1" -->

```edn [field-box id="plate" role="properties"]
{"id" "plate" "index" 1 "name" "1 - Recover a plate with two bosses" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 - Recover a plate with two bosses" "_tombstone" false "frame" #afield/rect [60.0 60.0 560.0 136.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "plate_code_.kt" "lines" 24 "characters" 884 "sha256" "89c9465f0dd38677bf1a7fac61e7b4aec96ecfbbf92596b6e73cc80a891a3d68"}]}
```

```kotlin [field-property box="plate" name="code" path="plate_code_.kt"]
import afield.lang.solidsl.*

// The part. The search never sees this expression, only 900 samples of its field, most of
// them near its surface.
val truth =
    cuboid(2.4, 1.4, 0.25).at(0.0, 0.0, 0.125) +
        cylinder(0.6, 0.25).at(-0.6, 0.0, 0.55) +
        cylinder(0.6, 0.25).at(0.6, 0.0, 0.55)
val target = truth.sampleSurfaceField(count = 900, seed = 3)

val result = target.searchProgram()
println(result.report())
println()
println("IoU against the hidden part: %.3f".format(solidIoU(truth, result.best.toExpr())))

threeGrid(
    "target" to truth.march(resolution = 80),
    "recovered, ${result.best.features.size} features" to result.best.toExpr().march(resolution = 80),
    channel = "recovered",
    columns = 2,
    height = 300,
    sharedScale = true,
    view = MeshView(width = 320, height = 250, yawDegrees = 32.0, pitchDegrees = 28.0, wireframe = true),
)
```

## 3. 3 - The bracket - its programs step by step, and its population

<!-- field-box id="population" index="2" -->

```edn [field-box id="population" role="properties"]
{"id" "population" "index" 2 "name" "3 - The bracket - its programs step by step, and its population" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 - The bracket - its programs step by step, and its population" "_tombstone" false "frame" #afield/rect [1940.0 60.0 560.0 136.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "population_code_.kt" "lines" 29 "characters" 1169 "sha256" "9796b59bf1fc62c506a131262671511306125d73f43bc64a6c6bbc44a734a420"}]}
```

```kotlin [field-property box="population" name="code" path="population_code_.kt"]
import afield.lang.solidsl.*

val truth =
    cuboid(2.0, 1.0, 0.3).at(0.0, 0.0, 0.15) + cuboid(0.3, 1.0, 1.2).at(-0.85, 0.0, 0.6) -
        cylinder(0.8, 0.22).at(0.4, 0.0, 0.15)
val result = truth.sampleSurfaceField(count = 900, seed = 3).searchProgram()

// How the code grows: generation 0 (the fitted detector seeds), then every generation in
// which the best program changed.
for (g in result.steps) {
    println("---- generation ${g.generation}, fitness %.4f ----".format(g.bestFitness))
    println(g.program.toCode())
}
println()
println(result.report())

// The four best programs after the first generation, then after the last.
fun row(label: String, programs: List<SolidProgram>) =
    programs.take(4).mapIndexed { i, p ->
        "$label #${i + 1}, ${p.features.size} feat." to p.toExpr().march(resolution = 32, margin = 0.05)
    }
threeGrid(
    *(row("gen 1", result.early) + row("gen ${result.history.last().generation}", result.late)).toTypedArray(),
    channel = "population",
    columns = 4,
    height = 440,
    sharedScale = true,
    view = MeshView(width = 200, height = 180, yawDegrees = 32.0, pitchDegrees = 28.0, wireframe = false),
)
```

