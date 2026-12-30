# Driving a car: tyre forces and planning a route

<div data-field-transcript-gallery hidden></div>

<video controls muted loop playsinline preload="metadata" src="assets/vehicle_dynamics/plan_drive.mp4" style="max-width:100%;height:auto" aria-label="A small white car seen from above drives a planned yellow route through a yard with two grey walls, over a faint blue tree of the planner's other edges, and stays on the line."></video>

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/still_drift.png" embed=false hidden=true wait="2.0" capture="box" open-outputs="true" padding="10" trim="true" name="vehicle-dynamics-still-drift" alt="The car from above in a held drift: its body turned about thirty degrees into the bend from the way it is travelling, two tan skid marks curving away behind its rear wheels."}
import afield.simulation.vehicles.*

// The drive box's script, run without a clock to 9.0 seconds and drawn once.
val car = Car()
car.place(speed = 8.0)
car.gear = 2
car.autoShift = false
val driver = DriftDriver()
val view = CarView(car, scale = 16.0, width = 520.0, height = 320.0)
var steps = 0
while (car.time < 9.0) {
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
    if (steps++ % 16 == 0) view.record()
}
lines(view.lines(), channel = "car")
```

This page is a car you can drive, and then the reasons it drives the way it does. It has an
engine with a torque curve, a six-speed gearbox, four wheels that spin, and at each corner a tyre
whose force comes from how much it slips, through Hans Pacejka's *Magic Formula*. Grip, the
limit and a held drift all come out of those parts; nothing in the code says "drift". The second
half of the page plans a route for the car through obstacles and has it drive the route, as in the
video above.

The method is the textbook one. Wassim Alhajomar's
[Programming Vehicles in Games](https://wassimulator.com/blog/programming-vehicles-in-games) walks
through it from the game programmer's side and is the post this page follows; the tyre curves are
Pacejka's, from *Tire and Vehicle Dynamics*. The route planning follows Clayton Ramsey's
[Kinodynamic planning shouldn't scare you](https://claytonwramsey.com/blog/flat-planning/). Words, code and figures here are made in Field.

[Open →](offline.html?file=assets/agent_transcripts/vehicle_dynamics/metadata.edn)

**Open →** shows the whole document beside the page, one box per figure. The car is in
`afield.simulation.vehicles`:

| Type | What it is |
| --- | --- |
| `Car`, `CarParams`, `CarInputs` | the engine, gearbox, wheels and chassis, stepped every millisecond |
| `TorqueCurve` | engine torque against rpm, and so power |
| `MagicFormula` | Pacejka's curve from slip to force, with its coefficients B, C, D and E |
| `Tire` | a longitudinal and a lateral curve, load sensitivity, and combined slip |
| `DriftDriver` | a scripted driver that catches a slide and holds it |
| `CarView`, `frictionCircleLines` | the car from above and each tyre's friction budget, as FLines |
| `PathFollower` | a driver that follows a path FLine at the speeds it asks for |

The planning half uses `afield.geometry.path.planning`: `CarState`, `FlatPlanning.steer`,
`FlatWorld` and `planFlat`.

## A car to drive

The box below is the whole car. It makes a `Car`, draws it from above with `CarView` in a view
that follows it, draws each tyre's friction ellipse underneath, and steps the car against the
clock in a `loop`. With `scripted` ticked it plays a short script; untick it and drive with the
buttons, which you hold down with the pointer.

```diffstatic_runner {data-lang=kotlin video="assets/vehicle_dynamics/drift.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="12" fps="20" timeout="300" w="1000" embed=true name="vehicle-dynamics-drift-video" alt="A small white car seen from above accelerates, turns gently left, then swings its tail out and drifts round the bend at about thirty degrees to its path, leaving tan skid marks; below it four friction ellipses, the outside rear one large and red with its dot at the edge, the inside front one small"}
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

The video is twelve seconds of the script. For two seconds the car accelerates in a straight
line; for three it takes a gentle left-hand bend at 14 m/s, and every wheel stays green or yellow.
At five seconds the throttle goes to the floor in second gear: the rear wheels spin up, the tail
swings out, and the car settles into a drift about 30° to its path, laying skid marks. Watch the
four circles below the car while it happens. The two on the right, the outside of the bend,
swell as weight moves onto them, and the outside rear turns red with its dot on the rim: that
tyre is using every bit of grip it has.

!!! tip "Try this"
    Untick `scripted`, hold **gas** for a couple of seconds, then hold **left** as well and keep
    the gas down: the inside circles shrink and the outside ones swell. **brake** brings the car
    from 10 m/s to rest in under a second and a half, and **handbrake** brakes only the rear
    wheels.

The rest of the page takes the car apart in the order the forces flow: from the engine to the
wheel, from the wheel to the road, and from four tyres back to the body.

## From the engine to the wheel

<figure class="field-margin-figure" markdown>
![The car from above in the gentle bend before the drift, its wheels yellow, a thin blue path curving behind it.](assets/vehicle_dynamics/still_grip.png)
</figure>

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/still_grip.png" embed=false hidden=true wait="2.0" capture="box" open-outputs="true" padding="10" trim="true" name="vehicle-dynamics-still-grip" alt="The car from above in the gentle bend before the drift, its wheels yellow, a thin blue path curving behind it."}
import afield.simulation.vehicles.*

// The drive box's script, run without a clock to 3.5 seconds and drawn once.
val car = Car()
car.place(speed = 8.0)
car.gear = 2
car.autoShift = false
val driver = DriftDriver()
val view = CarView(car, scale = 16.0, width = 520.0, height = 320.0)
var steps = 0
while (car.time < 3.5) {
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
    if (steps++ % 16 == 0) view.record()
}
lines(view.lines(), channel = "car")
```

An engine makes a torque that depends on how fast it turns. `TorqueCurve` is a piecewise-linear
curve through `(rpm, N·m)` points, flat below idle and zero above the 7000 rpm redline. Power is
torque times angular speed, so it peaks later than the torque does. The box plots both, with a
slider for the torque at each point.

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/torque_curve.png" embed=true wait="3.0" capture="box" open-outputs="true" padding="20" alt="Torque in newton-metres and power in kilowatts against engine speed from 1000 to 7000 rpm; torque rises to 360 at 4500 rpm and falls, power rises to 205 kilowatts near 6200 rpm where a labelled line marks its peak, with a slider for the torque at each of seven points below"}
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

Torque peaks at 360 N·m at 4500 rpm; power keeps rising past that to 205 kW, and the
labelled line marks where it tops out. On its way to the rear wheels the torque is multiplied by
the gear and the final drive (`CarParams.gears` and `finalDrive`) and loses a tenth to friction.
First gear's 3.2 × 3.7 turns 360 N·m into about 3800 N·m at the axle, enough to spin the tyres;
sixth gear's 0.75 × 3.7 gives about a quarter of that at four times the road speed. The same
ratios run backwards to give the engine its speed from the wheels', and `Car.autoShift` changes
gear between 2500 and 6500 rpm.

!!! tip "Try this"
    Pull the sliders at 4500 and 5500 rpm down to 200 and watch the power peak drop and move.
    A flat torque curve gives a power line that rises almost straight to the redline; a peaky one
    makes the engine feel weak until the last thousand rpm.

## Slip ratio: how a wheel pushes

A tyre makes force only by slipping. Drive the wheel, and the tread turns slightly faster than
the road goes by; brake it, and slightly slower. The *slip ratio* measures the difference:

```diffstatic {data-lang=text}
κ = (ω·R − v) / |v|
```

where `ω` is the wheel's spin, `R` its radius and `v` the road speed at the contact patch.
`κ = 0` is free rolling, `κ = −1` a locked wheel, and a wheel spinning on the spot has `κ` as
large as you like. Each step the car integrates every wheel's spin against two torques, the drive
or brake torque and the tyre pushing back with `Fx·R`, and reads the force off this curve:

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/slip_ratio.png" embed=true wait="3.0" capture="box" open-outputs="true" padding="20" alt="Longitudinal force over load against slip ratio from minus one to one: an S-shaped curve through the origin, peaking at plus and minus 1.0 near slip ratios of plus and minus 0.1, with a line at each peak, the driving one labelled and falling slowly beyond them, and sliders for B and D below"}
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

The force rises almost in proportion to the slip, peaks at a slip ratio of about 0.1, and falls
away slowly after it. The peak is the most a tyre can push: that is why a car launches fastest
with its wheels slipping a tenth faster than the road, and why anti-lock brakes hold the wheels
just short of the left-hand peak instead of letting them lock. Past either peak the tyre is
spinning or skidding, and makes a little less force for a lot more slip.

!!! tip "Try this"
    Drag `B` down to 6: the curve softens and peaks only at a slip ratio of 0.26, like a tyre
    on loose gravel. Drag `D` to 0.4 and the whole curve drops to two fifths, which is a wet road.

## Slip angle and the Magic Formula

<figure class="field-margin-figure" markdown>
![Four friction ellipses laid out as the tyres sit on the car: the two outside ones large, the outside rear red with its force dot on the rim and a spoke pointing inward, the inside front one small and red.](assets/vehicle_dynamics/still_ellipses.png)
</figure>

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/still_ellipses.png" embed=false hidden=true wait="2.0" capture="box" open-outputs="true" padding="10" trim="true" name="vehicle-dynamics-still-ellipses" alt="Four friction ellipses laid out as the tyres sit on the car: the two outside ones large, the outside rear red with its force dot on the rim and a spoke pointing inward, the inside front one small and red."}
import afield.simulation.vehicles.*

// The drive box's script, run without a clock to 9.0 seconds and drawn once.
val car = Car()
car.place(speed = 8.0)
car.gear = 2
car.autoShift = false
val driver = DriftDriver()
val view = CarView(car, scale = 16.0, width = 520.0, height = 320.0)
var steps = 0
while (car.time < 9.0) {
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
    if (steps++ % 16 == 0) view.record()
}
lines(car.frictionCircleLines(), channel = "tyres", framing = LinesFraming.fixed(-170.0, -200.0, 340.0, 400.0))
```

Corner, and a wheel points one way while its contact patch travels another. The angle between
the two is the *slip angle* `α`, and it is what makes the sideways force that turns the car.
Pacejka's Magic Formula is the curve almost every driving game and vehicle-dynamics textbook uses
for it (and, with other numbers, for the slip-ratio curve above):

```diffstatic {data-lang=text}
y(x) = D · sin(C · atan(B·x − E·(B·x − atan(B·x))))
```

`x` is the slip and `y` the force as a fraction of the load on the tyre. The box draws the
lateral curve with a slider for each letter, its slope at zero, and its peak, which `peakSlip()`
finds where the sine's argument reaches π/2.

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/magic_formula.png" embed=true wait="3.0" capture="box" open-outputs="true" padding="20" alt="Lateral force over load against slip angle, rising steeply from zero to a peak of 1.0 at 0.143 radians, labelled near the axis, then falling slowly; its initial slope is a short straight line, with sliders for B, C, D and E below"}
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

Each letter is something you feel in the car:

- **D, the peak**, is the friction coefficient: the most sideways force per unit of load. Double it
  and the car can corner twice as hard before anything lets go.
- **B, the stiffness**, stretches the curve along the slip axis, and `B·C·D` is its slope at zero.
  A stiffer tyre makes its force at a smaller slip angle, so the car answers the wheel sooner and
  feels sharper.
- **C, the shape**, sets how far the force falls after the peak. Near 1.3 the fall is gentle and
  the limit is easy to feel; near 2 the tyre lets go suddenly, and the car snaps from grip to a
  spin. Below 1 there is no peak at all.
- **E, the curvature**, moves the peak along and shapes the fall. Raising it toward 1 widens the
  plateau after the peak, so the tyre keeps more of its force once it slides: a more forgiving
  limit.

With the defaults the peak is at 0.143 rad, or 8.2°: the slip angle at which this tyre makes the
most force. That number comes back at the end of the page.

!!! tip "Try this"
    Push `C` from 1.5 to 2.2 and watch the curve fall away past its peak: that is a tyre that
    gives no warning. Then bring `E` up to 0.9 and the fall flattens out again. With `E = 0` the
    peak sits at `tan(π / 2C) / B` exactly, and the tests check `peakSlip()` against that.

## Load and load transfer

A tyre pressed down twice as hard does not make twice the force. `Tire` scales its curves by the
load times a friction coefficient that falls as the load rises,
`μ(Fz) = μ0 · (1 − loadSensitivity · (Fz / nominalLoad − 1))`. The box draws the lateral force at
four loads, with a slider for the sensitivity.

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/load_sensitivity.png" embed=true wait="3.0" capture="box" open-outputs="true" padding="20" alt="Four curves of lateral force against slip angle for loads of 2000, 4000, 6000 and 8000 newtons; each peaks near 0.15 radians, the 8000 newton curve at about 6800 newtons, below a labelled line at 8000"}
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

At 8000 N the peak is 6800 N, not the 8000 a tyre without load sensitivity would make: the box
prints that it is 0.85 of twice the peak at 4000 N. This matters because a car moves load between
its tyres all the time. Accelerate and weight goes to the rear; brake and it goes to the front;
corner and it goes to the outside, by `m·a·h / track` for a centre of mass at height `h`. The
outside tyres gain less grip than the inside ones lose, so a car that leans grips less in total
than one that stays flat. In the video, that is the difference in size between the circles on
the inside and the outside of the bend.

!!! tip "Try this"
    Set the load sensitivity to 0 and the four curves become exact multiples of each other. Push
    it to 0.4 and the 8000 N curve barely clears the 6000 N one: a heavy car on narrow tyres.

### The 80 ms that stopped the hunting

Load transfer is where this car's one real bug lived, and the story shows how tightly the parts
are coupled. At first each step moved load according to the previous step's accelerations,
instantly. The driver that held the drift steered against the error in the drift angle and
nothing else. Together they hunted: in the slip-angle figure at the end of this page, the front
slip angle sawed between 0° and 17° about twice a second, 17.2° peak to peak over the held drift.

The cause was a loop. Each time the countersteer brought the front tyres to zero slip, their
sideways force reversed, the sideways acceleration jumped, and in the very next millisecond the
front loads swapped sides (in a trace of the old version, from 4658 N and 1330 N to 3052 N and
4187 N), which threw the front
force the other way again. Real suspensions do not do that: the body takes time to roll. So load
transfer now follows the accelerations through an 80 ms lag (`CarParams.loadTransferLag`), and
`DriftDriver` points the front wheels along the direction the front axle is travelling, with a
little slip for grip, instead of chasing the error. Over the same five seconds the front slip
angle now moves 0.17° peak to peak. The tests in
[`PacejkaCarTest.kt`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmFastTest/kotlin/afield/simulation/vehicles/PacejkaCarTest.kt)
keep both drivers and pin both numbers.

## One budget for two forces

A tyre that is braking hard has little left for cornering. `Tire.force(κ, α, load)` shares one
budget between the two directions: it divides each slip by the slip at its own peak, reads both
curves at the combined length of those two, and shares the result out in proportion. In pure slip
that gives back each curve exactly. In combined slip the force stays inside an ellipse whose
half-axes are the two peak forces: the *friction ellipse*, the circles under the car in the video.

The box sweeps the slip ratio from −0.5 (locking) to +0.5 (spinning) at four slip angles and
draws the force each combination makes.

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/friction_ellipse.png" embed=true wait="3.0" capture="box" open-outputs="true" padding="20" alt="A friction ellipse in the plane of lateral and longitudinal force, with four arcs inside it for slip angles of 0.02, 0.05, 0.1 and 0.2 radians; each arc runs from braking at the bottom to driving at the top, and the larger slip angles reach further right and stay close to the ellipse"}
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

Each arc starts at the bottom (braking), crosses the axis at its pure cornering force, and ends at
the top (driving). The bigger the slip angle, the further right the arc reaches; but braking or
driving hard pulls every arc back toward the middle. A rear tyre spinning up under power has
little side grip left, and that is the whole mechanism of a power-on drift.

## Grip, the limit and the drift

Below the limit this is an ordinary road car. Held at 15 m/s with the front wheels steered
0.05 rad, it settles on a circle of radius 52.5 m with a lateral acceleration of 4.34 m/s², which
is `v² / R` to four figures, and every tyre stays below its peak slip angle. The front tyres slip
more than the rear ones, so it *understeers*: push harder and it runs wide, the safe way to reach
the limit.

Floor it in second gear in the middle of a bend, and the rear tyres spin up, lose their side grip,
and their slip angle passes the peak of the curve. The rear can no longer hold the car's tail, so
the car rotates faster than the steering asks: *oversteer*. Left alone it spins; in the tests
the drift angle passes 75° within a second and a half. A driver catches it with opposite lock,
steering the front wheels the other way, out of the bend (*countersteer*), and holds it with the
throttle. `DriftDriver` does exactly that.

The box runs the video's script without drawing anything, stepping the car at its own 1 ms for
twelve seconds, and plots the three angles that tell the story.

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/slip_trace.png" embed=true wait="5.0" timeout="240" capture="box" open-outputs="true" padding="20" alt="Front slip angle, rear slip angle and drift angle in degrees over twelve seconds, with a labelled line at the curve&#39;s 8.2 degree peak; all three stay under it until five seconds, then the rear slip angle and drift angle climb to about 30 degrees and stay there while the front slip angle holds steady near 3 degrees"}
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

Read it left to right. Until five seconds every line stays under the labelled 8.2° peak: the car
grips. When the throttle goes down, the rear slip angle (orange) climbs through the peak within a
second and settles between 30° and 31°, nearly four times the angle of the most grip. The
drift angle, between where the car points and where it goes, settles at 29°. The front slip angle
(blue) stays near 3°, below its peak: the front tyres are still gripping and steering the car
while the rear ones slide. That is what a held drift is: the rear past the limit, the front
inside it.

!!! tip "Try this"
    In the drift box, change `CarParams()` to `CarParams(drive = Drive.FRONT)`. A front-driven
    car run through the same script runs wide instead: floored in second gear in the same bend,
    its radius grows from 23 m to 41 m, where the rear-driven car's tightens to 5 m as it spins.

## Planning a route in flat space

The car above is driven by hand or by a script. To send it somewhere on its own it needs a route,
and a car can't drive sideways, so planning that route means planning heading, speed and steering as well as
position, and that is why kinodynamic planning has a reputation for being hard. Clayton Ramsey's
[Kinodynamic planning shouldn't scare you](https://claytonwramsey.com/blog/flat-planning/) (paper:
[arXiv 2603.16059](https://arxiv.org/abs/2603.16059)) shows a shortcut for the large family of
*differentially flat* systems. A kinematic car is one of them: its position `y(t) = (x, y)` over
time fixes everything else.

- heading θ = `atan2(y′ᵧ, y′ₓ)`
- speed = `|y′|`
- curvature = `(y′ × y″) / |y′|³`

So you can plan a car as a curve in the plane, then read the car back off the curve. Field's version
lives in [`afield.geometry.path.planning`](https://github.com/OpenEndedGroup/Field4/blob/main/src/jvmMain/kotlin/afield/geometry/path/planning/FlatPlanning.kt),
and its answers are ordinary `FLine`s whose nodes carry `flatHeading`, `flatSpeed`, `flatCurvature` and
`flatTravelTime`. That makes it a handy way to get interesting, drivable lines into and out of Field
whether or not there is a car involved.

### 1. One edge: a polynomial and a duration

`FlatPlanning.steer(a, b, r, rho)` joins two `CarState`s (position, heading, speed, and optionally
acceleration and curvature). For each of x and y it uses the polynomial of degree `2r − 1` that
matches the position and its first `r − 1` derivatives at both ends. With `r = 2` that is a cubic
matching position and velocity, so heading and speed; `r = 3` is a quintic that also matches
acceleration and curvature, so the steering wheel doesn't jump where two edges meet. Among all curves
with those ends, this polynomial is the one with the least `∫ |y⁽ʳ⁾|² dt`.

That leaves the duration `T`. Too short and the car has to accelerate hard; too long and it dawdles,
or loops to use up the time. The steering picks the `T` that minimises

```diffstatic {data-lang=text}
J(T) = ∫₀ᵀ |y⁽ʳ⁾(t)|² dt  +  ρ·T
```

where ρ is the price of time. The integral works out to a sum of powers of `T`, so `dJ/dT = 0` is a
polynomial of degree `2r`, and `FlatPlanning.optimalDuration` takes its cheapest positive real root.

This box joins a car leaving east at speed 1 to one arriving northbound at speed 1, at the best
duration (thick yellow) and at 0.6, 2 and 4 times it, and plots `J(T)` beside them with a dot for each:

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/flat_steer.png" wait="3.0" capture="box" open-outputs="true" padding="20" timeout="300" name="vehicle-dynamics-flat-steer" embed=true alt="Left: four curves from the same start, leaving east, to the same goal heading north. The blue short-duration curve cuts inside, the thick yellow best-duration curve is a smooth arc, the orange curve runs east and turns sharply up at the end, and the purple longest one overshoots in a wide loop below the goal before arriving. Right: the cost against duration, a steep drop to a minimum at the yellow dot and then a straight rise through the orange and purple dots."}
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

The best duration is 5.08 s at a cost of 5.76. At 0.6 times that the car has to reach 2.46 to get
there in time, and the cost is 26.5; at twice and four times it, the effort is almost nothing and the
cost is almost all `ρT`, while the curve wanders further to use up the time.

### 2. Any curve is a path

Flatness also works the other way round: any smooth curve you draw is something a car could drive,
and the flat map tells you how it is pointing. This box takes waypoints every 50 pixels along a
squiggle, gives each the squiggle's tangent as its heading, joins them with steerings, and draws a car
at every 18th node of the result, turned to that node's `flatHeading`:

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/flat_squiggle.png" wait="3.0" capture="box" open-outputs="true" padding="20" timeout="300" name="vehicle-dynamics-flat-squiggle" embed=true alt="A pale grey hand-drawn squiggle with a thin blue planned path running along it, and orange car outlines spaced along the path, each pointed along the curve, round two bends and a final hook."}
import afield.geometry.path.planning.*

// A hand-drawn squiggle (in pixels, y down) to drive along.
val squiggle = fline {
    moveTo(0, 0)
    cubicTo(80, -120, 160, 120, 240, 0)
    cubicTo(300, -90, 380, -60, 420, 40)
    cubicTo(450, 120, 360, 160, 330, 90)
}

// Waypoints every 50 px along it, each taking the squiggle's own tangent as its heading, at 60 px/s.
// Time is priced in pixels too, so rho is large.
val dense = squiggle.samplePoints(2000)
fun tangent(i: Int): Double {
    val a = dense[(i - 2).coerceAtLeast(0)]
    val b = dense[(i + 2).coerceAtMost(dense.size - 1)]
    return atan2((b.y - a.y).toDouble(), (b.x - a.x).toDouble())
}
val picked = mutableListOf(0)
for (i in dense.indices) {
    val last = dense[picked.last()]
    if (hypot((dense[i].x - last.x).toDouble(), (dense[i].y - last.y).toDouble()) >= 50.0) picked += i
}
picked += dense.lastIndex
val waypoints = picked.map { CarState(dense[it].x.toDouble(), dense[it].y.toDouble(), tangent(it), 60.0) }

// Chain steerings between them; the FLine that comes back carries heading and speed per node.
val legs = waypoints.zipWithNext { a, b -> FlatPlanning.steer(a, b, r = 3, rho = 20000.0) }
val path = FLine()
var clock = 0.0
for (leg in legs) {
    leg.toFLine(24, path, clock)
    clock += leg.duration
}
println(
    legs.size.toString() +
        " legs, " +
        clock.f1 +
        " s, speed " +
        path.nodes.minOf { it.flatSpeed!! }.f1 +
        " to " +
        path.nodes.maxOf { it.flatSpeed!! }.f1 +
        " px/s",
)

// A car outline turned to a node's heading: a 24 x 12 box with a pointed front.
fun car(x: Double, y: Double, heading: Double) = fline {
    val corners = [[-12.0, -6.0], [12.0, -6.0], [17.0, 0.0], [12.0, 6.0], [-12.0, 6.0]]
    corners.forEachIndexed { i, (u, v) ->
        val px = x + u * cos(heading) - v * sin(heading)
        val py = y + u * sin(heading) + v * cos(heading)
        if (i == 0) moveTo(px, py) else lineTo(px, py)
    }
    close()
    color = vec(1.0, 0.75, 0.3, 1.0)
    thickness = 1.5
}
val cars =
    path.nodes
        .filterIndexed { i, _ -> i % 18 == 0 }
        .map { car(it.to.x.toDouble(), it.to.y.toDouble(), it.flatHeading!!) }

squiggle.apply {
    color = vec(1.0, 1.0, 1.0, 0.25)
    thickness = 6.0
}
path.apply {
    color = vec(0.45, 0.8, 1.0, 1.0)
    thickness = 1.5
}
lines(squiggle, path, *cars.toTypedArray(), w = 900.0, h = 330.0, fitToSize = true)
```

The coordinates are in pixels, so the price of time is in pixels too, hence `rho = 20000.0`. The
14 legs take 12.5 s and the speed stays between 46 and 60 px/s.

### 3. A plan around walls

`planFlat(start, goal, world)` is a sampling planner over these steerings. A `FlatWorld` turns
obstacle `FLine`s into polygons, grows them by a clearance (half the car's width), and checks each
steering at points closer together than that. The planner is an RRT: each step samples a free
position with a random heading and speed, steers to it from whichever of the eight nearest tree nodes
reaches it most cheaply without hitting anything, and tries to steer from every new node to the goal.
With a fixed `seed` it gives the same plan every time.

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/flat_plan.png" wait="3.0" capture="box" open-outputs="true" padding="20" timeout="300" name="vehicle-dynamics-flat-plan" embed=true alt="A square room with three grey walls making a zigzag. A faint blue scribble of tree edges fills the free space; a bright blue path starts at the bottom left heading up, swings right over the first wall, down and under the middle wall, up past the third wall and ends at the top right heading up, with orange car outlines along it."}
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

It finds a path of 5 legs and 24.8 s. The faint tangle is every steering the tree kept. Once the
RRT reaches the goal, `planFlat` shortcuts the path: from each waypoint it steers straight to the
furthest later waypoint it can reach without a collision, if that is cheaper than the legs in
between. That removes the detours and small loops a tree leaves where it joined two poorly matched
samples. Each remaining leg ends in a state with a matching heading, speed and curvature on both
sides, so the path is smooth all the way and the cars point along it without being told how.

### 4. Where it breaks: at rest

The flat map divides by speed. When the car stands still `y′ = 0` and has no direction, so a
`CarState` at rest gives the steering no heading at all. Here three cars at the origin are asked to
reach the same state, heading west at speed 1. The first two are at rest, one facing east and one
facing west; the third is moving east at 0.8:

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/flat_rest.png" wait="3.0" capture="box" open-outputs="true" padding="20" timeout="300" name="vehicle-dynamics-flat-rest" embed=true alt="Three panels. In the first two a car outline at the start, one pointing right and one pointing left, is joined to a grey goal car at the upper left by the same curve. In the third a car moving right curves forward and swings round in a hook before heading up and left to the goal."}
import afield.geometry.path.planning.*

// Three starts at the origin, all asked to reach the same state heading west at speed 1.
val goal = CarState(-3.0, 1.5, PI, 1.0)
val starts = [
    "at rest, facing east" to CarState(0.0, 0.0, 0.0, 0.0),
    "at rest, facing west" to CarState(0.0, 0.0, PI, 0.0),
    "moving east at 0.8" to CarState(0.0, 0.0, 0.0, 0.8),
]
val colors = [vec(1.0, 0.5, 0.3, 1.0), vec(0.45, 0.85, 1.0, 1.0), vec(1.0, 0.85, 0.3, 1.0)]

// planning units -> drawing units, with y up
fun view(f: FLine) = f * vec(80.0, -80.0, 1.0)

fun car(s: CarState, c: Vec4) = fline {
    val corners = [[-0.24, -0.12], [0.24, -0.12], [0.34, 0.0], [0.24, 0.12], [-0.24, 0.12]]
    corners.forEachIndexed { i, (u, v) ->
        val px = s.x + u * cos(s.heading) - v * sin(s.heading)
        val py = s.y + u * sin(s.heading) + v * cos(s.heading)
        if (i == 0) moveTo(px, py) else lineTo(px, py)
    }
    close()
    color = c
    thickness = 1.5
}

val drawn =
    starts
        .mapIndexed { i, (name, s) ->
            val leg = FlatPlanning.steer(s, goal, r = 3, rho = 1.0)
            println(
                name +
                    ": leaves at heading " +
                    Math.toDegrees(leg.heading(0.0)).f0 +
                    " degrees, T = " +
                    leg.duration.f2,
            )
            // offset each row so the three can be compared side by side
            val dx = i * 4.6
            [
                view(leg.toFLine(80)).apply {
                    color = colors[i]
                    thickness = 2.0
                },
                view(car(s, colors[i])),
                view(car(goal, vec(0.7, 0.7, 0.7, 1.0))),
            ].map { it + vec(dx * 80.0, 0.0, 0.0) }
        }
        .flatten()

lines(*drawn.toTypedArray(), w = 900.0, h = 260.0, fitToSize = true)
```

The two cars at rest get exactly the same curve and leave at 126°, straight toward where the goal
pulls them, whichever way they were facing. The moving car keeps its heading. For a real car, a
standing start has to be planned with a small speed, or with a turn-in-place as a separate step.
`FlatSteering.heading` reports the direction the car will start to move in, which can differ from
the heading it was given.

### 5. Change r and ρ

This box replans as you move its sliders. Higher `r` matches more derivatives and gives smoother,
slower-turning paths; higher ρ makes time expensive, so the car drives faster and turns wider. If you
draw rectangles or ellipses on the drawing layer (++alt+d++) in the 500-pixel square below the box's
top-left corner, the box uses them as the walls instead of its own two.

```diffstatic_runner {data-lang=kotlin screenshot="assets/vehicle_dynamics/flat_demo.png" wait="3.0" capture="box" open-outputs="true" padding="20" timeout="300" name="vehicle-dynamics-flat-demo" embed=true alt="Two sliders, r set to 3 and rho set to 1.00, above a square room with two grey walls, a faint tree and a bright blue path weaving between them. A line below reads r = 3, rho = 1.00 and the number of legs, the duration and the top speed."}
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

### 6. The car drives the plan

A plan for the kinematic car is only worth having if the real car above can drive it. `PathFollower`
is a driver for a `Car` that takes a plan's `FLine`: it steers by pure pursuit, aiming the rear axle
at a point a little way ahead on the path with the bicycle-model angle, and sets throttle and brake
toward each node's `flatSpeed`, taking the slowest speed over the next second or so so it brakes
before a slow stretch. This is the box behind the video at the top of the page. It plans across an
80 × 48 m yard, keeping 2.5 m from the walls, never turning tighter than 5 m, and asking the tyres for
at most 4 m/s² sideways; then it drives the Pacejka car along the plan at twice real time and measures
how far the car's centre strays from the planned line:

```diffstatic_runner {data-lang=kotlin video="assets/vehicle_dynamics/plan_drive.mp4" capture="box" open-outputs="true" wait-output="true" wait-output-kind="display" execution="launch" duration="20" fps="20" timeout="300" w="1000" embed=true name="vehicle-dynamics-plan-drive-video" alt="A yard seen from above with two grey walls. A faint blue tree of planner edges fills the free space and a yellow planned route weaves from the bottom left, over the first wall, down under the second and up to the top right. A small white car drives along the yellow line, leaving a thin blue trail that stays on it; a readout below gives its speed, how far along it is, and how far off the plan it is now, at worst and on average."}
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

The plan has 11 legs and lasts 28.3 s. The car takes 33.6 s, because it brakes earlier than the plan
for the tight turns, and its centre is never more than 0.54 m from the planned line, 0.19 m on average
(root mean square), all measured by the box as it drives. The car stays inside the grip it has: the
plan's 4 m/s² sideways limit is well under what the tyres can give, so there are no skid marks. Raise
`lateralAccelerationLimit` and `maxSpeed` in the box, and the plan starts asking for more than the
tyres can hold: the follower runs wide and the error grows.

## Where to go next

- [Particles, cloth and constraints](physics.md) is the other half of Field's physics: bodies
  made of points and springs rather than a rigid car.
- [Braitenberg vehicles](braitenberg_vehicles.md) are vehicles of another kind: no tyres or mass,
  steered by wiring between sensors and wheels.
- [Charts](chart.md) covers the `Chart` plots used for every curve here, and
  [Visualizers and controls](visualizers.md) the sliders, checkboxes and hold buttons.
- [Agent Transcript Gallery](agent_transcripts.md#vehicle_dynamics) has this page as an openable
  document.
- [Programming Vehicles in Games](https://wassimulator.com/blog/programming-vehicles-in-games)
  goes further on the game side: differentials, suspension and tuning for feel.
- [Push-T: planning with a learned world model](pusht_planning.md) plans by sampling too, but
  through a learned model of the dynamics rather than an exact flat map.
- [FLine examples](fline_examples.md) covers what you can do with the lines a plan returns.
- Clayton Ramsey's [post](https://claytonwramsey.com/blog/flat-planning/) and
  [paper](https://arxiv.org/abs/2603.16059) derive the method and include an OMPL implementation.
