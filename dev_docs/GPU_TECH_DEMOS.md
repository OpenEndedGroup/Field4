# GPU tech demos: lesson pattern and traps

Notes behind `public/docs/gpu_tech_demos.md` and its transcripts
(`dev_docs/agents/transcripts/gpu_demo_{fur,hatching,car_paint,shading_steps}.yaml`).

## The pattern

Each demo is one box beneath `agent_graphics_context`, built like canonical lesson
"2. hello keyboard camera" with the slider pattern of `holder_dither_gpu`:

- `moduleHere()` + one `Mesh`, `renderer += name to module`.
- `Camera()`; `m.p = camera.p`, `m.m = camera.m`; `var kc by keyCamera(camera = camera)`.
- Every control is a `slider(...)` writing a box `var`, and a push constant reads it each frame:
  `m.fins = { fins.toFloat() }`. A `vec4` push constant takes a lambda returning
  `Vec4(x.f, y.f, z.f, 1f)`. `Double` is not widened to `Float`, so use `.f`.
- Geometry is generated in `m.set(vertexCount, triangleCount) { pos.add(...); tri.add(a, b, c) }`.
  Every vertex attribute the shader declares needs a value for every vertex.
- A count slider does not rebuild the mesh. Build the maximum up front, tag each vertex
  (`shell`, `which`), and have the vertex shader send unwanted vertices to `vec4(2, 2, 2, 1)`,
  outside the clip volume.
- To compare two states in one capture, give a slider a "split" value that picks the stage by
  object-space x (car paint, fur fins) or by a per-copy attribute (shading steps). Then one docs
  fence and one transcript is enough, with no second capture state.

## Traps

- **sRGB swapchain.** The fragment output is linear, so 0.12 grey prints as about 0.38. Ink, pen
  and albedo colours need to be much darker than they look on paper (pen `0.015`).
- **Lighting the half you can see.** The camera looks down on the torus, so a light from above
  leaves every visible face in the lightest tone. Light from the side to use the whole tone range.
- **Debug with false colour.** Writing `normal * 0.5 + 0.5`, or `(tone / 6, lit, param)`, as the
  colour shows straight away whether the inputs are right. It found the hatching's lighting
  problem in one run.
- **`fwidth` for pixel-constant widths.** Divide the distance by `fwidth` of the same coordinate
  to get strokes or dots of constant screen width (the TAM strokes, the shading-steps points).
- **Port races.** Several worktrees run the backdoor at once. A scratch run without `--port` can
  find its port taken by another checkout and stop. Pin a free port (`--port 9557`) in loops.
- **K2 "receiver's member wins" warning.** `moduleHere` generates `val Mesh.pos` and the other
  vertex-input accessors as top-level extensions, and `ShadowedSnippetNameChecker` counted those
  as names the box declares. So `m.set { pos.add(...) }` warned on every graphics box. The
  checker now ignores extension declarations, and
  `kotlin.shadowed-snippet-name.smoke` tests that.

## Parked: Box of Smoke

Not landed. The parked attempt is one box advecting velocity and density in a
`PingPongRenderToTexture` (`R16G16B16A16_SFLOAT`, 512²) with a full-screen fragment pass, plus a
child box that draws the density. Its mechanics work:

- The float target keeps signed velocity.
- It reads the target with a manual bilinear `texelFetch`, a guard against nearest-pixel
  sampling, which would stall sub-pixel advection. Whether the ping-pong views really sample
  nearest-pixel was not checked, and switching to the manual read did not change the stagnation.
- The draw pass must flip y (`uv.y = 0.5 - pos.y * 0.5`) to match the target's pixel rows.

The picture never looked like smoke. Without a pressure projection it settles into a fixed,
smooth plume whose height barely moves with buoyancy, drag or fade. A real version needs the
Jacobi pressure solve, probably as a compute pass.
