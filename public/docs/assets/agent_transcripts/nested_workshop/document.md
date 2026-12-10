# Field Document: nested_workshop

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 5 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Workshop

<!-- field-box id="nested_workshop_workshop" index="0" -->

### Narrative

From `code`

Everything nested in here, at any depth, sees `size`.

```edn [field-box id="nested_workshop_workshop" role="properties"]
{"id" "nested_workshop_workshop" "index" 0 "name" "Workshop" "parents" ["root"] "children" ["nested_workshop_bench"] "properties" {"children" #{#afield/box "nested_workshop_bench"} "parents" #{#afield/box "root"} "name" "Workshop" "_tombstone" false "frame" #afield/rect [60.0 60.0 300.0 100.0] "layers" "default,show" "layerFrames" {"default" #afield/rect [60.0 60.0 300.0 100.0] "show" #afield/rect [400.0 200.0 300.0 100.0]} "nested" #{#afield/box "nested_workshop_bench"}} "blockProperties" [{"name" "code" "language" "kotlin" "path" "nested_workshop_workshop_code_.kt" "lines" 6 "characters" 315 "sha256" "4e558b6224a4f21fcc52a0c630f821ce9759d05cb345bf149bb9639a119625d2"}]}
```

```kotlin [field-property box="nested_workshop_workshop" name="code" path="nested_workshop_workshop_code_.kt"]
// Everything nested in here, at any depth, sees `size`.
prop<Double>(size) = 90.0

// Nothing nested in here answers a String, so their questions arrive at Workshop.
onMessage<String> { reply("Workshop heard '$payload' from ${from?.name}") }
markdown("Workshop: size = $size. Open the nested area to find Bench.")
```

## 2. Bench

<!-- field-box id="nested_workshop_bench" index="1" -->

### Narrative

From `code`

Bench is nested in Workshop: it sees Workshop's size, and adds sides for its own nest.

```edn [field-box id="nested_workshop_bench" role="properties"]
{"id" "nested_workshop_bench" "index" 1 "name" "Bench" "parents" ["root" "nested_workshop_workshop"] "children" ["nested_workshop_sketch_a" "nested_workshop_sketch_b"] "properties" {"children" #{#afield/box "nested_workshop_sketch_a" #afield/box "nested_workshop_sketch_b"} "parents" #{#afield/box "root" #afield/box "nested_workshop_workshop"} "name" "Bench" "_tombstone" false "frame" #afield/rect [20.0 20.0 300.0 100.0] "nestedIn" #afield/box "nested_workshop_workshop" "nested" #{#afield/box "nested_workshop_sketch_a" #afield/box "nested_workshop_sketch_b"}} "blockProperties" [{"name" "code" "language" "kotlin" "path" "nested_workshop_bench_code_.kt" "lines" 3 "characters" 169 "sha256" "5152bd7a70d1cb2ab8fe119407c521b8390ddf2169ecd3a9b1e33964af8dfdfc"}]}
```

```kotlin [field-property box="nested_workshop_bench" name="code" path="nested_workshop_bench_code_.kt"]
// Bench is nested in Workshop: it sees Workshop's size, and adds sides for its own nest.
prop<Int>(sides) = 6
markdown("Bench: $sides sides, size $size from Workshop")
```

## 3. Sketch B

<!-- field-box id="nested_workshop_sketch_b" index="2" -->

### Narrative

From `code`

The same two values, drawn as a star with twice as many points.

```edn [field-box id="nested_workshop_sketch_b" role="properties"]
{"id" "nested_workshop_sketch_b" "index" 2 "name" "Sketch B" "parents" ["root" "nested_workshop_bench"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "nested_workshop_bench"} "name" "Sketch B" "_tombstone" false "frame" #afield/rect [20.0 370.0 300.0 100.0] "nestedIn" #afield/box "nested_workshop_bench"} "blockProperties" [{"name" "code" "language" "kotlin" "path" "nested_workshop_sketch_b_code_.kt" "lines" 21 "characters" 691 "sha256" "85600ecd4608f1c662667f03c644287bf5e5a3cd20582d9db7cd1e55b7291e31"}]}
```

```kotlin [field-property box="nested_workshop_sketch_b" name="code" path="nested_workshop_sketch_b_code_.kt"]
// The same two values, drawn as a star with twice as many points.
val innerRadiusRatio = 0.45
val question = "how many points?"

val star = fline {
    breakNext()
    for (i in 0..2 * sides) {
        val angle = PI * i / sides
        val radius = if (i % 2 == 0) size else size * innerRadiusRatio
        lineTo(110 + radius * cos(angle), 110 + radius * sin(angle))
    }
    color = vec(0.92, 0.59, 0.27, 1.0)
    thickness = 2.0
}
lines(star, w = 220.0, h = 220.0)

go {
    val answer = thisBox.sendAndAwait<String, String>(question).getOrNull()
    markdown((answer ?: "nobody answered").md)
    check(answer == "Workshop heard '$question' from ${thisBox.name}") { "got $answer" }
}
```

## 4. Sketch A

<!-- field-box id="nested_workshop_sketch_a" index="3" -->

### Narrative

From `code`

Two levels down: size from Workshop, sides from Bench.

```edn [field-box id="nested_workshop_sketch_a" role="properties"]
{"id" "nested_workshop_sketch_a" "index" 3 "name" "Sketch A" "parents" ["root" "nested_workshop_bench"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "nested_workshop_bench"} "name" "Sketch A" "_tombstone" false "frame" #afield/rect [20.0 20.0 300.0 100.0] "nestedIn" #afield/box "nested_workshop_bench"} "blockProperties" [{"name" "code" "language" "kotlin" "path" "nested_workshop_sketch_a_code_.kt" "lines" 20 "characters" 655 "sha256" "ec83280b05ab5207a6f6f109fc6287bed94f6eef8da8a2441c56704dc2173b4d"}]}
```

```kotlin [field-property box="nested_workshop_sketch_a" name="code" path="nested_workshop_sketch_a_code_.kt"]
// Two levels down: size from Workshop, sides from Bench.
val question = "how big?"

val polygon = fline {
    breakNext()
    for (i in 0..sides) {
        val angle = 2 * PI * i / sides
        lineTo(110 + size * cos(angle), 110 + size * sin(angle))
    }
    color = vec(0.48, 0.85, 1.0, 1.0)
    thickness = 2.0
}
lines(polygon, w = 220.0, h = 220.0)

// Sketch A answers no Strings, nor does Bench: the question goes to Workshop.
go {
    val answer = thisBox.sendAndAwait<String, String>(question).getOrNull()
    markdown((answer ?: "nobody answered").md)
    check(answer == "Workshop heard '$question' from ${thisBox.name}") { "got $answer" }
}
```

## 5. Plan

<!-- field-box id="nested_workshop_plan" index="4" -->

### Narrative

From `code`

Read the nesting back: nested is what a box holds, nestedIn what holds it.

```edn [field-box id="nested_workshop_plan" role="properties"]
{"id" "nested_workshop_plan" "index" 4 "name" "Plan" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Plan" "_tombstone" false "frame" #afield/rect [1240.0 60.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "nested_workshop_plan_code_.kt" "lines" 14 "characters" 785 "sha256" "b2d949cc871e2cc59b12b8d9261338af29d7c7408d983124bc3955523581d275"}]}
```

```kotlin [field-property box="nested_workshop_plan" name="code" path="nested_workshop_plan_code_.kt"]
// Read the nesting back: nested is what a box holds, nestedIn what holds it.
val workshop = named("Workshop")
val bench = workshop.nested.single()
val sketches = bench.nested.map { it.name }.sorted()
markdown(
    """
    | box | nested in | holds |
    | --- | --- | --- |
    | Workshop | ${workshop.nestedIn?.name ?: "the canvas"} | ${workshop.nested.joinToString { it.name }} |
    | Bench | ${bench.nestedIn?.name} | ${sketches.joinToString()} |""".trimIndent(),
)
check(bench.name == "Bench" && bench.nestedIn == workshop) { "Bench should be nested in Workshop" }
check(sketches == ["Sketch A", "Sketch B"]) { "Bench should hold the two sketches, holds $sketches" }
check(workshop.layers == "default,show") { "Workshop should be on default and show, is on ${workshop.layers}" }
```

