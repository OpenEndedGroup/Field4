# Classic GPU tech demos

Between about 1998 and 2006 every new graphics card shipped with a demo, and each demo was really
one technique: fur drawn as a stack of transparent slices, a pencil drawing that shades itself, the
three coats of a car's paint, shading itself taken apart into six steps. They are still the clearest way into those techniques, and each is
small enough to write as one box beneath a renderer. The
[GPU Demo Gallery](https://gpu-demo-gallery.pages.dev/) collects the original NVIDIA and ATI demos
and is where this page started; the shaders here are new implementations of the published
techniques and use none of the demos' art.

Every box on this page runs beneath a renderer, the way the lessons in
[Field 4 Graphics](afield_four_graphics.md) do: a `moduleHere()` with the box's own `vertex` and
`fragment` shaders, one `Mesh`, a `Camera` whose matrices feed the `p` and `m` push constants, and
sliders that each feed one more push constant. The mesh is the same generated torus in every one, so
the difference between them is all in the shaders. Each box also has `keyCamera`, so the camera
moves with the keyboard while the render window has focus.

## Shell fur

NVIDIA's Wolfman and the ATI bear drew fur as *shells*: the same surface drawn many times, each
copy pushed a little further out along its normals. A strand of hair is then not geometry at all.
Each shell draws a thin slice through every strand, and a stack of thirty slices reads as a coat.

The box builds 64 copies of the torus up front and gives every vertex a `shell` number; the vertex
shader pushes shell `s` out by `s / shells` of the fur length and drops it a little for gravity,
and sends any shell past the **shells** slider outside the clip volume, so the slider changes the
count without rebuilding the mesh. Fins, at the end of this section, fill in the silhouette. The [replay](agent_transcripts.md#gpu_demo_fur) sets the box up
beneath a renderer:

```diffstatic_runner {data-lang=kotlin screenshot="assets/gpu_tech_demos/fur.png" alt="a native render window holding a torus covered in short light brown fur, seen from above and in front, its strands catching the light on the upper left with darker roots. Along the left rim, drawn with shells only, the outline breaks into rows of dotted slices; along the right rim, where fins are drawn too, the outline is made of whole strands standing out against the black" wait="1" timeout="120" capture="native-window" native-wait-frames="6" trim-native=true graphics-context=true embed=true name="gpu-demos-fur" max-width="700" macro-file="../../dev_docs/agents/transcripts/gpu_demo_fur.yaml" capture-box="gpu_demo_fur"}
// The controls; each push constant reads its variable every frame.
var shells = 24.0
var furLength = 0.12
var density = 120.0
var gravity = 0.6
var fins = 2.0

slider("shells", min = 1.0, max = 64.0, step = 1.0, initialValue = shells) { shells = it }
slider("fur length", min = 0.0, max = 0.3, step = 0.005, initialValue = furLength) { furLength = it }
slider("strand density", min = 10.0, max = 300.0, step = 1.0, initialValue = density) { density = it }
slider("gravity", min = 0.0, max = 2.0, step = 0.05, initialValue = gravity) { gravity = it }
slider("fins: none, all, right half", min = 0.0, max = 2.0, step = 1.0, initialValue = fins) { fins = it }

var module = moduleHere()
var m = Mesh()
module += "fur" to m
renderer += "shell fur" to module

val camera = Camera()
camera.at = vec(0.0, 1.25, 1.95)
camera.target = vec(0.0, 0.0, 0.0)
m.p = camera.p
m.m = camera.m
// The vertex shader needs to know where we are, to show fins only along the silhouette.
m.eye = { Vec4(camera.at.x.f, camera.at.y.f, camera.at.z.f, 1f) }
m.shells = { shells.toFloat() }
m.furLength = { furLength.toFloat() }
m.density = { density.toFloat() }
m.gravity = { gravity.toFloat() }
m.fins = { fins.toFloat() }

// A torus, u around the ring and v around the tube, copied 64 times: copy `s` is shell `s`.
// After the shells come the fins: a quad standing up on every edge of the grid, shell -1.
val maxShells = 64
val nu = 96
val nv = 48
val ring = 0.75
val tube = 0.32
val perShell = (nu + 1) * (nv + 1)
val edges = nu * (nv + 1) + (nu + 1) * nv
fun point(i: Int, j: Int): Pair<Vec3, Vec3> {
    val u = 2 * PI * i / nu
    val v = 2 * PI * j / nv
    val n = vec(cos(v) * cos(u), sin(v), cos(v) * sin(u))
    return vec(ring * cos(u) + tube * n.x, tube * n.y, ring * sin(u) + tube * n.z) to n
}
m.set(perShell * maxShells + edges * 4, nu * nv * 2 * maxShells + edges * 2) {
    for (s in 0 until maxShells) {
        for (i in 0..nu) {
            for (j in 0..nv) {
                val (at, n) = point(i, j)
                pos.add(at.x, at.y, at.z)
                nor.add(n.x, n.y, n.z)
                uv.add(i / nu.toDouble(), j / nv.toDouble())
                shell.add(s.toDouble())
                fin.add(0.0, 0.0)
            }
        }
    }
    for (s in 0 until maxShells) {
        for (i in 0 until nu) {
            for (j in 0 until nv) {
                val a = s * perShell + i * (nv + 1) + j
                val b = a + nv + 1
                tri.add(a, b, a + 1)
                tri.add(b, b + 1, a + 1)
            }
        }
    }
    // One fin from grid point (i0, j0) to (i1, j1); `from` and `to` are its ends in uv units
    // along the edge, so strands are spaced as they are on the shells.
    var next = perShell * maxShells
    fun addFin(i0: Int, j0: Int, i1: Int, j1: Int, from: Double, to: Double) {
        for ((i, j, t) in [Triple(i0, j0, from), Triple(i1, j1, to)]) {
            val (at, n) = point(i, j)
            for (up in 0..1) {
                pos.add(at.x, at.y, at.z)
                nor.add(n.x, n.y, n.z)
                uv.add(i / nu.toDouble(), j / nv.toDouble())
                shell.add(-1.0)
                fin.add(t, up.toDouble())
            }
        }
        tri.add(next, next + 2, next + 1)
        tri.add(next + 2, next + 3, next + 1)
        next += 4
    }
    for (i in 0 until nu) for (j in 0..nv) addFin(i, j, i + 1, j, i / nu.toDouble(), (i + 1) / nu.toDouble())
    for (i in 0..nu) for (j in 0 until nv) addFin(i, j, i, j + 1, j * 0.5 / nv, (j + 1) * 0.5 / nv)
}

// Keyboard control over the camera, read from the renderer window (R resets it).
var kc by keyCamera(camera = camera)
```

The vertex shader is where the shells come from:

```diffstatic {data-lang=glsl}
#version 450
layout(location = 0) in vec3 pos;
layout(location = 1) in vec3 nor;
layout(location = 2) in vec2 uv;
layout(location = 3) in float shell; // which copy of the surface this vertex belongs to, 0 is the skin; -1 a fin
layout(location = 4) in vec2 fin; // for a fin: x along its edge in uv units, y 0 at its foot and 1 at its top

layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    vec4 eye; // the camera's position, xyz
    float shells; // how many shells to draw, of the mesh's 64
    float furLength; // distance from the skin to the outermost shell
    float density; // strands per unit of uv
    float gravity; // how far the tips droop
    float fins; // 0 no fins; 1 fins; 2 fins on the right half only, to compare
} pc;

layout(location = 0) out vec3 fnor;
layout(location = 1) out vec2 fuv;
layout(location = 2) out float h;
layout(location = 3) out float edgeOn; // for a fin: 1 where its edge is on the silhouette, 0 face-on

void main() {
    bool isFin = shell < 0.0;
    bool hidden = isFin ? (pc.fins < 0.5 || (pc.fins > 1.5 && pos.x < 0.0)) : shell >= pc.shells;
    if (hidden) {
        // Put it outside the clip volume so it draws nothing.
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    // h runs 0 at the skin to 1 at the outermost shell drawn, or up a fin from foot to top.
    h = isFin ? fin.y : shell / max(pc.shells - 1.0, 1.0);
    // Each shell is the skin pushed out along its normal, and pulled down a little more the
    // further out it is, so the strands bend under gravity. A fin's top follows the same curve.
    vec3 p = pos + nor * pc.furLength * h - vec3(0.0, pc.gravity * pc.furLength * h * h, 0.0);
    edgeOn = isFin ? 1.0 - abs(dot(nor, normalize(pc.eye.xyz - pos))) : -1.0;
    fnor = nor;
    fuv = isFin ? vec2(fin.x, 0.0) : uv;
    gl_Position = pc.p * pc.m * vec4(p, 1.0);
}
```

The fragment shader decides, for each shell, which of its pixels are inside a strand. The uv plane
is cut into cells, one strand per cell, with a jittered centre and a length of its own; a strand
gets thinner towards its tip, so the stack of discs tapers to a point. Everything else is
discarded, so the depth test sorts the shells for free and there is no blending to order. Roots are
darkened as a stand-in for the shadowing inside a real coat:

```diffstatic {data-lang=glsl}
#version 450
layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    vec4 eye;
    float shells;
    float furLength;
    float density;
    float gravity;
    float fins;
} pc;

layout(location = 0) in vec3 fnor;
layout(location = 1) in vec2 fuv;
layout(location = 2) in float h;
layout(location = 3) in float edgeOn;
layout(location = 0) out vec4 outColor;

float hash(vec2 c) {
    return fract(sin(dot(c, vec2(127.1, 311.7))) * 43758.5453);
}

void main() {
    float strandLength;
    vec2 cell;
    if (edgeOn < 0.0) {
        // A shell. The uv plane is cut into cells, one strand per cell. A strand is a disc
        // around a jittered point in its cell, and it gets thinner towards its tip.
        vec2 g = fuv * vec2(2.0, 1.0) * pc.density;
        cell = floor(g);
        vec2 centre = vec2(hash(cell), hash(cell + 17.0)) * 0.6 + 0.2;
        strandLength = 0.4 + 0.6 * hash(cell + 3.0); // strands are not all the same length
        float radius = 0.45 * (1.0 - h / strandLength);
        if (h > 0.0 && (h > strandLength || distance(fract(g), centre) > radius)) discard;
    }
    else {
        // A fin: the same strands seen from the side, as tapering lines up from the fin's foot.
        // Fins only show near the silhouette, where the shells' slices turn edge-on and gap.
        float g = fuv.x * pc.density * 2.0;
        cell = vec2(floor(g), 7.0);
        strandLength = 0.4 + 0.6 * hash(cell + 3.0);
        float width = 0.4 * (1.0 - h / strandLength);
        if (h > strandLength || abs(fract(g) - 0.5) > width || edgeOn < 0.6 + 0.3 * hash(cell)) discard;
    }

    // Light from the upper left. Roots are darker than tips: self-shadowing inside the coat.
    vec3 n = normalize(fnor);
    float diffuse = clamp(dot(n, normalize(vec3(-0.5, 0.8, 0.6))) * 0.7 + 0.3, 0.0, 1.0);
    float occlusion = mix(0.25, 1.0, h);
    vec3 tint = mix(vec3(0.35, 0.18, 0.08), vec3(0.95, 0.72, 0.45), hash(cell + 9.0) * 0.4 + h * 0.6);
    outColor = vec4(tint * diffuse * occlusion, 1.0);
}
```

**strand density** sets how many cells there are, and **fur length** and **gravity** move the
shells.

Shells have one artifact. Where the surface turns away at the silhouette, the slices are seen
edge-on, and the gaps between them show as rows of dots instead of hair. The original demos hid it
with *fins*: a quad standing up on every edge of the mesh, textured with the same strands seen from
the side. A fin is face-on to the viewer exactly where the shells fail, so the vertex shader works
out how edge-on its edge is, and the fragment shader keeps it only there. The box adds one fin per
grid edge after the shells, with `shell` set to -1. **fins** draws none, all of them, or (as the
capture above does) only on the right half, so the two rims compare shells alone with shells plus
fins.

## Hatching by tone

Praun, Hoppe, Webb and Finkelstein's
[Real-Time Hatching](https://hhoppe.com/hatching.pdf) (SIGGRAPH 2001) drew a lit model with pen
strokes by replacing grey levels with a *tonal art map*: six textures of strokes, from a few
light strokes to a dense crosshatch, where every stroke of one tone is also in the next darker
one. Because the tones nest, blending between two neighbouring tones only adds strokes, so a
change in lighting never makes strokes swim. The paper also kept stroke width constant in screen
pixels across the mip levels.

Here the six tones are not textures: the fragment shader generates each one from rows of dashes
in the surface's uv coordinates, with the width measured in window pixels through `fwidth`. The
lighting gives a darkness from 0 to 6, and the shader blends the two tones either side of it. The
[replay](agent_transcripts.md#gpu_demo_hatching) sets the box up:

```diffstatic_runner {data-lang=kotlin screenshot="assets/gpu_tech_demos/hatching.png" alt="a native render window holding a cream torus against black, drawn in black pen strokes and lit from the left. On the lit left side there are only a few long strokes running around the ring; towards the right and inside the hole the strokes get closer together and a second set crosses them, so the shadowed side reads as a dark crosshatch" wait="1" timeout="120" capture="native-window" native-wait-frames="6" trim-native=true graphics-context=true embed=true name="gpu-demos-hatching" max-width="700" macro-file="../../dev_docs/agents/transcripts/gpu_demo_hatching.yaml" capture-box="gpu_demo_hatching"}
// The controls; each push constant reads its variable every frame.
var spacing = 32.0
var strokeWidth = 3.0
var lightAngle = 2.6
var gamma = 1.0

slider("stroke spacing", min = 4.0, max = 80.0, step = 1.0, initialValue = spacing) { spacing = it }
slider("stroke width (px)", min = 0.5, max = 8.0, step = 0.1, initialValue = strokeWidth) { strokeWidth = it }
slider("light angle", min = 0.0, max = 2 * PI, step = 0.01, initialValue = lightAngle) { lightAngle = it }
slider("tone curve", min = 0.3, max = 3.0, step = 0.05, initialValue = gamma) { gamma = it }

var module = moduleHere()
var m = Mesh()
module += "torus" to m
renderer += "hatching" to module

val camera = Camera()
camera.at = vec(0.0, 1.1, 1.7)
camera.target = vec(0.0, 0.0, 0.0)
m.p = camera.p
m.m = camera.m
m.spacing = { spacing.toFloat() }
m.strokeWidth = { strokeWidth.toFloat() }
m.lightAngle = { lightAngle.toFloat() }
m.gamma = { gamma.toFloat() }

// A torus, u around the ring and v around the tube.
val nu = 128
val nv = 64
val ring = 0.75
val tube = 0.32
m.set((nu + 1) * (nv + 1), nu * nv * 2) {
    for (i in 0..nu) {
        for (j in 0..nv) {
            val u = 2 * PI * i / nu
            val v = 2 * PI * j / nv
            val nx = cos(v) * cos(u)
            val ny = sin(v)
            val nz = cos(v) * sin(u)
            pos.add(ring * cos(u) + tube * nx, tube * ny, ring * sin(u) + tube * nz)
            nor.add(nx, ny, nz)
            uv.add(i / nu.toDouble(), j / nv.toDouble())
        }
    }
    for (i in 0 until nu) {
        for (j in 0 until nv) {
            val a = i * (nv + 1) + j
            val b = a + nv + 1
            tri.add(a, b, a + 1)
            tri.add(b, b + 1, a + 1)
        }
    }
}

// Keyboard control over the camera, read from the renderer window (R resets it).
var kc by keyCamera(camera = camera)
```

The fragment shader holds the whole map. `strokes` draws one family of rows, `tam` adds families
tone by tone, and `main` turns the light into a tone and blends:

```diffstatic {data-lang=glsl}
#version 450
layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    float spacing;
    float strokeWidth;
    float lightAngle;
    float gamma;
} pc;

layout(location = 0) in vec3 fnor;
layout(location = 1) in vec2 fuv;
layout(location = 0) out vec4 outColor;

float hash(vec2 c) {
    return fract(sin(dot(c, vec2(127.1, 311.7))) * 43758.5453);
}

// One family of strokes: rows of coordinate `across`, `offset` of a row apart from the family
// before it, broken into dashes along `along`. Each row is nudged and bent a little by a hash
// of its index, so they read as drawn by hand. The width is in window pixels, whatever the
// distance, which is what a TAM's mip levels keep constant.
float strokes(float across, float along, float offset, float seed) {
    float c = across - offset;
    float row = floor(c + 0.5);
    float wobble = (hash(vec2(row, seed)) - 0.5) * 0.25 + 0.06 * sin(along * 0.4 + 6.28 * hash(vec2(row, seed + 1.0)));
    float d = abs(c - row - wobble) / max(fwidth(c), 1e-5);
    // Dashes: each row is cut into pieces of random length, a few of them left out.
    float piece = floor(along * 0.35 + hash(vec2(row, seed + 2.0)) * 7.0);
    float keep = step(0.12, hash(vec2(row * 13.0 + piece, seed + 3.0)));
    return keep * (1.0 - smoothstep(pc.strokeWidth * 0.5 - 0.6, pc.strokeWidth * 0.5 + 0.6, d));
}

// Tone k of the six, 0 is bare paper. The tones nest: every stroke of tone k is in tone k + 1
// too, so blending between neighbouring tones only ever adds strokes.
float tam(float k, vec2 g) {
    float ink = 0.0;
    if (k >= 1.0) ink = max(ink, strokes(g.y, g.x, 0.0, 1.0));
    if (k >= 2.0) ink = max(ink, strokes(g.y, g.x, 0.5, 2.0));
    if (k >= 3.0) ink = max(ink, max(strokes(g.y, g.x, 0.25, 3.0), strokes(g.y, g.x, 0.75, 4.0)));
    if (k >= 4.0) ink = max(ink, strokes(g.x, g.y, 0.0, 5.0));
    if (k >= 5.0) ink = max(ink, strokes(g.x, g.y, 0.5, 6.0));
    if (k >= 6.0) ink = max(ink, strokes((g.x + g.y) * 0.7071, (g.x - g.y) * 0.7071, 0.25, 7.0));
    return ink;
}

void main() {
    vec3 light = normalize(vec3(cos(pc.lightAngle), 0.35, sin(pc.lightAngle)));
    // A little ambient light, so only the side facing away reaches the darkest tone.
    float lit = clamp(dot(normalize(fnor), light) * 0.8 + 0.2, 0.0, 1.0);
    // Darkness 0..6 picks two neighbouring tones; the fraction blends them.
    float tone = 6.0 * pow(1.0 - lit, 1.0 / pc.gamma);
    float k = floor(tone);
    vec2 g = fuv * vec2(3.0, 1.0) * pc.spacing;
    float ink = mix(tam(k, g), tam(k + 1.0, g), tone - k);
    vec3 paper = vec3(0.96, 0.93, 0.85);
    vec3 pen = vec3(0.015, 0.012, 0.01);
    outColor = vec4(mix(paper, pen, ink), 1.0);
}
```

The strokes are attached to the surface, which is the difference from the
[Hölder dither](holder_dither.md#on-the-gpu) fragment shader: that one hatches a photograph in
window space, where the lines stay put while the picture changes under them, and a hatched model
seen through it would slide through its own strokes as it turned. Here the strokes turn with the
torus and the light only chooses how many of them show. **stroke spacing** and **stroke width**
set the drawing's scale, **light angle** moves the light around the torus, and **tone curve**
shifts how quickly the strokes thicken into crosshatch.

## Layered car paint

The car demos built their paint the way paint is built: a coloured base coat, a layer of metallic
flakes suspended in it, and a clear varnish over the top. The box draws all three on one torus,
one stage per third from left to right, or one stage at a time with the **stage** slider. The
[replay](agent_transcripts.md#gpu_demo_car_paint) sets it up:

```diffstatic_runner {data-lang=kotlin screenshot="assets/gpu_tech_demos/car_paint.png" alt="a native render window holding a deep red torus in three bands from left to right. The left third is plain matte red, darker away from the light. The middle third is the same red scattered with small white glints where metallic flakes catch the light. The right third is glossy, with a long white reflection of a light strip curving along the tube and a pale sky reflection brightening the edge where the surface turns away" wait="1" timeout="120" capture="native-window" native-wait-frames="6" trim-native=true graphics-context=true embed=true name="gpu-demos-car-paint" max-width="700" macro-file="../../dev_docs/agents/transcripts/gpu_demo_car_paint.yaml" capture-box="gpu_demo_car_paint"}
// The controls; each push constant reads its variable every frame.
var stage = 0.0
var flakeSize = 400.0
var sparkle = 3.0
var coat = 1.0

slider("stage: side by side, base, flakes, clear coat", min = 0.0, max = 3.0, step = 1.0, initialValue = stage) {
    stage = it
}
slider("flakes per tube", min = 20.0, max = 600.0, step = 1.0, initialValue = flakeSize) { flakeSize = it }
slider("flake sparkle", min = 0.0, max = 10.0, step = 0.1, initialValue = sparkle) { sparkle = it }
slider("clear coat", min = 0.0, max = 1.0, step = 0.01, initialValue = coat) { coat = it }

var module = moduleHere()
var m = Mesh()
module += "torus" to m
renderer += "car paint" to module

val camera = Camera()
camera.at = vec(0.0, 1.1, 1.7)
camera.target = vec(0.0, 0.0, 0.0)
m.p = camera.p
m.m = camera.m
// The fragment shader needs to know where we are, for the reflection and the Fresnel term.
m.eye = { Vec4(camera.at.x.f, camera.at.y.f, camera.at.z.f, 1f) }
m.stage = { stage.toFloat() }
m.flakeSize = { flakeSize.toFloat() }
m.sparkle = { sparkle.toFloat() }
m.coat = { coat.toFloat() }

// A torus, u around the ring and v around the tube.
val nu = 128
val nv = 64
val ring = 0.75
val tube = 0.32
m.set((nu + 1) * (nv + 1), nu * nv * 2) {
    for (i in 0..nu) {
        for (j in 0..nv) {
            val u = 2 * PI * i / nu
            val v = 2 * PI * j / nv
            val nx = cos(v) * cos(u)
            val ny = sin(v)
            val nz = cos(v) * sin(u)
            pos.add(ring * cos(u) + tube * nx, tube * ny, ring * sin(u) + tube * nz)
            nor.add(nx, ny, nz)
            uv.add(i / nu.toDouble(), j / nv.toDouble())
        }
    }
    for (i in 0 until nu) {
        for (j in 0 until nv) {
            val a = i * (nv + 1) + j
            val b = a + nv + 1
            tri.add(a, b, a + 1)
            tri.add(b, b + 1, a + 1)
        }
    }
}

// Keyboard control over the camera, read from the renderer window (R resets it).
var kc by keyCamera(camera = camera)
```

Each stage adds one term in the fragment shader:

```diffstatic {data-lang=glsl}
#version 450
layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    vec4 eye;
    float stage;
    float flakeSize;
    float sparkle;
    float coat;
} pc;

layout(location = 0) in vec3 fpos;
layout(location = 1) in vec3 fnor;
layout(location = 2) in vec2 fuv;
layout(location = 0) out vec4 outColor;

float hash(vec2 c) {
    return fract(sin(dot(c, vec2(127.1, 311.7))) * 43758.5453);
}

// What the clear coat reflects: a studio of a bright sky, a dark floor, and two long soft boxes.
vec3 environment(vec3 r) {
    vec3 sky = mix(vec3(0.02), vec3(0.7, 0.75, 0.8), smoothstep(-0.2, 0.6, r.y));
    float strip = smoothstep(0.92, 0.97, 1.0 - abs(r.x - 0.5)) * step(0.1, r.y);
    float strip2 = smoothstep(0.95, 0.98, 1.0 - abs(r.x + 0.6)) * step(0.0, r.y);
    return sky + vec3(4.0) * (strip + strip2);
}

void main() {
    vec3 n = normalize(fnor);
    vec3 v = normalize(pc.eye.xyz - fpos);
    vec3 l = normalize(vec3(-0.4, 0.8, 0.5));
    vec3 h = normalize(l + v);

    // Which stages to draw: all on one torus, split left to right, or the one the slider names.
    float stage = pc.stage > 0.5 ? pc.stage : (fpos.x < -0.3 ? 1.0 : (fpos.x < 0.3 ? 2.0 : 3.0));

    // 1. The base coat: a deep red, darker where it faces away from the light and from us (the
    // pigment looks richer at grazing angles in real paint, so the colour shifts too).
    float ndl = max(dot(n, l), 0.0);
    float ndv = max(dot(n, v), 0.0);
    vec3 base = mix(vec3(0.25, 0.0, 0.04), vec3(0.6, 0.02, 0.05), ndv);
    vec3 colour = base * (0.08 + ndl);

    // 2. Metallic flakes: a cell of the uv grid is one flake, a tiny mirror tilted at random.
    // Each glints when its own tilted normal reflects the light towards us.
    if (stage >= 2.0) {
        vec2 g = fuv * vec2(3.0, 1.0) * pc.flakeSize;
        vec2 cell = floor(g);
        vec3 tilt = vec3(hash(cell), hash(cell + 5.0), hash(cell + 11.0)) * 2.0 - 1.0;
        vec3 fn = normalize(n + 0.35 * tilt);
        float glint = pow(max(dot(fn, h), 0.0), 120.0);
        // The flakes also brighten the paint around the highlight, broadly, the way metallic
        // paint does even where no single flake is resolved.
        float sheen = pow(max(dot(n, h), 0.0), 12.0);
        colour += pc.sparkle * glint * vec3(1.0, 0.9, 0.8) + sheen * base * 1.5;
    }

    // 3. The clear coat: varnish over everything, a mirror whose strength follows Fresnel
    // (Schlick's approximation): a few percent face-on, nearly all of it at grazing angles.
    if (stage >= 3.0) {
        float fresnel = 0.04 + 0.96 * pow(1.0 - ndv, 5.0);
        vec3 r = reflect(-v, n);
        float highlight = pow(max(dot(n, h), 0.0), 800.0) * 20.0;
        colour = mix(colour, environment(r), pc.coat * fresnel) + pc.coat * highlight;
    }

    outColor = vec4(colour, 1.0);
}
```

- The **base coat** is diffuse colour whose hue deepens towards grazing angles.
- The **flakes** are cells of the uv grid, each a tiny mirror tilted at random; a flake glints
  when its own normal reflects the light to the eye, and a broad sheen around the highlight stands
  in for all the flakes too small to see. **flakes per tube** and **flake sparkle** control them.
- The **clear coat** is a mirror over everything, weighted by Schlick's Fresnel term: about four
  percent of the environment face-on, nearly all of it at the edges. Its environment is a
  procedural studio, a sky, a floor and two light strips. **clear coat** fades it.

## Principles of shading

ATI's *Principles of Shading* took a logo apart and shaded it again in six steps, from bare points
to bump maps and reflections, each step one idea added to the last. The box here does the same on
six tori side by side: points, flat facets, per-vertex lighting, per-pixel lighting, bump mapping
and an environment reflection. The tori are coarse on purpose, 32 by 16 quads, so the difference
between the second, third and fourth steps is easy to see. **step** shows one at a time, twice
the size, and **bump height** sets the relief of the last two. The
[replay](agent_transcripts.md#gpu_demo_shading_steps) sets it up:

```diffstatic_runner {data-lang=kotlin screenshot="assets/gpu_tech_demos/shading_steps.png" alt="six copper-coloured tori in a native render window, three across and two down, each tipped towards the viewer. Top left, only dots at the mesh vertices. Top middle, flat facets, each triangle one shade. Top right, smooth per-vertex lighting with a blotchy highlight. Bottom left, per-pixel lighting with a crisp white ring of highlight. Bottom middle, the same with raised bumps catching the light in a ring of glints. Bottom right, bumped and reflective, a pale sky and bright window mirrored across it, strongest towards the edges" wait="1" timeout="120" capture="native-window" native-wait-frames="6" trim-native=true graphics-context=true embed=true name="gpu-demos-shading-steps" max-width="700" macro-file="../../dev_docs/agents/transcripts/gpu_demo_shading_steps.yaml" capture-box="gpu_demo_shading_steps"}
// The controls; each push constant reads its variable every frame.
var step = 0.0
var bumps = 1.0

slider("step: all, or 1 to 6", min = 0.0, max = 6.0, step = 1.0, initialValue = step) { step = it }
slider("bump height", min = 0.0, max = 3.0, step = 0.05, initialValue = bumps) { bumps = it }

var module = moduleHere()
var m = Mesh()
module += "tori" to m
renderer += "shading steps" to module

val camera = Camera()
camera.at = vec(0.0, 0.0, 4.0)
camera.target = vec(0.0, 0.0, 0.0)
m.p = camera.p
m.m = camera.m
m.eye = { Vec4(camera.at.x.f, camera.at.y.f, camera.at.z.f, 1f) }
m.step = { step.toFloat() }
m.bumps = { bumps.toFloat() }

// Six coarse tori, coarse so that steps 2 and 3 show their triangles, each tipped towards the
// camera. Copy `k` is step `k`; the vertex shader places it.
val nu = 32
val nv = 16
val ring = 0.75
val tube = 0.32
val tip = 1.0
val perTorus = (nu + 1) * (nv + 1)
m.set(perTorus * 6, nu * nv * 2 * 6) {
    for (k in 1..6) {
        for (i in 0..nu) {
            for (j in 0..nv) {
                val u = 2 * PI * i / nu
                val v = 2 * PI * j / nv
                val nx = cos(v) * cos(u)
                val ny = sin(v)
                val nz = cos(v) * sin(u)
                val x = ring * cos(u) + tube * nx
                val y = tube * ny
                val z = ring * sin(u) + tube * nz
                // Tip the ring about x, so it is seen from above at an angle.
                pos.add(x, y * cos(tip) - z * sin(tip), y * sin(tip) + z * cos(tip))
                nor.add(nx, ny * cos(tip) - nz * sin(tip), ny * sin(tip) + nz * cos(tip))
                uv.add(i / nu.toDouble(), j / nv.toDouble())
                which.add(k.toDouble())
            }
        }
    }
    for (k in 0 until 6) {
        for (i in 0 until nu) {
            for (j in 0 until nv) {
                val a = k * perTorus + i * (nv + 1) + j
                val b = a + nv + 1
                tri.add(a, b, a + 1)
                tri.add(b, b + 1, a + 1)
            }
        }
    }
}

// Keyboard control over the camera, read from the renderer window (R resets it).
var kc by keyCamera(camera = camera)
```

All six use one mesh and one pair of shaders. Each torus carries its step number as the `which`
attribute; the vertex shader places it and works out step 3's lighting per vertex, and the
fragment shader branches on it:

```diffstatic {data-lang=glsl}
#version 450
layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    vec4 eye;
    float step;
    float bumps;
} pc;

layout(location = 0) in vec3 fpos;
layout(location = 1) in vec3 fnor;
layout(location = 2) in vec2 fuv;
layout(location = 3) in vec3 gouraud;
layout(location = 4) flat in float fwhich;
layout(location = 0) out vec4 outColor;

const float PI = 3.14159265;
vec3 light = normalize(vec3(-0.5, 0.7, 0.6));
vec3 albedo = vec3(0.45, 0.16, 0.04);

// A procedural relief, raised rings around the tube, and its slope in u and v.
vec2 bumpSlope(vec2 uv) {
    float a = uv.x * 2.0 * PI * 24.0;
    float b = uv.y * 2.0 * PI * 8.0;
    return vec2(cos(a) * sin(b) * 24.0, sin(a) * cos(b) * 8.0) * pc.bumps;
}

// What the mirror of step 6 sees: a sky over a dark floor, with one bright window.
vec3 environment(vec3 r) {
    vec3 sky = mix(vec3(0.03, 0.02, 0.02), vec3(0.45, 0.6, 0.8), smoothstep(-0.3, 0.5, r.y));
    return sky + vec3(3.0) * smoothstep(0.93, 0.97, dot(r, normalize(vec3(-0.6, 0.6, 0.5))));
}

void main() {
    float which = fwhich;
    vec3 v = normalize(pc.eye.xyz - fpos);
    vec3 n = normalize(fnor);

    // 1. Points: only the vertices, as dots.
    if (which < 1.5) {
        vec2 g = fuv * vec2(32.0, 16.0);
        if (length((fract(g + 0.5) - 0.5) / fwidth(g)) > 2.5) discard;
        outColor = vec4(albedo, 1.0);
        return;
    }
    // 2. Flat: one normal per triangle, from the triangle's own slope on screen.
    if (which < 2.5) {
        vec3 flatN = normalize(cross(dFdx(fpos), dFdy(fpos)));
        if (dot(flatN, v) < 0.0) flatN = -flatN;
        outColor = vec4(albedo * (0.1 + max(dot(flatN, light), 0.0)), 1.0);
        return;
    }
    // 3. Gouraud: lighting worked out at the vertices and blended across each triangle, so the
    // highlight is smeared and the facets still show in it.
    if (which < 3.5) {
        outColor = vec4(gouraud, 1.0);
        return;
    }
    // 5 and 6 tilt the normal by the relief, along the torus's own u and v directions.
    if (which > 4.5) {
        float u = fuv.x * 2.0 * PI;
        float w = fuv.y * 2.0 * PI;
        vec3 tu = vec3(-sin(u), 0.0, cos(u));
        vec3 tv = vec3(-sin(w) * cos(u), cos(w), -sin(w) * sin(u));
        vec2 s = bumpSlope(fuv) * 0.01;
        n = normalize(n - s.x * tu - s.y * tv);
    }
    // 4. Phong: the same lighting worked out per pixel, so the highlight is round and tight.
    vec3 h = normalize(light + v);
    vec3 colour = albedo * (0.1 + max(dot(n, light), 0.0)) + vec3(pow(max(dot(n, h), 0.0), 60.0));
    // 6. Reflection: a mirror term, strongest at grazing angles (Fresnel).
    if (which > 5.5) {
        float fresnel = 0.08 + 0.92 * pow(1.0 - max(dot(n, v), 0.0), 5.0);
        colour = mix(colour, environment(reflect(-v, n)), fresnel + 0.25);
    }
    outColor = vec4(colour, 1.0);
}
```

1. **Points** keep only the pixels near a vertex of the mesh, measured in window pixels with
   `fwidth`, so the dots stay the same size at any distance.
2. **Flat** shading lights each triangle once. The normal comes from the triangle itself, the cross
   product of how the position changes across the screen (`dFdx`, `dFdy`), so the mesh's smooth
   normals are ignored.
3. **Gouraud** shading works out the light at each vertex, in the vertex shader, and blends the
   colours across the triangle. The surface looks smooth, but a highlight smaller than a triangle
   smears or vanishes, and the facets still show in it.
4. **Phong** shading blends the normals instead and lights every pixel, so the highlight is round
   and tight even on this coarse mesh.
5. **Bump mapping** tilts each pixel's normal by the slope of a relief that is never built as
   geometry. The tilt runs along the torus's own u and v directions, worked out from the uv
   coordinates, which is the job a tangent frame does on an arbitrary mesh.
6. **Reflection** adds what a mirror at that pixel would see of a procedural sky, weighted by
   Fresnel so the edges reflect most.

## Where to go next

- [Field 4 Graphics](afield_four_graphics.md) teaches the modules, meshes, push constants and
  cameras every box here is built from.
- [Hölder dither](holder_dither.md) and [Engraved maps](engraved_atlas.md#cross-hatching-the-steepest-faces) hatch in
  image space and as plotter lines, the other two ways to draw tone with strokes.
- The [GPU Demo Gallery](https://gpu-demo-gallery.pages.dev/) has the original demos. Its Box of
  Smoke is next for this page.
