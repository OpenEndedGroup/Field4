# Field Document: light_a_drawing

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. window

<!-- field-box id="light_renderer" index="0" -->

```edn [field-box id="light_renderer" role="properties"]
{"id" "light_renderer" "index" 0 "name" "window" "parents" ["root"] "children" ["light_light"] "properties" {"children" #{#afield/box "light_light"} "parents" #{#afield/box "root"} "name" "window" "_tombstone" false "frame" #afield/rect [40.0 40.0 260.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "light_renderer_code_.kt" "lines" 13 "characters" 448 "sha256" "92ed9264e7d5df63ae29963128395f6623fdc5cdb97d07d59564540120f1977c"}]}
```

```kotlin [field-property box="light_renderer" name="code" path="light_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)
Options.enableHDR = false
Options.profiling = false
// once: re-running this box keeps the window and renderer it already has
once.renderer {
    window = Window("Light a drawing", initialDimensions = Rect(80.0, 80.0, 900.0, 600.0))
    Renderer(window)
}
// the frame loop runs as this box's coroutine; stopping the box stops rendering
start(renderer::run)
```

## 2. light

<!-- field-box id="light_light" index="1" -->

### Narrative

From `code`

The light. Every box beneath this one can draw into it with light.draw { } and
ask it how bright a place is with light.at(x, y).

```edn [field-box id="light_light" role="properties"]
{"id" "light_light" "index" 1 "name" "light" "parents" ["root" "light_renderer"] "children" ["light_house" "light_layer"] "properties" {"children" #{#afield/box "light_house" #afield/box "light_layer"} "parents" #{#afield/box "root" #afield/box "light_renderer"} "name" "light" "_tombstone" false "frame" #afield/rect [40.0 200.0 260.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "light_light_code_.kt" "lines" 21 "characters" 983 "sha256" "1f7239bb65d0220d6b4e215c3b007a0ad5dddf638aa50d6bae13cca399895150"}]}
```

```kotlin [field-property box="light_light" name="code" path="light_light_code_.kt"]
/*
The light. Every box beneath this one can draw into it with light.draw { } and
ask it how bright a place is with light.at(x, y).
*/
import afield.graphics.lighting.LitDrawing

prop<LitDrawing>(light)
light = LitDrawing(900, 600)
light.scene.paper = vec(0.46, 0.43, 0.4)
light.installInto()

controlGroup {
    slider("exposure", min = 0.2, max = 4.0, step = 0.05, initialValue = light.exposure) { light.exposure = it }
    slider("bounces", min = 0.0, max = 3.0, step = 1.0, initialValue = 0.0) { light.bounces = it.toInt() }
    // each frame looks in directions between the others': at 1 the light breaks into streaks
    slider("frames averaged", min = 1.0, max = 8.0, step = 1.0, initialValue = light.frames.toDouble()) {
        light.frames = it.toInt()
    }
    // the other way to hide streaks: blur neighbouring directions together, and shadows with them
    slider("softness", min = 0.0, max = 3.0, step = 0.05, initialValue = light.softness) { light.softness = it }
}
```

## 3. light the drawing layer

<!-- field-box id="light_layer" index="2" -->

### Narrative

From `code`

Stop the house and run this one, then press Alt+D and draw around the tree. Black and
grey marks are walls, coloured ones are lamps, and coloured ones with their opacity
turned down are glass.

```edn [field-box id="light_layer" role="properties"]
{"id" "light_layer" "index" 2 "name" "light the drawing layer" "parents" ["root" "light_light"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "light_light"} "name" "light the drawing layer" "_tombstone" false "frame" #afield/rect [640.0 320.0 260.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "light_layer_code_.kt" "lines" 31 "characters" 1393 "sha256" "a20d3dcd79cbb44a517a727028a1fc552ca54fc821bd3dd021e51d0bfe5c3da3"}]}
```

```kotlin [field-property box="light_layer" name="code" path="light_layer_code_.kt"]
/*
Stop the house and run this one, then press Alt+D and draw around the tree. Black and
grey marks are walls, coloured ones are lamps, and coloured ones with their opacity
turned down are glass.
*/
import afield.ui.notation.NotationBuilder

val sheet = Rect(1240.0, 40.0, 900.0, 600.0)

// something to start from: a tree under a moon, with a lantern in its branches
fun NotationBuilder.branch(at: Vec2, angle: Double, length: Double, depth: Int) {
    val end = vec(at.x + cos(angle) * length, at.y + sin(angle) * length)
    val bend = vec((at.x + end.x) / 2 + length * 0.06 * sin(depth * 2.0), (at.y + end.y) / 2)
    strokeWidth = [2.0, 2.0, 2.5, 3.5, 6.0][depth]
    stroke([at, bend, end])
    if (depth == 0) return
    branch(end, angle - 0.45 - 0.05 * depth, length * 0.74, depth - 1)
    branch(end, angle + 0.38 + 0.04 * depth, length * 0.7, depth - 1)
}
notation {
    branch(vec(1630, 600), -1.62, 140.0, 4)
    strokeWidth = 3.0
    line([vec(1270, 604), vec(2110, 604)])
    ellipse(1970, 90, 70, 70, stroke = "#ffd8a8", fill = "#ffd8a8")
    ellipse(1570, 470, 18, 24, stroke = "#ff6b6b", fill = "#ff6b6b")
    rect(1780, 330, 14, 200, stroke = "#4dabf7", fill = "#4dabf7", opacity = 40)
}

// a little light from the sky, so that a shadow is not black
light.scene.ambient = vec(0.09, 0.13, 0.26)
loop { light.draw { marks(notation.marks, brightness = 14, within = sheet) } }
```

## 4. a dark house

<!-- field-box id="light_house" index="3" -->

### Narrative

From `code`

A house with the lights off. Drag the lamp; drag anywhere else to draw.
Moths fly toward the light and beetles away from it, and all they know is what
light.at() says where they are.

```edn [field-box id="light_house" role="properties"]
{"id" "light_house" "index" 3 "name" "a dark house" "parents" ["root" "light_light"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "light_light"} "name" "a dark house" "_tombstone" false "frame" #afield/rect [640.0 40.0 260.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "light_house_code_.kt" "lines" 150 "characters" 5132 "sha256" "eb4b3172a78cea655fc6d080e1dbbf7cf2c59891cdac364d1d87b858e312eb06"}]}
```

```kotlin [field-property box="light_house" name="code" path="light_house_code_.kt"]
/*
A house with the lights off. Drag the lamp; drag anywhere else to draw.
Moths fly toward the light and beetles away from it, and all they know is what
light.at() says where they are.
*/
fun line(vararg xy: Number) =
    FLine().also { f ->
        xy.toList().chunked(2).forEachIndexed { i, (x, y) -> if (i == 0) f.moveTo(x, y) else f.lineTo(x, y) }
    }

val house = [
    line(40, 40, 860, 40, 860, 560, 40, 560, 40, 40),
    line(330, 40, 330, 215),
    line(330, 330, 330, 560),
    line(330, 330, 500, 330),
    line(610, 330, 860, 330),
    line(600, 430, 600, 560),
    line(120, 420, 220, 420),
    line(700, 120, 700, 125),
    line(760, 220, 760, 225),
]
val moonlit = vec(0.25, 0.42, 1.0)
val red = vec(1.0, 0.12, 0.08)
val amber = vec(1.0, 0.55, 0.06)
val green = vec(0.1, 0.8, 0.25)
val blue = vec(0.1, 0.3, 1.0)
val glass = mutableListOf(
    line(560, 60, 560, 110) to red,
    line(560, 114, 560, 164) to amber,
    line(560, 168, 560, 218) to green,
    line(560, 222, 560, 272) to blue,
)
val drawnWalls = mutableListOf<FLine>()

// no light from outside; the drawing layer's box, if it ran first, left its night sky on
light.scene.ambient = vec(0.0, 0.0, 0.0)

// --- the hand: hold the lamp, or draw
var bulb = vec(180, 160)
var touched = false
var holding = false
var pen: FLine? = null
var drawGlass = false
controlGroup {
    checkbox("draw coloured glass", false) { drawGlass = it }
    button("clear what I drew") {
        drawnWalls.clear()
        while (glass.size > 4) glass.removeLast()
    }
}

var wasDown = false
fun hand(at: Vec2, down: Boolean) {
    if (down && !wasDown) {
        holding = (at - bulb).length() < 40
        touched = touched || holding
        if (!holding) {
            pen = FLine().moveTo(at.x, at.y).lineTo(at.x + 0.1, at.y)
            if (drawGlass) glass += pen!! to [red, amber, green, blue][glass.size % 4] else drawnWalls += pen!!
        }
    } else if (down) {
        if (holding) bulb = at else pen?.lineTo(at.x, at.y)
    }
    wasDown = down
}
light.onPointer(::hand)

// --- until someone takes the lamp, it walks through the house by itself
val walk = [
    vec(180, 160),
    vec(250, 270),
    vec(330, 272),
    vec(440, 180),
    vec(480, 120),
    vec(470, 240),
    vec(555, 330),
    vec(520, 450),
    vec(555, 380),
    vec(740, 385),
    vec(740, 470),
    vec(700, 385),
    vec(555, 340),
    vec(440, 270),
    vec(330, 272),
    vec(210, 280),
]
fun walked(t: Double): Vec2 {
    val i = t.toInt()
    val f = (t - i).let { it * it * (3 - 2 * it) }
    return walk[i % walk.size].lerp(walk[(i + 1) % walk.size], f.toFloat(), Vec2())
}

// --- the insects
val random = kotlin.random.Random(4)
class Insect(val moth: Boolean) {
    var at = vec(random.nextInt(70, 830), random.nextInt(70, 530))
    var heading = random.nextDouble(6.28)
    var speed = 0.0
    val phase = random.nextDouble(6.28)

    fun step(t: Double) {
        val here = light.at(at)
        // moths turn toward the light until it is too bright, beetles away from it
        val pull = if (moth) (if (here.level < 1.2) 1.0 else -1.6) else -1.0
        val wish = atan2(here.toward.y.toDouble() * pull, here.toward.x.toDouble() * pull)
        val sure = (here.toward.length() / (here.level + 0.01)).coerceIn(0.0, 1.0)
        val turn = sin(wish - heading) * sure
        heading += turn * (if (moth) 0.16 else 0.3) + random.nextDouble(-0.25, 0.25)
        val want = if (moth) 1.7 else (here.level * 14.0).coerceIn(0.0, 2.6)
        speed += (want - speed) * 0.1
        val next = vec(at.x + cos(heading) * speed, at.y + sin(heading) * speed)
        if (light.scene.isClear(next.x, next.y)) at = next else heading += 2.2 + random.nextDouble()
    }

    fun draw(t: Double) {
        val c = cos(heading)
        val s = sin(heading)
        fun p(x: Double, y: Double) = vec(at.x + x * c - y * s, at.y + x * s + y * c)
        if (moth) {
            val open = 6.0 + 3.0 * sin(t * 22 + phase)
            for (side in [-1.0, 1.0]) {
                val a = p(5.0, 0.0)
                val b = p(1.5, side * open * 1.4)
                val d = p(-6.0, side * open)
                val wing = line(a.x, a.y, b.x, b.y, d.x, d.y, a.x, a.y)
                wing.filled = true
                wing.stroked = false
                light.scene.filter(wing, vec(0.8, 0.3, 0.1), depth = 10)
            }
        } else {
            val a = p(3.0, 0.0)
            val b = p(-3.0, 0.0)
            light.scene.wall(line(a.x, a.y, b.x, b.y), thickness = 6, color = vec(0.2, 1.0, 0.5), glow = 0.2)
        }
    }
}
val insects = List(34) { Insect(moth = it < 20) }

val began = System.nanoTime()
loop {
    val t = (System.nanoTime() - began) / 1e9
    if (!touched) bulb = walked(t / 1.6)
    light.draw {
        for (w in house + drawnWalls) wall(w, thickness = 7, color = moonlit, glow = 0.08)
        for ((pane, color) in glass) filter(pane, color, thickness = 7)
        for (i in insects) i.step(t)
        for (i in insects) i.draw(t)
        lamp(bulb.x, bulb.y, radius = 9, color = vec(1.0, 0.74, 0.42), brightness = 48 + 4 * sin(t * 9) * sin(t * 5.3))
    }
}
```

