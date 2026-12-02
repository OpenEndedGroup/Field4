import afield.simulation.optics.*

// Geiser's f/4 triplet: radius, distance to the next surface, index after it,
// published at 50 mm and scaled here to the phone lens's 4 mm.
val triplet = LensPrescription.cookeTriplet(focalLength = 4.0)
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val orange = vec(1.0, 0.6, 0.2, 1.0)
var field = 15.0

fun draw() {
    val parts = triplet.sideView(
        fields = [0.0, field],
        colors = [cyan, orange],
        scale = 90.0,
        left = 90.0,
        axis = 180.0,
        maxFieldDeg = 20.0,
        rays = 9,
    )
    showPlane(
        parts,
        channel = "side",
        width = 600,
        height = 338,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 360.0),
        interactive = false,
    )
    val rms = 1000 * triplet.rmsSpotRadius(field)
    markdown(
        "readout",
        "focal length ${triplet.paraxialFocalLength().f2} mm; at ${field.f1}° the rays spread over ${rms.f1} µm (rms) on the sensor",
    )
}

draw()
controlGroup {
    slider("field angle", 0.0, 25.0, step = 0.5, initialValue = 15.0) {
        field = it
        draw()
    }
}
