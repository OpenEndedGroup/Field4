# Field Document: springrep_intro

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. springrep — cut, fillet, draw

<!-- field-box id="springrep_block" index="0" -->

```edn [field-box id="springrep_block" role="properties"]
{"id" "springrep_block" "index" 0 "name" "springrep — cut, fillet, draw" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "springrep — cut, fillet, draw" "_tombstone" false "frame" #afield/rect [80.0 230.0 420.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "springrep_block_code_.kt" "lines" 13 "characters" 673 "sha256" "a994130e29462ecdb7cce49ed1a8588f007a67c12715429d2d30ec5d34cc7217"}]}
```

```kotlin [field-property box="springrep_block" name="code" path="springrep_block_code_.kt"]
import afield.geometry.brep.Brep

// A block with two bores and a slot cut from it, every top rim rounded.
val block = Brep.extrudeRect(80, 50, 20, feature = "block")
val left = Brep.extrudeCircle(16, 30, cx = -22, z = -5, feature = "left")
val right = Brep.extrudeCircle(16, 30, cx = 22, z = -5, feature = "right")
val slot = Brep.extrudeRect(10, 60, 12, z = 10, feature = "slot")
val cut = block - left - right - slot
val part = cut.fillet(2, "block.end" to "left.side", "block.end" to "right.side")

println(part)
println("valid: ${part.check().isEmpty()}")
showMesh(part.mesh(0.02), view = MeshView(yawDegrees = 35.0, pitchDegrees = 32.0), renderer = MeshRenderer.CPU)
```

## 2. springrep — the bracket

<!-- field-box id="springrep_bracket" index="1" -->

```edn [field-box id="springrep_bracket" role="properties"]
{"id" "springrep_bracket" "index" 1 "name" "springrep — the bracket" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "springrep — the bracket" "_tombstone" false "frame" #afield/rect [80.0 80.0 420.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "springrep_bracket_code_.kt" "lines" 12 "characters" 528 "sha256" "7b6377c7baffddcd5089b8a2e4aaa8f8b844dce864433531721409d89bfb5ee2"}]}
```

```kotlin [field-property box="springrep_bracket" name="code" path="springrep_bracket_code_.kt"]
import afield.geometry.brep.Brep

// A 60 × 40 × 8 mm plate, a 12 mm bore through it, the bore's top rim rounded 1.5 mm.
val plate = Brep.extrudeRect(60, 40, 8, feature = "plate")
val bore = Brep.extrudeCircle(12, 10, z = -1, feature = "bore")
val part = (plate - bore).fillet(1.5, "plate.end" to "bore.side")

val m = part.measure()
println("volume  ${m.volume.f6} mm³")
println("area    ${m.area.f6} mm²")
val file = part.writeStep("~/Downloads/bracket.step", name = "bracket")
println("wrote ${file.path}, ${m.faces} faces")
```

