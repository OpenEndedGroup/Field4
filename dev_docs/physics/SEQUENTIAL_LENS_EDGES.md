# SequentialLens: element edges and relative illumination

Found 2026-12-04 (backlog N1203-2). `LensPrescription.relativeIllumination` for the f=4 Cooke triplet
rose above 1 past its 20° design field: 1.12 at 26°, 1.59 at 28°.

## Cause

`intersect` solves for a surface hit by Newton from the vertex plane and never checks that the hit
lies ahead of the ray. With no rims (`semiDiameter` infinite), `pupilArea`'s lattice rays far up the
front element meet it above its edge, where its two faces have crossed; the back face is then found
*behind* the front one, the ray runs a negative glass path, refracts, and passes the stop. The beam
area doubled. Distortion (the `h·dh/dθ` factor) and the lattice box were checked and are not involved.

## Fix

`launch(..., edges = true)` stops a ray whose hit on a non-stop surface is not ahead of the last
non-stop hit. The stop plane is exempt: in the triplet a ray crosses the stop plane after face 3, a
concave face that bulges in front of its vertex. Only `pupilArea` (so RI) uses it.

Pinned by `SequentialLensTest.relativeIlluminationStaysBelowOnePastTheDesignField`.

## What is real

Up to 24° nothing changed. The bare triplet's RI above cos⁴ (0.90 against 0.78 at 20°) is the
entrance pupil growing off axis (pupil aberration of the positive front element): the beam it passes
is 8% larger than on axis at 20°, 17% at 24°.

## Not done

`trace`, `spot`, `vignetting` and `rmsSpotRadius` still let rays through crossed faces. Turning the
check on there makes the aspheres-off phone lens (`withAsphereStrength(0.0)`) lose every 28° ray and 37%
of the 15° ones to its own element edges, which changes the "Aspheres" figure in
`explainer_cameras.md`: a separate, docs-led change.
