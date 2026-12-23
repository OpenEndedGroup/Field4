import afield.lang.solidsl.*
import afield.lang.solidsl.study.*

val foot = cylinder(0.7, 0.75, 0.45).at(0.0, 0.0, 0.35)
val knob = smoothUnion(sphere(0.62).at(0.0, 0.0, 0.75), foot, 0.18)

val tracer = RoughSolidTracer(renderer, knob.rough(amplitude = 0.03, lengthScale = 0.09), resolution = 160)
tracer.ground = 0.0
tracer.surfaces = 1
tracer.view = SolidView(yawDegrees = 25.0, pitchDegrees = 16.0, distance = 1.8)
tracer.install()
tracer.display()

// Every change starts the picture again.
controlGroup {
    slider("length scale", 0.03, 0.6, 0.005, 0.09) { tracer.rough = tracer.rough.copy(lengthScale = it) }
    slider("amplitude", 0.0, 0.15, 0.002, 0.03) { tracer.rough = tracer.rough.copy(amplitude = it) }
    slider("turn", -180.0, 180.0, 1.0, 25.0) { tracer.view = tracer.view.copy(yawDegrees = it) }
    checkbox("average over surfaces", false) { tracer.surfaces = if (it) Int.MAX_VALUE else 1 }
}
