# Field Document: ai4_datalog_session

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. loader

<!-- field-box id="dls_loader" index="0" -->

```edn [field-box id="dls_loader" role="properties"]
{"id" "dls_loader" "index" 0 "name" "loader" "parents" ["root"] "children" ["dls_mesh"] "properties" {"children" #{#afield/box "dls_mesh"} "parents" #{#afield/box "root"} "name" "loader" "_tombstone" false "frame" #afield/rect [40.0 40.0 160.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dls_loader_code_.kt" "lines" 1 "characters" 26 "sha256" "330ec0fbb3173b45e48bc9290f69020bf45e5095542b21a0c555af0a340cc715"}]}
```

```kotlin [field-property box="dls_loader" name="code" path="dls_loader_code_.kt"]
println("loads the data")
```

## 2. mesh

<!-- field-box id="dls_mesh" index="1" -->

```edn [field-box id="dls_mesh" role="properties"]
{"id" "dls_mesh" "index" 1 "name" "mesh" "parents" ["root" "dls_loader"] "children" ["dls_draw"] "properties" {"children" #{#afield/box "dls_draw"} "parents" #{#afield/box "root" #afield/box "dls_loader"} "name" "mesh" "_tombstone" false "frame" #afield/rect [40.0 130.0 160.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dls_mesh_code_.kt" "lines" 1 "characters" 25 "sha256" "e0d5d6dabedbf461b09014d1dd39ecb84f3a9a632d0c60315404f3b63b0e0c39"}]}
```

```kotlin [field-property box="dls_mesh" name="code" path="dls_mesh_code_.kt"]
println("builds a mesh")
```

## 3. draw

<!-- field-box id="dls_draw" index="2" -->

```edn [field-box id="dls_draw" role="properties"]
{"id" "dls_draw" "index" 2 "name" "draw" "parents" ["root" "dls_mesh"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "dls_mesh"} "name" "draw" "_tombstone" false "frame" #afield/rect [40.0 220.0 160.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dls_draw_code_.kt" "lines" 1 "characters" 20 "sha256" "410c69e97c33f88a0fc56e9082b059d85b8ed76297ec02bd9bbb66e328891a6c"}]}
```

```kotlin [field-property box="dls_draw" name="code" path="dls_draw_code_.kt"]
println("draws it")
```

## 4. The session, turn by turn

<!-- field-box id="dls_session" index="3" -->

```edn [field-box id="dls_session" role="properties"]
{"id" "dls_session" "index" 3 "name" "The session, turn by turn" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "The session, turn by turn" "_tombstone" false "frame" #afield/rect [260.0 40.0 360.0 160.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "dls_session_code_.kt" "lines" 19 "characters" 919 "sha256" "a127543a409e4369004200943354021f2b2bed974897a7ab5b4e6bfb2ce100a0"}]}
```

```kotlin [field-property box="dls_session" name="code" path="dls_session_code_.kt"]
import afield.ai.tools.DatalogSession
import afield.ai.tools.DatalogSessionRequest
import afield.ai.tools.addDocumentForAgent

val session = DatalogSession { d -> d.addDocumentForAgent(thisBox.inside.root) }
fun turn(op: String, program: String = "") {
    val r = session.run(DatalogSessionRequest(op, program))
    println("$op: ${r.message}")
    if (r.text.isNotBlank()) println(r.text)
    r.relations.forEach { println("  $it") }
}

turn("assert", "down(A, B) :- child(A, B). down(A, C) :- down(A, B), child(B, C).")
turn("query", "down(L, X), name(L, \"loader\"), name(X, N)")
turn("assert", "leafBelow(A, X) :- down(A, X), !child(X, _).")
turn("query", "leafBelow(L, X), name(L, \"loader\"), name(X, N)")
turn("retract", "down(A, C) :- down(A, B), child(B, C).")
turn("query", "down(L, X), name(L, \"loader\"), name(X, N)")
println("questions ${session.questions}, reusing a kept relation ${session.keptUses}")
```

