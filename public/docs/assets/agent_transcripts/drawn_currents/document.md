# Field Document: drawn_currents

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 12 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. drawn on the canvas

<!-- field-box id="currents_layer" index="0" -->

```edn [field-box id="currents_layer" role="properties"]
{"id" "currents_layer" "index" 0 "name" "drawn on the canvas" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "drawn on the canvas" "_tombstone" false "frame" #afield/rect [60.0 1900.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "currents_layer_code_.kt" "lines" 29 "characters" 1027 "sha256" "0794059aeaab6a2460cc10875255a2fac101c4c6192fc8191f4a0406849a76b6"}]}
```

```kotlin [field-property box="currents_layer" name="code" path="currents_layer_code_.kt"]
import afield.geometry.marbling.*
import afield.simulation.flow.*

val inks = [hexColor("#16324f"), hexColor("#c8402f"), hexColor("#e9b63a"), hexColor("#f6efdf")]
val drops = marbling(720, 420, paper = hexColor("#f4ead2")) { sprinkle(200, radius = 18, colors = inks, seed = 5) }

// where to draw: a sheet on the canvas, to the right of the picture
val corner = vec(frame.x + 860, frame.y)

fun pour() {
    val flow =
        notation.strokes
            .map { stroke ->
                currentAlong(stroke.toFLine() - corner, speed = 110, width = 36)
            }
            .fold(Current([])) { all, one -> all + one }
    val ink = marbling(720, 420, paper = drops.paper) {
        steps += drops.steps
        add(flow.carry(2.5))
    }
    showPlane(ink.lines(), window = ink.sheet, width = 720, height = 420, padding = 0.0)
    print("${notation.strokes.size} strokes, $flow")
}
notation("sheet") {
    roughness = 0.0
    rect(corner.x, corner.y, 720, 420, label = "draw here")
}
notation.onStroke { pour() }
pour()
```

## 2. a disc, carried

<!-- field-box id="currents_carried" index="1" -->

```edn [field-box id="currents_carried" role="properties"]
{"id" "currents_carried" "index" 1 "name" "a disc, carried" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a disc, carried" "_tombstone" false "frame" #afield/rect [1060.0 1900.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "currents_carried_code_.kt" "lines" 29 "characters" 959 "sha256" "eddac76db5f88574d7b6269091ed78cf53677dc61eb65cb2221b106bf50a0e38"}]}
```

```kotlin [field-property box="currents_carried" name="code" path="currents_carried_code_.kt"]
import afield.simulation.flow.*

// a stream that goes round a corner, and an eddy waiting beyond it
val flow = currentAlong(
    fline {
        moveTo(60, 90)
        cubicTo(420, 40, 300, 330, 700, 250)
    },
    speed = 100,
    width = 60,
) + Eddy(520, 170, radius = 200, speed = -60)

val disc = fline { circle(130, 95, 46) }
val hues = [hexColor("#5b8fd6"), hexColor("#4fb3bf"), hexColor("#e9b63a"), hexColor("#dd7a35"), hexColor("#c8402f")]
val later =
    hues.indices.map { k ->
        flow.carry(k * 1.6)(disc).also {
            it.color = hues[k]
            it.filled = true
            it.stroked = false
        }
    }
val streams = flow.streamlines(Rect(0.0, 0.0, 760.0, 380.0), count = 26).onEach {
    it.color = vec(0.55, 0.68, 0.9, 0.45)
    it.thickness = 0.8
}
showPlane(streams + later, window = Rect(0.0, 0.0, 760.0, 380.0), width = 760, height = 380, padding = 0.0)

print("areas: " + later.joinToString { abs(it.area2D()).f1 })
```

## 3. renderer

<!-- field-box id="currents_renderer" index="2" -->

```edn [field-box id="currents_renderer" role="properties"]
{"id" "currents_renderer" "index" 2 "name" "renderer" "parents" ["root"] "children" ["currents_river"] "properties" {"children" #{#afield/box "currents_river"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [2060.0 1900.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "currents_renderer_code_.kt" "lines" 11 "characters" 293 "sha256" "c94814643af03c5fea575226931e126efc2d41ee0afeac8d9058b1f1622a5eee"}]}
```

```kotlin [field-property box="currents_renderer" name="code" path="currents_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
Options.profiling = false
once.renderer {
    window = Window("Drawn currents", initialDimensions = Rect(80.0, 80.0, 1200.0, 760.0))
    Renderer(window)
}
start(renderer::run)
```

## 4. river

<!-- field-box id="currents_river" index="3" -->

```edn [field-box id="currents_river" role="properties"]
{"id" "currents_river" "index" 3 "name" "river" "parents" ["root" "currents_renderer"] "children" ["currents_dust"] "properties" {"children" #{#afield/box "currents_dust"} "parents" #{#afield/box "root" #afield/box "currents_renderer"} "name" "river" "_tombstone" false "frame" #afield/rect [2060.0 2060.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "currents_river_code_.kt" "lines" 49 "characters" 1539 "sha256" "d97eadddb034c6ad9513ab8dced951aa70ff2ff5f33bb8921f762e7ede7a600a"}]}
```

```kotlin [field-property box="currents_river" name="code" path="currents_river_code_.kt"]
import afield.graphics.vulkan.util.WindowPointer
import afield.simulation.flow.*

val width = 80 // of a current, in window points
val speed = 170 // points a second

// two currents to begin with. Drag in the window to draw more
var strokes = [
    fline {
        moveTo(130, 620)
        cubicTo(120, 80, 560, 40, 610, 380)
        cubicTo(650, 700, 1030, 720, 1080, 170)
    },
    fline { circle(930, 480, 120) },
]
var pen = [vec(0, 0)]

// everything drawn, turned back at the edges of the window
val edge = fline { rect(4, 4, 1192, 752) }
fun flow() = strokes.map { currentAlong(it, speed, width) }.reduce { all, one -> all + one }.walledBy(edge)
prop(river) = flow()

// the shaders beneath read whatever `river` is now
currentHere("river") { river }

var drawing = false
WindowPointer(window, "river-pen") { p ->
    val here = vec(p.x, p.y)
    if (p.down && !drawing && p.inside) {
        drawing = true
        pen = [here]
    } else if (p.down && drawing && here.distance(pen.last()) > 12) {
        // the stroke so far is a current already, on top of the ones before it
        pen = pen + here
        if (pen.size == 3) strokes = strokes + polylineFrom(pen)
        if (pen.size > 3) strokes = strokes.dropLast(1) + polylineFrom(pen)
        if (pen.size > 2) river = flow()
    } else if (!p.down) drawing = false
}

controlGroup("river") {
    button("undo") { down ->
        if (down && strokes.size > 1) {
            strokes = strokes.dropLast(1)
            river = flow()
        }
    }
}
displayOpen("river")
```

## 5. what the flow is doing

<!-- field-box id="currents_lines" index="4" -->

```edn [field-box id="currents_lines" role="properties"]
{"id" "currents_lines" "index" 4 "name" "what the flow is doing" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "what the flow is doing" "_tombstone" false "frame" #afield/rect [1060.0 60.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "currents_lines_code_.kt" "lines" 38 "characters" 1244 "sha256" "c2ea6259d2c543fc224aca0fed2e50d77d573d75b37ed68da627932f1e5fcbbc"}]}
```

```kotlin [field-property box="currents_lines" name="code" path="currents_lines_code_.kt"]
import afield.simulation.flow.*

val river = fline {
    moveTo(60, 330)
    cubicTo(220, 20, 380, 60, 420, 240)
    cubicTo(450, 400, 620, 400, 700, 120)
}
val current = currentAlong(river, speed = 100, width = 44)
val sheet = Rect(0.0, 0.0, 760.0, 440.0)

val night = fline {
    rect(sheet)
    filled = true
    stroked = false
    color = hexColor("#0c1220")
}
// where the lines crowd together the flow is fast
val streams = current.streamlines(sheet, count = 40).onEach {
    it.color = vec(0.45, 0.62, 0.85, 0.7)
    it.thickness = 1.0
}
// and where a grain of dust would go in the next third of a second
val drifts =
    (0..18)
        .flatMap { i -> (0..11).map { j -> current.path(vec(20 + i * 40, j * 40), 0.33) } }
        .onEach {
            it.color = hexColor("#ffb35c")
            it.thickness = 2.4
        }
showPlane([night] + streams + drifts, window = sheet, width = 760, height = 440, padding = 0.0)

// how well it does what was asked, all along the line
val measured =
    (0..200).map { k ->
        val p = river.cursor().setD(river.length() * k / 200).position()
        current.velocity(vec(p.x, p.y)).length()
    }
print("asked for 100 along the line, and got ${measured.min().f1} to ${measured.max().f1}")
```

## 6. painted from her own painting

<!-- field-box id="currents_again" index="5" -->

```edn [field-box id="currents_again" role="properties"]
{"id" "currents_again" "index" 5 "name" "painted from her own painting" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "painted from her own painting" "_tombstone" false "frame" #afield/rect [3060.0 880.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "currents_again_code_.kt" "lines" 58 "characters" 2376 "sha256" "48b3373151e70c5f3073920bb472273d25fba8283318ac5d8600884cb7a796d5"}]}
```

```kotlin [field-property box="currents_again" name="code" path="currents_again_code_.kt"]
import afield.geometry.topology.vectorfield.*
import afield.media.image.*
import afield.simulation.flow.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg", 3).resize(272, 320)

// the flow that runs along the contours of a picture's brightness, with the light on one side
val gap = 12
val places = (0..320 step gap).flatMap { y -> (0..272 step gap).map { x -> Eddy(x, y, radius = 3.2 * gap, speed = 0) } }
fun contours(picture: Img): Current {
    val along = VectorFieldTopology.gradientOf(picture.luma().gaussianBlur(5.0), rotate = true)
    val wanted =
        (2 until 320 step 4).flatMap { y ->
            (2 until 272 step 4).flatMap { x ->
                flowTargets(vec(x, y), vec(along.get(x, y, 0), along.get(x, y, 1)) * 1000)
            }
        }
    return fitCurrent(places, wanted, ridge = 1e-3)
}

// a brush stroke from each of these points, going where the flow goes, in the colour it starts on
val random = kotlin.random.Random(2)
fun strokes(from: Img, flow: Current, count: Int, wide: Double, long: Double) = count { _ ->
    val p = vec(random.nextDouble() * 271, random.nextDouble() * 319)
    val speed = flow.velocity(p).length().d
    flow.path(p, long / max(speed, 2.0)).apply {
        color = vec(
            from.sampleBilinear(p.x.d, p.y.d, 0),
            from.sampleBilinear(p.x.d, p.y.d, 1),
            from.sampleBilinear(p.x.d, p.y.d, 2),
            1,
        )
        thickness = wide * 3
    }
}

// 1 paints from her every time; at 0 there is only the last painting to go by, and she melts
var remember = 1.0
controlGroup {
    slider("remember her", min = 0.0, max = 1.0, initialValue = remember) { remember = it }
}

// paint her, look at the painting, and paint her again along what you see
frames {
    var last = girl
    while (frame()) {
        val painting = runInterruptible(Dispatchers.Default) {
            val from = last.overlay(girl, opacity = remember)
            val flow = contours(last)
            from.drawFLines(strokes(from, flow, 5000, 2.5, 15.0) + strokes(from, flow, 9000, 0.6, 3.0), scale = 3.0)
        }
        showImg(painting, maxSide = 900)
        // back to her own size, or every painting would need more eddies than the one before
        last = painting.resize(272, 320)
    }
}
```

## 7. eddies that carry each other

<!-- field-box id="currents_pairs" index="6" -->

```edn [field-box id="currents_pairs" role="properties"]
{"id" "currents_pairs" "index" 6 "name" "eddies that carry each other" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "eddies that carry each other" "_tombstone" false "frame" #afield/rect [1060.0 880.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "currents_pairs_code_.kt" "lines" 37 "characters" 1279 "sha256" "756ac45ac5be3cb7e46c0ff035ece3e21796ef3c76dd389974f17277825507da"}]}
```

```kotlin [field-property box="currents_pairs" name="code" path="currents_pairs_code_.kt"]
import afield.geometry.marbling.*
import afield.simulation.flow.*

// two opposite pairs, one behind the other: the lower eddy of each turns clockwise and the upper one the other way
val pairs = Current(
    [150.0, 230.0].flatMap { x -> [Eddy(x, 175, radius = 170, speed = -70), Eddy(x, 265, radius = 170, speed = 70)] },
)
val drops = marbling(660, 440, paper = hexColor("#10182a")) {
    rings(190, 145, count = 8, radius = 78, colors = [hexColor("#f2b134"), hexColor("#10182a")])
    rings(190, 295, count = 8, radius = 78, colors = [hexColor("#4fb3bf"), hexColor("#10182a")])
}

val tick = 0.05
var now = pairs
val moves = mutableListOf<MarblingMap>()

loop {
    // carry the ink a little way, and then the eddies
    moves += now.carry(tick)
    now = now.adrift(tick)
    if (moves.size > 150) {
        moves.clear()
        now = pairs
    }
    val ink =
        marbling(660, 440, paper = drops.paper) {
            steps += drops.steps
            steps += moves
        }.lines(tolerance = 0.25)
    val middles = fline {
        now.eddies.forEach { circle(it.x, it.y, 4) }
        color = vec(1, 1, 1, 0.9)
        thickness = 1.5
    }
    showPlane(ink + middles, window = Rect(0.0, 0.0, 660.0, 440.0), width = 660, height = 440, padding = 0.0)
    delay(50)
}
```

## 8. a pond

<!-- field-box id="currents_pond" index="7" -->

```edn [field-box id="currents_pond" role="properties"]
{"id" "currents_pond" "index" 7 "name" "a pond" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a pond" "_tombstone" false "frame" #afield/rect [60.0 880.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "currents_pond_code_.kt" "lines" 45 "characters" 1448 "sha256" "7811a8009a8a65ada827f563eb2fc51175288941b11c07d3a5b42e534702dbbb"}]}
```

```kotlin [field-property box="currents_pond" name="code" path="currents_pond_code_.kt"]
import afield.geometry.marbling.*
import afield.graphics.nile.*
import afield.simulation.flow.*

val sheet = Rect(0.0, 0.0, 760.0, 460.0)
val bank = fline {
    moveTo(60, 230)
    cubicTo(40, 60, 250, 20, 370, 80)
    cubicTo(520, 0, 740, 70, 715, 240)
    cubicTo(700, 440, 500, 440, 400, 390)
    cubicTo(250, 460, 80, 420, 60, 230)
    close()
    circle(450, 235, 55) // an island
    color = hexColor("#20160e")
    thickness = 4.0
}
val stroke = fline {
    moveTo(170, 310)
    cubicTo(60, 150, 260, 90, 360, 160)
    cubicTo(420, 200, 560, 60, 610, 190)
    cubicTo(650, 300, 540, 370, 430, 335)
}
val free = currentAlong(stroke, speed = 100, width = 40)
val kept = free.walledBy(bank)
print("crossing the bank, at most: ${free.crossing(bank).f3} before, ${kept.crossing(bank).f3} after")

val inks = [hexColor("#1d6f8a"), hexColor("#0f3b57"), hexColor("#e9b63a"), hexColor("#dfeee8")]
val water = marbling(760, 460, paper = hexColor("#8ec5c1")) {
    sprinkle(240, radius = 17, colors = inks, seed = 8)
}
// everything outside the bank, and the island, as one shape with a hole in it
val land = fline {
    rect(sheet)
    filled = true
    stroked = false
    color = hexColor("#d9c9a3")
}
land += bank
land.fillRule = FillRule.EVEN_ODD

val ink = marbling(760, 460, paper = water.paper) {
    steps += water.steps
    add(kept.carry(5.0))
}
showPlane(ink.lines() + land + bank, window = sheet, width = 760, height = 460, padding = 0.0)
```

## 9. dust

<!-- field-box id="currents_dust" index="8" -->

```edn [field-box id="currents_dust" role="properties"]
{"id" "currents_dust" "index" 8 "name" "dust" "parents" ["root" "currents_river"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "currents_river"} "name" "dust" "_tombstone" false "frame" #afield/rect [2060.0 2420.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "currents_dust_code_.kt" "lines" 17 "characters" 508 "sha256" "6c20ada2ae2d0d830504af5537bd351d244cede1c774e90c7026556189e52274"} {"name" "compute" "language" "glsl" "path" "currents_dust_compute_.glsl" "lines" 33 "characters" 1079 "sha256" "a61e132fa0b792f4def8fb4846f82816952cd60c8456db2c086a7ecfc5a0189c"}]}
```

```kotlin [field-property box="currents_dust" name="code" path="currents_dust_code_.kt"]
var module = computeModuleHere {}

val sketch = ParticleSketch(module) {
    name = "dust"
    capacity = 65_536
    background = hexColor("#070a14")
    damping = 1.0
    trail = 0.86
    paintWithMouse = false // the pointer draws currents instead
}
showControls(sketch)

// an even scatter of dust: the flow never crowds it or thins it out
if (sketch.isEmpty) {
    val random = kotlin.random.Random(4)
    repeat(sketch.capacity) { sketch.paint(random.nextDouble() * 1200, random.nextDouble() * 760) }
}
```

```glsl [field-property box="currents_dust" name="compute" path="currents_dust_compute_.glsl"]
#version 450
#include "particles/sketch"
#include "currents/river"

void spawn(vec2 at) {
    p.pos = at;
    p.radius = 0.75;
}

void eachPair(Particle other, Pair pair) {
}

void update() {
    // the dust has no weight: its velocity is the flow's, taken half a step ahead
    p.vel = river_velocity(river_carry(p.pos, dt * 0.5));
    // a grain that slips past the edge starts again anywhere, so the scatter stays even
    if (any(lessThan(p.pos, vec2(0.0))) || any(greaterThan(p.pos, world.size))) {
        p.pos = vec2(random(), random()) * world.size;
        p.vel = vec2(0.0);
    }

    // coloured by which way it is spinning, and brighter where it is fast
    float spin = river_vorticity(p.pos) / 12.0;
    float fast = clamp(length(p.vel) / 170.0, 0.0, 1.0);
    vec3 still = vec3(0.20, 0.27, 0.42);
    vec3 warm = vec3(1.00, 0.62, 0.20);
    vec3 cool = vec3(0.25, 0.80, 0.90);
    vec3 moving = mix(cool, warm, smoothstep(-0.5, 0.5, spin));
    p.color = vec4(mix(still, moving + 0.25 * fast, smoothstep(0.02, 0.5, fast)), 0.16 + 0.6 * fast);
}

void draw() {
}
```

## 10. a painting from its own currents

<!-- field-box id="currents_portrait" index="9" -->

```edn [field-box id="currents_portrait" role="properties"]
{"id" "currents_portrait" "index" 9 "name" "a painting from its own currents" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a painting from its own currents" "_tombstone" false "frame" #afield/rect [2060.0 880.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "currents_portrait_code_.kt" "lines" 45 "characters" 1925 "sha256" "a6c19ffac5d050f3f9aa972a7f005a9f5bcd6cf27344ece5a00d6b4fec9ec226"}]}
```

```kotlin [field-property box="currents_portrait" name="code" path="currents_portrait_code_.kt"]
import afield.geometry.topology.vectorfield.*
import afield.media.image.*
import afield.simulation.flow.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

val girl = imgFromFile("public/docs/assets/holder_dither/vermeer_face.jpg", 3).resize(272, 320)

// the flow that runs along the contours of her brightness, with the light on one side
val shade = girl.luma().gaussianBlur(5.0)
val along = VectorFieldTopology.gradientOf(shade, rotate = true)

val gap = 12
val places = (0..320 step gap).flatMap { y -> (0..272 step gap).map { x -> Eddy(x, y, radius = 3.2 * gap, speed = 0) } }
val wanted =
    (2 until 320 step 4).flatMap { y ->
        (2 until 272 step 4).flatMap { x -> flowTargets(vec(x, y), vec(along.get(x, y, 0), along.get(x, y, 1)) * 1000) }
    }
val flow = fitCurrent(places, wanted, ridge = 1e-3)
print("$flow, fastest ${flow.eddies.maxOf { abs(it.speed) }.f1}")

// a brush stroke from each of these points, going where the flow goes, in the colour it starts on
val random = kotlin.random.Random(2)
fun strokes(count: Int, wide: Double, long: Double) = count { _ ->
    val p = vec(random.nextDouble() * 271, random.nextDouble() * 319)
    // the 8 keeps the strokes short enough to hold her likeness; take it out and the brush runs away with her
    val speed = flow.velocity(p).length().d * 8
    flow.path(p, long / max(speed, 2.0)).apply {
        color = vec(
            girl.sampleBilinear(p.x.d, p.y.d, 0),
            girl.sampleBilinear(p.x.d, p.y.d, 1),
            girl.sampleBilinear(p.x.d, p.y.d, 2),
            1,
        )
        thickness = wide * 4
    }
}

// painted over the picture itself, broad strokes first, while Field gets on with everything else
go {
    val painting = runInterruptible(Dispatchers.Default) {
        girl.drawFLines(strokes(5000, 4.5, 26.0) + strokes(9000, 1.6, 15.0), scale = 4.0)
    }
    showImg(painting, maxSide = 900)
}
```

## 11. currents_by_hand

<!-- field-box id="currents_by_hand" index="10" -->

```edn [field-box id="currents_by_hand" role="properties"]
{"id" "currents_by_hand" "index" 10 "name" "currents_by_hand" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "currents_by_hand" "_tombstone" false "frame" #afield/rect [2060.0 60.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "currents_by_hand_code_.kt" "lines" 92 "characters" 3144 "sha256" "c6015d8cc86df416b9d6e7b4138886bc7eb7973c2d2189e103dd0a47185b8ff6"}]}
```

```kotlin [field-property box="currents_by_hand" name="code" path="currents_by_hand_code_.kt"]
import afield.geometry.marbling.*
import afield.simulation.flow.*

val sheet = Rect(0.0, 0.0, 640.0, 420.0)
val inks = [hexColor("#16324f"), hexColor("#c8402f"), hexColor("#e9b63a"), hexColor("#f6efdf")]
val drops = marbling(640, 420, paper = hexColor("#f4ead2")) { sprinkle(130, radius = 21, colors = inks, seed = 3) }

val eddies = [Eddy(190, 200, radius = 170, speed = 90), Eddy(400, 230, radius = 150, speed = -80)].toMutableList()
val drawn = mutableListOf<Current>()
var seconds = 2.0
var pen = [vec(0, 0)]

fun current() = drawn.fold(Current(eddies)) { all, one -> all + one }

fun draw(extra: Current? = null, rough: Boolean = false) {
    val now = if (extra == null) current() else current() + extra
    val ink =
        marbling(640, 420, paper = drops.paper) {
            steps += drops.steps
            add(now.carry(seconds))
        }.lines(tolerance = if (rough) 0.5 else 0.12)

    val marks = eddies.map { e ->
        fline {
            circle(e.x, e.y, e.radius)
            circle(e.x, e.y, 4)
            // the velocity where this eddy is fastest: pull its tip to change it
            moveTo(e.x + e.radius * Eddy.FASTEST, e.y)
            lineTo(e.x + e.radius * Eddy.FASTEST, e.y + e.speed)
            circle(e.x + e.radius * Eddy.FASTEST, e.y + e.speed, 5)
            color = vec(0, 0, 0, 0.75)
            thickness = 1.5
        }
    }
    val handles =
        eddies.indices.flatMap { k ->
            val e = eddies[k]
            [
                LinesHandle.xy("middle $k", e.x, e.y, priority = 2, radius = 14.0),
                LinesHandle.xy("speed $k", e.x + e.radius * Eddy.FASTEST, e.y + e.speed, priority = 3, radius = 14.0),
                LinesHandle.xy("edge $k", e.x - e.radius, e.y, priority = 1, radius = 14.0),
            ]
        }
    lines(
        ink + marks,
        channel = "pool",
        w = sheet.w,
        h = sheet.h,
        sizePanel = true,
        framing = LinesFraming.Fixed(0.0, 0.0, sheet.w, sheet.h),
        handles = handles,
        onDrag = ::touch,
    )
}

fun touch(e: LinesDragEvent) {
    val here = vec(e.x, e.y)
    val done = e.phase == LinesDragEvent.Phase.END
    val k = e.handle?.substringAfter(' ')?.toInt()
    if (k != null) {
        val old = eddies[k]
        eddies[k] = when (e.handle!!.substringBefore(' ')) {
            "middle" -> old.at(here)
            "speed" -> old.copy(speed = here.y - old.y)
            else -> old.copy(radius = max(20.0, here.distance(old.center).d))
        }
        draw(rough = !done)
        return
    }
    // anywhere else, draw a current
    pen = if (e.phase == LinesDragEvent.Phase.START) [here] else pen + here
    if (pen.size < 3) return
    val stroke = currentAlong(polylineFrom(pen), speed = 110, width = 36)
    if (done) drawn += stroke
    draw(if (done) null else stroke, rough = !done)
}

controlGroup("time") {
    slider("seconds", min = 0.0, max = 6.0, initialValue = seconds) {
        seconds = it
        draw()
    }
    button("clear") { down ->
        if (down) {
            drawn.clear()
            draw()
        }
    }
}
draw()
displayOpen("time")
displayOpen("pool")
```

## 12. a line becomes a current

<!-- field-box id="currents_ink" index="11" -->

```edn [field-box id="currents_ink" role="properties"]
{"id" "currents_ink" "index" 11 "name" "a line becomes a current" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a line becomes a current" "_tombstone" false "frame" #afield/rect [60.0 60.0 240.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "currents_ink_code_.kt" "lines" 16 "characters" 581 "sha256" "a587c69e9d05fbc8786138fdc59d97a75ccef7bf36995c3af001d64eb2caa8a0"}]}
```

```kotlin [field-property box="currents_ink" name="code" path="currents_ink_code_.kt"]
import afield.geometry.marbling.*
import afield.simulation.flow.*

val river = fline {
    moveTo(60, 330)
    cubicTo(220, 20, 380, 60, 420, 240)
    cubicTo(450, 400, 620, 400, 700, 120)
}
val current = currentAlong(river, speed = 100, width = 44)

val inks = [hexColor("#16324f"), hexColor("#c8402f"), hexColor("#e9b63a"), hexColor("#f6efdf")]
val bath = marbling(760, 440, paper = hexColor("#f4ead2")) {
    sprinkle(260, radius = 17, colors = inks, seed = 3)
    add(current.carry(2.5))
}
showPlane(bath.lines(), window = bath.sheet, width = 760, height = 440, padding = 0.0)
```

