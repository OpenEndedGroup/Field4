import afield.geometry.path.FLine
import afield.simulation.optics.*

val patent = LensPrescription.smartphone()
val fields = [0.0, 15.0, 28.0, 38.0]
val panel = 150.0 // px per panel, 20 µm across
val umPerPanel = 20.0
var strength = 1.0

fun draw() {
    val lens = patent.withAsphereStrength(strength)
    val parts = mutableListOf<FLine>()
    val sizes = mutableListOf<String>()
    for ((n, field) in fields.withIndex()) {
        val left = 10.0 + n * (panel + 10)
        val top = 40.0
        parts += fline {
            moveTo(left, top)
            lineTo(left + panel, top)
            lineTo(left + panel, top + panel)
            lineTo(left, top + panel)
            lineTo(left, top)
            color = vec(1.0, 1.0, 1.0, 0.3)
            thickness = 1.0
        }
        val spot = lens.spot(field, grid = 25)
        if (spot.isEmpty()) continue
        val cx = spot.sumOf { it[0] } / spot.size
        val cy = spot.sumOf { it[1] } / spot.size
        val k = panel / umPerPanel * 1000 // px per mm
        parts += fline {
            for (p in spot) {
                val x = left + panel / 2 + (p[0] - cx) * k
                val y = top + panel / 2 - (p[1] - cy) * k
                if (x in left..left + panel && y in top..top + panel) moveTo(x, y)
            }
            pointed = true
            pointSize = 0.6
            stroked = false
            color = vec(0.4, 0.9, 1.0, 0.9)
        }
        sizes += "${field.f0}°: ${(1000 * lens.rmsSpotRadius(field, grid = 25)).f1} µm"
    }
    showPlane(
        parts,
        channel = "spots",
        width = 600,
        height = 225,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 240.0),
        interactive = false,
    )
    markdown("readout", "asphere strength ${strength.f2}; rms spot radius at " + sizes.joinToString(", "))
}

draw()
controlGroup {
    slider("asphere strength", 0.0, 1.2, step = 0.01, initialValue = 1.0) {
        strength = it
        draw()
    }
}
