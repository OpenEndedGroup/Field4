/* A twisted candle. The twist is a number in the buffer, so it can turn while you watch. */
import afield.graphics.closures.*
import afield.lang.solidsl.*

drawInto(table) {
    val seconds = renderer.frameCounter / 60.0
    val here = vec(1.05, 0.15, 0)
    val twist = 260 + 80 * sin(seconds * 0.5)
    val stick = Profile.star(6, 0.13, 0.095).offset(0.012).extruded(1.05, twistDegrees = twist)
    draw(stick.at(here.x, here.y, 0.08), { p -> mix(vec(0.55, 0.03, 0.03), vec(0.85, 0.12, 0.06), p.z) })
    draw(cylinder(0.08, 0.30, 0.27).rounded(0.015).at(here.x, here.y, 0.055), flat(vec(0.50, 0.33, 0.09)))
    draw(cylinder(0.12, 0.008).at(here.x, here.y, 1.17), flat(vec(0.02, 0.02, 0.02)))
    // the flame leans and stretches; a colour above 1 is one the room's light cannot explain
    val sway = 0.012 * sin(seconds * 7) + 0.008 * sin(seconds * 11.3)
    val tall = 0.17 + 0.012 * sin(seconds * 9)
    val flame = smoothUnion(sphere(0.042), cone(tall, 0.036).at(0, 0, tall / 2), 0.03).turned(0, sway * 300, 0)
    draw(
        flame.at(here.x, here.y, 1.25),
        { p -> mix(vec(9.0, 5.0, 1.4), vec(6.0, 1.6, 0.2), smoothstep(1.24, 1.42, p.z)) },
    )
}
