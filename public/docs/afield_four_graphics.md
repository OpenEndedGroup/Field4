# Field 4 Graphics

<div data-field-transcript-gallery hidden></div>

Build a window, draw into it, and then start changing what the GPU does. This curriculum takes you
from a triangle through cameras, textures, compute shaders and particles, with each lesson in a
box you can run and edit. For a shorter first encounter, try [Graphics on the GPU](tour_gpu_graphics.md).

Open **Welcome → Starting points → canonical_graphics** to get an editable copy
of this complete graphics curriculum, including its code and shader sidecars.
Launch the **window** box first, then the lesson you want to explore. The bundled
original stays unchanged, and opening it again makes another fresh copy.


`Field 4` is Field's direct Vulkan path. Vulkan is a powerful, low-level graphics API that is notorious for how hard it is to write code for. Field turns it into something that is pleasant to hack on in real time. But [p5.js](https://p5js.org) it ain't.

A graphics box usually has three parts:

- Kotlin code that creates modules, meshes, buffers, cameras, textures, and renderer connections.
- Shader properties: properties of the box, such as `vertex`, `fragment`, `compute`, or `vertex_fragment`, that hold GLSL code. You switch the code editor to one of them and edit it like the box's Kotlin.
- Reflected accessors that Field generates by reading the shader interface. Field compiles the shaders, reads which inputs, buffers, uniforms and push constants they declare, and gives the box Kotlin properties with the same names, so you never write binding numbers or byte offsets by hand.

In any graphics engine, the low-level view that the GPU has of the data and the high-level CPU view of it have to match. In Field the low-level view is written in GLSL (or [Slang](#slang)), and the high-level view in Kotlin (or another of Field's languages). The GLSL drives that conversation, and the Kotlin side follows it. If a vertex shader declares `layout(location = 0) in vec3 pos`, the Kotlin side can write `pos.add(...)` inside `m.set { ... }`. If a shader declares a push constant member named `vertexData`, the Kotlin side can assign `m.vertexData = { vertexData }`. A shader is both the code that runs on the GPU and the contract that shapes the Kotlin API for its box.

<iframe
  src="offline.html?file=assets/canonical_graphics/metadata.edn"
  title="Canonical Graphics Offline Viewer"
  style="width:100%; height:640px; border:1px solid #444; border-radius:8px; background:#111;"
  loading="lazy"
  allowfullscreen>
</iframe>

This page is about the low-level Vulkan pieces: what you need for the kind of shader hacking
behind a lot of new media art and data visualization. For more standard photorealistic rendering,
progressive PBR with environment lighting, glass and editable
material shaders, see [Progressive path tracing](path_tracing.md), including
[glTF and GLB import](path_tracing.md#loading-gltf-and-glb-models). It renders into
an ordinary `RenderToTexture`, so its output can be combined with the techniques
in this guide. The [firefly controls](path_tracing.md#reducing-bright-specks) help
keep interactive previews clean.

## Hello triangle, first attempt

The [triangle replay](agent_transcripts.md#afield_four_traditional_triangle) creates the draw
box. Connect it under a running renderer before you run its code.

Start with the rite of passage for any new graphics system: getting a triangle on the screen. That needs one of everything: one shader module, one mesh to draw, one renderer and one window. The code below makes each of these in turn:

- `moduleHere { ... }` creates a shader module, one draw pipeline, from the `vertex` and `fragment` shader properties of the box it runs in. If the box has no shader of its own yet, `moduleHere` first fills both properties with a small working default (a vertex shader with a single `pos` input and a flat orange fragment shader), so the code compiles and draws something from the first run. You then edit those shaders in place.
- `Mesh()` creates the draw data: vertex buffers whose names come from the vertex shader's inputs, plus an index buffer.
- `module += m named "my mesh"` attaches the mesh to the module, so the module draws it.
- `renderer += module` adds the module to the renderer, which draws it into the window every frame. `renderer` is already there because this box is connected beneath a renderer box.

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/00-traditional-triangle.png" alt="a single right triangle filling most of a native render window against black, its right angle at the bottom right. The fill is interpolated from vertex colours: deep blue at the bottom left corner, teal along the bottom edge, and green at the apex top right" wait="0.25" timeout="10" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="four-traditional-triangle" macro-file="../../dev_docs/agents/transcripts/afield_four_traditional_triangle.yaml" capture-box="agent_four_traditional_triangle"}
// A module is one draw pipeline: this box's `vertex` and `fragment` shaders plus
// the meshes it draws. `renderer` is inherited from the renderer parent box.
var module = moduleHere {
    primitiveType = triangle_strip
}

// A Mesh holds vertex buffers whose names come from the vertex shader's `in`
// attributes (`pos`, `col`), plus the index buffer `tri`.
var m = Mesh()
module += m named "my mesh"
renderer += module

// Room for 3 vertices and 3 indices; inside, `pos`, `col` and `tri` append data.
m.set(3, 3) {
    // x, y, z for each of the three corners, in clip space (-1..1)
    pos.add(0, 0, 0, 0.5, 0, 0, 0.5, 0.5, 0)

    // one RGBA colour per vertex, `it` running 0, 1, 2
    3 {
        col.add(0, it / 3.0, 1 - it / 3.0, 1)
    }
    tri.add(0, 1, 2)
}
```

The `m.set(3, 3)` call says: allocate three vertices and three indices. Inside that block, `pos`, `col`, and `tri` are generated writers. `tri.add(0,1,2)` gives the triangle strip its three indices.

The vertex shader declares the attributes that produce those generated writers:
 
```diffstatic {data-lang=glsl}
#version 450
layout (location = 0) in vec3 pos;
layout (location = 1) in vec4 col;
layout (location = 0) out vec4 fcol;

void main()
{
    fcol = col;
    gl_Position = vec4(pos, 1);
}
```

`layout(location = 0) in vec3 pos` is why Kotlin can compile something like `pos.add(...)`. `layout(location = 1) in vec4 col` is why Kotlin can compile `col.add(...)`. The shader copies `col` to `fcol`, and the fragment shader receives that value at the matching location:

```diffstatic {data-lang=glsl}
#version 450
layout(location = 0) out vec4 uFragColor;
layout(location = 0) in vec4 fcol;

void main()
{
    uFragColor = vec4(1.0, 0.8, 0.4, 1.0) * fcol;
}
```

The first example is as small as it can be: vertex data is written directly into the mesh, the shader reads it as vertex attributes, and the fragment shader colors the pixels.

## Hello triangle, second attempt

The first triangle put `pos` and `col` directly into the mesh's vertex buffers. That is completely supported, and it is the closest to what you were taught if you learned OpenGL (or Three.js), but it is not the most general or flexible way to feed a shader. Sometimes you want a buffer that is visible as an ordinary named resource in the shader: perhaps the geometry changes every frame, perhaps a compute shader fills it, or perhaps several draws share it. This example uses the simplest version of that pattern: write a few positions into a `defaultBuffer`, bind that buffer to a reflected push-constant member, and draw vertices by index.

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/01-buffer-triangles.png" alt="three triangles against black: a bronze triangle on the left, a magenta-to-green triangle in the middle, and a blue-grey triangle on the right with a lighter overlapping region" wait="0.25" timeout="10" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="four-buffer-triangles" source-box="assets/canonical_graphics/af0946dd-f25d-4355-984d-f0d24a43ee12" source-box-properties="vertex,fragment" source-box-wait="0.1"}
var module = moduleHere { primitiveType = triangles }
var m = Mesh()
module += m named "someMesh"
renderer += module

var vertexData = defaultBuffer {
    perFrame = true
    size = 9.vec4s
}.buffer

m.vertexData = { vertexData }

vertexData.write {
    put(vec(-0.8, -0.6, 0.0, 1.0))
    put(vec(-0.2, -0.6, 0.0, 1.0))
    put(vec(-0.5, 0.2, 0.0, 1.0))

    put(vec(-0.1, -0.4, 0.0, 1.0))
    put(vec(0.5, -0.4, 0.0, 1.0))
    put(vec(0.2, 0.5, 0.0, 1.0))

    put(vec(0.2, -0.8, 0.0, 1.0))
    put(vec(0.8, -0.8, 0.0, 1.0))
    put(vec(0.5, 0.0, 0.0, 1.0))
}

m.resize(9)
```

There are three moving pieces here. `defaultBuffer { ... }.buffer` allocates GPU-visible storage. `vertexData.write { ... }` fills it with nine `vec4` positions, three per triangle. `m.resize(9)` tells the draw to consume nine vertices. If this were animated, the same code would move the `write` and `resize` calls into a `frames { ... }` loop (see [Frames and the animation loop](animation_time_model.md)).

The shader side uses a Vulkan buffer reference:

```diffstatic {data-lang=glsl}
#version 450
#extension GL_EXT_buffer_reference : require

layout(std430, buffer_reference) buffer vertexData
{
    vec4 positions[];
};

layout(push_constant) uniform matrices {
    mat4 p;
    mat4 m;
    vertexData vertexData;
} pc;

layout(location=0) out vec4 localColor;

float wrap(int a, int b) {
    // Divide as floats so the ramp includes intermediate channel values.
    return float(a % b) / float(b - 1);
}

void main()
{
    gl_Position = vec4(pc.vertexData.positions[gl_VertexIndex].xyz, 1);
    localColor = vec4(
    wrap(gl_VertexIndex, 3),
    wrap(gl_VertexIndex, 5),
    wrap(gl_VertexIndex, 11),
    1.0);
}
```

The important name is `vertexData`. It appears in the push constant block, so Field reflects it into `m.vertexData`. The Kotlin line `m.vertexData = { vertexData }` binds the buffer created in Kotlin to the shader member read as `pc.vertexData`.

The fragment shader just consumes the color produced by the vertex shader:

```diffstatic {data-lang=glsl}
#version 450
layout(location = 0) out vec4 uFragColor;
layout(location = 0) in vec4 localColor;

void main()
{
    uFragColor = vec4(localColor.rgb, 0.3);
}
```

## Camera matrices in a UBO

The previous two examples draw in clip-space coordinates. To draw from a camera, the shader needs projection and view matrices. This version stores those matrices in a uniform buffer owned by the module.

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/01b-ubo-camera.png" alt="a wide black window holding a receding row of ten right triangles, small at the far left and growing steadily towards the right as they approach the camera, each stepped slightly lower than the last. Every triangle is shaded from magenta at its lower left to pale cream at its upper right, the perspective coming from the projection and view matrices the module's uniform buffer supplies" wait="0.25" timeout="10" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="four-ubo-camera" source-box="assets/canonical_graphics/85e8478b-529b-406e-b835-7c00912848f2" source-box-properties="vertex,fragment" source-box-wait="0.1"}
var m = Mesh()
var module = moduleHere()

module += "mainMesh" to m
renderer += module

val camera = Camera()
camera.at = vec(-8, 2, 7)

module.view.m = camera.m()
module.view.p = camera.p()

for (n in 1..80) {
    m.set(3 * n, 1 * n) {
        n {
            val z = 0.0 + it
            pos.add(0, 0, -1 + z, 1.0, 0.1, z, 1, 1, z)
            3 {
                col.add(10 - it * 0, it / 3.0, 1 - it / 3.0, 1)
            }
            tri.add(0 + 3 * it, 1 + 3 * it, 2 + 3 * it)
        }
    }
}
```

The shader declares a UBO named `view`:

```diffstatic {data-lang=glsl}
#version 450
layout (location = 0) in vec3 pos;
layout (location = 1) in vec4 col;
layout (location = 0) out vec4 fcol;

layout (set=0, binding = 0) uniform view {
    mat4 p;
    mat4 m;
} cam;

void main()
{
    gl_Position = cam.p * cam.m * vec4(pos, 1);
    fcol = col;
}
```

Because the uniform block is named `view`, the Kotlin side writes `module.view.p` and `module.view.m`. The module owns this resource because the block is declared at descriptor set/binding scope, not as a per-mesh push constant.

`moduleHere()` generates a Kotlin class per uniform block, named by capitalising the block's name. When that name is already a type the box imports, the class gets `Block` on the end instead: a block called `camera` generates `CameraBlock`, so `Camera()` is still Field's camera.

## Camera as push constants

For quick sketches, it is often simpler for the mesh to carry the camera matrices as push constants. The draw data still lives in `m`, but now `m.p` and `m.m` are assigned directly before the draw.

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/02-camera-matrices.png" alt="the same receding row of ten right triangles growing from far left to near right across a black window, here in flat pale cream with no vertex-colour gradient. The camera framing is identical to the uniform-buffer version because only where the matrices are stored has changed" wait="0.25" timeout="10" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="four-camera-matrices" source-box="assets/canonical_graphics/b2ba23e8-18e5-4f07-a709-2b89116a83b3" source-box-properties="vertex,fragment" source-box-wait="0.1"}
var m = Mesh()
var module = moduleHere()

module += "mainMesh" to m
renderer += "boo" to module

val camera = Camera()
camera.at = vec(-8, 2, 7)

m.p = camera.p
m.m = camera.m

for (n in 1..80) {
    m.set(3 * n, 1 * n) {
        n {
            val z = 0.0 + it
            pos.add(0, 0, -1 + z, 1.0, 0.1, z, 1, 1, z)
            3 {
                col.add(0, it / 3.0, 1 - it / 3.0, 1)
            }
            tri.add(0 + 3 * it, 1 + 3 * it, 2 + 3 * it)
        }
    }
}
```

The GLSL is almost identical to the UBO version, but the matrices are now push constants:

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

That is why the Kotlin changed from `module.camera.p = ...` to `m.p = ...`. `p` and `m` are reflected onto the mesh because the shader reads them from the per-draw push constant block.

## Keyboard camera

[`KeyCamera`](reference/graphics.md#keycamera-kt-keycamera) does not change the shader contract. It wraps a `Camera` and updates it from keyboard input while the renderer runs.

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/02-keyboard-camera.png" alt="a small square window holding one pale cream right triangle, its vertical edge at the left and its right angle at the bottom left, seen at whatever angle the keyboard camera had reached when the frame was captured" wait="0.25" timeout="10" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="four-keyboard-camera" source-box="assets/canonical_graphics/954d64d5-ee3f-4cb7-8ac7-1e2cce8a9073" source-box-properties="vertex,fragment" source-box-wait="0.1"}
var module = moduleHere()
var m = Mesh()

module += m named "mainMesh"
renderer += module

val camera = Camera()
// The quad runs from (0, 0) to (1, 1): aim at its centre, close enough that it fills the window.
camera.at = vec(0.5, 0.5, -0.8)
camera.target = vec(0.5, 0.5, 0)
m.p = camera.p
m.m = camera.m

m.set(3, 1) {
    val z = 0.0
    pos.add(0, 0, 0 + z, 1.0, 0.1, z, 1, 1, z)
    tri.add(0, 1, 2)
}

var kc by keyCamera(camera = camera)
```

The shader is the same push-constant shape as the previous section, just without the color attribute. Camera control is ordinary Kotlin state around the same rendering contract.

With the render window focused, these keys move the camera. Movement glides to a stop after you let go, and steps are a fraction of the distance to the camera's target, so the same key moves less up close.

| Key | Moves | With Shift |
| --- | --- | --- |
| W / Up, S / Down | forward, back (the target moves too) | forward, back toward a fixed target |
| A, D | left, right | the same, with the target fixed |
| E, C | up, down | the same, with the target fixed |
| Left, Right | turn in place | orbit around the target |
| Page Up, Page Down | tilt in place | orbit up and down around the target |
| Z / `,`, X / `.` | roll | |
| `-`, `=` | narrow, widen the field of view | in finer steps |
| R | reset to where the camera started | |

Re-running the box replaces the controls rather than adding a second set, because `keyCamera` registers them under the property's name (`kc` here).

## Compute shader

Compute modules use the same box model, but instead of drawing vertices they dispatch workgroups: groups of GPU threads that run the same shader together. This example writes an input buffer, dispatches a `ComputeMesh`, reads the output buffer back every frame, and shows the first ten floats in the box's `trace` output channel. Nothing is drawn to the graphics window; the trace is the result:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/03-compute-trace.png" alt="the box's trace output channel holding one line, the frame counter followed by the first ten floats of the output buffer: 3.0 13.0 26.0 39.0 56.0 44.0 81.0 95.0 109.0 75.0" capture="box" graphics-context=true execution="launch" open-outputs="true" wait-output="true" wait-output-kind="display" wait="2" w="400" h="60" x="24" y="180" timeout="120" embed=true name="four-compute-trace" source-box="assets/canonical_graphics/8b8d3306-5c31-49aa-ab27-659a992ebd09" source-box-properties="compute" source-box-wait="0.1"}
var numVec4 = 16

var module = computeModuleHere {
    ssboSizer = { ubo ->
        numVec4 * 4 * 4
    }
}

var m = ComputeMesh()
var localSize = 16
// Include a partial final group; the shader guards both buffer lengths.
m.x = (numVec4 + localSize - 1) / localSize
m.y = 1
m.z = 1

module += "mainInvocation" to m
renderer += "runCompute" to module

module.InputBuffer.mapAndWrite {
    this.clear()
    for (n in 0 until numVec4) {
        this.add(n.toFloat() * 13.0)
    }
    this.clear()
}

var fr = 0
frames {
    while (true) {
        module.OutputBuffer.mapAndRead {
            var s = "${fr}:: "
            this.clear()
            for (n in 0 until 10) s += this.get(n).toString() + " "
            display("trace", s)
        }

        fr++
        frame()
    }
}
```

The compute shader declares its workgroup size and two storage buffers:

```diffstatic {data-lang=glsl}
#version 450
layout(local_size_x = 16, local_size_y = 1, local_size_z = 1) in;

layout(set=0, binding = 0) writeonly buffer OutputBuffer {
    vec4 outData[];
};

layout(set=0, binding = 1) readonly buffer InputBuffer {
    vec4 inData[];
};


void main() {
    uint idx = gl_GlobalInvocationID.x;
    // Array lengths reflect the actual SSBO allocation, including edited element counts.
    if (idx >= uint(min(inData.length(), outData.length()))) return;
    outData[idx] = inData[idx] * vec4(1,1,1,1) +
    vec4(3 + idx * 1, -(idx * 21.0), idx * 3, idx * 4);
}
```

`layout(local_size_x = 16)` matches the Kotlin `localSize`. `m.x`, `m.y`, and `m.z` set the dispatch dimensions, counted in workgroups. Here `numVec4` is 16 and `localSize` is 16, so `m.x = (16 + 16 - 1) / 16 = 1`: one workgroup of 16 × 1 × 1 threads, 16 invocations in all, one per `vec4`. With `numVec4 = 20` it would be two workgroups, 32 invocations, and the `idx >=` guard in the shader stops the 12 that have no element. The storage-buffer names become `module.InputBuffer` and `module.OutputBuffer`, which is why Kotlin can map and read/write them directly.

## Compute particles, then draw them

The compute example above dispatched a shader and read the result back on the CPU. The more useful pattern keeps the data on the GPU: one box computes into a buffer, a *second* box draws from that same buffer, and the two are wired together through the box graph rather than through a shared global.

This is the first example that needs two boxes, so it is also the first place the graph topology matters: the draw box is [connected beneath](tour_connecting_boxes.md) the compute box, which publishes its output buffer as a [property](reactive_properties.md):

```diffstatic {data-lang=kotlin}
fieldProbeHere(1000).display("probe")
displayOpen("probe")

var module = computeModuleHere {}
var m = ComputeMesh()

module += "mainMesh" to m
renderer += "module" to module

// N changes buffer allocation. Stop the draw child first; rerun compute, then draw.
val N = 100000
var inData = defaultBuffer { size = N.vec4s }.buffer
var outData = defaultBuffer { size = N.vec4s }.buffer

m.inData = { inData }
m.outData = { outData }

var x = 0.0
m.something = {
    x += 0.01
    x.f
}

prop<FrameBufferGroup>(outputPositions) = outData
prop<Int>(particleCount) = N

// uint push members accept Int lambdas; the shader checks the tail group.
m.count = { N }

m.x = (N + 63) / 64
m.y = 1
m.z = 1

inData.write {
    for (x in 0 until N) {
        put(vec(Math.random(), Math.random(), Math.random(), Math.random()))
    }
}
```

The two `prop<…>` lines are the publication: `outputPositions` is the buffer and `particleCount` is how many particles it holds, and any box beneath this one inherits both. The dispatch is `(N + 63) / 64` groups of 64, rounded up so no particle is left out; the extra lanes in the last group are why `m.count = { N }` passes the count to the shader, which returns early for any index at or past it. Because `N` sets the buffer sizes, changing it is a rebuild rather than a live edit: stop the draw child first, so it is not reading a buffer that is about to be replaced, then rerun this box and then the draw box. `m.something = { ... }` is a reflected push-constant member fed by a Kotlin lambda re-evaluated every dispatch, which is how the animation clock reaches the shader.

The compute shader takes both buffers as buffer references through its push-constant block, and calls `fieldProbe` to sample a value for the probe display:

```diffstatic {data-lang=glsl}
#version 450
#extension GL_EXT_buffer_reference : require
layout(local_size_x = 64) in;

layout(std430, buffer_reference) buffer inData {
    vec4 a[];
};
layout(std430, buffer_reference) buffer outData {
    vec4 a[];
};

{% property "fieldProbe" %}

layout(push_constant) uniform dat {
    inData inData;
    outData outData;
    float something;
    uint count;
} pc;

void main() {
    uint idx = gl_GlobalInvocationID.x;
    // Ceiling dispatch includes extra lanes; none may access the particle buffers.
    if (idx >= pc.count) return;
    pc.outData.a[idx].x = pc.inData.a[idx].x*cos(pc.something*pc.inData.a[idx].z) + pc.inData.a[idx].y*sin(pc.something*pc.inData.a[idx].w);
    pc.outData.a[idx].y = -pc.inData.a[idx].x*sin(pc.something*pc.inData.a[idx].w) + pc.inData.a[idx].y*cos(pc.something*pc.inData.a[idx].z*0.03);

    fieldProbe(pc.outData.a[idx].y);

    pc.outData.a[idx].zw = pc.inData.a[idx].zw;
}
```

`{% property "fieldProbe" %}` is Field's shader templating pulling in the probe preamble; see [Field probes](field_probes.md). Templating in general is [Shader templating](#shader-templating) below.

The draw box is a **child of the compute box**, and that is the only reason `outputPositions` resolves:

```diffstatic {data-lang=kotlin}
var module = moduleHere {
    primitiveType = triangles
}

var m = Mesh()

module += "mainMesh" to m
renderer += "boo2" to module

m.inData = { outputPositions }

// Inherit the count from the same parent that owns the buffers.
val N = particleCount

m.aspectRatio = { window.width / window.height.toFloat() }
m.set(N * 2 * 3, 0) {}

m
```

`m.inData = { outputPositions }` reads the parent's published property by name and binds it to this shader's `inData` buffer reference, and `particleCount` comes from the same parent, so the draw always sizes itself to the buffer it reads. No buffer is copied and nothing round-trips through the CPU: both boxes point at the same GPU allocation. `m.set(N*2*3, 0) {}` allocates six vertices per particle with an empty writer block, because the vertex shader synthesizes each quad's corners from `gl_VertexIndex` instead of reading vertex attributes:

```diffstatic {data-lang=glsl}
#version 450
#extension GL_EXT_buffer_reference : require

layout(std430, buffer_reference) buffer inData {
    vec4 pos[];
};

layout(location = 0) out vec2 tc;

layout(push_constant) uniform push {
    inData inData;
    float aspectRatio;
} pc;

const vec3[6] part = {
    vec3(0,0,0), vec3(1,0,0), vec3(1,1,0),
    vec3(0,0,0), vec3(1,1,0), vec3(0,1,0)
};

void main()
{
    float scale = 1.0 * pc.inData.pos[gl_VertexIndex/6].w;
    vec3 p = (part[gl_VertexIndex%6]-vec3(0.5, 0.5, 0))*scale;

    p.xy += pc.inData.pos[gl_VertexIndex/6].xy*10.0;
    p.xy *= vec2(1/pc.aspectRatio, 1);
    gl_Position = vec4(p*0.04, 1);

    tc = part[gl_VertexIndex%6].xy;
}
```

`gl_VertexIndex / 6` picks the particle and `gl_VertexIndex % 6` picks the corner: 100,000 particles drawn as 600,000 vertices with no index buffer and no per-particle CPU work.

Here are the three boxes on the canvas, renderer above compute above draw, each joined to the one beneath it:

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1100x720" clip="0,0,420,500" screenshot="assets/afield_four_graphics/03b-particles-boxes.png" transcript="dev_docs/agents/transcripts/threebox.yaml" capture-box="tb_renderer" padding="0" wait="2" timeout="240" embed=true hidden=true name="four-particles-boxes" alt="three connected boxes on the canvas: renderer at the top, compute particles beneath it, draw particles beneath that, joined by arrows"}
// Only the boxes and their connections: the output panels are hidden for this picture.
ui.eval(
    """
    const style = document.createElement("style")
    style.textContent = ".disclosure-group { display: none !important; }"
    document.head.appendChild(style)
    return true""".trimIndent(),
)
ui.pause(800)
```

and what the draw box puts in the window: 100,000 particles drawn straight from the compute box's buffer.

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="tb_renderer" transcript="dev_docs/agents/transcripts/threebox.yaml" screenshot="assets/afield_four_graphics/03b-particles.png" wait="6" timeout="240" native-wait-frames="4" trim-native=true embed=true hidden=true name="four-particles" alt="100,000 particles drawn as small rings in a native Vulkan window, a bright diagonal cloud dense at the centre and thinning towards its ragged edges"}
// The transcript builds renderer, compute and draw boxes, connects them and launches each in turn.
```

To see it running, open the corpus document in the viewer above, or open [threebox](offline.html?file=assets/agent_transcripts/threebox/metadata.edn), the same renderer/compute/draw shape built as a runnable three-box scene.

This compute shader reads the same input every frame. For particles whose velocity carries over from one frame to the next, see [GPU State](gpu_state.md), which keeps that state on the card.

### Pushing particles around a shape

A compute pass like the one above can keep its particles off, onto or around a shape with
`#include "particles/shape_force"`, which any Field shader can include. Two functions work in the shape's local XY, measured from its centre:

- `particleShapeBoundary2D(local, shape, halfSize, radius)` returns the outward unit normal in
  `.xy` and the signed distance to the boundary in `.z`, negative inside. `shape` is
  `PARTICLE_SHAPE_CIRCLE` (uses `radius`), `PARTICLE_SHAPE_RECTANGLE` (uses `halfSize`) or
  `PARTICLE_SHAPE_SEGMENT` (uses `halfSize.x` along local X, with an unsigned distance).
- `particleShapeForce2D(boundary, band, gain, outward)` turns that into a force that fades to zero
  `band` units either side of the boundary. A positive `gain` pulls particles onto the outline and a
  negative one pushes them off it; with `outward = true` a positive gain pushes along the normal on
  both sides, which clears a shape of particles.

Inside the compute shader's `main`, after reading the particle:

```diffstatic {data-lang=glsl}
#include "particles/shape_force"

// p is this particle's position, v its velocity; the circle sits at the origin
vec3 b = particleShapeBoundary2D(p.xy, PARTICLE_SHAPE_CIRCLE, vec2(0.0), 0.5);
v.xy += particleShapeForce2D(b, 0.1, 0.02, false);
```

For a rotated or moved shape, transform the particle into the shape's frame first and rotate the
returned force back.

To colour particles by their speed relative to the rest, give the compute shader a StackSL slot.
`input z rank palette` ranks each particle against last frame's speeds, and `.z>p90` picks out
the fastest tenth as their speeds change.
[A million particles](stacksl_examples.md#a-million-particles) runs that scene; the box needs a
`fieldStatsHere(...)` block before `computeModuleHere`.

## Texturing

Textures add another reflected resource. The shader declares a sampler named `bbc`; Kotlin creates a `LoadedTexture` property with the same name and transfers it before drawing.

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/04-texturing.png" alt="a square quad filling a small window, textured with a checkerboard of saturated red, green, blue, orange and yellow cells. Two diagonals cross it corner to corner, one white and one black, drawn into the texture itself so the sampling is legible" wait="0.25" timeout="10" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="four-texturing" source-box="assets/canonical_graphics/55bc1784-bc44-40eb-bc01-d02eca463445" source-box-properties="vertex,fragment" source-box-wait="0.1"}
prop(bbc) = LoadedTexture("public/docs/assets/afield_four_graphics/docs-checker-texture.png")
bbc.transferNow()

var module = moduleHere {}
var m = Mesh()

module += "mainMesh" to m
renderer += "boo" to module

val camera = Camera()
// The quad runs from (0, 0) to (1, 1): aim at its centre, close enough that it fills the window.
camera.at = vec(0.5, 0.5, -0.8)
camera.target = vec(0.5, 0.5, 0)
m.p = camera.p
m.m = camera.m

var kc by keyCamera(camera = camera)
m.set(4, 2) {
    val z = 0.0

    pos.add(0, 0, 0 + z, 1.0, 0.1, z, 1, 1, z, 0, 1, z)
    tc.add(0, 0, 1, 0, 1, 1, 0, 1)

    tri.add(0, 1, 2)
    tri.add(0, 2, 3)
}
```

The vertex shader now has two attributes: position and texture coordinate.

```diffstatic {data-lang=glsl}
#version 450
layout (location = 0) in vec3 pos;
layout (location = 1) in vec2 tc;
layout (location = 1) out vec2 ftc;

layout(push_constant) uniform matrices {
    mat4 p;
    mat4 m;
} pc;

void main()
{
    gl_Position = pc.p * pc.m * vec4(pos, 1);
    ftc = tc;
}
```

`layout(location = 1) in vec2 tc` is why Kotlin has `tc.add(...)`. The fragment shader receives `ftc` and samples the texture:

```diffstatic {data-lang=glsl}
#version 450
layout(location = 0) out vec4 uFragColor;
layout(location = 1) in vec2 ftc;

layout(set = 0, binding = 0) uniform sampler2D bbc;

void main()
{
    vec4 c = texture(bbc, ftc.yx);
    uFragColor = vec4(c.rgb, 1.0);
}
```

The name `bbc` is the bridge. Kotlin creates `prop<LoadedTexture>(bbc)`, the shader declares `sampler2D bbc`, and Field binds the texture resource by matching that reflected name.

## Multi-texture

A shader can declare an *array* of samplers, and the Kotlin side binds it by publishing an array of image views under the array's name. The reflected-name contract is the same as the single texture above; only the type changes.

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/04b-multi-texture.png" alt="one quad in thirds, each third sampling a different entry of the texture array: a blue and gold spiral on the left, an orange-to-green gradient in the middle, and the coloured checkerboard with its crossing diagonals on the right" wait="0.25" timeout="10" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="four-multi-texture" source-box="assets/canonical_graphics/3cbcadc0-b279-470d-9a5f-afc120518829" source-box-properties="vertex,fragment" source-box-wait="0.1"}
var bbc = LoadedTexture("public/docs/assets/afield_four_graphics/docs-checker-texture.png")
bbc.transferNow()

var bbc2 = LoadedTexture("public/docs/assets/rt-uv-gradient.png")
bbc2.transferNow()

var bbc3 = LoadedTexture("public/docs/assets/afield_four_graphics/spiral-texture.png")
bbc3.transferNow()

var asArray: Array<ImageView> = [bbc.imageView, bbc2.imageView, bbc3.imageView]

prop(ta) = asArray

var module = moduleHere {}
var m = Mesh()

module += "mainMesh" to m
renderer += "boo" to module

val camera = Camera()
// The quad runs from (0, 0) to (1, 1): aim at its centre, close enough that it fills the window.
camera.at = vec(0.5, 0.5, -0.8)
camera.target = vec(0.5, 0.5, 0)
m.p = camera.p
m.m = camera.m

var kc by keyCamera(camera = camera)
m.set(4, 2) {
    val z = 0.0

    // four corners of the unit square, and the texture coordinate at each
    pos.add(0, 0, z)
    pos.add(1, 0, z)
    pos.add(1, 1, z)
    pos.add(0, 1, z)
    tc.add(0, 0, 1, 0, 1, 1, 0, 1)

    tri.add(0, 1, 2)
    tri.add(0, 2, 3)
}
```

`prop<Array<ImageView>>(ta)` is the whole difference. Note that `LoadedTexture` is not itself the bindable resource; `bbc.imageView` is, which is why the array is built from image views rather than from the textures. Each entry here is a different image, the checkerboard, a colour gradient and a frame of the spiral from [Graphics on the GPU](tour_gpu_graphics.md), and the fragment shader picks one for each third of the quad.

The fragment shader declares the array and indexes it:

```diffstatic {data-lang=glsl}
#version 450
layout(location = 0) out vec4 uFragColor;
layout(location = 1) in vec2 ftc;

layout(set = 0, binding = 0) uniform sampler2D ta[3];

void main()
{
    // Each third of the quad, left to right, shows one entry of the array. Every entry is sampled and the
    // result chosen afterwards, so the array index stays a constant.
    // ftc.yx swaps the texture coordinates, which transposes the image on the quad.
    vec4 c0 = texture(ta[0], ftc.yx);
    vec4 c1 = texture(ta[1], ftc.yx);
    vec4 c2 = texture(ta[2], ftc.yx);
    vec4 c = ftc.x < 1.0 / 3.0 ? c0 : (ftc.x < 2.0 / 3.0 ? c1 : c2);
    uFragColor = vec4(c.rgb, 1.0);
}
```

The declared array length (`ta[3]`) is the descriptor count, and the count must match **exactly**: publishing two views against `ta[3]` is refused at link time with `can't link texture resource ta of length 2 but the shader expects 3`, and the box draws nothing.

## Loading a glTF model

Everything so far built its geometry in Kotlin. `gltfModelHere(path)` instead reads a glTF file and hands back a module *and* the meshes it found, with shaders written to match how that file lays out its data. Here it loads the Khronos toy car the [Fabricate renderer](fabricate_renderer.md) pages use:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/04c-gltf-toycar.png" alt="the Khronos toy car, a 1950s saloon with tail fins, filling a native window seen from the front left, shaded by its view-space normals in blue, green and magenta" wait="4" timeout="120" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="four-gltf-toycar"}
var (module, meshes) = gltfModelHere("public/docs/assets/fabricate_demo/ToyCar.glb")

var m = Mesh()
module += "car" to m
renderer += "boo" to module

// orthoness blends between perspective (0) and orthographic (1) projection.
val camera = Camera()
camera.p.orthoness = 0.3
camera.p.matchDepth = 2.0
camera.target = vec(0, 0.4, 0)
camera.at = vec(-2.2, 1.8, 2.9)

// Keyboard controls for the camera; R resets it.
KeyCamera(camera = camera)

/*
The file stands the car up and scales it to centimetres (a 0.0001 node scale); this model matrix
keeps the rotation and makes it about four units long. meshes[model].meshes[primitive]: copy
primitive 0 of model 0 into our mesh.
*/
val model = Matrix4f().rotateX(Math.PI.toFloat() / 2).scale(0.01f)
meshes[0].meshes[0].applyToMesh(m, camera, model)
camera.p()

loop {
    frame()
}
```

The colours are the written fragment shader's: it shades by the view-space normal, so faces turned the same way share a colour.

Three things to notice. `meshes[0].meshes[0].applyToMesh(m, camera, model)` copies one primitive of one model into your mesh; the outer index is the model, the inner one the primitive, so a multi-part file is addressed rather than flattened. The `model` matrix is there because this file stands the car up and scales it to a few centimetres with its own node transform: the box keeps the rotation and makes the car about four units long, a size the camera can frame. And `camera.p.orthoness` / `camera.p.matchDepth` are Field's blend between perspective and orthographic rather than a choice between them.

`applyToMesh` also fills the shader's `modelView` (view times model) and `proj` push constants from the camera every frame, which is why the loop has nothing to do but `frame()`. [Geometry from disk](geometry_from_disk.md) has the measurement behind the composition.

The vertex shader shows what "matched to the data" means. Rather than declaring vertex attributes, it reads a flat float array through a buffer reference and unpacks by stride:

```diffstatic {data-lang=glsl}
layout(std430, buffer_reference) readonly buffer VertexBuffer {
    float vertexData[];
};

layout(std430, buffer_reference) readonly buffer IndexBuffer {
    uint indexData[];
};

layout(push_constant) uniform PushConstants {
    mat4 modelView; // view * model
    mat4 proj; // projection
    vec4 materialBaseColor;
    uint vertexOffset; // in floats
    uint indexOffset; // in indices
    uint vertexStride; // in floats
    uint useVertexColor; // bool as uint
    VertexBuffer vertexBuffer;
    IndexBuffer indexBuffer;
} pc;

void main()
{
    uint idx = pc.indexBuffer.indexData[pc.indexOffset+uint(gl_VertexIndex)];
    uint base = pc.vertexOffset + idx * pc.vertexStride;

    vec3 pos = vec3(
    pc.vertexBuffer.vertexData[base + 0],
    pc.vertexBuffer.vertexData[base + 1],
    pc.vertexBuffer.vertexData[base + 2]
    );
    // ... normal, uv and colour follow at base + 3 to base + 11
}
```

`vertexOffset`, `indexOffset` and `vertexStride` are what let every primitive in the file share one pair of buffers: the mesh selects its slice by offset instead of owning an allocation. Manual indexing (`indexData[indexOffset + gl_VertexIndex]`) rather than a bound index buffer is the same trade.

The companion lesson swaps one call for the textured variant, `gltfModelWithTextureHere(path)`, which also binds the file's images as the sampler array `uTextures` the fragment shader declares: the array-of-samplers pattern above, filled from the file rather than by hand. The array gets exactly as many images as the shader declares, so the car's ten fill its six slots with the first six:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/04d-gltf-toycar-textured.png" alt="the same toy car with its textures: red body and bumpers, a green roof and bonnet carrying orange flames, a chequered stripe and a racing number, and whitewall tyres" wait="4" timeout="120" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true hidden=true name="four-gltf-toycar-textured" source-box="assets/canonical_graphics/f1d2cbea-b20d-4794-b9f7-37b847dcdeb6" source-box-properties="vertex,fragment" source-box-wait="0.1"}
var (module, meshes) = gltfModelWithTextureHere("public/docs/assets/fabricate_demo/ToyCar.glb")

var m = Mesh()
module += "car" to m
renderer += "boo" to module

val camera = Camera()
camera.p.orthoness = 0.3
camera.p.matchDepth = 2.0
camera.target = vec(0, 0.4, 0)
camera.at = vec(-2.2, 1.8, 2.9)
KeyCamera(camera = camera)

// The same placement as the untextured lesson: the file's rotation, scaled to about four units long.
val model = Matrix4f().rotateX(Math.PI.toFloat() / 2).scale(0.01f)
meshes[0].meshes[0].applyToMesh(m, camera, model)
camera.p()

loop {
    frame()
}
```

## Render to texture

Everything so far drew into the window. `RenderToTexture` gives a module somewhere else to draw: an offscreen image that a later box can sample. It is the building block for post-processing, feedback, and anything that needs to read what it just drew.

The producing box creates the target, registers it on the renderer's render list, and attaches its module to the *target* rather than to the renderer:

```diffstatic {data-lang=kotlin}
prop(target) = RenderToTexture {
    clearFirst = false
    useDepth = true
}

renderer.renderList += "target" to target

var module = moduleHere {
    // Match the module's pipeline (colour format, depth) to the target it draws into.
    +target
}
var m = Mesh()

module += "mainMesh" to m
target += "boo" to module

val camera = Camera()
m.p = camera.p
m.m = camera.m

// we can set this live and after the fact
target.parameters.clearFirst = true

var kc by keyCamera(camera = camera)
loop {
    m.set(3, 1) {
        val z = Math.random() * 0.0
        pos.add(-3, 1, -1 + z, 1.0, -20.3, z, 3, 3, z)
        tri.add(0, 1, 2)
    }
    true
}
```

Three lines carry the idea. `renderer.renderList += "target" to target` schedules the offscreen pass. `target += "boo" to module` puts the drawing inside that pass instead of on screen. And `target.parameters.clearFirst = true` shows that the target's parameters stay live: you can flip them from the editor while the loop is running, with no rebuild.

The consuming box is a **child** of the producer, and that is the whole binding mechanism:

```diffstatic {data-lang=kotlin}
prop<RenderToTexture>(bbc) = target

var module = moduleHere()
var mesh = Mesh()
module += "mainMesh" to mesh
renderer += "boo" to module

val camera = Camera()
camera.at = vec(0, 0, -1.2)
mesh.p = camera.p
mesh.m = camera.m

var kc by keyCamera(camera = camera)
mesh.set(4, 2) {
    val z = 0.0
    pos.add(-1, -1, z, 1.0, -1.0, z, 1, 1, z, -1.0, 1, z)
    tc.add(0, 0, 1, 0, 1, 1, 0, 1)
    tri.add(0, 1, 2)
    tri.add(0, 2, 3)
}
```

`prop<RenderToTexture>(bbc) = target` reads `target` (the parent's property, visible by name because this box is a child) and republishes it as `bbc`, because *this* box's fragment shader declares `sampler2D bbc`. Republication can rename freely: the resource is identified by the reflected name the consuming shader asks for, not by the name it was published under upstream, so a box can bind any upstream target to whatever its own shader happens to call it.

```diffstatic {data-lang=glsl}
#version 450
layout(location = 0) out vec4 uFragColor;
layout(location = 1) in vec2 ftc;

layout(set=0, binding = 0) uniform sampler2D bbc;

void main()
{
    vec4 c = texture(bbc, ftc.yx);
    uFragColor = vec4(c.rgb, 1.0);
}
```

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="lesson_rtt_0" transcript="dev_docs/agents/transcripts/docs_capture/lesson_rtt.yaml" screenshot="assets/afield_four_graphics/05-rtt.png" wait="6" timeout="240" native-wait-frames="4" trim-native=true embed=true hidden=true name="four-rtt" alt="the window showing the consumer's quad, which fills it: black where the offscreen target was cleared, with the producer's one large white triangle sampled from the target as a wedge across the middle, transposed by the shader's ftc.yx"}
// The transcript builds window, 5. RTT and 5. draw rtt from the canonical_graphics sidecars.
```

Compare that with the texturing fragment shader: it is the same shader. From the consumer's side there is no difference between sampling a file loaded from disk and sampling the output of another box. Two boxes and one renamed property are the smallest complete statement of how `Field 4` composes.

[threebox](offline.html?file=assets/agent_transcripts/threebox/metadata.edn) and [spin_glass](offline.html?file=assets/agent_transcripts/spin_glass/metadata.edn), from the [agent transcripts](agent_transcripts.md), are runnable versions of the same producer/consumer shape.
[Shape-aware ASCII](ascii_shape.md#on-the-gpu-over-a-live-scene) chains two targets this way: a
scene drawn offscreen, then a pass with one pixel per character cell that picks a glyph for each.

## Ping-pong render to texture

A target you can read *and* write in the same pass is a contradiction, so feedback needs two images with the roles swapped every frame. `PingPongRenderToTexture` does that bookkeeping:

```diffstatic {data-lang=kotlin}
import org.lwjgl.vulkan.VK10.*

prop(target) = PingPongRenderToTexture {
    clearFirst = false
    useDepth = false
}

prop<HasImageView>(otherView) = target.otherImageView

renderer.renderList += "target" to target

var module = moduleHere {
    +target
}
var m = Mesh()

module += "mainMesh" to m
target += "boo" to module
```

`target.otherImageView` is the image that is *not* the current render destination, published as `otherView` so the fragment shader can sample last frame while writing this one:

```diffstatic {data-lang=glsl}
layout(set=0, binding = 0) uniform sampler2D otherView;

void main()
{
    vec2 tc = gl_FragCoord.xy / 1024.0;
    vec2 px = vec2(1.0 / 1024.0);

    // Last frame, blurred hard and faded a little.
    vec3 c = vec3(0);
    float total = 0.0;
    for (int y = -1; y <= 1; y++)
    for (int x = -1; x <= 1; x++) {
        float w = (x == 0 && y == 0) ? 4.0 : ((x == 0 || y == 0) ? 2.0 : 1.0);
        c += w * texture(otherView, tc + 5.0 * px * vec2(x, y)).rgb;
        total += w;
    }
    c = c / total * 0.996;

    // A dot on a Lissajous path, its colour cycling, stamped in every frame.
    vec2 at = vec2(0.5) + 0.32 * vec2(cos(pc.time * 0.9), sin(pc.time * 1.3));
    vec3 ink = 0.5 + 0.5 * cos(pc.time + vec3(0, 2, 4));
    c = max(c, ink * smoothstep(0.025, 0.0, length(tc - at)));

    uFragColor = vec4(c, 1.0);
}
```

Each frame reads the last one blurred and slightly darker, then stamps the dot in at its new place, so the dot leaves a trail that spreads and fades rather than a line. `pc.time` advances a fixed 1/60 s per frame (`m.time = { time += 1f / 60; time }`), not with the clock, so a slow frame slows the animation instead of making the dot jump. The consuming box then displays `target.thisImageView`, the half that was just written:

```diffstatic {data-lang=kotlin}
prop<HasImageView>(bbc) = target.thisImageView
```

Note the property type here is `HasImageView`, not `RenderToTexture`. A ping-pong target is not one image, so the two halves are handed out individually, and `HasImageView` is the interface that any bindable image satisfies. `module { +target }` inside the module builder is what matches the module's pipeline state (format, sample count, attachment layout) to the target it draws into; without it the pipeline and the target disagree.

And the feedback running in the window: a dot moving through the target leaves a trail that blurs and fades, because each frame reads the last.

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="lesson_pingpong_0" transcript="dev_docs/agents/transcripts/docs_capture/lesson_pingpong.yaml" video="assets/afield_four_graphics/05-pingpong.mp4" duration="8" wait="1" timeout="240" embed=true hidden=true name="four-pingpong" alt="a dot moving on a looping path through the ping-pong target, its colour cycling, leaving a trail that blurs outward and fades as each frame reads and rewrites the last"}
// The transcript builds window, 5. PingPongTT and 5. draw pingpoing from their sidecars and launches each.
```

### Replacing carried history at a playback cut

For a prepared cut, `target.recordReplaceHistory(command, attachment) { image -> … }`
records a transfer into every slot of one attachment's history ring. The callback records a
buffer-to-image or image-to-image copy into the supplied Vulkan image, in
`TRANSFER_DST_OPTIMAL`, covering mip 0 and every array layer. Its source must be separate from
the ring. Create the target with `colorTransferDst = true`, `colorSampled = true` and one mip
level, and call outside a render pass on the graphics recording thread.

Replacing all slots prevents an earlier frame from reappearing in feedback after the cut.
The other attachments, ring indices, bound attachment and cadence stay as they were. This
works on both `PingPongRenderToTexture` and `FrameCadencedPingPongRenderToTexture`.

`renderer.whenCurrentGraphicsFrameComplete { … }`, called while recording that graphics
frame, reports completion after its submission fence signals. Keep the callback short: complete
a future or hand work to an IO worker. The transfer method records commands without waiting;
prepare source resources before the cut. Neither method loads a snapshot from disk or captures
the rest of an application's simulation state.

## A blur kernel across three boxes

The blur chain is the longest topology in the corpus (`window → 5. Bluring → 5. kernel → 5. draw blur`), and it reads best as a whole, because each box does exactly one thing.

`5. Bluring` is a plain `RenderToTexture` producer like the one above, drawing a checkerboard so there is something with hard edges to blur:

```diffstatic {data-lang=glsl}
void main()
{
    uFragColor = vec4(int(gl_FragCoord.x/32) % 2,int(gl_FragCoord.y/32) % 2,0,1);
}
```

`5. kernel` reads that target as `b0`, and renders into a *second* target of its own with two colour attachments and mip levels:

```diffstatic {data-lang=kotlin}
prop<RenderToTexture>(b0) = target

prop(b1) = RenderToTexture {
    useDepth = false
    mipLevels = 10
    colorLayerCount = 2
    colorAttachments = 2
}

renderer.renderList += "b1" to b1

var module = moduleHere {
    primitiveType = triangle_strip
    depth = 0
    +b1
}

var m = Mesh()
module += "mainMesh" to m
b1 += "boo" to module

m.radius = { 10.0f }
m.sigma = { 10.0f }
m.resize(4)
```

`m.resize(4)` with no `set` block and `primitiveType = triangle_strip` is the fullscreen-quad idiom: four vertices, positions synthesized in the vertex shader from `gl_VertexIndex`, no vertex attributes at all. `m.radius` and `m.sigma` are reflected push-constant members, so the kernel's parameters are ordinary Kotlin lambdas you can edit live.

The interesting choice is in the vertex shader, which computes the Gaussian weights *per vertex* (four invocations instead of one per pixel) and passes them down as interpolants:

```diffstatic {data-lang=glsl}
float gauss(float x, float sigma) {
    float s2 = sigma * sigma;
    return exp(-x * x / (2.0 * s2));
}

void main()
{
    float r1 = blur.radius * 0.275; // near
    float r2 = blur.radius * 0.65; // mid
    float r3 = blur.radius * 0.95; // far

    float w0 = gauss(0.0, blur.sigma);
    float w1 = gauss(r1, blur.sigma);
    float w2 = gauss(r2, blur.sigma);
    float w3 = gauss(r3, blur.sigma);
    float norm = w0 + 2.0 * (w1 + w2 + w3);

    radii = vec4(r1,r2,r3,norm);
    weights = vec4(w0,w1,w2,w3);

    vec2 p = positions[gl_VertexIndex];
    gl_Position = vec4(p, 0.0, 1.0);
    ftc = p * 0.5 + 0.5;

    gl_Layer = 1;
}
```

The weights are constant across the quad, so interpolating them is free and the four `exp` calls replace one per pixel. `gl_Layer = 1` (with `GL_ARB_shader_viewport_layer_array`) picks which layer of the multi-layer target this pass writes.

The fragment shader is then a seven-tap symmetric blur that writes two attachments at once:

```diffstatic {data-lang=glsl}
void main()
{
    vec2 texel = 1.0 / vec2(textureSize(b0, 0));
    vec2 dx1 = texel * vec2(radii.x, 0.0);
    vec2 dx2 = texel * vec2(radii.y, 0.0);
    vec2 dx3 = texel * vec2(radii.z, 0.0);

    vec4 c =
    weights.x * texture(b0, ftc)
    + weights.y * (texture(b0, ftc + dx1) + texture(b0, ftc - dx1))
    + weights.z * (texture(b0, ftc + dx2) + texture(b0, ftc - dx2))
    + weights.w * (texture(b0, ftc + dx3) + texture(b0, ftc - dx3));

    uFragColor = vec4(c.rgb / radii.w, 1.0);
    uFragColor1 = vec4(c.bgr / radii.w, 1.0);
}
```

Two `layout(location = …) out` declarations correspond to the `colorAttachments = 2` on the Kotlin side. Finally `5. draw blur` picks a specific layer out of the array to display:

```diffstatic {data-lang=kotlin}
prop<RenderToTexture>(bbc) = b1
val other = b1.imageViewArray[1]
prop<HasImageView>(back) = other
```

and samples it as a `sampler2DArray`, the type a layered target reflects as:

```diffstatic {data-lang=glsl}
layout(set=0, binding = 0) uniform sampler2DArray bbc;
layout(set=0, binding = 1) uniform sampler2DArray back;

void main()
{
    vec4 c = texture(back, vec3(ftc.yx,1.0), 0.0);
    uFragColor = vec4(c.rgb, 1.0);
}
```

Here is the chain on the canvas:

```diffstatic_runner {data-lang=kotlin capture="ui" region="window" viewport="1100x900" clip="0,0,420,700" screenshot="assets/afield_four_graphics/05-blur-boxes.png" transcript="dev_docs/agents/transcripts/docs_capture/lesson_blur.yaml" capture-box="lesson_blur_0" padding="0" wait="2" timeout="240" embed=true hidden=true name="four-blur-boxes" alt="four connected boxes on the canvas, stacked: window, 5. Bluring, 5. kernel and 5. draw blur, each joined to the one beneath it by an arrow"}
// Only the boxes and their connections: the output panels are hidden for this picture.
ui.eval(
    """
    const style = document.createElement("style")
    style.textContent = ".disclosure-group { display: none !important; }"
    document.head.appendChild(style)
    return true""".trimIndent(),
)
ui.pause(800)
```

and what the last box draws:

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="lesson_blur_0" transcript="dev_docs/agents/transcripts/docs_capture/lesson_blur.yaml" screenshot="assets/afield_four_graphics/05-blur.png" wait="6" timeout="240" native-wait-frames="4" trim-native=true embed=true hidden=true name="four-blur" alt="the checkerboard the first box draws, after the kernel box: a grid of blue, cyan and green squares whose hard edges are visibly softened"}
// The transcript builds window, 5. Bluring, 5. kernel and 5. draw blur from their sidecars and launches each.
```

[Aperture playground](aperture_playground.md) builds on this chain: its render passes spread light
into defocus through aperture-shaped filters, with every shader stage in a box of its own.

## Shader includes

Shader properties are templated before they reach the compiler, and `{% property "name" %}` pulls in another property by name. `5. included` shares its attribute and push-constant declarations with a sibling box:

```diffstatic {data-lang=glsl}
#version 450

{% property "vertex_included" %}

layout (location = 0) out vec4 fcol;

void main()
{
    gl_Position = pc.p * pc.m * vec4(pos, 1);

    fcol = col;
}
```

where the included property is a fragment of GLSL with no `main` and no `#version` of its own:

```diffstatic {data-lang=glsl}
layout (location = 0) in vec3 pos;
layout (location = 1) in vec4 col;
layout(push_constant) uniform matrices {
    mat4 p;
    mat4 m;
} pc;
```

Reflection happens *after* the include is expanded, so `pos`, `col`, `p` and `m` still produce the generated Kotlin writers: a shared header does not cost you the reflected API. The include resolves against a box that has to exist alongside the one including it, so this pair only compiles once both boxes are in the document.

`5. lygia` shows the same mechanism reaching a third-party shader library. `registerLygiaIncludeRoot()` in Kotlin registers [Lygia](https://lygia.xyz)'s source tree as an include root, after which the shader uses ordinary `#include`:

```diffstatic {data-lang=glsl}
#include "lygia/generative/gerstnerWave.glsl"
#include "lygia/generative/fbm.glsl"

void main()
{
    vec2 uv = ftc.xy * 1.0;
    vec3 f = gerstnerWave(uv, vec2(1.0, 1.2), 10.3, 0.3, 0.3);

    float n = fbm(uv*2 + f.yx * 0.75);
    float n2 = fbm(uv * 2.0 -
    f.yx * 0.5 +
    vec2(-f.y, f.x)*n*9);

    vec3 col = abs(f) * (0.6 + 0.8 * n) + vec3(n2 * 0.25, n * 0.2, n * 0.35);
    uFragColor = vec4(col, 1.0);
}
```

This example needs a Lygia checkout on disk, which is why it carries no figure.

## Shader templating

Beyond includes, a shader property is a template with values supplied from Kotlin. `shaderTemplate["col"]` publishes a map of `Resolver`s, and the shader substitutes them with `{{ … }}`:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/05b-templating.png" alt="one right triangle filling a black window, its right angle at the bottom right, in flat saturated yellow with no gradient. The colour is not written into the shader: it is the value Kotlin substituted into the template slot" wait="0.25" timeout="10" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="four-templating" source-box="assets/canonical_graphics/1103f132-7484-4440-8102-5bd159a29fbf" source-box-properties="vertex,fragment" source-box-wait="0.1"}
// we can define this first
shaderTemplate["col"] = mapOf("fixedColor" to Resolver { "vec4(1,0.75,0,1)" })

// Run the declarations above first; rerun the module fragment to compile its generated shader interface.
//%-
var module = moduleHere {
    primitiveType = triangle_strip
}

var m = Mesh()

module += m named "my mesh"
renderer += module

m.set(3, 3) {
    pos.add(0, 0, 0, 0.5, 0, 0, 0.5, 0.5, 0)
    tri.add(0, 1, 2)
}
```

```diffstatic {data-lang=glsl}
#version 450
layout(location = 0) out vec4 uFragColor;

layout(location = 0) in vec4 fcol;
void main()
{
    uFragColor = vec4({{ col.fixedColor }});
}
```

A `Resolver` is a lambda returning GLSL *source*, not a value: the string is spliced in before compilation, so `{{ col.fixedColor }}` becomes a compile-time constant rather than a uniform read. That is the trade: changing it recompiles the shader, and in exchange the optimiser sees a literal.

In the corpus this box also carries a `//%-` line, which is Field's execution break: everything above it runs once when the box is first evaluated, and the part below is what re-runs. Declaring the template before the break means the substitution is registered before `moduleHere` reads the shader.

## Generated push-constant blocks

Everything above runs in one direction: you write the GLSL, and Field generates the Kotlin interface to it from what the shader declares. Push-constant blocks can run the other way. You write a Kotlin class, and Field generates the GLSL. `PushConstants<T>` reflects a Kotlin class into a GLSL push-constant declaration:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/05c-push-constants.png" alt="one right triangle filling a black window in flat dark crimson, the same geometry as the templating figure with a different colour. The value arrives through a push-constant block GLSL never declared by hand, reflected out of a Kotlin class" wait="0.25" timeout="10" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="four-push-constants" source-box="assets/canonical_graphics/42056e8d-ec8b-4bf8-b84a-1cd1d8524510" source-box-properties="vertex,fragment" source-box-wait="0.1"}
class MyPC(
    var a: Vec4,
    var b: Vec4,
    var c: Vec4,
) : PushConstants<MyPC>()

var pc = MyPC(vec(1, 0, 0, 1), vec(1, 2, 3, 4), vec(1, 2, 3, 4))

shaderTemplate["pc"] = mapOf("dec" to Resolver { pc.glsl() })

pc.a.x = 0.3f
pc.otherDeclarations = "layout(offset=${pc.nextFreeOffset(16)}) uint foo;"

// Run the declarations above first; rerun the module fragment to compile its generated shader interface.
//%-
var module = moduleHere {
    primitiveType = triangle_strip
}

var m = Mesh()

module += m named "my mesh"
renderer += module

m.push.bindAll { pc }
m.foo = { 10u }

m.set(3, 3) {
    pos.add(0, 0, 0, 0.5, 0, 0, 0.5, 0.5, 0)
    tri.add(0, 1, 2)
}
```

```diffstatic {data-lang=glsl}
#version 450
layout(location = 0) out vec4 uFragColor;
layout(location = 0) in vec4 fcol;

{{ pc.dec }}
void main()
{
    loadRegs();

    uFragColor = vec4(a());
}
```

`pc.glsl()` emits the block declaration; `{{ pc.dec }}` splices it in; `m.push.bindAll { pc }` binds the whole Kotlin object to it in one call rather than member by member; and `loadRegs()` plus the accessor `a()` are part of the generated preamble, which is why the shader reads `a()` rather than `pc.a`. `nextFreeOffset(16)` computes where a hand-written extra member can sit without colliding with the generated layout, the escape hatch for the case the generator does not cover.

[GPU schemas](gpu_schema.md) take the same direction further: one annotated data class becomes a layout that can sit in push constants, a storage buffer, or any buffer a shader reaches through a pointer.

## Debugging: printf from a shader

Vulkan can print from inside a shader. Enable the extension, guard the call so it does not fire for every invocation, and the message arrives through the validation layer:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/06-printf.png" alt="one bronze-shaded right triangle against black, with its right angle at the top left; this section also demonstrates guarded vertex debug output" wait="0.25" timeout="10" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="four-printf" source-box="assets/canonical_graphics/81f27655-7d32-4a4d-b73d-1b5d368efaa7" source-box-properties="vertex,fragment" source-box-wait="0.1"}
var module = moduleHere { primitiveType = triangles }

var m = Mesh()
module += m named "someMesh"
renderer += module

var vertexData = defaultBuffer {
    perFrame = true
    size = 3.vec4s
}.buffer

m.vertexData = { vertexData }

vertexData.write {
    put(vec(0, 0, 0))
    put(vec(1, 0, 0))
    put(vec(0, 1, 0))
}

m.resize(3)
```

```diffstatic {data-lang=glsl}
#version 450
#extension GL_EXT_buffer_reference : require
#extension GL_EXT_debug_printf : enable

// …

void main()
{
    vec3 pos = pc.vertexData.positions[gl_VertexIndex].xyz;
    gl_Position = vec4(pos, 1);

    localColor = vec4(wrap(gl_VertexIndex,3),wrap(gl_VertexIndex,5),wrap(gl_VertexIndex,11),1.0);

    if (gl_VertexIndex == 0) {
        debugPrintfEXT("VS: index=%d, pos=(%f,%f)",gl_VertexIndex, pos.x, pos.y);
    }
}
```

Two things are required. `#extension GL_EXT_debug_printf : enable` has to be there, and printing needs the validation layer (`Options.validate`, on by default, or `Options.shaderDebugPrintf`); a shader that calls `debugPrintfEXT` with both off gets a warning in the log, since it would print nothing. And the guard matters: `debugPrintfEXT` with no condition in a shader running over a million invocations will flood the log and stall the frame. The guard here (`gl_VertexIndex == 0`) prints once per draw, for the first vertex.

## Debugging: texture probes

The other debugging tool goes the other way: instead of printing text, it samples a value out of a running shader and draws it. `fieldProbeHere()` creates the probe and `{% property "fieldProbe" %}` brings the shader side in:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/06-texture-probe.png" alt="the probe card in the box's output area: 600 calls, all finite and in range, then a vec3 table of each post-projection component. x runs from -0.4482 to 0.4482 and y from -0.7301 to 0.7301, both centred on zero, while z sits between 0.9988 and 1.0000, so every vertex lands at the far end of the depth range" capture="box" graphics-context=true open-outputs="true" wait-output="true" wait-output-kind="display" wait="2" w="400" h="60" x="24" y="180" timeout="120" embed=true name="four-texture-probe" source-box="assets/canonical_graphics/e1d6dd17-1ebd-40e7-a0ef-309779c562ff" source-box-properties="vertex,fragment" source-box-wait="0.1"}
prop(bbc) = LoadedTexture("public/docs/assets/afield_four_graphics/docs-checker-texture.png")
bbc.transferNow()

var module = moduleHere {}
var m = Mesh()

val probe = fieldProbeHere().display("probe")

module += "mainMesh" to m
renderer += "boo" to module

val camera = Camera()
camera.at = vec(0.5, 0.5, -0.8)
camera.target = vec(0.5, 0.5, 0)
m.p = camera.p
m.m = camera.m

var kc by keyCamera(camera = camera)
val n = 100
m.set(4 * n, 2 * n) {
    n {
        val z = it + 0.0

        pos.add(0, 0, 0 + z, 1.0, 0.1, z, 1, 1, z, 0, 1, z)
        tc.add(0, 0, 1, 0, 1, 1, 0, 1)

        val b = it * 4
        tri.add(b + 0, b + 1, b + 2)
        tri.add(b + 0, b + 2, b + 3)
    }
}
```

```diffstatic {data-lang=glsl}
#version 450

{% property "fieldProbe" %}

// …

void main()
{
    gl_Position = pc.p * pc.m * vec4(pos, 1);

    fieldProbe(gl_Position.xyz/gl_Position.w);

    ftc = tc;
}
```

`fieldProbe(…)` writes the sampled value into a buffer the probe owns, and `.display("probe")` puts the readback in the box's output area. Probing the post-projection position, as here, is how you check a transform is doing what you think without reasoning backwards from the picture. `n = 100` stacked quads make it worth probing: 400 vertices where a wrong `p` or `m` is otherwise just a blank window. See [Field probes](field_probes.md) for the readback side.

A second probe lesson (`6b. debugging / mapping - Texture probe example`) goes further and warps the sampled distribution before display (`AdaptiveQuantileWarp` and `QuantileWarpConfig`). Reach for that when the interesting variation is buried in a narrow part of the range and a linear readout flattens it.

In the Vulkan window the 100 quads stack along z, so from the camera they land on top of one another and look like one. Everything this example is for is in the box's output area.

## Multi-pass starting points

Open [Bloom across several resolutions](agent_transcripts.md#four_pass_chain) and follow the
image from the half- and quarter-resolution targets through the two aperture blurs to the
composite. The [variable-width stroke replay](agent_transcripts.md#variable_width_strokes_gpu)
uses an existing renderer to draw paths with width specified along the stroke.

[Fluid and jump-flood simulations](agent_transcripts.md#four_simulation_chain) use
the same pass-chain API for a fluid with state that survives each frame and a distance field
that is rebuilt when the shape moves.

The [raster summary pyramid](agent_transcripts.md#four_summary_pyramid) replaces colour with
mergeable moment sums. The [Morton quadtree](agent_transcripts.md#four_morton_quadtree) feeds
the same reduction from sorted points. Compare the centroid and covariance ellipse of a tile
in each document to see what carries across the two representations.

[Stroke Studio](stroke_studio.md) uses a raster summary alongside edge and velocity fields
to grow world-space marks. Its buffer views follow the drawing from the lit scene through
signed paint and the final composite.

The [texture wall transcript](agent_transcripts.md#mega_texture_wall) uses feedback in the
opposite direction. The shader estimates the mip level it needs on screen, and the CPU uses
that demand to decide which tiles to load. Connect the wall to a renderer and point it at
your own image directory.

## What a frame waits for

Every pass in a chain ends by telling the GPU what the next pass must wait for: a
`vkCmdPipelineBarrier2` call naming which stages and memory a later stage depends on. Field writes
these by hand where each pass is recorded. `BarrierRecorder` lists the barriers a few frames
actually issue, in order, with the work recorded between them, and counts how many calls a render
graph would have issued for the same frame.

Open [the barrier timeline](agent_transcripts.md#four_barrier_timeline). It is the aperture chain
from `four_pass_chain` with two boxes under the renderer. Run **capture**, which records the next
three frames:

```diffstatic {data-lang=kotlin}
import afield.graphics.vulkan.device.BarrierRecorder

BarrierRecorder.capture(frames = 3)
```

Then run **timeline**, which draws one of those frames:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/barrier-timeline.png" capture="box" open-outputs="true" padding="16" wait="2" timeout="240" embed=true name="four-barrier-timeline" macro-file="../../dev_docs/agents/transcripts/four_barrier_timeline.yaml" capture-box="bt_timeline" alt="A box's output on black: fourteen columns of small coloured squares, separated by thin grey rules, above a row of fourteen light grey bars. The first column is five blue squares, the second five orange squares beside two blue ones, and most of the rest are one orange square beside one blue square; a legend below names blue RenderToTexture.preRender, orange RenderToTexture.postRender and green Image.image_layout_transition"}
// dev_docs/agents/transcripts/four_barrier_timeline.yaml, box "timeline"
val report = BarrierRecorder.analyze()
println(report.summary())
lines(BarrierTimeline.lines(), w = 900.0, h = 160.0, fitToSize = true)
```

Each column is one barrier call and each square one barrier inside it, coloured by the code that
issued it. The grey rules are work: a render pass or a dispatch. The bars underneath are what a
render graph would issue, one call for each stretch with no work in it. Where two columns sit over
one bar, two calls could have been one.

Here, nearly every pass ends with a call that makes its output readable (orange) and the next pass
begins with a separate call that makes its target writable (blue). Nothing is recorded between the
two, so a scheduler that saw both passes would issue them as one call. On an M-series Mac with
KosmicKrisp, over three frames:

| Scene | Calls, unbatched | Batched per pass | Carried across passes | Render-graph calls |
| --- | --- | --- | --- | --- |
| aperture chain (`four_pass_chain`) | 110 | 83 | 50 | 42 |
| fluid + jump flood (`four_simulation_chain`) | 330 | 304 | 161 | 153 |
| particles (`gpu_state`, a ComputeMesh) | 12 | 14 | 14 | 9 |

The unbatched column counts one call per attachment. `RenderToTexture` now gathers one pass's
transitions into a single call, removing a quarter of the calls in the aperture chain. The remaining
gap is between passes. Carrying closes most of it, and it is on by default
(`BarrierRecorder.carryPostRenderBarriers`): a pass's closing transitions are held until the next
pass's opening ones join them, and anything else recorded first sends them out early. A render graph
would know the pass order; Field does not, and code that records a Vulkan command between two passes
without reporting it would run ahead of the held barriers. So only a pass rendered from one of the
loops that walk a list of targets (a renderer's or target's pre-targets, a module's `before` list,
chained targets) may hold its transitions, and that loop sends them out before any target that is
not a plain render-to-texture pass: ray tracing, video, ImGui, a simulation's own dispatches. That
flush is why the carried column sits a little above the render-graph one. With Vulkan validation
enabled, both chains above and the canonical graphics lessons carry with no errors and the same
picture. The particle scene barely uses render targets, so batching does nothing there; its call
count changes from frame to frame with what the frame happens to record.

Frame time did not change measurably in any of the three modes: 10 to 14 ms per frame, with as
much spread between repeats as between modes. None of the captured barriers use the catch-all
`ALL_COMMANDS` or `MEMORY_*` masks. Every one is needed; the only waste is in how they are
grouped into calls.

The method is Patrick Ahrens' [Practical, efficient render
graphs](https://ipotrick.github.io/site/blogs/practical-efficient-rendergraphs/), written for the
Timberdoodle renderer and the Daxa task graph: record each resource's accesses, derive barriers from
that, then batch, reorder and alias. Field records only the barriers and the work between them, not
each dispatch's reads and writes, so its "render-graph calls" are an upper bound on what a full
graph would issue.

??? aside "How the numbers were taken"
    The counts come from `tools/field_backdoor.py` on a live renderer: the transcript, then the
    capture box run with `BarrierRecorder.batchImageBarriers` off and on, twice each, three frames
    per capture. `dev_docs/BARRIER_RECORDER.md` has the method, the populations and what is not
    routed through the recorder yet.

## Streaming a target over the network

`FieldRTTStreamer` turns a render target into an encoded video stream, which is how a Field sketch drives a display it is not attached to. A render can also be streamed over WebRTC to other Field instances and to browser ShaderTrinkets ([WebRTC Streams](webrtc.md)), or shown in Field's own desktop app ([graphics in output areas](four_in_output_areas.md)). The largest consumer of `FieldRTTStreamer` is the Vision Pro front end; see [Apple Vision Pro](vision.md), which covers the stereo side-by-side layout, the media wire's pose tail, and `tagPosesFrom` for stamping a frame with the head pose it was rendered from:

```diffstatic {data-lang=kotlin}
import afield.media.stream.FieldRTTStreamer
import org.lwjgl.vulkan.VK10.*

// Streamer allocates + imports the surface and hands back the RTT to render into.

prop<FieldRTTStreamer>(streamer)
once.streamer {
    FieldRTTStreamer(renderer, dest = "127.0.0.1:9001", width = 1280, height = 720, fps = 15)
}

prop<RenderToTexture>(target) = streamer.start().first()

renderer.renderList += "target" to target

var module = moduleHere { +target }
var m = Mesh()
module += "mainMesh" to m
target += "boo" to module
```

The shape is exactly the `RenderToTexture` producer from earlier (`renderList +=`, `target +=`, `+target`) with the target supplied by the streamer instead of constructed directly. `once.streamer { … }` is the live-coding guard: re-running the box re-runs everything except the block that allocated the stream, so you can edit the drawing without tearing down the connection. `prop<RenderToTexture>(target) = …` publishes the target as a typed property, so child boxes inherit it as `target` the same way the particle draw box inherits `outputPositions`.

The picture this produces arrives at a receiver on `127.0.0.1:9001` rather than in a window.

## A GPU radix sort

Not every compute job is a shader you write. `GpuRadixSort` is a prepackaged one, and this example is about how it schedules work rather than about the sort itself:

```diffstatic {data-lang=kotlin}
val sorter = GpuRadixSort()

var sourceBuffer = buffer {
    size = 200.ints
    storage()
    addressable()
    hosted()
    dest()
}.buffer

sourceBuffer.write {
    200 {
        putInt(2000 - it)
    }
}

renderer.renderList.others["sort"] = Target { command, index ->
    sorter.sort(command, sourceBuffer, 200)
}

sourceBuffer.read_ints {
    _print(this.get(0))
}
```

Two things to take from it. The `buffer { … }` builder spells out usage explicitly: `storage()`, `addressable()` (needed for buffer references), `hosted()` (CPU-visible), `dest()` (a transfer destination). Those flags are what decide whether a given access is legal later. And `renderList.others["sort"] = Target { command, index -> … }` is the general escape hatch: a slot on the frame where you get the command buffer and can record whatever Vulkan work you like. `sorter.sort(command, …)` records into that buffer rather than executing immediately.

This example reads back through `hosted()` memory. For a GPU→CPU read that happens every frame, use host-cached memory instead; see the readback notes in [Field probes](field_probes.md).

This box sorts and prints, and draws nothing.

## Slang

The same box model accepts [Slang](https://shader-slang.org) instead of GLSL through the `vertex_fragment` property, which holds both stages in one file. The Kotlin side does not change at all: modules, meshes, buffers and reflected accessors work the same way, because reflection reads the compiled shader interface rather than the source language.

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/07-slang-triangle.png" alt="a row of about thirty overlapping triangles against black, each shaded from its vertex index by the Slang shader, drawn from vertices the Kotlin loop writes into a buffer each frame" wait="0.5" timeout="20" capture="native-window" native-wait-frames="6" trim-native=true graphics-context=true embed=true name="four-slang-triangle" execution="launch" source-box="assets/canonical_graphics/65bd0587-dbfa-451a-8f6a-e003ff3d1abf" source-box-properties="vertex_fragment" source-box-wait="0.1"}
var module = moduleHere { primitiveType = triangles }

var m = Mesh()
module += m named "someMesh"
renderer += module

var vertexData = defaultBuffer {
    perFrame = true
    size = 3.vec4s
}.buffer

m.vertexData = { vertexData }

var t = 0.0
fun polar(t: Double, r: Double) = vec(Math.sin(t), Math.cos(t)) * r.f

loop {
    t += 0.01
    var num = 0

    var numVertToWrite = (Math.sin(t * 0.1) * 20 + 30).i

    vertexData.write {
        for (x in 0 until numVertToWrite) {
            val offset = vec(x * 0.02, 0, 0)
            put(vec(polar(t, 0.5), 0) + offset)
            put(vec(polar(t + 0.4, 0.4), 0) + offset)
            put(vec(polar(t + 0.9, 0.3), 0) + offset)

            num += 3
        }
    }

    m.resize(num)
    true
}
```

The corpus box for this lesson (`7. slang — hello triangle`) is also the best-commented file in the collection, and is written as a tutorial. Open it directly: it makes two points in passing that generalise beyond Slang. First, buffer sizes are a guess that Field will correct: `size = 3.vec4s` is set too small there, and the buffer resizes dynamically rather than failing. Second, `perFrame = true` allocates one buffer per frame in flight, so a write never has to wait on the GPU to finish reading.

A second Slang lesson (`7b. slang — Texture`) is the same step again with a texture bound, and it makes the language-independence claim concrete: the Kotlin is the texturing code from earlier, unchanged, `prop<LoadedTexture>` and all, because the resource is matched by reflected name and the name survives the change of shader language.

Slang requires `slangc` to be available. Field checks an explicit `AFIELD_SLANGC` or `-Dafield.slangc` override, then `PATH`, then the optional compiler prepared by `./gradlew buildLearnedShaders`. That task uses a pinned shared cache; live compilation itself does not download anything. See the [optional toolchain](learned_shader.md#optional-toolchain).

Slang can also differentiate a shader. [Learn from a shader on the GPU](gpu_shader_learning.md) uses that to train a small network on what a `moduleHere()` shader renders, while you edit it.

## Diffusion-limited aggregation

The last lesson is the shortest, because the work is packaged:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/08-dla.png" alt="a diffusion-limited aggregation cluster in a native render window: a wide ring of fine magenta branches, darker red near its inner edge, around a dark hollow centre, with the green haze of still-walking particles filling the space outside it" wait="20" timeout="90" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="four-dla" source-box="assets/canonical_graphics/e39270ec-8faf-4d26-8f4e-ce4d23ec4af1" source-box-properties="vertex,fragment" source-box-wait="0.1"}
var dla = ShaderDlaSystem() {
    width = 1024
    height = 1024
    particleCount = 300_000
}

// this installs editable shaders
dla.installInto()
```

`installInto()` writes the system's shaders into *this box's* shader properties, so a packaged effect arrives as source you can edit rather than as a closed component. The vertex shader it installs is a million-particle random walk that reads the accumulated image as a texture, steps each walker, sticks it when it touches something solid, and writes the particle state back through a buffer reference: simulation and drawing in a single vertex shader, with no compute pass at all:

```diffstatic {data-lang=glsl}
void main() {
    ivec2 dims = textureSize(sourceTex, 0);
    vec2 maxPos = vec2(max(dims.x - 1, 0), max(dims.y - 1, 0));

    Particle particle = push.particleBuffer.particles[gl_VertexIndex];
    uint rng = particle.rngState ^ (uint(gl_VertexIndex) * 2246822519u + 3266489917u);
    vec2 positionPx = clamp(particle.positionPx, vec2(0.0), maxPos);
    uint mode = particle.mode;
    bool becameSolid = false;

    if (mode != 0u) {
        positionPx = randomPosition(rng, dims);
        mode = 0u;
    }
    else {
        ivec2 center = clamp(ivec2(round(positionPx)), ivec2(0), dims - 1);
        int probe = max(int(round(push.sampleStepPx)), 1);
        bool solidNeighbor =
        isSolidAt(center + ivec2(probe, 0), dims, push.solidThreshold) ||
        isSolidAt(center + ivec2(-probe, 0), dims, push.solidThreshold) ||
        isSolidAt(center + ivec2(0, probe), dims, push.solidThreshold) ||
        isSolidAt(center + ivec2(0, -probe), dims, push.solidThreshold);

        if (solidNeighbor) {
            mode = 1u;
            becameSolid = true;
        }
        else {
            positionPx = clamp(positionPx + randomWalkStep(rng, push.walkStepPx), vec2(0.0), maxPos);
        }
    }

    push.particleBuffer.particles[gl_VertexIndex].positionPx = positionPx;
    // …
}
```

`push.walkStepPx`, `push.solidThreshold`, `push.stuckRed` and the rest are reflected push-constant members, so every constant in the simulation is a Kotlin lambda away from being animated. The reflected-interface contract this page opened with still holds at a million particles: the shader is the thing you edit.

Whether the result branches depends on how densely the walkers cover the texture, and the useful range is narrow. The settings above, 300 000 walkers on 1024×1024 (about 0.3 per pixel), grow visible branches within 1500 frames and a cluster about 200 pixels across by 6000. A million walkers over a 4112×2524 window are too sparse: after 3000 frames the cluster is about a dozen pixels across. A million over 900×560, about two per pixel, are too dense to branch: every point of the cluster's edge has a walker beside it, so it grows as a solid diamond rather than a dendrite. At the density above `solidDecayPerFrame` makes little visible difference.

## Traffic: the Biham–Middleton–Levine model { #bml-traffic }

In the Biham–Middleton–Levine model every cell of a torus is empty or holds one car. Red cars only move right, blue cars only move down, and they take turns: on even steps every red car with an empty cell ahead moves into it, on odd steps the blue cars do the same. The only parameter is how many cars there are. Run this in a box beneath the renderer box:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/09-bml-traffic.png" alt="Biham–Middleton–Levine traffic on a 512 by 512 torus: red and blue cars organised into diagonal bands running from lower left to upper right, with empty black road between them" wait="15" timeout="90" capture="native-window" native-wait-frames="4" trim-native=true graphics-context=true embed=true name="four-bml-traffic" source-box="assets/canonical_graphics/1b0f6eb5-b860-401d-913a-6469b4285774" source-box-properties="vertex,fragment" source-box-wait="0.1"}
var bml = ShaderBmlSystem() {
    width = 512
    height = 512
    density = 0.32f
}
bml.installInto()
```

The grid appears in the renderer's window. This box, and the probed one below, are the `9. bml traffic` and `9b. bml probe` lessons of `canonical_graphics`. The cars start as noise and organise into diagonal bands within a few hundred steps. At 0.32 the bands then slowly lose: the fraction of cars moving falls from 0.92 to 0.44 over 2000 steps, because that density is close to the transition. At 0.20 the bands win and the moving fraction climbs to 0.998; at 0.45 a jam spanning the whole grid forms, and by step 1750 nothing moves. Change `density` and re-run, or call `bml.reset()` to scatter a new grid with the current settings. `bml.settings.running = false` pauses it.

The state is the texture, red at 1 for a red car and blue at 1 for a blue one, and each frame is one half-step: a full-screen pass that reads the previous frame and writes this one. Every cell decides from three texels. It empties if it holds a car of the moving colour and the cell ahead is empty, fills if it is empty and the cell behind holds one, and otherwise stays as it was. Because every cell gathers rather than any car pushing, no two cars can claim the same cell and the car count is conserved exactly. That rule is what the box's `fragment` tab holds, and editing it re-runs the model:

```diffstatic {data-lang=glsl}
int mover = push.mode == 0 ? 1 : 2;
ivec2 ahead = push.mode == 0 ? ivec2(1, 0) : ivec2(0, 1);

int next = here;
if (here == mover && cellAt(p + ahead, dims) == 0) {
    next = 0;
    // a car moves out of this cell this half-step ...
}
else if (here == 0 && cellAt(p - ahead, dims) == mover) {
    next = mover;
}

outColor = colourOf(next);
```

### Probing the cars that move

The window shows the pattern but not how much of the traffic is moving. A [field probe](field_probes.md) can tell you. Set `probe` to a GLSL expression and the system calls `fieldProbe(...)` with it at the commented line above, which runs exactly once for each car that moves. Here it records `x + y` of the cell the car is leaving:

```diffstatic_runner {data-lang=kotlin video="assets/afield_four_graphics/09b-bml-probe.mp4" alt="the probe card on the BML box's output, updating as the traffic runs: a calls count of the cars that moved this half-step, summary statistics of their x + y, a histogram and a quantile curve" capture="box" graphics-context=true open-outputs="true" wait-output="true" wait-output-kind="display" duration="6" fps="10" wait="3" w="760" h="60" x="24" y="180" timeout="300" embed=true name="four-bml-probe" source-box="assets/canonical_graphics/176b09bd-6e1c-4cb4-9c8a-b046d54c6dde" source-box-properties="vertex,fragment" source-box-wait="0.1"}
var bml = ShaderBmlSystem() {
    width = 512
    height = 512
    density = 0.32f
    probe = "float(p.x + p.y)"
}
bml.installInto()

fieldProbeHere(samples = 4096).display("probe")
displayOpen("probe")
```

The card on the box's `probe` channel shows two things. Its `calls` count is exactly how many cars moved this half-step. Divide it by the number of cars of one colour (`density × width × height / 2` at the default even split) and you have the model's mean velocity, the usual measure of the jamming transition: near 1 in free flow, 0 in a jam. The histogram is the distribution of `x + y` over the moving cars. Cars scattered uniformly would give a triangle peaking in the middle of the range, and the diagonal bands show up as departures from that triangle while they form.

`probe` writes the instrumented rule into the `fragment` tab, replacing what was there, so to probe something else you can edit the call in place. The tab then reads:

```diffstatic {data-lang=glsl}
#version 450

layout(set = 0, binding = 0) uniform sampler2D sourceTex;

layout(push_constant) uniform Push {
    int mode;
    float density;
    float eastboundFraction;
    int seed;
} push;

{% property "fieldProbe" %}

layout(location = 0) out vec4 outColor;

const vec4 EMPTY = vec4(0.0, 0.0, 0.0, 1.0);
const vec4 EAST = vec4(1.0, 0.0, 0.0, 1.0);
const vec4 SOUTH = vec4(0.0, 0.0, 1.0, 1.0);

uint hash(uint x) {
    x ^= x >> 16u;
    x *= 0x7feb352du;
    x ^= x >> 15u;
    x *= 0x846ca68bu;
    x ^= x >> 16u;
    return x;
}

float random01(uvec2 p, uint salt) {
    return float(hash(p.x ^ hash(p.y ^ hash(uint(push.seed) ^ salt)))) / 4294967295.0;
}

// 0 empty, 1 eastbound, 2 southbound
int cellAt(ivec2 p, ivec2 dims) {
    vec4 c = texelFetch(sourceTex, (p + dims) % dims, 0);
    if (c.r > 0.5) return 1;
    if (c.b > 0.5) return 2;
    return 0;
}

vec4 colourOf(int cell) {
    return cell == 1 ? EAST : (cell == 2 ? SOUTH : EMPTY);
}

void main() {
    ivec2 dims = textureSize(sourceTex, 0);
    ivec2 p = ivec2(gl_FragCoord.xy);

    if (push.mode == 3) {
        uvec2 u = uvec2(p);
        if (random01(u, 1u) < push.density) {
            outColor = random01(u, 2u) < push.eastboundFraction ? EAST : SOUTH;
        }
        else {
            outColor = EMPTY;
        }
        return;
    }

    int here = cellAt(p, dims);
    if (push.mode == 2) {
        outColor = colourOf(here);
        return;
    }

    // even half-steps move eastbound cars +x, odd ones move southbound cars +y
    int mover = push.mode == 0 ? 1 : 2;
    ivec2 ahead = push.mode == 0 ? ivec2(1, 0) : ivec2(0, 1);

    int next = here;
    if (here == mover && cellAt(p + ahead, dims) == 0) {
        next = 0;
        fieldProbe(float(p.x + p.y));
        // a car moves out of this cell this half-step: one invocation per moving car,
        // which is where to tap it (fieldProbe, fieldStats) without counting it twice
    }
    else if (here == 0 && cellAt(p - ahead, dims) == mover) {
        next = mover;
    }

    outColor = colourOf(next);
}
```

## A fluid: lattice Boltzmann { #lattice-boltzmann }

The next two sections simulate a fluid. To place a flow by hand and have a shader follow it, with nothing simulated, see
[Draw a current](drawn_currents.md#pour-in-some-dust).

[`ShaderLatticeBoltzmannSystem`](reference/alife.md#alife-lbm-kt-shaderlatticeboltzmannsystem) is a two-dimensional fluid. Every texel is a lattice site holding nine numbers, how much fluid there is moving in each of nine directions: still, the four neighbours, the four diagonals. A step moves each of those one site along its direction, then relaxes each site toward the equilibrium for its own density and velocity, and a population that runs into a solid site bounces back where it came from. Density and velocity are never stored; they are sums over the nine. This box builds one as a wind tunnel, wind blowing left to right across a lattice that wraps:

```diffstatic {data-lang=kotlin}
/*
A lattice Boltzmann fluid in a wind tunnel: a wind blows left to right and the
lattice wraps, so what leaves on the right comes back on the left.
On its own it is uniform wind and shows nothing; the box beneath this one puts
something in its way.
*/
prop(lbm) = ShaderLatticeBoltzmannSystem() {
    width = 800
    height = 480
    baseVelocity = Vector2f(0.08f, 0f)
    // a thin fluid (viscosity about 0.014) so the wake sheds vortices
    relaxation = 1.85f
    // nothing pulls the fluid back toward the wind, so the wake travels;
    // the inlet that 10b draws at the left edge keeps the wind blowing
    driveBlend = 0f
    stepsPerFrame = 8
    dyeDecayPerFrame = 0.001f
    // vorticity: orange turns one way, blue the other. Try COMPOSITE, DYE or SPEED
    previewMode = FluidVisualizationMode.CURL
}

// this installs the editable collision-and-streaming rule in this box's fragment tab
lbm.installInto()
```

A wind through an empty tunnel is uniform and shows nothing, so a second box beneath this one puts something in its way. It draws into the fluid's control texture, where red is solid, green and blue a push, and alpha a dye source that also holds the wind steady. `controlsParameters` gives the module additive blending, and the controls are carried from frame to frame, so what the shader writes is a drawing that stays until `clearControls()` erases it:

```diffstatic {data-lang=kotlin}
/*
Draws into the fluid's control texture: a solid disc, walls top and bottom, and
stripes of dye released at the left edge. The controls persist from frame to
frame, so clear them first or a re-run leaves the old drawing behind.
*/
lbm.clearControls()

var module = moduleHere(lbm.controlsParameters("cylinder"))
lbm.addControls("cylinder", module)

val quad = fullscreenTriangle(module)
module += "quad" to quad

quad.center = { vec(160f, 236f) }
quad.radius = { 24f }
quad.height = { 480f }
```

```diffstatic {data-lang=glsl}
void main() {
    vec2 p = gl_FragCoord.xy;
    outColor = vec4(0.0);

    if (distance(p, push.center) < push.radius) outColor.r = 1.0;
    if (p.y < 3.0 || p.y > push.height - 3.0) outColor.r = 1.0;

    if (p.x < 4.0 && mod(floor(p.y / 12.0), 2.0) == 0.0) outColor.a = 1.0;
}
```

These are the `10. lattice boltzmann` and `10b. lbm cylinder` lessons of `canonical_graphics`, and the [`lattice_boltzmann_cylinder`](agent_transcripts.md#lattice_boltzmann_cylinder) starting point builds both with their renderer. The flow divides round the cylinder, and within a minute or so the two layers of shear behind it start to roll up alternately, one turning each way, and leave a von Kármán vortex street:

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="lbm_renderer" transcript="dev_docs/agents/transcripts/lattice_boltzmann_cylinder.yaml" screenshot="assets/afield_four_graphics/10-lattice-boltzmann.png" wait="80" timeout="240" native-wait-frames="4" embed=true hidden=true name="four-lattice-boltzmann" alt="vorticity behind a white cylinder in a dark wind tunnel: the flow from the left divides round it, and behind it the shear layers have rolled up into a street of alternating orange and blue vortices drifting to the right"}
// The transcript built the renderer, the fluid and the cylinder and launched them;
// this waits for the wake to start shedding and captures the window.
```

What decides it is the Reynolds number, speed times cylinder width over viscosity. The viscosity is `(1/relaxation − 0.5) / 3`, so `relaxation = 1.85f` gives about 0.014 and, with a wind of 0.08 sites per step past a 48-site cylinder, a Reynolds number near 280. Two settings in this box are there to let the street form. `driveBlend = 0f` turns off the pull back toward the wind that every site otherwise feels, which would damp a growing wake faster than it grows; the inlet stripes keep the wind blowing instead. And `initialNoise`, on by default, starts the fluid with a velocity too small to see, because a symmetric setup computed exactly stays symmetric and the wake would never start to swing.

`stepsPerFrame = 8` runs eight lattice steps a frame. The method is only accurate while the fluid moves well under a site per step, so at one step a frame a gust takes thousands of frames to cross the window. `previewMode` chooses what you see: `CURL` is vorticity, `DYE` the dye alone, `SPEED` and `VELOCITY` the flow, `COMPOSITE` the dye lit by the flow. It is read every frame, so assigning `lbm.settings.previewMode` from another box changes the view without restarting anything, and so does every other setting except the sizes.

The box's `fragment` tab holds one step of the method, all nine populations written to three attachments of one ping-pong target in a single pass, and editing it re-runs the fluid.

## Smoke in a box: a pressure solve { #box-of-smoke }

[`ShaderSmokeSystem`](reference/alife.md#alife-smoke-kt-shadersmokesystem) is smoke rising in a closed box, by the stable-fluids method. The lattice Boltzmann fluid above is slightly compressible and never solves for pressure; this one is incompressible, and the pressure solve is most of the work. Each frame the velocity is carried along by itself, heat pushes it up and the smoke's weight pulls it down, and vorticity confinement puts back some of the swirl that the grid smooths away. That velocity is not divergence-free: some cells now have more flowing in than out. A divergence pass measures that, a number of Jacobi sweeps solve for the pressure whose gradient cancels it, and a projection pass subtracts the gradient. Last, the smoke's density and temperature are carried along by the corrected velocity, and an emitter at the bottom adds more. This box builds one and puts sliders on it:

```diffstatic {data-lang=kotlin}
/*
Smoke rising in a closed box. Every frame the velocity is carried along by itself,
pushed up by heat and down by the smoke's weight, and then made divergence-free by
a pressure solve: the Jacobi sweeps find the pressure whose gradient cancels every
cell's net inflow or outflow. Turn the sweeps down to 0 and the smoke stops
behaving like a fluid: nothing pushes back, so it piles up instead of rolling.
The grid is 256 x 384 cells, half the window's pixels on each side.
*/
prop(smoke) = ShaderSmokeSystem() {
    width = 256
    height = 384
    pressureIterations = 40
}

// this installs the editable velocity step in this box's fragment tab
smoke.installInto()

slider("pressure sweeps", min = 0.0, max = 200.0, step = 1.0, initialValue = 40.0) {
    smoke.settings.pressureIterations = it.toInt()
}
// 0 Jacobi sweeps, 1 multigrid V-cycles (two per frame by default)
slider("pressure solver", min = 0.0, max = 1.0, step = 1.0, initialValue = 0.0) {
    smoke.settings.pressureSolver = SmokePressureSolver.entries[it.toInt()]
}
slider("buoyancy", min = 0.0, max = 0.05, step = 0.001, initialValue = 0.012) {
    smoke.settings.buoyancy = it.toFloat()
}
slider("vorticity confinement", min = 0.0, max = 1.0, step = 0.01, initialValue = 0.25) {
    smoke.settings.vorticity = it.toFloat()
}
// 0 smoke, 1 density, 2 temperature, 3 velocity, 4 pressure, 5 divergence, 6 curl
slider("view", min = 0.0, max = 6.0, step = 1.0, initialValue = 0.0) {
    smoke.settings.view = SmokeView.entries[it.toInt()]
}
```

The [`box_of_smoke`](agent_transcripts.md#box_of_smoke) starting point builds it with its renderer. The emitter is a hot, dense jet near the floor that sways slowly from side to side. The first smoke it releases rolls up into a mushroom cap; within a few hundred frames the box is full of billowing smoke, still fed from below:

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="smoke_renderer" transcript="dev_docs/agents/transcripts/box_of_smoke.yaml" screenshot="assets/afield_four_graphics/box-of-smoke.png" wait="20" timeout="240" native-wait-frames="4" embed=true hidden=true name="four-box-of-smoke" alt="billowing grey smoke filling most of a dark box, fed by a bright yellow-orange jet near the floor"}
// The transcript built the renderer and the smoke and launched them;
// this waits for the plume to rise and captures the window.
```

How well the projection works can be measured. `measureDivergence()` reads back one frame's velocity before and after its projection, recomputes the divergence of both on the CPU, and checks the GPU's own divergence pass against that. A box beneath the smoke box does it for a sweep of Jacobi counts, each starting from zero pressure, and then for the running setting, which starts each frame from the previous frame's pressure:

```diffstatic {data-lang=kotlin}
val sweeps = [0, 1, 4, 16, 40, 160]
val running = smoke.settings.pressureIterations

frames {
    val rows = mutableListOf<SmokeDivergenceReport>()
    for (n in sweeps) {
        smoke.settings.warmStart = false
        smoke.settings.pressureIterations = n
        repeat(3) { frame() }
        rows += smoke.measureDivergence().await()
    }
    smoke.settings.warmStart = true
    smoke.settings.pressureIterations = running
    repeat(60) { frame() }
    rows += smoke.measureDivergence().await()
    rows.forEach { println("$it") }
}
```

In one run on an Apple M1 Max, the RMS divergence went from 2.5e-2 with no sweeps to 7.3e-3 after 16 cold sweeps, 4.4e-3 after 40 and 1.9e-3 after 160: Jacobi removes the small ripples at once and the large-scale imbalance only slowly, so a cold solve gains about a factor of six even at 160 sweeps. Starting from last frame's pressure changes that. With the same 40 sweeps, warm, the divergence fell from 1.6e-2 to 6.2e-4, a factor of 26, because the slow part of the answer barely changes from one frame to the next. The GPU divergence pass agreed with the CPU's to 1.2e-7. That is why `warmStart` is on by default, and why the `pressure sweeps` slider can go well below 40 before the smoke starts to look compressible.

### Multigrid instead of Jacobi { #box-of-smoke-multigrid }

The slow part of a Jacobi solve is the large-scale part, because each sweep only moves information one cell. Multigrid deals with it on coarser grids. Set `pressureSolver = SmokePressureSolver.MULTIGRID` (the `pressure solver` slider) and each frame runs `multigridCycles` V-cycles instead of `pressureIterations` sweeps. A V-cycle smooths the pressure with a couple of weighted Jacobi sweeps, sums what is left of the error onto a grid half the size, and repeats that down to a grid a few cells across, where plain sweeps finish the job. Then it interpolates each correction back up, adding it to the grid above and smoothing again. Every grid uses the same mirrored walls, and on the full grid the smoothing is the Jacobi pass itself. `pressureMilliseconds` reports how long the pressure passes take on the GPU, measured with timestamps once every 60 frames. A third box beneath the smoke box compares the solvers from a cold start, where every frame solves from zero pressure. It plots the divergence each setting leaves against the GPU time its pressure passes take. Then it turns warm-starting back on and quadruples the buoyancy for one frame, to see how well last frame's pressure helps after a sudden change:

```diffstatic {data-lang=kotlin}
val jacobi = [10, 20, 40, 80, 160]
val cycles = [1, 2, 3, 4]
val s = smoke.settings
val running = s.pressureSolver to s.pressureIterations

frames {
    suspend fun measure(solver: SmokePressureSolver, n: Int): Pair<SmokeDivergenceReport, Double> {
        s.warmStart = false
        s.pressureSolver = solver
        if (solver == SmokePressureSolver.MULTIGRID) s.multigridCycles = n else s.pressureIterations = n
        repeat(65) { frame() }
        val ms = (1..3).map {
            repeat(61) { frame() }
            smoke.pressureMilliseconds ?: Double.NaN
        }
        return smoke.measureDivergence().await() to ms.sorted()[1]
    }
    val j = jacobi.map { measure(SmokePressureSolver.JACOBI, it) }
    val m = cycles.map { measure(SmokePressureSolver.MULTIGRID, it) }
    (j + m).forEach { (r, ms) -> println("$r; GPU %.2f ms".format(ms)) }

    s.warmStart = true
    for ((solver, n) in [SmokePressureSolver.JACOBI to 40, SmokePressureSolver.MULTIGRID to 2]) {
        s.pressureSolver = solver
        if (solver == SmokePressureSolver.MULTIGRID) s.multigridCycles = n else s.pressureIterations = n
        repeat(120) { frame() }
        val steady = smoke.measureDivergence().await()
        val buoyancy = s.buoyancy
        s.buoyancy = buoyancy * 4
        val jump = smoke.measureDivergence().await()
        s.buoyancy = buoyancy
        println(
            "warm ${solver.name.lowercase()} $n: steady ${"%.2e".format(steady.rmsAfter)}, buoyancy x4 ${"%.2e".format(jump.rmsAfter)}",
        )
    }
    s.pressureSolver = running.first
    s.pressureIterations = running.second

    val chart = Chart(
        title = "divergence left for the GPU time spent",
        xLabel = "pressure passes, GPU ms",
        yLabel = "rms divergence after",
        note = "cold start, 256 × 384",
    ).also { it.yKind = ScaleKind.LOG }
        .line("Jacobi, 10 to 160 sweeps", j.map { it.second }, j.map { it.first.rmsAfter.toDouble() })
        .points("Jacobi, 10 to 160 sweeps", j.map { it.second }, j.map { it.first.rmsAfter.toDouble() })
        .line("multigrid, 1 to 4 V-cycles", m.map { it.second }, m.map { it.first.rmsAfter.toDouble() })
        .points("multigrid, 1 to 4 V-cycles", m.map { it.second }, m.map { it.first.rmsAfter.toDouble() })
    display("solvers", chart)
    displayOpen("solvers")
}
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/box-of-smoke-solvers.png" capture="box" open-outputs="true" padding="12" wait="2" timeout="480" embed=true hidden=true name="four-box-of-smoke-solvers" macro-file="../../dev_docs/agents/transcripts/box_of_smoke.yaml" run-box="smoke_solvers" capture-box="smoke_solvers" execution="launch" wait-output="true" wait-output-kind="display" alt="a log-scale chart titled divergence left for the GPU time spent: the blue Jacobi line, 10 to 160 sweeps, falls slowly from about 1e-2 at half a millisecond to 1.9e-3 at 7.8 ms, while the green multigrid line, 1 to 4 V-cycles, drops about a decade per point, from 3.8e-3 at 2.2 ms to 8.2e-6 at 13 ms"}
// the transcript builds the smoke boxes; this launches the comparison box and captures its chart.
```

In that run on an Apple M1 Max, Jacobi gains slowly: 10 sweeps leave an RMS divergence of 9.7e-3, and 160 sweeps leave 1.9e-3 for 7.8 ms of GPU time. Each V-cycle cuts what is left by seven to ten times: one leaves 3.8e-3 in 2.2 ms, two leave 4.4e-4 in 5.9 ms, and four leave 8.2e-6 in 13 ms. So two V-cycles leave a quarter of what 160 sweeps leave, in less time. Each time is the median of three samples; the same setting still varies by about 2× from one run to the next.

Warm-started, the gap is smaller but still there: 40 Jacobi sweeps held the divergence at 1.1e-3, and two V-cycles at 1.1e-4. A sudden change did not widen it. Quadrupling the buoyancy for one frame moved Jacobi's to 1.14e-3 and multigrid's to 1.10e-4, so last frame's pressure stays a good start even then. Jacobi remains the default; switch to multigrid when you want less divergence for the GPU time. The divergence left over is part of what tips the plume's swirls from centres into foci in its [flow topology](vector_field_topology.md#flow-from-a-simulation). The `alife.smoke.multigrid` test runs both solvers on this grid and checks the cold-start ordering: each V-cycle leaves at most a third of what the one before left, two leave under a quarter of what 40 sweeps leave, and four under a twentieth of what 160 leave.

The box's `fragment` tab holds the velocity step, advection, buoyancy and confinement in one pass, and editing it re-runs the smoke. The divergence, Jacobi and projection passes use the same stencils as the `four.gpu-probe.pressure-chain` test, which checks them on a fixed grid without the rest of the simulation.

`smoke.readFlow()` copies one frame's velocity and density back as images, which is how the plume's critical points and separatrices are found in [Flow from a simulation](vector_field_topology.md#flow-from-a-simulation).

The pressure solve is a Poisson equation on a grid. [Walk on Spheres](walk_on_spheres.md) solves the same kind of equation with no grid at all, one point at a time, for Dirichlet values on drawn FLine boundaries.

## A forest fire { #forest-fire }

[`ShaderForestFireSystem`](reference/alife.md#alife-fire-kt-shaderforestfiresystem) spreads fire through a forest. Each texel is a tree or bare ground, decided once from a hash of its position, and each tree is ready to burn, burning, or recovering. A ready tree catches from a burning neighbour, by chance: each burning neighbour gets one try per frame with probability `spreadProbability`, half by default. A tree burns for a few frames, then cannot burn again until it has recovered. Because trees recover, the fire never runs out of fuel, and a front can be followed by another one through the same trees. There are four kinds of fire, one per colour channel, and they compete: a tree that catches one kind is not available to the others until it has recovered. This box builds a forest the shape of the window:

```diffstatic {data-lang=kotlin}
/*
A forest fire: a fixed scatter of trees, and four kinds of fire (red, green, blue,
magenta) that compete for them. Burnt trees recover, so a fire front can be
followed by another. Nothing burns until something is lit; the box beneath this
one lights it.
The forest is 768 trees high and as wide as the window's shape needs, so it fills
the window without being stretched.
*/
val treesHigh = 768
prop(fire) = ShaderForestFireSystem() {
    height = treesHigh
    width = treesHigh * window.width / window.height
    treeDensity = 0.6f
}

// this installs the editable spreading rule in this box's fragment tab
fire.installInto()
```

Nothing burns until something is lit. The box beneath it draws into the fire's ignition texture, one kind of fire per channel; `fireInputParameters` makes the drawing additive, so writing 1 into a channel lights that kind there. This one lights two points, red and green, and keeps them lit:

```diffstatic {data-lang=kotlin}
/*
Draws into the fire's ignition texture: two points that burn for ever, one red
and one green. Each relights its neighbourhood as soon as the trees recover, so
each sends out a train of rings, and where the trains meet one kind takes over.
*/
fire.clearFireInput()
fire.clearState()

var module = moduleHere(fire.fireInputParameters("starter"))
fire.addFireInput("starter", module)

val quad = fullscreenTriangle(module)
module += "quad" to quad

// positions are in trees, so place them as fractions of the forest's size
val w = fire.settings.width.toFloat()
val h = fire.settings.height.toFloat()
quad.red = { vec(w * 0.33f, h * 0.5f) }
quad.green = { vec(w * 0.68f, h * 0.5f) }
quad.radius = { 4f }
```

```diffstatic {data-lang=glsl}
void main() {
    vec2 p = gl_FragCoord.xy;
    outColor = vec4(0.0);
    if (distance(p, push.red) < push.radius) outColor.r = 1.0;
    if (distance(p, push.green) < push.radius) outColor.g = 1.0;
}
```

These are the `11. forest fire` and `11b. fire starter` lessons of `canonical_graphics`, and the [`forest_fire`](agent_transcripts.md#forest_fire) starting point builds both with a square window of their own. A point that never goes out relights the trees round it as soon as they recover, so each sends out a train of rings, one ring per recovery time. Red recovers faster than green by default, so its rings come more often. The two trains meet, and in the trees between the sources they interleave, each kind taking the trees the other has just left:

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="fire_renderer" transcript="dev_docs/agents/transcripts/forest_fire.yaml" screenshot="assets/afield_four_graphics/11-forest-fire.png" wait="30" timeout="240" native-wait-frames="4" embed=true hidden=true name="four-forest-fire" alt="a square forest crowded with ragged concentric rings of red and green fire, the trains from the two ignition points interleaved where they have met and passed through the recovering trees"}
// The transcript built the renderer, the forest and the fire starter and launched them;
// this waits for the two trains of rings to fill the forest and captures the window.
```

`spreadProbability` is what makes the rings round. At 1 every burning tree lights all eight of its neighbours at once, the fire moves one texel a frame along the diagonals as fast as along the axes, and the rings come out square. At one half each front advances by chance, slower on average, and roughens into a ragged circle. `treeDensity` is the other setting to try: it is the fraction of texels that hold a tree, and the default of 0.72 makes a denser, more uniform forest than the 0.6 here.

The box's `fragment` tab holds the spreading rule, and editing it re-runs the fire.

## An atmospheric sky { #atmospheric-sky }

Make a sky from sunlight scattered by molecules and haze through a spherical atmosphere. The same
shader gives you blue overhead at noon, orange at sunset, colour after the sun has gone and a blue
rim around the planet seen from space. The scattering lives in `sky/atmosphere.glsl`: include it
with `#include "sky/atmosphere.glsl"` in any shader. Its Kotlin twin,
`afield.graphics.sky.Atmosphere`, computes the same numbers on the CPU.

The box draws one fullscreen triangle beneath the renderer, as the forest fire above does. It keeps
the sun and camera in a [`SkyView`](reference/graphics.md#atmosphere-kt-skyview), hands them to the shader as push constants every frame, and puts
sliders for them in its output:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/atmospheric-sky-noon.png" alt="A noon sky seen from 3.5 km: deep blue overhead fading to pale blue and white at the horizon, the small white sun about 30 degrees up, and pale hazy ground below" timeout="120" capture="native-window" native-wait-frames="30" max-width="1600" embed=true name="atmospheric-sky-noon" macro-file="../../dev_docs/agents/transcripts/atmospheric_sky.yaml" capture-box="atmospheric_sky"}
/*
A sky you can live-code: single scattering through Earth's atmosphere (Nishita 1993, with Hillaire 2020's
coefficients), one fullscreen triangle beneath the renderer. The physics is `#include "sky/atmosphere.glsl"`;
the camera and the tone mapping are in this box's fragment property. Drag the sliders, or run one of the
box's preset properties (`sunset`, `twilight`, `space`) to jump there.
*/
import afield.graphics.sky.SkyView

// Published as this box's `skyView` property, so the preset properties can reach it.
prop<SkyView>(skyView)
val view = SkyView(sunElevation = 30.0, altitude = 3.5, pitch = 10.0, exposure = 2.0)
skyView = view

val sky = moduleHere {
    depthTest = false
    depthWrite = false
    blend = false
}
val quad = fullscreenTriangle(sky)
sky += "quad" to quad
renderer += "atmospheric-sky" to sky

quad.viewport = {
    vec(window.width.toFloat(), window.height.toFloat(), view.altitude, Math.toRadians(view.sunElevation))
}
quad.view = {
    vec(Math.toRadians(view.sunAzimuth), Math.toRadians(view.pitch), view.exposure, Math.toRadians(view.fieldOfView))
}

controlGroup("Sky") {
    slider("Sun elevation (degrees)", min = -12.0, max = 90.0, initialValue = view.sunElevation) {
        view.sunElevation = it
    }
    slider("Sun azimuth (degrees)", min = -180.0, max = 180.0, initialValue = view.sunAzimuth) { view.sunAzimuth = it }
    slider("Altitude (log10 km)", min = -3.0, max = 4.5, initialValue = Math.log10(view.altitude)) {
        view.altitude = Math.pow(10.0, it)
    }
    slider("Camera pitch (degrees)", min = -90.0, max = 90.0, initialValue = view.pitch) { view.pitch = it }
    slider("Exposure", min = 0.1, max = 40.0, initialValue = view.exposure) { view.exposure = it }
}
displayOpen("Sky")
println("atmospheric sky: sun ${view.sunElevation}°, altitude ${view.altitude} km")
```

The fragment shader turns each pixel into a view ray from a camera `altitude` km above the ground,
and asks the include what light arrives along it:

```diffstatic {data-lang=glsl}
#version 450
#include "sky/atmosphere.glsl"

layout(location = 0) out vec4 color;

layout(push_constant) uniform pcs {
    vec4 viewport; // width, height, altitude (km), sun elevation (radians)
    vec4 view; // sun azimuth, camera pitch, exposure, vertical field of view (radians)
} pc;

void main() {
    Atmosphere a = earthAtmosphere();

    // A pinhole camera at the given altitude, looking along -z and pitched up by view.y.
    vec2 uv = (gl_FragCoord.xy - 0.5 * pc.viewport.xy) / pc.viewport.y;
    uv.y = -uv.y;
    float pitch = pc.view.y;
    vec3 forward = vec3(0.0, sin(pitch), -cos(pitch));
    vec3 right = vec3(1.0, 0.0, 0.0);
    vec3 up = cross(right, forward);
    vec3 rd = normalize(forward + (uv.x * right + uv.y * up) * 2.0 * tan(0.5 * pc.view.w));
    vec3 ro = vec3(0.0, a.planetRadius + pc.viewport.z, 0.0);

    float e = pc.viewport.w, az = pc.view.x;
    vec3 sun = vec3(cos(e) * sin(az), sin(e), -cos(e) * cos(az));

    vec3 L = skyRadiance(a, ro, rd, sun, vec3(20.0), 0.00465, 32, 8);

    // Exposure, then a soft shoulder so the sun's disc saturates instead of clipping hue.
    color = vec4(1.0 - exp(-L * pc.view.z), 1.0);
}
```

### Sunset, twilight and the planet from space

The box also has three small properties, `sunset`, `twilight` and `space`, that move its `SkyView`.
Pick one in the property switcher and run it; the sky changes on the next frame. The sliders stay
where they were. The box publishes its `SkyView` as its `skyView` property, so `fromContext` in
another property of the same box can find it.

Lower the sun and the light reaching you has crossed far more air. Blue is scattered out of it
first, so what is left is yellow and red, and the haze near the ground glows orange:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/atmospheric-sky-sunset.png" alt="A sunset from 3.5 km: the sun is a bright yellow glow on the horizon, the sky fades from grey-blue overhead to yellow, and the ground below is lit orange-brown" timeout="120" capture="native-window" native-wait-frames="30" max-width="1600" embed=true name="atmospheric-sky-sunset" macro-file="../../dev_docs/agents/transcripts/atmospheric_sky.yaml" capture-box="atmospheric_sky" run-box="atmospheric_sky" property="sunset"}
// Run this property to move the sky box (its `code`) to sunset.
import afield.graphics.sky.SkyView

skyView.set(SkyView(sunElevation = 2.0, altitude = 3.5, pitch = 5.0, exposure = 4.0))
println("sky preset: sunset")
```

With the sun four degrees below the horizon the ground is in the planet's shadow, but the upper air
is still lit: a band of orange along the horizon under a violet sky, at ten times the exposure.

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/atmospheric-sky-twilight.png" alt="Twilight: a black ground below a curved horizon, a thin band of orange and yellow along it, then pink and violet sky above" timeout="120" capture="native-window" native-wait-frames="30" max-width="1600" embed=true name="atmospheric-sky-twilight" macro-file="../../dev_docs/agents/transcripts/atmospheric_sky.yaml" capture-box="atmospheric_sky" run-box="atmospheric_sky" property="twilight"}
// Run this property to move the sky box (its `code`) to twilight.
import afield.graphics.sky.SkyView

skyView.set(SkyView(sunElevation = -4.0, altitude = 3.5, pitch = 5.0, exposure = 40.0))
println("sky preset: twilight")
```

From 20,000 km, looking straight down, rays that miss the shell see black space, rays that graze it
pick up a thin blue rim, and rays that meet the ground return its sunlit colour through the air. The
planet has no continents or clouds: what you see is a smooth sphere of ocean-dark ground under a
blue haze, fading into night where the sunlight has crossed a long path of air.

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/atmospheric-sky-space.png" alt="The planet from 20,000 km against black space: a smooth, featureless blue-grey sphere lit from the top, with a brighter blue rim at its edge and the lower part fading through purple into night" timeout="120" capture="native-window" native-wait-frames="30" max-width="1600" embed=true name="atmospheric-sky-space" macro-file="../../dev_docs/agents/transcripts/atmospheric_sky.yaml" capture-box="atmospheric_sky" run-box="atmospheric_sky" property="space"}
// Run this property to move the sky box (its `code`) to space.
import afield.graphics.sky.SkyView

skyView.set(SkyView(sunElevation = 20.0, altitude = 20000.0, pitch = -90.0, exposure = 0.4, fieldOfView = 40.0))
println("sky preset: space")
```

### What the include computes

Distances are in kilometres and the planet's centre is the origin. `earthAtmosphere()` returns an
`Atmosphere` struct with Earth's values; change any field before you call the functions below, for
an alien sky or a thicker haze:

| Field | Earth | Meaning |
| --- | --- | --- |
| `planetRadius`, `atmosphereRadius` | 6360, 6460 km | the ground and the top of the air |
| `rayleighScattering`, `rayleighHeight` | (5.8, 13.6, 33.1)×10⁻³ /km, 8 km | molecules: scatter blue most, thin out with height |
| `mieScattering`, `mieAbsorption`, `mieHeight`, `mieG` | 4.0×10⁻³, 4.4×10⁻³ /km, 1.2 km, 0.8 | haze: grey, low, scatters forward |
| `ozoneAbsorption`, `ozoneCenter`, `ozoneHalfWidth` | (0.65, 1.88, 0.085)×10⁻³ /km, 25 km, 15 km | absorbs orange, which keeps twilight blue-violet |
| `groundAlbedo` | (0.10, 0.12, 0.15) | how much light the ground reflects; dark and bluish, like ocean |

- `skyRadiance(a, ro, rd, sunDir, sunColor, sunAngularRadius, steps, lightSteps)`: everything a camera
  at `ro` sees along `rd`, meaning scattered light, the lit ground, the sun's disc and black space.
- `skyInScatter(...)`: the scattered light along one segment of a ray, and the transmittance across it.
- `skyTransmittanceToTop(a, p, dir, steps)`: the fraction of light that gets from `p` out of the
  atmosphere along `dir`; zero in the planet's shadow.
- `skyRayleighPhase(mu)`, `skyMiePhase(mu, g)`: how much light turns through an angle whose cosine
  is `mu`.

`steps` and `lightSteps` (32 and 8 in the box) trade speed for smoothness: the view ray is cut into
`steps` pieces, and from each a second ray toward the sun is cut into `lightSteps`.

On the CPU, `Atmosphere.radiance(Atmosphere.Params(), ro, rd, sunDir)` returns the value
`skyRadiance` would, which is useful for colouring a light by the sun's elevation.

### How it works

The method is single scattering, after Nishita and colleagues. At each sample along the view ray, air
scatters sunlight toward the camera in proportion to its density and the phase function, and that
light is dimmed twice: by the air between the sample and the sun (the second march), and by the air
between the sample and the camera. Rayleigh scattering by molecules goes as the inverse fourth power
of wavelength, which is why the sky is blue and the low sun red. Mie scattering by haze uses the
Cornette-Shanks phase function, which brightens the sky around the sun. Ozone only absorbs.

Light that scatters more than once is left out, so deep twilight comes out darker than a real one
and the sky close to the horizon slightly too dark.

The sky follows Maxime Heckel's walkthrough
["On rendering the sky, sunsets and planets"](https://blog.maximeheckel.com/posts/on-rendering-the-sky-sunsets-and-planets)
and these papers:

- Tomoyuki Nishita, Takao Sirai, Katsumi Tadamura, Eihachiro Nakamae, "Display of the Earth Taking
  into Account Atmospheric Scattering", SIGGRAPH 1993.
  [doi:10.1145/166117.166140](https://doi.org/10.1145/166117.166140)
- Sébastien Hillaire, "A Scalable and Production Ready Sky and Atmosphere Rendering Technique",
  Computer Graphics Forum (EGSR) 2020, for the Earth coefficients and the ozone profile.
  [Paper](https://sebh.github.io/publications/egsr2020.pdf)

Open the [starting point](agent_transcripts.md#atmospheric_sky) to try the sky and its presets.

## Exact triangle coverage { #exact-triangle-coverage }

A rasterizer that takes one sample per pixel asks "is the pixel centre inside the triangle?" and
nothing else. Edges come out as stairs, and a triangle smaller than a pixel that falls between
centres disappears. The alternative is to compute how much of each pixel the triangle actually
covers. For a triangle and a square pixel that has an exact closed form, and Field has it on the
CPU (`afield.graphics.render.TriangleCoverage`) and as a shader include,
`#include "coverage/triangle.glsl"`. The CPU version clips the triangle to the pixel with
`clipConvexToBox`, the same clipper RectSL uses for its exact rect coverage
(`afield.lang.rectsl.RectSLCoverage`), and sums the clipped polygon's area.

The CPU box draws eight triangles at 32 × 24 pixels, once point-sampled and once with exact
coverage, next to the same scene at 512 × 384:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/exact-coverage-cpu.png" capture="box" open-outputs="true" padding="20" wait="4" timeout="180" embed=true name="exact-coverage-cpu" macro-file="../../dev_docs/agents/transcripts/exact_triangle_coverage.yaml" capture-box="coverage_cpu" alt="Three panels. Point-sampled at 32 by 24: stair-stepped orange and green triangles, the thin blue sliver broken into two blocks, the four tiny triangles and the white needle missing. Exact coverage at 32 by 24: the same triangles with graded edge pixels, the sliver and needle as faint continuous bands and four grey dots for the tiny triangles. The 512 by 384 reference shows what they are."}
// dev_docs/agents/transcripts/exact_triangle_coverage.yaml, box "coverage on the CPU"
val point = TriangleSplat.render(scene, 32, 24, CoverageSampling.POINT)
val exact = TriangleSplat.render(scene, 32, 24, CoverageSampling.EXACT)
println("point-sampled: ${point.visible} of ${scene.size} triangles reach a pixel")
println("exact:         ${exact.visible} of ${scene.size} triangles reach a pixel")
```

Point sampling reaches 3 of the 8 triangles; exact coverage reaches all 8. Each of the four tiny
triangles covers 0.08 of a pixel and shows as a pixel at 8 % brightness, which is the right answer
at that resolution.

### A soft window, and culling

`windowCoverage(..., sigma, ...)` integrates a window rather than a hard triangle: 1 at the
triangle's incentre, falling to 0 at its edges as `(d / r)^sigma`, where `d` is the distance to the
nearest edge and `r` the inradius. `sigma = 0` is the hard triangle. The angle bisectors split the
triangle into three parts, each nearest one edge, so in each part the window depends on one
distance only. Green's theorem then turns the pixel integral into one closed-form term per side of
the part clipped to the pixel.

The integral over the whole triangle is `2A / ((sigma + 1)(sigma + 2))`, and no pixel can receive
more than that. `TriangleSplat.render` culls a triangle whose total, times its opacity, is under
half an 8-bit step (`TriangleSplat.cullThreshold`), before it touches any pixel. In the demo,
5,306 of 20,000 sub-pixel triangles at 128 × 128 and `sigma = 1` are culled this way.

### The same thing in a shader

Beneath a renderer, the GPU box is a fullscreen pass whose fragment shader cuts the window into
fat pixels. The left half calls `tcWindow` at each fat pixel's centre and the right half calls
`tcWindowCoverage` over the whole fat pixel. Fat pixel size and `sigma` are sliders:

```diffstatic {data-lang=glsl}
float cover = exact
? tcWindowCoverage(a, b, d, sigma, cell, cell + 1.0)
: tcWindow(a, b, d, sigma, cell + 0.5);
c = mix(c, C[i].rgb, clamp(cover * C[i].a, 0.0, 1.0));
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/exact-coverage-gpu.png" capture="native-window" native-wait-frames="30" timeout="180" max-width="1600" embed=true name="exact-coverage-gpu" hidden=true macro-file="../../dev_docs/agents/transcripts/exact_triangle_coverage.yaml" capture-box="coverage_gpu" alt="The native window split down the middle over a faint grid of fat pixels. Left: the eight triangles point-sampled, with stepped edges, two blue blocks for the sliver and nothing for the tiny triangles or the needle. Right: the same triangles with exact coverage, graded edges, a continuous blue sliver, four grey dots and a grey needle."}
// dev_docs/agents/transcripts/exact_triangle_coverage.yaml, box "coverage on the GPU"
```

`TriangleCoverageTest` checks the Kotlin against 256 × 256 supersampling of a unit pixel, over
about 250 partly covered pixels per `sigma`: the worst error is 3.4e-4 at `sigma = 0` (which is
the supersampler's own edge resolution) and at most 1.5e-5 for `sigma` 1, 2 and 4. Adding up every
pixel's integral recovers the closed-form total to 4e-13. Open the
[starting point](agent_transcripts.md#exact_triangle_coverage) to try it.

The window and its bisector split follow *ATS: Anti-Aliased Triangle Splatting with Exact
Per-Primitive Integrals* ([arXiv 2611.22512](https://arxiv.org/abs/2611.22512)). Field's code is
written from the method; none of the paper's code or figures is used. Gradients with respect to
the vertices, which the paper also derives, are not implemented here.

### Which one to use { #which-coverage-to-use }

Field computes pixel coverage in several places, and they answer different questions:

- **A triangle mesh, drawn deterministically on the CPU:** the [CPU rasterizer](three_output.md#what-the-cpu-rasterizer-is-for)
  behind `MeshRenderer.CPU` and the inline `TriMesh` card. It is a z-buffered scanline rasterizer
  that smooths edges by supersampling (2 × 2 samples per pixel by default), not by exact area.
- **The exact area of each pixel a triangle covers, or a soft triangle window:** this section,
  `TriangleCoverage` on the CPU and `coverage/triangle.glsl` in a shader.
- **The exact area of RectSL rects:** `RectSLCoverage`, the reference RectSL's soft raster is
  measured against. It shares `clipConvexToBox` with `TriangleCoverage`.
- **Gaussian splats:** `SplatRaster` (depth sort, then back to front over the whole image) or
  [`SplatTiles`](geometry_from_disk.md#splats-by-tile-and-what-a-tile-costs) (16 × 16 tiles,
  front to back, on the CPU or as a compute shader). Both project splats with `SplatRaster.project`.
- **A filled curved `FLine` on the GPU:** [Slug filled paths](slug_paths.md), analytic curve
  coverage evaluated in the fragment shader.
- **A list of FLines that changes every frame, drawn on the GPU in 3D:** `FLineLayers`
  ([A changing list of FLines](#fline-layers)), tessellated on the CPU once per distinct line, with
  analytically antialiased strokes in its "strokes, joined" box.
- **A filled or stroked `FLine` in a GPU buffer, as a mask or field a shader reads:**
  `BufferCanvas.fill(line, value, rule)` and `BufferCanvas.stroke(line, width, value)` write exact
  area coverage into the buffer, under non-zero or even-odd, however the outline overlaps itself
  ([An outline filled into a buffer](visualizers.md#an-outline-filled-into-a-buffer)).
- **The same coverage as numbers or spans on the CPU, with every stage editable:**
  `Gezira.rasterize(beziers, w, h, rule)` and the `Gezira.rasterizer` kernels in
  [Rasterising with stream kernels](#stream-kernels) (`afield.graphics.nile`), which
  `BufferCanvas.fill` and `stroke` run underneath. Gezira's original edge-sample pipeline is
  `Gezira.edgeSampleRasterizer`; it is exact only where one outline crosses a pixel
  ([Overlaps and fill rules](#overlaps-and-fill-rules)).

## Rasterising with stream kernels { #stream-kernels }

Dan Amelang's Nile language writes graphics as small kernels that each read one stream of typed
tokens and write another, and his Gezira library builds a whole 2D renderer out of them. The
rasteriser is five stages. DecomposeBeziers cuts each curve in two, and pushes both parts back
onto its own input, until every piece fits inside one pixel. Field's version cuts where the curve
crosses a pixel edge when it can, and in half otherwise, so a circle of radius 15 pixels becomes
124 pieces. Each piece becomes an edge sample: the
pixel it is in, how far it descends, and how much of that pixel lies to its right. The samples are
sorted by x and then by y, and CombineEdgeSamples walks each row, adding up each pixel's samples and
carrying the descent to the right, so the result is a stream of coverage spans.

`afield.graphics.nile` is a small Kotlin version of this. A `kernel` has an `each { }` block that
can `emit` downstream or `push` back onto its own queue, stages join with `then`, and `trace` runs a
pipeline and keeps every stream by stage name. `Gezira.edgeSampleRasterizer` is the five stages, so
a box can draw any of the streams over the pixel grid:

```diffstatic {data-lang=kotlin}
val t = Gezira.edgeSampleRasterizer.trace(Gezira.beziers(shape))
val pieces = t.get<Bezier>("DecomposeBeziers")
val samples = t.get<EdgeSample>("EdgeSamples")
val spans = t.get<Span>("CombineEdgeSamples")
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/gezira-streams.png" capture="box" open-outputs="true" padding="20" wait="4" timeout="180" embed=true name="gezira-streams" macro-file="../../dev_docs/agents/transcripts/nile_gezira_kernels.yaml" capture-box="gezira_streams" alt="Three panels over a 16 by 12 pixel grid. Pieces: a curved shape cut into short orange and blue pieces, each inside one pixel, with a cross at every cut. Edge samples: the outline with one short vertical bar per piece, orange where the edge descends and blue where it rises. Spans: the shape filled in white with graded edge pixels, yellow bars on the edge pixels and green bars across the interior runs."}
// dev_docs/agents/transcripts/nile_gezira_kernels.yaml, box "gezira streams"
```

Inside a pixel the piece is not replaced by its chord: the area to its right is integrated along
the curve itself, with three-point Gauss–Legendre, which is exact for a cubic. So the pipeline
gives exact coverage for curves as well as polygons. `GeziraTest` measures it against
`TriangleCoverage`, fanning each polygon into signed triangles: over 9,720 edge and interior pixels of 40 stars and triangles, the worst difference is
2e-13 and the mean 8e-15. Against the
same curves flattened to 2,048 chords each, the worst difference is 3.6e-6, which is what
the chords leave out.

Beside Skia's anti-aliased raster the two agree to within Skia's own approximation and its
8-bit storage:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/gezira-vs-skia.png" capture="box" open-outputs="true" padding="20" wait="4" timeout="180" embed=true name="gezira-vs-skia" macro-file="../../dev_docs/agents/transcripts/nile_gezira_kernels.yaml" capture-box="gezira_vs_skia" alt="Three panels at 48 by 40 pixels: a five-pointed star overlapping a circle, rasterised by the kernels, the same by Skia, and their difference magnified ten times, which is a red outline along the edges, brightest on the edges facing down and to the right."}
// dev_docs/agents/transcripts/nile_gezira_kernels.yaml, box "beside skia"
```

On a five-pointed star the kernels and Skia differ by at most 0.10 and on average 0.009, and
Skia differs from the exact `TriangleCoverage` answer by the same 0.10: the difference is Skia's.
On a circle the largest difference is 0.19 at one edge pixel, the mean 0.008.

### Overlaps and fill rules

Gezira's five stages are exact only while one outline crosses each pixel. CombineEdgeSamples adds
up signed edge areas, so in a pixel that two outlines cross (two shapes, or two parts of one outline
that crosses itself) it adds both partial coverages and counts their overlap twice. Against a
64 × 64 non-zero supersample of a star overlapping a circle, the edge samples are up to 0.31 too
high, in the few pixels both outlines cross; the mean over all 560 covered pixels is 0.003. A sum of areas also
has no way to say which overlaps are holes, so there is no even-odd rule.

`Gezira.rasterizer` is a different pipeline of four stages that does both. FlattenBeziers cuts each curve
in half, pushing both halves back, until it lies within 1/10,000 of a pixel of its chord.
RowEdges cuts the lines at every pixel row, the pieces are sorted by row, and WindingSpans resolves
one row at a time: it cuts the row into bands at every line end and every place two lines cross, so
no two lines cross inside a band, then walks each band left to right counting the winding number.
Wherever the fill rule says the region between two neighbouring lines is inside, it adds that
trapezoid's exact area to each pixel column it covers:

```diffstatic {data-lang=kotlin}
val nonZero = Gezira.rasterize(shape, 56, 40, FillRule.NON_ZERO)
val evenOdd = Gezira.rasterize(shape, 56, 40, FillRule.EVEN_ODD)
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/gezira-fill-rules.png" capture="box" open-outputs="true" padding="20" wait="4" timeout="180" embed=true name="gezira-fill-rules" macro-file="../../dev_docs/agents/transcripts/nile_gezira_kernels.yaml" capture-box="gezira_fill_rules" alt="Three panels at 56 by 40 pixels. Non-zero: a pentagram filled solid and two overlapping circles filled as one shape. Even-odd: the same with the pentagram's centre pentagon and the lens where the circles overlap left empty. Edge samples, error times ten: red dots only at the pixels where two edges cross, at the star's inner corners and where the circles meet."}
// dev_docs/agents/transcripts/nile_gezira_kernels.yaml, box "fill rules"
```

For polygons this is exact whatever the overlap. `GeziraWindingTest` builds exact answers from
`TriangleCoverage` for twelve pairs of overlapping convex polygons (the union is `A + B − A∩B`, the
even-odd answer `A + B − 2·A∩B`, with the intersection clipped exactly) and for a square with a
square hole wound each way. Under both rules the largest difference over 5,727 pixels is
2e-13; the edge samples are up to 0.36 off the same unions. Curves are off by at most the flattening:
against the edge samples on ten circles, where those are exact, the largest difference is 6e-5 over 4,349 pixels. On a
self-crossing pentagram and on overlapping curves, against a 64 × 64 supersample under each rule,
the largest difference is 0.0025, which is the supersample's own resolution, and the mean 1e-4.
Skia is up to 0.16 off the same supersample on the pentagram.

The edge samples keep their place as Gezira's design, and the streams above are theirs.
`BufferCanvas.fill` and `stroke`, and `Canvas.draw` below, use the winding rasteriser.

The rule is one type across Field, `FLineFillRule`; Gezira's `FillRule` and typography's
`TextFillRule` are other names for it. An FLine carries its own as the `fillRule` attribute, non-zero
unless set, and every filler reads it: Field's SVG and Skia line renderers, Gezira, `contains2D`,
Java2D shapes (and so the boolean operations), `BufferCanvas.fill`, and `FLine.tessellate`, which
the Vulkan and three.js fills are made of, and the paint areas of `PaintCanvas` (`work`, `stipple`,
`glaze`, `hatch`, `erase`; [Overlapping regions and the fill rule](paint_canvas.md#overlapping-regions-and-the-fill-rule)).
Paint and `tessellate` differ only when no rule is set: they then fill even-odd, as they always did. The triangulator only knows nesting, so `tessellate` first
resolves a line with a rule set into contours that do not overlap. Manifold's `FillRule` adds
`POSITIVE` and `NEGATIVE`, which only a solid boolean needs; `Section.ofFLines(lines, rule = line.fillRule)`
takes Field's. Text contours rely on the non-zero rule for their counters
([The winding convention](typography_examples.md#the-winding-convention-and-the-control-arm)), and
[2D sections and offsets](manifold.md#2d-sections-and-offsets) and [An outline filled into a buffer](visualizers.md#an-outline-filled-into-a-buffer)
show the rule in Manifold and in a GPU buffer.

```diffstatic {data-lang=kotlin}
star.filled = true
star.fillRule = FillRule.EVEN_ODD
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/fline-fill-rule.png" capture="box" open-outputs="true" padding="20" wait="4" timeout="180" embed=true name="fline-fill-rule" macro-file="../../dev_docs/agents/transcripts/fline_fill_rule.yaml" capture-box="ffr_every_renderer" alt="A pentagram and two nested squares drawn twice side by side, non-zero on the left and even-odd on the right, three ways: by Field's line renderer, by Gezira, and as the outlines of the triangles the Vulkan fill uses. On the left every way fills the star's centre and the inner square; on the right every way leaves both empty."}
// dev_docs/agents/transcripts/fline_fill_rule.yaml, box "one fill rule, every renderer"
```

`FillRuleConsumersTest` fills the nested squares and two overlapping squares under both rules
through each of these and checks the contested region against Gezira's coverage;
`PaintFillRuleTest` holds the paint areas to the same coverage.

A new stage is one more kernel. Gezira's TransformBeziers, a rotation here, goes in front of the
rasteriser with `then`:

```diffstatic {data-lang=kotlin}
val t = (rotate(20.0, 8.0, 8.0) then Gezira.rasterizer).trace(Gezira.beziers(square))
```

### Stroking

`GeziraStroke.strokeBezierPath(width)` is Gezira's StrokeBezierPath: it offsets each segment to
both sides, and a segment whose offset strays more than 0.01 pixels from the true offset curve is
cut in half and both halves pushed back, the same recursion DecomposeBeziers uses. Its output is an
outline that overlaps itself on the inside of every bend, which the non-zero rule covers once:

```diffstatic {data-lang=kotlin}
val t = (GeziraStroke.strokeBezierPath(2.0) then Gezira.rasterizer).trace(wave)
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/gezira-stroke.png" capture="box" open-outputs="true" padding="20" wait="4" timeout="180" embed=true name="gezira-stroke" macro-file="../../dev_docs/agents/transcripts/nile_gezira_kernels.yaml" capture-box="gezira_stroke" alt="A wave two pixels wide over a 48 by 24 pixel grid, its pixels white in the middle and grey at the edges. The stroke outline is drawn over it in alternating orange and blue pieces, short where the wave bends and long where it is straight, with a straight cap across each end."}
// dev_docs/agents/transcripts/nile_gezira_kernels.yaml, box "stroke kernel"
```

Joins are bevels and caps are butt. A stroked straight line is an exact rectangle (to 5e-14). A
circle stroked 2.5 pixels wide matches the exact ring to 0.0043, and the open wave matches a
32 × 32 supersample of the true stroke to 0.0031, mean 0.0005. Skia's stroke of the same circle is
up to 0.20 off the ring, and of the wave 0.039 on average.

### Texture and compositing

The paint end of the pipeline is two more kernels. `GeziraComposite.texture { x, y -> colour }`
turns each span into fragments, the colour at the pixel centre scaled by the span's coverage, and
`compositeOver(canvas, blend)` blends each fragment into a `Canvas` and emits the result, so the
composited pixels are a stream too. `Canvas.draw` runs all of it:

```diffstatic {data-lang=kotlin}
canvas.draw(Gezira.beziers(star), GeziraComposite.texture(gradient))
canvas.draw(Gezira.circle(40.0, 28.0, 13.0), GeziraComposite.color(Rgba.of(0.1, 0.5, 1.0, 0.55)))
canvas.draw(ring, GeziraComposite.color(Rgba.of(0.3, 0.9, 0.5, 0.9)), GeziraComposite.MULTIPLY)
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/gezira-composite.png" capture="box" open-outputs="true" padding="20" wait="4" timeout="180" embed=true name="gezira-composite" macro-file="../../dev_docs/agents/transcripts/nile_gezira_kernels.yaml" capture-box="gezira_composite" alt="A 64 by 48 pixel canvas: a star shading from orange at the top left to pink at the bottom, a translucent blue disc over its right side turning the star purple where they overlap, and a green ring over its left side that darkens the star to olive and teal where they meet."}
// dev_docs/agents/transcripts/nile_gezira_kernels.yaml, box "texture and composite"
```

Two translucent shapes composited with `OVER` agree with Skia's source-over to 0.0053 per channel
on average (largest 0.076, at edge pixels, where the coverage differs as above).

### WindingSpans on the GPU { #gezira-gpu }

`GeziraGpu` runs the winding rasteriser's last stage as a compute shader. FlattenBeziers, RowEdges
and the sort stay on the CPU as the same kernels; `GeziraGpu.pack` lays out their row edges, each
relative to its row and to the row's leftmost pixel, so float32 keeps its digits for the shape and
not for the image. On the GPU each pixel row is one workgroup of 32 invocations. They find the row's
band boundaries (every edge end and every place two edges cross) and sort them; then each takes a
run of bands, walks each band's edges left to right counting the winding number, and adds the area
of every inside trapezoid to the columns it covers, exactly as WindingSpans does.

A box beneath a renderer gets the buffers and the shader from a `GpuProbe`, which also says when
the image has been written:

```diffstatic {data-lang=kotlin}
val probe = GpuProbe(renderer, "gezira-gpu-demo")
val stage = GeziraGpu.stage(probe)
val jobs = FillRule.entries.map { GeziraGpu.dispatch(probe, stage, shape, W, H, it, it.name) }
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/gezira-gpu.png" capture="box" open-outputs="true" padding="20" wait="6" timeout="240" embed=true name="gezira-gpu" macro-file="../../dev_docs/agents/transcripts/gezira_gpu_winding.yaml" capture-box="ggw_raster" alt="Six panels in two rows and three columns, each 120 by 48 pixels: a pentagram, two overlapping circles and a square with a square hole. The top row is the non-zero rule, all three shapes solid; the bottom row is even-odd, with the pentagram's centre, the circles' lens and the square's hole empty. The columns are the GPU, the CPU, and their difference magnified 100,000 times, a faint red outline brightest on the square's vertical edges."}
// dev_docs/agents/transcripts/gezira_gpu_winding.yaml, box "gezira on the gpu"
```

The rows are the two fill rules; the columns are the GPU, the CPU and their difference magnified
100,000 times. The difference is float32 against the CPU's doubles. The probe `four.gezira-gpu.probe` runs both
on eighteen images (stars, a pentagram, circles, overlapping curves, a square with a hole wound
each way, a word of glyphs, under each rule): the largest difference over 47,232 pixels is 1.5e-6
and the mean 1.4e-8. On fields of 64 stars and circles it is 5e-6 at 128 × 128, rising with the
image to 3.9e-5 at 1024 × 1024, where x is stored to fewer digits.

This is a study of one stage checked against its CPU kernel, not a renderer to draw with: for
filled paths on the GPU use [Slug](slug_paths.md), which shades coverage per fragment.

It is not yet faster. On an Apple GPU the shader takes 29 to 55 ms on those fields, from 128 × 128 to
1024 × 1024, where the whole CPU rasteriser takes 31 to 65 ms, and the CPU's share of the GPU path
(flattening, cutting and laying out) adds 14 to 30 ms. The flattening, to 1/10,000 of a pixel, puts
a few hundred edges in each row of a small circle, and each band still visits every edge in its row.
[The tiger on the GPU](#gezira-gpu-tiger) below puts the whole pipeline there.

### A line of text

Glyph outlines are quadratic Béziers. (The SVG tiger below is cubics and straight lines; the kernels
take both.) `Gezira.glyphs` sets a string with Java's fonts and keeps the quadratics:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/gezira-text.png" capture="box" open-outputs="true" padding="20" wait="4" timeout="180" embed=true name="gezira-text" macro-file="../../dev_docs/agents/transcripts/nile_gezira_kernels.yaml" capture-box="gezira_text" alt="Two panels each showing the words Pixels on a screen in a serif face, white on black, the first rasterised by the kernels and the second by Skia; at this size they look the same."}
// dev_docs/agents/transcripts/nile_gezira_kernels.yaml, box "text beside skia"
```

"Pixels on a screen" at 40 pixels is 426 segments, 309 of them quadratic. DecomposeBeziers cuts it
into 2,220 pieces and the whole pipeline takes about 7 ms on the CPU. Against a 32 × 32 supersample
the kernels' coverage is off by 0.0016 on average (largest 0.017); Skia's is off by 0.032 on average
and it draws 0.7 % less ink in total.

### The SVG tiger

`GeziraFLine.render` draws Field's own FLines with the kernels above, painted by the attributes
every Field renderer reads: `color` (its alpha is the opacity), `filled`, `stroked` and
`thickness`, and the `fillRule` above. Each line is filled with the winding rasteriser under its
rule, then stroked with `StrokeBezierPath`, then composited. Field's own line renderer, under it
here, leaves the same hole in the frame:

```diffstatic {data-lang=kotlin}
frame.filled = true
frame.fillRule = FillRule.EVEN_ODD
ring.thickness = 6.0
val r = GeziraFLine.render([disc, ring, frame, wave], 220, 130)
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/gezira-fline-paint.png" capture="box" open-outputs="true" padding="20" trim="true" wait="4" timeout="180" embed=true name="gezira-fline-paint" macro-file="../../dev_docs/agents/transcripts/nile_gezira_svg.yaml" capture-box="gezira_fline_paint" alt="Four FLines drawn twice. Above, by the Gezira kernels on white: an orange disc with a dark brown ring, a translucent blue square frame with a square hole, and a crimson wave across the bottom. Below, larger, by Field's line renderer on black: the same, the blue frame's hole left empty too."}
// dev_docs/agents/transcripts/nile_gezira_svg.yaml, box "flines through gezira"
```

`GeziraSvg.parse` reads an SVG document into such FLines, in the document's units. It reads path
data with every command (arcs become one cubic per quarter turn), rectangles, circles, ellipses,
lines and polygons, and nested groups, whose `transform`s compose and whose `fill`, `stroke`,
`stroke-width`, `fill-rule` and opacities are inherited, from attributes or `style`. An element
with a fill and a stroke becomes two FLines, the fill first. `GeziraSvg.render` fits the document
to a canvas and hands its FLines to `GeziraFLine.render`; `GeziraSvg.skia` hands the same text to
Skia's own SVG renderer, for comparison:

```diffstatic {data-lang=kotlin}
val doc = GeziraSvg.parse(GeziraSvg.tiger())
val r = GeziraSvg.render(doc, 300, 300)
val skia = GeziraSvg.skia(GeziraSvg.tiger(), 300, 300)
val diff = GeziraSvg.difference(r.canvas.rgba, skia, 10.0)
```

The Ghostscript tiger by the kernels, by Skia, and the difference between them times ten, white
where they agree. The readout over it counts the elements and segments read, the Béziers into the
rasteriser, the lines they flatten to and the spans out, and times each stage:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/gezira-svg-tiger.png" capture="box" open-outputs="true" padding="20" trim="true" wait="6" timeout="240" embed=true name="gezira-svg-tiger" macro-file="../../dev_docs/agents/transcripts/nile_gezira_svg.yaml" capture-box="gezira_svg_tiger" alt="Three 300 pixel tiger heads side by side, orange and black stripes, green eyes and an open pink mouth: the first rasterised by the Gezira kernels, the second by Skia, which look the same; the third is almost all white, with faint coloured outlines along edges and darker lines along the whiskers, where the two renderers differ most."}
// dev_docs/agents/transcripts/nile_gezira_svg.yaml, box "tiger beside skia"
```

The two agree away from edges and differ most on the whiskers, strokes thinner than a pixel.
`StrokeBezierPath` joins corners with a bevel, where SVG's default is a mitre.
Gradients, `use`, clipping, masks and text are not read (`SvgDocument.skipped` counts what was
passed over), and a group's `opacity` multiplies into each shape rather than compositing the group
as one layer. The tiger is Ghostscript's `tiger.eps`, AGPL, as converted on
[Wikimedia Commons](https://commons.wikimedia.org/wiki/File:Ghostscript_Tiger.svg); the
[SVG starting point](agent_transcripts.md#nile_gezira_svg) replays these boxes.

### The tiger on the GPU { #gezira-gpu-tiger }

`GeziraGpuScene` draws a whole document on the GPU, every frame, from the same FLines
`GeziraFLine.render` takes. The FLines go up once, with each stroke outlined by `StrokeBezierPath`
on the CPU at load, and each frame five compute stages run with nothing done on the CPU:

1. *count*: each curve, through the frame's transform, gets the number of pieces Wang's bound says
   keep it within 0.02 pixels of its chords;
2. *scan*: a prefix sum turns the counts into where each curve's segments go;
3. *emit*: each curve writes its segments, so they stay in paint order;
4. *bin*: each band of 16 rows keeps the segments that reach it, in order, and marks where each
   path's run of them starts;
5. *resolve*: each pixel row takes the runs that reach it in paint order, resolves each one exactly
   as WindingSpans does under the path's fill rule, and composites the path's colour over the row.

The transform is six numbers, so turning or zooming the tiger costs the CPU nothing:

```diffstatic {data-lang=kotlin}
val scene = GeziraGpuScene.of(probe, doc.lines, N, N, fit)
loop {
    scene.transform = about * fit
    frame()
}
```

One frame read back at 300 × 300, beside the CPU's `GeziraSvg.render` and the difference times ten,
with the readout of what was measured:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/gezira-gpu-tiger.png" capture="box" open-outputs="true" padding="20" trim="true" wait="10" timeout="300" embed=true name="gezira-gpu-tiger" macro-file="../../dev_docs/agents/transcripts/gezira_gpu_tiger.yaml" capture-box="ggt_compare" alt="Three 300 pixel tiger heads side by side: the first drawn on the GPU, the second by the CPU kernels, which look the same; the third almost all white, with faint outlines along the whiskers and edges. Below, a readout of the paths and curves, the largest and mean difference per channel, the frame time with both GPU scenes drawing, and the CPU's time."}
// dev_docs/agents/transcripts/gezira_gpu_tiger.yaml, box "gpu beside cpu"
```

The GPU and the CPU differ by the flattening: the CPU halves curves to 1/10,000 of a pixel, the GPU
cuts each into Wang's count of equal pieces at 0.02. `four.gezira-gpu-tiger.probe` measures both
against each other and against Skia, and times them:

| size | largest / mean difference from the CPU | frame, wall | pipeline on the GPU | resolve stage | CPU `GeziraSvg.render` |
| --- | --- | --- | --- | --- | --- |
| 450 × 450 | 0.021 / 1.5e-4 | 15.8 ms | 10.2 ms | 9.2 ms | 1,029 ms |
| 900 × 900 | 0.025 / 8.2e-5 | 16.0 ms | 11.2 ms | 9.9 ms | 769 ms |
| 1800 × 1800 | 0.032 / 5.0e-5 | 18.4 ms | 17.8 ms | 16.0 ms | 1,211 ms |

An empty frame in the same window takes 8.3 ms. The pipeline's own time is the difference between
frames that run it five times and frames that run it once, and each stage's the same way with only
that stage repeated; the renderer's own GPU timestamps come back unusable on this driver. Against
Skia the GPU and the CPU differ by the same 2.1e-3 on average at 900 × 900. Almost all of the time
is the resolve stage; bin is under 2 ms and the other three under 0.3 ms between them.

What sets the resolve stage's speed is its shared memory, because that decides how many rows a GPU
core works on at once. `rowEdges`, the most edges one path may put in one pixel row, sizes it:

```diffstatic {data-lang=kotlin}
val scene = GeziraGpuScene(probe, GeziraGpuScene.paths(doc.lines), N, N, fit, rowEdges = 256)
```

At 900 × 900 the pipeline takes 16.8 ms at 512, 13.1 ms at 320 and 11.3 ms at 256, the default,
with the same picture. A row that one path crowds past `rowEdges` is not lost: the fast pass leaves it,
and a second pass at 512 redraws just that row, so a small or busy drawing costs the old speed only
in its crowded rows (`wideRows()` counts them; the tiger has none at 150 × 150, where its busiest
row has 242 edges).
Under MoltenVK (`AFIELD_VULKAN_DRIVER=moltenvk`) the same frame takes 10.8 ms wall.

??? aside "Agents: how these were measured"
    Every number in this section is printed by `four.gezira-gpu-tiger.probe`
    (`GeziraGpuTigerProbe`); the runs, the per-stage tables before and after, and what was tried
    and did not help are in `dev_docs/GEZIRA_GPU_TIMING.md`.

The [GPU tiger starting point](agent_transcripts.md#gezira_gpu_tiger) opens the live version: a box
turns and zooms the tiger in the native window while another draws the frame above.

Open the [starting point](agent_transcripts.md#nile_gezira_kernels) to edit the kernels. The
method is from *[Pixels on a screen](https://whitebeard.blog/posts/pixels-on-a-screen/)*, a post
on umgeni, a compiler for Nile that renders the SVG tiger from Gezira kernels; Field's kernels are
written from that description. Round joins and caps, Gezira's other blend modes and image
textures are not implemented here; on the GPU, strokes are outlined on the CPU once at load.

## A changing list of FLines { #fline-layers }

The tiger's FLines go up once and stay there. What if your drawing changes every frame? Give
[`FLineLayers`](reference/graphics.md#flinelayers-kt-flinelayers) a fresh list of FLines and it draws
them on the renderer as three layers: strokes, fills and points. A [spatial rules](spatial_rules.md)
world is one way to make that list. Each layer is one draw call whose vertex shader reads its
vertices straight out of a buffer, so the number of draws stays at three however many lines there are.

The [FLine layers starting point](agent_transcripts.md#fline_gpu_layers) has a parent box that owns
the layers, one draw box for each layer, and a spatial rules world as the scene. The parent makes
the `FLineLayers` and the `Camera` the draw boxes share, publishes both to the boxes beneath it, and
calls [`upload()`](reference/graphics.md#flinelayers-kt--flinelayers--upload) once a frame:

```diffstatic {data-lang=kotlin}
prop<FLineLayers>(flineLayers)
prop<Camera>(flineCamera)

// `once`: the draw boxes hold these buffers' addresses, so re-running this box keeps them.
once.flineLayers { FLineLayers(renderer, samplesPerCubic = 16) }

once.flineCamera {
    Camera(renderer).apply {
        at = vec(300, 180, -260)
        target = vec(300, 180, 0)
        up = vec(0, -1, 0)
    }
}

var frame = 0
loop {
    flineLayers.upload()

    frame++
    if (frame % 30 == 0) markdown("upload", "`${flineLayers.stats}`")
}
```

A box beneath the parent can draw by changing `flineLayers.lines`. Here the scene box replaces
the list with what its world drew this frame:

```diffstatic {data-lang=kotlin}
loop {
    flineLayers.lines.clear()
    flineLayers.lines += world.step(AnimationClock.nowSeconds())
}.end { world.close() }
```

Seeds drift, nearby seeds bond, and triangles of bonds fill in, drawn by the three layers in the
native window:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/fline-layers-spatial.png" alt="Pale blue translucent triangles joined edge to edge across a black window, a web of thin white bond lines over them with a small white dot at each seed, and a few bonds and lone seeds at the edges with no triangle; one triangle near the centre is still dark, just starting to fade in" timeout="240" capture="native-window" native-wait-frames="120" trim-native=true max-width="1600" embed=true name="fline-layers-spatial" macro-file="../../dev_docs/agents/transcripts/fline_gpu_layers.yaml" capture-box="flg_renderer"}
// dev_docs/agents/transcripts/fline_gpu_layers.yaml: the starting point, as it opens
```

### What an upload costs

Spatial rules make every line a new `FLine` object every frame, so `upload` does not ask whether a
line is the same object as last frame. It asks whether it has the same content:

1. Each line gets a content key, a 64-bit hash of its points, its node kinds and its drawing
   attributes (`color`, `thickness`, `filled`, `stroked`, `pointed`, `pointSize`, `fillRule`,
   `fillHint`, and per-node `color` and `pointSize`).
2. A key seen this frame or the frame before reuses its vertices. Only new content is flattened
   and tessellated.
3. The buffers are per swapchain image, and each remembers which key it holds at which place. A
   line that is already in this image's buffer, at the same place, is not copied again.

A scene that stays the same writes nothing, even when it rebuilds every line each frame.
Change a line near the end of the list and only the end is rewritten; a change near the front
moves every line after it and rewrites them, though without tessellating them again. `flineLayers.stats`
says what the last upload did: how many lines it packed, how many bytes it wrote and skipped, and
how long the hashing, packing and writing took. The parent above prints it in its `upload` output.

### The vertex layout

All three layers use one 32-byte vertex, which every shader in the starting point declares:

```diffstatic {data-lang=glsl}
struct FLineVertex {
    vec4 position; // xyz: world position; w: what each layer needs, below
    vec4 color;    // straight-alpha RGBA, 0..1
};
```

| layer | what the vertices are | `position.w` | drawn as |
| --- | --- | --- | --- |
| strokes | each stroked line flattened into runs of points | `thickness` in pixels, negative on the first point of a run | six vertices per segment |
| fills | fans: a centre, then a ring | how many vertices back the fan's centre is; 0 at a centre | three vertices per stored vertex |
| points | one per node of each `pointed` line (not `close`) | the dot's radius in pixels, `pointSize * 3` | six vertices per dot |

The breaks between runs, and between fans, are in the vertex data rather than in an index buffer.
A stroke segment that would join the last point of one run to the first point of the next is
dropped by the vertex shader, which sees the negative `w`. A fill triangle is
`(v[k - w], v[k], v[k + 1])`, and there is none where `v[k]` or `v[k + 1]` is a centre.

### Fills: how much tessellation

A filled line's `fillHint` says how much tessellating it needs:

| `fillHint` | for | what it does |
| --- | --- | --- |
| `FillHint.HOLES` (the default) | anything, including rings inside rings | the full tessellator, under the line's `fillRule` |
| `FillHint.NO_HOLES` | several shapes in one line, none inside another | each subpath triangulated on its own |
| `FillHint.STAR` | dots, convex polygons, most blobs | one fan about each subpath's centroid, with no tessellator at all |

A tessellated triangle is stored as a three-vertex fan, so all three kinds share the fill layer and
its one draw. The scene above fills its bond triangles as fans:

```diffstatic {data-lang=kotlin}
whileLive { draw(spatialFill(triangle, skin, opacity = min(1.0, age / 0.5)).apply { fillHint = FillHint.STAR }) }
```

A subpath given `STAR` that is not star-shaped about its centroid draws folded-over triangles.
Fill colour is the line's colour; per-node colours reach strokes and points but not fills.

### Three ways to stroke

The starting point has three stroke boxes beneath the parent. All three register their module under
the same name, `"fline strokes"`, so launching one replaces whichever was drawing:

- **strokes**, which is launched when the starting point opens, draws each segment as a rectangle
  `thickness` pixels wide and cuts a capsule out of it in the fragment shader. It is the cheapest
  wide stroke, but a translucent line darkens wherever its segments overlap: at every join, and
  along a tightly sampled curve.
- **strokes, joined** draws the same rectangles, and its fragment shader treats each run as one
  shape. Each pixel measures its distance to its own segment and to the `NEIGHBOURS` segments
  either side, and only the nearest one draws it, at the coverage the run's outline gives. The
  edge is antialiased from the whole run's outline, and every pixel of a run is blended once.
- **stroke lines** draws hardware lines, two vertices per segment, one pixel wide whatever
  `thickness` says (Apple's Vulkan drivers have no wide lines).

Six translucent strokes, 6 to 56 pixels thick, drawn by **strokes**: each join shows as a brighter
disc, and the folds at the right as a brighter wedge.

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/fline-layers-strokes.png" alt="Six gold translucent strokes against black, each a gentle wave ending in a sharp zigzag at the right, growing from a hairline at the top to a very thick stroke at the bottom; along every stroke a brighter disc marks each join between segments, and the zigzags at the right have a brighter wedge where the stroke folds back over itself" timeout="240" capture="native-window" native-wait-frames="60" trim-native=true max-width="1600" embed=true name="fline-layers-strokes" macro-file="../../dev_docs/agents/transcripts/docs_capture/fline_gpu_layers_strokes.yaml" capture-box="flg_renderer"}
// dev_docs/agents/transcripts/docs_capture/fline_gpu_layers_strokes.yaml: "strokes"
```

Launch **strokes, joined** over the first box to draw the same lines without the brighter joins:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/fline-layers-strokes-joined.png" alt="The same six gold waves with their zigzags, now an even tone from end to end: no brighter discs at the joins and no brighter wedge where the zigzags fold back, with smooth round ends" timeout="240" capture="native-window" native-wait-frames="60" trim-native=true max-width="1600" embed=true name="fline-layers-strokes-joined" macro-file="../../dev_docs/agents/transcripts/docs_capture/fline_gpu_layers_strokes.yaml" capture-box="flg_renderer" run-box="flg_strokes_joined" execution="launch"}
// dev_docs/agents/transcripts/docs_capture/fline_gpu_layers_strokes.yaml: then "strokes, joined"
```

**strokes, joined** pays for that in its fragment shader: up to `2 × NEIGHBOURS + 1` segment
distances for each pixel a stroke covers. A run that comes back on itself further along than
`NEIGHBOURS` segments still overlaps there. Raise `NEIGHBOURS` in its fragment shader if your lines
do that.

### What the layers do not do

- **Paint order between layers.** Within a layer, a later line draws over an earlier one. Across
  layers it does not: every fill is drawn in the fill box's draw, so a later line's fill cannot
  cover an earlier line's stroke, as it would in SVG, Skia or the tiger.
- **Antialiased fill edges.** Fills are plain triangles, so their edges are as smooth as the
  window's multisampling makes them.
- **Exact coverage.** For a fixed document drawn exactly under any fill rule, use the
  [GPU tiger's](#gezira-gpu-tiger) `GeziraGpuScene`; for one exact filled path,
  [Slug](slug_paths.md).

## Cluster level of detail { #cluster-lod }

A dense mesh seen from far away spends most of its triangles on detail smaller than a pixel.
Nanite, the geometry system Karis, Stubbe and Wihlidal described at SIGGRAPH 2021
([talk video](https://www.youtube.com/watch?v=uvHhrPY8bwY)), picks a level of detail per cluster of
128 triangles rather than per object, so the near side of a mesh can be dense while the far side is
coarse. `afield.geometry.mesh.ClusterLod` builds the same structure and picks the clusters to draw.

Below, 1,024 rocks of a million triangles each, a billion triangles in all, drawn by task and mesh
shaders while the camera flies low over them. The clusters form a directed acyclic graph (DAG),
with each level a coarser version of the mesh. Colour shows which level each patch is drawn from:
red is level 0, the original mesh; orange, yellow, green, cyan and blue are each a level coarser, so the colours run from warm on the nearest rocks to cool on the farthest. The counters in
the corner are read back from the GPU every frame:

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-profile="linux-nvidia" capture-box="lod_field" transcript="dev_docs/agents/transcripts/docs_capture/nanite_cluster_lod_field_video.yaml" video="assets/afield_four_graphics/cluster-lod-field.mp4" video-width="960" video-crf="33" duration="16" wait="2" timeout="900" embed=true hidden=true name="cluster-lod-field" alt="A camera flying low over a field of lumpy rocks that stretches to the horizon, the nearest rocks red and orange with fine surface detail, farther ones yellow and green, the most distant cyan and blue. Counters in the top-left corner read about a billion source triangles, a few million triangles drawn, and a frame rate of several hundred frames a second."}
// dev_docs/agents/transcripts/nanite_cluster_lod_field.yaml, box "billion-triangle rock field"
```

**A billion source triangles, drawn as 15 million at 409 frames a second.** The cut is 16 times
faster than drawing every visible rock at full detail, and 22 times faster than drawing all 1.03
billion triangles, which runs at 19 frames a second. Measured on an RTX 4090 at 1440 × 810 pixels
with vsync off, the camera still and low over the field:

| | triangles drawn | frame time | frames a second |
| --- | --- | --- | --- |
| cluster cut, 1 pixel | 15.0 million | 2.44 ms | 409 |
| cluster cut, 4 pixels | 3.3 million | 2.13 ms | 470 |
| brute force: every visible rock at full detail | 704 million | 39.2 ms | 25.5 |
| brute force: all 1,024 rocks at full detail | 1.03 billion | 52.9 ms | 18.9 |

[A billion triangles](#cluster-lod-billion) below shows how the field is built and how to switch
to brute force yourself.

`ClusterLod.build(positions, indices)` cuts the mesh into clusters, groups neighbouring clusters
four at a time, simplifies each group to half its triangles, and cuts the result into clusters
again, repeating until one group is left. Simplification and clustering are meshoptimizer's
(`meshopt_simplify`, `meshopt_buildMeshlets`), through LWJGL.

### Why the borders are locked

Two neighbouring pieces simplified on their own each move their shared edge in their own way, and
the edge no longer matches: a crack opens between them. Below, a strip of a torus cut into two
halves, each simplified to a quarter of its triangles. On the left the halves were simplified
freely; on the right with their borders locked (`meshopt_SimplifyLockBorder`), so the seam keeps
every vertex it started with:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/cluster-lod-seams.png" capture="box" open-outputs="true" wait="2" timeout="180" embed=true name="cluster-lod-seams" requires="meshoptimizer" macro-file="../../dev_docs/agents/transcripts/nanite_cluster_lod.yaml" capture-box="lod_crack" alt="Two unrolled wireframes of a torus strip, orange half above the seam and blue half below. Left, simplified separately: the long triangles of the two halves meet the seam at different vertices. Right, with locked borders: both halves keep the dense row of seam vertices and meet exactly."}
// dev_docs/agents/transcripts/nanite_cluster_lod.yaml, box "locked borders"
val lockL = ClusterLod.simplify(pos, left, target, lockBorder = true).first
```

Locking would freeze the mesh if the borders stayed in the same place. They do not: at the next
level the groups are formed from different clusters, so last level's locked border is this level's
interior and gets simplified then.

### The DAG and the cut

Every cluster carries two errors: `selfError`, the error of the simplification that made it (zero
for the original clusters), and `parentError`, the error of the simplification its group went
through. Each group's error is at least the largest error of its members, so errors only rise up
the DAG. `dag.cut(t)` draws the clusters with `selfError <= t < parentError`. The members of a group
share one `parentError`, and the clusters the group became share that same number as their
`selfError`, so at any threshold a group is drawn either as its members or as its replacement:
never both, never neither, and the two meet their neighbours along the same locked edges.

One dot per cluster, original clusters at the top; grey lines join each group's members to the
clusters it became, and the orange dots are the cut at the median group error, the "water line":

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/cluster-lod-dag.png" capture="box" open-outputs="true" wait="2" timeout="180" embed=true name="cluster-lod-dag" macro-file="../../dev_docs/agents/transcripts/nanite_cluster_lod.yaml" capture-box="lod_dag" alt="Rows of dots, one row per level, wide at the top and narrowing downward, joined by faint grey lines between levels. Orange dots, the clusters of the cut, fill most of the second row and two dots of the third, with an orange line between them."}
// dev_docs/agents/transcripts/nanite_cluster_lod.yaml, box "the cluster DAG"
val cut = dag.cut(threshold).map { it.id }.toSet()
```

The triangles a cut draws fall steadily as the threshold rises: on a 147,456-triangle torus, all of
them below an error of about 2e-4, and 2,698 at 0.1:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/cluster-lod-counts.png" capture="box" open-outputs="true" wait="2" timeout="240" embed=true name="cluster-lod-counts" macro-file="../../dev_docs/agents/transcripts/nanite_cluster_lod.yaml" capture-box="lod_counts" alt="A log-log line chart of triangles drawn against object-space error threshold, flat at the full triangle count for small thresholds, then falling steadily to under three thousand triangles."}
// dev_docs/agents/transcripts/nanite_cluster_lod.yaml, box "triangles against threshold"
val tris = thresholds.map { t -> dag.cut(t.toFloat()).sumOf { it.triangleCount } }
```

### Drawn beneath the renderer, cut on the GPU

`dag.cutView(pixels, eyeX, eyeY, eyeZ, projScale)` projects each error to pixels from the
camera, dividing by the distance to the nearest point of a bounding sphere. A group's sphere
encloses its members' spheres, so projected errors still rise up the DAG and the cut stays crack
free.

Drawing makes the same test in a shader. `ClusterLodView(dag)` uploads the whole DAG once, as three
buffers, and owns a `camera` and a threshold, `pixels`. `view.attach(mesh)` hands a `Mesh` those
buffers, the camera and the threshold through push constants, and sizes it to three vertices per
triangle of every level. The box's vertex shader looks up its triangle's cluster, makes the cut,
and collapses the triangle to nothing if it is not in it; nothing is rebuilt on the CPU when the
camera or the threshold moves. Here is the test, as it appears in the box's `vertex` property:

```diffstatic {data-lang=glsl}
// The cut: drawn when its own error is at most the threshold and its group's is above it.
bool inCut(int c) {
    vec4 self = pc.lodClusters.c[4 * c];
    vec4 parent = pc.lodClusters.c[4 * c + 1];
    vec4 errors = pc.lodClusters.c[4 * c + 2];
    return projected(errors.x, self) <= pc.lod.x && projected(errors.y, parent) > pc.lod.x;
}
```

The vertex shader passes the fragment shader everything it knows about the triangle: `clusterId`,
the DAG `level`, the cluster's `selfError` and `parentError`, the `triangleId` within the cluster,
barycentric coordinates `bary` and the world position `wpos`. The threshold, the eye and a clock
are in the push constants (`pc.lod.x`, `pc.eye`, `pc.lod.y`). The back two tori below are the
box itself, at the slider's threshold and at eight times it, coloured by cluster:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/cluster-lod-render.png" capture="native-window" native-wait-frames="30" timeout="300" max-width="1600" embed=true name="cluster-lod-render" macro-file="../../dev_docs/agents/transcripts/nanite_cluster_lod.yaml" capture-box="lod_draw" alt="Four bumpy tori in a native window. Back left, pastel cluster patches at one pixel; back right, at eight pixels, fewer and larger patches. Front left, the same DAG shaded by level in two or three bold hues; front right, every cluster in a saturated colour with each triangle outlined in black."}
// dev_docs/agents/transcripts/nanite_cluster_lod.yaml, box "clusters on the GPU"
val view = ClusterLodView(ClusterLod.build(torusPos, torusIdx))
val near = view.attach(Mesh(renderer, module), place = vec(-1.5, 0.0, -1.3))
val far = view.attach(Mesh(renderer, module), place = vec(1.5, 0.0, -1.3), scale = 8.0)
```

### Hacking the shaders

The two front tori are boxes connected beneath that one. Each has only a `fragment` property and
four lines of code that find the parent's view with `fromContext<ClusterLodView>()` and attach a
`Mesh` of their own. They have no `vertex` property, so they use the parent's: shader properties
are inherited down box connections like any other, the way the
[particle draw box](#compute-particles-then-draw-them) inherits `outputPositions`. Edit a fragment
shader and the torus changes as soon as it compiles.

The front left box colours by DAG level instead of by cluster, which shows where the cut sits: the
level changes in patches across the surface, never along a crack.

```diffstatic {data-lang=glsl}
// hack: colour by DAG level instead of cluster -- level 0 (the original mesh) is red
vec3 base = hue(float(level) * 0.11);
color = vec4(base * light, 1.0);
```

The front right box shades every triangle a little differently within its cluster and draws its
edges from the barycentric coordinates:

```diffstatic {data-lang=glsl}
vec3 base = hue(fract(float(clusterId) * 0.61803)) * (0.75 + 0.25 * fract(float(triangleId) * 0.37));
vec3 w = fwidth(bary);
vec3 e = smoothstep(vec3(0.0), w * 1.2, bary);
float edge = 1.0 - min(min(e.x, e.y), e.z);
color = vec4(mix(base * light, vec3(0.05), edge), 1.0);
```

Other things to try from the same inputs: a heat map of `selfError / distance * pc.eye.w` against
`pc.lod.x`, which shows how close each cluster is to being swapped for its parent; or a dissolve
that discards fragments of the clusters whose projected error is near the threshold, driven by
`pc.lod.y`. The vertex shader is open to the same treatment: the cut is ordinary GLSL, so a
different error metric, or a cut that is finer near a point of interest, is an edit to `inCut`.

### Moving the vertices { #cluster-lod-moving-vertices }

The vertex shader can move the surface as well as colour it. Every vertex position passes through
one line, `vec3 pos = toWorld(pc.lodVerts.v[int(t[corner])].xyz);`, before it is projected and
handed on as `wpos`. Change `pos` there and the triangle moves; the fragment shader takes its normal
from `dFdx(wpos)` and `dFdy(wpos)`, so the lighting follows the new shape. On the mesh-shader path
it is the same line in the `mesh` property (with `t[k]`, and the instance in the rock field). As
with the fragment hacks, a child box can carry just its own `vertex` (or `mesh`) property and
inherit the rest.

Here a travelling wave lifts and lowers the torus, coloured by level as the camera holds still:

```diffstatic {data-lang=glsl}
// How far displace() below can move a vertex. inCut and culling grow every sphere by it, so a
// moved vertex is never outside the sphere it is tested with.
const float maxDisplacement = 0.2;

// The displacement: a function of the vertex's position and the clock only, never of its cluster
// or level, so a vertex shared by two clusters, or by two levels, moves to the same place.
vec3 displace(vec3 p) {
    return p + vec3(0.0, maxDisplacement * sin(2.0 * p.x + 1.7 * pc.lod.y) * cos(1.5 * p.z + 1.3 * pc.lod.y), 0.0);
}
```

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="lod_wave" transcript="dev_docs/agents/transcripts/docs_capture/nanite_cluster_lod_wave.yaml" video="assets/afield_four_graphics/cluster-lod-wave.mp4" video-width="960" video-crf="30" duration="6" wait="2" timeout="300" embed=true hidden=true name="cluster-lod-wave" alt="A bumpy torus seen from above and in front, its surface rising and falling in a slow travelling wave; patches coloured by level of detail, red nearest and yellow and green farther away, stay joined edge to edge as the surface moves."}
// dev_docs/agents/transcripts/docs_capture/nanite_cluster_lod_wave.yaml, box "waving clusters"
```

A displacement works with the cut when it keeps to a few rules:

- **It depends on the vertex, never on the cluster.** Position, vertex index, the clock, the
  instance and your own push constants are fine; `clusterId`, `level` and `triangleId` are not. A
  border vertex is shared, by index, between neighbouring clusters and between a group and the
  clusters it became, and it must land in the same place in all of them or the seam opens.
- **The tests know how far it reaches.** Clusters are culled with their bounding spheres and cut
  with errors measured on the undisplaced mesh. Declare the largest offset, as `maxDisplacement` is
  above, and add it to the sphere radius in `projected()` (and, on the mesh-shader path, in the
  task shader's frustum test); otherwise a cluster whose triangles have moved outside its sphere can
  be culled while on screen. The errors still describe the undisplaced surface, so a displacement
  that changes the shape a lot makes the cut less exact.
- **It is smooth at the scale of a cluster.** Coarse levels have few vertices, so they sample the
  displacement sparsely. A bend, a twist, a sway, breathing, a per-instance morph all work; detail
  finer than a cluster shimmers as the cut moves. Put fine detail into the mesh before
  `ClusterLod.build`, or into the fragment shader.
- **Positions are all there is per vertex.** `lodVerts` holds `x, y, z, 1` and nothing else: no
  normals, texture coordinates or colours. A per-vertex attribute would have to be carried through
  simplification and uploaded as another buffer.
- **The topology stays.** A cluster has at most 128 triangles, drawn by two 64-triangle mesh
  workgroups; a shader can move triangles, or collapse them, but not add new ones.
- **`view.drawnTriangles()` ignores it.** It makes the cut on the CPU without the displacement.

The task shader is the other stage worth opening. The cut there is ordinary GLSL, and the
threshold (`pc.lod.x`), the eye (`pc.eye`) and a clock (`pc.lod.y`) are already in its push
constants, so a different policy is a small edit: a finer threshold near the middle of the screen
or a point of interest, a threshold that changes per instance, your own culling test, or instances
that come and go over time.

### With task and mesh shaders

To try a small line drawing on Apple silicon, jump to [Arc Survey](#arc-survey-on-apple-silicon).

On a GPU with mesh shaders (`VK_EXT_mesh_shader`), `view.attach(meshMesh)` drives a
`meshModuleHere()` box instead. Its `task` shader runs one invocation per cluster, makes the cut
and a frustum test, and launches mesh workgroups only for the clusters it keeps; its `mesh` shader
emits their triangles with the same outputs as the vertex shader above, so the same fragment
shaders work unchanged. Vertices of clusters outside the cut are never processed at all:

```diffstatic {data-lang=glsl}
int c = int(gl_GlobalInvocationID.x);
if (c < int(pc.lod.z) && inCut(c) && inFrustum(pc.lodClusters.c[4 * c])) {
    uint slot = atomicAdd(kept, 2);
    payload.entries[slot] = uint(c) * 2u;
    payload.entries[slot + 1] = uint(c) * 2u + 1u;
}
barrier();
EmitMeshTasksEXT(kept, 1, 1);
```

Here three million-triangle tori are drawn that way while the camera closes in, circles and pulls
back out. Colour is the DAG level: red and yellow are the finest levels, green,
cyan and blue the coarser ones. As the camera approaches, the cut moves to finer levels, and as it
pulls back the surface gives way to coarser ones, with no seam between neighbouring patches:

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-profile="linux-nvidia" capture-box="lod_video" transcript="dev_docs/agents/transcripts/docs_capture/nanite_cluster_lod_video.yaml" video="assets/afield_four_graphics/cluster-lod-video.mp4" duration="12" wait="1" timeout="600" embed=true hidden=true name="cluster-lod-video" alt="Three bumpy tori, their surfaces patched in colour by level of detail with faint triangle edges, turning while the camera dollies in, circles and pulls back. Far away they are green, cyan and blue; as the camera closes in, yellow and red patches of the finest levels spread across the near surfaces, and recede again as it leaves."}
// dev_docs/agents/transcripts/docs_capture/nanite_cluster_lod_video.yaml, box "cluster LOD video"
```

The mesh-shader starting point draws one such 1,048,576-triangle torus: 16,781 clusters and 2.1
million triangles over 14 levels, uploaded once. From its camera the cut keeps 121,094 triangles at 1 pixel, 57,632 at 6 and 47,200
at 12. The task shader makes the cut again every frame, so moving the camera or the slider costs
nothing on the CPU; `view.drawnTriangles()` makes the same cut on the CPU when you want the count,
which is how the box prints it when the slider moves.

A task or mesh shader can measure what it handles too. A StackSL slot records one value per
invocation in the box's `fieldStats` block, and population words compare each value with last
frame's values. See [In a vertex or fragment shader](stacksl_examples.md#in-a-vertex-or-fragment-shader)
for another use of these words.

### A billion triangles { #cluster-lod-billion }

The rock field at the top of this section is one DAG shared by many instances.
`ClusterLod.rock(290)` makes a closed, lumpy million-triangle rock, and `view.instances(...)`
uploads where each copy stands, how large it is and how it is turned. With instances, a `MeshMesh`
launches its task workgroups once per instance, so the task shader knows which rock it is cutting:
it skips a rock whose bounding sphere is off screen, then makes the cut for that rock's distance and
size and frustum-tests each cluster it keeps:

```diffstatic {data-lang=kotlin}
view.instances(
    (0 until side * side).map { k ->
        val x = (k % side - side / 2 + rng.nextDouble(-0.3, 0.3)) * 2.8
        val z = (k / side - side / 2 + rng.nextDouble(-0.3, 0.3)) * 2.8
        ClusterLodView.Instance(vec(x, 0.0, z), scale = 0.6 + rng.nextDouble() * 0.9, turn = rng.nextDouble() * 6.283)
    },
)
```

The task shader also adds what it keeps to a small buffer of counters, `pc.lodStats`, which
`view.readStats()` reads back; a box beneath the field prints them in the window with a fullscreen
pass:

```diffstatic_runner {data-lang=kotlin screenshot="assets/afield_four_graphics/cluster-lod-field.png" capture="native-window" capture-profile="linux-nvidia" native-wait-frames="60" wait="3" timeout="900" max-width="1600" embed=true name="cluster-lod-field-still" hidden=true macro-file="../../dev_docs/agents/transcripts/nanite_cluster_lod_field.yaml" capture-box="lod_field" alt="Lumpy rocks to the horizon seen from just above, the nearest red and orange with fine detail, farther ones yellow and green, the most distant cyan and blue; counters in the top-left corner give the threshold, about a billion source triangles, the triangles and clusters drawn and the frame rate."}
// dev_docs/agents/transcripts/nanite_cluster_lod_field.yaml, box "billion-triangle rock field"
```

A **Brute force** checkbox sets the threshold to zero, which keeps every original cluster: each
visible rock at full detail; the table at the top of this section compares the two.

At one pixel the cut still draws 15 million triangles into a 1.2-million-pixel window: rocks
overlap many deep. This box draws rocks hidden behind nearer ones too. Nanite culls those using a
depth pyramid from the previous frame.

The renderer box of this starting point sets `Options.vsync = false`, so the frame rate shows the
GPU's work rather than the display's presentation.

`ClusterLodTest` checks, over a 9,216-triangle torus, that every group's border is the same before
and after simplification, that errors and bounding spheres rise up the DAG, that every cut, by
object-space error and from several eye positions, is closed (on the torus every edge is used by
exactly two triangles) with no group drawn twice, and that the packed arrays and the shader's test
agree with `cutView`. Open the [starting point](agent_transcripts.md#nanite_cluster_lod) to try
the vertex-shader version, or [the mesh-shader one](agent_transcripts.md#nanite_cluster_lod_mesh).

!!! note "meshoptimizer"
    `ClusterLod` needs meshoptimizer's native library, an optional extra: choose **meshoptimizer**
    in first-run setup, or run `./gradlew prepareMeshoptimizer`. `ClusterLod.describe()` in a box
    says whether it was found.

## Arc Survey on Apple silicon

Follow one white dot as the stroke bends. Sometimes the two pieces on either side become one
and the dot disappears. Sometimes the ends stay put while the colour changes. Mint is a straight
line, amber a circular arc and blue a quadratic Bézier. Grey shows the input polyline.

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-profile="macos-kk-mesh" capture-box="renderer" transcript="dev_docs/agents/transcripts/arc_survey.yaml" video="assets/afield_four_graphics/arc-survey.mp4" duration="12.5" video-width="1584" video-crf="15" wait="1" timeout="420" embed=true hidden=true name="arc-survey" alt="A moving grey stroke fitted with mint lines, amber circular arcs and blue quadratics. White dots mark the changing joins."}
// Arc Survey, boxes 1 to 3
```

[Open the five boxes](agent_transcripts.md#arc_survey) to read the Kotlin and shaders.
**Four cuts** uses the same stroke as [A tree of lines, arcs and quadratics](fline_examples.md#a-tree-of-lines-arcs-and-quadratics).
This version fits it on the GPU and reuses one tree for all four rows.

### Run the experiment

The experiment uses Field's optional KosmicKrisp task and mesh driver. On an Apple silicon Mac
with macOS 26+, Xcode 26+, Homebrew and the LunarG Vulkan SDK 1.4.363+ including validation layers,
run these commands from the Field checkout. The build tests the driver before installing it
privately for your account.

```diffstatic {data-lang=sh}
brew install bison llvm spirv-llvm-translator spirv-tools pkgconf ninja
./gradlew buildKosmicKrispMeshNative
AFIELD_VULKAN_DRIVER=kosmickrisp-mesh ./field.sh
```

Choose **Welcome → Starting points → arc_survey**. Launch **1 / Launch renderer**, then run
**2 / Polyline samples** and **3 / Fit and draw**. The terminal setting applies to this launch.
Restart Field normally to return to your usual driver.

Select box 3 and open **Fit**. Try three changes in order.

1. Choose **Spatial stroke**. Set **Bend rate** to zero and scrub **Phase offset**. A different
   part of the stroke straightens. Watch where the fit changes colour.
2. Choose **Four cuts**. The rows stop at depths 0, 2, 4 and 6. Raise **Tolerance** from 1.5 to 6.
   More pieces now fit without another split. Lower **Quadratic cost** to make it easier for a
   quadratic to win against a circle.
3. Set **Overstroke** to zero, then raise it. The mesh shader extends each piece past the
   white dots while the fitted endpoints stay put. Try **64 spatial strokes** to see the
   extensions across a whole ribbon.

### From samples to line segments

Box 2 packs 3D positions and cumulative distance into a storage buffer. Box 3 bends the samples
and sends the new positions to the GPU. Open its **task** property and find `fitNode`. For an
open span it tries a line first. If the error exceeds the tolerance, it tries a circle. If the
best fit still misses, a quadratic competes on its peak error times **Quadratic cost**.

When a span still needs detail, the task splits it near the largest error, falling back to
halfway if that would leave a very short end. The workgroup fits each node once. It passes the
tree and a list of drawing jobs to the **mesh** shader through the task payload.
`EmitMeshTasksEXT` launches one child per job. Each child samples its piece and emits line
segments. Changing **Overstroke** changes the range the child samples.

Launch **4 / Check GPU fits** to read the tree back, check shared endpoints and child counts,
and compare the four cuts with Field's CPU fitter. The two fitters can choose different splits.
Box 5 measures the drawing rate.

!!! note "Checking limits"
    Read `renderer.device.meshShaderLimits` before choosing a grid. The initial task grid and
    the mesh grid emitted by each task have separate limits. Field reports an excessive initial
    grid on the owning box. With validation enabled, an oversized payload reports the Vulkan
    rule and the driver's byte budget there too. Bound child counts inside the task shader.
    See the [driver guide](https://github.com/OpenEndedGroup/Field4/blob/main/optional/kosmickrisp-mesh/README.md)
    for the device survey, memory budgets and automated checks.

## Stopping the renderer

Stopping the box that owns `renderer` also stops every running box connected beneath it, then
frees the GPU device. The same happens when you close the Field window. Field waits up to two
seconds for those boxes to finish; a `loop {}` stops within a frame. So a child box that writes
buffers every frame does not outlive the memory it writes into.
To start them again, select the renderer box and run **Relaunch the N box(es) stopping this
renderer stopped** from the command palette. It launches the renderer box first if its renderer
is gone, then the boxes it stopped, parents before children.

You can launch the renderer box again at any time. Each box beneath it looks up the renderer
when it runs, so it finds the new one the next time you run it. If you run a child while the
renderer is stopped, the error tells you which box to launch: `the renderer box 'renderer' above 'child' holds no renderer
right now … Launch 'renderer' first`. The [renderer_relaunch](agent_transcripts.md#renderer_relaunch)
starting point shows the whole cycle.

Anything that is not a box job, such as a raw `thread {}` or a renderer stashed in a global, is
not stopped. If it writes a buffer after the device is gone, it gets an `IllegalStateException`
that says so. A queue submission after the renderer has gone, or a descriptor that still names a
freed buffer, is refused the same way. Stop that work yourself, from a box you can stop.

??? aside "Agents: teardown order"
    The shutdown order is written up in `dev_docs/renderer_teardown_order.md`.

## Where these examples come from

Every example on this page is a box in a real Field document, `canonical_graphics`, which is what
the viewer at the top of this page is showing. To read the code rather than the prose, click a box
there for its Kotlin, its shaders and the picture its window drew, or
[open the document full-page](offline.html?file=assets/canonical_graphics/metadata.edn). To run and
edit the lessons, open **Welcome → Starting points → canonical_graphics** in Field, which makes you
an editable copy; launch its **window** box first, then a lesson.

??? aside "Agents: the lesson index"
    Before writing Field 4 graphics code, adapt a lesson from
    [`LESSONS.md`](assets/canonical_graphics/LESSONS.md). It lists every lesson with its Kotlin and
    shader files, records the parent chain each one needs in order to run, and carries a reverse
    index from Field API name (`RenderToTexture`, `LoadedTexture`, `computeModuleHere`,
    `GpuRadixSort`, …) to the lessons that use it.

Each image is the lesson's own output, captured from a live Vulkan window. Sections without an
image say why under the code: the lesson needs two boxes wired together, needs a file or tool the
repository does not ship, or produces something other than a picture. For the two-box shape, the
[threebox](offline.html?file=assets/agent_transcripts/threebox/metadata.edn) and [spin_glass](offline.html?file=assets/agent_transcripts/spin_glass/metadata.edn) [agent transcripts](agent_transcripts.md) are runnable versions.

## Where to go next

For experimental area lights, Vulkan ray-query shadows and optional RTXDI resampling, see [Direct lighting](direct_lighting.md). Other pages that build on the pieces here:

- [Ray Tracing Examples](ray_tracing_examples.md): a ray-traced image built up from a ray-generation shader.
- [Compute your ray-traced geometry](computed_ray_geometry.md): a compute shader writes the triangles the ray tracer sees.
- [Ray Reconstruction](ray_reconstruction.md): denoising RTXDI samples into a stable image.
- [Classic GPU tech demos](gpu_tech_demos.md): shell fur, hatching by tone, layered car paint and shading taken apart into six steps, each one box beneath a renderer.
- [Field Probes](field_probes.md): instrumenting shaders that have no `println`; StackSL's [population statistics](stacksl_examples.md#population-statistics) use the same `fieldStats` block from compute, vertex, fragment, mesh and task shaders.
- [CUDA Beside the Renderer](cuda.md): particles moved by a CUDA kernel in the renderer's own buffer, on Linux with an NVIDIA GPU.
- [WebRTC Streams](webrtc.md): publishing a render as a live video stream, and sampling other streams as textures.
- [Stereo RTT composite](stereo_rtt_composite.md): a small scene you can change while wearing a headset.
- [Engraved maps in three dimensions](engraved_atlas.md#in-three-dimensions): a terrain block textured with a CPU-computed shaded relief through a `StreamingTexture`.

These examples cover the low-level pieces: modules, meshes, buffers, cameras, compute dispatch,
textures, offscreen targets, shader includes and templating, and the debugging tools. Once that
contract is clear, continue with [Fabricate Renderer](fabricate_renderer.md) for the higher-level
scene harness, material parameters, shadows, and ambient occlusion captures, or
[Path tracing](path_tracing.md) for the progressive tracer written over the same device. The
[Renderers](reference/renderers.md) reference page lists all three and the scene, pass and material
machinery they share, each declaration with the KDoc beside it in the source.

For pixel coverage computed on the CPU rather than by the GPU's rasterizer, start from
[Which one to use](#which-coverage-to-use). The [CPU rasterizer](three_output.md#what-the-cpu-rasterizer-is-for)
draws meshes with no GPU at all, [Splats by tile](geometry_from_disk.md#splats-by-tile-and-what-a-tile-costs)
does the same for Gaussian splats, and [how wrong soft coverage is](rectsl_inverse_animation.md#fitting-against-an-image)
measures RectSL's differentiable raster against exact area.

### Related rendering projects

- [Chromium](puppet_browser.md) and [video particles](particle_video.md) use browser and video frames as textures.
  [Syphon](syphon.md) shares frames with other macOS applications.
- [Streaming diffusion](streaming_diffusion.md) puts live image generation in the render graph.
  [OpenDLSS-NR](open_dlss_nr.md) applies a neural filter to rendered images.
- [Particles, cloth and constraints](physics.md) covers particle and constraint simulation.
  [Pressure membranes](pressure_membranes.md) builds inflated surfaces from pressure and tension.
- [Multi-GPU](multi_gpu.md) puts a renderer on each of several GPUs, copies buffers between them
  every frame, and draws a million particles in stereo across an LED wall, one card per eye.
- In a headset, put [stereo video in a room](stereo_video.md), use
  [body and hand tracking](body_tracking.md), or place an [eye-tracked gaze marker](openxr_eye_intersection.md).

## API reference

- Installing the diffusion-limited aggregation system:
  [`ShaderDlaSystem`](reference/alife.md#alife-dla-kt-shaderdlasystem) —
  [`installInto`](reference/alife.md#alife-dla-kt--shaderdlasystem--installinto).
- Installing and feeding the forest-fire simulation:
  [`ShaderForestFireSystem`](reference/alife.md#alife-fire-kt-shaderforestfiresystem) —
  [`addFireInput`](reference/alife.md#alife-fire-kt--shaderforestfiresystem--addfireinput),
  [`fireInputParameters`](reference/alife.md#alife-fire-kt--shaderforestfiresystem--fireinputparameters),
  [`installInto`](reference/alife.md#alife-fire-kt--shaderforestfiresystem--installinto).
- Installing and controlling the fluid simulation:
  [`ShaderLatticeBoltzmannSystem`](reference/alife.md#alife-lbm-kt-shaderlatticeboltzmannsystem) —
  [`addControls`](reference/alife.md#alife-lbm-kt--shaderlatticeboltzmannsystem--addcontrols),
  [`controlsParameters`](reference/alife.md#alife-lbm-kt--shaderlatticeboltzmannsystem--controlsparameters),
  [`installInto`](reference/alife.md#alife-lbm-kt--shaderlatticeboltzmannsystem--installinto).

- Rasterization implementations: [`TriangleSplat`](reference/graphics.md#trianglecoverage-kt-trianglesplat), [`TriangleSplat.render`](reference/graphics.md#trianglecoverage-kt--trianglesplat--render), [`Gezira`](reference/graphics.md#gezira-kt-gezira), [`Gezira.rasterize`](reference/graphics.md#gezira-kt--gezira--rasterize), [`GeziraStroke`](reference/graphics.md#gezirapaint-kt-gezirastroke), [`GeziraStroke.strokeBezierPath`](reference/graphics.md#gezirapaint-kt--gezirastroke--strokebezierpath), [`GeziraComposite`](reference/graphics.md#gezirapaint-kt-geziracomposite), [`GeziraComposite.texture`](reference/graphics.md#gezirapaint-kt--geziracomposite--texture), [`GeziraFLine`](reference/graphics.md#gezirafline-kt-gezirafline), [`GeziraFLine.render`](reference/graphics.md#gezirafline-kt--gezirafline--render-2), [`GeziraSvg`](reference/graphics.md#gezirasvg-kt-gezirasvg), [`GeziraSvg.parse`](reference/graphics.md#gezirasvg-kt--gezirasvg--parse), [`GeziraSvg.render`](reference/graphics.md#gezirasvg-kt--gezirasvg--render), [`GeziraGpu`](reference/graphics.md#geziragpu-kt-geziragpu), [`GeziraGpu.dispatch`](reference/graphics.md#geziragpu-kt--geziragpu--dispatch), [`GeziraGpuScene`](reference/graphics.md#geziragpuscene-kt-geziragpuscene), [`GeziraGpuScene.of`](reference/graphics.md#geziragpuscene-kt--geziragpuscene-companion--of), [`Gezira.beziers`](reference/graphics.md#gezira-kt--gezira--beziers), [`GeziraGpu.stage`](reference/graphics.md#geziragpu-kt--geziragpu--stage), [`GpuProbe`](reference/graphics.md#gpuprobe-kt-gpuprobe), [`GeziraGpuScene.paths`](reference/graphics.md#geziragpuscene-kt--geziragpuscene-companion--paths).
