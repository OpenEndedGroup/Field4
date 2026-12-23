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
| 1 | 0.33 | 0.005 | 0.002 | 0.03 | 0.13 | 0.03 |
| 10 | 0.008 | 0.001 | 0.000 | 0.11 | 0.17 | 0.20 |
| 30 | 0.014 | 0.002 | 0.000 | 0.12 | 0.07 | 0.01 |
| 100 | 3.5 | 0.04 | 0.000 | 0.06 | 0.05 | 0.01 |
| 300 | 6.5 | 0.43 | 0.18 | 0.07 | 0.02 | 0.04 |
| 1000 | 13 | 1.6 | 0.32 | 0.10 | 0.01 | 0.01 |
| 3000 | 22 | 28 | 0.35 | 0.00 | 0.02 | 0.01 |

So a contact is good to about 100 and a knot was never the problem. Why heavy contacts gain energy was not
established. dyn4j corrects overlap by moving positions, which stretches springs without costing velocity,
and that is the first thing to look at.

A rope laid out shorter than its rest length starts compressed and springs open: in one early run that threw a
light box 3 m higher than it fell from. Lay a slack rope out along a curve of the right length.

**Momentum.** One particle against one free ball, mass 0.1 to 10, restitution 0 and 1: total momentum within
4e-5 of 3.

## What it costs

CPU time per step on a loaded M-series machine, a cloth held at both sides with a ball on it, 16 iterations:

| cloth | nothing nominated | every node | every node, `bullet = false` |
| --- | --- | --- | --- |
| 16 × 8 | 0.22 ms | 0.43 ms | 0.39 ms |
| 32 × 14 | 0.78 ms | 1.88 ms | 1.50 ms |
| 40 × 24 | 1.86 ms | 4.25 ms | 3.46 ms |

About 2 to 2.5 µs a nominated node. The constraint solve is most of the rest, and `iterations = 1` with the
stiffness multiplied up is the same cloth for less. The demos do that.

## What is not here

- **3D.** `JoltPhysicsWorld` could be joined the same way: a sphere body per node, Jolt's step inside
  `coupledStep`. The solver is 3D already. But `JoltPhysicsWorld` wraps no constraints and has two object
  layers, so knots and "nodes of one fabric pass through each other" both need new wrapping first. It is a
  piece of work of its own, not an extension of this file.
- **One collider set for both.** A `ColliderSet` acts on particles only. Nominated nodes already collide with
  the scene's static bodies, so for them the scene is the shared world.
- **Implicit cloth.** `Cloth.useImplicit` is ignored by the bridge's step.
