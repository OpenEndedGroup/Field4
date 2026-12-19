# Collider orientation: one convention for the Verlet colliders

The colliders in `src/jvmMain/kotlin/afield/simulation/physics/SimdVerletColliders.kt` share one
orientation, pinned by `src/jvmTest/kotlin/afield/simulation/physics/ColliderOrientationTest.kt`:

- `penetration(x, y, z, normal, pad)` is **positive inside the solid**, `<= 0` when clear.
- `normal` is **unit length and points out of the solid**, toward the legal side.
- `p + depth * normal` lies on the surface (one push, `penetration` there `<= 0`).
- `project` moves a still, frictionless particle by exactly that `depth * normal`.
- "Down" is **+y**, the way `SimdVerlet.step`'s `gravity` pulls. A collider that has a fixed solid
  side puts it there by default; only `StaircaseCollider` has one, and it is now configurable.

## Audit (2026-12-19)

| Collider | Solid / legal side | Outward normal | Degenerate fallback | Mismatch? | Action |
| --- | --- | --- | --- | --- | --- |
| `PlaneCollider` | legal on `+normal` side | the plane normal | none | no | test |
| `SphereCollider` (`inside` false/true) | ball / outside of ball | radial, flipped when `inside` | `+y * sign` at the centre (pushes "down") | arbitrary, consistent between scalar, vector and `penetration` | test; left alone |
| `CapsuleCollider` | as sphere, around a segment | radial from the segment | as sphere | as sphere | test; left alone |
| `BoxCollider` (`inside` true/false) | room / crate | inward wall normals / least-penetration face | none | no | test |
| `SdfCollider` | `sdf < margin` | normalised gradient | `+y` where the gradient vanishes | as sphere | test |
| `StaircaseCollider` | below each tread along **fixed +y**, flight fixed along +x | tread `-y`, riser `+x` | none | **yes**: solid side and run axis could not be changed, so a y-up scene or a flight along z had no stairs | `runAxis`/`runSign`/`solidAxis`/`solidSign`, defaults unchanged |

No sign errors were found: every `penetration` agrees with its `projectRange`, and every normal
points out of the solid. The one real mismatch was the staircase's hard-wired orientation. The
degenerate fallbacks (a particle exactly at a sphere's centre, a flat SDF gradient) all choose +y;
that is a direction into the default "down", which is arbitrary but harmless and consistent, so it
was not changed.

Numbers: colliders with an orientation test went from 0 to 6 (12 configurations), and 1 mismatch
was fixed.

## Re-oriented stairs

`StaircaseCollider(run, rise, runAxis = 0, runSign = 1f, solidAxis = 1, solidSign = 1f)`. The flight
descends along `runSign * runAxis`; the solid lies on the `solidSign * solidAxis` side of each
tread. For a y-up scene use `solidSign = -1f`; for a flight along z use `runAxis = 2`. `originX`,
`originY`, `drawFromX/ToX`, `stepAt` and `treadY` are measured in that local frame, and
`stepPeriod` drives the escalator along the re-oriented flight.
