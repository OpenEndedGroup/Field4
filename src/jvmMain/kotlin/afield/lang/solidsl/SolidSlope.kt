@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.lang.solidsl

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * How steep a [SolidExpr]'s field can be, and so how far a marching ray may step.
 *
 * ```kotlin
 * val post = Profile.rect(2.0, 0.6).extruded(2.0, twistDegrees = 90.0)
 * post.slope().bound        // 1.27: the field never changes faster than this
 * post.slope().stepScale    // 0.79: so a step of 0.79 times its value crosses nothing
 * ```
 *
 * # Safe to march and exact are different claims
 *
 * A field is an *exact* distance when its value is the distance to the surface. It is *safe to march*
 * when its value is never more than that distance, which only needs a slope of at most 1: a field that
 * reads `d` and climbs no faster than 1 cannot reach zero within `d`. If the slope is at most `L`, a
 * step of `d / L` is safe for the same reason.
 *
 * A pointwise `max` of two distances is safe and not exact. It takes its slope from whichever child is
 * larger, so it is no steeper than its steepest child; outside an edge it reads less than the true
 * distance, never more. So booleans march at full speed. [fieldNotes] says where a field is not
 * exact, [slope] how fast it can be marched, and neither decides the other.
 *
 * # Twist and taper
 *
 * At height `z` the profile's field `f` is asked about the point turned by `ωz` and divided by
 * `s = 1 + σz`, and its answer is multiplied by `s`. Its slope along `z` is then
 * `σ (f - g·q) + s ω (g × q)`, with `q` the profile point and `g` the gradient of `f` there.
 *
 * When `f` is an exact distance, `q - f g` is the nearest point `c` of the outline and `g` has length 1.
 * The two terms are `-σ g·c` and `s ω g × c`: the parts of `c` along and across `g`. Together they are at
 * most `|c| √(σ² + s²ω²)`, however far away `q` is. Bounds on the two parts taken one at a time may come from
 * different points of the outline, so those have to be added: `σ |g·c| + s |ω| |g × c|`. A twist is steep in proportion to the outline's
 * reach, not to the distance from the axis. [arm] follows that reach through the profile's nodes.
 *
 * A profile scaled by different amounts in x and y is the exception: `g × q` then does grow with
 * distance. The bound for it holds near the solid only, and [toStepField] uses the distance to the
 * solid's own cylinder further out.
 *
 * # Repeats
 *
 * A repeat asks only about the copy in the nearest cell. If the child is its own mirror image about the
 * middle of the cell, the two copies either side of a cell wall are mirror images in that wall, so the
 * field is continuous there and keeps the child's slope. If it is not, the field jumps at the wall
 * and a copy next door can be nearer than the field says. No single step scale covers that, so
 * [slope] is not proved, and [toStepField] stops each step short of the copies next door.
 */

/**
 * A bound on how fast a field changes, with where it came from.
 *
 * @property bound no difference quotient of the field exceeds this, if [isProved].
 * @property isProved false when [bound] is an allowance for something that has no proof.
 * @property reasons one line for each node that makes the field steeper than 1, or that has no proof.
 *   Empty when the field may be marched at full speed.
 */
data class SolidSlope(val bound: Double, val isProved: Boolean, val reasons: List<String>) {
    /**
     * The fraction of the field's value a ray may move: `1 / bound`. Never more than 1, so that it still
     * holds when the field is cut by a plane, which has slope 1.
     */
    val stepScale: Double get() = 1.0 / max(1.0, bound)
}

/** What an unproved slope is multiplied by. A guess, and [SolidSlope.reasons] calls it one wherever it is used. */
private const val GUESS = 2.5

/** How steep this shape's field can be, read off the tree. Every step scale in the package comes from here. */
fun SolidExpr.slope(): SolidSlope = when (this) {
    is SolidExpr.Sphere, is SolidExpr.Cuboid, is SolidExpr.Cylinder -> SolidSlope(1.0, true, listOf())
    SolidExpr.Empty -> SolidSlope(0.0, true, listOf())
    is SolidExpr.Gyroid -> (sqrt(3.0) * abs(scale)).let {
        SolidSlope(it, true, if (it > 1) listOf("Gyroid(scale=$scale): slope at most √3 · scale = ${short(it)}") else listOf())
    }
    is SolidExpr.Extrude -> extrudeSlope(this)
    is SolidExpr.Revolve -> profile.slope().atLeastOne()
    is SolidExpr.Translate -> child.slope()
    is SolidExpr.Rotate -> child.slope()
    is SolidExpr.Mirror -> child.slope()
    is SolidExpr.Fold -> child.slope()
    // Dividing the point by a factor steepens the field, and multiplying by the smallest factor pays it back.
    is SolidExpr.Scale -> child.slope()
    is SolidExpr.Round -> child.slope()
    is SolidExpr.Shell -> child.slope()
    is SolidExpr.Repeat -> child.slope().let { s ->
        if (isMirrored()) s else SolidSlope(
            s.bound * GUESS, false,
            s.reasons + ("Repeat($x, $y, $z): the child is not symmetric about its cell, so the next copy can be nearer than " +
                "the field says; a step scale of ${short(1 / GUESS)} is a guess"),
        )
    }
    is SolidExpr.Union -> steepest(children.map { it.slope() })
    is SolidExpr.Intersect -> steepest(children.map { it.slope() })
    is SolidExpr.Difference -> steepest(children.map { it.slope() })
    // A smooth blend's gradient is a weighted average of its children's.
    is SolidExpr.SmoothUnion -> steepest(listOf(a.slope(), b.slope()))
    is SolidExpr.SmoothDifference -> steepest(listOf(a.slope(), b.slope()))
}

/** [slope] for the 2D field. */
fun Profile.slope(): SolidSlope = when (this) {
    is Profile.Circle, is Profile.Rect, is Profile.Polygon -> SolidSlope(1.0, true, listOf())
    Profile.Empty -> SolidSlope(0.0, true, listOf())
    is Profile.Offset -> child.slope()
    is Profile.Translate -> child.slope()
    is Profile.Rotate -> child.slope()
    is Profile.Fold -> child.slope()
    is Profile.Scale -> child.slope()
    is Profile.Repeat -> child.slope().let { s ->
        if (isMirrored()) s else SolidSlope(
            s.bound * GUESS, false,
            s.reasons + ("Profile.Repeat($x, $y): the child is not symmetric about its cell, so the next copy can be nearer than " +
                "the field says; a step scale of ${short(1 / GUESS)} is a guess"),
        )
    }
    is Profile.Union -> steepest(children.map { it.slope() })
    is Profile.Intersect -> steepest(children.map { it.slope() })
    is Profile.Difference -> steepest(children.map { it.slope() })
}

/**
 * A number no difference quotient of this shape's field exceeds, or null when none can be proved:
 * [slope]'s bound, when it is proved.
 *
 * With `L` in hand a marcher standing where the field reads `d > 0` can move `d / L` in any direction
 * without crossing the surface.
 */
fun SolidExpr.lipschitz(): Double? = slope().let { if (it.isProved) it.bound else null }

private fun steepest(all: List<SolidSlope>) =
    SolidSlope(all.maxOfOrNull { it.bound } ?: 0.0, all.all { it.isProved }, all.flatMap { it.reasons }.distinct())

private fun SolidSlope.atLeastOne() = copy(bound = max(1.0, bound))

private fun short(v: Double) = "%.3g".format(v)

// ---- twist and taper -------------------------------------------------------------------------

/**
 * How far a profile's outline reaches from the axis, along and across its own gradient: bounds on
 * `|f - g·q|`, on `|g × q|`, and on the length of the two together. [across] is null when it has no bound, which
 * leaves [both] without one as well.
 */
internal class Arm(val along: Double, val across: Double?, val both: Double) {
    /**
     * The steepest a sweep gets along the axis, tapering by [taper] and turning by [twist] a unit of height. Null without a bound.
     * [along] and [across] may be reached at different points, so their terms add; only [both] is about one point.
     */
    fun climb(taper: Double, twist: Double): Double? = when {
        twist == 0.0 -> taper * along
        across == null -> null
        else -> min(taper * along + twist * across, both * hypot(taper, twist))
    }
}

/** [Arm] for this profile, or null when its field is a constant somewhere and has no outline to speak of. */
internal fun Profile.arm(): Arm? {
    fun widest(all: List<Profile>): Arm? {
        val arms = all.map { it.arm() ?: return null }
        if (arms.isEmpty()) return null
        return Arm(arms.maxOf { it.along }, arms.map { it.across ?: Double.NaN }.max().takeIf { !it.isNaN() }, arms.maxOf { it.both })
    }
    fun moved(arm: Arm?, by: Double) = arm?.let { Arm(it.along + by, it.across?.plus(by), it.both + by) }
    return when (this) {
        // A circle's gradient points straight out from its centre, so turning it changes nothing.
        is Profile.Circle -> Arm(abs(radius), 0.0, abs(radius))
        is Profile.Rect -> hypot(x / 2, y / 2).let { Arm(it, max(abs(x), abs(y)) / 2, it) }
        is Profile.Polygon -> if (points.size < 3) null else points.maxOf { hypot(it.x, it.y) }.let { Arm(it, it, it) }
        Profile.Empty -> null
        is Profile.Offset -> child.arm()?.let { Arm(it.along + abs(delta), it.across, it.both + abs(delta)) }
        is Profile.Translate -> moved(child.arm(), child.slope().bound * hypot(x, y))
        is Profile.Rotate -> child.arm()
        is Profile.Fold -> child.arm()
        is Profile.Repeat -> moved(child.arm(), child.slope().bound * hypot(abs(x) * countX, abs(y) * countY))
        is Profile.Scale -> child.arm()?.let {
            val k = min(abs(x), abs(y))
            Arm(it.along * k, if (abs(x) == abs(y)) it.across?.times(k) else null, it.both * k)
        }
        // A min never picks an empty child, and a cut never uses one.
        is Profile.Union -> widest(children.filter { it != Profile.Empty })
        is Profile.Intersect -> widest(children)
        is Profile.Difference -> widest(children.take(1) + children.drop(1).filter { it != Profile.Empty })
    }
}

internal val SolidExpr.Extrude.isStraight: Boolean get() = twistDegrees == 0.0 && scaleTop == 1.0

/** The radius of a cylinder about the axis that holds all of this extrusion. */
internal fun SolidExpr.Extrude.reach(): Double? = profile.bounds()?.let { it.radius() * max(1.0, scaleTop) }

/**
 * The slope of a twisted or tapered extrusion. For a profile whose [Arm] has no bound across, this one holds
 * within twice the solid's own radius of the axis, and is marked unproved because it does not hold beyond.
 */
private fun extrudeSlope(e: SolidExpr.Extrude): SolidSlope {
    val p = e.profile.slope().atLeastOne()
    if (e.isStraight) return p
    val name = "Extrude(twistDegrees=${e.twistDegrees}, scaleTop=${e.scaleTop})"
    val arm = e.profile.arm()
    val reach = e.reach()
    if (arm == null || reach == null || e.height <= 0.0 || e.scaleTop < 0.0) {
        return SolidSlope(p.bound * GUESS, false, p.reasons + "$name has no bound of its own; a step scale of ${short(1 / GUESS)} is a guess")
    }
    val taper = abs(e.scaleTop - 1.0) / e.height
    val twist = abs(Math.toRadians(e.twistDegrees)) / e.height
    val climb = arm.climb(taper, twist * max(1.0, e.scaleTop))
    if (climb != null) {
        val bound = hypot(p.bound, climb)
        return SolidSlope(bound, p.isProved, if (bound > 1) p.reasons + "$name: slope at most ${short(bound)}, from how far the profile reaches" else p.reasons)
    }
    // Within 2 · reach of the axis s |g × q| is at most that times the profile's own slope, whichever way g points.
    val bound = hypot(p.bound, taper * arm.along + twist * p.bound * 2 * reach)
    return SolidSlope(
        bound, false,
        p.reasons + "$name of a non-uniformly scaled profile: slope at most ${short(bound)} near the solid, and more beyond twice its radius",
    )
}

// ---- repeats ---------------------------------------------------------------------------------

/** Whether the child is its own mirror image about the middle of its cell, along every repeated axis. */
internal fun SolidExpr.Repeat.isMirrored(): Boolean =
    listOf(x, y, z).withIndex().all { (axis, s) -> s == 0.0 || child.mirrorCentre(axis).isMiddle(s) }

internal fun Profile.Repeat.isMirrored(): Boolean =
    listOf(x, y).withIndex().all { (axis, s) -> s == 0.0 || child.mirrorCentre(axis).isMiddle(s) }

private fun Double?.isMiddle(spacing: Double) = this != null && abs(this) <= 1e-12 * abs(spacing)

private fun shared(centres: List<Double?>): Double? {
    val first = centres.firstOrNull() ?: return null
    return if (centres.all { it != null && abs(it - first) <= 1e-12 * max(1.0, abs(first)) }) first else null
}

/**
 * Where along [axis] (0, 1, 2 for x, y, z) this shape's field is symmetric: `f(2c - x) = f(x)`. Null when
 * the tree does not show it; a shape can be symmetric and still get null.
 */
internal fun SolidExpr.mirrorCentre(axis: Int): Double? = when (this) {
    is SolidExpr.Sphere, is SolidExpr.Cuboid, SolidExpr.Empty -> 0.0
    is SolidExpr.Cylinder -> if (axis < 2 || radiusLow == radiusHigh) 0.0 else null
    is SolidExpr.Gyroid -> null
    is SolidExpr.Extrude -> when {
        axis < 2 -> if (isStraight) profile.mirrorCentre(axis)
        else if (twistDegrees == 0.0) profile.mirrorCentre(axis)?.takeIf { it == 0.0 } else null
        else -> if (isStraight) height / 2 else null
    }
    is SolidExpr.Revolve -> if (axis == 2) (if (degrees >= 360.0) profile.mirrorCentre(1) else null) else if (degrees >= 360.0) 0.0 else null
    is SolidExpr.Translate -> child.mirrorCentre(axis)?.plus(when (axis) { 0 -> x; 1 -> y; else -> z })
    is SolidExpr.Rotate -> {
        // The world axis as the child sees it. It has to be one of the child's own axes.
        val m = eulerMatrix(x, y, z)
        val row = DoubleArray(3) { m[axis * 3 + it] }
        val along = (0..2).firstOrNull { abs(abs(row[it]) - 1.0) < 1e-14 }
        if (along == null) null else child.mirrorCentre(along)?.let { if (row[along] < 0) 0.0 - it else it }
    }
    is SolidExpr.Scale -> child.mirrorCentre(axis)?.times(when (axis) { 0 -> x; 1 -> y; else -> z })
    is SolidExpr.Mirror -> normalize3(x, y, z).toList().let { n ->
        if (n[axis] == 0.0) child.mirrorCentre(axis) else if (abs(n[axis]) == 1.0) child.mirrorCentre(axis)?.let { 0.0 - it } else null
    }
    is SolidExpr.Fold -> normalize3(x, y, z).toList().let { n ->
        if (n[axis] == 0.0) child.mirrorCentre(axis) else if (abs(n[axis]) == 1.0) offset * n[axis] else null
    }
    is SolidExpr.Repeat -> child.mirrorCentre(axis)?.takeIf { it == 0.0 || listOf(x, y, z)[axis] == 0.0 }
    is SolidExpr.Round -> child.mirrorCentre(axis)
    is SolidExpr.Shell -> child.mirrorCentre(axis)
    is SolidExpr.Union -> shared(children.map { it.mirrorCentre(axis) })
    is SolidExpr.Intersect -> shared(children.map { it.mirrorCentre(axis) })
    is SolidExpr.Difference -> shared(children.map { it.mirrorCentre(axis) })
    is SolidExpr.SmoothUnion -> shared(listOf(a.mirrorCentre(axis), b.mirrorCentre(axis)))
    is SolidExpr.SmoothDifference -> shared(listOf(a.mirrorCentre(axis), b.mirrorCentre(axis)))
}

/** [SolidExpr.mirrorCentre] for the 2D field, [axis] 0 or 1. */
internal fun Profile.mirrorCentre(axis: Int): Double? = when (this) {
    is Profile.Circle, is Profile.Rect, Profile.Empty -> 0.0
    is Profile.Polygon -> polygonCentre(points, axis)
    is Profile.Offset -> child.mirrorCentre(axis)
    is Profile.Translate -> child.mirrorCentre(axis)?.plus(if (axis == 0) x else y)
    is Profile.Rotate -> {
        val a = Math.toRadians(degrees)
        val row = if (axis == 0) doubleArrayOf(cos(a), -sin(a)) else doubleArrayOf(sin(a), cos(a))
        val along = (0..1).firstOrNull { abs(abs(row[it]) - 1.0) < 1e-14 }
        if (along == null) null else child.mirrorCentre(along)?.let { if (row[along] < 0) 0.0 - it else it }
    }
    is Profile.Scale -> child.mirrorCentre(axis)?.times(if (axis == 0) x else y)
    // Folded across the axis itself it is symmetric about 0; across the other one, as symmetric as the child.
    is Profile.Fold -> when (((degrees % 180.0) + 180.0) % 180.0) {
        90.0 -> if (axis == 0) 0.0 else child.mirrorCentre(1)
        0.0 -> if (axis == 1) 0.0 else child.mirrorCentre(0)
        else -> null
    }
    is Profile.Repeat -> child.mirrorCentre(axis)?.takeIf { it == 0.0 || (if (axis == 0) x else y) == 0.0 }
    is Profile.Union -> shared(children.map { it.mirrorCentre(axis) })
    is Profile.Intersect -> shared(children.map { it.mirrorCentre(axis) })
    is Profile.Difference -> shared(children.map { it.mirrorCentre(axis) })
}

/** The middle of [points] along [axis] if every edge has a mirror image about it among the others. */
private fun polygonCentre(points: List<P2>, axis: Int): Double? {
    if (points.size < 3) return 0.0
    val along = points.map { if (axis == 0) it.x else it.y }
    val centre = (along.min() + along.max()) / 2
    val tolerance = 1e-12 * max(1e-300, points.maxOf { max(abs(it.x), abs(it.y)) })
    val image = points.map { p ->
        val x = if (axis == 0) 2 * centre - p.x else p.x
        val y = if (axis == 1) 2 * centre - p.y else p.y
        points.indices.firstOrNull { abs(points[it].x - x) <= tolerance && abs(points[it].y - y) <= tolerance } ?: return null
    }
    val n = points.size
    for (i in 0 until n) {
        val step = Math.floorMod(image[(i + 1) % n] - image[i], n)
        if (step != 1 && step != n - 1) return null
    }
    // Snapped, so that rounding in a polygon's vertices does not leave a centred one off centre.
    return if (abs(centre) <= tolerance) 0.0 else centre
}

// ---- local steps -----------------------------------------------------------------------------

/**
 * How to find a clear distance: a number no larger than the distance to the shape, or to its outside when
 * the shape is being cut away. [slope] gives one number for a whole tree; this uses each child's own, so one
 * steep part does not slow a ray that is nowhere near it.
 */
internal sealed interface StepPlan {
    /** The field of [e], negated when [outside], times [scale]. */
    data class Value(val e: SolidExpr, val outside: Boolean, val scale: Double) : StepPlan

    /** Near a twisted or tapered [e], its field times [scale]; the distance to its cylinder when that is more, or is all there is. */
    data class Bounded(val e: SolidExpr.Extrude, val scale: Double, val reach: Double, val nearOnly: Boolean) : StepPlan

    /** [child], asked about the point [e] moves it to. */
    data class Moved(val e: SolidExpr, val child: StepPlan) : StepPlan

    /** [child] in the nearest cell, but no further than the copies next door, whose bounds along each axis are [low] and [high]. */
    data class NextDoor(val e: SolidExpr.Repeat, val child: StepPlan, val low: List<Double>, val high: List<Double>) : StepPlan

    data class Least(val of: List<StepPlan>) : StepPlan
    data class Greatest(val of: List<StepPlan>) : StepPlan
}

/** The plan for this tree, and whether every number in it is proved. */
internal fun SolidExpr.stepPlan(): Pair<StepPlan, Boolean> {
    var proved = true

    fun plan(e: SolidExpr, outside: Boolean): StepPlan {
        val slope = e.slope()
        fun value() = StepPlan.Value(e, outside, slope.stepScale)
        fun guess() = value().also { if (!slope.isProved) proved = false }
        fun moved(child: SolidExpr): StepPlan {
            val c = plan(child, outside)
            return if (c is StepPlan.Value && c.e === child) c.copy(e = e) else StepPlan.Moved(e, c)
        }
        fun all(children: List<StepPlan>, least: Boolean): StepPlan {
            val same = children.all { it is StepPlan.Value && it.scale == slope.stepScale }
            return if (children.isEmpty() || same) value() else if (least) StepPlan.Least(children) else StepPlan.Greatest(children)
        }
        return when (e) {
            is SolidExpr.Sphere, is SolidExpr.Cuboid, is SolidExpr.Cylinder, is SolidExpr.Gyroid, SolidExpr.Empty -> value()
            is SolidExpr.Revolve, is SolidExpr.Round, is SolidExpr.Shell, is SolidExpr.SmoothUnion, is SolidExpr.SmoothDifference -> guess()
            is SolidExpr.Extrude -> {
                val reach = e.reach()
                // Unproved for the whole of space, but proved near the solid: extrudeSlope's last case.
                val nearOnly = !slope.isProved && e.profile.slope().isProved && e.profile.arm()?.let { it.across == null } == true && e.height > 0 && e.scaleTop >= 0
                if (e.isStraight || reach == null || !(slope.isProved || nearOnly) || slope.isProved && slope.bound <= 1.0) guess()
                else if (outside) value()
                else StepPlan.Bounded(e, slope.stepScale, reach, nearOnly)
            }
            is SolidExpr.Translate -> moved(e.child)
            is SolidExpr.Rotate -> moved(e.child)
            is SolidExpr.Mirror -> moved(e.child)
            is SolidExpr.Fold -> moved(e.child)
            is SolidExpr.Scale -> moved(e.child)
            is SolidExpr.Repeat -> {
                if (e.isMirrored()) return moved(e.child)
                val b = e.child.bounds() ?: return guess()
                val spacing = listOf(abs(e.x), abs(e.y), abs(e.z))
                // The bounds are in Float, so they are widened by a little more than its rounding.
                val slack = 1e-6 * (spacing.max() + listOf(b.min.x, b.min.y, b.min.z, b.max.x, b.max.y, b.max.z).maxOf { abs(it) })
                val low = listOf(b.min.x - slack, b.min.y - slack, b.min.z - slack)
                val high = listOf(b.max.x + slack, b.max.y + slack, b.max.z + slack)
                val inside = spacing.withIndex().all { (i, s) -> s == 0.0 || (-low[i] < s / 2 && high[i] < s / 2) }
                if (!inside) return guess()
                // Cut away, the child's outside is reached no later than the cell's wall, so its own answer stands.
                val c = plan(e.child, outside)
                if (outside) StepPlan.Moved(e, c) else StepPlan.NextDoor(e, c, low, high)
            }
            is SolidExpr.Union -> all(e.children.map { plan(it, outside) }, least = !outside)
            is SolidExpr.Intersect -> all(e.children.map { plan(it, outside) }, least = outside)
            is SolidExpr.Difference -> all(
                e.children.mapIndexed { i, c -> plan(c, if (i == 0) outside else !outside) }, least = outside,
            )
        }
    }
    return plan(this, false) to proved
}

/** Whether one step scale does as well as a step function: nothing in the tree is steeper than the rest or needs a rule of its own. */
internal val StepPlan.isUniform: Boolean get() = this is StepPlan.Value

/**
 * A distance a ray may move from a point outside this shape without crossing its surface: at most the
 * true distance, and at least the field times its [SolidSlope.stepScale] wherever that is proved. Zero or
 * less on the surface and inside.
 *
 * It uses each part's own slope, the distance to the cylinder round a twisted or tapered extrusion, and
 * the gap to the copies next door in a repeat. [toGlslStep] is the same function as a shader.
 */
fun SolidExpr.toStepField(): Field3 = stepField(stepPlan().first)

/** Whether every step of [toStepField] is proved. It can be when [lipschitz] is null. */
fun SolidExpr.isStepProved(): Boolean = stepPlan().second

private const val FAR_STEP = 1e18

private fun stepField(plan: StepPlan): Field3 = when (plan) {
    is StepPlan.Value -> {
        val f = plan.e.toField3()
        val k = if (plan.outside) -plan.scale else plan.scale
        Field3 { x, y, z -> f.at(x, y, z) * k }
    }
    is StepPlan.Bounded -> {
        val f = plan.e.toField3()
        val h = plan.e.height; val reach = plan.reach; val k = plan.scale; val nearOnly = plan.nearOnly
        Field3 { x, y, z ->
            val clear = hypot(max(hypot(x, y) - reach, 0.0), max(max(-z, z - h), 0.0))
            if (nearOnly && clear > reach) clear else max(f.at(x, y, z) * k, clear)
        }
    }
    is StepPlan.Moved -> moveField(plan.e, stepField(plan.child))
    is StepPlan.NextDoor -> {
        val inCell = stepField(plan.child)
        val s = doubleArrayOf(abs(plan.e.x), abs(plan.e.y), abs(plan.e.z))
        val low = plan.low.toDoubleArray(); val high = plan.high.toDoubleArray()
        fun gap(q: Double, i: Int): Double {
            if (s[i] == 0.0) return FAR_STEP
            // Past the wall there is no next copy on that side: this is the last cell.
            val above = if (q > s[i] / 2) FAR_STEP else s[i] + low[i] - q
            val below = if (q < -s[i] / 2) FAR_STEP else q + s[i] - high[i]
            return min(above, below)
        }
        moveField(plan.e) { x, y, z -> min(inCell.at(x, y, z), min(gap(x, 0), min(gap(y, 1), gap(z, 2)))) }
    }
    is StepPlan.Least -> plan.of.map(::stepField).toTypedArray().let { fs ->
        Field3 { x, y, z -> var v = fs[0].at(x, y, z); for (i in 1 until fs.size) v = min(v, fs[i].at(x, y, z)); v }
    }
    is StepPlan.Greatest -> plan.of.map(::stepField).toTypedArray().let { fs ->
        Field3 { x, y, z -> var v = fs[0].at(x, y, z); for (i in 1 until fs.size) v = max(v, fs[i].at(x, y, z)); v }
    }
}
