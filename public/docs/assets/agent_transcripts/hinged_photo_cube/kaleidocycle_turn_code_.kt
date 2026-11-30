import afield.geometry.kinematics.*

val ring = Kaleidocycle()
var turn = 40.0
val tints = [
    [0.9f, 0.45f, 0.3f],
    [0.95f, 0.8f, 0.35f],
    [0.4f, 0.75f, 0.45f],
    [0.35f, 0.65f, 0.9f],
    [0.6f, 0.45f, 0.85f],
    [0.9f, 0.5f, 0.7f],
]

fun draw() {
    val shape = ring.at(turn)
    three(name = "kaleidocycle", width = 760, height = 460) {
        for (i in 0 until 6) {
            val positions =
                shape.facePolygons(i).flatMap { f -> f.flatMap { p -> [p.x.toFloat(), p.y.toFloat(), p.z.toFloat()] } }
            mesh(
                TriMesh(positions.toFloatArray(), IntArray(positions.size / 3) { it }),
                id = "t$i",
                wireframe = false,
                flatShading = true,
                material = ThreeSurfaceMaterial(color = tints[i].toFloatArray(), roughness = 0.3f, metalness = 0.5f),
            )
        }
        panel(
            bounds = ThreeBounds(floatArrayOf(-1.6f, -1.6f, -1.6f), floatArrayOf(1.6f, 1.6f, 1.6f)),
            fitBounds = true,
            camera = ThreeCameraSpec(30.0, 28.0, 2.2, 40.0, 1.06, ThreeUpAxis.Y, false),
        )
        studio()
    }
}

// One parameter drives the whole closed ring.
controlGroup("Kaleidocycle") {
    slider("turn (degrees)", min = 0.0, max = 360.0, step = 1.0, initialValue = turn) {
        turn = it
        draw()
    }
}
draw()
println(
    "turn $turn°: joint angles ${ring.jointAngles(turn).map { Math.toDegrees(it).toInt() }}, closing gap ${ring.at(turn).maxHingeGap()}",
)
