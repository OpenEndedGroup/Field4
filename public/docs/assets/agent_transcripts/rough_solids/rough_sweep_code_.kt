import afield.lang.solidsl.*
import afield.lang.solidsl.study.*
import afield.media.image.*

val foot = cylinder(0.7, 0.75, 0.45).at(0.0, 0.0, 0.35)
val knob = smoothUnion(sphere(0.62).at(0.0, 0.0, 0.75), foot, 0.18)
val panels = mutableListOf<Pair<String, Img>>()

frames {
    for (surfaces in [1, Int.MAX_VALUE]) {
        for (lengthScale in [0.5, 0.2, 0.09, 0.04]) {
            val rough = knob.rough(amplitude = 0.03, lengthScale = lengthScale)
            val tracer = RoughSolidTracer(renderer, rough, 480, 480, resolution = 160, name = "sweep")
            tracer.ground = 0.0
            tracer.surfaces = surfaces
            tracer.view = SolidView(yawDegrees = 25.0, pitchDegrees = 16.0, distance = 1.9)
            tracer.install()
            while (tracer.samples < 256) frame()
            val what = if (surfaces == 1) "one surface" else "average of 256"
            panels += "$what, length scale $lengthScale" to tracer.readPicture()
            tracer.close()
        }
    }
    showImg(montage(panels, columns = 4, cellSide = 480, textScale = 3), maxSide = 2000)
    println("sweep finished")
}
