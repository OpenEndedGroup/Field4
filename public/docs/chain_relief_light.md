# Shaded relief, checked by a path tracer

The shaded relief on the [engraved atlas](engraved_atlas.md#light-and-shadow) page gets its cast
shadows and its ambient occlusion from two quick approximations that only look at the height grid.
For the shadows, `Relief` walks from every sample toward the sun and records the steepest skyline it
passes. For the occlusion, it measures the skyline in 16 directions out to a fixed radius. Both are
estimates of light transport. Field already has an exact version of that in its GPU path tracer,
so let's light the same terrain both ways and compare them sample by sample.

Three parts of Field are involved. `afield.geometry.terrain` builds the heightmap and the relief.
`Heightmap.reliefBlock` turns that heightmap into a triangle mesh. `afield.graphics.scene.fabricated`
traces that mesh. The link between them is `reliefLightIntegrator`, which swaps the tracer's
integrator for a visibility probe. That probe casts one ray straight down onto each grid sample,
so pixel (i, j) of the traced image *is* sample (i, j) of the map and nothing has to be
reprojected. From the point it hits, it sends a shadow ray to a random point of the same sun disc,
and a ray in a random direction of the sky.

## The two lights side by side

The terrain is a zoom-12 tile of the mountains round Monte Cinto, about 28 m a sample, at three
times its true steepness, with a 2° sun 25° up in the north-west. The box builds the relief, then
the mesh, then a tracer with one pixel per sample, and traces 1024 rays per sample:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_relief_light/compare.png" capture="box" open-outputs="true" wait-output=true wait-output-kind="all" wait-output-contains="relief light check done" timeout="600" padding="14" embed=true hidden=true name="chain-relief-light-compare" alt="Six grey panels of the same Corsican mountains: the relief's cast shadows, the traced sun visibility, their difference map, the relief's ambient occlusion, the traced sky visibility, and their difference map" macro-file="../../dev_docs/agents/transcripts/relief_light_crosscheck.yaml" capture-box="rl_trace"}
// Built and launched from dev_docs/agents/transcripts/relief_light_crosscheck.yaml.
```

The core of it is three calls. The probe goes in as the tracer's integrator, and after enough
samples the readback becomes two grids the size of the map:

```diffstatic {data-lang=kotlin}
reliefTracer.reloadIntegrator(
    reliefLightIntegrator(reliefTracer.integratorSource(), relief, top = added.boundsMax.y + 10.0),
)
// ... after the samples are in:
val traced = relief.tracedLight(reliefTracer.readLinear())
val shadow = compareLight(relief.shadows, traced.sun, w, h, margin = 2, hit = traced.hit)
```

The top row is `relief.shadows`, the traced sun, and where they differ. The bottom row is
`relief.ambientOcclusion`, the traced sky, and where those differ. In the difference maps, red means
the relief is brighter than the trace and blue means it is darker. The shadow map goes to full
colour at a difference of 0.5, the sky map at 0.2.

The shadows agree. Over the 317,871 samples more than two in from the edge, the march and the
tracer put 99.6% of them on the same side of half-lit, and their mean difference is 0.005. What is
left is a thread of red and blue along every shadow edge, one sample wide.

The sky does not agree as well. The relief is brighter than the trace almost everywhere, by 0.037
on average and by much more on the big south-east-facing slopes, and only 70% of samples are
within 0.05. The red follows the large mountains rather than the small valleys, which suggests
something far away that the relief does not see. The sweep below shows that this is the case.

## Sweeping the sun and the sky

A second box under the same tracer swaps in a new probe for each sun and keeps the mesh. It also
recomputes the occlusion with more directions and longer radii against the last trace:

```diffstatic_runner {data-lang=kotlin screenshot="assets/chain_relief_light/sweep.png" capture="box" open-outputs="true" wait-output=true wait-output-kind="all" wait-output-contains="relief sweep done" timeout="900" padding="14" embed=true hidden=true name="chain-relief-light-sweep" alt="Two tables: shadow agreement for five suns of different altitude and width, and sky agreement for four ambient-occlusion settings" macro-file="../../dev_docs/agents/transcripts/relief_light_crosscheck.yaml" capture-box="rl_sweep"}
// Built and launched from dev_docs/agents/transcripts/relief_light_crosscheck.yaml.
```

The shadow table barely moves. Mean differences stay between 0.004 and 0.009 for every sun, and
agreement stays above 99.4%. A wider sun costs a little: 0.0044 for a point sun, 0.0085 for an 8°
one.

The sky table explains the red. With the default `aoRadius = 30` the relief is 0.089 too bright,
and at 80, the value the atlas uses, it is 0.037 too bright. At 400 grid units, which reaches across
the tile, the bias drops to 0.001 and 99.8% of samples are within 0.05. Going from 16 directions to
64 improves the mean difference only from 0.0063 to 0.0049. So the occlusion is accurate. It just
stops looking for the horizon too soon.

## Where they disagree, and why

- **The skyline radius.** This is almost all of the sky disagreement. A sample in a valley under a
  ridge 100 samples away does not see that ridge when the radius is 80, so it gets sky that the
  trace knows is blocked. On a hillshade that reads as softer valleys, which may be what you want,
  but if you want the occlusion to be physical, set `aoRadius` to the size of the relief.
- **The number of directions.** 16 directions are enough here. The closed-form test below finds
  them within 0.004 of the exact skyline on a ridge, and 64 directions change the traced comparison
  by about 0.001.
- **The sun's size.** `Relief` softens a shadow by how far the skyline cuts up the sun's vertical
  diameter, so the penumbra is linear in the skyline angle. The tracer sees how much of the sun's
  *area* is in view, which is a slightly different curve. That is why an 8° sun agrees a little
  worse than a 2° one, and why both agree a little worse than a point.
- **The march step.** The march looks one sample away first, then two, then three, and blends the
  heights in between. The mesh is flat triangles between the same samples. Both of those miss or
  smooth detail finer than a sample, and this is where the one-sample threads along the shadow
  edges come from. They also give the steady +0.003 bias: the relief is a little brighter than
  the trace.
- **zScale.** Both sides use the same `zScale`: `reliefBlock` builds the mesh with
  `relief.style.zScale`, and the sun's altitude means the same thing in both. Pass a different
  number to the mesh and the shadows lengthen or shorten by exactly that factor. There is no
  hidden rescaling to disagree about.
- **The edge of the tile.** The march stops at the edge of the map, and nothing beyond the mesh
  blocks a ray, so both of them see open sky past the edge. The comparison leaves out the outer two
  samples anyway, because the mesh's walls start there.

None of this is a bug in `Relief`. The one result worth acting on is that the default radius of 30
is short for mountains at this resolution.

## Checked without a GPU

`ReliefLightCheckTest` runs the same comparison on terrain whose answer is known without any grid.
It casts a cone's shadow through the continuous cone, and for three suns 99.6% to 99.8% of samples
agree with the march (the test requires 98%). It also integrates a long ridge's skyline in closed
form. The 16-direction occlusion comes within 0.0042 of it and the 64-direction one within 0.0025
(the test allows 0.02 and 0.01). The traced comparison
above needs a renderer, so it lives in the transcript instead.

## Where to go next

- [The engraved atlas](engraved_atlas.md#light-and-shadow): the relief itself, in colour and in 3D.
- [A polytope, cut open and traced](chain_polytope_render.md): the same path tracer rendering a
  mesh normally, with materials.
- [Chains across subsystems](chains.md): the other routes that join one part of Field to another.
- Replay it yourself: [`relief_light_crosscheck`](agent_transcripts.md) in the transcript index.
