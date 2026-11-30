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

## Reconstruction (resolved 2026-11-30, second pass)

First pass: a search over rings and shared edges found the hinge layout, but the routes used one
moving group per stage with half-turns, giving a half-turn terminal relation — not the paper's.

Second pass, from the paper's figures (`figures/initial.png`, `red_stage*.png`, `blue_stage*.png`
in the arXiv source; `y` is up in them): the hinges in the starting-cube figure sit exactly where
the search put them (red along the top at `y=1, z=0`; green down the front and back at `x=0`; blue
along both sides at `x=±1, y=0`). The paper's angles are per-group angles: red, and route B's
green, turn *both* groups a quarter turn in opposite senses (book leaves), so they end half a turn
apart; route B's blue stage folds the two top pairs down onto the bottom layer (its figure shows the
flat slab below the reference grid). With those groups and the paper's signs (hinge directions
chosen accordingly), `rigidMatch` gives the paper's Eq. 24 quarter turn `[[0,1,0],[-1,0,0],[0,0,1]]`,
route A closes above the start and route B below, as the paper's figures show. `HingedCellsTest`
asserts all three. A Python enumeration over the remaining free choices (which half moves in route
A's green, hinge sign conventions) found the paper's rotation and its inverse, 512 combinations each;
the "above/below" placement picks the one used.

## Relation to HingedPlates

`afield.simulation.physics.HingedPlates` has elastic hinges (Cosserat energy, LM relaxation) for
kirigami statics. `HingedCells` has ideal hinges and prescribed folds; no energy, no solver. `Kaleidocycle` (six tetrahedra) uses `polyhedron` cells; its closure is the curve
`trace(R(θ)R(φ)) = 0` for alternating joint angles. Regular tetrahedra (hinge length √2·spacing)
close but collide; the default hinge length = spacing turns fully.
