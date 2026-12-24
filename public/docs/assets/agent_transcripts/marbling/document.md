# Field Document: marbling

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 11 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. suminagashi

<!-- field-box id="2ef3c4c1-82db-5b72-a01b-7c3e13a1c040" index="0" -->

```edn [field-box id="2ef3c4c1-82db-5b72-a01b-7c3e13a1c040" role="properties"]
{"id" "2ef3c4c1-82db-5b72-a01b-7c3e13a1c040" "index" 0 "name" "suminagashi" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "suminagashi" "_tombstone" false "frame" #afield/rect [2060.0 880.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "2ef3c4c1-82db-5b72-a01b-7c3e13a1c040_code_.kt" "lines" 16 "characters" 772 "sha256" "21302551e9effa5a1a47ab61f75759bd5cc847294850be52bf5dc52d34f31ed8"}]}
```

```kotlin [field-property box="2ef3c4c1-82db-5b72-a01b-7c3e13a1c040" name="code" path="2ef3c4c1-82db-5b72-a01b-7c3e13a1c040_code_.kt"]
import afield.geometry.marbling.*

val ink = hexColor("#26324a")
val water = hexColor("#f5f0e4")
val bath = marbling(640, 440, paper = water) {
    // two brushes, one with ink and one with clear resin, touched to the water in turn
    rings(210, 200, count = 44, radius = 210, colors = [ink, water])
    rings(470, 290, count = 36, radius = 170, colors = [ink, water])
    rings(420, 90, count = 18, radius = 70, colors = [hexColor("#a8432f"), water])
    // a breath across the surface
    add(Wave(vec(16, 26), length = 330.0))
    add(Wave(vec(-18, 12), length = 190.0, phase = 0.3))
    swirl(320, 230, angle = 1.1, radius = 170)
    swirl(560, 140, angle = -0.9, radius = 120)
}
showPlane(bath.lines(), window = bath.sheet, width = 640, height = 440, padding = 0.0)
```

## 2. four maps

<!-- field-box id="6040e8ed-6b07-58c2-8150-dee72f3c3e8e" index="1" -->

```edn [field-box id="6040e8ed-6b07-58c2-8150-dee72f3c3e8e" role="properties"]
{"id" "6040e8ed-6b07-58c2-8150-dee72f3c3e8e" "index" 1 "name" "four maps" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "four maps" "_tombstone" false "frame" #afield/rect [1060.0 60.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "6040e8ed-6b07-58c2-8150-dee72f3c3e8e_code_.kt" "lines" 43 "characters" 1183 "sha256" "a611191c07a740c0ef2c5bd271aaff6123e0ea455519bd3ed5a09ab370b0a140"}]}
```

```kotlin [field-property box="6040e8ed-6b07-58c2-8150-dee72f3c3e8e" name="code" path="6040e8ed-6b07-58c2-8150-dee72f3c3e8e_code_.kt"]
import afield.geometry.marbling.*

// eight circles, drawn as cream discs on ink
val ink = hexColor("#16324f")
val cream = hexColor("#f6efdf")
val sheet = Rect(0.0, 0.0, 240.0, 240.0)
val rings =
    (8 downTo 1).map { k ->
        fline {
            circle(120, 120, k * 13)
            filled = true
            stroked = false
            color = if (k % 2 == 0) ink else cream
        }
    }
fun after(map: MarblingMap) = [
    fline {
        rect(sheet)
        filled = true
        stroked = false
        color = cream
    },
] + rings.map { map(it) }

val drop = Drop(vec(80, 120), radius = 34.0, color = hexColor("#c8402f"))
showPlaneGrid(
    "a drop" to
        after(drop) +
            fline {
                circle(80, 120, 34)
                filled = true
                stroked = false
                color = drop.color
            },
    "a tine" to after(Comb(shift = vec(0, 80), width = 9.0, through = vec(135, 0))),
    "a comb" to after(Comb(shift = vec(0, 60), spacing = 34.0)),
    "a swirl" to after(Swirl(vec(85, 120), angle = 4.0, radius = 45.0)),
    columns = 4,
    cellWidth = 215,
    cellHeight = 215,
    padding = 0.0,
    window = sheet,
)
```

## 3. marbling_by_hand

<!-- field-box id="2dc728be-681d-5d0a-94d3-14e2a6a039d2" index="2" -->

```edn [field-box id="2dc728be-681d-5d0a-94d3-14e2a6a039d2" role="properties"]
{"id" "2dc728be-681d-5d0a-94d3-14e2a6a039d2" "index" 2 "name" "marbling_by_hand" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "marbling_by_hand" "_tombstone" false "frame" #afield/rect [60.0 1700.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "2dc728be-681d-5d0a-94d3-14e2a6a039d2_code_.kt" "lines" 60 "characters" 1923 "sha256" "a29069b4a92000a344c72d78f62144ed73465d9986eeb7a36269b4c6742bae25"}]}
```

```kotlin [field-property box="2dc728be-681d-5d0a-94d3-14e2a6a039d2" name="code" path="2dc728be-681d-5d0a-94d3-14e2a6a039d2_code_.kt"]
import afield.geometry.marbling.*

val inks = [hexColor("#c8402f"), hexColor("#e9b63a"), hexColor("#2f7f78"), hexColor("#16324f"), hexColor("#f6efdf")]
var ink = 0
var tool = "drop"

val bath = marbling(560, 400, paper = hexColor("#f6efdf")) {
    sprinkle(220, radius = 19, colors = inks, seed = 3)
}

// draw what is on the bath, and what the hand is doing now, if anything
fun draw(doing: MarblingMap? = null) {
    val sheet = marbling(560, 400, paper = bath.paper) {
        steps += bath.steps
        if (doing != null) add(doing)
    }
    lines(
        sheet.lines(tolerance = if (doing == null) 0.08 else 0.4),
        channel = "bath",
        w = 560.0,
        h = 400.0,
        framing = LinesFraming.Fixed(0.0, 0.0, 560.0, 400.0),
        onDrag = ::touch,
    )
}

var path = [vec(0, 0)]
fun touch(e: LinesDragEvent) {
    val here = vec(e.x, e.y)
    path = if (e.phase == LinesDragEvent.Phase.START) [here] else path + here
    val from = path.first()
    val pull = here - from
    val step = when (tool) {
        // press, and pull outwards for a bigger drop
        "drop" -> Drop(from, 12.0 + pull.length(), inks[ink])
        // pull the comb the way you want the ink to go
        "comb" -> Comb(pull, spacing = 40.0, through = from)
        // pull sideways to wind it up
        "swirl" -> Swirl(from, angle = pull.x / 40.0, radius = 70.0)
        else -> Stylus(path, radius = 16.0)
    }
    if (e.phase == LinesDragEvent.Phase.END) {
        bath.add(step)
        draw()
    } else draw(step)
}

controlGroup("tools") {
    keys("drop", "comb", "swirl", "stick") { key, down -> if (down) tool = ["drop", "comb", "swirl", "stick"][key] }
    keys("red", "gold", "teal", "undo") { key, down ->
        if (down && key < 3) ink = key
        if (down && key == 3) {
            bath.steps.removeLastOrNull()
            draw()
        }
    }
}
draw()
displayOpen("tools")
displayOpen("bath")
```

## 4. look closer

<!-- field-box id="f1d665b5-b687-5e63-9a0a-f7b81226d918" index="3" -->

```edn [field-box id="f1d665b5-b687-5e63-9a0a-f7b81226d918" role="properties"]
{"id" "f1d665b5-b687-5e63-9a0a-f7b81226d918" "index" 3 "name" "look closer" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "look closer" "_tombstone" false "frame" #afield/rect [60.0 2520.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "f1d665b5-b687-5e63-9a0a-f7b81226d918_code_.kt" "lines" 19 "characters" 905 "sha256" "9ff2f599a8d7d052d1a4488351e413f2f60f580aafd0a80197f6210a6b3ede27"}]}
```

```kotlin [field-property box="f1d665b5-b687-5e63-9a0a-f7b81226d918" name="code" path="f1d665b5-b687-5e63-9a0a-f7b81226d918_code_.kt"]
import afield.geometry.marbling.*

val bath = marbling(300, 300, paper = hexColor("#f4ead2")) {
    sprinkle(70, radius = 22, colors = [hexColor("#23153f")], seed = 1)
    sprinkle(70, radius = 22, colors = [hexColor("#d9481f")], seed = 2)
    sprinkle(80, radius = 18, colors = [hexColor("#f6c417")], seed = 3)
    thereAndBack(vec(120, 0), spacing = 48)
    comb(vec(0, 34), spacing = 14)
}
// the same bath through a smaller and smaller window, drawn afresh for each
fun near(size: Double) = Rect(158.0 - size / 2, 152.0 - size / 2, size, size)
val views = [300.0, 30.0, 3.0]
val panels = views.map { size ->
    "${(300 / size).i}×" to
        bath.lines(tolerance = size / 4000, within = near(size)).map {
            it * (300 / size) + vec(-near(size).x, -near(size).y) * (300 / size)
        }
}
showPlaneGrid(*panels.toTypedArray(), columns = 3, cellWidth = 280, cellHeight = 280, padding = 0.0)
```

## 5. step by step

<!-- field-box id="40f1aa61-d439-5404-9cd9-16810f777487" index="4" -->

```edn [field-box id="40f1aa61-d439-5404-9cd9-16810f777487" role="properties"]
{"id" "40f1aa61-d439-5404-9cd9-16810f777487" "index" 4 "name" "step by step" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "step by step" "_tombstone" false "frame" #afield/rect [2060.0 60.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "40f1aa61-d439-5404-9cd9-16810f777487_code_.kt" "lines" 24 "characters" 851 "sha256" "525558e470c38627f1d3481180b10d83de3374b8844bab9c5117fb90428fb285"}]}
```

```kotlin [field-property box="40f1aa61-d439-5404-9cd9-16810f777487" name="code" path="40f1aa61-d439-5404-9cd9-16810f777487_code_.kt"]
import afield.geometry.marbling.*

val bath = marbling(300, 300, paper = hexColor("#f6efdf")) {
    sprinkle(60, radius = 20, colors = [hexColor("#16324f")], seed = 1)
    sprinkle(60, radius = 20, colors = [hexColor("#c8402f")], seed = 2)
    sprinkle(60, radius = 15, colors = [hexColor("#e9b63a"), hexColor("#f6efdf")], seed = 3)
    comb(vec(90, 0), spacing = 50)
    comb(vec(-90, 0), spacing = 50, offset = 0.5)
    comb(vec(0, 30), spacing = 15)
}
fun after(count: Int) = bath.upTo(count).lines()
showPlaneGrid(
    "one colour" to after(60),
    "a second pushes it aside" to after(120),
    "two more" to after(180),
    "a comb drawn right" to after(181),
    "and back, between" to after(182),
    "a finer comb, down" to after(183),
    columns = 3,
    cellWidth = 280,
    cellHeight = 280,
    padding = 0.0,
    window = bath.sheet,
)
```

## 6. bouquet

<!-- field-box id="c4ce5d97-b874-5292-b297-6bb5020d5e77" index="5" -->

```edn [field-box id="c4ce5d97-b874-5292-b297-6bb5020d5e77" role="properties"]
{"id" "c4ce5d97-b874-5292-b297-6bb5020d5e77" "index" 5 "name" "bouquet" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "bouquet" "_tombstone" false "frame" #afield/rect [1060.0 880.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "c4ce5d97-b874-5292-b297-6bb5020d5e77_code_.kt" "lines" 15 "characters" 875 "sha256" "3a503b2da7f16822c7892493a4b0351d713b7d07d3b3d733d9f1586999e96e53"}]}
```

```kotlin [field-property box="c4ce5d97-b874-5292-b297-6bb5020d5e77" name="code" path="c4ce5d97-b874-5292-b297-6bb5020d5e77_code_.kt"]
import afield.geometry.marbling.*

val bath = marbling(640, 440, paper = hexColor("#f4ead2")) {
    sprinkle(110, radius = 24, colors = [hexColor("#16324f")], seed = 1)
    sprinkle(110, radius = 24, colors = [hexColor("#b8352c")], seed = 2)
    sprinkle(120, radius = 20, colors = [hexColor("#e3b04b"), hexColor("#f4ead2")], seed = 3)
    sprinkle(90, radius = 13, colors = [hexColor("#2f7f78"), hexColor("#fbf3dc")], seed = 4)
    // nonpareil: there and back, then a fine comb across
    thereAndBack(vec(150, 0), spacing = 48)
    comb(vec(0, 30), spacing = 12)
    // bouquet: two rows of wide-set tines, weaving opposite ways
    comb(vec(0, -70), spacing = 120, width = 22, sway = 24, swayLength = 130)
    comb(vec(0, -70), spacing = 120, width = 22, offset = 0.5, sway = 24, swayLength = 130, swayPhase = 0.5)
}
showImg(bath.raster(960, samples = 3), maxSide = 960)
```

## 7. a word as ink

<!-- field-box id="6df4ae4c-e87c-5f34-9c3d-664d77b10810" index="6" -->

```edn [field-box id="6df4ae4c-e87c-5f34-9c3d-664d77b10810" role="properties"]
{"id" "6df4ae4c-e87c-5f34-9c3d-664d77b10810" "index" 6 "name" "a word as ink" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a word as ink" "_tombstone" false "frame" #afield/rect [1060.0 1700.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "6df4ae4c-e87c-5f34-9c3d-664d77b10810_code_.kt" "lines" 17 "characters" 815 "sha256" "c244ecc4348d5826b55e14eb8cc36b0855938f9a640a1b4842998dbc85888198"}]}
```

```kotlin [field-property box="6df4ae4c-e87c-5f34-9c3d-664d77b10810" name="code" path="6df4ae4c-e87c-5f34-9c3d-664d77b10810_code_.kt"]
import afield.geometry.marbling.*
import afield.graphics.text.*

// the word as one filled line, holes and all, centred on the sheet
val word = layoutText("ebru", typeface("Serif", 330.0)).toFLine()
val b = word.fast2DBounds()
val centred = word + vec(360 - b.x - b.w / 2, 180 - b.y - b.h / 2)

val bath = marbling(720, 360, paper = hexColor("#f6efdf")) {
    sprinkle(130, radius = 26, colors = [hexColor("#c8402f")], seed = 7)
    sprinkle(140, radius = 17, colors = [hexColor("#e9b63a"), hexColor("#f6efdf")], seed = 8)
    ink(centred, hexColor("#16324f"))
    // a few pale drops push the letters about
    sprinkle(26, radius = 9, colors = [hexColor("#f6efdf")], seed = 9, margin = 0)
    comb(vec(0, 20), spacing = 20)
}
showPlane(bath.lines(), window = bath.sheet, width = 720, height = 360, padding = 0.0)
```

## 8. stone

<!-- field-box id="2b111a9d-1078-58b4-9073-8f5cfecd2b4f" index="7" -->

```edn [field-box id="2b111a9d-1078-58b4-9073-8f5cfecd2b4f" role="properties"]
{"id" "2b111a9d-1078-58b4-9073-8f5cfecd2b4f" "index" 7 "name" "stone" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "stone" "_tombstone" false "frame" #afield/rect [60.0 880.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "2b111a9d-1078-58b4-9073-8f5cfecd2b4f_code_.kt" "lines" 10 "characters" 584 "sha256" "9c52b6bdfa306a992b72189bb6ab8c2bc07f69d8126464d02d077cde3ee0c632"}]}
```

```kotlin [field-property box="2b111a9d-1078-58b4-9073-8f5cfecd2b4f" name="code" path="2b111a9d-1078-58b4-9073-8f5cfecd2b4f_code_.kt"]
import afield.geometry.marbling.*

val bath = marbling(640, 440, paper = hexColor("#f3f1ea")) {
    // the first colour down is squeezed into veins by everything after it
    sprinkle(100, radius = 20, colors = [hexColor("#15151c")], seed = 1)
    sprinkle(140, radius = 27, colors = [hexColor("#8f3b30")], seed = 2)
    sprinkle(360, radius = 7.5, colors = [hexColor("#1f86c4")], variety = 0.6, seed = 3)
    sprinkle(420, radius = 6.5, colors = [hexColor("#f2d21b")], variety = 0.6, seed = 4)
}
showPlane(bath.lines(), window = bath.sheet, width = 640, height = 440, padding = 0.0)
```

## 9. for a plotter

<!-- field-box id="54d55dd3-1c51-5f94-8bfc-1a1eb716d7d5" index="8" -->

```edn [field-box id="54d55dd3-1c51-5f94-8bfc-1a1eb716d7d5" role="properties"]
{"id" "54d55dd3-1c51-5f94-8bfc-1a1eb716d7d5" "index" 8 "name" "for a plotter" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "for a plotter" "_tombstone" false "frame" #afield/rect [1060.0 2520.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "54d55dd3-1c51-5f94-8bfc-1a1eb716d7d5_code_.kt" "lines" 23 "characters" 843 "sha256" "ac48f1627238606b932366da031ec76a48b52081f7b924f4b0d767466cfb4ceb"}]}
```

```kotlin [field-property box="54d55dd3-1c51-5f94-8bfc-1a1eb716d7d5" name="code" path="54d55dd3-1c51-5f94-8bfc-1a1eb716d7d5_code_.kt"]
import afield.geometry.leaper.plotterSvg
import afield.geometry.marbling.*

val bath = marbling(297, 210, paper = hexColor("#ffffff")) {
    rings(110, 100, count = 22, radius = 100, colors = [hexColor("#16324f"), hexColor("#c8402f")])
    rings(215, 120, count = 16, radius = 70, colors = [hexColor("#16324f")])
    comb(vec(0, 40), spacing = 60)
    swirl(200, 90, 2.0, 60)
}
val pens = bath.outlines(thickness = 0.8)
val svg = plotterSvg(pens, widthMm = 297.0, heightMm = 210.0)
val file = java.io.File(System.getProperty("java.io.tmpdir"), "marbling.svg")
file.writeText(svg)
print("${pens.size} strokes in $file")

// the same strokes on screen
val white = fline {
    rect(bath.sheet)
    filled = true
    stroked = false
    color = bath.paper
}
showPlane([white] + pens, window = bath.sheet, width = 760, height = 537, padding = 0.0)
```

## 10. shawl

<!-- field-box id="696a2cb9-c899-5589-8710-8e40766c079b" index="9" -->

```edn [field-box id="696a2cb9-c899-5589-8710-8e40766c079b" role="properties"]
{"id" "696a2cb9-c899-5589-8710-8e40766c079b" "index" 9 "name" "shawl" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "shawl" "_tombstone" false "frame" #afield/rect [60.0 60.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "696a2cb9-c899-5589-8710-8e40766c079b_code_.kt" "lines" 25 "characters" 978 "sha256" "a12b01e8594096dba6adb4dd4714fa8e38a404df9f88082135b018c171b92701"}]}
```

```kotlin [field-property box="696a2cb9-c899-5589-8710-8e40766c079b" name="code" path="696a2cb9-c899-5589-8710-8e40766c079b_code_.kt"]
import afield.geometry.marbling.*

val green = hexColor("#12372f")
val bath = marbling(720, 440, paper = hexColor("#f6ecd9")) {
    sprinkle(120, radius = 22, colors = [green], seed = 1)
    sprinkle(130, radius = 22, colors = [hexColor("#d6402b")], seed = 2)
    sprinkle(100, radius = 18, colors = [hexColor("#c2287a")], seed = 3)
    sprinkle(130, radius = 16, colors = [hexColor("#e9cf4a")], seed = 4)
    sprinkle(100, radius = 11, colors = [hexColor("#fbf3dc"), green], seed = 5)
    // there and back sideways, then a fine comb down
    thereAndBack(vec(150, 0), spacing = 48)
    comb(vec(0, 30), spacing = 13)
    // and turned by hand
    for ((x, y, turn) in
        [
            Triple(120, 130, 1),
            Triple(330, 300, -1),
            Triple(540, 130, 1),
            Triple(690, 330, -1),
            Triple(60, 380, -1),
        ]) {
        swirl(x, y, angle = 1.6 * turn, radius = 150)
    }
}
showImg(bath.raster(1080, samples = 3), maxSide = 1080)
```

## 11. a picture in the bath

<!-- field-box id="ecdbbfb2-752b-5f11-a59f-6106726c1769" index="10" -->

```edn [field-box id="ecdbbfb2-752b-5f11-a59f-6106726c1769" role="properties"]
{"id" "ecdbbfb2-752b-5f11-a59f-6106726c1769" "index" 10 "name" "a picture in the bath" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a picture in the bath" "_tombstone" false "frame" #afield/rect [2060.0 1700.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ecdbbfb2-752b-5f11-a59f-6106726c1769_code_.kt" "lines" 14 "characters" 458 "sha256" "03d6f4ab4fc2e1f79b025f6218840e5ab3fbf1ead7eb433c6d3f4ad0c2af85ea"}]}
```

```kotlin [field-property box="ecdbbfb2-752b-5f11-a59f-6106726c1769" name="code" path="ecdbbfb2-752b-5f11-a59f-6106726c1769_code_.kt"]
import afield.geometry.marbling.*
import afield.media.image.*

val girl = javax.imageio.ImageIO.read(java.io.File("public/docs/assets/holder_dither/vermeer_face.jpg")).toImg()
val bath = marbling(544, 640) {
    comb(vec(0, 34), spacing = 30)
    swirl(420, 120, angle = -3.0, radius = 100)
}
showImgGrid(
    "the painting" to girl,
    "combed down, the turban turned" to bath.raster(544, photo = girl, samples = 3),
    columns = 2,
    cellSide = 460,
)
```

