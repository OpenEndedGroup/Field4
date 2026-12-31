# SolidSL faces: names, meshes and mates

How `SolidFaces`, `SolidFaceMesh` and `SolidMates` work, what was measured, and what went wrong on the way. The
reader's page is `public/docs/solid_notation.md`, sections `#every-face-has-a-name` and `#parts-that-fit-together`.

The idea of reading a face off the child that wins at each boolean, and of joining parts by constraints between faces,
is from [TorchCAD](https://arxiv.org/abs/2612.37246). Only part of that paper was read, none of its code was used, and
nothing here is a reproduction of its results.

## A name

A name is a leaf's address in the scheme `numericSlots()` already uses, and a side: `Difference/1/Translate/Cylinder#wall`.
It depends on the tree and not on any number in it, so it survives a slider and does not survive adding a sibling in front.
`faces[piece, "wall"]` finds the address from the sub-expression.

Union takes the lower child, intersection the higher, difference the higher after negating what is cut away. The margin
is the least gap on the path from the root to the leaf, so it is zero on an edge.

Inside a blend the point belongs to both leaves, in proportion to each one's part of the gradient. The margin there is
`min(lead's margin, trailing margin + gap, width of the blend)`. A first version used the gap alone, which is zero where
the two names swap in the middle of the blend, and a shader inking edges by margin drew a black ring there.
The same mistake had a second home: just before the
rounded corner of an extruded polygon begins, the next edge round is no distance away. There the margin is now at least
the width of the rounding.

A cone that flares and is then grown a lot has a rounded rim that wraps past the middle of its height, so the end is
chosen by where a point falls along the wall and not by the sign of z.

`SolidSLFacesTest` draws random solids and bisects for points on their surfaces. Over 1,969 solids and 15,603 points off
blends, the leaf that was named, taken out of the tree on its own, is within 1e-7 of zero there. Putting the runner-up in
its place was tried 2,978 times and never fitted. The shader's answers and Kotlin's agree at 31,397 points; 35 more were
on a tie. Walls of a twisted or tapered sweep are not tried against that sweep's own ends, because the test has no way to
take such a wall out alone.

## Sharp edges when marching

`marchFaces` marches, puts every vertex on the surface, and snaps vertices onto edges (two faces' fields zero) and
corners (three). A snap that would turn a triangle over is refused. On its own that leaves nicks. So afterwards each
mesh edge whose ends share no face is flipped, if both opposite vertices are on the edge between the faces, or else cut
where it crosses; and a triangle whose sides lie on three faces gets the corner in its middle.

A new triangle is accepted by comparing its normal with the gradient of the face it lies in. Comparing with the triangle
it replaces is not enough, because that one is the nick.

How far the worst triangle's middle is from the surface, in cells, for `cuboid(4, 2, 0.8) - cylinder(2, 0.5)` at 20 random
tilts:

| cells | snapping only | with flips, cuts and corners |
| --- | --- | --- |
| 24 | 0.07 to 0.31 | 0.06 to 0.10 |
| 40 | 0.04 to 0.33 | 0.04 to 0.07 |

All 40 meshes were watertight. What is left is the facets of the round hole. A mesh went from 9 ms to
21 ms at 24 cells and from 20 ms to 35 ms at 40.

## Mates

A mate is a few equations between two face frames. Levenberg-Marquardt solves them for the free parts' places, with a
weak hold on where everything was (weight 1e-3) and a weaker pull than any mate (0.1 over the size), then again with
only the mates. When faces point exactly the wrong way the gradient is zero, so an unmet solve is tried again from up to
16 knocked starts.

On the five-part lamp in `solidsl_faces.yaml`, over 40 pulled poses, the joints measured on the solved solids' exact
meshes were within 5e-8 of touching, and a solve took about 22 ms. An earlier reading of -0.013 was the measuring mesh
being coarse and not the solver.

Mates do not stop collisions. `keepApart` does, slowly. The direction each deepest point would go is a poor guide out of
an overlap: following those flung one part 502 units. It now walks 26 straight ways out for the worst pair, keeps the
six shortest, and settles each with the points that still touch as equations.

| coins that all collide | time |
| --- | --- |
| 2 | 0.6 s |
| 3 | 4.7 s |
| 5 | 56 s |

## Other traps

- A shell has no exact form, so a mesh of one is marched. The lamp's shade is one cone cut from another for that reason.
- The three.js viewer sorted opaque surfaces and lines together, so a line on a face could be drawn under it. Opaque
  surfaces now have `renderOrder = -1`. This is in every `three` scene, not only these.
- Shaft and hole on one axis are free to slide. A pin needs a second mate to stay in its hole.
