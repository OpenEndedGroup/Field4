# Field Document: gaussian_skin

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 2 - Gaussian beside inverse distance

<!-- field-box id="compare" index="0" -->

### Narrative

From `code`

A grid and a ring drawn once, as short segments so they can bend between their points.

```edn [field-box id="compare" role="properties"]
{"id" "compare" "index" 0 "name" "2 - Gaussian beside inverse distance" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 - Gaussian beside inverse distance" "_tombstone" false "frame" #afield/rect [60.0 720.0 420.0 136.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "compare_code_.kt" "lines" 56 "characters" 1835 "sha256" "b154d75f48c8a478c20dcf0f5abde7d182fbd5c59cb0ddd69a3d3c9fc8d767bf"}]}
```

```kotlin [field-property box="compare" name="code" path="compare_code_.kt"]
// A grid and a ring drawn once, as short segments so they can bend between their points.
val drawing = mutableListOf<FLine>()
for (i in 0..8) {
    drawing += fline {
        for (k in 0..40) {
            val p = vec(40 + 30 * i, 40 + 6 * k, 0)
            if (k == 0) moveTo(p) else lineTo(p)
        }
    }
    drawing += fline {
        for (k in 0..40) {
            val p = vec(40 + 6 * k, 40 + 30 * i, 0)
            if (k == 0) moveTo(p) else lineTo(p)
        }
    }
}
drawing += fline {
    for (k in 0..96) {
        val a = 2 * PI * k / 96
        val p = vec(160 + 70 * cos(a), 160 + 70 * sin(a), 0)
        if (k == 0) moveTo(p) else lineTo(p)
    }
}

// Four handles: two held still, one dragged up and right, one turned a quarter.
val handles = [vec(70, 70, 0), vec(250, 70, 0), vec(70, 250, 0), vec(250, 250, 0)]
val poses = [
    HandlePose(handles[0]),
    HandlePose(handles[1]),
    HandlePose(vec(120, 210, 0)),
    HandlePose.turned(vec(270, 290, 0), turn = PI / 2),
]

fun panel(skin: GaussianSkin, dx: Double, ink: Vec4): List<FLine> {
    val shift = { p: Vec3 -> vec(p.x + dx, p.y, p.z) }
    val bent = drawing.map { skin.pose(it, poses).transform(shift).apply { color = ink } }
    val rings = skin.kernels(poses.map { it.to }).map { it.transform(shift).apply { color = vec(1.0, 0.8, 0.3, 0.5) } }
    val dots = poses.map {
        fline {
            moveTo(shift(it.to))
            pointed = true
            pointSize = 7.0
            color = vec(1.0, 0.5, 0.25, 1.0)
        }
    }
    return bent + rings + dots
}

val gaussian = GaussianSkin(handles, 60.0)
val shepard = GaussianSkin(handles, 60.0, SkinWeights.INVERSE_DISTANCE)
lines(
    panel(gaussian, 0.0, vec(0.55, 0.85, 1.0, 0.9)) + panel(shepard, 330.0, vec(0.8, 0.7, 1.0, 0.9)),
    w = 660.0,
    h = 340.0,
    fitToSize = true,
)
```

## 2. 1 - Drag the handles

<!-- field-box id="drag" index="1" -->

### Narrative

From `code`

Drag the orange handles. Each owns the part of the drawing inside its amber kernel ring, and
the parts between handles blend their moves. Change `width` to make the kernels reach further,
or `weighting` to SkinWeights.INVERSE_DISTANCE to compare Shepard's weights.

```edn [field-box id="drag" role="properties"]
{"id" "drag" "index" 1 "name" "1 - Drag the handles" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 - Drag the handles" "_tombstone" false "frame" #afield/rect [60.0 60.0 420.0 136.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "drag_code_.kt" "lines" 50 "characters" 1697 "sha256" "b58b4abbd27aa8bf414bb90e5078404d6049220543447d559cd3aa863fc268ba"}]}
```

```kotlin [field-property box="drag" name="code" path="drag_code_.kt"]
/*
Drag the orange handles. Each owns the part of the drawing inside its amber kernel ring, and
the parts between handles blend their moves. Change `width` to make the kernels reach further,
or `weighting` to SkinWeights.INVERSE_DISTANCE to compare Shepard's weights.
*/
val width = 25.0
val weighting = SkinWeights.GAUSSIAN

// A grid and a ring drawn once, as short segments so they can bend between their points.
val drawing = mutableListOf<FLine>()
for (i in 0..6) {
    drawing += fline {
        for (k in 0..40) {
            val p = vec(-60 + 20 * i, -60 + 3 * k, 0)
            if (k == 0) moveTo(p) else lineTo(p)
        }
    }
    drawing += fline {
        for (k in 0..40) {
            val p = vec(-60 + 3 * k, -60 + 20 * i, 0)
            if (k == 0) moveTo(p) else lineTo(p)
        }
    }
}
drawing += fline {
    for (k in 0..96) {
        val a = 2 * PI * k / 96
        val p = vec(40 * cos(a), 40 * sin(a), 0)
        if (k == 0) moveTo(p) else lineTo(p)
    }
}

val bind = [vec(-45, -45, 0), vec(45, -45, 0), vec(-45, 45, 0), vec(45, 45, 0), vec(0, 0, 0)]
val skin = GaussianSkin(bind, width, weighting)
val at = bind.map { vec(it.x, it.y, it.z) }.toMutableList()

fun draw() {
    three(name = "skin", height = 480) {
        val bent = drawing.map { skin.pose(it, at).apply { color = vec(0.55, 0.85, 1.0, 0.9) } }
        val rings = skin.kernels(at).map { it.apply { color = vec(1.0, 0.8, 0.3, 0.5) } }
        lines(bent + rings)
        at.forEachIndexed { i, p ->
            handle("h$i", at = p, label = "h$i", normal = vec(0, 0, 1), color = "#ff8a65") { drag ->
                at[i] = drag.position
                draw()
            }
        }
    }
}
draw()
```

