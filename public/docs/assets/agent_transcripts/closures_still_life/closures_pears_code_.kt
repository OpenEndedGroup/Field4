/* Two pears. `lean` and `belly` are captured numbers: edit one and run the box. */
import afield.graphics.closures.*
import afield.lang.solidsl.*

fun pear(belly: Double, neck: Double, lean: Double, turn: Double, at: Vec3): SolidExpr {
    val body = smoothUnion(sphere(belly), sphere(neck).at(0, 0, belly * 1.35), belly * 0.7)
    val stem = cylinder(0.2, 0.012, 0.018).turned(0, 14, 0).at(0.01, 0, belly * 1.35 + neck + 0.06)
    return (body + stem).turned(0, lean, turn).at(at)
}

// green, blushing on the side that faces `sun`
fun ripe(green: Vec3, blushed: Vec3, middle: Vec3, sun: Vec3): (GVec3) -> GVec3 = { p ->
    val speckle = 0.93 + 0.07 * sin(p.x * 97) * sin(p.y * 113) * sin(p.z * 89)
    mix(green, blushed, smoothstep(-0.05, 0.3, dot(p - middle, sun))) * speckle
}

drawInto(table) {
    val rock = 3 * sin(renderer.frameCounter / 50.0)
    val standing = vec(-1.12, 0.1, 0.29)
    draw(
        pear(0.29, 0.14, 8 + rock, 20.0, standing),
        ripe(vec(0.42, 0.45, 0.05), vec(0.60, 0.16, 0.04), standing, vec(0.6, -0.6, 0.2)),
    )
    val lying = vec(-0.66, -0.42, 0.25)
    draw(
        pear(0.25, 0.12, 74 + rock, -35.0, lying),
        ripe(vec(0.36, 0.42, 0.04), vec(0.62, 0.30, 0.03), lying, vec(0.5, -0.5, 0.5)),
    )
}
