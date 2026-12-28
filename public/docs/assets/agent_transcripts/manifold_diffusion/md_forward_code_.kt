import afield.ai.learning.*
import kotlin.random.Random

val schedule = SplittingSchedule(
    steps = 24,
    totalTime = 3.0,
    friction = 0.8,
    noise = 0.65,
)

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

showForwardSplittingFigure(
    sphere,
    sphereStarts,
    spherePaths,
    torus,
    torusStarts,
    torusPaths,
)

val sphereError = spherePaths.maxOf { path ->
    maximumConstraintError(sphere, path.map { it.point })
}
val torusError = torusPaths.maxOf { path ->
    maximumConstraintError(torus, path.map { it.point })
}
manifoldMetrics(
    "checks",
    "24 paths per manifold · 24 split intervals per path",
    "violet target · gold paths · cyan endpoints" to "",
    "max residual: sphere $sphereError · torus $torusError" to "",
)
println(
    "forward: sphere $sphereError · torus $torusError",
)
