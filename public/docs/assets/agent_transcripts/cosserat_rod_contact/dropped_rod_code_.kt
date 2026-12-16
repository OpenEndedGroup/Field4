import afield.simulation.physics.*

var stiffness = 2e6
var friction = 0.5
var height = 0.45

fun drop() = CosseratRod(
    length = 0.6,
    radius = 0.01,
    youngsModulus = stiffness,
    segments = 24,
    degree = 4,
    clamped = false,
    basePosition = vec(-0.25, height, 0),
    baseDirection = vec(1, -0.25, 0),
).also {
    it.obstacles += CosseratRod.Obstacle.ground()
    it.obstacles += CosseratRod.Obstacle.ball(0.1, 0.12, 0, 0.12)
    it.friction = friction
    it.damping = 0.002
}
var rod = drop()

controlGroup("rod") {
    slider("Young's modulus (MPa)", min = 0.5, max = 20.0, step = 0.5, initialValue = stiffness / 1e6) {
        stiffness = it * 1e6
        rod = drop()
    }
    slider("friction", min = 0.0, max = 1.5, step = 0.05, initialValue = friction) {
        friction = it
        rod = drop()
    }
    slider("drop height (m)", min = 0.3, max = 0.65, step = 0.05, initialValue = height) {
        height = it
        rod = drop()
    }
    button("drop again") { down -> if (down) rod = drop() }
}

val ground = FLine().moveTo(-0.6, 0.0).lineTo(0.6, 0.0)
val ball = FLine().circle(0.1, 0.12, 0.12).also { it.color = vec(0.74, 0.82, 0.94, 0.8) }
val clock = AnimationClock.nowSeconds()
var simulated = 0.0
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (simulated < now && catchUp++ < 8) {
        rod.step()
        simulated += rod.h
    }
    simulated = maxOf(simulated, now - 0.1)
    showPlane(
        listOf(ground, ball) + rod.lines().onEach { it.thickness = 4.0 },
        window = Rect(-0.6, -0.05, 1.2, 0.75),
        width = 600,
        height = 375,
        yUp = true,
        title = "a rod dropped onto a ball",
        caption =
            "kinetic energy ${(rod.kineticEnergy() * 1000).f2} mJ · deepest sphere ${(rod.penetration() * 1000).f2} mm",
    )
}
