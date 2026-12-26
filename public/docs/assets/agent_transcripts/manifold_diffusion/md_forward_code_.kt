import afield.ai.learning.*
import kotlin.random.Random

val schedule = SplittingSchedule(
    steps = 24,
    totalTime = 3.0,
    friction = 0.8,
    noise = 0.65,
)

fun pathLine(
    path: List<TangentState>,
    manifold: SplittingManifold,
    c: Vec4,
): FLine {
    val line = FLine()
    path.forEachIndexed { i, state ->
        val p = manifold.embed(state.point)
        if (i == 0) line.moveTo(p) else line.lineTo(p)
    }
    line.color = c
    line.thickness = 1.4
    return line
}

fun cloud(points: List<Vec3>, c: Vec4, size: Double): FLine {
    val line = FLine()
    points.forEach { line.moveTo(it) }
    line.pointed = true
    line.stroked = false
    line.pointSize = size
    line.color = c
    return line
}

val sphere = SphereManifold()
val sphereTarget = SphereMixtureTarget(
    sphere,
    listOf(
        SphereMode(
            doubleArrayOf(0.0, 0.0, 1.0),
            concentration = 5.0,
        ),
    ),
)
val sphereStarts = sphereTarget.samples(24, 101)
val spherePaths = sphereStarts.mapIndexed { i, start ->
    forwardSplit(sphere, start, schedule, Random(110L + i))
}

val torus = FlatTorusManifold()
val torusTarget = TorusMixtureTarget(
    torus,
    listOf(
        TorusMode(
            doubleArrayOf(0.0, 0.0),
            doubleArrayOf(0.22, 0.22),
        ),
    ),
)
val torusStarts = torusTarget.samples(24, 102)
val torusPaths = torusStarts.mapIndexed { i, start ->
    forwardSplit(torus, start, schedule, Random(140L + i))
}

val violet = vec(0.60, 0.42, 0.85, 0.75)
val cyan = vec(0.44, 0.83, 0.78, 0.75)
val trail = vec(0.95, 0.63, 0.20, 0.72)
val torusToEmbed = floatArrayOf(
    1f,
    0f,
    0f,
    0f,
    0f,
    0f,
    1f,
    0f,
    0f,
    -1f,
    0f,
    0f,
    0f,
    0f,
    0f,
    1f,
)

three(name = "forward-splitting", width = 1100, height = 500) {
    background("#080b0c")
    helpers(false)
    columns(2)
    panel(
        title = "Sphere · OU refresh + great-circle transport",
        camera = ThreeCameraSpec(
            yawDegrees = 32.0,
            pitchDegrees = 24.0,
            upAxis = ThreeUpAxis.Z,
        ),
    )
    mesh(
        icosphereMesh(3, 0.99),
        wireframe = true,
        opacity = 0.07,
        depthWrite = false,
        panel = 0,
    )
    lines(
        spherePaths.map { pathLine(it, sphere, trail) },
        id = "sphere-trails",
        panel = 0,
    )
    lines(
        listOf(
            cloud(sphereStarts.map { sphere.embed(it) }, violet, 5.0),
            cloud(
                spherePaths.map { sphere.embed(it.last().point) },
                cyan,
                3.0,
            ),
        ),
        id = "sphere-endpoints",
        panel = 0,
    )
    panel(
        title = "Flat torus · OU + wrapped geodesics",
        camera = ThreeCameraSpec(
            yawDegrees = 32.0,
            pitchDegrees = 28.0,
            upAxis = ThreeUpAxis.Z,
        ),
    )
    mesh(
        torusMesh(64, 32, 1.0, 0.343),
        wireframe = true,
        opacity = 0.07,
        depthWrite = false,
        panel = 1,
        transform = torusToEmbed,
    )
    lines(
        torusPaths.map { pathLine(it, torus, trail) },
        id = "torus-trails",
        panel = 1,
    )
    lines(
        listOf(
            cloud(torusStarts.map { torus.embed(it) }, violet, 5.0),
            cloud(
                torusPaths.map { torus.embed(it.last().point) },
                cyan,
                3.0,
            ),
        ),
        id = "torus-endpoints",
        panel = 1,
    )
}

val sphereError = spherePaths.maxOf { path ->
    maximumConstraintError(sphere, path.map { it.point })
}
val torusError = torusPaths.maxOf { path ->
    maximumConstraintError(torus, path.map { it.point })
}
markdown(
    "checks",
    """
    ~~~
    24 paths per manifold · 24 split intervals per path
    violet: initial target draws · gold: paths · cyan: terminal points
    maximum terminal residual: sphere $sphereError · torus $torusError
    ~~~""".trimIndent(),
)
println(
    "forward: sphere $sphereError · torus $torusError",
)
