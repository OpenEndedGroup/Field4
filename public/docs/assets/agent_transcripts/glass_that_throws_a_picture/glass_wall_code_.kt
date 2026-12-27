// Launch it (Alt-R). The wall travels away from the glass and back until you drag the slider.
import afield.media.image.*
import afield.simulation.optics.*

val beam = glass.shine(rays = 3_000_000, spread = 0.1)
var wall = 200.0
var travelling = true
controlGroup("wall", restoreValues = false) {
    checkbox("travelling", true) { travelling = it }
    slider("distance (mm)", 20.0, 480.0, 1.0, wall) {
        wall = it
        // taking hold of the wall stops it travelling, and clears the checkbox
        travelling = false
        setControl("travelling", false, channel = "wall")
    }
}

loop {
    val distance = if (travelling) 250 - 230 * cos(AnimationClock.nowSeconds() * 0.45) else wall
    val light = glass.picture(distance, pixels = 420, margin = 0.12, beam = beam)
    showImg((light * 0.35f).clamp().toSrgb(), caption = "wall at ${distance.f0} mm")
}
