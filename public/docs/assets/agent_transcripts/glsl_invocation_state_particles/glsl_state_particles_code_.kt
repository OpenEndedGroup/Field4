val N = 500_000

// Before computeModuleHere: the two names the shader keeps, smoothed and glow, take one
// register each, 40 bytes a particle a register, 38 MiB.
stateHere(capacity = 500_000, registers = 2)

val particles = defaultBuffer { size = N.vec4s }.buffer
val speeds = defaultBuffer { size = N.vec4s }.buffer
val colors = defaultBuffer { size = N.vec4s }.buffer
particles.write {
    for (i in 0 until N) put(vec(Math.random() * 2 - 1, Math.random() * 2 - 1, 0.0, 0.0))
}

val module = computeModuleHere {}
val step = ComputeMesh()
module += "step" to step
renderer += "glsl state particles" to module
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
