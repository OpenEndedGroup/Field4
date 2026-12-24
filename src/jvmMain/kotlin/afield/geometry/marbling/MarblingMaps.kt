/**
 * Marbling as exact maps of the plane, applied to lines.
 *
 * A drop of ink pushes everything already on the bath outwards; a tine drags the ink beside it along
 * its own direction; a swirl turns the ink about a centre. Each is a closed-form, area-preserving
 * [MarblingMap] with an exact inverse, so each can act on an [FLine]:
 *
 * ```kotlin
 * val combed = Comb(shift = vec(0, 60), spacing = 24.0)(ring)
 * val both = ring.marbled([Drop(vec(120, 90), 40.0), Swirl(vec(200, 90), angle = 2.0, radius = 60.0)])
 * ```
 *
 * [marbled] pushes positions and tangents through the whole list of maps, evaluated on the original
 * curve, and returns cubics that follow the true image to a tolerance. Sampling again after every
 * stroke would add an error each time; here ten combs cost the same accuracy as one.
 *
 * [MarblingBath] keeps the drops and strokes in order and draws the sheet.
 *
 * The drop, the tine and the circular tine follow Shufang Lu, Aubrey Jaffer, Xiaogang Jin, Hanli Zhao and
 * Xiaoyang Mao, "Mathematical Marbling", IEEE Computer Graphics and Applications 32(6), 2012. The
 * falloff beside a tine is Field's own choice: a rounded one that sums in closed form over a whole comb.
 *
 * Tests: `MarblingTest`.
 */

package afield.geometry.marbling

import afield.app.protocol.Rect
import afield.geometry.path.FLine
import afield.math.linalg.Vec2
import afield.math.linalg.Vec4
import afield.math.linalg.vec
import java.util.PriorityQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt

/**
 * A point of a curve on its way through a list of maps: where it is, its derivative along the curve,
 * and how finely the curve has to be sampled around it.
 */
class InkPoint(@JvmField var x: Double = 0.0, @JvmField var y: Double = 0.0, @JvmField var dx: Double = 0.0, @JvmField var dy: Double = 0.0) {
    /** The largest speed seen so far, in units of the local size of the map being applied. */
    @JvmField var rate = 0.0

    /** Movements smaller than this do not ask for more samples. */
    @JvmField var tolerance = 0.05

    /** Note that a map moves ink by about [amount] here and changes over a distance [scale]. */
    fun detail(amount: Double, scale: Double) {
        if (abs(amount) <= tolerance) return
        val r = hypot(dx, dy) / scale
        if (r > rate) rate = r
    }
}

/**
 * An exact, area-preserving, invertible map of the plane.
 *
 * Every map is area-preserving because ink does not compress: it only moves aside.
 */
interface MarblingMap {
    /** Move [p] and its derivative forwards. */
    fun push(p: InkPoint)

    /**
     * Move the position of [p] backwards, ignoring its derivative. Returns false when nothing was here before the
     * map: the inside of a [Drop] is new ink.
     */
    fun pull(p: InkPoint): Boolean

    /** Where [p] goes. */
    operator fun invoke(p: Vec2): Vec2 = InkPoint(p.x.toDouble(), p.y.toDouble()).let { push(it); vec(it.x, it.y) }

    /** Where the ink now at [p] came from, or null inside a [Drop]. */
    fun inverse(p: Vec2): Vec2? = InkPoint(p.x.toDouble(), p.y.toDouble()).let { if (pull(it)) vec(it.x, it.y) else null }

    /** The image of a whole line. See [marbled]. */
    operator fun invoke(line: FLine): FLine = line.marbled(listOf(this))
}

/**
 * Something put on the bath that carries colour: a [Drop] or an [InkShape].
 */
interface Ink {
    /** The colour it is filled with. */
    val color: Vec4
}

/**
 * A round drop of ink that pushes everything else outwards.
 *
 * A point at distance `d` from [center] moves to `sqrt(d² + radius²)`, which is what keeps every other
 * colour's area the same.
 *
 * @property center where the drop lands.
 * @property radius the radius of the new drop.
 * @property color its colour.
 */
data class Drop(val center: Vec2, val radius: Double, override val color: Vec4 = vec(0.0, 0.0, 0.0, 1.0)) : MarblingMap, Ink {
    private val cx = center.x.toDouble()
    private val cy = center.y.toDouble()

    override fun push(p: InkPoint) {
        val qx = p.x - cx
        val qy = p.y - cy
        val d2 = qx * qx + qy * qy
        if (d2 < 1e-18) {
            // the centre itself opens into the whole rim; send it to one point of that rim
            p.x = cx + radius
            return
        }
        val r2 = radius * radius
        val k = sqrt(1.0 + r2 / d2)
        val d = sqrt(d2)
        p.detail(d * (k - 1.0), d)
        val dk = -r2 / (d2 * d2) * (qx * p.dx + qy * p.dy) / k
        p.x = cx + qx * k
        p.y = cy + qy * k
        p.dx = p.dx * k + qx * dk
        p.dy = p.dy * k + qy * dk
    }

    override fun pull(p: InkPoint): Boolean {
        val qx = p.x - cx
        val qy = p.y - cy
        val d2 = qx * qx + qy * qy
        val left = 1.0 - radius * radius / d2
        if (!(left > 0.0)) return false
        val k = sqrt(left)
        p.x = cx + qx * k
        p.y = cy + qy * k
        return true
    }
}

/**
 * A row of parallel tines, or a single one, drawn right across the bath in a straight line.
 *
 * Ink under a tine moves by [shift]. For a comb, ink halfway between two tines stays where it is. The
 * shift falls off beside each tine as `1 / (1 + (d / width)²)`: a rounded point, and one whose sum
 * over an endless row of tines has a closed form, so a comb costs the same as a single tine.
 *
 * @property shift the direction the comb is drawn in, and how far it drags the ink.
 * @property spacing the distance between tines, or null for a single tine.
 * @property width how far from a tine its pull has halved. Small is a needle, large is a stick.
 * @property through a point one of the tines passes through.
 */
data class Comb(
    val shift: Vec2,
    val spacing: Double? = null,
    val width: Double = (spacing ?: 45.0) / 5.0,
    val through: Vec2 = vec(0, 0),
) : MarblingMap {
    private val length = hypot(shift.x.toDouble(), shift.y.toDouble())
    private val mx = if (length > 0.0) shift.x / length else 1.0
    private val my = if (length > 0.0) shift.y / length else 0.0
    private val origin = -my * through.x + mx * through.y

    // for the closed-form sum over the tines
    private val turn = if (spacing != null) 2 * PI / spacing else 0.0
    private val less = if (spacing != null) 2 * sinh(turn * width / 2).let { it * it } else 0.0 // cosh(a) - 1

    init {
        require(width > 0.0) { "a tine needs a width above 0, got $width" }
        require(spacing == null || spacing > 0.0) { "tine spacing must be above 0, got $spacing" }
    }

    private fun amount(v: Double): Double {
        if (spacing == null) return length / (1.0 + (v / width) * (v / width))
        val c = cos(turn * v)
        return length * less * (1.0 + c) / (2.0 * (less + 1.0 - c))
    }

    private fun slope(v: Double): Double {
        if (spacing == null) {
            val u = v / width
            val w = 1.0 + u * u
            return -2.0 * length * u / (width * w * w)
        }
        val w = less + 1.0 - cos(turn * v)
        return -length * less * (less + 2.0) * sin(turn * v) * turn / (2.0 * w * w)
    }

    override fun push(p: InkPoint) {
        val v = -my * p.x + mx * p.y - origin
        val near = if (spacing == null) v else v - spacing * Math.rint(v / spacing)
        val f = amount(v)
        p.detail(if (spacing == null) f else length, sqrt(near * near + width * width))
        val df = slope(v) * (-my * p.dx + mx * p.dy)
        p.x += mx * f
        p.y += my * f
        p.dx += mx * df
        p.dy += my * df
    }

    override fun pull(p: InkPoint): Boolean {
        val f = amount(-my * p.x + mx * p.y - origin)
        p.x -= mx * f
        p.y -= my * f
        return true
    }
}

/**
 * The whole bath swayed from side to side in a sine wave: every point moves along [shift] by an amount
 * that depends only on how far it is across that direction.
 *
 * @property shift the direction and size of the sway.
 * @property length the distance from one crest to the next.
 * @property phase where in its cycle the wave is at the origin, in turns.
 */
data class Wave(val shift: Vec2, val length: Double, val phase: Double = 0.0) : MarblingMap {
    private val size = hypot(shift.x.toDouble(), shift.y.toDouble())
    private val nx = if (size > 0.0) -shift.y / size else 0.0
    private val ny = if (size > 0.0) shift.x / size else 1.0
    private val k = 2 * PI / length

    private fun angle(p: InkPoint) = k * (p.x * nx + p.y * ny) + 2 * PI * phase

    override fun push(p: InkPoint) {
        val a = angle(p)
        p.detail(size, length / 4)
        val s = sin(a)
        val ds = cos(a) * k * (p.dx * nx + p.dy * ny)
        p.x += shift.x * s
        p.y += shift.y * s
        p.dx += shift.x * ds
        p.dy += shift.y * ds
    }

    override fun pull(p: InkPoint): Boolean {
        val s = sin(angle(p))
        p.x -= shift.x * s
        p.y -= shift.y * s
        return true
    }

    /** The wave that undoes this one. */
    fun reversed(): Wave = copy(phase = phase + 0.5)
}

/**
 * Several maps one after another, as one map.
 *
 * @property maps the maps, first applied first.
 */
data class MarblingSequence(val maps: List<MarblingMap>) : MarblingMap {
    override fun push(p: InkPoint) {
        for (m in maps) m.push(p)
    }

    override fun pull(p: InkPoint): Boolean {
        for (i in maps.indices.reversed()) if (!maps[i].pull(p)) return false
        return true
    }
}

/**
 * A comb whose tines weave from side to side as it is drawn, each following the same sine wave.
 *
 * The bath is swayed until those paths are straight, combed, and swayed back, so this too is exact.
 *
 * @param comb the comb, as it would be if drawn straight.
 * @param sway how far the tines wander to either side.
 * @param length the distance along the stroke from one crest to the next.
 * @param phase where in its cycle the wave starts, in turns.
 */
fun wavyComb(comb: Comb, sway: Double, length: Double, phase: Double = 0.0): MarblingMap {
    val size = max(hypot(comb.shift.x.toDouble(), comb.shift.y.toDouble()), 1e-12)
    val wave = Wave(vec(comb.shift.y / size * sway, -comb.shift.x / size * sway), length, phase)
    return MarblingSequence(listOf(wave.reversed(), comb, wave))
}

/**
 * Ink turned about [center]: by [angle] in the middle, less and less further out.
 *
 * @property center what it turns around.
 * @property angle how far the middle turns, in radians. `2 * PI` is once round.
 * @property radius the size of the swirl. By twice this distance the ink has all but stopped moving.
 */
data class Swirl(val center: Vec2, val angle: Double, val radius: Double) : MarblingMap {
    private val cx = center.x.toDouble()
    private val cy = center.y.toDouble()
    private val inv = 1.0 / (radius * radius)

    private fun turned(p: InkPoint, sign: Double, derivative: Boolean) {
        val qx = p.x - cx
        val qy = p.y - cy
        val e = (qx * qx + qy * qy) * inv
        if (e > 30.0) return
        val a = angle * exp(-e)
        val s = sin(a * sign)
        val c = cos(a)
        val x = qx * c - qy * s
        val y = qx * s + qy * c
        if (derivative) {
            p.detail(abs(a) * sqrt(e) * radius, radius / (1.0 + abs(angle)))
            val da = -2.0 * a * inv * (qx * p.dx + qy * p.dy)
            val tx = p.dx * c - p.dy * s - y * da
            p.dy = p.dx * s + p.dy * c + x * da
            p.dx = tx
        }
        p.x = cx + x
        p.y = cy + y
    }

    override fun push(p: InkPoint) = turned(p, 1.0, true)

    override fun pull(p: InkPoint): Boolean {
        turned(p, -1.0, false)
        return true
    }
}

/**
 * A single tine drawn once round a circle, dragging the ink beside its path with it.
 *
 * @property center the middle of the circle.
 * @property radius the circle's radius.
 * @property shift how far ink on the circle travels round it; negative goes the other way.
 * @property width how far from the circle the pull has halved.
 */
data class RingTine(val center: Vec2, val radius: Double, val shift: Double, val width: Double = radius / 5.0) : MarblingMap {
    private val cx = center.x.toDouble()
    private val cy = center.y.toDouble()

    private fun turned(p: InkPoint, sign: Double, derivative: Boolean) {
        val qx = p.x - cx
        val qy = p.y - cy
        val d = hypot(qx, qy)
        val u = (d - radius) / width
        val fall = 1.0 / (1.0 + u * u)
        val a = shift / radius * fall
        val s = sin(a * sign)
        val c = cos(a)
        val x = qx * c - qy * s
        val y = qx * s + qy * c
        if (derivative) {
            p.detail(a * d, width * sqrt(1.0 + u * u))
            val da = if (d < 1e-12) 0.0 else -2.0 * a * fall * u / width * (qx * p.dx + qy * p.dy) / d
            val tx = p.dx * c - p.dy * s - y * da
            p.dy = p.dx * s + p.dy * c + x * da
            p.dx = tx
        }
        p.x = cx + x
        p.y = cy + y
    }

    override fun push(p: InkPoint) = turned(p, 1.0, true)

    override fun pull(p: InkPoint): Boolean {
        turned(p, -1.0, false)
        return true
    }
}

/**
 * A stick drawn freehand through the ink, moving only what is near it.
 *
 * A straight tine moves ink all the way across the bath, so it cannot follow a hand. Here each short
 * piece of the path is a pair of small swirls turning opposite ways, one on either side of the stick:
 * between them the ink is carried forward, and it returns round the outsides.
 *
 * @property path the points the stick passes through.
 * @property radius the size of the stick's wake.
 * @property drag how much of the stick's own speed the ink under it picks up, up to 1.
 */
data class Stylus(val path: List<Vec2>, val radius: Double = 14.0, val drag: Double = 0.6) : MarblingMap {
    private val swirls: List<Swirl>
    private val x0: Double
    private val y0: Double
    private val x1: Double
    private val y1: Double

    init {
        require(radius > 0.0) { "a stylus needs a radius above 0, got $radius" }
        val out = ArrayList<Swirl>()
        val reach = 6.0 * radius
        x0 = (path.minOfOrNull { it.x } ?: 0f) - reach
        y0 = (path.minOfOrNull { it.y } ?: 0f) - reach
        x1 = (path.maxOfOrNull { it.x } ?: 0f) + reach
        y1 = (path.maxOfOrNull { it.y } ?: 0f) + reach
        val aside = radius / sqrt(2.0)
        for (i in 1 until path.size) {
            val a = path[i - 1]
            val b = path[i]
            val dx = (b.x - a.x).toDouble()
            val dy = (b.y - a.y).toDouble()
            val length = hypot(dx, dy)
            if (length < 1e-9) continue
            val steps = ceil(length / (radius / 3.0)).toInt()
            // midway between the two swirls each contributes angle * aside * exp(-1/2)
            val angle = drag * (length / steps) / (2.0 * aside * exp(-0.5))
            for (s in 0 until steps) {
                val t = (s + 0.5) / steps
                val x = a.x + dx * t
                val y = a.y + dy * t
                val left = Swirl(vec(x - dy / length * aside, y + dx / length * aside), angle, radius)
                val right = Swirl(vec(x + dy / length * aside, y - dx / length * aside), -angle, radius)
                // alternate which goes first, so neither side is favoured
                if (out.size % 4 == 0) { out += left; out += right } else { out += right; out += left }
            }
        }
        swirls = out
    }

    private fun near(p: InkPoint) = p.x in x0..x1 && p.y in y0..y1

    override fun push(p: InkPoint) {
        if (near(p)) for (s in swirls) s.push(p)
    }

    override fun pull(p: InkPoint): Boolean {
        if (near(p)) for (i in swirls.indices.reversed()) swirls[i].pull(p)
        return true
    }
}

/** A curve over `0..1`: writes its position and derivative at `t` into the point it is handed. */
internal fun interface InkCurve {
    fun at(t: Double, into: InkPoint)
}

/**
 * Halve intervals of [curve] until the cubics through `maps[from]` onwards are within [tolerance]; the points in order.
 * Pieces well outside [visible] are left coarse.
 */
internal fun trace(
    curve: InkCurve, maps: List<MarblingMap>, from: Int, tolerance: Double, maxPieces: Int, start: Int, visible: Rect? = null,
): List<Pair<Double, InkPoint>> {
    fun at(t: Double): InkPoint {
        val p = InkPoint()
        p.tolerance = tolerance
        curve.at(t, p)
        for (i in from until maps.size) maps[i].push(p)
        return p
    }

    class Span(val t0: Double, val t1: Double, val a: InkPoint, val b: InkPoint) {
        val mid = at((t0 + t1) / 2)
        val badness: Double

        init {
            val h = t1 - t0
            val reach = hypot(mid.x - a.x, mid.y - a.y) + hypot(b.x - mid.x, b.y - mid.y)
            val handles = h * (hypot(a.dx, a.dy) + hypot(b.dx, b.dy)) / 3
            fun outside(far: Double) = visible != null && (
                max(a.x, max(b.x, mid.x)) < visible.x - far || minOf(a.x, b.x, mid.x) > visible.x + visible.w + far ||
                    max(a.y, max(b.y, mid.y)) < visible.y - far || minOf(a.y, b.y, mid.y) > visible.y + visible.h + far)
            badness = if ((reach < tolerance && handles < tolerance) || h < 1e-9 || outside(reach + handles)) 0.0 else {
                // how far the cubic misses the true middle, sideways; sliding along the curve costs little
                val ex = (a.x + b.x) / 2 + h / 8 * (a.dx - b.dx) - mid.x
                val ey = (a.y + b.y) / 2 + h / 8 * (a.dy - b.dy) - mid.y
                val speed = max(hypot(mid.dx, mid.dy), 1e-12)
                val across = abs(ex * mid.dy - ey * mid.dx) / speed
                val along = abs(ex * mid.dx + ey * mid.dy) / speed
                // Doubled, because the middle is not always the worst place. And never step over a tine without looking.
                max((2 * across + 0.1 * along) / tolerance, h * max(mid.rate, max(a.rate, b.rate)) / 1.3)
            }
        }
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
    val out = ArrayList<Pair<Double, InkPoint>>(done.size + 1)
    for (s in done) out += s.t0 to s.a
    out += done.last().t1 to done.last().b
    return out
}

/** Append traced points as cubics; the pen is already at the first of them unless [begin]. */
internal fun FLine.appendTraced(points: List<Pair<Double, InkPoint>>, begin: Boolean, z: Double = 0.0): FLine {
    if (begin) moveTo(points[0].second.x, points[0].second.y, z)
    for (i in 1 until points.size) {
        val (t0, a) = points[i - 1]
        val (t1, b) = points[i]
        val h = (t1 - t0) / 3
        cubicTo(a.x + a.dx * h, a.y + a.dy * h, z, b.x - b.dx * h, b.y - b.dy * h, z, b.x, b.y, z)
    }
    return this
}

/**
 * This line after each of [maps] has acted on it in turn, as smooth cubics.
 *
 * New points go where the image bends, and none are added where it does not. Each is worked out on
 * the original line and carried through every map, so accuracy does not depend on how many there are.
 * Colours and other attributes of the line are kept; attributes on single nodes are not.
 *
 * @param maps the maps, first applied first.
 * @param tolerance how far, in the line's own units, the result may stray from the true curve.
 * @param maxPieces the most cubics any one segment of this line may become. Past it, the worst places
 *   have been refined first.
 */
fun FLine.marbled(maps: List<MarblingMap>, tolerance: Double = 0.05, maxPieces: Int = 6000): FLine {
    require(tolerance > 0.0) { "tolerance must be above 0, got $tolerance" }
    val out = FLine()
    var begin = true
    fun segment(x0: Double, y0: Double, x1: Double, y1: Double, z: Double) {
        if (x0 == x1 && y0 == y1) return
        val dx = x1 - x0
        val dy = y1 - y0
        out.appendTraced(trace({ t, p -> p.x = x0 + dx * t; p.y = y0 + dy * t; p.dx = dx; p.dy = dy }, maps, 0, tolerance, maxPieces, 1), begin, z)
        begin = false
    }
    for (i in nodes.indices) {
        val node = nodes[i]
        if (node is FLine.MoveTo) {
            begin = true
            continue
        }
        val a = endPointOf(i - 1)
        val b = endPointOf(i)
        val ax = a.x.toDouble()
        val ay = a.y.toDouble()
        when (node) {
            is FLine.CubicTo -> {
                val c = node.c1
                val d = node.c2
                val curve = InkCurve { t, p ->
                    val s = 1 - t
                    p.x = s * s * s * ax + 3 * s * s * t * c.x + 3 * s * t * t * d.x + t * t * t * b.x
                    p.y = s * s * s * ay + 3 * s * s * t * c.y + 3 * s * t * t * d.y + t * t * t * b.y
                    p.dx = 3 * (s * s * (c.x - ax) + 2 * s * t * (d.x - c.x) + t * t * (b.x - d.x))
                    p.dy = 3 * (s * s * (c.y - ay) + 2 * s * t * (d.y - c.y) + t * t * (b.y - d.y))
                }
                out.appendTraced(trace(curve, maps, 0, tolerance, maxPieces, 2), begin, b.z.toDouble())
                begin = false
            }
            else -> {
                segment(ax, ay, b.x.toDouble(), b.y.toDouble(), b.z.toDouble())
                if (node is FLine.Close && !begin) {
                    out.close()
                    begin = true
                }
            }
        }
    }
    out.properties.putAll(properties)
    return out
}
