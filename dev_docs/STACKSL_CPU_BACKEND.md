# StackSL's CPU backend

`afield.lang.stacksl.cpu` runs StackSL programs with no GPU, no window and no graphics context. It does
that by **interpreting the GLSL the StackSL compiler emits** — the same text a GPU is handed, byte
for byte.

## Why this exists

Until it did, a StackSL program could only be *run* on a GPU. So every claim about what a word does
was checked one of two ways: by eye against a screenshot, or against a hand-written Kotlin twin of
the emitted GLSL. On 2026-08-29 the second of those produced a committed figure that illustrated
"GLSL behaviour" without any GLSL having run — the picture came from a transliteration. That is the
failure this closes.

It also makes StackSL testable at all. `StackSL.kt` is 3475 lines of compiler; before the
volumetric-noise branch it had no unit test of any kind, and the tests it gained can only reach the
words that `VolumetricNoiseReference` mirrors by hand.

## Why an interpreter for the output, rather than a second arm on the compiler

The standing advice in these notes was to hang a CPU backend off the parsed program, the way
RectSL's `TrackOp` enum carries both an `eval:` and a `glsl:` for every operator. **StackSL cannot
be done that way.** Its one internal node is

```kotlin
private data class StackValue(id: Int, expression: String, deps: List<Int>, …)   // StackSL.kt:399
```

and `expression` is *already GLSL text*, produced by `String`-returning lambdas (`unary` and
`binary`, `StackSL.kt:2024-2035`). There is no symbolic op anywhere in `afield.lang.stacksl` to give a
second arm to. Adding an `eval:` per word means rewriting the emitter across the whole word set, and
every one of those rewrites is a chance for the CPU arm to disagree with the GPU arm.

Parsing the emitter's output instead buys two things the per-word approach cannot:

- **zero edits to `StackSL.kt`**, so it cannot regress the GPU path;
- **one emitted program**, so changes to what `fbm` compiles to reach both backends. The CPU
  interpreter's semantics and the GPU's implementation can still differ; the comparisons below
  measure those differences.

## The subset, measured rather than guessed

Dumped for all 31 committed gallery programs — 1472 lines of emitted GLSL — the entire surface is:

- `float` / `vec2..4` / `mat2..3` / `uvec4` declarations, with initialisers;
- `=`, `+=`, `-=`, `*=`, `/=`, `^=`, and `>>` / `<<` / `&` / `|` / `^`;
- `if`, `for (int i = …; i < …; i++)`, `return`;
- function definitions, and about 30 builtins;
- `layout(...) in/out/uniform` declarations, `uniform sampler2D`, and a
  `layout(push_constant) uniform Push { vec4 params; } pc;` block.

**No ternary, no `while`, no `switch`, no structs, no arrays.** The parser covers slightly more than
that (ternary, `while`, `do`, `break`/`continue`) so the next shader does not fall off a cliff, and
refuses everything else *by name* — `GlslUnsupported("GLSL arrays are not in the StackSL subset")`
rather than a guess.

## Files

| file | what it is |
| --- | --- |
| `GlslValue.kt` | the value model (`GlslType`, `GlslValue`), GLSL builtin semantics, `GlslSamplers`, `CpuTexture2D` |
| `GlslParser.kt` | lexer, AST, parser for a whole fragment shader |
| `GlslInterpreter.kt` | the evaluator: `GlslInvocation`, one per thread |
| `StackSLCpu.kt` | the public surface: `compile`, `expandStackAuto`, `stillTemplate`, `renderStill`, `renderFragment`, `renderProgram`, `CpuRaster` |
| `StackSLCpuGallery.kt` | the gallery oracle: loading, tiering, statistics |
| `StackSLCpuContactSheet.kt` | the contact-sheet `main`; the only file here that touches AWT |

The evaluator is deliberately AWT-free, so a live Field box can render a program straight into a box
output: `PngEncoder` → `display()`.

```kotlin
import afield.lang.stacksl.cpu.StackSLCpu
display(StackSLCpu.renderStill("uv 6 * fbm palette saturate").toPngBytes())
```

## Accuracy: four mechanisms, four different honest claims

This is the part worth reading carefully, because a single global epsilon would be dishonest in both
directions at once. `AgreementTier` classifies each program from its **own emitted GLSL** — not from
a hand-kept list, so a program that gains an `fbm` is reclassified without anyone remembering to.

### `exact-ops` — agreement is required

`+ - * /`, `floor`, `fract`, `abs`, `min`, `max`, `clamp`, `mix`, `step`, `dot`, matrix products.
IEEE-754 specifies all of these exactly. Two conforming implementations must produce the same bits
unless one contracts a multiply-add into an FMA. A disagreement here is a defect and is asserted as
one.

### `transcendental` — a tolerance, because the spec gives none

`sin`, `cos`, `tan`, `asin`, `acos`, `atan`, `exp`, `log`, `pow`, `sqrt`, `inversesqrt` are
**implementation-defined** in GLSL: the specification gives them no accuracy requirement. So no CPU
implementation can be bit-exact with a GPU *even in principle*. But they are smooth, so the error
stays the size of their argument's last bits and a tolerance of a level or two is the right claim.

### `hash21-chaos` — exact per operation, and still not reliable

`_hash21` is the hash behind `noise` and `fbm`:

```glsl
float _hash21(vec2 p) {
    p = fract(p * vec2(123.34, 456.21));
    p += dot(p, p + 45.32);
    return fract(p.x * p.y);
}
```

Multiply, add, `fract`. **No `sin`.** So it is IEEE-exact operation by operation — and that is not
the same as stable. It is called on `floor(p)`, and `_fbm` walks `p` through five `mat2` warps
before that `floor`. When accumulated rounding puts `p` on the other side of an integer the lattice
cell changes and the value jumps by O(1). The mean stays a hundredth of a level while a handful of
pixels differ by 200.

That is chaos, not error, and it is reported as a distribution rather than bounded by an epsilon.

The live `stacksl.study.gpu-agreement` smoke treats this tier as **sketchy diagnostic evidence**,
not a portable pass/fail precision check. On a Linux RTX 4090 (driver 610.43.02), the palette study
`uv 5 * 0.1t + fbm palette saturate` measured mean 15.10 levels, max 162, with 26.05% of pixels
within one level of the CPU. Isolating the fBm loop showed the mismatch jump from 0.005 levels at
one octave to 2.60 at two; either the `mat2` warp or the `+17.17` translation alone was enough to
cross hash-cell boundaries. The smoke still hard-checks exact arithmetic and smooth operations,
asserts it actually rendered on the GPU, writes the comparison sheet, and reports these hash
statistics for inspection.

### `hash11-chaos` — cannot agree, and should not be asked to

`_hash11`, behind `valueNoise`, is `fract(sin(p * 127.1) * 43758.5453123)` — the `sin` is right
there in the emitter, `StackSL.kt:2922#helperSource` — so it is an implementation-defined `sin` at a
large argument, multiplied by 43758, then `fract`ed. Both mechanisms at once, and the worse one is
unavoidable. Measured consequence: `sample-hold`, the one gallery program that reaches it, disagrees
with the GPU by a mean of 83.4 levels out of 255, which is to say the colours are unrelated.

**`_hash11` and `_hash21` are not the same animal, and describing them as "the hashes" is how a
false claim shipped in a KDoc and on a published page.** Only `_hash11` has a `sin` in it.

## Measured against the committed GPU gallery

`public/docs/assets/stacksl_gallery/` holds 31 StackSL programs and the fragment template each was
rendered through; `public/docs/assets/stacksl/stacksl-<name>.png` is the 512×512 still a real GPU
produced for it. 29 of the 31 templates are byte-identical (the still template); the other 2 are the
feedback template.

Two consequences worth naming:

- the fragment files are the **template**, with the literal `{{ stack.auto.program }}` still in
  them, not a dump of expanded GLSL. So a CPU render that reads them is forced back through the live
  `StackSLCompiler`. A stale dump would have let both backends agree with each other while both
  disagreed with today's emitter.
- the ground truth is **8-bit sRGB** (`VK_FORMAT_R8G8B8A8_SRGB`, the window's encoding) and clamped
  to `[0,1]` by the harness's own `main()`. So anything below half a level is invisible, "bit-exact"
  would be unfalsifiable, and every number below is in 8-bit sRGB levels, with the CPU side put
  through the same curve (`StackSLCpuGallery.galleryArgb`). It also means the oracle is **frozen** —
  it is a set of committed PNGs, not a device — so there is no driver variance to leave headroom
  for, and the asserted bounds sit one level above the measurement rather than an order of magnitude
  above it.
- sRGB is **steep at the dark end**: at linear 1/255 one linear level spans eleven sRGB levels. So a
  float disagreement too small to move a linear byte can move a dark sRGB byte by two, and that is
  where every miss larger than a level lands below. Until 2026-09-27 the stills were linear
  `R8G8B8A8_UNORM`, which were darker than the window; the numbers here were re-measured against the
  regenerated sRGB stills, and the linear-era figures are given where they differ.

| tier | n | worst max | worst mean | worst % within one level |
| --- | --- | --- | --- | --- |
| `exact-ops` | 2 | 1 | 0.0130 | 100.0000% |
| `transcendental` | 5 | 2 | 0.0247 | 99.9996% |
| `hash21-chaos` | 21 | 255 | 0.1856 | 96.1403% |
| `hash11-chaos` | 1 | 250 | 83.3724 | 1.7578% |
| `feedback` | 2 | — | — | out of scope |

Headline numbers:

- **`uv-coordinates` (`uv saturate`) misses only at rounding ties.** The GPU's sRGB conversion is
  not correctly rounded: 10 of 512 columns in red and 10 of 512 rows in green come out one level
  from the correctly rounded value, and every one is a value within 0.0164 of a tie. That is still
  the only unarguable proof of the raster convention — measured against the committed still, a
  half-pixel offset puts 224 of the 1024 channel values outside a 0.02 tie band and a Y flip puts
  493 there. (When the stills were linear this program was bit-identical, all 262144 pixels.)
- **21 of the 29 comparable programs agree at *every* pixel to within one 8-bit level** (24 when
  the stills were linear; see the three dark-end rows below).
- **28 of 29 agree at more than 96% of pixels.**
- **325 of 325 documentable StackSL words execute on the CPU backend** (`stackSLDocumentableWords`,
  compiled as `input <word>` and evaluated). Note this is a *different, weaker* claim than the
  pixel comparison: it means the word compiled, parsed, every construct in it was implemented, and
  it produced a finite colour. It does not mean the answer was checked against a GPU.

### The eight that do not agree everywhere, each with its mechanism

| program | max | % within one | mechanism |
| --- | --- | --- | --- |
| `posterize-shaper` | 251 | 99.9546% | a hard threshold turning a sub-ulp `fbm` difference into a full black-to-orange flip. The difference image shows it as isolated specks strung along the contours and nowhere else. |
| `hard-threshold` | 255 | 99.9874% | the same, with fewer contours. |
| `subroutine-ridges` | 8 | 96.1403% | accumulated `_fbm` rounding, spread as a faint haze over the smooth regions. Invisible to the eye. |
| `word-reference` | 8 | 97.9080% | the same. |
| `tonemap-grade` | 6 | 99.7623% | dark-end magnification: the worst pixel is `(0, 0, 7)`, a blue at linear 1/255. It agreed everywhere to within a level while the stills were linear. |
| `sigmoid-punch` | 2 | 99.9996% | the same; the worst pixel's green is sRGB 10. |
| `phasor-noise` | 2 | 99.9996% | the same, at one pixel whose green is sRGB 18. A smooth transcendental, so this is the only miss above a level in that tier. |
| `sample-hold` | 250 | 1.7578% | `_hash11`. Unrelated colours — see below. |

`sample-hold` is the interesting one, because it is where "the hash is unbounded" has to be
separated from "we have a bug". The sample-and-hold **lattice** is `floor` of an exactly-computed
phase, so it is identical on both backends, and that is checkable: the columns at which the image
changes are the same. Measured, the CPU's band boundaries are a strict *subset* of the GPU's — 58 of
59, with no boundary the GPU lacks. (The missing column is two adjacent bands hashing to the same
byte on one backend, which is a property of nothing.) Same structure, unrelated values. A backend
bug would move the boundaries too.

### Feedback: out of scope, with a reason

`feedback-trails` and `diffusion-feedback` sample the previous frame, so their still is the end of a
60-frame ping-pong and not a function of `fragUV`. Reproducing the GPU's still would mean
reproducing the GPU's sampler and 60 frames of divergence, which is not a claim worth making.

The backend is not *structurally* unable to do feedback — `CpuTexture2D` (bilinear, clamp-to-edge)
ping-ponged in a `for` loop is the whole of `PingPongRenderToTexture`'s idea, and the demo document
does exactly that for 72 frames. What is out of scope is the *comparison*.

**Incidental finding, since fixed:** `stacksl-feedback-trails.png` and
`stacksl-diffusion-feedback.png` were **entirely black** — 0 non-black pixels out of 262144 each.
`StackSLGalleryHarness.renderGallery` rendered every entry through `fragmentTemplate()`, which
declares no `source` sampler, so a feedback program could not compile there.

Two details of that first write-up were wrong. The files were not *stale*: `git log --follow` shows
both were black in their first and only commit, so no good version ever existed. And the shader was
not rejected where you would expect — `StackSLCompiler.compile` is called with
`sampleTextures = listOf("source")`, so `require(compiled.ok)` PASSED and glslang rejected the
assembled shader later, off the capture path. The target then simply kept its clear color and the
readback *succeeded*, which is why the harness logged `wrote … (2337 bytes)` and no `runCatching`
ever fired. An all-black readback is a silent success, not a swallowed exception.

`renderGallery` now routes feedback entries through the same ping-pong path as their mp4 and
captures frame `ANIM_FRAMES / 2` of the identical sweep, so the still is a real mid-clip frame.

That fix is also why the `feedback` rows of `gallery_agreement.md` are now large (mean 35.3 and
90.2 sRGB levels; 13.6 and 68.5 while the stills were linear, up from 1.7 and 1.9). The old small numbers were not agreement: `renderStill` has no
feedback history, so a near-black CPU still was being compared against a *black* GPU still. Two
black images agree perfectly and mean nothing. The comparison remains out of scope, but the number
now says so honestly.

## The picture

`dev_docs/assets/stacksl_cpu_backend/gallery_contact_sheet.png` — CPU | GPU | |difference| ×16 for
every program, with the per-program table beside it in `gallery_agreement.md`. Regenerate with:

```
java -Djava.awt.headless=true -cp build/classes/kotlin/jvm/main:<kotlin-stdlib> \
     afield.lang.stacksl.cpu.StackSLCpuContactSheetKt
```

Its difference tiles decimate by **maximum**, not average. That is deliberate: the interesting
failure is a handful of pixels differing by 200 inside an image whose mean difference is a
hundredth of a level, and a 4×4 box average divides exactly that pixel by 16 before the
amplification puts it back — hiding the one thing worth seeing.

## The reference checks the reference

`VolumetricNoiseReference` is a hand transliteration of the emitted GLSL for `noise3`, `fbm3`,
`curl3`, `worley3` and the rest, and the branch that added it named that duplication as its own top
risk. `StackSLCpuVolumetricCrossCheckTest` now closes the loop: it parses the emitted GLSL and
compares every function, bit for bit. The two sides share no code and no author — one is a person
reading GLSL and writing Kotlin, the other a machine reading GLSL and executing it.

It found one thing. `hash31`, `hash33`, `hash41` and `worley3` were already bit-exact (20000, 5000,
5000 and 300 samples). `noise3` matched 2054 of 4000, `noise4` 940 of 2000, `curl3` 5 of 300 — and
the pattern names the cause: everything with a `mix` in it was off, everything without one was
exact. The reference had `mix(a, b, t) = a + (b - a) * t`; GLSL defines it as `x * (1 - a) + y * a`.
Algebraically identical, a different floating-point expression, one ulp apart per call. Fixed, and
now all nine functions are bit-exact.

That residual was 1.79e-7 and it still mattered, for the reason the whole `hash21` story is about:
`fract` amplifies, so a reference one ulp out is not a reference for anything built on top of it.
Which is why the test counts **bit-exact samples** rather than reporting a mean error. Only
bit-exactness composes.

## Tests

| test | claim | runtime |
| --- | --- | --- |
| `GlslCoreTest` | the GLSL semantics that differ from the nearest Kotlin equivalent, or where the plausible convention is the wrong one | 0.1s |
| `StackSLCpuStillTemplateTest` | `StackSLCpu.stillTemplate` is byte-identical to the committed gallery template | <1s |
| `StackSLCpuWordCoverageTest` | all 325 documentable words compile and run; every builtin the emitter calls is implemented | ~10s |
| `StackSLCpuVolumetricCrossCheckTest` | every `VolumetricNoiseReference` function is bit-exact against the emitted GLSL | ~10s |
| `StackSLCpuGalleryTest` | 29 programs against the committed GPU stills, per mechanism | ~240s |
| `StackSLCpuDemoBundleTest` | the demo document parses through Field's real EDN codec, its inline fallbacks match the loose files, and both its programs render | ~5s |

`GlslCoreTest` was red-first checked: mutating `GlslMath.mod` to Kotlin's `%` and `GlslMath.mix` to
the one-product rewrite turns exactly two of its tests red and nothing else.

Two of `StackSLCpuGalleryTest`'s assertions were written from guesses, went red on correct
behaviour, and were replaced by the numbers the run printed. Both say so in place.

## Speed, honestly

A tree-walking interpreter: **1.3–1.6 × 10⁴** pixel-shader invocations per second per core for a
five-octave `fbm` with a cosine palette, against a GPU's 10⁹. 512×512 of that program is
single-digit seconds across ten cores; the whole 31-program gallery is about 200 seconds. Rows are
rendered in parallel with one `GlslInvocation` each, because an invocation holds mutable frames and
is not thread-safe.

**That per-core figure was 10⁵ here and in `StackSLCpu.renderStill`'s KDoc until 2026-09-16, and it
was wrong by about 7×.** The two halves of the claim were never consistent with each other, and it
was the wall-clock half that was right: 10⁵/core × 10 cores would put 512² at 0.26 s, not at
"single-digit seconds". `StackSLCpuThroughputMeasurements` is where the number comes from now.

Method, so it can be disputed: one `GlslInvocation` per row with `parallel = false`, the shader
compiled and parsed outside the timed region, three untimed warm-up renders so the JIT has compiled
`eval`/`exec`, then five timed renders of 96×96 with the **median** taken. GraalVM CE 25.0.2,
Apple aarch64, 10 cores, two separate runs on a machine also running other builds:

| program | invocations/s/core |
| --- | --- |
| `uv saturate` | 1.34 × 10⁵ |
| `uv 4.0 * fbm palette saturate` | 1.34 × 10⁴ and 1.56 × 10⁴ |
| `p 6 kaleido fbm palette saturate` | 1.38 × 10⁴ |

The aggregate figure is **measured, not multiplied**, and that is the other thing worth knowing:
a separate `parallel = true` run at 192×192 reaches **4.4 × 10⁴** invocations/s, which is **3.3×**
the single-core figure on ten cores, not 10×. So 512² is 5.9 s across the machine and 19.5 s on one
core. Anyone sizing a fit resolution, a contact sheet or a docs capture should use 4.4 × 10⁴ and
not 1.3 × 10⁵.

It is a reference, not a renderer. Two things were done for speed and are worth knowing about:
`GlslType` instances are interned (every component-wise operation would otherwise allocate one
alongside its result), and control flow is a returned `Flow` rather than an exception (`_fbm`
returns from inside a loop, and a 512×512 render evaluates that `return` 1.3 million times per
program).

## Differentiating it

Since 2026-09-16 the interpreter is generic in its scalar (`GlslScalars<V>`), so the same parse tree
and the same control flow that produce the `Float` reference also produce `d(pixel)/d(literal)` on a
reverse-mode AD tape. The `Float` path is byte-identical — measured, over all 31 gallery programs —
and the differentiable pass's *primal* is bit-identical to it, because every AD node rounds to
`Float` where the `Float` path rounds. `dev_docs/STACKSL_DIFFERENTIABLE.md` has the mechanism, the
populations and the floors.

## The loadable demo

`public/docs/assets/stacksl_cpu_demo/` — open the directory as a Field document; two boxes, press
run on either. The first prints the emitted GLSL beside the image it produced; the second
ping-pongs `diffusion-feedback` for 72 frames on the CPU. See that directory's `README.md`.

## What is not covered

- **The GPU's texture sampler.** `CpuTexture2D` is bilinear with clamp-to-edge, which is what
  `VK_FILTER_LINEAR` means, but not bit-for-bit what any particular driver does. The default
  `textureGather` is an approximation (four half-texel `sample` calls) and says so.
- **Derivatives.** `dFdx`, `dFdy` and `fwidth` are per-quad on hardware and have no meaning for one
  isolated pixel. The emitter does not use them; if it starts to, this refuses by name.
- **Fused multiply-add.** A GPU may contract `a * b + c`; this interpreter is the unfused reading.
  That is the one place where an `exact-ops` program is allowed a single level of slack.
- **`uint` beyond 16 bits.** Integer components are stored as `Float`, exact below 2²⁴. Every
  `uvec4` the emitter produces goes through `toBits16`, which masks to 65535, so the bound holds —
  and an operand outside it is refused rather than silently losing its low bits.

## Partial evaluation (2026-11-19)

`GlslPartialEvaluator` (`cpu/GlslPartialEvaluator.kt`) is the first Futamura projection over this
backend: it runs `GlslMachine` once over a staged `GlslScalars` (static `GlslValue`, folded by
`GlslFloatScalars`; or a dynamic residual node) with only `fragUV` unknown. The machine does the
unfolding (static loops unroll, calls inline). Dynamic branches reuse the interval algebra's fork;
the machine now passes the condition to the join (`GlslScalars.select`, default `join`) and routes
undecided `&&`/`||`/`!`/`==`/`!=` through `GlslScalars.logic` (default `boolOfTruth`). Float, AD and
interval behaviour is unchanged (`StackSLCpuFloatPathManifestTest`, `StackSLIntervalTest` green).

Findings:
- All 31 gallery programs specialize, and the residual is **bit-identical** to the interpreter
  through both back ends (JVM register program, and printed GLSL re-parsed and re-interpreted).
  `GlslPartialEvaluatorTest`.
- Relative to the hand-written backend (`StackSLCompiler` -> GLSL): the residual of the emitter's
  75-line `uv 4.0 * fbm palette saturate` is 311 straight-line ops — octaves unrolled, helpers
  inlined. It is the emitter's output *specialized further*, not a rival to it.
- Speedup is modest, 1.1–2.4x on one core at 96² (`GlslPartialEvaluatorMeasurements`, in
  `jvmMeasurements`). The interpreter's control flow is the smaller cost; per-op `GlslValue`
  allocation and string-keyed operator dispatch dominate and survive specialization. The next lever
  is residualizing to unboxed `FloatArray` slots with scalar-specialized ops (must keep the same
  binary32 operations to stay bit-exact), or to JVM bytecode.
- Refused, not approximated: dynamic loop bounds, dynamic array indices, `return`/`discard` under a
  dynamic branch. The gallery hits none.
- Follow-up the same night: in-place fast steps for float `+ - * /` and swizzles (one reused value per
  node) took the residual from 0.521 to 0.488 s (fbm) and from 0.599 to 0.502 s (kaleido), and stayed
  bit-identical. Interpreter timings varied 0.74–1.27 s between runs on the shared machine, so ratios
  are 1.2–2.4x and noisy. The cost that remains is builtins dispatched by name, each allocating.
