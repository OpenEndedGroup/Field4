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
