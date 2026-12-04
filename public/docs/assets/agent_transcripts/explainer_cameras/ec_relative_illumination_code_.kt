import afield.simulation.optics.*
import kotlin.math.PI
import kotlin.math.cos

val bare = LensPrescription.cookeTriplet(focalLength = 4.0)
val needed = bare.clearSemiApertures(20.0)
val rimmed = LensPrescription(
    "rimmed triplet",
    bare.surfaces.mapIndexed { i, s -> if (i in [0, 1, 5, 6]) s.copy(semiDiameter = 0.8 * needed[i]) else s },
    bare.stopSemiDiameter,
)
val lenses = [bare, rimmed, LensPrescription.smartphone()]
val colors = [vec(1.0, 0.6, 0.2, 1.0), vec(1.0, 0.6, 0.2, 0.5), vec(0.4, 0.9, 1.0, 1.0)]
val left = 70.0
val right = 610.0
val top = 30.0
val bottom = 330.0
val maxField = 24.0

fun x(field: Double) = left + (right - left) * field / maxField
fun y(brightness: Double) = bottom - (bottom - top) * brightness

val parts = mutableListOf(
    fline {
        moveTo(left, top)
        lineTo(left, bottom)
        lineTo(right, bottom)
        color = vec(1.0, 1.0, 1.0, 0.5)
        thickness = 1.0
    },
)
for (f in [10.0, 20.0]) parts += fline {
    moveTo(x(f), bottom)
    lineTo(x(f), bottom + 6)
    color = vec(1.0, 1.0, 1.0, 0.5)
}
parts += fline {
    for (k in 0..24) {
        val c = cos(k * PI / 180)
        if (k == 0) moveTo(x(0.0), y(1.0)) else lineTo(x(k.toDouble()), y(c * c * c * c))
    }
    color = vec(0.7, 0.7, 0.7, 0.8)
    thickness = 1.0
}
val at20 = mutableListOf<Double>()
for ((n, lens) in lenses.withIndex()) {
    parts += fline {
        for (k in 0..12) {
            val field = 2.0 * k
            val b = lens.relativeIllumination(field, grid = 48)
            if (k == 0) moveTo(x(field), y(b)) else lineTo(x(field), y(b))
        }
        color = colors[n]
        thickness = 2.0
    }
    at20 += lens.relativeIllumination(20.0, grid = 48)
}
showPlane(
    parts,
    channel = "illumination",
    width = 600,
    height = 338,
    padding = 0.0,
    window = Rect(0.0, 0.0, 640.0, 360.0),
    interactive = false,
)
val c20 = cos(20 * PI / 180)
markdown(
    "readout",
    "field angle 0–24° across, brightness 0–1 up. At 20°: cos⁴ ${(100 * c20 * c20 * c20 * c20).f0}%, bare triplet ${(100 * at20[0]).f0}%, rimmed ${(100 * at20[1]).f0}%, phone lens ${(100 * at20[2]).f0}%",
)
