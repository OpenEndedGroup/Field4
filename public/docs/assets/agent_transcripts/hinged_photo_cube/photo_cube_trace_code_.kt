import afield.geometry.kinematics.*
import afield.graphics.scene.fabricated.*
import afield.graphics.vulkan.util.Camera
import kotlin.math.abs

val cube = MagicPhotoCube.cells()
val route = MagicPhotoCube.redGreenBlue(cube)
val scene = PathTraceScene()

// Polished metals, one per cell; colours are linear RGB.
val metals = [
    PathTraceMaterial.metal(0.95f, 0.64f, 0.54f, 0.18f), // copper
    PathTraceMaterial.metal(1.0f, 0.78f, 0.34f, 0.15f), // gold
    PathTraceMaterial.metal(0.56f, 0.57f, 0.58f, 0.25f), // steel
    PathTraceMaterial.metal(0.97f, 0.96f, 0.91f, 0.12f), // silver
    PathTraceMaterial.metal(0.91f, 0.92f, 0.92f, 0.35f), // brushed aluminium
    PathTraceMaterial.metal(0.80f, 0.45f, 0.20f, 0.20f), // bronze
    PathTraceMaterial.metal(0.93f, 0.80f, 0.45f, 0.30f), // brass
    PathTraceMaterial.metal(0.62f, 0.58f, 0.55f, 0.18f), // titanium
].map { scene.material(it) }

// A grey studio sweep: a floor that curves up into a back wall, so there is no horizon behind the cubes.
val sweep = scene.material(PathTraceMaterial.diffuse(0.12f, 0.12f, 0.13f))
// Its profile, as (height, depth) pairs: flat from the front, a quarter circle, then straight up.
val profile =
    (-8..14).map { s ->
        val a = (s.coerceIn(0, 8) / 8.0) * Math.PI / 2
        val lift = maxOf(s - 8, 0)
        if (s <= 0) 0f to 4f - 2f * (s + 4)
        else (3.0 * (1 - Math.cos(a)) + lift).toFloat() to (-4.0 - 3.0 * Math.sin(a)).toFloat()
    }
for ((near, far) in profile.zipWithNext()) for (x in -12 until 12 step 2) {
    val (x0, x1) = x.toFloat() to x + 2f
    scene.quad(
        Vector3f(x0, near.first, near.second),
        Vector3f(x1, near.first, near.second),
        Vector3f(x1, far.first, far.second),
        Vector3f(x0, far.first, far.second),
        sweep,
    )
}

// The fold at its start, half-way through the green stage, and folded; both the model and the tracer are y-up.
for ((slot, progress) in [0.0, 1.5, 3.0].withIndex()) {
    val shape = route.at(progress)
    val lowest = cube.cells.minOf { c -> CubeFace.entries.minOf { f -> shape.faceCorners(c.index, f).minOf { it.y } } }
    val shift = (slot - 1) * 3.7f
    fun place(p: Vector3d) = Vector3f(p.x.toFloat() + shift, (p.y - lowest).toFloat(), p.z.toFloat())
    for (c in cube.cells) for (face in CubeFace.entries) {
        val (a, b, cc, d) = shape.faceCorners(c.index, face).map { place(it) }
        scene.quad(a, b, cc, d, metals[c.index])
    }
}

// Two softboxes behind the camera, a broad one to the left and a strip to the right: the bright
// bands the metal faces turned towards you reflect.
val softbox = scene.material(PathTraceMaterial.emissive(6f, 6f, 5.6f))
scene.quad(
    Vector3f(-8f, 0.4f, 15f),
    Vector3f(-2f, 0.4f, 15f),
    Vector3f(-2f, 4.5f, 15f),
    Vector3f(-8f, 4.5f, 15f),
    softbox,
)
scene.quad(Vector3f(3f, 1.2f, 15f), Vector3f(7f, 1.2f, 15f), Vector3f(7f, 2.0f, 15f), Vector3f(3f, 2.0f, 15f), softbox)

// A studio environment for the metal to reflect: a dim gradient, with a broad softbox above and in
// front of the cubes, a tall strip light to each side and a soft light overhead.
val (envWidth, envHeight) = 256 to 128
val studio = FloatArray(envWidth * envHeight * 4)
for (row in 0 until envHeight) for (column in 0 until envWidth) {
    val elevation = 90.0 - 180.0 * (row + 0.5) / envHeight
    val longitude = 360.0 * (column + 0.5) / envWidth - 180.0
    val up = (elevation + 90.0) / 180.0
    val key = elevation in 25.0..60.0 && abs(longitude - 90.0) < 40.0
    val strip = elevation in 0.0..50.0 && (abs(longitude - 20.0) < 6.0 || abs(longitude - 165.0) < 6.0)
    val radiance = if (key) 4.0 else if (strip) 3.0 else if (elevation > 75.0) 1.5 else 0.02 + 0.25 * up * up
    for (channel in 0..2) studio[(row * envWidth + column) * 4 + channel] = radiance.toFloat()
    studio[(row * envWidth + column) * 4 + 3] = 1f
}
val environment = PathTraceEnvironment(envWidth, envHeight, studio)

val camera = Camera(renderer).also {
    it.at.set(0.0f, 2.4f, 14.0f)
    it.target.set(0f, 1.0f, 0f)
    it.p.fov = 0.52
}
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
