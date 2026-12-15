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
