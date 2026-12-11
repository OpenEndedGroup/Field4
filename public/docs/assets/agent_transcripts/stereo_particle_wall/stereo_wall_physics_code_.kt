/*
Physics, on card A: damped Verlet through a 3D noise field, a ring of particles around the viewer,
written in place into `particles.a`. The shader is this box's `compute` property; edit it and reload
(`alt-r`).

Each run starts over from step 1, which seeds the particles. The step is written into the particles'
header, so it crosses to card B with them.
*/
val physics = computeModuleHere(parameters(cardA) {})
val m = ComputeMesh(cardA, physics)
physics += "step" to m
// The history pass reads what this one wrote.
physics += "written" to computeBarrier()
cardA += "physics" to physics

val n = particleCount
val first = cardA.frameCounter
m.particles = { particles.a }
m.count = { n }
m.step = { (cardA.frameCounter - first + 1).toInt() }
m.dt = { 1f / 60f }
m.damping = { 0.985f }
m.noiseScale = { 0.9f }
m.strength = { 6f }
m.respawn = { respawn }
m.ringRadius = { ringRadius }
m.ringWidth = { ringRadius * 0.4f }
// The ring as high as the eye sees at its radius (tan of half the view is pi / aspect), a little less.
m.ringHeight = { ringRadius * PI.toFloat() * eyeHeight / eyeWidth * 0.8f }
m.x = (n + 255) / 256
m.y = 1
m.z = 1
