@file:afield.runtime.completion.CompletionCategory("Graphics")

/**
 * # Planar linkages: bars, pivots and a crank
 *
 * A [Linkage] is a flat machine made of rigid bars joined at pivots and turned by one crank. [linkage] builds
 * one from named parts, each placed by the parts before it:
 *
 * ```kotlin
 * val machine = linkage {
 *     ground("O", 0, 0)
 *     ground("C", 200, 0)
 *     crank("A", about = "O", length = 60)
 *     joint("B", "A" to 180, "C" to 130)              // a bar from A and a bar from C meet at B
 *     pen("P", on = "A" to "B", along = 0.5, off = 0.4) // fixed to the bar A–B, half way along and off to its left
 * }
 * val pose = machine.at(PI / 3)        // where everything is with the crank at 60°
 * lines(pose.drawing() + machine.trace("P"))
 * ```
 *
 * Lengths can be left out: give [LinkageBuilder.crank], [LinkageBuilder.joint] and [LinkageBuilder.pen] the place a pivot
 * starts at and the bars are cut to fit, which is what you want when pivots are being dragged about.
 *
 * A joint is where two circles cross, one round each pivot its bars come from. They cross twice, so a joint has a
 * [Side]. A machine keeps the assembly it was built in as the crank turns, including through a *change point*,
 * where the two crossings meet for an instant and a real mechanism's momentum carries it through: the
 * coupling rod of a locomotive's wheels stays parallel.
 *
 * When the bars cannot reach, the machine **locks**. [Linkage.range] is how far the crank can swing from where it
 * started, [Linkage.lock] says in words what stops it, and [Linkage.at] beyond the range throws [LinkageLocked].
 *
 * Coordinates are those of `lines(...)`, `y` down the page, and angles are radians from `+x` towards `+y`.
 */
package afield.geometry.kinematics

import afield.geometry.path.FLine
import afield.math.linalg.Vec2
import afield.math.linalg.Vec4
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Which of its two places a joint takes, as seen on the page walking from its first pivot to its second. */
enum class Side { LEFT, RIGHT;
    /** The side this one is not. */
    val other: Side get() = if (this == LEFT) RIGHT else LEFT
}

/** Thrown when a [Linkage] is asked for a crank angle its bars cannot reach. [joint] is the one that comes apart. */
class LinkageLocked(message: String, val joint: String, val angle: Double) : IllegalStateException(message)

internal sealed interface LinkagePart { val name: String }
internal class GroundPart(override val name: String, val x: Double, val y: Double) : LinkagePart
internal class CrankPart(override val name: String, val about: Int, val length: Double, val offset: Double) : LinkagePart
internal class JointPart(override val name: String, val a: Int, val la: Double, val b: Int, val lb: Double, val side: Side) : LinkagePart {
    val size = max(la, lb)
    fun flipped() = JointPart(name, a, la, b, lb, side.other)
}
internal class PenPart(override val name: String, val a: Int, val b: Int, val along: Double, val off: Double) : LinkagePart

/** What [linkage] builds with. Every part names the parts it hangs from, which must already be there. */
class LinkageBuilder internal constructor() {
    internal val parts = ArrayList<LinkagePart>()
    internal val plates = ArrayList<IntArray>()
    internal var start = 0.0

    private fun find(name: String): Int = parts.indexOfFirst { it.name == name }.also {
        require(it >= 0) { "There is no pivot '$name' yet. So far there is: ${parts.joinToString { p -> p.name }.ifEmpty { "nothing" }}" }
    }

    private fun add(part: LinkagePart) {
        require(parts.none { it.name == part.name }) { "There are two pivots called '${part.name}'" }
        parts += part
    }

    private fun length(value: Number, what: String) = value.toDouble().also {
        require(it.isFinite() && it > 0) { "The bar $what needs a positive length, not $value" }
    }

    // Where the parts so far are at the start, for bars cut to fit.
    private fun placed(): DoubleArray = DoubleArray(parts.size * 2).also { Linkage(parts, plates, start, surveyed = false).place(start, it) }

    /** A pivot fixed to the page at ([x], [y]). */
    fun ground(name: String, x: Number, y: Number) = add(GroundPart(name, x.toDouble(), y.toDouble()))

    /** A pivot fixed to the page at [at]. */
    fun ground(name: String, at: Vec2) = ground(name, at.x, at.y)

    /**
     * The end of the crank: a bar of [length] that turns about the pivot [about]. The machine is put together with the
     * crank at angle [start]. A second crank pin on the same axle can sit [offset] radians ahead of the first.
     */
    fun crank(name: String, about: String, length: Number, start: Double? = null, offset: Double = 0.0) {
        add(CrankPart(name, find(about), length(length, "$about–$name"), offset))
        if (start != null) this.start = start
    }

    /** The end of a crank about the pivot [about] that is at [at] when the machine is put together: its length is measured. */
    fun crank(name: String, about: String, at: Vec2) {
        val o = find(about)
        val xy = placed()
        val angle = atan2(at.y - xy[2 * o + 1], at.x - xy[2 * o])
        val first = parts.none { it is CrankPart }
        if (first) start = angle
        crank(name, about, hypot(at.x - xy[2 * o], at.y - xy[2 * o + 1]), offset = if (first) 0.0 else angle - start)
    }

    /**
     * A pivot where two bars meet: one from each pivot named, with its length. [side] picks which of the two
     * places it can be, looking from the first pivot to the second.
     */
    fun joint(name: String, first: Pair<String, Number>, second: Pair<String, Number>, side: Side = Side.LEFT) {
        require(first.first != second.first) { "The joint '$name' needs bars from two different pivots, not both from '${first.first}'" }
        add(JointPart(name, find(first.first), length(first.second, "${first.first}–$name"),
            find(second.first), length(second.second, "${second.first}–$name"), side))
    }

    /** A pivot that is at [at] when the machine is put together, with a bar cut to fit from each of [first] and [second]. */
    fun joint(name: String, first: String, second: String, at: Vec2) {
        val a = find(first)
        val b = find(second)
        val xy = placed()
        val left = (at.x - xy[2 * a]) * (xy[2 * b + 1] - xy[2 * a + 1]) - (at.y - xy[2 * a + 1]) * (xy[2 * b] - xy[2 * a]) >= 0
        joint(name, first to hypot(at.x - xy[2 * a], at.y - xy[2 * a + 1]), second to hypot(at.x - xy[2 * b], at.y - xy[2 * b + 1]),
            if (left) Side.LEFT else Side.RIGHT)
    }

    /**
     * A point fixed to the bar between two pivots, [along] of the way from the first (0) to the second (1) and [off]
     * to its left. Both are fractions of the bar, and both may be negative or more than 1. Joints can hang from
     * it too.
     */
    fun pen(name: String, on: Pair<String, String>, along: Number = 0.5, off: Number = 0.0) =
        add(PenPart(name, find(on.first), find(on.second), along.toDouble(), off.toDouble()))

    /** A point fixed to the bar between two pivots that is at [at] when the machine is put together. */
    fun pen(name: String, on: Pair<String, String>, at: Vec2) {
        val a = find(on.first)
        val b = find(on.second)
        val xy = placed()
        val dx = xy[2 * b] - xy[2 * a]
        val dy = xy[2 * b + 1] - xy[2 * a + 1]
        val px = at.x - xy[2 * a]
        val py = at.y - xy[2 * a + 1]
        val d2 = dx * dx + dy * dy
        pen(name, on, (px * dx + py * dy) / d2, (px * dy - py * dx) / d2)
    }

    /** Fill in the polygon between these pivots when the machine is drawn. It changes nothing about how it moves. */
    fun plate(vararg names: String) { plates += IntArray(names.size) { find(names[it]) } }
}

/** Build a [Linkage] from named pivots and bars. */
fun linkage(build: LinkageBuilder.() -> Unit): Linkage {
    val b = LinkageBuilder().apply(build)
    require(b.parts.any { it is CrankPart }) { "A linkage needs a crank to turn it" }
    return Linkage(b.parts, b.plates, b.start)
}

/** A flat machine of bars and pivots turned by one crank; build one with [linkage]. It is immutable. */
class Linkage internal constructor(
    internal val parts: List<LinkagePart>, internal val plates: List<IntArray>,
    /** The crank angle the machine was put together at. */
    val start: Double,
    surveyed: Boolean = true,
) {
    // How far the crank can go each way from `start`, and the joint that stops it (-1 while nothing does).
    private var back = Double.NEGATIVE_INFINITY
    private var forward = Double.POSITIVE_INFINITY
    private var backJoint = -1
    private var forwardJoint = -1
    private var unbuildable = -1

    // Where each joint passes from one side to the other, as turns of the crank from `start`: once round is `spans`.
    private val changes = arrayOfNulls<DoubleArray>(parts.size)
    private val spans = DoubleArray(parts.size)

    /** How many turns of the crank bring the whole machine back to where it was: 1, or 2 or more for a few with a change point. */
    var turns = 1
        private set

    init {
        if (surveyed) for (j in parts.indices) if (parts[j] is JointPart && unbuildable < 0) survey(j)
    }

    /** True when the crank can go all the way round. */
    val turnsFully: Boolean get() = unbuildable < 0 && forward == Double.POSITIVE_INFINITY

    /** The crank angles the machine can reach without locking; one whole period when it [turnsFully]. */
    val range: ClosedFloatingPointRange<Double>
        get() = when {
            unbuildable >= 0 -> throw locked(start)
            turnsFully -> start..start + 2 * PI * turns
            else -> start + back..start + forward
        }

    /** What stops the crank, in words, or null when it goes all the way round. */
    val lock: String?
        get() = when {
            unbuildable >= 0 -> reason(unbuildable, start)
            turnsFully -> null
            else -> "The crank swings from ${deg(start + back)} to ${deg(start + forward)}. " + reason(forwardJoint, start + forward)
        }

    /** The names of all the pivots, in the order they were added. */
    val names: List<String> get() = parts.map { it.name }

    private fun deg(a: Double) = "%.1f°".format(java.util.Locale.ROOT, a * 180 / PI)
    private fun num(a: Double) = "%.1f".format(java.util.Locale.ROOT, a)

    private fun reason(j: Int, angle: Double): String {
        val p = parts[j] as JointPart
        val xy = DoubleArray(parts.size * 2)
        place(angle, xy, j)
        val d = hypot(xy[2 * p.b] - xy[2 * p.a], xy[2 * p.b + 1] - xy[2 * p.a + 1])
        val a = parts[p.a].name
        val b = parts[p.b].name
        val bars = "the bars $a–${p.name} (${num(p.la)}) and $b–${p.name} (${num(p.lb)})"
        return "At ${deg(angle)} $a and $b are ${num(d)} apart, and $bars " +
            if (d > (p.la + p.lb + abs(p.la - p.lb)) / 2) "reach no further than ${num(p.la + p.lb)}."
            else "cannot fold closer than ${num(abs(p.la - p.lb))}."
    }

    private fun locked(angle: Double): LinkageLocked {
        if (unbuildable >= 0) return LinkageLocked("This machine cannot be put together. " + reason(unbuildable, start), parts[unbuildable].name, start)
        val j = if (angle > start) forwardJoint else backJoint
        val end = if (angle > start) start + forward else start + back
        return LinkageLocked("The machine locks before ${deg(angle)}: the crank swings from ${deg(start + back)} to ${deg(start + forward)}. " +
            reason(j, end), parts[j].name, end)
    }

    /** The square of half the gap between the joint's two places: positive when it can be reached, 0 when the bars line up. */
    private fun reach(p: JointPart, xy: DoubleArray): Double {
        val dx = xy[2 * p.b] - xy[2 * p.a]
        val dy = xy[2 * p.b + 1] - xy[2 * p.a + 1]
        val d2 = dx * dx + dy * dy
        if (d2 == 0.0) return if (p.la == p.lb) p.la * p.la else -p.size * p.size
        // Heron's formula in factors, which keeps its precision where the bars line up.
        val d = sqrt(d2)
        return (p.la + p.lb - d) * (p.la + p.lb + d) * (d - p.la + p.lb) * (d + p.la - p.lb) / (4 * d2)
    }

    private fun sideOf(j: Int, angle: Double): Side {
        val side = (parts[j] as JointPart).side
        val c = changes[j]
        if (c == null || c.isEmpty()) return side
        val u = angle - start
        val passed = if (forward == Double.POSITIVE_INFINITY) {
            val rounds = floor(u / spans[j])
            (rounds.toLong() * c.size + c.count { it <= u - rounds * spans[j] }).toInt()
        } else c.count { if (u >= 0) it in 0.0..u else it in u..0.0 }
        return if (passed % 2 == 0) side else side.other
    }

    /**
     * Fill [xy] with the first [count] pivots at crank [angle]. False when a joint's two pivots are on top of each other,
     * which leaves it free to be anywhere round them at that one angle.
     */
    internal fun place(angle: Double, xy: DoubleArray, count: Int = parts.size): Boolean {
        var certain = true
        for (i in 0 until count) when (val p = parts[i]) {
            is GroundPart -> { xy[2 * i] = p.x; xy[2 * i + 1] = p.y }
            is CrankPart -> {
                xy[2 * i] = xy[2 * p.about] + p.length * cos(angle + p.offset)
                xy[2 * i + 1] = xy[2 * p.about + 1] + p.length * sin(angle + p.offset)
            }
            is JointPart -> {
                val dx = xy[2 * p.b] - xy[2 * p.a]
                val dy = xy[2 * p.b + 1] - xy[2 * p.a + 1]
                val d = hypot(dx, dy)
                if (d < 1e-9 * p.size) certain = false
                val ux = if (d == 0.0) 1.0 else dx / d
                val uy = if (d == 0.0) 0.0 else dy / d
                val t = if (d == 0.0) 0.0 else (d * d + (p.la - p.lb) * (p.la + p.lb)) / (2 * d)
                val h = sqrt(max(reach(p, xy), 0.0)) * if (sideOf(i, angle) == Side.LEFT) 1 else -1
                xy[2 * i] = xy[2 * p.a] + t * ux + h * uy
                xy[2 * i + 1] = xy[2 * p.a + 1] + t * uy - h * ux
            }
            is PenPart -> {
                val dx = xy[2 * p.b] - xy[2 * p.a]
                val dy = xy[2 * p.b + 1] - xy[2 * p.a + 1]
                xy[2 * i] = xy[2 * p.a] + p.along * dx + p.off * dy
                xy[2 * i + 1] = xy[2 * p.a + 1] + p.along * dy - p.off * dx
            }
        }
        return certain
    }

    // Follow joint j both ways from the start, noting where it changes side and where it comes apart.
    private fun survey(j: Int) {
        val p = parts[j] as JointPart
        val xy = DoubleArray(parts.size * 2)
        // Bars that line up to within a millionth count as lining up exactly: lengths measured from a drawing are only that good.
        val small = 1e-6 * p.size * p.size
        fun gap(u: Double): Double { place(start + u, xy, j); return reach(p, xy) }
        fun base(u: Double): Double {
            place(start + u, xy, j)
            val dx = xy[2 * p.b] - xy[2 * p.a]
            val dy = xy[2 * p.b + 1] - xy[2 * p.a + 1]
            return dx * dx + dy * dy
        }
        if (gap(0.0) < -small) { unbuildable = j; return }

        val found = ArrayList<Double>()
        // Where the joint comes apart on the way from the start to `end`, or `end` if it never does.
        fun walk(end: Double): Double {
            val n = max(24, (abs(end) / (2 * PI) * SAMPLES).toInt())
            val step = end / n
            fun edge(good: Double, bad: Double): Double {
                var a = good
                var b = bad
                repeat(60) { val m = (a + b) / 2; if (gap(m) >= 0) a = m else b = m }
                return a
            }
            for ((k, watched) in [::gap, ::base].withIndex()) {
                var before = watched(-step)
                var here = watched(0.0)
                for (i in 0..n) {
                    val u = i * step
                    if (k == 0 && here < -small) return edge(u - step, u)
                    val next = if (i == n && forward != Double.POSITIVE_INFINITY) Double.NEGATIVE_INFINITY else watched(u + step)
                    // The two places close on each other: they may only come near, touch and cross, or part for good.
                    if (here <= before && here < next && here < 0.05 * p.size * p.size && (i > 0 || forward == Double.POSITIVE_INFINITY)) {
                        val low = lowest(u - step, u + step, watched)
                        val value = watched(low)
                        if (k == 0 && value < -small) return edge(u - step, low)
                        if (value <= small) {
                            // Once round is counted from the start, so a change at the very end is the one at the start.
                            val at = if (abs(low - end) < 1e-6) low - end else low
                            if (found.none { abs(it - at) < 1e-6 }) found += at
                        }
                    }
                    before = here
                    here = next
                }
            }
            return end
        }

        if (forward == Double.POSITIVE_INFINITY) {
            val span = 2 * PI * turns
            spans[j] = span
            val stop = walk(span)
            if (stop < span) {
                back = -walk(-span).let { -it }
                forward = stop
                forwardJoint = j
                backJoint = j
                found.removeAll { it > forward || it < back }
            }
        } else {
            val f = walk(forward)
            val b = walk(back)
            if (f < forward) { forward = f; forwardJoint = j }
            if (b > back) { back = b; backJoint = j }
            found.removeAll { it > forward || it < back }
        }
        changes[j] = found.sorted().toDoubleArray()
        if (forward == Double.POSITIVE_INFINITY && found.size % 2 == 1) turns *= 2
    }

    private fun lowest(from: Double, to: Double, f: (Double) -> Double): Double {
        val g = (sqrt(5.0) - 1) / 2
        var a = minOf(from, to)
        var b = max(from, to)
        repeat(70) {
            val c = b - g * (b - a)
            val d = a + g * (b - a)
            if (f(c) < f(d)) b = d else a = c
        }
        return (a + b) / 2
    }

    /** Where everything is with the crank at [angle] radians. Throws [LinkageLocked] when the bars cannot get there. */
    fun at(angle: Double): Pose = atOrNull(angle) ?: throw locked(angle)

    /** [at], or null when the bars cannot get there. */
    fun atOrNull(angle: Double): Pose? {
        if (unbuildable >= 0) return null
        val u = angle - start
        if (u > forward + 1e-9 || u < back - 1e-9) return null
        val xy = DoubleArray(parts.size * 2)
        val at = start + u.coerceIn(back, forward)
        // Where a joint could be anywhere, take it from just before.
        if (!place(at, xy)) place(at - if (u > 0) 1e-9 else -1e-9, xy)
        return Pose(this, angle, xy)
    }

    /**
     * A crank angle for running the machine, [turns] on from [start]: round and round if it can go all the way, and
     * otherwise there and back across its [range] once for each turn, slowing at the ends.
     */
    fun angleAt(turns: Double): Double {
        if (turnsFully) return start + 2 * PI * turns
        val r = range
        val half = (r.endInclusive - r.start) / 2
        if (half <= 0) return start
        val middle = (r.start + r.endInclusive) / 2
        return middle - half * cos(acos(((middle - start) / half).coerceIn(-1.0, 1.0)) + 2 * PI * turns)
    }

    // Across the range from end to end as s goes from 0 to 1, slowing at the ends when it locks there.
    private fun across(s: Double): Double {
        val r = range
        return if (turnsFully) r.start + s * (r.endInclusive - r.start) else (r.start + r.endInclusive) / 2 - (r.endInclusive - r.start) / 2 * cos(PI * s)
    }

    /** [count] poses from one end of the machine's [range] to the other. */
    fun poses(count: Int): List<Pose> = List(count) { at(across(it.toDouble() / if (turnsFully) count else max(1, count - 1))) }

    /**
     * The path of the pivot or pen [name] over the machine's [range], in [pieces] cubic pieces: a closed line when the
     * crank turns fully.
     *
     * A machine that locks can still go on if its crank backs away while the locked joint folds to its other side.
     * With [whole] the line goes on through each lock that way until it is back where it began, which
     * gives the complete curve the pen can draw.
     */
    fun trace(name: String, pieces: Int = 96, whole: Boolean = false): FLine {
        val k = index(name)
        val line = FLine()
        if (turnsFully) {
            line.moveTo(xOf(k, 0.0), yOf(k, 0.0))
            smooth(line, pieces) { s, out -> read(k, angleAt(s * turns), out) }
            return line.close()
        }
        var machine = this
        var up = true
        for (leg in 0 until if (whole) 16 else 1) {
            val m = machine
            val way = up
            val r = m.range
            fun angle(s: Double) = (r.start + r.endInclusive) / 2 - (r.endInclusive - r.start) / 2 * cos(PI * (if (way) s else 1 - s))
            if (leg == 0) line.moveTo(m.xy(k, r.start)[0], m.xy(k, r.start)[1])
            smooth(line, pieces) { s, out -> m.read(k, angle(s.coerceIn(0.0, 1.0)), out) }
            if (!whole) break
            machine = m.foldedAt(if (way) r.endInclusive else r.start)
            up = !up
            if (up && machine.sides(machine.range.start) == sides(range.start)) return line.close()
        }
        return line
    }

    private fun sides(angle: Double) = parts.indices.map { if (parts[it] is JointPart) sideOf(it, angle + 1e-9) else null }

    // This machine at a lock, with every joint whose bars are in line there folded to its other side.
    private fun foldedAt(end: Double): Linkage {
        val xy = DoubleArray(parts.size * 2)
        place(end, xy)
        val folded = parts.mapIndexed { i, p ->
            if (p !is JointPart) return@mapIndexed p
            val d = hypot(xy[2 * p.b] - xy[2 * p.a], xy[2 * p.b + 1] - xy[2 * p.a + 1])
            val now = if (sideOf(i, end) == p.side) p else p.flipped()
            if (reach(p, xy) < 1e-7 * p.size * p.size || d < 1e-4 * p.size) now.flipped() else now
        }
        return Linkage(folded, plates, end)
    }

    private fun index(name: String) = parts.indexOfFirst { it.name == name }.also { require(it >= 0) { "This machine has no pivot '$name'. It has: ${names.joinToString()}" } }
    private fun xy(k: Int, angle: Double) = at(angle).let { doubleArrayOf(it.xy[2 * k], it.xy[2 * k + 1]) }
    private fun xOf(k: Int, s: Double) = xy(k, angleAt(s))[0]
    private fun yOf(k: Int, s: Double) = xy(k, angleAt(s))[1]
    private fun read(k: Int, angle: Double, out: DoubleArray) { val p = at(angle); out[0] = p.xy[2 * k]; out[1] = p.xy[2 * k + 1] }

    /** Continue [line] along `f(0..1)` in cubic pieces that share the curve's own tangents. */
    private fun smooth(line: FLine, pieces: Int, f: (Double, DoubleArray) -> Unit) {
        val h = 1.0 / pieces
        val e = h * 1e-3
        val p = DoubleArray(2)
        val a = DoubleArray(2)
        val b = DoubleArray(2)
        fun at(s: Double): DoubleArray {
            f(s, p)
            val from = if (turnsFully) s - e else max(s - e, 0.0)
            val to = if (turnsFully) s + e else minOf(s + e, 1.0)
            f(from, a)
            f(to, b)
            return doubleArrayOf(p[0], p[1], (b[0] - a[0]) / (to - from) * h / 3, (b[1] - a[1]) / (to - from) * h / 3)
        }
        var here = at(0.0)
        for (i in 1..pieces) {
            val next = at(i * h)
            line.cubicTo(here[0] + here[2], here[1] + here[3], next[0] - next[2], next[1] - next[3], next[0], next[1])
            here = next
        }
    }

    private companion object { const val SAMPLES = 360 }
}

/** Where every pivot of a [machine] is at one crank [angle]. */
class Pose internal constructor(val machine: Linkage, val angle: Double, internal val xy: DoubleArray) {
    private fun index(name: String) = machine.parts.indexOfFirst { it.name == name }
        .also { require(it >= 0) { "This machine has no pivot '$name'. It has: ${machine.names.joinToString()}" } }

    /** Where the pivot or pen [name] is. */
    operator fun get(name: String): Vec2 = index(name).let { Vec2(xy[2 * it].toFloat(), xy[2 * it + 1].toFloat()) }

    /** The x of [name] at full precision. */
    fun x(name: String): Double = xy[2 * index(name)]

    /** The y of [name] at full precision. */
    fun y(name: String): Double = xy[2 * index(name) + 1]

    /** Where every pivot is, by name: what to build the machine from again after one of them has been moved. */
    val places: Map<String, Vec2> get() = machine.names.associateWith { this[it] }

    /** Every bar as the two pivots it joins: the crank first, then each joint's bars. */
    val bars: List<Pair<String, String>>
        get() = machine.parts.flatMap { p ->
            when (p) {
                is CrankPart -> listOf(machine.parts[p.about].name to p.name)
                is JointPart -> listOf(machine.parts[p.a].name to p.name, machine.parts[p.b].name to p.name)
                else -> emptyList()
            }
        }

    /**
     * This pose as lines to draw, back to front, with bars [width] across.
     *
     * Plates come first, then the pens' arms, the bars, the pins, and a dot of [pen] colour at each pen. A null [pen]
     * leaves the pens and their arms out. [fade] makes the whole machine fainter, for one that stands behind another.
     */
    fun drawing(width: Double = 10.0, pen: Vec4? = Vec4(1f, 0.35f, 0.45f, 1f), fade: Double = 1.0): List<FLine> =
        drawPose(this, width, pen, fade)
}
