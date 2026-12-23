import afield.lang.solidsl.*
import afield.lang.solidsl.study.*
import afield.media.image.*

val foot = cylinder(0.7, 0.75, 0.45).at(0.0, 0.0, 0.35)
val knob = smoothUnion(sphere(0.62).at(0.0, 0.0, 0.75), foot, 0.18)
val lumpy = knob.rough(amplitude = 0.03, lengthScale = 0.12).copy(waves = 256)
val fine = lumpy.copy(fineLengthScale = 0.025)
val panels = mutableListOf<Pair<String, Img>>()

frames {
    for ((what, rough, surfaces) in [Triple("average", lumpy, Int.MAX_VALUE), Triple("one, fine skin", fine, 1)]) {
        for (coherence in [0.0, 0.9, 0.97, 0.99]) {
            val held = rough.copy(coherence = coherence)
            val tracer = RoughSolidTracer(renderer, held, 480, 480, resolution = 192, name = "coherence")
            tracer.ground = 0.0
            tracer.surfaces = surfaces
            tracer.view = SolidView(yawDegrees = 25.0, pitchDegrees = 16.0, distance = 1.6)
            tracer.install()
            while (tracer.samples < 256) frame()
            panels += "$what, coherence $coherence" to tracer.readPicture()
            tracer.close()
        }
    }
    showImg(montage(panels, columns = 4, cellSide = 480, textScale = 3), maxSide = 2000)
    println("coherence finished")
}
