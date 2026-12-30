// Launch this and then ink sheet, or slime and then slime sheet. Two baths of moving water, one ink in each.
fun bath(named: String, configure: ShaderSmokeSettings.() -> Unit) = ShaderSmokeSystem {
    name = named
    width = 450
    height = 300
    emitterRadius = 13f
    emitterDensity = 0.12f
    densityDecay = 0.0015f
    emitterVelocity = 2f
    buoyancy = 0.03f
    vorticity = 0.35f
    configure()
}.also { it.installInto(withPreview = false) }

// How much ink there is, in the red channel. The first rises and the second falls.
prop<HasImageView>(rising) = bath("pigment-rising") {
    emitterX = 0.42f
}
prop<HasImageView>(falling) = bath("pigment-falling") {
    emitterX = 0.58f
    emitterY = 0.92f
    emitterVelocity = -2f
    buoyancy = -0.03f
    weight = -0.002f
    emitterSwaySpeed = 0.0085f
}
