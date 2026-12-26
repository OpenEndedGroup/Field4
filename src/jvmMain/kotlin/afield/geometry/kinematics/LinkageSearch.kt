@file:afield.runtime.completion.CompletionCategory("Graphics")

/**
 * # Finding a machine that draws a curve
 *
 * [LinkageSearch] looks for the four-bar linkage whose pen comes closest to a closed curve. It works in small
 * steps, so a box can run it in a `loop { }` and draw the machine it has so far:
 *
 * ```kotlin
 * val search = LinkageSearch(curve)
 * loop {
 *     search.step()
 *     lines([curve] + search.best.machine.trace("P") + search.best.machine.at(0.0).drawing())
 * }
 * ```
 *
 * Each step throws some dice and does some polishing. The dice are machines with random bars: each one's curve is
 * moved, turned and scaled onto the target as well as it will go, and the closest few are kept. Polishing takes
 * one of those and moves every pivot and bar at once downhill with [leastSquares].
 *
 * A four-bar linkage has nine numbers in it, so most curves are out of its reach. [LinkageFit.error] says how far
 * off the best one is.
 */
package afield.geometry.kinematics

import afield.app.protocol.Rect
import afield.geometry.path.FLine
import afield.math.optimization.LeastSquaresOptions
import afield.math.optimization.leastSquares
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * One machine a [LinkageSearch] found. Its pivots are `O` and `C` on the page, the crank pin `A`, the joint `B` and
 * the pen `P`.
 *
 * [error] is the typical distance between the two curves (root mean square, each way) and [worst] the largest, both
 * as fractions of the target's size, the longer side of its bounding box.
 */
class LinkageFit internal constructor(val machine: Linkage, val error: Double, val worst: Double, internal val numbers: DoubleArray)

/**
 * A search for the four-bar linkage that draws the closed curve [target]. An open curve is closed with a straight line
 * from its end to its start. The same [seed] makes the same search. With [within], every pivot of the machine stays inside that
 * rectangle all the way round.
 *
 * Machines whose bars come within six degrees of lining up at the joint `B` are left out: they whip through that part
 * of the turn, and a real one would jam.
 */
class LinkageSearch(target: FLine, seed: Int = 1, private val within: Rect? = null) {
    private val random = Random(seed)

    // The target as N points evenly spaced along it, about its middle and with its longer side 1.
    private val tx = DoubleArray(N)
    private val ty = DoubleArray(N)
    // The same closed curve in finer steps, to measure distances to.
    private val fineX = DoubleArray(DENSE)
    private val fineY = DoubleArray(DENSE)
    private val cx: Double
    private val cy: Double

    /** The longer side of the target's bounding box, which every error is a fraction of. */
    val size: Double

    init {
        val points = target.sampleByNumber(1000)
        require(points.size > 2) { "The curve to match needs some length" }
        val x = DoubleArray(points.size) { points[it].x.toDouble() }
        val y = DoubleArray(points.size) { points[it].y.toDouble() }
        size = max(x.max() - x.min(), y.max() - y.min())
        require(size > 0) { "The curve to match needs some length" }
        spaced(x, y, tx, ty)
        spaced(x, y, fineX, fineY)
        cx = tx.average()
        cy = ty.average()
        for (i in 0 until N) { tx[i] = (tx[i] - cx) / size; ty[i] = (ty[i] - cy) / size }
        for (i in 0 until DENSE) { fineX[i] = (fineX[i] - cx) / size; fineY[i] = (fineY[i] - cy) / size }
    }

    private class Candidate(var p: DoubleArray, var error: Double, var polished: Int = 0)

    // Machines straight from the dice, the one being polished, and those that polishing has finished with.
    private val rough = ArrayList<Candidate>()
    private var current: Candidate? = null
    private val settled = ArrayList<Candidate>()
    private val all get() = settled + listOfNotNull(current) + rough

    /** How many random machines have been tried. */
    var tried = 0
        private set

    /** How many times a machine has been polished. */
    var polished = 0
        private set

    /** The closest machine so far. */
    val best: LinkageFit get() = fits(1).first()

    /** The closest [count] machines so far, best first: quite different machines often draw nearly the same curve. */
    fun fits(count: Int): List<LinkageFit> {
        while (all.isEmpty()) step()
        return all.sortedBy { it.error }.take(count).map { fit(it.p) }
    }

    /** Try [throws] random machines, then polish one of the closest [polish] times. A few milliseconds at the defaults. */
    fun step(throws: Int = 300, polish: Int = 2) {
        repeat(throws) { tryOne() }
        repeat(polish) { polishOne() }
    }

    /** [step] until the error is below [goal] or [steps] have gone by, and return the best machine. */
    fun run(steps: Int = 200, goal: Double = 1e-5): LinkageFit {
        for (i in 0 until steps) {
            step()
            if (all.any { it.error < goal }) break
        }
        return best
    }

    // ---- The four-bar's nine numbers: O, C, the crank, the coupler, the follower, and the pen on the coupler. A
    // negative follower stands for the other assembly. A tenth, used only while polishing, is where along the curve to
    // start comparing, and an eleventh its direction, which is never moved.

    private val ox = DoubleArray(DENSE + 1)
    private val oy = DoubleArray(DENSE + 1)
    private val px = DoubleArray(N)
    private val py = DoubleArray(N)

    private fun inside(x: Double, y: Double): Boolean {
        val r = within!!
        val px = cx + size * x
        val py = cy + size * y
        return px >= r.x && px <= r.x + r.w && py >= r.y && py <= r.y + r.h
    }

    /** Trace [count] points of the pen of machine [p] into [ox], [oy]; false when it locks on the way round, comes too near to it, or leaves [within]. */
    private fun trace(p: DoubleArray, count: Int, fenced: Boolean = within != null): Boolean {
        if (fenced && !(inside(p[0], p[1]) && inside(p[2], p[3]))) return false
        val dcx = p[2] - p[0]
        val dcy = p[3] - p[1]
        val r = p[4]
        val b = p[5]
        val c = abs(p[6])
        if (r <= 0 || b <= 0) return false
        val side = if (p[6] > 0) 1.0 else -1.0
        for (i in 0 until count) {
            val ax = r * cosine[i * (DENSE / count)]
            val ay = r * sine[i * (DENSE / count)]
            val dx = dcx - ax
            val dy = dcy - ay
            val d2 = dx * dx + dy * dy
            val t = (d2 + b * b - c * c) / (2 * d2)
            val h2 = b * b / d2 - t * t
            // The sine of the angle between the two bars at B, squared.
            if (!(h2 * d2 * d2 > 0.01 * b * b * c * c)) return false
            val h = sqrt(h2) * side
            val bx = t * dx + h * dy
            val by = t * dy - h * dx
            if (fenced && !(inside(p[0] + ax, p[1] + ay) && inside(p[0] + ax + bx, p[1] + ay + by))) return false
            ox[i] = p[0] + ax + p[7] * bx + p[8] * by
            oy[i] = p[1] + ay + p[7] * by - p[8] * bx
        }
        ox[count] = ox[0]
        oy[count] = oy[0]
        return true
    }

    private val arc = DoubleArray(DENSE + 1)

    /** [N] points evenly spaced along the first [count] of [ox], [oy], starting [shift] of the way round, going [way]. */
    private fun respace(count: Int, shift: Double, way: Double) {
        arc[0] = 0.0
        for (i in 1..count) arc[i] = arc[i - 1] + hypot(ox[i] - ox[i - 1], oy[i] - oy[i - 1])
        val total = arc[count]
        for (k in 0 until N) {
            var f = (shift + way * k / N) % 1.0
            if (f < 0) f += 1.0
            val s = f * total
            var lo = 0
            var hi = count
            while (hi - lo > 1) { val m = (lo + hi) / 2; if (arc[m] <= s) lo = m else hi = m }
            val t = if (arc[hi] > arc[lo]) (s - arc[lo]) / (arc[hi] - arc[lo]) else 0.0
            px[k] = ox[lo] + t * (ox[hi] - ox[lo])
            py[k] = oy[lo] + t * (oy[hi] - oy[lo])
        }
    }

    private fun between(a: Double, b: Double) = a + (b - a) * random.nextDouble()

    private fun tryOne() {
        tried++
        // Bars of any proportion up to ten to one, kept when the shortest can turn all the way round (Grashof's rule):
        // that one has to be the crank or the distance between the fixed pivots.
        val bars = DoubleArray(4) { exp(between(0.0, ln(10.0))) }
        val order = bars.sorted()
        if (order[0] + order[3] > 0.98 * (order[1] + order[2])) return
        if (order[0] != bars[0] && order[0] != bars[3]) return
        val along = between(-1.0, 2.0)
        val off = between(-1.5, 1.5)
        val p = doubleArrayOf(0.0, 0.0, bars[3], 0.0, bars[0], bars[1], bars[2], along, off, 0.0, 1.0)
        if (!trace(p, COARSE, fenced = false)) return
        respace(COARSE, 0.0, 1.0)

        // The best turn, scale and shift onto the target, over every starting point, both directions, and the mirror image.
        val mx = px.average()
        val my = py.average()
        var energy = 0.0
        for (k in 0 until N) { px[k] -= mx; py[k] -= my; energy += px[k] * px[k] + py[k] * py[k] }
        if (energy < 1e-12) return
        var most = 0.0
        var at = 0
        var turnX = 0.0
        var turnY = 0.0
        var mirror = 1.0
        var way = 1
        for (dir in intArrayOf(1, -1)) for (s in 0 until N step 2) {
            var xx = 0.0; var yy = 0.0; var xy = 0.0; var yx = 0.0
            for (k in 0 until N step 2) {
                val q = (s + dir * k + N) % N
                xx += tx[k] * px[q]; yy += ty[k] * py[q]; xy += tx[k] * py[q]; yx += ty[k] * px[q]
            }
            val plain = (xx + yy) * (xx + yy) + (yx - xy) * (yx - xy)
            val flipped = (xx - yy) * (xx - yy) + (yx + xy) * (yx + xy)
            if (plain > most) { most = plain; at = s; way = dir; mirror = 1.0; turnX = xx + yy; turnY = yx - xy }
            if (flipped > most) { most = flipped; at = s; way = dir; mirror = -1.0; turnX = xx - yy; turnY = yx + xy }
        }
        val a = 2 * turnX / energy // half the points were summed
        val b = 2 * turnY / energy
        fun moved(x: Double, y: Double) = doubleArrayOf(a * (x - mx) - b * mirror * (y - my), b * (x - mx) + a * mirror * (y - my))
        val o = moved(0.0, 0.0)
        val c = moved(bars[3], 0.0)
        val scale = hypot(a, b)
        val moved = doubleArrayOf(o[0], o[1], c[0], c[1], scale * bars[0], scale * bars[1], mirror * scale * bars[2],
            along, mirror * off, 0.0, way.toDouble())
        // The crank now starts at another angle, so find the starting point again from the machine itself.
        moved[9] = start(moved) ?: return
        keep(Candidate(moved, distance(moved)), rough, 0.05)
    }

    /** Where along the curve of [p] to start so that it matches the target best. */
    private fun start(p: DoubleArray): Double? {
        if (!trace(p, COARSE)) return null
        var best = Double.MAX_VALUE
        var at = 0
        respace(COARSE, 0.0, 1.0)
        val way = p[10].toInt()
        for (s in 0 until N) {
            var sum = 0.0
            for (k in 0 until N step 2) {
                val q = (s + way * k + N) % N
                sum += (px[q] - tx[k]) * (px[q] - tx[k]) + (py[q] - ty[k]) * (py[q] - ty[k])
            }
            if (sum < best) { best = sum; at = s }
        }
        return at.toDouble() / N
    }

    /** Put [c] in [pool], which holds the closest [KEEP] machines and counts two that are nearly the same once. */
    private fun keep(c: Candidate, pool: ArrayList<Candidate>, twins: Double) {
        val twin = pool.firstOrNull { k -> (0..8).all { abs(k.p[it] - c.p[it]) < twins } }
        if (twin != null) {
            if (c.error >= twin.error) return
            pool.remove(twin)
        }
        pool += c
        if (pool.size > KEEP) pool.remove(pool.maxBy { it.error })
    }

    // ---- Polishing

    private fun polishOne() {
        val c = current ?: next() ?: return
        current = c
        polished++
        c.polished++
        val way = c.p[10]
        // First match the curves point by point, then only ask that each lies close to the other.
        val along = c.polished <= 4
        val result = leastSquares(c.p.copyOf(if (along) 10 else 9), LeastSquaresOptions(maxIterations = 4, finiteDifferenceStep = 1e-6)) { q ->
            if (along) alongResiduals(q, way) else nearestResiduals(q)
        }
        val moved = c.p.clone()
        result.x.copyInto(moved)
        val error = distance(moved)
        val before = c.error
        if (error < before) {
            c.p = moved
            c.error = error
        }
        val slow = !along && error > before * 0.97
        val hopeless = c.polished >= 8 && settled.isNotEmpty() && c.error > 2.5 * settled.minOf { it.error }
        if (slow || hopeless || c.polished > 40) {
            keep(c, settled, 0.01)
            current = null
        }
    }

    /** The next machine to polish: the closest from the dice, or one of the best so far with its numbers shaken. */
    private fun next(): Candidate? {
        if (rough.isNotEmpty() && (settled.size < 3 || random.nextInt(2) == 0)) return rough.minBy { it.error }.also { rough.remove(it) }
        if (settled.isEmpty()) return null
        val from = settled.sortedBy { it.error }.take(4).random(random)
        val amount = exp(between(ln(0.02), ln(0.5)))
        val p = from.p.clone()
        for (i in 0..8) p[i] += amount * between(-1.0, 1.0) * max(0.2, abs(p[i]))
        p[9] = start(p) ?: return null
        return Candidate(p, distance(p))
    }

    /** Point by point: the k-th point along the machine's curve less the k-th along the target. */
    private fun alongResiduals(p: DoubleArray, way: Double): DoubleArray {
        val out = DoubleArray(2 * N)
        if (!trace(p, DENSE)) { out.fill(10.0); return out }
        respace(DENSE, p[9], way)
        for (k in 0 until N) { out[2 * k] = px[k] - tx[k]; out[2 * k + 1] = py[k] - ty[k] }
        return out
    }

    /** From each point of the target to the nearest of the machine's curve, and from points of that curve back to the target. */
    private fun nearestResiduals(p: DoubleArray): DoubleArray {
        val out = DoubleArray(4 * N)
        if (!trace(p, DENSE)) { out.fill(10.0); return out }
        respace(DENSE, 0.0, 1.0)
        val near = DoubleArray(2)
        for (k in 0 until N) {
            nearest(tx[k], ty[k], ox, oy, DENSE, near)
            out[2 * k] = near[0]
            out[2 * k + 1] = near[1]
            nearest(px[k], py[k], fineX, fineY, DENSE, near)
            out[2 * N + 2 * k] = near[0]
            out[2 * N + 2 * k + 1] = near[1]
        }
        return out
    }

    /** The step from ([x], [y]) to the nearest place on the closed polygon ([qx], [qy]) of [count] corners. */
    private fun nearest(x: Double, y: Double, qx: DoubleArray, qy: DoubleArray, count: Int, out: DoubleArray) {
        var best = Double.MAX_VALUE
        for (i in 0 until count) {
            val j = if (i + 1 == count) 0 else i + 1
            val ex = qx[j] - qx[i]
            val ey = qy[j] - qy[i]
            val fx = qx[i] - x
            val fy = qy[i] - y
            val l = ex * ex + ey * ey
            val t = if (l == 0.0) 0.0 else (-(fx * ex + fy * ey) / l).coerceIn(0.0, 1.0)
            val dx = fx + t * ex
            val dy = fy + t * ey
            val d = dx * dx + dy * dy
            if (d < best) { best = d; out[0] = dx; out[1] = dy }
        }
    }

    private fun distance(p: DoubleArray): Double = sqrt(nearestResiduals(p).sumOf { it * it } / (2 * N))

    private fun fit(p: DoubleArray): LinkageFit {
        val r = nearestResiduals(p)
        val worst = (0 until 2 * N).maxOf { hypot(r[2 * it], r[2 * it + 1]) }
        val machine = linkage {
            ground("O", cx + size * p[0], cy + size * p[1])
            ground("C", cx + size * p[2], cy + size * p[3])
            crank("A", about = "O", length = size * p[4])
            joint("B", "A" to size * p[5], "C" to size * abs(p[6]), side = if (p[6] > 0) Side.LEFT else Side.RIGHT)
            pen("P", on = "A" to "B", along = p[7], off = p[8])
        }
        return LinkageFit(machine, distance(p), worst, p)
    }

    private companion object {
        const val N = 64
        const val COARSE = 48
        const val DENSE = 192
        const val KEEP = 16
        val cosine = DoubleArray(DENSE + 1) { cos(2 * PI * it / DENSE) }
        val sine = DoubleArray(DENSE + 1) { sin(2 * PI * it / DENSE) }

        /** Put evenly spaced points along the closed polygon ([x], [y]) into [outX], [outY]. */
        fun spaced(x: DoubleArray, y: DoubleArray, outX: DoubleArray, outY: DoubleArray) {
            val n = x.size
            val s = DoubleArray(n + 1)
            for (i in 1..n) s[i] = s[i - 1] + hypot(x[i % n] - x[i - 1], y[i % n] - y[i - 1])
            var i = 0
            for (k in outX.indices) {
                val at = s[n] * k / outX.size
                while (i < n - 1 && s[i + 1] < at) i++
                val t = if (s[i + 1] > s[i]) (at - s[i]) / (s[i + 1] - s[i]) else 0.0
                outX[k] = x[i] + t * (x[(i + 1) % n] - x[i])
                outY[k] = y[i] + t * (y[(i + 1) % n] - y[i])
            }
        }
    }
}
