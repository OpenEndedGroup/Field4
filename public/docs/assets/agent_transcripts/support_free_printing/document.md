# Field Document: support_free_printing

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Support-free layers — one spiral toolpath through a flaring vase

<!-- field-box id="support_free_vase" index="0" -->

```edn [field-box id="support_free_vase" role="properties"]
{"id" "support_free_vase" "index" 0 "name" "Support-free layers — one spiral toolpath through a flaring vase" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Support-free layers — one spiral toolpath through a flaring vase" "_tombstone" false "frame" #afield/rect [80.0 230.0 460.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "support_free_vase_code_.kt" "lines" 56 "characters" 2252 "sha256" "5b1916be9a75f3a4af16c0fde28e18e90776bc6f310a3f313c84fd81bf9404b4"}]}
```

```kotlin [field-property box="support_free_vase" name="code" path="support_free_vase_code_.kt"]
import afield.geometry.solid.manifold.*

// A five-pointed vase that twists a quarter turn and flares to over twice its width in 16 mm,
// printed as one spiral. The slider sets the overhang angle; the path is re-threaded each time.
val layerHeight = 0.4
val star =
    (0 until 10).map { i ->
        val r = if (i % 2 == 0) 9.0 else 5.0
        val a = i * PI / 5.0
        r * cos(a) to r * sin(a)
    }
val vase =
    Section.ofDoublePolygon(star)
        .offset(1.5, JoinType.ROUND, circularSegments = 16)
        .extruded(16.0, slices = 64, twistDegrees = 90.0, scaleTop = 2.2)

val redraw = { degrees: Double ->
    val limit = overhangLimitForAngle(layerHeight, degrees)
    val stack = vase.supportFreeLayers(layerHeight, overhangLimit = limit)
    val path = stack.toolpath(spiral = true)
    val jumps = stack.toolpathJumps(spiral = true)
    val drawnPath = fline {
        path.nodes.forEachIndexed { i, n ->
            if (i == 0) moveTo(n.to.x, n.to.z, -n.to.y) else lineTo(n.to.x, n.to.z, -n.to.y)
        }
        thickness = 1.2
        color = vec(1.0, 0.68, 0.3, 1.0)
    }
    val ghost =
        stack.layers
            .filterIndexed { i, _ -> i % 4 == 0 }
            .flatMap { layer ->
                layer.sliced.map { ring ->
                    fline {
                        ring.forEachIndexed { i, p ->
                            if (i == 0) moveTo(p.first, layer.z, -p.second) else lineTo(p.first, layer.z, -p.second)
                        }
                        lineTo(ring[0].first, layer.z, -ring[0].second)
                        color = vec(0.62, 0.72, 0.85, 0.35)
                    }
                }
            }
    three(name = "vase-path", width = 820, height = 460) {
        lines(ghost + drawnPath)
        camera(yaw = 20.0, pitch = 24.0)
        title(
            "${degrees.f0}° from vertical: one toolpath, ${jumps.size} moves between loops, the longest ${(jumps.maxOrNull() ?: 0.0).f2} mm",
        )
        caption(
            "orange: the trimmed spiral · faint blue: the vase as designed · worst overhang ${stack.maxOverhang.f3} of ${limit.f3} mm",
        )
    }
}

slider("overhang angle", min = 5.0, max = 70.0, step = 1.0, initialValue = 30.0) { redraw(it) }
redraw(30.0)
```

## 2. Support-free layers — a gyroid sheet, trimmed to an overhang angle

<!-- field-box id="support_free_gyroid" index="1" -->

```edn [field-box id="support_free_gyroid" role="properties"]
{"id" "support_free_gyroid" "index" 1 "name" "Support-free layers — a gyroid sheet, trimmed to an overhang angle" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Support-free layers — a gyroid sheet, trimmed to an overhang angle" "_tombstone" false "frame" #afield/rect [80.0 80.0 460.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "support_free_gyroid_code_.kt" "lines" 56 "characters" 2736 "sha256" "1bb35eb40a745a5fb19558269ef50b40adb39ca8413d624e1e7f11e6d0327ea5"}]}
```

```kotlin [field-property box="support_free_gyroid" name="code" path="support_free_gyroid_code_.kt"]
import afield.geometry.solid.manifold.*

// A gyroid sheet about 0.8 mm thick, filling a 24 mm block. Drag the slider to change how far
// each 0.5 mm layer may step out past the one below; the trimmed stack is redrawn each time.
val layerHeight = 0.5
val s = 2.0 * PI / 12.0
val gyroid =
    Solid.levelSet(boundsOf(vec(-13.0, -13.0, 0.0), vec(13.0, 13.0, 16.0)), edgeLength = 0.4) { x, y, z ->
        val g = sin(s * x) * cos(s * y) + sin(s * y) * cos(s * z) + sin(s * z) * cos(s * x)
        min(0.3 - abs(g), min(min(12.0 - abs(x), 12.0 - abs(y)), min(z - 0.3, 15.7 - z)))
    }

// Three's y axis is up, so a layer at height z is drawn at y = z. Rings are thinned to points
// at least 0.35 mm apart for drawing only; the trim and its numbers use the full slices.
val drawn = { rings: List<List<Pair<Double, Double>>>, z: Double, dx: Double, rgba: Vec4 ->
    rings.map { ring ->
        val kept = ArrayList<Pair<Double, Double>>()
        for (p in ring) {
            val last = kept.lastOrNull()
            if (last == null || hypot(p.first - last.first, p.second - last.second) >= 0.35) kept += p
        }
        fline {
            kept.forEachIndexed { i, p ->
                if (i == 0) moveTo(p.first + dx, z, -p.second) else lineTo(p.first + dx, z, -p.second)
            }
            lineTo(kept[0].first + dx, z, -kept[0].second)
            color = rgba
            thickness = 1.0
        }
    }
}

val redraw = { degrees: Double ->
    val limit = overhangLimitForAngle(layerHeight, degrees)
    val stack = gyroid.supportFreeLayers(layerHeight, overhangLimit = limit, minFeature = 0.1)
    // Every other layer is drawn, which is enough to read the shape.
    val shown = stack.layers.filterIndexed { i, _ -> i % 2 == 0 }
    val before = shown.flatMap { drawn(it.sliced, it.z, -14.0, vec(0.62, 0.72, 0.85, 0.55)) }
    val after = shown.flatMap { drawn(it.trimmed, it.z, 14.0, vec(1.0, 0.68, 0.3, 0.95)) }
    three(name = "support-free", width = 820, height = 440) {
        lines(before + after)
        camera(yaw = 0.0, pitch = 28.0)
        title("${degrees.f0}° from vertical = ${limit.f3} mm per ${layerHeight} mm layer")
        caption(
            "left: as designed, worst overhang ${stack.maxSlicedOverhang.f2} mm · " +
                "right: trimmed, worst ${stack.maxOverhang.f3} mm, ${(stack.keptFraction * 100).f1}% of the area kept",
        )
    }
    println(
        "${degrees.f0}°: limit ${limit.f3} mm, measured worst ${stack.maxOverhang.f3} mm, " +
            "layers over the limit ${stack.layers.count { it.overhang > limit + 1e-9 }} of ${stack.layers.size}",
    )
}

slider("overhang angle", min = 5.0, max = 70.0, step = 1.0, initialValue = 30.0) { redraw(it) }
redraw(30.0)
```

