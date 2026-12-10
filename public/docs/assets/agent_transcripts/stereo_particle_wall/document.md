# Field Document: stereo_particle_wall

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 11 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole" "camera"]}
```

## 1. settings

<!-- field-box id="stereo_wall_settings" index="0" -->

### Narrative

From `code`

Stereo particles across the wall, one card per eye: the settings every box beneath reads.

Card A (the RTX PRO 6000 at 01:00, which drives the wall) simulates the particles, keeps each one's
recent positions in a ring, draws the left eye and shows both eyes, left above right, in one window
covering the wall. Card B (03:00, which drives nothing) is sent the particles, builds the same rings,
draws the right eye and sends the image back. The particles cross the PCIe link one way and the eye
the other, so each direction carries one of them.

Each value is published with `prop`, so every box beneath reads it by name. particleCount,
historyLength and the eye size size buffers: change one, run this box, then run `link` and every
box after it again. The others are read every frame: change one and run this box.

```edn [field-box id="stereo_wall_settings" role="properties"]
{"id" "stereo_wall_settings" "index" 0 "name" "settings" "parents" ["root"] "children" ["stereo_wall_card_a" "stereo_wall_card_b"] "properties" {"children" #{#afield/box "stereo_wall_card_a" #afield/box "stereo_wall_card_b"} "parents" #{#afield/box "root"} "name" "settings" "_tombstone" false "frame" #afield/rect [40.0 40.0 160.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "stereo_wall_settings_code_.kt" "lines" 29 "characters" 1474 "sha256" "05eb97dbf083410e6fd3bfd71517f529164f915cd6d9986c44b8f13e9ed58dd8"}]}
```

```kotlin [field-property box="stereo_wall_settings" name="code" path="stereo_wall_settings_code_.kt"]
/*
Stereo particles across the wall, one card per eye: the settings every box beneath reads.

Card A (the RTX PRO 6000 at 01:00, which drives the wall) simulates the particles, keeps each one's
recent positions in a ring, draws the left eye and shows both eyes, left above right, in one window
covering the wall. Card B (03:00, which drives nothing) is sent the particles, builds the same rings,
draws the right eye and sends the image back. The particles cross the PCIe link one way and the eye
the other, so each direction carries one of them.

Each value is published with `prop`, so every box beneath reads it by name. particleCount,
historyLength and the eye size size buffers: change one, run this box, then run `link` and every
box after it again. The others are read every frame: change one and run this box.
*/
prop<Int>(particleCount) = 1_000_000
// Each trail: this many points, one every historyEvery steps (strobed by particle).
prop<Int>(historyLength) = 16
prop<Int>(historyEvery) = 6
// Each eye; the wall is 12816x4096 with the eyes over-under.
prop<Int>(eyeWidth) = 12816
prop<Int>(eyeHeight) = 2048

// The particles ring the viewer at this radius; the eyes are ipd apart, in the same units.
prop<Float>(ringRadius) = 5f
prop<Float>(ipd) = -0.264f
// The fraction of the particles teleported each step (their trails restart).
prop<Float>(respawn) = 0.0f
prop<Float>(pointSize) = 1f
prop<Float>(pointBrightness) = 0.15f
prop<Float>(lineBrightness) = 0.01f
```

## 2. card A · wall

<!-- field-box id="stereo_wall_card_a" index="1" -->

### Narrative

From `code`

Card A, the RTX PRO 6000 at 01:00, which drives the wall: a window covering the wall's whole X
screen, and a renderer for it, published as `cardA`. Card A simulates, draws the left eye and shows
both eyes.

The wall is four 3204x4096 outputs in a row, which X makes one screen, `:0.1`. The window opens
there whatever display Field started on, so Field's editor stays on the control monitor, and it is
taken out of the window manager, which would otherwise fit it to one monitor. NVIDIA flips it
straight to the outputs.

```edn [field-box id="stereo_wall_card_a" role="properties"]
{"id" "stereo_wall_card_a" "index" 1 "name" "card A · wall" "parents" ["root" "stereo_wall_settings"] "children" ["stereo_wall_link"] "properties" {"children" #{#afield/box "stereo_wall_link"} "parents" #{#afield/box "root" #afield/box "stereo_wall_settings"} "name" "card A · wall" "_tombstone" false "frame" #afield/rect [40.0 200.0 160.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "stereo_wall_card_a_code_.kt" "lines" 51 "characters" 2149 "sha256" "9bfa94a610e9d069c048b081fb04e00d5276222b6b2e2ad13a554801d67770f7"}]}
```

```kotlin [field-property box="stereo_wall_card_a" name="code" path="stereo_wall_card_a_code_.kt"]
/*
Card A, the RTX PRO 6000 at 01:00, which drives the wall: a window covering the wall's whole X
screen, and a renderer for it, published as `cardA`. Card A simulates, draws the left eye and shows
both eyes.

The wall is four 3204x4096 outputs in a row, which X makes one screen, `:0.1`. The window opens
there whatever display Field started on, so Field's editor stays on the control monitor, and it is
taken out of the window manager, which would otherwise fit it to one monitor. NVIDIA flips it
straight to the outputs.
*/
import afield.app.protocol.Rect
import afield.graphics.vulkan.device.GpuChoice
import afield.graphics.vulkan.util.bypassWindowManager
import afield.graphics.vulkan.util.useX11Display

prop<Window>(wall)
prop<Renderer>(cardA)

// Native windows from here on open on the wall's X screen.
useX11Display(":0.1")

once.cardA {
    /*
    A workaround for some NVIDIA craziness: the first window a Field process opens on the wall's
    screen never reaches the outputs (the driver never flips it; why is not yet known), and the next
    one does. So draw a few frames into a throwaway window first, close it, then open the real one.
    */
    val warmUp = Window("wall warm-up", initialDimensions = Rect(0.0, 0.0, eyeWidth.toDouble(), 2.0 * eyeHeight))
    warmUp.bypassWindowManager(0, 0, eyeWidth, 2 * eyeHeight)
    warmUp.tenBit = true
    val warmRenderer = Renderer(warmUp, gpu = GpuChoice.parse("ec064e23-504c-3a44-d6ea-30be2f7af951"))
    repeat(5) {
        warmUp.pollEvents()
        warmRenderer.render()
    }
    warmRenderer.cleanup()
    warmUp.cleanup()

    // Both eyes, over-under.
    wall = Window("wall", initialDimensions = Rect(0.0, 0.0, eyeWidth.toDouble(), 2.0 * eyeHeight))
    wall.bypassWindowManager(0, 0, eyeWidth, 2 * eyeHeight)
    // A 10-bit swapchain, which the wall's screen offers when X runs it at depth 30.
    wall.tenBit = true
    Renderer(wall, gpu = GpuChoice.parse("ec064e23-504c-3a44-d6ea-30be2f7af951"))
}

println(
    "card A: ${cardA.physicalDevice.describe()}, ${wall.width}x${wall.height}, " +
        if (cardA.swapChain.tenBit) "10-bit" else "8-bit",
)
start(cardA::run)
```

## 3. card B

<!-- field-box id="stereo_wall_card_b" index="2" -->

### Narrative

From `code`

Card B, the RTX PRO 6000 at 03:00, which drives no display: a renderer that never presents,
published as `cardB`. Under X a card that drives no screen cannot present, so it makes no window
surface (`presents = false`) and draws only what is added to it, here the right eye. Its window is
a hidden handle and shows nothing.

```edn [field-box id="stereo_wall_card_b" role="properties"]
{"id" "stereo_wall_card_b" "index" 2 "name" "card B" "parents" ["root" "stereo_wall_settings"] "children" ["stereo_wall_link"] "properties" {"children" #{#afield/box "stereo_wall_link"} "parents" #{#afield/box "root" #afield/box "stereo_wall_settings"} "name" "card B" "_tombstone" false "frame" #afield/rect [400.0 200.0 160.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "stereo_wall_card_b_code_.kt" "lines" 20 "characters" 778 "sha256" "a4eab3b969c8c63807002d7a4fdcb1c07aac83f288bc8cb8f4dafdecd4e64ec8"}]}
```

```kotlin [field-property box="stereo_wall_card_b" name="code" path="stereo_wall_card_b_code_.kt"]
/*
Card B, the RTX PRO 6000 at 03:00, which drives no display: a renderer that never presents,
published as `cardB`. Under X a card that drives no screen cannot present, so it makes no window
surface (`presents = false`) and draws only what is added to it, here the right eye. Its window is
a hidden handle and shows nothing.
*/
import afield.app.protocol.Rect
import afield.graphics.vulkan.device.GpuChoice
import org.lwjgl.glfw.GLFW

prop<Renderer>(cardB)

once.cardB {
    val handle = Window("card B", initialDimensions = Rect(0.0, 0.0, 640.0, 360.0))
    GLFW.glfwHideWindow(handle.windowHandle)
    Renderer(handle, gpu = GpuChoice.parse("f25a823e-0282-1145-7381-9eefb3fd4fa3"), presents = false)
}

println("card B: ${cardB.physicalDevice.describe()}")
start(cardB::run)
```

## 4. link

<!-- field-box id="stereo_wall_link" index="3" -->

### Narrative

From `code`

The PCIe link between the cards, a GpuLink each way: `toB` carries the particles from card A to
card B, `toA` brings card B's eye back. Each direction carries one of them (about 28 GB/s each way
on this board's PCIe 5.0 x8).

A mirror is a pair of buffers, `.a` on the link's sending card and `.b` on its receiving card.
Every frame of the sender ends with `.a` on its way to `.b`, and the receiver draws from it `lag`
frames later, so that neither card waits for the trip. CUDA does the copies.

```edn [field-box id="stereo_wall_link" role="properties"]
{"id" "stereo_wall_link" "index" 3 "name" "link" "parents" ["root" "stereo_wall_card_a" "stereo_wall_card_b"] "children" ["stereo_wall_eyes" "stereo_wall_physics" "stereo_wall_history"] "properties" {"children" #{#afield/box "stereo_wall_eyes" #afield/box "stereo_wall_physics" #afield/box "stereo_wall_history"} "parents" #{#afield/box "root" #afield/box "stereo_wall_card_a" #afield/box "stereo_wall_card_b"} "name" "link" "_tombstone" false "frame" #afield/rect [220.0 360.0 160.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "stereo_wall_link_code_.kt" "lines" 31 "characters" 1488 "sha256" "8c8ee1568c9cd11ab5d6f7dc896c5a31f4e74226399d25138e7cb266b284fb3c"}]}
```

```kotlin [field-property box="stereo_wall_link" name="code" path="stereo_wall_link_code_.kt"]
/*
The PCIe link between the cards, a GpuLink each way: `toB` carries the particles from card A to
card B, `toA` brings card B's eye back. Each direction carries one of them (about 28 GB/s each way
on this board's PCIe 5.0 x8).

A mirror is a pair of buffers, `.a` on the link's sending card and `.b` on its receiving card.
Every frame of the sender ends with `.a` on its way to `.b`, and the receiver draws from it `lag`
frames later, so that neither card waits for the trip. CUDA does the copies.
*/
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

println("A to B: ${toB.path}, lag ${toB.lag}; B to A: ${toA.path}, lag ${toA.lag}")
```

## 5. eyes

<!-- field-box id="stereo_wall_eyes" index="4" -->

### Narrative

From `camera`

The camera both eyes draw through: all 360 degrees around the viewer across the eye's width, with
push-broom (omnidirectional) stereo. Every column is seen by an eye on a circle of radius halfIpd
looking along it. x is the azimuth (0 straight ahead, along -z; the wrap is directly behind), y the
cylinder's perspective, scaled so that the eye's height is what its aspect gives (12816 x 2048:
about 53 degrees). eyeSign is -1 for the left eye, +1 for the right.

From `code` tags: `#include`

The two eyes, a render-to-texture on each card: `leftEye` on card A, `rightEye` on card B, in
16-bit float. The boxes beneath draw into both.

`camera` (this box's property) is the projection both eyes draw through: all 360 degrees around
the viewer across the wall's width, with push-broom stereo. The draw shaders include it with
`#include "eyes.camera"`; after editing it, reload `trails` and `points`.

Card B's eye goes back to card A as packed 10-bit pixels, straight after it is drawn.

```edn [field-box id="stereo_wall_eyes" role="properties"]
{"id" "stereo_wall_eyes" "index" 4 "name" "eyes" "parents" ["root" "stereo_wall_link"] "children" ["stereo_wall_trails" "stereo_wall_points" "stereo_wall_composite" "stereo_wall_report"] "properties" {"children" #{#afield/box "stereo_wall_trails" #afield/box "stereo_wall_points" #afield/box "stereo_wall_composite" #afield/box "stereo_wall_report"} "parents" #{#afield/box "root" #afield/box "stereo_wall_link"} "name" "eyes" "_tombstone" false "frame" #afield/rect [220.0 520.0 160.0 80.0]} "blockProperties" [{"name" "camera" "language" "text" "lines" 13 "characters" 857 "sha256" "db664c70374ebbc62df2a4c2b4c1e014a6ccd7a4b7c92b498074d723b1d4a3a5"} {"name" "code" "language" "kotlin" "path" "stereo_wall_eyes_code_.kt" "lines" 32 "characters" 1177 "sha256" "b0a00f788b3b8567b7b0eb9eb31825f16a868447371064ffa0753bb2c0347417"}]}
```

```text [field-property box="stereo_wall_eyes" name="camera"]
// The camera both eyes draw through: all 360 degrees around the viewer across the eye's width, with
// push-broom (omnidirectional) stereo. Every column is seen by an eye on a circle of radius halfIpd
// looking along it. x is the azimuth (0 straight ahead, along -z; the wrap is directly behind), y the
// cylinder's perspective, scaled so that the eye's height is what its aspect gives (12816 x 2048:
// about 53 degrees). eyeSign is -1 for the left eye, +1 for the right.
vec4 project(vec3 p, float eyeSign, float aspect, float halfIpd) {
    const float PI = 3.14159265;
    float d = max(length(p.xz), abs(halfIpd) * 1.001);
    float theta = atan(p.x, -p.z) - eyeSign * asin(halfIpd / d);
    theta = mod(theta + PI, 2.0 * PI) - PI;
    float rho = sqrt(d * d - halfIpd * halfIpd);
    return vec4(theta / PI, p.y * aspect / (rho * PI), 0.5, 1.0);
}
```

```kotlin [field-property box="stereo_wall_eyes" name="code" path="stereo_wall_eyes_code_.kt"]
/*
The two eyes, a render-to-texture on each card: `leftEye` on card A, `rightEye` on card B, in
16-bit float. The boxes beneath draw into both.

`camera` (this box's property) is the projection both eyes draw through: all 360 degrees around
the viewer across the wall's width, with push-broom stereo. The draw shaders include it with
`#include "eyes.camera"`; after editing it, reload `trails` and `points`.

Card B's eye goes back to card A as packed 10-bit pixels, straight after it is drawn.
*/
import org.lwjgl.vulkan.VK10.*

prop<RenderToTexture>(leftEye)
prop<RenderToTexture>(rightEye)

fun eyeOn(card: Renderer) =
    RenderToTexture(card) {
        width = eyeWidth
        height = eyeHeight
        format = VK_FORMAT_R16G16B16A16_SFLOAT
        useDepth = false
        clearFirst = true
        clearColor = vec(0.0, 0.0, 0.0, 1.0)
    }.apply { setDefaultSampler() }

leftEye = eyeOn(cardA)
rightEye = eyeOn(cardB)
cardA.renderList += "leftEye" to leftEye
cardB.renderList += "rightEye" to rightEye

// Straight after card B draws its eye: into the buffer that carries it to card A.
cardB.renderList += "rightEye pixels" to rightEye.packPixels { rightPixels.a }
```

## 6. history

<!-- field-box id="stereo_wall_history" index="5" -->

### Narrative

From `code`

History: each particle's last `historyLength` positions, in a ring of its own, on both cards. One
compute shader (this box's `compute` property), dispatched twice: on card A from its own particles,
and on card B from the copy it was sent, which builds the same rings without sending 256 MB more
across the link each frame. The step comes from the particles' header, so card B's rings are at the
step its particles are at.

```edn [field-box id="stereo_wall_history" role="properties"]
{"id" "stereo_wall_history" "index" 5 "name" "history" "parents" ["root" "stereo_wall_link"] "children" ["stereo_wall_trails"] "properties" {"children" #{#afield/box "stereo_wall_trails"} "parents" #{#afield/box "root" #afield/box "stereo_wall_link"} "name" "history" "_tombstone" false "frame" #afield/rect [220.0 680.0 160.0 80.0]} "blockProperties" [{"name" "compute" "language" "glsl" "path" "stereo_wall_history_compute_.glsl" "lines" 50 "characters" 1818 "sha256" "e00f603326bc7d46812143cb6be60cfdba34e7d4f09326c654c9e6e1fbee0743"} {"name" "code" "language" "kotlin" "path" "stereo_wall_history_code_.kt" "lines" 50 "characters" 1356 "sha256" "82f4759dcac58fedaf2b04308b68c8ffef008e789254b2d6e56e7d69f92269f5"}]}
```

```glsl [field-property box="stereo_wall_history" name="compute" path="stereo_wall_history_compute_.glsl"]
#version 460
#extension GL_EXT_buffer_reference : require
layout(local_size_x = 256) in;

// The particles: the simulation step they are at, then two vec4s each, position and previous position
// (its w holds, as uint bits, the step this particle's trail starts at).
layout(std430, buffer_reference) buffer Particles {
    uint step;
    uint count;
    uint pad0;
    uint pad1;
    vec4 s[];
};
// Each particle's ring of past positions, after a header: the newest slot, the step the ring's first
// points were taken at, the step it was last built at and the ring's length.
layout(std430, buffer_reference) buffer History {
    uint head;
    uint start;
    uint step;
    uint len;
    vec4 p[];
};

layout(push_constant) uniform P {
    Particles particles;
    History history;
    uint count;
    uint len;
    uint every;
} pc;

void main() {
    uint i = gl_GlobalInvocationID.x;
    // The step comes from the particles themselves: on card B, the step of the copy it was sent.
    uint step = pc.particles.step;
    // A point every `every` steps, strobed: particle i takes its point on the steps where
    // step % every == i % every, so the trails do not all move on the same frame. The slot comes
    // from the step, not from a read, so card B's rings match card A's exactly.
    uint point = step / pc.every;
    uint head = point % pc.len;
    if (i == 0u) {
        // A new ring (len 0), or the simulation started over: slots before this step hold nothing of it.
        if (pc.history.len == 0u || step < pc.history.start) pc.history.start = step;
        pc.history.head = head;
        pc.history.step = step;
        pc.history.len = pc.len;
    }
    if (i >= pc.count || step % pc.every != i % pc.every) return;
    pc.history.p[i * pc.len + head] = vec4(pc.particles.s[2u * i].xyz, 1.0);
}
```

```kotlin [field-property box="stereo_wall_history" name="code" path="stereo_wall_history_code_.kt"]
/*
History: each particle's last `historyLength` positions, in a ring of its own, on both cards. One
compute shader (this box's `compute` property), dispatched twice: on card A from its own particles,
and on card B from the copy it was sent, which builds the same rings without sending 256 MB more
across the link each frame. The step comes from the particles' header, so card B's rings are at the
step its particles are at.
*/
prop<FrameBufferGroup>(historyA)
prop<FrameBufferGroup>(historyB)

val n = particleCount
val bytes = 16L + n.toLong() * historyLength * 16
historyA =
    buffer {
        size = bytes
        storage()
        addressable()
        zeroInitialized()
    }.toBuffer(cardA)
historyB =
    buffer {
        size = bytes
        storage()
        addressable()
        zeroInitialized()
    }.toBuffer(cardB)

val onA = computeModuleHere(parameters(cardA) {})
val onB = computeModuleHere(parameters(cardB) {})

val a = ComputeMesh(cardA, onA)
a.particles = { particles.a }
a.history = { historyA }

val b = ComputeMesh(cardB, onB)
b.particles = { particles.b }
b.history = { historyB }

for (m in [a, b]) {
    m.count = { n }
    m.len = { historyLength }
    m.every = { historyEvery }
    m.x = (n + 255) / 256
    m.y = 1
    m.z = 1
}
onA += "rings" to a
onB += "rings" to b
cardA += "history" to onA
cardB += "history" to onB
```

## 7. trails

<!-- field-box id="stereo_wall_trails" index="6" -->

### Narrative

From `code`

Trails: each particle's ring, drawn as LINES into both eyes. One shader (this box's `vertex` and
`fragment`), a module on each card: card A's draws from its own particles and rings into the left
eye, card B's from its copies into the right. Edit the shader and reload (`alt-r`): both reload.

```edn [field-box id="stereo_wall_trails" role="properties"]
{"id" "stereo_wall_trails" "index" 6 "name" "trails" "parents" ["root" "stereo_wall_eyes" "stereo_wall_history"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "stereo_wall_eyes" #afield/box "stereo_wall_history"} "name" "trails" "_tombstone" false "frame" #afield/rect [400.0 680.0 160.0 80.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "stereo_wall_trails_vertex_.glsl" "lines" 79 "characters" 3205 "sha256" "6a8d688b74f48c4660564f925a0ddb954848dbaabf2d30824b995fce6a768da1"} {"name" "fragment" "language" "glsl" "path" "stereo_wall_trails_fragment_.glsl" "lines" 6 "characters" 127 "sha256" "e7a0930e96898a6da26e7d5ec0c9245f44fabe0ab95106152bfc5fac1ae3936c"} {"name" "code" "language" "kotlin" "path" "stereo_wall_trails_code_.kt" "lines" 59 "characters" 1608 "sha256" "d2f2dfa996a9871a40b34eae29dfad6258f1973256dc8c006540bc853d21aeba"}]}
```

```glsl [field-property box="stereo_wall_trails" name="vertex" path="stereo_wall_trails_vertex_.glsl"]
#version 460
#extension GL_EXT_buffer_reference : require

// The particles: the simulation step they are at, then two vec4s each, position and previous position
// (its w holds, as uint bits, the step this particle's trail starts at).
layout(std430, buffer_reference) buffer Particles {
    uint step;
    uint count;
    uint pad0;
    uint pad1;
    vec4 s[];
};
// Each particle's ring of past positions, after a header: the newest slot, the step the ring's first
// points were taken at, the step it was last built at and the ring's length.
layout(std430, buffer_reference) buffer History {
    uint head;
    uint start;
    uint step;
    uint len;
    vec4 p[];
};

layout(push_constant) uniform P {
    Particles particles;
    History history;
    float brightness; // at the particle's end of its trail; it fades to nothing along it
    float eyeSign;
    float aspect;
    float halfIpd;
    uint count;
    uint every;
} pc;
layout(location = 0) out vec4 color;

// project(p, eyeSign, aspect, halfIpd), from the `camera` property of the box named "eyes"
#include "eyes.camera"

// The step this particle last took a ring point on: its phase is particle % every.
uint lastPointStep(uint particle) {
    uint f = pc.history.step;
    return f - (f + pc.every - particle % pc.every) % pc.every;
}
// Point a of the trail: 0 is where the particle is now, 1 its ring's newest point, and so on back.
vec3 trailPoint(uint particle, uint a) {
    if (a == 0u) return pc.particles.s[2u * particle].xyz;
    uint point = lastPointStep(particle) / pc.every - (a - 1u);
    return pc.history.p[particle * pc.history.len + point % pc.history.len].xyz;
}

// Two vertices a segment, history.len segments a particle, as LINES.
void main() {
    uint len = pc.history.len;
    uint particle = uint(gl_VertexIndex) / (len * 2u);
    uint k = uint(gl_VertexIndex) % (len * 2u);
    uint segment = k / 2u; // 0 is the newest
    uint a = segment + (k & 1u); // this end's point along the trail
    // How much of the ring is this particle's own: the points taken since its trail last started
    // (a teleport) or the ring did, whichever is later, plus where it is now.
    uint start = max(floatBitsToUint(pc.particles.s[2u * particle + 1u].w), pc.history.start);
    uint phase = particle % pc.every;
    uint last = lastPointStep(particle);
    uint first = start + (phase + pc.every - start % pc.every) % pc.every;
    uint own = last >= first ? min((last - first) / pc.every + 1u, len) : 0u;
    if (particle >= pc.count || segment >= own) {
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        color = vec4(0.0);
        return;
    }

    gl_Position = project(trailPoint(particle, a), pc.eyeSign, pc.aspect, pc.halfIpd);
    // A segment across the wrap: put its older end on the newer end's side, past the edge.
    if ((k & 1u) == 1u) {
        float newer = project(trailPoint(particle, a - 1u), pc.eyeSign, pc.aspect, pc.halfIpd).x;
        if (gl_Position.x - newer > 1.0) gl_Position.x -= 2.0;
        else if (gl_Position.x - newer < -1.0) gl_Position.x += 2.0;
    }
    float fade = 1.0 - float(a) / float(len + 1u);
    color = vec4(vec3(0.25, 0.55, 1.0) * fade, pc.brightness * fade);
}
```

```glsl [field-property box="stereo_wall_trails" name="fragment" path="stereo_wall_trails_fragment_.glsl"]
#version 460
layout(location = 0) in vec4 color;
layout(location = 0) out vec4 outColor;
void main() {
    outColor = color;
}
```

```kotlin [field-property box="stereo_wall_trails" name="code" path="stereo_wall_trails_code_.kt"]
/*
Trails: each particle's ring, drawn as LINES into both eyes. One shader (this box's `vertex` and
`fragment`), a module on each card: card A's draws from its own particles and rings into the left
eye, card B's from its copies into the right. Edit the shader and reload (`alt-r`): both reload.
*/
import afield.graphics.render.Parameters
import org.lwjgl.vulkan.VK10.*

// Additive, with no depth: the eyes are clouds of light.
fun Parameters.additive() {
    depthTest = false
    blend = true
    srcColor = VK_BLEND_FACTOR_SRC_ALPHA
    dstColor = VK_BLEND_FACTOR_ONE
    colorBlendOp = VK_BLEND_OP_ADD
    srcAlpha = VK_BLEND_FACTOR_ONE
    dstAlpha = VK_BLEND_FACTOR_ONE
    alphaBlendOp = VK_BLEND_OP_ADD
}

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

val n = particleCount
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

for (m in [l, r]) {
    m.brightness = { lineBrightness }
    m.aspect = { eyeWidth / eyeHeight.toFloat() }
    m.halfIpd = { ipd / 2 }
    m.count = { n }
    m.every = { historyEvery }
    // Two vertices a segment, historyLength segments a particle, no index buffer.
    m.set(n * historyLength * 2, 0) {}
}
```

## 8. points

<!-- field-box id="stereo_wall_points" index="7" -->

### Narrative

From `code`

Points: a soft sprite per particle, drawn into both eyes after the trails. One shader (this box's
`vertex` and `fragment`), a module on each card, as in `trails`.

```edn [field-box id="stereo_wall_points" role="properties"]
{"id" "stereo_wall_points" "index" 7 "name" "points" "parents" ["root" "stereo_wall_eyes"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "stereo_wall_eyes"} "name" "points" "_tombstone" false "frame" #afield/rect [580.0 680.0 160.0 80.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "stereo_wall_points_vertex_.glsl" "lines" 36 "characters" 1127 "sha256" "dd6c5ea07941f73c28e350b638939981f1f9a53f62c344c5e61d45b8c59dfdcd"} {"name" "fragment" "language" "glsl" "path" "stereo_wall_points_fragment_.glsl" "lines" 10 "characters" 290 "sha256" "407316d19bd0631a3052208d11166d7c44feda2f29f4780c2a3009ffa31ec4e1"} {"name" "code" "language" "kotlin" "path" "stereo_wall_points_code_.kt" "lines" 53 "characters" 1300 "sha256" "722d0a143cf1b74bd815c3d42aa053acfe76ea17e63726e34ae0fdd37ce0ff03"}]}
```

```glsl [field-property box="stereo_wall_points" name="vertex" path="stereo_wall_points_vertex_.glsl"]
#version 460
#extension GL_EXT_buffer_reference : require

// The particles: the simulation step they are at, then two vec4s each, position and previous position
// (its w holds, as uint bits, the step this particle's trail starts at).
layout(std430, buffer_reference) buffer Particles {
    uint step;
    uint count;
    uint pad0;
    uint pad1;
    vec4 s[];
};

layout(push_constant) uniform P {
    Particles particles;
    float pointSize; // in pixels
    float brightness;
    float eyeSign;
    float aspect;
    float halfIpd;
} pc;
layout(location = 0) out vec4 color;

// project(p, eyeSign, aspect, halfIpd), from the `camera` property of the box named "eyes"
#include "eyes.camera"

// One point a particle, coloured by its speed.
void main() {
    uint i = uint(gl_VertexIndex);
    vec3 p = pc.particles.s[2u * i].xyz;
    vec3 v = p - pc.particles.s[2u * i + 1u].xyz;
    gl_Position = project(p, pc.eyeSign, pc.aspect, pc.halfIpd);
    gl_PointSize = pc.pointSize;
    float speed = clamp(length(v) * 60.0, 0.0, 1.0);
    color = vec4(mix(vec3(1.0, 0.85, 0.6), vec3(1.0, 0.4, 0.2), speed), pc.brightness);
}
```

```glsl [field-property box="stereo_wall_points" name="fragment" path="stereo_wall_points_fragment_.glsl"]
#version 460
layout(location = 0) in vec4 color;
layout(location = 0) out vec4 outColor;
// A soft round sprite.
void main() {
    float d = length(gl_PointCoord - vec2(0.5));
    float a = smoothstep(0.5, 0.15, d);
    if (a <= 0.0) discard;
    outColor = vec4(color.rgb, color.a * a);
}
```

```kotlin [field-property box="stereo_wall_points" name="code" path="stereo_wall_points_code_.kt"]
/*
Points: a soft sprite per particle, drawn into both eyes after the trails. One shader (this box's
`vertex` and `fragment`), a module on each card, as in `trails`.
*/
import afield.graphics.render.Parameters
import org.lwjgl.vulkan.VK10.*

// Additive, with no depth: the eyes are clouds of light.
fun Parameters.additive() {
    depthTest = false
    blend = true
    srcColor = VK_BLEND_FACTOR_SRC_ALPHA
    dstColor = VK_BLEND_FACTOR_ONE
    colorBlendOp = VK_BLEND_OP_ADD
    srcAlpha = VK_BLEND_FACTOR_ONE
    dstAlpha = VK_BLEND_FACTOR_ONE
    alphaBlendOp = VK_BLEND_OP_ADD
}

val left = moduleHere(
    parameters(cardA) {
        primitiveType = points
        +leftEye
        additive()
    },
)
val right = moduleHere(
    parameters(cardB) {
        primitiveType = points
        +rightEye
        additive()
    },
)
leftEye += "points" to left
rightEye += "points" to right

val l = Mesh(cardA, left)
l.particles = { particles.a }
l.eyeSign = { -1f }
left += l named "points"

val r = Mesh(cardB, right)
r.particles = { particles.b }
r.eyeSign = { 1f }
right += r named "points"

for (m in [l, r]) {
    m.pointSize = { pointSize }
    m.brightness = { pointBrightness }
    m.aspect = { eyeWidth / eyeHeight.toFloat() }
    m.halfIpd = { ipd / 2 }
    m.set(particleCount, 0) {}
}
```

## 9. composite

<!-- field-box id="stereo_wall_composite" index="8" -->

### Narrative

From `code`

The composite, in card A's window: both eyes of one simulation step, left above right.

Card B's eye reaches card A a few frames after card A drew its own eye of the same step, so card A
keeps its last six eyes, packed like card B's, and shows the one of the frame card B's eye is
stamped with (`toA.stampSeenByB`, set up in `link`). The shader is this box's `fragment` property.

Card A's eyes of its last six frames, by the frame the link gives each.

```edn [field-box id="stereo_wall_composite" role="properties"]
{"id" "stereo_wall_composite" "index" 8 "name" "composite" "parents" ["root" "stereo_wall_eyes"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "stereo_wall_eyes"} "name" "composite" "_tombstone" false "frame" #afield/rect [760.0 680.0 160.0 80.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "stereo_wall_composite_vertex_.glsl" "lines" 6 "characters" 219 "sha256" "dca62461f73a45afbbb7bb8f8724fd04453e0f70c56607974bccd92b83520b3a"} {"name" "fragment" "language" "glsl" "path" "stereo_wall_composite_fragment_.glsl" "lines" 32 "characters" 1167 "sha256" "39d0f62d02af3295973dc73d9b8d483403fdde373c69257e7e80826f9cddec1f"} {"name" "code" "language" "kotlin" "path" "stereo_wall_composite_code_.kt" "lines" 25 "characters" 1234 "sha256" "453bea5ce58bd7498f4834af3a5a2ffab12db092c0d7de0dccc06d00c81e424c"}]}
```

```glsl [field-property box="stereo_wall_composite" name="vertex" path="stereo_wall_composite_vertex_.glsl"]
#version 460
// One triangle that covers the window: three vertices and no vertex data.
void main() {
    vec2 p = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
```

```glsl [field-property box="stereo_wall_composite" name="fragment" path="stereo_wall_composite_fragment_.glsl"]
#version 460
#extension GL_EXT_buffer_reference : require
// Packed pixels, one uint each: 10 bits each of sRGB-encoded red, green and blue.
layout(std430, buffer_reference) buffer Pixels {
    uint px[];
};
layout(push_constant) uniform P {
    Pixels left;
    Pixels right;
    uint width;
    uint height;
    uint decode;
} pc;
layout(location = 0) out vec4 outColor;

vec3 unpack(uint px) {
    return vec3(px & 1023u, (px >> 10) & 1023u, (px >> 20) & 1023u) / 1023.0;
}
vec3 srgbDecode(vec3 c) {
    return mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(0.04045, c));
}

// Over-under: the left eye in the top half of the window, the right eye in the bottom. The window
// is one eye wide and two high, and its pixels count from the top, as the eyes' rows do.
void main() {
    uvec2 f = uvec2(gl_FragCoord.xy);
    bool leftEye = f.y < pc.height;
    uint i = (f.y % pc.height) * pc.width + min(f.x, pc.width - 1u);
    vec3 rgb = unpack(leftEye ? pc.left.px[i] : pc.right.px[i]);
    // A 10-bit swapchain takes the encoded values as they are; an sRGB one is given them decoded.
    outColor = vec4(pc.decode == 1u ? srgbDecode(rgb) : rgb, 1.0);
}
```

```kotlin [field-property box="stereo_wall_composite" name="code" path="stereo_wall_composite_code_.kt"]
/*
The composite, in card A's window: both eyes of one simulation step, left above right.

Card B's eye reaches card A a few frames after card A drew its own eye of the same step, so card A
keeps its last six eyes, packed like card B's, and shows the one of the frame card B's eye is
stamped with (`toA.stampSeenByB`, set up in `link`). The shader is this box's `fragment` property.
*/
// Card A's eyes of its last six frames, by the frame the link gives each.
val ring = List(6) { pixelBuffer(cardA, eyeWidth, eyeHeight) }
cardA.renderList += "leftEye pixels" to leftEye.packPixels { ring[(toB.framesA % ring.size).toInt()] }

val composite = moduleHere(parameters(cardA) { depthTest = false })
cardA += "composite" to composite

val m = Mesh(cardA, composite)
// Card A's eye of the frame card B's eye shows, and card B's eye as it arrived.
m.left = { ring[(toA.stampSeenByB % ring.size).toInt()] }
m.right = { rightPixels.b }
m.width = { eyeWidth }
m.height = { eyeHeight }
// The pixels are sRGB-encoded: a 10-bit swapchain takes them as they are, an sRGB one decoded.
m.decode = { if (cardA.swapChain.tenBit) 0 else 1 }
// Three vertices, no index buffer: one triangle over the window.
m.set(3, 0) {}
composite += m named "wall"
```

## 10. physics

<!-- field-box id="stereo_wall_physics" index="9" -->

### Narrative

From `code`

Physics, on card A: damped Verlet through a 3D noise field, a ring of particles around the viewer,
written in place into `particles.a`. The shader is this box's `compute` property; edit it and reload
(`alt-r`).

Each run starts over from step 1, which seeds the particles. The step is written into the particles'
header, so it crosses to card B with them.

```edn [field-box id="stereo_wall_physics" role="properties"]
{"id" "stereo_wall_physics" "index" 9 "name" "physics" "parents" ["root" "stereo_wall_link"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "stereo_wall_link"} "name" "physics" "_tombstone" false "frame" #afield/rect [40.0 680.0 160.0 80.0]} "blockProperties" [{"name" "compute" "language" "glsl" "path" "stereo_wall_physics_compute_.glsl" "lines" 100 "characters" 4119 "sha256" "07d9a1be0a1b711406b292ca10ba9d29d5b446979630bac194b2dc0312366273"} {"name" "code" "language" "kotlin" "path" "stereo_wall_physics_code_.kt" "lines" 32 "characters" 1141 "sha256" "69d39f6156101a1eae127937e1177bb2a3bdf3e9505a9864eb7430cdb69fb7b4"}]}
```

```glsl [field-property box="stereo_wall_physics" name="compute" path="stereo_wall_physics_compute_.glsl"]
#version 460
#extension GL_EXT_buffer_reference : require
layout(local_size_x = 256) in;

// The particles: the simulation step they are at, then two vec4s each, position and previous position
// (its w holds, as uint bits, the step this particle's trail starts at).
layout(std430, buffer_reference) buffer Particles {
    uint step;
    uint count;
    uint pad0;
    uint pad1;
    vec4 s[];
};

layout(push_constant) uniform P {
    Particles particles;
    uint count;
    uint step; // this frame's simulation step, from 1
    float dt;
    float damping;
    float noiseScale;
    float strength;
    float respawn; // the fraction of particles teleported each step
    float ringRadius; // the particles ring the viewer at this radius,
    float ringWidth; // this deep each way,
    float ringHeight; // and this high each way
} pc;

vec3 hash3(vec3 p) {
    p = vec3(dot(p, vec3(127.1, 311.7, 74.7)), dot(p, vec3(269.5, 183.3, 246.1)), dot(p, vec3(113.5, 271.9, 124.6)));
    return -1.0 + 2.0 * fract(sin(p) * 43758.5453123);
}
// 3D gradient (Perlin) noise, quintic fade
float gnoise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    vec3 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    return mix(mix(mix(dot(hash3(i), f), dot(hash3(i + vec3(1, 0, 0)), f - vec3(1, 0, 0)), u.x),
    mix(dot(hash3(i + vec3(0, 1, 0)), f - vec3(0, 1, 0)), dot(hash3(i + vec3(1, 1, 0)), f - vec3(1, 1, 0)), u.x), u.y),
    mix(mix(dot(hash3(i + vec3(0, 0, 1)), f - vec3(0, 0, 1)), dot(hash3(i + vec3(1, 0, 1)), f - vec3(1, 0, 1)), u.x),
    mix(dot(hash3(i + vec3(0, 1, 1)), f - vec3(0, 1, 1)), dot(hash3(i + vec3(1, 1, 1)), f - vec3(1, 1, 1)), u.x), u.y), u.z);
}

// A point on the ring, from three numbers in -1..1.
vec3 seedPoint(vec3 r) {
    float angle = r.x * 3.14159265, radius = pc.ringRadius + r.y * pc.ringWidth * 0.9;
    return vec3(sin(angle) * radius, r.z * pc.ringHeight * 0.9, -cos(angle) * radius);
}
// A soft wall: pull back in, harder the further outside the ring.
vec3 contain(vec3 p) {
    vec2 outward = p.xz / max(length(p.xz), 1e-4);
    float radial = length(p.xz) - pc.ringRadius;
    vec3 back = vec3(0.0);
    if (abs(radial) > pc.ringWidth) back -= vec3(outward.x, 0.0, outward.y) * (radial - sign(radial) * pc.ringWidth);
    if (abs(p.y) > pc.ringHeight) back.y -= p.y - sign(p.y) * pc.ringHeight;
    return back * 40.0;
}
// An integer hash (lowbias32): an even roll per particle and step.
uint mix32(uint x) {
    x ^= x >> 16;
    x *= 0x7feb352du;
    x ^= x >> 15;
    x *= 0x846ca68bu;
    x ^= x >> 16;
    return x;
}

void main() {
    uint i = gl_GlobalInvocationID.x;
    // The step travels with the particles, so card B builds its rings at the step card A's are at.
    if (i == 0u) {
        pc.particles.step = pc.step;
        pc.particles.count = pc.count;
    }
    if (i >= pc.count) return;
    if (pc.step <= 1u) {
        // Seed on the ring from the particle's index.
        vec3 p = seedPoint(hash3(vec3(float(i) * 0.013, float(i % 977u) * 0.17, 3.7)));
        pc.particles.s[2u * i] = vec4(p, 1.0);
        pc.particles.s[2u * i + 1u] = vec4(p, uintBitsToFloat(pc.step));
        return;
    }
    // Teleport: a few particles jump somewhere new each step, with no velocity, and their trails restart there.
    float roll = float(mix32(i * 0x9E3779B9u ^ mix32(pc.step))) / 4294967296.0;
    if (roll < pc.respawn) {
        vec3 np = seedPoint(hash3(vec3(float(i) * 0.013, float(pc.step) * 0.71, 9.1)));
        pc.particles.s[2u * i] = vec4(np, 1.0);
        pc.particles.s[2u * i + 1u] = vec4(np, uintBitsToFloat(pc.step));
        return;
    }
    vec3 p = pc.particles.s[2u * i].xyz;
    vec4 previous = pc.particles.s[2u * i + 1u];
    float t = float(pc.step) * pc.dt * 0.2;
    vec3 q = p * pc.noiseScale;
    vec3 a = vec3(gnoise(q + vec3(0.0, 0.0, t)), gnoise(q + vec3(31.4, 0.0, t)), gnoise(q + vec3(0.0, 47.2, t))) * pc.strength;
    a += contain(p);
    // Damped Verlet.
    vec3 next = p + (p - previous.xyz) * pc.damping + a * pc.dt * pc.dt;
    pc.particles.s[2u * i] = vec4(next, 1.0);
    pc.particles.s[2u * i + 1u] = vec4(p, previous.w);
}
```

```kotlin [field-property box="stereo_wall_physics" name="code" path="stereo_wall_physics_code_.kt"]
/*
Physics, on card A: damped Verlet through a 3D noise field, a ring of particles around the viewer,
written in place into `particles.a`. The shader is this box's `compute` property; edit it and reload
(`alt-r`).

Each run starts over from step 1, which seeds the particles. The step is written into the particles'
header, so it crosses to card B with them.
*/
val physics = computeModuleHere(parameters(cardA) {})
val m = ComputeMesh(cardA, physics)
physics += "step" to m
// The history pass reads what this one wrote.
physics += "written" to computeBarrier()
cardA += "physics" to physics

val n = particleCount
val first = cardA.frameCounter
m.particles = { particles.a }
m.count = { n }
m.step = { (cardA.frameCounter - first + 1).toInt() }
m.dt = { 1f / 60f }
m.damping = { 0.985f }
m.noiseScale = { 0.9f }
m.strength = { 6f }
m.respawn = { respawn }
m.ringRadius = { ringRadius }
m.ringWidth = { ringRadius * 0.4f }
// The ring as high as the eye sees at its radius (tan of half the view is pi / aspect), a little less.
m.ringHeight = { ringRadius * PI.toFloat() * eyeHeight / eyeWidth * 0.8f }
m.x = (n + 255) / 256
m.y = 1
m.z = 1
```

## 11. report

<!-- field-box id="stereo_wall_report" index="10" -->

### Narrative

From `code`

Every two seconds: the frame rate, each eye's GPU time on its own card, and each direction of the
link (bytes a frame, the trip's time and bandwidth, and how long the sending card waited for its
snapshot). The composite shows card A's frame minus what it reports as "frames old".

```edn [field-box id="stereo_wall_report" role="properties"]
{"id" "stereo_wall_report" "index" 10 "name" "report" "parents" ["root" "stereo_wall_eyes"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "stereo_wall_eyes"} "name" "report" "_tombstone" false "frame" #afield/rect [940.0 680.0 160.0 80.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "stereo_wall_report_code_.kt" "lines" 27 "characters" 1067 "sha256" "bd90159d28dd5cf710e1dda98366f39204c7a1ed04445425f7e5b5ad381e5db8"}]}
```

```kotlin [field-property box="stereo_wall_report" name="code" path="stereo_wall_report_code_.kt"]
/*
Every two seconds: the frame rate, each eye's GPU time on its own card, and each direction of the
link (bytes a frame, the trip's time and bandwidth, and how long the sending card waited for its
snapshot). The composite shows card A's frame minus what it reports as "frames old".
*/
import afield.cuda.GpuLink

leftEye.profileGpu = true
rightEye.profileGpu = true

fun eyeMs(eye: RenderToTexture) = eye.gpuSample?.milliseconds?.let { "%.1f ms".format(it) } ?: "-"
fun leg(link: GpuLink) = link.stats.let {
    "%d MB in %.2f ms (%.1f GB/s), sender waits %.2f ms"
        .format(it.bytesPerCopy / 1_000_000, it.meanCopyMs, it.gigabytesPerSecond, it.meanSnapshotMs)
}

frames {
    while (true) {
        val t0 = System.nanoTime()
        120 { frame() }
        val fps = 120 / ((System.nanoTime() - t0) / 1e9)
        println(
            "%.1f fps; eyes: left (A) ${eyeMs(leftEye)}, right (B) ${eyeMs(rightEye)}; ".format(fps) +
                "A to B ${leg(toB)}; B to A ${leg(toA)}; composite ${toB.framesA - toA.stampSeenByB} frames old",
        )
    }
}
```

