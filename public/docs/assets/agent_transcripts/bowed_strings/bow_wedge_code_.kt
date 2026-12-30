import space.kscience.plotly.Plotly
import space.kscience.plotly.layout
import space.kscience.plotly.models.AxisType
import space.kscience.plotly.models.ScatterMode
import space.kscience.plotly.scatter

/*
Each cell starts the open G moving properly, then asks whether a bow at that place, pressing
that hard, keeps it going. Schelleng's limits are the two lines: his upper one falls as one
over the distance from the bridge, his lower one as one over its square.
*/
val n = 28
val g = BowedString.violin[0]
val body = BowedBody.violin()
val places = List(n) { 0.02 * 12.0.pow(it / (n - 1.0)) }
val forces = List(n) { 0.02 * 200.0.pow(it / (n - 1.0)) }
val cells =
    places.flatMap { b -> forces.map { f -> b to f } }.parallelStream().map { (b, f) ->
        Triple(b, f, bowOneString(g, speed = 0.2, force = f, position = b, started = true).motion)
    }.toList()

val plot =
    Plotly.plot {
        fun dots(label: String, tint: String, vararg motions: BowedMotion) = scatter {
            val those = cells.filter { it.third in motions }
            name = label
            mode = ScatterMode.markers
            x.set(those.map { it.first })
            y.set(those.map { it.second })
            marker {
                size = 11
                color(tint)
            }
        }
        fun limit(label: String, force: (Double) -> Double) = scatter {
            name = label
            mode = ScatterMode.lines
            val inside = places.filter { force(it) in 0.02..4.0 }
            x.set(inside)
            y.set(inside.map(force))
            line { color("#ffffff") }
        }
        dots("one slip: the note", "#7ad9ff", BowedMotion.Helmholtz)
        dots("two or more: thin", "#5b5f8a", BowedMotion.ManySlips, BowedMotion.Sliding)
        dots("no rhythm: scratch", "#ff9e4a", BowedMotion.Raucous)
        limit("Schelleng's most") { schellengMost(g, 0.2, it) }
        limit("Schelleng's least") { schellengLeast(g, 0.2, it, body) }
        layout {
            title = "Open G, bowed at 0.2 m/s"
            width = 720
            height = 460
            xaxis {
                type = AxisType.log
                title = "bow to bridge, fraction of the string"
            }
            yaxis {
                type = AxisType.log
                title = "bow force, N"
            }
        }
    }
display("wedge", plot.darkMode())
displayOpen("wedge")
