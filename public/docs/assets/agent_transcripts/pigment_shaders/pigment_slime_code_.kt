// Launch this and then slime on paper. Three kinds of slime mould, each with a pigment of its own.
val slime = ShaderPhysarumSystem {
    name = "pigment-slime"
    width = 1800
    height = 1200
    agentCount = 900_000
    speciesCount = 3
    repulsion = 0.15f
    sensorDistance = 16f
    jitter = 0.1f
}
slime.trail.settings.halfLifeFrames = vec(14, 14, 14, 14)
slime.installInto(withPreview = false)
prop<HasImageView>(trails) = slime

controlGroup("slime") {
    slider("keep apart", -0.5, 1.0, step = 0.01, initialValue = 0.15) { slime.settings.repulsion = it.f }
    slider("look ahead", 2.0, 40.0, step = 0.5, initialValue = 16.0) { slime.settings.sensorDistance = it.f }
    button("scatter") { down -> if (down) slime.resetAgents(System.nanoTime()) }
}
