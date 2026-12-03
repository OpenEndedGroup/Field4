import afield.geometry.kinematics.GrowingShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val sphere = icosphereMesh(subdivisions = 4)
val seedMesh = TriMesh(
    FloatArray(sphere.positions.size) { i ->
        val v = i / 3
        val x = sphere.x(v).toDouble()
        val y = sphere.y(v).toDouble()
        val z = sphere.z(v).toDouble()
        val radius = 1.0 + 0.07 * sin(6.0 * x + 2.0 * y) * cos(5.0 * z - y) + 0.012 * cos(17.0 * x + 13.0 * y - 8.0 * z)
        (sphere.positions[i] * radius).toFloat()
    },
    sphere.indices,
)
val seedArea = seedMesh.surfaceArea()
val steps = 240

data class GrowthSettings(
    val growth: Double,
    val bias: Double,
    val smoothing: Double,
    val neighborhood: Double,
    val spacing: Double,
    val edge: Double,
    val bending: Double,
    val core: Double,
    val coreGrowth: Double,
    val creep: Double,
)

// The surface after a recorded cycle, and the mesh on each side of that cycle's smoothing pass.
class GrowthFrame(val surface: TriMesh, val beforeSmoothing: TriMesh, val afterSmoothing: TriMesh, val step: Int)

fun growthCycle(shell: GrowingShell, settings: GrowthSettings, step: Int, record: Boolean): GrowthFrame? {
    val before = if (record) shell.mesh() else null
    shell.smooth(settings.smoothing) // 1. plain Laplacian smoothing
    val smoothed = if (record) shell.mesh() else null
    if (step % 2 == 0) shell.measureCurvature(settings.neighborhood) // 2. curvature of the smoothed surface
    shell.grow(settings.growth / steps, settings.bias, settings.creep) // 3. grow the rest metric, faster where it bends
    // 4. relax on the soft core: the skin outgrows it, so the extra area folds
    shell.buckle(
        settings.spacing,
        bending = settings.bending,
        core = settings.core,
        coreScale = exp(settings.coreGrowth * step / steps),
    )
    if (step % 3 == 2) shell.remesh() // 5. split stretched edges, flip toward valence six
    if (before == null || smoothed == null) return null
    return GrowthFrame(shell.mesh(), before, smoothed, step + 1)
}

fun sharpEdges(mesh: TriMesh): Int {
    val faceNormals =
        Array(mesh.triangleCount) { face ->
            val (a, b, c) = mesh.triangle(face)
            b.sub(a).cross(c.sub(a)).normalize()
        }
    val threshold = cos(PI / 4).toFloat()
    return mesh.topology().edgeTriangles.count { faces ->
        faces.size == 2 && faceNormals[faces[0]].dot(faceNormals[faces[1]]) < threshold
    }
}

var stage = 1.0
var settings = GrowthSettings(
    growth = 0.9,
    bias = 0.8,
    smoothing = 0.1,
    neighborhood = 0.16,
    spacing = 0.22,
    edge = 0.07,
    bending = 0.1,
    core = 0.001,
    coreGrowth = 0.15,
    creep = 0.01,
)
var wire = false
controlGroup(columns = 2) {
    slider("Growth stage", 0.0, 1.0, 0.001, stage) { stage = it }
    slider("Rest stretch", 0.0, 1.4, 0.01, settings.growth) { settings = settings.copy(growth = it) }
    slider("Curvature bias", 0.0, 2.0, 0.01, settings.bias) { settings = settings.copy(bias = it) }
    slider("Laplacian smoothing", 0.0, 0.5, 0.01, settings.smoothing) { settings = settings.copy(smoothing = it) }
    slider("Bending stiffness", 0.0, 0.4, 0.01, settings.bending) { settings = settings.copy(bending = it) }
    slider("Core stiffness", 0.0, 0.01, 0.0001, settings.core) { settings = settings.copy(core = it) }
    slider("Core growth", 0.0, 0.6, 0.01, settings.coreGrowth) { settings = settings.copy(coreGrowth = it) }
    slider("Metric creep", 0.0, 0.05, 0.001, settings.creep) { settings = settings.copy(creep = it) }
    slider("Curvature neighborhood", 0.04, 0.4, 0.01, settings.neighborhood) {
        settings = settings.copy(neighborhood = it)
    }
    slider("Wall spacing", 0.08, 0.5, 0.01, settings.spacing) { settings = settings.copy(spacing = it) }
    slider("Target edge length", 0.045, 0.12, 0.005, settings.edge) { settings = settings.copy(edge = it) }
    checkbox("Show triangulation") { wire = it }
}
displayOpen("controls")

frames {
    var active = settings
    var shell = GrowingShell(seedMesh, active.edge, vertexLimit = 60_000)
    val take = mutableListOf(GrowthFrame(seedMesh, seedMesh, seedMesh, 0))
    var shown = ""
    var comparing = false
    while (true) {
        if (settings != active) {
            active = settings
            shell = GrowingShell(seedMesh, active.edge, vertexLimit = 60_000)
            take.subList(1, take.size).clear()
        }
        val growing = take.last().step < steps
        if (growing) {
            val first = take.last().step
            val cycle = active
            val frame = withContext(Dispatchers.Default) {
                growthCycle(shell, cycle, first, false)
                growthCycle(shell, cycle, first + 1, false)
                growthCycle(shell, cycle, first + 2, true)
            }
            if (frame != null) take.add(frame)
        }
        val frame = if (growing) take.last() else take[(stage * take.lastIndex + 0.5).toInt()]
        val view = "${frame.step} $wire $growing"
        if (view != shown) {
            val surface = frame.surface.withVertexNormals()
            val ratio = surface.surfaceArea() / seedArea
            val status = if (growing) "growing, step ${frame.step} of $steps" else "step ${frame.step}"
            three(name = "growing-shell", width = 860, height = 560) {
                background("#080808")
                studio(ground = false, grid = false, shadows = false)
                camera(yaw = -20.0, pitch = 18.0)
                panel(
                    title = "Growing shell",
                    caption = "${ratio.f3}× seed area · ${surface.triangleCount} triangles · $status",
                )
                mesh(surface, wireframe = wire, id = "shell")
            }
            if (!growing) {
                // The smoothing pass of the cycle on display, before curvature and growth.
                val before = frame.beforeSmoothing.withVertexNormals()
                val smoothed = frame.afterSmoothing.withVertexNormals()
                val bounds = before.bounds()
                val camera = ThreeCameraSpec(yawDegrees = -20.0, pitchDegrees = 18.0)
                three(channel = "smoothing", name = "shell-smoothing", width = 860, height = 440) {
                    background("#080808")
                    studio(ground = false, grid = false, shadows = false)
                    columns(2)
                    panel(title = "Before smoothing", caption = "${sharpEdges(before)} edges over 45°", camera = camera)
                    fitTo(bounds.min, bounds.max, panel = 0)
                    mesh(before, wireframe = wire, id = "before")
                    panel(
                        title = "After smoothing",
                        caption = "${sharpEdges(smoothed)} edges over 45° · step ${frame.step}",
                        camera = camera,
                    )
                    fitTo(bounds.min, bounds.max, panel = 1)
                    mesh(smoothed, wireframe = wire, id = "smoothed")
                }
                if (!comparing) displayOpen("smoothing")
                comparing = true
            }
            if (shown.isEmpty()) displayOpen("main")
            shown = view
        }
        delay(if (growing) 1 else 60)
    }
}
