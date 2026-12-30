# Field Document: vehicle_dynamics

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 11 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
```

## 1. grip, then drift: slip angles

<!-- field-box id="slip_trace" index="0" -->

```edn [field-box id="slip_trace" role="properties"]
{"id" "slip_trace" "index" 0 "name" "grip, then drift: slip angles" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "grip, then drift: slip angles" "_tombstone" false "frame" #afield/rect [560.0 260.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "slip_trace_code_.kt" "lines" 58 "characters" 1871 "sha256" "82a68f5169aba1495018de20d0c195bb4feabb4dd254fee4c04c39b0f83160e3"}]}
```

```kotlin [field-property box="slip_trace" name="code" path="slip_trace_code_.kt"]
import afield.simulation.vehicles.*

val car = Car()
car.place(speed = 8.0)
car.gear = 2
car.autoShift = false
val driver = DriftDriver()
val time = ArrayList<Double>()
val front = ArrayList<Double>()
val rear = ArrayList<Double>()
val drift = ArrayList<Double>()

// The same script as the drive below, stepped at the car's own 1 ms and sampled every 20 ms.
while (car.time < 12.0) {
    val t = car.time
    if (t < 2.0) {
        car.inputs.steer = 0.0
        car.inputs.throttle = 0.5
    } else if (t < 5.0) {
        car.inputs.steer = 0.08
        car.inputs.throttle = ((14.0 - car.speed) * 0.5 + 0.15).coerceIn(0.0, 1.0)
    } else if (!driver.drifting) {
        car.inputs.steer = 0.15
        car.inputs.throttle = 1.0
    }
    driver.drive(car, car.dt)
    car.step()
    if (time.isEmpty() || car.time - time.last() >= 0.02) {
        time += car.time
        front += abs(car.frontSlipAngle) * 180 / PI
        rear += abs(car.rearSlipAngle) * 180 / PI
        drift += abs(car.sideslip) * 180 / PI
    }
}

val peak = car.params.rearTire.lateral.peakSlip() * 180 / PI
val chart = Chart(title = "slip angles through the script", xLabel = "time (s)", yLabel = "degrees")
chart.width = 760.0
chart.height = 380.0
chart.line("front slip angle", time, front)
chart.line("rear slip angle", time, rear)
chart.line("drift angle", time, drift, thickness = 1.0)
chart.rule(peak, "peak of the slip-angle curve, " + peak.f1 + "°")
display("trace", chart)
val held = time.indices.filter { time[it] > 7.0 }
println(
    "from 7 s to 12 s: rear slip angle " +
        held.minOf { rear[it] }.f1 +
        "° to " +
        held.maxOf { rear[it] }.f1 +
        "°, front " +
        held.minOf { front[it] }.f1 +
        "° to " +
        held.maxOf { front[it] }.f1 +
        "°, drift angle " +
        held.map { drift[it] }.average().f1 +
        "° on average",
)
```

## 2. the car drives a plan

<!-- field-box id="plan_drive" index="1" -->

```edn [field-box id="plan_drive" role="properties"]
{"id" "plan_drive" "index" 1 "name" "the car drives a plan" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "the car drives a plan" "_tombstone" false "frame" #afield/rect [560.0 660.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "plan_drive_code_.kt" "lines" 130 "characters" 3581 "sha256" "348fd5520007d98d7656afa7228a011e46896a9e62eb74331812091072ee663d"}]}
```

```kotlin [field-property box="plan_drive" name="code" path="plan_drive_code_.kt"]
import afield.geometry.path.planning.*
import afield.simulation.vehicles.*

// An 80 x 48 m yard with two walls. The plan keeps 2.5 m from them, turns no tighter than 5 m and
// asks the tyres for at most 4 m/s² sideways.
fun wall(x0: Double, y0: Double, x1: Double, y1: Double) = fline {
    moveTo(x0, y0)
    lineTo(x1, y0)
    lineTo(x1, y1)
    lineTo(x0, y1)
    close()
}
val walls = [wall(25.0, 0.0, 28.0, 30.0), wall(52.0, 18.0, 55.0, 48.0)]
val world = FlatWorld(walls, 0.0, 0.0, 80.0, 48.0, clearance = 2.5)
val start = CarState(5.0, 5.0, 0.0, 5.0)
val goal = CarState(72.0, 42.0, PI / 2, 5.0)
val plan = planFlat(
    start,
    goal,
    world,
    r = 3,
    rho = 300.0,
    seed = 3L,
    iterations = 6000,
    maxEdge = 16.0,
    minSpeed = 3.0,
    maxSpeed = 7.0,
    speedLimit = 9.0,
    curvatureLimit = 1.0 / 5,
    lateralAccelerationLimit = 4.0,
)
val route = plan.toFLine(64)

// The Pacejka car, and a driver that steers it along the route at the speeds the plan asks for.
val car = Car()
val follower = PathFollower(route)
val view = CarView(car, scale = 10.0, follow = false)

// metres -> the drawing's pixels, the same mapping CarView uses with follow off
fun view(f: FLine) = f * vec(10.0, -10.0, 1.0)
val yard = view(wall(0.0, 0.0, 80.0, 48.0)).apply { color = vec(0.5, 0.5, 0.5, 1.0) }
val solid = walls.map {
    view(it).apply {
        filled = true
        stroked = false
        color = vec(0.55, 0.55, 0.6, 0.85)
    }
}
val tree = view(plan.treeFLine()).apply {
    color = vec(0.5, 0.7, 1.0, 0.2)
    thickness = 0.75
}
val planned = view(route).apply {
    color = vec(1.0, 0.85, 0.3, 0.9)
    thickness = 2.0
}

var worst = 0.0
var sumSq = 0.0
var samples = 0
var doneAt = -1.0

fun restart() {
    car.place(start.x, start.y, start.heading, start.speed)
    follower.reset()
    view.clear()
    worst = 0.0
    sumSq = 0.0
    samples = 0
    doneAt = -1.0
}

fun draw() {
    lines(
        *([yard] + solid + tree + planned + view.lines()).toTypedArray(),
        channel = "yard",
        framing = LinesFraming.fixed(-10.0, -490.0, 820.0, 500.0),
    )
    val rms = if (samples > 0) sqrt(sumSq / samples) else 0.0
    display(
        "readout",
        car.speed.f1 +
            " m/s, " +
            follower.distanceAlong.f0 +
            " of " +
            follower.length.f0 +
            " m; off the plan by " +
            follower.distanceTo(car.x, car.y).f2 +
            " m, worst " +
            worst.f2 +
            " m, rms " +
            rms.f2 +
            " m",
    )
}

restart()
println("plan: " + plan.path.size + " legs, " + plan.duration.f1 + " s, " + plan.tree.size + " tree edges")

// Twice real time: the car's 1 ms steps run for two seconds of its time per second of yours.
var clock = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    var left = (now - clock).coerceIn(0.0, 0.05) * 2
    clock = now
    while (left > 1e-9 && !follower.finished) {
        follower.drive(car, car.dt)
        car.step()
        val e = follower.distanceTo(car.x, car.y)
        worst = max(worst, e)
        sumSq += e * e
        samples++
        left -= car.dt
    }
    if (follower.finished && doneAt < 0) {
        doneAt = now
        println(
            "driven in " +
                car.time.f1 +
                " s; off the plan by at most " +
                worst.f2 +
                " m, rms " +
                sqrt(sumSq / samples).f2 +
                " m",
        )
    }
    if (doneAt > 0 && now - doneAt > 3.0) restart()
    view.record()
    draw()
}
```

## 3. engine torque and power

<!-- field-box id="torque_curve" index="2" -->

```edn [field-box id="torque_curve" role="properties"]
{"id" "torque_curve" "index" 2 "name" "engine torque and power" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "engine torque and power" "_tombstone" false "frame" #afield/rect [60.0 260.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "torque_curve_code_.kt" "lines" 27 "characters" 1041 "sha256" "333a1b7ca21d705f20fad3307b027ff708e6ff0a1eb085173c27f2332ab49c1c"}]}
```

```kotlin [field-property box="torque_curve" name="code" path="torque_curve_code_.kt"]
import afield.simulation.vehicles.*

val rpms = [1000.0, 2000.0, 3000.0, 4500.0, 5500.0, 6500.0, 7000.0]
val torques = [180.0, 260.0, 320.0, 360.0, 350.0, 300.0, 260.0].toMutableList()

fun draw() {
    val engine = TorqueCurve(rpms.zip(torques))
    val sweep = (0..120).map { 1000.0 + it * 6000.0 / 120 }
    val chart = Chart(title = "full throttle", xLabel = "engine speed (rpm)", yLabel = "torque (N·m), power (kW)")
    chart.width = 720.0
    chart.height = 380.0
    chart.line("torque, N·m", sweep, sweep.map { engine.torque(it) })
    chart.line("power, kW", sweep, sweep.map { engine.power(it) / 1000 })
    chart.points("curve points", rpms, torques, size = 4.0)
    chart.vrule(engine.peakPowerRpm(), "peak power " + (engine.power(engine.peakPowerRpm()) / 1000).f0 + " kW")
    display("engine", chart)
}

draw()
controlGroup {
    for (i in rpms.indices) {
        slider("torque at " + rpms[i].f0 + " rpm", 50.0, 600.0, step = 5.0, initialValue = torques[i]) {
            torques[i] = it
            draw()
        }
    }
}
```

## 4. slip ratio: the longitudinal curve

<!-- field-box id="slip_ratio" index="3" -->

```edn [field-box id="slip_ratio" role="properties"]
{"id" "slip_ratio" "index" 3 "name" "slip ratio: the longitudinal curve" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "slip ratio: the longitudinal curve" "_tombstone" false "frame" #afield/rect [60.0 460.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "slip_ratio_code_.kt" "lines" 28 "characters" 747 "sha256" "31a9df0edc37bfb8964a09811720352be6d494713c374234be428608f514f825"}]}
```

```kotlin [field-property box="slip_ratio" name="code" path="slip_ratio_code_.kt"]
import afield.simulation.vehicles.*

var b = 16.0
var d = 1.0

fun draw() {
    val mf = MagicFormula(b, 1.65, d, 0.3)
    val slip = (0..200).map { -1.0 + it / 100.0 }
    val chart = Chart(title = "force along the wheel", xLabel = "slip ratio κ", yLabel = "force / load")
    chart.width = 720.0
    chart.height = 380.0
    chart.line("Magic Formula", slip, slip.map { mf(it) })
    chart.vrule(mf.peakSlip(), "peak at κ = " + mf.peakSlip().f2)
    chart.vrule(-mf.peakSlip())
    display("slip ratio", chart)
}

draw()
controlGroup {
    slider("B  stiffness", 4.0, 40.0, step = 0.5, initialValue = b) {
        b = it
        draw()
    }
    slider("D  peak", 0.2, 1.6, step = 0.01, initialValue = d) {
        d = it
        draw()
    }
}
```

## 5. combined slip: the friction ellipse

<!-- field-box id="friction_ellipse" index="4" -->

```edn [field-box id="friction_ellipse" role="properties"]
{"id" "friction_ellipse" "index" 4 "name" "combined slip: the friction ellipse" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "combined slip: the friction ellipse" "_tombstone" false "frame" #afield/rect [1060.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "friction_ellipse_code_.kt" "lines" 20 "characters" 703 "sha256" "d62fa18019bc2ed422aae96056ea5b34ff0e2ca572901c0afdadebbb92b9767f"}]}
```

```kotlin [field-property box="friction_ellipse" name="code" path="friction_ellipse_code_.kt"]
import afield.simulation.vehicles.*

val tire = Tire()
val load = 4000.0
val chart = Chart(title = "combined slip at 4000 N", xLabel = "lateral force (N)", yLabel = "longitudinal force (N)")
chart.width = 560.0
chart.height = 520.0
val around = (0..96).map { it * 2 * PI / 96 }
chart.line(
    "friction ellipse",
    around.map { tire.maxFy(load) * cos(it) },
    around.map { tire.maxFx(load) * sin(it) },
    thickness = 1.0,
)
for (alpha in [0.02, 0.05, 0.1, 0.2]) {
    val kappas = (0..160).map { -0.5 + it / 160.0 }
    val forces = kappas.map { tire.force(it, alpha, load) }
    chart.line("slip angle " + alpha.f2, forces.map { it.second }, forces.map { it.first })
}
display("ellipse", chart)
```

## 6. replan with r and rho sliders

<!-- field-box id="plan_sliders" index="5" -->

```edn [field-box id="plan_sliders" role="properties"]
{"id" "plan_sliders" "index" 5 "name" "replan with r and rho sliders" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "replan with r and rho sliders" "_tombstone" false "frame" #afield/rect [60.0 660.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "plan_sliders_code_.kt" "lines" 65 "characters" 2346 "sha256" "a1f11bcfd32c5145ba216efacb99f4490646bc7c09495320b224dc3da400a19f"}]}
```

```kotlin [field-property box="plan_sliders" name="code" path="plan_sliders_code_.kt"]
import afield.geometry.path.planning.*

// Walls come from rectangles and ellipses on the drawing layer (Alt+D) inside the 500 px square
// below this box's top-left corner, at 50 px per planning unit; with none drawn, these two.
fun wall(x0: Double, y0: Double, x1: Double, y1: Double) = fline {
    moveTo(x0, y0)
    lineTo(x1, y0)
    lineTo(x1, y1)
    lineTo(x0, y1)
    close()
}
val drawn =
    notation.shapes
        .map { mark ->
            (mark.toFLine() - vec(frame.x, frame.y, 0.0)) * vec(1.0 / 50, -1.0 / 50, 1.0) + vec(0.0, 10.0, 0.0)
        }
        .filter { f -> f.nodes.all { n -> n.toOrNull == null || (n.to.x in 0f..10f && n.to.y in 0f..10f) } }
val walls = drawn.ifEmpty { [wall(3.0, 0.0, 3.6, 6.5), wall(6.4, 3.5, 7.0, 10.0)] }
val world = FlatWorld(walls, 0.0, 0.0, 10.0, 10.0, clearance = 0.3)
val start = CarState(1.0, 1.0, PI / 2, 0.5)
val goal = CarState(9.0, 9.0, PI / 2, 0.5)

// planning units -> drawing units, with y up
fun view(f: FLine) = f * vec(50.0, -50.0, 1.0)

var order = 3
var rho = 1.0

fun replan() {
    val plan = planFlat(start, goal, world, r = order, rho = rho, seed = 3L, iterations = 1500, maxEdge = 2.5)
    val solid = walls.map {
        view(it).apply {
            filled = true
            stroked = false
            color = vec(0.55, 0.55, 0.6, 0.8)
        }
    }
    val tree = view(plan.treeFLine()).apply {
        color = vec(0.5, 0.7, 1.0, 0.35)
        thickness = 0.75
    }
    val path = view(plan.toFLine()).apply {
        color = vec(0.45, 0.85, 1.0, 1.0)
        thickness = 2.5
    }
    val room = view(wall(0.0, 0.0, 10.0, 10.0)).apply { color = vec(0.5, 0.5, 0.5, 1.0) }
    lines(room, *solid.toTypedArray(), tree, path, w = 500.0, h = 500.0, fitToSize = true)
    val top = plan.path.flatMap { s -> (0..20).map { s.speed(s.duration * it / 20) } }.maxOrNull() ?: 0.0
    markdown(
        "plan",
        "**r = $order, rho = ${rho.f2}**: " +
            (if (plan.found) "${plan.path.size} legs, ${plan.duration.f1} s, top speed ${top.f2}"
            else "no path in ${plan.iterations} samples"),
    )
}

slider("r", min = 1.0, max = 4.0, step = 1.0, initialValue = 3.0, channel = "order") {
    order = it.toInt()
    replan()
}
slider("rho", min = 0.05, max = 10.0, step = 0.05, initialValue = 1.0, channel = "rho") {
    rho = it
    replan()
}
replan()
```

## 7. grip falls with load

<!-- field-box id="load_sensitivity" index="6" -->

```edn [field-box id="load_sensitivity" role="properties"]
{"id" "load_sensitivity" "index" 6 "name" "grip falls with load" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "grip falls with load" "_tombstone" false "frame" #afield/rect [560.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "load_sensitivity_code_.kt" "lines" 25 "characters" 835 "sha256" "35b02fe259fd4f1a389497b53f79417a8cad25fd2802b8d16a4bb18abc3b4520"}]}
```

```kotlin [field-property box="load_sensitivity" name="code" path="load_sensitivity_code_.kt"]
import afield.simulation.vehicles.*

var sensitivity = 0.15

fun draw() {
    val tire = Tire(loadSensitivity = sensitivity)
    val slip = (0..160).map { it * 0.4 / 160 }
    val chart = Chart(title = "lateral force at four loads", xLabel = "slip angle (rad)", yLabel = "lateral force (N)")
    chart.width = 720.0
    chart.height = 380.0
    for (load in [2000.0, 4000.0, 6000.0, 8000.0]) {
        chart.line(load.f0 + " N", slip, slip.map { tire.fy(it, load) })
    }
    chart.rule(8000.0, "8000 N with no load sensitivity")
    display("load", chart)
    println("peak at 8000 N is " + (tire.maxFy(8000.0) / (2 * tire.maxFy(4000.0))).f2 + " of twice the peak at 4000 N")
}

draw()
controlGroup {
    slider("load sensitivity", 0.0, 0.4, step = 0.01, initialValue = sensitivity) {
        sensitivity = it
        draw()
    }
}
```

## 8. the Magic Formula, B C D E sliders

<!-- field-box id="magic_formula" index="7" -->

```edn [field-box id="magic_formula" role="properties"]
{"id" "magic_formula" "index" 7 "name" "the Magic Formula, B C D E sliders" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "the Magic Formula, B C D E sliders" "_tombstone" false "frame" #afield/rect [60.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "magic_formula_code_.kt" "lines" 39 "characters" 1068 "sha256" "45da4eca17fa50ee57c87626a20ce111fe35df8825bb9af812fa047773397090"}]}
```

```kotlin [field-property box="magic_formula" name="code" path="magic_formula_code_.kt"]
import afield.simulation.vehicles.*

var b = 14.0
var c = 1.5
var d = 1.0
var e = 0.3

fun draw() {
    val mf = MagicFormula(b, c, d, e)
    val slip = (0..200).map { it * 0.6 / 200 }
    val chart =
        Chart(title = "y = D sin(C atan(Bx - E(Bx - atan Bx)))", xLabel = "slip angle (rad)", yLabel = "force / load")
    chart.width = 720.0
    chart.height = 380.0
    chart.line("Magic Formula", slip, slip.map { mf(it) })
    chart.line("initial slope B C D", x = [0.0, d / mf.stiffness], y = [0.0, d], thickness = 1.0)
    chart.vrule(mf.peakSlip(), "peak at " + mf.peakSlip().f3 + " rad")
    display("curve", chart)
}

draw()
controlGroup {
    slider("B  stiffness", 2.0, 30.0, step = 0.1, initialValue = b) {
        b = it
        draw()
    }
    slider("C  shape", 1.0, 2.5, step = 0.01, initialValue = c) {
        c = it
        draw()
    }
    slider("D  peak", 0.2, 1.6, step = 0.01, initialValue = d) {
        d = it
        draw()
    }
    slider("E  curvature", -1.0, 1.0, step = 0.01, initialValue = e) {
        e = it
        draw()
    }
}
```

## 9. one steering at four durations, and its cost

<!-- field-box id="steer" index="8" -->

```edn [field-box id="steer" role="properties"]
{"id" "steer" "index" 8 "name" "one steering at four durations, and its cost" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "one steering at four durations, and its cost" "_tombstone" false "frame" #afield/rect [560.0 460.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "steer_code_.kt" "lines" 59 "characters" 1938 "sha256" "2f9f45d761cf57ab27abba1086e0867ae2fddda55e11d9229d0d81708841bcd7"}]}
```

```kotlin [field-property box="steer" name="code" path="steer_code_.kt"]
import afield.geometry.path.planning.*

// Two car states: leaving east at speed 1, arriving heading north at speed 1.
val start = CarState(0.0, 0.0, 0.0, 1.0)
val goal = CarState(4.0, 3.0, PI / 2, 1.0)
val r = 3
val rho = 1.0

val best = FlatPlanning.optimalDuration(start, goal, r, rho)
val bestCost = FlatPlanning.cost(start, goal, r, rho, best)
val colors = [vec(0.4, 0.7, 1.0, 1.0), vec(1.0, 0.85, 0.3, 1.0), vec(1.0, 0.5, 0.3, 1.0), vec(0.8, 0.4, 1.0, 1.0)]
val factors = [0.6, 1.0, 2.0, 4.0]

// planning units -> drawing units, with y up
fun view(f: FLine) = f * vec(60.0, -60.0, 1.0)

val curves = factors.mapIndexed { i, f ->
    val s = FlatPlanning.steer(start, goal, best * f, r, rho)
    val peak = (0..40).maxOf { s.speed(s.duration * it / 40) }
    println("T = " + s.duration.f2 + "   cost " + s.cost.f2 + "   peak speed " + peak.f2)
    view(s.toFLine(80)).apply {
        color = colors[i]
        thickness = if (f == 1.0) 3.0 else 1.5
    }
}

// J(T) = effort + rho T beside the curves, clipped at three times the minimum
val plotLeft = 360.0
val tMax = best * 4.4
fun plotPoint(t: Double) = vec(
    plotLeft + t / tMax * 300.0,
    -FlatPlanning.cost(start, goal, r, rho, t).coerceAtMost(3 * bestCost) / (3 * bestCost) * 200.0,
    0.0,
)
val cost = fline {
    for (i in 0..300) {
        val t = best * 0.45 + i / 300.0 * (tMax - best * 0.45)
        if (i == 0) moveTo(plotPoint(t)) else lineTo(plotPoint(t))
    }
    color = vec(0.85, 0.85, 0.85, 1.0)
    thickness = 1.5
}
val marks = factors.mapIndexed { i, f ->
    fline {
        moveTo(plotPoint(best * f))
        pointed = true
        pointSize = 2.5
        stroked = false
        color = colors[i]
    }
}
val axes = fline {
    moveTo(plotLeft, -210.0)
    lineTo(plotLeft, 0.0)
    lineTo(plotLeft + 310.0, 0.0)
    color = vec(0.5, 0.5, 0.5, 1.0)
}

lines(*(curves + marks + cost + axes).toTypedArray(), w = 900.0, h = 300.0, fitToSize = true)
```

## 10. drive the car

<!-- field-box id="drive" index="9" -->

```edn [field-box id="drive" role="properties"]
{"id" "drive" "index" 9 "name" "drive the car" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "drive the car" "_tombstone" false "frame" #afield/rect [1060.0 260.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "drive_code_.kt" "lines" 101 "characters" 2779 "sha256" "b3c7a9111501312bad6d27d7b164bffd77907c9c17ec81d84c24fabe7b647587"}]}
```

```kotlin [field-property box="drive" name="code" path="drive_code_.kt"]
import afield.simulation.vehicles.*

val car = Car()
val view = CarView(car, scale = 16.0)
var scripted = true
var steer = 0.0
var gas = false
var braking = false
var handbrake = false

val driver = DriftDriver()

/*
The script: two seconds of acceleration in a straight line, three seconds round a gentle bend
at 14 m/s, then full throttle and more lock until the tail steps out. From there a DriftDriver
holds the slide: front wheels along the front axle's direction of travel (opposite lock) and the
throttle feathered to keep the car at about 30 degrees to its path.
*/
fun script(t: Double, dt: Double) {
    if (t < 2.0) {
        car.inputs.steer = 0.0
        car.inputs.throttle = 0.5
    } else if (t < 5.0) {
        car.inputs.steer = 0.08
        car.inputs.throttle = ((14.0 - car.speed) * 0.5 + 0.15).coerceIn(0.0, 1.0)
    } else if (!driver.drifting) {
        car.inputs.steer = 0.15
        car.inputs.throttle = 1.0
    }
    driver.drive(car, dt)
    car.inputs.brake = 0.0
}

fun restart() {
    car.place(speed = 8.0)
    car.gear = 2
    car.autoShift = !scripted
    driver.reset()
    view.clear()
}

fun draw() {
    lines(view.lines(), channel = "car")
    lines(car.frictionCircleLines(), channel = "tyres", framing = LinesFraming.fixed(-170.0, -200.0, 340.0, 400.0))
    display(
        "readout",
        car.speed.f1 +
            " m/s, gear " +
            car.gear +
            ", " +
            car.rpm.f0 +
            " rpm, drift " +
            (car.sideslip * 180 / PI).f1 +
            "°, rear slip " +
            (car.rearSlipAngle * 180 / PI).f1 +
            "°",
    )
}

restart()
draw()
controlGroup {
    checkbox("scripted", initialValue = true) {
        scripted = it
        restart()
    }
    keys("left", "gas", "brake", "right", "handbrake") { key, down ->
        when (key) {
            0 -> steer = if (down) 0.25 else 0.0
            1 -> gas = down
            2 -> braking = down
            3 -> steer = if (down) -0.25 else 0.0
            4 -> handbrake = down
        }
    }
    button("restart") { if (it) restart() }
}

var clock = AnimationClock.nowSeconds()
loop {
    val now = AnimationClock.nowSeconds()
    val elapsed = (now - clock).coerceIn(0.0, 0.05)
    clock = now
    if (scripted) {
        var left = elapsed
        while (left > 1e-9) {
            script(car.time, car.dt)
            car.step()
            left -= car.dt
        }
    } else {
        car.inputs.steer += (steer - car.inputs.steer) * 0.15
        car.inputs.throttle = if (gas) 1.0 else 0.0
        car.inputs.brake = if (braking) 1.0 else 0.0
        car.inputs.handbrake = if (handbrake) 1.0 else 0.0
        car.advance(elapsed)
    }
    if (scripted && car.time > 13.0) restart()
    view.record()
    draw()
}
```

## 11. a flat-output plan through three walls

<!-- field-box id="plan" index="10" -->

```edn [field-box id="plan" role="properties"]
{"id" "plan" "index" 10 "name" "a flat-output plan through three walls" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "a flat-output plan through three walls" "_tombstone" false "frame" #afield/rect [1060.0 460.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "plan_code_.kt" "lines" 65 "characters" 2049 "sha256" "c81483591fdcad39e4edb3d4f15ad28b84c84bbe500b9726d254862257d57cf9"}]}
```

```kotlin [field-property box="plan" name="code" path="plan_code_.kt"]
import afield.geometry.path.planning.*

// A 10 x 10 room with three walls; the car is 0.3 wide, so walls are grown by that.
fun wall(x0: Double, y0: Double, x1: Double, y1: Double) = fline {
    moveTo(x0, y0)
    lineTo(x1, y0)
    lineTo(x1, y1)
    lineTo(x0, y1)
    close()
}
val walls = [wall(2.5, 0.0, 3.1, 6.5), wall(5.2, 3.5, 5.8, 10.0), wall(7.6, 0.0, 8.2, 6.0)]
val world = FlatWorld(walls, 0.0, 0.0, 10.0, 10.0, clearance = 0.3)

val start = CarState(1.0, 1.0, PI / 2, 0.5)
val goal = CarState(9.2, 9.0, PI / 2, 0.5)
val plan = planFlat(start, goal, world, r = 3, rho = 1.0, seed = 3L, iterations = 2500, maxEdge = 2.5)
println(
    "found " +
        plan.found +
        " after " +
        plan.iterations +
        " samples, " +
        plan.tree.size +
        " tree edges, " +
        plan.path.size +
        " legs, " +
        plan.duration.f1 +
        " s, cost " +
        plan.cost.f1,
)

// planning units -> drawing units, with y up
fun view(f: FLine) = f * vec(50.0, -50.0, 1.0)

fun car(s: CarState) = fline {
    val corners = [[-0.24, -0.12], [0.24, -0.12], [0.34, 0.0], [0.24, 0.12], [-0.24, 0.12]]
    corners.forEachIndexed { i, (u, v) ->
        val px = s.x + u * cos(s.heading) - v * sin(s.heading)
        val py = s.y + u * sin(s.heading) + v * cos(s.heading)
        if (i == 0) moveTo(px, py) else lineTo(px, py)
    }
    close()
    color = vec(1.0, 0.75, 0.3, 1.0)
    thickness = 1.5
}

val room = view(wall(0.0, 0.0, 10.0, 10.0)).apply { color = vec(0.5, 0.5, 0.5, 1.0) }
val solid = walls.map {
    view(it).apply {
        filled = true
        stroked = false
        color = vec(0.55, 0.55, 0.6, 0.8)
    }
}
val tree = view(plan.treeFLine()).apply {
    color = vec(0.5, 0.7, 1.0, 0.4)
    thickness = 0.75
}
val path = view(plan.toFLine()).apply {
    color = vec(0.45, 0.85, 1.0, 1.0)
    thickness = 2.5
}
val cars = (0..24).map { view(car(plan.stateAt(plan.duration * it / 24))) }

lines(room, *solid.toTypedArray(), tree, path, *cars.toTypedArray(), w = 560.0, h = 560.0, fitToSize = true)
```

