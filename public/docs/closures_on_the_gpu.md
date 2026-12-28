# Closures on the GPU

This still life is a list of Kotlin lambdas. Each petal, orange and pear is a pair of them, one for its shape
and one for its colour, and the shader calls them at every pixel. Change a number in a lambda, run its box
again, and the picture changes on the next frame, with nothing recompiled.

```diffstatic_runner {data-lang=kotlin screenshot="assets/closures_on_the_gpu/still-life.png" capture="native-window" wait="6" native-wait-frames="60" trim-native=true embed=true hidden=true timeout="240" duration="0" name="closures-still-life" alt="A painterly still life: a framed picture of a pink dahlia with green leaves hangs on a grey-green wall above a table with a blue-striped cloth, which holds two pears, a teal bowl of oranges and a lit red candle with a twisted stem" macro-file="../../dev_docs/agents/transcripts/closures_still_life.yaml" capture-box="closures_room"}
// Built and launched from dev_docs/agents/transcripts/closures_still_life.yaml.
// The boxes "petals", "heart", "leaves", "cloth", "bowl of fruit", "pears" and "candle" hold the closures.
```

GLSL has no function values, so a shader cannot be handed a list of functions. Field calls each lambda once
with a symbolic point, and splits what it did into two parts: the operations, which become one GLSL function,
and the numbers it captured, which go into a buffer. All 144 petals of that dahlia do the same operations, so
they share one function and differ only in their numbers.

## A list of closures

A scene holds the list. This box makes one, beneath a box that has a renderer:

```diffstatic {data-lang=kotlin}
import afield.graphics.closures.*

prop<Closures2D>(meadow)
meadow = closures2DHere("meadow")
```

A box beneath that one draws into it. `draw` takes a signed distance, negative inside the shape, and a colour.
In a closure `p` is a `GVec2`, and `length`, `max`, `rotate`, `mix`, `smoothstep` and the rest work on it as
they do in GLSL. Everything else is ordinary Kotlin:

```diffstatic {data-lang=kotlin}
// a petal: what two overlapping discs have in common, pointing away from `centre`
fun petal(centre: Vec2, angle: Double, long: Double, wide: Double): (GVec2) -> GFloat {
    val radius = (long * long + wide * wide) / (4 * wide)
    return { p ->
        val q = rotate(p - centre, -angle) - vec(long / 2, 0)
        max(length(q - vec(0, radius - wide / 2)), length(q + vec(0, radius - wide / 2))) - radius
    }
}

// dark at the centre of the flower, `tip` at `long` from it
fun petalColour(centre: Vec2, long: Double, tip: Vec3): (GVec2) -> GVec3 = { p ->
    tip * (0.12 + 0.9 * smoothstep(0, long, length(p - centre)))
}

val petals = 13
val slim = 0.30
val palette = [vec(1.0, 0.16, 0.10), vec(1.0, 0.42, 0.12), vec(0.95, 0.12, 0.38), vec(1.0, 0.72, 0.45)]

drawInto(meadow) {
    val seconds = renderer.frameCounter / 60.0
    val plants = 26
    for (i in 0 until plants) {
        val near = (i + 1.0) / plants // the far ones first
        val across = ((i * 0.618034) % 1.0) * 3.6 - 1.8
        val sway = 0.05 * near * sin(seconds + across * 2)
        val head = vec(across + sway, 0.62 - 1.15 * near + 0.22 * sin(i * 2.4))
        val size = 0.07 + 0.25 * near * near

        // the stem bends towards the head
        draw(
            { p -> abs(p.x - head.x + (p.y - head.y) * (p.y - head.y) * sway) - 0.012 * near + max(p.y - head.y, 0) },
            flat(vec(0.02, 0.16, 0.10) * (0.4 + near)),
        )
        for (ring in [1.0, 0.68, 0.40]) for (k in 0 until petals) {
            val angle = 2 * PI * (k + ring) / petals + i + sway * 3
            val long = size * ring
            val tip = Vec3(palette[i % palette.size]) * (0.25 + 0.75 * near).f * (1.25 - 0.4 * ring).f
            draw(petal(head, angle, long, long * slim), petalColour(head, long, tip), within = ball(head, long))
        }
        draw(
            { p -> length(p - head) - size * 0.13 },
            flat(vec(1.0, 0.75, 0.15) * near),
            within = ball(head, size * 0.13),
        )
    }
}
```

The block runs again before every frame, which is why the flowers sway. `within` is optional: it gives a disc
the shape stays inside, so that a pixel far away never has to ask. Several boxes can draw into one scene.
Each owns its own part, `order` says which goes on top, and disconnecting a box takes its part away.

The last box holds the shader. `#include "closures/meadow"` defines `meadow_shape(i, p)`, `meadow_shade(i, p)`
and a few more, and binds the buffer. `meadow_first` and `meadow_next` go through the drawings whose disc comes
within 0.05 of `p`, in the order they were drawn:

```diffstatic {data-lang=glsl}
#version 450
#include "closures/meadow"

layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;

void main() {
    vec2 size = 1.0 / fwidth(uv);
    vec2 p = (uv * 2.0 - 1.0) * vec2(size.x / size.y, 1.0);
    vec3 c = mix(vec3(0.004, 0.012, 0.03), vec3(0.10, 0.05, 0.13), smoothstep(-0.6, 1.1, p.y));

    ivec2 at;
    for (int i = meadow_first(p, 0.05, at); i >= 0; i = meadow_next(p, 0.05, at)) {
        float d = meadow_shape(i, p);
        c *= 1.0 - 0.4 * exp(-60.0 * max(d, 0.0)); // a soft shadow around it
        c = mix(c, meadow_shade(i, p), smoothstep(1.0, -1.0, d * size.y / 2.0));
    }
    color = vec4(1.0 - exp(-1.4 * c), 1.0);
}
```

Its code is a [fullscreen triangle](afield_four_graphics.md) with `moduleHere`, and nothing about the scene
has to be bound. Here are 26 plants, drawn from 1,066 pairs of closures:

```diffstatic_runner {data-lang=kotlin screenshot="assets/closures_on_the_gpu/meadow.png" capture="native-window" wait="6" native-wait-frames="60" trim-native=true embed=true hidden=true timeout="240" duration="0" name="closures-meadow" alt="A row of many-petalled flowers on thin green stems against a dusk sky, coral, gold, magenta and cream, large at the front and small and dark towards the back, each with three rings of narrow pointed petals and a yellow centre" macro-file="../../dev_docs/agents/transcripts/docs_capture/closures_meadow.yaml" capture-box="meadow_view"}
// Built and launched from dev_docs/agents/transcripts/docs_capture/closures_meadow.yaml: the boxes above.
```

## Change it while it runs

Edit three lines of the flowers box and run it:

```diffstatic {data-lang=kotlin}
val petals = 6
val slim = 0.72
val palette = [vec(0.30, 0.42, 1.0), vec(0.62, 0.40, 1.0), vec(0.90, 0.92, 1.0), vec(0.16, 0.62, 0.95)]
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/closures_on_the_gpu/meadow-edited.png" capture="native-window" wait="6" native-wait-frames="60" trim-native=true embed=true hidden=true timeout="240" duration="0" name="closures-meadow-edited" alt="The same row of plants with different flowers: six broad rounded petals to a ring, in pale blue, violet, white and turquoise" macro-file="../../dev_docs/agents/transcripts/docs_capture/closures_meadow_edited.yaml" capture-box="meadow_view"}
// closures_meadow.yaml, and then the flowers box edited and run again.
```

Half the petals have gone, and those left are wider and another colour. The shader is the one that was already
running. Printing the scene says so: `compiled once`, although there is a new list of numbers each frame.

```diffstatic_runner {data-lang=kotlin screenshot="assets/closures_on_the_gpu/meadow-count.png" capture="box" wait="4" open-outputs="true" padding="20" embed=true hidden=true timeout="240" name="closures-meadow-count" alt="The printed scene after the edit: the number of drawings, 5 shapes and shades, the number of floats, compiled once, and the number of frames written" macro-file="../../dev_docs/agents/transcripts/docs_capture/closures_meadow_edited.yaml" capture-box="meadow_view"}
// The output of the shader's box after the edit: markdown("scene", "$meadow")
```

`meadow.compiles`, `meadow.drawings`, `meadow.floats` and `meadow.tags` are the same counts as numbers.

## A closure, taken apart

`recordOf` shows what a closure becomes. Here are three petals, and the parts of their records:

```diffstatic_runner {data-lang=kotlin screenshot="assets/closures_on_the_gpu/record.png" capture="box" wait="2" open-outputs="true" padding="20" embed=true name="closures-record" alt="The GLSL body of the petal closure, fifteen short assignments that read numbers called k[0] to k[10], above a table with those eleven numbers for three petals"}
import afield.graphics.closures.*

fun petal(centre: Vec2, angle: Double, long: Double, wide: Double): (GVec2) -> GFloat {
    val radius = (long * long + wide * wide) / (4 * wide)
    return { p ->
        val q = rotate(p - centre, -angle) - vec(long / 2, 0)
        max(length(q - vec(0, radius - wide / 2)), length(q + vec(0, radius - wide / 2))) - radius
    }
}

val records = [
    recordOf(petal(vec(0, 0), 0.0, 0.30, 0.09)),
    recordOf(petal(vec(0, 0), 0.5, 0.30, 0.09)),
    recordOf(petal(vec(0.4, -0.2), 1.0, 0.20, 0.14)),
]
check(records.all { it.shape == records[0].shape })

val rows =
    records[0].values.indices.joinToString("\n") { n ->
        "| `k[$n]` | " + records.joinToString(" | ") { it.values[n].f3 } + " |"
    }
markdown(
    "~~~glsl\n${records[0].shape.trimIndent()}\n~~~\n\n| | petal 1 | petal 2 | petal 3 |\n| --- | --- | --- | --- |\n$rows",
)
```

The lambda's code is called once, in Kotlin. Its `p` records what is done to it, and each number it meets
becomes the next `k[n]`. `-angle` and `wide / 2` are worked out in Kotlin, since neither depends on `p`; the
shader only sees the result.

In the shader, `k[n]` is read from the buffer. A drawing's record starts with the number of its shape and the
place where its own numbers begin, and `meadow_shape(i, p)` is a `switch` on that shape number. This way of
turning function values into data is called *defunctionalization*.

## What needs a compile {#what-needs-a-compile}

A different list of operations is a new shape, and needs a new function in the shader. Field notices,
recompiles in the background and swaps the shader when it is ready. The rest of the picture keeps moving, and
the new closure is missing until then, which is typically a fraction of a second.

A Kotlin `if` or `repeat` runs while the closure is being taken apart, before there is a pixel. The branch it
takes decides the shape. Here `ring` has two shapes, one on each side of 0.5, and `ripples` has one for each
count:

```diffstatic_runner {data-lang=kotlin screenshot="assets/closures_on_the_gpu/shapes.png" capture="box" wait="2" open-outputs="true" padding="20" embed=true name="closures-shapes" alt="A table of pairs of closures and whether they share a shape: ring(0.6) and ring(0.7) true, ring(0.6) and ring(0.4) false, ripples(3) and ripples(4) false, halves(0.1) and halves(-0.3) true"}
import afield.graphics.closures.*

fun ring(radius: Double): (GVec2) -> GFloat = { p ->
    val d = abs(length(p) - radius)
    if (radius > 0.5) d - 0.05 else d // Kotlin decides, before there is a pixel
}
fun ripples(count: Int): (GVec2) -> GFloat = { p ->
    var d: GFloat = length(p)
    repeat(count) { d = abs(d - 0.1) }
    d
}
fun halves(edge: Double): (GVec2) -> GFloat = { p -> select(p.x gt edge, length(p), abs(p.y)) }

fun same(a: (GVec2) -> GFloat, b: (GVec2) -> GFloat) = recordOf(a).shape == recordOf(b).shape

markdown(
    """
| | same shape? |
| --- | --- |
| `ring(0.6)` and `ring(0.7)` | ${same(ring(0.6), ring(0.7))} |
| `ring(0.6)` and `ring(0.4)` | ${same(ring(0.6), ring(0.4))} |
| `ripples(3)` and `ripples(4)` | ${same(ripples(3), ripples(4))} |
| `halves(0.1)` and `halves(-0.3)` | ${same(halves(0.1), halves(-0.3))} |
""",
)
```

`select` keeps both sides in the shader and chooses at each pixel, so moving `edge` is only a new number.
Comparisons with a `GFloat` are spelled `gt` and `lt`. Kotlin's own `<` would have to answer at
once, so it is an error in the editor.

So a slider that drives a captured number is free, and a slider that drives a `repeat` compiles at each new
count. Shapes the shader has already seen are kept, up to 64 of them, so going back to an earlier count costs
nothing.

## Solids

A 3D scene works the same way with a `GVec3`. Make it with `closures3DHere("table")`. Its closures can be
written by hand, and `draw` also takes a [SolidSL](solid_notation.md) solid, whose sizes, positions and angles
become the numbers. Here one function makes six pears, each with its own belly, lean and colour:

```diffstatic {data-lang=kotlin}
fun pear(belly: Double, neck: Double, lean: Double, turn: Double, at: Vec3): SolidExpr {
    val body = smoothUnion(sphere(belly), sphere(neck).at(0, 0, belly * 1.35), belly * 0.7)
    val stem = cylinder(0.2, 0.012, 0.018).turned(0, 14, 0).at(0.01, 0, belly * 1.35 + neck + 0.06)
    return (body + stem).turned(0, lean, turn).at(at)
}

drawInto(table) {
    for (i in 0 until 6) {
        val belly = 0.22 + 0.03 * ((i * 2) % 5)
        val lean = [6.0, -14.0, 10.0, -8.0, 16.0, 80.0][i] + 3 * sin(renderer.frameCounter / 50.0 + i)
        val x = -2.05 + 0.76 * i
        val ripe = i / 5.0
        draw(
            pear(belly, 0.13, lean, 12.0 * i - 50, vec(x, 0.25 * (i % 2), belly)),
            { p ->
                val blush = smoothstep(-0.3, 0.3, p.x - x + p.z - 0.3) * ripe
                mix(vec(0.36, 0.44, 0.04), vec(0.70, 0.09, 0.03), blush)
            },
        )
    }
}
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/closures_on_the_gpu/pears.png" capture="native-window" wait="6" native-wait-frames="60" trim-native=true embed=true hidden=true timeout="240" duration="0" name="closures-pears" alt="Six pears in a row on a brown table, from green on the left to orange-red on the right, some plump and some slim, five standing at different angles and the last lying on its side" macro-file="../../dev_docs/agents/transcripts/docs_capture/closures_pears.yaml" capture-box="pears_view"}
// Built and launched from dev_docs/agents/transcripts/docs_capture/closures_pears.yaml: the box above, and a shader
// that lights them.
```

All six share one shape in the shader. They rock as you watch, because `lean` reads the frame count.

`flat(colour)` is a closure that ignores the point. `toGlsl()` writes a solid's numbers into the shader's
text, so moving a pear would compile it again; `solid.toRecord()` gives the record a scene uses instead. The
bounding ball and [how far a ray may step](solid_notation.md#how-far-a-ray-may-step) come from the solid too.

The include's `table_nearest(p, which)` is the distance to the nearest drawing in the whole list, which is what a
ray marcher needs. It is quicker to ask once for each ray. `table_along(from, ray, margin, found)` picks out the
drawings the ray can meet, and `table_nearest(p, found, count, which)` then looks at only those:

```diffstatic {data-lang=glsl}
int found[table_room];
int count = table_along(eye, ray, 0.0, found);
float t = 0.0;
int which;
for (int n = 0; n < 140 && t < 20.0; n++) {
    float d = table_nearest(eye + ray * t, found, count, which);
    if (d < 0.0006 * t) break;
    t += d;
}
```

`table_room` is 32. A ray that meets more than that is slower but still right, because `count` says so and
`table_nearest` goes back to the whole list. If many of your rays do, make room for them with
`closures3DHere("table", along = 64)`.

Two scenes in one shader need different bindings: give the second `binding = 55`.

## Thousands of drawings {#thousands-of-drawings}

This evening is made of more than seventeen thousand strokes. Each is a shape with its own place, direction and
bend, and a colour with bristle marks in it. Kotlin moves the sky and the wheat every frame:

```diffstatic_runner {data-lang=kotlin screenshot="assets/closures_on_the_gpu/brush-strokes.png" capture="native-window" wait="6" native-wait-frames="60" trim-native=true embed=true hidden=true timeout="240" duration="0" max-width=1200 name="closures-brush-strokes" alt="A painting made of thousands of separate brush strokes: a deep blue evening sky that swirls around an orange moon, four stars and a pale blue spiral, over dark blue hills and a field of golden wheat with red poppies, bent by the wind" macro-file="../../dev_docs/agents/transcripts/closures_brush_strokes.yaml" capture-box="strokes_canvas" text="assets/closures_on_the_gpu/painting.glsl" text-from="strokes_glsl:GLSL"}
// Built and launched from dev_docs/agents/transcripts/closures_brush_strokes.yaml.
// The boxes "sky", "hills" and "wheat" hold the closures.
```

A stroke of the sky is a line with round ends. It is bent by moving each point sideways by the square of how far
along it is:

```diffstatic {data-lang=kotlin}
fun stroke(at: Vec2, angle: Double, long: Double, wide: Double, bend: Double): (GVec2) -> GFloat = { p ->
    val q = rotate(p - at, -angle)
    length(vec(max(abs(q.x) - long / 2, 0), q.y + bend * q.x * q.x)) - wide / 2
}
```

Its box draws nine thousand of them, each `within = ball(at, long / 2 + wide)`. From those discs Field makes an
index with every frame, and `first`, `next`, `along` and `nearest` read it, so a pixel of this picture looks at
a hundred or two of the discs and calls a few dozen strokes. The shader has nothing to set up.

Paint covers what is under it, so this shader starts from the top. `painting_last` and `painting_previous` are
`first` and `next` in the other direction, and the loop ends when nothing underneath could still be seen:

```diffstatic {data-lang=glsl}
vec3 c = vec3(0.0);
float bare = 1.0; // how much of what is underneath still shows
ivec2 at;
for (int i = painting_last(p, 0.01, at); i >= 0 && bare > 0.004; i = painting_previous(p, 0.01, at)) {
    float d = painting_shape(i, p);
    float cover = smoothstep(pixel, -pixel, d);
    c += bare * cover * painting_shade(i, p);
    // thick paint: its edge shades what it lies on
    bare *= (1.0 - cover) * (1.0 - 0.5 * exp(-400.0 * max(d, 0.0)));
}
```

### What the shader becomes {#what-the-shader-becomes}

[Taken apart](#a-closure-taken-apart), one petal was a few lines of GLSL and a row of numbers. So is a stroke. These
three lines of `stroke`

```diffstatic {data-lang=kotlin}
{ p ->
    val q = rotate(p - at, -angle)
    length(vec(max(abs(q.x) - long / 2, 0), q.y + bend * q.x * q.x)) - wide / 2
}
```

become this function. Field wrote it, one line for each operation. `painting_k` reads the buffer, and `o` is where
the numbers of the stroke being drawn begin:

```diffstatic {data-lang=glsl captured-text="assets/closures_on_the_gpu/painting.glsl" functions="painting_shape0"}
// painting_shape0, from the shader the picture above was drawn with
```

All nine thousand strokes of the sky call it, each with its own `o`. The hills, the wheat and the poppies have a shape
each, and `painting_shape` looks up which one drawing `i` has:

```diffstatic {data-lang=glsl captured-text="assets/closures_on_the_gpu/painting.glsl" functions="painting_shape"}
// painting_shape, from the same shader
```

The colours are four more functions with a `switch` of their own. That is all the painting adds, so ten times as many
strokes would make the buffer longer and leave the shader as it is. What follows those functions is the same for every
flat scene: how a pixel finds the drawings near it.

??? example "The whole shader, as Field wrote it"

    ```diffstatic {data-lang=glsl captured-text="assets/closures_on_the_gpu/painting.glsl"}
    // everything #include "closures/painting" stands for
    ```

`painting.glsl()` returns this text, and "the shader, written out" in the [painting](#open-it) shows it. Change a lambda
in "wheat", run that box, and its function changes there.

### What does not move

The hills do not move. Their box says `drawInto(painting, still = true)`, which runs its block once and keeps
the result until the box is run again.

## What it costs

Here is the meadow with more and more plants, each stem with a disc of its own too, painted at 1000 × 625 pixels by
a laptop:

| Drawings | A pixel looks at | From the bottom | From the top, until covered |
| --- | --- | --- | --- |
| 984 | 38 | 1.2 ms | 1.2 ms |
| 3,977 | 147 | 4.3 ms | 2.4 ms |
| 15,990 | 575 | 27 ms | 5.6 ms |

- **Fit the discs closely.** A pixel calls every closure whose disc it is in. A drawing with no `within` is
  looked at by every pixel, which is fine for a background and slow for a thousand stems. A solid brings its own ball.
- **Drawings that overlap still add up.** Where a hundred petals lie on one another, painting them from the bottom
  calls all hundred. Start from the top when they are opaque.
- **Each frame takes every moving closure apart again**, on the CPU, and with many thousands this is the larger
  part. Put what does not move in a box of its own, with `still = true`. `painting.milliseconds` is what
  the last frame took. A box that draws 512 or more has its closures taken apart on several threads at once, so
  let them read the variables around them and not change any: work out a counter or a list before the `draw`.
- **Every shape makes the shader longer.** Closures that differ in numbers are cheap, and closures that all
  differ in operations are better written as GLSL.

The buffer grows when a scene needs more room.

A binding on a mesh, such as `sim.dt = { 1f / 60f }`, is [also a lambda](gpu_state.md#bindings-are-lambdas),
but a different idea: Kotlin evaluates it before each dispatch, and the shader sees its answer. A closure in a
scene is evaluated by the shader, at every pixel.

To get a closure's value in Kotlin, `evaluate(closure, 0.2, 0.1)` calls the same lambda with an ordinary
point.

## Open it

[`closures_still_life`](agent_transcripts.md#closures_still_life) is a starting point with every box above the
first picture. Good things to change first: `petals` and the petal `width` in "petals", the pears' `lean` in
"pears", and the `twist` in "candle". The box called "room" prints both scenes and how often they have been
compiled.

[`closures_brush_strokes`](agent_transcripts.md#closures_brush_strokes) is the evening above. Change `gust` in
"wheat", or move one of the `lights` in "sky" and watch the wind go round it.

The method comes from William Candillon's [WebGPU for Two
Computers](https://wcandillon.dev/articles/webgpu-for-two-computers), which does this in
WebGPU and explains it well.

## Where to go next

- [Solids, written down](solid_notation.md): the notation for the shapes on the table.
- [A map in a shader](imaging_examples.md#the-same-map-in-a-shader): closures that say where a picture goes.
- [GPU State](gpu_state.md): when the shader has to remember something from frame to frame.
- [Field 4 Graphics](afield_four_graphics.md): modules, meshes and bindings, which the shader boxes here use.
