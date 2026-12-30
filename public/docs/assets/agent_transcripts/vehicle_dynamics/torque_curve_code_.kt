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
