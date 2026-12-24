# Field Document: manifold_diffusion

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 2 · Sphere reverse diffusion vs flat flow

<!-- field-box id="md_sphere" index="0" -->

```edn [field-box id="md_sphere" role="properties"]
{"id" "md_sphere" "index" 0 "name" "2 · Sphere reverse diffusion vs flat flow" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 · Sphere reverse diffusion vs flat flow" "_tombstone" false "frame" #afield/rect [510.0 50.0 430.0 120.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "md_sphere_code_.kt" "lines" 170 "characters" 4715 "sha256" "de9c2de9cc8a34429c1eb8c01ba7b1012b60b2faa8187d1654e2c5dc965bea41"}]}
```

```kotlin [field-property box="md_sphere" name="code" path="md_sphere_code_.kt"]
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
```

## 2. 1 · Forward splitting on two manifolds

<!-- field-box id="md_forward" index="1" -->

```edn [field-box id="md_forward" role="properties"]
{"id" "md_forward" "index" 1 "name" "1 · Forward splitting on two manifolds" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 · Forward splitting on two manifolds" "_tombstone" false "frame" #afield/rect [50.0 50.0 430.0 120.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "md_forward_code_.kt" "lines" 176 "characters" 4071 "sha256" "1a94d50b9acab4027da064cad0d2eda9c9c169678a341a199bc6775556fd79ee"}]}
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
    line.thickness = 0.8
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
val trail = vec(0.62, 0.67, 0.72, 0.32)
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
        opacity = 0.14,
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
        opacity = 0.14,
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
    violet: initial target draws · grey: paths · cyan: terminal points
    maximum terminal residual: sphere $sphereError · torus $torusError
    ~~~""".trimIndent(),
)
println(
    "forward: sphere $sphereError · torus $torusError",
)
```

## 3. 3 · Torus samples against an exact density

<!-- field-box id="md_torus" index="2" -->

```edn [field-box id="md_torus" role="properties"]
{"id" "md_torus" "index" 2 "name" "3 · Torus samples against an exact density" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 · Torus samples against an exact density" "_tombstone" false "frame" #afield/rect [50.0 250.0 430.0 120.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "md_torus_code_.kt" "lines" 191 "characters" 4803 "sha256" "6f993c83d546ce60a895a25bb0e198eac23c15d44b0a509434333c36cc6ad4be"}]}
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
```

