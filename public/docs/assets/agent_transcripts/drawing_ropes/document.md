# Field Document: drawing_ropes

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. pull

<!-- field-box id="drawing_ropes_pull" index="0" -->

```edn [field-box id="drawing_ropes_pull" role="properties"]
{"id" "drawing_ropes_pull" "index" 0 "name" "pull" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "pull" "_tombstone" false "frame" #afield/rect [40.0 700.0 180.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "drawing_ropes_pull_code_.kt" "lines" 13 "characters" 430 "sha256" "dd80688ef72efe637dd18a3f2c7736e1bb94c4d3a3fb5517799d8dabcb60ba56"}]}
```

```kotlin [field-property box="drawing_ropes_pull" name="code" path="drawing_ropes_pull_code_.kt"]
val hammock = ArrayList<Double>()
val cord = ArrayList<Double>()

// The last ten seconds of both, in newtons.
loop {
    hammock += notation.tension(notation.named("hammock")!!)
    cord += notation.tension(notation.named("cord")!!)
    if (hammock.size > 600) {
        hammock.removeFirst()
        cord.removeFirst()
    }
    showSignals("hammock" to hammock, "cord" to cord, yTitle = "newtons", width = 700, height = 260)
}
```

## 2. drawing

<!-- field-box id="drawing_ropes_drawing" index="1" -->

```edn [field-box id="drawing_ropes_drawing" role="properties"]
{"id" "drawing_ropes_drawing" "index" 1 "name" "drawing" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "drawing" "_tombstone" false "frame" #afield/rect [40.0 160.0 180.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "drawing_ropes_drawing_code_.kt" "lines" 27 "characters" 1269 "sha256" "1a7d5697ab882325bc40e296e45d3350d1e9abd2c0e365ad7e1056a9aa0ed5f3"}]}
```

```kotlin [field-property box="drawing_ropes_drawing" name="code" path="drawing_ropes_drawing_code_.kt"]
notation {
    roughness = 1.0
    fillStyle = "solid"
    rect(20, 640, 1360, 22, name = "floor", fill = "#868e96", fillStyle = "hachure")

    // a slack rope between two posts, and things to catch
    val left = pin(rect(320, 230, 26, 80, fill = "#868e96"))
    val right = pin(rect(800, 230, 26, 80, fill = "#868e96"))
    strokeWidth = 3.0
    arrow(left, right, name = "hammock", via = [vec(420, 400), vec(573, 440), vec(726, 400)])
    strokeWidth = 1.0
    rect(500, 120, 130, 70, label = "crate", fill = "#e8590c")
    ellipse(420, 40, 70, 70, fill = "#1971c2")
    diamond(630, 20, 90, 80, fill = "#2f9e44")
    text("catch!", 510, 40, size = 36)

    // two marks on one rope, over a peg
    val peg = pin(ellipse(965, 130, 120, 120, fill = "#868e96"))
    val heavy = rect(900, 300, 110, 80, label = "heavy", fill = "#c2255c")
    val light = rect(1070, 440, 50, 34, fill = "#d0bfff")
    arrow(heavy, light, name = "pulley", via = [vec(955, 180), vec(1025, 115), vec(1095, 180)])

    // a lamp on a stroke of the pen
    pin(rect(1190, 90, 160, 20, fill = "#868e96"))
    ellipse(1130, 330, 90, 60, label = "lamp", fill = "#f08c00")
    stroke((0..30).map { k -> vec(1270 - 95 * k / 30.0, 112 + 224 * k / 30.0 + 60 * sin(k * PI / 30)) }, name = "cord")
}
```

## 3. fall

<!-- field-box id="drawing_ropes_fall" index="2" -->

### Narrative

From `code`

a rope that pulls with more than `breakAt` newtons snaps: try 20

```edn [field-box id="drawing_ropes_fall" role="properties"]
{"id" "drawing_ropes_fall" "index" 2 "name" "fall" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "fall" "_tombstone" false "frame" #afield/rect [40.0 60.0 180.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "drawing_ropes_fall_code_.kt" "lines" 2 "characters" 105 "sha256" "e8df505eec4f4aac6665a159c285d559631bb8ac06df0e256b4f47933e3b02fe"}]}
```

```kotlin [field-property box="drawing_ropes_fall" name="code" path="drawing_ropes_fall_code_.kt"]
// a rope that pulls with more than `breakAt` newtons snaps: try 20
notation.gravity(breakAt = 80).run()
```

