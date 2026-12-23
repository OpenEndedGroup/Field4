import afield.simulation.physics.*

class Swing {
    val sim = SimdVerlet(SimdVerlet.State3.empty())
    val scene = Dyn4jScene()
    val bridge = SimdVerletDyn4jBridge(sim, scene)

    val plank = FLine().rect(-2, -0.12, 4, 0.24)
    val swing = scene.addBody(
        DynBodyDef(
            DynBodyKind.DYNAMIC,
            DynShapeDef.Box(4.0, 0.24),
            y = 1.12,
            density = 4.0,
            linearDamping = 0.3,
            angularDamping = 0.3,
        ),
    )

    // Two ropes nailed up above. The last node of each is at the plank's top edge, and is tied there.
    val ropes =
        [-1.8, 1.8].map { x ->
            sim.addStrand(
                count = 21,
                spacing = 0.2f,
                stiffness = 11520f,
                mass = 0.1f,
                position = { n -> vec(x, -3 + n * 0.2, 0) },
                pinned = { it == 0 },
            )
        }
    val knots = ropes.map { rope ->
        bridge.nominate(rope) // so that crates cannot slip out past a rope
        bridge.attach(rope[20], swing)
    }

    init {
        // A rope breaks where it is stretched by more than this.
        sim.addTearing(threshold = 0.2f)
    }

    val crates = ArrayList<Pair<DynBodyHandle, FLine>>()

    fun drop() {
        val size = 0.5 + 0.06 * crates.size
        val line = FLine().rect(-size / 2, -size / 2, size, size)
        line.color = okhsl(crates.size * 40.0, 0.8, 0.7, 1.0)
        line.thickness = 2.5
        val x = [-0.7, 0.7, 0.0][crates.size % 3]
        crates +=
            scene.addBody(
                DynBodyDef(DynBodyKind.DYNAMIC, DynShapeDef.Box(size, size), x = x, y = -2.2, density = 6.0),
            ) to line
    }

    fun lines(): List<FLine> {
        val bodies =
            (crates + (swing to plank)).map { (body, line) ->
                val now = scene.getBodyState(body)!!
                line * Quat().rotateZ(now.angleRad.f) + now.position
            }
        // The simulation's own constraints, so that a break shows.
        return bodies + sim.debugLines(points = false, edgeColor = vec(1.0, 0.55, 0.2, 1.0), thickness = 3.0)
    }
}

var world = Swing()
var frame = 0
var shown = 0.0
var brokenAt = 0
val clock = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (shown < now && catchUp++ < 4) {
        // A crate every second, each heavier than the last, until something gives. Then start again.
        if (world.sim.liveEdgeCount() == 40) {
            if (frame % 60 == 40) world.drop()
            brokenAt = frame
        } else if (frame > brokenAt + 180) {
            world = Swing()
        }
        repeat(8) { world.bridge.step(dt = 1f / 480f, damping = 0.999f, gravity = 9.8f, iterations = 1) }
        frame++
        shown += 1.0 / 60
    }
    shown = maxOf(shown, now - 0.1)

    val (left, right) = world.knots.map { it.tension }
    showPlane(
        world.lines(),
        window = Rect(-3.4, -3.3, 6.8, 6.8),
        width = 640,
        height = 640,
        caption = "left knot carries ${left.f0} · right knot carries ${right.f0}",
    )
}
