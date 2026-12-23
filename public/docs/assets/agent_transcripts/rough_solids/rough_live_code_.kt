import afield.lang.solidsl.*
import afield.lang.solidsl.study.*

val foot = cylinder(0.7, 0.75, 0.45).at(0.0, 0.0, 0.35)
val knob = smoothUnion(sphere(0.62).at(0.0, 0.0, 0.75), foot, 0.18)

val stone =
    knob.rough(amplitude = 0.03, lengthScale = 0.12).copy(coherence = 0.99, fineLengthScale = 0.025, waves = 384)

val tracer = RoughSolidTracer(renderer, stone, resolution = 256)
tracer.ground = 0.0
tracer.surfaces = 1
tracer.view = SolidView(yawDegrees = 25.0, pitchDegrees = 16.0, distance = 1.8)
tracer.install()
tracer.display()

// Every change starts the picture again.
controlGroup {
    slider("coherence", 0.0, 1.0, 0.005, 0.99) { tracer.rough = tracer.rough.copy(coherence = it) }
    slider("length scale", 0.03, 0.6, 0.005, 0.12) { tracer.rough = tracer.rough.copy(lengthScale = it) }
    slider("fine length scale", 0.02, 0.2, 0.005, 0.025) { tracer.rough = tracer.rough.copy(fineLengthScale = it) }
    slider("amplitude", 0.0, 0.15, 0.002, 0.03) { tracer.rough = tracer.rough.copy(amplitude = it) }
    slider("turn", -180.0, 180.0, 1.0, 25.0) { tracer.view = tracer.view.copy(yawDegrees = it) }
    checkbox("average over surfaces", false) { tracer.surfaces = if (it) Int.MAX_VALUE else 1 }
}
displayOpen("controls")
