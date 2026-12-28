import afield.ai.learning.*

val sphere = SphereManifold()
val target = SphereMixtureTarget(
    sphere,
    listOf(
        SphereMode(doubleArrayOf(0.0, 0.0, 1.0), 4.0),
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
    doubleArrayOf(it.x.toDouble(), it.y.toDouble(), it.z.toDouble())
}
val flatResidual = maximumConstraintError(sphere, flatArrays)
val projectedFlat = flatArrays.take(260).map { sphere.canonical(it) }
val flatDistance = energy(projectedFlat)

val reversePaths = model.reversePaths(28, seed = 90)
showSphereReverseComparison(
    sphere,
    training,
    generated,
    flatSamples,
    reversePaths,
)

val targetZ = training.sumOf { it[2] } / training.size
val sampleZ = generated.sumOf { it[2] } / generated.size
manifoldMetrics(
    "metrics",
    "held-out geodesic energy · 260 target draws · lower is better",
    "splitting SDE (8 refinements)" to learnedDistance.f5,
    "splitting ODE (8 refinements)" to odeDistance.f5,
    "exact uniform baseline" to uniformDistance.f5,
    "projected Euclidean flow" to flatDistance.f5,
    "independent exact-target pair" to finiteFloor.f5,
    "mean z: target / generated" to "${targetZ.f4} / ${sampleZ.f4}",
    "maximum flat radial residual" to "${(100 * flatResidual).f2}%",
    "manifold residual" to "0",
    "denoising loss" to model.loss(200).f4,
    "parameters" to "${model.parameterCount}",
)
println(
    "sphere $learnedDistance / $uniformDistance; flat $flatResidual",
)
