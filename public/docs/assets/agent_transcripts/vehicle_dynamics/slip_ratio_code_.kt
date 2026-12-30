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
