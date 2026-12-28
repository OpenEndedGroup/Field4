import afield.audio.synth.SineLoomDocs.MeasuredPeak
import afield.ui.visualization.darkMode
import afield.ui.visualization.stackedPanels
import space.kscience.plotly.models.*
import space.kscience.plotly.scatter

// Measure all signed partials in held windows of the real render.
val m = SineLoomDocs.measurePartials()
val early = m.early.filter { it.audible }
val late = m.late.filter { it.audible }
val br = Double.NaN
fun xs(p: List<MeasuredPeak>) = p.flatMap { listOf(it.hz, it.hz, br) }
fun ys(p: List<MeasuredPeak>) = p.flatMap { listOf(-60.0, it.db, br) }
val dbRange = -60.0..3.0
val dbTicks = [-60, -40, -20, 0]
fun hz(value: Double) = value.f2
val movement =
    listOf(1, 10).joinToString(" · ") { p ->
        val i = p + 50
        "+$p ${hz(m.early[i].hz)}→${hz(m.late[i].hz)} Hz"
    }
val clip = "${m.clippedArithmeticVoices} clipped"
val spectrum = stackedPanels(
    panelCount = 2,
    logX = true,
    xAxis = {
        title = "frequency (Hz, log scale)"
        range = 0.0..log10(820.0)
        tickvals([10, 30, 100, 300, 800])
        gridcolor("#334155")
        color("#cbd5e1")
    },
    yAxis = {
        gridcolor("#283442")
        linecolor("#000000")
        zerolinecolor("#283442")
        color("#aaaaaa")
        zerolinewidth = 3
    },
) {
    layout {
        title = "101 partials · $movement · $clip"
        width = 1000
        height = 620
        showlegend = false
    }
    panel(0, "0.25–0.93 s · geometric · dB", dbRange, dbTicks) {
        scatter {
            x.set(xs(early))
            y.set(ys(early))
            mode = ScatterMode.lines
            line.color("#57b8ff")
            line.width = 1.2
        }
    }
    panel(1, "7.00–7.68 s · arithmetic · dB", dbRange, dbTicks) {
        scatter {
            x.set(xs(late))
            y.set(ys(late))
            mode = ScatterMode.lines
            line.color("#ff9f43")
            line.width = 1.2
        }
    }
    for (p in [0, 1, 50]) {
        val peak = m.late[p + 50]
        annotation(1, ax = if (p == 1) 42 else -38, ay = -42) {
            text = if (p == 0) "root" else "+$p"
            position(log10(peak.hz), peak.db)
            showarrow = true
        }
    }
}.darkMode()
spectrum.layout.margin.t = 75
spectrum.layout.margin.b = 60
spectrum.layout.margin.l = 85
spectrum.layout.margin.r = 30
display("main", spectrum)
