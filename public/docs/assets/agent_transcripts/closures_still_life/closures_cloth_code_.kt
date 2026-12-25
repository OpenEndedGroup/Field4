/* A striped cloth, and the picture's frame on the wall behind it. */
import afield.graphics.closures.*
import afield.lang.solidsl.*

drawInto(table) {
    val linen = vec(0.66, 0.60, 0.50)
    val blue = vec(0.04, 0.10, 0.26)
    draw(
        { p -> p.z },
        { p ->
            val stripe = abs(fract(p.x * 1.6 + 0.25) - 0.5)
            mix(linen, blue, smoothstep(0.30, 0.31, stripe) * (1 - smoothstep(0.40, 0.41, stripe)))
        },
    )
    val frame = cuboid(2.3, 0.1, 2.3).rounded(0.02) - cuboid(2.0, 0.4, 2.0)
    draw(frame.at(0, 1.55, 2.1), { p -> vec(0.24, 0.12, 0.04) * (0.9 + 0.1 * sin(p.x * 21 + 4 * sin(p.z * 5))) })
}
