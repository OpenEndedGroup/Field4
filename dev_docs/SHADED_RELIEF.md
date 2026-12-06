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
