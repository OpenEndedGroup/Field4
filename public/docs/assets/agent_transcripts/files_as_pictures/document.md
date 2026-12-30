# Field Document: files_as_pictures

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 9 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 3 — drag to break a JPEG

<!-- field-box id="files_break" index="0" -->

```edn [field-box id="files_break" role="properties"]
{"id" "files_break" "index" 0 "name" "3 — drag to break a JPEG" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 — drag to break a JPEG" "_tombstone" false "frame" #afield/rect [2280.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "files_break_code_.kt" "lines" 13 "characters" 716 "sha256" "0fa37361747643df62cc5ba2608e59e79806b6503e394aad3f57644548d87cd1"}]}
```

```kotlin [field-property box="files_break" name="code" path="files_break_code_.kt"]
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg")
val photo = girl.toJpegBytes(quality = 0.9)

// Drag across the bytes: the ones you touch turn to noise, and the photograph is opened again. Click to mend it.
fun mended() = showImg(girl, channel = "photograph", maxSide = 640)
showBytes(photo, width = 256, panelWidth = 640, height = 220, pick = BytePick(30_000, 60), onClear = { mended() }) {
    pick ->
    val opened = decodePicture(photo.glitch(pick) { noise(0.4, seed = 3) })
    showImg(opened.imageOr(544, 640), channel = "photograph", maxSide = 640)
    print(opened.trouble.joinToString().ifEmpty { "opened without a complaint" })
}
displayOpen("bytes")
displayOpen("photograph")
```

## 2. 9 — a broken loop, with a picture in it

<!-- field-box id="files_sound" index="1" -->

```edn [field-box id="files_sound" role="properties"]
{"id" "files_sound" "index" 1 "name" "9 — a broken loop, with a picture in it" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "9 — a broken loop, with a picture in it" "_tombstone" false "frame" #afield/rect [2280.0 2500.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "files_sound_code_.kt" "lines" 22 "characters" 1034 "sha256" "57bc453a22ec676887428d38a08dfd8d567cb817c967db5b0a64207b9a496595"}]}
```

```kotlin [field-property box="files_sound" name="code" path="files_sound_code_.kt"]
val loop = java.io.File("public/docs/assets/audio_render_analysis/pat-dirt-study.wav").readBytes()
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(200, 235)

// 16-bit stereo is 4 bytes for each moment, and a slice of this loop is 3,444 moments long.
val slice = 3444 * 4
fun slices(range: IntRange) = 44 + slice * range.first until 44 + slice * (range.last + 1)

val broken =
    loop
        .glitch(slices(16..31)) { shuffle(slice, seed = 4) }
        .glitch(slices(32..39)) { repeat(slice / 4) }
        .glitch(slices(40..49)) {
            paste(girl.toBmpBytes())
            // Every second byte is the loud half of a number. Turn it down: a picture is noisy.
            for (i in 1 until bytes.size step 2) bytes[i] = (bytes[i] / 6).toByte()
        }

val view = showBytes(broken, width = slice / 5, offset = 44, look = ByteLook.I16, height = 250, title = "a broken loop")
view.original = loop
displayAudioBytes(broken, label = "a broken loop")
displayOpen("bytes")
displayOpen("audio")
```

## 3. 8 — a simulation’s memory, live

<!-- field-box id="files_memory" index="2" -->

### Narrative

From `code`

Two sheets of water, as a simulation keeps them: a height and a speed for each point, both floats.

```edn [field-box id="files_memory" role="properties"]
{"id" "files_memory" "index" 2 "name" "8 — a simulation’s memory, live" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "8 — a simulation’s memory, live" "_tombstone" false "frame" #afield/rect [1180.0 2500.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "files_memory_code_.kt" "lines" 25 "characters" 1039 "sha256" "d0cf52643ddf200f6d5662fa87faf80f3f5b63dd4e2ccda984b5f27bdde0fcc8"}]}
```

```kotlin [field-property box="files_memory" name="code" path="files_memory_code_.kt"]
// Two sheets of water, as a simulation keeps them: a height and a speed for each point, both floats.
val across = 200
val down = 110
val water = FloatArray(across * down * 2)
val view =
    showBytes(water, width = across * 8, panelWidth = 960, height = 220, title = "heights and speeds, 4 bytes each")
displayOpen("bytes")

var frame = 0
eachFrame {
    if (frame++ % 40 == 0) {
        val x = (10 + random() * (across - 20)).toInt()
        val y = (10 + random() * (down - 20)).toInt()
        for (j in -5..5) for (i in -5..5) water[((y + j) * across + x + i) * 2] += exp(-(i * i + j * j) / 6.0).toFloat()
    }
    repeat(3) {
        for (y in 1 until down - 1) for (x in 1 until across - 1) {
            val at = (y * across + x) * 2
            val pull = water[at - 2] + water[at + 2] + water[at - across * 2] + water[at + across * 2] - 4 * water[at]
            water[at + 1] = (water[at + 1] + 0.2f * pull) * 0.995f
        }
        for (at in water.indices step 2) water[at] += water[at + 1]
    }
    view.update(water)
}
```

## 4. 1 — drag the width

<!-- field-box id="files_snap" index="3" -->

```edn [field-box id="files_snap" role="properties"]
{"id" "files_snap" "index" 3 "name" "1 — drag the width" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 — drag the width" "_tombstone" false "frame" #afield/rect [80.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "files_snap_code_.kt" "lines" 7 "characters" 388 "sha256" "a7886e12851e5847961b981da898a65f1ab4fd7ef513f654db32bd17d0ebc421"}]}
```

```kotlin [field-property box="files_snap" name="code" path="files_snap_code_.kt"]
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)

// Red, green, blue, one byte each, row after row, and nothing to say how long a row is.
val raw = ByteArray(408 * 480 * 3) { (girl.data[it] * 255).roundToInt().toByte() }

showBytes(raw, width = 1086, look = ByteLook.RGB, height = 480, title = "a picture with no header")
displayOpen("bytes")
```

## 5. 2 — what is this file?

<!-- field-box id="files_mystery" index="4" -->

```edn [field-box id="files_mystery" role="properties"]
{"id" "files_mystery" "index" 4 "name" "2 — what is this file?" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 — what is this file?" "_tombstone" false "frame" #afield/rect [1180.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "files_mystery_code_.kt" "lines" 43 "characters" 1266 "sha256" "1876e0fa989a42f5e1d3a0b3ec3bfe386a5ae785363e4feb4b22e083bf45e232"}]}
```

```kotlin [field-property box="files_mystery" name="code" path="files_mystery_code_.kt"]
class Dab(val stroke: Int, val at: Vec2, val wide: Double, val color: Vec4)

val start = BytePick(48, 22 * 700)

showBytes(
    "public/docs/assets/files_as_pictures/mystery.dat",
    offset = 48,
    pick = start,
    height = 220,
    panelWidth = 640,
) {
    // Every whole record the drag touched.
    val dabs = records {
        Dab(
            stroke = u16(20),
            at = vec(f32(4), f32(8)),
            wide = f32(12).toDouble(),
            color = vec(u8(16) / 255.0, u8(17) / 255.0, u8(18) / 255.0, 1.0),
        )
    }

    val strokes =
        dabs
            .groupBy { it.stroke }
            .values
            .map { stroke ->
                fline { stroke.forEachIndexed { i, dab -> if (i == 0) moveTo(dab.at) else lineTo(dab.at) } }
                    .apply {
                        color = stroke[0].color
                        thickness = stroke.maxOf { it.wide }
                    }
            }
    val paper = fline {
        rect(-30.0, -30.0, 604.0, 700.0)
    }
        .apply {
            color = vec(0.05, 0.05, 0.05, 1.0)
            filled = true
        }
    lines([paper] + strokes, channel = "drawing", w = 400.0, h = 464.0, fitToSize = true, sizePanel = true)
}
displayOpen("bytes")
displayOpen("drawing")
```

## 6. 5 — the same damage in four formats

<!-- field-box id="files_formats" index="5" -->

```edn [field-box id="files_formats" role="properties"]
{"id" "files_formats" "index" 5 "name" "5 — the same damage in four formats" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "5 — the same damage in four formats" "_tombstone" false "frame" #afield/rect [1180.0 1500.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "files_formats_code_.kt" "lines" 18 "characters" 698 "sha256" "4ce6afba2d243cc8fae55ba7766604ba7b4713dfb98e38793d8433c558579812"}]}
```

```kotlin [field-property box="files_formats" name="code" path="files_formats_code_.kt"]
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)

val files = mapOf(
    "BMP" to girl.toBmpBytes(),
    "PNG" to girl.toPngBytes(),
    "JPEG" to girl.toJpegBytes(0.9),
    "GIF" to girl.toGif(colors = 128).bytes,
)

// The same hand on each: 40 bytes, a third of the way in, turned to noise.
val broken = files.map { (name, bytes) ->
    val third = bytes.size * 35 / 100
    val picture = decodePicture(bytes.glitch(third until third + 40) { noise(1.0, seed = 5) })
    print("$name: ${bytes.size} bytes, ${picture.trouble}")
    name to picture.imageOr(408, 480)
}
showImgGrid(*broken.toTypedArray(), columns = 4, cellSide = 300)
displayOpen("main")
```

## 7. 7 — under a PNG’s compression

<!-- field-box id="files_filters" index="6" -->

```edn [field-box id="files_filters" role="properties"]
{"id" "files_filters" "index" 6 "name" "7 — under a PNG’s compression" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "7 — under a PNG’s compression" "_tombstone" false "frame" #afield/rect [80.0 2500.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "files_filters_code_.kt" "lines" 15 "characters" 685 "sha256" "3e151530cdcfd1a603c30e3b1446a2e87a52c18c489a71cca5a43d2cf54179bb"}]}
```

```kotlin [field-property box="files_filters" name="code" path="files_filters_code_.kt"]
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)

// The same nine nicks, 60 bytes long, in the rows of a PNG under each of its five filters. png() packs it up properly
// again.
val names = ["none", "left", "above", "average", "Paeth"]
val shown = names.mapIndexed { filter, name ->
    val hurt =
        (1..9).fold(girl.pngRows(filter)) { rows, k ->
            val at = (k * 48 - 20) * rows.rowBytes + 100 + k * 97
            rows.glitch(at until at + 60) { add(70) }
        }
    name to decodePicture(hurt.png(), strict = true).imageOr(408, 480)
}
showImgGrid(*shown.toTypedArray(), columns = 5, cellSide = 300)
displayOpen("main")
```

## 8. 6 — eight edits to a BMP

<!-- field-box id="files_edits" index="7" -->

```edn [field-box id="files_edits" role="properties"]
{"id" "files_edits" "index" 7 "name" "6 — eight edits to a BMP" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "6 — eight edits to a BMP" "_tombstone" false "frame" #afield/rect [2280.0 1500.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "files_edits_code_.kt" "lines" 20 "characters" 752 "sha256" "1e784bb16051ee670ed01dfb470640630f3f07abf3305344248772e9c08385c3"}]}
```

```kotlin [field-property box="files_edits" name="code" path="files_edits_code_.kt"]
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)
val bmp = girl.toBmpBytes()
val row = 408 * 3
val body = 54 until bmp.size

fun hurt(edit: Glitch.() -> Unit) = decodePicture(bmp.glitch(body, edit)).imageOr(408, 480)

showImgGrid(
    "sort(300, 3)" to hurt { sort(run = 300, size = 3) },
    "shift(row * 90 + 400)" to hurt { shift(row * 90 + 400) },
    "repeat(row * 37)" to hurt { repeat(row * 37) },
    "shuffle(row * 24)" to hurt { shuffle(size = row * 24, seed = 3) },
    "reverse()" to hurt { reverse() },
    "noise(0.3)" to hurt { noise(0.3) },
    "add(90)" to hurt { add(90) },
    "paste(jpeg)" to hurt { paste(girl.toJpegBytes()) },
    columns = 4,
    cellSide = 300,
)
displayOpen("main")
```

## 9. 4 — one file, eight looks

<!-- field-box id="files_looks" index="8" -->

```edn [field-box id="files_looks" role="properties"]
{"id" "files_looks" "index" 8 "name" "4 — one file, eight looks" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "4 — one file, eight looks" "_tombstone" false "frame" #afield/rect [80.0 1500.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "files_looks_code_.kt" "lines" 19 "characters" 568 "sha256" "4dae959c1ad52488383c801cdce679ace2e89db5339e8928813e226f8f41a7c7"}]}
```

```kotlin [field-property box="files_looks" name="code" path="files_looks_code_.kt"]
val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg").resize(408, 480)
val raw = ByteArray(408 * 480 * 3) { (girl.data[it] * 255).roundToInt().toByte() }
val row = 408 * 3

fun seen(look: ByteLook) = "ByteLook.$look" to bytesToImg(raw, row, look = look).resize(408, 480)

showImgGrid(
    seen(ByteLook.RGB),
    seen(ByteLook.BGR),
    seen(ByteLook.Kind),
    seen(ByteLook.Entropy),
    seen(ByteLook.Above),
    seen(ByteLook.Bit7),
    seen(ByteLook.Bit4),
    seen(ByteLook.Bit1),
    columns = 4,
    cellSide = 300,
)
displayOpen("main")
```

