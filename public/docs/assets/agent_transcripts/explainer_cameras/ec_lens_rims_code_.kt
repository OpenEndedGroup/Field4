import afield.simulation.optics.*

val bare = LensPrescription.cookeTriplet(focalLength = 4.0)
// How high a ray from 20° meets each surface when nothing stops it.
val needed = bare.clearSemiApertures(20.0)
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val orange = vec(1.0, 0.6, 0.2, 1.0)
var rim = 0.8

fun draw() {
    // The front element (surfaces 0, 1) and the back one (5, 6) get rims.
    val lens = LensPrescription(
        "rimmed triplet",
        bare.surfaces.mapIndexed { i, s -> if (i in [0, 1, 5, 6]) s.copy(semiDiameter = rim * needed[i]) else s },
        bare.stopSemiDiameter,
    )
    val parts = lens.sideView(
        fields = [0.0, 20.0],
        colors = [cyan, orange],
        scale = 90.0,
        left = 90.0,
        axis = 180.0,
        maxFieldDeg = 20.0,
        rays = 13,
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
    val lost = 100 * lens.vignetting(20.0)
    markdown(
        "readout",
        "rims at ${(100 * rim).f0}% of the clear height: the rims stop ${lost.f0}% of the beam from 20°, none from straight ahead",
    )
}

draw()
controlGroup {
    slider("rim", 0.5, 1.05, step = 0.01, initialValue = 0.8) {
        rim = it
        draw()
    }
}
