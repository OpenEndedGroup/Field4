import space.kscience.plotly.Plotly
import space.kscience.plotly.layout
import space.kscience.plotly.models.ScatterMode
import space.kscience.plotly.scatter

/*
Friction against sliding speed over one period, for the two laws. The curve goes out and back
along one line. The thermal law makes a loop: the slip heats the rosin, so it holds less on
the way back than it did on the way out.
*/
val plot =
    Plotly.plot {
        for (law in Rosin.entries) scatter {
            val run = bowOneString(speed = 0.2, force = 0.4, position = 0.13, seconds = 1.0, rosin = law)
            val slip = run.lastPeriods(run.slip, 1.0)
            val friction = run.lastPeriods(run.friction, 1.0)
            val slipping = slip.indices.filter { slip[it] != 0f }
            name = law.name
            mode = ScatterMode.lines
            x.set(slipping.map { slip[it] })
            y.set(slipping.map { friction[it] / 0.4 })
            line { color(signalPalette[law.ordinal]) }
        }
        layout {
            title = "Friction over one slip"
            width = 560
            height = 360
            xaxis { title = "sliding speed, m/s" }
            yaxis { title = "friction over bow force" }
        }
    }
display("friction", plot.darkMode())
displayOpen("friction")
