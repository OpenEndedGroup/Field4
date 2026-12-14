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
