# Spatial artificial life — developer guide

The `alife*.kt` family in `afield.simulation.agents`: grid cellular automata, reaction–diffusion, Lenia, agent
populations and L-systems. Public worked example: [`public/docs/alife_examples.md`](../public/docs/alife_examples.md).
Verification harness: `afield.examples.stdlib.AlifeGallery`, in two tiers — FIELD_TEST
`stdlib.alife.gallery` (`--tier fast`, 11 figures, ~6 s, tagged `smoke`, and therefore what a routine
`--tag smoke` run pays for) and `stdlib.alife.gallery.slow` (`--tier slow`, ~25 s, deliberately *not*
tagged `smoke`, so it runs in an unfiltered catalog pass and on demand).
Loadable demo: `dev_docs/agents/transcripts/alife_worked_example.yaml`.

## Why this exists, and what it is built on

Field's stated target domain is new-media art, and before this landed the stdlib had the *graph*
half of artificial life (`growing.kt`'s 3-regular graph rewriting, `dynamic_graph_systems.kt`,
`interactionnets.kt`, `booleannetworks.kt`) and the constraint-based generative half (`wfc.kt`), but
nothing spatial. A grep for `lenia|physarum|boids|gray.scott|cellular automat|l-system|reaction.diffusion`
over `src/**.kt` found three unrelated physics files.

The family is deliberately **additive**. Everything it needs already existed:

| what it needs | where it comes from |
|---|---|
| a float raster with a wrapping border | `imaging.kt` — `Img`, `Border.WRAP` |
| convolution, blur, Laplacian | `imaging_filters.kt` — `convolve2D`, `boxBlur`, `Kernel2D` |
| connected components, contour tracing, morphology | `imaging_features.kt` — `connectedComponents`, `traceContours`, `dilate` |
| colour maps, montage with burned-in captions, `FLine` bridges | `imaging_field.kt` — `colormap`, `montage`, `isoContourFLines` |
| marching squares | `contours.kt` |
| marching cubes, watertight by construction | `mesh_sdf.kt`, `mesh_topology.kt` |

Nothing here reimplements any of those. If you find yourself writing a convolution in this family,
stop.

## File layout

| file | contents |
|---|---|
| `alife.kt` | `IntGrid`; grid↔`Img` bridges; **the measurement layer** |
| `alife_ca.kt` | `LifeRule`, `LifePatterns`, `runUntilCycle`, `CyclicRule`, elementary 1-D CA, `IntVolume` + `LifeRule3D` + `toMesh` |
| `alife_continuous.kt` | `diffuse`, `GrayScottState`, `turingPattern`, `LeniaRule`, `leniaRun` |
| `alife_agents.kt` | `BoidFlock`, `PhysarumSwarm`, `dlaCluster` / `edenCluster` / `sprinkleCluster` |
| `alife_lsystem.kt` | `LSystem`, `turtleDraw`, `rasterizeFLines`, `spaceColonization` |
| `alife_tree_growth.kt` | `TreeGrowth`, `ShadowGrid`, `TreeGrowthParams`, `SeasonReport`, `TreeView` — self-organizing tree growth (Palubicki 2009, Borchert–Honda) |
| `alife_dla.kt` | `ShaderDlaSettings`, `ShaderDlaSystem` — the GPU aggregation, and not the same thing as `alife_agents.kt`'s CPU `dlaCluster` |
| `alife_bml.kt` | `ShaderBmlSettings`, `ShaderBmlSystem` — the Biham–Middleton–Levine traffic model as one fragment pass over a ping-pong texture; GPU only, no CPU counterpart |
| `alife_lbm.kt` | `ShaderLatticeBoltzmannSettings`, `ShaderLatticeBoltzmannSystem`, `FluidVisualizationMode` — a D2Q9 lattice Boltzmann fluid with a drawable control texture and advected dye; GPU only |
| `alife_fire.kt` | `ShaderForestFireSettings`, `ShaderForestFireSystem`, `FireChannels` — a four-kind forest-fire excitable medium lit by drawing into an ignition texture; GPU only |
| `alife_evolve.kt` | `LifeRuleGenome`, `LeniaGenome`, `caEdgeOfChaosObjective`, `leniaSolitonObjective` — the genomes and objectives `PopulationSearch` searches over |
| `alife_script.kt` | `ScriptWorld`, `BehaviourScope`, `BehaviourSteering`, `ScriptActor` — one program per agent (see below) |
| `alife_field.kt` | the inline `ToHTML` views for `IntGrid`, `GrayScottState` and `LeniaRun` |
| `alife_animate.kt` | `Box.animateEvolution` and four "show a prefix of something" helpers |

The multi-file split follows the `imaging*.kt` / `mesh*.kt` convention for a large family. All thirteen
carry `@file:afield.runtime.completion.CompletionCategory("ALife")`. Without it the generator falls back to the category
`Uncategorised` (`StdlibReferenceGenerator.kt:819#private fun inferredCategory`) — which is how
`alife_field.kt` first failed the reference drift guard, and how the gesture board came to be
*published* on a page called "Uncategorised" from 2026-08-08 to 2026-08-14.

That is now a hard build failure rather than a convention
(`StdlibReferenceGenerator.kt:546#no @file:CompletionCategory, so it would be published`): the
generator fails, naming the file, if any source lands in that bucket at all. The check is on the
source condition on purpose. The drift guard compares the committed pages against what the source
produces, so it certifies faithfulness rather than correctness — regenerate and commit an
`uncategorised.md` and every guard goes green while the docs publish an instrument under a heading
that means "nobody categorised this". A missing `CompletionCategory` can no longer be resolved by
regenerating; it has to be answered.

`alife_animate.kt` sits apart from the five simulation files for the same reason `alife_field.kt` does:
those files name nothing from Field's box runtime and it is entirely about it (`Box`, `Frames`,
`display`). See "Animating one of these" below for the two things in it that are not obvious.

## The measurement layer is the load-bearing part

This is the thing to understand before changing anything. Roughly half of `alife.kt` is not automata
at all — it is the statistics the rest of the family makes its claims through:

- **`polarization(vx, vy)`** and **`randomPolarizationBaseline(n)`** — the flock order parameter and
  the level `n` *independent* headings would give (`√π / 2√n`). A polarization quoted without the
  baseline is a number with no scale.
- **`nearestNeighborDistances`** (toroidal) + **`quantileOf`** — the *floor* under a flock's spacing.
- **`blobShapes`** → **`BlobShape.isoperimetricRatio`** — `P²/4πA` with the crack perimeter corrected
  by `π/4`. This is what tells **spots from stripes** when coverage, mean and variance are identical.
- **`radialAutocorrelation`** / **`correlationLength`** — the length scale a pattern selected.
- **`topShare(fraction)`** — concentration; how a Physarum *network* is distinguished from the same
  agents doing a random walk.
- **`massRadiusDimension`** → **`MassRadiusFit`** (dimension, the fitted points, and `r²`) — fractal
  dimension by mass–radius scaling.
- **`translationBetween`** — the *strong* form of "the pattern moved": not "the centroid drifted about
  one cell" but "every live cell moved by the same integer offset and nothing else changed".

### The estimators are pinned against closed forms, not against a disc

`figureCalibration` measures a synthetic disc and a thin annulus. That is one easy point of one curve,
and it is not enough: two of these statistics were *wrong* in the first version of this family and were
caught only because a control arm happened to disagree. So `figureMeasurement` (fast tier, runs first)
checks them against inputs whose answers are known analytically. Every number below is asserted.

| input | closed form | measured |
|---|---|---|
| uncorrelated noise, `ac(1..6)` | 0, within the `1/sqrt(N)` sampling band | `|ac| <= 0.0032`, band `0.0156` |
| uncorrelated noise, `correlationLength` | exactly `(1 − 1/e)/(1 − ac(1))` | `0.630106` vs `0.630106`, to `1e-9` |
| the same field, bilinear `ac(1)` | a *positive bias*, outside the band | `0.0417`, 2.7× outside |
| checkerboard `ac(1)` | exactly `−1/3` (8 of 24 directions round to a diagonal, 16 to an axis) | `−0.333333` |
| checkerboard `correlationLength` | exactly `(1 − 1/e)/(4/3)` | `0.474090` vs `0.474090` |
| stripes at `λ = 12, 24, 48` | `length ∝ λ` | `length/λ` = `0.2655, 0.2749, 0.2774` (2.6 % spread) |
| points at radii `R·(i/n)^(1/D)` | `massRadiusDimension` = `D` | `1.000, 1.262, 1.711, 2.002` for `D = 1.00, 1.2619, 1.71, 2.00` |
| a lattice line | `D = 1` | `0.993` — `N(r) = 2⌊r⌋+1` is a staircase |

Two things follow that no amount of control-arm design gives you.

**The floor of `correlationLength` is 0.632, not 0.** For a field with no correlation, the estimator
interpolates between `ac(0) = 1` and `ac(1) ≈ 0` and lands on `1 − 1/e`. Every "a structureless field
reads low" claim in this family is now stated against that floor rather than against a chosen constant.

**`massRadiusDimension` is unbiased at 1.71.** Handed a point set whose exponent is exactly 1.71 it
returns 1.711. So the DLA figure's 1.617 is a fact about the cluster and not the estimator reading low —
which the first pass asserted but did not check. The lattice costs about 0.7 % (the line reads 0.993 and
the calibrated disc 1.986, the same bias in both directions), so the continuum reading of that cluster
is ~1.63: still clearly under 1.71, and the "between 1.5 and 1.8, clearly not 2" framing survives.

### Three calibration/robustness lessons that are easy to undo

These are all things a control arm caught during the initial build. Each is now pinned by an assertion
in `AlifeGallery`, and each is a trap you would otherwise fall into again. All three fixes have since
been confirmed *correct* rather than merely non-failing, by the oracle table above.

1. **`radialAutocorrelation` must not interpolate.** Bilinear sampling at a non-integer offset averages
   four neighbours, *one of which can be the centre pixel*, so it manufactures correlation out of
   nothing. Measured: lag-1 autocorrelation of shuffled white noise is `0.004` with lattice sampling
   and `0.049` with bilinear — and under the old zero-crossing definition of correlation length that
   noise floor read as a **correlation length of 8.97**. The `bilinear` parameter still exists so the
   artefact can be demonstrated; the default is `false`, and the gallery asserts the gap.
2. **`correlationLength` uses a `1/e` threshold, not the first zero crossing.** An uncorrelated field's
   autocorrelation does not sit at zero, it fluctuates about zero at the estimator's noise floor, so
   the first *sign change* is wherever the noise happens to flip. An e-folding threshold sits far above
   that floor.
3. **`massRadiusDimension` needs `minCount`.** A fit that starts where `N(r)` is three points is
   dominated by counting noise: without it, a **uniform disc** measured 2.32, which is not a possible
   answer.

And a calibration rather than a lesson: `AlifeGallery.figureCalibration` runs first and measures a
synthetic disc (isoperimetric ratio must be ≈ 1, mass dimension ≈ 2) and a thin annulus (ratio > 8),
because every downstream threshold is stated relative to those. If the calibration drifts, nothing
below it means anything.

## Design conventions

- **A step is a value.** `IntGrid.step(rule)`, `GrayScottState.step(p)` and `Img.leniaStep(rule)` all
  return the next state. The exceptions are `BoidFlock.step` and `PhysarumSwarm.step`, which mutate the
  agent arrays in place — a simulation, not a value, and copying 50 000 agents per frame would be most
  of the cost of a long run. `PhysarumSwarm.step` returns a *new* swarm because the trail field is
  replaced by its blurred, decayed successor, while sharing the agent arrays.
- **Synchronous update, always.** Every cell reads the *old* state. An in-place CA update is a different
  and much less interesting automaton, and is the classic way a first implementation ends up with a
  glider that smears instead of moving.
- **Deterministic from a seed.** Every stochastic entry point takes `seed: Long` and constructs its own
  `kotlin.random.Random`. Figures are reproducible; a regression is a diff.
- **Stability bounds are `require`d, not clamped.** `Img.diffuse` demands `rate <= 0.5` and
  `GrayScottParams` demands `D * dt <= 0.5`, because above that the explicit scheme diverges and that is
  a property of the scheme rather than a bug to hide.
- **`IntGrid` is integers, `Img` is floats.** A CA cell is a *state label*, not a sample. Convert at the
  boundary with `IntGrid.toImg(states)` / `IntGrid.toImg(palette)` / `Img.toIntGrid(threshold)`.

### The `IntGrid.step` fast path

`step(rule: LifeRule)` has an interior fast path for the radius-1 Moore case that reads the eight
neighbours straight out of the array with no border resolution and no bounds checks; border rows and
columns still go through `get`, so wrapped and bounded grids behave identically. This is not premature:
verifying the R-pentomino's 1103-generation history needs a 620×620 board, which is `4 × 10⁸` cell
updates, and the difference between eight `get` calls and eight array reads is the difference between a
figure that renders and one that times out.

## Per-system notes

### Life-like rules

`lifeRule("B3/S23")` accepts both notations — with `B`/`S` labels the parts are honoured; a bare `a/b`
is read as the older *survive/birth* convention. `LifeRule` also carries `radius` and `vonNeumann`, so
"Larger than Life" rules are expressible.

`runUntilCycle` hashes **exact grids**, so a pattern whose population is constant while it rotates is
not falsely reported as period 1. Memory is `O(maxGenerations)` hashes plus the grids that share a hash.

`LifePatterns` deliberately contains only patterns whose behaviour is a published fact. The Gosper
glider gun was written and then deleted during the initial build because its layout could not be
recalled reliably, and a wrong "canonical" pattern is a fabrication.

**The R-pentomino subtlety**, which is the model for how this family handles boundary conditions: the
textbook figures (peak 319 at generation 821, then 116 cells from generation 1103) are about an
*unbounded* board — six of those 116 cells are gliders still in flight. On a walled board the gliders
are destroyed and the system instead becomes exactly period-2 at generation 1164 with 110 cells. The
gallery checks the unbounded figures on a 620-wide board *and asserts `liveBounds` to confirm no cell
ever reached an edge*, and reports the walled-board answer alongside as the correctly different result.
Do not "fix" the discrepancy; it is the point.

### Cyclic CA

`CYCLIC_LABYRINTH` is named for the phase this codebase *measures* it to produce (a locally coherent
labyrinth of colour bands), not for the spirals it is often illustrated with. Spiral cores appear in
`CYCLIC_EXCITABLE`'s corner of the parameter space. `cyclicAdvanceFraction` is the discriminating
statistic, and it has a closed form to check against in the uncorrelated case:
`1 - (1 - 1/states)^8` for threshold 1, radius 1.

The length-scale claim is made against each field's **own shuffled pixels**, not against the other
parameter set: on the gallery's 220x220 fields the labyrinth measures a correlation length of **2.80**
against **0.634** shuffled and the excitable rule **2.01** against **0.633**, i.e. 4.4x and 3.2x their
own floor. (0.632 is the floor of that statistic, not 0 — see the oracle table above.) The pairwise
labyrinth-vs-excitable ratio is only 1.39, so its assertion is bounded at 1.15 rather than at the
measured value; the direction is the interesting part and the margin is not large.

**These numbers are grid-size dependent, and the public page's are different on purpose.**
`public/docs/alife_examples.md` runs the same comparison on 200x200 fields and prints **2.77** and
**1.96**. Same phenomenon, different measurement, not a discrepancy — do not "reconcile" them.

### Elementary 1-D CA

`elementaryCa` returns the whole space-time diagram as an `IntGrid` (one row per generation) because a
1-D automaton's behaviour is 2-D and every famous statement about these rules is a statement about that
picture.

Two **independent oracles** live here, and they are the strongest evidence in the family because they
are computed without running a CA:

- `sierpinskiReference` — rule 90 from a single seed is Pascal's triangle mod 2, from Kummer's theorem
  (`binomialParity(n, k) = 1` iff `n and k == k`). Zero differing cells over 257 × 128.
- Gould's sequence — row `g` of that diagram holds exactly `2^popcount(g)` live cells.

Plus rule 184's exact density conservation, with rule 90 as the control.

### Gray–Scott and Turing

`REACTION_DIFFUSION_LAPLACIAN` uses the literature's `0.05 / 0.2 / -1` weights, which sum to **exactly
zero** — that is what makes `u + rate * Lap(u)` conserve total mass on a torus. Note the boundary
behaviour, because it is counter-intuitive and one version of the gallery asserted the opposite:
`WRAP` conserves mass, **`CLAMP` also conserves mass** (it is a reflecting, zero-flux Neumann boundary),
and `ZERO` is the absorbing one that loses it.

The preset names (`GRAY_SCOTT_SPOTS`, `_WORMS`, `_MAZE`, `_MITOSIS`, `_HOLES`) are labelled by the
morphology this codebase *measures*, not by a label copied from a paper. `GRAY_SCOTT_MITOSIS`'s KDoc
states exactly what was measured — one synchronous division from a square seed within ~80 steps, then
stable — because "mitosis" would otherwise read as a claim of sustained division that the figure does
not support.

`turingPattern` exposes `rho` as well as `scale`, because `scale` is capped near 1.25 by the explicit
scheme's stability limit while the selected wavelength goes as `√(D/ρ)`. At the old default `rho = 0.04`
the pattern sat at the pixel scale: a correct Turing pattern and a useless figure.

### The GPU catalogue: growth per step, not "inside the Turing regime"

A rule can sit well inside its Turing regime and still show a uniform tile for minutes. What a
viewer sees is set by the fastest mode's growth **per explicit-Euler step**, `sigma_max * dt`, times
the steps a frame. Since `dt` is capped by `D_max * dt < 0.25` and the wavelength goes as `sqrt(D/rate)`,
that per-step growth falls as `1 / wavelength^2`, so a rule tuned for big features is slow. Measured
from the five-point lattice dispersion relation (2026-12-21):

| rule | before | after |
| --- | --- | --- |
| Brusselator (reference) | 0.0158 / step, wavelength 10.7 | unchanged |
| Schnakenberg | 0.00053 (g 0.3, dt 0.005), wavelength 25.6 | 0.0013 (g 0.6, dt 0.006), wavelength 18 |
| Gierer-Meinhardt | 0.00040 (rho 0.05), wavelength 40 | 0.0013 (rho 0.15), wavelength 23 |

Std of the primary field from the rule's own starting state, `RdCpuStepper`, 64x64, 32 steps a
frame (rdGallery's default), frame 300 / frame 1000:

| rule | before | after |
| --- | --- | --- |
| Gray-Scott | 0.112 / 0.113 | same |
| Brusselator | 2.97 / 2.97 | same |
| Barkley | 0.398 / 0.395 | same |
| Schnakenberg | 0.334 / 0.941 | 0.943 / 0.953 |
| Gierer-Meinhardt | 0.026 / 0.949 | 0.971 / 0.973 |
| FitzHugh-Nagumo | 0.835 / 0.837 | same |
| Ginzburg-Landau | 0.705 / 0.690 | same |

At 192x192 (numpy mirror of the same scheme, Float32) the old Gierer-Meinhardt was 0.035 at frame
300 against a colour ramp of `a / 4`: invisibly flat. `RdGalleryAliveTest` requires frame-300 std
to be at least half the frame-1000 std for every rule in `RD_RULES`; with the old parameters it
fails for exactly those two. The older smoke check (`range < 1e-3` means flat) passed them, because
seed noise alone has a range of 0.1.

### Lenia

`LeniaRule`'s kernel is a **sparse tap list** (`LeniaTaps`), because a ring kernel of radius 12 has 625
dense taps of which the centre and corners contribute nothing, and the convolution is the entire cost of
a step.

`leniaFromLifeRule` is the family's cross-check: with a uniform Moore ring kernel, `dt = 1` and a
three-valued step growth mapping, Lenia reduces **exactly** to an outer-totalistic `B/S` rule, so the
float convolution and `alife_ca.kt`'s integer neighbour counting must agree bit for bit. Two notes:

- It supplies its 8 taps through `LeniaRule.kernelTaps` rather than the shell builder. The shell builder
  measures radius in *Euclidean* units and drops anything past `radius`, so at `R = 1` the four
  diagonals (at `√2`) fall outside and the kernel silently becomes the von Neumann cross — a different
  automaton. A tap count of 4 instead of 8 is how that bug surfaced.
- It requires `birth ⊆ survive`, and that is a fact rather than a limitation: if a count births a dead
  cell but does not sustain a live one, no function of the neighbour count alone can do both.

The continuous side ships one named Lenia lifeform, Orbium, with its exact published 20 × 20 array read
from an unchanged excerpt of Bert Chan's `animals.json` (`src/jvmMain/resources/afield/alife/`, MIT,
licence beside it), never retyped. `leniaRuleFromCatalogue` builds the catalogue's polynomial kernel and
growth mapping, which differ from `LeniaRule`'s Gaussian defaults, and `leniaCreatures` reads a whole
catalogue file. `AlifeGallery` checks that Orbium keeps its mass, glides at 0.62 cells per step (from a
toroidal centroid, because a plain centroid jumps when the creature straddles the seam), that its 400
values shuffled die, and that it lives for `mu` 0.13 to 0.16. Noise seeds under Orbium's `mu` and `sigma`
never found it. The `DEATH` / `BOUNDED` / `SATURATION` trichotomy via `leniaRun` is still measured.

### Flow Lenia (`alife_flow_lenia.kt`)

After Plantec et al., ALIFE 2023 (arXiv 2212.07906), written from the paper, no code copied.
`FlowLeniaWorld` holds matter (unclamped `DoubleArray`), per-cell kernel weights `h` and per-species
tracers; `step()` is affinity -> Sobel gradients -> reintegration tracking. Measured facts and traps:

- **Gradient scale decides whether anything moves.** With halved central differences every creature
  from a random rule sat still (numpy search, ~500 rules). The paper's unnormalised 3x3 Sobel (8x larger)
  gives compact bodies in roughly one rule in ten, a few drifting. Speeds stayed well below Orbium's
  0.62 cells/step; no long-lived glider was found.
- **Conservation:** relative total-mass drift ~1e-12 over 300 steps, both mixing rules (`FlowLeniaTest`).
  Under `MEAN` each species' tracer mass is conserved too; under `SAMPLED` it is not, which is what
  makes it a competition measure.
- **Cost:** the convolution is scattered from occupied cells, `U` evaluated only on occupied cells
  dilated by one, kernels on parallel threads: ~24 ms/step at 96x64 with two species (11 kernels).
  A box `run` stalls the runloop watchdog at 30 s, so docs/demo boxes use `animateEvolution` + launch.
- **Empty cells keep a stale `h`** (from their last occupant). It enters `U` next to matter, as in the
  paper's formulation; `weightImg` masks cells under 0.01 matter for that reason.
- Presets came from a numpy prototype of the same step (random rules: 3-7 kernels, R 3..12,
  mu 0.05..0.5, sigma 0.01..0.18, h 0.01..1, noise disc on 64x64, 400 steps), parameters copied exactly.

#### Flow Lenia follow-up (2026-11-11)

- **Resolution.** `FlowLeniaRule.scaled(k)` scales every length (radii, `spread`, `maxStep`) and `dt`
  by `k²` (Sobel gradients of a k-times pattern are 1/k as steep). Leaving `spread` at one cell left a
  one-cell speckle and dropped the 2x cosine from 0.95 to 0.86 (`scaledRuleKeepsTheCreature`).
  `spread <= 1` is no longer required. `flowLeniaWorld(scale = k)` seeds at 1/k and calls
  `scaledCopy(k)` so the seed noise grain scales too. Wanderers survive rescaling; rings/cell keep
  character only; chaos control (dt +0.1 %) stays at cosine 1.000 for wanderers, so the gap is the
  rescale. Crescent speed ratio: 3.0 at 3x, 1.44 at 2x. Dart: stops at 2x (0.012 vs 0.10 base
  cells/step).
- **FFT.** `FlowLeniaFft` is mixed-radix Cooley-Tukey (any side; cost n·Σ prime factors), kernel
  spectra cached, inverse per kernel in parallel; agrees with sparse to 1e-14 at 64 and 96. AUTO
  switches when occupied·taps > 2·(K+1)·transform work. 96² three species 9 ms/step (sparse ~24);
  288² ~150 ms/step.
- **Gliders.** `bodies()` is union-find over 8-connected cells above a threshold with torus wrap and
  circular-mean centroids; `trackLargest` follows the nearest body of at least half the mass. numpy
  search of 900 random rules (scratch prototype with FFT; same step) found the crescent: a bistable
  rule, glides from some noise seeds (Kotlin seeds 2 and 10 of 16 move, 0.02 cells/step), round and
  still from others. Kotlin `PopulationSearch.random` (100 draws, 3-seed objective, 158 s) found the
  dart (0.10 cells/step, mass kept 0.996 on seed 1); `hillClimb` from the crescent reached 0.036 vs
  random's 0.042 at the same budget, so climbing did not beat the control.
- **Mutation and lineages.** Lineage carried with the sampled parcel (SAMPLED) or the largest
  arriving parcel (MEAN). `FlowLeniaMutation(scale = 0)` is the neutral control: bit-identical matter
  under MEAN. At 96 cells, rate 0.05, radius 6, 3000 steps, 3 seeds: neutral moves species masses
  <= ~20 %; scale 0.3 drives one species to 27/77/38 units each time. Under SAMPLED the "new lineage
  share" goes to 1 in both arms (mutation overwrites), so it is not a selection measure; species
  mass is.
- **Not done, and why.**
  - GPU step: the CPU FFT made 3x clips affordable (the user's ask), and a GPU capture needs the
    renderer chain plus a scatter rewrite (atomics or gather); left as the first "Where to go next".
  - Sonification of species mass: wants a synth design and an audio fence capture, out of scope
    for a simulation follow-up; listed in "Where to go next".
  - Notation-driven painting: `paintWeights` is the hook; driving it from strokes needs the drawing
    layer in a capture, which the docs runner cannot drive yet without a `drive` script.
  - Empty cells keep a stale `h`: kept, it is the paper's formulation and `weightImg` masks it.

### Boids

`BoidParams.minSpeedFraction` is not cosmetic. The three steering terms are all written as
*desired-minus-current* velocities, so in a settled flock they largely cancel and, with a force cap, the
speed drifts downward — measured at 0.46 of a 1.4 cap before the floor existed, i.e. a stalled flock
still scoring 0.88 on alignment. The floor changes magnitude only, never heading, so it cannot inflate a
polarization measurement.

A global polarization near 0.69 rather than 1.0 is the *correct* answer: the population settles into
several separate flocks with different headings, and the global order parameter of `k` independent
flocks tops out near `1/√k`.

### Physarum

`PhysarumParams.exclusive` (Jones' one-agent-per-cell rule) is **the model**, not an optimisation.
Without it, every agent within sensing range of the brightest trail converges on it: the first version
collapsed 6000 agents onto a 191-cell streak and measured `topShare(0.05) == 1.000`, which reads as
perfect concentration and is total failure. Exclusion makes the population incompressible, so a trail
can only get so strong before it must widen or branch.

Deposit happens **after** the move, so nothing senses its own current step, and the trail is diffused
and decayed once per step after all agents have moved (a per-agent decay would make the result depend on
iteration order).

### DLA

`dlaCluster` launches walkers on a circle just outside the current cluster radius and abandons any that
wander past a kill radius. Both are standard and change the runtime by orders of magnitude without
changing the physics.

Two controls ship with it and exist to be used: `edenCluster` (same neighbourhood, growth site chosen
uniformly) and `sprinkleCluster` (uniform in a disc, dimension exactly 2 by construction). A DLA
dimension quoted without at least one of them is not evidence.

Note the honest framing in the gallery: the measured 1.62 is below the 1.71 asymptote because lattice
clusters of this size are known to read low, so the assertion is "between 1.5 and 1.8 and clearly not 2"
rather than a claimed match. That "lattice clusters read low" is no longer an appeal to the literature:
`figureMeasurement` shows the estimator returns 1.711 for a synthetic set whose exponent is 1.71, and
that a lattice line and a lattice disc both read 0.7 % under their exact answers. So ~0.7 % of the gap is
the lattice and the remaining ~5 % is the cluster's finite size.

The Eden and sprinkle arms are compared with *each other*, not with a `> 1.85` constant: two compact
objects built by different code must measure the same dimension (they agree to 0.046) and DLA must sit
well below both (it sits 0.29 and 0.34 below). That is a three-way statement no single threshold makes.

### L-systems

`TurtleParams.drawSymbols` defaults to `"FG"` but must be `"AB"` for the Sierpiński arrowhead, whose
non-terminals are also its drawing symbols. With the wrong alphabet the turtle silently draws nothing.

The exact identities the gallery asserts, all of which a mis-implemented turn breaks: Fibonacci
derivation lengths for the algae system; `3 · 4^n` forward symbols for the Koch snowflake; a turtle path
that closes to `2.3e-14` of a step; drawn length that grows by exactly `4×` per generation at constant
step (the textbook `4/3` is the constant-*diameter* form); and enclosed area matching
`9^n · A₀ · (1 + 3/5(1 − (4/9)^n))` to `3e-8` relative. That last floor is `FLine`'s single-precision
coordinate storage, not the maths.

### Self-organizing trees — `alife_tree_growth.kt`

Palubicki et al. 2009 in 2-D, after Chema Guerra's "Growing trees" (brashandplucky.com, 2026-10-15).
Choices the method leaves open, and what fixed them:

- **Shadow constants.** The first defaults (`a = 1`, `b = 2`, one cell per metamer) put a vertical
  stack of buds at zero light by season 3, so every tree starved and shed itself to a stub. The
  defaults are now `a = 0.2`, `b = 1.6`, depth 8, and `α = 3`; mean bud light at season 30 is still
  only ~0.09, which is what the light view should show (a lit rim over a dark crown).
- **Light direction.** Picking "the least-shaded cell" with ties broken by sample order leaned every
  tree left in open sky. It is now the light-weighted mean direction over the cone, which is the
  heading itself when nothing is shaded.
- **λ and crown shape**, seed 4, 30 seasons: λ 0.44 → 78 wide × 79 tall, 0.50 → 63 × 81,
  0.56 → 49 × 90, 0.62 → 35 × 90 (the grid is 100 tall, so the leaders stop at its top).
  `TreeGrowthTest.apicalControlMovesTheForm` and the gallery's `tree-growth` stage pin the ordering.
- **Conservation.** At λ = 0 or 1 the weighted Borchert–Honda denominator can vanish while one side
  still has light; the split then falls back to following light, so the worst error over λ ∈ {0 … 1}
  stays ~1e-15 (`resourceIsConservedEverySeason`).
- `measure()` runs again after growth and shedding, so `render()` shows the tree as it now stands;
  before that, every new tip drew with zero light.

## One program per agent — `alife_script.kt`

Every other system in this family advances a whole population with one call and one parameter block:
`BoidFlock.step(BoidParams)`, `PhysarumSwarm.step(PhysarumParams, rng)`. The behaviour is a property
of the *rule*, so two agents differ only in their state, never in what they are trying to do.

`alife_script.kt` adds the other axis. An agent is given a suspending program —
`forever`, `every`, `repeatTimes`, `wait`/`waitTicks`/`waitUntil`, `phase(name)`, `parallel`,
`timeout` — and steering is composed from whichever behaviours are active at that instant, as a
weighted set of drives that a behaviour installs on entry and removes in a `finally` on exit
(`alife_script.kt:1088#suspend fun moveFor`). The steering vocabulary itself is the familiar one:
`seek`, `arrive`, `flee`, `orbit`, `wander`, `separate`, `align`, `cohere`, `avoidEdges`.

**The design constraint is determinism, and it is what makes the layer testable.** The clock is a
fixed step and every agent has a seeded stream, so `ScriptWorld.state()` and `stateSignature()` are
reproducible across processes, not merely stable within one. That is the difference from the
obvious way to build this — real coroutines on a wall clock — which cannot be asserted on in CI at
all. `eventSignature()` does the same for the timeline of what happened.

Three things learned building it, all of which look like bugs in the layer and are not:

- **`align` has no direction to give at rest.** It steers toward the mean *neighbour* velocity, so a
  population spawned with zero velocity stays unaligned. `spawn` takes `vx`/`vy` for this reason.
  Rest is not disordered, it is empty.
- **A symmetric start is a fixed point.** Agents evenly spaced on a ring, each facing along it,
  cancel exactly — polarization reads `0.000` — and `align` and `cohere` *preserve* that symmetry,
  so it stays there. Random headings are the fix. A symmetric population is not disordered either;
  it is cancelling.
- **A gentle `wander` does not undo a flock.** At 60 Hz, `turn = 6.0` random-walks a heading under a
  radian across five seconds, so a phase meant to scatter preserves the alignment it inherited.

Targets (`point`, `actor`, `nearest`, `centroid`) belong to `BehaviourScope`. Inside a steering
block the receiver is `BehaviourSteering`, and until 2026-09-14 that class did not expose them, so
`moveFor(4.0) { orbit(point(x, y)) }` failed to compile and every script hoisted its targets by
hand — the first thing a new script tripped over. `BehaviourSteering` now re-exports the four
constructors and `self`/`rng`/`time`/`world` as one-line delegates. The `@ALifeBehaviour`
`DslMarker` stays where it is: it is what stops a `wait` appearing inside a steering block, which
would be a suspension inside the *construction* of a drive list and is a much subtler mistake than
the one it was causing.

Verification is `AlifeScriptGallery` (`FIELD_TEST stdlib.alife.script.gallery`), and the method —
what each figure asserts, the floors in both directions, and the four bugs the harness found in the
code it was written for — is in `dev_docs/alife_scripted_behaviour_measurement.md`. The loadable
demo is `dev_docs/agents/demos/alife_script/`.

## A world with walls — `alife_walls.kt`

`ScriptWorld` shipped as a bare rectangle. `avoidEdges(margin)` pushed away from the four sides of
the arena and that was the whole of the environment; everything else an agent could steer around
was another agent. `alife_walls.kt` adds obstacles, the collision that stops an agent crossing one,
the local steering that reads them, and the navigation that goes round them.

- **Obstacles are a flat soup of line segments** — `ScriptObstacle`, `ObstacleField`, built through
  `ScriptWorld.addWall` / `addRect` / `addPolygon` / `addPolyline` / `addDisc`. Not solids: the only
  predicate collision needs is "is this swept circle crossing a wall", and a soup takes an open
  wall, a concave room, a fence with a gap in it and two crossing shapes with no point-in-polygon
  test and no winding rule. The price is that there is no "inside", so an agent that *starts* inside
  a closed shape stays there; `spawn` pushes it out to the nearest surface rather than teleporting.
  Obstacles require `wrap = false`, because a segment does not wrap and a swept test across the seam
  would be quietly wrong.
- **Collision is swept**, with a per-actor `WallResponse` — `SLIDE` (default), `BOUNCE` with
  `restitution`, `STOP` — resolved up to four times per step, leftover displacement dropped rather
  than applied. A world with no obstacles takes the original two-line Euler path, so every existing
  determinism signature is unchanged bit for bit.
- **`avoidWalls(clearance, weight)` and `cling(distance, clockwise, weight)`** are local steering in
  the existing weighted-drive idiom. `cling` is `orbit` with the thing being orbited read off the
  geometry instead of passed in.
- **`route(target, …)`** plans: a radius-inflated occupancy grid, 8-connected A\* with no corner
  cutting, then a string-pull against the real wall geometry. Direct `seek` is untouched and is the
  control arm.
- **`gradient(field, towards)`** climbs a `ScalarField` — chemotaxis, phototaxis — and
  `ScriptSense.canSee` / `visibleNeighbours` put a wall between two agents.

A grid rather than a visibility graph, and the reason is *construction* rather than search: a
visibility graph over a segment soup needs its corners offset outward by the agent radius, and "the
offset corner" is undefined where two segments cross, nearly touch or are collinear — exactly the
geometry a user draws by accident. A grid has no corners to reason about, and the one thing it gets
wrong (paths that staircase along cell centres) the string-pull removes.

Three things learned building it, all of which presented as "the routing does not work":

- **A plan is a straight line between waypoints and an agent is not.** It has inertia, other drives
  blended in, and a radius, so it clips corners. Clipping puts it against a wall, `SLIDE` carries it
  along the face, and if its waypoint is now through that wall every step steers into the wall with
  zero tangential component. `route` therefore replans when it stops closing on its waypoint for
  `stallSeconds`. Measured before that clause existed: one agent alone in the arena, no crowding,
  travelled 100 units and then pressed on the same corner for 1 566 consecutive steps.
- **A clearance test built on the swept collision has a hole in it.** `ObstacleField.sweep` reports
  nothing for a circle that is *already* overlapping, because a contact at a negative time is a
  depenetration problem rather than a collision — so asking it for clearance from a position that is
  already too close gets the answer "clear" about the very wall you are pressed against. The
  string-pull then happily shortcut straight through a wall. `ObstacleField.clearPath` is a
  segment-to-segment distance test for this reason, and fixing it moved the maze counterfactual from
  0.781 to 0.990 arrived over 96 agents.
- **Plan outside your own avoidance range.** `route(clearance = c)` puts the path `radius + c` from
  every wall; `avoidWalls(clearance = a)` pushes on anything within `radius + a`. With `c < a` the
  two terms disagree the whole way round every corner: 163 wall contacts per agent, against 78 once
  they agreed.

Verification is `AlifeWallsGallery` (`FIELD_TEST stdlib.alife.walls.gallery`) — 55 checks including
a swept-against-discrete tunnelling pair at 30 radii of displacement per step, cross-JVM
determinism signatures, and the maze counterfactual with floors on both arms. The method and the
numbers with their populations are in `dev_docs/ALIFE_WALLS.md`. The loadable demo is
`dev_docs/agents/demos/alife_walls/`.

## The bridges out, and one thing `isoContourFLines` does not promise

The family reaches Field's existing geometry two ways, and both are now verified rather than merely
demonstrated (until this pass they were exercised by the shipped transcript, which only asserts that no
box printed an error — so "195 iso-contour FLines" was a number nobody could check):

- **`Img` → `FLine`** via `imaging_field.kt`'s `Img.isoContourFLines`, which adapts an `Img` to the
  `ScalarField2D` that `contours.kt` marches. Checked in `AlifeGallery`'s `bridge-flines` figure (fast
  tier) against circle geometry: a disc of radius 60 gives exactly one loop enclosing **0.16 %** off
  `πr²` and **1.44 %** off `2πr`; three separated discs give three loops, matching what
  `blobShapes` counts independently; a constant field gives none.
- **`IntVolume` → `TriMesh`** via `mesh_sdf.kt`'s marching cubes, checked for watertightness and an even
  Euler characteristic with a non-zero triangle count (an empty mesh is vacuously watertight, and the
  first version of that figure passed that way).

**`isoContourFLines` encodes a hole by winding direction.** Since `ea0fbf2170` (2026-10-27)
`contours.kt` orients every segment with the inside on its left, so an outer boundary comes back
counter-clockwise and a hole clockwise. An annulus (`R = 70`, `r = 35`) contours to two loops with signed
areas of opposite sign (-15408.2 and 3862.2 in image coordinates), and their sum is the annulus:

```kotlin
abs(loops.sumOf { flineSignedArea(listOf(it)) })   // 11546 vs the exact 11545.4 — 0.006 %
```

Before that change both loops came back with the same sign, the naive sum read 19270 (67 % high), and
`figureBridgeFLines` pinned that as a tripwire on `contours.kt`. It tripped as intended; the stdlib
gallery smoke was red from then until 2026-11-17, when the figure was changed to assert the contract
instead. Every other claim in that
figure is stated as the area or perimeter of a circle, which is the form that survives a correct
reimplementation and still fails a wrong one.

## Inline `ToHTML` views

`alife_field.kt` holds the bodies of `IntGrid.toHTML()`, `GrayScottState.toHTML()` and
`LeniaRun.toHTML()`. It is a separate file for the reason `wfc_field.kt` is: the five system files then
name exactly three symbols from it and nothing else from Field's visualizer, so `alife.kt` reads as
integer lattices with no HTML in it.

**The range policy is load-bearing, not tidy.** Every scale is fixed by meaning and named in the caption.
The specific reason, and it is the same trap that cost this family a figure during the first build: a
`SATURATION` Lenia field is *constant at 1*. Normalise per frame and it maps to the dark end of the
colour map and renders solid black — pixel-for-pixel identical to a field that died. A view is a worse
place for that bug than a figure, because a figure is regenerated deliberately and a view is regenerated
every time somebody looks at a value.

So the views are verified at the pixel, in `AlifeGallery`'s `inline-view` figure (fast tier), by decoding
the base64 PNG back out of the emitted HTML — the pattern `WfcSmokeTest` uses:

| claim | how it is checked | measured |
|---|---|---|
| one pixel per cell | panel dimensions against the grid's, and every pixel addressed by *grid* coordinates | 12×12 for a 12×12 grid |
| the caption's grayscale mapping | all live cells `#ffffff`, all dead `#000000` | 5 / 139, 0 wrong |
| a multi-state grid is not grayscale | distinct colour count, and the caption names `cyclicPalette` | 8 colours in an 8-state soup |
| `DEATH` ≠ `SATURATION` | centre pixel of each against the two ends of `inferno` | `#000004` vs `#fcffa4` |
| an unseeded `GrayScottState` renders empty | distinct colour count, and the bottom of `magma` | exactly 1 colour, `#000004` |
| …and the view is not simply always black | the same view of a seeded field | 101 distinct colours |

One honest limit, stated in the KDoc rather than papered over: an `IntGrid` does not carry its rule's
state count, so the view reads `maxState() + 1` from the data. A 14-state cyclic soup that has died back
to 9 distinct states reports 9. The caption therefore says "states **observed**".

## Animating one of these

Every system here is a time evolution, and the montage of frozen generations that the docs page's figures
end with is precisely the view that hides what they are about. `Box.animateEvolution` is the family's one
animation idiom: a state, a `step`, a `panels` renderer, and a **schedule** — `totalSteps` over `seconds`,
divided into `framesTarget` displayed frames. A `Frames` that is merely built never runs, so a box that
ends in a call to it must be **launched**, not run; the docs fences say `execution="launch"`.

The timing contract is explicit. Live playback uses monotonic time. During docs video capture, the recorder
relaunches the target after installing a runloop hook and supplies a virtual clock whose elapsed time is
exactly `capturedFrame / fps`. After each completed Field frame it waits for the browser to paint, captures
one JPEG, and only then permits the next Field frame. Slow painting therefore lengthens the build without
changing the ordered simulation states in the mp4. `duration × fps` is the exact captured-frame count, and
`fps` is both the virtual-clock rate and the encoded playback rate.

`animateEvolution` compares `done` against `progress(elapsed / seconds) · totalSteps`; under capture that
elapsed value comes from the frame index, while an interactive box retains normal real-time pacing. Every
call site also burns the step counter into the frame, so the final-state claim remains visible rather than
implicit.

**`ramp`, because a linear schedule is not neutral.** Reaction–diffusion and Lenia are log-time processes:
step 60 → 600 and step 600 → 6000 are about equally large *visible* changes. Measured on the recorded
clips as the consecutive-frame mean absolute luma difference summed per quarter, an even schedule put
**78.3 %** of Gray–Scott's whole change in the first quarter of the clip (Lenia: 86.3 %) and 0 % in the
last. `ramp` is the ratio between the last displayed frame's batch and the first, on the geometric schedule
`done(t) = totalSteps · (ramp^t − 1) / (ramp − 1)`, pinned to 0 at `t = 0` and `totalSteps` at `t = 1` for
every ramp — so no ramp can make a clip skip its seed or stop short, and `ramp = 1.0` is exactly the linear
schedule. At `ramp = 40` Gray–Scott's quarters read 11.0 / 42.8 / 44.4 / 1.8 % and half the change has
arrived at **47.8 %** of the clip; Lenia at `ramp = 25` reads 11.1 / 76.4 / 11.4 / 1.1 %. `perPass` is found
by scanning the schedule's own per-frame increments for the largest, bounding catch-up work during ordinary
interactive playback.

What a ramp **cannot** do is make a *burst* uniform. Gray–Scott's change is the fronts filling the domain,
roughly steps 400 to 1500: 18 % of a linear clip and 30 % of a `ramp = 40` one. A schedule decides how much
of the clip that window gets and nothing more. This is a refutation of the log-time model the ramp was
designed from, and pushing the ramp higher makes it worse rather than better, because a geometric map
compresses its own upper range. The schedule is a reparametrisation of *time* and nothing else — it
chooses which step each frame lands on and never changes what the simulation does between two steps
(`alife_animate.kt#{ t -> (ramp.pow(t) - 1.0) / (ramp - 1.0) }`).

**Do not measure pacing at the endpoints.** The obvious instrument — mean absolute difference between the
first, middle and last frames — *saturates* for anything that starts near black, because a labyrinth and an
empty field differ by about 42 however you got there. An intermediate cut of the Gray–Scott clip measured
42.40 / 9.61 at the endpoints while its consecutive-frame profile was still 15.5 / 73.8 / 10.7 / 0.0 %: the
endpoints called a badly-paced clip fixed. (The shipped clip does read 30.47 / 28.57, so the two agree in
the end — but the per-quarter profile is the instrument that moved first and moved further.)

The four prefix helpers each fix one specific animation failure rather than being general tidiness:
`Img.rowsRevealed` (a space-time diagram at generation *n*, at **full height**, so `montage` does not
rescale every frame differently), `rasterizeFLinesFramed` (framing taken from the finished curve, because
`rasterizeFLines` fits its raster to what it is handed and a growing prefix would rescale every frame),
`flinePrefix` (the turtle's path in the order the turtle walked it, so an L-system animates by *drawing*),
and `Aggregate.arrivalPrefixImg` (the colour ramp fixed to the full cluster's count, because
`arrivalOrderImg` normalises by its own and would re-map the newest particle to 1.0 every frame).

All four are the same principle in different coordinates, and it is the principle `alife_field.kt`'s range
policy states in colour: **a frame must never set its own scale.** The DLA clip's crop is the same rule in
geometry — taken once from the finished cluster, per axis rather than as a square around `maxRadius`
(a DLA cluster is anisotropic, and a square leaves a third of the panel empty forever).

## Running the verification

```bash
# the fast tier: 11 figures, ~6 s, every claim an exact identity or a closed-form comparison
python3 tools/run_field_tests.py --id stdlib.alife.gallery --port 952x --no-reap

# the slow tier: 7 figures, ~25 s, the statistical verdicts
python3 tools/run_field_tests.py --id stdlib.alife.gallery.slow --port 952x --no-reap

# both, plus every other smoke in the catalog
python3 tools/run_field_tests.py --port 952x --no-reap

# one figure while iterating (development only). Stage names are in AlifeGallery.STAGES;
# ALIFE_GALLERY_TIER=all is the default when the entrypoint is run without --tier.
ALIFE_GALLERY_ONLY=lenia,turing ALIFE_GALLERY_TIER=all \
  python3 tools/run_field_tests.py --id stdlib.alife.gallery.slow --port 952x

# render the figures somewhere that survives, and LOOK at them
ALIFE_GALLERY_DIR=/tmp/alife python3 tools/run_field_tests.py --id stdlib.alife.gallery --port 952x

# replay the loadable demo through the real engine (compile + run + assert no error output)
DEMO_TRANSCRIPT_ONLY=alife_worked_example AFIELD_DEMO_TRANSCRIPT_VERBOSE=alife_worked_example \
  python3 tools/run_field_tests.py --id examples.demo-transcript.exec --port 952x
```

`AlifeGallery` writes to a temp dir by default (the "tests: no committed writes" invariant) and to
`--out DIR` / a bare first argument / `$ALIFE_GALLERY_DIR` when told to. **Rendering the figures is not
verification — looking at them is.** Two rendering lies were caught only by looking: a saturated Lenia
field is constant at 1, so an auto-ranged colour map drew it *black* and indistinguishable from death
(the panels now use a fixed `0..1` range); and the mitosis filmstrip sampled every 300 steps showed five
identical frames of the aftermath rather than the division.

And one caveat about *how* to look, learned the hard way on the oracle figure: **decode the PNG and
sample its pixels**, do not judge a preview. A downscaled preview of the checkerboard panel showed an
obvious moiré and prompted a "fix"; the file itself had exactly two grey values, 0 and 255, in clean
10-pixel blocks. `montage` never upscales (`min(1.0, …)`), so an undersized panel is centred rather than
stretched and cannot alias. The moiré was in the viewer.

## Regenerating the docs

The public page's figures come from the docs capture pipeline (`diffstatic_runner` fences with
`capture="box"`), which does **not** re-derive captures from stdlib source on an incremental build — the
digest is keyed on a hand-list of runner files containing no stdlib code (see
`dev_docs/docs_capture_staleness.md`). So a green docs build is *not* evidence that the figures match
the code. To regenerate:

```bash
FIELD_DOCS_RUNNER_MODE=always uv run --group docs \
  python3 tools/build_zensical_docs.py --page alife_examples.md
```

Adding or editing the transcript also requires regenerating the committed starting-point bundle, or the
`AgentTranscriptMaterializer` drift guard fails the build:

```bash
python3 tools/field_backdoor.py run-jvm-main afield.examples.AgentTranscriptMaterializer \
  --arg "$PWD/public/docs/assets/agent_transcripts"
```

## Where this could go next

Stated as leads rather than promises, and roughly in order of value per unit of work:

- **GPU steppers.** Gray–Scott, Lenia and Physarum are all one ping-pong texture pass. The CPU versions
  here are reference implementations; a StackSL or Field 4 compute version would make them
  interactive at 512² and the CPU version becomes the oracle it is checked against.
- **Reaction–diffusion on a mesh.** `mesh_topology.kt` already has the adjacency; a Laplacian over
  triangle neighbourhoods would put Turing patterns on a surface, which is where the biology actually
  happens.
- **Multi-species Lenia / Flow-Lenia.** A vector-valued field with a kernel per channel pair. The tap
  machinery generalises directly.
- **A history/animation bridge.** `GrayScottState.filmstrip` and `IntGrid.history` already produce frame
  lists; wiring those to the mp4 encoder the RectSL gallery uses would make the whole family animatable
  in docs.
