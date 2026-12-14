# Driving a car: engine, gearbox and tyre forces

<div data-field-transcript-gallery hidden></div>

<figure class="field-margin-figure" markdown>
![The car from above in a held drift: its body turned about thirty degrees into the bend from the way it is travelling, two tan skid marks curving away behind its rear wheels.](assets/vehicle_dynamics/still_drift.png)
</figure>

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
limit and a held drift all come out of those parts; nothing in the code says "drift".

The method is the textbook one. Wassim Alhajomar's
[Programming Vehicles in Games](https://wassimulator.com/blog/programming-vehicles-in-games) walks
through it from the game programmer's side and is the post this page follows; the tyre curves are
Pacejka's, from *Tire and Vehicle Dynamics*. Words, code and figures here are made in Field.

[Open →](offline.html?file=assets/agent_transcripts/vehicle_dynamics/metadata.edn)

**Open →** shows the whole document beside the page, one box per figure. Everything is in
`afield.simulation.vehicles`:

| Type | What it is |
| --- | --- |
| `Car`, `CarParams`, `CarInputs` | the engine, gearbox, wheels and chassis, stepped every millisecond |
| `TorqueCurve` | engine torque against rpm, and so power |
| `MagicFormula` | Pacejka's curve from slip to force, with its coefficients B, C, D and E |
| `Tire` | a longitudinal and a lateral curve, load sensitivity, and combined slip |
| `DriftDriver` | a scripted driver that catches a slide and holds it |
| `CarView`, `frictionCircleLines` | the car from above and each tyre's friction budget, as FLines |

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
