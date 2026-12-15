# Field Document: vehicle_dynamics

This is a machine-readable narrative mirror of `metadata.edn`. The canonical storage format is still EDN; this file is written beside it for code and AI tools.

```edn [field-document version="1" source="metadata.edn"]
{"format" "field-document-md" "version" 1 "source" "metadata.edn" "boxes" 7 "persistentProperties" ["contents" "nest_view" "frame" "name" "code" "code_language" "box_kind" "textFrame" "textRunAnchor" "textRunSources" "textFrameReview" "contents_language" "default_property" "file_proxy_mode" "file_proxy_path" "file_proxy_original_path" "file_proxy_mime" "filename" "preamble" "introduction" "attic" "notes" "geometryReviews" "geometryAppearance" "fragment" "stackSL" "rectSL" "msl" "vertex" "vertex_fragment" "task" "mesh" "raygen" "miss" "closesthit" "anyhit" "intersection" "callable" "fragment_s" "vertex_s" "task_s" "mesh_s" "raygen_s" "miss_s" "closesthit_s" "anyhit_s" "intersection_s" "callable_s" "children" "parents" "compute" "compute_s" "customization" "source_id" "templateId" "parentHint" "_tombstone" "isRemoteJSRoot" "isPythonRoot" ".*_editorState" "metadata" "nested" "nestedIn" "playlist" "pauseList" "bookmarks" "drawing" "panes" "slideShow" "autorun" "watchdog" "layers" "layerFrames" "_controlGroupValues" "_controlMidi" "keyframeData" "keyframeInterpolants" "ai4_auto_name" "ai4_auto_name_signature" "ai4_chat_history" "ai4_chat_panel" "ai4_continuation" "ai4_chat_running" "ai4_chat_suspension" "ai4_session" "ai4_garden" "fileManagerAccessHistory" "kitRole"]}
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

## 2. grip falls with load

<!-- field-box id="load_sensitivity" index="1" -->

```edn [field-box id="load_sensitivity" role="properties"]
{"id" "load_sensitivity" "index" 1 "name" "grip falls with load" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "grip falls with load" "_tombstone" false "frame" #afield/rect [560.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "load_sensitivity_code_.kt" "lines" 25 "characters" 835 "sha256" "35b02fe259fd4f1a389497b53f79417a8cad25fd2802b8d16a4bb18abc3b4520"}]}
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

## 3. the Magic Formula, B C D E sliders

<!-- field-box id="magic_formula" index="2" -->

```edn [field-box id="magic_formula" role="properties"]
{"id" "magic_formula" "index" 2 "name" "the Magic Formula, B C D E sliders" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "the Magic Formula, B C D E sliders" "_tombstone" false "frame" #afield/rect [60.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "magic_formula_code_.kt" "lines" 39 "characters" 1068 "sha256" "45da4eca17fa50ee57c87626a20ce111fe35df8825bb9af812fa047773397090"}]}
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

## 4. drive the car

<!-- field-box id="drive" index="3" -->

```edn [field-box id="drive" role="properties"]
{"id" "drive" "index" 3 "name" "drive the car" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "drive the car" "_tombstone" false "frame" #afield/rect [1060.0 260.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "drive_code_.kt" "lines" 101 "characters" 2779 "sha256" "b3c7a9111501312bad6d27d7b164bffd77907c9c17ec81d84c24fabe7b647587"}]}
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

## 5. engine torque and power

<!-- field-box id="torque_curve" index="4" -->

```edn [field-box id="torque_curve" role="properties"]
{"id" "torque_curve" "index" 4 "name" "engine torque and power" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "engine torque and power" "_tombstone" false "frame" #afield/rect [60.0 260.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "torque_curve_code_.kt" "lines" 27 "characters" 1041 "sha256" "333a1b7ca21d705f20fad3307b027ff708e6ff0a1eb085173c27f2332ab49c1c"}]}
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

## 6. slip ratio: the longitudinal curve

<!-- field-box id="slip_ratio" index="5" -->

```edn [field-box id="slip_ratio" role="properties"]
{"id" "slip_ratio" "index" 5 "name" "slip ratio: the longitudinal curve" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "slip ratio: the longitudinal curve" "_tombstone" false "frame" #afield/rect [60.0 460.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "slip_ratio_code_.kt" "lines" 28 "characters" 747 "sha256" "31a9df0edc37bfb8964a09811720352be6d494713c374234be428608f514f825"}]}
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

## 7. combined slip: the friction ellipse

<!-- field-box id="friction_ellipse" index="6" -->

```edn [field-box id="friction_ellipse" role="properties"]
{"id" "friction_ellipse" "index" 6 "name" "combined slip: the friction ellipse" "parents" ["root"] "children" [] "properties" {"children" #{} "parents" #{#afield/box "root"} "name" "combined slip: the friction ellipse" "_tombstone" false "frame" #afield/rect [1060.0 60.0 420.0 100.0]} "blockProperties" [{"name" "code" "language" "kotlin" "path" "friction_ellipse_code_.kt" "lines" 20 "characters" 703 "sha256" "d62fa18019bc2ed422aae96056ea5b34ff0e2ca572901c0afdadebbb92b9767f"}]}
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

