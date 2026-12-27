// Launch it (Alt-R). The wall travels away from the glass and back; stop it to place it by hand.
import afield.media.image.*
import afield.simulation.optics.*

val beam = glass.shine(rays = 3_000_000, spread = 0.1)
var wall = 200.0
var travelling = true
controlGroup("wall") {
    checkbox("travelling", true) { travelling = it }
    slider("distance (mm)", 20.0, 480.0, 1.0, wall) { wall = it }
}

loop {
    if (travelling) wall = 250 - 230 * cos(AnimationClock.nowSeconds() * 0.45)
    val light = glass.picture(wall, pixels = 420, margin = 0.12, beam = beam)
    showImg((light * 0.35f).clamp().toSrgb(), caption = "wall at ${wall.f0} mm")
}
