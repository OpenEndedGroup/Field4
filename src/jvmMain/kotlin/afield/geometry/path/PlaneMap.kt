/**
 * Maps of the plane, and lines carried through them.
 *
 * [FLine.transform] moves a line's stored points, so a long straight segment stays straight whatever
 * the function does between its ends. [through] moves the curve itself, putting in new points where the image bends:
 *
 * ```kotlin
 * val bent = line.through { p -> vec(p.x + 20 * sin(p.y / 30), p.y) }
 * val squared = complexMap { z -> z * z }
 * val both = line.through(squared then table) // table is a Homography
 * ```
 *
 * A [PlaneMap] pushes a point and the curve's direction there, which is what a cubic needs. Marbling's drops
 * and combs, `Affine2D`, `Homography` and `LpFanMap` are all plane maps, and `then` joins any of them. A map that can
 * also [PlaneMap.pull] carries pictures: see `Img.through`.
 *
 * Where a map has no answer (a homography's horizon, the pole of `1 / z`, the cut of a logarithm) the line is
 * broken rather than drawn across.
 *
 * Tests: `PlaneMapTest`, `MarblingTest`, `LpFanMapTest`.
 */

package afield.geometry.path

import afield.app.protocol.Rect
import afield.graphics.render.filled
import afield.graphics.render.stroked
import afield.math.linalg.Complexd
import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import afield.math.linalg.vec
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max

/**
 * A point of a curve on its way through a [PlaneMap]: where it is, its derivative along the curve,
 * and how finely the curve has to be sampled around it.
 */
class MapPoint(@JvmField var x: Double = 0.0, @JvmField var y: Double = 0.0, @JvmField var dx: Double = 0.0, @JvmField var dy: Double = 0.0) {
    /** The largest speed seen so far, in units of the local size of the map being applied. */
    @JvmField var rate = 0.0

    /** Movements smaller than this do not ask for more samples. */
    @JvmField var tolerance = 0.05

    /**
     * Which side of a break in the map this point is on. Points with different values are never joined; a
     * `Homography` keeps the two sides of its horizon apart with it.
     */
    @JvmField var sheet = 0

    /** Note that a map moves points by about [amount] here and changes over a distance [scale]. */
    fun detail(amount: Double, scale: Double) {
        if (abs(amount) <= tolerance) return
        val r = hypot(dx, dy) / scale
        if (r > rate) rate = r
    }
}

/** What a [PlaneMap] does to a straight line, which decides how hard [through] has to look at it. */
enum class Bending {
    /** Straight lines stay straight and evenly spaced points stay evenly spaced: moving the stored points is exact. */
    AFFINE,

    /** Straight lines stay straight, but are cut where they cross the horizon. */
    PROJECTIVE,

    /** Lines bend, and the map calls [MapPoint.detail] to say how finely. */
    HINTED,

    /** Lines bend, and nothing is known about where, so every piece is checked at several places. */
    UNKNOWN,
}

/**
 * A map of the plane that can carry points, lines and, if it runs backwards too, pictures.
 *
 * Write one as a function with [planeMap] or [complexMap]. To implement it directly, transform the position and derivative
 * in [push]; the derivative goes through the map's Jacobian.
 */
interface PlaneMap {
    /**
     * Move [p] and its derivative forwards. Leave a coordinate infinite or NaN where the map has no answer, and
     * a line will be broken there.
     */
    fun push(p: MapPoint)

    /**
     * Move the position of [p] backwards, ignoring its derivative. Returns false when nothing lands here.
     *
     * @throws UnsupportedOperationException if the map was written without its inverse.
     */
    fun pull(p: MapPoint): Boolean =
        throw UnsupportedOperationException("this map only runs forwards; give planeMap or complexMap an `inverse` to carry pictures or go back")

    /** What this map does to straight lines. */
    val bending: Bending get() = Bending.UNKNOWN

    /** Where [p] goes. */
    operator fun invoke(p: Vec2): Vec2 = MapPoint(p.x.toDouble(), p.y.toDouble()).let { push(it); vec(it.x, it.y) }

    /** Where the point now at [p] came from, or null if nothing lands there. */
    fun inverse(p: Vec2): Vec2? = MapPoint(p.x.toDouble(), p.y.toDouble()).let { if (pull(it)) vec(it.x, it.y) else null }

    /** The image of a whole line. See [through]. */
    operator fun invoke(line: FLine): FLine = line.through(this)

    /** This map, then [next], as one map. */
    infix fun then(next: PlaneMap): PlaneMap = PlaneMapSequence(partsOf(this) + partsOf(next))

    /** The map that undoes this one. It needs [pull], and goes nowhere where that finds nothing. */
    fun reversed(): PlaneMap = Reversed(this)
}

private fun partsOf(map: PlaneMap): List<PlaneMap> = if (map is PlaneMapSequence) map.maps else listOf(map)

/** Several maps one after another, as one. */
internal class PlaneMapSequence(val maps: List<PlaneMap>) : PlaneMap {
    override val bending: Bending = maps.maxOf { it.bending }

    override fun push(p: MapPoint) {
        for (i in maps.indices) maps[i].push(p)
    }

    override fun pull(p: MapPoint): Boolean {
        for (i in maps.indices.reversed()) if (!maps[i].pull(p)) return false
        return true
    }

    override fun reversed(): PlaneMap = PlaneMapSequence(maps.reversed().map { it.reversed() })
}

internal class Reversed(val map: PlaneMap) : PlaneMap {
    override fun push(p: MapPoint) = pushNumerically(p, 1e-5) {
        if (!map.pull(it)) {
            it.x = Double.NaN
            it.y = Double.NaN
        }
    }

    override fun pull(p: MapPoint): Boolean {
        map.push(p)
        return p.x.isFinite() && p.y.isFinite()
    }

    override fun reversed(): PlaneMap = map
}

/**
 * Push [p] through [move], which only moves positions, and find its derivative by moving two neighbours as well.
 *
 * Beside a cut in the map one neighbour lands far away. The derivative then comes from the other side alone.
 *
 * @param step how far away the neighbours are, relative to the size of the numbers involved.
 */
internal inline fun pushNumerically(p: MapPoint, step: Double, move: (MapPoint) -> Unit) {
    val x = p.x
    val y = p.y
    val dx = p.dx
    val dy = p.dy
    move(p)
    val speed = hypot(dx, dy)
    if (speed == 0.0) return
    val h = step * max(speed, max(abs(x), abs(y))) / speed
    val a = MapPoint(x + dx * h, y + dy * h).also { move(it) }
    val b = MapPoint(x - dx * h, y - dy * h).also { move(it) }
    val ahead = hypot(a.x - p.x, a.y - p.y)
    val behind = hypot(p.x - b.x, p.y - b.y)
    if (hypot(a.x + b.x - 2 * p.x, a.y + b.y - 2 * p.y) <= 0.3 * max(ahead, behind)) {
        p.dx = (a.x - b.x) / (2 * h)
        p.dy = (a.y - b.y) / (2 * h)
        return
    }
    val s = if (ahead <= behind || !behind.isFinite()) h else -h
    val far = if (s > 0) a else b
    val near = MapPoint(x + dx * s / 2, y + dy * s / 2).also { move(it) }
    p.dx = (4 * near.x - far.x - 3 * p.x) / s
    p.dy = (4 * near.y - far.y - 3 * p.y) / s
}

private class FunctionMap(val step: Double, val forwards: (MapPoint) -> Unit, val backwards: ((MapPoint) -> Unit)?) : PlaneMap {
    override fun push(p: MapPoint) = pushNumerically(p, step, forwards)

    override fun pull(p: MapPoint): Boolean {
        if (backwards == null) return super.pull(p)
        backwards.invoke(p)
        return p.x.isFinite() && p.y.isFinite()
    }

    override fun reversed(): PlaneMap = if (backwards == null) super.reversed() else FunctionMap(step, backwards, forwards)
}

private fun moving(f: (Vec2) -> Vec2): (MapPoint) -> Unit = { p ->
    val q = f(vec(p.x, p.y))
    p.x = q.x.toDouble()
    p.y = q.y.toDouble()
}

private fun movingComplex(f: (Complexd) -> Complexd): (MapPoint) -> Unit = { p ->
    val q = f(Complexd(p.x, p.y))
    p.x = q.re
    p.y = q.im
}

/**
 * A map written as an ordinary function from a point to a point.
 *
 * ```kotlin
 * val ripple = planeMap { p -> vec(p.x, p.y + 8 * sin(p.x / 20)) }
 * ```
 *
 * @param inverse where the point now at `p` came from. Pictures need it and lines do not.
 * @param map where `p` goes.
 */
fun planeMap(inverse: ((Vec2) -> Vec2)? = null, map: (Vec2) -> Vec2): PlaneMap =
    FunctionMap(2e-4, moving(map), inverse?.let { moving(it) })

/**
 * A map written as a function of one complex number, `x + iy`.
 *
 * Powers, exponentials and fractions of `z` turn and scale the plane without shearing it, so small squares stay square.
 *
 * ```kotlin
 * val square = complexMap(inverse = { it.sqrt() }) { z -> z * z }
 * ```
 *
 * @param inverse where the point now at `z` came from. Pictures need it and lines do not.
 * @param map where `z` goes.
 */
fun complexMap(inverse: ((Complexd) -> Complexd)? = null, map: (Complexd) -> Complexd): PlaneMap =
    FunctionMap(1e-5, movingComplex(map), inverse?.let { movingComplex(it) })

/** A curve over `0..1`: writes its position and derivative at `t` into the point it is handed. */
internal fun interface PlaneCurve {
    fun at(t: Double, into: MapPoint)
}

/** One point of a traced curve. [broken] if nothing joins it to the point before. */
internal class Traced(val t: Double, val p: MapPoint, val broken: Boolean)

/** Where an image is and how big it is, ignoring the tenth at either end that a pole may have thrown far away. */
private class Extent(val x: Double, val y: Double, val size: Double)

/** The shortest piece of a segment worth halving, as a fraction of it: anything still wrong here is a jump. */
private const val SHORTEST = 1e-9

/** Pieces of a line of unknown shape are checked about every this fraction of the whole line. */
private const val LOOK = 1.0 / 16

/**
 * Halve intervals of [curve] until the cubics through [map] are within [tolerance]; the points in order.
 *
 * @param start how many pieces to begin with.
 * @param visible pieces well outside this are left coarse.
 * @param from the middle of the image, for [reach].
 * @param reach points farther than this from [from] are treated as infinitely far away.
 * @param share how much of the whole line this curve is, for maps that give no hint of their detail.
 * @param straight the image is known to be straight between breaks, so only look for those.
 */
private fun trace(
    curve: PlaneCurve, map: PlaneMap, tolerance: Double, maxPieces: Int, start: Int, visible: Rect? = null,
    from: Extent? = null, reach: Double = Double.POSITIVE_INFINITY, share: Double = 1.0, straight: Boolean = false,
): List<Traced> {
    val blind = map.bending == Bending.UNKNOWN
    fun at(t: Double): MapPoint {
        val p = MapPoint()
        p.tolerance = tolerance
        curve.at(t, p)
        map.push(p)
        return p
    }

    fun lost(p: MapPoint) = !(p.x.isFinite() && p.y.isFinite()) || (from != null && hypot(p.x - from.x, p.y - from.y) > reach)

    class Span(val t0: Double, val t1: Double, val a: MapPoint, val b: MapPoint) {
        val h = t1 - t0
        val mid = at((t0 + t1) / 2)
        val gone = lost(a) && lost(b)
        val cut = !gone && (lost(a) || lost(b) || a.sheet != b.sheet)

        // how far the cubic misses the true curve at p, sideways; sliding along the curve costs little
        private fun miss(p: MapPoint, u: Double): Double {
            val v = 1 - u
            val ex = v * v * (1 + 2 * u) * a.x + u * u * (3 - 2 * u) * b.x + h * u * v * (v * a.dx - u * b.dx) - p.x
            val ey = v * v * (1 + 2 * u) * a.y + u * u * (3 - 2 * u) * b.y + h * u * v * (v * a.dy - u * b.dy) - p.y
            val speed = max(hypot(p.dx, p.dy), 1e-12)
            // Doubled, because the places looked at are not always the worst.
            return (2 * abs(ex * p.dy - ey * p.dx) + 0.1 * abs(ex * p.dx + ey * p.dy)) / speed / tolerance
        }

        val badness: Double = when {
            gone -> if (h > 1.0 / 64 || !lost(mid)) (if (h > SHORTEST) Double.MAX_VALUE else 0.0) else 0.0
            cut -> if (h > SHORTEST) Double.MAX_VALUE else 0.0
            straight -> 0.0
            else -> {
                val reached = hypot(mid.x - a.x, mid.y - a.y) + hypot(b.x - mid.x, b.y - mid.y)
                val handles = h * (hypot(a.dx, a.dy) + hypot(b.dx, b.dy)) / 3
                fun outside(far: Double) = visible != null && (
                    max(a.x, max(b.x, mid.x)) < visible.x - far || minOf(a.x, b.x, mid.x) > visible.x + visible.w + far ||
                        max(a.y, max(b.y, mid.y)) < visible.y - far || minOf(a.y, b.y, mid.y) > visible.y + visible.h + far)
                if ((!blind && reached < tolerance && handles < tolerance) || h < SHORTEST || outside(reached + handles)) 0.0 else {
                    // never step over a detail the map warned about without looking
                    var worst = max(miss(mid, 0.5), h * max(mid.rate, max(a.rate, b.rate)) / 1.3)
                    if (blind) {
                        // unevenly spaced, so that a ripple cannot hide between them
                        val looks = max(2, ceil(share * h / LOOK).toInt())
                        for (k in 0 until looks) {
                            if (worst > 1.0) break
                            val u = (k + (0.618034 * (k + 1)) % 1.0) / looks
                            worst = max(worst, miss(at(t0 + h * u), u))
                        }
                    }
                    if (worst.isNaN()) Double.MAX_VALUE else worst
                }
            }
        }

        /** Still apart although there is nothing left between them: the map jumps here. */
        val jump = !cut && !gone && h < SHORTEST && hypot(b.x - a.x, b.y - a.y) > tolerance
        val drawn = !gone && !cut && !jump
    }

    val done = ArrayList<Span>()
    val queue = PriorityQueue<Span>(compareByDescending { it.badness })
    fun add(s: Span) {
        if (s.badness <= 1.0) done += s else queue += s
    }
    val seeds = Array(start + 1) { at(it / start.toDouble()) }
    for (i in 0 until start) add(Span(i / start.toDouble(), (i + 1) / start.toDouble(), seeds[i], seeds[i + 1]))
    while (queue.isNotEmpty() && done.size + queue.size < maxPieces) {
        val s = queue.poll()
        val m = (s.t0 + s.t1) / 2
        add(Span(s.t0, m, s.a, s.mid))
        add(Span(m, s.t1, s.mid, s.b))
    }
    done += queue
    done.sortBy { it.t0 }

    val out = ArrayList<Traced>(done.size + 1)
    var i = 0
    while (i < done.size) {
        if (!done[i].drawn) {
            i++
            continue
        }
        var end = i
        while (end + 1 < done.size && done[end + 1].drawn) end++
        // Halving towards a break leaves a trail of ever smaller pieces. Take each trail as one piece if that will do.
        var first = i
        var last = end
        var head: Span? = null
        var tail: Span? = null
        if (i > 0) while (first < last) {
            val s = Span(done[i].t0, done[first + 1].t1, done[i].a, done[first + 1].b)
            if (!s.drawn || s.badness > 1.0) break
            head = s
            first++
        }
        if (end < done.size - 1) while (last > (if (head == null) first else first + 1)) {
            val s = Span(done[last - 1].t0, done[end].t1, done[last - 1].a, done[end].b)
            if (!s.drawn || s.badness > 1.0) break
            tail = s
            last--
        }
        val run = ArrayList<Span>()
        if (last > first || tail == null) run += head ?: done[first]
        for (k in first + 1 until last) run += done[k]
        if (last > first || tail != null) run += tail ?: done[last]
        for ((k, s) in run.withIndex()) out += Traced(s.t0, s.a, broken = k == 0)
        out += Traced(run.last().t1, run.last().b, broken = false)
        i = end + 1
    }
    return out
}

/** A closed [curve] through [map] as a closed line. The curve must meet no breaks. */
internal fun tracedLoop(curve: PlaneCurve, map: PlaneMap, tolerance: Double, maxPieces: Int, start: Int, visible: Rect?): FLine {
    val points = trace(curve, map, tolerance, maxPieces, start, visible)
    val out = FLine()
    if (points.isEmpty()) return out
    out.moveTo(points[0].p.x, points[0].p.y)
    for (i in 1 until points.size) {
        val a = points[i - 1].p
        val b = points[i].p
        val h = (points[i].t - points[i - 1].t) / 3
        out.cubicTo(a.x + a.dx * h, a.y + a.dy * h, 0.0, b.x - b.dx * h, b.y - b.dy * h, 0.0, b.x, b.y, 0.0)
    }
    return out.close()
}

/** One straight or cubic segment of a line, with its height carried along. */
private class Segment(val a: Vec3, val node: FLine.Node, val b: Vec3) : PlaneCurve {
    val cubic = node as? FLine.CubicTo
    val dot get() = cubic == null && a.x == b.x && a.y == b.y

    override fun at(t: Double, into: MapPoint) {
        if (cubic == null) {
            into.dx = b.x.toDouble() - a.x
            into.dy = b.y.toDouble() - a.y
            into.x = a.x + into.dx * t
            into.y = a.y + into.dy * t
            return
        }
        val c = cubic.c1
        val d = cubic.c2
        into.x = along(t, a.x, c.x, d.x, b.x)
        into.y = along(t, a.y, c.y, d.y, b.y)
        into.dx = slope(t, a.x, c.x, d.x, b.x)
        into.dy = slope(t, a.y, c.y, d.y, b.y)
    }

    fun z(t: Double) = if (cubic == null) a.z + (b.z.toDouble() - a.z) * t else along(t, a.z, cubic.c1.z, cubic.c2.z, b.z)
    fun dz(t: Double) = if (cubic == null) b.z.toDouble() - a.z else slope(t, a.z, cubic.c1.z, cubic.c2.z, b.z)

    private fun along(t: Double, a: Float, c: Float, d: Float, b: Float): Double {
        val s = 1 - t
        return s * s * s * a + 3 * s * s * t * c + 3 * s * t * t * d + t * t * t * b
    }

    private fun slope(t: Double, a: Float, c: Float, d: Float, b: Float): Double {
        val s = 1 - t
        return 3 * (s * s * (c.toDouble() - a) + 2 * s * t * (d.toDouble() - c) + t * t * (b.toDouble() - d))
    }
}

private fun FLine.segments(): List<Segment> = nodes.indices.mapNotNull { i ->
    if (i == 0 || nodes[i] is FLine.MoveTo) null else Segment(endPointOf(i - 1), nodes[i], endPointOf(i))
}

private fun extentOf(lines: List<FLine>, map: PlaneMap): Extent {
    val segments = lines.flatMap { it.segments() }
    val xs = ArrayList<Double>()
    val ys = ArrayList<Double>()
    fun look(s: PlaneCurve, t: Double) {
        val p = MapPoint()
        s.at(t, p)
        map.push(p)
        if (p.x.isFinite() && p.y.isFinite()) {
            xs += p.x
            ys += p.y
        }
    }
    val total = 400
    if (segments.isEmpty()) {
        for (l in lines) for (n in l.nodes) n.toOrNull?.let { q -> look({ _, p -> p.x = q.x.toDouble(); p.y = q.y.toDouble() }, 0.0) }
    } else {
        val each = max(1, total / segments.size)
        for (i in segments.indices step max(1, segments.size / total)) for (k in 0 until each) look(segments[i], (k + 0.5) / each)
    }
    if (xs.isEmpty()) return Extent(0.0, 0.0, 1.0)
    xs.sort()
    ys.sort()
    val lo = xs.size / 10
    val hi = xs.size - 1 - lo
    val x = (xs[lo] + xs[hi]) / 2
    val y = (ys[lo] + ys[hi]) / 2
    val size = max(xs[hi] - xs[lo], ys[hi] - ys[lo])
    return Extent(x, y, if (size > 0.0) size else max(max(abs(x), abs(y)) * 1e-3, 1e-9))
}

/** The unbroken stretch of an image being drawn: a start and the nodes after it. */
private class Run(val start: Vec3, val move: FLine.Node?) {
    val nodes = ArrayList<FLine.Node>()
}

private fun FLine.carried(map: PlaneMap, tolerance: Double, within: Rect?, extent: Extent, reach: Double, maxPieces: Int): FLine {
    val out = FLine()
    out.properties.putAll(properties)
    if (map.bending == Bending.AFFINE) {
        for (n in nodes) out.nodes += n.copy { q -> MapPoint(q.x.toDouble(), q.y.toDouble()).let { map.push(it); vec(it.x, it.y, q.z) } }
        return out
    }
    val keepsStraight = map.bending == Bending.PROJECTIVE
    val length = segments().sumOf { hypot(it.b.x.toDouble() - it.a.x, it.b.y.toDouble() - it.a.y) }
    var runs = ArrayList<Run>()
    var open = false
    fun image(q: Vec3) = MapPoint(q.x.toDouble(), q.y.toDouble()).also { map.push(it) }
    fun finite(p: MapPoint) = p.x.isFinite() && p.y.isFinite()

    fun flush(close: FLine.Node?) {
        for ((i, r) in runs.withIndex()) {
            out.nodes += (if (i == 0) r.move?.copy() ?: FLine.MoveTo() else FLine.MoveTo()).set(r.start)
            out.nodes += r.nodes
            if (close != null && i == runs.size - 1) out.nodes += close.copy()
        }
        runs = ArrayList()
        open = false
    }

    var whole = true // the first run begins where the subpath does
    fun put(s: Segment, first: Boolean, move: FLine.Node?) {
        fun begin(at: MapPoint, t: Double) {
            runs += Run(vec(at.x, at.y, s.z(t)), move.takeIf { first })
            open = true
        }
        fun lineTo(p: MapPoint, t: Double) {
            runs.last().nodes += FLine.LineTo().set(vec(p.x, p.y, s.z(t))).also { it.properties.putAll(s.node.properties) }
        }
        val straight = keepsStraight && s.cubic == null
        if (s.dot || straight) {
            val a = image(s.a)
            val b = image(s.b)
            if (finite(a) && finite(b) && a.sheet == b.sheet) {
                if (!open) begin(a, 0.0)
                // closing draws this one by itself
                if (!(s.node is FLine.Close && whole && runs.size == 1)) lineTo(b, 1.0)
                return
            }
            if (s.dot) {
                open = false
                return
            }
        }
        val share = if (length > 0) hypot(s.b.x.toDouble() - s.a.x, s.b.y.toDouble() - s.a.y) / length else 1.0
        val points = trace(
            s, map, tolerance, maxPieces, if (s.cubic == null) 1 else 2, within, extent, reach,
            if (s.cubic == null) share else max(share, 4 * LOOK), straight,
        )
        for ((i, q) in points.withIndex()) {
            if (q.broken) {
                if (!(open && q.t == 0.0)) begin(q.p, q.t)
                continue
            }
            if (straight) lineTo(q.p, q.t) else {
                val a = points[i - 1]
                val h = (q.t - a.t) / 3
                runs.last().nodes += FLine.CubicTo().set(
                    vec(q.p.x, q.p.y, s.z(q.t)),
                    vec(a.p.x + a.p.dx * h, a.p.y + a.p.dy * h, s.z(a.t) + s.dz(a.t) * h),
                    vec(q.p.x - q.p.dx * h, q.p.y - q.p.dy * h, s.z(q.t) - s.dz(q.t) * h),
                ).also { it.properties.putAll(s.node.properties) }
            }
        }
        open = points.isNotEmpty() && points.last().t == 1.0
    }

    var move: FLine.Node? = null // a MoveTo nothing has been drawn from yet
    var first = true
    fun lone() {
        val m = move ?: return
        if (first) image(m.to).let { if (finite(it)) out.nodes += m.copy().set(vec(it.x, it.y, m.to.z)) }
        move = null
    }
    for (i in nodes.indices) {
        val node = nodes[i]
        if (node is FLine.MoveTo) {
            lone()
            flush(null)
            move = node
            first = true
            continue
        }
        if (i == 0) continue // with nothing before it, the first node is where the pen starts
        val s = Segment(endPointOf(i - 1), node, endPointOf(i))
        val closing = node is FLine.Close
        if (!(closing && s.dot)) {
            put(s, first, move)
            if (first) whole = runs.isNotEmpty() && runs[0].start.let { q -> image(s.a).let { q.x == it.x.toFloat() && q.y == it.y.toFloat() } }
            first = false
            move = null
        }
        if (closing) {
            if (runs.size > 1 && open && whole) {
                // broken somewhere, but not at the start: the end runs on into the beginning
                val end = runs.removeAt(runs.size - 1)
                end.nodes += runs[0].nodes
                runs[0] = end
                flush(null)
            } else flush(node.takeIf { runs.size == 1 && open && whole })
            first = true
        }
    }
    lone()
    flush(null)
    return out
}

/** How many times the size of the image a point may be from the middle of it before it counts as infinitely far away. */
private const val FAR = 1000.0

/** The default tolerance is the size of the image over this. */
private const val FINE = 4000.0

/**
 * This line carried through [map], as smooth cubics.
 *
 * New points go where the image bends, each worked out on the original line. Where the map jumps, or sends the line off to infinity,
 * the line is broken, and a closed shape comes back as open pieces. Pieces broken at infinity usually still fill correctly near the
 * middle of the image. Pieces broken at a jump may not: a disc around 0 taken through `ln` becomes one curve with nothing to fill.
 *
 * Heights, colours and other attributes are kept, and each new node takes those of the node it came from.
 *
 * @param map the map; join several with `then`.
 * @param tolerance how far, in units of the result, it may stray from the true curve. By default a
 *   4000th of the size of the image, or of [within] if you give one.
 * @param within the part of the result you are going to look at. What lies outside is worked out less finely.
 * @param maxPieces the most cubics any one segment of this line may become. Past it, the worst places
 *   have been refined first.
 */
fun FLine.through(map: PlaneMap, tolerance: Double? = null, within: Rect? = null, maxPieces: Int = 6000): FLine =
    listOf(this).through(map, tolerance, within, maxPieces)[0]

/** This line carried through a map written as a function; see [planeMap]. */
fun FLine.through(tolerance: Double? = null, within: Rect? = null, map: (Vec2) -> Vec2): FLine = through(planeMap(map = map), tolerance, within)

/** Every line of a drawing carried through [map]. The default [tolerance] comes from the size of the whole drawing. */
fun List<FLine>.through(map: PlaneMap, tolerance: Double? = null, within: Rect? = null, maxPieces: Int = 6000): List<FLine> {
    require(tolerance == null || tolerance > 0.0) { "tolerance must be above 0, got $tolerance" }
    if (map.bending == Bending.AFFINE) return map { it.carried(map, 1.0, null, Extent(0.0, 0.0, 1.0), 0.0, maxPieces) }
    val extent = extentOf(this, map)
    val seen = if (within == null) extent.size else max(within.w, within.h)
    // an FLine holds its points as floats, so there is nothing to gain below their resolution
    val fine = max(tolerance ?: (seen / FINE), 3e-7 * max(abs(extent.x), abs(extent.y)))
    return map { it.carried(map, fine, within, extent, FAR * max(extent.size, seen), maxPieces) }
}

/** Every line of a drawing carried through a map written as a function; see [planeMap]. */
fun List<FLine>.through(tolerance: Double? = null, within: Rect? = null, map: (Vec2) -> Vec2): List<FLine> =
    through(planeMap(map = map), tolerance, within)

/** A map that does nothing, for a curve that has been carried already and said how finely to look. */
private object Carried : PlaneMap {
    override val bending get() = Bending.HINTED
    override fun push(p: MapPoint) {}
}

/** One edge of [segment] drawn with a pen and carried through [map], [half] the pen's width to one side of the middle before it. */
private class InkEdge(val segment: PlaneCurve, val map: PlaneMap, val half: Double, val tolerance: Double) : PlaneCurve {
    private fun place(t: Double, into: MapPoint) {
        into.tolerance = tolerance
        segment.at(t, into)
        val before = hypot(into.dx, into.dy)
        map.push(into)
        // the ink over each bit of the line stays the same, so the width goes down as the bit gets longer
        val wide = half * before / (into.dx * into.dx + into.dy * into.dy)
        into.x -= into.dy * wide
        into.y += into.dx * wide
    }

    override fun at(t: Double, into: MapPoint) {
        place(t, into)
        val h = 1e-5
        val a = MapPoint().also { place(t + h, it) }
        val b = MapPoint().also { place(t - h, it) }
        // beside a break, or past the end of the picture, only one side has an answer
        val from = if (b.x.isFinite() && b.y.isFinite()) b else into
        val to = if (a.x.isFinite() && a.y.isFinite()) a else into
        val span = (if (from === into) 0.0 else h) + if (to === into) 0.0 else h
        val dx = if (span == 0.0) 0.0 else (to.x - from.x) / span
        val dy = if (span == 0.0) 0.0 else (to.y - from.y) / span
        into.dx = dx
        into.dy = dy
    }
}

/**
 * This line drawn with a pen of the given [width] and carried through [map] with its ink, as a filled outline.
 *
 * [through] moves a line and leaves you to say how thick to draw it. Here every bit of the line keeps the ink it had: where the map stretches
 * it the stroke gets thinner, and where the map squeezes it up the stroke gets thicker. So evenly spaced lines, which cover the paper evenly,
 * come out as dark in each place as the map has crowded the paper there. Through a
 * [afield.geometry.spatial.DensityTransport] they draw its picture:
 *
 * ```kotlin
 * val face = transportDensity(photo)
 * lines(rows.inkThrough(face, width = 0.6))
 * ```
 *
 * Strokes run into each other where the map crowds the paper by more than the gap between the lines over [width]. Ends are cut square.
 *
 * @param width how wide the pen is before the map, in the line's own units.
 * @param tolerance how far the outline may stray from the true one, as for [through].
 */
fun FLine.inkThrough(map: PlaneMap, width: Double, tolerance: Double? = null, maxPieces: Int = 6000): FLine =
    listOf(this).inkThrough(map, width, tolerance, maxPieces)[0]

/** Every line of a drawing carried through [map] with its ink. */
fun List<FLine>.inkThrough(map: PlaneMap, width: Double, tolerance: Double? = null, maxPieces: Int = 6000): List<FLine> {
    require(width > 0.0) { "width must be above 0, got $width" }
    require(tolerance == null || tolerance > 0.0) { "tolerance must be above 0, got $tolerance" }
    val extent = extentOf(this, map)
    val fine = max(tolerance ?: (extent.size / FINE), 3e-7 * max(abs(extent.x), abs(extent.y)))
    return map { it.inked(map, width, fine, extent, maxPieces) }
}

private fun FLine.inked(map: PlaneMap, width: Double, tolerance: Double, extent: Extent, maxPieces: Int): FLine {
    val out = FLine()
    out.properties.putAll(properties)
    out.filled = true
    out.stroked = false
    val length = segments().sumOf { hypot(it.b.x.toDouble() - it.a.x, it.b.y.toDouble() - it.a.y) }

    // The two edges of the stretch being drawn, as separate lines from its start to its end.
    var left = FLine()
    var right = FLine()

    // Add the edge from its end back to its start.
    fun back(edge: FLine, join: Boolean) {
        val end = edge.nodes.last().to
        if (join) out.lineTo(end) else out.moveTo(end)
        for (i in edge.nodes.indices.reversed()) {
            if (i == 0) break
            val to = edge.nodes[i - 1].to
            val n = edge.nodes[i]
            if (n is FLine.CubicTo) out.cubicTo(n.c2, n.c1, to) else out.lineTo(to)
        }
        out.close()
    }

    fun flush(closed: Boolean) {
        if (left.nodes.size > 1 && right.nodes.size > 1) {
            out.nodes += left.nodes
            if (closed) out.close()
            back(right, join = !closed)
        }
        left = FLine()
        right = FLine()
    }

    fun extend(edge: FLine, points: List<Traced>) {
        if (edge.nodes.isEmpty()) edge.moveTo(points[0].p.x, points[0].p.y)
        else edge.lineTo(points[0].p.x, points[0].p.y)
        for (i in 1 until points.size) {
            val a = points[i - 1]
            val b = points[i]
            val h = (b.t - a.t) / 3
            edge.cubicTo(a.p.x + a.p.dx * h, a.p.y + a.p.dy * h, 0.0, b.p.x - b.p.dx * h, b.p.y - b.p.dy * h, 0.0, b.p.x, b.p.y, 0.0)
        }
    }

    fun runs(points: List<Traced>): List<List<Traced>> {
        val runs = ArrayList<ArrayList<Traced>>()
        for (p in points) if (p.broken || runs.isEmpty()) runs += arrayListOf(p) else runs.last() += p
        return runs
    }

    var broken = false
    for (i in nodes.indices) {
        val node = nodes[i]
        if (node is FLine.MoveTo) {
            flush(closed = false)
            broken = false
            continue
        }
        if (i == 0) continue
        val s = Segment(endPointOf(i - 1), node, endPointOf(i))
        if (!s.dot) {
            val share = if (length > 0) hypot(s.b.x.toDouble() - s.a.x, s.b.y.toDouble() - s.a.y) / length else 1.0
            val pieces = max(if (s.cubic == null) 1 else 2, if (map.bending == Bending.UNKNOWN) ceil(share / LOOK).toInt() else 1)
            fun edge(half: Double) =
                runs(trace(InkEdge(s, map, half, tolerance), Carried, tolerance, maxPieces, pieces, null, extent, FAR * extent.size))
            val a = edge(width / 2)
            val b = edge(-width / 2)
            // both edges are the same line until the pen's width is added, so they break in the same places
            if (a.isEmpty() || b.isEmpty() || a[0][0].t > 1e-6) {
                flush(closed = false)
                broken = true
            }
            for (k in 0 until minOf(a.size, b.size)) {
                if (k > 0) {
                    flush(closed = false)
                    broken = true
                }
                extend(left, a[k])
                extend(right, b[k])
            }
            if (a.isNotEmpty() && a.last().last().t < 1 - 1e-6) {
                flush(closed = false)
                broken = true
            }
        }
        if (node is FLine.Close) {
            flush(closed = !broken)
            broken = false
        }
    }
    flush(closed = false)
    return out
}
