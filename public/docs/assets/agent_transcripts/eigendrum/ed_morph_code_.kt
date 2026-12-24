import afield.audio.modal.*

// Drums from a circle to a five-lobed flower. The voice glides through them and back every
// 4 s, striking itself as it goes, so every mode's pitch bends with the outline.
val family = DrumFamily(0.0..0.4, h = 0.07) { a, _ -> PolarShape.of(0.0, 0.0, 0.0, a) }
val shapes = family.path(0.0, 0.4, steps = 33)

// Nine of them, coloured by the sixth mode: the same vibration on every drum.
val nine = shapes.indices.filter { it % 4 == 0 }.map { shapes[it] }
val pictures = nine.flatMapIndexed { i, drum ->
    drum.modes.modeMesh(5).map { it.copy().apply { transform { v -> v.add(i * 2.8f, 0f, 0f) } } }
}
lines(pictures, w = 620.0, h = 100.0, fitToSize = true)

// One row per drum and one column per mode, each heated on its own, so you can watch every
// overtone fall as the lobes deepen. Mode 1 is the reference and stays plain.
val modeNames = ["f₁", "f₂", "f₃", "f₄", "f₅", "f₆", "f₇", "f₈"]
val ratios = table(
    "a" to nine.map { it.u },
    *modeNames.mapIndexed { k, name -> name to nine.map { it.ratios()[k] / it.ratios()[0] } }.toTypedArray(),
).apply { title = "f / f₁ of modes 1–8" }
    .format("a") { (it as Double).f2 }
modeNames.forEach { name -> ratios.format(name) { (it as Double).f3 } }
ratios.heat(*modeNames.drop(1).toTypedArray())
display("ratios", ratios)
ModalDrum(shapes[0], fundamental = 110.0, every = 0.6, autoX = 0.3, autoY = 0.1, morph = shapes, morphPeriod = 4.0)
