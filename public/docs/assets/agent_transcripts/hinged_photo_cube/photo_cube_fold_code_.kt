import afield.geometry.kinematics.*

val cube = MagicPhotoCube.cells()
val routes = [MagicPhotoCube.redGreenBlue(cube), MagicPhotoCube.blueRedGreen(cube)]
var route = 0
// How far each stage of the chosen route is made, 0 to 1.
val made = doubleArrayOf(1.0, 0.5, 0.0)

// One polished metal cube per cell, each tinted so a reader can follow it through the folds.
val block = boxMesh(0.96, 0.96, 0.96)
val tints = [
    [0.95f, 0.64f, 0.54f],
    [0.95f, 0.78f, 0.34f],
    [0.56f, 0.57f, 0.58f],
    [0.91f, 0.92f, 0.92f],
    [0.95f, 0.93f, 0.88f],
    [0.72f, 0.45f, 0.20f],
    [0.62f, 0.75f, 0.85f],
    [0.80f, 0.50f, 0.62f],
]
val hingeColours =
    mapOf("red" to vec(1.0, 0.25, 0.2, 1.0), "green" to vec(0.3, 0.9, 0.35, 1.0), "blue" to vec(0.3, 0.55, 1.0, 1.0))

fun draw() {
    val now = routes[route].at(made)
    three(name = "photo-cube-fold", width = 760, height = 460) {
        for (cell in cube.cells) {
            val metal =
                ThreeSurfaceMaterial(color = tints[cell.index].toFloatArray(), roughness = 0.35f, metalness = 0.3f)
            mesh(block, id = cell.name, wireframe = false, material = metal, transform = now.cellTransform(cell.index))
        }
        // Hinges drawn where they are now, in their family's colour.
        lines(
            cube.hinges.map { h ->
                val (a, b) = now.hingeLine(h.index)
                fline {
                    moveTo(a.x, a.y, a.z)
                    lineTo(b.x, b.y, b.z)
                    color = hingeColours.getValue(h.family)
                    thickness = 4.0
                }
            },
        )
        // Frame the space the fold sweeps, so the view holds still while the sliders move.
        val swept = ThreeBounds(floatArrayOf(-3f, -3.5f, -3f), floatArrayOf(3f, 3.5f, 3f))
        panel(
            bounds = swept,
            fitBounds = true,
            camera = ThreeCameraSpec(35.0, 25.0, 2.2, 40.0, 1.06, ThreeUpAxis.Y, false),
        )
        studio()
    }
}

controlGroup("Photo cube") {
    slider(
        "route: 0 red-green-blue, 1 blue-red-green",
        min = 0.0,
        max = 1.0,
        step = 1.0,
        initialValue = route.toDouble(),
    ) {
        route = it.toInt()
        draw()
    }
    for (k in 0..2) slider("stage ${k + 1}", min = 0.0, max = 1.0, initialValue = made[k]) {
        made[k] = it
        draw()
    }
}
draw()
println("route ${route}: ${routes[route].stages.map { it.name }}, compact = ${routes[route].at(made).isCompact()}")
