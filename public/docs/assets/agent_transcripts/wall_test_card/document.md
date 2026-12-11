# Field Document: wall_test_card

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 2 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. wall

<!-- field-box id="wall_test_card_wall" index="0" -->

### Narrative

From `code`

The wall: one window covering the wall's whole X screen, and a renderer on the card that drives
it, the RTX PRO 6000 at 01:00. Boxes beneath this one draw on the wall through `renderer`.

The wall is four 3204x4096 outputs in a row, which X makes one screen, `:0.1`, 12816x4096 (the
layout is in /etc/X11/xorg.conf; never change it while X runs). The window opens there whatever
display Field started on, so Field's editor stays on the control monitor, and it is taken out of
the window manager, which would otherwise fit it to one monitor. NVIDIA flips it straight to the
outputs.

Launch this box first. Stop it to close the window.

```edn [field-box id="wall_test_card_wall" role="properties"]
{"id" "wall_test_card_wall" "index" 0 "name" "wall" "parents" ["root"] "children" ["wall_test_card_card"] "properties" {"children" #{#afield/box "wall_test_card_card"} "parents" #{#afield/box "root"} "name" "wall" "_tombstone" false "frame" #afield/rect [40.0 40.0 300.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "wall_test_card_wall_code_.kt" "lines" 53 "characters" 2342 "sha256" "590d0302331734127b9319451f88309dd5dad7ea389df34e721ba1e7d33baced"}]}
```

```kotlin [field-property box="wall_test_card_wall" name="code" path="wall_test_card_wall_code_.kt"]
/*
The wall: one window covering the wall's whole X screen, and a renderer on the card that drives
it, the RTX PRO 6000 at 01:00. Boxes beneath this one draw on the wall through `renderer`.

The wall is four 3204x4096 outputs in a row, which X makes one screen, `:0.1`, 12816x4096 (the
layout is in /etc/X11/xorg.conf; never change it while X runs). The window opens there whatever
display Field started on, so Field's editor stays on the control monitor, and it is taken out of
the window manager, which would otherwise fit it to one monitor. NVIDIA flips it straight to the
outputs.

Launch this box first. Stop it to close the window.
*/
import afield.app.protocol.Rect
import afield.graphics.vulkan.device.GpuChoice
import afield.graphics.vulkan.util.bypassWindowManager
import afield.graphics.vulkan.util.useX11Display

prop<Window>(window)
prop<Renderer>(renderer)

// Native windows from here on open on the wall's X screen.
useX11Display(":0.1")

once.renderer {
    /*
    A workaround for some NVIDIA craziness: the first window a Field process opens on the wall's
    screen never reaches the outputs (the driver never flips it; why is not yet known), and the next
    one does. So draw a few frames into a throwaway window first, close it, then open the real one.
    */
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

println(
    "wall: ${renderer.physicalDevice.describe()}, ${window.width}x${window.height}, " +
        if (renderer.swapChain.tenBit) "10-bit" else "8-bit (the wall's X screen is not at depth 30)",
)
start(renderer::run)
```

## 2. test card

<!-- field-box id="wall_test_card_card" index="1" -->

### Narrative

From `code`

The test card: four outputs side by side and two eyes over-under (left eye on top), drawn by the
`wall` box's renderer.

Each output shows its number (1-4) in both eyes and the eye ("L" top, "r" bottom, tinted apart), a
256/1024-pixel grid, a 1-pixel border at every output and eye edge, a circle (round = square
pixels), two grey ramps, colour bars, and a centre cross shifted left and right in the two eyes
(stereo pairing). A white bar sweeps across all four outputs every four seconds and a counter
shows the frame number: the bar should cross output edges without a break or a tear.

The second ramp is a tenth of the first, from mid grey up, stretched across the panel: an 8-bit
path shows about 26 steps in it, a 10-bit one about 102.

Below the ramps, in each eye, the ring: one dark grey ramp rising and falling once round all four
outputs, turning once a minute, in two stripes. The upper one, marked 8, is rounded to 8 bits in the
shader; the lower, marked 10, is sent as it is. On the wall at depth 30 the upper shows bands about
100 pixels wide and the lower bands a quarter of that; on an 8-bit path they look the same.

The card is this box's `fragment` property (open it with the editor's property switcher, `f1` or
`ctrl-P`); edit it and reload (`alt-r`).

```edn [field-box id="wall_test_card_card" role="properties"]
{"id" "wall_test_card_card" "index" 1 "name" "test card" "parents" ["root" "wall_test_card_wall"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root" #afield/box "wall_test_card_wall"} "name" "test card" "_tombstone" false "frame" #afield/rect [40.0 200.0 300.0 100.0]} "blockProperties" [{"name" "vertex" "language" "glsl" "path" "wall_test_card_card_vertex_.glsl" "lines" 6 "characters" 219 "sha256" "dca62461f73a45afbbb7bb8f8724fd04453e0f70c56607974bccd92b83520b3a"} {"name" "fragment" "language" "glsl" "path" "wall_test_card_card_fragment_.glsl" "lines" 129 "characters" 6098 "sha256" "517dbd9bf8b5369ffc0247e465d4a6d1848da4a728de88dd6a2a2d1f1eb44c20"} {"name" "code" "language" "kotlin" "path" "wall_test_card_card_code_.kt" "lines" 37 "characters" 1903 "sha256" "035bf1c12474ca86f09f7bd74712c62d93279086d92aa2bddf2d1d59f6bdeec1"}]}
```

```glsl [field-property box="wall_test_card_card" name="vertex" path="wall_test_card_card_vertex_.glsl"]
#version 460
// One triangle that covers the window: three vertices and no vertex data.
void main() {
    vec2 p = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
```

```glsl [field-property box="wall_test_card_card" name="fragment" path="wall_test_card_card_fragment_.glsl"]
#version 460
layout(push_constant) uniform P {
    float width;
    float height;
    float outputs;
    float time;
    uint frame;
    uint tenBit;
} pc;
layout(location = 0) out vec4 outColor;

// One seven-segment glyph in a 1 x 2 box: bits a b c d e f g = 1 2 4 8 16 32 64.
float segment(vec2 p, vec2 a, vec2 b, float w) {
    vec2 pa = p - a, ba = b - a;
    float h = clamp(dot(pa, ba) / dot(ba, ba), 0.0, 1.0);
    float L = length(pa - ba * h);
    float Lw = fwidth(L);
    return smoothstep(L-Lw, L+Lw, w);
}
float glyph(vec2 p, int bits) {
    if (p.x < -0.2 || p.x > 1.2 || p.y < -0.2 || p.y > 2.2) return 0.0;
    float w = 0.12, s = 0.0;
    if ((bits & 1) != 0) s += segment(p, vec2(0, 2), vec2(1, 2), w);
    if ((bits & 2) != 0) s += segment(p, vec2(1, 2), vec2(1, 1), w);
    if ((bits & 4) != 0) s += segment(p, vec2(1, 1), vec2(1, 0), w);
    if ((bits & 8) != 0) s += segment(p, vec2(0, 0), vec2(1, 0), w);
    if ((bits & 16) != 0) s += segment(p, vec2(0, 0), vec2(0, 1), w);
    if ((bits & 32) != 0) s += segment(p, vec2(0, 1), vec2(0, 2), w);
    if ((bits & 64) != 0) s += segment(p, vec2(0, 1), vec2(1, 1), w);
    return min(s, 1.0);
}
const int DIGITS[10] = int[10](0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F);
float digit(vec2 p, int d) {
    return glyph(p, DIGITS[d]);
}
// A number of up to 6 digits, right-aligned at p.x = 0, each digit 1.5 wide.
float number(vec2 p, uint n) {
    float s = 0.0;
    for (int i = 0; i < 6; i++) {
        s = max(s, digit(p - vec2(-1.5 * float(i + 1) + 0.25, 0.0), int(n % 10u)));
        n /= 10u;
        if (n == 0u) break;
    }
    return s;
}

void main() {
    vec2 f = gl_FragCoord.xy; // pixels, y down
    float outW = pc.width / pc.outputs;
    float eyeH = pc.height * 0.5;
    int out_ = int(f.x / outW);
    bool leftEye = f.y < eyeH; // over-under: left eye on top
    vec2 local = vec2(f.x - float(out_) * outW, f.y - (leftEye ? 0.0 : eyeH)); // within this output's eye

    vec3 tint = leftEye ? vec3(0.10, 0.55, 0.65) : vec3(0.65, 0.20, 0.55);
    vec3 c = tint * 0.18;

    // Grid: thin every 256 px, brighter every 1024, both from each panel's own corner.
    vec2 g = mod(local, 256.0), G = mod(local, 1024.0);
    if (min(g.x, g.y) < 1.0) c += tint * 0.35;
    if (min(G.x, G.y) < 2.0) c += tint * 0.6;

    // Borders: 1 px white at every output and eye edge.
    if (local.x < 1.0 || local.x > outW - 1.0 || local.y < 1.0 || local.y > eyeH - 1.0) c = vec3(1.0);

    // A circle per panel: round only if the pixels are square.
    vec2 centre = vec2(outW, eyeH) * 0.5;
    float r = length(local - centre), radius = min(outW, eyeH) * 0.42;
    if (abs(r - radius) < 2.0) c = vec3(0.9);

    // Ramps, in output code values: a full ramp across each panel, then a tenth of it, from mid grey up,
    // stretched across the panel. An 8-bit path shows 256 (and 26) steps; a 10-bit one, 1024 (and 102).
    float rampAt = local.x / outW;

    // if you really want to see 8 bits even on a 10 bit clean path
    //    rampAt = floor(rampAt*256)/256.0;

    if (local.y > eyeH * 0.60 && local.y < eyeH * 0.66) c = vec3(rampAt);
    if (local.y > eyeH * 0.67 && local.y < eyeH * 0.73) c = vec3(rampAt * 0.1+0.5);

    // The ring: two stripes running round the whole wall, one dark grey ramp that rises and falls once
    // over all four outputs (so it joins itself where output 4 meets output 1) and turns once a minute.
    // The upper stripe is rounded to 8 bits here, the lower is sent as it is: on a 10-bit path the
    // lower is four times as finely stepped (100-pixel bands above, 25 below), on an 8-bit one the two
    // are the same.
    float around = fract(f.x / pc.width + pc.time / 60.0);
    float ring = 0.04 + 0.25 * (1.0 - abs(2.0 * around - 1.0));
    bool eightBit = local.y > eyeH * 0.75 && local.y < eyeH * 0.82;
    bool asSent = local.y > eyeH * 0.83 && local.y < eyeH * 0.90;
    if (eightBit) c = vec3(floor(ring * 255.0 + 0.5) / 255.0);
    if (asSent) c = vec3(ring);
    // Each stripe's bits, at the left of every panel.
    if (eightBit || asSent) {
        float top = eyeH * (eightBit ? 0.75 : 0.83), tall = eyeH * 0.07;
        vec2 bq = (local - vec2(260.0, top + tall * 0.85)) / (tall * 0.35) * vec2(1.0, -1.0);
        c = mix(c, vec3(0.9), number(bq, eightBit ? 8u : 10u));
    }

    // Colour bars along the bottom of each panel.
    if (local.y > eyeH - 160.0 && local.y < eyeH - 40.0) {
        int bar = int(local.x / (outW / 8.0));
        vec3 bars[8] = vec3[8](vec3(1), vec3(1, 1, 0), vec3(0, 1, 1), vec3(0, 1, 0), vec3(1, 0, 1), vec3(1, 0, 0), vec3(0, 0, 1), vec3(0));
        c = bars[clamp(bar, 0, 7)] * 0.85;
    }

    // The output number, large, and the eye ("L" top, "r" bottom) beside it.
    vec2 q = (local - vec2(outW * 0.5 - 520.0, eyeH * 0.5 + 360.0)) / 360.0 * vec2(1.0, -1.0);
    float ink = digit(q, out_ + 1);
    ink = max(ink, glyph(q - vec2(1.7, 0.0), leftEye ? 0x38 : 0x50));
    if (ink > 0.0) c += vec3(1.0)*ink;

    // The frame counter, small, top right of each panel.
    vec2 fq = (local - vec2(outW - 80.0, 220.0)) / 90.0 * vec2(1.0, -1.0);
    float num = number(fq, pc.frame);
    if (num > 0.0) c = vec3(1.0, 0.9, 0.3)*num;

    // Stereo pairing: a cross at the wall's centre, shifted 40 px left in the left eye and right in the right.
    vec2 wallLocal = vec2(f.x, local.y) - vec2(pc.width * 0.5 + (leftEye ? -40.0 : 40.0), eyeH * 0.5);
    if ((abs(wallLocal.x) < 3.0 && abs(wallLocal.y) < 200.0) || (abs(wallLocal.y) < 3.0 && abs(wallLocal.x) < 200.0)) c = vec3(1.0, 0.3, 0.2);

    // A bar sweeping across the whole wall every 4 seconds: it should cross output edges cleanly.
    float sweep = mod(pc.time / 4.0, 1.0) * pc.width;
    if (abs(f.x - sweep) < 24.0) c = vec3(1.0);

    // c is in output code values. A 10-bit (unorm) swapchain takes them as they are; the
    // default 8-bit sRGB one encodes what it is given, so give it the decoded value.
    vec3 decoded = mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(0.04045, c));
    outColor = vec4(pc.tenBit == 1u ? c : decoded, 1.0);
}
```

```kotlin [field-property box="wall_test_card_card" name="code" path="wall_test_card_card_code_.kt"]
/*
The test card: four outputs side by side and two eyes over-under (left eye on top), drawn by the
`wall` box's renderer.

Each output shows its number (1-4) in both eyes and the eye ("L" top, "r" bottom, tinted apart), a
256/1024-pixel grid, a 1-pixel border at every output and eye edge, a circle (round = square
pixels), two grey ramps, colour bars, and a centre cross shifted left and right in the two eyes
(stereo pairing). A white bar sweeps across all four outputs every four seconds and a counter
shows the frame number: the bar should cross output edges without a break or a tear.

The second ramp is a tenth of the first, from mid grey up, stretched across the panel: an 8-bit
path shows about 26 steps in it, a 10-bit one about 102.

Below the ramps, in each eye, the ring: one dark grey ramp rising and falling once round all four
outputs, turning once a minute, in two stripes. The upper one, marked 8, is rounded to 8 bits in the
shader; the lower, marked 10, is sent as it is. On the wall at depth 30 the upper shows bands about
100 pixels wide and the lower bands a quarter of that; on an 8-bit path they look the same.

The card is this box's `fragment` property (open it with the editor's property switcher, `f1` or
`ctrl-P`); edit it and reload (`alt-r`).
*/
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

