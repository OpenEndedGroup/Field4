# Field Document: closures_still_life

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 12 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. renderer

<!-- field-box id="closures_renderer" index="0" -->

```edn [field-box id="closures_renderer" role="properties"]
{"id" "closures_renderer" "index" 0 "name" "renderer" "parents" ["root"] "children" ["closures_garden" "closures_table"] "properties" {"children" #{#afield/box "closures_garden" #afield/box "closures_table"} "parents" #{#afield/box "root"} "name" "renderer" "_tombstone" false "frame" #afield/rect [40.0 40.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "closures_renderer_code_.kt" "lines" 13 "characters" 286 "sha256" "f14d4b2f17c7e685f41e847e627afdd7da54b81b137110e1ca5264ff0ee0ca51"}]}
```

```kotlin [field-property box="closures_renderer" name="code" path="closures_renderer_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false
Options.profiling = false

once.renderer {
    window = Window("Field", initialDimensions = Rect(80.0, 80.0, 1200.0, 750.0))
    Renderer(window)
}
start(renderer::run)
```

## 2. the painting: a list of closures

<!-- field-box id="closures_garden" index="1" -->

### Narrative

From `code` tags: `#include`

The painting on the wall. This box holds an empty scene; the boxes beneath it draw into it, and
the shader in "room" includes it with #include "closures/garden".

```edn [field-box id="closures_garden" role="properties"]
{"id" "closures_garden" "index" 1 "name" "the painting: a list of closures" "parents" ["root" "closures_renderer"] "children" ["closures_dahlia" "closures_heart" "closures_leaves" "closures_room" "closures_record"] "properties" {"children" #{#afield/box "closures_dahlia" #afield/box "closures_heart" #afield/box "closures_leaves" #afield/box "closures_room" #afield/box "closures_record"} "parents" #{#afield/box "root" #afield/box "closures_renderer"} "name" "the painting: a list of closures" "_tombstone" false "frame" #afield/rect [400.0 40.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "closures_garden_code_.kt" "lines" 8 "characters" 262 "sha256" "7696f6df968895a05a7f4e12f6abc9f134e07c0136404f9ef36842ee943ba5df"}]}
```

```kotlin [field-property box="closures_garden" name="code" path="closures_garden_code_.kt"]
/*
The painting on the wall. This box holds an empty scene; the boxes beneath it draw into it, and
the shader in "room" includes it with #include "closures/garden".
*/
import afield.graphics.closures.*

prop<Closures2D>(garden)
garden = closures2DHere("garden")
```

## 3. leaves

<!-- field-box id="closures_leaves" index="2" -->

### Narrative

From `code`

Leaves behind the flower: long petals of our own, with veins.

```edn [field-box id="closures_leaves" role="properties"]
{"id" "closures_leaves" "index" 2 "name" "leaves" "parents" ["root" "closures_garden"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "closures_garden"} "name" "leaves" "_tombstone" false "frame" #afield/rect [400.0 520.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "closures_leaves_code_.kt" "lines" 26 "characters" 1103 "sha256" "8a40a36266e9ff2c012a8d75dd4eeec6c7ff0a93593f9c2735936261c97ea6b9"}]}
```

```kotlin [field-property box="closures_leaves" name="code" path="closures_leaves_code_.kt"]
/* Leaves behind the flower: long petals of our own, with veins. */
import afield.graphics.closures.*

fun leaf(angle: Double, length: Double, width: Double): (GVec2) -> GFloat = { p ->
    val q = rotate(p, -angle)
    val along = saturate(q.x / length)
    // half as wide as sin(pi t) says, narrowing to a point; 0.7 keeps the distance an underestimate
    (abs(q.y) - sin(along * PI) * (width / 2)) * 0.7 + max(q.x - length, 0) + max(-q.x, 0)
}

fun veined(angle: Double, colour: Vec3): (GVec2) -> GVec3 = { p ->
    val q = rotate(p, -angle)
    val veins = smoothstep(0.35, 0.5, abs(fract((q.x - abs(q.y) * 1.2) * 14) - 0.5))
    val spine = exp(-abs(q.y) * 160)
    colour * (0.75 + 0.35 * veins + 0.9 * spine)
}

drawInto(garden, order = 0) {
    val seconds = renderer.frameCounter / 60.0
    for (i in 0 until 9) {
        val angle = i * 2 * PI / 9 + 0.2 + 0.03 * sin(seconds + i)
        val length = 0.86 + 0.07 * sin(i * 2.4)
        val green = vec(0.02, 0.13 + 0.04 * (i % 3), 0.07)
        draw(leaf(angle, length, 0.26), veined(angle, green), within = ball(vec(0, 0), length))
    }
}
```

## 4. petals

<!-- field-box id="closures_dahlia" index="3" -->

### Narrative

From `code`

A dahlia. Every petal is the same closure with different numbers in it, so all of them share one
function in the shader. Change a number, or add petals, and run the box: nothing is recompiled.

```edn [field-box id="closures_dahlia" role="properties"]
{"id" "closures_dahlia" "index" 3 "name" "petals" "parents" ["root" "closures_garden"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "closures_garden"} "name" "petals" "_tombstone" false "frame" #afield/rect [400.0 200.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "closures_dahlia_code_.kt" "lines" 44 "characters" 1828 "sha256" "26c89da2b12804ea6f7f760e639f6d47333c6155567454e9a3c6097304c35c15"}]}
```

```kotlin [field-property box="closures_dahlia" name="code" path="closures_dahlia_code_.kt"]
/*
A dahlia. Every petal is the same closure with different numbers in it, so all of them share one
function in the shader. Change a number, or add petals, and run the box: nothing is recompiled.
*/
import afield.graphics.closures.*

// a petal from radius `from` to radius `to`, `width` across: what two overlapping discs have in common
fun petal(angle: Double, from: Double, to: Double, width: Double): (GVec2) -> GFloat {
    val half = (to - from) / 2
    val bulge = width / 2
    val radius = (half * half + bulge * bulge) / (2 * bulge)
    return { p ->
        val q = rotate(p, -angle) - vec((from + to) / 2, 0)
        max(length(q - vec(0, radius - bulge)), length(q + vec(0, radius - bulge))) - radius
    }
}

// from `base` near the middle to `tip`, darker along the crease
fun blush(angle: Double, from: Double, to: Double, base: Vec3, tip: Vec3): (GVec2) -> GVec3 = { p ->
    val q = rotate(p, -angle)
    val along = saturate((q.x - from) / (to - from))
    mix(base, tip, along * along) * (1 - 0.35 * exp(-abs(q.y) * 90))
}

val golden = PI * (3 - sqrt(5.0))
val deep = vec(0.20, 0.004, 0.05)
val rose = vec(0.88, 0.10, 0.20)
val cream = vec(1.0, 0.62, 0.42)

drawInto(garden, order = 1) {
    val seconds = renderer.frameCounter / 60.0
    val petals = 144
    // the outermost first, so each petal lies on the one behind it
    for (i in petals downTo 1) {
        val out = sqrt(i / petals.toDouble())
        val angle = i * golden + seconds * 0.03
        val breath = 1 + 0.05 * sin(seconds * 0.8 - out * 4)
        val from = 0.05 * out
        val to = (0.12 + 0.60 * out) * breath
        val shape = petal(angle, from, to, width = 0.05 + 0.13 * out)
        val tip = Vec3(cream).lerp(rose, out.toFloat())
        draw(shape, blush(angle, from, to, deep, tip), within = ball(vec(0, 0), to))
    }
}
```

## 5. the still life: a list of solids

<!-- field-box id="closures_table" index="4" -->

### Narrative

From `code`

The table. The same idea in three dimensions: closures of a point in space, or SolidSL solids, whose
numbers go into the buffer too. z is up and the table top is at z = 0.

```edn [field-box id="closures_table" role="properties"]
{"id" "closures_table" "index" 4 "name" "the still life: a list of solids" "parents" ["root" "closures_renderer"] "children" ["closures_cloth" "closures_fruit" "closures_pears" "closures_candle" "closures_room"] "properties" {"children" #{#afield/box "closures_cloth" #afield/box "closures_fruit" #afield/box "closures_pears" #afield/box "closures_candle" #afield/box "closures_room"} "parents" #{#afield/box "root" #afield/box "closures_renderer"} "name" "the still life: a list of solids" "_tombstone" false "frame" #afield/rect [820.0 40.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "closures_table_code_.kt" "lines" 9 "characters" 344 "sha256" "b911387b9500fc041b46dc3c1f63d768543ad5e6a5e8a4ba8ef4abafc46cd752"}]}
```

```kotlin [field-property box="closures_table" name="code" path="closures_table_code_.kt"]
/*
The table. The same idea in three dimensions: closures of a point in space, or SolidSL solids, whose
numbers go into the buffer too. z is up and the table top is at z = 0.
*/
import afield.graphics.closures.*

prop<Closures3D>(table)
// the garden's buffer has binding 56, and "room" reads both
table = closures3DHere("table", binding = 55)
```

## 6. bowl of fruit

<!-- field-box id="closures_fruit" index="5" -->

### Narrative

From `code`

A bowl of oranges. Each fruit is the same solid at another size and place.

```edn [field-box id="closures_fruit" role="properties"]
{"id" "closures_fruit" "index" 5 "name" "bowl of fruit" "parents" ["root" "closures_table"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "closures_table"} "name" "bowl of fruit" "_tombstone" false "frame" #afield/rect [820.0 360.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "closures_fruit_code_.kt" "lines" 23 "characters" 1059 "sha256" "fbc6b832c6103fe47e46f87e9a01cab52cd68233ff13080aa3e50355d8986550"}]}
```

```kotlin [field-property box="closures_fruit" name="code" path="closures_fruit_code_.kt"]
/* A bowl of oranges. Each fruit is the same solid at another size and place. */
import afield.graphics.closures.*
import afield.lang.solidsl.*

fun orange(x: Double, y: Double, z: Double, size: Double) =
    smoothDifference(sphere(size), sphere(size * 0.16).at(0, 0, size * 1.08), size * 0.12)
        .turned(20, 15 * x, 0)
        .at(x, y, z)

drawInto(table) {
    val bowl = sphere(0.62).shelled(0.025) - cuboid(2, 2, 1).at(0, 0, 0.55)
    val foot = cylinder(0.1, 0.24, 0.20)
    draw(bowl.at(0, 0.35, 0.68), { p -> mix(vec(0.02, 0.09, 0.16), vec(0.05, 0.32, 0.38), smoothstep(0.1, 0.75, p.z)) })
    draw(foot.at(0, 0.35, 0.05), flat(vec(0.02, 0.09, 0.16)))
    val places = [vec(-0.27, 0.22, 0.60), vec(0.25, 0.18, 0.62), vec(0.02, 0.58, 0.63), vec(-0.02, 0.28, 0.93)]
    places.forEachIndexed { i, at ->
        val skin = vec(0.95, 0.24 + 0.05 * (i % 3), 0.015)
        draw(
            orange(at.x.d, at.y.d, at.z.d, 0.24 + 0.01 * i),
            { p -> skin * (0.94 + 0.06 * sin(p.x * 83) * sin(p.y * 91) * sin(p.z * 87)) },
        )
    }
}
```

## 7. candle

<!-- field-box id="closures_candle" index="6" -->

### Narrative

From `code`

A twisted candle. The twist is a number in the buffer, so it can turn while you watch.

```edn [field-box id="closures_candle" role="properties"]
{"id" "closures_candle" "index" 6 "name" "candle" "parents" ["root" "closures_table"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "closures_table"} "name" "candle" "_tombstone" false "frame" #afield/rect [820.0 680.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "closures_candle_code_.kt" "lines" 21 "characters" 1169 "sha256" "3e6c7ef469bbd9988ccefda3815969a662dbb2a999daed32b8640557ae88f1a4"}]}
```

```kotlin [field-property box="closures_candle" name="code" path="closures_candle_code_.kt"]
/* A twisted candle. The twist is a number in the buffer, so it can turn while you watch. */
import afield.graphics.closures.*
import afield.lang.solidsl.*

drawInto(table) {
    val seconds = renderer.frameCounter / 60.0
    val here = vec(1.05, 0.15, 0)
    val twist = 260 + 80 * sin(seconds * 0.5)
    val stick = Profile.star(6, 0.13, 0.095).offset(0.012).extruded(1.05, twistDegrees = twist)
    draw(stick.at(here.x, here.y, 0.08), { p -> mix(vec(0.55, 0.03, 0.03), vec(0.85, 0.12, 0.06), p.z) })
    draw(cylinder(0.08, 0.30, 0.27).rounded(0.015).at(here.x, here.y, 0.055), flat(vec(0.50, 0.33, 0.09)))
    draw(cylinder(0.12, 0.008).at(here.x, here.y, 1.17), flat(vec(0.02, 0.02, 0.02)))
    // the flame leans and stretches; a colour above 1 is one the room's light cannot explain
    val sway = 0.012 * sin(seconds * 7) + 0.008 * sin(seconds * 11.3)
    val tall = 0.17 + 0.012 * sin(seconds * 9)
    val flame = smoothUnion(sphere(0.042), cone(tall, 0.036).at(0, 0, tall / 2), 0.03).turned(0, sway * 300, 0)
    draw(
        flame.at(here.x, here.y, 1.25),
        { p -> mix(vec(9.0, 5.0, 1.4), vec(6.0, 1.6, 0.2), smoothstep(1.24, 1.42, p.z)) },
    )
}
```

## 8. one closure, as a record

<!-- field-box id="closures_record" index="7" -->

### Narrative

From `code`

One closure, before and after: the lambda, the shape it traces to, and the numbers it captured.

```edn [field-box id="closures_record" role="properties"]
{"id" "closures_record" "index" 7 "name" "one closure, as a record" "parents" ["root" "closures_garden"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "closures_garden"} "name" "one closure, as a record" "_tombstone" false "frame" #afield/rect [1240.0 40.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "closures_record_code_.kt" "lines" 21 "characters" 582 "sha256" "accd59fc5cb4dc8c7ab196efbfeb32df40c9f0401d179a969ae8786a11c52d63"}]}
```

```kotlin [field-property box="closures_record" name="code" path="closures_record_code_.kt"]
/* One closure, before and after: the lambda, the shape it traces to, and the numbers it captured. */
import afield.graphics.closures.*

fun disc(centre: Vec2, radius: Double): (GVec2) -> GFloat = { p -> length(p - centre) - radius }

val a = recordOf(disc(vec(0.2, 0.1), 0.3))
val b = recordOf(disc(vec(-0.5, 0.4), 0.05))
check(a.shape == b.shape)

markdown(
    """
~~~glsl
${a.shape.trimIndent()}
~~~

| | k[0] | k[1] | k[2] |
| --- | --- | --- | --- |
| first disc | ${a.values.joinToString(" | ") { it.f2 }} |
| second disc | ${b.values.joinToString(" | ") { it.f2 }} |
""",
)
```

## 9. cloth

<!-- field-box id="closures_cloth" index="8" -->

### Narrative

From `code`

A striped cloth, and the picture's frame on the wall behind it.

```edn [field-box id="closures_cloth" role="properties"]
{"id" "closures_cloth" "index" 8 "name" "cloth" "parents" ["root" "closures_table"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "closures_table"} "name" "cloth" "_tombstone" false "frame" #afield/rect [820.0 200.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "closures_cloth_code_.kt" "lines" 17 "characters" 643 "sha256" "bc32c0e4e2322bbdcf3646cdf801d771e66a536db263f0286bc292c152da22c6"}]}
```

```kotlin [field-property box="closures_cloth" name="code" path="closures_cloth_code_.kt"]
/* A striped cloth, and the picture's frame on the wall behind it. */
import afield.graphics.closures.*
import afield.lang.solidsl.*

drawInto(table) {
    val linen = vec(0.66, 0.60, 0.50)
    val blue = vec(0.04, 0.10, 0.26)
    draw(
        { p -> p.z },
        { p ->
            val stripe = abs(fract(p.x * 1.6 + 0.25) - 0.5)
            mix(linen, blue, smoothstep(0.30, 0.31, stripe) * (1 - smoothstep(0.40, 0.41, stripe)))
        },
    )
    val frame = cuboid(2.3, 0.1, 2.3).rounded(0.02) - cuboid(2.0, 0.4, 2.0)
    draw(frame.at(0, 1.55, 2.1), { p -> vec(0.24, 0.12, 0.04) * (0.9 + 0.1 * sin(p.x * 21 + 4 * sin(p.z * 5))) })
}
```

## 10. pears

<!-- field-box id="closures_pears" index="9" -->

### Narrative

From `code`

Two pears. `lean` and `belly` are captured numbers: edit one and run the box.

```edn [field-box id="closures_pears" role="properties"]
{"id" "closures_pears" "index" 9 "name" "pears" "parents" ["root" "closures_table"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "closures_table"} "name" "pears" "_tombstone" false "frame" #afield/rect [820.0 520.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "closures_pears_code_.kt" "lines" 29 "characters" 1253 "sha256" "89bbf7b0131350e2048d081d32fc45d49b3e5d983400778b011219d620f60802"}]}
```

```kotlin [field-property box="closures_pears" name="code" path="closures_pears_code_.kt"]
/* Two pears. `lean` and `belly` are captured numbers: edit one and run the box. */
import afield.graphics.closures.*
import afield.lang.solidsl.*

fun pear(belly: Double, neck: Double, lean: Double, turn: Double, at: Vec3): SolidExpr {
    val body = smoothUnion(sphere(belly), sphere(neck).at(0, 0, belly * 1.35), belly * 0.7)
    val stem = cylinder(0.2, 0.012, 0.018).turned(0, 14, 0).at(0.01, 0, belly * 1.35 + neck + 0.06)
    return (body + stem).turned(0, lean, turn).at(at)
}

// green, blushing on the side that faces `sun`
fun ripe(green: Vec3, blushed: Vec3, middle: Vec3, sun: Vec3): (GVec3) -> GVec3 = { p ->
    val speckle = 0.93 + 0.07 * sin(p.x * 97) * sin(p.y * 113) * sin(p.z * 89)
    mix(green, blushed, smoothstep(-0.05, 0.3, dot(p - middle, sun))) * speckle
}

drawInto(table) {
    val rock = 3 * sin(renderer.frameCounter / 50.0)
    val standing = vec(-1.12, 0.1, 0.29)
    draw(
        pear(0.29, 0.14, 8 + rock, 20.0, standing),
        ripe(vec(0.42, 0.45, 0.05), vec(0.60, 0.16, 0.04), standing, vec(0.6, -0.6, 0.2)),
    )
    val lying = vec(-0.66, -0.42, 0.25)
    draw(
        pear(0.25, 0.12, 74 + rock, -35.0, lying),
        ripe(vec(0.36, 0.42, 0.04), vec(0.62, 0.30, 0.03), lying, vec(0.5, -0.5, 0.5)),
    )
}
```

## 11. room: the shader that draws both

<!-- field-box id="closures_room" index="10" -->

### Narrative

From `code`

The shader that draws the room. It includes both scenes and calls their closures: open its fragment
property. The lines printed below say how many times it has been compiled, and how many frames of numbers
have gone to the GPU without one.

```edn [field-box id="closures_room" role="properties"]
{"id" "closures_room" "index" 10 "name" "room: the shader that draws both" "parents" ["root" "closures_garden" "closures_table"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "closures_garden" #afield/box "closures_table"} "name" "room: the shader that draws both" "_tombstone" false "frame" #afield/rect [1240.0 240.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "closures_room_code_.kt" "lines" 18 "characters" 581 "sha256" "79abb71531ef2f422e048352db76dad67eb48daf11949b2648d5d95a47346ddd"} {"name" "vertex" "language" "glsl" "path" "closures_room_vertex_.glsl" "lines" 8 "characters" 257 "sha256" "15b26b6640f33f072ec45f44dc5c5032497145f00b475e66d80fd5c5fca2edfd"} {"name" "fragment" "language" "glsl" "path" "closures_room_fragment_.glsl" "lines" 110 "characters" 3924 "sha256" "5363ee9a8540c46ef436849145eda759663cd1ded7ec1c4e52020db1185a1ac3"}]}
```

```kotlin [field-property box="closures_room" name="code" path="closures_room_code_.kt"]
/*
The shader that draws the room. It includes both scenes and calls their closures: open its fragment
property. The lines printed below say how many times it has been compiled, and how many frames of numbers
have gone to the GPU without one.
*/
val module = moduleHere {
    depthTest = false
    depthWrite = false
    blend = false
}
val picture = fullscreenTriangle(module)
module += "picture" to picture
renderer += "closures-room" to module

// twice a second is plenty for reading
loop {
    if (renderer.frameCounter % 30 == 0L) markdown("scenes", "- $garden\n- $table")
}
```

```glsl [field-property box="closures_room" name="vertex" path="closures_room_vertex_.glsl"]
#version 450
// one triangle that covers the window; uv is 0..1 across it, y up
layout(location = 0) out vec2 uv;
void main() {
    vec2 p = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    uv = p;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
```

```glsl [field-property box="closures_room" name="fragment" path="closures_room_fragment_.glsl"]
#version 450
#include "closures/garden"
#include "closures/table"

layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

const float WALL = 1.6; // the wall is the plane y = WALL
const vec3 PICTURE = vec3(0.0, WALL, 2.1); // the painting's middle, 2 across
const vec3 WINDOW = vec3(-0.62, -0.52, 0.72); // towards the light

// Every closure of the garden near p, first to last, each one with a soft shadow on what is under it.
vec3 painting(vec2 p, float pixel) {
    vec3 c = mix(vec3(0.80, 0.70, 0.52), vec3(0.58, 0.52, 0.42), smoothstep(0.2, 1.3, length(p)));
    ivec2 at;
    for (int i = garden_first(p, 0.06, at); i >= 0; i = garden_next(p, 0.06, at)) {
        float d = garden_shape(i, p);
        c *= 1.0 - 0.45 * exp(-70.0 * max(d, 0.0));
        c = mix(c, garden_shade(i, p), smoothstep(pixel, -pixel, d) * garden_opacity(i));
    }
    return c;
}

vec3 normalAt(int i, vec3 p) {
    vec2 k = vec2(1.0, -1.0) * 6e-4;
    return normalize(k.xyy * table_shape(i, p + k.xyy) + k.yyx * table_shape(i, p + k.yyx) +
    k.yxy * table_shape(i, p + k.yxy) + k.xxx * table_shape(i, p + k.xxx));
}

float lit(vec3 from, vec3 towards, float limit) {
    int found[32];
    int count = table_along(from, towards, 0.1, found);
    float open = 1.0;
    float t = 0.015;
    int i;
    for (int n = 0; n < 40 && t < limit; n++) {
        float d = table_nearest(from + towards * t, found, count, i);
        open = min(open, 9.0 * d / t);
        if (open < 0.01) return 0.0;
        t += clamp(d, 0.012, 0.25);
    }
    return clamp(open, 0.0, 1.0);
}

float corners(vec3 p, vec3 n) {
    int found[32];
    int count = table_along(p, n, 0.2, found);
    float o = 0.0, w = 1.0;
    int i;
    for (int s = 1; s <= 4; s++) {
        float h = 0.05 * float(s);
        o += w * (h - table_nearest(p + n * h, found, count, i));
        w *= 0.6;
    }
    return clamp(1.0 - 2.2 * o, 0.0, 1.0);
}

void main() {
    vec2 size = 1.0 / fwidth(uv); // the window in pixels
    vec2 s = (uv * 2.0 - 1.0) * vec2(size.x / size.y, 1.0);

    vec3 eye = vec3(0.55, -5.2, 2.0), at = vec3(0.0, 0.5, 1.45);
    vec3 forward = normalize(at - eye);
    vec3 right = normalize(cross(forward, vec3(0.0, 0.0, 1.0)));
    vec3 ray = normalize(forward * 3.2 + right * s.x + cross(right, forward) * s.y);

    // keep the drawings this ray can meet, then walk to the nearest of them, or to the wall
    int found[32];
    int count = table_along(eye, ray, 0.0, found);
    float wall = (WALL - eye.y) / ray.y;
    float t = 1.5;
    int which = -1;
    bool hit = false;
    for (int n = 0; n < 140 && t < wall; n++) {
        float d = table_nearest(eye + ray * t, found, count, which);
        if (d < 0.0006 * t) {
            hit = true;
            break;
        }
        t += d;
    }
    if (!hit) t = wall;
    vec3 p = eye + ray * t;
    vec3 n = hit ? normalAt(which, p) : vec3(0.0, -1.0, 0.0);

    vec3 base;
    float gloss = 0.0;
    if (hit) {
        base = table_shade(which, p);
        gloss = p.z > 0.002 ? 0.35 : 0.0;
    }
    else {
        vec2 q = p.xz - PICTURE.xz;
        base = max(abs(q.x), abs(q.y)) < 1.0 ? painting(q, 1.2 * t / (3.2 * size.y)) : vec3(0.13, 0.20, 0.17);
    }

    vec3 l = normalize(WINDOW);
    vec3 candle = vec3(1.05, 0.15, 1.42) - p;
    float shadow = lit(p + n * 0.004, l, 4.0);
    float ao = corners(p, n);
    vec3 light = vec3(1.9, 1.7, 1.4) * max(dot(n, l), 0.0) * shadow;
    light += vec3(0.16, 0.20, 0.30) * (0.6 + 0.4 * n.z) * ao;
    light += vec3(0.55, 0.22, 0.05) * max(dot(n, normalize(candle)) * 0.5 + 0.5, 0.0) / (0.35 + 3.0 * dot(candle, candle)) * ao;
    vec3 c = base * light;
    c += gloss * shadow * vec3(1.0, 0.92, 0.8) * pow(max(dot(n, normalize(l - ray)), 0.0), 70.0);
    if (max(base.r, base.g) > 1.5) c = base * 0.35; // the flame gives its own light

    c *= 1.0 - 0.28 * dot(s, s) / 4.0;
    color = vec4(1.0 - exp(-1.25 * c), 1.0);
}
```

## 12. heart

<!-- field-box id="closures_heart" index="11" -->

### Narrative

From `code`

The dahlia's heart: a spiral of small gold discs. A second shape, and a second function.

```edn [field-box id="closures_heart" role="properties"]
{"id" "closures_heart" "index" 11 "name" "heart" "parents" ["root" "closures_garden"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "closures_garden"} "name" "heart" "_tombstone" false "frame" #afield/rect [400.0 360.0 340.0 110.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "closures_heart_code_.kt" "lines" 19 "characters" 816 "sha256" "b43687737312f0d3539b43fb34f92b20345602b6a3ca4cd2e0a45b40c5e8c730"}]}
```

```kotlin [field-property box="closures_heart" name="code" path="closures_heart_code_.kt"]
/* The dahlia's heart: a spiral of small gold discs. A second shape, and a second function. */
import afield.graphics.closures.*

fun disc(centre: Vec2, radius: Double): (GVec2) -> GFloat = { p -> length(p - centre) - radius }

fun bead(centre: Vec2, radius: Double, colour: Vec3): (GVec2) -> GVec3 = { p ->
    // lit from the upper left
    val light = saturate(0.6 + dot(p - centre, vec(-0.5, 0.7)) / radius)
    colour * (0.25 + 0.9 * light)
}

drawInto(garden, order = 2) {
    for (i in 0 until 40) {
        val angle = i * PI * (3 - sqrt(5.0)) - renderer.frameCounter / 600.0
        val centre = vec(cos(angle), sin(angle)) * (0.017 * sqrt(i + 0.5))
        val radius = 0.013 - 0.0001 * i
        draw(disc(centre, radius), bead(centre, radius, vec(1.0, 0.5, 0.06)), within = ball(centre, radius))
    }
}
```

