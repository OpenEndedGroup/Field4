import afield.simulation.physics.*

// One implicit step of a moving 16 x 16 sheet, solved from the same state both ways.
val curves = ClothSolverRace.race()
var residual = Chart(title = "one step: residual against time", xLabel = "seconds", yLabel = "|grad E|")
var gap = Chart(title = "one step: energy above the minimum against time", xLabel = "seconds", yLabel = "E - E*")
for (chart in [residual, gap]) {
    chart.xKind = ScaleKind.LOG
    chart.yKind = ScaleKind.LOG
}
for (c in curves) {
    // drop the starting point, which sits at zero seconds
    val t = c.seconds.drop(1)
    residual = residual.line(c.name, t, c.residual.drop(1))
    gap = gap.line(c.name, t, c.energyGap.drop(1).map { maxOf(it, 1e-16) })
}
display("residual", residual)
display("gap", gap)
