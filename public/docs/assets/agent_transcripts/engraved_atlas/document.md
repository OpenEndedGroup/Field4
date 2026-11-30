# Field Document: engraved_atlas

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 7 "persistentProperties" ["contents" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. engraved to coloured

<!-- field-box id="549d225a-e7ce-5daa-8e86-771c4a19f1fd" index="0" -->

```edn [field-box id="549d225a-e7ce-5daa-8e86-771c4a19f1fd" role="properties"]
{"id" "549d225a-e7ce-5daa-8e86-771c4a19f1fd" "index" 0 "name" "engraved to coloured" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "engraved to coloured" "_tombstone" false "frame" #afield/rect [620.0 340.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "549d225a-e7ce-5daa-8e86-771c4a19f1fd_code_.kt" "lines" 15 "characters" 695 "sha256" "d5ea0b4fce7e1a85f4bb6b88768213460c55dd80acfa0a5fc4aa56e12bafa873"}]}
```

```kotlin [field-property box="549d225a-e7ce-5daa-8e86-771c4a19f1fd" name="code" path="549d225a-e7ce-5daa-8e86-771c4a19f1fd_code_.kt"]
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(150)
val plate = engrave(map, EngravingStyle(contourInterval = 0.12, ripples = 5)).all()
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
{"id" "01c9440a-9660-50c5-bcbd-85c46ecdefbd" "index" 1 "name" "corsica plate" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "corsica plate" "_tombstone" false "frame" #afield/rect [60.0 60.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "01c9440a-9660-50c5-bcbd-85c46ecdefbd_code_.kt" "lines" 12 "characters" 633 "sha256" "569138b7f52e930405105841d9c73eb6e94502793831972a7a48cf35bb77bd65"}]}
```

```kotlin [field-property box="01c9440a-9660-50c5-bcbd-85c46ecdefbd" name="code" path="01c9440a-9660-50c5-bcbd-85c46ecdefbd_code_.kt"]
import afield.geometry.terrain.*

// Corsica from the public Terrain Tiles: two zoom-8 tiles, the sea made shallow so the land gets the
// whole height range, cropped to the island and resampled to 180 samples across
val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(180)

val style = EngravingStyle(contourInterval = 0.12, crossHatchSlope = 1.2)
val plate = engrave(map, style)
val title = atlasLabel("Corsica", 4.0, 40.0, size = 14.0)

showPlaneGrid("${plate.summary()}" to paper(map) + plate.all() + title, columns = 1, cellWidth = 560)
```

## 3. colour styles

<!-- field-box id="325263fb-75ce-5909-8c2b-45f5045eddf5" index="2" -->

```edn [field-box id="325263fb-75ce-5909-8c2b-45f5045eddf5" role="properties"]
{"id" "325263fb-75ce-5909-8c2b-45f5045eddf5" "index" 2 "name" "colour styles" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "colour styles" "_tombstone" false "frame" #afield/rect [340.0 60.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "325263fb-75ce-5909-8c2b-45f5045eddf5_code_.kt" "lines" 13 "characters" 598 "sha256" "7916943ca7e1621da0a9fd7a78e24bb330129e0b7474cb6cdbe97e035e414bb9"}]}
```

```kotlin [field-property box="325263fb-75ce-5909-8c2b-45f5045eddf5" name="code" path="325263fb-75ce-5909-8c2b-45f5045eddf5_code_.kt"]
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(120)
val plate = engrave(map, EngravingStyle(contourInterval = 0.12, ripples = 5)).all()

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
{"id" "b985a364-961c-5de9-b15a-a415739d796b" "index" 3 "name" "engraving sliders" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "engraving sliders" "_tombstone" false "frame" #afield/rect [340.0 200.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "b985a364-961c-5de9-b15a-a415739d796b_code_.kt" "lines" 27 "characters" 897 "sha256" "0091a129fb65f363f32d4b352fd5931f43e0731919852b7c3b610b6b661d8df3"}]}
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
    slider("hatch spacing", min = 1.5, max = 6.0, initialValue = style.hatchSpacing) {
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
{"id" "02bd3fa3-2006-59c0-9486-afeeb61b7de9" "index" 6 "name" "hatching close-up" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "hatching close-up" "_tombstone" false "frame" #afield/rect [620.0 60.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "02bd3fa3-2006-59c0-9486-afeeb61b7de9_code_.kt" "lines" 24 "characters" 1158 "sha256" "0a7cc9c2892868f21d76b50308875d005de4d746bba971e2b8ee47ed3650d58d"}]}
```

```kotlin [field-property box="02bd3fa3-2006-59c0-9486-afeeb61b7de9" name="code" path="02bd3fa3-2006-59c0-9486-afeeb61b7de9_code_.kt"]
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(180)
val plate = engrave(map, EngravingStyle(contourInterval = 0.12, crossHatchSlope = 1.2))

// the high ground in the middle of the island: hachures in ink, cross-hatching in red so it can be
// told apart; the light comes from the top left
val window = Rect(70.0, 150.0, 60.0, 60.0)
val red = vec(0.7, 0.15, 0.1, 1.0)

// only the strokes that start inside the window, so the drawing stays small
fun FLine.starts(r: Rect) = nodes.first().to.let { it.x in r.x..(r.x + r.w) && it.y in r.y..(r.y + r.h) }
val hachures = plate.hachures.filter { it.starts(window) }
showPlaneGrid(
    "${hachures.size} hachures down the fall line" to paper(map) + plate.contours + hachures,
    "${plate.crossHatches.count { it.starts(window) }} cross-hatches on the steepest slopes" to
        paper(map) +
            hachures +
            plate.crossHatches.filter { it.starts(window) }.map { it.copy().also { c -> c.color = red } },
    columns = 2,
    cellWidth = 420,
    window = window,
)
```

