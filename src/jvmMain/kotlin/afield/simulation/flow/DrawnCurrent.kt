/**
 * Currents that follow what you draw.
 *
 * [currentAlong] places eddies on both sides of a line and finds the speeds that send the flow along it. [walledBy] adds eddies on an
 * outline until nothing crosses it. Both are the same small calculation, [fitCurrent]: the eddies are given, the flow should have
 * certain speeds in certain places, and the eddies' own speeds are unknown. The flow is a sum over the eddies, so that is a linear
 * least-squares problem, solved once.
 */

package afield.simulation.flow

import afield.geometry.path.FLine
import afield.math.linalg.Vec2
import afield.runtime.lifecycle.BoxInterrupt
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Something asked of a flow: at ([x], [y]) its velocity in the direction ([dx], [dy]) should be [speed].
 *
 * It says nothing about the velocity across that direction. For a whole velocity, ask twice.
 *
 * @property dx the direction, of length 1.
 * @property dy the direction, of length 1.
 * @property weight how much this one matters beside the others.
 */
data class FlowTarget(val x: Double, val y: Double, val dx: Double, val dy: Double, val speed: Double, val weight: Double = 1.0)

/** The targets that ask for the whole [velocity] at [p]. */
fun flowTargets(p: Vec2, velocity: Vec2, weight: Number = 1.0): List<FlowTarget> = [
    FlowTarget(p.x.toDouble(), p.y.toDouble(), 1.0, 0.0, velocity.x.toDouble(), weight.toDouble()),
    FlowTarget(p.x.toDouble(), p.y.toDouble(), 0.0, 1.0, velocity.y.toDouble(), weight.toDouble()),
]

/**
 * The current with eddies at these [places] that comes closest to [targets]. The speeds that the places have already are ignored.
 *
 * To describe a flow you have as a few dozen eddies, spread some places over it, and ask for its velocity at a grid of points.
 *
 * @param places where the eddies are and how far each reaches.
 * @param targets what is asked of the flow. There should be more of these than places.
 * @param ridge how strongly to prefer slow eddies. Raise it when large ones cancel each other out.
 */
fun fitCurrent(places: List<Eddy>, targets: List<FlowTarget>, ridge: Double = 1e-4): Current {
    val n = places.size
    if (n == 0) return Current(emptyList())
    require(ridge > 0.0) { "the ridge has to be above 0, got $ridge" }
    val unit = Current(places.map { it.copy(speed = 1.0) })
    val g = unit.grid
    // Two eddies that share no cell never act on the same target. Row i of the matrix is 0 before `first[i]`, and is kept from there.
    val first = IntArray(n) { it }
    for (c in 0 until g.nx * g.ny) {
        val from = g.starts[c]
        val to = g.starts[c + 1]
        val lowest = (from until to).minOfOrNull { g.items[it] } ?: continue
        for (k in from until to) first[g.items[k]] = min(first[g.items[k]], lowest)
    }
    val a = Array(n) { DoubleArray(it - first[it] + 1) }
    val b = DoubleArray(n)
    val row = DoubleArray(n)
    for (t in targets) {
        // the eddies that reach this target, and what each does to it at a speed of 1
        val i = kotlin.math.floor((t.x - g.x0) / g.cell).toInt()
        val j = kotlin.math.floor((t.y - g.y0) / g.cell).toInt()
        if (i !in 0 until g.nx || j !in 0 until g.ny) continue
        val from = g.starts[j * g.nx + i]
        val to = g.starts[j * g.nx + i + 1]
        for (k in from until to) row[g.items[k]] = t.weight * unit.eddies[g.items[k]].speedAt(t)
        for (k in from until to) {
            val p = g.items[k]
            if (row[p] == 0.0) continue
            b[p] += row[p] * t.weight * t.speed
            for (l in from until to) if (g.items[l] <= p) a[p][g.items[l] - first[p]] += row[p] * row[g.items[l]]
        }
    }
    val scale = (0 until n).sumOf { a[it].last() } / n
    if (scale == 0.0) return Current(emptyList())
    var more = ridge
    while (true) {
        choleskySolve(a, first, b, more * scale)?.let { speeds -> return Current(places.mapIndexed { k, e -> e.copy(speed = speeds[k]) }) }
        more *= 10
    }
}

/** What an eddy of speed 1 adds to the component that [t] asks about. */
private fun Eddy.speedAt(t: FlowTarget): Double {
    val y1 = (t.x - x) / radius
    val y2 = (t.y - y) / radius
    val r = hypot(y1, y2)
    if (r >= 1.0) return 0.0
    val near = 1 - r
    return -56 * near * near * near * near * near * (5 * r + 1) / Eddy.PEAK * (y2 * t.dx - y1 * t.dy)
}

/**
 * Solve `(a + ridge) x = b` for a symmetric [a], or null if rounding has made that impossible.
 *
 * Row i of [a] holds columns `first[i]..i`; everything before them is 0, and stays 0 in the factor. Eddies listed row by row, as from
 * a grid, overlap only their neighbours in the list, so this is far less work than the whole triangle.
 */
private fun choleskySolve(a: Array<DoubleArray>, first: IntArray, b: DoubleArray, ridge: Double): DoubleArray? {
    val n = b.size
    val l = Array(n) { DoubleArray(a[it].size) }
    for (i in 0 until n) {
        // a big fit can take a while, and this is library code: without this neither Field's watchdog nor a cancelled coroutine can stop it
        BoxInterrupt.poll()
        if (Thread.interrupted()) throw InterruptedException("fitting a current of $n eddies")
        val li = l[i]
        val fi = first[i]
        for (j in fi..i) {
            val lj = l[j]
            val fj = first[j]
            var sum = a[i][j - fi] + if (i == j) ridge else 0.0
            for (k in max(fi, fj) until j) sum -= li[k - fi] * lj[k - fj]
            if (i == j) {
                if (!(sum > 0.0)) return null
                li[i - fi] = sqrt(sum)
            } else li[j - fi] = sum / lj[j - fj]
        }
    }
    val x = b.copyOf()
    for (i in 0 until n) {
        for (k in first[i] until i) x[i] -= l[i][k - first[i]] * x[k]
        x[i] /= l[i].last()
    }
    for (i in n - 1 downTo 0) {
        x[i] /= l[i].last()
        for (k in first[i] until i) x[k] -= l[i][k - first[i]] * x[i]
    }
    return x
}

/** One continuous piece of a line, measured along its length. */
internal class Course(val xs: DoubleArray, val ys: DoubleArray) {
    private val along = DoubleArray(xs.size).also { for (i in 1 until xs.size) it[i] = it[i - 1] + hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1]) }
    val length = along.last()
    val closed = xs.size > 3 && hypot(xs.last() - xs[0], ys.last() - ys[0]) < 1e-3 * max(length, 1e-9)

    /** The point [s] along it, and the direction it runs there, into [out]. */
    fun at(s: Double, out: DoubleArray, reach: Double = length * 1e-3) {
        fun point(s: Double, axis: DoubleArray): Double {
            val q = if (closed) ((s % length) + length) % length else s.coerceIn(0.0, length)
            var k = along.binarySearch(q)
            if (k < 0) k = -k - 2
            k = k.coerceIn(0, xs.size - 2)
            val gap = along[k + 1] - along[k]
            return axis[k] + (axis[k + 1] - axis[k]) * (if (gap > 0) (q - along[k]) / gap else 0.0)
        }
        out[0] = point(s, xs)
        out[1] = point(s, ys)
        val dx = point(s + reach, xs) - point(s - reach, xs)
        val dy = point(s + reach, ys) - point(s - reach, ys)
        val d = max(hypot(dx, dy), 1e-12)
        out[2] = dx / d
        out[3] = dy / d
    }

    /** About [spacing] apart, from one end to the other, or all the way round. */
    fun stops(spacing: Double): List<Double> {
        val n = ceil(length / spacing).toInt().coerceAtLeast(if (closed) 6 else 1)
        return (0 until if (closed) n else n + 1).map { length * it / n }
    }

    /** Whether ([x], [y]) is nearer than [distance] to any of it. */
    fun nearer(x: Double, y: Double, distance: Double): Boolean {
        for (i in 1 until xs.size) {
            val dx = xs[i] - xs[i - 1]
            val dy = ys[i] - ys[i - 1]
            val t = (((x - xs[i - 1]) * dx + (y - ys[i - 1]) * dy) / max(dx * dx + dy * dy, 1e-18)).coerceIn(0.0, 1.0)
            if (hypot(xs[i - 1] + dx * t - x, ys[i - 1] + dy * t - y) < distance) return true
        }
        return false
    }
}

/** The pieces of this line that have any length. */
internal fun FLine.courses(): List<Course> {
    val out = ArrayList<Course>()
    val xs = ArrayList<Double>()
    val ys = ArrayList<Double>()
    fun finish() {
        if (xs.size > 1) out += Course(xs.toDoubleArray(), ys.toDoubleArray())
        xs.clear()
        ys.clear()
    }
    uniform_linearize(96) { p, instruction ->
        if (instruction < 0) finish()
        if (xs.isEmpty() || p.x.toDouble() != xs.last() || p.y.toDouble() != ys.last()) {
            xs += p.x.toDouble()
            ys += p.y.toDouble()
        }
    }
    finish()
    return out.filter { it.length > 0.0 }
}

/**
 * A current that flows along [line], from its start to its end.
 *
 * What flows along a line has to come back, or it would pile up at the end. It returns on both sides, spread out over [reach] so that
 * it is slow there. The flow is [speed] along the line and falls to about half that at half of [width] to either side. Where the line
 * bends in less than about its width, or runs close beside itself, no flow could do all of this, and you get the nearest one.
 *
 * Any line will do: `fline { … }`, a letter's outline, or a stroke of the drawing layer, `notation.strokes.last().toFLine()`.
 *
 * @param line where to flow. Several pieces make several currents, and a closed one goes round and round.
 * @param speed how fast, in units a second. Below 0 it runs from the end to the start.
 * @param width how wide the current is.
 * @param reach how far to either side the water may come back, in widths. 2 is tight, with a strong flow back right beside the line.
 * @param swell the speed as a fraction of [speed], for each place on the line from 0 at its start to 1 at its end. The pressure of
 *   a pen can go here.
 */
fun currentAlong(line: FLine, speed: Number, width: Number, reach: Number = 8, swell: (Double) -> Number = { 1.0 }): Current {
    val w = width.toDouble()
    require(w > 0.0) { "a current needs a width above 0, got $width" }
    val places = ArrayList<Eddy>()
    val targets = ArrayList<FlowTarget>()
    val at = DoubleArray(4)
    for (course in line.courses()) {
        // rows of eddies on both sides, small ones close to the line and larger ones further out
        for ((radius, aside) in ROWS) if (radius == ROWS[0].first || radius <= reach.toDouble()) for (s in course.stops(0.3 * radius * w)) {
            course.at(s, at, w / 8)
            for (side in [-1, 1]) places += Eddy(at[0] - at[3] * aside * w * side, at[1] + at[2] * aside * w * side, radius * w, 0.0)
        }
        for (s in course.stops(w / 2)) {
            course.at(s, at, w / 8)
            val (x, y, dx, dy) = at
            val here = speed.toDouble() * swell(s / course.length).toDouble()
            for ((aside, share, weight) in PROFILE) if (aside < max(reach.toDouble(), 2.0) * 0.6) for (side in if (aside == 0.0) [0] else [-1, 1]) {
                val px = x - dy * aside * w * side
                val py = y + dx * aside * w * side
                // inside a bend, a place beside the line is on it further along
                if (aside > 0.0 && course.nearer(px, py, aside * w * 0.9)) continue
                targets += FlowTarget(px, py, dx, dy, here * share, weight)
                targets += FlowTarget(px, py, -dy, dx, 0.0, weight)
            }
        }
    }
    return fitCurrent(places, targets)
}

/** The rows of eddies beside a drawn line: how far each reaches, and how far from the line it is, in widths. */
private val ROWS = [2.0 to 0.5, 4.0 to 1.5, 8.0 to 3.0]

/** What a drawn current should do beside its line: how many widths away, what fraction of its speed, and how much that matters. */
private val PROFILE = [Triple(0.0, 1.0, 1.0), Triple(0.5, 0.5, 0.5), Triple(1.0, 0.0, 0.5), Triple(2.0, 0.0, 0.5), Triple(3.0, 0.0, 0.3), Triple(4.5, 0.0, 0.3)]

/**
 * This current with eddies added along [outline], so that it runs beside the outline and does not cross it.
 *
 * Draw a pond and the flow stays in it. Draw an island and the flow goes round. The result is a sum of eddies like any other, so the
 * wall is close to tight and not perfectly so: [crossing] says how much still gets through.
 *
 * @param outline the wall. It may have several pieces.
 * @param grain how far apart the added eddies are, or null for a hundred and sixtieth of the outline. Smaller follows sharper
 *   corners and narrower currents, and takes longer: the time goes up with the cube of how many there are.
 */
fun Current.walledBy(outline: FLine, grain: Double? = null): Current {
    val courses = outline.courses()
    if (courses.isEmpty()) return this
    val spacing = grain ?: (courses.sumOf { it.length } / 160)
    require(spacing > 0.0) { "a wall needs a grain above 0, got $grain" }
    val places = ArrayList<Eddy>()
    val targets = ArrayList<FlowTarget>()
    val at = DoubleArray(4)
    val now = CurrentSample()
    for (course in courses) {
        for ((every, radius) in [1.0 to 5.0, 3.0 to 15.0]) for (s in course.stops(every * spacing)) {
            course.at(s, at, spacing / 4)
            places += Eddy(at[0], at[1], radius * spacing, 0.0)
        }
        for (s in course.stops(spacing / 3)) {
            course.at(s, at, spacing / 8)
            sample(at[0], at[1], now)
            targets += FlowTarget(at[0], at[1], -at[3], at[2], at[3] * now.u - at[2] * now.v)
        }
    }
    return this + fitCurrent(places, targets, ridge = 1e-7)
}

/** The fastest that this current crosses [outline] anywhere, in units a second. */
fun Current.crossing(outline: FLine): Double {
    val at = DoubleArray(4)
    val now = CurrentSample()
    return outline.courses().maxOfOrNull { course ->
        course.stops(course.length / 2000).maxOf { s ->
            course.at(s, at, course.length / 8000)
            sample(at[0], at[1], now)
            abs(at[2] * now.v - at[3] * now.u)
        }
    } ?: 0.0
}
