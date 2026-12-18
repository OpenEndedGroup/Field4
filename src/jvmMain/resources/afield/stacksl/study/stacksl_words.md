# StackSL words

Generated from `public/docs/stacksl_cheatsheet.md` by `tools/stacksl_conversation_documents.py`;
do not edit here. Stack effects read `a b -- c`, top of stack on the right. Search this guide
for a word rather than reading it all. Texture sampling (`sample`, `prev`, feedback) is left out:
a study renders single-pass programs and refuses those words.

## How a program runs

The smallest complete program is one word and a clamp:

```stacksl
uv saturate
```

| Stage | Meaning |
| --- | --- |
| Push | Numbers, colors, `uv`, `p`, `prev`, external reads, vector literals, and store reads put values on the stack. |
| Transform | Math, swizzles, noise, color grading, and suffix modifiers consume values and push results. |
| Sample | `sample`, `sample-abs`, and `gather` read configured textures, usually the previous frame; coordinates are raw by default and `.w` variants wrap. |
| Return | The top value becomes the color unless explicit `->0` through `->3` writes override channels. |

## Inputs and constants

`uv` runs `0..1` across the frame; `p` is the same coordinate centred on zero, which is the one to reach for whenever a figure has a middle.

```stacksl
p 4 * phacelle palette saturate
```

| Word | Pushes | Use |
| --- | --- | --- |
| `?name` | host GLSL value | read an existing host-side GLSL `vec4`, for example `?pc.foo` or `?pc.inData.p[idx].posvel.Z`. |
| `[x]`, `[x,y]`, `[x,y,z]`, `[x,y,z,w]` | vector literal | bracketed vector literal; missing z/w use StackSL's usual `0,1` fillers. |
| `[3x,2y,2z,0x]` | stack selector | build a vector from stack-indexed swizzles; `0` is top of stack, so this consumes four values. Compact swizzles such as `[2yz]` are also valid. |
| `black`, `blue`, `cyan`, `gray`, `green`, `grey`, `magenta`, `orange`, `red`, `white`, `yellow` | named color | RGBA colors. |
| `e`, `pi`, `tau` | scalar constant | splatted to all four channels. |
| `hash`, `h` | `vec4(hash)` | third coordinate or per-pixel seed from `stack_in.z`. |
| `input`, `in` | `stack_in` | the full `vec4(x, y, z_or_hash, time)`. |
| `p`, `pos`, `center`, `centered` | `vec4(uv.xy - 0.5, 0, 1)` | centered coordinate for rings, angles, radial waves. |
| `time`, `t` | `vec4(time)` | time from `stack_in.w`. |
| `uv` | `vec4(uv.xy, 0, 1)` | normalized texture coordinate in `0..1`. |

## Complex arithmetic and rotation weights

Start a program with `@types` to use compile-time types. A complex value has **rotation weight** \(k\) if rotating the inputs by an angle \(\theta\) multiplies that value by \(e^{ik\theta}\). This program reads the first two input lanes as a weight-1 complex number and squares it.

```stacksl
@types
assume-c1 dup *
```

| Word | Stack | Effect |
| --- | --- | --- |
| `assume-c1` | input → complex | Read xy as a complex value of weight 1. Use `assume-c0`, `assume-c-1`, or another signed integer weight to declare a different action. |
| `assume-r0` | input → real | Read x and declare it invariant under rotation. |
| `as-raw` | value → raw | Keep the four lanes and continue with ordinary StackSL words. |
| `i` | → complex | The imaginary unit, of weight 0. |
| `conj` | complex → complex | Conjugate the value and negate its weight. |
| `norm2` | complex → real | Square the magnitude, including at zero. |
| `real`, `imag`, `.re`, `.im` | complex → real | Read a component of a weight-zero complex value. |
| `to-complex` | real → complex | Put a real invariant in the real lane of a weight-zero complex value. |
| `cis` | real → complex | Compute `cos(phase) + i*sin(phase)` with weight 0. |
| `tanh` | real → real | Apply the hyperbolic tangent to a real invariant. |

```stacksl
@types
p assume-c1 >a
?pc.b assume-c1 >b
?pc.c assume-c1 >c
<a dup * <b conj *
<a conj <b * imag sin <c *
+
```

## Stack words

All values are `vec4`. Swizzles turn selected channels back into a `vec4`: one channel is splatted, two channels become `xy,0,1`, three become `xyz,1`, and four stay four-wide. The dot prefix is optional.

```stacksl
p polar
dup y 0.2t + >y
cart
fbm
sigmoid
palette
```

| Word | Stack | Effect |
| --- | --- | --- |
| `.x`, `.xy`, `.rgb`, `w`, `rgba`, etc. | `a -- b` | swizzle; channels may use `xyzw` or `rgba`. |
| `drop` | `a --` | Discards the top value. Everything below it stays in the same order. |
| `dup` | `a -- a a` | Copies the top value without consuming it. Use the two copies when one result feeds two later operations. |
| `nip` | `a b -- b` | Removes the second value while keeping the top. This discards an earlier intermediate result. |
| `noop` | `--` | Leaves the stack unchanged. It can occupy a program slot without changing the result. |
| `over` | `a b -- a b a` | Copies the second value onto the top. Both original values remain available below it. |
| `rot` | `a b c -- b c a` | Moves the third value to the top while preserving the order of the other two. The stack effect is `a b c -- b c a`. |
| `swap` | `a b -- b a` | Exchanges the top two values. Use it to reverse operands before subtraction or division. |
| `tuck` | `a b -- b a b` | Copies the top value below the previous value. The original top remains on top. |
| `vec2`, `v2` | `x y -- vec` | construct from the `.x` channel of stack values. |
| `vec3`, `v3` | `x y z -- vec` | construct from the `.x` channel of stack values. |
| `vec4`, `v4` | `x y z w -- vec` | construct from the `.x` channel of stack values. |

## Number forms and suffixes

Suffixes let you write modulation where you are already thinking about a number. The same modifiers work as numeric literals, top-of-stack amplitude operators, and top-of-stack driver operators.

```stacksl
uv 6 * ]sh10 palette saturate
```

| Form | Example | Means |
| --- | --- | --- |
| Channel suffix | `0.7r`, `0.2g`, `0.1b`, `1a` | push a channel-weighted vector. |
| Plain number | `0.25` | push `vec4(0.25)`. |
| Pulse wave | `0.5pulse4d0.2` | amount times a pulse train; `d` sets duty fraction. |
| Stacked suffixes | `0.4s3q8`, `p ]fbm4q8` | suffixes compose left-to-right; later suffixes use the previous suffix result as their driver. |
| Range vector | `0.1_0.2` | push `vec4(0.1, 0.133333, 0.166667, 0.2)`; useful for four memory scales. |
| Sample hold | `0.5sh10` | amount times stepped random values, changing at integer buckets of `time * 10`. |
| Time suffix | `0.48t` | push `time 0.48 *`. |
| Time wave | `0.5c`, `0.5s2`, `0.5tri3p0.2` | amount times a normalized oscillator; number after the modifier is frequency, `p` is phase. |
| Top amplitude | <code>expr &#124;c1.8p0.2</code> | consume `expr` as amount and multiply by a time/spatial/noise factor. |
| Top driver | `expr ]wr18` | consume `expr` as the oscillator/noise driver; amplitude is one. |
| Random scale | `3.r`, `<bar.R` | the token times a [random draw](#random-numbers) in `0..1`: `3 rand *`, `<bar Rand *`. The dot matters: `3r` is still the red channel. |
| Random spread | `0.5.j`, `0.5.J` | the token times a draw in `-1..1`. |
| Random distribution | `2.gauss`, `1.expo`, `4.poisson`, `0.3.coin`, `6.dice` | the token as the scale of `gauss` and `expo`, or the operand of `poisson`, `coin` and `dice`. Capitalise for a fixed draw: `2.Gauss`. |
| Random range | `0.2..0.8.r`, `1..3.R` | a uniform draw between the two numbers. |
| Random stream | `3.R@1`, `Rand@1` | draw from stream 1, shared by every token that names it. |

## Modifier alphabet

`|` keeps the default driver, usually time or input coordinates. `]` changes the driver to the consumed top value.

```stacksl
p ]wr14 palette saturate
```

| Group | Modifiers | What they do |
| --- | --- | --- |
| Coordinates | `ang`, `cx`, `cy`, `hash`, `rad`, `x`, `y` | use input `uv`, centered `uv`, radial distance, angle, or hash. |
| Oscillators | `c`, `pulse`, `s`, `saw`, `sq`, `tri` | cosine, pulse train, sine, saw, square, and triangle waves in `0..1`. |
| Shaping | `q` | quantize the current suffix result to `N` levels; `q8` gives eight levels. |
| Random time | `j`, `n`, `sh` | jitter hash, smooth value noise, and sample-hold hash from scalar phase; default phase is `time` in `.w`. |
| Spatial noise | `fbm`, `grain`, `noise` | noise/fbm/hash over coordinates for offsets, masks, and material texture. |
| Spatial waves | `wa`, `wr`, `wx`, `wy` | sine waves across angle, radius, x, or y. |
| Time and channels | `a`, `b`, `g`, `r`, `t` | time scalar from `.w`, or put the amount into one RGBA channel. |

## Math and logic

Eighteen stripes: take the `x` lane, scale it, fold it through `sin`, then bring the `-1..1` result back into `0..1` before colouring it.

```stacksl
uv x 18 * sin 0.5 + 0.5 * palette saturate
```

| Word | Stack | Effect |
| --- | --- | --- |
| `!=`, `<>`, `neq` | `a b -- mask` | not-equal comparison mask in `0..1`. |
| `*`, `mul` | `a b -- c` | Multiplies corresponding lanes. A scalar literal is splatted, so `uv 2 *` scales every channel. |
| `+`, `add` | `a b -- c` | Adds corresponding lanes. Use a vector literal when each channel needs a different offset. |
| `-`, `sub` | `a b -- c` | Subtracts the top vector from the one below it. Operand order matters: `3 1 -` returns 2. |
| `/`, `div` | `a b -- c` | Divides the lower vector by the top vector lane by lane, protecting small denominators. It is the guarded division form rather than raw GLSL division. |
| `1-` | `a -- b` | Subtracts each lane from one. On a `[0,1]` mask it swaps foreground and background. |
| `<`, `lt` | `a b -- mask` | less-than comparison mask in `0..1`. |
| `<=`, `lte` | `a b -- mask` | less-than-or-equal comparison mask in `0..1`. |
| `=`, `eq` | `a b -- mask` | equality comparison mask in `0..1`. |
| `>`, `gt` | `a b -- mask` | greater-than comparison mask in `0..1`. |
| `>=`, `gte` | `a b -- mask` | greater-than-or-equal comparison mask in `0..1`. |
| `abs` | `a -- b` | Takes the absolute value of each lane. Negative and positive inputs of equal magnitude become equal. |
| `acos` | `a -- b` | Computes inverse cosine per lane, returning radians. Inputs must be in the cosine range `[-1,1]`. |
| `and` | `a b -- mask` | Thresholds the absolute input lanes at 0.5, then takes their minimum. A lane is true only when both inputs pass the threshold. |
| `asin` | `a -- b` | Computes inverse sine per lane, returning radians. Inputs must be in `[-1,1]`. |
| `atan` | `a -- b` | Computes inverse tangent per lane, returning radians. |
| `atan2` | `y x -- a` | Computes the angle from y and x, with x on top of the stack. The result is in radians and distinguishes quadrants. |
| `ceil` | `a -- b` | Rounds each lane upward to an integer-valued float. For example, `1.2 ceil` produces 2 in every lane. |
| `cos` | `a -- b` | Computes cosine per lane from angles in radians. Its output lies in `[-1,1]`. |
| `exp` | `a -- b` | Raises e to each lane’s value. Large positive inputs can overflow. |
| `floor` | `a -- b` | Rounds each lane downward to an integer-valued float. Negative values round toward negative infinity. |
| `fract` | `a -- b` | Subtracts the floor from each lane, giving its fractional part in `[0,1)`. Use it to repeat a ramp. |
| `inversesqrt` | `a -- b` | Computes the reciprocal square root per lane. Use positive inputs when a finite result is required. |
| `log` | `a -- b` | Computes natural logarithm per lane. Use positive inputs; zero and negative values do not produce finite real results. |
| `max` | `a b -- c` | GLSL-style binary max. Use `max.1` or `vmax` to reduce RGBA channels. |
| `min` | `a b -- c` | GLSL-style binary min. Use `min.1` or `vmin` to reduce RGBA channels. |
| `mix`, `lerp` | `a b t -- c` | raw GLSL mix; `t` is not clamped. |
| `mix.c`, `lerp.c` | `a b t -- c` | mix with `t` hard-clamped to `0..1`. |
| `mix.sc`, `lerp.sc` | `a b t -- c` | mix with `t` soft-clamped toward `0..1`. |
| `mod` | `a b -- c` | safe modulo with small-denominator protection. |
| `neg`, `negate` | `a -- b` | Negates each component, reversing its sign. This is distinct from `1-`, which complements around one. |
| `not` | `a -- mask` | Inverts a boolean-like mask using a 0.5 threshold. Use it after a comparison to reverse the selection. |
| `or` | `a b -- mask` | Combines two boolean-like vectors using the 0.5 threshold. A true input can make the corresponding output lane true. |
| `pow` | `a b -- c` | Raises each lane of the lower value to the corresponding power on top. This follows raw GLSL power behavior; use `pow.safe` for an absolute base. |
| `pow.safe` | `a b -- c` | Applies power using the absolute base and the safe form. Choose it when signed input may cross zero. |
| `select`, `if` | `false true condition -- c` | choose per lane with a boolean-ish `0.5` threshold. |
| `sin` | `a -- b` | Computes sine per lane from angles in radians. Map its `[-1,1]` range before using it directly as a colour. |
| `smoothstep` | `lo hi x -- c` | Interpolates smoothly from zero to one between the lower and upper edges. The stack order is low edge, high edge, then the value to test. |
| `sqrt` | `a -- b` | Computes the square root of each lane. Negative inputs do not have a real-valued result. |
| `step` | `edge x -- c` | Returns zero below the edge and one at or above it, independently per lane. Push the edge before the value. |
| `tan` | `a -- b` | Computes tangent per lane from radians. Values grow rapidly near odd multiples of half pi. |

## Reducers and geometry

A reducer collapses a `vec4` to one number splatted across all four lanes, which is how a distance becomes a shape: `length` of the centred coordinate is the radius, and `pulse` keeps a soft band at one radius, so this is a ring.

```stacksl
p length 0.5 0.08 pulse white *
```

| Word | Stack | Effect |
| --- | --- | --- |
| `average`, `avg`, `mean` | `a -- s` | Averages the four RGBA lanes and splats the result. This is a channel reduction, not an average of the whole stack. |
| `cross` | `a b -- c` | Computes the cross product of the xyz components and sets alpha to one. Parallel input directions give a zero xyz vector. |
| `distance2` | `a b -- s` | Measures Euclidean distance using xy only and splats the result. Ignore z and w when measuring screen-space separation. |
| `distance3` | `a b -- s` | Measures Euclidean distance using xyz and splats the result. The fourth channel does not affect the distance. |
| `distance` | `a b -- s` | Measures Euclidean distance across all four components and splats it. Use `distance2` or `distance3` when w is metadata rather than a coordinate. |
| `dot` | `a b -- s` | Sums the products of corresponding components and splats the result. All four lanes contribute. |
| `intermediate` | `values -- values` | adjacent midpoints; use `.2` through `.8` or `.all`. |
| `length`, `len`, `length2`, `len2` | `a -- s` | Measures the length of xy and splats it. On `p`, this is distance from the image centre. |
| `length3`, `len3` | `a -- s` | Measures the xyz length and splats it. Use it for three-dimensional coordinates. |
| `length4`, `len4` | `a -- s` | Measures the full four-component length. A nonzero w therefore contributes to the result. |
| `luma` | `color -- s` | Computes brightness with weights 0.2126 red, 0.7152 green and 0.0722 blue. The scalar result is copied into all lanes. |
| `median`, `med` | `a -- s` | middle-ish channel value. |
| `normalize` | `a -- b` | component vector normalize. |
| `sum` | `a -- s` | Adds the RGBA components and splats the total. This reduces one vector, rather than adding several stack values. |
| `prod`, `product` | `a -- s` | Multiplies the RGBA components and splats the product. A zero component makes the whole result zero. |
| `any`, `all` | `a -- mask` | boolean-ish channel reducers using threshold `0.5`. |
| `x+y`, `xplusy` | `a -- s` | Adds the x and y lanes and splats the result. On `uv` this makes a diagonal ramp. |
| `xylen` | `a -- s` | Measures xy length, like `length`. It makes the chosen coordinate plane explicit in a longer program. |
| `rgbnorm`, `rgb-normalize` | `color -- color` | Normalizes the RGB vector while preserving alpha. Use it when colour direction should change independently of opacity. |
| `rotate` | `point angle -- point` | rotate `point.xy` by `angle.x` radians. |
| `rotates` | `point center angle -- point` | rotate `point.xy` around `center.xy` by `angle.x` radians. |
| `sort` | `values -- values` | stack-wide component sort; use `.2` through `.8` or `.all`. |
| `standoff` | `a b c -- d` | `safeNormalize(a - b) * c + b`, normalizing over all four lanes. |
| `standoff2` | `a b c -- d` | same as `standoff`, but the safe normalization length is computed over `xy`; `z/w` are still carried and scaled. |
| `standoff3` | `a b c -- d` | same as `standoff`, but the safe normalization length is computed over `xyz`; `w` is still carried and scaled. |
| `vmax`, `maximum` | `a -- s` | Selects the largest RGBA component and splats it. Use ordinary `max` to compare two vectors lane by lane. |
| `vmin`, `minimum` | `a -- s` | Selects the smallest RGBA component and splats it. Use ordinary `min` to compare two vectors lane by lane. |
| `>x`, `>y`, `>z`, `>w` | `a b -- c` | replace one lane of `a` with `b.x`. |

## Domain transforms

These change the coordinate before anything is read at it, so they compose: six mirrored sectors, then a twist that grows with radius, and only then the noise.

```stacksl
p 6 kaleido
1.7 twist
3.0 *
fbm
palette
saturate
```

| Word | Stack | Effect |
| --- | --- | --- |
| `cart`, `cartesian` | `polar -- coord` | Converts radius and angle back into xy, preserving z and w. The angle is in radians. |
| `kaleido`, `kaleidoscope` | `coord sectors -- coord` | angular mirror/repeat over `sectors.x`; short form uses six sectors. |
| `polar` | `coord -- polar` | Converts xy into radius and angle, preserving z and w. The angle is in radians, so radius and angle can be transformed separately before `cart`. |
| `repeat` | `a -- b` | Applies `fract` per lane to wrap values into `[0,1)`. This repeats a coordinate or ramp rather than repeating program execution. |
| `spiral` | `coord amount -- coord` | polar twist by radius and log-radius terms; short form uses `tau`. |
| `tile` | `coord scale -- coord` | `vec4(fract(coord.xy * scale.xy), coord.zw)`; short form uses scale `1`. |
| `twist` | `coord amount -- coord` | rotate `coord.xy` by `radius * amount.x`; short form uses `tau`. |

## Creative operators

The shapers you reach for once a field exists. Here a noise field is remapped onto `0.2..0.8`, quantised to six levels, and pushed off centre before it is coloured.

```stacksl
uv 5 * fbm
0.2 0.8 ramp
6 posterize
0.62 bias
palette
```

| Word | Stack | What it does |
| --- | --- | --- |
| `alpha` | `base modulation range -- alpha` | raw EMA-alpha time-constant modulation: decay rate is multiplied by `pow(range, modulation)`; negative base alpha keeps a negative output sign. |
| `alpha.c` | `base modulation range -- alpha` | clamped variant: base alpha is clamped to `1e-6..0.999999`, modulation to `-1..1`. |
| `alpha.sc` | `base modulation range -- alpha` | soft-clamped variant for bounded modulation without a hard edge. |
| `band` | `x center width -- mask` | `step(center - abs(width), x) - step(center + abs(width), x)`; short form defaults to center `0.5`, width `0.1`. |
| `bias` | `value amount -- out` | `x / (((1 / b - 2) * (1 - x)) + 1)`, where `b = clamp(amount, 0.00001, 0.99999)`; short form uses neutral `0.5`. |
| `bitcrush`, `bit-crush` | `value bits -- out` | quantize normalized lanes to a bit depth; short form defaults to `4`, explicit forms are `bitcrush.1` and `bitcrush.2`. |
| `contrast` | `color amount -- color` | `(color - 0.5) * amount + 0.5`; short form amount defaults to `1.2`. |
| `ema` | `current previous alpha -- smooth` | `mix(previous, current, alpha)`; use `prev 0.006_0.09 ema` for RGBA memories at different speeds. |
| `ema.c`, `ema.sc` | `current previous alpha -- smooth` | hard- or soft-clamped alpha variants. |
| `ema-diff`, `diff-ema`, `dema` | `current previous alpha -- diff` | `current - mix(previous, current, alpha)`, useful for edges and motion energy. |
| `ema-diff.c`, `ema-diff.sc`, `diff-ema.c`, `diff-ema.sc`, `dema.c`, `dema.sc` | `current previous alpha -- diff` | hard- or soft-clamped alpha variants. |
| `fbm` | `coord -- s` | Evaluates five-octave fractal noise from the input coordinates. Use it as a multiscale texture or displacement signal. |
| `fm` | `phase carrier mod -- wave` | `sin(phase + mod * sin(carrier))`; has defaults when short. |
| `fmchirp` | `x freq mod modPhase phase chirp modChirp inputPow outputPow -- out` | `x + spow(sin(phi + sin(mu)), outputPow)`, where `xw = spow(x, inputPow)`, `phi = tau * (freq*xw + phase + chirp*xw*xw)`, `mu = tau * (mod*xw + modPhase + modChirp*xw*xw)`, and `spow(x,e) = sign(x) * abs(x)^e`; `fmchirp.8` uses `input.x` as implicit x. |
| `gain` | `value amount -- out` | `mix(0.5*bias(2*x, a), 1 - 0.5*bias(2*(1 - x), a), step(0.5, x))`; short form uses neutral `0.5`. |
| `grade` | `color lift gain gamma -- color` | `pow(max((color + lift) * gain, 0), max(abs(gamma), 0.0001))`; short form uses neutral lift/gain/gamma. |
| `gray-code`, `graycode`, `gray-encode` | `value -- out` | convert normalized 16-bit lanes into Gray code. |
| `gray-decode`, `ungray` | `value -- out` | decode normalized 16-bit Gray-code lanes. |
| `lfsr` | `state -- out` | step a coupled `vec4` 16-bit LFSR. |
| `mirror` | `a -- b` | `1 - abs(2*fract(a/2) - 1)`. |
| `noise`, `perlin` | `coord -- s` | Evaluates value noise at `coord.xy + coord.zw * 0.07`. The extra channels therefore shift the sampled location. |
| `palette`, `cos-palette`, `cosine-palette` | `t a b c d -- color` | cosine palette `a + b*cos(t*c + d)`; one-value short form gives a useful default palette. |
| `clamp` | `value low high -- out` | GLSL clamp; one-value short form clamps to `0..1`. |
| `phacelle`, `directional-noise` | `point frequency offset normalization -- vec` | directional phasor noise; optionally consume a quoted pattern word before or after the arguments. |
| `posterize` | `value levels -- out` | quantize normalized lanes to a level count; short form uses `6`. |
| `pulse` | `x center width -- mask` | soft band around `center`; with fewer than three values defaults to center `0.5`, width `0.08`. |
| `ramp` | `x low high -- out` | remap `low..high` into a clamped `0..1` ramp. |
| `sat`, `saturate` | `color -- color` | Clamps all four channels to `[0,1]`. Put it at the end of a colour program when intermediate math may exceed display range. |
| `saturation`, `sat-color` | `color amount -- color` | adjust color saturation; short form amount defaults to `1`. |
| `sigmoid` | `x amount -- out` | logistic S curve around `0.5`; short form uses amount `8`. |
| `smooth` | `x -- out` | `smoothstep(0, 1, x)` as a one-word shaper. |
| `softplus` | `x amount -- out` | soft rectifier `log(1 + exp(k*x)) / k`; short form uses amount `4`. |
| `threshold` | `x edge -- mask` | `step(edge, x)`; short form uses edge `0.5`. |
| `tonemap` | `color -- color` | `vec4(max(color.rgb, 0) / (max(color.rgb, 0) + 1), color.a)`. |
| `xor`, `bitxor` | `a b -- out` | normalized 16-bit lane XOR. |

## Volumetric noise

`noise` and `fbm` above are two-dimensional. They read `coord.xy + coord.zw * 0.07`, so z barely changes the result: a volume seen along z shows the same pattern at every depth. Use these words when you need noise in three or four dimensions; they read `input.xyz` (or all of `.xyzw`).

| Word | Stack | What it does |
| --- | --- | --- |
| `noise3` | `coord -- s` | 3D value noise over `coord.xyz`, exactly `0..1`. |
| `noise4` | `coord -- s` | 4D value noise over the whole `vec4`; use `.w` as time for a volume that animates without sliding. |
| `fbm3` | `coord octaves lacunarity gain -- s` | fractal 3D noise, exactly `0..1`. Short form is five octaves, lacunarity `2`, gain `0.5`; `fbm3.2` takes an octave count, `fbm3.4` takes all four. |
| `fbm4` | `coord octaves lacunarity gain -- s` | the same in four dimensions. |
| `curl3` | `coord epsilon octaves -- vec` | divergence-free curl noise, as `vec4(v.xyz, 0)`. The curl of a three-offset `fbm3` vector potential, so an advected particle swirls instead of piling into a sink. Short form uses epsilon `0.05` and three octaves. |
| `fbmd3` | `coord epsilon octaves -- vec` | `fbm3` and its gradient at once: `.x` is the value, `.yzw` the gradient, which is the normal of the isosurface through that point. |
| `warp3` | `coord strength octaves -- s` | domain-warped `fbm3`: `fbm3` sampled at a position displaced by another `fbm3` vector field. Filaments and folds rather than clouds. Still `0..1`. |
| `worley3`, `voronoi3` | `coord -- vec` | cellular noise, packed: `.x` is F1 (distance to the nearest feature point), `.y` is F2, `.z` is `F2 - F1` (near zero exactly on the cell walls, so it is the crack field), `.w` is a constant per cell for flat shading. `worley3 x` reads like `fbm x`; `worley3 z` draws the cracks. |

```stacksl
input 2.2 * curl3 xyz 0.4 *        # a divergence-free three-channel force
input 6 * worley3 z 1- 8 pow       # glowing cell walls
input 1.7 * warp3                  # filaments
input fbmd3 yzw normalize          # a surface normal from the noise field
```

## Phase noise

These words make noise whose phase you can turn, separately for each frequency. Use them when you need several fields that belong together: two eyes of a stereo pair, three colour channels, species of particles, or one field at two moments. Turn the phase of every frequency and the second field correlates with the first by \( \cos(2\pi\cdot\mathrm{turns}) \): `0` gives the same field, `0.25` an uncorrelated partner with the same character, and `0.5` its negative. Turn only the fine frequencies and the two fields share their large forms exactly while their detail differs.

| Word | Stack | What it does |
| --- | --- | --- |
| `qnoise` | `coord octaves lacunarity gain -- quad` | quadrature noise. Short form is five octaves, lacunarity `2`, gain `0.5`. Put a quoted definition before or after the arguments to give every wave a phase offset of your own (see below). |
| `phnoise` | `coord phases octaves lacunarity gain -- quad` | `qnoise` with a phase per octave: `phases.x` turns octave 0, `.y` octave 1, `.z` octave 2, and `.w` octave 3 and everything finer. The short form reads up to two values, so `coord phases phnoise` is the usual spelling. |
| `phrot` | `quad turns -- quad` | rotate a pair's phase by `turns.x`: `x` becomes `c·cos θ − s·sin θ`, and `z` and `w` pass through. Works on any `(cos, sin)` pair, including `phacelle`'s. |

```stacksl
input 8 * qnoise x 0.5 * 0.5 +
input 8 * qnoise >n <n x <n 0.33 phrot x <n 0.67 phrot x vec3 0.5 * 0.5 +
input 8 * [0,0,0.1,0.3] t * phnoise x 0.5 * 0.5 +
```

```stacksl
: fine >k 0.5 4 <k x smoothstep 0.5 * ;     # no turn at frequency 0.5, half a turn from 4 up
'fine input 8 * qnoise x

: churn >k <k z 0.5 - <k w * ;              # each wave drifts at its own speed
'churn input 8 * qnoise x 0.5 * 0.5 +       # noise that changes without sliding
```

## Random numbers

These words give every pixel, vertex or particle a number of its own. Lowercase words draw a new number whenever the input's `.w` changes, which by the input convention is every frame. Capitalised words draw once: the same invocation gets the same number every frame.

```stacksl
Rand x                              # a fixed grey per pixel
rand x                              # drawn again every frame, like TV static
0.3 Coin                            # a fixed 30% of pixels lit
input xyz 0.02 jitter * +           # a particle position that shivers
1.R .>p90                           # exactly a tenth of the particles, the same tenth every frame (needs fieldStats)
```

| Word | Stack | Pushes |
| --- | --- | --- |
| `rand`, `Rand` | `-- u` | uniform `0..1`. |
| `jitter`, `Jitter` | `-- s` | uniform `-1..1`. |
| `gauss`, `Gauss` | `-- z` | standard normal: mean 0, standard deviation 1. |
| `expo`, `Expo` | `-- t` | exponential with mean 1, for waiting times and sizes with a long tail. |
| `poisson`, `Poisson` | `mean -- n` | a whole-number count with that mean; short form 1. Above 30 it is the normal approximation, rounded. |
| `coin`, `Coin` | `p -- mask` | 1 with probability `p`, otherwise 0; short form 0.5. |
| `dice`, `Dice` | `n -- k` | a whole number from 0 to `n - 1`; short form 6. |
| `either`, `Either` | `a b p -- v` | `a` with probability `p.x`, otherwise `b`, the whole `vec4` at once; short form `p` 0.5. |
| `sphere`, `Sphere` | `-- dir` | a direction, uniform over the unit sphere, in `.xyz`; `.w` is 0. |
| `ball`, `Ball` | `-- v` | a point uniform inside the unit ball. |
| `disc`, `Disc` | `-- v` | a point uniform inside the unit disc, in `.xy`. |
| `hold` | `period -- u` | a uniform draw that changes every `period` of `.w`, each invocation at its own moment rather than all at once; short form 1. |
| `wander` | `rate -- v` | a smooth random signal in `0..1` that changes `rate` times per unit of `.w`; short form 1. |
| `walk` | `step -- v` | a random walk: every frame adds `step` times a `gauss` draw to a sum the invocation keeps. It needs a state block, as [`follow`](#state-from-frame-to-frame) does. |
| `id` | `-- key` | the invocation's key in `.xy`, the thing every draw hashes. |
| `pquant` | `v u -- s` | the value at quantile `u.x` of last frame's `v`s. Needs a `fieldStats` block, as the [population words](#population-statistics) do. |
| `pdraw`, `Pdraw` | `v -- s` | a value drawn from last frame's `v`s: `v rand pquant`. `Pdraw` gives each invocation a fixed quantile. |
| `pnormal`, `Pnormal` | `v -- s` | a normal draw with the population's mean and spread: `pmean + psd * gauss`. |

## Color spaces

| Word | Meaning |
| --- | --- |
| `oklab`, `oklab2rgb`, `from-oklab` | convert OKLab-like values back to RGB. |
| `rgb2oklab`, `to-oklab` | convert RGB to perceptual-ish OKLab coordinates. |
| `rgb2ryb`, `to-ryb` | convert RGB to RYB for painterly mixing without clamping. |
| `rgb2ryb.c`, `to-ryb.c` | clamped RGB-to-RYB conversion. |
| `ryb`, `ryb2rgb`, `from-ryb` | convert paint-like RYB color to RGB without clamping. |
| `ryb.c`, `ryb2rgb.c`, `from-ryb.c` | clamped RYB-to-RGB conversion. |

Colour offsets and contrast changes look more even in OKLab: convert with `rgb2oklab`, do the math, then convert back with `oklab`.

## Definitions

Define reusable words with `: name ... ;`. A call consumes one input value, runs the definition with that value as its local stack/input, then pushes the result.

```stacksl
: half  >v  <v 0.5 *  ;      # right: consumes one, leaves one
: half  =v  <v 0.5 *  ;      # refused: leaves its input under its result, so every call pushes two
```

```stacksl
: ring
  length 0.5 0.06 pulse
;

p ring white *
```

## Word references

Prefix a word with `'` to put a compile-time reference to that word on the stack. `apply`, `call`, and `invoke` consume a word reference and a value, inline the referenced word with that value as its input, and push the result. Both `word value apply` and `value word apply` work.

| Word | Stack | What it does |
| --- | --- | --- |
| `apply`, `call`, `invoke` | `'word value -- result` | inline the referenced word with that value as its input. The reference and the value may arrive in either order. |

```stacksl
: pattern
  normalize
;

'pattern p apply
```

```stacksl
: pattern
  xylen
;

: mapped
  apply
;

'pattern uv mapped
```

## Local marks

Local marks name a stack value inside the current root program or definition. They are compile-time aliases, not mutable variables, so unused marked values are still pruned.

| Form | Stack | Meaning |
| --- | --- | --- |
| `=name` | `a -- a` | copy the current top into `name`, leaving the stack unchanged. |
| `>name` | `a --` | move the current top into `name`. |
| `<name` | `-- a` | push a marked value back onto the stack. |
| `name` | `-- a` | bare read of an existing mark, useful after `=name`. |

```stacksl
uv 8 * =coord
coord fbm
coord 0.2t + fbm
0.5 mix
palette
```

```stacksl
uv 8 * >coord
<coord fbm
<coord 0.2t + fbm
0.5 mix
palette
```

## Population statistics

In a compute, vertex, fragment, mesh or task shader, a value can be compared with every value the same expression took on the previous frame. With one particle per invocation, this paints the fastest particles white and the rest black, and the threshold follows the speeds as they change:

```stacksl
black white input length .>p75 select
```

| Word | Stack | Pushes |
| --- | --- | --- |
| `rank` | `v -- r` | where `v.x` falls among last frame's values, in `0..1`. |
| `zscore` | `v -- z` | `(v.x - mean) / sd`. |
| `p25`, `p50`, `p75` | `v -- q` | the value at that percentile; any of `p0` to `p100`. `p0` and `p100` are the smallest and largest value. |
| `pmean`, `psd` | `v -- s` | the mean and the standard deviation. |
| `pmin`, `pmax` | `v -- s` | the smallest and the largest value. |
| `pcount` | `v -- n` | how many finite values were recorded. |
| `surprise` | `v -- bits` | how surprising a value this high is: `-log2` of the share of last frame's values at or above it. 1 at the median, 2 at `p75`, 3.3 at `p90`, and no more than 9, the rarest the sketch can tell apart. |
| `lowsurprise` | `v -- bits` | the same for a value this low. |
| `tailsurprise` | `v -- bits` | unusual in either direction: 0 at the median, 1 at `p25` and `p75`, at most 8. |
| `gaussrank` | `v -- z` | the rank through the inverse normal CDF: a standard normal whatever shape the values have, out to about ±2.9. |
| `rzscore` | `v -- z` | `(v.x - p50) / ((p75 - p25) / 1.349)`, a z-score that one far-out value cannot squash. |
| `qscore` | `v -- q` | -1 at `p25`, 0 at the median, 1 at `p75`, each side scaled by its own quartile and straight on past them, so a value far beyond anything seen stays far out instead of stopping at a rank of 1. |
| `.>p75`, `.<=p10`, `.<pmean` | `v -- mask` | compare `v.x` with a percentile or the mean, with `>`, `>=`, `<` or `<=`. |
| `.y>p90` | `v -- mask` | the same comparison on the lane named before it. |

## State from frame to frame

In a compute, vertex, fragment, mesh or task shader, each invocation can keep values of its own from one frame to the next. This turns a particle white when it passes the 80th percentile and keeps it white until it falls below the 70th:

```stacksl
black white input length rank 0.8 0.7 latch select
```

| Word | Stack | Pushes |
| --- | --- | --- |
| `<<name` | `-- v` | the value register `name` held at the end of the last frame this invocation ran; 0 at first. |
| `>>name` | `v --` | nothing; `v` is what `name` holds at the end of this frame. Not writing it keeps last frame's value. |
| `latch` | `v on off -- mask` | 1 from when `v.x` goes above `on.x` until it goes below `off.x`, then 0 until it is above `on.x` again. |
| `follow` | `v rise fall -- env` | moves toward `v` by `rise.x` of the way a frame where `v` is above it and by `fall.x` where below: with `1 0.05` it lights at once and falls to about a third in 20 frames. |
| `age` | `mask -- n` | how many frames running `mask.x` has been above 0.5; 0 while it is not. |
| `rising` | `mask -- pulse` | 1 on the frame `mask.x` goes above 0.5, 0 otherwise. |

## Copyable patterns

Centered soft ring:

```stacksl
p length 0.5 0.08 pulse white *
```

```stacksl
: ridge
  fbm 0.45 0.08 pulse
;

p 5.0 * 0.2t + ridge
p 7.0 * 0.13t - ridge
0.5 * +
palette
```
