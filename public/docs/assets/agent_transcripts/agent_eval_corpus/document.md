# Field Document: agent_eval_corpus

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. What was mined

<!-- field-box id="corpus_summary" index="0" -->

### Narrative

From `code`

The checked-in corpus: tasks by kind and split, and the reasons boxes were not mined.

```edn [field-box id="corpus_summary" role="properties"]
{"id" "corpus_summary" "index" 0 "name" "What was mined" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "What was mined" "_tombstone" false "frame" #afield/rect [60.0 40.0 340.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "corpus_summary_code_.kt" "lines" 17 "characters" 767 "sha256" "7e4d0d8f99961a9d244ca9510423c051638b4befd6c6bfb65c422007caba2ce8"}]}
```

```kotlin [field-property box="corpus_summary" name="code" path="corpus_summary_code_.kt"]
/* The checked-in corpus: tasks by kind and split, and the reasons boxes were not mined. */
val corpus = AgentEvalCorpus.load()
println("${corpus.tasks.size} tasks from ${corpus.transcripts} transcripts (${corpus.codeBoxes} code boxes)")
val rows =
    corpus.tasks
        .groupingBy { it.kind + " / " + it.split }
        .eachCount()
        .toSortedMap()
        .entries
        .joinToString("") { "<tr><td>${it.key}</td><td>${it.value}</td></tr>" }
val dropped =
    corpus.rejectionCounts().entries.take(12).joinToString("") { "<tr><td>${it.key}</td><td>${it.value}</td></tr>" }
display(
    "main",
    "<table><tr><th>kind / split</th><th>tasks</th></tr>$rows</table>" +
        "<table><tr><th>dropped because</th><th>boxes</th></tr>$dropped</table>",
)
```

## 2. One task

<!-- field-box id="corpus_one_task" index="1" -->

### Narrative

From `code`

One held-out task, drawn by seed: the goal and the checks the agent is judged by.

```edn [field-box id="corpus_one_task" role="properties"]
{"id" "corpus_one_task" "index" 1 "name" "One task" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "One task" "_tombstone" false "frame" #afield/rect [60.0 240.0 340.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "corpus_one_task_code_.kt" "lines" 5 "characters" 340 "sha256" "65ea2982876e268961dc95154c9ac9b9a95fa5658cb85fbcb7ab7aff4373484e"}]}
```

```kotlin [field-property box="corpus_one_task" name="code" path="corpus_one_task_code_.kt"]
/* One held-out task, drawn by seed: the goal and the checks the agent is judged by. */
val task = AgentEvalCorpus.select(AgentEvalCorpus.load(), "heldout", 1, seed = 3).first()
println(task.id + " (" + task.kind + ")")
println(task.request.goal)
task.request.checks.forEach { println("  check " + it.kind + " " + it.box + " " + it.text) }
```

