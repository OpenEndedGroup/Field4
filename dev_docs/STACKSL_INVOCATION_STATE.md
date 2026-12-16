# StackSL per-invocation state — design

Status: built, 2026-12-10. `ShaderInvocationState` (`src/jvmMain/kotlin/afield/graphics/vulkan/util/InvocationState.kt`),
`Box.stateHere` and the words in `StackSL.kt`; user docs on `public/docs/stacksl_examples.md#state-from-frame-to-frame`
and the cheatsheet. The design below is as reviewed, with the changes the build made noted in
[What the build changed](#what-the-build-changed).

## What it is for

Population words let one particle compare itself with a million others, but a StackSL program
still forgets everything between frames. Hysteresis ("become white above `p80`, stay white until
below `p70`"), dwell ("above `p90` for five frames running"), attack/release ("light at once, take
thirty frames to fade") and "frames since this started" all need each invocation to remember
something of its own from the frame before.

StackSL already has memory in one place: the fullscreen feedback host, whose state is last frame's
texture (`prev`, `0->` … `3->`, `ema`). This proposal gives every slot in a compute, vertex,
fragment, mesh or task shader the same kind of memory, kept per invocation instead of per pixel of
a texture, and keyed by a stable id.

## The model

- **A register per name, per invocation.** A slot's program may name persistent registers. Each is
  a `vec4` per invocation id, zero until first written.
- **Read last frame's, write this frame's.** `<<name` pushes the value the register held at the end
  of the previous frame; `>>name` sets the value it will hold at the end of this one. The two never
  see each other within a frame, whatever their order in the program. This makes every program a
  pure function of (input, last frame's registers), and it makes repeated invocations harmless: a
  vertex the GPU shades twice, or two dispatches of the same module in one frame, compute and write
  the same value twice. (Fragments that overdraw one pixel with different inputs are the exception:
  the last writer wins, and which one is last is not defined. The docs say so.)
- **Double-buffered, flipped once per frame.** The registers live in one storage buffer with two
  halves. The block flips which half is "last frame" the first time it is used in a frame, so a
  module dispatched several times, or drawn into several targets, sees one frame's worth of state.
  A frame in which the block is not used does not flip, so a module that skips a frame does not lose
  its state.
- **Identity.** The id is the same one the coherent sketch samples by: global invocation id in a
  compute shader, vertex index plus instance in a vertex shader, the pixel in a fragment shader, the
  global invocation id in mesh and task shaders. These become one macro, `FIELD_INVOCATION_ID`,
  that both the sketch and the state use, and that a shader defines to key state by its own
  particle id (after a sort, say). `FIELD_STATS_SAMPLE_ID` stays as an alias.
- **Capacity.** The box declares how many invocations it keeps state for, as it declares a
  statistics block:

  ```kotlin
  val state = stateHere(capacity = 1_000_000)
  ```

  An id at or past the capacity reads zero and writes nothing, and the block logs once, naming the
  id it saw and what to raise. A slot that uses a register in a box with no `stateHere` is refused
  with the call to add, as population words are without `fieldStatsHere`.
- **Allocation and live edits.** Registers are allocated per slot, keyed by slot and register name
  (and, for the words below, by their ordinal), the way population channels are. Re-running a
  program that keeps a register's name keeps its state, so editing a threshold leaves every
  particle's latch where it was. A register the program no longer names is given back and zeroed.
  The first program to use state adds the buffer to the shader and the module reloads, exactly as
  the population words' buffers do.
- **Memory and cost.** `2 × capacity × registers × 16` bytes: 32 MiB for one register over a
  million invocations. Each register costs one `vec4` read and one `vec4` write per invocation; no
  atomics, no subgroup operations, so it works in every stage on every driver.

## The words

The two primitives, symmetric with the existing marks `>name` / `<name`:

| Word | Stack | Meaning |
| --- | --- | --- |
| `<<name` | `-- v` | the value `name` held at the end of the last frame; zero at first. |
| `>>name` | `v --` | the value `name` will hold at the end of this frame. Not writing it keeps last frame's. |

Built on them, with anonymous registers, the patterns the population words most want:

| Word | Stack | Meaning |
| --- | --- | --- |
| `latch` | `v on off -- mask` | a Schmitt trigger: turns on when `v.x > on`, stays on until `v.x < off`. |
| `follow` | `v rise fall -- env` | an envelope: moves toward `v` at `rise` a frame when `v` is above it and at `fall` when below. |
| `age` | `mask -- frames` | how many frames running `mask.x` has been on; 0 while off. |
| `rising` | `mask -- pulse` | 1 on the frame `mask.x` turns on, else 0. |

So the requests from the population discussion read:

```stacksl
input length rank 0.8 0.7 latch          // white above p80, until below p70
input length .>p90 age 5 >=              // above p90 for five frames running
input length .>p90 1 0.033 follow        // lights at once, fades over about 30 frames
input surprise 4 > 0.1 0.01 follow       // selection that builds while exceptional, drains while not
```

and anything else is written with the registers directly, for example a threshold that gets easier
to keep the longer a particle has held it:

```stacksl
<<held >h
input length rank  0.8 <h 0.01 * 0.2 min -  >  =on   // the cutoff drops a point a frame held
<h 1 + <on * >>held                                  // frames running above it
```

(The first draft wrote `=h … h`; a bare `h` is the hash word, so the mark is read with `<h`.)

## What stays out

- **No reads of another invocation's state.** `<<name` is this invocation's register only. Reading a
  neighbour's needs a neighbourhood, which compute shaders have and fragment shaders do not;
  it belongs with a later "state as a field" design, not this one.
- **No CPU backend.** The CPU backend refuses the words, as it refuses population words, because it
  has no persistent invocations.
- **No host-visible state by default.** `state.read(register, id)` for inspection can come later;
  a read-back of a million `vec4`s per frame is not something to do implicitly.

## Implementation sketch

1. `ShaderInvocationState` (beside `ShaderFieldStats`): one buffer, a small header (`parity`,
   `capacity`, `registers`) and `vec4 cells[]` laid out `[half][register][id]`; register allocation
   by key; `beforeUse(command, renderer)` flips the parity once per frame with `vkCmdUpdateBuffer` on
   the header, outside any render pass.
2. Hooks: the compute module and the three render-pass sites that already reset fieldStats blocks
   call `beforeUse` for the state blocks their modules bind, before the dispatch or pass.
3. GLSL include: `stackStateRead(register)`, `stackStateWrite(register, v)`, the id macro, and the
   bounds check; emitted per stage like the fieldStats include.
4. Compiler: `<<name` / `>>name` tokens, the four words lowered to helper functions over anonymous
   registers, the refusal without a block, and the reload when the buffer appears or goes.
5. Tests: the include compiles in every stage; the words' GLSL compiles; allocation keeps a register
   across re-runs and gives back unused ones; a GPU check that `latch` holds across the band and that
   a vertex shaded twice steps once.
6. Docs: a section on the StackSL examples page with a strip figure, using the strips transcript,
   of `.>p75` against `rank 0.8 0.7 latch` and `.>p90 1 0.033 follow` on a field that jitters.

## Decisions for review

1. The names: `<<name` / `>>name`, and `latch`, `follow`, `age`, `rising`.
2. Explicit capacity (`stateHere(capacity = …)`) rather than growing on demand. Growing would mean a
   reload, and so a one-frame loss of state, whenever the population grows.
3. One `FIELD_INVOCATION_ID` for both the sketch and the state.
4. Overdrawn fragments: last writer wins, documented, rather than an atomic merge.

## What the build changed

- **Stamps instead of a parity bit.** Each of a register's two values per id carries the frame it was
  written in, and the header holds the block's frame number instead of a parity. A read takes the newer
  of the two written before this frame; a write goes to the other. That keeps the "read last frame's,
  write this frame's" contract and the race-freedom for an id that runs twice in a frame (the second
  run reads the same value, because the half being written has this frame's stamp and is skipped), and
  adds one thing the parity flip could not do: an invocation that skips frames (a pixel left uncovered,
  a particle past `count`) resumes from its own last value rather than one from two frames back. It
  costs a `uint` per value, 40 bytes an id per register instead of 32.
- **A register handed to a new key starts empty without a fill.** The header carries each register's
  first frame (`born`); a stamp older than it reads as zero, so giving a register back costs nothing on
  the GPU.
- **The header is written at every use, not only the first.** Each dispatch or render pass that uses the
  block writes the same frame number, so whichever command buffer the GPU runs first has it.
- **Fragment ids are compact.** The default fragment id is `x + width × y`, the width written into the
  header by the render pass that draws, so the capacity is the target's pixel count. The sketch keeps its
  own default ids; both honour `FIELD_INVOCATION_ID`, so one definition re-keys both.
- **Registers default to four**, `stateHere(capacity, registers = 4)`, because the buffer is sized at
  allocation: 160 MiB for a million ids. A block holds at most 2 GiB.
- **Overflow is reported from a small status buffer** the host reads every 60 uses until it has warned,
  naming the largest id seen.
- **Definitions.** A definition's inlined body keeps state per call site; the standalone function the
  compiler also emits for it reads zero and writes nothing, so it takes no registers.

Checked by `StackSLStateTest` (compiler output, allocation, shaderc in three stages, the docs' examples),
`InvocationStateGpuSmoke` (`four.invocation-state.gpu`: two modules on one block step once a frame;
latch, age, rising and follow through a scripted input; ids past the capacity), and a live render-pass
probe where every vertex of a 3,072-vertex draw and all 131,072 pixels of a 512 × 256 target stepped
exactly once a frame over 60 frames.

## Plain GLSL (2026-12-11)

The block is reachable from any shader property, not only through `stack.auto`. `#include
"fieldState"` (`INVOCATION_STATE_INCLUDE_NAME`) brings `ShaderInvocationState.glslIncludeSource`:
the same guarded `includeSource` StackSL slots get, then `#define FIELD_STATE_REG_<name> <r>u` per
named register and the macros `fieldStateGet(name)` / `fieldStateSet(name, v)` over
`fieldStateRead` / `fieldStateWrite`.

Allocation is the one StackSL uses. After the top-level `preprocess` of a stage has expanded every
template and `{% property %}` include, `glslRegisters(stage, expanded)` scans the text for
`fieldStateGet(` / `fieldStateSet(` names and calls `register(slot, name)` /
`registersCompiled(slot, names)` with slot `glsl.<property>` (`glslStateSlot`), the shader property the stage is compiled from (`compute`, `fragment`, or a module's own source property). shaderc resolves the
`#include` later, so the defines see the registers already handed out. Exhaustion throws
`registersExhaustedMessage`, which now names GLSL holders as "the shader in 'compute' trail".

Decisions: one slot per shader property. A first cut keyed by stage, so two compute modules of one box
with different names gave back each other's registers on every recompile (GlslInvocationStateTest now
pins this). A property identifies one module's stage stably across re-runs. Names are found textually, outside comments, so a
name built by another macro is not seen (it fails to compile naming `FIELD_STATE_REG_x`). StackSL
still emits numeric `fieldStateRead(Nu)`: the shared form is the allocator and the include, not the
call spelling, and a StackSL `<<n` and a GLSL `fieldStateGet(n)` in one box are different registers
(different slots). Sharing a register between a slot and its host shader is the obvious next step
if wanted: give StackSL's `register` the host stage's `glsl.<stage>` slot for `<<name`.

RectSL is not wired: it is its own front-end, and it was not examined beyond this note.

Verified by `GlslInvocationStateTest` (compute, vertex, fragment and mesh with shaderc; allocation,
keep, give-back and shared exhaustion) and by the third module of `four.invocation-state.gpu`, a GLSL
counter on the same block as the StackSL slots, whose value must equal the block's frame number minus one. Read from GLSL, StackSL's register holds what StackSL reads, one behind: the StackSL modules in that harness miss the block's first frame (both registers are born at frame 1), a start-up question about GpuProbe dispatch, not about the read/write.
Demo: `dev_docs/agents/transcripts/glsl_invocation_state_particles.yaml`.

## RectSL (2026-12-12)

RectSL reaches the GPU through two StackSL programs: a `material name '( … )` quote (per fragment of
its rect) and, new, a distance-field look's `memory` (`RectSLSdfLook.memory`, a StackSL program each
pixel runs over `vec4(coverage, distance, time, pixel)`; its `.x` replaces the coverage the look
paints). Both now take the state words. A scene compiles before any box or block exists, so
`StackSLStateOptions.symbolic(prefix)` makes the compiler spell registers by name,
`fieldStateGet(prefix_name)` / `fieldStateSet(prefix_name, v)` (`~latch#0` becomes `latch_0`), and the
`moduleHere` GLSL path (`preprocess` → `glslRegisters`) allocates them, keyed `glsl.<property>#name`,
exactly as for hand-written GLSL. No RectSL-side store. Material prefixes are `rectmat_<name>`, the
look's is `rectsl_memory`.

A material's memory pauses where its rect does not cover the pixel (no fragment runs there); a look's
runs every pixel every frame, so trails, `age` and `rising` behave as in StackSL. Demo:
`dev_docs/agents/transcripts/rectsl_invocation_state_trails.yaml`.

### The start-up offset, fixed in the block

The 12-11 GPU smoke saw one front-end's counter a frame ahead of another's. It was not two counters:
the block was cleared (`vkCmdFillBuffer`) in the segment of whichever module called `beforeUse`
first, compute modules record in parallel, and the GPU ran other modules' segments before it, so
their first-frame writes were wiped and only the modules after the clear kept frame 1. Adding the
RectSL row moved the lead from GLSL to RectSL, which is what gave it away. Now the frame that
clears the block is flagged in header word 2 and in it `fieldStateRead` returns zero and
`fieldStateWrite` keeps nothing, so every module of every front-end starts on the same frame;
`four.invocation-state.gpu` asserts a zero lead for GLSL and RectSL against StackSL.
