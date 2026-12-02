import afield.geometry.path.FLine
import afield.simulation.optics.*

val lenses = [LensPrescription.cookeTriplet(focalLength = 4.0), LensPrescription.smartphone()]
val rowColors = [vec(1.0, 0.6, 0.2, 0.9), vec(0.4, 0.9, 1.0, 0.9)]
val fields = [0.0, 15.0, 28.0, 38.0]
val panel = 130.0 // px per panel, 50 µm across
val pxPerMm = panel / 0.050

val parts = mutableListOf<FLine>()
val rows = mutableListOf<String>()
for ((row, lens) in lenses.withIndex()) {
    val sizes = mutableListOf<String>()
    for ((n, field) in fields.withIndex()) {
        val left = 40.0 + n * (panel + 15)
        val top = 20.0 + row * (panel + 25)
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
        if (spot.isEmpty()) {
            sizes += "${field.f0}°: no rays"
            continue
        }
        val cx = spot.sumOf { it[0] } / spot.size
        val cy = spot.sumOf { it[1] } / spot.size
        parts += fline {
            for (p in spot) {
                val x = left + panel / 2 + (p[0] - cx) * pxPerMm
                val y = top + panel / 2 - (p[1] - cy) * pxPerMm
                if (x in left..left + panel && y in top..top + panel) moveTo(x, y)
            }
            pointed = true
            pointSize = 0.6
            stroked = false
            color = rowColors[row]
        }
        sizes += "${field.f0}°: ${(1000 * lens.rmsSpotRadius(field, grid = 25)).f1} µm"
    }
    rows += "${if (row == 0) "triplet" else "phone lens"}: " + sizes.joinToString(", ")
}
showPlane(
    parts,
    channel = "spots",
    width = 600,
    height = 338,
    padding = 0.0,
    window = Rect(0.0, 0.0, 640.0, 360.0),
    interactive = false,
)
markdown("readout", "rms spot radius. " + rows.joinToString("; "))
