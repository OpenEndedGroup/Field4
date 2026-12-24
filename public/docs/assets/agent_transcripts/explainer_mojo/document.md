# Field Document: explainer_mojo

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 12 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole" "mainLanguage"]}
```

## 1. mojo

<!-- field-box id="em_mojo" index="0" -->

```edn [field-box id="em_mojo" role="properties"]
{"id" "em_mojo" "index" 0 "name" "mojo" "parents" ["root"] "children" ["em_collatz" "em_mandelbrot" "em_plant" "em_flock" "em_kernels" "em_thomas"] "properties" {"children" #{#afield/box "em_collatz" #afield/box "em_mandelbrot" #afield/box "em_plant" #afield/box "em_flock" #afield/box "em_kernels" #afield/box "em_thomas"} "parents" #{#afield/box "root"} "name" "mojo" "_tombstone" false "frame" #afield/rect [60.0 40.0 150.0 50.0] "mainLanguage" "mojo"} "blockProperties" []}
```

## 2. plant

<!-- field-box id="em_plant" index="1" -->

```edn [field-box id="em_plant" role="properties"]
{"id" "em_plant" "index" 1 "name" "plant" "parents" ["root" "em_mojo"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "em_mojo"} "name" "plant" "_tombstone" false "frame" #afield/rect [2280.0 140.0 150.0 50.0] "code_language" "Mojo"} "blockProperties" [{"name" "code" "language" "mojo" "path" "em_plant_code_.kt" "lines" 47 "characters" 1495 "sha256" "1033996c90c492d5eb286b4e9f5a53244600cf4f0f23313ea5e10a4ed113ac46"}]}
```

```mojo [field-property box="em_plant" name="code" path="em_plant_code_.kt"]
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

## 3. attractor

<!-- field-box id="em_attractor" index="2" -->

```edn [field-box id="em_attractor" role="properties"]
{"id" "em_attractor" "index" 2 "name" "attractor" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "attractor" "_tombstone" false "frame" #afield/rect [5980.0 140.0 150.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "em_attractor_code_.kt" "lines" 14 "characters" 452 "sha256" "5f515d8816acb48db86c04eafee17c8a6a079e664ce96572a88b1f924926bb82"}]}
```

```kotlin [field-property box="em_attractor" name="code" path="em_attractor_code_.kt"]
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

## 4. kernels

<!-- field-box id="em_kernels" index="3" -->

```edn [field-box id="em_kernels" role="properties"]
{"id" "em_kernels" "index" 3 "name" "kernels" "parents" ["root" "em_mojo"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "em_mojo"} "name" "kernels" "_tombstone" false "frame" #afield/rect [3760.0 140.0 150.0 50.0] "code_language" "Mojo"} "blockProperties" [{"name" "code" "language" "mojo" "path" "em_kernels_code_.kt" "lines" 31 "characters" 1519 "sha256" "2fba3fc40557b7afc7fe5b071c43655a2f817d7f73b40e8380f3569362d50b6f"}]}
```

```mojo [field-property box="em_kernels" name="code" path="em_kernels_code_.kt"]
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

## 5. collatz

<!-- field-box id="em_collatz" index="4" -->

```edn [field-box id="em_collatz" role="properties"]
{"id" "em_collatz" "index" 4 "name" "collatz" "parents" ["root" "em_mojo"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "em_mojo"} "name" "collatz" "_tombstone" false "frame" #afield/rect [800.0 140.0 150.0 50.0] "code_language" "Mojo"} "blockProperties" [{"name" "code" "language" "mojo" "path" "em_collatz_code_.kt" "lines" 33 "characters" 1052 "sha256" "246af1dc3747bf62b93ead0867118516641bbdbe4643ab8f6799aea847b42fb1"}]}
```

```mojo [field-property box="em_collatz" name="code" path="em_collatz_code_.kt"]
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

## 6. mandelbrot

<!-- field-box id="em_mandelbrot" index="5" -->

```edn [field-box id="em_mandelbrot" role="properties"]
{"id" "em_mandelbrot" "index" 5 "name" "mandelbrot" "parents" ["root" "em_mojo"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "em_mojo"} "name" "mandelbrot" "_tombstone" false "frame" #afield/rect [1540.0 140.0 150.0 50.0] "code_language" "Mojo"} "blockProperties" [{"name" "code" "language" "mojo" "path" "em_mandelbrot_code_.kt" "lines" 37 "characters" 1318 "sha256" "857c5f09dc74d56e2b0360bf2634c26ffd17519ec0aa4f3ae09fa1c5a33f436e"}]}
```

```mojo [field-property box="em_mandelbrot" name="code" path="em_mandelbrot_code_.kt"]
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

## 7. reaction

<!-- field-box id="em_reaction" index="6" -->

```edn [field-box id="em_reaction" role="properties"]
{"id" "em_reaction" "index" 6 "name" "reaction" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "reaction" "_tombstone" false "frame" #afield/rect [5240.0 140.0 150.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "em_reaction_code_.kt" "lines" 33 "characters" 993 "sha256" "4e6abfa7f293a5731672d1a900d4d20e4453e4fb7ffaa76c0607de0680288bc0"}]}
```

```kotlin [field-property box="em_reaction" name="code" path="em_reaction_code_.kt"]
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

## 8. flock

<!-- field-box id="em_flock" index="7" -->

```edn [field-box id="em_flock" role="properties"]
{"id" "em_flock" "index" 7 "name" "flock" "parents" ["root" "em_mojo"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "em_mojo"} "name" "flock" "_tombstone" false "frame" #afield/rect [3020.0 140.0 150.0 50.0] "code_language" "Mojo"} "blockProperties" [{"name" "code" "language" "mojo" "path" "em_flock_code_.kt" "lines" 62 "characters" 2047 "sha256" "fa0c3da4b7fef7aa808b6d394d389a3031ee703f624ab987f9850d2c0555de72"}]}
```

```mojo [field-property box="em_flock" name="code" path="em_flock_code_.kt"]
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

## 9. thomas

<!-- field-box id="em_thomas" index="8" -->

```edn [field-box id="em_thomas" role="properties"]
{"id" "em_thomas" "index" 8 "name" "thomas" "parents" ["root" "em_mojo"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "em_mojo"} "name" "thomas" "_tombstone" false "frame" #afield/rect [4500.0 140.0 150.0 50.0] "code_language" "Mojo"} "blockProperties" [{"name" "code" "language" "mojo" "path" "em_thomas_code_.kt" "lines" 39 "characters" 1417 "sha256" "023c50b1a3440bd42bc29c67faab20292e6ab6c6c918ceabecf94de061acc4cf"}]}
```

```mojo [field-property box="em_thomas" name="code" path="em_thomas_code_.kt"]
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

## 10. window

<!-- field-box id="em_window" index="9" -->

```edn [field-box id="em_window" role="properties"]
{"id" "em_window" "index" 9 "name" "window" "parents" ["root"] "children" ["em_cloud"] "properties" {"children" #{#afield/box "em_cloud"} "parents" #{#afield/box "root"} "name" "window" "_tombstone" false "frame" #afield/rect [800.0 1000.0 150.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "em_window_code_.kt" "lines" 13 "characters" 224 "sha256" "66aaca057308ffcd38d6ae51f3e1244193d3bb02fffa1746c030839637e98f8d"}]}
```

```kotlin [field-property box="em_window" name="code" path="em_window_code_.kt"]
import afield.graphics.vulkan.util.Options

prop<Window>(window)
prop<Renderer>(renderer)

Options.enableHDR = false

once.renderer {
    window = Window("Half a million points")
    Renderer(window)
}

start(renderer::run)
```

## 11. cloud

<!-- field-box id="em_cloud" index="10" -->

```edn [field-box id="em_cloud" role="properties"]
{"id" "em_cloud" "index" 10 "name" "cloud" "parents" ["root" "em_window"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "em_window"} "name" "cloud" "_tombstone" false "frame" #afield/rect [1100.0 1000.0 150.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "em_cloud_code_.kt" "lines" 31 "characters" 624 "sha256" "ffa7f12f7dc0899ab4cb8c904ade9dc4ff89de4206834e0b56a7d8e7394acafa"} {"name" "vertex" "language" "glsl" "path" "em_cloud_vertex_.glsl" "lines" 24 "characters" 635 "sha256" "0835a60e6aa7dbb305f1214a169e720fec1a08707aa53de89518154e1558ad41"} {"name" "fragment" "language" "glsl" "path" "em_cloud_fragment_.glsl" "lines" 7 "characters" 134 "sha256" "32660032d38f593abcba1464927507fa2ec731d2fc6e788f8235bc2c75ca8bbb"}]}
```

```kotlin [field-property box="em_cloud" name="code" path="em_cloud_code_.kt"]
import org.lwjgl.vulkan.VK10.*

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

```glsl [field-property box="em_cloud" name="vertex" path="em_cloud_vertex_.glsl"]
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

```glsl [field-property box="em_cloud" name="fragment" path="em_cloud_fragment_.glsl"]
#version 460
layout(location = 0) in vec3 tint;
layout(location = 0) out vec4 colour;

void main() {
    colour = vec4(tint, 0.12);
}
```

## 12. deck

<!-- field-box id="em_deck" index="11" -->

```edn [field-box id="em_deck" role="properties"]
{"id" "em_deck" "index" 11 "name" "deck" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "deck" "_tombstone" false "frame" #afield/rect [60.0 140.0 150.0 50.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "em_deck_code_.kt" "lines" 218 "characters" 8936 "sha256" "ea166cefeb45d16f79807ebdd770fbefb2768d847b76518fbe925314d98246ce"}]}
```

````kotlin [field-property box="em_deck" name="code" path="em_deck_code_.kt"]
import kotlinx.html.*

// The talk. Every figure is a box beside this one, named as in figureBeside(...).
presentation(title = "Mojo in six boxes") {
    step("Mojo in six boxes", id = "opening") {
        audience {
            +"""
                # Mojo in six boxes

                Mojo reads like Python and compiles to machine code. Here are six programs, each
                asking a little more of it than the last: a loop, a type, a plant, a flock, a
                chemical reaction and half a million points.

                Every figure is live. Drag its sliders, or open its box and change it.""".md
            p(classes = "muted") {
                +"Mojo is Modular's language, mojolang.org. Words and figures made in Field."
            }
        }
        markdownNote(
            "Six small programs, simplest first. The first figure compiles as its slide comes up. [[next]]",
        )
    }

    section("The language") {
        step("A loop", id = "loop") {
            audience {
                figureBeside("collatz") {
                    +"""
                        ## A loop

                        Halve an even number. Triple an odd one and add one. Every number anyone
                        has tried ends at 1, and nobody has proved that they all do.

                        ```
                        def collatz(start: Int) -> Int:
                            var n = start
                            var steps = 0
                            while n != 1:
                        ```

                        A function says what it takes and gives back. Inside it, Mojo works the
                        types out.""".md
                }
            }
            control("collatz", "starts to try", 100.0)
            cue("Try 100,000") { control("collatz", "starts to try", 100_000.0, glideMs = 4000) }
            markdownNote(
                "The line is the longest journey found. Next tries every start up to 100,000, again and again. [[back]] [[next]]",
            )
        }
        step("A type of your own", id = "struct") {
            audience {
                figureBeside("mandelbrot") {
                    +"""
                        ## A type of your own

                        A **struct** is a few values with their own arithmetic. This one is a
                        complex number: two floats, and what + and × mean for them.

                        ```
                        struct Complex:
                            var re: Float64
                            var im: Float64
                        ```

                        So the Mandelbrot set's rule is written as it is in a book:

                        ```
                        z = z * z + c
                        ```""".md
                }
            }
            control("mandelbrot", "zoom", 0.0)
            control("mandelbrot", "most steps", 64.0)
            cue("Zoom in") {
                control("mandelbrot", "zoom", 7.0, glideMs = 6000)
                control("mandelbrot", "most steps", 200.0, glideMs = 6000)
            }
            markdownNote("Each character is one point. Next zooms in 128 times. [[back]] [[next]]")
        }
        step("A plant from two rules", id = "plant") {
            audience {
                figureBeside("plant") {
                    +"""
                        ## A plant from two rules

                        Start with X. Swap every letter for its rule, and do it again.

                        ```
                        X  →  F+[[X]-X]-F[-FX]+X
                        F  →  FF
                        ```

                        Then walk along the result: F draws, + and − turn, [ remembers this spot
                        and ] goes back to it.

                        The rules are a dictionary, the remembered spots a list, and the drawing
                        is Field's.""".md
                }
            }
            control("plant", "depth", 1.0)
            control("plant", "angle", 25.0)
            cue("Grow") { control("plant", "depth", 5.0, glideMs = 4000) }
            cue("Open the branches") { control("plant", "angle", 50.0, glideMs = 3000) }
            markdownNote("Next grows it one round at a time; the one after opens the branches. [[back]] [[next]]")
        }
    }

    section("Every frame") {
        step("Three hundred birds", id = "flock") {
            audience {
                figureBeside("flock") {
                    +"""
                        ## Three hundred birds

                        Field calls `update` once a frame. Every bird looks at every other, which
                        is 90,000 pairs each time.

                        ```
                        var me = b.load[4](i * 4)
                        ```

                        One bird is one **SIMD vector**: its position and velocity, four floats
                        that load and add together.

                        The birds live in a buffer that Field keeps. Change the code, launch it
                        again, and they fly on from where they were.""".md
                }
            }
            control("flock", "alignment", 0.0)
            cue("Fly together") { control("flock", "alignment", 2.0, glideMs = 1500) }
            markdownNote(
                "With alignment at 0 they clump. Next has each bird steer the way its neighbours do. [[back]] [[next]]",
            )
        }
    }

    section("With Kotlin") {
        step("Kotlin calls Mojo", id = "reaction") {
            audience {
                figureBeside("reaction") {
                    +"""
                        ## Kotlin calls Mojo

                        Two chemicals spread, and one feeds on the other. That is all it takes to
                        draw a maze.

                        ```
                        kernels["gray_scott"](u, v, ...)
                        ```

                        A Mojo box called **kernels** does the arithmetic, eight cells at a time.
                        A Kotlin box calls it, forty steps a frame, and shows the picture.

                        The grids sit in buffers that both can reach, so calling costs no copying.""".md
                }
            }
            control("reaction", "feed", 0.055)
            control("reaction", "kill", 0.062)
            cue("Another pattern") {
                control("reaction", "feed", 0.03, glideMs = 3000)
                control("reaction", "kill", 0.062, glideMs = 3000)
            }
            markdownNote(
                "Give the maze a few seconds to fill. Next feeds it less, and the walls break up. [[back]] [[next]]",
            )
        }
        step("Half a million points", id = "attractor") {
            audience {
                div(classes = "field-figure-beside") {
                    div(classes = "field-figure-text") {
                        +"""
                            ## Half a million points

                            Each point is pushed along x by the sine of its y, along y by the sine
                            of its z, and along z by the sine of its x.

                            ```
                            p.shuffle[1, 2, 0, 3]()
                            ```

                            That one line lines them up, so all three pushes are one sine. Wherever
                            the points begin, they fall onto the same tangled shape: **Thomas'
                            attractor**.

                            Mojo moves them and counts how many land on each pixel. Kotlin adds the
                            colour.""".md
                    }
                    div(classes = "field-figure-column") {
                        style = "flex-direction:column;gap:20px"
                        figure("attractor")
                        figure("thomas", "controls", height = 110)
                    }
                }
            }
            control("thomas", "drag", 0.19)
            cue("Less drag") { control("thomas", "drag", 0.1, glideMs = 4000) }
            markdownNote("Next lowers the drag, and the shape opens out into ribbons and loops. [[back]] [[next]]")
        }
    }

    step("Your turn", id = "your-turn") {
        audience {
            +"""
                ## Your turn

                - Change a number in **flock** while the birds are flying, and launch it again.
                - Give **plant** a rule of your own.
                - Launch **window**, then **cloud**, and the graphics card draws the same half a
                  million points.
                - Field's documentation has a page on all of this: **Mojo in a Box**.""".md
            p(classes = "muted") {
                +"Mojo is Modular's language, mojolang.org. Words and figures made in Field."
            }
        }
        markdownNote("The end. [[back]] [[finish]]")
    }
}.arrangeBoxes().present()
````

