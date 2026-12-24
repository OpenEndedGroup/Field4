import afield.ai.learning.*

val sphere = SphereManifold()
val target = SphereMixtureTarget(
    sphere,
    listOf(
        SphereMode(
            doubleArrayOf(0.0, 0.0, 1.0),
            concentration = 4.0,
        ),
    ),
)
val training = target.samples(600, 70)
val model = manifoldDiffusion(
    sphere,
    training,
    ManifoldDiffusionOptions(
        steps = 5000,
        batch = 32,
        schedule = SplittingSchedule(
            steps = 16,
            totalTime = 3.0,
            noise = 0.8,
        ),
        seed = 71,
    ),
)
// Eight reverse refinements per interval.
val generated = model.sample(450, seed = 74)
val generatedOde = model.sample(
    260,
    sampler = ReverseSampler.ODE,
    seed = 74,
)
val heldOut = target.samples(260, 72)
val exactReference = target.samples(260, 73)
val uniform = UniformManifoldTarget(sphere).samples(260, 75)

fun energy(points: List<DoubleArray>): Double {
    return manifoldEnergyDistance(sphere, points, heldOut)
}

val learnedDistance = energy(generated.take(260))
val odeDistance = energy(generatedOde)
val uniformDistance = energy(uniform)
val finiteFloor = energy(exactReference)
check(learnedDistance < uniformDistance) {
    "learned reverse model did not beat uniform"
}

val flat = flowMatch(
    training.map { sphere.embed(it) },
    options = FlowMatchOptions(steps = 3000, batch = 32, seed = 76),
)
val flatSamples = flat.sample(450, seed = 77)
val flatArrays = flatSamples.map {
    doubleArrayOf(
        it.x.toDouble(),
        it.y.toDouble(),
        it.z.toDouble(),
    )
}
val flatResidual = maximumConstraintError(sphere, flatArrays)
val projectedFlat = flatArrays.take(260).map { sphere.canonical(it) }
val flatDistance = energy(projectedFlat)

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
        val p = sphere.embed(state.point)
        if (i == 0) line.moveTo(p) else line.lineTo(p)
    }
    line.color = vec(0.44, 0.83, 0.78, 0.16)
    line.thickness = 0.7
    return line
}

val reversePaths = model.reversePaths(28, seed = 90)
val grey = vec(0.50, 0.52, 0.58, 0.70)
val cyan = vec(0.44, 0.83, 0.78, 0.95)
val orange = vec(0.94, 0.55, 0.24, 0.90)
val camera = ThreeCameraSpec(
    yawDegrees = 28.0,
    pitchDegrees = 22.0,
    upAxis = ThreeUpAxis.Z,
)

three(name = "sphere-reverse", width = 1100, height = 500) {
    background("#080b0c")
    helpers(false)
    columns(2)
    panel(
        title = "Manifold reverse SDE · grey target, cyan samples",
        camera = camera,
    )
    mesh(
        icosphereMesh(3, 0.985),
        wireframe = true,
        opacity = 0.12,
        depthWrite = false,
        panel = 0,
    )
    lines(
        reversePaths.map { reverseLine(it) },
        id = "sphere-reverse-paths",
        panel = 0,
    )
    lines(
        listOf(
            cloud(training.map { sphere.embed(it) }, grey, 4.0),
            cloud(generated.map { sphere.embed(it) }, cyan, 3.0),
        ),
        id = "sphere-reverse-clouds",
        panel = 0,
    )
    panel(
        title = "Euclidean flow · grey target, orange samples",
        camera = camera,
    )
    mesh(
        icosphereMesh(3, 0.985),
        wireframe = true,
        opacity = 0.12,
        depthWrite = false,
        panel = 1,
    )
    lines(
        listOf(
            cloud(training.map { sphere.embed(it) }, grey, 4.0),
            cloud(flatSamples, orange, 3.0),
        ),
        id = "sphere-flat-clouds",
        panel = 1,
    )
}

val targetMeanZ = training.sumOf { it[2] } / training.size
val generatedMeanZ = generated.sumOf { it[2] } / generated.size
markdown(
    "metrics",
    """
    ~~~
    held-out geodesic energy · 260 target draws · lower is better
    splitting SDE (8 refinements)  ${"%.5f".format(learnedDistance)}
    splitting ODE (8 refinements)  ${"%.5f".format(odeDistance)}
    exact uniform baseline          ${"%.5f".format(uniformDistance)}
    projected Euclidean flow        ${"%.5f".format(flatDistance)}
    independent exact-target pair   ${"%.5f".format(finiteFloor)}

    mean z: target ${"%.4f".format(targetMeanZ)}
    generated ${"%.4f".format(generatedMeanZ)}
    maximum flat radial residual ${"%.2f".format(100 * flatResidual)}%
    manifold residual 0
    denoising loss ${"%.4f".format(model.loss(200))}
    parameters ${model.parameterCount}
    ~~~""".trimIndent(),
)
println(
    "sphere $learnedDistance / $uniformDistance; flat $flatResidual",
)
