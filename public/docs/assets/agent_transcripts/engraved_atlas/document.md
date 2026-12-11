# Field Document: engraved_atlas

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 7 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. engraved to coloured

<!-- field-box id="549d225a-e7ce-5daa-8e86-771c4a19f1fd" index="0" -->

```edn [field-box id="549d225a-e7ce-5daa-8e86-771c4a19f1fd" role="properties"]
{"id" "549d225a-e7ce-5daa-8e86-771c4a19f1fd" "index" 0 "name" "engraved to coloured" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "engraved to coloured" "_tombstone" false "frame" #afield/rect [620.0 340.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "549d225a-e7ce-5daa-8e86-771c4a19f1fd_code_.kt" "lines" 15 "characters" 683 "sha256" "02fb86a476c5883f6586c05cc57cad6ae45e5be5222e33733d6ae5d28352ac5e"}]}
```

```kotlin [field-property box="549d225a-e7ce-5daa-8e86-771c4a19f1fd" name="code" path="549d225a-e7ce-5daa-8e86-771c4a19f1fd_code_.kt"]
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(200).smoothed(2)
val plate = engrave(map, EngravingStyle(ripples = 5)).all()
val colours = wash(map, WashStyle.HEIGHTENED)

// 0 is the bare engraving, 1 the full colour with the engraving printed lighter over it
fun draw(colour: Double) {
    val picture = paper(map) + faded(colours, colour) + faded(plate, 1.0 - 0.45 * colour)
    lines(picture, channel = "plate", w = 360.0, h = 700.0, fitToSize = true)
}

slider("engraved ↔ coloured", min = 0.0, max = 1.0, initialValue = 0.5) { draw(it) }
draw(0.5)
```

## 2. corsica plate

<!-- field-box id="01c9440a-9660-50c5-bcbd-85c46ecdefbd" index="1" -->

```edn [field-box id="01c9440a-9660-50c5-bcbd-85c46ecdefbd" role="properties"]
{"id" "01c9440a-9660-50c5-bcbd-85c46ecdefbd" "index" 1 "name" "corsica plate" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "corsica plate" "_tombstone" false "frame" #afield/rect [60.0 60.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "01c9440a-9660-50c5-bcbd-85c46ecdefbd_code_.kt" "lines" 12 "characters" 621 "sha256" "5c2bf400b13cdef90df3a7bddc0687e9796e29272e3a29677ba1b053acce48e6"}]}
```

```kotlin [field-property box="01c9440a-9660-50c5-bcbd-85c46ecdefbd" name="code" path="01c9440a-9660-50c5-bcbd-85c46ecdefbd_code_.kt"]
import afield.geometry.terrain.*

// Corsica from the public Terrain Tiles: two zoom-8 tiles, the sea made shallow so the land gets the
// whole height range, cropped to the island and resampled to 180 samples across
val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(2)

val style = EngravingStyle(crossHatchSlope = 1.2)
val plate = engrave(map, style)
val title = atlasLabel("Corsica", 4.0, 40.0, size = 14.0)

showPlaneGrid("${plate.summary()}" to paper(map) + plate.all() + title, columns = 1, cellWidth = 560)
```

## 3. colour styles

<!-- field-box id="325263fb-75ce-5909-8c2b-45f5045eddf5" index="2" -->

```edn [field-box id="325263fb-75ce-5909-8c2b-45f5045eddf5" role="properties"]
{"id" "325263fb-75ce-5909-8c2b-45f5045eddf5" "index" 2 "name" "colour styles" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "colour styles" "_tombstone" false "frame" #afield/rect [340.0 60.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "325263fb-75ce-5909-8c2b-45f5045eddf5_code_.kt" "lines" 13 "characters" 586 "sha256" "5bef1c243c18b4219cf58a8555e008d76901c9cbdccc4bb39694ac392ddfbc62"}]}
```

```kotlin [field-property box="325263fb-75ce-5909-8c2b-45f5045eddf5" name="code" path="325263fb-75ce-5909-8c2b-45f5045eddf5_code_.kt"]
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(110).smoothed(1)
val plate = engrave(map, EngravingStyle(ripples = 5)).all()

// the same plate over three washes, each with the paper's tooth showing through
val styles = [WashStyle.LIMNED, WashStyle.FULL_WASH, WashStyle.HEIGHTENED]
showPlaneGrid(
    *styles.map { s -> s.name.lowercase().replace('_', ' ') to wash(map, s, unevenness = 1.0) + plate }.toTypedArray(),
    columns = 3,
    cellWidth = 300,
)
```

## 4. engraving sliders

<!-- field-box id="b985a364-961c-5de9-b15a-a415739d796b" index="3" -->

```edn [field-box id="b985a364-961c-5de9-b15a-a415739d796b" role="properties"]
{"id" "b985a364-961c-5de9-b15a-a415739d796b" "index" 3 "name" "engraving sliders" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "engraving sliders" "_tombstone" false "frame" #afield/rect [340.0 200.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "b985a364-961c-5de9-b15a-a415739d796b_code_.kt" "lines" 27 "characters" 897 "sha256" "1ea212f8e18300f4ad86a790bd8dd6c525f0005574645103db750851fd9adf55"}]}
```

```kotlin [field-property box="b985a364-961c-5de9-b15a-a415739d796b" name="code" path="b985a364-961c-5de9-b15a-a415739d796b_code_.kt"]
import afield.geometry.terrain.*

val island = Heightmap.procedural(seed = 11, size = 160, ridged = 0.6)
var style = EngravingStyle(ripples = 6, rippleSpacing = 2.0)

// redraw the plate whenever a slider moves
fun draw() {
    val plate = engrave(island, style)
    lines(paper(island) + plate.all(), channel = "plate", w = 520.0, h = 520.0, fitToSize = true)
}

controlGroup("Engraving") {
    slider("hatch spacing", min = 0.8, max = 4.0, initialValue = style.hatchSpacing) {
        style = style.copy(hatchSpacing = it)
        draw()
    }
    slider("relief", min = 5.0, max = 60.0, initialValue = style.relief) {
        style = style.copy(relief = it)
        draw()
    }
    slider("light angle (degrees)", min = 0.0, max = 360.0, initialValue = 225.0) {
        val a = Math.toRadians(it)
        style = style.copy(light = vec(Math.cos(a), Math.sin(a)))
        draw()
    }
}
draw()
```

## 5. noise island

<!-- field-box id="94f6ec32-ee34-528d-8367-176c22cc321c" index="4" -->

```edn [field-box id="94f6ec32-ee34-528d-8367-176c22cc321c" role="properties"]
{"id" "94f6ec32-ee34-528d-8367-176c22cc321c" "index" 4 "name" "noise island" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "noise island" "_tombstone" false "frame" #afield/rect [60.0 200.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "94f6ec32-ee34-528d-8367-176c22cc321c_code_.kt" "lines" 14 "characters" 700 "sha256" "0d45a28d746b90f6fa70ef1762309571b7ffa143e8929d42404cea96907061ed"}]}
```

```kotlin [field-property box="94f6ec32-ee34-528d-8367-176c22cc321c" name="code" path="94f6ec32-ee34-528d-8367-176c22cc321c_code_.kt"]
import afield.geometry.terrain.*

// a made-up island: ridged noise, an edge falloff to drown the border, and a few passes of slope-limited
// smoothing; change the seed, the ridging or the sea level and run again
val island = Heightmap.procedural(seed = 11, size = 220, ridged = 0.6)
val plate = engrave(island, EngravingStyle(hatchSpacing = 2.6, relief = 30.0, ripples = 9, rippleSpacing = 2.0))
val name = [atlasLabel("Insula", 4.0, 12.0, size = 9.0), atlasLabel("Incognita", 4.0, 25.0, size = 9.0, seed = 6)]

showPlaneGrid(
    "engraved" to paper(island) + plate.all() + name,
    "heightened" to wash(island, WashStyle.HEIGHTENED) + plate.all() + name,
    columns = 2,
    cellWidth = 440,
)
```

## 6. plotter svg

<!-- field-box id="fdd12739-808a-5b26-9e6a-d7e1abdae8b9" index="5" -->

```edn [field-box id="fdd12739-808a-5b26-9e6a-d7e1abdae8b9" role="properties"]
{"id" "fdd12739-808a-5b26-9e6a-d7e1abdae8b9" "index" 5 "name" "plotter svg" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "plotter svg" "_tombstone" false "frame" #afield/rect [620.0 200.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "fdd12739-808a-5b26-9e6a-d7e1abdae8b9_code_.kt" "lines" 12 "characters" 704 "sha256" "98c8f5766145b09f8063ff104bdd2d2c67ca85200282dbe01e2d51c8da57e3c6"}]}
```

```kotlin [field-property box="fdd12739-808a-5b26-9e6a-d7e1abdae8b9" name="code" path="fdd12739-808a-5b26-9e6a-d7e1abdae8b9_code_.kt"]
import afield.geometry.leaper.plotterSvg
import afield.geometry.terrain.*

val island = Heightmap.procedural(seed = 11, size = 220, ridged = 0.6)
val plate = engrave(island, EngravingStyle(hatchSpacing = 2.6, relief = 30.0, ripples = 9, rippleSpacing = 2.0))

// strokes only, fitted to an A4 sheet: one <path> per stroke for a pen plotter
val name = [atlasLabel("Insula", 4.0, 12.0, size = 9.0), atlasLabel("Incognita", 4.0, 25.0, size = 9.0, seed = 6)]
val svg = plotterSvg(plate.all() + name)
val file = java.io.File(System.getProperty("java.io.tmpdir"), "insula_incognita.svg")
file.writeText(svg)
print("${svg.lines().count { it.startsWith("<path") }} pen paths, ${svg.length / 1024} KiB -> $file")
```

## 7. hatching close-up

<!-- field-box id="02bd3fa3-2006-59c0-9486-afeeb61b7de9" index="6" -->

```edn [field-box id="02bd3fa3-2006-59c0-9486-afeeb61b7de9" role="properties"]
{"id" "02bd3fa3-2006-59c0-9486-afeeb61b7de9" "index" 6 "name" "hatching close-up" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "hatching close-up" "_tombstone" false "frame" #afield/rect [620.0 60.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "02bd3fa3-2006-59c0-9486-afeeb61b7de9_code_.kt" "lines" 54 "characters" 2140 "sha256" "d0d672d17151e40d40dd8bd701eb19a4c3e43fa860c32ef04b90c74a408ccfde"}]}
```

```kotlin [field-property box="02bd3fa3-2006-59c0-9486-afeeb61b7de9" name="code" path="02bd3fa3-2006-59c0-9486-afeeb61b7de9_code_.kt"]
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(2)
val style = EngravingStyle(contourInterval = 0.05, hatchSpacing = 1.2)
val interval = style.contourInterval

val contours = ArrayList<FLine>()
val hachures = ArrayList<FLine>()
var level = map.seaLevel + interval
while (level < 1.0) {
    for (contour in map.levels(level)) {
        contours +=
            polylineFrom(contour, closed = true).also {
                it.color = vec(0.16, 0.12, 0.09, 0.5)
                it.thickness = 0.45
            }
        // one row: a stroke every hatchSpacing along the contour
        for (start in everyAlong(contour, style.hatchSpacing)) {
            val dark = map.darkness(start.x.toDouble(), start.y.toDouble(), style)
            // ground that faces the light stays white
            if (dark < style.minDarkness) continue
            // run downhill, stopping a little short of the next contour down
            val path = map.downhill(start, level - interval * 0.85, maxLength = 24.0)
            hachures +=
                polylineFrom(path).also {
                    it.color = style.ink
                    it.thickness = 0.3 + 0.9 * dark
                }
        }
    }
    level += interval
}

// the high ground in the middle of the island, close up: draw only what starts in the window
val window = Rect(105.0, 225.0, 90.0, 90.0)
fun inWindow(l: FLine) =
    l.nodes.first().to.let { it.x in window.x..(window.x + window.w) && it.y in window.y..(window.y + window.h) }
val near = hachures.filter { inWindow(it) }
showPlaneGrid(
    "the contours" to
        paper(map) +
            contours.filter { c ->
                c.nodes.any {
                    it.toOrNull?.let { p ->
                        p.x in window.x..(window.x + window.w) && p.y in window.y..(window.y + window.h)
                    } == true
                }
            },
    "${near.size} hachures in rows between them" to paper(map) + near,
    columns = 2,
    cellWidth = 420,
    window = window,
)
```

