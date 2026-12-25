var across = 0.32
var along = 1.1
var turn = 0.22
controlGroup("flow") {
    slider("across", -1.0, 1.0, step = 0.01, initialValue = across) { across = it }
    slider("along", -2.0, 2.0, step = 0.01, initialValue = along) { along = it }
    slider("turn", -1.0, 1.0, step = 0.01, initialValue = turn) { turn = it }
}

// 128 by 64 invocations, one per particle.
val count = 128 * 64
prop<Int>(nStrokes) = count
prop<FrameBufferGroup>(paths) = defaultBuffer { size = (count * 25).vec4s }.buffer

prop<FrameBufferGroup>(wind) = defaultBuffer { size = count.vec4s }.buffer
val flow = computeModuleHere {}
val stepper = ComputeMesh()
flow += "step" to stepper
flow += "publish" to computeBarrier(graphics = true)
renderer += "flow" to flow
var tick = 0
var phase = 2.3
stepper.paths = { paths }
stepper.wind = { wind }
stepper.tick = { tick++ }
stepper.across = { across.f }
stepper.along = { along.f }
stepper.phase = {
    phase = (phase + turn / 60 + 12) % 12
    phase.f
}
stepper.x = count / 64
stepper.y = 1
stepper.z = 1
