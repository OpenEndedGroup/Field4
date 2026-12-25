# Closures on the GPU: how it works, and how it was measured

The page for users is [`public/docs/closures_on_the_gpu.md`](../public/docs/closures_on_the_gpu.md). This
note is for whoever changes `src/jvmMain/kotlin/afield/graphics/closures/`.

## Where things are

- `ClosureValues.kt`: `GFloat`, `GVec2`, `GVec3` and the functions on them. Each operation writes one GLSL
  statement through SolidSL's `GlslWriter` and also carries its value in doubles, so the same lambda is
  traced and evaluated on the CPU. There is no expression tree.
- `ClosureRecord.kt`: `recordOf`, `evaluate`, `SolidExpr.toRecord()`. In record mode `GlslWriter` turns each
  number into `k[n]` and writes no comments, so the text is a key for the shape. Equal numbers are never
  merged: merging would make the shape depend on the values.
- `ClosureScene.kt`: the scene, its buffer and its include.
- `shaders.kt`: the `closures/` include, the buffer found by name (`closures_<scene>`) when a pipeline is
  bound, and `requestShaderUpdate`.
- `GlslParser.kt`: the CPU GLSL interpreter now reads a `switch` whose cases all return. The agreement test
  runs the generated include in it.

## The buffer

`[count]`, then ten floats for each drawing (shape tag, where its numbers start, shade tag, where they start,
opacity, step scale, ball centre x y z, ball radius or -1), then the numbers. It is rewritten whole in
a `geometryProducers` entry, after the frame's image is acquired, into a `perFrame` buffer.

Tags are never reused. A tag the running shader does not have falls to the `switch`'s `default`, which
returns a huge distance, so a new shape is missing, never wrong, until the background update is swapped in.

## What was measured (2026-12-25, Apple silicon, KosmicKrisp)

Compiles were counted from `LatencySpans` (`/api/perf/spans?since=`: `shader.compile`,
`pipeline.create`, `pipeline.update`), which knows nothing about `ClosureScene.compiles`. On the still life:

| what happened | fragment compiles | pipeline updates |
| --- | --- | --- |
| 12 s of animation | 0 | 0 |
| the dahlia from 144 petals to 89 wider ones | 0 | 0 |
| a pear leaned further | 0 | 0 |
| the heart's discs made square (a new shape) | 1 | 1 (282 ms) |

The first pipeline took 168 ms warm and 1.6 s on the first cold run.

`pack()`, which traces and packs a frame, takes a median of 2.2 ms for the meadow's 1,066 drawings and
31,357 floats, on a machine that was also running other builds. The meadow drew at 28 frames a second in
a 2000 × 1250 pixel window under the same load. That is the GPU: every pixel tests every drawing's ball.
Sorting drawings into screen tiles first is the obvious next step if someone needs thousands.

## Traps

- **`prop<ClosureScene<GVec2>>` does not resolve** in a box, because a `prop`'s type argument is written
  into a preamble without the box's imports. `Closures2D` and `Closures3D` exist for that.
- **The include is expanded when the shader's box compiles**, before that box runs. So the scene has to be made
  in a box above it, not in the same box.
- **3D needs `_along`.** Marching against the whole list ran at about 4 frames a second at 4112 × 2524.
  Picking each ray's drawings first, and taking the normal from the drawing that was hit, brought a 2400 × 1500
  window to between 50 and 110.
- **The window's viewport is y-up**, unlike a render target's.
- **`wait-native-renderer --frames N` returns early** on a renderer that is already running. Use `sleep`
  between an edit and reading the counters.
