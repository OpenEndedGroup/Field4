# Field Document: keyframer_code_blend_modes

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. stacksl_modes

<!-- field-box id="535b7aff-fde4-4e33-b6bd-11a217835f1a" index="0" -->

### Narrative

From `code`

Two StackSL looks: different numbers, and fbm against noise. What each mode makes of them.

```edn [field-box id="535b7aff-fde4-4e33-b6bd-11a217835f1a" role="properties"]
{"id" "535b7aff-fde4-4e33-b6bd-11a217835f1a" "index" 0 "name" "stacksl_modes" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "stacksl_modes" "_tombstone" false "frame" #afield/rect [40.0 40.0 200.0 60.0] "autorun" false} "blockProperties" [{"name" "code" "language" "kotlin" "path" "535b7aff-fde4-4e33-b6bd-11a217835f1a_code_.kt" "lines" 15 "characters" 685 "sha256" "c5b642a5cdd0940ef7eab49e98835e339664bf8e5ac5328c6f061dcd2754a37e"}]}
```

```kotlin [field-property box="535b7aff-fde4-4e33-b6bd-11a217835f1a" name="code" path="535b7aff-fde4-4e33-b6bd-11a217835f1a_code_.kt"]
// Two StackSL looks: different numbers, and fbm against noise. What each mode makes of them.
val warm = "uv 3.0 * fbm 0.15 +"
val cool = "uv 8.0 * noise 0.45 +"
val modes = [CodeBlendMode.STEP, CodeBlendMode.STATIC, CodeBlendMode.RUNTIME, CodeBlendMode.MIX]
val text =
    modes.joinToString("\n") { mode ->
        val plan = planStackSLCodeBlend(warm, cool, CodeBlendOptions(mode = mode))
        val program = when (plan.effectiveMode) {
            CodeBlendMode.STEP -> warm
            CodeBlendMode.STATIC -> plan.bake(0.5)
            else -> plan.runtimeSource
        }
        "${plan.describe()}  program at t = 0.5: $program\n"
    }
markdown("stacksl", "~~~\n$text~~~")
```

## 2. refusal

<!-- field-box id="a8489c36-6a36-4927-acb2-2c8b46b53c60" index="1" -->

### Narrative

From `code`

Two Kotlin keys written in different boxes: every mode steps, and the plan says why.

```edn [field-box id="a8489c36-6a36-4927-acb2-2c8b46b53c60" role="properties"]
{"id" "a8489c36-6a36-4927-acb2-2c8b46b53c60" "index" 1 "name" "refusal" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "refusal" "_tombstone" false "frame" #afield/rect [280.0 40.0 200.0 60.0] "autorun" false} "blockProperties" [{"name" "code" "language" "kotlin" "path" "a8489c36-6a36-4927-acb2-2c8b46b53c60_code_.kt" "lines" 7 "characters" 477 "sha256" "10cb9b3ffccca37733ad61b75fe58ccb94ec78227414171bd5ea631bd42f721e"}]}
```

```kotlin [field-property box="a8489c36-6a36-4927-acb2-2c8b46b53c60" name="code" path="a8489c36-6a36-4927-acb2-2c8b46b53c60_code_.kt"]
// Two Kotlin keys written in different boxes: every mode steps, and the plan says why.
val scope = KeyframeScope()
scope.codeBlend = CodeBlendOptions(mode = CodeBlendMode.MIX)
val here = scope.Key("level" to SourceBackedBlock<Any?>(thisBox.id, "2.0f"))
val there = scope.Key("level" to SourceBackedBlock<Any?>("some_other_box", "8.0f"))
val plan = scope.codeBlendPlans(here, there).getValue("level")
markdown("refusal", "~~~\n${plan.describe()}refusal: ${plan.refusal}\n~~~")
```

## 3. modes

<!-- field-box id="101dacf0-eb2d-4592-9430-5419bee8f0a8" index="2" -->

### Narrative

From `code`

Two looks for one shape, each a function of x. restless's offset also decays, which is not a number.

```edn [field-box id="101dacf0-eb2d-4592-9430-5419bee8f0a8" role="properties"]
{"id" "101dacf0-eb2d-4592-9430-5419bee8f0a8" "index" 2 "name" "modes" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "modes" "_tombstone" false "frame" #afield/rect [520.0 40.0 200.0 60.0] "autorun" false} "blockProperties" [{"name" "code" "language" "kotlin" "path" "101dacf0-eb2d-4592-9430-5419bee8f0a8_code_.kt" "lines" 35 "characters" 1913 "sha256" "4a51d3cb48dcfae62944e2a4e9f2229245eb07341c929fe51352d6ffa2da7542"}]}
```

```kotlin [field-property box="101dacf0-eb2d-4592-9430-5419bee8f0a8" name="code" path="101dacf0-eb2d-4592-9430-5419bee8f0a8_code_.kt"]
// Two looks for one shape, each a function of x. restless's offset also decays, which is not a number.
val scope = KeyframeScope()
val calm = scope.Key("shape" to sourceBlock { x: Double -> 0.6 * sin(2.0 * x) + 0.1 })
val restless = scope.Key("shape" to sourceBlock { x: Double -> 0.9 * sin(3.0 * x) + 0.3 * exp(-0.4 * x) })

// Draw a function of x across one turn, shifted down by row.
fun curve(f: (Double) -> Any?, row: Int, shade: List<Double>, width: Double) = FLine().apply {
    (0..200).forEach { i ->
        val x = i * 2 * PI / 200
        val p = vec(i * 3.0, row * 220.0 - (f(x) as Number).toDouble() * 90)
        if (i == 0) moveTo(p) else lineTo(p)
    }
    thickness = width
    color = vec(shade[0], shade[1], shade[2], shade[3])
}

val modes = [CodeBlendMode.STEP, CodeBlendMode.STATIC, CodeBlendMode.RUNTIME, CodeBlendMode.MIX]
val drawn = mutableListOf<FLine>()
val rows = modes.mapIndexed { row, mode ->
    scope.codeBlend = CodeBlendOptions(mode = mode)
    // The key half way between the two, in this mode: a function either way.
    val half = scope.interpolate(calm, restless, 0.5).values["shape"] as SourceBackedFunction<Double, Any?>
    drawn += curve(calm.values["shape"] as SourceBackedFunction<Double, Any?>, row, [0.3, 0.6, 1.0, 0.6], 1.5)
    drawn += curve(restless.values["shape"] as SourceBackedFunction<Double, Any?>, row, [1.0, 0.6, 0.3, 0.6], 1.5)
    drawn += curve(half, row, [0.85, 0.85, 0.85, 1.0], 2.5)
    val plan = scope.codeBlendPlans(calm, restless).getValue("shape")
    "| ${row + 1} | `$mode` | ${plan.effectiveMode} | ${plan.forks.size} | ${(half(1.0) as Number).f3} |"
}
lines(drawn, w = 640.0, h = 620.0, fitToSize = true)
markdown(
    "modes",
    "faint blue: calm · faint orange: restless · grey: the key at t = 0.5\n\n" +
        "| row | asked | delivered | forks | value at x = 1 |\n|---|---|---|---|---|\n" +
        rows.joinToString("\n"),
)
```

## 4. block_modes

<!-- field-box id="c05ab442-80f1-45db-81ef-967958dea1a5" index="3" -->

### Narrative

From `code`

Two sourceBlock looks: different numbers, and a + that becomes a -. Each mode at t = 0.5.

```edn [field-box id="c05ab442-80f1-45db-81ef-967958dea1a5" role="properties"]
{"id" "c05ab442-80f1-45db-81ef-967958dea1a5" "index" 3 "name" "block_modes" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "block_modes" "_tombstone" false "frame" #afield/rect [760.0 40.0 200.0 60.0] "autorun" false} "blockProperties" [{"name" "code" "language" "kotlin" "path" "c05ab442-80f1-45db-81ef-967958dea1a5_code_.kt" "lines" 11 "characters" 738 "sha256" "9b7fed9855d92151f82c1c4ad552dad3dea21e3423ca770756756d56f8c36472"}]}
```

```kotlin [field-property box="c05ab442-80f1-45db-81ef-967958dea1a5" name="code" path="c05ab442-80f1-45db-81ef-967958dea1a5_code_.kt"]
// Two sourceBlock looks: different numbers, and a + that becomes a -. Each mode at t = 0.5.
val scope = KeyframeScope()
val quiet = scope.Key("level" to sourceBlock { 2.0f * 3.0f + 1.0f })
val loud = scope.Key("level" to sourceBlock { 8.0f * 3.0f - 5.0f })
val modes = [CodeBlendMode.STEP, CodeBlendMode.STATIC, CodeBlendMode.RUNTIME, CodeBlendMode.MIX]
val rows = modes.map { mode ->
    scope.codeBlend = CodeBlendOptions(mode = mode)
    val half = scope.interpolate(quiet, loud, 0.5).values["level"] as SourceBackedBlock<*>
    "| `$mode` | ${scope.codeBlendPlans(quiet, loud).getValue("level").effectiveMode} | ${half()} |"
}
markdown("blocks", "| asked | delivered | value at t = 0.5 |\n|---|---|---|\n" + rows.joinToString("\n"))
```

