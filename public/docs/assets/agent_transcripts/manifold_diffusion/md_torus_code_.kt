import afield.ai.learning.*

val torus = FlatTorusManifold()
val target = TorusMixtureTarget(
    torus,
    listOf(
        TorusMode(
            doubleArrayOf(-1.2, -0.7),
            doubleArrayOf(0.32, 0.45),
            weight = 0.65,
        ),
        TorusMode(
            doubleArrayOf(1.3, 0.9),
            doubleArrayOf(0.40, 0.28),
            weight = 0.35,
        ),
    ),
)
val training = target.samples(800, 80)
val model = manifoldDiffusion(
    torus,
    training,
    ManifoldDiffusionOptions(
        steps = 6000,
        batch = 32,
        schedule = SplittingSchedule(
            steps = 16,
            totalTime = 3.0,
            noise = 0.8,
        ),
        seed = 81,
    ),
)
val generated = model.sample(500, seed = 84)
val generatedOde = model.sample(
    300,
    sampler = ReverseSampler.ODE,
    seed = 84,
)
val heldOut = target.samples(300, 82)
val exactReference = target.samples(300, 83)
val uniform = UniformManifoldTarget(torus).samples(300, 85)
fun energy(points: List<DoubleArray>): Double {
    return manifoldEnergyDistance(torus, points, heldOut)
}

val learnedDistance = energy(generated.take(300))
val odeDistance = energy(generatedOde)
val uniformDistance = energy(uniform)
val finiteFloor = energy(exactReference)
check(learnedDistance < uniformDistance) {
    "learned torus model did not beat uniform"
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

fun reverseLine(path: List<TangentState>): FLine {
    val line = FLine()
    path.forEachIndexed { i, state ->
        val p = torus.embed(state.point)
        if (i == 0) line.moveTo(p) else line.lineTo(p)
    }
    line.color = vec(0.44, 0.83, 0.78, 0.15)
    line.thickness = 0.7
    return line
}

val reversePaths = model.reversePaths(24, seed = 91)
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
three(name = "torus-reverse", width = 1000, height = 480) {
    background("#080b0c")
    helpers(false)
    panel(
        title = "Two modes · grey target, cyan samples",
        camera = ThreeCameraSpec(
            yawDegrees = 30.0,
            pitchDegrees = 28.0,
            upAxis = ThreeUpAxis.Z,
        ),
    )
    mesh(
        torusMesh(64, 32, 1.0, 0.343),
        wireframe = true,
        opacity = 0.12,
        depthWrite = false,
        transform = torusToEmbed,
    )
    lines(
        reversePaths.map { reverseLine(it) },
        id = "torus-reverse-paths",
    )
    lines(
        listOf(
            cloud(
                training.map { torus.embed(it) },
                vec(0.50, 0.52, 0.58, 0.65),
                4.0,
            ),
            cloud(
                generated.map { torus.embed(it) },
                vec(0.44, 0.83, 0.78, 0.90),
                3.0,
            ),
        ),
        id = "torus-reverse-clouds",
    )
}

// The exact first angular marginal and the generated histogram
// on the same scale: shape, not only support on the torus.
val bins = 36
val binWidth = 2.0 * PI / bins
val xs = (0 until bins).map { -PI + (it + 0.5) * binWidth }
val counts = IntArray(bins)
generated.forEach { point ->
    val rawSlot = (point[0] + PI) / binWidth
    val slot = rawSlot.toInt().coerceIn(0, bins - 1)
    counts[slot]++
}
val generatedDensity = counts.map {
    it / (generated.size * binWidth)
}
val integration = 96
val analyticDensity = xs.map { u ->
    (0 until integration).sumOf { j ->
        val v = -PI + (j + 0.5) * 2.0 * PI / integration
        target.density(doubleArrayOf(u, v))
    } * (2.0 * PI / integration)
}
val chart = Chart(
    title = "Angular marginal · exact curve and generated histogram",
    xLabel = "u (wrapped radians)",
    yLabel = "density",
)
chart.line(
    "analytic target",
    xs,
    analyticDensity,
    color = vec(0.55, 0.55, 0.62, 1.0),
    thickness = 2.0,
)
chart.points(
    "generated",
    xs,
    generatedDensity,
    color = vec(0.44, 0.83, 0.78, 1.0),
    size = 4.0,
)
showChart(chart, channel = "density")

markdown(
    "metrics",
    """
    ~~~
    held-out geodesic energy · 300 target draws · lower is better
    splitting SDE (8 refinements)  ${"%.5f".format(learnedDistance)}
    splitting ODE (8 refinements)  ${"%.5f".format(odeDistance)}
    exact uniform baseline          ${"%.5f".format(uniformDistance)}
    independent exact-target pair   ${"%.5f".format(finiteFloor)}
    denoising loss ${"%.4f".format(model.loss(200))}
    parameters ${model.parameterCount}
    ~~~""".trimIndent(),
)
println(
    "torus $learnedDistance / $uniformDistance",
)
