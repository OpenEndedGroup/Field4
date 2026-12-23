import afield.simulation.physics.*

val sim = SimdVerlet(SimdVerlet.State3.empty())
val scene = Dyn4jScene()
val bridge = SimdVerletDyn4jBridge(sim, scene)

// A rope hung between two nails, with some slack in it. Things land on every node of it. It is laid out
// along an arc with its nodes a spacing apart, so that it starts neither stretched nor squashed.
val hammock = sim.addStrand(
    count = 41,
    spacing = 0.2f,
    stiffness = 2880f,
    mass = 0.1f,
    position = { n -> vec(4.5 * sin((n - 20) * 0.0444), 4.5 * cos((n - 20) * 0.0444) - 2.84, 0) },
    pinned = { it == 0 || it == 40 },
)
bridge.nominate(hammock)

// Crates and balls, each drawn about the origin, and the handle of the body it is.
val dropped = ArrayList<Pair<DynBodyHandle, FLine>>()

fun drop(x: Double, size: Double) {
    val round = dropped.size % 2 == 1
    val shape = if (round) DynShapeDef.Circle(size / 2) else DynShapeDef.Box(size, size)
    val line =
        if (round) FLine().circle(0, 0, size / 2).moveTo(0, 0).lineTo(size / 2, 0)
        else FLine().rect(-size / 2, -size / 2, size, size)
    line.color = okhsl(dropped.size * 67.0, 0.8, 0.7, 1.0)
    line.thickness = 2.5
    dropped +=
        scene.addBody(
            DynBodyDef(
                DynBodyKind.DYNAMIC,
                shape,
                x = x,
                y = -4.5,
                density = 2.0,
                linearDamping = 1.0,
                angularDamping = 1.0,
            ),
        ) to line
}
controlGroup("hammock") {
    button("drop another") { down -> if (down) drop(random() * 3 - 1.5, 0.5 + random() * 0.6) }
}

var frame = 0
var shown = 0.0
val clock = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (shown < now && catchUp++ < 4) {
        if (frame % 50 == 0 && dropped.size < 9) drop(1.6 * sin(frame * 0.7), 0.6 + 0.5 * abs(sin(frame * 1.3)))
        repeat(4) { bridge.step(dt = 1f / 240f, damping = 0.995f, gravity = 9.8f, iterations = 1) }
        frame++
        shown += 1.0 / 60
    }
    shown = maxOf(shown, now - 0.1)

    val bodies = dropped.map { (body, line) ->
        val now = scene.getBodyState(body)!!
        line * Quat().rotateZ(now.angleRad.f) + now.position
    }
    val rope = hammock.lines().onEach {
        it.color = vec(1.0, 0.55, 0.2, 1.0)
        it.thickness = 3.0
    }
    showPlane(bodies + rope, window = Rect(-4.2, -3.4, 8.4, 6.4), width = 720, height = 549)
}
