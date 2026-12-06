# Field Document: shaded_relief

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. light passes

<!-- field-box id="srl_layers" index="0" -->

### Narrative

From `code`

light passes: Corsica's slope light, cast shadows, ambient occlusion and their product, side by side.

```edn [field-box id="srl_layers" role="properties"]
{"id" "srl_layers" "index" 0 "name" "light passes" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "light passes" "_tombstone" false "frame" #afield/rect [40.0 40.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "srl_layers_code_.kt" "lines" 18 "characters" 735 "sha256" "6fa9b04f82b6ebec5b0cac1be72bd664a56afc4620530e39bcc783a4512dc250"}]}
```

```kotlin [field-property box="srl_layers" name="code" path="srl_layers_code_.kt"]
/*
light passes: Corsica's slope light, cast shadows, ambient occlusion and their product, side by side.
*/
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(1)

// twice the true steepness, a sun 25 degrees up in the north-west
val relief = Relief(map, ReliefStyle(sunAzimuth = 315.0, sunAltitude = 25.0, zScale = map.trueZScale(2.0)))

val picture = besides(
    relief.image(ReliefLayer.LAMBERT),
    relief.image(ReliefLayer.SHADOWS),
    relief.image(ReliefLayer.AMBIENT_OCCLUSION),
    relief.image(ReliefLayer.LIGHT),
)
showImage(picture.pixels, picture.width, picture.height, "relief")
```

## 2. sun slider

<!-- field-box id="srl_sun" index="1" -->

### Narrative

From `code`

sun slider: move the sun's azimuth and altitude; ambient occlusion is kept, only the shadows recompute.

```edn [field-box id="srl_sun" role="properties"]
{"id" "srl_sun" "index" 1 "name" "sun slider" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "sun slider" "_tombstone" false "frame" #afield/rect [1100.0 1300.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "srl_sun_code_.kt" "lines" 29 "characters" 971 "sha256" "7f3b8b9ea7e101f50d77d56923c2e4bc914c0a2f89389a81e8877d1007b16677"}]}
```

```kotlin [field-property box="srl_sun" name="code" path="srl_sun_code_.kt"]
/*
sun slider: move the sun's azimuth and altitude; ambient occlusion is kept, only the shadows recompute.
*/
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(200).smoothed(1)
var relief = Relief(map, ReliefStyle(zScale = map.trueZScale(2.0)))
var azimuth = 315.0
var altitude = 30.0

// recompute the sun-dependent passes and show the result
fun draw() {
    relief = relief.withSun(azimuth, altitude)
    val picture = relief.image(ReliefLayer.SHADED, pixelsPerSample = 2.0)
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

## 3. shaded relief

<!-- field-box id="srl_engraved" index="2" -->

### Narrative

From `code`

shaded relief: Corsica in colour under the full light, then with the engraving printed over it.

```edn [field-box id="srl_engraved" role="properties"]
{"id" "srl_engraved" "index" 2 "name" "shaded relief" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "shaded relief" "_tombstone" false "frame" #afield/rect [1100.0 40.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "srl_engraved_code_.kt" "lines" 17 "characters" 759 "sha256" "da6783643b44c362276d56e9e10d77a5f97c08a6af1d0b3d4e511553409f1e76"}]}
```

```kotlin [field-property box="srl_engraved" name="code" path="srl_engraved_code_.kt"]
/*
shaded relief: Corsica in colour under the full light, then with the engraving printed over it.
*/
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(200).smoothed(2)
val relief = Relief(map, ReliefStyle(sunAltitude = 30.0, zScale = map.trueZScale(2.0)))

// the engraving at half strength, so the light still carries the shape
val plate = faded(engrave(map, EngravingStyle(ripples = 4)).all(), 0.6)

val picture = besides(
    relief.image(ReliefLayer.SHADED, pixelsPerSample = 1.5),
    relief.image(ReliefLayer.SHADED, pixelsPerSample = 1.5, lines = plate),
)
showImage(picture.pixels, picture.width, picture.height, "relief")
```

## 4. geography

<!-- field-box id="srl_geo" index="3" -->

### Narrative

From `code`

geography: towns, the railway and Monte Cinto drawn in longitude and latitude and projected onto the relief.

```edn [field-box id="srl_geo" role="properties"]
{"id" "srl_geo" "index" 3 "name" "geography" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "geography" "_tombstone" false "frame" #afield/rect [40.0 1300.0 320.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "srl_geo_code_.kt" "lines" 53 "characters" 1889 "sha256" "40938056b01b5571bc16bf79950f3908ee4a59499a6d90519eadde61643e0172"}]}
```

```kotlin [field-property box="srl_geo" name="code" path="srl_geo_code_.kt"]
/*
geography: towns, the railway and Monte Cinto drawn in longitude and latitude and projected onto the relief.
*/
import afield.geometry.terrain.*

val tiles = Heightmap.terrarium(zoom = 8, x = 134, y = 94, ny = 2)
val map = tiles.floored(-60.0).cropped(8, 0, 210, 440).normalized().resized(270).smoothed(1)
val relief = Relief(map, ReliefStyle(sunAltitude = 30.0, zScale = map.trueZScale(2.0)))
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
    it.thickness = 1.6
}
val marks = ArrayList<FLine>()
for ((name, lonLat) in towns) {
    val p = map.project(lonLat.x.toDouble(), lonLat.y.toDouble())
    marks +=
        FLine().circle(p.x, p.y, 2.2).also {
            it.filled = true
            it.color = ink
        }
    marks += atlasLabel(name, p.x + 4.0, p.y + 2.0, size = 7.0, ink = ink)
}
val cinto = map.project(8.946, 42.379)
marks +=
    FLine()
        .moveTo(cinto.x, cinto.y - 4)
        .lineTo(cinto.x + 3.5, cinto.y + 2.5)
        .lineTo(cinto.x - 3.5, cinto.y + 2.5)
        .lineTo(cinto.x, cinto.y - 4)
        .also {
            it.color = vec(0.1, 0.1, 0.1, 1.0)
            it.thickness = 1.2
        }

val picture = relief.image(ReliefLayer.SHADED, pixelsPerSample = 2.0, lines = map.projected(rail) + marks)
showImage(picture.pixels, picture.width, picture.height, "relief")
```

