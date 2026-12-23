import afield.simulation.physics.*

val scene = Dyn4jScene(gravityY = 9.8)

// The tray: a floor and two leaning walls, in one line.
val ground =
    FLine()
        .moveTo(-7, -1)
        .lineTo(-6, 5)
        .lineTo(6, 5)
        .lineTo(7, -1)
        .lineTo(8, -1)
        .lineTo(8, 6)
        .lineTo(-8, 6)
        .lineTo(-8, -1)
        .close()
ground.color = vec(0.35, 0.37, 0.42, 1.0)
ground.filled = true
scene.addLine(ground, DynBodyKind.STATIC)

// Three of the four shapes, drawn about the origin. The fourth is a circle.
val star =
    FLine()
        .also { f ->
            for (k in 0 until 10) {
                val r = if (k % 2 == 0) 0.9 else 0.4
                f += vec(r * sin(k * PI / 5), -r * cos(k * PI / 5))
            }
        }
        .close()
val hook =
    FLine()
        .moveTo(-0.8, -0.8)
        .lineTo(0.8, -0.8)
        .lineTo(0.8, -0.4)
        .lineTo(-0.4, -0.4)
        .lineTo(-0.4, 0.4)
        .lineTo(0.8, 0.4)
        .lineTo(0.8, 0.8)
        .lineTo(-0.8, 0.8)
        .close()
val plank = FLine().rect(-1.2, -0.2, 2.4, 0.4)

for (k in 0 until 28) {
    val line = [star, hook, plank, FLine().circle(0, 0, 0.55)][k % 4] + vec(-4.5 + (k * 2.9) % 9, -2.0 - k * 1.1)
    line.color = okhsl(k * 47.0, 0.8, 0.65, 1.0)
    line.filled = true
    scene.addLine(line)
}

loop {
    repeat(4) { scene.step(1.0 / 240) }
    showPlane(scene.lines(), window = Rect(-8.0, -4.0, 16.0, 10.0), width = 720, height = 450)
}
