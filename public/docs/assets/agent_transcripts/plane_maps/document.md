# Field Document: plane_maps

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 6 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. a marbled sheet on a table

<!-- field-box id="7421baeb-ad7b-5944-9d1c-f3261797cb37" index="0" -->

```edn [field-box id="7421baeb-ad7b-5944-9d1c-f3261797cb37" role="properties"]
{"id" "7421baeb-ad7b-5944-9d1c-f3261797cb37" "index" 0 "name" "a marbled sheet on a table" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a marbled sheet on a table" "_tombstone" false "frame" #afield/rect [60.0 1060.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "7421baeb-ad7b-5944-9d1c-f3261797cb37_code_.kt" "lines" 52 "characters" 1894 "sha256" "599834d351e6a7c12b3ec04f46c9d7cb90badd4bcdc007b059b860e626880a5c"}]}
```

```kotlin [field-property box="7421baeb-ad7b-5944-9d1c-f3261797cb37" name="code" path="7421baeb-ad7b-5944-9d1c-f3261797cb37_code_.kt"]
import afield.geometry.marbling.*
import afield.media.image.*

// a sheet of marbled paper, and a table top made of planks, both drawn flat
val sheet = marbling(400, 290, paper = hexColor("#f6ecd9")) {
    sprinkle(130, radius = 19, colors = [hexColor("#16324f"), hexColor("#c8402f"), hexColor("#e9b63a")], seed = 4)
    thereAndBack(vec(90, 0), spacing = 44)
    comb(vec(0, 26), spacing = 14)
    swirl(200, 145, angle = 2.2, radius = 80)
}
val paper = sheet.lines().map { it + vec(100, 75) }
val planks =
    (0 until 10).flatMap { k ->
        val wood = fline {
            rect(k * 60, 0, 60, 440)
            filled = true
            stroked = false
            color = [hexColor("#6b4226"), hexColor("#7d5030"), hexColor("#74492b")][(k * 7) % 3]
        }
        // the grain is straight lines pulled round a knot
        val knot = Swirl(vec(k * 60 + 30, 60 + (k * 137) % 320), angle = 1.4, radius = 26.0)
        [wood] +
            (1..7).map { g ->
                knot(
                    fline {
                        moveTo(k * 60 + g * 7.5, 0)
                        lineTo(k * 60 + g * 7.5, 440)
                        color = vec(0.16, 0.08, 0.03, 0.55)
                        thickness = 0.7
                    },
                )
            }
    }

fun draw(tilt: Double) {
    // the four corners of the table top, and where they go on the screen
    val far = 230 * tilt
    val table = findHomography(
        [vec(0, 0), vec(600, 0), vec(600, 440), vec(0, 440)],
        [vec(20 + far, 20 + far * 0.35), vec(700 - far, 20 + far * 0.35), vec(700, 460), vec(20, 460)],
    )
    showPlane(
        (planks + paper).through(table),
        window = Rect(0.0, 0.0, 720.0, 480.0),
        width = 720,
        height = 480,
        padding = 0.0,
    )
}

controlGroup("table") { slider("tilt", min = 0.0, max = 1.0, initialValue = 0.6) { draw(it) } }
draw(0.6)
```

## 2. a picture inside itself

<!-- field-box id="49d8abb3-a3a2-5609-a3c6-2d217d98c11a" index="1" -->

```edn [field-box id="49d8abb3-a3a2-5609-a3c6-2d217d98c11a" role="properties"]
{"id" "49d8abb3-a3a2-5609-a3c6-2d217d98c11a" "index" 1 "name" "a picture inside itself" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a picture inside itself" "_tombstone" false "frame" #afield/rect [1060.0 1060.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "49d8abb3-a3a2-5609-a3c6-2d217d98c11a_code_.kt" "lines" 30 "characters" 1094 "sha256" "60b103822ee36323ff55548ff27ebdb1a0b259921c99361cbb126723e3ec9d3c"}]}
```

```kotlin [field-property box="49d8abb3-a3a2-5609-a3c6-2d217d98c11a" name="code" path="49d8abb3-a3a2-5609-a3c6-2d217d98c11a_code_.kt"]
import afield.media.image.*

val girl = javax.imageio.ImageIO.read(java.io.File("public/docs/assets/holder_dither/vermeer_face.jpg")).toImg()
val square = Rect(-1.0, -1.0, 2.0, 2.0)

// how many copies further in you are after going once round the middle
var turns = 1.0
controlGroup("droste") { slider("turns", min = -1.0, max = 1.0, step = 1.0, initialValue = 1.0) { turns = it } }

loop {
    val lean = Complexd(1.0, turns * ln(0.25) / (2 * PI))
    val zoom = 0.25.pow((AnimationClock.nowSeconds() * 0.15) % 1.0)

    // where on the painting each place in the result comes from
    val back = complexMap { z ->
        val p = (z.ln() * lean).exp() * zoom
        // every copy is a quarter the size of the last, so step out to the one that covers this place
        val size = max(abs(p.re), abs(p.im))
        p / 0.25.pow(floor(ln(size) / ln(0.25)))
    }
    val picture = girl.through(
        back.reversed(),
        lies = square,
        window = square,
        outWidth = 560,
        outHeight = 560,
        border = Border.CLAMP,
    )
    showImg(picture, maxSide = 560)
}
```

## 3. a word that hides what it covers

<!-- field-box id="b6c9e649-8c2f-570d-8d35-59c64c7555f5" index="2" -->

```edn [field-box id="b6c9e649-8c2f-570d-8d35-59c64c7555f5" role="properties"]
{"id" "b6c9e649-8c2f-570d-8d35-59c64c7555f5" "index" 2 "name" "a word that hides what it covers" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a word that hides what it covers" "_tombstone" false "frame" #afield/rect [2060.0 1060.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "b6c9e649-8c2f-570d-8d35-59c64c7555f5_code_.kt" "lines" 18 "characters" 681 "sha256" "32d85ab86f809b80d4d75e19d65131f0610444cac0c261c00239314235c7b2b8"}]}
```

```kotlin [field-property box="b6c9e649-8c2f-570d-8d35-59c64c7555f5" name="code" path="b6c9e649-8c2f-570d-8d35-59c64c7555f5_code_.kt"]
import afield.geometry.marbling.*
import afield.graphics.text.*

// a word laid over rings of ink, then combed
val word = layoutText("ebru", typeface("Serif", 150.0)).toFLine()
val b = word.fast2DBounds()
val bath = marbling(297, 150, paper = hexColor("#ffffff")) {
    rings(150, 75, count = 34, radius = 190, colors = [hexColor("#16324f")])
    ink(word + vec(148 - b.x - b.w / 2, 75 - b.y - b.h / 2), hexColor("#c8402f"))
    comb(vec(0, 14), spacing = 26)
}
val white = fline {
    rect(bath.sheet)
    filled = true
    stroked = false
    color = bath.paper
}
showPlane([white] + bath.outlines(thickness = 0.8), window = bath.sheet, width = 760, height = 384, padding = 0.0)
```

## 4. one grid, seven formulas

<!-- field-box id="9189e563-eb38-5821-bd76-4ca96c4634a9" index="3" -->

### Narrative

From `code`

a grid of squares around 0, and what each formula does to it

```edn [field-box id="9189e563-eb38-5821-bd76-4ca96c4634a9" role="properties"]
{"id" "9189e563-eb38-5821-bd76-4ca96c4634a9" "index" 3 "name" "one grid, seven formulas" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "one grid, seven formulas" "_tombstone" false "frame" #afield/rect [1060.0 60.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "9189e563-eb38-5821-bd76-4ca96c4634a9_code_.kt" "lines" 37 "characters" 1130 "sha256" "1eff76c996047a7594f912a80783ab2fdcc7204129bfbfaae4a190b52da59d61"}]}
```

```kotlin [field-property box="9189e563-eb38-5821-bd76-4ca96c4634a9" name="code" path="9189e563-eb38-5821-bd76-4ca96c4634a9_code_.kt"]
// a grid of squares around 0, and what each formula does to it
val grid =
    (-10..10).flatMap { k ->
        val at = k / 5.0 + 0.0001 // just off the axes, where some of these jump
        val shade = if (k % 5 == 0) vec(1.0, 0.7, 0.35, 1.0) else vec(0.55, 0.8, 1.0, 0.7)
        [
            fline {
                moveTo(at, -2)
                lineTo(at, 2)
                color = shade
            },
            fline {
                moveTo(-2, at)
                lineTo(2, at)
                color = shade
            },
        ]
    }
val view = Rect(-3.0, -3.0, 6.0, 6.0)
fun after(f: (Complexd) -> Complexd) = grid.through(complexMap(map = f), within = view)

showPlaneGrid(
    "z" to grid,
    "z * z" to after { z -> z * z },
    "1 / z" to after { z -> 1 / z },
    "(z - 1) / (z + 1)" to after { z -> (z - 1) / (z + 1) },
    "z.exp()" to after { z -> z.exp() },
    "z.ln()" to after { z -> z.ln() },
    "z.sin()" to after { z -> z.sin() },
    "z + 1 / z" to after { z -> z + 1 / z },
    columns = 4,
    cellWidth = 210,
    cellHeight = 210,
    padding = 0.0,
    window = view,
    yUp = true,
)
```

## 5. spiral wallpaper

<!-- field-box id="d18b8901-e506-53e7-b004-df55b7f65e3c" index="4" -->

### Narrative

From `code`

one drop in a unit square, repeated over a flat wallpaper

```edn [field-box id="d18b8901-e506-53e7-b004-df55b7f65e3c" role="properties"]
{"id" "d18b8901-e506-53e7-b004-df55b7f65e3c" "index" 4 "name" "spiral wallpaper" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "spiral wallpaper" "_tombstone" false "frame" #afield/rect [2060.0 60.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "d18b8901-e506-53e7-b004-df55b7f65e3c_code_.kt" "lines" 43 "characters" 1489 "sha256" "98db89861d00e7808ab5066c2b95da827e517d356aebe9fa0fee48008f618fe7"}]}
```

```kotlin [field-property box="d18b8901-e506-53e7-b004-df55b7f65e3c" name="code" path="d18b8901-e506-53e7-b004-df55b7f65e3c_code_.kt"]
// one drop in a unit square, repeated over a flat wallpaper
val inks = [hexColor("#f2b134"), hexColor("#e4572e"), hexColor("#f6efdf"), hexColor("#2e86ab"), hexColor("#76b39d")]
val wallpaper =
    (-22..5).flatMap { i ->
        (0 until 14).map { j ->
            fline {
                moveTo(i + 0.06, j + 0.5)
                cubicTo(i + 0.2, j - 0.15, i + 0.98, j + 0.0, i + 0.98, j + 0.45)
                cubicTo(i + 0.98, j + 0.95, i + 0.4, j + 1.1, i + 0.06, j + 0.5)
                close()
                filled = true
                stroked = false
                color = inks[(i + 2 * j).mod(5)]
            }
        }
    }

var arms = 5
controlGroup("spiral") { slider("arms", min = -7.0, max = 7.0, step = 1.0, initialValue = 5.0) { arms = it.toInt() } }

val view = Rect(-1.0, -0.75, 2.0, 1.5)
val paper = fline {
    rect(view)
    filled = true
    stroked = false
    color = hexColor("#14213d")
}

loop {
    // 14 drops up and `arms` along make one whole turn, so the wallpaper meets itself all the way in
    val turn = Complexd(0.0, 2 * PI) / Complexd(arms, 14.0)
    // five drops along, the colours repeat: slide that far and start again
    val slide = (AnimationClock.nowSeconds() * 0.8) % 5.0
    val roll = complexMap { z -> ((z + slide) * turn).exp() }
    showPlane(
        [paper] + wallpaper.through(roll, within = view),
        window = view,
        width = 720,
        height = 540,
        padding = 0.0,
        interactive = false,
    )
}
```

## 6. bend a line

<!-- field-box id="72b1ddd8-7c26-50c9-b47e-c6ba7d352929" index="5" -->

### Narrative

From `code`

one long straight line and one circle, bent by the same function

```edn [field-box id="72b1ddd8-7c26-50c9-b47e-c6ba7d352929" role="properties"]
{"id" "72b1ddd8-7c26-50c9-b47e-c6ba7d352929" "index" 5 "name" "bend a line" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "bend a line" "_tombstone" false "frame" #afield/rect [60.0 60.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "72b1ddd8-7c26-50c9-b47e-c6ba7d352929_code_.kt" "lines" 26 "characters" 900 "sha256" "1c863ae5f318ac27fa0a2e489213cb6026a05a3581b9af27317e7e8a0a0d4a89"}]}
```

```kotlin [field-property box="72b1ddd8-7c26-50c9-b47e-c6ba7d352929" name="code" path="72b1ddd8-7c26-50c9-b47e-c6ba7d352929_code_.kt"]
// one long straight line and one circle, bent by the same function
val source = [
    fline {
        moveTo(20, 40)
        lineTo(300, 180)
    },
    fline { circle(160, 110, 80) },
]

fun draw(size: Double) {
    val bend = { p: Vec2 -> vec(p.x + size * sin(p.y / 9.0), p.y + size * sin(p.x / 14.0)) }
    val stored = source.map { it.transform { p -> bend(vec(p.x, p.y)).v3 } }
    val carried = source.through(map = bend)
    for (line in carried) line.color = vec(1.0, 0.7, 0.35, 1.0)
    showPlaneGrid(
        "transform { }\n${stored.sumOf { it.nodes.size }} nodes" to stored,
        "through { }\n${carried.sumOf { it.nodes.size }} nodes" to carried,
        columns = 2,
        cellWidth = 380,
        cellHeight = 270,
        window = Rect(0.0, 0.0, 320.0, 220.0),
    )
}

controlGroup("bend") { slider("size", min = 0.0, max = 20.0, initialValue = 10.0) { draw(it) } }
draw(10.0)
```

