/**
 * A flow made of soft swirls, which can be drawn, dragged, added together and carried lines through.
 *
 * An [Eddy] turns whatever is inside its radius, and does nothing outside. A [Current] is a list of them with an
 * optional steady drift, and says how fast and which way it moves at any point:
 *
 * ```kotlin
 * val pool = Current([Eddy(200, 150, radius = 120, speed = 80), Eddy(330, 180, radius = 90, speed = -60)])
 * pool.velocity(vec(240, 150))     // units a second
 * val later = pool.carry(2.0)(ring) // the FLine called ring, two seconds on
 * ```
 *
 * No eddy creates or destroys fluid, so no sum of them does. That holds exactly, and there is nothing to solve for:
 * the velocity is the turned gradient of a stream function, `ψ = Σ s h² φ(|x - c| / h)`, with
 * `φ(r) = (1 - r)⁶ (35r² + 18r + 3)`, Wendland's C⁴ function, which is 0 from `r = 1` on. Two derivatives of the velocity are
 * continuous everywhere, the edges of the eddies included.
 *
 * [currentAlong] makes a current that follows an FLine, [walledBy] stops one from crossing an outline, and [currentHere] gives
 * one to a shader. This is a way of describing a flow. It is not a simulation of a fluid: nothing here has momentum, pressure or
 * viscosity.
 *
 * The idea of building a flow from compact divergence-free kernels comes from "SimDFKs", https://arxiv.org/abs/2601.17693, which
 * fits thousands of them to the equations of a fluid at each step.
 *
 * Tests: `CurrentTest`.
 */

package afield.simulation.flow

import afield.app.protocol.Rect
import afield.geometry.marbling.MarblingMap
import afield.geometry.path.FLine
import afield.geometry.path.MapPoint
import afield.geometry.path.generateIsoContours
import afield.geometry.path.smoothIsoContours
import afield.math.linalg.Vec2
import afield.math.linalg.vec
import afield.media.image.Img
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A soft swirl: it turns what is near ([x], [y]), and nothing further than [radius] away.
 *
 * It is still at its centre, fastest about a quarter of the way out, and slows smoothly to nothing at its radius, so it looks a good
 * deal smaller than the radius says.
 *
 * @property x the centre.
 * @property y the centre.
 * @property radius how far it reaches.
 * @property speed how fast it moves where it is fastest, in units a second. Positive turns from x towards y, which is clockwise on
 *   a canvas, where y points down.
 */
data class Eddy(val x: Double, val y: Double, val radius: Double, val speed: Double) {
    constructor(x: Number, y: Number, radius: Number, speed: Number) : this(x.toDouble(), y.toDouble(), radius.toDouble(), speed.toDouble())

    constructor(center: Vec2, radius: Number, speed: Number) : this(center.x.toDouble(), center.y.toDouble(), radius.toDouble(), speed.toDouble())

    init {
        require(radius > 0.0) { "an eddy needs a radius above 0, got $radius" }
    }

    /** The centre as a point. */
    val center: Vec2 get() = vec(x, y)

    /** The number that multiplies the kernel: `s` in `ψ = s h² φ(r)`. Its middle turns at `56 s` radians a second. */
    val strength: Double get() = speed / (radius * PEAK)

    /** This eddy with its centre at [center]. */
    fun at(center: Vec2) = copy(x = center.x.toDouble(), y = center.y.toDouble())

    companion object {
        /** How far out an eddy is fastest, as a fraction of its radius. */
        val FASTEST = (4 + sqrt(156.0)) / 70

        /** The speed there for a strength and a radius of 1. */
        internal val PEAK = 56 * FASTEST * fifth(1 - FASTEST) * (5 * FASTEST + 1)
    }
}

private fun fifth(v: Double): Double {
    val v2 = v * v
    return v2 * v2 * v
}

/** Everything a [Current] knows about one point. */
internal class CurrentSample {
    var u = 0.0
    var v = 0.0
    var ux = 0.0
    var uy = 0.0
    var vx = 0.0
    var stream = 0.0

    /** The smallest radius of the eddies here. */
    var finest = Double.POSITIVE_INFINITY
}

/**
 * Which eddies reach into each square of a grid, so that a point only asks the ones beside it.
 *
 * The eddies of square `(i, j)` are `items[starts[j * nx + i]]` up to, and not including, `items[starts[j * nx + i + 1]]`.
 */
internal class EddyGrid(eddies: List<Eddy>) {
    val x0 = eddies.minOfOrNull { it.x - it.radius } ?: 0.0
    val y0 = eddies.minOfOrNull { it.y - it.radius } ?: 0.0
    val cell: Double
    val nx: Int
    val ny: Int
    val starts: IntArray
    val items: IntArray

    init {
        val w = (eddies.maxOfOrNull { it.x + it.radius } ?: 1.0) - x0
        val h = (eddies.maxOfOrNull { it.y + it.radius } ?: 1.0) - y0
        cell = if (eddies.size < 9) max(w, h) * 1.0001 else max(eddies.map { it.radius }.sorted()[eddies.size / 4] / 2, max(w, h) / 64)
        nx = floor(w / cell).toInt() + 1
        ny = floor(h / cell).toInt() + 1
        val lists = Array(nx * ny) { ArrayList<Int>() }
        eddies.forEachIndexed { n, e ->
            fun column(at: Double) = ((at - x0) / cell).toInt().coerceIn(0, nx - 1)
            fun row(at: Double) = ((at - y0) / cell).toInt().coerceIn(0, ny - 1)
            for (j in row(e.y - e.radius)..row(e.y + e.radius)) for (i in column(e.x - e.radius)..column(e.x + e.radius)) {
                val dx = e.x - e.x.coerceIn(x0 + i * cell, x0 + (i + 1) * cell)
                val dy = e.y - e.y.coerceIn(y0 + j * cell, y0 + (j + 1) * cell)
                if (dx * dx + dy * dy <= e.radius * e.radius) lists[j * nx + i] += n
            }
        }
        starts = IntArray(nx * ny + 1)
        for (k in lists.indices) starts[k + 1] = starts[k] + lists[k].size
        items = IntArray(starts.last())
        for (k in lists.indices) lists[k].forEachIndexed { n, e -> items[starts[k] + n] = e }
    }
}

/**
 * A flow that is the sum of its [eddies] and a steady [drift]. It never creates or destroys fluid.
 *
 * A current does not change. To edit one, make another: `river + Eddy(…)`, `river * 0.5`, `Current(river.eddies.drop(1))`.
 * Coordinates are whatever you draw in, and velocities are in those units a second.
 *
 * @property eddies the swirls it is made of.
 * @property drift a velocity added everywhere.
 */
class Current(val eddies: List<Eddy>, val drift: Vec2 = vec(0, 0)) {
    internal val grid by lazy { EddyGrid(eddies) }

    // x, y, radius and strength of each eddy
    private val packed = DoubleArray(eddies.size * 4) { k -> eddies[k / 4].let { e -> [e.x, e.y, e.radius, e.strength][k % 4] } }

    /** Write the flow at ([x], [y]) into [out]. */
    internal fun sample(x: Double, y: Double, out: CurrentSample) {
        var u = drift.x.toDouble()
        var v = drift.y.toDouble()
        var ux = 0.0
        var uy = 0.0
        var vx = 0.0
        var stream = u * y - v * x
        var finest = Double.POSITIVE_INFINITY
        val g = grid
        val i = floor((x - g.x0) / g.cell).toInt()
        val j = floor((y - g.y0) / g.cell).toInt()
        if (i in 0 until g.nx && j in 0 until g.ny) for (n in g.starts[j * g.nx + i] until g.starts[j * g.nx + i + 1]) {
            val k = g.items[n] * 4
            val h = packed[k + 2]
            val y1 = (x - packed[k]) / h
            val y2 = (y - packed[k + 1]) / h
            val r2 = y1 * y1 + y2 * y2
            if (r2 >= 1.0) continue
            val s = packed[k + 3]
            val r = sqrt(r2)
            val near = 1 - r
            val near4 = near * near * near * near
            // φ'(r) / r, and that same step taken again: both are finite at the centre
            val a = -56 * near4 * near * (5 * r + 1)
            val b = 1680 * near4
            u += s * h * a * y2
            v -= s * h * a * y1
            ux += s * b * y1 * y2
            uy += s * (a + b * y2 * y2)
            vx -= s * (a + b * y1 * y1)
            stream += s * h * h * near4 * near * near * (35 * r2 + 18 * r + 3)
            if (h < finest) finest = h
        }
        out.u = u
        out.v = v
        out.ux = ux
        out.uy = uy
        out.vx = vx
        out.stream = stream
        out.finest = finest
    }

    private fun at(p: Vec2) = CurrentSample().also { sample(p.x.toDouble(), p.y.toDouble(), it) }

    /** How fast, and which way, the flow moves at [p]. */
    fun velocity(p: Vec2): Vec2 = at(p).let { vec(it.u, it.v) }

    /** How the velocity `(u, v)` changes around [p]: `[du/dx, du/dy, dv/dx, dv/dy]`. The first and the last always cancel. */
    fun gradient(p: Vec2): DoubleArray = at(p).let { [it.ux, it.uy, it.vx, -it.ux] }

    /** How fast the flow spins at [p], twice its turning rate in radians a second. Positive turns from x towards y. */
    fun vorticity(p: Vec2): Double = at(p).let { it.vx - it.uy }

    /**
     * The stream function at [p]. The flow runs along its contours, and the difference between two points is how much crosses any
     * line drawn between them.
     */
    fun stream(p: Vec2): Double = at(p).stream

    /** Both flows at once. */
    operator fun plus(other: Current) = Current(eddies + other.eddies, vec(drift.x + other.drift.x, drift.y + other.drift.y))

    /** This flow with one more eddy. */
    operator fun plus(eddy: Eddy) = Current(eddies + eddy, drift)

    /** This flow, [k] times as fast. Below 0 it runs backwards. */
    operator fun times(k: Number) = Current(eddies.map { it.copy(speed = it.speed * k.toDouble()) }, vec(drift.x * k.toDouble(), drift.y * k.toDouble()))

    /** This flow, backwards. */
    operator fun unaryMinus() = this * -1

    private val smallest by lazy { eddies.minOfOrNull { it.radius } ?: Double.POSITIVE_INFINITY }

    /** The most that the flow turns or stretches anything, near enough, a second. */
    internal val rate by lazy {
        val s = CurrentSample()
        val out = Eddy.FASTEST
        eddies.maxOfOrNull { e ->
            [vec(0, 0), vec(out, 0), vec(-out, 0), vec(0, out), vec(0, -out)].maxOf { o ->
                sample(e.x + o.x * e.radius, e.y + o.y * e.radius, s)
                sqrt(2 * s.ux * s.ux + s.uy * s.uy + s.vx * s.vx)
            }
        } ?: 0.0
    }

    /**
     * Where the flow takes things in [seconds], as a map of the plane.
     *
     * Call it with a line and it gives the line as it would be then, as smooth cubics, with more of them where it has been wound up.
     * It is a [MarblingMap], so it is also a step for a bath of ink: `bath.add(river.carry(1.5))`. A closed line keeps its area.
     *
     * Each point is followed with a fourth-order Runge–Kutta step. That is not exact, so an area is kept to about a part in ten
     * thousand for each turn of the fastest eddy, and going there and back returns a point to about as near.
     *
     * @param seconds how long for. Below 0 it says where things came from.
     * @param steps how many steps to take, or null to choose from how fast the flow turns.
     */
    fun carry(seconds: Number, steps: Int? = null): MarblingMap = Carried(this, seconds.toDouble(), steps ?: ceil(rate * abs(seconds.toDouble()) / 0.3).toInt().coerceIn(1, 20_000))

    /**
     * The way something dropped at [from] goes in the next [seconds]. Below 0 it is the way it came.
     *
     * It has more nodes where the flow turns sharply, and as few as seven where it hardly turns.
     */
    fun path(from: Vec2, seconds: Number): FLine {
        val time = abs(seconds.toDouble())
        val way = if (seconds.toDouble() < 0) -1.0 else 1.0
        // never finer than the step that the sharpest turn anywhere asks for
        val least = time / ceil(rate * time / 0.3).coerceIn(6.0, 4000.0)
        val p = MapPoint(from.x.toDouble(), from.y.toDouble())
        val here = CurrentSample()
        val ahead = CurrentSample()
        fun turning(s: CurrentSample) = sqrt(2 * s.ux * s.ux + s.uy * s.uy + s.vx * s.vx)
        val out = FLine().moveTo(from.x, from.y)
        sample(p.x, p.y, here)
        var left = time
        while (left > 0) {
            // a third of the smallest eddy at most, so that none is stepped over
            var dt = min(time / 6, smallest / 3 / max(hypot(here.u, here.v), 1e-9))
            dt = min(dt, 0.3 / max(turning(here), 1e-9))
            sample(p.x + here.u * dt * way, p.y + here.v * dt * way, ahead)
            dt = max(min(dt, 0.3 / max(turning(ahead), 1e-9)), least)
            // two even steps to finish, and no sliver
            if (left < dt * 1.001) dt = left else if (left < dt * 2) dt = left / 2
            val third = dt * way / 3
            val x1 = p.x + here.u * third
            val y1 = p.y + here.v * third
            Carried(this, dt * way, 1).push(p)
            sample(p.x, p.y, here)
            out.cubicTo(x1, y1, p.x - here.u * third, p.y - here.v * third, p.x, p.y)
            left = if (dt == left) 0.0 else left - dt
        }
        return out
    }

    /**
     * Lines the flow runs along. They are contours of the stream function, so the same amount flows between each pair of neighbours,
     * and where they crowd together it is fast.
     *
     * @param within the rectangle to draw them in.
     * @param count about how many levels to draw.
     * @param step the grid that they are traced on.
     */
    fun streamlines(within: Rect, count: Int = 24, step: Double = max(within.w, within.h) / 200): List<FLine> {
        val nx = ceil(within.w / step).toInt().coerceAtLeast(1)
        val ny = ceil(within.h / step).toInt().coerceAtLeast(1)
        val sx = within.w / nx
        val sy = within.h / ny
        val s = CurrentSample()
        val values = DoubleArray((nx + 1) * (ny + 1)) { k ->
            sample(within.x + (k % (nx + 1)) * sx, within.y + (k / (nx + 1)) * sy, s)
            s.stream
        }
        val low = values.min()
        val gap = (values.max() - low) / count
        if (gap <= 0.0) return emptyList()
        val x1 = within.x + within.w
        val y1 = within.y + within.h
        fun value(x: Double, y: Double) = values[Math.rint((y - within.y) / sy).toInt() * (nx + 1) + Math.rint((x - within.x) / sx).toInt()]
        // halfway between multiples of the gap, because where no eddy reaches the whole plane is at 0
        return (floor(low / gap).toInt()..ceil(values.max() / gap).toInt()).flatMap { k ->
            smoothIsoContours(generateIsoContours(::value, within.x, x1, within.y, y1, nx, ny, (k + 0.5) * gap), within.x, x1, within.y, y1)
        }.filter { it.nodes.size > 2 }
    }

    /**
     * The flow sampled on a grid of [width] by [height] points, [cell] apart, with u in the first channel and v in the second, as
     * [VectorFieldTopology][afield.geometry.topology.vectorfield.VectorFieldTopology] takes it.
     */
    fun toImg(width: Int, height: Int, cell: Number = 1.0): Img {
        val s = CurrentSample()
        val data = FloatArray(width * height * 3)
        for (y in 0 until height) for (x in 0 until width) {
            sample(x * cell.toDouble(), y * cell.toDouble(), s)
            data[3 * (y * width + x)] = s.u.toFloat()
            data[3 * (y * width + x) + 1] = s.v.toFloat()
        }
        return Img(width, height, 3, data)
    }

    /**
     * This current after [seconds] in which its eddies have carried each other: each centre goes where the flow takes it, and keeps its
     * radius and its speed. Two eddies turning the same way circle each other, and two turning opposite ways travel side by side.
     *
     * Real vortices in a thin sheet of water do nearly this when they are far apart. It is an approximation of the fluid equations
     * and leaves out how close ones pull each other out of shape and merge.
     *
     * @param steps how many steps to take, or null to choose from how fast the flow turns.
     */
    fun adrift(seconds: Number, steps: Int? = null): Current {
        val time = seconds.toDouble()
        val n = steps ?: ceil(rate * abs(time) / 0.2).toInt().coerceIn(1, 20_000)
        val dt = time / n
        val s = CurrentSample()
        fun slopes(all: List<Eddy>) = Current(all, drift).let { now -> all.map { e -> now.sample(e.x, e.y, s); doubleArrayOf(s.u, s.v) } }
        fun moved(from: List<Eddy>, by: List<DoubleArray>, t: Double) = from.mapIndexed { i, e -> e.copy(x = e.x + by[i][0] * t, y = e.y + by[i][1] * t) }
        var now = eddies
        repeat(n) {
            val k1 = slopes(now)
            val k2 = slopes(moved(now, k1, dt / 2))
            val k3 = slopes(moved(now, k2, dt / 2))
            val k4 = slopes(moved(now, k3, dt))
            now = moved(now, k1.indices.map { i -> DoubleArray(2) { (k1[i][it] + 2 * k2[i][it] + 2 * k3[i][it] + k4[i][it]) / 6 } }, dt)
        }
        return Current(now, drift)
    }

    override fun toString() = "a current of ${eddies.size} ${if (eddies.size == 1) "eddy" else "eddies"}"
}

/** The flow of a [current] for [seconds], in [steps] steps of the classical Runge–Kutta method, tangents and all. */
internal class Carried(val current: Current, val seconds: Double, val steps: Int) : MarblingMap {
    private fun run(p: MapPoint, dt: Double, tangents: Boolean) {
        val s = CurrentSample()
        repeat(steps) {
            var x = 0.0
            var y = 0.0
            var tx = 0.0
            var ty = 0.0
            var ku = 0.0
            var kv = 0.0
            var kx = 0.0
            var ky = 0.0
            for (stage in 0..3) {
                val ahead = if (stage == 0) 0.0 else if (stage == 3) dt else dt / 2
                val weight = if (stage == 0 || stage == 3) dt / 6 else dt / 3
                current.sample(p.x + ku * ahead, p.y + kv * ahead, s)
                val dx = p.dx + kx * ahead
                val dy = p.dy + ky * ahead
                ku = s.u
                kv = s.v
                kx = s.ux * dx + s.uy * dy
                ky = s.vx * dx - s.ux * dy
                // an eddy's speed rises and falls again within about half its radius
                if (tangents && stage == 0 && s.finest < 1e300) p.detail(hypot(ku, kv) * abs(seconds), s.finest / 3)
                x += ku * weight
                y += kv * weight
                tx += kx * weight
                ty += ky * weight
            }
            p.x += x
            p.y += y
            p.dx += tx
            p.dy += ty
        }
    }

    override fun push(p: MapPoint) = run(p, seconds / steps, true)

    override fun pull(p: MapPoint): Boolean {
        run(p, -seconds / steps, false)
        return true
    }

    override fun reversed(): MarblingMap = Carried(current, -seconds, steps)
}
