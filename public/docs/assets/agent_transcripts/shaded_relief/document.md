# Field Document: shaded_relief

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 5 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. light passes

<!-- field-box id="srl_layers" index="0" -->

### Narrative

From `code`

X

```edn [field-box id="srl_layers" role="properties"]
{"id" "srl_layers" "index" 0 "name" "light passes" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "light passes" "_tombstone" false "frame" #afield/rect [40.0 40.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "srl_layers_code_.kt" "lines" 24 "characters" 864 "sha256" "a192c0ccb799ff277aa414d1168299e19f6766324e3cf906ab3960b1bb6d519e"}]}
```

```kotlin [field-property box="srl_layers" name="code" path="srl_layers_code_.kt"]
/*
X
*/
import afield.geometry.terrain.*

// the mountains round Monte Cinto at zoom 12, about 28 m a sample
val hills =
    Heightmap.terrariumArea(zoom = 12, west = 8.70, south = 42.25, east = 9.05, north = 42.55)
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()
// three times as steep as they are, a sun 25 degrees up in the north-west
val relief =
    Relief(hills, ReliefStyle(sunAzimuth = 315.0, sunAltitude = 25.0, zScale = hills.trueZScale(3.0), aoRadius = 80.0))

val picture = besides(
    relief.image(ReliefLayer.LAMBERT),
    relief.image(ReliefLayer.SHADOWS),
    relief.image(ReliefLayer.AMBIENT_OCCLUSION),
    relief.image(ReliefLayer.LIGHT),
)
// about twice the panel's width: the full picture is thousands of pixels across
val shown = picture.scaledTo(1824)
showImage(shown.pixels, shown.width, shown.height, "relief")
```

## 2. before and after

<!-- field-box id="srl_before_after" index="1" -->

### Narrative

From `code`

before and after: the coast around Calvi from the old zoom 8 map drawn sample by sample, and from zoom 12 drawn pixel by pixel.

```edn [field-box id="srl_before_after" role="properties"]
{"id" "srl_before_after" "index" 1 "name" "before and after" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "before and after" "_tombstone" false "frame" #afield/rect [40.0 1300.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "srl_before_after_code_.kt" "lines" 30 "characters" 1339 "sha256" "ab96422f75ddb5285689134fbbc946afa8a6734829d80c08f80bdfcadbd9b856"}]}
```

```kotlin [field-property box="srl_before_after" name="code" path="srl_before_after_code_.kt"]
/*
before and after: the coast around Calvi from the old zoom 8 map drawn sample by sample, and from zoom 12 drawn pixel by pixel.
*/
import afield.geometry.terrain.*

// the old map: zoom 8, stretched to 270 across and blurred, as the engraving uses it
val old =
    Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
        .floored(-60.0)
        .cropped(8, 0, 210, 440)
        .normalized()
        .resized(270)
        .smoothed(1)

// the same box of ground from each, drawn 600 pixels across: the old map sample by sample, the
// new one (zoom 12 here, about 28 m a sample) pixel by pixel
val box = [8.55, 42.42, 8.95, 42.68]
fun calvi(m: Heightmap, perCell: Boolean): afield.ui.visualization.RasterImage {
    val crop = m.croppedTo(west = box[0], south = box[1], east = box[2], north = box[3])
    val relief = Relief(crop, ReliefStyle(zScale = crop.trueZScale(3.0), aoRadius = 40.0 * crop.width / 300.0))
    return relief.image(ReliefLayer.SHADED, pixelsPerSample = 600.0 / crop.width, perCell = perCell)
}
val fine =
    Heightmap.terrariumArea(zoom = 12, west = box[0], south = box[1], east = box[2], north = box[3])
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()

val picture = besides(calvi(old, true), calvi(fine, false))
showImage(picture.pixels, picture.width, picture.height, "relief")
```

## 3. sun slider

<!-- field-box id="srl_sun" index="2" -->

### Narrative

From `code`

sun slider: move the sun's azimuth and altitude on a half-resolution copy; ambient occlusion is kept.

```edn [field-box id="srl_sun" role="properties"]
{"id" "srl_sun" "index" 2 "name" "sun slider" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "sun slider" "_tombstone" false "frame" #afield/rect [40.0 2400.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "srl_sun_code_.kt" "lines" 34 "characters" 1152 "sha256" "7efe55d82881939c32e45d27ed9a53c6f8db8cfe38c0952a103a69b6efebe075"}]}
```

```kotlin [field-property box="srl_sun" name="code" path="srl_sun_code_.kt"]
/*
sun slider: move the sun's azimuth and altitude on a half-resolution copy; ambient occlusion is kept.
*/
import afield.geometry.terrain.*

// the mountains of the north-west at zoom 11, about 57 m a sample: a window of the island small
// enough to light again as fast as a slider moves
val map =
    Heightmap.terrariumArea(zoom = 11, west = 8.55, south = 42.15, east = 9.10, north = 42.62)
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()
var relief = Relief(map, ReliefStyle(zScale = map.trueZScale(3.0), aoRadius = 60.0))
var azimuth = 315.0
var altitude = 30.0

// recompute the sun-dependent passes and show the result
fun draw() {
    relief = relief.withSun(azimuth, altitude)
    val picture = relief.image(ReliefLayer.SHADED, pixelsPerSample = 1.0)
    showImage(picture.pixels, picture.width, picture.height, "relief")
}

controlGroup("Sun") {
    slider("azimuth (degrees from north)", min = 0.0, max = 360.0, initialValue = azimuth) {
        azimuth = it
        draw()
    }
    slider("altitude (degrees)", min = 3.0, max = 80.0, initialValue = altitude) {
        altitude = it
        draw()
    }
}
draw()
```

## 4. shaded relief

<!-- field-box id="srl_engraved" index="3" -->

### Narrative

From `code`

shaded relief: Corsica in colour at full zoom 11 resolution, then with the engraving printed over it.

```edn [field-box id="srl_engraved" role="properties"]
{"id" "srl_engraved" "index" 3 "name" "shaded relief" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "shaded relief" "_tombstone" false "frame" #afield/rect [1100.0 40.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "srl_engraved_code_.kt" "lines" 27 "characters" 1253 "sha256" "76d4b5d629b2d4e97e0159207a1c5d933765159bec039adad8522fea667ab8fb"}]}
```

```kotlin [field-property box="srl_engraved" name="code" path="srl_engraved_code_.kt"]
/*
shaded relief: Corsica in colour at full zoom 11 resolution, then with the engraving printed over it.
*/
import afield.geometry.terrain.*

/*
Corsica at zoom 11: every terrain tile over the island (98 of them, cached after the first run),
cropped to it, about 57 m a sample. The tiles store the sea as 0 m, so the coast is put just
above it; then the sea is made shallow and the heights put in 0..1
*/
val map =
    Heightmap.terrariumArea(zoom = 11, west = 8.50, south = 41.33, east = 9.60, north = 43.05)
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()
val relief = Relief(map, ReliefStyle(sunAltitude = 30.0, zScale = map.trueZScale(3.0), aoRadius = 60.0))
val shaded = relief.image(ReliefLayer.SHADED)

// the engraving wants a coarse map for its strokes; its lines are scaled up onto the fine one
val coarse = map.resized(270).smoothed(2)
val plate = faded(engrave(coarse, EngravingStyle(ripples = 4)).all(), 0.6)
val engraved = overlay(shaded, plate, scale = (map.width - 1.0) / (coarse.width - 1.0))

val picture = besides(shaded, engraved)
// about twice the panel's width: the full picture is thousands of pixels across
val shown = picture.scaledTo(1200)
showImage(shown.pixels, shown.width, shown.height, "relief")
```

## 5. geography

<!-- field-box id="srl_geo" index="4" -->

### Narrative

From `code`

geography: towns, the railway and Monte Cinto drawn in longitude and latitude and projected onto the relief.

```edn [field-box id="srl_geo" role="properties"]
{"id" "srl_geo" "index" 4 "name" "geography" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "geography" "_tombstone" false "frame" #afield/rect [1100.0 1300.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "srl_geo_code_.kt" "lines" 64 "characters" 2329 "sha256" "d787bd776acbee68cefa6c50c29696569886c8ef2e0423c02e113a315cda0216"}]}
```

```kotlin [field-property box="srl_geo" name="code" path="srl_geo_code_.kt"]
/*
geography: towns, the railway and Monte Cinto drawn in longitude and latitude and projected onto the relief.
*/
import afield.geometry.terrain.*

/*
Corsica at zoom 11: every terrain tile over the island (98 of them, cached after the first run),
cropped to it, about 57 m a sample. The tiles store the sea as 0 m, so the coast is put just
above it; then the sea is made shallow and the heights put in 0..1
*/
val map =
    Heightmap.terrariumArea(zoom = 11, west = 8.50, south = 41.33, east = 9.60, north = 43.05)
        .withSeaLevel(0.5)
        .floored(-20.0)
        .normalized()
val relief = Relief(map, ReliefStyle(sunAltitude = 30.0, zScale = map.trueZScale(3.0), aoRadius = 60.0))
val ink = vec(0.45, 0.08, 0.06, 1.0)

// longitude, latitude in degrees
val towns = mapOf(
    "Ajaccio" to vec(8.737, 41.919),
    "Corte" to vec(9.149, 42.306),
    "Bastia" to vec(9.451, 42.698),
    "Calvi" to vec(8.757, 42.568),
    "Porto-Vecchio" to vec(9.280, 41.591),
    "Bonifacio" to vec(9.159, 41.387),
)
val ponteLeccia = vec(9.205, 42.461)

// the railway as straight segments between stations, drawn in degrees and then projected
val rail = [
    polylineFrom([towns["Ajaccio"]!!, towns["Corte"]!!, ponteLeccia, towns["Bastia"]!!]),
    polylineFrom([ponteLeccia, towns["Calvi"]!!]),
].onEach {
    it.color = ink
    it.thickness = 6.0
}
val marks = ArrayList<FLine>()
for ((name, lonLat) in towns) {
    val p = map.project(lonLat.x.toDouble(), lonLat.y.toDouble())
    marks +=
        FLine().circle(p.x, p.y, 12.0).also {
            it.filled = true
            it.color = ink
        }
    marks +=
        atlasLabel(name, p.x + 20.0, p.y + 12.0, size = 40.0, font = "timesr", ink = ink).also { it.thickness = 3.0 }
}
val cinto = map.project(8.946, 42.379)
marks +=
    FLine()
        .moveTo(cinto.x, cinto.y - 22)
        .lineTo(cinto.x + 20, cinto.y + 14)
        .lineTo(cinto.x - 20, cinto.y + 14)
        .lineTo(cinto.x, cinto.y - 22)
        .also {
            it.color = vec(0.1, 0.1, 0.1, 1.0)
            it.thickness = 5.0
        }

val picture = relief.image(ReliefLayer.SHADED, lines = map.projected(rail) + marks)
// about twice the panel's width: the full picture is thousands of pixels across
val shown = picture.scaledTo(1000)
showImage(shown.pixels, shown.width, shown.height, "relief")
```

