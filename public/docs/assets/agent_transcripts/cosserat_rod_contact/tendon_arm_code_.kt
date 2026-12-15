import afield.simulation.physics.*

// A rod clamped upright, a cable threaded 8 mm to each side of its centreline.
val arm = CosseratRod(
    length = 0.4,
    radius = 0.01,
    youngsModulus = 1e7,
    segments = 20,
    degree = 4,
    baseDirection = vec(0, 1, 0),
)
val left = arm.addTendon(offsetY = 0.008)
val right = arm.addTendon(offsetY = -0.008)
arm.tendonStiffness = 1e6
arm.damping = 0.01

var pull = 0.02
controlGroup("arm") {
    slider("cable pull (cm)", min = 0.0, max = 3.5, step = 0.1, initialValue = pull * 100) { pull = it / 100 }
}

val ground = FLine().moveTo(-0.4, 0.0).lineTo(0.4, 0.0)
val clock = AnimationClock.nowSeconds()
var simulated = 0.0
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (simulated < now && catchUp++ < 8) {
        val s = sin(simulated * 1.6)
        left.targetLength = arm.length - pull * maxOf(0.0, s)
        right.targetLength = arm.length - pull * maxOf(0.0, -s)
        arm.step()
        simulated += arm.h
    }
    simulated = maxOf(simulated, now - 0.1)
    val cables = listOf(left.line(), right.line()).onEach { it.color = vec(1.0, 0.55, 0.2, 1.0) }
    showPlane(
        listOf(ground) + arm.lines().onEach { it.thickness = 4.0 } + arm.sectionTicks() + cables,
        window = Rect(-0.4, -0.05, 0.8, 0.55),
        width = 600,
        height = 412,
        yUp = true,
        title = "an arm driven by two cables",
        caption =
            "left ${(left.length() * 100).f2} of ${(left.targetLength * 100).f2} cm · right ${(right.length() * 100).f2} of ${(right.targetLength * 100).f2} cm",
    )
}
