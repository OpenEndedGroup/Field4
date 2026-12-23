# Field Document: walk_on_spheres_coupled

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 4 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. independent vs coupled

<!-- field-box id="c985cb1b-5659-41f0-8e2f-e7b00522f4d0" index="0" -->

```edn [field-box id="c985cb1b-5659-41f0-8e2f-e7b00522f4d0" role="properties"]
{"id" "c985cb1b-5659-41f0-8e2f-e7b00522f4d0" "index" 0 "name" "independent vs coupled" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "independent vs coupled" "_tombstone" false "frame" #afield/rect [0.0 0.0 180.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "c985cb1b-5659-41f0-8e2f-e7b00522f4d0_code_.kt" "lines" 82 "characters" 3250 "sha256" "3eaa25757de7f8c3d9eb4ca1c744ae5c7b34dbb48328e12f63df5bd18076173c"}]}
```

```kotlin [field-property box="c985cb1b-5659-41f0-8e2f-e7b00522f4d0" name="code" path="c985cb1b-5659-41f0-8e2f-e7b00522f4d0_code_.kt"]
import afield.simulation.pde.*

fun ring(cx: Double, cy: Double, r: Double) =
    FLine().also { f ->
        for (k in 0..64) {
            val a = 2 * PI * k / 64
            if (k == 0) f.moveTo(cx + r * cos(a), cy + r * sin(a)) else f.lineTo(cx + r * cos(a), cy + r * sin(a))
        }
    }

val boundary = WosBoundary.pieces(
    [
        FLine().moveTo(-1, 1).lineTo(1, 1) to 1.0,
        FLine().moveTo(-1, -1).lineTo(1, -1) to -1.0,
        FLine().moveTo(-1, -1).lineTo(-1, 1) to 0.0,
        FLine().moveTo(1, -1).lineTo(1, 1) to 0.0,
        ring(0.35, -0.2, 0.28) to 1.0,
        ring(-0.45, 0.4, 0.15) to -1.0,
    ],
)
val walks = CoupledWalks(WalkOnSpheres(boundary, epsilon = 0.005))

// a 64 x 64 grid of query points over the square
val n = 64
val xs = DoubleArray(n * n) { -1 + (it % n + 0.5) * 2.0 / n }
val ys = DoubleArray(n * n) { -1 + (it / n + 0.5) * 2.0 / n }

// the same 16 walks per point, independent and coupled in 0.25-wide clusters
val independent = walks.solve(xs, ys, walks = 16, coupled = false)
val coupled = walks.solve(xs, ys, walks = 16, clusterSize = 0.25)
// coupled again, with as many walks as the independent steps would pay for
val sameCostWalks = (16.0 * independent.steps / coupled.steps).toInt()
val sameCost = walks.solve(xs, ys, walks = sameCostWalks, clusterSize = 0.25, seed = 7)
// the reference: 1024 coupled walks per point, from a different seed
val reference = walks.solve(xs, ys, walks = 1024, clusterSize = 0.25, seed = 99)

fun rmse(a: DoubleArray) = sqrt(a.indices.sumOf { (a[it] - reference.values[it]).let { e -> e * e } } / a.size)
// error in the difference between horizontal neighbours: how speckled the picture is
fun speckle(a: DoubleArray): Double {
    var s = 0.0
    var count = 0
    for (i in a.indices) if (i % n < n - 1) {
        val e = (a[i + 1] - a[i]) - (reference.values[i + 1] - reference.values[i])
        s += e * e
        count++
    }
    return sqrt(s / count)
}

// side by side, with a blank column between: independent, coupled, coupled at the same cost
fun row(vararg images: DoubleArray, gap: Double = 0.0) =
    Array(n) { r ->
        images.flatMap { img -> (0 until n).map { img[r * n + it] } + List(3) { gap } }.dropLast(3).toDoubleArray()
    }
showHeatmap(
    row(independent.values, coupled.values, sameCost.values),
    colormap = "coolwarm",
    channel = "solution",
    width = 900,
    vmin = -1.0,
    vmax = 1.0,
    smooth = false,
)
val err = { a: DoubleArray -> DoubleArray(a.size) { a[it] - reference.values[it] } }
showHeatmap(
    row(err(independent.values), err(coupled.values), err(sameCost.values)),
    colormap = "coolwarm",
    channel = "error",
    width = 900,
    vmin = -0.4,
    vmax = 0.4,
    smooth = false,
)
markdown(
    "numbers",
    """
    | | walks per point | RMS error | neighbour-difference error | walk steps |
    |---|---|---|---|---|
    | independent | 16 | ${rmse(independent.values).f3} | ${speckle(independent.values).f3} | ${independent.steps} |
    | coupled | 16 | ${rmse(coupled.values).f3} | ${speckle(coupled.values).f3} | ${coupled.steps} |
    | coupled, same cost | $sameCostWalks | ${rmse(sameCost.values).f3} | ${speckle(sameCost.values).f3} | ${sameCost.steps} |""".trimIndent(),
)
```

## 2. walks merging

<!-- field-box id="34666f8a-b46c-40ee-bae5-6d49f5f9930f" index="1" -->

```edn [field-box id="34666f8a-b46c-40ee-bae5-6d49f5f9930f" role="properties"]
{"id" "34666f8a-b46c-40ee-bae5-6d49f5f9930f" "index" 1 "name" "walks merging" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "walks merging" "_tombstone" false "frame" #afield/rect [220.0 0.0 180.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "34666f8a-b46c-40ee-bae5-6d49f5f9930f_code_.kt" "lines" 105 "characters" 4108 "sha256" "cc2f38f258efed0fb9b7ea2ea6dd6e19dfb349b819c2c372dae2a7632eaf8d4b"}]}
```

```kotlin [field-property box="34666f8a-b46c-40ee-bae5-6d49f5f9930f" name="code" path="34666f8a-b46c-40ee-bae5-6d49f5f9930f_code_.kt"]
import afield.graphics.render.color
import afield.graphics.render.thickness
import afield.simulation.pde.*
import kotlin.random.Random

fun ring(cx: Double, cy: Double, r: Double) =
    FLine().also { f ->
        for (k in 0..64) {
            val a = 2 * PI * k / 64
            if (k == 0) f.moveTo(cx + r * cos(a), cy + r * sin(a)) else f.lineTo(cx + r * cos(a), cy + r * sin(a))
        }
    }

// the square from the top of the page
val boundary = WosBoundary.pieces(
    [
        FLine().moveTo(-1, 1).lineTo(1, 1) to 1.0,
        FLine().moveTo(-1, -1).lineTo(1, -1) to -1.0,
        FLine().moveTo(-1, -1).lineTo(-1, 1) to 0.0,
        FLine().moveTo(1, -1).lineTo(1, 1) to 0.0,
        ring(0.35, -0.2, 0.28) to 1.0,
        ring(-0.45, 0.4, 0.15) to -1.0,
    ],
)
val coupled = CoupledWalks(WalkOnSpheres(boundary, epsilon = 0.01))

// one cluster: a 4 x 4 patch of query points, 0.15 apart
val xs = DoubleArray(16) { -0.42 + 0.15 * (it % 4) }
val ys = DoubleArray(16) { -0.62 + 0.15 * (it / 4) }

val s = 200.0
fun at(x: Double, y: Double) = vec(x * s, -y * s)
fun tint(v: Double) =
    if (v > 0.5) vec(0.80, 0.20, 0.15, 1.0) else if (v < -0.5) vec(0.13, 0.35, 0.75, 1.0) else vec(0.5, 0.5, 0.5, 1.0)
fun dot(x: Double, y: Double, r: Double, c: Vec4) = ring(at(x, y).x.d, at(x, y).y.d, r).also {
    it.color = c
    it.filled = true
}

val walls = ArrayList<FLine>()
walls += FLine().moveTo(at(-1.0, 1.0)).lineTo(at(1.0, 1.0)).also { it.color = tint(1.0) }
walls += FLine().moveTo(at(-1.0, -1.0)).lineTo(at(1.0, -1.0)).also { it.color = tint(-1.0) }
walls += FLine().moveTo(at(-1.0, -1.0)).lineTo(at(-1.0, 1.0)).also { it.color = tint(0.0) }
walls += FLine().moveTo(at(1.0, -1.0)).lineTo(at(1.0, 1.0)).also { it.color = tint(0.0) }
walls +=
    ring(0.35 * s, 0.2 * s, 0.28 * s).also {
        it.color = tint(1.0)
        it.filled = true
    }
walls +=
    ring(-0.45 * s, -0.4 * s, 0.15 * s).also {
        it.color = tint(-1.0)
        it.filled = true
    }
walls.forEach { it.thickness = 3.0 }

val palette = [vec(1.0, 0.85, 0.3, 0.9), vec(0.4, 0.9, 0.6, 0.9), vec(0.9, 0.5, 1.0, 0.9), vec(0.4, 0.8, 1.0, 0.9)]
val random = Random(4)
var paths = coupled.trace(xs, ys, random)
var round = 0
var last = System.nanoTime()

// which walk walker i rides on: follow its merges to the one that is still going
fun root(i: Int): Int {
    var p = i
    while (paths[p].mergedInto >= 0) p = paths[p].mergedInto
    return p
}

// One round of all the walks every 0.35 s. A walk that merges ends at a white dot on its partner;
// the dot at the head of each walk still going grows with the number of walkers riding on it.
loop {
    val rounds = paths.maxOf { it.xs.size }
    if (System.nanoTime() - last > 0.35e9) {
        last = System.nanoTime()
        round++
        if (round > rounds + 6) {
            paths = coupled.trace(xs, ys, random)
            round = 0
        }
    }
    val picture = ArrayList<FLine>(walls)
    var going = 0
    for ((i, p) in paths.withIndex()) {
        val k = minOf(round, p.xs.size - 1)
        val line = FLine().moveTo(at(p.xs[0], p.ys[0]))
        for (j in 1..k) line.lineTo(at(p.xs[j], p.ys[j]))
        line.color = palette[i % palette.size]
        line.thickness = 1.5
        picture += line
        val ended = round >= p.xs.size - 1
        if (ended && p.mergedInto >= 0) picture += dot(p.xs[k], p.ys[k], 3.0, vec(1.0, 1.0, 1.0, 1.0))
        else if (ended) picture += dot(p.xs[k], p.ys[k], 6.0, tint(p.value))
        else {
            going++
            // walkers already merged into this one by now
            val riders = paths.indices.count { root(it) == i && paths[it].xs.size - 1 <= round }
            picture += dot(p.xs[k], p.ys[k], 3.0 + 1.5 * riders, palette[i % palette.size])
        }
    }
    for (i in xs.indices) picture += dot(xs[i], ys[i], 2.0, vec(1.0, 1.0, 1.0, 0.6))
    lines(picture, channel = "cluster", w = 420.0, h = 420.0)
    val merged = paths.count { it.mergedInto >= 0 && it.xs.size - 1 <= round }
    markdown("summary", "round $round · 16 walks started · $merged merged · $going still walking")
}
```

## 3. error vs cost

<!-- field-box id="a752fad7-7555-49dc-aa57-3f449a55d62d" index="2" -->

```edn [field-box id="a752fad7-7555-49dc-aa57-3f449a55d62d" role="properties"]
{"id" "a752fad7-7555-49dc-aa57-3f449a55d62d" "index" 2 "name" "error vs cost" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "error vs cost" "_tombstone" false "frame" #afield/rect [440.0 0.0 180.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "a752fad7-7555-49dc-aa57-3f449a55d62d_code_.kt" "lines" 48 "characters" 1665 "sha256" "e4d55459612279c7465f45d9b33f786570a37fc75867e4397c0566d0df5d7bac"}]}
```

```kotlin [field-property box="a752fad7-7555-49dc-aa57-3f449a55d62d" name="code" path="a752fad7-7555-49dc-aa57-3f449a55d62d_code_.kt"]
import afield.simulation.pde.*

// harmonic data on the unit disk, so the exact answer is known everywhere
val u = { x: Double, y: Double -> x * x - y * y + 0.5 * x }
val n = 128
val disk = WosBoundary.polygon(
    DoubleArray(n) { cos(2 * PI * it / n) },
    DoubleArray(n) { sin(2 * PI * it / n) },
    u,
)
val walks = CoupledWalks(WalkOnSpheres(disk, epsilon = 1e-3))

// a 16 x 16 grid of points over the middle of the disk
val xs = DoubleArray(256) { -0.6 + 0.08 * (it % 16) }
val ys = DoubleArray(256) { -0.6 + 0.08 * (it / 16) }

// for each walk count, RMS error over the grid and steps per point, both averaged over 6 runs
fun curve(coupled: Boolean): Pair<List<Double>, List<Double>> {
    val cost = ArrayList<Double>()
    val error = ArrayList<Double>()
    for (count in [4, 8, 16, 32, 64, 128]) {
        var se = 0.0
        var steps = 0L
        for (run in 0 until 6) {
            val r = walks.solve(xs, ys, count, clusterSize = 0.32, coupled = coupled, seed = 10L + run)
            steps += r.steps
            se += xs.indices.sumOf { (r.values[it] - u(xs[it], ys[it])).let { e -> e * e } }
        }
        cost += steps / 6.0 / xs.size
        error += sqrt(se / 6 / xs.size)
    }
    return cost to error
}
val (ic, ie) = curve(coupled = false)
val (cc, ce) = curve(coupled = true)

val chart = Chart(
    title = "Error against cost, 256 points on the unit disk",
    xLabel = "walk steps per point",
    yLabel = "RMS error",
)
chart.xKind = ScaleKind.LOG
chart.yKind = ScaleKind.LOG
chart.line("independent", ic, ie)
chart.points("independent", ic, ie)
chart.line("coupled", cc, ce)
chart.points("coupled", cc, ce)
showChart(chart)
```

## 4. heat, moving walls

<!-- field-box id="ed285268-9d20-4246-b275-e022aae890d4" index="3" -->

```edn [field-box id="ed285268-9d20-4246-b275-e022aae890d4" role="properties"]
{"id" "ed285268-9d20-4246-b275-e022aae890d4" "index" 3 "name" "heat, moving walls" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "heat, moving walls" "_tombstone" false "frame" #afield/rect [660.0 0.0 180.0 60.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "ed285268-9d20-4246-b275-e022aae890d4_code_.kt" "lines" 52 "characters" 2485 "sha256" "265f5e6efe500f19aef3f2a506ad3e0209bc5a21ad861201e86591b3e54b6ffa"}]}
```

```kotlin [field-property box="ed285268-9d20-4246-b275-e022aae890d4" name="code" path="ed285268-9d20-4246-b275-e022aae890d4_code_.kt"]
import afield.simulation.pde.*

// The square [-1, 1]², its walls at a temperature that moves: a hot spot runs anticlockwise
// round the walls and a cold one clockwise. p is the distance along the walls, 0 to 8.
fun along(x: Double, y: Double) =
    if (y <= -0.999) x + 1 else if (x >= 0.999) 3 + y else if (y >= 0.999) 5 - x else 7 - y
fun spot(p: Double, centre: Double): Double {
    val d = ((p - centre) % 8 + 12) % 8 - 4 // signed distance round the loop
    return exp(-d * d / 0.15)
}
fun wall(x: Double, y: Double, t: Double) = spot(along(x, y), 1.2 * t) - spot(along(x, y), 4 - 0.8 * t)

val square =
    WosBoundary.polygon(doubleArrayOf(-1.0, 1.0, 1.0, -1.0), doubleArrayOf(-1.0, -1.0, 1.0, 1.0)) { _, _ -> 0.0 }
// starts cold-neutral (0) everywhere; heat diffuses in from the walls
val heat = HeatWalks(square, kappa = 0.15, boundaryValue = ::wall)

val n = 48
val xs = DoubleArray(n * n) { -1 + (it % n + 0.5) * 2.0 / n }
val ys = DoubleArray(n * n) { -1 + (it / n + 0.5) * 2.0 / n }

// the walls as a one-cell frame round the solved grid
fun framed(values: DoubleArray, t: Double) =
    Array(n + 2) { r ->
        DoubleArray(n + 2) { c ->
            val x = -1 + (c - 0.5) * 2.0 / n
            val y = -1 + (r - 0.5) * 2.0 / n
            if (r == 0 || c == 0 || r == n + 1 || c == n + 1) wall(x.coerceIn(-1.0, 1.0), y.coerceIn(-1.0, 1.0), t)
            else values[(r - 1) * n + (c - 1)]
        }
    }

// Each frame solves the whole grid afresh at time t: 8 independent walks per point beside coupled
// walks given the same number of steps.
var t = 0.5
var coupledWalks = 8
loop {
    val independent = heat.solve(xs, ys, t, walks = 8, coupled = false, seed = t.hashCode().toLong())
    val coupled = heat.solve(xs, ys, t, walks = coupledWalks, clusterSize = 0.25, seed = t.hashCode().toLong())
    // keep the coupled solve at the independent one's cost
    coupledWalks = (coupledWalks * independent.steps.toDouble() / coupled.steps).toInt().coerceIn(8, 256)
    val a = framed(independent.values, t)
    val b = framed(coupled.values, t)
    val both = Array(n + 2) { r -> a[r] + DoubleArray(3) + b[r] }
    showHeatmap(both, colormap = "coolwarm", channel = "heat", width = 820, vmin = -0.6, vmax = 0.6, smooth = false)
    markdown(
        "about",
        "t = ${t.f2} · left: 8 independent walks per point · right: $coupledWalks coupled walks per point, " +
            "same steps (${independent.steps} vs ${coupled.steps})",
    )
    t += 0.1
}
```

