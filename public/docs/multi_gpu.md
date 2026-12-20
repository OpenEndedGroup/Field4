# Multi-GPU

One Field can drive several GPUs at once: a renderer on each card, every one of them an ordinary
Field renderer, and a [`GpuLink`](reference/graphics.md#gpulink-kt-gpulink) between any two that
copies buffers from one card to the other every frame. Boxes say which card each of their modules
runs on, and the same shader, in one box, can draw on all of them.

Here's what we do with two NVIDIA RTX PRO 6000 Blackwell cards driving a stereo LED wall,
one card per eye. We're working with the 12k stereoscopic LED wall at the
[Visualization Research Centre](https://vrc.hkbu.edu.hk/) at Hong Kong Baptist University.
It is four 3204x4096 outputs in a row, 12816x4096 in all, with the left eye above the right.
One card drives all the wall's outputs and the other has no display. Two documents run on it: a test card for the wall, and a million particles drawn in
stereo, simulated on one card and sent to the other.

Copies between cards go through CUDA, so `GpuLink` needs Linux and NVIDIA GPUs. Several renderers
on one machine, each on its own GPU, work wherever Vulkan does.

## A renderer on each card

A renderer box picks its GPU with `gpu =`, a [`GpuChoice`](reference/graphics.md#physicaldevice-kt-gpuchoice)
parsed from an index (`"1"`), a UUID or the card's exact name. A UUID is the dependable one,
because the order Vulkan lists cards in can change between drivers (on this machine it puts the
CPU's integrated Radeon first). This is the wall's card, from the `card A · wall` box below:

```diffstatic {data-lang=kotlin}
import afield.graphics.vulkan.device.GpuChoice

prop<Renderer>(cardA)

once.cardA {
    Renderer(wall, gpu = GpuChoice.parse("ec064e23-504c-3a44-d6ea-30be2f7af951"))
}
start(cardA::run)
```

`nvidia-smi -L` lists each card with its UUID.

The second card drives no display. Under X a GPU that drives no screen cannot present to a window,
so make its renderer with `presents = false`. It makes no window surface but runs the compute,
render-to-texture passes and links that you add to it. It still
needs a window, as a handle, which can stay hidden:

```diffstatic {data-lang=kotlin}
import afield.app.protocol.Rect
import afield.graphics.vulkan.device.GpuChoice
import org.lwjgl.glfw.GLFW

prop<Renderer>(cardB)

once.cardB {
    val handle = Window("card B", initialDimensions = Rect(0.0, 0.0, 640.0, 360.0))
    GLFW.glfwHideWindow(handle.windowHandle)
    Renderer(handle, gpu = GpuChoice.parse("f25a823e-0282-1145-7381-9eefb3fd4fa3"), presents = false)
}
start(cardB::run)
```

Each renderer box runs its own frame loop with `start(card::run)`. Field's run loop takes them in
turn, one frame of each, which is the order a link between them needs.

With two renderers in a graph, the boxes beneath them use the cards by name (`cardA`, `cardB`)
rather than the single `renderer` the [graphics lessons](afield_four_graphics.md) inherit. A module
built with `moduleHere {}` finds its renderer by looking up the graph, which, with two, finds
whichever is nearer; `moduleHere(parameters(cardA) { … })` says which:

```diffstatic {data-lang=kotlin}
val physics = computeModuleHere(parameters(cardA) {})
cardA += "physics" to physics
```

## A test card for the wall

The first document puts a test card on the wall, through the same window the particles use. It is
two boxes: `wall`, which opens the window and makes the renderer, and `test card` beneath it, which
draws the card with one fragment shader.

The wall is one X screen. The control monitor, with Field's editor on it, is screen `:0.0`, and the
wall's four outputs are screen `:0.1`, 12816x4096, on the card that drives them. NVIDIA's Vulkan
driver does not let an application take an ordinary monitor away from the window system (direct
display) on Linux, so the wall is driven the way a desktop is: one window, as large as the screen,
which the driver flips straight to the outputs. Two calls put the window there:

```diffstatic {data-lang=kotlin}
import afield.app.protocol.Rect
import afield.graphics.vulkan.device.GpuChoice
import afield.graphics.vulkan.util.bypassWindowManager
import afield.graphics.vulkan.util.useX11Display

prop<Window>(window)
prop<Renderer>(renderer)

// Native windows from here on open on the wall's X screen.
useX11Display(":0.1")

once.renderer {
    // Working around NVIDIA: the first window a Field process opens on the wall's screen is never
    // flipped, so draw a few frames into a throwaway one first.
    val warmUp = Window("wall warm-up", initialDimensions = Rect(0.0, 0.0, 12816.0, 4096.0))
    warmUp.bypassWindowManager(0, 0, 12816, 4096)
    warmUp.tenBit = true
    val warmRenderer = Renderer(warmUp, gpu = GpuChoice.parse("ec064e23-504c-3a44-d6ea-30be2f7af951"))
    repeat(5) {
        warmUp.pollEvents()
        warmRenderer.render()
    }
    warmRenderer.cleanup()
    warmUp.cleanup()

    window = Window("wall", initialDimensions = Rect(0.0, 0.0, 12816.0, 4096.0))
    // Out of the window manager, at exactly the wall's geometry, before the renderer sizes its swapchain.
    window.bypassWindowManager(0, 0, 12816, 4096)
    // A 10-bit swapchain, which the wall's screen offers when X runs it at depth 30.
    window.tenBit = true
    Renderer(window, gpu = GpuChoice.parse("ec064e23-504c-3a44-d6ea-30be2f7af951"))
}
start(renderer::run)
```

[`useX11Display`](reference/graphics.md#x11windows-kt--usex11display) sends Field's native windows
to the wall's screen, whatever display Field started on, so the editor stays where it is.
[`bypassWindowManager`](reference/graphics.md#x11windows-kt--bypasswindowmanager) takes the window
out of the window manager, which would otherwise decorate it and fit it to one of the four
monitors, and holds it at the size it is given.

The first window a Field process opens on the wall's screen never reaches the outputs: the card
draws into it, a capture of it shows the frame, and the wall goes on showing whatever it showed
before. A second window is flipped. So the box works around the driver: it draws five frames into a
throwaway window and closes it before it opens the real one. Why the first is never flipped is not
yet known.

The card is drawn by an ordinary `moduleHere`, with the shader in the box's `fragment` property, so
it can be edited and reloaded while it is on the wall:

```diffstatic {data-lang=kotlin}
val start = System.nanoTime()

renderer += moduleHere {
    depthTest = false
    +Mesh("card") {
        // Three vertices and no index buffer: the vertex shader makes them one triangle over the window.
        set(3, 0) {}
        width = { window.width.toFloat() }
        height = { window.height.toFloat() }
        outputs = { 4f }
        time = { ((System.nanoTime() - start) / 1e9).toFloat() }
        frame = { renderer.frameCounter.toInt() }
        // A 10-bit swapchain takes the card's values as they are; an sRGB one is given them decoded.
        tenBit = { if (renderer.swapChain.tenBit) 1 else 0 }
    }
}
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/multi_gpu/wall-test-card.png" capture="native-window" capture-profile="residency-wall" native-wait-frames="30" wait="2" timeout="300" max-width="1600" embed=true hidden=true name="wall-test-card" macro-file="../../dev_docs/agents/transcripts/wall_test_card.yaml" capture-box="wall_test_card_wall" alt="The test card across the whole wall: eight panels, four outputs side by side and two eyes over-under, labelled 1L to 4L on a dark teal ground above 1r to 4r on a dark purple one. Each panel has a faint grid, a thin white circle, a black-to-white ramp across its middle with a narrower mid-grey ramp beneath, two dark grey stripes marked 8 and 10 running across all four outputs, colour bars along its bottom and the same frame number in yellow at its top right; a small red cross sits near the centre of each eye, and a white bar crosses both eyes at the same place, just inside the third output."}
// dev_docs/agents/transcripts/wall_test_card.yaml, box "wall"
```

What the card checks, panel by panel (each output's half of each eye is one panel):

| On each panel | What it shows |
| --- | --- |
| a large number and `L` or `r` | which output (1 to 4) and which eye; the eyes are tinted apart |
| a grid, every 256 and 1024 pixels | pixel-for-pixel mapping, from each panel's own corner |
| a 1-pixel white border | every output edge and every eye edge is where it should be |
| a circle | square pixels: it is round |
| two grey ramps | the second is a tenth of the first, from mid grey up: about 26 steps on an 8-bit path, about 102 on a 10-bit one |
| two stripes, marked 8 and 10, running round the whole wall | one dark ramp, rounded to 8 bits in the upper stripe and sent as it is in the lower: on a 10-bit path the lower's bands are a quarter as wide (25 pixels against 100), on an 8-bit one the two are the same; it turns once a minute and joins itself where output 4 meets output 1 |
| colour bars | the channels are in order |
| a red cross, at the wall's centre | stereo pairing: 40 pixels left in the left eye, right in the right |
| a white bar sweeping the wall every 4 s | the four outputs are in step: it crosses their edges without a break or a tear |
| a counter | the frame number |

Open it as the `wall_test_card` starting point ([agent transcripts](agent_transcripts.md#wall_test_card)),
launch `wall`, then `test card`. Stop `wall` to close the window.

## Stereo particles, one card per eye

The second document is a million particles drifting through a noise field in a ring around the
viewer, each drawn as a point and a trail of its last positions, in stereo across the whole wall.
Each eye is 12816x2048 and shows every particle and every trail. With the default 16-point
trails that's 32 million vertices (16 million line segments) per eye. Each card draws one eye.

Card A, the card that drives the wall, simulates the particles, keeps each one's trail in a ring,
draws the left eye and shows both eyes. Card B is sent the particles, builds the same rings from
them, draws the right eye and sends the image back. The particles cross the PCIe link one way and
the eye comes back the other: a PCIe link carries its full bandwidth in each direction at once, so
each direction carries one of them, and neither crowds the other.

```diffstatic_runner {data-lang=kotlin screenshot="assets/multi_gpu/stereo-particles.png" capture="native-window" capture-profile="residency-wall" native-wait-frames="120" wait="10" timeout="600" max-width="1600" embed=true hidden=true name="stereo-particles" macro-file="../../dev_docs/agents/transcripts/stereo_particle_wall.yaml" capture-box="stereo_wall_card_a" alt="Both eyes on the wall, the left eye above the right: wisps and curls of pale blue trails, a million of them, filling the ring around the viewer across the full width, darker gaps between the clouds. The two eyes are the same scene a little offset from one another."}
// dev_docs/agents/transcripts/stereo_particle_wall.yaml, box "card A · wall"
```

![The boxes of the stereo particle document, from settings through the two cards and the link to the eyes and the passes that draw into them](assets/multi_gpu/boxes.svg)

Every box but `settings` publishes what it makes with `prop`, and the boxes beneath read it by name.
The shaders are all in properties (`compute`, `vertex`, `fragment`, and `camera`, which both draw
shaders include with `#include "eyes.camera"`), so every one of them can be edited and reloaded
while the wall runs. `camera` is not a property Field saves of its own accord, so the starting point
lists it under `persistentProperties`.

### The link

`link` joins the cards both ways. A
[`GpuLink`](reference/graphics.md#gpulink-kt-gpulink) copies from its first renderer to its second;
its mirrors are the buffers it copies, `.a` on the sending card and `.b` on the receiving one:

```diffstatic {data-lang=kotlin}
import afield.cuda.GpuLink

prop<GpuLink>(toB)
prop<GpuLink>(toA)
prop<GpuLink.Mirror>(particles)
prop<GpuLink.Mirror>(rightPixels)

once.toB { GpuLink.between(cardA, cardB) }
// Two frames on the way back, so card A never waits for card B's newest eye.
once.toA { GpuLink.between(cardB, cardA, lag = 2) }

// The particles, written on card A (`particles.a`) and copied to card B (`particles.b`): a 16-byte
// header (the step they are at), then two vec4s a particle.
particles = toB.mirror("particles", 16L + particleCount * 32L)
// Card B's eye as packed pixels, written on card B (`rightPixels.a`), arriving on card A (`rightPixels.b`).
rightPixels = toA.mirror("rightEye", pixelBytes(eyeWidth, eyeHeight))

// Each eye image card B sends is stamped with the frame of card A whose particles it shows, so
// that card A can show it beside its own eye of that frame.
toA.stamp = { toB.frameSeenByB }
```

A mirror's `.a` and `.b` are ordinary buffers on their two cards, and shaders read them through
their device addresses like any other. Card A's physics writes `particles.a`; card B's passes read
`particles.b`, which holds what `particles.a` held one frame earlier.

### One shader on both cards

`history`, `trails` and `points` each do the same work on both cards, so each builds one module
on each card from its one shader. This is `trails`, which draws every particle's ring as `LINES`
into both eyes:

```diffstatic {data-lang=kotlin}
val left = moduleHere(
    parameters(cardA) {
        primitiveType = lines
        +leftEye
        additive()
    },
)
val right = moduleHere(
    parameters(cardB) {
        primitiveType = lines
        +rightEye
        additive()
    },
)
leftEye += "trails" to left
rightEye += "trails" to right

val l = Mesh(cardA, left)
l.particles = { particles.a }
l.history = { historyA }
l.eyeSign = { -1f }
left += l named "trails"

val r = Mesh(cardB, right)
r.particles = { particles.b }
r.history = { historyB }
r.eyeSign = { 1f }
right += r named "trails"
```

Each mesh reads its own card's buffers: card A's the particles it simulated and the rings it
built, card B's the copies. Reloading the box's shader (++alt+r++) reloads both modules.

The particles carry the simulation step they are at in their header. `physics` writes it, and
`history` reads it from the particles rather than from a counter of its own, so card B's rings are
built at the step its copy of the particles is at, and match card A's ring for ring. A particle
that teleports writes the step its trail restarts at into its own state, so both cards' trails
restart on the same frame.

### Sending an eye back

A link copies buffers, not images, so card B's eye goes back as packed pixels:
[`packPixels`](reference/graphics.md#packedpixels-kt--packpixels) adds a pass straight after the eye
that writes every pixel into a buffer as one `uint`, 10 bits each of sRGB-encoded red, green and
blue. In `eyes`:

```diffstatic {data-lang=kotlin}
cardB.renderList += "rightEye" to rightEye
cardB.renderList += "rightEye pixels" to rightEye.packPixels { rightPixels.a }
```

The eyes render in 16-bit float, so 10 bits a channel survive the trip and reach the wall, whose
screen runs at depth 30.

### Both eyes of one step

Card B's eye of a step reaches card A four frames after card A drew its own eye of that step, so
`composite` keeps card A's last six eyes, packed the same way, and shows the one of the frame card
B's eye is stamped with:

```diffstatic {data-lang=kotlin}
// Card A's eyes of its last six frames, by the frame the link gives each.
val ring = List(6) { pixelBuffer(cardA, eyeWidth, eyeHeight) }
cardA.renderList += "leftEye pixels" to leftEye.packPixels { ring[(toB.framesA % ring.size).toInt()] }

val composite = moduleHere(parameters(cardA) { depthTest = false })
cardA += "composite" to composite

val m = Mesh(cardA, composite)
// Card A's eye of the frame card B's eye shows, and card B's eye as it arrived.
m.left = { ring[(toA.stampSeenByB % ring.size).toInt()] }
m.right = { rightPixels.b }
```

Open it as the `stereo_particle_wall` starting point
([agent transcripts](agent_transcripts.md#stereo_particle_wall)) and launch the boxes in order:
`settings`, the two cards, `link`, `eyes`, then the rest. `report` prints the frame rate, each eye's
GPU time and each direction of the link every two seconds.

## What happens in one frame

Both cards run at once, each on its own frame. One simulation step goes through them like this:

![One simulation step through both cards: simulated and drawn on card A in frame f, crossing to card B during f+1, drawn there, crossing back during f+2 and f+3, and shown in f+4](assets/multi_gpu/frame.svg)

| | card A (01:00, the wall) | card B (03:00) |
| --- | --- | --- |
| compute | `physics`, then `history` from `particles.a` | `history` from `particles.b` |
| draws | the composite into the window; the left eye; its pixels into the ring | the right eye; its pixels into `rightPixels.a` |
| sends | the particles, A to B (`toB`) | the eye, B to A (`toA`) |
| receives | the eye of four frames earlier's step | the particles of the frame before |

In this arrangement the transfers fit into the time taken to draw, so each GPU can keep working
while data crosses the link. Each link copies in three steps, on three CUDA streams: a
*snapshot* of `.a` into a slot on the sending card (a fraction of a millisecond, the only part the
sender's next frame waits for), the *trip* across PCIe into a slot on the receiving card, and a
*landing* into `.b` just before the receiver's frame that draws it. The trip overlaps both cards'
next frames. Two threads per link drive the steps: they wait on the CPU for each frame to finish,
then queue the next step, so a CUDA stream never waits on Vulkan work still running.

This arrangement keeps the wall's frame rate up at the cost of a little latency. The wall shows
each step four frames (67 ms at 60 Hz) after card A simulated it.

## Measurements

On this rig, two RTX PRO 6000 Blackwell cards, each on PCIe 5.0 x8, with peer access between them,
running the stereo particles at their settings (a million particles, `historyLength = 16`,
`historyEvery = 6`), as the `report` box prints them:

| | |
| --- | --- |
| frame rate | 60 a second, the wall's refresh |
| each eye, on its own card | 9 to 11 ms |
| the particles, A to B | 32 MB a frame in 1.2 to 1.3 ms (25 to 27 GB/s) |
| one eye, B to A | 104 MB a frame in 3.8 ms (27.4 GB/s) |
| what a sending card waits for | its own snapshot, 0.12 to 0.16 ms |
| the composite | 4 frames of card A behind |

Both directions run at once, each at about 27 GB/s. At 60 Hz each has 16.7 ms a frame, so at these
sizes A to B is busy for under a tenth of each frame and B to A for under a quarter. Rebuilding
the rings on card B, rather than sending them, keeps 256 MB a frame off the A to B direction.

The eyes cost what their trails cover. At `historyEvery = 2` each eye takes about 3 ms; at 14 the
trails are seven times as long, each eye takes 30 to 55 ms, and the wall falls to 3 or 4 frames a
second, while the link's copies take what they take at 60.

## Reference

### Choosing a GPU

[`Renderer(window, gpu = …)`](reference/graphics.md#renderer-kt-renderer) opens the GPU a
[`GpuChoice`](reference/graphics.md#physicaldevice-kt-gpuchoice) names. `GpuChoice.parse(text)` reads
digits as an index into Vulkan's list, 32 hex digits as a UUID (dashes and a `GPU-` in front
allowed, as `nvidia-smi` prints it), and anything else as the device's exact name (`name:` in
front forces that reading); a name cannot tell two of the same card apart. When Field starts on a
machine with more than one GPU, it prints the list it chooses from, with each card's index and UUID. With OpenXR running, the
GPU the runtime asks for wins, and a `gpu =` that names another is ignored with a warning. Without `gpu =`, a
renderer uses `AFIELD_VULKAN_GPU` if it is set, and otherwise Field's usual choice of a discrete
GPU. Two renderers in one Field each pass their own.

### A renderer that never presents

`Renderer(window, gpu = …, presents = false)` makes a renderer with no window surface. Its
swapchain allocates its own images, and each frame records the passes added to it (`renderer +=
module` for compute, `renderer.renderList += "name" to target` for render-to-textures and other
passes, and its links) without drawing a window. It has one window, which only serves as its
handle: hide it. This is how a GPU that drives no display renders, and the only way it can under
X.

### Modules on a named card

`moduleHere(parameters(card) { … })` and `computeModuleHere(parameters(card) { … })` build the
box's module on `card`. A box can call them once for each card: each call makes a module from the
same shader properties, and *Reload Shader* (++alt+r++) reloads every one. `Mesh(card, module)` and
`ComputeMesh(card, module)` make meshes on that card, in that module. Add a graphics module to a
card's window with `card += module`, a compute module to its compute pass with
`card += "name" to module`, and either to a render-to-texture with `target += "name" to module`.

### GpuLink

| | |
| --- | --- |
| [`GpuLink.between(a, b, lag = 1)`](reference/graphics.md#gpulink-kt--gpulink-companion--between) | a link copying from renderer `a` to renderer `b`, `lag` frames behind (0 to 3) |
| [`mirror(name, bytes)`](reference/graphics.md#gpulink-kt--gpulink--mirror) | a pair of device-local buffers, `.a` on `a` and `.b` on `b`; the same name and size return the same pair |
| [`stamp`](reference/graphics.md#gpulink-kt--gpulink--stamp) | called in each frame of `a` as its copy is queued; by default `a`'s frame number |
| [`stampSeenByB`](reference/graphics.md#gpulink-kt--gpulink--stampseenbyb) | the stamp of the copy `b`'s latest frame draws from |
| [`frameSeenByB`](reference/graphics.md#gpulink-kt--gpulink--frameseenbyb) | the frame of `a` whose contents `b`'s latest frame draws from |
| [`framesA`](reference/graphics.md#gpulink-kt--gpulink--framesa), [`framesB`](reference/graphics.md#gpulink-kt--gpulink--framesb) | frames each side has drawn since the link was made |
| [`path`](reference/graphics.md#gpulink-kt--gpulink--path) | `peer` (one DMA between the cards), `staged` (through host memory) or `same-device` |
| [`stats`](reference/graphics.md#gpulink-kt--gpulink--stats-2) | bytes a copy, the trip's time and bandwidth, and the snapshot's time |

`lag` is how many frames behind `a` renderer `b` draws. With 1, the trip overlaps both cards' next
frames, and `b` waits only if the trip takes longer than a frame. With 2, `b` never waits on the
trip of `a`'s newest frame. With 0, `b` draws the frame `a` has just drawn, and waits for the whole
trip. Each mirror holds `max(2, lag + 1)` snapshot slots on `a` and as many landing slots on `b`.

Everything `a` writes to `.a` in a frame is in that frame's copy. Write `.b` only if the next
landing may overwrite it. The two renderers have to take turns, one frame of `a` and then one of
`b`, which two renderer boxes running `start(card::run)` do. A link in each direction between two
cards is two links, `between(a, b)` and `between(b, a)`, and their copies share nothing.

!!! warning "If one renderer stops, the other stops too"
    A copy waits for `b` to finish with the slot it lands in, and `a`'s next frame waits for its
    copy to leave. So if `b` stops drawing, because its box threw or was stopped, `a` stops a
    frame or two later, its window frozen. Stop and restart both renderer boxes, and the link box
    after them.

### Packed pixels

| | |
| --- | --- |
| [`target.packPixels { buffer }`](reference/graphics.md#packedpixels-kt--packpixels) | a pass that writes the target's image into the buffer as 10:10:10:2 sRGB-encoded pixels, row by row from the top; add it right after the target |
| [`pixelBuffer(card, width, height)`](reference/graphics.md#packedpixels-kt--pixelbuffer) | a device-local buffer for those pixels |
| [`pixelBytes(width, height)`](reference/graphics.md#packedpixels-kt--pixelbytes) | its size, four bytes a pixel, for a mirror |

A shader reads a pixel back with
`vec3(px & 1023u, (px >> 10) & 1023u, (px >> 20) & 1023u) / 1023.0`: sRGB-encoded values, which a
10-bit swapchain takes as they are and an sRGB swapchain has to be given decoded.
[`swapChain.tenBit`](reference/graphics.md#swapchain-kt--swapchain--tenbit) says which the window has.

### Windows on an X screen

| | |
| --- | --- |
| [`useX11Display(":0.1")`](reference/graphics.md#x11windows-kt--usex11display) | Field's native windows open on that X display from now on; call it before the first window |
| [`window.bypassWindowManager(x, y, w, h)`](reference/graphics.md#x11windows-kt--bypasswindowmanager) | takes the window out of the window manager and holds it at that geometry; call it before making the renderer |
| [`window.tenBit = true`](reference/graphics.md#window-kt--window--tenbit) | asks for a 10-bit swapchain (`A2B10G10R10` or `A2R10G10B10`), which X offers on a screen at depth 30 |

A window out of the window manager takes no keyboard focus: control it from Field's editor. On
anything but Linux with X the first two do nothing. `tenBit` is asked of any surface: where the
surface offers no 10-bit format, Field logs the formats it does offer and keeps the usual 8-bit
sRGB swapchain.

A [native-window capture](capture_limits.md#quiet-the-native-window-times-out) of a 10-bit
swapchain reads it as well, keeping the top 8 bits of each channel, so a screenshot of the wall
shows the encoded values the wall is sent. It cannot show the difference between the 8 and 10
stripes of the test card; only the wall can.

### Setting up X for a wall

The wall runs as one X server with two screens: the control monitor, on the CPU's integrated GPU,
is screen 0, and the wall, on the NVIDIA card that drives it, is screen 1. The wall's outputs are
laid out side by side in the NVIDIA screen's `MetaModes`. From `/etc/X11/xorg.conf`:

```diffstatic {data-lang=text}
Section "ServerFlags"
    Option "AutoAddGPU"  "false"
    Option "AutoBindGPU" "false"
    Option "DefaultServerLayout" "control-and-wall"
EndSection

Section "ServerLayout"
    Identifier "control-and-wall"
    Screen 0 "control" 0 0
    Screen 1 "wall"    RightOf "control"
EndSection

Section "Device"
    Identifier "wall-gpu"
    Driver     "nvidia"
    BusID      "PCI:1:0:0"
    Option     "AllowEmptyInitialConfiguration" "true"
EndSection

Section "Screen"
    Identifier "wall"
    Device     "wall-gpu"
    DefaultDepth 30
    Option "MetaModes" "DP-6: 3204x4096 +0+0, DP-0: 3204x4096 +3204+0, DP-2: 3204x4096 +6408+0, DP-4: 3204x4096 +9612+0"
EndSection
```

`DefaultDepth 30` gives the wall a 10-bit screen; the wall's inputs take 10 bits a channel over
DisplayPort 1.4. `DefaultServerLayout` matters on Ubuntu, whose `gpu-manager` writes a layout of its
own that would otherwise attach the NVIDIA card to the control screen with no outputs. The control
screen's `Device` and `Screen` sections, for the integrated GPU, are the usual two lines each. The second card, which drives nothing, is kept out
of X altogether by a udev rule that takes it off the seat (`TAG-="master-of-seat"`), so that X
neither opens it nor tries to give it a screen, and Vulkan and CUDA still find it.

!!! warning "Never change the wall's outputs while X runs"
    Changing the layout of an NVIDIA screen's outputs on a running X server, from `xrandr`, the
    desktop's display settings or a box that runs either, can wedge the driver's display engine
    and freeze X until the machine restarts. Change `xorg.conf` and restart X.

## Where to go next

- [CUDA Beside the Renderer](cuda.md): the CUDA session `GpuLink` is built on, and CUDA kernels on
  a renderer's own buffers.
- [Field 4 Graphics](afield_four_graphics.md): renderers, modules, meshes, compute and
  render-to-textures on one GPU, which everything here builds on.
- [Compute particles, then draw them](afield_four_graphics.md#compute-particles-then-draw-them):
  the one-GPU pattern the stereo particles split across two cards.
- [Stereo RTT composite](stereo_rtt_composite.md) and [Field inside VR](field_vr_ide.md): two eyes
  on one GPU, in a desktop window or a headset.
- [What a capture can and cannot show](capture_limits.md#quiet-the-native-window-times-out): how
  the native window is captured.
- The starting points: [`wall_test_card`](agent_transcripts.md#wall_test_card) and
  [`stereo_particle_wall`](agent_transcripts.md#stereo_particle_wall) in the agent transcripts.
- Source: [`GpuLink.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/cuda/GpuLink.kt),
  [`PackedPixels.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/graphics/vulkan/targets/PackedPixels.kt),
  [`X11Windows.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/graphics/vulkan/util/X11Windows.kt).
