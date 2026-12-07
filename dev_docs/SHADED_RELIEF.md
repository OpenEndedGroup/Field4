# Shaded relief (`afield.geometry.terrain.Relief`)

Rayshader-style light for `Heightmap`, after Tyler Morgan-Wall's "Rayshader 1.0: Exit the Matrix"
(tylermw.com). Public page: `public/docs/engraved_atlas.md`, from "Light and shadow" on. Tests:
`src/jvmTest/kotlin/afield/geometry/terrain/ReliefTest.kt`. Demo: `dev_docs/agents/transcripts/shaded_relief.yaml`.

## Design
- Extends the existing terrain package. `Heightmap` gains an optional `geo: MapExtent` (Web
  Mercator origin and step plus metres per height unit). `terrarium` sets it, and every transform
  (`cropped`, `resized`, `normalized`, `smoothed`, `floored`, `withSeaLevel`, erosion) carries it along.
  `normalized()` rescales `metresPerUnit`, so `trueZScale()` stays correct.
- `Relief(map, style)` has three lazy passes: Lambert, cast shadows (a horizon march toward the sun.
  A soft edge comes from comparing the horizon with the sun's disc, and the march stops early once
  the map's top can't beat the skyline), and AO (horizon angles in N directions out to `aoRadius`,
  `1 - sin`). `withSun` keeps the AO.
- `image(layer, pixelsPerSample, lines)` composes the passes. FLines are drawn through `outputTo` on a Skia
  raster surface, which is Field's own line renderer, not Java2D.

## Measurements (2026-12-06, Apple silicon laptop, inside a box, JIT warm, 3 runs)
Corsica at 270 x 565, zScale = trueZScale(2.0) = 15.0, sun 315/25:
- lambert 0-1 ms (20 ms cold)
- shadows 43-45 ms (76 ms cold)
- AO, 16 directions x 30: 719-778 ms (893 ms cold)

Slider redraw (withSun + SHADED image) at 200 wide and 2 px/sample: 18 ms (29 ms first).

Projection check: Monte Cinto (8.946E, 42.379N) projects to (108.2, 219.0). The map's highest
sample is at (108, 219).

## 3D block (`shaded_relief_3d` transcript)
- `Heightmap.reliefBlock(zScale, base, step)` wraps `reliefMesh` (mesh_generate.kt), which is watertight. The block is centred, +y is up and north is toward -z.
- The fragment shader derives uv from world xz and recognises walls by |x| = W/2 or |z| = D/2, and the floor by y = -base. The texture is a `StreamingTexture` over `RasterImage.rgba()`, re-uploaded from `loop {}` after a sun slider moves.
- Trap: `Camera`'s default zNear is 0.001. At a viewing distance of about 500 units the sea z-fights the floor (brown stripes on the sea), so the box sets zNear = 10 and zFar = 4000.
- Trap: `Mesh` push constants take lambdas (`m.size = { v }`), not values.

## Not done
- No GPU compute version of the shadow pass.
- The relief_block.png docs capture is not taken yet. The docs runner refused because the machine was on battery (72%), and the gate wants AC or 80%.
- A colour coast shows grid steps at more than 1 px/sample, because the shading is bilinear
  across sea level.

## Resolution audit (2026-12-06, after Marc's review "too low res")
Where the resolution was lost in the first version:
1. **Data.** Zoom 8 terrarium is 453 m a pixel at 42°N, so Corsica is about 200x422 px (2 tiles).
2. **Inherited chain.** `cropped(8,0,210,440).resized(270).smoothed(1..2)` came from the engraving examples. The resize stretches 210 to 270 columns (x1.29, no new information) and the 3x3 box blur doubles the effective footprint to about 900 m.
3. **Drawing.** `image()` coloured whole samples and blended the finished colours. Land vs sea was decided per sample, so the coast was a staircase at any pixelsPerSample.

Fixes:
- `Heightmap.terrariumArea(zoom, w, s, e, n)` fetches and crops any box, and `croppedTo` crops by lon/lat. The island is now zoom 11 (57 m, 98 tiles, 1601x3381); close-ups use zoom 12 (28 m).
- No resize or blur in the relief chain.
- `image()` is now per pixel. The light passes are interpolated bilinearly, colour comes from the interpolated height, and the coast is antialiased by signed distance (height above the sea / slope, in pixels). `perCell = true` keeps the old drawing for the before/after figure.
- All passes run row-parallel (IntStream).

Data traps:
- Terrarium stores the sea as exactly 0 m at zoom 11+, so a sea level of 0 drew the whole sea half-land. The pages use `withSeaLevel(0.5)`.
- Zoom 10 has a smooth positive shelf extending past the true coast (a source-blending artefact). A threshold does not remove it (tried 3 m and 8 m); zoom 12 is clean.

Times, warm, on 10 cores in a box, with machine load varying:
- Zoom 10 whole island (802x1691): lambert 2 ms, shadows 194 ms, AO 1.6 s, image 11-71 ms, new sun ~1.1 s.
- Zoom 11 is 4x the samples. The 3D box's first light pass hit the 30 s runloop watchdog at load 82 on 10 cores, so the box sets watchdog = 180 and relights on a thread.
- The 2D sun slider works on a zoom 11 window of the north-west instead of the whole island.

## Checked against the path tracer (2026-12-07)

`ReliefLightCheck.kt` swaps the GPU path tracer's integrator (`reliefLightIntegrator`) for a
visibility probe: one ray straight down per grid sample on the `reliefBlock` mesh (so pixel = sample,
no camera), then a shadow ray to a uniform point of the same sun disc and uniform-solid-angle and
cosine sky rays. `tracedLight` / `compareLight` / `lightDifferenceImage` score it. Page:
`public/docs/chain_relief_light.md`; transcript `relief_light_crosscheck`; CPU test
`ReliefLightCheckTest` (continuous cone shadow, closed-form ridge skyline).

Measured on a zoom-12 Monte Cinto tile, 583 x 553, `trueZScale(3.0)`, 1024 rays a sample:

- Shadows: 99.6% same side of 0.5, mean |Δ| 0.005, bias +0.003, for suns 10°–45° and 0°–8° wide
  (8° worst, 0.0085: `Relief`'s penumbra is linear in skyline angle, the trace is disc *area*).
  The residue is one-sample threads at shadow edges (march from t = 1, bilinear vs triangles).
- Ambient occlusion: the bias is the radius cutoff, not the 16 directions. aoRadius 30 (the
  default): +0.089; 80 (the atlas): +0.037; 400: +0.001, 99.8% within 0.05. 64 directions only
  move 0.0063 to 0.0049. Candidate follow-up: a larger default `aoRadius`, or one scaled to the map.
- `1 − sin(horizon)` averaged over azimuth is exactly the uniform-solid-angle sky fraction, so the
  traced `sky` channel is the like-for-like quantity; `cosineSky` is the diffuse one, for reference.
- Gotchas for box code: the boxes must be `launch`ed (a `frames {}` loop never runs under `run`);
  inside `frames {}` a top-level `val h` lost to another `h` in scope (type mismatch), so the sweep
  names its sizes `cols`/`rowsOfMap`; a box reading a sibling's `prop<>` must be its child.
