# Rigid bodies in the plane: what dyn4j does with drawn lines

`Dyn4jScene.addLine` / `lines` (`src/jvmMain/kotlin/afield/simulation/physics/Dyn4jScene.kt`), tested by
`Dyn4jSceneTest`, shown on `public/docs/physics.md`. What was measured on 2026-12-22 with dyn4j 5.0.2:

- **Fast polygons pass through thin walls.** 40 bodies of radius 0.1 dropped 20 to 21.5 m at 1/60 s a step
  onto a bar 0.1 thick: 0 of 40 circles went through, 32 of 40 polygons did, whether they had 4 or 32
  sides, with raw dyn4j and no Field code. Onto a `Link`: 0 circles, 36 polygons. dyn4j's continuous check
  is on (`ContinuousDetectionMode.ALL`); its epsilons, iteration counts and `linearTolerance` made no
  difference, and neither did `isBullet`. The cause inside dyn4j was not found. So a line drawn as a circle becomes a
  true circle, and the docs step four times a frame at 1/240 s.
- **An open line is a chain of `Link`s with no thickness.** Letters resting on one can be pierced by it (the
  crossbar of a t). Draw a closed outline where that shows, as the bowl on the page does.
- **2 units a step is the speed limit** (`Settings.maximumTranslation`), so a world drawn in pixels falls in
  slow motion. Work in metres.
- **`world.gravity` wakes nothing.** `Dyn4jScene.step` compares it with the last step's and wakes every body.
- **Bayazit refuses a triangle**, so `DynShapeDef.Concave` passes one through as a polygon.

`DrawingPhysics` (a falling drawing, `dev_docs/NOTATION.md` 4b) is a `Dyn4jScene` too. Open strokes that move
are `addLine(thickness = ...)`; its ropes are the bridge's.
