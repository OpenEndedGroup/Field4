# Field Document: gp_uncertainty

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 3 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. 1 - Epistemic shrinks, aleatoric stays

<!-- field-box id="gp_two_uncertainties" index="0" -->

### Narrative

From `code`

Move the slider to add measurements (noise 0.25, none in the middle gap). The blue band
(the function) collapses where they land; the orange band (a new measurement) cannot
narrow below the noise.

```edn [field-box id="gp_two_uncertainties" role="properties"]
{"id" "gp_two_uncertainties" "index" 0 "name" "1 - Epistemic shrinks, aleatoric stays" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "1 - Epistemic shrinks, aleatoric stays" "_tombstone" false "frame" #afield/rect [60.0 40.0 340.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "gp_two_uncertainties_code_.kt" "lines" 49 "characters" 1805 "sha256" "f6f75a36aaee4c1535f5e8210f7b4c9ed0b352fe4d9d68c72185699b88994c85"}]}
```

```kotlin [field-property box="gp_two_uncertainties" name="code" path="gp_two_uncertainties_code_.kt"]
/*
Move the slider to add measurements (noise 0.25, none in the middle gap). The blue band
(the function) collapses where they land; the orange band (a new measurement) cannot
narrow below the noise.
*/
val noise = 0.25
val grid = DoubleArray(201) { -2.0 + 4.0 * it / 200 }
var count = 8

fun plot(line: FLine) = line.transform { vec(it.x * 150, -it.y * 120, 0) }

fun redraw() {
    val rng = java.util.Random(11)
    val xs = DoubleArray(count) { if (it % 2 == 0) -1.9 + 1.3 * rng.nextDouble() else 0.6 + 1.3 * rng.nextDouble() }
    val ys = DoubleArray(count) { sin(2 * xs[it]) + noise * rng.nextGaussian() }
    val function = gp1D(xs, ys, kernel = GpKernels.rbf(lengthScale = 0.5), noiseStd = noise).posterior(grid)
    val measurement = function.withObservationNoise(DoubleArray(grid.size) { noise })
    fun band(joint: GpJoint, c: Vector4f) = joint.intervalFLines(grid).toList().map {
        plot(it).apply {
            color = c
            thickness = 2.0
        }
    }
    val mean = plot(function.meanFLine(grid)).apply {
        color = vec(1, 0.5, 0.2, 1)
        thickness = 2.5
    }
    val dots = plot(FLine().apply { xs.indices.forEach { moveTo(xs[it], ys[it]) } }).apply {
        stroked = false
        pointed = true
        pointSize = 3.0
        color = vec(1, 1, 1, 1)
    }
    val frame = plot(FLine().rect(-2.0, -2.2, 4.0, 4.4)).apply { color = vec(0.3, 0.3, 0.3, 1) }
    lines(
        [frame] + band(measurement, vec(1, 0.5, 0.2, 0.45)) + band(function, vec(0.3, 0.65, 0.9, 1)) + mean + dots,
        w = 640.0,
        h = 380.0,
        fitToSize = true,
    )
}

controlGroup("controls") {
    slider("measurements", min = 2.0, max = 120.0, initialValue = count.toDouble()) {
        count = it.roundToInt()
        redraw()
    }.set(count.toDouble())
}
redraw()
```

## 2. 2 - Split conformal around the GP

<!-- field-box id="gp_conformal" index="1" -->

### Narrative

From `code`

Noise grows away from the centre but the GP assumes it constant. The orange lines are the
GP-shaped conformal interval calibrated on 60 held-out points; green test points are
inside, red outside. Move alpha and read the measured coverage.

```edn [field-box id="gp_conformal" role="properties"]
{"id" "gp_conformal" "index" 1 "name" "2 - Split conformal around the GP" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "2 - Split conformal around the GP" "_tombstone" false "frame" #afield/rect [1200.0 40.0 340.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "gp_conformal_code_.kt" "lines" 59 "characters" 2141 "sha256" "74a34e5257726de47f86c97a33580664fcc556bb26c35cf194a976b1b10dd2b7"}]}
```

```kotlin [field-property box="gp_conformal" name="code" path="gp_conformal_code_.kt"]
/*
Noise grows away from the centre but the GP assumes it constant. The orange lines are the
GP-shaped conformal interval calibrated on 60 held-out points; green test points are
inside, red outside. Move alpha and read the measured coverage.
*/
val rng = java.util.Random(21)
fun measure(count: Int): Pair<DoubleArray, DoubleArray> {
    val xs = DoubleArray(count) { -2.0 + 4.0 * rng.nextDouble() }
    return xs to DoubleArray(count) { sin(2 * xs[it]) + (0.05 + 0.3 * abs(xs[it])) * rng.nextGaussian() }
}
val (trainX, trainY) = measure(20)
val (calX, calY) = measure(60)
val (testX, testY) = measure(400)
val gp = gp1D(trainX, trainY, kernel = GpKernels.rbf(lengthScale = 0.6), noiseStd = 0.3)
val grid = DoubleArray(201) { -2.0 + 4.0 * it / 200 }
var alpha = 0.1

fun plot(line: FLine) = line.transform { vec(it.x * 150, -it.y * 100, 0) }

fun redraw() {
    val c = gp.conformal(calX, calY, alpha, noiseStd = 0.3)
    fun edge(sign: Double) = plot(
        FLine().apply {
            grid.forEachIndexed { i, x ->
                val y = gp.mean(x) + sign * c.halfWidth(x)
                if (i == 0) moveTo(x, y) else lineTo(x, y)
            }
        },
    ).apply { color = vec(1, 0.5, 0.2, 0.7) }
    fun dots(inside: Boolean, rgb: Vector4f) = plot(
        FLine().apply {
            testX.indices.filter { c.covers(testX[it], testY[it]) == inside }.forEach { moveTo(testX[it], testY[it]) }
        },
    ).apply {
        stroked = false
        pointed = true
        pointSize = 2.0
        color = rgb
    }
    val frame = plot(FLine().rect(-2.0, -3.0, 4.0, 6.0)).apply { color = vec(0.3, 0.3, 0.3, 1) }
    lines(
        [frame, edge(-1.0), edge(1.0), dots(true, vec(0.4, 0.8, 0.4, 0.8)), dots(false, vec(1, 0.3, 0.3, 1))],
        w = 640.0,
        h = 420.0,
        fitToSize = true,
    )
    display(
        "coverage",
        "<div>target ${(100 * (1 - alpha)).f0}%, measured ${(100 * c.coverage(testX, testY)).f1}% on 400 test points</div>",
    )
}

controlGroup("controls") {
    slider("alpha", min = 0.02, max = 0.5, initialValue = alpha) {
        alpha = it
        redraw()
    }.set(alpha)
}
redraw()
```

## 3. 3 - How much reserve to hold

<!-- field-box id="gp_reserve" index="2" -->

### Narrative

From `code`

Expected cost of holding reserve r against a GP forecast of wind at hour 20. Reserve costs
1 per unit, each unit short costs `penalty`. The orange dot is the best reserve under the
whole predictive distribution; the white dot is what a single fit would choose.

```edn [field-box id="gp_reserve" role="properties"]
{"id" "gp_reserve" "index" 2 "name" "3 - How much reserve to hold" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "3 - How much reserve to hold" "_tombstone" false "frame" #afield/rect [2400.0 40.0 340.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "gp_reserve_code_.kt" "lines" 55 "characters" 2135 "sha256" "1c760d32709ae712b11291ba63e0ad60e1a3c37cf07539bdaa6b7ee7a2e96f34"}]}
```

```kotlin [field-property box="gp_reserve" name="code" path="gp_reserve_code_.kt"]
/*
Expected cost of holding reserve r against a GP forecast of wind at hour 20. Reserve costs
1 per unit, each unit short costs `penalty`. The orange dot is the best reserve under the
whole predictive distribution; the white dot is what a single fit would choose.
*/
val hours = doubleArrayOf(4.0, 7.0, 9.0, 12.0, 14.0, 16.0, 17.0)
val wind = doubleArrayOf(6.1, 5.2, 5.8, 4.1, 3.7, 3.9, 3.0)
val gp = gp1D(hours, wind, kernel = GpKernels.rbf(lengthScale = 4.0, variance = 4.0), mean = { 4.5 }, noiseStd = 0.4)
val forecast = gp.predictObservation(doubleArrayOf(20.0), noiseStd = 0.4)
val demand = 6.0
val rng = java.util.Random(8)
val shortfall = DoubleArray(20000) { demand - (forecast.mean + sqrt(forecast.variance) * rng.nextGaussian()) }
val reserves = DoubleArray(161) { 8.0 * it / 160 }
var penalty = 6.0

fun plot(line: FLine) = line.transform { vec(it.x * 80, -it.y * 30, 0) }

fun redraw() {
    fun cost(r: Double) = r + penalty * shortfall.sumOf { max(0.0, it - r) } / shortfall.size
    val best = reserves.minBy { cost(it) }
    val oneFit = demand - forecast.mean
    val curve = plot(
        FLine().apply {
            reserves.forEachIndexed { i, r -> if (i == 0) moveTo(r, cost(r)) else lineTo(r, cost(r)) }
        },
    ).apply {
        color = vec(1, 0.5, 0.2, 1)
        thickness = 2.5
    }
    fun marker(r: Double, c: Vector4f) = plot(FLine().moveTo(r, cost(r))).apply {
        stroked = false
        pointed = true
        pointSize = 5.0
        color = c
    }
    val axis = plot(FLine().moveTo(0.0, 0.0).lineTo(8.0, 0.0)).apply { color = vec(0.4, 0.4, 0.4, 1) }
    lines(
        [axis, curve, marker(best, vec(1, 0.5, 0.2, 1)), marker(oneFit, vec(1, 1, 1, 1))],
        w = 640.0,
        h = 420.0,
        fitToSize = true,
    )
    display(
        "decision",
        "<div>one fit: reserve ${oneFit.f2}, cost ${cost(oneFit).f2}<br>whole distribution: reserve ${best.f2}, cost ${cost(best).f2}</div>",
    )
}

controlGroup("controls") {
    slider("penalty per unit short", min = 1.5, max = 20.0, initialValue = penalty) {
        penalty = it
        redraw()
    }.set(penalty)
}
redraw()
```

