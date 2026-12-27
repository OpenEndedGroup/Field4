import afield.geometry.kinematics.*

// Both bars on the page go all the way round, each sweeping over the other one's fixed pivot.
val machine = linkage {
    ground("O", 0, 0)
    ground("C", 50, 0)
    crank("A", about = "O", length = 110)
    joint("B", "A" to 100, "C" to 120)
}
val refused = try {
    machine.assemble(width = 14, thickness = 6)
    ""
} catch (e: LinkageUnbuildable) {
        e.message!!
    }
markdown("one board", refused)

val built = machine.assemble(width = 14, thickness = 6, frame = LinkageFrame.BOTH)
val start = AnimationClock.nowSeconds()
loop {
    val pose = machine.at(machine.angleAt((AnimationClock.nowSeconds() - start) / 6))
    three(name = "two boards", channel = "two boards", width = 640, height = 440) {
        for (p in built.pieces) {
            val glass = p.name == "front board"
            mesh(
                p.mesh,
                id = p.name,
                wireframe = false,
                style = ThreePartStyle.of(p.color),
                opacity = if (glass) 0.15 else 1.0,
                transform = p.at(pose),
            )
        }
        fitTo(vec(-130, -140, 0), vec(190, 140, 30))
        camera(yaw = 32.0, pitch = 24.0)
        studio(ground = false, grid = false)
    }
}
