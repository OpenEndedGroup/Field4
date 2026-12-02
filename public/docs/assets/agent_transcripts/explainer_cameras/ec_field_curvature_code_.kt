import afield.geometry.path.FLine
import afield.simulation.optics.*
import kotlin.math.abs

val lenses = [LensPrescription.cookeTriplet(focalLength = 4.0), LensPrescription.smartphone()]
val colors = [vec(1.0, 0.6, 0.2, 1.0), vec(0.4, 0.9, 1.0, 1.0)]
val faint = [vec(1.0, 0.6, 0.2, 0.5), vec(0.4, 0.9, 1.0, 0.5)]
val left = 70.0
val right = 610.0
val top = 30.0
val bottom = 330.0
val maxField = 38.0
val range = 0.1 // mm of focus shift either side of the sensor

fun x(field: Double) = left + (right - left) * field / maxField
fun y(shift: Double) = (top + bottom) / 2 - (bottom - top) / 2 * shift / range

val parts = mutableListOf(
    fline {
        moveTo(left, top)
        lineTo(left, bottom)
        moveTo(left, y(0.0))
        lineTo(right, y(0.0))
        color = vec(1.0, 1.0, 1.0, 0.5)
        thickness = 1.0
    },
)
for (f in [10.0, 20.0, 30.0]) parts += fline {
    moveTo(x(f), y(0.0) - 4)
    lineTo(x(f), y(0.0) + 4)
    color = vec(1.0, 1.0, 1.0, 0.5)
}
for ((n, lens) in lenses.withIndex()) for (tangential in [true, false]) {
    parts += fline {
        var down = false
        for (k in 0..76) {
            val field = maxField * k / 76
            val shift = lens.focusShift(field, tangential)
            if (shift.isNaN() || abs(shift) > range) {
                down = false
                continue
            }
            if (down) lineTo(x(field), y(shift)) else moveTo(x(field), y(shift))
            down = true
        }
        color = if (tangential) colors[n] else faint[n]
        thickness = if (tangential) 2.0 else 1.0
    }
}
showPlane(
    parts,
    channel = "curvature",
    width = 600,
    height = 338,
    padding = 0.0,
    window = Rect(0.0, 0.0, 640.0, 360.0),
    interactive = false,
)
markdown(
    "readout",
    "field angle 0–38° across, ±0.1 mm of focus up and down. Petzval sum: triplet (orange) ${lenses[0].petzvalSum().f3}/mm, phone lens (cyan) ${lenses[1].petzvalSum().f3}/mm",
)
