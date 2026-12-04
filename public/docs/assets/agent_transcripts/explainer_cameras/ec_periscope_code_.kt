import afield.simulation.optics.*

val triplet = LensPrescription.cookeTriplet(focalLength = 15.0)
val cyan = vec(0.4, 0.9, 1.0, 1.0)
val orange = vec(1.0, 0.6, 0.2, 1.0)
var index = 1.517

fun draw() {
    val folded = LensPrescription.periscope(triplet, prismSide = 5.0, prismIndex = index, deviationDeg = -90.0)
    val parts = folded.sideView(
        fields = [0.0, 5.0],
        colors = [cyan, orange],
        scale = 13.0,
        left = 60.0,
        axis = 50.0,
        maxFieldDeg = 5.0,
        rays = 11,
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
    val leak = 100 * folded.vignetting(5.0)
    markdown(
        "readout",
        "prism index ${index.f3}: focal length ${folded.paraxialFocalLength().f2} mm (unfolded ${triplet.paraxialFocalLength().f2} mm); ${leak.f0}% of the beam from 5° is lost",
    )
}

draw()
controlGroup {
    slider("prism index", 1.3, 1.8, step = 0.005, initialValue = 1.517) {
        index = it
        draw()
    }
}
