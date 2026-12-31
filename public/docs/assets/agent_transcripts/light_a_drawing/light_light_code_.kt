/*
The light. Every box beneath this one can draw into it with light.draw { } and
ask it how bright a place is with light.at(x, y).
*/
import afield.graphics.lighting.LitDrawing

prop<LitDrawing>(light)
light = LitDrawing(900, 600)
light.scene.paper = vec(0.46, 0.43, 0.4)
light.installInto()

controlGroup {
    slider("exposure", min = 0.2, max = 4.0, step = 0.05, initialValue = light.exposure) { light.exposure = it }
    slider("bounces", min = 0.0, max = 3.0, step = 1.0, initialValue = 0.0) { light.bounces = it.toInt() }
    // each frame looks in directions between the others': at 1 the light breaks into streaks
    slider("frames averaged", min = 1.0, max = 8.0, step = 1.0, initialValue = light.frames.toDouble()) {
        light.frames = it.toInt()
    }
    // the other way to hide streaks: blur neighbouring directions together, and shadows with them
    slider("softness", min = 0.0, max = 3.0, step = 0.05, initialValue = light.softness) { light.softness = it }
}
