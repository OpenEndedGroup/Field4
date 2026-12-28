import afield.geometry.path.*
import afield.graphics.render.*

// Click the area under the graph to move the crossbar on the leaf.
fun graph(lobe: CurveLobe, at: Double, scan: (Double) -> Unit): List<FLine> {
    val peak = lobe.maxThickness
    val area = fline {
        moveTo(605, 450)
        for (s in lobe.profile) lineTo(605 + 385 * s.t, 450 - 92 * s.thickness / peak)
        lineTo(990, 450)
        close()
        filled = true
        color = vec(0.52, 0.82, 0.93, 0.45)
        onClick = { hit -> scan(((hit.position.x - 605) / 385.0).coerceIn(0.0, 1.0)) }
    }
    val cursor = fline {
        val x = 605 + 385 * at
        moveTo(x, 450)
        lineTo(x, 350)
        color = vec(1, 0.75, 0.46, 1)
    }
    return listOf(area, cursor)
}

propUpDown<ProfilePlot>(profilePlot) = ProfilePlot(::graph)
