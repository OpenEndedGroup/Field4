# Field Document: content_aware_resize

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 3 — a slanted line, measured

<!-- field-box id="retarget_line" index="0" -->

### Narrative

From `code`

a dark line 1.6 px sideways per row: steeper than any seam can follow

```edn [field-box id="retarget_line" role="properties"]
{"id" "retarget_line" "index" 0 "name" "3 — a slanted line, measured" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 — a slanted line, measured" "_tombstone" false "frame" #afield/rect [80.0 360.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "retarget_line_code_.kt" "lines" 33 "characters" 1330 "sha256" "cde96d1c4499af4ddc98497d72bf38d4a398c6903dc3f576d50defb7f102b056"}]}
```

```kotlin [field-property box="retarget_line" name="code" path="retarget_line_code_.kt"]
// a dark line 1.6 px sideways per row: steeper than any seam can follow
val w = 160
val h = 100
val line =
    Img.generate(w, h) { x, y ->
        val centre = 6.0 + 148.0 * y / (h - 1)
        val ink = 1.0 - (abs(x - centre) - 1.0).coerceIn(0.0, 1.0)
        (0.85 - 0.7 * ink).toFloat()
    }

// per row, the darkness-weighted centre of the line, then RMS from the best straight fit
fun straightness(img: Img): Double {
    val centres =
        (0 until img.height).map { y ->
            val dark = (0 until img.width).map { x -> (0.6 - img.at(x, y)).coerceAtLeast(0.0) }
            dark.indices.sumOf { (it + 0.5) * dark[it] } / dark.sum()
        }
    val ys = centres.indices.map { it.toDouble() }
    val my = ys.average()
    val mc = centres.average()
    val slope = ys.indices.sumOf { (ys[it] - my) * (centres[it] - mc) } / ys.sumOf { (it - my) * (it - my) }
    return sqrt(
        ys.indices.sumOf {
            val e = centres[it] - mc - slope * (ys[it] - my)
            e * e
        } / ys.size,
    )
}

val carved = line.seamCarve(120).image
val cut = line.calligraphicCut(120).image
showImgGrid("original" to line, "seam carved" to carved, "calligraphic" to cut, columns = 3, cellSide = 220)
println("RMS px from straight: seam carved ${straightness(carved).f3}, calligraphic ${straightness(cut).f3}")
```

## 2. 1 — target width, seam carving vs calligraphic cutting

<!-- field-box id="retarget_width" index="1" -->

```edn [field-box id="retarget_width" role="properties"]
{"id" "retarget_width" "index" 1 "name" "1 — target width, seam carving vs calligraphic cutting" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 — target width, seam carving vs calligraphic cutting" "_tombstone" false "frame" #afield/rect [80.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "retarget_width_code_.kt" "lines" 20 "characters" 708 "sha256" "2d6da06a30df8d00b8740b4bfc8b5f0e3c7829e427020c720e7e8648388d07ea"}]}
```

```kotlin [field-property box="retarget_width" name="code" path="retarget_width_code_.kt"]
val photo = imgFromFile("public/docs/assets/madp_tetra/bicycle.jpg", 3).scaleBy(0.5)

fun narrowTo(targetWidth: Int) {
    val carved = photo.seamCarve(targetWidth)
    val cut = photo.calligraphicCut(targetWidth)
    showImgGrid(
        "original ${photo.width} px" to photo,
        "seam carved to $targetWidth" to carved.image,
        "calligraphic cut to $targetWidth" to cut.image,
        "seams" to photo.drawFLines(carved.seams, thickness = 0.8),
        "cut axes" to photo.drawFLines(cut.seams, thickness = 0.8),
        columns = 3,
        cellSide = 260,
    )
}

slider("target width", 120.0, photo.width.toDouble(), 4.0, 196.0, channel = "width") {
    narrowTo(it.toInt())
}
narrowTo(196)
```

## 3. 2 — steer a cut with a hand-drawn FLine

<!-- field-box id="retarget_steer" index="2" -->

```edn [field-box id="retarget_steer" role="properties"]
{"id" "retarget_steer" "index" 2 "name" "2 — steer a cut with a hand-drawn FLine" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 — steer a cut with a hand-drawn FLine" "_tombstone" false "frame" #afield/rect [80.0 220.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "retarget_steer_code_.kt" "lines" 17 "characters" 532 "sha256" "f2a03c24da281628697c9bff54e02c13e017a36af6bb918a5e8fe9d44bd2b95a"}]}
```

```kotlin [field-property box="retarget_steer" name="code" path="retarget_steer_code_.kt"]
val photo = imgFromFile("public/docs/assets/madp_tetra/bicycle.jpg", 3).scaleBy(0.5)

// the medial axis, in the photo's pixels, y down, top to bottom: edit and re-run
val axis = fline {
    moveTo(125, 0)
    cubicTo(117, 50, 146, 92, 138, 125)
    lineTo(167, photo.height)
}
axis.color = Vec4(1f, 0.3f, 0.1f, 1f)

val cut = photo.calligraphicCutAlong(axis, removeWidth = 32.0)
showImgGrid(
    "axis" to photo.drawFLines([axis], thickness = 2.0),
    "32 px removed along it" to cut.image,
    columns = 2,
    cellSide = 300,
)
```

