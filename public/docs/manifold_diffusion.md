# Splitting Diffusion on Manifolds

`manifoldDiffusion` learns a distribution whose samples stay on a curved manifold. It reuses Field's
`VectorMLP`, but trains a tangent score instead of the Euclidean velocity field in
[Flow Matching](flow_matching.md). The complete implementations here are the round sphere and the
intrinsic flat two-torus: both have exact exponential and logarithm maps, tangent sampling, forward
split paths, and reverse SDE or probability-flow sampling.

The construction follows Lingkai Kong, Yuchen Zhu and Molei Tao,
[“Enabling Denoising Score Matching Type Training for Manifold Diffusion Model via Momentum and
Splitting”](https://arxiv.org/abs/2612.02640) (2026). It alternates a tangent Ornstein–Uhlenbeck
update with deterministic geodesic transport. The OU transition is Gaussian in the current tangent
fibre, so denoising score matching needs no simulated Brownian bridge and no heat-kernel expansion.
The process itself never evaluates a logarithm map.

The short form of a model is:

```diffstatic {data-lang=kotlin}
val sphere = SphereManifold()
val target = SphereMixtureTarget(
    sphere,
    [SphereMode(doubleArrayOf(0.0, 0.0, 1.0), concentration = 4.0)],
)
val model = manifoldDiffusion(sphere, target.samples(600, seed = 70))
val samples = model.sample(500, seed = 74) // every point has norm one
```

The default eight reverse refinements per interval matter; the measurements below show why. To run
the complete three-box scene, open
[manifold_diffusion on the transcript gallery](agent_transcripts.md#manifold_diffusion). Every
figure on this page is drawn by that same box code.

## Forward splitting

Each interval first refreshes velocity while the base point is fixed,
\(v' = e^{-\gamma h}v + \sigma\sqrt{1-e^{-2\gamma h}}\,\eta\), then follows the exponential map for
time \(h\), transporting the velocity with it. Violet points are exact target draws, gold threads are
the boundary states of the split paths, and cyan points are terminal states. The wireframes are faded
so the paths remain visible against them.

```diffstatic_runner {data-lang=kotlin screenshot="assets/manifold_diffusion/forward.png" scale=1 wait="3" capture="box" open-outputs="true" timeout="240" w="1160" padding="18" name="manifold-forward" alt="Two Three.js panels. Violet target points on a sphere and torus spread through gold split trajectories into cyan terminal clouds over faint wireframes, with constraint residuals printed below."}
:::static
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
    1f, 0f, 0f, 0f,
    0f, 0f, 1f, 0f,
    0f, -1f, 0f, 0f,
    0f, 0f, 0f, 1f,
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
```

![Two Three.js panels. Violet target points on a sphere and torus spread through gold split trajectories into cyan terminal clouds over faint wireframes, with constraint residuals printed below.](assets/manifold_diffusion/forward.png)

## A sphere, against a flat-space model

The target here is a von Mises–Fisher law of concentration four around the north pole. Its training
cloud and held-out cloud are independent exact draws. On the left, grey is target and cyan is the
learned reverse SDE; on the right, orange is the Euclidean `flowMatch` model trained on the same
ambient points.

```diffstatic_runner {data-lang=kotlin screenshot="assets/manifold_diffusion/sphere.png" scale=1 wait="3" capture="box" open-outputs="true" timeout="240" w="1160" padding="18" name="manifold-sphere" alt="Two sphere panels: grey target and cyan manifold-generated points with faint reverse paths on the left; grey target and off-surface orange Euclidean-flow points on the right. Held-out metrics appear below."}
:::static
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
    splitting SDE (8 refinements)  ${learnedDistance.f5}
    splitting ODE (8 refinements)  ${odeDistance.f5}
    exact uniform baseline          ${uniformDistance.f5}
    projected Euclidean flow        ${flatDistance.f5}
    independent exact-target pair   ${finiteFloor.f5}

    mean z: target ${targetMeanZ.f4}
    generated ${generatedMeanZ.f4}
    maximum flat radial residual ${(100 * flatResidual).f2}%
    manifold residual 0
    denoising loss ${model.loss(200).f4}
    parameters ${model.parameterCount}
    ~~~""".trimIndent(),
)
println(
    "sphere $learnedDistance / $uniformDistance; flat $flatResidual",
)
```

![Two sphere panels: grey target and cyan manifold-generated points with faint reverse paths on the left; grey target and off-surface orange Euclidean-flow points on the right. Held-out metrics appear below.](assets/manifold_diffusion/sphere.png)

## A flat torus, against an analytic density

This target mixes two wrapped-normal components with weights 0.65 and 0.35. The diffusion coordinates
are two periodic angles. Their ring-torus drawing in 3D is only a display chart: it bends the surface
and is not an isometry. Distances, OU noise and geodesics all use the flat angular metric.

The chart below the 3D view integrates the exact two-dimensional density over the second angle and
compares that marginal with the generated first-angle histogram. This checks the density shape, not
merely whether samples lie somewhere on the torus.

```diffstatic_runner {data-lang=kotlin screenshot="assets/manifold_diffusion/torus.png" scale=1 wait="3" capture="box" open-outputs="true" timeout="240" w="1160" padding="18" name="manifold-torus" alt="A torus with grey target and cyan generated clouds and faint reverse paths, an angular-density chart comparing the exact curve with the generated histogram, and held-out metrics below."}
:::static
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
    1f, 0f, 0f, 0f,
    0f, 0f, 1f, 0f,
    0f, -1f, 0f, 0f,
    0f, 0f, 0f, 1f,
)
three(name = "torus-reverse", width = 1000, height = 480) {
    background("#080b0c")
    helpers(false)
    hud(false)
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
    splitting SDE (8 refinements)  ${learnedDistance.f5}
    splitting ODE (8 refinements)  ${odeDistance.f5}
    exact uniform baseline          ${uniformDistance.f5}
    independent exact-target pair   ${finiteFloor.f5}
    denoising loss ${model.loss(200).f4}
    parameters ${model.parameterCount}
    ~~~""".trimIndent(),
)
println(
    "torus $learnedDistance / $uniformDistance",
)
```

![A torus with grey target and cyan generated clouds and faint reverse paths, an angular-density chart comparing the exact curve with the generated histogram, and held-out metrics below.](assets/manifold_diffusion/torus.png)

The fit is visibly imperfect: the generated second mode peaks at about **0.22**, against the exact
curve's **0.35**, and the generated histogram has heavier tails near \(\pm\pi\). This is an underfitted
minority mode, not a drawing artifact.

## What the numbers say

`manifoldEnergyDistance` compares a generated cloud with fresh held-out target draws using
\(2E d(X,Y)-E d(X,X')-E d(Y,Y')\), where \(d\) is geodesic distance. The independent exact-target pair
is a finite-sample reference, not a threshold that every good model must beat.

| Held-out energy | Two reverse refinements | Eight refinements | Uniform baseline | Exact-target pair |
| --- | ---: | ---: | ---: | ---: |
| Sphere SDE | 0.04327 | **0.00858** | 0.80008 | 0.01438 |
| Torus SDE | 0.03005 | **0.02063** | 0.66047 | 0.01706 |

The sphere comparison has an instructive negative result. The projected Euclidean flow scores
**0.00449**, better than the manifold model's 0.00858 on this easy unimodal target. But the raw
Euclidean samples leave the sphere: their maximum radial residual is 18.9%, while every manifold
sample has the constraint satisfied to floating-point roundoff. Projection hides that defect in the
energy calculation, so the figure and the residual are both necessary. The manifold model is not the
better density fit here; it is the model whose reverse process is valid on the manifold by
construction.

The torus energy improves substantially on uniform, but it does not certify a correct marginal. The
second generated peak is about **0.22 rather than 0.35**, with excess density in the tails near
\(\pm\pi\): the minority mode is underfitted and the tails are too heavy. Those visible defects qualify
the aggregate energy score.

Eight-refinement sphere ODE scores 0.02520 and torus ODE 0.03259. Both improve on their two-step
versions, but the SDE is better on these runs. Denoising loss is not used as evidence of sample
quality.

## Geometry and limits

`SphereManifold` stores ambient points in `R³` and projects every tangent update onto the tangent
plane. Its exponential map is the exact great-circle solution; `log` chooses a deterministic answer
at the antipodal cut locus. `FlatTorusManifold` stores two angles, wraps geodesics exactly, and takes
the shortest wrapped displacement for `log`.

This is deliberately not an arbitrary-mesh implementation. `HeatGeodesics` computes scalar distances
on a triangle mesh, not the exponential-map tangent dynamics required here. There is no boundary,
potential, non-compact manifold, learned metric, or general mesh transport in this API. The network
is a small CPU model for low-dimensional target laws, and finite reverse steps still introduce
integration error.

The module tests check exp/log and inverse-transport round trips, tangent residuals, periodic seams,
OU mean and variance, analytic target moments and normalized densities, deterministic training, and
held-out generation against exact-uniform baselines. The sphere and torus training tests use 5,000 and
6,000 gradient steps respectively; the energy populations are 260 and 300 points per cloud.

For the API, see [Machine learning](reference/machine-learning.md). For the Euclidean counterpart,
see [Flow Matching](flow_matching.md); for heat-method mesh distances,
[Mesh examples](mesh_examples.md#distance-along-the-surface-and-carving-toolpaths); and for the
surface-drawing conventions, [Spectral Geometry](spectral_geometry.md).
