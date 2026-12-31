package afield.lang.solidsl

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Random expressions over every node of the algebra, for the tests that check a rule on trees nobody chose. */

internal class Dice(seed: Long) {
    val r = Random(seed)
    fun within(a: Double, b: Double) = a + (b - a) * r.nextDouble()
    fun either(chance: Double) = r.nextDouble() < chance
    fun sign() = if (r.nextBoolean()) 1.0 else -1.0
}

internal fun Dice.profile(depth: Int): Profile {
    if (depth == 0) return when (r.nextInt(5)) {
        0 -> Profile.circle(within(0.1, 0.9))
        1, 2 -> Profile.rect(within(0.1, 2.0), within(0.1, 2.0))
        3 -> Profile.star(3 + r.nextInt(5), within(0.5, 1.0), within(0.15, 0.5))
        else -> (3 + r.nextInt(4)).let { n ->
            Profile.Polygon(List(n) { i -> (2 * PI * (i + within(0.0, 0.8)) / n).let { a -> within(0.2, 1.1).let { P2(it * cos(a), it * sin(a)) } } })
        }
    }
    fun child() = profile(depth - 1)
    return when (r.nextInt(10)) {
        0 -> Profile.Offset(child(), within(-0.1, 0.3))
        1, 2 -> Profile.Translate(child(), within(-0.8, 0.8), within(-0.8, 0.8))
        3 -> Profile.Rotate(child(), within(0.0, 360.0))
        4 -> if (either(0.5)) within(0.4, 1.6).let { Profile.Scale(child(), it, it * sign()) } else Profile.Scale(child(), within(0.4, 1.8), within(0.4, 1.8))
        5 -> Profile.Fold(child(), if (either(0.5)) 90.0 * r.nextInt(4) else within(0.0, 360.0))
        6 -> Profile.Repeat(child(), within(0.8, 2.5), if (either(0.3)) 0.0 else within(0.8, 2.5), r.nextInt(3), r.nextInt(3))
        7 -> Profile.Union(listOf(child(), if (either(0.1)) Profile.Empty else child()))
        8 -> Profile.Intersect(listOf(child(), child()))
        else -> Profile.Difference(listOf(child(), child()))
    }
}

/** Twisted and tapered at once, half of the time by a lot. */
internal fun Dice.sweep(profile: Profile): SolidExpr.Extrude {
    val height = within(0.3, 2.5)
    val top = when (r.nextInt(6)) { 0 -> 0.0; 1 -> within(0.0, 0.3); 2, 3 -> within(0.3, 1.0); else -> within(1.0, 4.0) }
    return SolidExpr.Extrude(profile, height, twistDegrees = sign() * if (either(0.5)) within(5.0, 90.0) else within(90.0, 540.0), scaleTop = top)
}

internal fun Dice.solid(depth: Int): SolidExpr {
    if (depth == 0) return when (r.nextInt(8)) {
        0 -> sphere(within(0.2, 1.0))
        1 -> cuboid(within(0.2, 2.0), within(0.2, 2.0), within(0.2, 2.0))
        2 -> cylinder(within(0.2, 2.0), within(0.1, 0.9), if (either(0.5)) within(0.0, 0.9) else 0.4)
        3 -> gyroid(within(0.4, 7.0), within(0.05, 0.4))
        4 -> if (either(0.3)) profile(r.nextInt(3)).revolved(within(30.0, 330.0)) else profile(r.nextInt(3)).revolved()
        5 -> profile(r.nextInt(3)).let { p -> if (either(0.5)) p.extruded(within(0.3, 2.0)) else p.extruded(within(0.3, 2.0), twistDegrees = within(-400.0, 400.0)) }
        else -> sweep(profile(r.nextInt(3)))
    }
    fun child() = solid(depth - 1)
    fun part() = if (either(0.08)) SolidExpr.Empty else child()
    return when (r.nextInt(14)) {
        0 -> SolidExpr.Translate(child(), within(-0.8, 0.8), within(-0.8, 0.8), within(-0.8, 0.8))
        1 -> SolidExpr.Rotate(child(), within(0.0, 360.0), within(0.0, 360.0), within(0.0, 360.0))
        2 -> SolidExpr.Rotate(child(), 90.0 * r.nextInt(4), 90.0 * r.nextInt(4), 90.0 * r.nextInt(4))
        3 -> SolidExpr.Scale(child(), sign() * within(0.4, 1.7), within(0.4, 1.7), within(0.4, 1.7))
        4 -> SolidExpr.Mirror(child(), within(-1.0, 1.0), within(-1.0, 1.0), within(0.1, 1.0))
        5 -> SolidExpr.Fold(child(), within(-1.0, 1.0), within(-1.0, 1.0), within(0.1, 1.0), within(-0.3, 0.3))
        6, 7 -> SolidExpr.Repeat(
            child(), within(0.8, 3.0), if (either(0.3)) 0.0 else within(0.8, 3.0), if (either(0.5)) 0.0 else within(0.8, 3.0),
            r.nextInt(3) - 1, r.nextInt(3) - 1, r.nextInt(3) - 1,
        )
        8 -> SolidExpr.Round(child(), within(0.0, 0.2))
        9 -> SolidExpr.Shell(child(), within(0.02, 0.2))
        10 -> SolidExpr.Union(listOf(child(), part(), child()))
        11 -> SolidExpr.Intersect(listOf(child(), child()))
        12 -> SolidExpr.Difference(listOf(child(), part()))
        else -> if (either(0.5)) smoothUnion(child(), child(), within(0.05, 0.4)) else smoothDifference(child(), child(), within(0.05, 0.4))
    }
}
