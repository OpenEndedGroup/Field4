# Field Document: lobe_garden

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 8 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. Leaf

<!-- field-box id="pen_leaf" index="0" -->

### Narrative

From `code`

One lap of a leaf. x travels towards the tip, y reaches out from the spine,
z separates the two sides. Change the sine, then run just this box.

```edn [field-box id="pen_leaf" role="properties"]
{"id" "pen_leaf" "index" 0 "name" "Leaf" "parents" ["root"] "children" ["pen_grow"] "properties" {"children" #{#afield/box "pen_grow"} "parents" #{#afield/box "root"} "name" "Leaf" "_tombstone" false "frame" #afield/rect [15.0 258.0 140.0 54.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pen_leaf_code_.kt" "lines" 10 "characters" 382 "sha256" "a258ad3c3ea3fa34c7f9b43ad3c6d4430abfa3c717a23199f602704c752fa965"}]}
```

```kotlin [field-property box="pen_leaf" name="code" path="pen_leaf_code_.kt"]
// One lap of a leaf. x travels towards the tip, y reaches out from the spine,
// z separates the two sides. Change the sine, then run just this box.
val width = 0.41
val blade =
    (0..48).map { i ->
        val u = 1.0 - abs(i - 24) / 24.0
        val side = if (i < 24) -1 else 1
        vec(u * u, u, side * width * sin(PI * u))
    }
propUpDown<List<Vec3>>(leafShape) = blade
```

## 2. Grow

<!-- field-box id="pen_grow" index="1" -->

```edn [field-box id="pen_grow" role="properties"]
{"id" "pen_grow" "index" 1 "name" "Grow" "parents" ["root" "pen_leaf"] "children" ["pen_garden"] "properties" {"children" #{#afield/box "pen_garden"} "parents" #{#afield/box "root" #afield/box "pen_leaf"} "name" "Grow" "_tombstone" false "frame" #afield/rect [15.0 340.0 140.0 54.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pen_grow_code_.kt" "lines" 29 "characters" 1004 "sha256" "d59fc883d2d4b2d7447124ddb895c82cbb6294d0d26bf8b5278d7ac4d347304f"}]}
```

```kotlin [field-property box="pen_grow" name="code" path="pen_grow_code_.kt"]
import afield.geometry.path.*

propUpDown<List<Vec3>>(leafShape)
val blade = leafShape

// Change the way a leaf sits on the strip. t goes along it, v goes across.
fun grow(lobe: CurveLobe, pairs: Int, sweep: Double, spread: Double): List<FLine> = buildList {
    for (i in 0 until pairs) {
        val root = (i + 0.5) / pairs
        val tip = root + sweep * (1 - root)
        for (side in listOf(-1, 1)) {
            add(
                fline {
                    blade.forEachIndexed { j, p ->
                        val t = root + p.x * (tip - root) + p.z / pairs
                        val v = side * p.y * spread
                        val q = lobe.point(t.coerceIn(0.0, 1.0), v.coerceIn(-1.0, 1.0))
                        if (j == 0) moveTo(q) else lineTo(q)
                    }
                    close()
                    filled = true
                    color = vec(1, 0.72, 0.4, 0.62)
                },
            )
        }
    }
}

propUpDown<Plant>(plant) = Plant(::grow)
```

## 3. Ink

<!-- field-box id="pen_ink" index="2" -->

```edn [field-box id="pen_ink" role="properties"]
{"id" "pen_ink" "index" 2 "name" "Ink" "parents" ["root"] "children" ["pen_fit"] "properties" {"children" #{#afield/box "pen_fit"} "parents" #{#afield/box "root"} "name" "Ink" "_tombstone" false "frame" #afield/rect [15.0 94.0 140.0 54.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pen_ink_code_.kt" "lines" 22 "characters" 659 "sha256" "75bc5ee5e6365bb3acacf5be049beb2374dfe24c108f49e3b9cad4706f6f8707"}]}
```

```kotlin [field-property box="pen_ink" name="code" path="pen_ink_code_.kt"]
import afield.geometry.path.*

val quill =
    (0..480).map { i ->
        val t = i / 480.0
        val a = t * 6.2831853
        vec(460 * t + 45 * sin(3 * a), 70 * sin(a) + 36 * sin(3 * a + 0.45) + 9 * sin(8 * a), 0)
    }
val scroll =
    (0..540).map { i ->
        val t = i / 540.0
        val a = t * 14.0
        val r = 108 * (1 - t) + 13 + 4 * sin(7 * a)
        vec(r * cos(a), r * sin(a), 0)
    }
val ink =
    (0..360).map { i ->
        val t = i / 360.0
        vec(i, 32 * sin(10 * t) + 12 * sin(27 * t) + 2 * sin(91 * t), 0)
    }

propUpDown<Map<String, List<Vec3>>>(strokes) = mapOf("Quill" to quill, "Scroll" to scroll, "Stroke" to ink)
```

## 4. Fit

<!-- field-box id="pen_fit" index="3" -->

```edn [field-box id="pen_fit" role="properties"]
{"id" "pen_fit" "index" 3 "name" "Fit" "parents" ["root" "pen_ink"] "children" ["pen_garden"] "properties" {"children" #{#afield/box "pen_garden"} "parents" #{#afield/box "root" #afield/box "pen_ink"} "name" "Fit" "_tombstone" false "frame" #afield/rect [15.0 176.0 140.0 54.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pen_fit_code_.kt" "lines" 8 "characters" 294 "sha256" "c563fbffc6b725ec2894c9abad06ee0eb5bb4b52de501134598a40418595e608"}]}
```

```kotlin [field-property box="pen_fit" name="code" path="pen_fit_code_.kt"]
import afield.geometry.path.*

propUpDown<Map<String, List<Vec3>>>(strokes)
val fit = CurveFit(1.05, costs = CurveCosts(quadratic = 2.5))
propUpDown<Map<String, CurveLobes>>(gardens) = strokes.mapValues {
    val tree = it.value.fitCurveTree(fit)
    CurvePyramid(tree).lobes(minArea = 0.01)
}
```

## 5. Map

<!-- field-box id="pen_map" index="4" -->

```edn [field-box id="pen_map" role="properties"]
{"id" "pen_map" "index" 4 "name" "Map" "parents" ["root"] "children" ["pen_garden"] "properties" {"children" #{#afield/box "pen_garden"} "parents" #{#afield/box "root"} "name" "Map" "_tombstone" false "frame" #afield/rect [15.0 422.0 140.0 54.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pen_map_code_.kt" "lines" 26 "characters" 1061 "sha256" "bcb08b2c31478a3acd6f7533f39a215acb340bcd2da6f1b7c939a46a4eedc0da"}]}
```

```kotlin [field-property box="pen_map" name="code" path="pen_map_code_.kt"]
import afield.geometry.path.*
import afield.graphics.render.*

// A click on the patch chooses the very lobe we drew it from.
fun patches(book: CurveLobes, here: CurveLobe, pick: (CurveLobe) -> Unit): List<FLine> {
    val cuts = book.pyramid.cuts
    val coarse = cuts[here.depth].curve.toFLine()
    val fine = cuts[here.depth + 1].curve.toFLine()
    val project = Paper.fit(book.pyramid.tree.sourcePoints(), 30.0, 110.0, 525.0, 340.0)

    coarse.color = vec(1, 1, 1, 0.92)
    fine.color = vec(0.55, 0.83, 0.94, 0.95)
    val regions = book.levels[here.depth].sortedByDescending { abs(it.signedArea) }
    val shapes = regions.map { lobe ->
        lobe.outline().apply {
            filled = true
            color = if (lobe == here) vec(1, 0.72, 0.4, 0.65) else vec(0.6, 0.82, 0.92, 0.24)
            hoverColor = vec(1, 0.85, 0.58, 0.9)
            tooltip = "Lobe " + lobe.id
            onClick = { pick(lobe) }
        }
    }
    return (shapes + coarse + fine).map { it.transform(project) }
}

propUpDown<PatchMap>(patchMap) = PatchMap(::patches)
```

## 6. Profile

<!-- field-box id="pen_profile" index="5" -->

```edn [field-box id="pen_profile" role="properties"]
{"id" "pen_profile" "index" 5 "name" "Profile" "parents" ["root"] "children" ["pen_garden"] "properties" {"children" #{#afield/box "pen_garden"} "parents" #{#afield/box "root"} "name" "Profile" "_tombstone" false "frame" #afield/rect [15.0 504.0 140.0 54.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pen_profile_code_.kt" "lines" 25 "characters" 818 "sha256" "fc8bdebb6c3bfeabd34156d10fc8141ea6b9ef23fc3182cfe843a23f59946f03"}]}
```

```kotlin [field-property box="pen_profile" name="code" path="pen_profile_code_.kt"]
import afield.geometry.path.*
import afield.graphics.render.*

// Click the area under the graph to move the crossbar on the leaf.
fun graph(lobe: CurveLobe, at: Double, scan: (Double) -> Unit): List<FLine> {
    val peak = lobe.maxThickness
    val area = fline {
        moveTo(605, 450)
        for (s in lobe.profile) lineTo(605 + 385 * s.t, 450 - 92 * s.thickness / peak)
        lineTo(990, 450)
        close()
        filled = true
        color = vec(0.52, 0.82, 0.93, 0.45)
        onClick = { hit -> scan(((hit.position.x - 605) / 385.0).coerceIn(0.0, 1.0)) }
    }
    val cursor = fline {
        val x = 605 + 385 * at
        moveTo(x, 450)
        lineTo(x, 350)
        color = vec(1, 0.75, 0.46, 1)
    }
    return listOf(area, cursor)
}

propUpDown<ProfilePlot>(profilePlot) = ProfilePlot(::graph)
```

## 7. Garden

<!-- field-box id="pen_garden" index="6" -->

```edn [field-box id="pen_garden" role="properties"]
{"id" "pen_garden" "index" 6 "name" "Garden" "parents" ["root" "pen_fit" "pen_map" "pen_profile" "pen_grow"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "pen_fit" #afield/box "pen_map" #afield/box "pen_profile" #afield/box "pen_grow"} "name" "Garden" "_tombstone" false "frame" #afield/rect [200.0 12.0 140.0 54.0] "autorun" true} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pen_garden_code_.kt" "lines" 83 "characters" 3103 "sha256" "17c9ecd5f238444b8278f7043be950a52d717090695de7e4b7de758ed4bb1afd"}]}
```

```kotlin [field-property box="pen_garden" name="code" path="pen_garden_code_.kt"]
import afield.geometry.path.*

propUpDown<Map<String, CurveLobes>>(gardens)
propUpDown<Plant>(plant)
propUpDown<PatchMap>(patchMap)
propUpDown<ProfilePlot>(profilePlot)

val books = gardens
val drawMap = patchMap
val drawProfile = profilePlot
val grow = plant
// Click a label above the drawing to set its value, left to right.
var pairs = 11
var sweep = 0.27
var spread = 0.92

fun show(book: CurveLobes, leaf: CurveLobe?, at: Double = leaf?.widest?.t ?: 0.5) {
    val page = mutableListOf<FLine>()
    books.entries.forEachIndexed { i, (name, b) ->
        page += Paper.tab(20 + i * 96.0, 18.0, 90.0, name, b == book) { openBook(b) }
    }
    if (leaf == null) {
        page += Paper.tab(20.0, 80.0, 300.0, "No patches between cuts")
    } else {
        book.levels.forEachIndexed { i, level ->
            val biggest = level.maxByOrNull { it.maxThickness }
            if (biggest != null)
                page +=
                    Paper.tab(20 + 44.0 * i, 60.0, 40.0, "$i", i == leaf.depth) {
                        show(book, biggest)
                    }
        }
        page += drawMap(book, leaf) { show(book, it) }
        page += drawProfile(leaf, at) { show(book, leaf, it) }

        fun dial(x: Double, label: String, set: (Double) -> Unit) {
            page +=
                Paper.tab(x, 54.0, 125.0, label).apply {
                    hoverColor = vec(0.22, 0.39, 0.45, 1)
                    onClick = { hit ->
                        set(((hit.position.x - x) / 125).coerceIn(0.0, 1.0))
                        show(book, leaf, at)
                    }
                }
        }
        dial(605.0, "pairs $pairs") { pairs = 1 + (24 * it).toInt() }
        dial(735.0, "sweep ${sweep.f2}") { sweep = it }
        dial(865.0, "spread ${spread.f2}") { spread = it }

        val section = leaf.section(at)
        val bar = fline {
            moveTo(section.coarse)
            lineTo(section.fine)
            color = vec(1, 1, 1, 1)
        }
        val outline = leaf.outline()
        outline.color = vec(0.56, 0.8, 0.9, 1)
        val zoom = Paper.fit(leaf.profile.flatMap { listOf(it.coarse, it.fine) }, 605.0, 88.0, 385.0, 214.0)
        val drawing = grow(leaf, pairs, sweep, spread) + outline + leaf.axis() + bar
        page += drawing.map { it.transform(zoom) }

        page +=
            Paper.tab(
                605.0,
                18.0,
                385.0,
                "Lobe ${leaf.id}    area ${leaf.signedArea.f2}    width ${section.thickness.f2}",
            )
        leaf.parent?.let { parent ->
            page += Paper.tab(20.0, 476.0, 95.0, "↑ ${parent.id}") { show(book, parent) }
        }
        leaf.children.forEachIndexed { i, child ->
            page += Paper.tab(126 + i % 12 * 70.0, 476 + i / 12 * 32.0, 65.0, "↓ ${child.id}") { show(book, child) }
        }
    }
    lines(page, w = 1020.0, h = 580.0, sizePanel = true)
}

fun openBook(book: CurveLobes) {
    val level = book.levels.getOrNull(1).orEmpty()
    show(book, (level.ifEmpty { book.all }).maxByOrNull { it.maxThickness })
}
openBook(books.values.first())
```

## 8. Paper

<!-- field-box id="pen_paper" index="7" -->

```edn [field-box id="pen_paper" role="properties"]
{"id" "pen_paper" "index" 7 "name" "Paper" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "Paper" "_tombstone" false "frame" #afield/rect [15.0 12.0 140.0 54.0] "box_kind" "shared-kotlin"} "blockProperties" [{"name" "code" "language" "kotlin" "path" "pen_paper_code_.kt" "lines" 56 "characters" 1922 "sha256" "e5c97b51d801c77d57094497abed3448690bf7a29ed2bc9f2fba4ecb93151ea1"}]}
```

```kotlin [field-property box="pen_paper" name="code" path="pen_paper_code_.kt"]
import afield.geometry.path.*
import afield.graphics.render.*
import afield.math.linalg.*

// Place several drawings on one sheet. Use the same frame for every layer.
object Paper {
    fun fit(points: List<Vec3>, x: Double, y: Double, w: Double, h: Double): (Vec3) -> Vec3 {
        val left = points.minOf { it.x }
        val right = points.maxOf { it.x }
        val top = points.minOf { it.y }
        val bottom = points.maxOf { it.y }
        val scale = minOf(w / maxOf(0.001f, right - left), h / maxOf(0.001f, bottom - top))
        return { p ->
            vec(
                x + w / 2 + scale * (p.x - (left + right) / 2),
                y + h / 2 + scale * (p.y - (top + bottom) / 2),
                0,
            )
        }
    }

    fun tab(
        x: Double,
        y: Double,
        w: Double,
        text: String,
        active: Boolean = false,
        click: (() -> Unit)? = null,
    ) = FLine().apply {
        moveTo(x, y)
        lineTo(x + w, y)
        lineTo(x + w, y + 28)
        lineTo(x, y + 28)
        close()
        filled = true
        stroked = false
        color = if (active) vec(0.95, 0.7, 0.44, 1) else vec(0.11, 0.11, 0.11, 1)
        val ink = if (active) vec(0, 0, 0, 1) else vec(1, 1, 1, 1)
        caption = LineCaption(text, x + w / 2, y + 7, size = 14.0, color = ink, anchor = "middle")
        if (click != null) {
            hoverColor = vec(0.35, 0.46, 0.55, 1)
            onClick = { click() }
        }
    }
}

// Signatures of the three drawing passes. Garden supplies the callbacks.
fun interface Plant {
    operator fun invoke(lobe: CurveLobe, pairs: Int, sweep: Double, spread: Double): List<FLine>
}
fun interface PatchMap {
    operator fun invoke(book: CurveLobes, here: CurveLobe, pick: (CurveLobe) -> Unit): List<FLine>
}
fun interface ProfilePlot {
    operator fun invoke(lobe: CurveLobe, at: Double, scan: (Double) -> Unit): List<FLine>
}
```

