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
