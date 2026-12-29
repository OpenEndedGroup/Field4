/*
The light. Every box beneath this one can draw into it with light.draw { } and
ask it how bright a place is with light.at(x, y).
*/
import afield.graphics.lighting.LitDrawing

prop<LitDrawing>(light)
light = LitDrawing(900, 600)
light.scene.paper = vec(0.46, 0.43, 0.4)
light.installInto()

slider("exposure", min = 0.2, max = 4.0, step = 0.05, initialValue = 1.6) { light.exposure = it }
slider("bounces", min = 0.0, max = 3.0, step = 1.0, initialValue = 1.0) { light.bounces = it.toInt() }
// how far neighbouring directions blur into each other: at 0 the shadows break into steps
slider("softness", min = 0.0, max = 3.0, step = 0.05, initialValue = 1.0) { light.softness = it }
