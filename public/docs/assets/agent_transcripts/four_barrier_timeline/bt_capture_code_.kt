import afield.graphics.vulkan.device.BarrierRecorder

// Record every pipeline barrier the next three frames issue, and the work between them.
// Nothing is recorded until this runs; the next box reads what it caught.
BarrierRecorder.capture(frames = 3)
println("recording 3 frames")
