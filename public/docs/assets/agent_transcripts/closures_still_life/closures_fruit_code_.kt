/* A bowl of oranges. Each fruit is the same solid at another size and place. */
import afield.graphics.closures.*
import afield.lang.solidsl.*

fun orange(x: Double, y: Double, z: Double, size: Double) =
    smoothDifference(sphere(size), sphere(size * 0.16).at(0, 0, size * 1.08), size * 0.12)
        .turned(20, 15 * x, 0)
        .at(x, y, z)

drawInto(table) {
    val bowl = sphere(0.62).shelled(0.025) - cuboid(2, 2, 1).at(0, 0, 0.55)
    val foot = cylinder(0.1, 0.24, 0.20)
    draw(bowl.at(0, 0.35, 0.68), { p -> mix(vec(0.02, 0.09, 0.16), vec(0.05, 0.32, 0.38), smoothstep(0.1, 0.75, p.z)) })
    draw(foot.at(0, 0.35, 0.05), flat(vec(0.02, 0.09, 0.16)))
    val places = [vec(-0.27, 0.22, 0.60), vec(0.25, 0.18, 0.62), vec(0.02, 0.58, 0.63), vec(-0.02, 0.28, 0.93)]
    places.forEachIndexed { i, at ->
        val skin = vec(0.95, 0.24 + 0.05 * (i % 3), 0.015)
        draw(
            orange(at.x.d, at.y.d, at.z.d, 0.24 + 0.01 * i),
            { p -> skin * (0.94 + 0.06 * sin(p.x * 83) * sin(p.y * 91) * sin(p.z * 87)) },
        )
    }
}
