# Field Document: explainer_gif

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 9 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 3 — the dictionary, code by code

<!-- field-box id="gif_dictionary" index="0" -->

```edn [field-box id="gif_dictionary" role="properties"]
{"id" "gif_dictionary" "index" 0 "name" "3 — the dictionary, code by code" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 — the dictionary, code by code" "_tombstone" false "frame" #afield/rect [2220.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "gif_dictionary_code_.kt" "lines" 109 "characters" 4824 "sha256" "4573bdca733fa3c8598f282eac10c92aee3433944bff603c3cb413be41382225"}]}
```

```kotlin [field-property box="gif_dictionary" name="code" path="gif_dictionary_code_.kt"]
val w = 320
val h = 180
val cloud =
    smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b ->
        a + 0.4f * b - 0.7f
    }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c =
            mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) +
                vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }

// One lantern, 32 × 24 pixels in eight colours, coded without any dithering.
val small = lanterns(0.23).crop(119, 20, 96, 72).resize(32, 24).toGif(colors = 8, bitPrice = 0.0, dither = 0.0)
val picture = small.frames[0]
val codes = picture.stream.codes
val firstEntry = 8 + 2 // three-bit pixels take codes 0 to 7, then come "clear" and "end"

fun colour(rgb: Int, alpha: Double = 1.0) =
    vec((rgb shr 16) / 255.0, ((rgb shr 8) and 255) / 255.0, (rgb and 255) / 255.0, alpha)

fun square(x: Double, y: Double, side: Double, paint: Vec4) = fline {
    rect(x, y, side, side)
    filled = true
    stroked = false
    color = paint
}

// A run of pixels as a pen stroke through their middles, starting again on each new row.
fun thread(from: Int, count: Int, ink: Vec4, wide: Double) = fline {
    for (p in from until from + count) {
        val x = p % picture.width * 14 + 7.0
        val y = p / picture.width * 14 + 7.0
        if (p == from || p % picture.width == 0) moveTo(x - 3, y)
        lineTo(x + 3, y)
    }
    thickness = wide
    color = ink
}

fun draw(count: Int) {
    val drawn = mutableListOf<FLine>()
    val done = codes[count - 1].start + codes[count - 1].length
    picture.indices.forEachIndexed { p, index ->
        drawn +=
            square(
                p % picture.width * 14.0,
                p / picture.width * 14.0,
                13.4,
                colour(picture.palette[index], if (p < done) 1.0 else 0.22),
            )
    }
    // Every code so far, and the string each one added: its own pixels and the next.
    codes.take(count).forEachIndexed { k, code ->
        drawn += thread(code.start, code.length, vec(1, 1, 1, 0.55), 2.0)
        val row = k % 48
        val x = 470.0 + k / 48 * 94
        for (i in 0..code.length) picture.indices.getOrNull(code.start + i)?.let {
            drawn += square(x + i * 5, row * 7.0, 4.6, colour(picture.palette[it]))
        }
    }
    // The newest code, and where its string was first seen.
    val now = codes[count - 1]
    drawn += thread(now.start, now.length, vec(0.2, 0.95, 1.0, 1.0), 6.0)
    if (now.code >= firstEntry) {
        val k = now.code - firstEntry
        drawn += thread(codes[k].start, now.length, vec(1.0, 0.35, 0.8, 1.0), 6.0)
        drawn += fline {
            rect(470.0 + k / 48 * 94 - 2, k % 48 * 7.0 - 1.5, now.length * 5 + 3.4, 8.6)
            thickness = 1.6
            color = vec(1.0, 0.35, 0.8, 1.0)
        }
    }
    lines(drawn, channel = "picture", w = 860.0, h = 340.0, framing = LinesFraming.fixed(0.0, 0.0, 860.0, 340.0))
    markdown(
        "readout",
        "Code **$count** of ${codes.size}: number ${now.code}, written in ${now.bits} bits, paints **${now.length}** " +
            "pixel${if (now.length == 1) "" else "s"}. So far: $done of ${picture.indices.size} pixels in ${codes.take(count).sumOf { it.bits }} bits.",
    )
}

draw(150)
controlGroup {
    slider("codes written", 1.0, codes.size.toDouble(), step = 1.0, initialValue = 150.0) { draw(it.toInt()) }
}
```

## 2. 6 — a price on a bit

<!-- field-box id="gif_price" index="1" -->

```edn [field-box id="gif_price" role="properties"]
{"id" "gif_price" "index" 1 "name" "6 — a price on a bit" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "6 — a price on a bit" "_tombstone" false "frame" #afield/rect [2220.0 1580.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "gif_price_code_.kt" "lines" 60 "characters" 2618 "sha256" "ce34826c1927464c73ca0334e2859dc26208b8e9f310389110a2263b5b72b5ad"}]}
```

```kotlin [field-property box="gif_price" name="code" path="gif_price_code_.kt"]
val w = 320
val h = 180
val cloud =
    smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b ->
        a + 0.4f * b - 0.7f
    }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c =
            mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) +
                vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }

val still = lanterns(0.23)
val free = still.toGif(colors = 64, bitPrice = 0.0)

fun draw(price: Double) {
    val gif = still.toGif(colors = 64, bitPrice = price)
    val codes = gif.frames[0].stream.codes.size
    showImgGrid(
        "bit price ${price.f1}" to gif.frame(0).upscaleNearest(2),
        "${gif.bytes.size} bytes" to gif.bits(0).colormap("inferno", 0f, 9f).upscaleNearest(2),
        channel = "picture",
        columns = 1,
        cellSide = 640,
    )
    markdown(
        "readout",
        "**${gif.bytes.size}** bytes, ${(100.0 * gif.bytes.size / free.bytes.size).f0}% of the size at a price of 0. " +
            "$codes strings, ${(w * h / codes.toDouble()).f1} pixels each.",
    )
}

draw(3.0)
controlGroup {
    slider("bit price", 0.0, 30.0, step = 0.1, initialValue = 3.0) { draw(it) }
}
```

## 3. 4 — one frame, bit by bit

<!-- field-box id="gif_cost" index="2" -->

```edn [field-box id="gif_cost" role="properties"]
{"id" "gif_cost" "index" 2 "name" "4 — one frame, bit by bit" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "4 — one frame, bit by bit" "_tombstone" false "frame" #afield/rect [80.0 1580.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "gif_cost_code_.kt" "lines" 51 "characters" 2371 "sha256" "3febcbbaeb372eca7b04c17908e24a3da7450a949b26e1fcc8b1b4cf27384703"}]}
```

```kotlin [field-property box="gif_cost" name="code" path="gif_cost_code_.kt"]
val w = 320
val h = 180
val cloud =
    smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b ->
        a + 0.4f * b - 0.7f
    }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c =
            mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) +
                vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }

val still = lanterns(0.23)
val plain = still.toGif(colors = 64, bitPrice = 0.0)
val stream = plain.frames[0].stream

showImgGrid(
    "64 colours, dithered" to plain.frame(0).upscaleNearest(2),
    "bits: black is 0, pale yellow is 9 or more" to plain.bits(0).colormap("inferno", 0f, 9f).upscaleNearest(2),
    columns = 1,
    cellSide = 640,
)
val painted = plain.bits(0).sum()
print(
    "${painted.f0} bits paint pixels, ${stream.controlBits} do not: ${((painted + stream.controlBits) / 8).f0} bytes of image data, and there are ${stream.data.size}",
)
print(stream)
```

## 4. 7 — four prices, close up

<!-- field-box id="gif_prices" index="3" -->

```edn [field-box id="gif_prices" role="properties"]
{"id" "gif_prices" "index" 3 "name" "7 — four prices, close up" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "7 — four prices, close up" "_tombstone" false "frame" #afield/rect [80.0 3080.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "gif_prices_code_.kt" "lines" 52 "characters" 2380 "sha256" "91b367b158e752fc302dc6f86ab8a233356cc3b1ba6d305a9472cf89c19e9647"}]}
```

```kotlin [field-property box="gif_prices" name="code" path="gif_prices_code_.kt"]
val w = 320
val h = 180
val cloud =
    smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b ->
        a + 0.4f * b - 0.7f
    }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c =
            mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) +
                vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }

val still = lanterns(0.23)
showImgGrid(
    *[0.0, 1.0, 8.0, 60.0]
        .flatMap { price ->
            val gif = still.toGif(colors = 64, bitPrice = price)
            // The same corner of the picture and of its bits, close up.
            [
                "bit price ${price.f0}" to gif.frame(0).crop(130, 90, 120, 80).upscaleNearest(4),
                "${gif.bytes.size} bytes" to
                    gif.bits(0).crop(130, 90, 120, 80).colormap("inferno", 0f, 9f).upscaleNearest(4),
            ]
        }
        .toTypedArray(),
    columns = 2,
    cellSide = 480,
)
```

## 5. 8 — the strings

<!-- field-box id="gif_strings" index="4" -->

```edn [field-box id="gif_strings" role="properties"]
{"id" "gif_strings" "index" 4 "name" "8 — the strings" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "8 — the strings" "_tombstone" false "frame" #afield/rect [1150.0 3080.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "gif_strings_code_.kt" "lines" 53 "characters" 2507 "sha256" "b4ad020f5c1c1456771136314c74c683b5cc8c79ef4497a63419c9937e8082ec"}]}
```

```kotlin [field-property box="gif_strings" name="code" path="gif_strings_code_.kt"]
val w = 320
val h = 180
val cloud =
    smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b ->
        a + 0.4f * b - 0.7f
    }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c =
            mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) +
                vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }

val still = lanterns(0.23)

// Give every string a hue of its own, and make the long ones bright.
fun strings(bitPrice: Double): Pair<String, Img> {
    val gif = still.toGif(colors = 64, bitPrice = bitPrice)
    val codes = gif.frames[0].stream.codes
    val code = gif.codeOfPixel(0)
    val picture =
        Img.generateRGB(w, h) { x, y ->
            val k = code[y * w + x]
            val c = okhsl(k * 0.61803 % 1.0, 0.85, (0.12 + 0.13 * log2(codes[k].length.toDouble())).coerceAtMost(0.85))
            Triple(c.x, c.y, c.z)
        }
    return "bit price ${bitPrice.f0}: ${codes.size} strings" to picture.upscaleNearest(2)
}

showImgGrid(strings(0.0), strings(10.0), columns = 1, cellSide = 640)
```

## 6. 9 — size against quality

<!-- field-box id="gif_chart" index="5" -->

```edn [field-box id="gif_chart" role="properties"]
{"id" "gif_chart" "index" 5 "name" "9 — size against quality" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "9 — size against quality" "_tombstone" false "frame" #afield/rect [2220.0 3080.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "gif_chart_code_.kt" "lines" 58 "characters" 3130 "sha256" "aac211b1cf206131cd47dbf69c88ef8dc1499ad40fd1fff9fdaffe27d99918ee"}]}
```

```kotlin [field-property box="gif_chart" name="code" path="gif_chart_code_.kt"]
val w = 320
val h = 180
val cloud =
    smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b ->
        a + 0.4f * b - 0.7f
    }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c =
            mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) +
                vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }

// Eight frames, 320 × 180. Quality is measured after a small blur, as an eye a little way off would see it.
val frames = 8 { lanterns(it / 30.0) }
val soft = frames.map { it.gaussianBlur(1.0) }

fun measured(colors: Int, bitPrice: Double): Pair<Double, Double> {
    val gif = frames.toGif(fps = 12.0, colors = colors, bitPrice = bitPrice)
    val quality = frames.indices.map { gif.frame(it).gaussianBlur(1.0).psnr(soft[it]) }.average()
    return gif.bytes.size / 1000.0 / frames.size to quality
}

val fewer = [12, 24, 48, 90, 128, 180, 255].map { measured(it, 0.0) }
val dearer = [0.0, 0.1, 0.3, 1.0, 3.0, 8.0, 20.0, 60.0].map { measured(255, it) }

showChart(
    Chart(title = "size against quality, eight frames", xLabel = "kB a frame", yLabel = "PSNR after blur, dB")
        .line("fewer colours, price 0", fewer.map { it.first }, fewer.map { it.second })
        .points("fewer colours, price 0", fewer.map { it.first }, fewer.map { it.second })
        .line("255 colours, price 0 to 60", dearer.map { it.first }, dearer.map { it.second })
        .points("255 colours, price 0 to 60", dearer.map { it.first }, dearer.map { it.second }),
)
print("fewer colours: " + fewer.joinToString { "${it.first.f1} kB ${it.second.f1} dB" })
print("a dearer bit: " + dearer.joinToString { "${it.first.f1} kB ${it.second.f1} dB" })
```

## 7. 2 — write a GIF

<!-- field-box id="gif_marbling" index="6" -->

```edn [field-box id="gif_marbling" role="properties"]
{"id" "gif_marbling" "index" 6 "name" "2 — write a GIF" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 — write a GIF" "_tombstone" false "frame" #afield/rect [1150.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "gif_marbling_code_.kt" "lines" 15 "characters" 641 "sha256" "2654f5b9721ab9c94261614837a950833b7255ff57a48f59e38e3f5f87705ee0"}]}
```

```kotlin [field-property box="gif_marbling" name="code" path="gif_marbling_code_.kt"]
import afield.geometry.marbling.*

// Drops of ink on a bath, and one swirl that winds up and unwinds.
val frames = 30 { i ->
    marbling(320, 200, paper = hexColor("#f6ecd9")) {
        sprinkle(40, radius = 18, colors = [hexColor("#12372f")], seed = 1)
        sprinkle(50, radius = 16, colors = [hexColor("#d6402b")], seed = 2)
        sprinkle(50, radius = 12, colors = [hexColor("#e9cf4a"), hexColor("#f6ecd9")], seed = 3)
        swirl(160, 100, angle = 5 * sin(2 * PI * i / 30), radius = 60)
    }.raster(320)
}
val gif = frames.toGif(fps = 15.0, colors = 32)
gif.save("/tmp/docs-marbling.gif")
display("film", gif.bytes)
print(gif)
```

## 8. 1 — the film, and what each pixel cost

<!-- field-box id="gif_film" index="7" -->

```edn [field-box id="gif_film" role="properties"]
{"id" "gif_film" "index" 7 "name" "1 — the film, and what each pixel cost" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 — the film, and what each pixel cost" "_tombstone" false "frame" #afield/rect [80.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "gif_film_code_.kt" "lines" 47 "characters" 2294 "sha256" "a4e9b7805dc907808332f2a7497436d0c69204be5f8b946567aa699c5d5d84eb"}]}
```

```kotlin [field-property box="gif_film" name="code" path="gif_film_code_.kt"]
val w = 320
val h = 180
val cloud =
    smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b ->
        a + 0.4f * b - 0.7f
    }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c =
            mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) +
                vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }

val frames = 30 { lanterns(it / 30.0) }
val gif = frames.toGif(fps = 12.0, colors = 128)

// The same film twice: as the GIF shows it, and as the bits each pixel took.
val both =
    gif.frames.indices.map { i ->
        val bits = gif.bits(i).colormap("inferno", 0f, 9f)
        montage(["what you see" to gif.frame(i), "what each pixel cost" to bits], columns = 2, cellSide = 320)
    }
display("film", both.toGif(fps = 12.0).also { it.save("/tmp/docs-lanterns-bits.gif") }.bytes)
print(gif)
```

## 9. 5 — only what moves

<!-- field-box id="gif_written" index="8" -->

```edn [field-box id="gif_written" role="properties"]
{"id" "gif_written" "index" 8 "name" "5 — only what moves" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "5 — only what moves" "_tombstone" false "frame" #afield/rect [1150.0 1580.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "gif_written_code_.kt" "lines" 57 "characters" 2583 "sha256" "b147d3eb869cdd81a04dbacea0cc6a7080460b78d6430edb2ed553c02a0cd819"}]}
```

```kotlin [field-property box="gif_written" name="code" path="gif_written_code_.kt"]
val w = 320
val h = 180
val cloud =
    smoothNoiseImg(w, h, cells = 4, seed = 3).zip(smoothNoiseImg(w, h, cells = 11, seed = 8)) { a, b ->
        a + 0.4f * b - 0.7f
    }

fun mixed(a: Vec3, b: Vec3, t: Double) = a * (1 - t) + b * t

// Paper lanterns rising past a dusk sky. `time` goes from 0 to 1 round a loop that closes.
fun lanterns(time: Double) =
    Img.generateRGB(w, h) { x, y ->
        val high = (1.05 - y / 170.0 + 0.9 * cloud.at(x, y)).coerceIn(0.0, 1.0)
        val sun = exp(-hypot(x - 96.0, 1.4 * (y - 118.0)) / 46)
        var c =
            mixed(vec(0.62, 0.31, 0.36), vec(0.07, 0.08, 0.23), high * high * (3 - 2 * high)) +
                vec(0.42, 0.24, 0.10) * sun
        for (lane in 0 until 5) for (k in 0 until 3) {
            // In a loop each lantern climbs to where the one above it began, swaying as it goes.
            val size = 0.62 + 0.23 * (lane * 2 % 5)
            val sway = 2 * PI * (time + lane * 0.37 + k / 3.0)
            val dx = x - (36 + 62 * lane + 7 * sin(sway))
            val dy = y - (h + 45 - (h + 90) * ((k + time + lane * 0.43) / 3 % 1.0))
            val tilt = 0.09 * sin(sway + 1.2)
            val u = (dx * cos(tilt) + dy * sin(tilt)) / size
            val v = (dy * cos(tilt) - dx * sin(tilt)) / size
            if (abs(u) > 60 || abs(v) > 60) continue
            c += vec(0.95, 0.5, 0.16) * (0.78 * max(0.0, exp(-(u * u + v * v) / 330) - 0.04))
            // The paper, brightest over the flame.
            val edge = max(abs(u) - 9 - v * 0.09, abs(v) - 13.5) * size
            val lit = exp(-(u * u * 1.4 + (v - 7) * (v - 7)) / 160)
            c = mixed(c, mixed(vec(0.80, 0.24, 0.07), vec(1.0, 0.90, 0.52), lit), (0.5 - edge).coerceIn(0.0, 1.0))
        }
        Triple(min(c.x, 1f), min(c.y, 1f), min(c.z, 1f))
    }

val gif = 30 { lanterns(it / 30.0) }.toGif(fps = 12.0, colors = 128)

// The frame as it is in the file: pixels marked "leave this alone" are left black here.
fun written(index: Int): Img {
    val f = gif.frames[index]
    return Img.generateRGB(w, h) { x, y ->
        val i =
            if (x in f.x until f.x + f.width && y in f.y until f.y + f.height) f.indices[(y - f.y) * f.width + x - f.x]
            else f.transparent
        val rgb = if (i == f.transparent) 0 else f.palette[i]
        Triple((rgb shr 16) / 255f, ((rgb shr 8) and 255) / 255f, (rgb and 255) / 255f)
    }
}

showImgGrid(
    *[0, 1, 2, 3]
        .map { "frame ${it + 1}: ${gif.bytesOfFrame(it)} bytes" to written(it).upscaleNearest(2) }
        .toTypedArray(),
    columns = 2,
    cellSide = 480,
)
```

