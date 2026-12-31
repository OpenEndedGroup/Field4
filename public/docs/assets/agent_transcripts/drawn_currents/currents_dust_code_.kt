var module = computeModuleHere {}

val sketch = ParticleSketch(module) {
    name = "dust"
    capacity = 65_536
    background = hexColor("#070a14")
    damping = 1.0
    trail = 0.86
    paintWithMouse = false // the pointer draws currents instead
}
showControls(sketch)

// an even scatter of dust: the flow never crowds it or thins it out
if (sketch.isEmpty) {
    val random = kotlin.random.Random(4)
    repeat(sketch.capacity) { sketch.paint(random.nextDouble() * 1200, random.nextDouble() * 760) }
}
