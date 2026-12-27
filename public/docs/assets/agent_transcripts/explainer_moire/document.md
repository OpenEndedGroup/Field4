# Field Document: explainer_moire

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 11 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. push

<!-- field-box id="moire_push" index="0" -->

### Narrative

From `code`

Two sheets whose lines are almost equally close: 21 on the top one in the space of 20 below. Drag the top sheet
sideways.

```edn [field-box id="moire_push" role="properties"]
{"id" "moire_push" "index" 0 "name" "push" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "push" "_tombstone" false "frame" #afield/rect [1600.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "moire_push_code_.kt" "lines" 81 "characters" 2898 "sha256" "6731ab003d4d1ffe70a16d6bd9b9fc5d3124a2aec3bd2ea75822f65fe590638d"}]}
```

```kotlin [field-property box="moire_push" name="code" path="moire_push_code_.kt"]
// Two sheets whose lines are almost equally close: 21 on the top one in the space of 20 below. Drag the top sheet
// sideways.
val below = 10.5
val above = 10.0
val gain = below / (below - above)
var pushed = 0.0
var touched = false

val paper = vec(0.97, 0.95, 0.90, 1.0)
val ink = vec(0.09, 0.10, 0.16, 1.0)
val orange = vec(0.98, 0.50, 0.20, 1.0)
val pink = vec(1.0, 0.30, 0.45, 1.0)

fun block(x: Double, y: Double, w: Double, h: Double, tint: Vec4) = fline {
    rect(x, y, w, h)
    filled = true
    color = tint
}

// A small triangle pointing down at (x, y).
fun pointer(x: Double, y: Double, tint: Vec4) = polylineFrom([vec(x, y), vec(x - 11, y - 20), vec(x + 11, y - 20)], closed = true).apply {
    filled = true
    color = tint
}

fun words(text: String, x: Double, y: Double, tint: Vec4) =
    LineCaption(text, x, y, size = 18.0, anchor = "middle", color = tint)

controlGroup {
    slider("push", -20.0, 20.0, step = 0.1, initialValue = 0.0) {
        touched = true
        pushed = it
    }
}

var from = 0.0
fun drag(e: LinesDragEvent) {
    touched = true
    if (e.phase == LinesDragEvent.Phase.START) from = pushed - e.x
    setControl("push", (from + e.x).coerceIn(-20.0, 20.0)) // moves the slider too
}

val began = AnimationClock.nowSeconds()
loop {
    // Until you push it, the sheet creeps two lines to the right and back.
    if (!touched) pushed = above * (1 - cos((AnimationClock.nowSeconds() - began) * 0.45))
    val frame = Rect(30.0, 70.0, 500.0, 340.0)
    val still = stripes(frame, below, below / 2).apply { color = ink }
    // The sheet itself: its lines, cut to the page, and its two edges.
    val moving = stripes(Rect(30.0, 70.0, 500.0, 340.0), above, above / 2, shift = pushed).apply { color = ink }
    val band = 30 + 2.6 + ((pushed * gain) % (above * gain) + above * gain) % (above * gain)
    lines(
        [
            block(frame.x, frame.y, frame.w, frame.h, paper),
            still,
            moving,
            pointer(280 + pushed, 442.0, orange).byScaling2D(1f, -1f, vec(280, 432)).apply {
                caption = words("the sheet", 280 + pushed, 448.0, orange)
            },
            fline {
                moveTo(280, 412)
                lineTo(280, 446)
                color = vec(1, 1, 1, 0.5)
                thickness = 1.5
            },
        ] +
            (0..2).map { band + it * above * gain }.filter { it < 528 }.map { pointer(it, 66.0, pink) } +
            pointer(280.0, -200.0, pink).apply { caption = words("a pale band", 280.0, 18.0, pink) },
        channel = "push",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 560.0, 480.0),
        sizePanel = true,
        onDrag = ::drag,
    )
    markdown(
        "moved",
        "The sheet has moved **${pushed.f1}**. The bands have moved **${(pushed * gain).f0}**, ${gain.f0} times as far.",
    )
    delay(16)
}
```

## 2. sheets

<!-- field-box id="moire_sheets" index="1" -->

### Narrative

From `code`

Two sheets with the same lines on them. Drag the top one anywhere, or turn it by its orange knob.

```edn [field-box id="moire_sheets" role="properties"]
{"id" "moire_sheets" "index" 1 "name" "sheets" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "sheets" "_tombstone" false "frame" #afield/rect [80.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "moire_sheets_code_.kt" "lines" 61 "characters" 2194 "sha256" "db8b57f4ef3f8f4144e9947d7aa6fb03b033b22cf1d3727259a00792acdb896c"}]}
```

```kotlin [field-property box="moire_sheets" name="code" path="moire_sheets_code_.kt"]
// Two sheets with the same lines on them. Drag the top one anywhere, or turn it by its orange knob.
val pitch = 10.0
var place = vec(280, 240)
var turn = 3.0
var top = true
var touched = false

// Upright lines, each half as wide as the space it has, turned about the middle of the sheet.
fun sheet(middle: Vec2, degrees: Double, w: Double, h: Double) =
    stripes(Rect(middle.x - w / 2, middle.y - h / 2, w, h), pitch)
        .byRotating2D((degrees * PI / 180).toFloat(), middle)
        .apply { color = vec(0.09, 0.10, 0.16, 1.0) }

fun knob() = place + vec(cos(turn * PI / 180), sin(turn * PI / 180)) * 205.0

controlGroup { checkbox("top sheet", initialValue = true) { top = it } }

var grab = vec(0, 0)
fun drag(e: LinesDragEvent) {
    touched = true
    val at = vec(e.x, e.y)
    if (e.phase == LinesDragEvent.Phase.START) grab = place - at
    if (e.handle == "turn") turn = atan2(at.y - place.y, at.x - place.x) * 180 / PI else place = at + grab
}

val page = fline {
    rect(10, 10, 540, 460)
    filled = true
    color = vec(0.97, 0.95, 0.90, 1.0)
}
val still = sheet(vec(280, 240), 0.0, 520.0, 440.0)

val began = AnimationClock.nowSeconds()
loop {
    // Until you take hold of it, the sheet turns slowly to and fro by itself.
    if (!touched) turn = 5.5 - 4.0 * cos((AnimationClock.nowSeconds() - began) * 0.5)
    val dot = fline {
        circle(knob().x, knob().y, 11)
        filled = true
        color = vec(0.98, 0.50, 0.20, 1.0)
    }
    val over: List<FLine> = if (top) [sheet(place, turn, 380.0, 340.0), dot] else []
    lines(
        [page, still] + over,
        channel = "sheets",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 560.0, 480.0),
        sizePanel = true,
        handles = if (top) [LinesHandle.xy("turn", knob().x.d, knob().y.d, radius = 18.0)] else [],
        onDrag = ::drag,
    )
    val wide = 1 / (2 * abs(sin(turn * PI / 360)))
    markdown(
        "bands",
        if (!top) "One sheet, and nothing but lines."
        else if (wide > 100) "The two sheets are in line."
        else "Turned by ${turn.f1}°. The bands are **${wide.f1} times** as far apart as the lines.",
    )
    delay(16)
}
```

## 3. camera

<!-- field-box id="moire_camera" index="2" -->

```edn [field-box id="moire_camera" role="properties"]
{"id" "moire_camera" "index" 2 "name" "camera" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "camera" "_tombstone" false "frame" #afield/rect [80.0 2040.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "moire_camera_code_.kt" "lines" 108 "characters" 4073 "sha256" "0cf8da39a4e2ce209824412f9b709be712f3eabb4d0fa9c194f12a0584435403"}]}
```

```kotlin [field-property box="moire_camera" name="code" path="moire_camera_code_.kt"]
import afield.media.image.util.PngEncoder

// A photograph of a screen. The screen is made of red, green and blue stripes, and the camera of square light sensors.
val w = 280
val h = 240
var distance = 1.04 // how many of the screen's pixels fall on one of the camera's
var tilt = 1.0
var soft = 0.0 // how far the lens spreads the light of the stripes, in screen pixels; the scene itself stays sharp
var touched = false

// the picture on the screen.
// The colour of the scene at (x, y), both from -1 to 1: the sun going down behind hills.
val c = FloatArray(3)
fun scene(x: Double, y: Double) {
    fun set(r: Double, g: Double, b: Double) {
        c[0] = r.toFloat()
        c[1] = g.toFloat()
        c[2] = b.toFloat()
    }
    val hill = 0.42 + 0.13 * sin(2.4 * x + 0.6) + 0.05 * sin(5.3 * x)
    val near = 0.70 + 0.10 * sin(1.7 * x + 2.6)
    val high = (y + 1) / 1.5
    set(0.52 + 0.46 * high, 0.60 + 0.16 * high, 0.86 - 0.32 * high)
    // Each of these covers what is behind it, with an edge about one pixel wide.
    fun over(depth: Double, r: Double, g: Double, b: Double) {
        val a = (0.5 + depth * 100).coerceIn(0.0, 1.0)
        set(c[0] + a * (r - c[0]), c[1] + a * (g - c[1]), c[2] + a * (b - c[2]))
    }
    over(0.26 - hypot(x - 0.25, y - 0.02), 1.0, 0.93, 0.66)
    over(y - hill, 0.36, 0.46, 0.50)
    over(y - near, 0.16, 0.30, 0.22)
}

/*
The light of the screen's stripes at t, in screen pixels, each lit from 0 to `on` in every pixel. It is a sum of
waves. A sensor's
width and a blurred lens both flatten the waves, the fine ones most.
*/
fun sinc(x: Double) = sin(PI * x) / (PI * x)
val left = DoubleArray(4)
fun light(t: Double, on: Double): Double {
    var sum = 1.0
    for (n in 1..3) sum += 2 * sinc(n * on) * left[n] * cos(2 * PI * n * (t - on / 2))
    return sum
}

val pixels = IntArray(w * h)
fun photograph() {
    for (n in 1..3) left[n] = sinc(n * 0.85 * distance) * exp(-2 * (PI * n * soft).pow(2))
    val cosine = cos(tilt * PI / 180) * distance
    val sine = sin(tilt * PI / 180) * distance
    for (j in 0 until h) for (i in 0 until w) {
        val x = i - w / 2 + 0.5
        val y = j - h / 2 + 0.5
        // A lens bends straight lines a little, more towards the corners.
        val bulge = 1 + 0.015 * (x * x + y * y) / (w * w / 4)
        val u = (x * cosine - y * sine) * bulge
        val v = (x * sine + y * cosine) * bulge
        scene(u / 140, v / 120)
        val row = light(v, 0.8)
        var argb = 0xff
        for (k in 0..2) {
            // Red fills the first third of each screen pixel, green the second and blue the last.
            val stripe = light(u - k / 3.0, 0.33)
            argb = (argb shl 8) or (255 * (c[k] * row * stripe / 1.25).coerceIn(0.0, 1.0)).toInt()
        }
        pixels[j * w + i] = argb
    }
    // Each sensor is shown as a block of 2 × 2, so the browser adds no pattern of its own.
    val large = IntArray(4 * w * h) { pixels[it / (2 * w) / 2 * w + it % (2 * w) / 2] }
    display("photo", PngEncoder.encode(large, 2 * w, 2 * h))
}

photograph()
controlGroup {
    slider("distance", 0.5, 2.2, step = 0.005, initialValue = distance) {
        touched = true
        distance = it
    }
    slider("tilt", -10.0, 10.0, step = 0.1, initialValue = tilt) {
        touched = true
        tilt = it
    }
    slider("soft focus", 0.0, 1.0, step = 0.01, initialValue = 0.0) {
        touched = true
        soft = it
    }
}

var shown = [0.0]
val began = AnimationClock.nowSeconds()
loop {
    // Until you touch a slider, the camera moves in and out and tips from side to side, as in a hand.
    val t = AnimationClock.nowSeconds() - began
    if (!touched) {
        distance = 1.0 + 0.045 * sin(t * 0.4)
        tilt = 2.0 * sin(t * 0.31)
    }
    val now = [distance, tilt, soft]
    if (now != shown) photograph()
    shown = now
    markdown(
        "sensor",
        "One of the camera's sensors sees **${distance.f2}** of the screen's pixels" +
            if (soft > 0) ", through a lens that blurs by **${soft.f2}**." else ".",
    )
    delay(40)
}
```

## 4. halftone

<!-- field-box id="moire_halftone" index="3" -->

```edn [field-box id="moire_halftone" role="properties"]
{"id" "moire_halftone" "index" 3 "name" "halftone" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "halftone" "_tombstone" false "frame" #afield/rect [840.0 2040.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "moire_halftone_code_.kt" "lines" 88 "characters" 3469 "sha256" "8749e3a56efa2b0f97fbac02130982ee002683bfc98048dd4f62b16a1412501d"}]}
```

```kotlin [field-property box="moire_halftone" name="code" path="moire_halftone_code_.kt"]
import afield.media.image.util.PngEncoder

// One picture in four inks. Each ink is a grid of dots, and the grids are turned apart by the angle on the slider.
val w = 560
val h = 480
val spacing = 8.0
var apart = 30.0
var touched = false

// the picture: an orange on a blue cloth.
fun ramp(a: Double, b: Double, x: Double) = ((x - a) / (b - a)).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

// Red, green and blue at a pixel.
fun scene(x: Int, y: Int): Vec3 {
    val dx = (x - 280) / 165.0
    val dy = (y - 230) / 165.0
    val d = hypot(dx, dy)
    val shade = 0.55 * ramp(1.35, 0.3, hypot((x - 325) / 215.0, (y - 385) / 62.0))
    val cloth = vec(0.55, 0.70, 0.84) * (1.0 - shade)
    if (d > 1) return cloth
    val z = sqrt(1 - d * d)
    val light = (-0.5 * dx - 0.6 * dy + 0.62 * z).coerceIn(0.0, 1.0)
    val shine = ramp(0.93, 1.0, light) * 0.6
    val fruit = vec(0.98, 0.60, 0.16) * (0.38 + 0.68 * light)
    return fruit * (1 - shine) + vec(1.0, 0.95, 0.85) * shine
}

// How much of each ink the picture wants: cyan, magenta, yellow, and black for what they share.
val wanted = 4 { FloatArray(w * h) }
for (y in 0 until h) for (x in 0 until w) {
    val c = scene(x, y)
    val need = [1 - c.x, 1 - c.y, 1 - c.z].map { it.coerceIn(0f, 1f) }
    val black = 0.6f * need.min()
    for (k in 0..2) wanted[k][y * w + x] = (need[k] - black) / (1 - black)
    wanted[3][y * w + x] = black
}

// What each ink lets through of red, green and blue.
val inks = [vec(0.0, 0.66, 0.92), vec(0.90, 0.10, 0.52), vec(1.0, 0.90, 0.05), vec(0.10, 0.10, 0.12)]

fun press() {
    // A printer's four angles when `apart` is 30: 15°, 75°, 0° and 45°. All the same when it is 0.
    val angles = [45 - apart, 45 + apart, 45 - 1.5 * apart, 45.0].map { it * PI / 180 }
    val pixels = IntArray(w * h)
    (0 until h).toList().parallelStream().forEach { y ->
        for (x in 0 until w) {
            var r = 0.99
            var g = 0.97
            var b = 0.93
            for (k in 0..3) {
                val c = cos(angles[k])
                val s = sin(angles[k])
                // High in the middle of a dot, low between dots. The more ink is wanted, the lower the level that
                // prints.
                val u = 2 * PI * (x * c + y * s) / spacing
                val v = 2 * PI * (y * c - x * s) / spacing
                val high = 0.5 + 0.25 * (cos(u) + cos(v))
                val dot = ((high - 1 + wanted[k][y * w + x]) * 5 + 0.5).coerceIn(0.0, 1.0)
                r *= 1 - dot * (1 - inks[k].x)
                g *= 1 - dot * (1 - inks[k].y)
                b *= 1 - dot * (1 - inks[k].z)
            }
            pixels[y * w + x] =
                (0xff shl 24) or ((255 * r).toInt() shl 16) or ((255 * g).toInt() shl 8) or (255 * b).toInt()
        }
    }
    display("dots", PngEncoder.encode(pixels, w, h))
}

press()
controlGroup {
    slider("apart", 0.0, 30.0, step = 0.1, initialValue = apart) {
        touched = true
        apart = it
    }
}

var shown = -1.0
val began = AnimationClock.nowSeconds()
loop {
    // Until you touch the slider, the grids open from a few degrees to thirty and close again.
    if (!touched) apart = 17 - 13.0 * cos((AnimationClock.nowSeconds() - began) * 0.4)
    if (apart != shown) press()
    shown = apart
    val blot = 1 / (2 * sin(max(apart, 0.01) * PI / 360))
    markdown("grids", "${apart.f1}° apart: blotches **${if (blot > 99) "over 99" else blot.f1} dots** wide.")
    delay(40)
}
```

## 5. walk

<!-- field-box id="moire_walk" index="4" -->

```edn [field-box id="moire_walk" role="properties"]
{"id" "moire_walk" "index" 4 "name" "walk" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "walk" "_tombstone" false "frame" #afield/rect [2360.0 1060.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "moire_walk_code_.kt" "lines" 128 "characters" 4720 "sha256" "c1a72a14457288be73526c874297d357cd1d8a7928cfbbe27e2a610aa43f8f7e"}]}
```

```kotlin [field-property box="moire_walk" name="code" path="moire_walk_code_.kt"]
import afield.geometry.kinematics.*

// Five drawings cut into strips and printed as one, and a striped sheet to slide over them. One unit is a millimetre.
val count = 5
val strip = 0.6
val page = Rect(0.0, 0.0, 112.0, 92.0)
val dark = vec(0.03, 0.04, 0.08, 1.0)
val pale = vec(1.0, 0.86, 0.52, 1.0)

// the drawings.
// A chain of limbs from `from`. Each has an angle from straight down in degrees, a length and a width.
fun chain(from: Vec2, vararg limbs: List<Double>): List<Pair<Vec2, FLine>> {
    var at = from
    return limbs.map { (angle, length, width) ->
        val a = at
        at = a + vec(sin(angle * PI / 180), cos(angle * PI / 180)) * length
        at to bar(a, at, width, pale)
    }
}

// Somebody walking, `t` of the way through one step. Both legs are in one ink, so one step is enough for a loop.
fun person(t: Double): List<FLine> {
    val hip = vec(56, 0)
    val shoulder = vec(58.5, -22)
    val legs =
        [PI * t, PI * t + PI].flatMap { phase ->
            val thigh = 27 * sin(phase) + 4
            val shin = thigh - 8 - 58 * max(0.0, cos(phase + 0.5)).pow(1.6)
            chain(hip, [thigh, 18.6, 7.5], [shin, 17.7, 6.0], [shin + 86 - 22 * max(0.0, -sin(phase)), 7.0, 4.5])
        }
    val arms =
        [PI * t, PI * t + PI].flatMap { phase ->
            chain(shoulder, [-24 * sin(phase), 12.0, 4.5], [26 - 24 * sin(phase), 12.0, 4.0])
        }
    val head = fline {
        circle(60, -32.5, 6)
        filled = true
    }
    // The lower foot stands on the ground.
    return ((legs + arms).map { it.second } + bar(hip, shoulder, 10.0, pale) + head) +
        vec(0, 81.5 - legs.maxOf { it.first.y })
}

// The walker from "Machines that draw": four of Theo Jansen's legs on one crank.
val jansen = linkage {
    ground("O", 0, 0)
    ground("Y", -38, 7.8)
    crank("Z", about = "O", length = 15)
    joint("X", "Z" to 50, "Y" to 41.5, side = Side.RIGHT)
    joint("W", "Z" to 61.9, "Y" to 39.3)
    joint("V", "Y" to 40.1, "X" to 55.8)
    joint("U", "V" to 39.4, "W" to 36.7, side = Side.RIGHT)
    joint("foot", "U" to 65.7, "W" to 49, side = Side.RIGHT)
}
fun machine(t: Double): List<FLine> {
    val poses = [PI * t, PI * t + PI].flatMap { [1.0 to jansen.at(it), -1.0 to jansen.at(PI - it)] }
    val lowest = poses.maxOf { it.second.y("foot") }
    return poses.flatMap { (side, pose) -> pose.drawing(width = 3.5, pen = null) * vec(0.62 * side, 0.62) } +
        vec(56, 82.5 - 0.62 * lowest)
}

fun printed(drawing: (Double) -> List<FLine>) = barrierGrid(count { drawing(it.toDouble() / count) }, strip, page, pale)

val pictures = [printed(::person), printed(::machine)]
var grid = pictures[0]
var at = 0.0
var speed = 5.0
var striped = true

controlGroup("picture") { keys("person", "machine") { key, down -> if (down) grid = pictures[key] } }
controlGroup {
    slider("strips a second", 0.0, 12.0, step = 0.5, initialValue = speed) { speed = it }
    checkbox("striped sheet", initialValue = true) { striped = it }
    button("save both sheets to print") { down -> if (down) save() }
}

fun sheet(area: Rect) = fline {
    rect(area)
    filled = true
    color = dark
}
fun bars(at: Double, over: Rect = page) = grid.bars(at, over = over).apply { color = dark }

// Two pages in millimetres, for paper and for clear film.
val folder = FileManager.current()
fun save() {
    val pages = [
        "picture.svg" to [sheet(page), grid.picture],
        "stripes.svg" to [bars(0.0, over = Rect(-10.0, -8.0, 132.0, 108.0))],
    ]
    val files = pages.map { (name, drawing) ->
        folder.path("%document/$name").toFile().apply { writeText(drawToSVGPage(drawing + vec(14, 14), 140.0, 120.0)) }
    }
    markdown("saved", "Print both at 100%, the stripes on clear film:\n\n" + files.joinToString("\n") { "- `$it`" })
}

// Dragging slides the sheet by hand.
var held = false
var grab = 0.0
fun drag(e: LinesDragEvent) {
    if (e.phase == LinesDragEvent.Phase.START) grab = at - e.x / strip
    at = grab + e.x / strip
    held = e.phase != LinesDragEvent.Phase.END
}

var last = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    if (!held) at += speed * (now - last)
    last = now
    val shown = if (striped) [sheet(page), grid.picture, bars(at)] else [sheet(page), grid.picture]
    lines(
        shown,
        channel = "walk",
        w = 560.0,
        h = 460.0,
        fitToSize = true,
        framing = LinesFraming.fixed(0.0, 0.0, page.w, page.h),
        sizePanel = true,
        onDrag = ::drag,
    )
    markdown(
        "sheet",
        if (striped) "Drawing **${at.mod(count.toDouble()).toInt() + 1}** of $count is under the slits."
        else "All $count drawings at once.",
    )
    delay(16)
}
```

## 6. vernier

<!-- field-box id="moire_vernier" index="5" -->

### Narrative

From `code`

A calliper. The slide's marks are 0.9 mm apart and the rule's are 1 mm apart. Drag the slide.

```edn [field-box id="moire_vernier" role="properties"]
{"id" "moire_vernier" "index" 5 "name" "vernier" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "vernier" "_tombstone" false "frame" #afield/rect [2360.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "moire_vernier_code_.kt" "lines" 91 "characters" 2927 "sha256" "889027edbdfea7ef07db4549215959adaf3b5c516eae9cd35e1b0650e19ac3af"}]}
```

```kotlin [field-property box="moire_vernier" name="code" path="moire_vernier_code_.kt"]
// A calliper. The slide's marks are 0.9 mm apart and the rule's are 1 mm apart. Drag the slide.
val mm = 21.0
val left = 50.0
val rule = 210.0 // where the slide meets the rule
var size = 7.4
var touched = false

val steel = vec(0.80, 0.83, 0.87, 1.0)
val brass = vec(0.93, 0.80, 0.50, 1.0)
val ink = vec(0.09, 0.10, 0.16, 1.0)
val pink = vec(1.0, 0.25, 0.42, 1.0)

fun plate(tint: Vec4, vararg corners: Vec2) = polylineFrom(corners.toList(), closed = true).apply {
    filled = true
    color = tint
}

fun mark(x: Double, y0: Double, y1: Double, tint: Vec4, width: Double) = fline {
    moveTo(x, y0)
    lineTo(x, y1)
    color = tint
    thickness = width
}

fun number(n: Int, x: Double, y: Double, tint: Vec4 = ink) = mark(x, y, y, vec(0, 0, 0, 0), 1.0).apply {
    caption = LineCaption("$n", x, y, size = 18.0, anchor = "middle", color = tint)
}

var grab = 0.0
fun drag(e: LinesDragEvent) {
    touched = true
    if (e.phase == LinesDragEvent.Phase.START) grab = size - e.x / mm
    size = (e.x / mm + grab).coerceIn(1.0, 13.0)
}

val began = AnimationClock.nowSeconds()
loop {
    // Until you take hold of it, the ball between the jaws swells and shrinks.
    if (!touched) size = 7.0 - 3.5 * cos((AnimationClock.nowSeconds() - began) * 0.3)
    val zero = left + size * mm
    val tenth = (size * 10).roundToInt()
    val agrees = tenth % 10

    val fixedJaw = plate(
        steel,
        vec(10, 120),
        vec(550, 120),
        vec(550, rule),
        vec(left, rule),
        vec(left, 440),
        vec(26, 400),
        vec(10, 330),
    )
    val slide = plate(
        brass,
        vec(zero, rule),
        vec(zero + 10.6 * mm, rule),
        vec(zero + 10.6 * mm, 290),
        vec(zero + 44, 290),
        vec(zero + 40, 330),
        vec(zero + 24, 400),
        vec(zero, 440),
    )
    val ball = fline {
        circle(left + size * mm / 2, 360, size * mm / 2)
        filled = true
        color = vec(0.45, 0.72, 0.95, 1.0)
    }
    val rules = (0..23).map { mark(left + it * mm, rule, if (it % 5 == 0) 158.0 else 175.0, ink, 2.2) }
    val slides = (0..10).map { mark(zero + it * 0.9 * mm, rule, if (it % 5 == 0) 258.0 else 243.0, ink, 2.2) }
    val meets = zero + agrees * 0.9 * mm
    lines(
        [fixedJaw, slide, ball] +
            rules +
            slides +
            [0, 5, 10, 15, 20].map { number(it, left + it * mm, 133.0) } +
            [0, 5, 10].map { number(it, zero + it * 0.9 * mm + if (it == 0) 8.0 else 0.0, 262.0) } +
            mark(meets, 158.0, 258.0, pink, 5.0),
        channel = "calliper",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 52.0, 560.0, 480.0),
        sizePanel = true,
        onDrag = ::drag,
    )
    markdown(
        "reading",
        "The slide's 0 is past **${tenth / 10}** on the rule, and its mark number **$agrees** is the one in line: **${tenth / 10}.$agrees mm**.",
    )
    delay(16)
}
```

## 7. deck

<!-- field-box id="moire_deck" index="6" -->

```edn [field-box id="moire_deck" role="properties"]
{"id" "moire_deck" "index" 6 "name" "deck" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "deck" "_tombstone" false "frame" #afield/rect [1600.0 2040.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "moire_deck_code_.kt" "lines" 299 "characters" 14880 "sha256" "776259e4e0294123be7b804dd725800d33de2c3438d962da40c60edc9738369d"}]}
```

```kotlin [field-property box="moire_deck" name="code" path="moire_deck_code_.kt"]
import kotlinx.html.*

// The talk. Every figure is a box beside this one, named as in figureBeside(...).
presentation(title = "When patterns meet") {
    step("When patterns meet", id = "opening") {
        audience {
            +"""
                # When patterns meet

                Take two sheets of plain stripes. Lay one on the other, and something appears that is
                on neither of them: big soft bands that slide, swing and grow.

                They are called **moiré**, after a kind of watered silk. This talk says where they come from, uses
                them to measure a tenth of a millimetre and to blow up a tiny drawing, and ends with a
                printed picture that **walks**.

                Every figure is live. Anything on the page can be pushed.""".md
            p(classes = "muted") { +"Words and figures made in Field." }
        }
        markdownNote(
            "Bring two sheets of striped film, or two combs, or a folded net curtain. On a projector: use its native resolution and no keystone correction. Both resample the picture, and then the projector's own pixels add bands of their own. To check, the next slide starts with one sheet alone, which must look even. [[next]]",
        )
    }

    section("Two sheets of lines") {
        step("Two sheets", id = "sheets") {
            audience {
                figureBeside("sheets") {
                    +"""
                        ## Two sheets

                        Here is one sheet of upright lines. There is nothing on it but lines.

                        Lay a second one on top, exactly the same, and turn it a little.

                        The bands lie *across* the lines. The less you turn the sheet, the wider they get.""".md
                }
            }
            control("sheets", "top sheet", false)
            cue("The second sheet") { control("sheets", "top sheet", true) }
            markdownNote(
                "One sheet first. Ask whether it looks even from the back row. If there are bands already, they come from the projector: change its resolution or the size of the window. Next lays the second sheet on. Then turn it by the orange knob, slowly, down to nothing. [[back]] [[next]]",
            )
        }
        step("Look closer", id = "lens") {
            audience {
                figureBeside("lens") {
                    +"""
                        ## Look closer

                        Under the glass, the lines of one sheet are blue and the other's are orange.

                        In a **pale** band they lie on top of each other, and half of the paper shows.

                        In a **dark** band each orange line has slipped into a gap between two blue ones, and
                        the paper is gone.

                        That is all a band is. From further away you see how much paper is showing, not the
                        lines.""".md
                }
            }
            control("lens", "turn", 4.0)
            markdownNote(
                "Drag the glass from a pale band to a dark one and back. Going down one line of the turned sheet, it moves sideways past the straight one: one line's width across is one band. Turn it less and it takes longer to get across, so the band is wider. [[back]] [[next]]",
            )
        }
    }

    section("A small push") {
        step("A small push", id = "push") {
            audience {
                figureBeside("push") {
                    +"""
                        ## A small push

                        Now nothing is turned. The top sheet has 21 lines where the bottom one has 20.

                        Push it sideways by one line. Every line now lies where its neighbour was, so the
                        picture must look the same as before.

                        But on the way there, the pale band moved along to the next one: **21 times as far**
                        as your hand.""".md
                }
            }
            control("push", "push", 0.0)
            cue("One line to the right") { control("push", "push", 10.0, glideMs = 4000) }
            markdownNote(
                "Next pushes the top sheet by one line, 10 units; the band goes 210. Watch the orange pointer and then the pink ones. It is the same sum as two notes that are almost in tune, which swell and fade: the beat. [[back]] [[next]]",
            )
        }
        step("A tenth of a millimetre", id = "vernier") {
            audience {
                figureBeside("vernier") {
                    +"""
                        ## A tenth of a millimetre

                        Instrument makers have used this for four hundred years.

                        The steel rule has a mark every millimetre. The brass slide has one every
                        **nine tenths**. Only one pair of marks can be in line, and when the slide moves by a tenth
                        of a millimetre, the *next* pair is.

                        You cannot see a tenth of a millimetre move. You can see which marks agree.""".md
                }
            }
            markdownNote(
                "Drag the slide and stop somewhere. Let someone read it before you point at the line of text: whole millimetres at the slide's 0, tenths at the pink mark. It is named after Pierre Vernier, 1631. [[back]] [[next]]",
            )
        }
    }

    section("Other patterns") {
        step("Rings, spirals, rays", id = "patterns") {
            audience {
                figureBeside("patterns") {
                    +"""
                        ## Rings, spirals, rays

                        It does not have to be straight lines.

                        Number the lines of each sheet. Wherever line 1 meets line 4, line 2 meets 5 and line 3
                        meets 6, a band runs through the crossings: its two numbers always **differ by
                        the same amount**.

                        For rings that is a curve with a constant difference of distances, a hyperbola.
                        What will two sets of rays make?""".md
                }
            }
            markdownNote(
                "It changes by itself every five seconds until you touch it. Ask for a guess before each one. Rays make circles. The closing rings are the surprise: circles in, straight lines out. [[back]] [[next]]",
            )
        }
        step("A map of a hill", id = "hill") {
            audience {
                figureBeside("hill") {
                    +"""
                        ## A map of a hill

                        On this sheet two hills push the lines up the page. How high are they? It is hard to say.

                        Lay the straight sheet on top. Now there is a ring for every line's width of height.
                        It is a **contour map**, and nobody had to survey it.

                        Doctors have used this to check the shape of people's backs: a lamp shines through a grating, and
                        the bands are drawn on the skin.""".md
                }
            }
            control("hill", "height", 5.0)
            control("hill", "straight sheet", false)
            cue("The straight sheet") { control("hill", "straight sheet", true) }
            cue("A higher hill") { control("hill", "height", 8.0, glideMs = 2500) }
            markdownNote(
                "Start with the bent sheet alone and ask how high the hills are. Next lays the straight one on; Next again raises the hills and more rings come out of the tops. Drag an orange dot to move a hill. [[back]] [[next]]",
            )
        }
    }

    section("A magnifier with no glass") {
        step("One enormous fish", id = "giant") {
            audience {
                figureBeside("giant") {
                    +"""
                        ## One enormous fish

                        The page is covered with more than two thousand tiny fish.

                        Cover it with a sheet of **pinholes**, spaced a very little wider than the fish. Each hole
                        shows a slightly later part of its own fish, and together they show one, thirty times as large.

                        Turn the sheet by one degree, and the fish turns by thirty, the other way.

                        Pinholes waste nearly all of the light. Put a tiny **lens** in each hole's place and it is bright. Some
                        banknotes have a strip like that.""".md
                }
            }
            control("giant", "sheet", false)
            control("giant", "lenses", false)
            control("giant", "turn", 0.0)
            cue("Pinholes") { control("giant", "sheet", true) }
            cue("Lenses") { control("giant", "lenses", true) }
            cue("Turn it by two degrees") { control("giant", "turn", 2.0, glideMs = 5000) }
            markdownNote(
                "Tiny fish, pinholes, lenses, then a small turn. Then hand over the mouse: **who wants to draw one?** Draw a loop in the square: it replaces the fish. A second loop inside the first is a hole. Drag the big picture and it follows your hand; the sheet itself hardly moves. [[back]] [[next]]",
            )
        }
    }

    section("A picture that walks") {
        step("Five drawings in one", id = "scrambled") {
            audience {
                figureBeside("walk") {
                    +"""
                        ## Five drawings in one

                        This is a printed picture. It does not look like much.

                        It is five drawings, each cut into strips 0.6 mm wide. The first drawing keeps strips 1, 6, 11
                        and so on; the second keeps 2, 7, 12. Then all five are put on one page.

                        What would you need to see just one of them?""".md
                }
            }
            control("walk", "striped sheet", false)
            control("walk", "strips a second", 0.0)
            markdownNote(
                "Give them time to guess: a sheet that covers four strips out of every five. [[back]] [[next]]",
            )
        }
        step("Slide the stripes", id = "walk") {
            audience {
                figureBeside("walk") {
                    +"""
                        ## Slide the stripes

                        A striped sheet with one slit for every five strips shows a single drawing.

                        Slide it by one strip and it shows the next. Slide it by five and you are back at the
                        first, so keep sliding.

                        A picture book of 1898 came with a striped sheet too. Its wheels turned and its smoke rose by plain
                        moiré, with hatching under the stripes. **Print our two sheets**, one on paper and one on clear film, and try it.""".md
                }
            }
            control("walk", "striped sheet", true)
            control("walk", "strips a second", 0.0)
            cue("Slide") { control("walk", "strips a second", 5.0) }
            markdownNote(
                "It stands still at first: drag the stripes by hand, slowly, both ways. Next slides them. The machine button puts the walker from the talk Machines that draw on the page. The last button saves both sheets, to print at 100%. [[back]] [[next]]",
            )
        }
    }

    section("Where it bites") {
        step("A photograph of a screen", id = "camera") {
            audience {
                figureBeside("camera") {
                    +"""
                        ## A photograph of a screen

                        You have seen this one. A screen is a sheet of stripes, and a camera's sensor is
                        another. Photograph one with the other and they meet.

                        Red, green and blue stripes are in different places, so their bands are too, and the
                        sky turns into a rainbow.

                        The cure is to stop the camera from seeing the stripes: move, tilt, or put the screen
                        **slightly out of focus**.""".md
                }
            }
            control("camera", "distance", 1.04)
            control("camera", "tilt", 1.0)
            control("camera", "soft focus", 0.0)
            cue("Out of focus") { control("camera", "soft focus", 0.5, glideMs = 3000) }
            markdownNote(
                "Move *distance* a very little and the bands race. Next blurs the lens by half a screen pixel, and the bands fade out. The figure blurs only the stripes; a real lens would soften the hills too, by about a pixel. Anyone with a phone can do this to the wall right now. [[back]] [[next]]",
            )
        }
        step("Four colours of ink", id = "halftone") {
            audience {
                figureBeside("halftone") {
                    +"""
                        ## Four colours of ink

                        A colour print is four sheets of dots: cyan, magenta, yellow and black.

                        Turn them a few degrees apart and there are blotches all over the orange.

                        The blotches cannot be got rid of. So printers do the opposite of what you might expect: they turn
                        the sheets **as far apart as they will go**, 30°, and the blotches shrink to rings two
                        dots wide. Look at a magazine through a magnifying glass.""".md
                }
            }
            control("halftone", "apart", 5.0)
            cue("Thirty degrees") { control("halftone", "apart", 30.0, glideMs = 5000) }
            markdownNote(
                "A square grid looks the same after a quarter turn, so there is only room for three grids 30° apart. The fourth has to go between two of them, and printers give that place to yellow, which is the hardest to see. [[back]] [[next]]",
            )
        }
    }

    step("Try it yourself", id = "try-it") {
        audience {
            +"""
                ## Try it yourself

                - Print the two sheets of the walking figure at 100%, the stripes on clear film.
                - Look through two layers of net curtain, two combs, or the two railings of a
                  bridge as you walk past.
                - Photograph this screen, and walk slowly towards it.

                Further reading: Hitoshi Takasaki, *Moiré Topography*, Applied Optics 9, 1970. Isaac Amidror, *The Theory of the Moiré
                Phenomenon*. Wikipedia on **Barrier-grid animation and stereography** and **Vernier scale**.

                Field's documentation has a page with the code of every figure: **When patterns meet**.""".md
            p(classes = "muted") { +"Words and figures made in Field." }
        }
        markdownNote("The end. [[back]] [[finish]]")
    }
}.present()
```

## 8. lens

<!-- field-box id="moire_lens" index="7" -->

### Narrative

From `code`

A magnifying glass over two sheets of lines. Drag it from a pale band to a dark one.

```edn [field-box id="moire_lens" role="properties"]
{"id" "moire_lens" "index" 7 "name" "lens" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "lens" "_tombstone" false "frame" #afield/rect [840.0 80.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "moire_lens_code_.kt" "lines" 81 "characters" 2734 "sha256" "8fec9266b8ec19c06ac8039aee17321f85182a1303950d235ddbb86b6456a8ad"}]}
```

```kotlin [field-property box="moire_lens" name="code" path="moire_lens_code_.kt"]
// A magnifying glass over two sheets of lines. Drag it from a pale band to a dark one.
val pitch = 9.0
val zoom = 5.0
val middle = vec(280, 240)
var turn = 4.0
var glass = middle
var touched = false

val page = fline {
    rect(10, 10, 540, 460)
    filled = true
    color = vec(0.97, 0.95, 0.90, 1.0)
}

// A sheet cut to the page. Both have a line through the middle.
fun sheet(degrees: Double) =
    stripes(Rect(280 - 40.25 * pitch, -120.0, 80 * pitch, 720.0), pitch)
        .byRotating2D((degrees * PI / 180).toFloat(), middle)
        .byIntersectionWith(page)

fun disc(r: Double) = fline { circle(glass.x, glass.y, r) }

fun tinted(line: FLine, tint: Vec4) = line.apply {
    filled = true
    color = tint
}

// What the glass shows of a sheet: the sheet made larger about the middle of the glass, and cut to its rim.
fun magnified(sheet: FLine, tint: Vec4) =
    tinted(sheet.byScaling2D(zoom.toFloat(), glass).byIntersectionWith(disc(125.0)), tint)

val ink = vec(0.09, 0.10, 0.16, 1.0)
val still = tinted(sheet(0.0), ink)
var turned = tinted(sheet(turn), ink)
controlGroup {
    slider("turn", 1.0, 12.0, step = 0.1, initialValue = turn) {
        turn = it
        turned = tinted(sheet(turn), ink)
    }
}

fun drag(e: LinesDragEvent) {
    touched = true
    if (e.handle == "glass") glass = vec(e.x.coerceIn(80.0, 480.0), e.y.coerceIn(80.0, 400.0))
}

val began = AnimationClock.nowSeconds()
loop {
    // Until you take hold of it, the glass wanders up and down across the bands.
    if (!touched) glass = vec(280, 240 - 105 * sin((AnimationClock.nowSeconds() - began) * 0.5))
    lines(
        [
            page,
            still,
            turned,
            tinted(disc(134.0), vec(0.80, 0.82, 0.86, 1.0)),
            tinted(disc(125.0), page.color),
            magnified(still, vec(0.10, 0.36, 0.75, 0.85)),
            magnified(turned, vec(0.93, 0.42, 0.10, 0.85)),
        ],
        channel = "glass",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 560.0, 480.0),
        sizePanel = true,
        handles = [LinesHandle.xy("glass", glass.x.d, glass.y.d, radius = 120.0)],
        onDrag = ::drag,
    )

    // How far a line of the turned sheet is from the nearest line of the straight one, under the middle of the glass.
    val a = turn * PI / 180
    val lag = ((glass.x - 280) * (cos(a) - 1) + (glass.y - 240) * sin(a)) / pitch
    val apart = abs(lag - lag.roundToInt())
    markdown(
        "paper",
        "In the middle of the glass, **${(100 * (0.5 - apart)).f0}%** of the paper shows. " +
            if (apart < 0.13) "The lines hide behind each other."
            else if (apart > 0.37) "Each line fills a gap." else "",
    )
    delay(16)
}
```

## 9. patterns

<!-- field-box id="moire_patterns" index="8" -->

```edn [field-box id="moire_patterns" role="properties"]
{"id" "moire_patterns" "index" 8 "name" "patterns" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "patterns" "_tombstone" false "frame" #afield/rect [80.0 1060.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "moire_patterns_code_.kt" "lines" 107 "characters" 3252 "sha256" "5a47cf66663cb6516c815fa4a573ac3be39582505fd244f2d33d08d852909112"}]}
```

```kotlin [field-property box="moire_patterns" name="code" path="moire_patterns_code_.kt"]
import afield.graphics.nile.fillRule

// Two copies of one pattern, on round sheets. Drag the top one.
val names = ["rings", "spirals", "rays", "closing rings"]
var kind = 0
var offset = vec(60, 0)
var touched = false
val r = 200.0
val centre = vec(280, 240)

val paper = vec(0.97, 0.95, 0.90, 1.0)
val ink = vec(0.09, 0.10, 0.16, 1.0)

fun rings() = fline { for (k in 1..19) circle(0, 0, 10.0 * k) }.apply { thickness = 5.0 }

// Five arms, each moving out by five rings in one turn.
fun spirals() = fline {
    for (arm in 0 until 5) for (i in 0..220) {
        val d = 10.0 + 185.0 * i / 220
        val a = 2 * PI * (d / 50 + arm / 5.0)
        val p = vec(d * cos(a), d * sin(a))
        if (i == 0) moveTo(p) else lineTo(p)
    }
    thickness = 5.0
}

// Seventy-two wedges with equal gaps between them.
fun rays() = fline {
    for (k in 0 until 72) {
        val a = 2 * PI * k / 72
        val b = a + PI / 72
        moveTo(48 * cos(a), 48 * sin(a))
        lineTo(195 * cos(a), 195 * sin(a))
        lineTo(195 * cos(b), 195 * sin(b))
        lineTo(48 * cos(b), 48 * sin(b))
        close()
    }
    filled = true
}

// Rings of equal area: the k-th is at the square root of k.
fun closing() = fline {
    for (k in 0..12) for (at in [sqrt(k + 0.5), sqrt(k + 1.0)]) circle(0, 0, 54.0 * at)
    filled = true
    fillRule = FLineFillRule.EVEN_ODD
}

val made = [rings(), spirals(), rays(), closing()]
val says = [
    "Each band keeps the same **difference** of distances to the two middles: a hyperbola.",
    "A spiral is rings and rays at once. The rings win: nearly the same fan, **twisted** near the middles.",
    "Rays from two points make **circles** that pass through both.",
    "These rings crowd together outwards, and the bands come out **straight**.",
]

controlGroup("pattern") {
    keys("rings", "spirals", "rays", "closing rings") { key, down ->
        if (down) {
            touched = true
            kind = key
        }
    }
}

var grab = vec(0, 0)
fun drag(e: LinesDragEvent) {
    touched = true
    if (e.phase == LinesDragEvent.Phase.START) grab = offset - vec(e.x, e.y)
    offset = vec(e.x, e.y) + grab
}

// The paper, and the clear round sheet over it.
val page = fline {
    rect(10, 10, 540, 460)
    filled = true
    color = paper
}

fun clear(at: Vec2) = fline {
    circle(at.x, at.y, r)
    filled = true
    color = vec(0.45, 0.65, 0.95, 0.13)
}

val began = AnimationClock.nowSeconds()
loop {
    val t = AnimationClock.nowSeconds() - began
    // Until you touch it, a new pattern comes every five seconds: the top sheet slides away from the other one, and
    // rests.
    if (!touched) {
        kind = (t / 5).toInt() % names.size
        val away = (t % 5 / 1.6).coerceAtMost(1.0)
        offset = vec(cos(0.6 * kind), sin(0.6 * kind)) * (55 * away * away * (3 - 2 * away))
    }
    val pattern = made[kind].apply { color = ink }
    lines(
        [page, pattern + centre, clear(centre + offset), pattern + (centre + offset)],
        channel = "patterns",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 560.0, 480.0),
        sizePanel = true,
        onDrag = ::drag,
    )
    markdown("shape", "**${names[kind]}**: ${says[kind]}")
    delay(16)
}
```

## 10. hill

<!-- field-box id="moire_hill" index="9" -->

### Narrative

From `code`

A sheet of straight lines over a sheet whose lines are lifted by two hills. Drag a hill.

```edn [field-box id="moire_hill" role="properties"]
{"id" "moire_hill" "index" 9 "name" "hill" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "hill" "_tombstone" false "frame" #afield/rect [840.0 1060.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "moire_hill_code_.kt" "lines" 83 "characters" 2832 "sha256" "994f34a60ff6ab8587970bccc75c140ce43c760afe73e3ef4d43bebf60812994"}]}
```

```kotlin [field-property box="moire_hill" name="code" path="moire_hill_code_.kt"]
// A sheet of straight lines over a sheet whose lines are lifted by two hills. Drag a hill.
val pitch = 9.0
val hills = ["first" to vec(200, 200), "second" to vec(380, 300)].toMap().toMutableMap()
var height = 5.0
var straight = true

fun sheet(area: Rect, tint: Vec4) = fline {
    rect(area)
    filled = true
    color = tint
}
val ink = vec(0.09, 0.10, 0.16, 1.0)
val page = sheet(Rect(10.0, 10.0, 540.0, 460.0), vec(0.97, 0.95, 0.90, 1.0))
val printed = sheet(Rect(20.0, 24.0, 520.0, 430.0), ink)

// How high the ground is, counted in lines.
fun ground(p: Vec2) =
    height * exp(-(p - hills["first"]!!).lengthSquared() / 7000.0) +
        0.7 * height * exp(-(p - hills["second"]!!).lengthSquared() / 4200.0)

fun level(count: Int, slid: Double = 0.0) = fline {
    for (k in 0 until count) rect(20.0, 24 + pitch * (k + slid), 520.0, pitch / 2)
    filled = true
    color = ink
}

// A line is moved up the page by as many lines as the ground is high.
fun bent() =
    level(58)
        .through { p -> vec(p.x, p.y - pitch * ground(p)) }
        .byIntersectionWith(printed)
        .apply {
            filled = true
            color = ink
        }

var lifted = bent()
controlGroup {
    slider("height", 0.0, 8.0, step = 0.1, initialValue = height) {
        height = it
        lifted = bent()
    }
    checkbox("straight sheet", initialValue = true) { straight = it }
}

// Where the top of a hill is seen: a line there has been moved up the page.
fun top(p: Vec2) = vec(p.x, p.y - pitch * ground(p))

var grab = vec(0, 0)
fun drag(e: LinesDragEvent) {
    val name = e.handle ?: return
    if (e.phase == LinesDragEvent.Phase.START) grab = hills[name]!! - vec(e.x, e.y)
    val p = vec(e.x, e.y) + grab
    hills[name] = vec(p.x.d.coerceIn(60.0, 500.0), p.y.d.coerceIn(112.0, 440.0))
    lifted = bent()
}

val began = AnimationClock.nowSeconds()
loop {
    val tops = fline {
        for (p in hills.values.map(::top)) circle(p.x, p.y, 9)
        filled = true
        color = vec(0.98, 0.50, 0.20, 1.0)
    }
    // The straight sheet slides up by one line every two seconds, so each contour climbs to the next.
    val over: List<FLine> = if (straight) [level(47, 1 - (AnimationClock.nowSeconds() - began) / 2 % 1.0)] else []
    lines(
        [page, lifted] + over + tops,
        channel = "hills",
        w = 560.0,
        h = 480.0,
        framing = LinesFraming.fixed(0.0, 0.0, 560.0, 480.0),
        sizePanel = true,
        handles = hills.map { (name, p) -> LinesHandle.xy(name, top(p).x.d, top(p).y.d, radius = 20.0) },
        onDrag = ::drag,
    )
    markdown(
        "count",
        if (straight) "The big hill is **${height.f1} lines** high. Count the rings from its foot to its top."
        else "The bent sheet alone. Where are the tops, and how high are they?",
    )
    delay(16)
}
```

## 11. giant

<!-- field-box id="moire_giant" index="10" -->

### Narrative

From `code`

A page covered in copies of one tiny drawing, under a sheet of tiny lenses or of pinholes. Draw your own in the
square.

```edn [field-box id="moire_giant" role="properties"]
{"id" "moire_giant" "index" 10 "name" "giant" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "giant" "_tombstone" false "frame" #afield/rect [1600.0 1060.0 440.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "moire_giant_code_.kt" "lines" 155 "characters" 5543 "sha256" "75d84d3a575f8ad6e80415746dc1e7bc0deb3415beac292510a4207107282a35"}]}
```

```kotlin [field-property box="moire_giant" name="code" path="moire_giant_code_.kt"]
// A page covered in copies of one tiny drawing, under a sheet of tiny lenses or of pinholes. Draw your own in the
// square.
import afield.graphics.nile.fillRule

val cell = 9.0 // from one tiny drawing to the next
val ratio = 0.97 // that, as a share of the distance from one lens to the next
val view = Rect(190.0, 10.0, 440.0, 420.0)
val stamp = Rect(10.0, 10.0, 160.0, 160.0)
val middle = vec(view.cx, view.cy)
val dark = vec(0.02, 0.03, 0.07, 1.0)
val unlit = vec(0.09, 0.11, 0.17, 1.0)
val glow = vec(1.0, 0.88, 0.45, 1.0)

fun filled(tint: Vec4, draw: FLine.() -> Unit) = fline {
    draw()
    filled = true
    fillRule = FLineFillRule.EVEN_ODD
    color = tint
}

// The drawing, in a square one unit across with 0, 0 in the middle. A loop inside another one is a hole.
val fish = filled(glow) {
    val outline = [-46, 0, -25, -26, 2, -28, 20, -7, 44, -30, 44, 30, 20, 7, 2, 28, -25, 26]
    for ((x, y) in outline.chunked(2)) lineTo(x / 100.0, y / 100.0)
    close()
    circle(-0.2, -0.07, 0.07, segments = 6)
}
var drawing = fish

// Every copy, all in one line.
fun copies() = filled(glow) {
    for (j in -23..23) for (i in -24..24) nodes.addAll((drawing * (0.9 * cell) + middle + vec(i, j) * cell).nodes)
}

// How much ink a lens finds at each place in the drawing. It gathers light from a small spot, not a point.
fun inked() =
    Img.generate(45, 45) { x, y -> if (drawing.contains2D(vec(x - 22, y - 22) / 45.0)) 1f else 0f }.gaussianBlur(1.2)

var page = copies()
var ink = inked()
var turn = 0.0
var pushed = vec(0, 0)
var covered = true
var lenses = true
var touched = false

// Where the sheet has a lens or a pinhole: a square grid, a little wider than the drawings' own.
fun places() = buildList {
    val u = vec(cos(turn * PI / 180), sin(turn * PI / 180)) * (cell / ratio)
    for (j in -36..36) for (i in -36..36) {
        val at = middle + pushed + u * i + vec(-u.y, u.x) * j
        if (abs(at.x - middle.x) < view.w / 2 - 5 && abs(at.y - middle.y) < view.h / 2 - 5) add(at)
    }
}

// Each lens shows, all over, the one spot of the page that is under its middle.
fun lensed(): List<FLine> {
    val shades = 5 { k -> filled(unlit * (1 - k / 4.0) + glow * (k / 4.0)) {} }
    for (at in places()) {
        fun across(d: Float) = (d / cell).let { (it - it.roundToInt()) / 0.9 * 45 + 22 }
        val light = ink.sampleBilinear(across(at.x - middle.x), across(at.y - middle.y), border = Border.ZERO)
        shades[(light * 4).roundToInt()].circle(at.x, at.y, 4.3, segments = 8)
    }
    return shades
}

// A dark sheet with a hole at every place.
fun pinholes() = filled(dark) {
    rect(view)
    for (at in places()) rect(at.x - 1.4, at.y - 1.4, 2.8, 2.8)
}

controlGroup {
    slider("turn", -8.0, 8.0, step = 0.05, initialValue = 0.0) {
        touched = true
        turn = it
    }
    checkbox("sheet", initialValue = true) { covered = it }
    checkbox("lenses", initialValue = true) { lenses = it }
    button("fish") { down -> if (down) show(fish) }
}

fun show(what: FLine) {
    drawing = what
    page = copies()
    ink = inked()
}

/*
drawing your own, and pushing the sheet.
In the square you draw. Over the page the giant follows your hand. For that the sheet moves by the difference between
your hand's step and the same step turned and stretched as the sheet is.
*/
val pen: MutableList<Vec2> = []
var last = vec(0, 0)
var penDown = false
fun drag(e: LinesDragEvent) {
    val at = vec(e.x, e.y)
    if (e.phase == LinesDragEvent.Phase.START) {
        penDown = e.x < 180
        last = at
    }
    if (penDown) {
        val p = (at - vec(stamp.cx, stamp.cy)) / stamp.w
        pen += vec(p.x.coerceIn(-0.48f, 0.48f), p.y.coerceIn(-0.48f, 0.48f))
    } else {
        touched = true
        val step = at - last
        val c = cos(turn * PI / 180) / ratio
        val s = sin(turn * PI / 180) / ratio
        pushed += step - vec(c * step.x - s * step.y, s * step.x + c * step.y)
        last = at
    }
    if (penDown && e.phase == LinesDragEvent.Phase.END) {
        // Your first loop replaces the fish. Later ones are added to it, or cut holes in it.
        val loop = polylineFrom(pen.toList(), closed = true).bySimplifying(0.02f)
        if (pen.size > 3)
            show(filled(glow) { nodes.addAll((if (drawing === fish) [] else drawing.nodes) + loop.nodes) })
        pen.clear()
    }
}

val square = fline {
    rect(stamp)
    color = vec(1, 1, 1, 0.4)
    thickness = 2.0
}
square.caption =
    LineCaption("draw a loop here", stamp.cx, stamp.bottom + 8.0, size = 18.0, anchor = "middle", color = glow)

val began = AnimationClock.nowSeconds()
loop {
    // Until you touch it, the sheet turns a few degrees each way.
    if (!touched) turn = 2.6 * sin((AnimationClock.nowSeconds() - began) * 0.55)
    val stroke = polylineFrom(pen.toList()) * stamp.w + vec(stamp.cx, stamp.cy)
    val seen = if (!covered) [page] else if (lenses) lensed() else [page, pinholes()]
    val yours = [square, drawing * stamp.w + vec(stamp.cx, stamp.cy), stroke]
    lines(
        [filled(dark) { rect(view) }] + seen + yours,
        channel = "giant",
        w = 640.0,
        h = 440.0,
        framing = LinesFraming.fixed(0.0, 0.0, 640.0, 440.0),
        sizePanel = true,
        onDrag = ::drag,
    )
    val a = turn * PI / 180
    val times = 1 / hypot(1 - ratio * cos(a), ratio * sin(a))
    markdown(
        "size",
        if (covered) "Turned by ${turn.f1}°: each tiny drawing, **${times.f0} times** as large."
        else "2303 tiny drawings.",
    )
    delay(30)
}
```

