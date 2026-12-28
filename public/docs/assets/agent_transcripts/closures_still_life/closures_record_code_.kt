/* One closure, before and after: the lambda, the shape it traces to, and the numbers it captured. */
import afield.graphics.closures.*

fun disc(centre: Vec2, radius: Double): (GVec2) -> GFloat = { p -> length(p - centre) - radius }

val a = recordOf(disc(vec(0.2, 0.1), 0.3))
val b = recordOf(disc(vec(-0.5, 0.4), 0.05))
check(a.shape == b.shape)

markdown(
    """
~~~glsl
${a.shape.trimIndent()}
~~~

| | k[0] | k[1] | k[2] |
| --- | --- | --- | --- |
| first disc | ${a.values.joinToString(" | ") { it.f2 }} |
| second disc | ${b.values.joinToString(" | ") { it.f2 }} |
""",
)
