import afield.simulation.optics.*

// A 10 mm lens at f/2: spherical front, even-asphere back, sensor at the paraxial focus.
val cyan = vec(0.4, 0.9, 1.0, 1.0)
var a4 = 0.0009

fun draw() {
    val lens = LensPrescription(
        "asphere singlet",
        [
            LensSurface(radius = 7.0, thickness = 3.0, index = 1.545),
            LensSurface(radius = -16.0, thickness = 8.0, index = 1.0, asphere = [a4]),
        ],
        stopSemiDiameter = 2.5,
    ).focused()
    val parts = lens.sideView(fields = [0.0], colors = [cyan], scale = 40.0, left = 100.0, axis = 180.0, rays = 15)
    showPlane(
        parts,
        channel = "side",
        width = 600,
        height = 338,
        padding = 0.0,
        window = Rect(0.0, 0.0, 640.0, 360.0),
        interactive = false,
    )
    val rms = 1000 * lens.rmsSpotRadius(0.0)
    markdown("readout", "A₄ = ${a4.f5}: the rays meet within ${rms.f1} µm (rms)")
}

draw()
controlGroup {
    slider("A4", -0.0005, 0.002, step = 0.00005, initialValue = 0.0009) {
        a4 = it
        draw()
    }
}
