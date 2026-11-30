import afield.geometry.kinematics.*
import afield.graphics.scene.fabricated.*
import afield.graphics.vulkan.util.Camera

val cube = MagicPhotoCube.cells()
val route = MagicPhotoCube.redGreenBlue(cube)
val scene = PathTraceScene()

// Polished metals, one per cell, over a checkerboard their reflections can show; colours are linear RGB.
val dark = scene.material(PathTraceMaterial.diffuse(0.06f, 0.06f, 0.07f))
val light = scene.material(PathTraceMaterial.diffuse(0.45f, 0.45f, 0.45f))
val metals = [
    PathTraceMaterial.metal(0.95f, 0.64f, 0.54f, 0.12f), // copper
    PathTraceMaterial.metal(1.0f, 0.78f, 0.34f, 0.10f), // gold
    PathTraceMaterial.metal(0.56f, 0.57f, 0.58f, 0.20f), // iron
    PathTraceMaterial.metal(0.97f, 0.96f, 0.91f, 0.05f), // silver
    PathTraceMaterial.metal(0.91f, 0.92f, 0.92f, 0.30f), // aluminium
    PathTraceMaterial.metal(0.80f, 0.45f, 0.20f, 0.15f), // bronze
    PathTraceMaterial.plastic(0.05f, 0.18f, 0.55f, 0.08f), // blue lacquer
    PathTraceMaterial.plastic(0.60f, 0.04f, 0.05f, 0.08f), // red lacquer
].map { scene.material(it) }
for (z in -12..6) for (x in -10..10) {
    val (x0, z0) = x.toFloat() to z.toFloat()
    scene.quad(
        Vector3f(x0, 0f, z0),
        Vector3f(x0, 0f, z0 + 1),
        Vector3f(x0 + 1, 0f, z0 + 1),
        Vector3f(x0 + 1, 0f, z0),
        if ((x + z) and 1 == 0) dark else light,
    )
}

// The fold at its start, half-way through the green stage, and folded; both the model and the tracer are y-up.
for ((slot, progress) in [0.0, 1.5, 3.0].withIndex()) {
    val shape = route.at(progress)
    val lowest = cube.cells.minOf { c -> CubeFace.entries.minOf { f -> shape.faceCorners(c.index, f).minOf { it.y } } }
    val shift = (slot - 1) * 4.2f
    fun place(p: Vector3d) = Vector3f(p.x.toFloat() + shift, (p.y - lowest).toFloat(), p.z.toFloat())
    for (c in cube.cells) for (face in CubeFace.entries) {
        val (a, b, cc, d) = shape.faceCorners(c.index, face).map { place(it) }
        scene.quad(a, b, cc, d, metals[c.index])
    }
}

val camera = Camera(renderer).also {
    it.at.set(2.0f, 4.4f, 12.5f)
    it.target.set(0f, 1.0f, 0f)
    it.p.fov = 0.62
}
val environment = PathTraceEnvironment.fromFile("public/docs/assets/fabricate_demo/venice_sunset_1k.exr")
val tracer = PathTracingRenderer(renderer, scene, environment, width = 1280, height = 786, camera = camera).install()
tracer.samplesPerFrame = 4
tracer.maxBounces = 8
tracer.indirectClamp = 10f
tracer.blitToScreen()
frames {
    while (tracer.samples < 768) {
        frame()
    }
    tracer.paused = true
    println("photo cube trace converged: ${tracer.samples} samples")
}
