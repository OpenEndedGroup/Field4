# Paint pigments in shaders

How `pigmentsHere("paint") { [...] }` and `#include "pigments/paint"` are built, for whoever changes
`src/jvmMain/kotlin/afield/graphics/paint/ShaderPigments.kt`. How to use them is in
[Paint in a shader](../../public/docs/watercolor.md#paint-in-a-shader).

## One formula

The colour of a layer is Kubelka–Munk per channel, for integrated absorption `k`, scattering `s`
and a ground reflectance `g`. The usual form (`km_layer` in `aqueous.rs`, and the copy that
`implicit_painting` used to hold) divides by `s`, so it needs a threshold and a second formula for a
dye. Multiplied through by `s` it does not:

    b = sqrt(k (k + 2 s))      t = tanh(b) / b
    R = (g + t (s - g (k + s))) / (1 + t (k + s - g s))

`s = 0` gives `g exp(-2 k)`, and `k = 0` gives the layer that only scatters. Below `b = 0.05`, `t` is
the start of its series. `tanh` is written with `exp(-2 b)`, so a thick layer cannot overflow.

`LAYER` is that formula as a closure on `GVec3`. Kotlin (`WaterPaint.over`, `ShaderPigments.over`)
evaluates it and the shader is given the GLSL it is traced to, so there is no second copy in Field.
The engine's own stays in Rust. `PaintNative.kmLayers` calls it, for the tests.

## How far apart the three are

Largest difference in linear reflectance (0 to 1), over 65,536 random layers in each of four
palettes of twelve pigments: amounts from 0.001 to 30 µg/mm², `Watercolors` and made-up pigments,
random grounds (`four.pigments.gpu`, Apple silicon, KosmicKrisp).

| | |
| --- | --- |
| GPU against the engine | 9.3e-6 |
| GPU against Kotlin | 1.2e-6 |
| absorption counted once and not twice, against the engine (deliberately wrong) | 0.25 |

One step of an 8-bit channel is 3.9e-3.

Two things differ by more, and neither can be reached with `Watercolors` or `WaterPigment.of`, which
always absorb a little:

- `km_layer` returns 1 for `k = 0` with `s >= 1e-5`, whatever the ground, because `coth` is
  taken as 0 at `b = 0`. The right answer is `(g + s (1 - g)) / (1 + s (1 - g))`. A `WaterPigment`
  made by hand with no absorption in a channel would come out white in that channel on a sheet.
- The old copy in `implicit_painting` had no limit on `tanh`'s argument.

In `implicit_painting` the old formula and the new one, evaluated side by side in the fragment shader,
differ by at most 6e-7 over a whole frame, so the picture is the same.

## Units and colour

Amounts are µg/mm². `sheet.waterMap(WaterMap.Pigment)` is in the same unit, and a wash's is its
concentration in µg/mm³ times its depth in mm. The shader's ground and result are linear light. The
Kotlin functions take and return sRGB, because an FLine's colour is.

## The buffer

The include, the buffer and the lookup are those of `closures/` and `maps/`: `RecordBuffer`,
`Served` and `Named`, at binding 58 (closures have 56 and maps 57). The buffer holds a `vec4` a
pigment and is written before each frame. The number of pigments is in the GLSL, so changing it
compiles the shaders again, in the background. A shader keeps running with its last program
until then.

A palette belongs to the box that made it and is released when the box is deleted, or when the
same box makes another by that name (`ReleasePolicy.KEYED`). It is not released when the box is run
again: a fragment run in the palette's box would otherwise take the pigments from under a shader that is
drawing with them.

## On black

The engine makes `k` and `s` from a colour, a strength and an opacity (`AqPigment::new`): `k / s` is
the colour's own ratio divided by the opacity. So opacity 1 is the only one whose thick paint is the
colour asked for. Below 1 it is darker, above 1 paler. What shows on black depends on `s` alone, and
`s` is `strength * opacity / (the colour's mean ratio)`. For a fixed strength it therefore varies a hundredfold
between colours: a white and an orange need strengths of 0.02 and 67 to scatter alike.
`Gouaches.of` takes opacity 1 and solves for the strength that gives `s = 4` per µg/mm², which covers black
at about 1 µg/mm². The 4 and the eight colours were chosen by looking.

## Running one box while its neighbours draw

`pigment_shaders` has the simulation in one box and the shader that samples it in the box beneath. A
module looks its textures up by name once, when it is built, so running the simulation again used to
leave the shader sampling images that had been released: a blank picture, Vulkan messages, and possibly a
crash. A texture found in another box is now looked up again at every bind (`NeighbourTexture.kt`).
A replacement that doesn't fit the descriptor is ignored, and when the texture is released with nothing to
replace it the shader samples transparent black. A box's own textures are still held as they were
found, because a box may put several under one name in turn.

Deleting a simulation's box used to crash Field, with or without a neighbour. Its images and
pipelines were released but its pass stayed in the renderer's `preTargets`. The simulations in
`simulation/agents` now put themselves there with `putOwned`, which takes them out again.

## Cost

Frame time of a fragment shader that lays 400 layers at every pixel of an 1800 × 1200 window, on an
M1 Max with KosmicKrisp and other work running on the machine:

| pigments | frame, ms | one layer, ms |
| --- | --- | --- |
| 3 | 24 | 0.06 |
| 6 | 35 | 0.09 |
| 12 | 54 | 0.14 |

The same loop without paint keeps to the run loop's 14 ms. The last column is the whole frame divided by 400, so
it is an upper bound.
