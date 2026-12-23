import afield.simulation.physics.*

val radius = 0.55
var mass = 30.0

class Net {
    val sim = SimdVerlet(SimdVerlet.State3.empty())
    val scene = Dyn4jScene()
    // Less than the usual 0.1, so that a light ball still bounces.
    val bridge = SimdVerletDyn4jBridge(sim, scene).apply { stretchDamping = 0.03f }

    // A sheet seen face on, nailed down both sides. Every node of it is solid.
    val sheet = sim.addCloth(
        width = 27,
        height = 12,
        spacing = 0.25f,
        stiffness = 1920f,
        mass = 0.1f,
        curvatureStrength = 0f,
        position = { col, row -> vec(-3.25 + col * 0.25, row * 0.25, 0) },
        pinned = { col, _ -> col == 0 || col == 26 },
    )
    var ball: DynBodyHandle? = null

    init {
        bridge.nominate(sheet)
        sheet.enableTearing(threshold = 0.2f)
    }

    fun drop(mass: Double) {
        ball?.let { scene.removeBody(it) }
        ball = scene.addBody(
            DynBodyDef(
                DynBodyKind.DYNAMIC,
                DynShapeDef.Circle(radius),
                x = 0.3,
                y = -2.2,
                density = mass / (PI * radius * radius),
                linearDamping = 0.5,
                angularDamping = 0.5,
            ),
        )
    }

    fun lines(): List<FLine> {
        val now = scene.getBodyState(ball!!)!!
        val round =
            FLine().circle(0, 0, radius).moveTo(0, 0).lineTo(radius, 0) * Quat().rotateZ(now.angleRad.f) + now.position
        round.color = vec(1.0, 0.6, 0.25, 1.0)
        round.thickness = 3.0
        return sim.debugLines(points = false) + round
    }
}

var net = Net()
var frame = 0
var shown = 0.0
val clock = AnimationClock.nowSeconds()

controlGroup("second ball") {
    slider("mass", min = 1.0, max = 50.0, step = 1.0, initialValue = mass) { mass = it }
}

loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (shown < now && catchUp++ < 4) {
        // A ball of mass 2 first, then the heavy one, then a new sheet.
        when (frame++ % 420) {
            0 -> {
                net = Net()
                net.drop(2.0)
            }
            180 -> net.drop(mass)
        }
        repeat(4) { net.bridge.step(dt = 1f / 240f, damping = 0.995f, gravity = 9.8f, iterations = 1) }
        shown += 1.0 / 60
    }
    shown = maxOf(shown, now - 0.1)

    showPlane(net.lines(), window = Rect(-3.6, -3.0, 7.2, 7.2), width = 640, height = 640)
}
