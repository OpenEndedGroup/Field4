# Field Document: manifold_diffusion

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 2 · Sphere reverse diffusion vs flat flow

<!-- field-box id="md_sphere" index="0" -->

```edn [field-box id="md_sphere" role="properties"]
{"id" "md_sphere" "index" 0 "name" "2 · Sphere reverse diffusion vs flat flow" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 · Sphere reverse diffusion vs flat flow" "_tombstone" false "frame" #afield/rect [510.0 50.0 430.0 120.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "md_sphere_code_.kt" "lines" 87 "characters" 2651 "sha256" "a43676befb7294c02e7e75c96d484b9ed18b78ed8f8fbf036fd3cb025a30256e"}]}
```

```kotlin [field-property box="md_sphere" name="code" path="md_sphere_code_.kt"]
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
```

## 2. 1 · Forward splitting on two manifolds

<!-- field-box id="md_forward" index="1" -->

```edn [field-box id="md_forward" role="properties"]
{"id" "md_forward" "index" 1 "name" "1 · Forward splitting on two manifolds" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 · Forward splitting on two manifolds" "_tombstone" false "frame" #afield/rect [50.0 50.0 430.0 120.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "md_forward_code_.kt" "lines" 64 "characters" 1531 "sha256" "5edb4c0936e6dd9b90c641541e88be289028e7e89ca99166690b06505a1a8952"}]}
```

```kotlin [field-property box="md_forward" name="code" path="md_forward_code_.kt"]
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
```

## 3. 3 · Torus samples against an exact density

<!-- field-box id="md_torus" index="2" -->

```edn [field-box id="md_torus" role="properties"]
{"id" "md_torus" "index" 2 "name" "3 · Torus samples against an exact density" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 · Torus samples against an exact density" "_tombstone" false "frame" #afield/rect [50.0 250.0 430.0 120.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "md_torus_code_.kt" "lines" 89 "characters" 2984 "sha256" "c8b23e174eb01ea109b8453c6235f4d306a6d8dafe5fdcba85b5160dfa01477d"}]}
```

```kotlin [field-property box="md_torus" name="code" path="md_torus_code_.kt"]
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
```

