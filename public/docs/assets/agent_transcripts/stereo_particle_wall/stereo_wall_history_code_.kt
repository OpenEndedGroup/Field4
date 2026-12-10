/*
History: each particle's last `historyLength` positions, in a ring of its own, on both cards. One
compute shader (this box's `compute` property), dispatched twice: on card A from its own particles,
and on card B from the copy it was sent, which builds the same rings without sending 256 MB more
across the link each frame. The step comes from the particles' header, so card B's rings are at the
step its particles are at.
*/
prop<FrameBufferGroup>(historyA)
prop<FrameBufferGroup>(historyB)

val n = particleCount
val bytes = 16L + n.toLong() * historyLength * 16
historyA =
    buffer {
        size = bytes
        storage()
        addressable()
        zeroInitialized()
    }.toBuffer(cardA)
historyB =
    buffer {
        size = bytes
        storage()
        addressable()
        zeroInitialized()
    }.toBuffer(cardB)

val onA = computeModuleHere(parameters(cardA) {})
val onB = computeModuleHere(parameters(cardB) {})

val a = ComputeMesh(cardA, onA)
a.particles = { particles.a }
a.history = { historyA }

val b = ComputeMesh(cardB, onB)
b.particles = { particles.b }
b.history = { historyB }

for (m in [a, b]) {
    m.count = { n }
    m.len = { historyLength }
    m.every = { historyEvery }
    m.x = (n + 255) / 256
    m.y = 1
    m.z = 1
}
onA += "rings" to a
onB += "rings" to b
cardA += "history" to onA
cardB += "history" to onB
