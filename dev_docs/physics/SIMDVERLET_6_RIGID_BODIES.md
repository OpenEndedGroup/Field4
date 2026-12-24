# SimdVerlet: rigid bodies — ropes and cloth that push back

`SimdVerletDyn4jBridge` joins a `SimdVerlet` to a `Dyn4jScene`. The user page is
`public/docs/physics.md` ("Ropes and cloth that push back"); the tests are `SimdVerletDyn4jBridgeTest`.
This is the reasoning, and what was measured on 2026-12-23 with dyn4j 5.0.2.

## One frame, not two

The bridge used to run its own copy of the particle frame, because it decided per particle whether
gravity applied. The copy solved only `DirectedConstraints3`, so anything `Cloth` or `Strand` built came
apart: a sheet and a rope reached 51 times a rest length in two seconds. It also skipped `bulkForces`,
`positionProjections` and `constraintEdits`.

Now `SimdVerlet.step` has one internal hook, `coupledStep`, between integration and the projections, and
the bridge takes its dyn4j step there. With no bridge the hook is null, and with a bridge and nothing
nominated the output is bit-identical to `step`.

- **Before the projections, not after.** Under a heavy load a node's position straight after integration is
  far from where the contact will leave it. Bending, colliders and tearing should see the corrected one.
- **Gravity goes in once, on the particle side.** Stand-in bodies have `gravityScale = 0`. `step` adds
  gravity as a force; the bridge adds the other `(mass - 1) * gravity`, so everything falls together.
- **Stand-ins have no inertia.** A free circle would roll, and a rope of rollers has no friction.
- **A knot is a dyn4j joint, not a spring.** The end node becomes part of the body, so the stiffest spring
  still has a light node on its other end and the solver's ceiling does not depend on the body's mass.
- **Removal.** `State3.renumberings` reports each compaction, so nominations and knots follow their particle.
  `State3.removeAt` does not report, and never did fix constraints either.

## How heavy a load

Stiffness is `K = stiffness * iterations`. A rope of 11 nodes diverges between `K = 0.95` and
`1.05 * mass / dt²`. A cloth's ceiling is lower: from the page's own divergence figure it is between 0.44 and
0.67. Everything below is at half the rope's ceiling, node mass 0.1, spacing 0.2, particle damping off.

**Hanging at rest.** Tension over weight, averaged over a second, is within 0.5% of 1 at mass ratios 1, 10,
100 and 1000, `dt = 1/480`. The last segment's stretch is within 2% of `T / K`. dyn4j's `linearDamping`
scales each step's gravity as well as the velocity, so a crate with damping 3 reads 0.6% light.

**Energy.** A 0.6 box lands from 1 m on a 21-node rope ("catch"), or swings on the end of an 11-node one
("swing"). The figure is the largest rise of the total energy above its start over five seconds, in metres of
fall. A perfect solver gives 0. The swing's figure is mostly the integrator's own ripple: it comes and goes, and the
energy at the end is within 0.2 m of the start in every run.

| body / node | catch 1/60 | catch 1/240 | catch 1/480 | swing 1/60 | swing 1/240 | swing 1/480 |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | 0.02 | 0.005 | 0.002 | 0.03 | 0.13 | 0.03 |
| 10 | 0.000 | 0.001 | 0.000 | 0.11 | 0.17 | 0.20 |
| 30 | 0.000 | 0.000 | 0.000 | 0.12 | 0.07 | 0.01 |
| 100 | 0.000 | 0.000 | 0.000 | 0.06 | 0.05 | 0.01 |
| 300 | 1.6 | 0.000 | 0.000 | 0.07 | 0.02 | 0.04 |
| 1000 | 0.07 | 0.56 | 0.000 | 0.10 | 0.01 | 0.01 |
| 3000 | 0.05 | 19 | 0.000 | 0.00 | 0.02 | 0.01 |

At the ratios where a catch gains energy the rope is no longer a rope: static stretch is several times its
length. The box fell through or was far below the frame in those runs, so read them as "broken", not as a scale.

**`bullet = true` on the nodes is what makes heavy contacts gain energy.** It was the default for
nominations. The same catches with it on rose by 3.5 m at ratio 100 and `1/60`, 0.43 m at 300 and `1/240`, and
0.18 m at 300 and `1/480`, all of them zero above. More velocity iterations and a smaller position
correction changed nothing. dyn4j's continuous check moves two bodies back to their time of impact and leaves
their velocities alone, which on a loaded spring is free energy. So `nominate(strand)` and `nominate(cloth)`
turn it off. The check against static bodies is always on, and the rope's circles are `spacing` thick, so at
`1/240` a thing has to move at over 240 spacings a second to miss it.

A rope laid out shorter than its rest length starts compressed and springs open: in one early run that threw a
light box 3 m higher than it fell from. Lay a slack rope out along a curve of the right length.

**Momentum.** One particle against one free ball, mass 0.1 to 10, restitution 0 and 1: total momentum within
4e-5 of 3.

A ball of mass 1000 keeps it too (2.99999 to 3.00001), but can then stop. It leaves a bouncing particle at
0.006 m/s, and dyn4j puts a body that has been that slow for half a second, touching nothing awake, to sleep: velocity
0, momentum gone. That is dyn4j's rest rule, not the contact. Set `isAtRestDetectionEnabled = false` on
`scene.bodyOf(handle)` where so slow a drift matters.

### `keepLength`: a rope that does not stretch

`bridge.keepLength(rope)` puts one dyn4j distance joint, upper limit only, between the bodies the rope's two ends
are tied to. Slack, it does nothing and the strand has its own shape; taut, the joint carries the load. How long
a 1 m rope of 11 nodes gets, node mass 0.02:

| load / node | strand, 1/240 | strand, 1/480 | with `keepLength`, 1/240 |
| --- | --- | --- | --- |
| 10 | 1.08 | 1.02 | 1.00 |
| 50 | 1.29 | 1.07 | 1.00 |
| 200 | 2.19 | 1.27 | 1.00 |
| 1000 | 7.13 | 2.47 | 1.00 |

It limits the straight distance between the ends, so a rope over a peg is still held only by its strand on the way
round. What `keepLength` returns has its own `tension`, separate from the knots'; `DrawingPhysics.tension` adds the two
as vectors.

## Damping along the constraints

The first version of the demos had only `damping`, the air drag, at 0.998 or 0.999 a step. The fabric in
them bounced and quivered for so long that it seemed to be gaining energy. Whether it was, and why it did not settle, was
measured on the demos' own scenes, as total energy less what each new body brings.

**Nothing was adding energy.** Averaged over 0.1 s the energy of those demos never rose. Step by step it did, by up to
2.8 J (hammock), 0.24 J (plank) and 5.8 J (sheet), and fell back on the next step: the ripple of node modes close to the
stability limit. It shrank three- to fivefold at half the step, and neither dyn4j's position correction nor its
warm starting was the cause. With all damping off and nothing touching, a plank on its ropes keeps its energy to
0.002 J over 20 s, a hammock to 1 J and a sheet to 1.3 J in 404.

**Nothing was taking the ringing out.** A crate of 5 on the plank was still moving after 5 s, with the tension swinging
by about 40% of the weight or more. `SimdVerlet.stretchDamping` is what was missing: a dashpot along each constraint, in
proportion to its stiffness, solved implicitly by `StretchDamper`. `Slinky.internalDamping` is the same idea,
explicit and for its own layout. Two things that do not work, both of which add hundreds of joules:

- *Taking a knotted node for a light one.* The solve stops it, the joint drags it on. `Carrier` gives it the body's mass
  and spin instead. A node tied by a link, or by two knots, is left undamped.
- *Damping the velocities before adding the springs.* The stability limit falls from `k dt²/m < 4` towards 2, and a sheet
  stretched both ways is past that. The solve has to include the frame's forces, and for a node under a crate also the last
  frame's contact push, or a loaded rope at rest would feel damping.

| | before | after |
| --- | --- | --- |
| hammock, largest one-step rise | 2.8 J | 0.002 J |
| plank | 0.24 J | 0.000 J |
| sheet, torn | 5.8 J | 0.007 J |
| crate of 5 on the plank, time to rest (under 0.1 m/s) | over 5 s | 0.9 s |
| its tension, 1.5 to 2 s after landing | ±77% of the weight | under 0.5% |
| rms node speed 3 s after the last drop, hammock | 0.8 m/s | 0.1 m/s |
| rms node speed 3 s after the light ball is let go, sheet | 1.3 m/s | 0.2 m/s |

"Before" and "after" are the demos as they were and as they are, so the after column also has their other changes: a little
more air drag, damping on the crates and balls, crates set down on the plank and not dropped from 3 m. The two plank
rows on settling are the same scene with `stretchDamping` alone changed, 0 against 0.1.

The solve adds roughly 0.3 to 0.8 ms to the 0.3 ms step of the 27 × 12 sheet, on a loaded machine.

The energy and swing tables above were measured without it.

## What it costs

CPU time per step on a loaded M-series machine, a cloth held at both sides with a ball on it, 16 iterations:

| cloth | nothing nominated | every node, `bullet = true` | every node |
| --- | --- | --- | --- |
| 16 × 8 | 0.22 ms | 0.43 ms | 0.39 ms |
| 32 × 14 | 0.78 ms | 1.88 ms | 1.50 ms |
| 40 × 24 | 1.86 ms | 4.25 ms | 3.46 ms |

The last column is what `nominate(cloth)` does: about 1.5 µs a node. The constraint solve is most of the rest, and `iterations = 1` with the
stiffness multiplied up is the same cloth for less. The demos do that.

## What is not here

- **3D.** `JoltPhysicsWorld` could be joined the same way: a sphere body per node, Jolt's step inside
  `coupledStep`. The solver is 3D already. But `JoltPhysicsWorld` wraps no constraints and has two object
  layers, so knots and "nodes of one fabric pass through each other" both need new wrapping first. It is a
  piece of work of its own, not an extension of this file.
- **One collider set for both.** A `ColliderSet` acts on particles only. Nominated nodes already collide with
  the scene's static bodies, so for them the scene is the shared world.
- **Implicit cloth.** `Cloth.useImplicit` is ignored by the bridge's step.
