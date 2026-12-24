# Mojo in Six Boxes

<div data-field-transcript-gallery hidden></div>

[Mojo](https://mojolang.org) reads like Python and compiles to machine code. This talk gets to know
it through six small programs, each asking a little more of the language than the last: a loop, a
type of your own, a plant, a flock of birds, a chemical reaction, and half a million points.

Every figure is a live box. Drag its sliders and the program runs again; change its code and it is
rebuilt in a second or two.

[Open →](offline.html?file=assets/agent_transcripts/explainer_mojo/metadata.edn)

Follow the talk figure by figure on this page: each has its code, what it draws, and the slide that
uses it in the margin. **Open →** shows the whole document beside the page; **Open in Field·4**
imports a copy you can run and edit. To give the talk, run its `deck` box in Field's desktop app.

!!! note "You need Mojo"
    Field does not ship Mojo. [Installing it](mojo.md#installing-mojo) takes one command, on macOS
    or Linux. [Mojo in a Box](mojo.md) covers everything a Mojo box can do.

## A loop

<figure class="field-margin-figure" markdown>
![The slide “A loop”: its prose and four lines of Mojo on the left, and on the right a jagged cyan line falling to 1.](assets/explainer_mojo/slides/loop.png)
</figure>

Halve an even number. Triple an odd one and add one. Every positive starting number anyone has tried reaches 1, and
nobody has proved that they all do: that is the **Collatz conjecture**.

The box tries every start up to a limit and draws the longest journey it finds. `collatz` says what
it takes and what it gives back, `(start: Int) -> Int`; inside it, `var n = start` is enough, because
Mojo works the type out.

```diffstatic_runner {data-lang=mojo screenshot="assets/explainer_mojo/collatz.png" capture="box" open-outputs=true trim=true requires="mojo" wait="3" wait-output=true wait-output-kind="display" timeout="300" embed=true name="explainer-mojo-collatz" alt="The collatz box: a slider, STARTS TO TRY, at 100,000; a jagged cyan line that climbs, wanders and falls; and the words Up to 100000, 77031 takes the longest: 350 steps to reach 1."}
from std.math import log2

# Halve an even number, triple an odd one and add one. How many steps until it reaches 1?
def collatz(start: Int) -> Int:
    var n = start
    var steps = 0
    while n != 1:
        n = n // 2 if n % 2 == 0 else 3 * n + 1
        steps += 1
    return steps

# Try every start up to the limit, and keep the one that takes longest.
var limit = Int(slider("starts to try", 10, 100_000, 100_000))
var best = 1
var longest = 0
for i in range(1, limit + 1):
    var steps = collatz(i)
    if steps > longest:
        best = i
        longest = steps

# Draw its journey: steps across, height on a log scale.
var path = Lines()
path.color(0.4, 0.9, 1.0)
path.thickness(2)
var n = best
path.move_to(0, 300 - 9 * log2(Float64(n)))
for step in range(1, longest + 1):
    n = n // 2 if n % 2 == 0 else 3 * n + 1
    path.line_to(640 * Float64(step) / Float64(longest), 300 - 9 * log2(Float64(n)))
show(path)

display("readout", String("Up to ", limit, ", <b>", best, "</b> takes the longest: <b>", longest, "</b> steps to reach 1"))
```

Drag **starts to try**. The box runs again from the build it already has, so each step of the drag
tries up to a hundred thousand numbers without calling the compiler.

## A type of your own

<figure class="field-margin-figure" markdown>
![The slide “A type of your own”: a struct with two floats on the left, and on the right the Mandelbrot set drawn in characters.](assets/explainer_mojo/slides/struct.png)
</figure>

A **struct** groups values into a type of your own. This one is a complex number: two floats,
with `__add__` and `__mul__` to say what + and × mean for it. The Mandelbrot set's rule can then be
written as it is in a book, `z = z * z + c`.

`@fieldwise_init` writes the constructor, and `ImplicitlyCopyable` says that a `Complex` may be
copied without asking, as a number is. Mojo makes you say so, since copying a large value can be slow.

```diffstatic_runner {data-lang=mojo screenshot="assets/explainer_mojo/mandelbrot.png" capture="box" open-outputs=true trim=true requires="mojo" wait="3" wait-output=true wait-output-kind="display" timeout="300" embed=true name="explainer-mojo-mandelbrot" alt="The mandelbrot box: sliders ZOOM at 0 and MOST STEPS at 64 above the Mandelbrot set drawn in characters, solid at signs inside and dots outside."}
@fieldwise_init
struct Complex(ImplicitlyCopyable):
    var re: Float64
    var im: Float64

    def __add__(self, o: Self) -> Self:
        return Self(self.re + o.re, self.im + o.im)

    def __mul__(self, o: Self) -> Self:
        return Self(self.re * o.re - self.im * o.im, self.re * o.im + self.im * o.re)

    def norm2(self) -> Float64:
        return self.re * self.re + self.im * self.im

def escape(c: Complex, limit: Int) -> Int:
    var z = Complex(0, 0)
    for i in range(limit):
        if z.norm2() > 4:
            return i
        z = z * z + c
    return limit

# Zoom 0 shows the whole set. Each step after that doubles the size.
var zoom = slider("zoom", 0, 12, 0)
var limit = Int(slider("most steps", 8, 400, 64))
var scale = 0.04 / 2.0 ** zoom
var close = 1 - scale / 0.04  # 0 when zoomed out, towards 1 as you go in
var middle = Complex(-0.6 - 0.1436 * close, 0.1318 * close)

var shades: List[String] = [".", ",", ":", "-", "=", "+", "*", "%", "@"]
var picture = String()
for row in range(30):
    for column in range(76):
        var offset = Complex(Float64(column - 38) * scale, Float64(2 * row - 30) * scale)
        picture += shades[escape(middle + offset, limit) * (len(shades) - 1) // limit]
    picture += "\n"
display("picture", "<pre style='line-height:1'>" + picture + "</pre>")
```

Each character is one point, denser the longer it takes to escape. **zoom** doubles the size at every
step; raise **most steps** as you go in, and the edge gets finer.

## A plant from two rules

<figure class="field-margin-figure" markdown>
![The slide “A plant from two rules”: the two rewriting rules on the left, and on the right a green branching plant.](assets/explainer_mojo/slides/plant.png)
</figure>

Start with the letter X. Swap every letter for its rule, then do it again. After five rounds one
letter has become thousands. Then walk along the result: F draws a line, + and − turn, [ remembers
this spot and ] goes back to it. This is an **L-system**, invented by the botanist Aristid
Lindenmayer to describe how plants grow.

The rules are a `Dict` and the remembered spots a `List`, both from Mojo's standard library. The
drawing is Field's: `Lines` has `move_to` and `line_to`, and `show` puts it in the box's output.

```diffstatic_runner {data-lang=mojo screenshot="assets/explainer_mojo/plant.png" capture="box" open-outputs=true trim=true requires="mojo" wait="3" wait-output=true wait-output-kind="display" timeout="300" embed=true name="explainer-mojo-plant" alt="The plant box: sliders ANGLE at 25 and DEPTH at 5 above a pale green plant with branching stems, and the words Depth 5: 6263 symbols."}
from std.math import sin, cos, pi

def grow(rules: Dict[String, String], start: String, times: Int) raises -> String:
    var s = start
    for _ in range(times):
        var grown = String()
        for c in s.codepoint_slices():
            var key = String(c)
            grown += rules[key] if key in rules else key
        s = grown
    return s

@fieldwise_init
struct Turtle(ImplicitlyCopyable):
    var x: Float64
    var y: Float64
    var heading: Float64

def draw(program: String, turn: Float64, step: Float64) -> Lines:
    var l = Lines()
    l.color(0.6, 1.0, 0.5)
    l.thickness(1.5)
    var t = Turtle(360, 410, -pi / 2)
    var stack = List[Turtle]()
    l.move_to(t.x, t.y)
    for c in program.codepoint_slices():
        if c == "F":
            t.x += step * cos(t.heading)
            t.y += step * sin(t.heading)
            l.line_to(t.x, t.y)
        elif c == "+":
            t.heading += turn
        elif c == "-":
            t.heading -= turn
        elif c == "[":
            stack.append(t)
        elif c == "]":
            t = stack.pop()
            l.move_to(t.x, t.y)
    return l^

var angle = slider("angle", 5, 60, 25)
var depth = Int(slider("depth", 1, 6, 5))
var rules: Dict[String, String] = {"X": "F+[[X]-X]-F[-FX]+X", "F": "FF"}
var program = grow(rules, "X", depth)
show(draw(program, angle * pi / 180, 140 / Float64(2 ** depth)), w=640, h=420)
display("readout", String("Depth <b>", depth, "</b>: <b>", program.byte_length(), "</b> symbols"))
```

`grow` says `raises` because looking a key up in a dictionary can fail. `return l^` hands the drawing
to the caller instead of copying it. `show(..., w=640, h=420)` keeps the picture one size, so the plant
grows into it.

## Three hundred birds

<figure class="field-margin-figure" markdown>
![The slide “Three hundred birds”: prose on the left, and on the right a field of short orange strokes, each one bird.](assets/explainer_mojo/slides/flock.png)
</figure>

Define `update` and **launch** the box, and Field calls it once a frame. Every bird looks at every
other, 90,000 pairs each time, and steers by three rules: stay near your neighbours, fly the way they
fly, and don't crowd them.

One bird is one **SIMD vector**. `b.load[4](i * 4)` reads its position and velocity together, and
`me - other` subtracts all four numbers at once.

```diffstatic_runner {data-lang=mojo video="assets/explainer_mojo/flock.mp4" duration="8" fps="20" execution="launch" capture="box" open-outputs=true trim=true requires="mojo" wait="3" wait-output=true wait-output-kind="display" timeout="300" embed=true name="explainer-mojo-flock" alt="Three hundred short orange strokes, each a bird, moving together in groups that merge and split across a dark panel."}
from std.math import sqrt
from std.random import random_float64

comptime N = 300
comptime WIDE: Float32 = 640
comptime HIGH: Float32 = 360

# x, y, vx, vy for each bird. Field owns this, so it survives a recompile.
def birds() -> Buffer:
    return buffer("birds", N * 4)

def update(dt: Float64):
    var b = birds()
    var alignment = Float32(number("alignment", 0.5))

    for i in range(N):
        var me = b.load[4](i * 4)
        var sum = SIMD[DType.float32, 4](0)
        var push = SIMD[DType.float32, 4](0)
        var near: Float32 = 0
        for j in range(N):
            var other = b.load[4](j * 4)
            var d = me - other
            var d2 = d[0] * d[0] + d[1] * d[1]
            if j != i and d2 < 1600:
                sum += other
                near += 1
                if d2 < 150:
                    push += d
        var vx = me[2]
        var vy = me[3]
        if near > 0:
            var mean = sum / near
            vx += (mean[0] - me[0]) * 0.005 + (mean[2] - vx) * 0.1 * alignment + push[0] * 0.025
            vy += (mean[1] - me[1]) * 0.005 + (mean[3] - vy) * 0.1 * alignment + push[1] * 0.025
        var speed = sqrt(vx * vx + vy * vy) + 1e-6
        var wanted = min(max(speed, 1), 2.5)
        vx *= wanted / speed
        vy *= wanted / speed
        b[i * 4] = (me[0] + vx + WIDE) % WIDE
        b[i * 4 + 1] = (me[1] + vy + HIGH) % HIGH
        b[i * 4 + 2] = vx
        b[i * 4 + 3] = vy

    var l = Lines()
    l.color(1.0, 0.75, 0.3)
    l.thickness(2)
    for i in range(N):
        var p = b.load[4](i * 4).cast[DType.float64]()
        l.move_to(p[0], p[1])
        l.line_to(p[0] - p[2] * 4, p[1] - p[3] * 4)
    show(l, w=640, h=360)

_ = slider("alignment", 0, 2, 0.5)

var b = birds()
if b[2] == 0 and b[3] == 0:  # a new buffer is all zeros
    for i in range(N):
        b[i * 4] = WIDE * Float32(random_float64())
        b[i * 4 + 1] = HIGH * Float32(random_float64())
        b[i * 4 + 2] = Float32(random_float64(-2, 2))
        b[i * 4 + 3] = Float32(random_float64(-2, 2))
```

The birds live in a `buffer`, which belongs to Field and not to the program. While they are flying,
change the top speed from 2.5 to 4 and launch the box again: the new build takes over, and they fly
on from where they were.

## Kotlin calls Mojo

<figure class="field-margin-figure" markdown>
![The slide “Kotlin calls Mojo”: prose on the left, and on the right a labyrinth in magma colours above its feed and kill sliders.](assets/explainer_mojo/slides/reaction.png)
</figure>

Two chemicals spread across a grid, and one feeds on the other. That is all it takes to draw a maze;
it is the **Gray–Scott** model. The arithmetic goes in a Mojo box called `kernels`:

```diffstatic {data-lang=mojo name="explainer-mojo-kernels"}
from std.algorithm import vectorize

comptime Floats = Pointer[Float32, MutUntrackedOrigin]

def react(u: Floats, v: Floats, u2: Floats, v2: Floats, w: Int, h: Int, feed: Float32, kill: Float32):
    for y in range(1, h - 1):
        var row = y * w + 1

        def cells[width: Int](x: Int) {var u, var v, var u2, var v2, var row, var w, var feed, var kill}:
            var i = row + x
            var a = u.unsafe_load[width=width](i)
            var b = v.unsafe_load[width=width](i)
            var spread_a = u.unsafe_load[width=width](i - 1) + u.unsafe_load[width=width](i + 1)
                + u.unsafe_load[width=width](i - w) + u.unsafe_load[width=width](i + w) - 4 * a
            var spread_b = v.unsafe_load[width=width](i - 1) + v.unsafe_load[width=width](i + 1)
                + v.unsafe_load[width=width](i - w) + v.unsafe_load[width=width](i + w) - 4 * b
            var reaction = a * b * b
            u2.unsafe_store(i, a + 0.2 * spread_a - reaction + feed * (1 - a))
            v2.unsafe_store(i, b + 0.1 * spread_b + reaction - (feed + kill) * b)

        vectorize[8](w - 2, cells)

@export("gray_scott")
def gray_scott(
    u: Pointer[Float32, MutUntrackedOrigin], v: Pointer[Float32, MutUntrackedOrigin],
    u2: Pointer[Float32, MutUntrackedOrigin], v2: Pointer[Float32, MutUntrackedOrigin],
    w: Int, h: Int, steps: Int, feed: Float32, kill: Float32,
) abi(.c):
    for _ in range(steps // 2):
        react(u, v, u2, v2, w, h, feed, kill)
        react(u2, v2, u, v, w, h, feed, kill)
```

`vectorize[8]` runs `cells` on eight neighbouring cells at a time, then finishes the end of each row
with smaller steps. `cells` lists what it uses from outside itself in braces, `{var u, var v, ...}`.

`@export` and `abi(.c)` let other languages call `gray_scott`. A Kotlin box finds it by name, calls it
once a frame, and shows the grid as a picture:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_mojo/reaction.mp4" duration="20" fps="15" capture="box" open-outputs=true trim=true requires="mojo" wait="1" timeout="300" embed=true macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mojo_reaction.yaml" capture-box="em_reaction" name="explainer-mojo-reaction" alt="A small patch grows into a folded labyrinth in magma colours, below sliders FEED at 0.055 and KILL at 0.062 and a START AGAIN button."}
val size = 256
val count = size * size
val u = mojoBuffer("u", count)
val v = mojoBuffer("v", count)
val u2 = mojoBuffer("u2", count)
val v2 = mojoBuffer("v2", count)

// U everywhere, with a square of V in the middle to start the reaction
fun seed() {
    for (y in 0 until size) for (x in 0 until size) {
        val inside = x in 118..138 && y in 118..138
        u[y * size + x] = if (inside) 0.5f else 1f
        v[y * size + x] = if (inside) 0.25f else 0f
    }
    u2.copyFrom(u.toFloatArray())
    v2.copyFrom(v.toFloatArray())
}

seed()
var feed = 0.055
var kill = 0.062
controlGroup {
    slider("feed", 0.02, 0.07, step = 0.0005, initialValue = feed) { feed = it }
    slider("kill", 0.055, 0.067, step = 0.0005, initialValue = kill) { kill = it }
    button("start again") { if (it) seed() }
}

val kernels = mojo("kernels")

loop {
    kernels["gray_scott"](u, v, u2, v2, size, size, 40, feed, kill)
    showImg(Img(size, size, 1, v.toFloatArray()).colormap("magma", 0f, 0.4f))
}
```

The four grids are `mojoBuffer`s, memory that both languages can reach, so calling costs no copying.
**feed** and **kill** set how fast one chemical is supplied and the other taken away. Small changes
turn the maze into spots, or into nothing at all; **start again** puts the first square back.

## Half a million points

<figure class="field-margin-figure" markdown>
![The slide “Half a million points”: prose on the left, and on the right a glowing tangle of loops above a drag slider.](assets/explainer_mojo/slides/attractor.png)
</figure>

Each point is pushed along x by the sine of its y, along y by the sine of its z, and along z by the
sine of its x, while **drag** pulls it back to the middle. Wherever the points begin, they fall onto
the same tangled shape, **Thomas' attractor**.

`p.shuffle[1, 2, 0, 3]()` turns x, y, z into y, z, x, so all three pushes are one `sin`. The box moves
every point once a frame. Its second function, `splat`, counts how many land on each pixel.

```diffstatic {data-lang=mojo name="explainer-mojo-thomas"}
from std.math import sin, cos, log
from std.random import random_float64

comptime N = 500_000

# Thomas' attractor: each axis is pushed by the sine of the next one round.
def update(dt: Float64):
    var points = buffer("thomas", N * 4)
    var drag = Float32(number("drag", 0.19))
    for i in range(N):
        var p = points.load[4](i * 4)
        var next = p.shuffle[1, 2, 0, 3]()
        points.store[4](i * 4, p + (sin(next) - drag * p) * 0.03)

# Count the points that land on each pixel, seen from an angle.
@export("splat")
def splat(
    points: Pointer[Float32, MutUntrackedOrigin], count: Int,
    picture: Pointer[Float32, MutUntrackedOrigin], w: Int, h: Int, angle: Float32,
) abi(.c):
    for i in range(w * h):
        picture[unsafe_offset=i] = 0
    var c = cos(angle)
    var s = sin(angle)
    for i in range(count):
        var p = points.unsafe_load[width=4](i * 4)
        var scale = Float32(h) * 1.1 / (c * p[2] - s * p[0] + 14)
        var x = Int(Float32(w) / 2 + (c * p[0] + s * p[2]) * scale)
        var y = Int(Float32(h) / 2 + p[1] * scale)
        if x >= 0 and x < w and y >= 0 and y < h:
            picture[unsafe_offset=y * w + x] += 1
    for i in range(w * h):
        picture[unsafe_offset=i] = log(1 + picture[unsafe_offset=i])

_ = slider("drag", 0.05, 0.33, 0.19)

var points = buffer("thomas", N * 4)
for i in range(N * 4):
    points[i] = Float32(random_float64(-3, 3))
```

Launch it, then launch a Kotlin box that asks it for a picture and adds the colour:

```diffstatic_runner {data-lang=kotlin video="assets/explainer_mojo/attractor.mp4" duration="6" fps="15" capture="box" open-outputs=true trim=true requires="mojo" wait="1" timeout="300" embed=true macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mojo_attractor.yaml" capture-box="em_attractor" name="explainer-mojo-attractor" alt="A slowly turning cloud of half a million points in magma colours: two looped lobes joined by bright strands."}
val count = 500_000
val width = 640
val height = 480
val points = mojoBuffer("thomas", count * 4)
val picture = mojoBuffer("thomas picture", width * height)
val mover = mojo("thomas")
var angle = 0.0

// The Mojo box moves the points; this one asks it for a picture of them.
loop {
    angle += 0.01
    mover["splat"](points, count, picture, width, height, angle)
    showImg(Img(width, height, 1, picture.toFloatArray()).colormap("magma", 0f, 3f))
}
```

## The same points on the graphics card

The document has two more boxes that are not on a slide. `window` opens a
[Field 4 render window](afield_four_graphics.md):

```diffstatic {data-lang=kotlin name="explainer-mojo-window"}
:::fold imports
import afield.graphics.vulkan.util.Options
:::endfold

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false

once.renderer {
    window = Window("Half a million points")
    Renderer(window)
}

start(renderer::run)
```

`cloud`, connected beneath it, draws the points `thomas` is moving. Each frame it copies them from the
Mojo buffer into one on the graphics card:

```diffstatic_runner {data-lang=kotlin screenshot="assets/explainer_mojo/cloud.png" capture="native-window" native-wait-frames="300" trim-native=true max-width="1600" requires="mojo" wait="1" timeout="300" embed=true macro-file="../../dev_docs/agents/transcripts/docs_capture/explainer_mojo_cloud.yaml" name="explainer-mojo-cloud" alt="A Field render window: the same looped cloud of points on black, coloured blue, gold and magenta by place."}
:::fold imports
import org.lwjgl.vulkan.VK10.*
:::endfold

val count = 500_000
val cloud = mojoBuffer("thomas", count * 4)

val module = moduleHere {
    primitiveType = points
    depthTest = false
    blend = true
    srcColor = VK_BLEND_FACTOR_SRC_ALPHA
    dstColor = VK_BLEND_FACTOR_ONE
}
val m = Mesh()
module += m named "cloud"
renderer += module

val positions = defaultBuffer {
    perFrame = true
    size = count.vec4s
}.buffer

var turn = 0.0
m.positions = { positions }
m.turn = { turn }
m.aspect = { window.width / window.height.toDouble() }
m.resize(count)

loop {
    turn += 0.004
    positions.write { put(cloud.asFloatBuffer()) }
}
```

Its `vertex` property turns the cloud and places each point:

```diffstatic {data-lang=glsl name="explainer-mojo-cloud_vertex"}
#version 460
#extension GL_EXT_buffer_reference : require

layout(std430, buffer_reference) buffer Positions {
    vec4 p[];
};

layout(push_constant) uniform Push {
    Positions positions;
    float turn;
    float aspect;
} pc;

layout(location = 0) out vec3 tint;

void main() {
    vec3 p = pc.positions.p[gl_VertexIndex].xyz;
    float c = cos(pc.turn), s = sin(pc.turn);
    vec3 q = vec3(c * p.x + s * p.z, p.y, c * p.z - s * p.x);
    float depth = q.z + 14.0;
    gl_Position = vec4(q.x * 2.2 / pc.aspect, q.y * 2.2, 0.5 * depth, depth);
    gl_PointSize = 1.5;
    tint = 0.5 + 0.5 * cos(p.z * 0.6 + vec3(0.0, 1.2, 2.4));
}
```

Its `fragment` property makes each point faint, so the crowded places glow:

```diffstatic {data-lang=glsl name="explainer-mojo-cloud_fragment"}
#version 460
layout(location = 0) in vec3 tint;
layout(location = 0) out vec4 colour;

void main() {
    colour = vec4(tint, 0.12);
}
```

With `thomas` running, launch `window`, then `cloud`.

## Further reading

<figure class="field-margin-figure" markdown>
![The talk's last slide, “Your turn”, with four things to try.](assets/explainer_mojo/slides/your-turn.png)
</figure>

- [Mojo's manual](https://mojolang.org/docs/manual/) for the language itself: ownership, traits, parameters and the
  rest of SIMD.
- Przemysław Prusinkiewicz and Aristid Lindenmayer, *The Algorithmic Beauty of Plants* (1990), free
  at [algorithmicbotany.org](http://algorithmicbotany.org/papers/#abop).
- Craig Reynolds, “Flocks, herds and schools: a distributed behavioral model”, SIGGRAPH 1987,
  [free on the author's page](https://www.red3d.com/cwr/papers/1987/boids.html).
- John E. Pearson, “Complex patterns in a simple system”, *Science* 261 (1993),
  [arXiv:patt-sol/9304003](https://arxiv.org/abs/patt-sol/9304003): the map of Gray–Scott patterns by
  feed and kill.
- René Thomas, “Deterministic chaos seen in terms of feedback circuits”, *International Journal of
  Bifurcation and Chaos* 9 (1999), [doi:10.1142/S0218127499001383](https://doi.org/10.1142/S0218127499001383).

## Where to go next

- [Mojo in a Box](mojo.md): installing Mojo, completion and errors as you type, buffers, and calling
  Mojo from Kotlin.
- [Explainers](chains.md#explainers): the other talks.
- [Presenting with Field](presentation_studio.md#live-figures-beside-prose): give this talk, or build
  your own.
- [Field 4 Graphics](afield_four_graphics.md): meshes, shaders and buffers, starting from an empty window.
- [Lua in a Box](lua.md) draws with the same `move_to` and `line_to`.
