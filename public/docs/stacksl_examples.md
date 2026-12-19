# StackSL examples

`uv fbm palette saturate` is a complete StackSL program: four words, lowered to GLSL. Assign that string to a shader module's slot while the window is up and the picture changes without a teardown. That is the shape the language is built around: short enough to type into something already running, and forgiving enough that a mutation makes a strange image rather than a compile error.

Each section below puts a short program next to the image or clip it renders. The words, their stack signatures and the arity conventions are in the [StackSL cheatsheet](stacksl_cheatsheet.md); driving the language from Kotlin and [mutating it under a search loop](#notes-for-llms-and-genetic-search) come at the end.

To write StackSL in conversation with AI4, with the program running live in a window and tools that check and record each change, see [Talking a shader into existence](stacksl_conversation.md).

Every stack value is a `vec4`. Numbers become `vec4(n)`, swizzles repack into `vec4`, and most operators work component-wise. In a Field box the program text lives in the `stackSL` property, saved beside the document as a `.stacksl` file.

## Rendered gallery

Each program below runs in a fullscreen fragment shader that passes it
`vec4(uv, hash, time)`, and the image is what the same program shows in a
window. Every program is a box in one Field document, the
[`stacksl_gallery`](agent_transcripts.md#stacksl_gallery) starting point, which you can browse
here: each box holds the StackSL, a fullscreen `fragment` and `vertex`, and the
`code` that binds `module.program = stackSL`.

<iframe
  src="offline.html?file=assets/stacksl_gallery/metadata.edn"
  title="StackSL gallery workspace"
  style="width:100%; height:560px; border:1px solid #444; border-radius:8px; background:#111;"
  loading="lazy"
  allowfullscreen>
</iframe>

<!--
FIELD_TEST
id: docs.stacksl.gallery
runner: backdoor-box
graphicsContext: true
tags: [docs, stacksl, shaders, graphics]
timeoutSec: 300
execution: launch
waitSec: 45.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-stacksl-gallery-hero.png
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/stacksl/_gallery-hero.png" source-image="/tmp/docs-stacksl-gallery-hero.png" wait="45.0" timeout="300" execution="launch" embed=false graphics-context=true name="stacksl-gallery" hidden=true fabricate-scene="stacksl-gallery"}

```

**Normalized coordinates** — the initial stack value, clamped.

![StackSL, normalized coordinates: a square filled by a smooth two-axis ramp with no texture in it at all. Black at the bottom-left corner, lifting quickly into olive, saturated red along the bottom edge to the right, saturated green up the left edge to the top, and yellow where the two meet at top-right — u read out as the red channel and v as the green](assets/stacksl/stacksl-uv-coordinates.png)

```diffstatic {data-lang=stacksl}
uv saturate
```

**FBM into a cosine palette** — distort coordinates, make a scalar field, color it.

![StackSL: FBM into a cosine palette](assets/stacksl/stacksl-fbm-palette.png)

```diffstatic {data-lang=stacksl}
uv 5.0 *
time 0.12 *
+
fbm
palette
saturate
```

**Centered soft ring** — `pulse` around a radius.

![StackSL: centered soft ring](assets/stacksl/stacksl-soft-ring.png)

```diffstatic {data-lang=stacksl}
p length 0.5 0.08 pulse white *
```

**Kaleidoscope and twist** — domain transforms stacked before the field.

![StackSL: kaleidoscope and twist](assets/stacksl/stacksl-kaleido-twist.png)

```diffstatic {data-lang=stacksl}
p 6 kaleido
1.7 twist
3.0 *
fbm
palette
saturate
```

**Polar warp through a sigmoid** — rotate in polar space, then shape.

![StackSL: polar warp through a sigmoid](assets/stacksl/stacksl-polar-sigmoid.png)

```diffstatic {data-lang=stacksl}
p polar
dup y 0.2t + >y
cart
fbm
sigmoid
palette
```

**Ramp, posterize, bias** — quantized shaping.

![StackSL: ramp, posterize, bias](assets/stacksl/stacksl-posterize-shaper.png)

```diffstatic {data-lang=stacksl}
uv 5 * fbm
0.2 0.8 ramp
6 posterize
0.62 bias
palette
```

**Frequency modulation** — a compact phase modulator.

![StackSL, frequency modulation: a dense plaid in magenta, cyan, cream and deep blue. Broad vertical and horizontal bands cross at right angles over the whole square, each band edged in its complement so the weave reads as woven rather than printed; towards the bottom-left corner the spacing tightens and the crossings break up into fine diagonal moiré](assets/stacksl/stacksl-fm-palette.png)

```diffstatic {data-lang=stacksl}
uv 14.0 * time +
fm
palette
```

**Reusable definitions** — `warp` and `field` become prefixed GLSL functions.

![StackSL, reusable definitions: a soft out-of-focus field in burnt orange, violet and blue. Broad violet and blue bars lie across the upper third, orange smears run down the right-hand side, and nothing in it has a hard edge](assets/stacksl/stacksl-definitions.png)

```diffstatic {data-lang=stacksl}
: warp
  drop uv 6.0 * time + sin
  0.35 *
  uv +
;

: field
  warp fbm
;

field palette saturate
```

**One subroutine, two coordinates** — call `ridge` twice and blend.

![StackSL: one subroutine, two coordinates](assets/stacksl/stacksl-subroutine-ridges.png)

```diffstatic {data-lang=stacksl}
: ridge
  fbm 0.45 0.08 pulse
;

p 5.0 * 0.2t + ridge
p 7.0 * 0.13t - ridge
0.5 * +
palette
```

**Perturb lightness in OKLab** — do the math in a perceptual space, return to RGB.

![StackSL: perturb lightness in OKLab](assets/stacksl/stacksl-oklab-shift.png)

```diffstatic {data-lang=stacksl}
uv 5.0 * fbm palette
rgb2oklab
time sin 0.05 * 0 0 0 vec4
add
oklab2rgb
saturate
```

**RYB paint mixing** — treat the value as red/yellow/blue and convert.

![StackSL: RYB paint mixing](assets/stacksl/stacksl-ryb-paint.png)

```diffstatic {data-lang=stacksl}
uv 0.5 + ryb saturate
```

**Explicit color grade** — lift/gain/gamma over an FBM palette.

![StackSL: explicit color grade](assets/stacksl/stacksl-grade-fields.png)

```diffstatic {data-lang=stacksl}
uv 6.0 * fbm palette
0.02 0.00 -0.01 0.0 vec4
1.15 1.05 0.95 1.0 vec4
0.85 0.95 1.10 1.0 vec4
grade
saturate
```

**Directional phasor noise** — `phacelle` builds oriented cellular structure.

![StackSL: directional phasor noise](assets/stacksl/stacksl-phasor-noise.png)

```diffstatic {data-lang=stacksl}
p 40 * phacelle palette saturate
```

**Radial standing waves** — a wave modifier driven by radius.

![StackSL: radial standing waves](assets/stacksl/stacksl-radial-waves.png)

```diffstatic {data-lang=stacksl}
p ]wr14 palette saturate
```

**Mirrored tiling** — `mirror` folds coordinates into a symmetric weave.

![StackSL, mirrored tiling: the same orange, violet and blue material folded into a kaleidoscopic lattice, roughly two blocks across and two down. Each block is mirrored about its own vertical and horizontal axis, so where two tiles meet the pattern runs straight through the join instead of jumping](assets/stacksl/stacksl-mirror-tiles.png)

```diffstatic {data-lang=stacksl}
uv 4 * mirror fbm palette saturate
```

**Tiled repetition** — `tile` wraps coordinates into a repeating grid.

![StackSL, tiled repetition: a 3 by 3 grid of the same orange-and-violet cloud, copied rather than mirrored. Every tile is identical, and because the cloud does not wrap, the tile edges show as hard vertical and horizontal seams where the pattern jumps back to its start](assets/stacksl/stacksl-tiled-grid.png)

```diffstatic {data-lang=stacksl}
uv 3 tile fbm palette saturate
```

**Hard threshold mask** — a two-tone cut of the noise field.

![StackSL: hard threshold mask](assets/stacksl/stacksl-hard-threshold.png)

```diffstatic {data-lang=stacksl}
uv 5 * fbm 0.45 threshold orange * saturate
```

**Custom cosine palette** — supply `t a b c d` for your own color scheme.

![StackSL: custom cosine palette](assets/stacksl/stacksl-custom-palette.png)

```diffstatic {data-lang=stacksl}
uv 3 * fbm
0.5 0.5 0.5 1 vec4
0.5 0.5 0.5 1 vec4
1.0 1.0 1.0 1 vec4
0.0 0.33 0.67 1 vec4
palette
```

**Sigmoid contrast** — push the field through a logistic S-curve.

![StackSL, sigmoid contrast: the same noise with its midtones squeezed out. Instead of a gradient there are two territories with a grainy border between them — warm tan and orange filling the lower left, cold mid-blue and white the upper right — and a thin violet seam where the field passes quickly through the middle of the palette](assets/stacksl/stacksl-sigmoid-punch.png)

```diffstatic {data-lang=stacksl}
uv 4 * fbm 8 sigmoid palette saturate
```

**Twisted swirl** — rotate coordinates by radius before the field.

![StackSL, twisted swirl: the orange, violet and blue field wound around the centre of the square. Broad burnt-orange arms, parted by violet bands, turn out of a tan core, a blue wedge fills the top-right corner and runs down the right edge, and the shear is plainly strongest near the middle and slackens towards the edges](assets/stacksl/stacksl-twist-swirl.png)

```diffstatic {data-lang=stacksl}
p 5.0 twist fbm palette saturate
```

**Log-spiral flow** — `spiral` twists by radius and log-radius.

![StackSL, log-spiral flow: a tighter coil than the twist above. Orange and violet bands wind inward to a small eye a little right of centre, the turns getting closer together all the way in, while a broad blue arc sweeps around the outside from the upper left down to the lower right](assets/stacksl/stacksl-spiral-flow.png)

```diffstatic {data-lang=stacksl}
p 3 spiral fbm palette saturate
```

**Single-octave value noise** — `noise` is smoother/blockier than `fbm`.

![StackSL: single-octave value noise](assets/stacksl/stacksl-value-noise.png)

```diffstatic {data-lang=stacksl}
uv 6 * noise palette saturate
```

**Sample-and-hold blocks** — `sh` steps a hashed value across space.

![StackSL, sample-and-hold blocks: the square filled edge to edge with vertical stripes of flat colour — orange, pale blue, cream, mid blue and deep violet — a few pixels to a few dozen pixels wide and irregularly spaced. There is no gradient anywhere inside a stripe, which is the quantisation the operator performs made visible](assets/stacksl/stacksl-sample-hold.png)

```diffstatic {data-lang=stacksl}
uv 6 * ]sh10 palette saturate
```

**Word references** — `'ridge ... apply` inlines a named word as a value.

![StackSL, word references: a high-contrast two-level field that reads like a map. Broad flat cream plateaus take most of the square, and between them run narrow channels of white and pale blue, outlined in navy, fringed with brown and branching like coastline. All of the fine structure sits on the boundaries; the interiors are empty](assets/stacksl/stacksl-word-reference.png)

```diffstatic {data-lang=stacksl}
: ridge fbm 0.42 0.08 pulse ;
'ridge p 5 * apply palette saturate
```

**Local marks** — `=c` names a value, reused twice without a definition.

![StackSL, local marks: a grainy cloud, mostly mid and pale blue, with warm orange breaking through at the left edge and along the bottom and violet where the two meet. The grain is finer and noisier than the smooth swirls earlier in the gallery, and the light and dark regions run diagonally across the square](assets/stacksl/stacksl-local-marks.png)

```diffstatic {data-lang=stacksl}
uv 8 * =c
c fbm
c 0.35 + fbm
0.5 mix
palette saturate
```

**Sine stripes** — a plain function of `uv.x` colored by the palette.

![StackSL, sine stripes: evenly spaced vertical bands across the square. Each is a broad pale blue centre falling away through cream and orange to a thin dark violet edge, symmetric about its own middle, with about seven repeats visible — a sine read straight into the palette, so the spacing never varies](assets/stacksl/stacksl-stripe-bands.png)

```diffstatic {data-lang=stacksl}
uv x 18 * sin 0.5 + 0.5 * palette saturate
```

**Contrast and tone map** — grade the palette output.

![StackSL: contrast and tone map](assets/stacksl/stacksl-tonemap-grade.png)

```diffstatic {data-lang=stacksl}
uv 5 * fbm palette 1.7 contrast tonemap saturate
```

## Animated

A program that reads time (`time`, or `input.w`) animates. These clips are the
same fullscreen shader with time running.

<!--
FIELD_TEST
id: docs.stacksl.animations
runner: backdoor-box
graphicsContext: true
tags: [docs, stacksl, shaders, graphics, video]
timeoutSec: 600
execution: launch
waitSec: 120.0
expect:
  allowMissingOutput: true
  image:
    path: /tmp/docs-stacksl-animations-hero.png
-->
```diffstatic_runner {data-lang=kotlin screenshot="assets/stacksl/_animations-hero.png" source-image="/tmp/docs-stacksl-animations-hero.png" wait="120.0" timeout="600" execution="launch" embed=false graphics-context=true name="stacksl-animations" hidden=true fabricate-scene="stacksl-animations"}

```

**FBM drifting through a palette** — `uv 5.0 * time 0.12 * + fbm palette saturate`

<video src="assets/stacksl/stacksl-fbm-palette.mp4" autoplay loop muted playsinline
       style="width:100%;max-width:512px;border-radius:8px;border:1px solid #333;">
</video>

**Frequency modulation** — `uv 14.0 * time + fm palette`

<video src="assets/stacksl/stacksl-fm-palette.mp4" autoplay loop muted playsinline
       style="width:100%;max-width:512px;border-radius:8px;border:1px solid #333;">
</video>

**Polar rotation** — `p polar ... 0.2t ... cart fbm sigmoid palette`

<video src="assets/stacksl/stacksl-polar-sigmoid.mp4" autoplay loop muted playsinline
       style="width:100%;max-width:512px;border-radius:8px;border:1px solid #333;">
</video>

**Definitions warping over time** — `warp` folds `time` into a sine domain offset

<video src="assets/stacksl/stacksl-definitions.mp4" autoplay loop muted playsinline
       style="width:100%;max-width:512px;border-radius:8px;border:1px solid #333;">
</video>

**Drifting ridges** — one subroutine sampled at two time-shifted coordinates

<video src="assets/stacksl/stacksl-subroutine-ridges.mp4" autoplay loop muted playsinline
       style="width:100%;max-width:512px;border-radius:8px;border:1px solid #333;">
</video>

**Feedback trails (ping-pong)**: this program samples the previous frame through
`source`, decays it, moves it, and adds a moving coloured band, so each frame is
built from the last. It runs in a `PingPongRenderToTexture`, which keeps the
previous frame readable while the current one is written.

```diffstatic {data-lang=stacksl}
0.0025 0.004 vec2 sample.w
0.94 *
uv y 0.15t fract 0.02 pulse 0.15t palette * 0.8 *
+
saturate
```

<video src="assets/stacksl/stacksl-feedback-trails.mp4" autoplay loop muted playsinline
       style="width:100%;max-width:512px;border-radius:8px;border:1px solid #333;">
</video>

**Diffusion (blur feedback)**: `blur` reads the previous frame, so each step
spreads the last one out while sparse noise is added and fades. The other
neighbourhood words (`laplace`, `sobel`, `curl`) work the same way, and are
what reaction and growth patterns are built from.

```diffstatic {data-lang=stacksl}
0.004 blur
0.975 *
uv 5 * 0.25t + fbm 0.62 threshold 0.05 *
+
saturate
```

<video src="assets/stacksl/stacksl-diffusion-feedback.mp4" autoplay loop muted playsinline
       style="width:100%;max-width:512px;border-radius:8px;border:1px solid #333;">
</video>

## The input convention

The input vector is usually read as:

<div class="field-reference" data-code-lang="stacksl" markdown>

| Component | Meaning |
| --- | --- |
| `input.x` | Carries x, usually the normalized horizontal texture coordinate u. Words such as `uv` derive their first component from it. |
| `input.y` | Carries y, usually the normalized vertical texture coordinate v. Together x and y locate the sample in the image. |
| `input.z` | Carries the third coordinate or a host-provided hash, seed or auxiliary value. Its interpretation depends on the shader that calls StackSL. |
| `input.w` | Carries the host’s time, frame or phase value. StackSL’s `time` word reads this channel, so its units follow the host convention. |

</div>

The stack starts with `input` already on it. You can also push explicit views:

```diffstatic {data-lang=stacksl}
uv      # vec4(input.xy, 0, 1)
p       # vec4(input.xy - 0.5, 0, 1), also: pos, center, centered
time    # vec4(input.w)
hash    # vec4(input.z)
input   # vec4 input exactly
```

Short programs stay valid. If a normal operator needs more values than the stack has, it wraps around and reuses the available values. If the stack is empty, it uses a default value such as `input`, `vec4(0)`, or a neutral color. Creative words such as `palette`, `ema`, `grade`, and `pulse` have short forms that consume one primary value and default the rest.

## Tiny programs

Identity is just the initial stack value:

```diffstatic {data-lang=stacksl}
# returns input
```

Tint the input toward blue:

```diffstatic {data-lang=stacksl}
blue mix
```

Build a normalized coordinate color:

```diffstatic {data-lang=stacksl}
uv saturate
```

Turn time into a grayscale pulse:

```diffstatic {data-lang=stacksl}
time sin 0.5 * 0.5 +
```

## Swizzles and constructors

Swizzles always return a `vec4`.

```diffstatic {data-lang=stacksl}
uv xy       # vec4(v.x, v.y, 0, 1)
input z    # vec4(input.z)
input rgb  # vec4(input.rgb, 1)
```

Constructors consume scalar `.x` components from the stack:

```diffstatic {data-lang=stacksl}
0.2 0.8 vec2
0.2 0.8 time vec3
red hash vec4
```

Stack-selector literals combine swizzles from multiple stack values. The index counts down from the top of stack, so `0` is the top value:

```diffstatic {data-lang=stacksl}
1 2 3 4 [3x,2x,1x,0x]  # vec4(1,2,3,4)
uv prev [1xy,0zw]       # vec4(uv.xy, prev.zw)
```

## FBM into a cosine palette

This is the basic creative-coding move: distort coordinates, make a scalar field, then color it.

```diffstatic {data-lang=stacksl}
uv 5.0 *
time 0.12 *
+
fbm
palette
saturate
```

`palette` can be used with one value. It defaults to a balanced cosine palette. To provide a full palette, put `t a b c d` on the stack before the word:

```diffstatic {data-lang=stacksl}
uv fbm
0.50 0.50 0.50 1.00 vec4
0.50 0.45 0.35 0.00 vec4
1.00 1.00 1.00 1.00 vec4
0.00 0.10 0.20 0.00 vec4
palette
```

<p>
<img src="../assets/stacksl/stacksl-fbm-palette.png" alt="The default palette: an fbm field in blues, browns and cream" style="width:32%;max-width:240px;border-radius:6px;">
<img src="../assets/stacksl/stacksl-full-palette.png" alt="The full five-vector palette: the same kind of field in muted purples and browns" style="width:32%;max-width:240px;border-radius:6px;">
</p>

## Reusable StackSL definitions

Definitions are written with `: name ... ;`. Inside StackSL, a definition behaves like a word that consumes one `vec4` and pushes one `vec4`. In GLSL, it becomes `prefix_name(vec4 prefix_in)`.

```diffstatic {data-lang=stacksl}
: warp
  drop uv 8.0 * time + sin
  0.18 *
  uv +
;

: field
  warp fbm
;

field palette contrast tonemap
```

With prefix `fx`, this emits `fx_warp`, `fx_field`, and the root function `fx`.

Calling a definition twice with the same input costs no more than calling it once: the compiler inlines each call, and identical samples and math are computed a single time.

```diffstatic {data-lang=stacksl}
: ring
  0-> 0.982 *
  p length 0.42 0.035 pulse 0.08 *
  +
;

drop
input ring
input ring
+ 0.5 *
dup ->0
palette
saturate
```

## Local named marks

When a phrase gets larger, local marks let you name a value without turning it into a reusable definition. `=name` copies the current top into a mark and leaves the stack alone. After that, bare `name` pushes the marked value.

```diffstatic {data-lang=stacksl}
uv 8 * =coord
coord fbm
coord 0.2t + fbm
0.5 mix
palette
saturate
```

If you want the mark to clear the working stack, use the explicit move/read form:

```diffstatic {data-lang=stacksl}
uv 8 * >coord
<coord fbm
<coord 0.2t + fbm
0.5 mix
palette
saturate
```

Marks are local to the program or definition they appear in. A mark is only a name for a value, so it costs nothing, and a marked value nothing reads is dropped from the shader.

## Ping-pong RTT sampling

Sample words need a texture environment. If the compiler is called with `sampleTextures = listOf("state")`, `sample` reads from `uniform sampler2D state`. Function and helper names are prefixed; sampler names are not, so several StackSL expansions can share the same texture.

```diffstatic {data-lang=stacksl}
uv 0.003 * sample
uv 4.0 * time + fbm palette
0.08 ema
saturate
```

In the short form, `ema` consumes the current value and defaults the previous value to `input` and alpha to `0.08`. For a ping-pong update, the explicit form is usually clearer:

```diffstatic {data-lang=stacksl}
uv 4.0 * time + fbm palette   # current
prev                          # previous at input.xy
0.06                          # alpha
ema
saturate
```

<p>
<video src="../assets/stacksl/stacksl-pingpong-ema.mp4" poster="../assets/stacksl/stacksl-pingpong-ema.png" autoplay loop muted playsinline aria-label="The explicit-ema program in the ping-pong harness: a drifting fbm field whose changes lag behind as soft blurred trails" style="width:48%;max-width:320px;border-radius:6px;"></video>
</p>

Relative sampling uses the top stack value as an offset:

```diffstatic {data-lang=stacksl}
uv time + sin 0.006 * sample
```

Absolute sampling ignores `input.xy`:

```diffstatic {data-lang=stacksl}
uv 0.5 + sample-abs
```

`gather` returns `textureGather(..., 0)` for small neighborhood probes:

```diffstatic {data-lang=stacksl}
uv 0.002 * gather
luma
```

Sampler dimensions are available from the configured sampler environment. `texelSize` pushes `vec4(1/width, 1/height, 0, 1)` for the first sampler, and `textureSize` pushes `vec4(width, height, 0, 1)`. Numbered variants such as `texelSize1` mirror `sample1`.

```diffstatic {data-lang=stacksl}
uv texelSize gradient.r
```

## Per-pixel store channels

`0->`, `1->`, `2->`, and `3->` read the x/y/z/w channel of the per-point `vec4` store and push it as `vec4(channel)`. In the ping-pong harness, that store aliases the previous output at the current pixel, so `0->` is a compact red-memory read.

`->0`, `->1`, `->2`, and `->3` pop the top value and write its `.x` component into the corresponding output channel. Explicit channel writes win at the end of the generated function; unwritten channels still come from the ordinary top-of-stack `vec4`.

```diffstatic {data-lang=stacksl}
0-> 0.985 *
p length 0.5 0.08 |sh10 pulse
0.08 *
+
dup ->0
dup 0.65 * ->1
dup 0.35 * ->2
saturate
```

## Difference of EMA

`ema-diff` is useful for extracting motion or change energy:

```diffstatic {data-lang=stacksl}
uv 7.0 * time + fbm palette   # current
prev                          # previous state
0.04
ema-diff
abs
saturation
```

For a softer trail:

```diffstatic {data-lang=stacksl}
sample
uv 3.0 * fbm palette
0.025 ema
tonemap
```

<p>
<video src="../assets/stacksl/stacksl-ema-diff.mp4" poster="../assets/stacksl/stacksl-ema-diff.png" autoplay loop muted playsinline aria-label="ema-diff in the ping-pong harness: a pale washed field where the frame changes against its running average" style="width:48%;max-width:320px;border-radius:6px;"></video>
<video src="../assets/stacksl/stacksl-soft-trail.mp4" poster="../assets/stacksl/stacksl-soft-trail.png" autoplay loop muted playsinline aria-label="The softer trail: an fbm palette field settling slowly through a 0.025 ema" style="width:48%;max-width:320px;border-radius:6px;"></video>
</p>

## Pulses, rings, and FM

`pulse` can be used as `x pulse`, defaulting center and width:

```diffstatic {data-lang=stacksl}
p length
pulse
white *
```

`length` and `len` measure the `.xy` channels by default. This keeps coordinate idioms like `p length` from accidentally including the `z/w` filler channels of StackSL's `vec4` values. Use `length3` or `length4` when those components should contribute.

With explicit `x center width`:

```diffstatic {data-lang=stacksl}
p length
time sin 0.15 * 0.3 +
0.035
pulse
palette
```

`fm` is a compact phase modulator. In short form it consumes one phase value:

```diffstatic {data-lang=stacksl}
uv 14.0 * time +
fm
palette
```

Explicit form is `phase carrier modulator fm`:

```diffstatic {data-lang=stacksl}
uv x tau * time +
uv y tau * 3.0 *
2.5
fm
palette
```

<p>
<img src="../assets/stacksl/stacksl-pulse-default.png" alt="p length pulse: a white ring on black" style="width:32%;max-width:240px;border-radius:6px;">
<video src="../assets/stacksl/stacksl-pulse-explicit.mp4" poster="../assets/stacksl/stacksl-pulse-explicit.png" autoplay loop muted playsinline aria-label="Explicit pulse: a thin blue and white ring on cream whose radius swings in and out with time" style="width:32%;max-width:240px;border-radius:6px;"></video>
<img src="../assets/stacksl/stacksl-fm-palette.png" alt="Short-form fm: flowing horizontal bands in cream, blue and brown" style="width:32%;max-width:240px;border-radius:6px;">
<img src="../assets/stacksl/stacksl-fm-explicit.png" alt="Explicit fm: a cyan and magenta plaid" style="width:32%;max-width:240px;border-radius:6px;">
</p>


## Modifiers, ranges, and memories

Number suffixes keep common channel and time products compact:

```diffstatic {data-lang=stacksl}
0.12t        # time * 0.12
0.7r 0.2g +  # channel-weight vectors
```

Range literals spread a scalar interval across RGBA, which is useful when a framebuffer stores four memories:

```diffstatic {data-lang=stacksl}
uv 4.0 * 0.06t + fbm
prev
0.015_0.18
ema
```

Modifiers come in three forms:

```diffstatic {data-lang=stacksl}
0.4c1.8p0.2   # amount * normalized cos(time * 1.8 + 0.2)
0.4s3q8        # amount * sine wave quantized to eight levels
0.5sh4         # amount * sample-and-hold random, 4 buckets per time unit
0.25 |fbm3q6   # top-of-stack as amount, quantized fbm factor
p length ]sh20q4 # top-of-stack as scalar driver, amount is 1
```

Wave modifiers are `c`, `s`, `sq`, `saw`, `tri`, and `pulse`; pulse also supports duty with `d`, as in `0.5pulse3d0.2`. Sample-and-hold is `sh`: it hashes `floor(driver * frequency + phase)` and stays stable inside each bucket. Spatial/noisy modifiers are `sh`, `n`, `j`, `x`, `y`, `cx`, `cy`, `hash`, `rad`, `ang`, `wx`, `wy`, `wr`, `wa`, `grain`, `noise`, and `fbm`. Suffixes can be stacked left-to-right; each later suffix uses the previous suffix result as its driver. The `q` suffix quantizes that result, so `q8` gives eight levels.

Reducers collapse a `vec4` to a scalar splatted back to `vec4`: `average`, `vmin`, `vmax`, and `median`. Bare `min`/`max` are binary GLSL min/max; use `min.1`, `max.1`, `vmin`, or `vmax` when you want an RGBA channel reducer.

```diffstatic {data-lang=stacksl}
prev
dup xy 0.012 * sample
swap zw 0.009 * sample
+ 0.5 *
p ]wr9 0.006 * 0.004c0.17 +
p ]wa7 0.006 * 0.004s0.11 +
vec2 sample
0.65 * +
uv 5.0 * prev 0.4 * + 0.02t + fbm
dup 0.23 + dup 0.37 + dup 0.61 + vec4
0.08 * +
prev 0.006_0.09 ema
dup average 0.015pulse0.23d0.09 + +
mirror saturate
```

## Domain transforms and shapers

Coordinate transforms are normal words, so they can be mixed into short shader phrases without definitions:

```diffstatic {data-lang=stacksl}
p 7 kaleido
1.7 twist
4 tile
fbm
0.35 gain
0.45 0.12 band
palette
saturate
```

`polar` and `cart` use radians in the `.y` lane. That makes polar offsets explicit:

```diffstatic {data-lang=stacksl}
p polar
dup y 0.2t + >y
cart
fbm
sigmoid
palette
```

The scalar shapers are direct. Reach for `smooth`, `sigmoid`, `softplus`, `threshold`, `band`, `ramp`, `posterize`, `bias`, and `gain` when the program is saying "shape this mask" rather than "do generic math".

```diffstatic {data-lang=stacksl}
uv 5 * fbm
0.2 0.8 ramp
6 posterize
0.62 bias
palette
```

## Neighborhood fields

Neighborhood words read the first configured sampler. With one explicit value, that value is treated as the radius and the center is the current input coordinate; with two values, use `center radius word`.

```diffstatic {data-lang=stacksl}
prev
0.002 blur
0.0015 laplace 0.35 * +
p 0.003 sobel 0.2 * +
tonemap
```

For vector-state feedback, `divergence` and `curl` look at the texture's xy channels:

```diffstatic {data-lang=stacksl}
p 0.004 divergence
p 0.004 curl
vec2
0.5 + 0.5 *
```

`gradient` uses luminance. Use channel variants when the scalar field is stored in a specific channel:

```diffstatic {data-lang=stacksl}
uv texelSize gradient.r
```

This is equivalent to a red-channel cross sample followed by `vec4(+x - -x, +y - -y, magnitude, 1)`.

## Color grading

The one-value forms are boring and safe:

```diffstatic {data-lang=stacksl}
uv fbm palette
saturation
contrast
grade
tonemap
```

For explicit grading, use `color lift gain gamma grade`:

```diffstatic {data-lang=stacksl}
uv 6.0 * fbm palette
0.02 0.00 -0.01 0.0 vec4
1.15 1.05 0.95 1.0 vec4
0.85 0.95 1.10 1.0 vec4
grade
saturate
```

Saturation uses `color amount saturation`:

```diffstatic {data-lang=stacksl}
uv fbm palette
0.35
saturation
```

<p>
<img src="../assets/stacksl/stacksl-grade-base.png" alt="The base uv fbm palette field" style="width:32%;max-width:240px;border-radius:6px;">
<img src="../assets/stacksl/stacksl-grade-oneword.png" alt="The one-word chain: saturation contrast grade tonemap flattens it to a soft grey" style="width:32%;max-width:240px;border-radius:6px;">
<img src="../assets/stacksl/stacksl-saturation-low.png" alt="0.35 saturation: the base field nearly desaturated" style="width:32%;max-width:240px;border-radius:6px;">
</p>

<p>
<img src="../assets/stacksl/stacksl-grade-fields.png" alt="Explicit lift, gain and gamma grade on a finer fbm field" style="width:32%;max-width:240px;border-radius:6px;">
</p>

## Color spaces

`ryb` treats the top value as red/yellow/blue channels and converts it to display RGB. `rgb2ryb` is the inverse approximation.

```diffstatic {data-lang=stacksl}
uv 0.5 + ryb
saturate
```

OKLab words use native, linear OKLab values. `rgb2oklab` moves a color into the perceptual working space; `oklab` and `oklab2rgb` convert back to RGB.

```diffstatic {data-lang=stacksl}
red rgb2oklab
blue rgb2oklab
0.5 mix
oklab
saturate
```

You can perturb lightness and chroma in OKLab before returning to RGB:

```diffstatic {data-lang=stacksl}
uv 5.0 * fbm palette
rgb2oklab
time sin 0.05 * 0 0 0 vec4
add
oklab2rgb
saturate
```

## Kotlin and template use

The compiler turns a program into one GLSL function named by a prefix you choose:

```diffstatic {data-lang=glsl}
vec4 prefix(vec4 prefix_in) {
    ...
}
```

Named StackSL definitions become GLSL functions whose names start with the same prefix, which keeps them out of the rest of your shader's names:

```diffstatic {data-lang=glsl}
vec4 prefix_warp(vec4 prefix_in) {
    ...
}
vec4 prefix_paletteMist(vec4 prefix_in) {
    ...
}
```

The low-level compiler is in `afield.lang.stacksl`:

```diffstatic {data-lang=kotlin}
val result = StackSLCompiler.compile(
    source = stackSL ?: "",
    options = StackSLCompileOptions(
        prefix = "ping",
        entrypoint = "main",
        sampleTextures = ["state"],
        externalizeConstants = true,
    ),
)

if (!result.ok) {
    println(result.diagnostics.joinToString("\n"))
}

val glsl = result.glsl
```

When `externalizeConstants` is true, numeric literals become entries in `result.analysis.danglingWires` and the generated GLSL initializes a `float prefix_wires[...]` array. By default those wires contain the source literal values, but deployment code can provide different values to tune or evolve the generated function.

From a box, the stdlib helper is shorter:

```diffstatic {data-lang=kotlin}
val glsl = stackSLToGlsl(
    prefix = "ping",
    sampleTextures = ["otherView"],
    declareSamplers = false,
)
```

A fragment shader can splice the result into a ping-pong update:

```diffstatic {data-lang=glsl}
// generated StackSL goes above this line

layout(location = 0) out vec4 outColor;
layout(location = 0) in vec2 uv;
layout(set = 0, binding = 0) uniform sampler2D otherView;

void main() {
    vec4 stackInput = vec4(uv, hash12(uv), time);
    outColor = ping(stackInput);
}
```

If the surrounding shader already declares the sampler uniforms, call the compiler with `declareSamplers = false` and keep the generated helper/function code only. With `sampleTextures = listOf("otherView")`, sample words call helpers with `otherView` directly.

For shader templates using `stack.auto`, the sampler can be selected inline. `{{ stack.auto.foo }}` keeps the default sampler name `source`; `{{ stack.auto.foo@otherView }}` compiles the same generated function but points sample words at `otherView`. This also composes with entrypoint selection: `{{ stack.auto.foo:bar@otherView }}` uses the StackSL word `bar` and its dependencies while sampling `otherView`.

## `stack.auto`: push-constant-style injection

`{{ stack.auto.NAME }}` is the shader-side of live coding. You write a slot in
GLSL and drive it from Kotlin, the same way a push constant is a slot you write
from the host. The difference is that this slot is a whole
`vec4 NAME(vec4 NAME_in)` function whose body is StackSL.

Put the slot in a fullscreen fragment shader. It goes in the box's `fragment`
property, the shader tab beside `code`:

```diffstatic {data-lang=glsl}
#version 450
layout(location = 0) in vec2 fragUV;
layout(location = 0) out vec4 outColor;

{{ stack.auto.program }}

void main() {
    vec4 stackInput = vec4(fragUV, 0.0, 0.0);
    outColor = vec4(program(stackInput).rgb, 1.0);
}
```

The fragment reads `fragUV`, so the box's `vertex` property has to write it.
There is no vertex buffer: the three vertices, numbered by `gl_VertexIndex`, make
one triangle big enough to cover the window, the same trick `shadertoyHere` uses.

```diffstatic {data-lang=glsl}
#version 450
layout(location = 0) out vec2 fragUV;

void main() {
    vec2 pos = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    gl_Position = vec4(pos * 2.0 - 1.0, 0.0, 1.0);
    fragUV = pos;
}
```

Template expansion emits the `program` function exactly once per stage. Until
Kotlin binds it, the slot expands to `vec4 program(vec4 program_in) { return vec4(0.0); }`,
so an unbound slot still contributes a compilable function.

Every discovered `stack.auto.*` name becomes an assignable property on the
shader module. Assigning it compiles the StackSL first and only swaps the
running shader if that succeeds, so a bad program leaves the previous one in
place and you can type into a running window. The box's `code` builds the
module from those two properties and binds the slot. Connect the box beneath
the renderer box that opened the window; `renderer` is then in scope:

```diffstatic {data-lang=kotlin}
val module = moduleHere {}
val mesh = Mesh()
module += mesh named "fullscreen"
mesh.resize(3) // three vertices and no attributes: the vertex shader makes the triangle
renderer += module

module.program = "uv 4.0 * fbm palette saturate" // binds and hot-reloads
```

!!! note "Put the GLSL in the box's properties"
    `moduleHere { fragment = … }` compiles, and the assignment is thrown away.
    `moduleHere` builds its module from the box's `vertex` and `fragment`
    properties, and when they are empty it fills them with a default shader that
    has no `{{ stack.auto.program }}` slot, so `module.program` is never generated.
    To supply the shaders from code instead, set the properties with
    `once.vertex { … }` and `once.fragment { … }` above a `//%-` line, so that they
    have run by the time `moduleHere` expands; [Running code in a
    box](running_code.md#the-fragment-break) explains why the line is needed.

The two stills below are what this box draws, cropped to a square; in a window
the same picture is stretched to the window's shape.

??? aside "How this snippet was checked"
    The stills come from the gallery harness. The docs build runs this code
    beneath its renderer through `assets/transcripts/stackauto_numbers_setup.yaml`,
    for the card and editor figures further down.

Before, running `uv 4.0 * fbm palette saturate`:

![stack.auto before rebinding: a grainy blue-and-orange cloud with no symmetry in it — warm territory through the lower left, cold blue and white through the upper right, and speckled violet borders between them](assets/stacksl/stacksl-auto-before.png)

Re-assigning the same slot swaps the function in place, with no new module and no
window teardown. Edit the string and run that one line with ++alt+enter++, which
runs it against the `module` the box already built. ++alt+0++ runs the whole box
again from the top, which builds a new module:

```diffstatic {data-lang=kotlin}
module.program = "p 6 kaleido fbm palette saturate"
```

After:

![stack.auto after rebinding: nothing of the cloud survives. A six-fold symmetric figure in burnt orange and violet, a warm star radiating from a single dark point at the exact centre with six thin darker spokes running out of it, ringed by violet lobes at the edges and corners](assets/stacksl/stacksl-auto-after.png)

Rebuilding the whole module also works: a module added under a name already in
use replaces the previous one. Do that when you are editing the surrounding
GLSL, not only the StackSL.

### Its numbers, live

Every number typed in a slot's StackSL is compiled into a uniform block of the
slot's own, so it can be turned without recompiling anything. For the slot
`program` the block is `program_numbers`, with a member `program_live` and one
member per number, `program_wire_0`, `program_wire_1`, …, in the order the
compiler meets them. Until something turns a number, `program_live` is 0 and
every number reads as the literal it was compiled from, so a slot nobody touches
draws exactly what it drew before.

The box shows its slots' numbers on a card of their own, **stack.auto numbers**.
Each slider is labelled with what the compiler took its number as (`smoothstep
low`, `multiplies`), or with a name the fast model gives it once the document is
one a person opened. A number stored under a name says that name first
(`glow · multiplies` for `uv 3 * >glow`, `probe.x` for a component of a vector
literal stored in `>probe`, or the `: name … ;` definition it is written in).
The track runs −1..2 for a number between 0 and 1, about sixty-four times further
for a whole number such as a pixel count, and eight times further for any other.
It never clamps: click the value, type any finite number past either end, and the
track widens to it; NaN and infinity are refused. ++shift++-drag a slider to push
its number by a factor instead: each 200 pixels to the right about doubles it,
left halves it, it crosses zero, and it has no end. Dragging a slider writes the block, so the window redraws
with your whole shader, the host's own part included. Clicking a label selects
the number where it sits inside the Kotlin string. **Keep these numbers** writes
what you see back into that string, and **Reset** puts the literals back. Keys
capture every number of the slot at once and blend between them, as on the
[StackSL study card](stacksl_conversation.md).

```diffstatic_runner {data-lang=kotlin capture="ui" graphics-context=true region="window" clip-selector=".stack-auto-card" screenshot="assets/stacksl/stackauto-numbers-card.png" transcript="assets/transcripts/stackauto_numbers_setup.yaml" capture-box="stackauto_numbers" padding="8" wait="0" timeout="300" embed=true hidden=true name="stackauto-numbers-card" alt="The stack.auto numbers card of the fullscreen example. Two monochrome icons at the left of its heading show the slot in its shader or render the function alone, followed by stack.auto.program · 1 number · as compiled. Under line 1 · uv 4.0 * fbm palette saturate is one slider, k0 multiplies, at 4.0, a little way along a track that runs from below zero. Below it are Show source, Keep these numbers and Reset, then one row saying No keys yet, with a monochrome key icon at its right end that captures these numbers as a key."}
// The setup transcript has already run the page's fullscreen example beneath the docs renderer;
// binding the slot draws the card. Wait for its slider rather than guess a pause.
ui.waitForSelector(".stack-auto-card .field-slider", 60000.0)
ui.pause(800)
```

Here is the card for the fullscreen example above. Its program has one number, the `4.0` that
`*` multiplies `uv` by, so the card has one slider. A program with more numbers gets one slider per
number, grouped under the line each is on.

**Show it in your shader** captures the end result: the picture wherever the
slot's module is drawn, at its current numbers. Field finds that by walking what
the renderer draws, so it is the window when the module was added with
`renderer += module` (the whole window, with everything else it draws), or the
render target the module is in when it was added with `target += … to module`,
even one that is never shown on screen. Some targets can't be read back
directly: a ping-pong target, a stereo target, or a module drawn nowhere the
renderer can find. For those the card draws the module once more by itself,
with the same state but without whatever else draws beside it, and says so. A
compute module writes buffers rather than a picture, and the card says that
too.

**Render this function alone** draws the slot's program by itself, at its current
numbers, on your renderer. Its input is the study's, `vec4(uv, hash, 0, time)`
on a unit square, not what your shader passes it, so it is a debugging view of
the function and not a preview of the result. A slot that samples a texture or
reads your push constants cannot be drawn alone, and the card says so.

From Kotlin, the block is an ordinary uniform of the module:

```diffstatic {data-lang=kotlin}
module.program_numbers["program_wire_2"] = 9f // taking hold of the block makes the slot live

val scope = KeyframeScope()
scope.stackAuto(module, "program") // the slot's text, which recompiles when a key applies
scope.stackAutoNumbers(module, "program") // its numbers, as lanes program.k0, program.k1, …
```

`stackAutoNumbers` registers one lane per typed number, numbered as the card
numbers them, so applying or blending keys moves the numbers on the GPU with no
recompile. `scope.target("zoom@program_wire_2", module.program_numbers)` keys a
single member directly, the way any uniform is keyed. Keys saved over these lanes
can be [swept overnight](keyframe_autosweep.md), rendering one blend of them after another.

The block's layout never changes, whatever the program: `program_live` and 128
numbers. That is what lets an edit to the StackSL still update the running
pipeline in place, since Field refuses an in-place update that changes a uniform
block. A program with more than 128 numbers compiles with its numbers baked in,
and its report says so. Assigning new StackSL re-seeds the numbers from its
literals; assigning the same text again leaves them alone, so a box can re-run
without losing what was turned. A full shader reload carries the values over.
Set `AFIELD_STACK_AUTO_LIVE_NUMBERS=0` to compile every slot with its numbers
baked in.

### Talking to a slot

An AI4 conversation opened on the box's `code` gets tools for its slots, the StackSL
study's loop pointed at StackSL that lives in your shader. `InspectStackAutoSlot` reads
the slot's program, the lines of your GLSL that declare and call it (what its input and
output mean), where the module is drawn, and each number with what it does.
`EditStackAutoSlot` and `PatchStackAutoSlot` check that a program compiles into the slot,
bind it live and write it back into the Kotlin string it sits in; `SetStackAutoNumbers`
turns numbers through the live block, with no recompile, and keeps them only when asked;
`SweepStackAutoNumber` shows one number at several values, each in the real shader;
`ObserveStackAutoSlot` shows it now; `RestoreStackAutoRevision` goes back. Every picture
these return is the end result in your shader, as **Show it in your shader** captures it,
and the program drawn alone is offered only as a debugging view. Revisions are kept in
the box's `studies/`, beside the slot's knob names and keys.

A slot your shader animates, by a time it pushes, is one moment per picture, and the tools
cannot move your time for you. Give Edit, Patch or Observe `over` (seconds) and the picture
is a numbered sheet of real frames across that long instead. An edit returns once the new
pipeline is drawing, which MoltenVK can take seconds to build, and says so with
`boundLive`; there is then nothing to reload.

[Talking to the StackSL in your shader](stackauto_conversation.md) follows a recorded
conversation of this kind step by step: a snub dodecahedron whose vertex shader's slot sends
its faces flying in a wave, and whose fragment shader's slot heats them and burns them out to
ragged frames at the peak.

### In the editor

The StackSL inside the box's Kotlin gets the editor's StackSL help where it sits:
a string assigned to one of the box's slots (`module.program = """…"""`, or a
one-line `module.program = "uv 4 * fbm"`), or any string whose first line is
`#stacksl`. Completion opened inside it offers the StackSL vocabulary, with each
word's stack effect and cheatsheet entry, and the program's own definitions. Rest
the cursor on a line and the note beside it shows that line's stage, drawn alone
as **Render this function alone** draws it, which the caption says. Both kinds of
string are coloured as StackSL.

```diffstatic_runner {data-lang=kotlin capture="ui" graphics-context=true region="window" clip-selector=".afield-suggest" screenshot="assets/stacksl/stackauto-in-string-completion.png" transcript="assets/transcripts/stackauto_numbers_setup.yaml" capture-box="stackauto_numbers" padding="6" wait="0" timeout="300" embed=true hidden=true name="stackauto-in-string-completion" alt="The completion popup opened inside the slot's string, after the pal of palette. On the left, under WORDS, one row: palette, with its stack effect t a b c d — color. On the right, a square of blue, white, orange and violet cloud captioned line 7 · stack.auto.program, what it leaves on the stack, at t = 1.75 s · GPU (NVIDIA GeForce RTX 4090), drawn alone — not with your shader's input; under it the cheatsheet entry: cosine palette a + bcos(tc + d), and source StackSL cheatsheet."}
// In the slot's one-line string, with the caret after the `pal` of `palette`: ask for completion there.
ui.eval("window.localStorage.removeItem('field.suggest.recency.v1'); return 'setup';")
ui.openEditor("stackauto_numbers")
ui.pause(900)
ui.waitForSelector(".monaco-editor", 15000.0)
ui.clickSelector(".monaco-editor .view-lines")
ui.pause(200)
ui.press("Control+End")
ui.press("ArrowUp")
ui.press("Home")
repeat(34) { ui.press("ArrowRight") }
ui.pause(400)
ui.press("Control+Space")
ui.waitForSelector(".afield-suggest-row", 20000.0)
ui.pause(1400)
```

Above, completion was opened in the example's one-line string with the caret after `pal`. It offers
`palette` with its stack effect and cheatsheet entry, and above them the note for the line. Below,
the caret rests in the same string, and the note shows at the foot of the editor:

```diffstatic_runner {data-lang=kotlin capture="ui" graphics-context=true region="window" clip-selector=".monaco-editor-container" screenshot="assets/stacksl/stackauto-in-string-stage.png" transcript="assets/transcripts/stackauto_numbers_setup.yaml" capture-box="stackauto_numbers" padding="10" wait="0" timeout="300" embed=true hidden=true name="stackauto-in-string-stage" w="560" alt="The example's code in the editor, with the caret inside the string on line 7, which assigns uv 4.0 * fbm palette saturate to module.program. At the foot of the editor, the note for that line: the same blue, white, orange and violet cloud, captioned line 7 · stack.auto.program, what it leaves on the stack, at t = 1.75 s · GPU (NVIDIA GeForce RTX 4090), drawn alone — not with your shader's input."}
// Rest the caret on the slot's line, as a person would; its note draws that line's stage.
ui.openEditor("stackauto_numbers")
ui.pause(700)
ui.waitForSelector(".monaco-editor", 15000.0)
ui.editorHeight(470)
ui.clickSelector(".monaco-editor .view-lines")
ui.pause(200)
ui.press("Control+End")
ui.press("ArrowUp")
ui.press("Home")
repeat(24) { ui.press("ArrowRight") }
ui.waitForSelector(".hoverlay-left .afield-line-note img", 30000.0)
ui.pause(800)
```

??? aside "How this was checked"
    On 2026-09-27, the fullscreen example above, with a vignette added to the host
    shader, ran in a real window. Turning `k2` from 4 to 9 re-zoomed the noise in
    the window and not the vignette, and render-alone drew the function without
    it. Unit tests pin that the expanded GLSL compiles, that a blank slot and a
    bound one declare the same block, and that values carry across a rebuild.
    The card and editor figures come from `capture="ui"` fences with `graphics-context=true`:
    `assets/transcripts/stackauto_numbers_setup.yaml` builds this example under the docs renderer,
    and the drive waits for the real card and note. Making them found that a one-line slot followed
    by a comment had no line note, and fixed it (`EmbeddedStackSLTest`).

## Population statistics

In a compute, vertex, fragment, mesh or task shader, StackSL can compare a value with every value
the same expression took on the previous frame. A threshold, a contrast or a colour map then sets itself from the data instead of
from a number you chose, and keeps setting itself as the data changes. This paints the top quarter
of whatever arrives white:

```diffstatic {data-lang=stacksl}
black white input .z>p75 select
```

`.z>p75` takes the `z` lane of its operand, records it, and pushes 1 where it is above last frame's
75th percentile. The [cheatsheet](stacksl_cheatsheet.md#population-statistics) lists the whole
family: `rank`, `zscore`, `p0` to `p100`, `pmean`, `psd`, `pmin`, `pmax`, `pcount`, and the
comparisons.

The figures below run a 192 by 192 grid of pixels through a compute shader, one invocation per
pixel, and hand each pixel's StackSL `vec4(uv, s, time)`, where `s` is a noise field. At frame 0 the
box changes `s`: it narrows to a third of its spread and rises, which is the kind of change that
breaks a number tuned by hand. Each row is one program; the columns are frames −1, 0, 1, 3, 8 and
16, read back from the GPU after the run.

The grid's shader has two slots. `signal` makes the field, `uv 6 * fbm`, which the box rescales at
the change, and `pixel` is the program each figure is about:

```diffstatic {data-lang=glsl}
float s = signal(vec4(uv, 0.0, t)).x * shape.x + shape.y; // shape changes at frame 0
vec4 c = pixel(vec4(uv, s, t));
```

The whole box, shader and Kotlin, is `public/docs/assets/transcripts/stacksl_population_strips.yaml`.

### A threshold that finds itself

The top row is the threshold written as a number:

```diffstatic {data-lang=stacksl}
black white input z 0.6 > select
```

The bottom row is the same program with the number replaced by the 75th percentile:

```diffstatic {data-lang=stacksl}
black white input .z>p75 select
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/stacksl/population-cutoff.png" capture="box" graphics-context=true open-outputs=true wait-output=true wait-output-kind=display wait-output-channel=strip timeout="600" padding="8" embed=true hidden=true name="stacksl-population-cutoff" macro-file="assets/transcripts/stacksl_population_strips.yaml" capture-box="population_cutoff" alt="Two rows of six square frames of white blobs on black. In the top row, a fixed threshold, the first frame is about a fifth white and every frame after the change is black. In the bottom row, the 75th percentile, the frame at the change is black too, and from the next frame on about a quarter of each square is white again, in the shape of the new field"}
// The transcript runs the grid beneath the docs renderer and draws this figure's strip into its own box.
```

The fixed threshold paints 21% of the pixels white before the change and none after it, for good.
The percentile is wrong for one frame, the one that still compares with the old field's
statistics, and from the next frame it paints about a quarter of the new field white again, and
holds it there. The percentile is read from a sample of the same pixels every frame, so once the
field stops changing the percentile stops changing too; [Settling](#settling-the-sample-the-half-life-and-the-deadband) has the
details.

### Contrast that keeps itself

`zscore` measures a value in standard deviations from the mean, both computed exactly over every
invocation. Scaled and centred, it is a contrast control that needs no setting. Here the change at
frame 0 flattens `s` to 8% of its spread. The top row shows `s` as it is:

```diffstatic {data-lang=stacksl}
input z saturate
```

The bottom row shows its z-score, a quarter of a grey level per standard deviation either side of
mid-grey:

```diffstatic {data-lang=stacksl}
input z zscore 0.25 * 0.5 + saturate
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/stacksl/population-normalize.png" capture="box" graphics-context=true open-outputs=true wait-output=true wait-output-kind=display wait-output-channel=strip timeout="600" padding="8" embed=true hidden=true name="stacksl-population-normalize" macro-file="assets/transcripts/stacksl_population_strips.yaml" capture-box="population_normalize" alt="Two rows of six square grey cloud images. In the top row, the raw field, the clouds go almost black from the change onwards. In the bottom row, the z-scored field, the frame at the change is black and every frame after it is the same full-contrast cloud as before the change"}
// The transcript runs the grid beneath the docs renderer and draws this figure's strip into its own box.
```

From frame 1 the bottom row is the picture it was before the change, to within 0.001 of a grey
level. The mean and the standard deviation are exact, so `zscore`, `pmean`, `psd`, `pmin`, `pmax`
and `pcount` do not wander at all.

### Colours that spread themselves evenly

`rank` is where a value falls among last frame's values, from 0 to 1. Fed to a colour map it uses
every colour equally, whatever shape the distribution has: histogram equalisation in one word. The
top row maps `s` straight onto the palette:

```diffstatic {data-lang=stacksl}
input z palette saturate
```

The bottom row maps its rank, across the same change as the first figure:

```diffstatic {data-lang=stacksl}
input z rank palette saturate
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/stacksl/population-equalize.png" scale="2" capture="box" graphics-context=true open-outputs=true wait-output=true wait-output-kind=display wait-output-channel=strip timeout="600" padding="8" embed=true hidden=true name="stacksl-population-equalize" macro-file="assets/transcripts/stacksl_population_strips.yaml" capture-box="population_equalize" alt="Two rows of six square noise images in a blue, white and orange palette. In the top row the colours shift to dark blue after the change and stay there. In the bottom row the frame at the change is blue, and from the next frame the full spread of blues, whites and oranges is back"}
// The transcript runs the grid beneath the docs renderer and draws this figure's strip into its own box.
```

The plain palette sinks into its dark blue end and stays there. The ranked one is muddy for the
frame that still uses the old ranks, then uses the whole palette again, from deep blue to cream.

### Rarity, and values past the end

`rank` squeezes everything unusual into the last few hundredths below 1, and `zscore` knows only two
numbers about the population. Six more words measure a value against the whole distribution in
other ways:

- `surprise` is how many bits of surprise a value this high carries: `-log2` of the share of last
  frame's values at or above it. It is 1 at the median, 2 at `p75` and 3.3 at `p90`, and every
  halving of rarity adds a bit, so `input length surprise 4 >` picks out the rarest sixteenth
  however the values are spread. `lowsurprise` is the same for low values and `tailsurprise` for
  either. The sketch is drawn from about two thousand values, so it cannot tell one in a thousand
  from one in a million, and the surprises stop at 9 bits (8 for `tailsurprise`).
- `gaussrank` sends the rank through the inverse normal CDF, so it comes out as a standard normal,
  whatever shape the values have, out to about ±2.9.
- `rzscore` measures a value from the median in units of the interquartile range, scaled to agree
  with `zscore` for normally distributed values. One far-out value hardly moves the quartiles, so it
  cannot squash everything else the way it squashes a `zscore`.
- `qscore` puts `p25` at −1, the median at 0 and `p75` at 1, scales each side by its own quartile,
  and goes straight on past them: a value a hundred quartile-widths out comes out near a hundred
  instead of stopping at a rank of 1.

On 100,000 evenly spread values, `gaussrank` came out with a mean of 0.001 and a standard deviation
of 0.97 over ±2.89, `rzscore` had the standard deviation of 0.78 its formula gives, and the three
surprises averaged 1.39 to 1.46 bits against the 1.44 an even spread carries. The top row below is
`input z rank`, the middle row `input z surprise 9 /`, a ninth of the bits so that the rarest values
are white, and the bottom row `input z qscore 0.25 * 0.5 + saturate`, across the same change as the
first figure:

```diffstatic_runner {data-lang=kotlin screenshot="assets/stacksl/population-words.png" scale="2" capture="box" graphics-context=true open-outputs=true wait-output=true wait-output-kind=display wait-output-channel=strip timeout="600" padding="8" embed=true hidden=true name="stacksl-population-words" macro-file="assets/transcripts/stacksl_population_strips.yaml" capture-box="population_words" alt="Three rows of six square grey cloud images around a change in the field. In the top row, the rank, the frame at the change is a washed-out grey and every frame after it is the full-contrast cloud again. In the middle row, the surprise, the cloud is mostly dark with bright cores only where the field is highest, and the frame at the change is nearly black. In the bottom row, the quartile score, the cloud is harder-edged, its brightest and darkest parts clipped to white and black, and the frame at the change is grey"}
// The transcript runs the grid beneath the docs renderer and draws this figure's strip into its own box.
```

All three set themselves from frame 1 and then hold still. The rank spreads the greys evenly. The
surprise is dark except where the field is rarest, and brightens only there. The quartile score
keeps the field's own shape, with the rank's contrast between the quartiles, and goes on past them
at the ends, clipped here to black and white.

### Setting it up in a box

The numbers come from a [`fieldStats`](field_probes.md#fieldstats-the-gpu-stats-probe) block, so
the box that builds the compute module makes one first. Put this shader in the box's **compute**
property. It hands each particle's velocity to the slot and stores the colour it returns:

```diffstatic {data-lang=glsl}
#version 450
#extension GL_EXT_buffer_reference : require
layout(local_size_x = 64) in;
layout(std430, buffer_reference) buffer Vec4s {
    vec4 a[];
};
layout(push_constant) uniform Step {
    Vec4s velocities;
    Vec4s colors;
    uint count;
} pc;
{{ stack.auto.color }}

void main() {
    uint i = gl_GlobalInvocationID.x;
    if (i >= pc.count) return;
    pc.colors.a[i] = color(pc.velocities.a[i]);
}
```

The box's code makes the block, then the module, then binds the slot. It runs beneath a renderer
box:

```diffstatic {data-lang=kotlin}
val N = 1_000_000

// Before computeModuleHere, so the module records into this block.
val stats = fieldStatsHere(channels = 8)

val velocities = defaultBuffer { size = N.vec4s }.buffer
val colors = defaultBuffer { size = N.vec4s }.buffer
velocities.write {
    for (i in 0 until N) put(vec(Math.random() - 0.5, Math.random() - 0.5, 0.0, 0.0) * (i.toDouble() / N))
}

val module = computeModuleHere {}
val step = ComputeMesh()
module += "step" to step
renderer += "colors" to module
step.velocities = { velocities }
step.colors = { colors }
step.count = { N }
step.x = (N + 63) / 64
step.y = 1
step.z = 1

module.color = "black white input length .>p75 select"
```

Call the module something other than `compute`: inside the box that name is already the box's
`compute` property, and a later `compute.color = …` run on its own would reach the shader text
instead of the module. Each population's channel is in `stats.populationChannels()`, keyed by slot,
so `stats.latest(stats.populationChannels().getValue("color#0"))` reads the speeds' statistics back
in Kotlin.

### Settling: the sample, the half-life and the deadband

The percentiles and `rank` are read from a sketch drawn from a sample of about 2,048 of the
recorded values, eight for each of its 256 centroids. Which values are in the sample is decided by a
hash of each invocation's id (its global invocation id, its vertex index or its pixel), so it is the
same invocations every frame. Percentiles of values that hold still therefore hold still exactly,
and their error, about a percentile point at the quartiles, is the same error frame after frame.
When the values themselves jitter, the sample jitters with them, and so do the percentiles. Three
settings on the block deal with that and with cost, and all three can be changed while the box
runs, without recompiling anything:

```diffstatic {data-lang=kotlin}
stats.sketchHalfLife = 3.0 // blend each frame's percentiles into the last ones, half-life 3 frames
stats.sketchDeadband = 2.0 // leave the percentiles alone until they move 2 standard errors
stats.strobeFrames = 4 // record a quarter of the invocations a frame; publish every 4 frames
```

`sketchHalfLife` blends each new sketch into the last, an average of quantile curves that is
itself a quantile curve, so the cutoff holds still and follows a change that many frames late. The
exact statistics are never smoothed.

`sketchDeadband` measures how far each new curve is from the published one, in standard errors of a
quantile read from the sample, so about 1 when only sampling noise moved it. Within the band the
published percentiles stand, unchanged; past three times the band the new ones replace them at
once; in between they blend in at the half-life, or replace them when there is none. The result is
stillness broken by decisive changes rather than everything arriving late. On 100,000 values that
held still but had fresh noise of ±0.05 added every frame, p75 behaved like this over 180 frames:

<div class="field-data-table" markdown>

| Setting | How far p75 wandered (standard deviation) |
| --- | --- |
| neither | 0.0029 |
| `sketchHalfLife = 3.0` | 0.0010, and a real change arrives three frames late |
| `sketchDeadband = 2.0` | 0: the same value on all 180 frames |

</div>

Without the noise all three rows are 0.

`strobeFrames` makes each frame record only one slice of the invocations, by workgroup, and publish
once every slice has been seen: whole statistics, gathered over several frames, for a fraction of the
recording cost. Define `FIELD_STATS_STROBE_ID` above the slot to slice by your own index, a
particle's id for instance, instead of its workgroup. `FIELD_STATS_SAMPLE_ID` chooses the id the
sample is hashed from in the same way: define it when the invocations that record a particle change
from frame to frame, as they do after a sort.

All three rows run the first figure's percentile program:

```diffstatic {data-lang=stacksl}
black white input .z>p75 select
```

The top row runs it as it comes, the middle row with `sketchHalfLife = 3`, and the bottom row with
`strobeFrames = 4`:

```diffstatic_runner {data-lang=kotlin screenshot="assets/stacksl/population-settle.png" capture="box" graphics-context=true open-outputs=true wait-output=true wait-output-kind=display wait-output-channel=strip timeout="600" padding="8" embed=true hidden=true name="stacksl-population-settle" macro-file="assets/transcripts/stacksl_population_strips.yaml" capture-box="population_settle" alt="Three rows of six square frames of white blobs on black. The top row is black at the change and a quarter white from the next frame. The middle row, smoothed, is black at the change and grows its white blobs back gradually over the following frames. The bottom row, strobed, is black at the change, has less white than the top row at frames 1 and 3, and is a quarter white from the frame-8 column"}
// The transcript runs the grid beneath the docs renderer and draws this figure's strip into its own box.
```

Smoothed, the white area climbs back over the following frames and is a quarter again by frame
16. Strobed, each answer is gathered over four frames and stands for the next four, so the answer
after the change is either wholly old or, when its window straddled the change, part old and part
new; which one depends on where the windows fall. Either way the white is a quarter again by
frame 8.

### A million particles

The same words colour a million particles moving through six drifting vortices, a compute step and a
draw box laid out like [Compute particles, then draw them](afield_four_graphics.md#compute-particles-then-draw-them); [Multi-GPU](multi_gpu.md#stereo-particles-one-card-per-eye) splits
the same layout of a million particles across two GPUs, one per eye.
The compute shader has two slots, and both are handed the particle's position in `xy` and its speed in `z`. The draw
box draws the particles twice. On the left they are coloured by the `speed` slot, which spreads the
speeds evenly over the palette:

```diffstatic {data-lang=stacksl}
input z rank palette saturate
```

On the right they are coloured by the `color` slot, which paints white every particle faster than
the 90th percentile:

```diffstatic {data-lang=stacksl}
0.08 white input .z>p90 select
```

```diffstatic_runner {data-lang=kotlin capture="native-window" capture-box="population_renderer" transcript="dev_docs/agents/transcripts/stacksl_population_particles.yaml" video="assets/stacksl/population-particles.mp4" video-width="1280" video-crf="32" duration="12" wait="2" timeout="300" embed=true hidden=true name="stacksl-population-particles" alt="The same million particles drawn twice side by side, drifting with six vortices. On the left they are coloured by speed, from orange where they are slowest through blue to cream where they are fastest; on the right they are dim grey, and white wherever the left picture is cream. As the vortices crowd together the cream and the white spread from about a fifth of the square to nearly half, and draw back a little as they part"}
// The transcript builds the renderer, the compute box and the draw box.
```

The white on the right is the cream end of the left picture: the fast flow round each vortex. At a
vortex's very centre the flow is slow, which leaves a dark hole in the white.

The renderer holds the scene to 60 frames a second, and the compute box sets
`sketchHalfLife = 20.0 * 60`, a half-life of 20 seconds. Over these twelve seconds the percentiles
hardly move from the opening frames', so nothing flickers, and the picture shows what a long
half-life gives up. When the vortices crowd together and the flow between them quickens, far more
than a tenth of the particles pass the old 90th percentile and the white spreads to nearly half the
square; the ranks on the left, read from the same slow sketch, run up into cream. A
shorter half-life keeps the white nearer a tenth, at the price of more flicker at its edges.

The compute box also makes a state block, so its slots can use the words of
[State from frame to frame](#state-from-frame-to-frame):

```diffstatic {data-lang=kotlin}
// Memory each particle keeps from frame to frame: two registers a particle, 80 MiB.
stateHere(capacity = 1_000_000, registers = 2)
```

With it, `0.08 white input z rank 0.9 0.8 latch select` turns a particle white when it passes the
90th percentile and keeps it white until it drops below the 80th, and `input .z>p90 1 0.05 follow`
lights a particle when it is fast and lets it fade as it slows.

The scene is the [particle transcript](agent_transcripts.md#stacksl_population_particles), also a
starting point on Field's welcome page.

### In a vertex or fragment shader

The words work the same in a slot in a graphics module's vertex or fragment shader
([Hello triangle](afield_four_graphics.md#hello-triangle-first-attempt)), and in a mesh module's mesh
or task shader ([With task and mesh shaders](afield_four_graphics.md#with-task-and-mesh-shaders)); the box still calls `fieldStatsHere(...)` before it builds the module.
What changes is what "the population" is. In a vertex shader it is every vertex the draw shades,
and in a fragment shader every fragment, overdraw included. This fragment shader shades a
full-window triangle by how far each pixel's `x` is from the mean `x`, in standard deviations, so
the ramp spans the same greys whatever size the window is:

```diffstatic {data-lang=glsl}
#version 450
layout(location = 0) out vec4 outColor;
{{ stack.auto.tone }}

void main() {
    outColor = tone(vec4(gl_FragCoord.xy, 0.0, 1.0));
}
```

```diffstatic {data-lang=kotlin}
// A full-window fragment population is one value per pixel, so leave room for every one.
val stats = fieldStatsHere(channels = 2, maxGraphicsValues = 16_777_216)
val module = moduleHere {}
val m = Mesh()
module += "triangle" to m
renderer += "fragment population" to module
m.set(3, 0) {}
module.tone = "input x zscore 0.25 * 0.5 + saturate"
```

These stages have no subgroup operations to lean on (Apple's drivers have none in a vertex shader),
so each invocation appends its value to a buffer with one atomic, and after the render pass a
compute pass folds the values into the block's statistics. A fragment's helper invocations, which
exist only to give their neighbours derivatives, are left out. In a window 4112 by 2524 pixels the
fragment population counted 10,378,688 values, exactly one per pixel, with a mean `x` of 2056.0.
Over a million vertices the recording cost about 0.1 ms a frame on an Apple M1 Max.

### Limits, and what happens past them

Each population takes a channel of the block. A slot measuring the same value several times uses
one channel for it, but two slots measuring the same value use two. A program never stops running
because of a limit: a program that cannot be bound is refused, the error says why, and the slot
keeps drawing its previous program.

<div class="field-data-table" markdown>

| Limit | What happens |
| --- | --- |
| Channels | `fieldStatsHere(channels = …)` holds 1 to 64. Population words take them from the top down and skip any channel the box's `compute` shader names in its own `fieldStatsRecord(3u, …)` or `fieldStatsRecordVec4(0u, …)`. A channel the shader computes rather than writes out is not seen, and neither is a call in the box's vertex, fragment, mesh or task shader: give a hand-written record there a low channel, since population words start from the top. |
| Running out | The program is refused with an error naming every channel's holder, for example `7 ← stack.auto.a, 6 ← stack.auto.d, …, 0 ← the shader's own fieldStatsRecord`, and the two ways out. |
| Giving back | A slot's channels return to the block when it is bound to a program that measures less, or to nothing. A refused program gives back whatever it took. |
| Installing | The first program in the box to use a population word adds the block's buffers to the shader, so the module reloads instead of updating in place; the last to stop removes them the same way. |
| Stages | Compute, vertex, fragment, mesh and task shaders. A slot in any other stage is refused with the stages that work. A headset draws each eye in its own pass, so a graphics population there is one eye's, and its statistics stay on the GPU: `stats.latest` is not updated. |
| Graphics values | A vertex, fragment, mesh or task shader may append `maxGraphicsValues` values a channel in a frame: 1,048,576 by default. Past that the statistics come from the first values appended and the log says to raise `maxGraphicsValues`; a strobe also helps, since a skipped invocation appends nothing. |
| No block | A slot in a box without `fieldStatsHere` is refused, with the call to add. |
| Partials | Each channel holds `maxPartials` subgroup records a frame: 65,536 by default, about two million invocations at 32 to a subgroup. Past that the statistics come from a subset and the log says to raise `maxPartials`. |
| Memory | The block allocates `2 × channels × maxPartials × 48` bytes for its partials: 48 MiB at 8 channels, 384 MiB at 64. Its sample takes `channels × 16 × sketchSize × 4` bytes, 128 KiB at 8 channels. Once a graphics shader records, it adds `channels × maxGraphicsValues × 4` bytes: 32 MiB at 8 channels and the default. |

</div>

## State from frame to frame

Population words compare an invocation with all the others, but every frame they start again from
nothing. A box with a state block lets each invocation keep values of its own from one frame to the
next, so a particle that has turned white can stay white, and a pixel can fade instead of switching
off:

```diffstatic {data-lang=stacksl}
black white input z rank 0.8 0.7 latch select
```

`latch` is a switch with two thresholds. It turns on when its value goes above 0.8, here the 80th
percentile, since the value is a rank, and stays on until the value goes below 0.7. In between it
keeps whatever it was last frame. A value that hovers around one threshold then cannot flicker
across it: it has to travel the whole band.

The figure runs the grid from [Population statistics](#population-statistics) on its field, held
still this time, with fresh grain added every frame, `input z input 40 * noise4 0.15 * +`: the
kind of jitter a camera or a simulation brings. The columns are six frames running. The top row
paints the top quarter white with no memory:

```diffstatic {data-lang=stacksl}
black white input z input 40 * noise4 0.15 * + .>p75 select
```

The middle row latches the rank between the 70th and the 80th percentiles:

```diffstatic {data-lang=stacksl}
black white input z input 40 * noise4 0.15 * + rank 0.8 0.7 latch select
```

and the bottom row lets each pixel follow the top row's mask, lighting at once and falling 5% of
the way to black each frame it is off:

```diffstatic {data-lang=stacksl}
input z input 40 * noise4 0.15 * + .>p75 1 0.05 follow
```

```diffstatic_runner {data-lang=kotlin screenshot="assets/stacksl/population-memory.png" capture="box" graphics-context=true open-outputs=true wait-output=true wait-output-kind=display wait-output-channel=strip timeout="600" padding="8" embed=true hidden=true name="stacksl-population-memory" macro-file="assets/transcripts/stacksl_population_strips.yaml" capture-box="population_memory" alt="Three rows of six consecutive frames of white blobs on black. In the top row the blobs' edges are ragged and change from frame to frame. In the middle row the same blobs have clean edges that stay the same across all six frames. In the bottom row the blobs are a little larger, with soft grey fringes"}
// The transcript runs the grid beneath the docs renderer and draws this figure's strip into its own box.
```

Both thresholded rows paint a quarter of the field white in every frame. Without memory, 5.1% of
the pixels change colour from one frame to the next, all of them at the blobs' edges, where the
grain carries a pixel back and forth across the 75th percentile. With the latch, 0.6% do: a pixel
has to be carried right across the band to change, and the grain rarely carries it that far. The
follow keeps each blob's fringe lit for a few frames after the grain last carried it over, so
its edge is a soft grey that changes slowly, and the blobs cover a third of the field rather than
a quarter. The numbers are from a run of the same box, which writes them to its `white` output.

### The words

`<<name` pushes the value the register `name` held at the end of the last frame this invocation
ran, zero at first, and `>>name` sets what it holds at the end of this one. A read is always last
frame's value, whatever order the program reads and writes in, so this counts the frames each
invocation has run:

```diffstatic {data-lang=stacksl}
<<n 1 + >>n <<n
```

`latch`, `follow`, `age` and `rising` are built on the same registers, each keeping one of its own:

```diffstatic {data-lang=stacksl}
input length .>p90 age 5 >=          // above p90 for five frames running
input length .>p90 rising            // 1 on the frame it gets there
input length surprise 4 > 0.1 0.01 follow   // builds while rare, drains slowly while not
```

Registers can carry anything a program can compute. This one makes a threshold easier to keep the
longer a particle has kept it: the cutoff starts at the 80th percentile and drops a point for every
frame the particle has stayed above it, down to the 60th. `held` counts those frames, and goes back
to 0 the first frame the particle is below:

```diffstatic {data-lang=stacksl}
<<held >h
input length rank  0.8 <h 0.01 * 0.2 min -  >  =on
<h 1 + <on * >>held
```

The [cheatsheet](stacksl_cheatsheet.md#state-from-frame-to-frame) has each word's stack effect.

### Setting it up

The registers live in a state block, which the box makes before the module, as it makes its
`fieldStats` block, with how many invocations keep state:

```diffstatic {data-lang=kotlin}
val stats = fieldStatsHere(channels = 8)
// One register a particle for the latch: 40 MiB.
val state = stateHere(capacity = 1_000_000, registers = 1)
val module = computeModuleHere {}
module.color = "0.08 white input z rank 0.9 0.8 latch select"
```

A register is a `vec4` per invocation, kept twice with the frame each was written in, 40 bytes in
all. A read takes the newer of the two written before this frame and a write goes to the other, so
a vertex the GPU shades twice in a frame, or a module dispatched twice, steps once, and an
invocation that skips frames picks up where it left off. The frame number advances the first time
the block is used in a renderer frame, so a frame that does not use it does not age it.

Each invocation is known by a number from 0: its global invocation index in a compute, mesh or task
shader, `gl_VertexIndex` (plus 65,536 per instance) in a vertex shader, and `x + width × y` of the
pixel it shades in a fragment shader. Define `FIELD_INVOCATION_ID` before the slot to number them
yourself, for example by particle id after a sort; the population sketch samples by the same id.

Registers are given to slots by name, and anonymous ones by their order in the program, and a slot
keeps them when it is bound to a new program. Editing a threshold therefore leaves every latch
where it was; a name the new program no longer uses goes back to the block, and starts at zero for
whoever takes it next.

### From plain GLSL

The block is not StackSL's alone. A compute, vertex, fragment, mesh or task shader in the same box
reaches it with `#include "fieldState"`, then reads a register by name with `fieldStateGet(name)`,
which gives what this invocation set last frame (zero at first), and keeps a value for the next frame
with `fieldStateSet(name, v)`. Here each particle smooths its own speed over about a second and keeps
a glow that fades after it was last fast:

```diffstatic {data-lang=glsl}
#include "fieldState"

// ... in main(), after moving the particle:
float smoothed = mix(fieldStateGet(smoothed).x, speed, 1.0 / 60.0);
fieldStateSet(smoothed, vec4(smoothed));
float glow = speed > 0.45 ? 1.0 : fieldStateGet(glow).x * 0.97;
fieldStateSet(glow, vec4(glow));
```

The box makes the block as before, `stateHere(capacity = 500_000, registers = 2)`, one register for each
name. Names are found in the shader's text when the module builds and handed registers from the
same pool the box's `stack.auto` slots draw on, so a shader and a slot never collide, and running
out names every holder. Each shader property keeps its own names, so two modules of one box, each compiled from its own property, never share or give back each other's registers, and a property keeps its registers by name across edits, like a slot. The values
are `vec4`s, keyed by the same invocation number, and `FIELD_INVOCATION_ID` defined before the
include renumbers them in the same way. A name must be written out, not built by a macro, for the
module to see it.

### State limits

<div class="field-data-table" markdown>

| Limit | What happens |
| --- | --- |
| Capacity | An id at or past `capacity` reads 0 and keeps nothing, and the log says once which id it saw and what to raise the capacity to. |
| Registers | `stateHere(registers = …)` holds 1 to 64, 4 by default, shared by the box's slots. Running out refuses the program with an error naming each register's holder. |
| Memory | `40 × capacity × registers` bytes: 160 MiB for a million invocations and four registers. One block holds at most 2 GiB. |
| No block | A slot that uses a state word, or a shader that includes `fieldState`, in a box without `stateHere` is refused, with the call to add. |
| Installing | The first program to use state adds the block's buffers to the shader, so the module reloads instead of updating in place. |
| Overdraw | Two fragments that shade the same pixel in one frame both write its register, and which one is kept is not defined. |
| Neighbours | `<<name` reads this invocation's own register. Reading another's needs a neighbourhood, which a fragment shader does not have. |
| CPU | The CPU backend refuses the words, as it refuses population words. |

</div>

## Random numbers

Every pixel, vertex or particle can draw numbers of its own. `rand` draws again each frame and `Rand`
draws once and keeps it, so a shimmer is lowercase and a per-particle trait is capitalised. The
[random word reference](stacksl_cheatsheet.md#random-numbers) lists all of them; this section shows
how they behave over time and how to put one into an expression you already have.

The figure runs four programs at two moments a twentieth of a second apart, the top row and the
middle row, and the bottom row is the difference between them. `rand x` (first column) drew again
everywhere. `Rand x` (second) did not change at all. `0.5 hold x` (third) draws again every half
second, each invocation at its own moment, so about a tenth of the pixels changed. `2 wander x`
(fourth) glides, so every pixel changed a little and none jumped.

![Four columns of grey pixel noise in three rows. In the first column the top and middle squares are different noise and the bottom square, their difference, is noise too. In the second column the top and middle squares are the same and the bottom square is black. In the third the bottom square is black with a sparse scatter of bright pixels. In the fourth the bottom square is a faint, even dark grey](assets/stacksl/stacksl-random-frames.png)

To make one term of an expression random, put a suffix on it. This particle force has a fixed
strength of 0.4; the second line gives every particle a strength of its own between 0 and 0.4, drawn
once, because the suffix is a capital:

```diffstatic {data-lang=stacksl}
input xyz 0.8 * curl3 xyz 0.4 *
input xyz 0.8 * curl3 xyz 0.4.R *
```

`0.4.r` would draw again every frame instead. The suffix works on any token, a mark or a word as well
as a number. Here it scales the force stored in a mark:

```diffstatic {data-lang=stacksl}
input xyz 0.8 * curl3 xyz >force <force.R
```

For a draw between two numbers, write the range. This gives each particle a fixed size between 0.4
and 1.0:

```diffstatic {data-lang=stacksl}
0.4..1.0.R
```

For particles, the shapes are the ones you need most: `sphere` is a direction, `ball` a point
inside the unit ball, and `disc` a point inside the unit disc. This velocity sends every particle off
in its own fixed direction at its own speed:

```diffstatic {data-lang=stacksl}
Sphere 0.5..2.0.R *
```

Two terms that should agree draw from one named stream. A stream is the same number wherever the key
is the same, so two slots of one compute shader, or a vertex shader that defines `FIELD_INVOCATION_ID`
as the particle's index, agree. Here the colour reads the stream the velocity drew from, so the fastest
particles are also the brightest:

```diffstatic {data-lang=stacksl}
Sphere 0.5..2.0.R@1 *
white 0.5..2.0.R@1 0.5 * *
```

Random words combine with the [population statistics](#population-statistics) and with [state from
frame to frame](#state-from-frame-to-frame). `1.R .>p90` lights exactly a tenth of the particles, the
same tenth every frame. `rand 0.1 0.1 follow` is a random signal per particle, smoothed over frames.
`input length pdraw` gives each particle a speed drawn from the speeds all the particles had last
frame.

## Volumetric noise

The [volumetric word reference](stacksl_cheatsheet.md#volumetric-noise) records arities, defaults and output channels. The examples here show how those channels behave in a volume.

`noise` and `fbm` are two-dimensional. They fold `z` and `w` into the plane as a
small offset, so feeding them a 3D position gives you one picture, sliding slightly
sideways as depth changes, not a volume. Use the words below when you want a
volume.

The top row below is the 2D `fbm` sampled at six values of z: almost the same image
six times.

![Six z-slices each of the 2D fbm word, fbm3, and curl3](assets/stacksl/stacksl-volumetric-noise-slices.png)

The middle row is `fbm3` over the same six slices: six different fields, which is
what a volume should look like.

The bottom row is `curl3`, drawn by moving tracers through it. It has closed swirls
and no bright knots or holes, because it is divergence-free. That matters for
particles: a force field with sources and sinks collects particles into the sinks
and empties the sources, while a divergence-free one keeps them circulating.

<div data-code-lang="stacksl" markdown>

| Word | Stack | What it does |
| --- | --- | --- |
| `noise3` | `coord -- s` | 3D value noise over `coord.xyz`, exactly `0..1`. |
| `noise4` | `coord -- s` | 4D value noise over `coord.xyzw` — a volume that animates in w. |
| `fbm3` | `coord octaves lacunarity gain -- s` | fractal `noise3`. Arities 1..4; defaults 5, 2.0, 0.5. |
| `fbm4` | `coord octaves lacunarity gain -- s` | fractal `noise4`. |
| `curl3` | `coord epsilon octaves -- vec` | divergence-free curl noise; `.xyz` is the vector. |
| `worley3`, `voronoi3` | `coord -- vec` | cellular: `.x` F1, `.y` F2, `.z` F2-F1 (cell walls), `.w` a per-cell constant. |
| `fbmd3` | `coord epsilon octaves -- vec` | `.x` is `fbm3`, `.yzw` its gradient — a surface normal in one word. |
| `warp3` | `coord strength octaves -- s` | domain-warped `fbm3`: filaments and folds instead of clouds. |

</div>

The range of `fbm3` is exactly `0..1` for any octave count, lacunarity and gain.
The 2D `fbm` falls slightly short of 1, so `fbm 0.5 -` is not quite centred on
zero; used as a force, that small bias adds up to a drift. Use `fbm3` when the
centre matters.

`curl3` is divergence-free to rounding error. A particle simulation can still accumulate
error from its timestep and integration method.

A particle force:

```diffstatic {data-lang=stacksl}
input xyz 2.2 * curl3 xyz 0.4 *
```

Cell walls, which `worley3` hands you directly:

```diffstatic {data-lang=stacksl}
input 6 * worley3 z 1- 8 pow
```

A cheap two-octave field for something evaluated per particle per frame:

```diffstatic {data-lang=stacksl}
input 2 fbm3.2
```

## Fitting a program's literals

[`StackSLFit`](reference/languages.md#stackslfit-kt-stackslfit) adjusts the numbers in a program until its image matches a target
image. It runs the program on the CPU and follows the exact gradient of the
difference, computed by automatic differentiation. Take this palette program,
whose every number is a parameter the fit can move:

```diffstatic {data-lang=stacksl}
uv 3.0 * fbm
0.5 0.5 0.5 1 vec4
0.5 0.5 0.5 1 vec4
1.0 1.0 1.0 1 vec4
0.0 0.33 0.67 1 vec4
palette
```

Here the target is the same program with some of its palette numbers changed, so
a correct answer exists. The figure shows the target, the starting image, the
fitted image, what is left of the difference, and the loss falling over the
steps:

![Differentiable StackSL: target, seed, fitted and residual, with the loss trajectory](assets/stacksl_fit/stacksl_fit_recovery.png)

The fit takes a starting program and a target image rendered at the same size:

```diffstatic {data-lang=kotlin}
val template = StackSLCpu.stillTemplate()
val target = StackSLCpu.renderProgram(targetProgram, template, 64, 64)
val result = StackSLFit.fit(seedProgram, target, template, dim = 64, iterations = 80)

println(result.fittedProgram) // StackSL source, with the fitted numbers in place
result.report().forEach(::println) // wire #1  '0.5' at 2:1  0.5 -> 0.59025836
```

The result is a program: the fitted values are written back where the original
numbers were, so `result.fittedProgram` can be pasted into a `stackSL` box and
run on the GPU, where it draws the same image.

Fitting works when the target is something a StackSL program could have drawn.
A photograph, or any other target, has not been tried. Before fitting, know what
the gradient can and cannot pass through:

- `threshold`, `floor`, `ceil`, `round`, `posterize`, `hash`, `select` and the
  comparisons pass no gradient, so numbers before them cannot be fitted. Words
  that replace the stack value, such as `uv`, `p`, `time`, `pi` and the named
  colours, likewise cut off what came before.
- A noise frequency does fit, although `fbm` uses `floor` inside: the gradient
  flows through the smooth blend between lattice cells.
- `saturate` clamps, and a clamped pixel contributes nothing. A starting image
  that is mostly blown out leaves the fit almost nothing to follow.

The loss is a per-pixel sum of squares with no term for structure, so judge a
fit by the residual panel rather than the loss number. The
[`stacksl_fit_demo`](agent_transcripts.md#stacksl_fit_demo) starting point runs this fit.

## Specializing a program

The CPU backend renders a program by interpreting its GLSL once per pixel, and
most of what it does each time is the same: it calls the same helpers, runs the
same octave loop five times, and multiplies the same constants. Only `fragUV`
changes. [`GlslPartialEvaluator`](reference/languages.md#glslpartialevaluator-kt-glslpartialevaluator) runs the shader once
with everything but `fragUV` known and keeps only the arithmetic that depends on
the pixel. What is left, the *residual*, is a straight-line program with no
calls, loops or variables. This is partial evaluation, and an interpreter
specialized to one program in this way is what Futamura called compiling it.

The classic first example is a power function with a known exponent. The loop
runs while specializing, so the residual is four multiplications:

```diffstatic_runner {data-lang=kotlin screenshot="assets/stacksl/partial-eval-power.png" embed=true alt="Residual GLSL for power(x, 5): four lines each multiplying the previous temp by fragUV.x, then outColor = vec4(t4, 0.0, 0.0, 1.0)"}
:::static
import afield.lang.stacksl.cpu.*

val shader =
    """
    #version 450
    layout(location = 0) in vec2 fragUV;
    layout(location = 0) out vec4 outColor;
    float power(float x, int n) {
        float r = 1.0;
        for (int i = 0; i < n; i++) r *= x;
        return r;
    }
    void main() { outColor = vec4(power(fragUV.x, 5), 0.0, 0.0, 1.0); }
    """.trimIndent()

val residual = GlslPartialEvaluator.specialize(shader)
markdown("residual", "```glsl\n" + residual.toGlsl() + "```")
```

A StackSL program is specialized the same way, through the template it renders
in. Each residual below renders to exactly the interpreter's floats, bit for bit,
which the box checks:

```diffstatic_runner {data-lang=kotlin screenshot="assets/stacksl/partial-eval-programs.png" embed=true alt="A table of four StackSL programs with the lines of GLSL each compiles to, the operations left in its residual, the most common residual operations, and yes in the identical column for every row"}
:::static
import afield.lang.stacksl.cpu.*

val programs = [
    "uv saturate",
    "uv 4.0 * fbm palette saturate",
    "p 6 kaleido fbm palette saturate",
    "uv 0.5 0.5 vec2 - length 20 * time - sin 0.5 * 0.5 +",
]

val rows = programs.map { program ->
    val source = StackSLCpu.expandStackAuto(StackSLCpu.stillTemplate(), program)
    val residual = GlslPartialEvaluator.specialize(source)
    val interpreted = StackSLCpu.renderFragment(source, 48, 48)
    val specialized = residual.render(48, 48)
    val identical =
        interpreted.rgba.indices.all { interpreted.rgba[it].toRawBits() == specialized.rgba[it].toRawBits() }
    val top = residual.operationHistogram().take(3).joinToString(", ") { (op, n) -> "`$op` $n" }
    "| `$program` | ${source.lines().size} | ${residual.operationCount} | $top | ${if (identical) "yes" else "**no**"} |"
}

markdown(
    "programs",
    "| program | GLSL lines | residual ops | most common | identical |\n|---|---|---|---|---|\n" +
        rows.joinToString("\n"),
)
```

The residual of `uv 4.0 * fbm palette saturate` is about 300 operations: the
five `fbm` octaves are unrolled and every constant is folded in. Printed with
`residual.toGlsl()` it is an ordinary fragment shader; the tests read it back and
render it again to check that nothing was lost in printing.

Run on one core at 96 by 96, the residual is faster, but not by much (the
measurement is `GlslPartialEvaluatorMeasurements`, run with `./gradlew jvmMeasurements`):

| program | interpreter | residual | speedup |
|---|---|---|---|
| `uv saturate` | 0.072 s | 0.062 s | 1.2x |
| `uv 4.0 * fbm palette saturate` | 0.740 s | 0.488 s | 1.5x |
| `p 6 kaleido fbm palette saturate` | 0.877 s | 0.502 s | 1.7x |
| `uv 0.5 0.5 vec2 - length 20 * time - sin 0.5 * 0.5 +` | 0.068 s | 0.053 s | 1.3x |

Specializing removes the interpreter's calls, loops and variable lookups, and
those turn out to be the smaller part of its cost. The residual writes `+ - * /` and swizzles into values it reuses from
pixel to pixel, but the builtins (`fract`, `dot`, `mix`) still make a new value
each time, and that is most of what remains.

The specializer refuses, rather than approximates, what it cannot make
straight-line: a loop whose bound depends on the pixel, an array index that
depends on the pixel, and a `discard` or `return` inside a branch on the pixel.
None of the gallery programs uses any of these. A branch on the pixel becomes a
select (`c ? a : b`).

??? aside "How the specializer is built"
    It is not a second evaluator. `GlslPartialEvaluator` runs the CPU backend's own
    `GlslMachine` over one more scalar algebra, beside the `Float`, autodiff and
    interval ones: a value is either known (and folded by the `Float` algebra, so with
    the same bits) or a node of the residual. Unrolling and inlining are what the
    machine does anyway. A branch on an unknown condition already ran both arms for the
    interval algebra; the only change was to hand the join its condition. Nodes are
    hash-consed (shared subexpressions are one node) and unused ones dropped.
    `GlslPartialEvaluatorTest` checks every gallery program through both the printed GLSL
    and the JVM register program. The `stacksl_partial_eval` starting point edits a
    program and reprints its residual.

## Built-in vocabulary

Stack and input:

```diffstatic {data-lang=stacksl}
dup drop swap over rot nip tuck
input in uv time t hash h
=name >name <name
```

Math:

```diffstatic {data-lang=stacksl}
+ - * / mod pow min max neg abs floor ceil fract
sqrt inversesqrt exp log sin cos tan asin acos atan atan2
normalize length len length2 len2 length3 len3 length4 len4
sum prod any all x+y xylen rgbnorm
dot cross standoff standoff2 standoff3 mix lerp step smoothstep
lt lte gt gte eq neq and or not
```

Domain:

```diffstatic {data-lang=stacksl}
tile repeat polar cart spiral twist kaleido
```

Creative:

```diffstatic {data-lang=stacksl}
noise perlin fbm pulse fm palette cos-palette
noise3 noise4 fbm3 fbm4 curl3 worley3 voronoi3 fbmd3 warp3
luma saturate clamp mirror smooth sigmoid softplus threshold band ramp posterize bias gain tonemap
ryb ryb2rgb from-ryb rgb2ryb to-ryb
oklab oklab2rgb from-oklab rgb2oklab to-oklab
saturation contrast grade
ema ema-diff diff-ema dema
sample sample0 sample1 sample2 sample3
sample-abs prev state gather gather0 gather1 gather2 gather3
texelSize textureSize
laplace laplacian blur blur5 blur9 sobel gradient gradient.r gradient.g gradient.b gradient.a divergence curl
```

Volumetric noise:

```diffstatic {data-lang=stacksl}
noise3 noise4 fbm3 fbm4 curl3 fbmd3 warp3 worley3 voronoi3
```

Phase noise:

```diffstatic {data-lang=stacksl}
qnoise phnoise phrot
```

Random numbers (capitalise a generator for its fixed form: `Rand`, `Gauss`, `Coin`):

```diffstatic {data-lang=stacksl}
rand jitter gauss expo poisson coin dice either sphere ball disc
hold wander walk id pquant pdraw pnormal
```

Word references:

```diffstatic {data-lang=stacksl}
apply call invoke
```

Constants:

```diffstatic {data-lang=stacksl}
pi tau e
black white gray red green blue cyan magenta yellow orange
```

## Notes for LLMs and genetic search

Prefer short, valid fragments. `uv fbm palette saturate` is better seed material than a long fragile program.

Use definitions to protect useful motifs:

```diffstatic {data-lang=stacksl}
: motif uv 6.0 * time + fbm ;
motif palette
```

Leave dead experiments in the source if you want. The compiler lowers pure expressions through SSA and emits only values that feed the returned top-of-stack color:

```diffstatic {data-lang=stacksl}
1 2 + drop      # computed, then pruned
uv fbm palette  # returned
```

Use `tolerant = true` for mutation runs. Unknown words become no-ops with warnings; strict mode reports them as errors for authoring.

When a program becomes too short, it still returns a valid `vec4`, so mutation makes strange images rather than broken shaders.

## See also

Use [interval analysis](stacksl_intervals.md) to bound the output of a shader, or
[evolve a shader](stacksl_evolve.md) by searching over StackSL programs.

## API reference

- Fitting the numbers in a shader program: [`StackSLFit`](reference/languages.md#stackslfit-kt-stackslfit) —
  [`fit`](reference/languages.md#stackslfit-kt--stackslfit--fit).

- Specializing and running the shader: [`GlslPartialEvaluator.specialize`](reference/languages.md#glslpartialevaluator-kt--glslpartialevaluator--specialize), [`StackSLCpu`](reference/languages.md#stackslcpu-kt-stackslcpu), [`StackSLCpu.renderFragment`](reference/languages.md#stackslcpu-kt--stackslcpu--renderfragment).
