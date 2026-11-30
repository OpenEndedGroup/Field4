# Hinged cells and the magic photo cube

Notes behind `src/jvmMain/kotlin/afield/geometry/kinematics/HingedCells.kt` and
`public/docs/hinged_cubes.md` (nightly 2026-11-30).

## Source

E. Akleman, *Representing and Animating Piano-Hinged Solids as Non-Manifold Cell Complexes: The
Magic Photo Cube*, arXiv:2611.33505 (CC BY 4.0). Built from the method in the paper; the
accompanying JavaScript simulator (licence unknown) was not read or used.

## What the paper gives, and what it does not

Given: cells labelled `xyz` at `(x−½, y−½, z−½)`; eight unit-edge hinges, two red, two green, four
blue, forming the cycle C8; route A `R(−90°) G(−180°) B(−180°)` with blue groups base
`{110,111,010,011}`, wings `{100,000}`, `{101,001}`; route B `B(−180°) R(−90°) G(+90°)` with red
groups `Z1/Z0` and green `X1 +90°, X0 −90°`; terminal relation a proper `−90°` turn about z.

Not given: which edge each hinge is on, the red/green groups of route A, the blue groups of route B,
the sign convention, `poses.json`.

## Reconstruction

A Python search (kept out of the tree; reproduce from this description): enumerate the six
Hamiltonian cycles of the 2×2×2 face-adjacency graph; for each cube pair put the hinge on one of
the four edges of their shared face; colour by the axis the pair crosses (z red, x green, y blue,
which the paper's `Z`/`X` groups imply, and which forces a cycle crossing y four times). Simulate
each stage as rotations about transported hinge lines, sample 20 steps, reject any hinge gap or any
interpenetration (27 interior sample points per cube), and keep layouts on which both routes reach
a 2×2×2 cube not rigidly equal to the start. Several layouts pass (mirror/relabel variants, some
with green hinges on inner edges); `MagicPhotoCube` uses one with every hinge on an outer edge.

Differences from the paper, unresolved:

- In this layout every stage is a half-turn *relative* fold. The paper prints `R(−90°)`; the
  paper's per-group angles may be world-frame turns of both groups, or its layout may differ.
- With the stationary groups chosen here the terminal relation is a half-turn,
  `[[0,0,−1],[0,−1,0],[−1,0,0]]`, not the paper's `−90°` about z. Which group is held still changes
  this rotation, not whether one exists.
- Route B's first (blue) stage is a chain of three half-turns from cells `{000,100}`.

## Relation to HingedPlates

`afield.simulation.physics.HingedPlates` has elastic hinges (Cosserat energy, LM relaxation) for
kirigami statics. `HingedCells` has ideal hinges and prescribed folds; no energy, no solver. A
kaleidocycle (tetrahedral cells, a closed loop with continuous 1-DOF motion) would need non-cubic
cells and a loop-closure solve; neither exists yet.
