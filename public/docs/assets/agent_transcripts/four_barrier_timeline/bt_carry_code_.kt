import afield.graphics.vulkan.device.BarrierRecorder

// Hold each pass's closing transitions so the next pass's opening ones join them.
// Run again to flip it back. Then run timeline.
BarrierRecorder.carryPostRenderBarriers = !BarrierRecorder.carryPostRenderBarriers
BarrierRecorder.capture(frames = 3)
println("carry ${if (BarrierRecorder.carryPostRenderBarriers) "on" else "off"}, recording 3 frames")
// A batch asked to transition a subresource twice issues the first one early; this counts it.
println("split batches so far: ${BarrierRecorder.splitBatches}")
