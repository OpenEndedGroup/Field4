# Driving a car: engine, gearbox and tyre forces

A car in a game handles well or badly almost entirely because of its tyres. This page builds a
drivable car from the parts a vehicle-dynamics textbook uses: an engine torque curve, a gearbox,
four wheels that spin, and at each corner a tyre whose force comes from how much it slips. Wassim
Alhajomar's [Programming vehicles in games](https://wassimulator.com/blog/programming-vehicles-in-games)
is a good long read on the same method, from the game programmer's side.

The pieces are in `afield.simulation.vehicles`:

| Type | What it is |
| --- | --- |
| `MagicFormula` | Pacejka's curve from slip to force, with its four coefficients B, C, D and E |
| `Tire` | a longitudinal and a lateral curve, load sensitivity, and combined slip |
| `TorqueCurve` | engine torque against rpm, and so power |
| `Car`, `CarParams`, `CarInputs` | the engine, gearbox, wheels and chassis, stepped at a fixed `dt` |
| `CarView`, `frictionCircleLines` | the car from above and each tyre's friction budget, as FLines |

## Slip makes force

A rolling tyre makes force only by slipping. Brake or drive, and the tread moves slower or faster
than the road under it: the *slip ratio* `κ = (ω·R − v) / v` measures by how much. Corner, and the
wheel points one way while its contact patch travels another: the *slip angle* `α` is the angle
between the two. Small slips make force in proportion; past a peak the tyre is sliding and makes a
little less.

Hans Pacejka's *Magic Formula* is the curve almost everyone uses for that relation:

```diffstatic {data-lang=text}
y(x) = D · sin(C · atan(B·x − E·(B·x − atan(B·x))))
```

`x` is the slip and `y` the force as a fraction of the load on the tyre. `D` is the height of the
peak (a friction coefficient), `C` sets how far the curve falls after it, `B` stretches it along the
slip axis, so that `B·C·D` is the slope at zero, and `E` moves the peak and shapes the fall. The
box draws the curve with a slider for each coefficient and marks the peak, which `peakSlip()` finds
where the sine's argument reaches π/2.

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/magic_formula.png" embed=true wait="3.0" capture="box" open-outputs="true" padding="20" alt="A curve of lateral force over load rising steeply from zero, peaking at 1.0 at a slip angle of 0.146 radians and falling slowly after it, with its initial slope drawn as a short straight line and sliders for B, C, D and E below"}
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

Raise `C` and the curve falls harder after its peak, like a tyre that lets go suddenly; lower `B`
and it rises more slowly, like a soft sidewall. With `E = 0` the peak sits at `tan(π / 2C) / B`, and
the tests check `peakSlip()` against that closed form.

## Grip falls with load

A tyre pressed down twice as hard makes less than twice the force. `Tire` scales its curves by the
load times a friction coefficient that falls as the load rises:
`μ(Fz) = μ0 · (1 − loadSensitivity · (Fz / nominalLoad − 1))`. The box draws the lateral force at
four loads.

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/load_sensitivity.png" embed=true wait="3.0" capture="box" open-outputs="true" padding="20" alt="Four curves of lateral force against slip angle for loads of 2000, 4000, 6000 and 8000 newtons; each peaks near 0.15 radians, the 8000 newton curve at about 6800 newtons, below a horizontal line at 8000"}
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

This is why a car that leans grips less. In a corner, weight moves from the inside tyres to the
outside ones; the outside pair gains less grip than the inside pair loses. The car below moves
load between its wheels every step, from its forward and sideways acceleration.

## One budget for two forces

A tyre that is braking hard has little left for cornering. `Tire.force(κ, α, load)` shares one
budget between the two directions: it divides each slip by the slip at its own peak, reads both
curves at the combined length of those two, and shares the result out in proportion. In pure slip
that gives back each curve exactly; in combined slip the force stays inside an ellipse whose
half-axes are the two peak forces, the *friction ellipse*.

The box sweeps the slip ratio from −0.5 (locked up) to +0.5 (spinning) at four fixed slip angles
and draws the force each combination makes.

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/friction_ellipse.png" embed=true wait="3.0" capture="box" open-outputs="true" padding="20" alt="A friction ellipse in the plane of lateral and longitudinal force, with four arcs inside it for slip angles of 0.02, 0.05, 0.1 and 0.2 radians; each arc runs from braking at the bottom to driving at the top, and the larger slip angles reach further to the right and stay close to the ellipse"}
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

Each arc starts at the bottom (braking), passes through its pure cornering force on the axis, and
ends at the top (driving). The bigger the slip angle, the further right the arc reaches, but braking
or driving hard pulls every arc back toward the middle: a tyre spinning up under power loses its
side grip, which is what lets a rear-driven car drift.

## Engine and gearbox

An engine makes a torque that depends on how fast it turns. `TorqueCurve` is a piecewise-linear
curve through `(rpm, N·m)` points, flat below idle and zero above the redline. Power is torque
times angular speed, so it peaks later than the torque does. Each point has a slider.

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/torque_curve.png" embed=true wait="3.0" capture="box" open-outputs="true" padding="20" alt="Torque in newton-metres and power in kilowatts against engine speed from 1000 to 7000 rpm; torque rises to 360 at 4500 rpm and falls, power rises to about 200 kilowatts near 6000 rpm, with a slider for the torque at each of seven points below"}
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

In the car, the gearbox and the final drive multiply that torque on its way to the driven wheels
(`CarParams.gears` and `finalDrive`) and divide the wheels' speed on its way back to the engine.
First gear's 3.2 × 3.7, at 90% efficiency, turns 360 N·m into about 3800 N·m at the rear axle;
sixth gear's 0.75 × 3.7 gives about a quarter of that at four times the road speed. `Car.autoShift` changes gear between
`shiftDownRpm` and `shiftUpRpm`.

## The car

`Car` is a four-wheeled car on flat ground with three degrees of freedom: forward speed `vx`,
sideways speed `vy` and yaw rate. Each wheel also has its own spin `ω`. One `step()` of `dt = 1 ms`:

1. **Load.** Each wheel carries its static share of the weight, shifted rearward by the forward
   acceleration (`ΔFz = m·ax·h / L`) and outward by the sideways acceleration.
2. **Slip.** The velocity of each contact patch, turned into the wheel's frame, gives its slip ratio
   against the wheel's spin and its slip angle.
3. **Force.** `Tire.force` turns slip and load into a force inside the friction ellipse.
4. **Wheels.** Engine torque, through gear and final drive, is split equally between the driven
   wheels; the brakes oppose spin; the tyre's force pushes back with a torque `Fx·R`. The wheel's
   spin is integrated against that reaction implicitly, because a tyre is far stiffer than a wheel
   is heavy, and an explicit step would need a much smaller `dt`.
5. **Chassis.** The tyre forces, turned into the car's frame, and aerodynamic drag give the
   accelerations and the yaw moment for one semi-implicit Euler step.

Below the limit this is an ordinary car. Held at 15 m/s with the front wheels steered 0.05 rad, it
settles on a circle of radius 52.5 m with a lateral acceleration of 4.34 m/s², which is `v² / R` to
four figures, and every tyre stays below its peak slip angle. The front tyres slip more than the
rear ones, so the car *understeers*, as a road car should.

## Grip, then drift

Give a rear-driven car full throttle in a low gear in the middle of a bend, and the rear tyres
spin up. Their side grip falls (the friction ellipse above), their slip angle passes the peak of
the curve, and the tail steps out. A driver catches it by steering against the turn (opposite
lock, or *countersteer*) and holds it with the throttle.

The box scripts that: two seconds of acceleration in a straight line, three seconds round a gentle
bend at 14 m/s, then full throttle and more lock until the car is at 7° to its path, and from then
a simple driver that steers and throttles against the error in the drift angle. It aims at 20°
and, being only proportional, settles nearer 30°.
It steps the car at its own 1 ms for twelve seconds and plots the slip angles.

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/slip_trace.png" embed=true wait="5.0" timeout="240" capture="box" open-outputs="true" padding="20" alt="Front slip angle, rear slip angle and drift angle in degrees over twelve seconds, with a horizontal line at the curve's 8.4 degree peak; all three stay under it until five seconds, then the rear slip angle and drift angle climb to about 30 degrees and stay there, while the front slip angle saws between 0 and 15 degrees"}
import afield.simulation.vehicles.*

val car = Car()
car.place(speed = 8.0)
car.gear = 2
car.autoShift = false
val target = -0.35
var drifting = false
var last = 0.0
val time = ArrayList<Double>()
val front = ArrayList<Double>()
val rear = ArrayList<Double>()
val drift = ArrayList<Double>()

// The same script as the drive below, stepped at the car's own 1 ms and sampled every 20 ms.
while (car.time < 12.0) {
    val rate = (car.sideslip - last) / car.dt
    last = car.sideslip
    val t = car.time
    if (t < 2.0) {
        car.inputs.steer = 0.0
        car.inputs.throttle = 0.5
    } else if (t < 5.0) {
        car.inputs.steer = 0.08
        car.inputs.throttle = ((14.0 - car.speed) * 0.5 + 0.15).coerceIn(0.0, 1.0)
    } else {
        if (car.sideslip < -0.12) drifting = true
        if (!drifting) {
            car.inputs.steer = 0.15
            car.inputs.throttle = 1.0
        } else {
            car.inputs.steer = (-0.1 + 1.5 * (car.sideslip - target) + 0.4 * rate).coerceIn(-0.6, 0.6)
            car.inputs.throttle = (0.95 + 3.0 * (car.sideslip - target) + 0.6 * rate).coerceIn(0.0, 1.0)
        }
    }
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
        "°, drift angle " +
        held.map { drift[it] }.average().f1 +
        "° on average",
)
```

Until five seconds every slip angle is under the 8.4° peak of the curve: the car grips. Once the
throttle goes down the rear slip angle climbs through the peak within a second and settles above
30°, nearly four times the angle of the most grip, while the car keeps travelling round the bend
at about 30° to its path. The front slip angle saws up and down because the scripted driver hunts:
it steers against each twitch of the tail a little late. The tests in
`src/jvmFastTest/kotlin/afield/simulation/vehicles/PacejkaCarTest.kt` hold the same numbers; one
leaves out the countersteer, and there the drift angle passes 75° within a second and a half.

### Driving it

The last box is the car to drive. The top view follows the car, with marks on the ground every
five metres, the path behind it in blue and skid marks where a tyre is past its peak. Below it is
each tyre's friction ellipse, laid out as the tyres sit on the car: the faint circle is the tyre at
rest, the coloured ellipse is what it can do under its present load, and the dot is the force it is
making. The ellipses swell on the outside of a bend and shrink on the inside. A tyre whose dot
reaches its ellipse is using all its grip, and turns red.

With `scripted` ticked it plays the script above; untick it and drive with the buttons, which you
hold down with the pointer.

```diffstatic_runner {data-lang=kotlin video="assets/vehicle_dynamics/drift.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="12" fps="20" timeout="300" w="1000" embed=true name="vehicle-dynamics-drift-video" alt="A small white car seen from above accelerates up the screen, turns gently left, then swings its tail out and drifts round the bend at an angle, leaving tan skid marks; below it four friction ellipses, the outside rear one large and red with its dot at the edge, the inside front one small"}
import afield.simulation.vehicles.*

val car = Car()
val view = CarView(car, scale = 16.0)
var scripted = true
var steer = 0.0
var gas = false
var braking = false
var handbrake = false

var drifting = false
var lastSideslip = 0.0
var lastTime = 0.0

/*
The script: two seconds of acceleration in a straight line, three seconds round a gentle bend
at 14 m/s, then full throttle and more lock until the tail steps out. From there it holds the
drift the way a driver does: steering against the slide (countersteer) and feathering the
throttle to keep the car at about 20 degrees to its path.
*/
fun script(t: Double) {
    val rate = (car.sideslip - lastSideslip) / max(car.time - lastTime, 1e-3)
    lastTime = car.time
    lastSideslip = car.sideslip
    val target = -0.35
    if (t < 2.0) {
        car.inputs.steer = 0.0
        car.inputs.throttle = 0.5
    } else if (t < 5.0) {
        car.inputs.steer = 0.08
        car.inputs.throttle = ((14.0 - car.speed) * 0.5 + 0.15).coerceIn(0.0, 1.0)
    } else {
        if (car.sideslip < -0.12) drifting = true
        if (!drifting) {
            car.inputs.steer = 0.15
            car.inputs.throttle = 1.0
        } else {
            car.inputs.steer = (-0.1 + 1.5 * (car.sideslip - target) + 0.4 * rate).coerceIn(-0.6, 0.6)
            car.inputs.throttle = (0.95 + 3.0 * (car.sideslip - target) + 0.6 * rate).coerceIn(0.0, 1.0)
        }
    }
    car.inputs.brake = 0.0
}

fun restart() {
    car.place(speed = 8.0)
    car.gear = 2
    car.autoShift = !scripted
    drifting = false
    lastSideslip = 0.0
    lastTime = 0.0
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
    if (scripted) script(car.time)
    else {
        car.inputs.steer += (steer - car.inputs.steer) * 0.15
        car.inputs.throttle = if (gas) 1.0 else 0.0
        car.inputs.brake = if (braking) 1.0 else 0.0
        car.inputs.handbrake = if (handbrake) 1.0 else 0.0
    }
    car.advance(elapsed)
    if (scripted && car.time > 13.0) restart()
    view.record()
    draw()
}
```

## Where to go next

- Change `CarParams(drive = Drive.FRONT)` and try the script again: a front-driven car runs wide
  under power instead of drifting. Floored in second gear in the same bend, its radius grows from
  23 m to 41 m, where the rear-driven car's tightens to 5 m as it spins.
- [Particles, cloth and constraints](physics.md) is the other half of Field's physics, for bodies
  made of points.
- [Braitenberg vehicles](braitenberg_vehicles.md) are vehicles of a different kind: no tyres or
  mass, steered by wiring.
- [Visualizers and controls](visualizers.md) has the rest of the controls DSL that the sliders and
  buttons come from.
