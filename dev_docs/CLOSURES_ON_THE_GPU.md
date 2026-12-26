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
- `ClosureIndex.kt`: what lets a shader find the drawings near a point. Built on the CPU at each pack.
- `ClosureSceneGpuSmoke.kt` (`four.closures.gpu`): every search in the include against a loop over everything, a
  ray that meets 40 drawings, and a scene that outgrows its buffer. `ClosureSceneBench.kt` made the tables below.
- `shaders.kt`: the `closures/` include, the buffer found by name (`closures_<scene>`) when a pipeline is
  bound, and `requestShaderUpdate`.
- `GlslParser.kt`: the CPU GLSL interpreter now reads a `switch` whose cases all return. The agreement test
  runs the generated include in it.

## The buffer

`[count]`, then ten floats for each drawing (shape tag, where its numbers start, shade tag, where they start,
opacity, step scale, ball centre x y z, ball radius or -1), then nine places that say where the parts of the index
are (`_place(0..8)`), then the index, then the numbers. It is rewritten in a `geometryProducers` entry, after the
frame's image is acquired, into a `perFrame` buffer. An image's buffer that already holds the current version (all
boxes `still`) is left alone.

The buffer grows by `realloc`. Descriptors are pushed at each draw, so nothing is recompiled. `capacity` is only
the size it starts with. Integers travel as floats, so a scene stops at 2^24 floats: then the last frame that
fitted stays on screen and the error is printed once, and the scene goes on as soon as the drawings fit again.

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

## Thousands of drawings (2026-12-26)

Before this, `_nearest` and `_along` tested the ball of every drawing, `_along` kept at most 32 of what it found
and silently dropped the rest, and a scene larger than `capacity` threw in its producer and never drew again, even
after its box was run with a larger one. The smoke on the old code fails three ways: a ray through 40 balls gets
the wrong nearest, 100 discs in a buffer for one throw, and they still throw after asking for more.

### The index

- **A tree** of boxes around the balls, for `_nearest` and `_along`. Drawings are sorted along a Morton curve
  and split at the median, with up to 4 in a leaf. Nodes are written depth first with a skip link, so the shader
  needs one integer and no stack.
- **Squares**, for `_first`/`_next` and `_last`/`_previous` in a flat scene. Painting needs the drawings *in
  order*, and a tree gives them in the wrong one. Each square of a pyramid has a sorted list of the drawings whose
  ball comes within half its width. A query takes the finest level whose reach covers its margin and reads one
  list.
- **Drawings with no ball** have a list of their own, merged in order into every search, so they are always drawn.

A ray that meets more than `_room` drawings gets the true count back, and `_nearest(p, found, count, which)` then
searches the whole tree. It is slower and right. `along =` sets the room.

### What was tried or considered and not used

- *A grid of screen tiles* (as the splats do): needs the camera, and a closure scene does not know the shader's.
  A reflection or shadow ray, or a second view, would need another set.
- *A GPU neighbour grid*: balls in one scene differ in size by a hundred times, and it needs a dispatch before
  the draw that whoever writes the shader would have to schedule.
- *The balls copied into the squares' lists*, to save a read: no gain, and four times the floats.
- *A reach of 1 or 1/4 of a square* rather than 1/2: both slower.
- *A larger default room than 32*: a 256-entry array made each ray 2 to 3 times slower even when nearly empty.

### GPU time

`ClosureSceneBench`, on an Apple silicon laptop with KosmicKrisp, 1000 × 625 pixels in a compute shader. GPU
timestamps read 0 inside compute passes on this driver (`GEZIRA_GPU_TIMING.md`), so a time is the difference
between frames that do the work 2k times and k times, divided by k. Before and after took turns in one process, but
**the machine had a load average of 56 to 70 from other builds**: trust the ratios more than the milliseconds.
"Looked at" counts tested balls and visited nodes or list entries, per pixel.

| flat scene | drawings | every drawing | `first`, `next` | `last`, `previous` until covered |
| --- | --- | --- | --- | --- |
| meadow | 984 | 6.8 ms, 984 | 1.6 ms, 57 | 1.4 ms, 49 |
| | 3,977 | 27.1 ms, 3,977 | 6.8 ms, 228 | 4.1 ms, 136 |
| | 15,990 | 119 ms, 15,990 | 28.9 ms, 797 | 11.9 ms, 326 |
| meadow, stems with a ball | 984 | 5.6 ms, 984 | 1.2 ms, 38 | 1.2 ms, 33 |
| | 3,977 | 26.8 ms, 3,977 | 4.3 ms, 147 | 2.4 ms, 80 |
| | 15,990 | 110 ms, 15,990 | 27.2 ms, 575 | 5.6 ms, 188 |
| confetti (small discs) | 1,000 | 6.4 ms, 1,000 | 0.10 ms, 13 | 0.09 ms, 11 |
| | 4,000 | 20.9 ms, 4,000 | 1.0 ms, 41 | 0.8 ms, 34 |
| | 16,000 | 116 ms, 16,000 | 3.6 ms, 141 | 2.7 ms, 122 |

The meadow gains least because its petals really overlap: at 15,990 a pixel is inside 583 balls (241 once the
stems have one), and `first`/`next` must call them all. `first`/`next` gives the same picture as every drawing,
to the bit. Stopping when covered differs by at most 1 in 255.

| solid scene (pebbles, sphere traced) | 1,000 | 4,000 | 16,000 |
| --- | --- | --- | --- |
| every drawing at each step | 131 ms | 596 ms | 3,269 ms |
| the old `_along`, 32 kept | 11.9 ms, 1,054 | 39.6 ms, 4,059 | 155 ms, 16,068 |
| the new `_nearest` alone | 54.7 ms, 2,849 | 137 ms, 5,165 | 304 ms, 8,603 |
| the new `_along`, then `_nearest` | 7.5 ms, 357 | 12.6 ms, 583 | 25.5 ms, 975 |

`_along` pictures are identical to an unlimited list for each ray. They are not identical to calling `_nearest` over
everything at each step, before or after: a ray then takes other steps and stops elsewhere within its own hit
threshold.

### CPU time

`pack()` in ms, same machine and load: one thread, then several, then how much of that is the index, then all
`still`.

| | 1,000 | 4,000 | 16,000 | index, 16,000 | still, 16,000 |
| --- | --- | --- | --- | --- | --- |
| meadow | 5.7, 6.9 | 17.9, 9.5 | 71.4, 31.1 | 4.5 | 0.27 |
| meadow, stems with a ball | 9.5, 12.6 | 11.3, 7.3 | 94.7, 41.9 | 5.1 | 0.19 |
| confetti | 2.8, 2.4 | 12.5, 6.8 | 28.6, 23.9 | 5.0 | 0.19 |
| pebbles | 7.3, 5.4 | 12.2, 9.6 | 68.8, 36.8 | 2.1 | 0.11 |

On a quieter machine 16,000 took 20 to 22 ms. Tracing is the larger part. A drawing cannot be skipped
because "nothing changed": the lambda is a new object each frame, and what it captured is only known by calling
it. So the box says it, with `drawInto(scene, still = true)`.

A box with 512 drawings or more has its closures traced by several threads. Closures are called on other threads
then, with `Box.context` set. If one throws there, the box is traced again on one thread, which gives the error
its usual place.

## Traps

- **`prop<ClosureScene<GVec2>>` does not resolve** in a box, because a `prop`'s type argument is written
  into a preamble without the box's imports. `Closures2D` and `Closures3D` exist for that.
- **The include is expanded when the shader's box compiles**, before that box runs. So the scene has to be made
  in a box above it, not in the same box.
- **3D wants `_along`.** `_nearest` over everything walks the tree at every step of the march. Asking once for each
  ray is 7 to 12 times faster in the table above. Take the normal from the drawing that was hit.
- **A new `perFrame` buffer holds garbage** until its image is first written. A shader that walks an index of
  garbage can hang the GPU, so a buffer is created with an empty scene in it and every loop in the include is bounded.
- **The CPU GLSL interpreter has no arrays and does not copy `inout` back.** That is why the include's search
  state is in globals, and why `ClosureIndexTest` turns the `at` cursor into one.
- **The window's viewport is y-up**, unlike a render target's.
- **`wait-native-renderer --frames N` returns early** on a renderer that is already running. Use `sleep`
  between an edit and reading the counters.
