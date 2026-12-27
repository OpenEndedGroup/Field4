import afield.audio.synth.SineLoomDocs.MeasuredPeak
import space.kscience.dataforge.meta.*
import space.kscience.dataforge.names.asName
import space.kscience.plotly.*
import space.kscience.plotly.models.*

typealias Peak = MeasuredPeak
// Measure all signed partials in held windows of the real render.
val m = SineLoomDocs.measurePartials()
val early = m.early.filter { it.audible }
val late = m.late.filter { it.audible }
fun xs(p: List<Peak>) = p.flatMap { listOf(it.hz, it.hz, Double.NaN) }
fun ys(p: List<Peak>) = p.flatMap { listOf(-60.0, it.db, Double.NaN) }
val dn = "domain".asName()
fun Axis.domain(a: Double, b: Double) = meta.set(dn, ListValue(a, b))
fun Axis.logFrequency() {
    type = AxisType.log
    range = 0.0..log10(820.0)
    tickvals([10, 30, 100, 300, 800])
    gridcolor("#334155")
    color("#cbd5e1")
}
fun Axis.magnitude() {
    range = -60.0..3.0
    tickvals([-60, -40, -20, 0])
    gridcolor("#283442")
    linecolor("#000000")
    zerolinecolor("#283442")
    color("#aaaaaa")
    zerolinewidth = 3
}
fun hz(value: Double) = value.f2
val movement =
    listOf(1, 10).joinToString(" · ") { p ->
        val i = p + 50
        "+$p ${hz(m.early[i].hz)}→${hz(m.late[i].hz)} Hz"
    }
val clip = "${m.clippedArithmeticVoices} clipped"
val spectrum =
    Plotly.plot {
            scatter {
                x.set(xs(early))
                y.set(ys(early))
                mode = ScatterMode.lines
                line.color("#57b8ff")
                line.width = 1.2
            }
            scatter {
                x.set(xs(late))
                y.set(ys(late))
                mode = ScatterMode.lines
                line.color("#ff9f43")
                line.width = 1.2
                meta["xaxis".asName()] = "x2".asValue()
                yaxis = "y2"
            }
            layout {
                title = "101 partials · $movement · $clip"
                width = 1000
                height = 620
                showlegend = false
                xaxis {
                    logFrequency()
                    showticklabels = false
                }
                yaxis {
                    title = "0.25–0.93 s · geometric · dB"
                    magnitude()
                    domain(0.56, 1.0)
                }
                yaxis(2) {
                    title = "7.00–7.68 s · arithmetic · dB"
                    magnitude()
                    anchor = "x2"
                    domain(0.0, 0.42)
                }
                meta["xaxis2"] =
                    Axis()
                        .apply {
                            logFrequency()
                            anchor = "y2"
                            title = "frequency (Hz, log scale)"
                        }
                        .toMeta()
                for (p in [0, 1, 50]) {
                    val peak = m.late[p + 50]
                    annotation {
                        text = if (p == 0) "root" else "+$p"
                        xref = "x2"
                        yref = "y2"
                        position(log10(peak.hz), peak.db)
                        ax = (if (p == 1) 42 else -38).asValue()
                        ay = (-42).asValue()
                        showarrow = true
                    }
                }
            }
        }
        .darkMode()
spectrum.layout.margin.t = 75
spectrum.layout.margin.b = 60
spectrum.layout.margin.l = 85
spectrum.layout.margin.r = 30
display("main", spectrum)
