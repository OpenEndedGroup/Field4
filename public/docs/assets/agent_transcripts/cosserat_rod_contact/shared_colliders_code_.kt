import afield.simulation.physics.*

// One list of colliders: a rail, a crate and the floor. The rod is kept out of them by the same
// read-only penetration query the implicit cloth's contact energy uses.
val rail = CapsuleCollider(-0.45f, 0.4f, -0.9f, -0.45f, 0.4f, 0.9f, radius = 0.08f)
val crate = BoxCollider(0.1f, 0f, -0.9f, 0.7f, 0.3f, 0.9f, inside = false)
val floor = PlaneCollider(0f, 1f, 0f, offset = 0f)
val world = [rail, crate, floor]

fun dropRod() = CosseratRod(
    length = 1.6,
    radius = 0.015,
    youngsModulus = 3e6,
    segments = 24,
    degree = 6,
    clamped = false,
    basePosition = vec(-1.0, 0.75, -0.5),
    baseDirection = vec(1, -0.12, 0),
).also {
    it.obstacles += world
    it.damping = 0.003
    it.h = 1.0 / 120 // this rod is long: at the default 1/240 s it cannot keep up with the clock
}

fun dropCloth(): Cloth {
    val sim = SimdVerlet(SimdVerlet.State3.empty())
    val c = sim.addCloth(
        width = 14,
        height = 14,
        spacing = 0.08f,
        position = { col, row -> vec(col * 0.08f - 1.0f, 0.9f, row * 0.08f - 0.05f) },
        pinned = { _, _ -> false },
    )
    c.useImplicit(*world.toTypedArray())
    return c
}

var rod = dropRod()
var cloth = dropCloth()
button("drop again") { down ->
    if (down) {
        rod = dropRod()
        cloth = dropCloth()
    }
}

// an oblique view: x to the right, y up, z receding up and to the right
fun sx(x: Double, z: Double) = x + 0.5 * z
fun sy(y: Double, z: Double) = y + 0.3 * z
fun seg(a: Vec3, b: Vec3, line: FLine) {
    line.moveTo(sx(a.x.toDouble(), a.z.toDouble()), sy(a.y.toDouble(), a.z.toDouble()))
    line.lineTo(sx(b.x.toDouble(), b.z.toDouble()), sy(b.y.toDouble(), b.z.toDouble()))
}

val scenery =
    FLine().also { g ->
        val corners = [vec(-1.4, 0, -1), vec(1, 0, -1), vec(1, 0, 1), vec(-1.4, 0, 1)]
        for (k in corners.indices) seg(corners[k], corners[(k + 1) % 4], g)
        g.color = vec(0.55, 0.55, 0.6, 1.0)
    }
val solids =
    FLine().also { g ->
        // the rail: its top and bottom lines and its two end circles
        for (dy in [-0.08, 0.08]) seg(vec(-0.45, 0.4 + dy, -0.9), vec(-0.45, 0.4 + dy, 0.9), g)
        fun rim(k: Int, z: Double) = vec(-0.45 + 0.08 * cos(2 * PI * k / 32), 0.4 + 0.08 * sin(2 * PI * k / 32), z)
        for (z in [-0.9, 0.9]) for (k in 0 until 32) seg(rim(k, z), rim(k + 1, z), g)
        // the crate's twelve edges
        for (y in [0.0, 0.3]) for (z in [-0.9, 0.9]) seg(vec(0.1, y, z), vec(0.7, y, z), g)
        for (x in [0.1, 0.7]) for (z in [-0.9, 0.9]) seg(vec(x, 0, z), vec(x, 0.3, z), g)
        for (x in [0.1, 0.7]) for (y in [0.0, 0.3]) seg(vec(x, y, -0.9), vec(x, y, 0.9), g)
        g.color = vec(1.0, 0.72, 0.28, 1.0)
        g.thickness = 1.5
    }

val clock = AnimationClock.nowSeconds()
var simulated = 0.0
var clothTime = 0.0
loop {
    val now = AnimationClock.nowSeconds() - clock
    var catchUp = 0
    while (simulated < now && catchUp++ < 4) {
        rod.step()
        simulated += rod.h
    }
    simulated = maxOf(simulated, now - 0.1)
    clothTime = maxOf(clothTime, simulated - 0.1) // after a pause, skip the missed time
    while (clothTime < simulated) {
        cloth.step(dt = 1f / 60f, damping = 1f, gravity = -9.8f, iterations = 12)
        clothTime += 1.0 / 60
    }

    val sheet = FLine()
    for (r in 0 until 14) for (c in 0 until 14) {
        if (c + 1 < 14) seg(cloth.position(c, r), cloth.position(c + 1, r), sheet)
        if (r + 1 < 14) seg(cloth.position(c, r), cloth.position(c, r + 1), sheet)
    }
    sheet.color = vec(0.35, 0.75, 1.0, 1.0)
    val strand = FLine()
    rod.centreline().zipWithNext().forEach { (a, b) -> seg(a, b, strand) }
    strand.color = vec(0.9, 0.3, 0.35, 1.0)
    strand.thickness = 4.0

    showPlane(
        [scenery, solids, sheet, strand],
        window = Rect(-1.55, -0.45, 2.85, 1.55),
        width = 720,
        height = 450,
        yUp = true,
        title = "a rod and a cloth on one collider list",
        caption =
            "t = ${simulated.f2} s · rod ${(rod.penetration() * 1000).f2} mm deep · cloth contact energy ${cloth.implicit!!.contactEnergy.f2}",
    )
}
