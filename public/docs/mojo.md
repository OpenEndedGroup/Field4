# Mojo in a Box

[Mojo](https://mojolang.org) is Modular's systems language: Python's shape, with types, structs,
SIMD vectors and ownership, compiled ahead of time to machine code. Run a Mojo box and Field
builds a shared library with Mojo's own compiler, loads it into Field's process and calls it. A build takes a second or two. Field caches
the library, so you can run the same code again (or undo an edit and run it) without recompiling.

A Mojo box can print, put HTML in its output, draw, make sliders, and run every frame when
launched. It shares memory with Kotlin boxes, and a Kotlin box can call the functions it exports.
Field is written against **Mojo 1.3**.

## Installing Mojo

Field does not ship Mojo. Mojo installs as a Python package, and Field looks for it in an
environment of its own under `~/.afield/mojo`. The setup tool installs it there: run
`./field.sh --setup`, tick **Mojo 1.3 boxes**, and answer `BUILD`. That runs
`./gradlew prepareMojo`, which you can also run on its own. By hand it is:

```diffstatic {data-lang=bash}
uv venv ~/.afield/mojo/.venv && uv pip install --python ~/.afield/mojo/.venv 'mojo>=1.3,<1.4'
```

That works on macOS (Apple silicon) and Linux. Field looks first for the executable named by
`-Dafield.mojo` or `AFIELD_MOJO`, then in `~/.afield/mojo`, then for a `mojo` on the `PATH` it was
started with (a pixi or conda environment). A Mojo other than 1.3 still runs, with a warning above
the box's output. Until you install Mojo, the box prints the installation command above. You
can still use the rest of Field.
Field's welcome page lists Mojo under *Languages* with the version it found.

## Making a Mojo box

Set a box's Main Language to **Mojo** (the command palette's *Set Main Language: Mojo*) and the
boxes connected under it are Mojo boxes. The root itself stays Kotlin. To start from a working
pair, press ++cmd+t++ and insert the `mojo-cell` [template](templates.md#templates-that-come-with-field).

A Mojo box is Mojo with one liberty: statements can stand at the top level, the way they do in a
Python script. Field gathers them, in order, into the body of a `main` it writes for you, and leaves
`def`, `struct`, `from ... import` and `comptime` where they are. So `var` at the top level is local
to the run, and a function can be defined below the line that calls it.

```diffstatic_runner {data-lang=mojo screenshot="assets/mojo/hello.png" capture="editor" outputs="inline" requires="mojo" wait="3" padding="10" timeout="240" embed=true name="mojo-hello" w="900" h="300" alt="A Mojo box in Field's editor: a function sq that squares a Float64, then a loop adding up the squares of 0 to 9 into total, then print('sum of squares', total). Under the code the box's output reads 'sum of squares 285.0'."}
def sq(x: Float64) -> Float64:
    return x * x

var total = 0.0
for i in range(10):
    total += sq(Float64(i))
print("sum of squares", total)
```

A box with no top-level statements that defines `main()` runs `main()`, so a file written for
`mojo run` runs unchanged.

Above the output, a one-line row says what the run cost: *compiling…* while the compiler works,
then *Mojo 1.3.0 · compiled in 1.6 s*, or *Mojo 1.3.0 · cached build* when nothing changed.

**Running a selection** compiles the selection together with the rest of the box's declarations,
so a selected line can call the box's functions. A selection that is a single expression is printed:
select `sq(12.0)` and run it, and the output says `144.0`.

## When it doesn't compile

Mojo's errors land on the box's own lines, with the compiler's notes folded into the message, and
its warnings are underlined. Field maps the compiler's line numbers back to the code you're editing.

```diffstatic_runner {data-lang=mojo screenshot="assets/mojo/error.png" capture="editor" outputs="inline" requires="mojo" expect-error=true wait="3" padding="10" timeout="240" embed=true name="mojo-error" w="900" h="240" alt="A four-line Mojo box whose last line prints y plus total. The editor marks that line in red with Mojo's message: use of unknown declaration 'total'."}
def twice(x: Int) -> Int:
    return 2 * x

var y = twice(21)
print(y + total)
```

A box that raises (`raise Error("...")`) stops there, and the message is marked on the box.

Mojo's language server also checks the code as you type. About half a second after you stop
typing it underlines errors, such as an unknown name or a `String` where an `Int` belongs. Hover
over the underline for the message. Running the box replaces those marks with the compiler's own.

## Completion

Completion comes from Mojo's own language server, `mojo-lsp-server`, which installs with the
compiler. Type `.` after a value and you get its real members: a `Buffer`'s `load`, `store` and
`fill`, a `String`'s methods, everything in `std.math`, the fields and methods of a `struct` the box
declares. Plain names come from the box itself, Field's prelude and the standard library, and the
prelude's carry a line of documentation. The server is sent the module Field is about to build
rather than the box, so it reads the same code the compiler does. Without the server, completion
falls back to a fixed list of the prelude, common standard-library names and keywords.

Hover over a name for what the server knows about it: a function's signature and docstring (the
box's own `def`s included), a variable's type, a `struct`'s traits and documentation, the standard
library's documentation for `sin` or `String.upper`. With the cursor on a name, the signature also
appears in the editor's bottom-left corner.

Typing a call shows its signature, with the parameter you are on highlighted: `l.circle(` shows
`def circle(mut self, x: Float64, y: Float64, r: Float64)` with `x` lit, and each `,` moves on.

**Go to definition** (++f12++ or ++cmd++-click) jumps to where a name is defined: a `def`, `struct` or
`var` in the box, on the box's own line. A name from the prelude (`Lines`, `buffer`, `slider`) opens
`field.mojo` in a peek view at its definition, docstring included. The standard library ships
compiled, so its names have no source to go to; hover shows their documentation instead.

```diffstatic_runner {data-lang=kotlin capture="ui" region="editor" capture-box="mojo_definition" screenshot="assets/mojo/definition.png" transcript="assets/transcripts/mojo_definition_setup.yaml" requires="mojo" padding="6" wait="0" timeout="180" embed=true hidden=true name="mojo-definition" alt="A Mojo box in Field's editor, with Go to definition used on Lines in var l = Lines(). A peek view has opened under that line, framed in black, showing field.mojo at struct Lines: its docstring, then its fields. The rest of the box's code continues below the peek."}
// The setup transcript makes the Mojo box; the language server needs no run, only the code.
ui.openEditor("mojo_definition")
ui.pause(900)
ui.waitForSelector(".monaco-editor", 15000.0)
ui.clickSelector(".monaco-editor")
ui.pause(300)
// The caret on `Lines` in `var l = Lines()`, then Go to definition, as F12 does.
ui.eval(
    """
    const monacoApi = window.globalMonaco || window.monaco
    const editor = monacoApi.editor.getEditors().find(e => e.getModel() && e.getModel().getLanguageId() === "mojo")
    const line = editor.getModel().getLinesContent().findIndex(t => t.includes("Lines()")) + 1
    const column = editor.getModel().getLineContent(line).indexOf("Lines()") + 2
    editor.focus()
    editor.setPosition({ lineNumber: line, column: column })
    editor.trigger("docs", "editor.action.revealDefinition", {})
    return "line " + line""".trimIndent(),
)
ui.waitForSelector(".peekview-widget .preview .view-line", 20000.0)
ui.pause(1200)
```

## What a Mojo box can reach

Field's prelude, `field.mojo`, is imported into every box. Its names:

| Name | What it does |
| --- | --- |
| `print(...)` | Writes to the box's output, as `print` does in Kotlin, not to Field's terminal. |
| `display(html)`, `display(channel, html)` | Sets an output panel to HTML: `output` unless you name another. |
| `buffer(name, count)` | A `Float32` array Field owns, shared by name with every other box and kept across runs. |
| `number(name, default)`, `set_number(name, v)` | Read and write the box's numeric properties; a read looks up through its parents. |
| `slider(name, lo, hi, initial)` | A slider in the box's output that writes property `name`; returns its value now. |
| `Lines()`, `show(lines)` | A drawing, shown as Field lines in the `lines` panel. |
| `frame()`, `now()` | Field's frame counter, and seconds since Field started. |

Everything else is Mojo's own standard library: `from std.math import sin`, `List`, `SIMD`, `Dict`.

## Drawing and sliders

`Lines()` is a drawing you add to: `move_to`, `line_to`, `cubic_to`, `circle` and `close`, and
`color(r, g, b, a)`, `thickness(t)` and `filled()` for the style of the current line. `new_line()`
starts another line with a style of its own. `show(lines)` displays it, fitted to its panel.
`show(lines, w=640, h=360)` gives the picture a fixed size instead: a rectangle from 0, 0 to
640, 360 pixels, wherever the lines are in it.

The names follow [Lua in a Box](lua.md), so a drawing moves between the two languages with little
change. `slider` puts a control in the box's output. Moving it sets the box's property and runs the box
again from the build it already has, so dragging redraws without the compiler. Call `slider` as many
times as you like: they share one panel, in the order the box made them.

```diffstatic_runner {data-lang=mojo screenshot="assets/mojo/rose.png" capture="box" open-outputs=true trim=true requires="mojo" wait="3" wait-output=true wait-output-kind="display" timeout="240" embed=true name="mojo-rose" w="820" h="80" alt="A Mojo box's output: a controls panel with one slider, PETALS, at 4, and below it a lines panel with an orange eight-petalled rose curve."}
from std.math import sin, cos, pi

def rose(k: Float64, n: Int) -> Lines:
    var l = Lines()
    l.color(0.95, 0.55, 0.2)
    l.thickness(2)
    for i in range(n + 1):
        var a = 2 * pi * Float64(i) / Float64(n)
        var r = 120 * cos(k * a)
        if i == 0:
            l.move_to(150 + r * cos(a), 150 + r * sin(a))
        else:
            l.line_to(150 + r * cos(a), 150 + r * sin(a))
    return l^

var k = slider("petals", 1, 9, 4)
show(rose(k, 1000))
```

`return l^` hands the drawing back without copying it; Mojo asks for the `^` because `Lines` owns
a list.

## Every frame: `update`

Define `update(dt: Float64)` and **launch** the box. Field calls `update` once a frame until
you stop the box. The top-level statements run once first, so a slider made there is read
in `update` with `number(name)`.

```diffstatic_runner {data-lang=mojo video="assets/mojo/orbit.mp4" duration="6" fps="20" execution="launch" capture="box" open-outputs=true trim=true requires="mojo" wait="3" wait-output=true wait-output-kind="display" timeout="300" embed=true name="mojo-orbit" w="820" h="80" alt="A launched Mojo box's output: a speed slider at 1, and a lines panel of four hundred small light-blue circles travelling along a looping Lissajous figure, redrawn every frame."}
from std.math import sin, cos

comptime N = 400

def update(dt: Float64):
    var t = now() * number("speed", 1.0)
    var l = Lines()
    l.color(0.2, 0.7, 1.0)
    for i in range(N):
        var a = Float64(i) * 0.05 + t
        l.circle(150 + 120 * cos(a * 1.3) * sin(a * 0.7), 150 + 120 * sin(a * 1.1), 2)
    show(l)

_ = slider("speed", 0, 3, 1)
```

Change the code of a launched box and launch it again: the new build takes over at the next frame.
A build that fails to compile marks its errors and leaves the old one running, so a typo never
stops the animation. Anything an `update` keeps in a `buffer` carries over to the new build, since
the buffer belongs to Field and not to the build.

## Shared buffers

Use a `buffer` to keep state across runs. You can edit and rebuild a Mojo library while the
buffer lives on in Field. Field owns the memory: `buffer("particles", 800)` returns the same floats
on every run, and to every box that asks for that name. Launch a simulation, change the code, launch
it again, and the particles are where they were. Ask for the same name with a different count,
`buffer("particles", 1000)`, and the buffer grows (or shrinks) to it, keeping the floats that fit
and starting the new ones at zero.

A `Buffer` indexes like a list, `b[i]`, and loads and stores SIMD vectors, `b.load[8](i)` and
`b.store(i, v)`. With `vectorize` from the standard library, a loop runs eight floats at a time:

```diffstatic_runner {data-lang=mojo screenshot="assets/mojo/simd.png" capture="editor" outputs="inline" requires="mojo" wait="3" padding="10" timeout="240" embed=true name="mojo-simd" w="900" h="420" alt="A Mojo box that fills a shared buffer called wave with a sine of 4096 samples, then scales it in place with vectorize, eight floats at a time, and prints the buffer, its first scaled samples and the peak. The output reads Buffer(4096 floats), then the first four values, then peak 0.5."}
from std.algorithm import vectorize
from std.math import sin

var wave = buffer("wave", 4096)
for i in range(len(wave)):
    wave[i] = sin(Float32(i) * 0.01)

def halve[width: Int](i: Int) {var wave}:
    wave.store(i, wave.load[width](i) * 0.5)

vectorize[8](len(wave), halve)

var peak: Float32 = 0
for i in range(len(wave)):
    peak = max(peak, wave[i])
print(wave, wave.load[4](1), "peak", peak)
```

The function given to `vectorize` names what it captures in braces, `{var wave}`: Mojo 1.3 has no
implicit closures. A Kotlin box reads the same memory with `mojoBuffer("wave")`, without copying. Python boxes
share memory with Kotlin the same way, through [`fieldcv` and `NumpyShared`](python_cv.md#into-the-graphics).

Indexing a `Buffer` is not checked against its length. It is raw memory, and a Mojo box runs inside
Field's process, so writing past the end can take Field down, as a bad native library can.

## Drawing a buffer with Vulkan

A `mojoBuffer` is also a Vulkan buffer. Give it to a mesh or a compute shader where you would give any
other, and the shader reads the floats Mojo wrote:

```diffstatic {data-lang=kotlin}
m.positions = { mojoBuffer("points") }
```

On a Mac nothing is copied: the shader reads Mojo's own memory, and a compute shader can write to it
for Mojo to read. `buffer(name, count)` waits for any frame that is still drawing the buffer, so a
frame never shows half of one update and half of the next. Call it inside `update`, each frame, rather
than keeping a `Buffer` from an earlier one. On Linux each frame draws from a copy instead, and what a
shader writes does not come back.

## Kernels on the GPU

A Mojo box can run on the GPU too. That needs one more of Modular's packages, about 75 MB:

```diffstatic {data-lang=bash}
./gradlew prepareMojoGpu
```

A Mac also needs Apple's Metal compiler, which Xcode downloads separately (about 840 MB) with
`xcodebuild -downloadComponent MetalToolchain`. A box that is missing either says so on its
`import` line.

A *kernel* is a function the GPU runs once for each index, many at a time. This box, `swarm`, moves two
million points along Thomas' attractor. `step` moves one of them, and `gpu_run[step](N, ...)` runs it for all `N`:

```diffstatic {data-lang=mojo}
from field_gpu import *
from std.math import sin
from std.random import random_float64

comptime N = 2_000_000

# One point's step. The GPU runs it for all of them.
def step(points: Floats, drag: Float32):
    var i = global_idx.x * 4
    var x = points[unsafe_offset=i]
    var y = points[unsafe_offset=i + 1]
    var z = points[unsafe_offset=i + 2]
    points[unsafe_offset=i] = x + (sin(y) - drag * x) * 0.03
    points[unsafe_offset=i + 1] = y + (sin(z) - drag * y) * 0.03
    points[unsafe_offset=i + 2] = z + (sin(x) - drag * z) * 0.03

def update(dt: Float64) raises:
    gpu_run[step](N, gpu_buffer("swarm", N * 4), Float32(number("drag", 0.16)))

_ = slider("drag", 0.05, 0.33, 0.16)

var points = buffer("swarm", N * 4)
for i in range(N * 4):
    points[i] = Float32(random_float64(-3, 3))
```

`gpu_buffer` is the same memory as `buffer`, so the last lines can fill it on the CPU and nothing
has to be sent across. Inside the kernel it is a `Floats`, and `global_idx.x` is the index. A kernel cannot take
an `Int` or a `Float64`, so pass numbers as `Int32` or `Float32`.

A Kotlin box under a [`Renderer`](afield_four_graphics.md) draws the points from that memory:

```diffstatic_runner {data-lang=kotlin screenshot="assets/mojo/swarm.png" capture="native-window" native-wait-frames="300" trim-native=true max-width="1600" requires="mojo-gpu" wait="1" timeout="300" embed=true macro-file="../../dev_docs/agents/transcripts/docs_capture/mojo_gpu.yaml" name="mojo-swarm" alt="A Field render window: two million points drawn as translucent ribbons that loop and cross on black, blue where the points move slowly and orange where they move fast."}
:::fold imports
import org.lwjgl.vulkan.VK10.*
:::endfold

val count = 2_000_000
val swarm = mojoBuffer("swarm", count * 4)

val module = moduleHere {
    primitiveType = points
    depthTest = false
    blend = true
    srcColor = VK_BLEND_FACTOR_SRC_ALPHA
    dstColor = VK_BLEND_FACTOR_ONE
}
val m = Mesh()
module += m named "swarm"
renderer += module

var turn = 0.0
m.positions = { swarm }
m.turn = { turn }
m.aspect = { window.width / window.height.toDouble() }
m.resize(count)

loop { turn += 0.004 }
```

Its `vertex` property reads one point for each vertex and colors it by its speed:

```diffstatic {data-lang=glsl name="mojo-swarm_vertex"}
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
    vec3 pull = sin(p.yzx) - 0.16 * p;
    float c = cos(pc.turn), s = sin(pc.turn);
    vec3 q = vec3(c * p.x + s * p.z, p.y, c * p.z - s * p.x);
    float depth = q.z + 16.0;
    gl_Position = vec4(q.x * 2.2 / pc.aspect, q.y * 2.2, 0.5 * depth, depth);
    gl_PointSize = 1.0;
    tint = mix(vec3(0.15, 0.4, 1.0), vec3(1.0, 0.45, 0.1), smoothstep(0.2, 1.5, length(pull)));
}
```

Launch `swarm`, then the box that makes the window, then this one. Change the kernel and launch
`swarm` again: the points keep moving under the old kernel for the few seconds the new one takes to build.
On an M1 Max one step of 500,000 points takes 0.26 ms, against 4.6 ms on one CPU core.

`gpu_run` waits for the kernel to finish. To run several in a row, pass `wait=False` to all but
the last. `gpu()` is Modular's
[`DeviceContext`](https://max.modular.com/api/mojo/max/gpu/host/device_context/DeviceContext/), for the rest of its
GPU API. If you call its `enqueue_function` yourself, `grid_dim` counts blocks of threads, not threads. Field has
run kernels on Apple silicon only; NVIDIA is untried.

## Calling Mojo from Kotlin

A Mojo function marked `@export` with the C calling convention can be called from any Kotlin box.
Write it as Mojo's own documentation does:

```diffstatic_runner {data-lang=mojo screenshot="assets/mojo/kernels.png" capture="editor" requires="mojo" wait="3" padding="10" timeout="240" embed=true name="mojo-kernels" w="900" h="240" alt="A Mojo box named kernels with one function, rms, exported with @export('rms') and abi(.c): it takes a Pointer to Float32 and a count, adds up the squares and returns the square root of their mean as a Float64."}
from std.math import sqrt

@export("rms")
def rms(xs: Pointer[Float32, MutUntrackedOrigin], n: Int) abi(.c) -> Float64:
    var total: Float64 = 0
    for i in range(n):
        var v = Float64(xs[unsafe_offset=i])
        total += v * v
    return sqrt(total / Float64(n))
```

Then, in a Kotlin box:

```diffstatic {data-lang=kotlin}
val kernels = mojo("kernels")
val xs = FloatArray(1000) { sin(it * 0.01).toFloat() }
println(kernels["rms"](xs, xs.size)) // 0.69...
println(kernels["rms"](mojoBuffer("wave"), 4096))
```

`mojo(name)` finds the Mojo box by name; `["rms"]` reads the function's Mojo signature to know how
to call it. If the Mojo box hasn't run yet, `mojo(name)` compiles it first. The handle follows the box: edit the Mojo, run it again, and the Kotlin's next call goes
to the new build, with no need to run the Kotlin again. A changed signature is read again too. `Int` takes a Kotlin integer, `Float32` and
`Float64` any number, `Bool` a Boolean, and a `Pointer` parameter takes a `mojoBuffer`, a
`MemorySegment`, or a Kotlin `FloatArray`, `DoubleArray`, `IntArray` or `LongArray`. An array is
copied in for the call and copied back afterwards, so what the Mojo function wrote is in the array.
A `mojoBuffer` is passed as it is, with no copy at all. An exported function's `print` goes to the
Mojo box's output.

## How it works

Each run, Field:

1. translates the box into a module that begins `from field import *`, keeps a map from the
   module's lines back to the box's, and adds two entry points, `field_run` and, if the box has an
   `update`, `field_update`;
2. builds it with `mojo build --emit shared-lib -O 3`, keyed by a hash of the module, the prelude,
   the Mojo version, the optimization level and the CPU architecture under `~/.afield/cache/mojo/`, so an unchanged box never compiles twice;
3. loads the library with Java's foreign-function API and calls `field_run` with a table of
   function pointers into Field. `print`, `display`, `buffer` and the rest call back through it.

A build is unloaded once nothing uses it any more: the box has run newer code, the launched loop
that was calling it has stopped, and no Kotlin call is running inside it. So a long session of edits
doesn't pile up old builds (kept loaded, a thousand of them cost about 175 MB). `AFIELD_MOJO_UNLOAD=0`
keeps every build loaded anyway.

A small box compiles in about a second, mostly the compiler starting up. Loading the build takes
under a millisecond, and a call from Field into Mojo costs about 170 ns. On an M1 Max, a vectorized
Mojo particle step over a million particles takes 0.4 ms, against 1.1–1.4 ms for the same loop as
plain JVM code. `AFIELD_MOJO_OPT=0` builds without optimization; for a box this size it compiles no faster.

The source is `src/jvmMain/kotlin/afield/lang/mojo/`: `MojoSource.kt` (the translation),
`MojoCompiler.kt`, `MojoHost.kt` (the callbacks and buffers), `MojoLanguage.kt` (the box),
`MojoBindings.kt` (Kotlin calling Mojo), and the prelude at
`src/jvmMain/resources/afield/mojo/field.mojo`, with `field_gpu.mojo` beside it for kernels and
`MojoVulkan.kt` for drawing a buffer. `MojoLsp.kt` talks to the language server for
completion, hover, signature help, go to definition and the as-you-type errors, moving positions
between the box and the module both ways. It leaves the generated entry points out of what it sends, because with them Mojo 1.3's server answered
about half its completions with nothing, and could crash re-parsing a function body that held a
half-typed name. `MojoBoxTest` drives all of it against the real compiler and server.

## Language bindings in one shot

An AI agent (Claude) wrote what this page describes in one go, from a one-line request for Mojo
boxes, "the whole soup to nuts live coding experience": the translation, the compiler driver and
its cache, the callbacks into Field, shared buffers, Kotlin calling Mojo, highlighting, the tests,
this page and its captures. Two follow-ups in the same conversation made old builds unload, after
measuring what keeping them cost, and wired in the language server. So we can effectively one-shot language and
runtime bindings in Field.

Field already has much of the infrastructure a new language needs. These are the parts that
a language binding fills in:

- a `BoxExecution`, which runs, launches and stops a box and answers completion;
- `MainLanguageRuntime`, which makes the boxes under a root speak the language;
- `NativeCapability`, which finds the toolchain and lists it on the welcome page;
- a Monaco grammar module for highlighting, and `requires=` on docs fences whose captures need the
  toolchain.

A little language that lives inside a Kotlin string needs none of these: a
[language extension](language_extensions.md) gives it an editor of its own from the browser.

Adding a language means knowing its current syntax and the behaviour of its runtime. Here the
hard parts were how Mojo 1.3 spells exports, pointers and function-pointer casts, and how its
runtime and language server behave inside a host that loads and unloads its code.

## Where to go next

- [Lua in a Box](lua.md) and [Python in a Box](python.md) are the other languages that run inside
  Field's own process; [Clojure](clojure.md) runs on the JVM itself.
- [Python and computer vision](python_cv.md#into-the-graphics) for the other way Field shares memory
  between a language and Kotlin.
- [Box output](box_output.md) for what `display` channels and panels can hold.
- [Mojo in Six Boxes](explainer_mojo.md) is a talk that goes from a loop to half a million points, with
  every figure a Mojo box you can open.
- Open questions and next builds:
    - **Textures, and NVIDIA.** Kernels write buffers; one that fills a texture still needs a copy on the
      GPU. On Linux, Mojo and Vulkan could share memory the way Field's CUDA code does.
    - **More from the language server.** It also offers references, rename, inlay hints and code
      actions; Field asks for none of these yet. Its completion does not offer a function's
      parameters (signature help shows them once the call is open), and its signatures leave out the
      docstring, which hover has.
    - **Line numbers for raised errors.** A `raise` is reported with its message but not its line;
      a debug build (`-g`) and a symbolized trace could place it.
    - **`parallelize`** moved out of Mojo's standard library into `max`; with `max` installed, the
      prelude could offer a parallel `for` over a buffer.
    - **A compiler that stays running.** Each build starts `mojo build` afresh, which is most of
      its second. [xmojo](https://github.com/AnswerDotAI/xmojo) keeps Mojo's compiler running in
      a process and adds each new cell to the code it has already compiled, behind a C API. It needs
      Modular's compiler built from source with Bazel. A function redefined in a later cell is
      called by new code, but functions that were already calling it keep the old version.
    - **Windows.** Mojo 1.3 runs on macOS and Linux only; Modular says native Windows support is
      coming, without a date.
