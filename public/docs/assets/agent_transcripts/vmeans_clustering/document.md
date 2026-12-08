# Field Document: vmeans_clustering

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. v-Means pair atlas and the 0.01 grid

<!-- field-box id="vmeans_atlas" index="0" -->

### Narrative

From `code`

Five Gaussian blobs of uneven size and width: 240 points (the dataset VMeansTest uses).

```edn [field-box id="vmeans_atlas" role="properties"]
{"id" "vmeans_atlas" "index" 0 "name" "v-Means pair atlas and the 0.01 grid" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "v-Means pair atlas and the 0.01 grid" "_tombstone" false "frame" #afield/rect [80.0 1040.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "vmeans_atlas_code_.kt" "lines" 92 "characters" 3898 "sha256" "5159a12e8fd857ab1359167e248af3b0d69cb9de66567f380df13c4cc284db71"}]}
```

```kotlin [field-property box="vmeans_atlas" name="code" path="vmeans_atlas_code_.kt"]
// Five Gaussian blobs of uneven size and width: 240 points (the dataset VMeansTest uses).
val rng = java.util.Random(1)
val centres = List(5) { vec(rng.nextDouble() * 10, rng.nextDouble() * 10) }
val widths = List(5) { 0.3 + rng.nextDouble() * 0.9 }
val points =
    List(240) { i ->
        val c = (i * 7) % 5
        vec(centres[c].x + rng.nextGaussian() * widths[c], centres[c].y + rng.nextGaussian() * widths[c])
    }
val window = Rect(-4.0, -4.0, 18.0, 18.0)

// Every distinct tree from τ = 0 up to 0.6, and when chosen pairs share a leaf.
val atlas = vec2VMeansAtlas(points, maxThreshold = 0.6)
val grid = atlas.compareWithGrid(step = 0.01, maxThreshold = 0.6)
val missed = grid.missedPairs.first()
// Points i and i + 5 come from one blob: take the pair that shares a leaf longest. Then the last
// point to join point 0, and the first pair the grid misses.
val steady = (0 until points.size - 5).maxBy { i -> atlas.intervals.indices.count { atlas.together(i, i + 5, it) } }
fun firstTogether(i: Int, j: Int) = atlas.intervals.indices.firstOrNull { atlas.together(i, j, it) } ?: -1
val late = (1 until points.size).maxBy { j -> firstTogether(0, j) }
val pairs = [steady to steady + 5, 0 to late, missed]
val colors = okhslSet(pairs.size, saturation = 0.8, lightness = 0.68)

// Left: the pairs on the cloud.
val joins = pairs.mapIndexed { k, (i, j) ->
    polylineFrom([points[i], points[j]]).also {
        it.color = colors[k]
        it.thickness = 2.4
        it.pointed = true
        it.pointSize = 3.0
    }
}
val cloud = pointCloudFLine(points, color = vec(0.75, 0.8, 0.9, 0.5), pointSize = 1.2)

// Middle: one row per pair across τ in [0, 0.6]; thick where the two share a leaf.
fun x(tau: Double) = -2.0 + tau / 0.6 * 14.0
fun rows(lo: Double, hi: Double, xOf: (Double) -> Double) = pairs.flatMapIndexed { k, (i, j) ->
    val y = 2.0 + 4.0 * k
    val base = polylineFrom([vec(xOf(lo), y), vec(xOf(hi), y)]).also {
        it.color = vec(0.6, 0.7, 0.85, 0.5)
        it.thickness = 1.0
    }
    val together = fline {
        for ((m, interval) in atlas.intervals.withIndex()) {
            val a = maxOf(lo, interval.lower)
            val b = minOf(hi, interval.upper)
            if (!atlas.together(i, j, m) || a >= b) continue
            moveTo(xOf(a), y, 0.0)
            lineTo(xOf(b), y, 0.0)
        }
    }
        .also {
            it.color = colors[k]
            it.thickness = 7.0
        }
    listOf(base, together)
}
fun ticks(lo: Double, hi: Double, step: Double, xOf: (Double) -> Double) = fline {
    var t = ceil(lo / step) * step
    while (t <= hi) {
        moveTo(xOf(t), -1.5, 0.0)
        lineTo(xOf(t), 12.0, 0.0)
        t += step
    }
}
    .also {
        it.color = vec(0.6, 0.7, 0.85, 0.35)
        it.thickness = 0.6
    }

// Right: zoomed onto the window where the missed pair parts, with the 0.01 grid as ticks.
val (mi, mj) = missed
val flip = atlas.intervals.first { atlas.together(mi, mj, atlas.intervals.indexOf(it)) != atlas.together(mi, mj, 0) }
val zlo = flip.lower - 0.012
val zhi = flip.upper + 0.012
fun zx(tau: Double) = -2.0 + (tau - zlo) / (zhi - zlo) * 14.0
val change = atlas.pair(mi, mj, 0.0)

showPlaneGrid(
    "one blob, a late join, the grid miss\n${atlas.intervals.size} intervals in [0, 0.6]" to (listOf(cloud) + joins),
    "τ from 0 to 0.6, thick = same leaf\nticks every 0.05" to (rows(0.0, 0.6, ::x) + ticks(0.0, 0.6, 0.05, ::x)),
    "pair ($mi, $mj) flips at %.5f\nand back at %.5f; grid ticks 0.01".format(change.above, flip.upper) to
        (rows(zlo, zhi, ::zx) + ticks(zlo, zhi, 0.01, ::zx)),
    columns = 3,
    cellWidth = 340,
    cellHeight = 340,
    window = window,
)
println(
    "${grid.changingPairs} pairs change in [0, 0.6]; the 0.01 grid visits ${grid.gridIntervalCount} of " +
        "${grid.intervalCount} intervals and misses ${grid.missedPairs.size} pairs: ${grid.missedPairs}",
)
```

## 2. v-Means on a threshold slider

<!-- field-box id="vmeans_slider" index="1" -->

### Narrative

From `code`

Five Gaussian blobs of uneven size and width: 240 points (the dataset VMeansTest uses).

```edn [field-box id="vmeans_slider" role="properties"]
{"id" "vmeans_slider" "index" 1 "name" "v-Means on a threshold slider" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "v-Means on a threshold slider" "_tombstone" false "frame" #afield/rect [80.0 400.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "vmeans_slider_code_.kt" "lines" 25 "characters" 1032 "sha256" "eac77a920ee72a0a1dc5c5725c63950eca2fc86ebbc87a523b3a62a669cac47a"}]}
```

```kotlin [field-property box="vmeans_slider" name="code" path="vmeans_slider_code_.kt"]
// Five Gaussian blobs of uneven size and width: 240 points (the dataset VMeansTest uses).
val rng = java.util.Random(1)
val centres = List(5) { vec(rng.nextDouble() * 10, rng.nextDouble() * 10) }
val widths = List(5) { 0.3 + rng.nextDouble() * 0.9 }
val points =
    List(240) { i ->
        val c = (i * 7) % 5
        vec(centres[c].x + rng.nextGaussian() * widths[c], centres[c].y + rng.nextGaussian() * widths[c])
    }
val window = Rect(-4.0, -4.0, 18.0, 18.0)

fun show(tau: Double) {
    val r = vec2VMeans(points, VMeansOptions(threshold = tau))
    showPlaneGrid(
        "τ = %.3f: %d clusters\nsame tree for τ in [%.3f, %.3f)".format(tau, r.leafCount, r.lower, r.upper) to
            (r.toFLines() + r.asLayer().toFLines(points, drawSpokes = false, pointSize = 1.4, pointAlpha = 0.45f)),
        columns = 1,
        cellWidth = 460,
        cellHeight = 460,
        window = window,
    )
}
slider("threshold", min = 0.05, max = 0.6, step = 0.005, initialValue = 0.25) { show(it) }
displayOpen("controls")
show(0.25)
```

## 3. v-Means splits at three thresholds

<!-- field-box id="vmeans_splits" index="2" -->

### Narrative

From `code`

Five Gaussian blobs of uneven size and width: 240 points (the dataset VMeansTest uses).

```edn [field-box id="vmeans_splits" role="properties"]
{"id" "vmeans_splits" "index" 2 "name" "v-Means splits at three thresholds" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "v-Means splits at three thresholds" "_tombstone" false "frame" #afield/rect [80.0 80.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "vmeans_splits_code_.kt" "lines" 20 "characters" 1047 "sha256" "72e9bd5603b62468efce998073c36779c9e923bffc26647aac51ab7c967606e9"}]}
```

```kotlin [field-property box="vmeans_splits" name="code" path="vmeans_splits_code_.kt"]
// Five Gaussian blobs of uneven size and width: 240 points (the dataset VMeansTest uses).
val rng = java.util.Random(1)
val centres = List(5) { vec(rng.nextDouble() * 10, rng.nextDouble() * 10) }
val widths = List(5) { 0.3 + rng.nextDouble() * 0.9 }
val points =
    List(240) { i ->
        val c = (i * 7) % 5
        vec(centres[c].x + rng.nextGaussian() * widths[c], centres[c].y + rng.nextGaussian() * widths[c])
    }
val window = Rect(-4.0, -4.0, 18.0, 18.0)

// The cloud coloured by leaf, the sector extents as roses and the boundary rays in orange.
fun splits(tau: Double): Pair<String, List<FLine>> {
    val r = vec2VMeans(points, VMeansOptions(threshold = tau))
    val title = "τ = %.2f: %d clusters\nsame tree for τ in [%.3f, %.3f)".format(tau, r.leafCount, r.lower, r.upper)
    return title to
        (r.toFLines() + r.asLayer().toFLines(points, drawSpokes = false, pointSize = 1.4, pointAlpha = 0.45f))
}

showPlaneGrid(splits(0.10), splits(0.25), splits(0.50), columns = 3, cellWidth = 340, cellHeight = 340, window = window)
```

## 4. v-Means step by step

<!-- field-box id="vmeans_steps" index="3" -->

### Narrative

From `code`

Five Gaussian blobs of uneven size and width: 240 points (the dataset VMeansTest uses).

```edn [field-box id="vmeans_steps" role="properties"]
{"id" "vmeans_steps" "index" 3 "name" "v-Means step by step" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "v-Means step by step" "_tombstone" false "frame" #afield/rect [80.0 720.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "vmeans_steps_code_.kt" "lines" 32 "characters" 1583 "sha256" "bcd56844c29bdfe66a71ea6097ae24a00ca9dc48fa92b6acb07203b366359e2c"}]}
```

```kotlin [field-property box="vmeans_steps" name="code" path="vmeans_steps_code_.kt"]
// Five Gaussian blobs of uneven size and width: 240 points (the dataset VMeansTest uses).
val rng = java.util.Random(1)
val centres = List(5) { vec(rng.nextDouble() * 10, rng.nextDouble() * 10) }
val widths = List(5) { 0.3 + rng.nextDouble() * 0.9 }
val points =
    List(240) { i ->
        val c = (i * 7) % 5
        vec(centres[c].x + rng.nextGaussian() * widths[c], centres[c].y + rng.nextGaussian() * widths[c])
    }
val window = Rect(-4.0, -4.0, 18.0, 18.0)

val r = vec2VMeans(points, VMeansOptions(threshold = 0.25))
val grey = pointCloudFLine(points, color = vec(0.75, 0.8, 0.9, 0.7), pointSize = 1.3)
// Which of the root's regions each point fell in.
val region = IntArray(points.size)
r.root.children.forEachIndexed { c, child -> child.indices.forEach { region[it] = c } }
val byRegion = ClusterLayer("root", region).toFLines(points, drawSpokes = false, pointSize = 1.4, pointAlpha = 0.45f)

showPlaneGrid(
    "1. 60 sectors around the mean\nfarthest point per sector" to
        r.toFLines(maxDepth = 0, rayColor = vec(0.0, 0.0, 0.0, 0.0)) + grey,
    "2. rays where neighbours differ\nby more than 0.25 R: ${r.root.boundaryEdges.size} rays" to
        r.toFLines(maxDepth = 0) + byRegion,
    "3. each region again, 30 sectors\naround its own centroid" to
        r.toFLines(minDepth = 1, roseColor = vec(0.9, 0.92, 1.0, 0.8)) + byRegion,
    "4. the leaves\n${r.leafCount} clusters" to
        r.asLayer().toFLines(points, drawSpokes = false, pointSize = 1.4, pointAlpha = 0.45f),
    columns = 4,
    cellWidth = 280,
    cellHeight = 280,
    window = window,
)
```

