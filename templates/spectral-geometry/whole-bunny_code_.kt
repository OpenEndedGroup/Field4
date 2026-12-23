import afield.geometry.spectral.Spectrum
import afield.geometry.spectral.SphereMap
import afield.geometry.spectral.SphericalHarmonics
import afield.geometry.spectral.sphereMap
import afield.graphics.color.Colormaps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

// A map to the sphere needs a closed surface, so weld the scan and close the holes in its base.
val scan =
    meshFromAnyFile("public/docs/assets/spectral_geometry/bun_zipper.ply")
        .repaired()
        .normalized(2.0)
        .decimate(6000)
        .repaired()
        .fillHoles()
        .mesh
        .withVertexNormals()
val basis = SphericalHarmonics(maxDegree = 32)
val sphere = icosphereMesh(subdivisions = 5)
val conformal by lazy { scan.sphereMap() }

// The Area step slider picks from these. Zero keeps the angles of the scan, and each step after it
// spreads the area more evenly.
val weights = [0.0, 0.01, 0.03, 0.1, 0.3, 1.0, 3.0, 10.0, 30.0]

var degree = 32
var step = 5
var range = 8.0
var gaussian = false
controlGroup(columns = 2) {
    slider("Degree", 1.0, 32.0, 1.0, degree.toDouble()) { degree = it.toInt() }
    slider("Area step", 0.0, weights.lastIndex.toDouble(), 1.0, step.toDouble()) { step = it.toInt() }
    slider("Curvature range", 1.0, 40.0, 1.0, range) { range = it }
    checkbox("Gaussian curvature") { gaussian = it }
}
displayOpen("controls")

// Colour the scan by height, so the ears are yellow wherever they land on the sphere.
val bounds = scan.bounds()
val byHeight = scan.coloredBy { p ->
    val color = Colormaps.sample("viridis", ((p.y - bounds.min.y) / (bounds.max.y - bounds.min.y)).toDouble())
    vec(color.r, color.g, color.b)
}

val fits = mutableMapOf<Int, Pair<SphereMap, Spectrum>>()
var previous: List<Any> = emptyList()
frames {
    while (true) {
        val setting = [degree, step, range, gaussian]
        if (setting != previous) {
            previous = setting
            val weight = weights[step]
            val (map, fitted) = runInterruptible(Dispatchers.Default) {
                val (map, spectrum) = fits.getOrPut(step) {
                    val map = conformal.spreadArea(weight)
                    map to basis.fit(map)
                }
                map to basis.surface(spectrum, sphere, throughDegree = degree)
            }
            val painted = fitted.mesh.withColors(
                FloatArray(3 * sphere.vertexCount) { i ->
                    val point = fitted.points[i / 3]
                    val bend = if (gaussian) point.gaussianCurvature / range else point.meanCurvature
                    val color = Colormaps.sample("coolwarm", 0.5 + 0.5 * bend / range)
                    [color.r, color.g, color.b][i % 3].toFloat()
                },
            )
            three(name = "whole-bunny", width = 960, height = 380) {
                background("#080808")
                helpers(false)
                columns(3)
                val camera = ThreeCameraSpec(yawDegrees = -34.0, pitchDegrees = 10.0, padding = 1.02)
                panel(title = "Scan", camera = camera)
                fitTo(bounds.min, bounds.max, panel = 0)
                mesh(byHeight, wireframe = false, id = "scan")
                panel(
                    title = "On the sphere",
                    caption = "area weight $weight",
                    camera = camera.copy(pitchDegrees = 40.0, padding = 1.15),
                )
                mesh(map.sphereMesh.withColors(byHeight.colors!!), wireframe = true, id = "sphere")
                panel(
                    title = "Degree $degree",
                    caption = if (gaussian) "Gaussian curvature" else "Mean curvature",
                    camera = camera,
                )
                fitTo(bounds.min, bounds.max, panel = 2)
                mesh(painted, wireframe = false, id = "fit")
            }
            displayOpen("main")
        }
        delay(60)
    }
}
