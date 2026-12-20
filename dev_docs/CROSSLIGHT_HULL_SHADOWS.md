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

The explainer's projective warp (frustum → cube in X/W, Y/W, Z/W; sun becomes a point light; faces
rendered in warped space) is **not** built. Measured consequence, from the comparison capture: at a
30 m hull distance on a 60 m scene the hull is about even with a plain 2048 × 1024 map, slightly
softer near the camera, because the far face takes ~1/3 of the atlas and spreads it over ~30 m.
The next step is a per-face perspective projection from the warped apex; expect the
light-behind-camera inversion that PSM/TSM hit.

## Traps hit

- A unit cube scaled `(60, 1, 60)` through `bindFabricateMesh` rendered as a thin strip; the disk
  pulling mesh from `configureGroundedTorusScene` renders correctly. Not investigated.
- Editing `StandardRendererDocsHarness.kt` changes the digest of every fabricate docs fence, so an
  `incremental` docs build of `fabricate_renderer.md` recaptures the whole page. The four crosslight
  captures were made by calling the harness methods from a backdoor box instead
  (`launch`, not `run`: `run` ends the `start{}` job).
- Plane order in `CrosslightHull.planes` is top, left, bottom, right, far.
