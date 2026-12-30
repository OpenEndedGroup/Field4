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
