val N = 1_000_000

// Before computeModuleHere, so the module records into this block.
val stats = fieldStatsHere(channels = 8)
// Blend each frame's percentiles into the earlier ones with a half-life of 20 seconds (1200
// frames at 60 a second), so the cutoff holds still while the vortices drift.
stats.sketchHalfLife = 20.0 * 60

// Memory each particle keeps from frame to frame, for the slots' latch, follow, age and rising:
// two registers a particle, 80 MiB.
stateHere(capacity = 1_000_000, registers = 2)

val particles = defaultBuffer { size = N.vec4s }.buffer
val speeds = defaultBuffer { size = N.vec4s }.buffer
val colors = defaultBuffer { size = N.vec4s }.buffer
particles.write {
    for (i in 0 until N) put(vec(Math.random() * 2 - 1, Math.random() * 2 - 1, 0.0, 0.0))
}

val module = computeModuleHere {}
val step = ComputeMesh()
module += "step" to step
renderer += "population particles" to module
step.particles = { particles }
step.speeds = { speeds }
step.colors = { colors }
step.frame = { renderer.frameCounter.toInt() }
step.count = { N }
step.x = (N + 63) / 64
step.y = 1
step.z = 1

// Publish the buffers to the draw box beneath this one.
prop<FrameBufferGroup>(particleBuffer) = particles
prop<FrameBufferGroup>(speedBuffer) = speeds
prop<FrameBufferGroup>(colorBuffer) = colors
prop<Int>(particleCount) = N

// Left: speed, spread evenly over the palette by its rank among all the speeds.
module.speed = "input z rank palette saturate"
// Right: the fastest tenth white, the rest dim. Try ".z>p50" or "input z zscore 0.3 * 0.5 + saturate",
// or, with the memory above, "0.08 white input z rank 0.9 0.8 latch select" (white from the 90th
// percentile until below the 80th) or "input .z>p90 1 0.05 follow" (lit when fast, fading as it slows).
module.color = "0.08 white input .z>p90 select"
