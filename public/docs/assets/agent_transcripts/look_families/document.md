# Field Document: look_families

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Saved glow looks

<!-- field-box id="saved_glow_looks" index="0" -->

```edn [field-box id="saved_glow_looks" role="properties"]
{"id" "saved_glow_looks" "index" 0 "name" "Saved glow looks" "parents" ["root"] "children" ["glow_look_families"] "properties" {"children" #{#afield/box "glow_look_families"} "parents" #{#afield/box "root"} "name" "Saved glow looks" "_tombstone" false "frame" #afield/rect [60.0 60.0 180.0 58.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "saved_glow_looks_code_.kt" "lines" 23 "characters" 834 "sha256" "9cdfcdc8ab85b76160663e9e8321679d48b9bb95b06e7da18c83693b0ec76505"}]}
```

```kotlin [field-property box="saved_glow_looks" name="code" path="saved_glow_looks_code_.kt"]
val glow = Structure()
val glowLooks = "glow-family-looks".path
@exported
val keyframeScope = KeyframeScope(schemaVersion = 1)
listOf("radius", "intensity", "falloff").forEach { keyframeScope.target("glow@$it", glow) }

val samples = linkedMapOf(
    "soft" to listOf(3f, 0.20f, 1.5f),
    "hot" to listOf(3f, 0.80f, 1.5f),
    "warm-low" to listOf(5f, 0.35f, 1.2f),
    "warm-mid" to listOf(6f, 0.52f, 1.1f),
    "warm-high" to listOf(7f, 0.68f, 0.8f),
    "wide" to listOf(12f, 0.30f, 2.2f),
    "pin" to listOf(1f, 0.54f, 0.6f),
    "halo" to listOf(9f, 0.61f, 1.7f),
)
samples.forEach { (name, v) ->
    glow.bind("radius") { v[0] }
    glow.bind("intensity") { v[1] }
    glow.bind("falloff") { v[2] }
    keyframeScope.capture().save(glowLooks.resolve("$name.json"), name)
}
println("saved ${samples.size} looks in $glowLooks")
```

## 2. Look families

<!-- field-box id="glow_look_families" index="1" -->

```edn [field-box id="glow_look_families" role="properties"]
{"id" "glow_look_families" "index" 1 "name" "Look families" "parents" ["root" "saved_glow_looks"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "saved_glow_looks"} "name" "Look families" "_tombstone" false "frame" #afield/rect [60.0 180.0 180.0 58.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "glow_look_families_code_.kt" "lines" 12 "characters" 460 "sha256" "a73833b2f0311f8208dcb50c31126549e4946e62938115a3f49cc06e1a39db65"}]}
```

```kotlin [field-property box="glow_look_families" name="code" path="glow_look_families_code_.kt"]
val looks = _keyframeScope.savedLooks("glow-family-looks".path)
val families = looks.families(3)
val heights = looks.familyHeights(3)

println("nearest to soft: " + looks.nearest("soft", 2).joinToString { (name, d) -> "$name ${d.f2}" })
markdown(
    "families",
    "| family | looks | joins at |\n|---|---|---|\n" +
        families.indices.joinToString("\n") { i ->
            "| ${i + 1} | ${families[i].joinToString()} | ${heights[i].f2} |"
        },
)
```

