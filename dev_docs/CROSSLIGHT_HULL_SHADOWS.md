# Crosslight Hull shadows: status and traps (2026-12-21)

Third directional shadow mode in Fabricate (`StandardRenderer.Config(crosslightShadows = true)`,
`FabricateCrosslightShadows`, geometry in `CrosslightHull`, test `CrosslightHullTest`). Public page:
`public/docs/fabricate_renderer.md#crosslight-hull-shadows`.

## What is built

- Hull: pyramid, apex `crosslightKnee` behind the eye, base = camera far rectangle at
  `crosslightDistance`. Conservative for any knee (proof in the class KDoc; tested on 8000 samples).
- Exit faces `h·D > 0` (2–3 typical), each rendered with a world-space orthographic projection along
  the light onto its plane; strip-packed full height into a 2048 × 1024 atlas, widths by aspect.
- Lookup: argmin exit time over exit faces; outside the hull is lit. Normal offset ~1.5 texels plus
  `crosslightBias` (world units).
- `scene.crosslight = false` draws the plain light matrix into the same atlas, live.
- `debugView` 1 = face tint, 2 = atlas inset (drawn by the lighting pass from the real atlas).

## What is not

The full-hull projective warp of the explainer (frustum → cube in X/W, Y/W, Z/W; sun becomes a point light; faces
rendered in warped space) is not built; a per-side-face projective remap of apex distance (`crosslightWarp`) is, and
measured 3 m ahead of a level camera it gives a 2 cm texel against 8 cm even and the plain map's
3 × 6 cm (the comparison capture shows it). Round-1 consequence, before that remap, from the comparison capture: at a
30 m hull distance on a 60 m scene the hull is about even with a plain 2048 × 1024 map, slightly
softer near the camera, because the far face takes ~1/3 of the atlas and spreads it over ~30 m.
The next step is a per-face perspective projection from the warped apex; expect the
light-behind-camera inversion that PSM/TSM hit.

## Traps hit

- The "cube floor" bug: `StandardShapes.cube` wraps `par_shapes_create_cube`, whose eight shared
  corners span 0 to 1 on each axis, not -0.5 to 0.5. Scaled `(60, 1, 60)` it covered one quadrant
  from the origin outward, seen from the camera as a strip; the round-1 pillars, scaled `(0.6, h,
  0.6)` about their centre, floated `h/2` above the floor; and `par_shapes_compute_normals` over
  shared corners shaded every face as a gradient. `cube` now takes `centered` and `flat` (both
  default off, since `registerCube` callers and the checkerboard scene were authored against the
  corner origin), and the field's pillars use the harness's `registerBlockNode` with both on. The
  floor stays the disk, which was never wrong.
- Editing `StandardRendererDocsHarness.kt` changes the digest of every fabricate docs fence, so an
  `incremental` docs build of `fabricate_renderer.md` recaptures the whole page. The four crosslight
  captures were first made by calling the harness from a backdoor box; on 12-22 they were all
  recaptured by the docs runner (`FIELD_DOCS_RUNNER_MODE=always --page fabricate_renderer.md`,
  about 11 minutes for the page's 21 fences).
- Plane order in `CrosslightHull.planes` is top, left, bottom, right, far.
