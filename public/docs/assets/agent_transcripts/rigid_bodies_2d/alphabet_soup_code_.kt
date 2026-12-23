import afield.simulation.physics.*

val word = "alphabet soup"
var turning = 2.0

val scene = Dyn4jScene(gravityY = 9.8)

// The bowl: down the inside, up the outside.
val bowl =
    FLine()
        .moveTo(-6, -4.5)
        .cubicTo(-6, 7, 6, 7, 6, -4.5)
        .lineTo(6.5, -4.5)
        .cubicTo(6.5, 7.7, -6.5, 7.7, -6.5, -4.5)
        .close()
bowl.color = vec(0.35, 0.37, 0.42, 1.0)
bowl.filled = true
scene.addLine(bowl, DynBodyKind.STATIC)

// The paddle is a cross, standing in the bottom of the bowl.
val paddle = FLine().rect(-1.9, 1.25, 3.8, 0.3).rect(-0.15, -0.5, 0.3, 3.8)
paddle.color = vec(0.95, 0.95, 0.95, 1.0)
paddle.filled = true
val stirrer = scene.addLine(paddle, DynBodyKind.STATIC)

// Three helpings of the word, one line per letter.
val letters = (0 until 3).flatMap { layoutText(word, typeface("SansSerif", 170.0)).toFLines() }
letters.forEachIndexed { i, letter ->
    val line = letter * 0.01
    val c = line.center()
    line.color = okhsl(i * 31.0, 0.8, 0.7, 1.0)
    line.filled = true
    scene.addLine(line - c + vec(-3.0 + (i * 2.3) % 6, -4.0 - i * 0.7, 0), friction = 0.3, restitution = 0.2)
}

controlGroup("soup") {
    slider("stirring", min = -5.0, max = 5.0, step = 0.1, initialValue = turning) { turning = it }
    slider("gravity", min = 0.0, max = 20.0, step = 0.1, initialValue = 9.8) { scene.world.setGravity(0.0, it) }
}

loop {
    scene.setBodyVelocity(stirrer, 0.0, 0.0, turning)
    repeat(4) { scene.step(1.0 / 240) }

    // Whatever is flung out of the bowl goes back to where it was drawn.
    for (letter in scene.allBodyStates()) if (letter.position.y > 7) {
        scene.setBodyTransform(letter.handle, 0.0, 0.0, 0.0)
        scene.setBodyVelocity(letter.handle, 0.0, 0.0, 0.0)
    }
    showPlane(scene.lines(), window = Rect(-7.0, -5.0, 14.0, 10.0), width = 720, height = 514)
}
