import afield.ai.learning.*

val torus = FlatTorusManifold()
val target = TorusMixtureTarget(
    torus,
    listOf(
        TorusMode(
            doubleArrayOf(-1.2, -0.7),
            doubleArrayOf(0.32, 0.45),
            0.65,
        ),
        TorusMode(
            doubleArrayOf(1.3, 0.9),
            doubleArrayOf(0.40, 0.28),
            0.35,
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
val ode = model.sample(300, sampler = ReverseSampler.ODE, seed = 84)
val heldOut = target.samples(300, 82)
val exactReference = target.samples(300, 83)
val uniform = UniformManifoldTarget(torus).samples(300, 85)
fun energy(points: List<DoubleArray>): Double {
    return manifoldEnergyDistance(torus, points, heldOut)
}

val learnedDistance = energy(generated.take(300))
val odeDistance = energy(ode)
val uniformDistance = energy(uniform)
val finiteFloor = energy(exactReference)
check(learnedDistance < uniformDistance) { "did not beat uniform" }
val reversePaths = model.reversePaths(24, seed = 91)
showTorusReverseFigure(torus, training, generated, reversePaths)

// Exact u marginal: integrate v; compare on the same wrapped domain.
val generatedDensity = angularHistogram(generated)
val xs = generatedDensity.x
val integration = 96
val analyticDensity = DensityCurve(
    xs,
    xs.map { u ->
        (0 until integration).sumOf { j ->
            val v = -PI + (j + 0.5) * 2.0 * PI / integration
            target.density(doubleArrayOf(u, v))
        } * (2.0 * PI / integration)
    },
)
val secondPeak = generatedDensity.peakBetween(0.6, 1.9)
val exactPeak = analyticDensity.peakBetween(0.6, 1.9)
val tail = generatedDensity.tailMass(2.4)
val exactTail = analyticDensity.tailMass(2.4)
val peakComparison = "${secondPeak.f3} / ${exactPeak.f3}"
val tailComparison = "${tail.f3} / ${exactTail.f3}"
val chart = Chart(
    title = "Angular marginal · exact curve and generated histogram",
    xLabel = "u (wrapped radians)",
    yLabel = "density",
).densityComparison(analyticDensity, generatedDensity)
showChart(chart, channel = "density")

manifoldMetrics(
    "metrics",
    "held-out geodesic energy · 300 target draws · lower is better",
    "splitting SDE (8 refinements)" to learnedDistance.f5,
    "splitting ODE (8 refinements)" to odeDistance.f5,
    "exact uniform baseline" to uniformDistance.f5,
    "independent exact-target pair" to finiteFloor.f5,
    "second-mode peak: generated / exact" to peakComparison,
    "tail mass |u| > 2.4: generated / exact" to tailComparison,
    "denoising loss" to model.loss(200).f4,
    "parameters" to "${model.parameterCount}",
)
println("torus $learnedDistance / $uniformDistance")
