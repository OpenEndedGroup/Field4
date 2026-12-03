# BarrierRecorder: issued vs derived barriers

`afield.graphics.vulkan.device.BarrierRecorder` is an opt-in log of the `vkCmdPipelineBarrier2`
calls Field records, and of the work between them, so you can compare them with what a render graph
would generate. Method after Patrick Ahrens, "Practical, efficient render graphs" (Timberdoodle /
Daxa task graph), https://ipotrick.github.io/site/blogs/practical-efficient-rendergraphs/. No code
was copied from it.

## What is routed

- `image_layout_transition` (`afield/graphics/texture/Image.kt`): every RenderToTexture and
  RenderTarget transition.
- ComputeMesh's barrier helpers (`transferMemoryBarrier`, `computeMemoryBarrier`,
  `graphicsMemoryBarrier`, `hostReadBarrier`, `graphicsHostReadBarrier`).
- FrameBufferGroup's staged-upload barrier, and `CommandBuffer.flushDeferredGraphicsHostReadBarriers`.
- Work markers: ComputeMesh dispatches, RenderToTexture and RenderTarget rendering instances,
  FrameBufferGroup uploads. Frames are counted at the graphics `vkQueueSubmit2` in `Renderer`.

There are still about 45 direct `vkCmdPipelineBarrier` calls outside these paths (textures.kt's
VK10 calls, ray tracing, video, ImGui, physarum and others). They are not seen. A barrier that a
missing work marker leaves in a "work-free" gap makes the derived count too low, so add markers
before routing a new path.

## What "derived" means

Per command buffer, consecutive barrier calls with no work marker between them become one call, and
an entry identical to another in the same run, with no layout change, is dropped. Without
per-dispatch read/write sets this is an upper bound on the minimum. It does not reorder passes,
alias memory or split barriers.

## Numbers (2026-12-01, M-series Mac, KosmicKrisp, 3 frames per capture, 2 captures per condition)

| Scene | issued, unbatched | issued, batched | derived | entries | broad |
| --- | --- | --- | --- | --- | --- |
| `four_pass_chain.yaml` | 108 / 110 | 81 / 83 | 42 | 108–110 | 0 |
| `four_simulation_chain.yaml` | 330 / 330 | 303 / 305 | 153 | 330–332 | 0 |

Carried across passes (`carryPostRenderBarriers = true`, a second session): pass chain 42 / 44
against a floor of 42 (108 / 110 entries); simulation chain 155 / 155 against 153. A native
screenshot of the pass chain with carrying on is pixel-identical (max diff 0) to one with it off.
ms per frame in that session ran from 10.3 to 14.6 across all modes. gpu_state (ComputeMesh, 3 frames):
12 unbatched, 14 batched, 14 carried, derived 9. Its sites are ComputeMesh.hostReadBarrier
(1 per frame) and non-RTT image transitions, so RTT batching does not apply.

ms per frame (wall time between graphics submits during the capture window): pass chain 9.6 / 10.9
unbatched against 9.5 / 9.7 batched; simulation chain 11.1 / 12.8 against 12.1 / 12.5. That is noise,
and no GPU effect can be claimed. The first `gpu_state.yaml` run timed out because `macro run` uses the backdoor's
20 s default command timeout, and that transcript's launches take longer. `macro run s --timeout 240`
passes, with applied=11 and errors=0.

## Carry with validation on (2026-12-02, same machine, `AFIELD_VALIDATE=true`)

The first carried measurement compared pixels only. With the validation layer on, carrying raised
50 errors in 3 frames of `four_barrier_timeline` (VUID-vkCmdPipelineBarrier2-None-09553/09554,
-oldLayout-01181, VkImageMemoryBarrier2-oldLayout-01197, vkCmdBeginRendering-pRenderingInfo-09592),
while the picture stayed identical. The work marker that flushes a carried batch was recorded
after `vkCmdBeginRendering` in `RenderTarget` and `RenderToTexture`, so the held swapchain and depth
transitions went out inside the rendering instance. The marker now comes before the begin
(`OpenXRHmdTarget` gained one). After the fix:

| Scene | calls off / on | derived | validation errors off / on | max pixel diff | split batches |
| --- | --- | --- | --- | --- | --- |
| `four_barrier_timeline.yaml` | 83 / 44 | 42 | 0 / 0 | 0 | 0 |
| `four_simulation_chain.yaml` | 305 / 155 | 153 | 0 / 0 | 0 | 0 |

Pixels are full native-window screenshots (4112x2524) taken after each mode's capture. A batch
asked to transition a subresource it already holds now issues the earlier entries first
(`BarrierRecorder.splitBatches` counts it; 0 in both scenes), and a pass whose recording throws
abandons its open or carried batch.

Carry stays off by default. Two scenes is not the canonical lesson set, and the bug above is the
hazard the default guards against: any raw `vkCmd…` without a marker between passes (ray tracing,
video, ImGui, physarum and the other unrouted paths) would let a carried batch run late, and the
pixels did not show it. Flip it after a validation-on pass over `canonical_graphics/LESSONS.md`.

## Findings

1. RenderToTexture issued one barrier call per attachment, before and after each pass. It now
   batches each pass's transitions (`imageBarrierBatch` / `BarrierRecorder.batchImageBarriers`).
   Calls went from 110 to 83.
2. Carrying closes the rest (opt-in, `BarrierBatchState` pins the ordering: a command inside a
   scoped batch throws, and a carried batch is flushed by the next routed barrier, work marker, file save
   or `endRecording`; `BarrierBatchStateTest`).
3. Before carrying, the remaining 2x gap is pass N's post-render transition followed by pass N+1's pre-render
   transition, with nothing in between. Closing it needs pass-order knowledge (a graph) or deferring
   the post-render barrier into the next pass.
4. The captured frames contain no catch-all masks. The static `ALL_COMMANDS` sites (FrameBufferGroup
   upload, stage-agnostic helpers) were not hit by these scenes.
5. `computeBarrier(graphics = true)` issues two calls back to back (compute→compute, then
   compute→graphics). This is a batching candidate, not yet measured on a live scene.

## Traps

- `vkLayout()` maps layouts to `GENERAL` on this driver, so the timeline shows `1->1` for every
  transition. Do not read that as "no transition".
- `wait-native-renderer --frames N` does not wait N graphics submits. Read
  `BarrierRecorder.framesSinceCapture` instead.
- Arm and read in separate box runs. Blocking a box while waiting for frames stalls the renderer
  that the box is waiting on.
