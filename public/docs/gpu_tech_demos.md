# Classic GPU tech demos

Between about 1998 and 2006 every new graphics card shipped with a demo, and each demo was really
one technique: fur drawn as a stack of transparent slices, a pencil drawing that shades itself, the
three coats of a car's paint. They are still the clearest way into those techniques, and each is
small enough to write as one box beneath a renderer. The
[GPU Demo Gallery](https://gpu-demo-gallery.pages.dev/) collects the original NVIDIA and ATI demos
and is where this page started; the shaders here are new implementations of the published
techniques and use none of the demos' art.

Every box on this page runs beneath a renderer, the way the lessons in
[Field 4 Graphics](afield_four_graphics.md) do: a `moduleHere()` with the box's own `vertex` and
`fragment` shaders, one `Mesh`, a `Camera` whose matrices feed the `p` and `m` push constants, and
sliders that each feed one more push constant. The mesh is the same generated torus in all three, so
the difference between them is all in the shaders. Each box also has `keyCamera`, so the camera
moves with the keyboard while the render window has focus.

## Shell fur

NVIDIA's Wolfman and the ATI bear drew fur as *shells*: the same surface drawn many times, each
copy pushed a little further out along its normals. A strand of hair is then not geometry at all.
Each shell draws a thin slice through every strand, and a stack of thirty slices reads as a coat.

The box builds 64 copies of the torus up front and gives every vertex a `shell` number; the vertex
shader pushes shell `s` out by `s / shells` of the fur length and drops it a little for gravity,
and sends any shell past the **shells** slider outside the clip volume, so the slider changes the
count without rebuilding the mesh. The [replay](agent_transcripts.md#gpu_demo_fur) sets the box up
beneath a renderer:

```diffstatic_runner {data-lang=kotlin screenshot="assets/gpu_tech_demos/fur.png" alt="a native render window holding a torus covered in short light brown fur, seen from above and in front. The coat is dense and visibly made of separate strands: their tips catch the light on the upper left and the roots are darker, and along the outline single hairs stand out against the black background" wait="1" timeout="120" capture="native-window" native-wait-frames="6" trim-native=true graphics-context=true embed=true name="gpu-demos-fur" max-width="700" macro-file="../../dev_docs/agents/transcripts/gpu_demo_fur.yaml" capture-box="gpu_demo_fur"}
// The controls; each push constant reads its variable every frame.
var shells = 32.0
var furLength = 0.12
var density = 120.0
var gravity = 0.6

slider("shells", min = 1.0, max = 64.0, step = 1.0, initialValue = shells) { shells = it }
slider("fur length", min = 0.0, max = 0.3, step = 0.005, initialValue = furLength) { furLength = it }
slider("strand density", min = 10.0, max = 300.0, step = 1.0, initialValue = density) { density = it }
slider("gravity", min = 0.0, max = 2.0, step = 0.05, initialValue = gravity) { gravity = it }

var module = moduleHere()
var m = Mesh()
module += "fur" to m
renderer += "shell fur" to module

val camera = Camera()
camera.at = vec(0.0, 1.1, 1.7)
camera.target = vec(0.0, 0.0, 0.0)
m.p = camera.p
m.m = camera.m
m.shells = { shells.toFloat() }
m.furLength = { furLength.toFloat() }
m.density = { density.toFloat() }
m.gravity = { gravity.toFloat() }

// A torus, u around the ring and v around the tube, copied 64 times: copy `s` is shell `s`.
val maxShells = 64
val nu = 96
val nv = 48
val ring = 0.75
val tube = 0.32
val perShell = (nu + 1) * (nv + 1)
m.set(perShell * maxShells, nu * nv * 2 * maxShells) {
    for (s in 0 until maxShells) {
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
                shell.add(s.toDouble())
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
layout(location = 3) in float shell; // which copy of the surface this vertex belongs to, 0 is the skin

layout(push_constant) uniform Push {
    mat4 p;
    mat4 m;
    float shells; // how many shells to draw, of the mesh's 64
    float furLength; // distance from the skin to the outermost shell
    float density; // strands per unit of uv
    float gravity; // how far the tips droop
} pc;

layout(location = 0) out vec3 fnor;
layout(location = 1) out vec2 fuv;
layout(location = 2) out float h;

void main() {
    if (shell >= pc.shells) {
        // A shell beyond the slider: put it outside the clip volume so it draws nothing.
        gl_Position = vec4(2.0, 2.0, 2.0, 1.0);
        return;
    }
    // h runs 0 at the skin to 1 at the outermost shell drawn.
    h = shell / max(pc.shells - 1.0, 1.0);
    // Each shell is the skin pushed out along its normal, and pulled down a little more the
    // further out it is, so the strands bend under gravity.
    vec3 p = pos + nor * pc.furLength * h - vec3(0.0, pc.gravity * pc.furLength * h * h, 0.0);
    fnor = nor;
    fuv = uv;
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
    float shells;
    float furLength;
    float density;
    float gravity;
} pc;

layout(location = 0) in vec3 fnor;
layout(location = 1) in vec2 fuv;
layout(location = 2) in float h;
layout(location = 0) out vec4 outColor;

float hash(vec2 c) {
    return fract(sin(dot(c, vec2(127.1, 311.7))) * 43758.5453);
}

void main() {
    // The uv plane is cut into cells, one strand per cell. A strand is a disc around a jittered
    // point in its cell, and it gets thinner towards its tip.
    vec2 g = fuv * vec2(2.0, 1.0) * pc.density;
    vec2 cell = floor(g);
    vec2 centre = vec2(hash(cell), hash(cell + 17.0)) * 0.6 + 0.2;
    float strandLength = 0.4 + 0.6 * hash(cell + 3.0); // strands are not all the same length
    float radius = 0.45 * (1.0 - h / strandLength);
    if (h > 0.0 && (h > strandLength || distance(fract(g), centre) > radius)) discard;

    // Light from the upper left. Roots are darker than tips: self-shadowing inside the coat.
    vec3 n = normalize(fnor);
    float diffuse = clamp(dot(n, normalize(vec3(-0.5, 0.8, 0.6))) * 0.7 + 0.3, 0.0, 1.0);
    float occlusion = mix(0.25, 1.0, h);
    vec3 tint = mix(vec3(0.35, 0.18, 0.08), vec3(0.95, 0.72, 0.45), hash(cell + 9.0) * 0.4 + h * 0.6);
    outColor = vec4(tint * diffuse * occlusion, 1.0);
}
```

**strand density** sets how many cells there are, and **fur length** and **gravity** move the
shells. With few shells the slices show as separate layers, which is the technique's one artifact;
the original demos added *fins*, quads standing up along the silhouette, to hide it at grazing
angles, and this box does not have them yet.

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

```diffstatic_runner {data-lang=kotlin screenshot="assets/gpu_tech_demos/hatching.png" alt="a native render window holding a torus drawn in black pen strokes on cream paper, lit from the left. On the lit left side there are only a few long strokes running around the ring; towards the right and inside the hole the strokes get closer together and a second set crosses them, so the shadowed side reads as a dark crosshatch" wait="1" timeout="120" capture="native-window" native-wait-frames="6" trim-native=true graphics-context=true embed=true name="gpu-demos-hatching" max-width="700" macro-file="../../dev_docs/agents/transcripts/gpu_demo_hatching.yaml" capture-box="gpu_demo_hatching"}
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

## Where to go next

- [Field 4 Graphics](afield_four_graphics.md) teaches the modules, meshes, push constants and
  cameras every box here is built from.
- [Hölder dither](holder_dither.md) and [Engraved maps](engraved_atlas.md#cross-hatching-the-steepest-faces) hatch in
  image space and as plotter lines, the other two ways to draw tone with strokes.
- The [GPU Demo Gallery](https://gpu-demo-gallery.pages.dev/) has the original demos. Its Box of
  Smoke and "Principles of Shading" are next for this page.
