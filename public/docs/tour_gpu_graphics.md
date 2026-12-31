# Graphics on the GPU

The "4" in Field·4 is its Vulkan renderer, driven from boxes. Write a few lines of Kotlin, launch
the box, and you can change the picture while it runs. You'll also write shaders in box properties;
the result usually appears in a native window, though you can draw into an output panel too.

For the native window you'll need a working Vulkan driver and a desktop session. Welcome's
**Vulkan** panel can check the machine; [installation](installation.md) has platform details.
If you haven't connected boxes yet, [Connecting Boxes](tour_connecting_boxes.md) shows the gesture
used below. The [first graphics starting point](first_steps.md#next-a-native-graphics-window) is a
shorter way to open a window and draw a triangle.

## A renderer, and a box beneath it

The [renderer transcript](agent_transcripts.md#graphics_renderer_launch) creates and launches
the parent box for you. Connect your first drawing box beneath it.

One box opens the window and runs the frame loop. Its code publishes the window and the renderer
as properties, builds them once, and starts the renderer:

```diffstatic {data-lang=kotlin}
prop<Window>(window)
prop<Renderer>(renderer)

once.renderer {
    window = Window("Field")
    Renderer(window)
}

start(renderer::run)
```

`once.renderer { }` keeps the renderer across re-runs, so running this box again does not open a
second window. Every box you connect beneath it (select the renderer box, then the new box, and
press `g`) can use `renderer` directly, the same way a child box sees any property its parent
publishes. The canonical_graphics starting point (**Welcome → Starting points →
canonical_graphics**) already has this box, named **window**; launch it first.

The **first-graphics** starting point from [First steps](first_steps.md#next-a-native-graphics-window)
is this pair: the renderer box with its code open on the right, and the box beneath it, joined by the
arrow `g` draws.

![Two connected boxes, 1 · Launch the renderer above 2 · Launch the triangle, joined by an arrow from the renderer down to the box beneath it; the renderer's Kotlin is open on the right](assets/first_steps/first-graphics.png)

## A shader-driven result

This box draws one square that covers the window, and lets its fragment shader decide every pixel.
The box has three properties: `code` (the Kotlin below), and `vertex` and `fragment`, the two
shaders.

```diffstatic_runner {data-lang=kotlin screenshot="assets/tour_gpu_graphics/rings.png" alt="a native render window filled edge to edge with concentric rings around its centre, alternating mid blue and pale gold with soft gradients between them, stretched into ellipses by the wide window" wait="1" timeout="90" capture="native-window" native-wait-frames="8" trim-native=true graphics-context=true embed=true name="tour-gpu-rings" source-box="assets/tour_gpu_graphics/rings" source-box-properties="vertex,fragment" source-box-wait="0.1"}
val started = AnimationClock.nowSeconds()

renderer += moduleHere {
    +Mesh("square") {
        // four corners in clip space, where the window runs from -1 to 1, and two triangles spanning the corners
        set(4, 2) {
            pos.add(-1, -1, 0, 1, -1, 0, 1, 1, 0, -1, 1, 0)
            tc.add(0, 0, 1, 0, 1, 1, 0, 1)
            tri.add(0, 1, 2)
            tri.add(0, 2, 3)
        }
        // read once per frame, and handed to the shader as `pc.time`
        time = { AnimationClock.nowSeconds() - started }
    }
}
```

`moduleHere { }` makes a draw pipeline from this box's `vertex` and `fragment` properties, and
`renderer += ...` puts it on screen. The names inside `set(4, 2) { }` are not part of a library:
`pos` and `tc` exist because the vertex shader declares those two inputs, and `tri` is the index
buffer every mesh has. Here is the vertex shader, the box's `vertex` property:

```diffstatic {data-lang=glsl}
#version 450
layout (location = 0) in vec3 pos;
layout (location = 1) in vec2 tc;

layout (location = 1) out vec2 ftc;

void main()
{
    gl_Position = vec4(pos, 1);
    ftc = tc;
}
```

`time` comes from the fragment shader, shown below, the same way. It is a member of the shader's
push constants, the small block of values the CPU hands the shader fresh each frame, so the mesh gets a `time` property, and the function assigned to it is called every frame: here,
seconds since the box ran. The shader declares a `float`, and Field narrows the `Double` to it as it
writes the value. The clock is the `AnimationClock` from
[Frames and the Animation Loop](animation_time_model.md), so the rings drift outward at the same rate live and in a recording.

```diffstatic {data-lang=glsl}
#version 450
layout(location = 0) out vec4 uFragColor;
layout(location = 1) in vec2 ftc;

layout(push_constant) uniform constants {
    float time;
} pc;

void main()
{
    vec2 p = ftc * 2.0 - 1.0;
    float r = length(p);
    float rings = 0.5 + 0.5 * sin(24.0 * r - 3.0 * pc.time);
    vec3 col = mix(vec3(0.05, 0.10, 0.30), vec3(1.0, 0.65, 0.25), rings);
    uFragColor = vec4(col, 1.0);
}
```

## A live edit

Shaders are properties like any other, and editing one is a live edit. Open the box's `fragment`
property and add the angle around the centre to the line that makes the rings:

```diffstatic {data-lang=glsl}
    float rings = 0.5 + 0.5 * sin(24.0 * r - 3.0 * pc.time + 5.0 * atan(p.y, p.x));
```

Press ++alt+enter++ in the GLSL editor and the rings become a five-armed spiral, still turning. You do
not need to run the box again: Field recompiles the shader in place, the window stays open, and
the renderer keeps its frame loop.

```diffstatic_runner {data-lang=kotlin screenshot="assets/tour_gpu_graphics/spiral.png" alt="the same full-window blue and gold pattern, now a five-armed spiral winding out from the centre instead of concentric rings" wait="1" timeout="90" capture="native-window" native-wait-frames="8" trim-native=true graphics-context=true embed=true hidden=true name="tour-gpu-spiral" source-box="assets/tour_gpu_graphics/spiral" source-box-properties="vertex,fragment" source-box-wait="0.1"}
val started = AnimationClock.nowSeconds()

renderer += moduleHere {
    +Mesh("square") {
        set(4, 2) {
            pos.add(-1, -1, 0, 1, -1, 0, 1, 1, 0, -1, 1, 0)
            tc.add(0, 0, 1, 0, 1, 1, 0, 1)
            tri.add(0, 1, 2)
            tri.add(0, 2, 3)
        }
        time = { AnimationClock.nowSeconds() - started }
    }
}
```

## Which lines ran

Field can count how often each line of a shader runs. Press ++f1++ in the GLSL editor and choose **Toggle Live Line
Heat**: every line gets the number of times the last frame reached it, over all the pixels, and the busiest lines
turn red in the margin.

This shader draws a ring of stones standing in water. For each pixel, `walk` moves along a ray one step at a time until
it meets a stone, and after 45 steps it gives up. In the film one number is edited, so that each step goes a quarter as
far. When the shader runs again, a hundred times as many rays end at `return GAVE_UP`, and the stones they should have
met are missing from the picture. Then the number is put back:

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="900x540" clip="0,6,900,474" hide-toasts=true video="assets/tour_gpu_graphics/lines-that-ran.mp4" macro-file="../../dev_docs/agents/transcripts/shader_line_counts.yaml" fps="12" padding="0" wait="0" timeout="240" embed=true hidden=true name="tour-gpu-line-counts" alt="A stone circle in water at sunset, turning, beside the GLSL function walk, with a count after each line and coloured line numbers. The editor changes t += 0.8 * d to 0.2 and runs it. Most of the stones vanish and the count on return GAVE_UP rises from about 19 thousand to nearly 2 million. The number goes back to 0.8, and the stones and the smaller count return. No line of code moves as the counts change."}
prop<Renderer>(renderer)
val stones = named("the stones")
// only the stones in view, with room for the picture under the box
for (name in ["renderer", "which pixels, from code", "a sum you can check"]) named(name).frame =
    Rect(24.0, -3000.0, 340.0, 110.0)
stones.frame = Rect(24.0, 24.0, 280.0, 50.0)
ui.openEditor("slc_stones", "fragment")
ui.eval(
    """
    const c = document.querySelector(".monaco-editor-container")
    Object.assign(c.style, {width:"570px", height:"540px", top:"0px", right:"0px", left:"auto", bottom:"auto", transform:"none"})
    window.globalEditor.layout()
    return true""".trimIndent(),
)
fun panels(open: String, shut: String) =
    ui.eval(
        """
    const box = [...document.querySelectorAll(".box")].find(b => b.uid === "slc_stones")
    const api = [...box.querySelectorAll("*")].find(e => e.__disclosureAPI).__disclosureAPI
    api.close("$shut"); api.open("$open"); api.setSize("$open", 292, 190)
    return true""".trimIndent(),
    )
// the ring's fastest turn, half a radian a second: once round in 754 frames, which is the length of the film
panels("walk", "window")
ui.pause(800)
val at =
    ui.eval(
            "const v = [...document.querySelectorAll('.box')].find(b => b.uid === 'slc_stones').querySelectorAll('[data-slider-id] .field-slider-visual')[1]; const t = v.querySelector('.slider-thumb').getBoundingClientRect(); return [t.x + t.width / 2, t.y + t.height / 2, v.getBoundingClientRect().right + 20];",
        )
        .toString()
val (x, y, right) = at.trim('[', ']').split(",").map { it.trim().toDouble() }
ui.moveMouse(x, y)
ui.mouseDown()
ui.moveMouse(right, y, steps = 8)
ui.mouseUp()
ui.pause(500)
val turning =
    ui.eval("return document.querySelectorAll('[data-slider-id]')[1].getAttribute('aria-valuenow')").toString()
check(turning.trim('"').toDouble() == 0.5) { "turning is $turning" }
// the window's own picture beside the editor, and the counts: a paused script does not run the hook that sends them
fun picture() = stones.snapshotWindow(stones.renderer, frames = 1, width = 680)
var latest = picture()
var turned = 0
val drawnAt = ArrayList<Long>()
var next = System.nanoTime()
stones.launchFrames(
    loop {
        turned++
        drawnAt += System.nanoTime()
        // sixty frames a second, which is what the ring's turning assumes
        next = maxOf(next + 1_000_000_000L / 60, System.nanoTime())
        Thread.sleep((next - System.nanoTime()).coerceAtLeast(0L) / 1_000_000L)
        if (latest.isCompleted) latest = picture()
        if (turned % 15 == 0) afield.runtime.bytecode.LineHeat.publish()
    },
    strand = "film",
)
ui.pause(1500)
panels("window", "walk")
ui.eval(
    """
    const e = window.globalEditor
    LineHeatmap.setVisible(e, "live", true)
    window.localStorage.removeItem("afield.lineHeatmap.liveLineHeat.visible")
    return true""".trimIndent(),
)
ui.pause(2500)
// frame the function, and keep it framed when the page is resized for the film
ui.eval(
    """
    const e = window.globalEditor
    const line = e.getModel().getValue().split("\n").findIndex(l => l.startsWith("float walk(")) + 1
    const pin = () => { const y = e.getTopForLineNumber(line) - 4; if (Math.abs(e.getScrollTop() - y) > 1) e.setScrollTop(y) }
    pin(); e.onDidScrollChange(pin); e.onDidLayoutChange(pin); e.focus()
    return line""".trimIndent(),
)
ui.pause(1500)
// the film starts here
val began = turned
fun until(frame: Int) {
    while (turned - began < frame) ui.pause(8)
}
fun change(from: String, to: String, at: Int) {
    until(at)
    ui.eval(
        """
        const e = window.globalEditor
        const found = e.getModel().findMatches("t += 0.$from * d;", false, false, true, null, false)[0].range
        const column = found.startColumn + "t += 0.".length
        e.setSelection({startLineNumber: found.startLineNumber, startColumn: column, endLineNumber: found.startLineNumber, endColumn: column + 1})
        return true""".trimIndent(),
    )
    until(at + 45)
    ui.type(to)
    until(at + 110)
    ui.press("Alt+Enter")
}
change("8", "2", at = 60)
change("2", "8", at = 430)
// once round from the film's first frame, which is a little before this script began
val opened = checkNotNull(ui.filmStartNanos())
val first = drawnAt.count { it < opened }
while (turned < first + 754) ui.pause(8)
```

[Which lines ran](field_probes.md#which-lines-ran) explains what the counts mean, and how to light up the pixels that reach
a line.

## Geometry and a camera

The square was drawn straight into the window's own coordinates. Geometry you want to look at from
somewhere goes through a `Camera` instead. This box builds a 60 × 60 grid of vertices, lifts each
one by a wave, colours it by its height, and joins neighbours into triangles:

```diffstatic_runner {data-lang=kotlin screenshot="assets/tour_gpu_graphics/surface.png" alt="a rippling surface seen from above and in front in a native render window, a grid of hills and hollows shaded from blue in the hollows through lavender to orange on the crests, receding in perspective against black" wait="1" timeout="90" capture="native-window" native-wait-frames="8" trim-native=true graphics-context=true embed=true name="tour-gpu-surface" source-box="assets/tour_gpu_graphics/surface" source-box-properties="vertex,fragment" source-box-wait="0.1"}
val camera = Camera()
camera.at = vec(0, 5, 9)

val n = 60

renderer += moduleHere {
    +Mesh("surface") {
        // the projection and view matrices, read by the vertex shader as `pc.p` and `pc.m`
        p = camera.p
        m = camera.m

        set(n * n, 2 * (n - 1) * (n - 1)) {
            for (j in 0 until n) for (i in 0 until n) {
                val x = (i / (n - 1.0) - 0.5) * 8
                val z = (j / (n - 1.0) - 0.5) * 8
                val y = 0.8 * Math.sin(1.3 * x) * Math.cos(1.1 * z)
                val h = 0.5 + 0.6 * y
                pos.add(x, y, z)
                col.add(h, 0.35, 1 - h, 1)
            }
            // two triangles for each square of the grid
            for (j in 0 until n - 1) for (i in 0 until n - 1) {
                val a = j * n + i
                tri.add(a, a + 1, a + n)
                tri.add(a + 1, a + n + 1, a + n)
            }
        }
    }
}
```

The vertex shader now declares a colour input as well as a position, so the mesh has `col` beside
`pos`. It also takes the camera's two matrices as push constants, giving the mesh `p` and `m`:

```diffstatic {data-lang=glsl}
#version 450
layout (location = 0) in vec3 pos;
layout (location = 1) in vec4 col;
layout (location = 0) out vec4 fcol;

layout(push_constant) uniform matrices {
    mat4 p;
    mat4 m;
} pc;

void main()
{
    gl_Position = pc.p * pc.m * vec4(pos, 1);
    fcol = col;
}
```

Move `camera.at` and run the box again to look from somewhere else. Change the wave, or `n`, and the
surface is rebuilt.

## Drawing into the box itself

In Field's desktop app a renderer can also draw into a box's output panel, so the live picture sits
next to its code instead of in a separate window. An `ElectronRTTView` is that picture: a 640 × 360
image the renderer draws into each frame, streamed to the panel. Give it the module from before, and
the spiral turns inside the box:

```diffstatic_runner {data-lang=kotlin video="assets/tour_gpu_graphics/spiral-panel.mp4" alt="a box's output panel holding a 640 by 360 view of the blue and gold five-armed spiral, turning steadily, with a line of small grey frame timings under it" capture="box" capture-profile="macos-electron" graphics-context=true open-outputs="true" wait-output="true" wait-output-kind="display" duration="6" fps="20" wait="3" w="760" h="60" x="24" y="180" timeout="300" embed=true name="tour-gpu-panel" source-box="assets/tour_gpu_graphics/spiral" source-box-properties="vertex,fragment" source-box-wait="0.1"}
import afield.media.stream.ElectronRTTView

val view = ElectronRTTView(640, 360)
val started = AnimationClock.nowSeconds()

view +=
    "content" to
        moduleHere {
            +view
            +Mesh("square") {
                set(4, 2) {
                    pos.add(-1, -1, 0, 1, -1, 0, 1, 1, 0, -1, 1, 0)
                    tc.add(0, 0, 1, 0, 1, 1, 0, 1)
                    tri.add(0, 1, 2)
                    tri.add(0, 2, 3)
                }
                time = { AnimationClock.nowSeconds() - started }
            }
        }

display("main", view.html())
```

`+view` inside `moduleHere { }` sends the module's drawing into the view instead of the window,
`view += ...` attaches the module to it, and `display` puts the view in the box's `main` output.
A web browser, including Field's HTTP mirror, shows a message in place of the frames.

## Lighting a flat drawing

Not everything on the GPU needs a shader from you. `LitDrawing` takes lines, some of them lamps, some
walls and some coloured glass, and lights them again every frame. Beneath the same renderer box:

```diffstatic {data-lang=kotlin}
import afield.graphics.lighting.*

val light = LitDrawing(900, 600)
light.installInto()

loop {
    val t = AnimationClock.nowSeconds()
    light.draw {
        wall(FLine().moveTo(450, 100).lineTo(450, 500))
        lamp(450 + 300 * cos(t), 300 + 200 * sin(t), radius = 12, brightness = 30)
    }
}
```

With a house for a drawing, and some insects that ask it how bright they are:

<video controls autoplay loop muted playsinline style="width: min(100%, 660px);">
	<source src="assets/drawn_light/house.mp4" type="video/mp4">
</video>

[Light a Drawing](drawn_light.md) has the house, and how the light is found.

## Dust in a current

`currentHere` gives a shader a flow that you have drawn. The shader includes it by name and asks it which way to go:

```diffstatic {data-lang=kotlin}
import afield.simulation.flow.*

val stroke = fline {
    moveTo(130, 620)
    cubicTo(120, 80, 560, 40, 610, 380)
}
val river = currentAlong(stroke, speed = 170, width = 80)
currentHere("river") { river }
```

```diffstatic {data-lang=glsl}
#include "currents/river"

vec2 v = river_velocity(p);
```

Here are 65,536 grains in one. Drag in the window and you add another stream:

<video controls autoplay loop muted playsinline style="width: min(100%, 660px);">
	<source src="assets/drawn_currents/dust.mp4" type="video/mp4">
</video>

[Draw a Current](drawn_currents.md) has the whole of it.

## Where to go from here

- [Field 4 Graphics](afield_four_graphics.md) is the full walkthrough: buffers, cameras, compute
  shaders and particles, textures, glTF, render-to-texture and blur, each with its picture.
- [canonical_graphics](offline.html?file=assets/canonical_graphics/metadata.edn) is that
  walkthrough's document: one box per lesson, each with its code, its shaders and the picture its
  window drew. Open **Welcome → Starting points → canonical_graphics** in Field to run them.
- [Arc Survey](afield_four_graphics.md#arc-survey-on-apple-silicon) shows task and mesh shaders
  choosing how to draw a changing 3D stroke on Apple silicon.
- [Graphics in an Output Area](four_in_output_areas.md) has more on the view in the panel: sizes,
  re-running, sharing it between boxes, and Linux.
- [Paint a shader by face](solid_notation.md#paint-a-shader-by-face) colours a solid by which piece of
  the expression made each pixel, and inks its edges.

Next on the Tour, [Looking at Data](tour_data.md) starts with values you can inspect in a box and
works up to a live GPU probe.

## See also

[Satellites and orbits](satellites.md) uses GPU drawing to show trajectories in motion.
