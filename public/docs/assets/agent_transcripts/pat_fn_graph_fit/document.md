# Field Document: pat_fn_graph_fit

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 2 · fit the rhythm

<!-- field-box id="pat_fn_fit" index="0" -->

```edn [field-box id="pat_fn_fit" role="properties"]
{"id" "pat_fn_fit" "index" 0 "name" "2 · fit the rhythm" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 · fit the rhythm" "_tombstone" false "frame" #afield/rect [60.0 390.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pat_fn_fit_code_.kt" "lines" 21 "characters" 911 "sha256" "99ac015055efaea0913a2164b24c8f716e00f6f6d17f4e82daa3afdd2cebf11c"}]}
```

````kotlin [field-property box="pat_fn_fit" name="code" path="pat_fn_fit_code_.kt"]
with(Functions) {
    val target = patFn("g:(0.9,0.18) g:(0.1,0.18)", cps = 1.0, range = 0.9)
    // Right structure, wrong numbers — wrong heights and wrong widths.
    val seed = patFn("g:(0.7,0.25) g:(0.3,0.12)", cps = 1.0, range = 0.9)

    val run = fitGradient(target, seed, domain = 0.0..2.0, iterations = 200, lr = 0.02, samples = 96)

    // A pat Fn runs to +infinity, so the plot is told which window to sweep.
    plot(target, 0.0..2.0, channel = "1 target", title = "target")
    plot(run.fitted, 0.0..2.0, channel = "2 fitted", title = "fitted")

    val report =
        """
    seed    ${seed.graphNode().strings["source"]}
    fitted  ${run.fitted.graphNode().strings["source"]}
    RMSE    ${run.initialError.f4} -> ${run.finalError.f4}""".trimIndent()
    println(report)
    markdown("```text\n$report\n```")

    run // Field renders the FnFitRun: RMSE before -> after + a loss sparkline
}
````

## 2. 1 · the pat node

<!-- field-box id="pat_fn_inspect" index="1" -->

### Narrative

From `code`

Each atom is a kernel: g = Gaussian, adsr = a full envelope. The numbers in the
text are the gesture; `cps` is how fast the pattern runs in seconds.

```edn [field-box id="pat_fn_inspect" role="properties"]
{"id" "pat_fn_inspect" "index" 1 "name" "1 · the pat node" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 · the pat node" "_tombstone" false "frame" #afield/rect [60.0 60.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pat_fn_inspect_code_.kt" "lines" 16 "characters" 563 "sha256" "d958e117bb02382b07b9e802e5844097bba2763e993800342b668408ef527f59"}]}
```

````kotlin [field-property box="pat_fn_inspect" name="code" path="pat_fn_inspect_code_.kt"]
// Each atom is a kernel: g = Gaussian, adsr = a full envelope. The numbers in the
// text are the gesture; `cps` is how fast the pattern runs in seconds.
val gesture = patFn("g:(0.3,0.12) adsr:(0.8,0.01,0.08,0.4,0.2)", cps = 2.0, range = 0.9)
val node = gesture.graphNode()

val report =
    """
op        ${node.op}
source    ${node.strings["source"]}
knobs     ${node.children.joinToString("  ") { it.role }}
values    ${gesture.extractParameters().joinToString("  ")}

${gesture.graphText()}""".trimIndent()

println(report)
markdown("```text\n$report\n```")
````

## 3. 3 · what it cannot do

<!-- field-box id="pat_fn_permute" index="2" -->

```edn [field-box id="pat_fn_permute" role="properties"]
{"id" "pat_fn_permute" "index" 2 "name" "3 · what it cannot do" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 · what it cannot do" "_tombstone" false "frame" #afield/rect [620.0 390.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pat_fn_permute_code_.kt" "lines" 23 "characters" 1101 "sha256" "cb306718def196ce623380d2a2c52c05028ae3bf74de089f4033a8317c323d1b"}]}
```

````kotlin [field-property box="pat_fn_permute" name="code" path="pat_fn_permute_code_.kt"]
with(Functions) {
    val target = patFn("g:(0.9,0.18) g:(0.1,0.18)", cps = 1.0, range = 0.9)
    // The high/low arrangement is reversed, and the amplitudes differ too.
    // This seed tests fitting across atom order as well as adjusting heights.
    val mirrored = patFn("g:(0.2,0.18) g:(0.8,0.18)", cps = 1.0, range = 0.9)

    val run = fitGradient(target, mirrored, domain = 0.0..2.0, iterations = 200, lr = 0.02, samples = 96)

    plot(target, 0.0..2.0, channel = "1 target", title = "target")
    plot(run.fitted, 0.0..2.0, channel = "2 stalled", title = "stalled fit")

    val report =
        """
    mirrored seed  ${mirrored.graphNode().strings["source"]}
    ended at       ${run.fitted.graphNode().strings["source"]}
    RMSE           ${run.initialError.f4} -> ${run.finalError.f4}

    It descends, but not to the answer: it escapes into wide kernels, where a
    normalised blend flattens toward the mean of its atom values. Structure search
    (evolve) is the tool for re-assigning values between atoms.""".trimIndent()
    println(report)
    markdown("```text\n$report\n```")
}
````

