# Shader line counts

How often each line of a GLSL shader is reached, exactly, and which pixels reached one. The user's view is
[`field_probes.md` "Which lines ran"](../public/docs/field_probes.md#which-lines-ran); this is how it works, what was
measured, and what to be careful of. The idea is from
[a talk on shader code coverage in Slang](https://www.youtube.com/watch?v=EKS-P41mt-k); no code is taken from it.

| file (`src/jvmMain/kotlin/afield/graphics/shader/`) | what |
|---|---|
| `SpirvLineCounter.kt` | the pass: SPIR-V with debug lines in, SPIR-V with counters out |
| `ShaderLineCounts.kt` | the buffer, the read-back, the box API, and which box's text a compiled line came from |
| `ShaderLineHeat.kt` | the editor: turns a watch into counting, and counts into `LineHeatUpdate` |

Tests: `SpirvLineCounterTest` (awkward GLSL, and every shader in the repository), `four.shader-line-counts.smoke` (known answers
on the GPU), and the demo `shader_line_counts`.

## Why SPIR-V and not the source

**A source pass** has to parse GLSL: comments, macros that hold half a statement, `#if`, `#include`, unbraced arms, `for` headers,
`?:` and `&&`, `switch` fall-through. Each is a place to be wrong, and an insertion shifts what the author's errors point at.

**Slang** has coverage of its own, but Field's shaders are GLSL and Slang reads GLSL as a dialect; a shader that compiles one
way with glslang would have to be trusted to mean the same through another compiler.

**SPIR-V** has done all of that already. A basic block is a label, and with debug information on, `OpLine` gives every
instruction its file and line. So the author's compile stays as it was, errors and reflection included, and when counting is on
the same text is compiled a second time with debug lines and counted. When it is off there is no second compile, and the
code handed to the driver is the same bytes. The cost of this choice: Slang (`*_s`, `vertex_fragment`) and ray tracing pipelines
are not counted, though the pass itself has nothing against Slang's SPIR-V.

## The pass

- One counter for each basic block, and another after a call to a function that may `discard`, since what follows may not run.
- Each invocation tallies in `Private` variables and adds its tallies to the buffer as it ends: before every `OpReturn` of `main`,
  and before `OpKill`, `OpTerminateInvocation`, `OpDemoteToHelperInvocation` and `OpEmitMeshTasksEXT` anywhere.
- `data[]` holds a lit flag, N low words, N high words (carries, since a long loop over a full window passes 2^32 in a frame), N
  highlight flags, an arrivals word and a word that is always 0. Binding 64 + the stage's ordinal in the lowest set
  the stage uses, above `fieldStats` and `fieldProbe` (61 to 63).
- A line's count is the largest of its blocks' and `least` the smallest, so a half-run `?:` can be reported.
- The counters are never reset. There is one buffer for each swapchain image, read when that image comes round again and its
  earlier work is done, and the CPU takes differences. So a count is one whole frame's, with no stall.
- Lighting pixels: the end-of-`main` step looks at the flags of the blocks it ran, and dims or tints colour output 0.
- Box text goes through templates before it compiles, so when a shader is being counted each line carries a comment with its box,
  property and line number through the expansion, and the comments are stripped before the compile.

## Early depth tests

A fragment shader that writes memory is, by the specification, run for fragments the depth test would reject. A counted
shader writes memory, so counting alone would change what runs. The pass adds `EarlyFragmentTests` when the shader cannot tell the
difference: no discard, no depth, stencil or coverage output, and no writes of its own. Otherwise hidden fragments are
counted, and the editor says so. On a tile-based GPU an uncounted run may shade fewer fragments still, because the hardware
removes hidden surfaces before shading; the count is what the depth test let through in draw order.

Helper invocations' atomics have no effect in Vulkan, so a count is of real pixels.

## Trap: Apple's compiler merges a loop counter across a SIMD group

`atomicAdd(sum, tally)`, where `tally` goes up by a constant in a loop that neighbours leave at different times, adds 32 times the
first lane's value. The compiler takes `tally` to be uniform, because it is the same for everyone still in the loop, and folds the
group's adds into one. It is not our pass: the same few lines of hand-written GLSL do it, on MoltenVK and
KosmicKrisp alike (macOS 27.2), while storing `tally` to a buffer gives the right number. An escape-time loop of 140,598
trips was counted as 90,976, which is 32 times the sum of the first lanes to the last digit.

The tallies therefore start from `arrival & nothing`: what an atomic add returned, which differs for each invocation, masked by
the word that is always 0. That is enough to keep them apart. The smoke test keeps the loops that showed it. **Any GLSL in
Field that atomically adds a loop's own count has the same exposure**, in a box as much as here.

Every `atomicAdd` in Field's own shaders, the lessons' and the transcripts' was read for it on 2026-12-29, and none is exposed. Each
adds a constant, a subgroup's count from the one lane it elected, a value read from a buffer, or a count that only goes up behind a
test on the lane's own data (`me.n` in `boids/flock.glsl`, `dropped` in the two `nile` shaders), so it is not the same for
everyone still in the loop. That is from reading, not from counting each one again on the GPU. The rule for new code: do not add a count that every trip of the loop raises.

## Measured

Apple silicon, KosmicKrisp, 1024 × 1024, one full-window ray march of a power-8 bulb (up to 96 steps of 6 iterations; its busiest
line is reached 43.4 million times a frame). GPU timestamps around the pass; the four targets are drawn in turn, six rounds of
five samples each, so a change in the machine's load falls on all of them. `ShaderLineCountsSmoke --cost`, two runs with
the machine's load average at 20 to 30:

| | median, run 1 | median, run 2 | range | times off |
|---|---|---|---|---|
| off | 1.88 ms | 2.00 ms | 1.72 to 4.37 | 1 |
| hit or miss | 2.63 ms | 2.60 ms | 2.28 to 4.60 | 1.30 to 1.40 |
| exact | 2.79 ms | 2.75 ms | 2.55 to 3.37 | 1.38 to 1.48 |
| exact, able to light pixels | 2.80 ms | 2.75 ms | 2.45 to 4.42 | 1.38 to 1.49 |

With an atomic add at every block, before the tallies, exact took 23 ms: 7.3 to 7.8 times off. Hit or miss is now hardly cheaper than exact,
and is kept for shaders whose tallies are many.

Robustness: 666 GLSL files in the repository, of which 478 compile by themselves (the rest are templates and includes). All 478
compile after counting, and `spirv-val` accepts all 478, five of them mesh and task shaders. Those five have not been run on a GPU.

## Not exact in one sense

A counted shader is another shader to the driver, which may round differently: the escape loop above ran 140,598 trips
under one driver and 140,694 under the other. The count is always of the code that ran. The pictures compared in the smoke test are
the same bytes.

## Two open copies of a document

A copied document keeps its box ids, so a shader's text is filed by its document as well as by its box's id and property
(`ShaderTexts.textId`). With both copies open and drawing, the editor counts its own copy's shader, and switching live line heat on
or off reloads that one alone. Before 2026-12-29 the two were added together: a 640 by 400 window and an 800 by 400 one read
576k on every line. [`workspace/BOX_IDENTITY.md`](workspace/BOX_IDENTITY.md) has the rule for keys like this.
