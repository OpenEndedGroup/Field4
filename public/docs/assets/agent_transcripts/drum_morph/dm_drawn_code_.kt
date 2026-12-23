import afield.audio.modal.*

// Draw two closed shapes on the drawing layer (Alt+D, freedraw), then run this box: the drum morphs
// from one to the other and back. With fewer than two it uses a heart and a four-cornered star.
val drawn = notation.strokes.takeLast(2).map { PolarShape.fromLine(it.toFLine(), 8) }
val (from, to) =
    if (drawn.size == 2) drawn else [PolarShape.fromPolygon(EigendrumDocs.heart, 8), PolarShape.of(0.0, 0.0, 0.3)]
val family = DrumFamily(0.0..1.0, uSamples = 17) { t, _ -> from.blend(to, t) }
val path = family.path(0.0, 1.0, steps = 65)

// Seven drums on the way, and one mode followed from end to end.
val out = ArrayList<FLine>()
for (i in 0..6) {
    val drum = path[i * 64 / 6].modes
    fun FLine.place() = copy().apply { transform { v -> v.add(i * 2.8f, 0f, 0f) } }
    out += drum.modeMesh(4, 12).map { it.place() }
    out += drum.nodalLines(4).place().apply { color = vec(1, 1, 1, 1) }
}
lines(out, w = 640.0, h = 110.0, fitToSize = true)
ModalDrum(path[0], fundamental = 130.0, every = 0.6, autoX = 0.3, autoY = 0.2, morph = path, morphPeriod = 4.0)
