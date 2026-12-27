@file:afield.runtime.completion.CompletionCategory("Graphics")

/**
 * # Which bar goes over which
 *
 * The bars of a [Linkage] drawn on the page pass through each other. Real ones have to lie in layers, and so do the pins: a
 * pin that joins a bar in layer 1 to one in layer 4 stands in the way of everything in layers 2 and 3. This file
 * works out what gets in the way of what, and the fewest layers that keep it all apart. [Linkage.assemble] is how to use it.
 *
 * It goes in three steps:
 *
 * 1. **Rigid parts.** Bars that share a rigid triangle are one plate, and a pen is part of the bar it is fixed to.
 * 2. **What ever meets what**, seen from above, over the whole range of the crank. Between two angles nothing is assumed: each
 *    pivot is given a region it cannot have left, and an interval of angles is halved until the regions settle the question. A pair
 *    that comes within a hair of touching counts as touching.
 * 3. **The layers**, by a search that tries every order it cannot rule out, fewest layers first.
 */
package afield.geometry.kinematics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** What the fixed pivots of a machine stand on. */
enum class LinkageFrame {
    /** One board behind the machine, with every fixed pivot a post standing on it. */
    BACK,
    /** A board behind and another in front. Each fixed pivot is a post on one or the other. */
    BOTH,
}

/** Thrown by [Linkage.assemble] when no order of the layers works. [parts] are the parts in the way and [angle] is a crank angle where they are. */
class LinkageUnbuildable(message: String, val parts: List<String>, val angle: Double?) : IllegalStateException(message)

/** One rigid piece: the pivots fixed to it, and those at the corners of its outline (two for a bar). */
internal class RigidPart(val name: String, val pivots: IntArray, val corners: IntArray, val crank: Boolean, val colour: Int)

/** A pin at a pivot. A [post] stands on a board, and a [pen] reaches down to the back one. */
internal class LayerPin(val pivot: Int, val parts: IntArray, val post: Boolean, val pen: Boolean)

/** Sizes that decide what is too close, all in the machine's own units. */
internal class Clearances(val width: Double, val washer: Double, val clearance: Double) {
    val partPart = width + clearance
    val pinPart = (width + washer) / 2 + clearance
    val pinPin = washer + clearance
}

internal enum class ClashKind { PARTS, PIN_PART, PINS }

/** Two things that would hit each other in one layer: seen from above they come within [closest] at crank angle [angle], and need [need]. */
internal class Clash(val kind: ClashKind, val a: Int, val b: Int, val closest: Double, val need: Double, val angle: Double)

private val Linkage.pivotCount get() = parts.size

/** The rigid pieces of a machine, the crank first when it was built first. Fixed pivots belong to the page and to no piece. */
internal fun rigidParts(m: Linkage): List<RigidPart> {
    class Group(val pivots: LinkedHashSet<Int>, val crank: Boolean, val colour: Int)
    val page = Group(LinkedHashSet(), false, -1)
    val groups = arrayListOf(page)
    fun shared(a: Int, b: Int) = groups.firstOrNull { a in it.pivots && b in it.pivots }
    var next = 0
    for ((i, p) in m.parts.withIndex()) when (p) {
        is GroundPart -> page.pivots += i
        // Every crank pin about one axle turns by the same angle, so they are one piece.
        is CrankPart -> {
            val same = groups.firstOrNull { it.crank && it.pivots.first() == p.about }
            if (same != null) same.pivots += i else groups += Group(linkedSetOf(p.about, i), true, -1)
        }
        is JointPart -> {
            val on = shared(p.a, p.b)
            if (on != null) on.pivots += i
            else {
                groups += Group(linkedSetOf(p.a, i), false, next)
                groups += Group(linkedSetOf(p.b, i), false, next + 1)
            }
            next += 2
        }
        is PenPart -> {
            val on = shared(p.a, p.b) ?: throw LinkageUnbuildable(
                "The pen '${p.name}' sits between ${m.parts[p.a].name} and ${m.parts[p.b].name}, and no one bar joins those two, so it has nothing rigid to be fixed to.",
                listOf(p.name), null)
            on.pivots += i
        }
    }
    val xy = DoubleArray(2 * m.pivotCount)
    m.at(m.start).xy.copyInto(xy)
    return groups.drop(1).map { g ->
        val named = g.pivots.filter { m.parts[it] !is PenPart }
        RigidPart(named.joinToString("–") { m.parts[it].name }, g.pivots.toIntArray(), corners(g.pivots.toIntArray(), xy), g.crank, g.colour)
    }
}

/** The pivots at the corners of the convex hull, in order; the two ends when they are all in line. */
private fun corners(pivots: IntArray, xy: DoubleArray): IntArray {
    val p = pivots.sortedWith(compareBy({ xy[2 * it] }, { xy[2 * it + 1] }))
    val size = p.maxOf { hypot(xy[2 * it] - xy[2 * p[0]], xy[2 * it + 1] - xy[2 * p[0] + 1]) }
    fun half(order: List<Int>): List<Int> {
        val out = ArrayList<Int>()
        for (k in order) {
            while (out.size >= 2) {
                val a = out[out.size - 2]
                val b = out.last()
                val cross = (xy[2 * b] - xy[2 * a]) * (xy[2 * k + 1] - xy[2 * a + 1]) - (xy[2 * b + 1] - xy[2 * a + 1]) * (xy[2 * k] - xy[2 * a])
                if (cross <= 1e-7 * size * size) out.removeLast() else break
            }
            out += k
        }
        return out.dropLast(1)
    }
    return (half(p) + half(p.reversed())).toIntArray()
}

/** The pins that join [parts]: one wherever two pieces meet, or a piece meets the page. [pens] adds one for each pen. */
internal fun layerPins(m: Linkage, parts: List<RigidPart>, pens: Boolean): List<LayerPin> = m.parts.indices.mapNotNull { i ->
    val on = parts.indices.filter { i in parts[it].pivots }.toIntArray()
    val part = m.parts[i]
    when {
        on.isEmpty() -> null
        isFixed(m, i) -> LayerPin(i, on, post = true, pen = false)
        on.size > 1 -> LayerPin(i, on, post = false, pen = pens && part is PenPart)
        pens && part is PenPart -> LayerPin(i, on, post = false, pen = true)
        else -> null
    }
}

/** A joint hung from two fixed pivots cannot move, so it is a fixed pivot too. */
private fun isFixed(m: Linkage, i: Int): Boolean = when (val p = m.parts[i]) {
    is GroundPart -> true
    is CrankPart -> false
    is JointPart -> isFixed(m, p.a) && isFixed(m, p.b)
    is PenPart -> isFixed(m, p.a) && isFixed(m, p.b)
}

// ---- Distances in the plane ----

private fun toSegment(px: Double, py: Double, ax: Double, ay: Double, bx: Double, by: Double): Double {
    val dx = bx - ax
    val dy = by - ay
    val d2 = dx * dx + dy * dy
    val t = if (d2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / d2).coerceIn(0.0, 1.0)
    return hypot(px - ax - t * dx, py - ay - t * dy)
}

private fun inside(px: Double, py: Double, c: IntArray, xy: DoubleArray): Boolean {
    if (c.size < 3) return false
    var side = 0
    for (k in c.indices) {
        val a = c[k]
        val b = c[(k + 1) % c.size]
        val cross = (xy[2 * b] - xy[2 * a]) * (py - xy[2 * a + 1]) - (xy[2 * b + 1] - xy[2 * a + 1]) * (px - xy[2 * a])
        val s = if (cross > 0) 1 else -1
        if (side == 0) side = s else if (s != side) return false
    }
    return true
}

private fun edges(c: IntArray) = if (c.size == 2) 1 else c.size

/** From pivot [p] to the convex outline through the pivots [c], 0 inside it. */
internal fun pointToOutline(p: Int, c: IntArray, xy: DoubleArray): Double {
    val x = xy[2 * p]
    val y = xy[2 * p + 1]
    if (inside(x, y, c, xy)) return 0.0
    var best = Double.POSITIVE_INFINITY
    for (k in 0 until edges(c)) {
        val a = c[k]
        val b = c[(k + 1) % c.size]
        best = min(best, toSegment(x, y, xy[2 * a], xy[2 * a + 1], xy[2 * b], xy[2 * b + 1]))
    }
    return best
}

/** Between the convex outlines through the pivots [c] and [d], 0 when they overlap. */
internal fun outlineToOutline(c: IntArray, d: IntArray, xy: DoubleArray): Double {
    fun turn(a: Int, b: Int, p: Int) =
        (xy[2 * b] - xy[2 * a]) * (xy[2 * p + 1] - xy[2 * a + 1]) - (xy[2 * b + 1] - xy[2 * a + 1]) * (xy[2 * p] - xy[2 * a])
    for (i in 0 until edges(c)) for (j in 0 until edges(d)) {
        val a = c[i]; val b = c[(i + 1) % c.size]
        val p = d[j]; val q = d[(j + 1) % d.size]
        if ((turn(a, b, p) > 0) != (turn(a, b, q) > 0) && (turn(p, q, a) > 0) != (turn(p, q, b) > 0)) return 0.0
    }
    var best = Double.POSITIVE_INFINITY
    for (p in c) best = min(best, pointToOutline(p, d, xy))
    for (p in d) best = min(best, pointToOutline(p, c, xy))
    return best
}

// ---- How far a pivot can have gone ----

/**
 * For every pivot, a distance [out] that it cannot have moved from its place [xy] at one crank angle while the crank turns by up to [half] either way.
 *
 * A joint stays at its bars' lengths from two pivots that have each moved a known distance at most, so it is in the overlap of two
 * rings about where they were. While that overlap is in two pieces the joint stays in its own. Where the pieces join, at a change point
 * or a lock, it can be anywhere in both, as the real one can.
 */
internal fun Linkage.travel(xy: DoubleArray, half: Double, out: DoubleArray) {
    for (i in parts.indices) out[i] = when (val p = parts[i]) {
        is GroundPart -> 0.0
        is CrankPart -> out[p.about] + 2 * p.length * sin(min(half, PI) / 2)
        is PenPart -> hypot(1 - p.along, p.off) * out[p.a] + hypot(p.along, p.off) * out[p.b]
        is JointPart -> {
            val da = out[p.a]
            val db = out[p.b]
            val d = hypot(xy[2 * p.b] - xy[2 * p.a], xy[2 * p.b + 1] - xy[2 * p.a + 1])
            // At worst it goes right round one of its pivots.
            val round = min(2 * p.la + da, 2 * p.lb + db)
            if (da == 0.0 && db == 0.0 && d > 0) 0.0
            else if (d < 1e-12 * p.size) round
            else {
                val aLow = max(0.0, p.la - da)
                val aHigh = p.la + da
                val bLow = max(0.0, p.lb - db)
                val bHigh = p.lb + db
                val x = (d * d + p.la * p.la - p.lb * p.lb) / (2 * d)
                val y = sqrt(max(0.0, p.la * p.la - x * x))
                val xLow = max(-aHigh, (d * d + aLow * aLow - bHigh * bHigh) / (2 * d))
                val xHigh = min(aHigh, (d * d + aHigh * aHigh - bLow * bLow) / (2 * d))
                val nearest = if (xLow <= 0 && xHigh >= 0) 0.0 else min(abs(xLow), abs(xHigh))
                val farthest = max(abs(xLow), abs(xHigh))
                val yHigh = sqrt(max(0.0, aHigh * aHigh - nearest * nearest))
                val low = aLow * aLow - farthest * farthest
                val yLow = if (low > 0) sqrt(low) else -yHigh
                min(round, hypot(max(abs(xLow - x), abs(xHigh - x)), max(abs(yLow - y), abs(yHigh - y))))
            }
        }
    }
}

/** Every pair that would hit in one layer over the crank angles [range], leaving out pairs that never can be asked to share one. */
internal fun clashes(m: Linkage, parts: List<RigidPart>, pins: List<LayerPin>, sizes: Clearances, range: ClosedFloatingPointRange<Double>): List<Clash> {
    class Pair(val kind: ClashKind, val a: Int, val b: Int, val need: Double) {
        var closest = Double.POSITIVE_INFINITY
        var angle = Double.NaN
        var clash = false
        fun distance(xy: DoubleArray) = when (kind) {
            ClashKind.PARTS -> outlineToOutline(parts[a].corners, parts[b].corners, xy)
            ClashKind.PIN_PART -> pointToOutline(pins[a].pivot, parts[b].corners, xy)
            ClashKind.PINS -> { val p = pins[a].pivot; val q = pins[b].pivot; hypot(xy[2 * p] - xy[2 * q], xy[2 * p + 1] - xy[2 * q + 1]) }
        }
        fun slack(moved: DoubleArray): Double = when (kind) {
            ClashKind.PARTS -> parts[a].corners.maxOf { moved[it] } + parts[b].corners.maxOf { moved[it] }
            ClashKind.PIN_PART -> moved[pins[a].pivot] + parts[b].corners.maxOf { moved[it] }
            ClashKind.PINS -> moved[pins[a].pivot] + moved[pins[b].pivot]
        }
        fun see(d: Double, at: Double) { if (d < closest) { closest = d; angle = at } }
    }
    val pairs = ArrayList<Pair>()
    for (a in parts.indices) for (b in a + 1 until parts.size) pairs += Pair(ClashKind.PARTS, a, b, sizes.partPart)
    for (a in pins.indices) for (b in parts.indices) if (b !in pins[a].parts) pairs += Pair(ClashKind.PIN_PART, a, b, sizes.pinPart)
    for (a in pins.indices) for (b in a + 1 until pins.size) pairs += Pair(ClashKind.PINS, a, b, sizes.pinPin)

    // A quick look round settles most of what does meet, and says where it is worst.
    val xy = DoubleArray(2 * m.pivotCount)
    val from = range.start
    val span = range.endInclusive - range.start
    for (k in 0..LOOKS) {
        val angle = from + span * k / LOOKS
        m.place(angle, xy)
        for (p in pairs) p.see(p.distance(xy), angle)
    }
    for (p in pairs) p.clash = p.closest < p.need

    val hair = sizes.clearance / 20
    // The rest have to be shown to stay apart at every angle, by halving.
    val moved = DoubleArray(m.pivotCount)
    fun settle(middle: Double, half: Double, live: List<Pair>) {
        m.place(middle, xy)
        m.travel(xy, half, moved)
        val left = ArrayList<Pair>()
        for (p in live) if (!p.clash) {
            val d = p.distance(xy)
            p.see(d, middle)
            val slack = p.slack(moved)
            if (d < p.need) p.clash = true
            // Close enough to call it touching; or a joint that is free to be anywhere at one angle, which no halving settles.
            else if (d - slack < p.need) if (slack < hair || half < FINEST) p.clash = true else left += p
        }
        if (left.isEmpty()) return
        settle(middle - half / 2, half / 2, left)
        settle(middle + half / 2, half / 2, left)
    }
    val open = pairs.filter { !it.clash }
    if (open.isNotEmpty()) for (k in 0 until STARTS) settle(from + span * (k + 0.5) / STARTS, span / STARTS / 2, open)
    return pairs.filter { it.clash }.map { Clash(it.kind, it.a, it.b, it.closest, it.need, it.angle) }
}

private const val LOOKS = 240
private const val STARTS = 32
private const val FINEST = 1e-11

// ---- The layers ----

/** An order for the pieces: [level] of each, from 1 at the back, with the posts in [front] standing on the front board. */
internal class Layering(val level: IntArray, val front: Long, val layers: Int) {
    fun low(pin: LayerPin, k: Int): Int {
        val lowest = pin.parts.minOf { level[it] }
        return if (pin.pen || (pin.post && front shr k and 1L == 0L)) 0 else lowest
    }
    fun high(pin: LayerPin, k: Int): Int = if (pin.post && front shr k and 1L == 1L) layers + 1 else pin.parts.maxOf { level[it] }
}

/** The best order found: [atLeast] layers are certainly needed, and it is the fewest when that is how many it has. */
internal class LayerAnswer(val best: Layering?, val atLeast: Int, val impossible: Boolean)

/** Finds the fewest layers for [parts] pieces joined by [pins], given what clashes. */
internal class LayerSearch(private val parts: Int, private val pins: List<LayerPin>, clashes: List<Clash>, private val budget: Int = 400_000) {
    private val apart = LongArray(parts)
    private val inTheWay = LongArray(pins.size)
    private val close = LongArray(pins.size)
    private var visits = 0

    init {
        for (c in clashes) when (c.kind) {
            ClashKind.PARTS -> { apart[c.a] = apart[c.a] or (1L shl c.b); apart[c.b] = apart[c.b] or (1L shl c.a) }
            ClashKind.PIN_PART -> inTheWay[c.a] = inTheWay[c.a] or (1L shl c.b)
            ClashKind.PINS -> { close[c.a] = close[c.a] or (1L shl c.b); close[c.b] = close[c.b] or (1L shl c.a) }
        }
    }

    /** More layers than this never help: there are only [parts] layers with something in them, and one empty one between each. */
    val most = min(60, 2 * parts - 1)
    private val mostPosts get() = 12
    /** Bits [from] to [to], both in. */
    private fun bits(from: Int, to: Int): Long = if (to < from || to < 0) 0L else {
        val f = max(from, 0)
        (if (to >= 63) -1L else (1L shl (to + 1)) - 1) and ((1L shl f) - 1).inv()
    }
    private fun lowest(d: Long) = java.lang.Long.numberOfTrailingZeros(d)
    private fun highest(d: Long) = 63 - java.lang.Long.numberOfLeadingZeros(d)

    /** What pin [k] is certain to pass through, given what is left for its pieces. Low is above high while nothing is certain. */
    private fun low(k: Int, dom: LongArray, front: Long): Int {
        val p = pins[k]
        if (p.pen || (p.post && front shr k and 1L == 0L)) return 0
        var low = Int.MAX_VALUE
        for (m in p.parts) low = min(low, highest(dom[m]))
        return low
    }
    private fun high(k: Int, dom: LongArray, front: Long, layers: Int): Int {
        val p = pins[k]
        if (p.post && front shr k and 1L == 1L) return layers + 1
        var high = if (p.pen || p.post) 0 else Int.MIN_VALUE
        for (m in p.parts) high = max(high, lowest(dom[m]))
        return high
    }

    /** Strike out layers that cannot work until nothing changes. False when a piece has none left. */
    private fun narrow(dom: LongArray, front: Long, layers: Int): Boolean {
        var again = true
        while (again) {
            again = false
            fun keep(piece: Int, mask: Long): Boolean {
                val now = dom[piece] and mask
                if (now == dom[piece]) return true
                dom[piece] = now
                again = true
                return now != 0L
            }
            for (a in 0 until parts) if (dom[a] and (dom[a] - 1) == 0L) {
                var others = apart[a]
                while (others != 0L) { val b = lowest(others); others = others and (others - 1); if (!keep(b, dom[a].inv())) return false }
            }
            for (k in pins.indices) {
                val low = low(k, dom, front)
                val high = high(k, dom, front, layers)
                if (low > high) continue
                var blocked = inTheWay[k]
                while (blocked != 0L) {
                    val c = lowest(blocked)
                    blocked = blocked and (blocked - 1)
                    if (!keep(c, bits(low, high).inv())) return false
                    // The pin's own pieces are all on the same side of anything in its way.
                    if (highest(dom[c]) < low) { for (m in pins[k].parts) if (!keep(m, bits(lowest(dom[c]) + 1, 62))) return false }
                    else if (lowest(dom[c]) > high) for (m in pins[k].parts) if (!keep(m, bits(0, highest(dom[c]) - 1))) return false
                }
                // Two pins that come close cannot share a layer or the gap beside it, where their heads are.
                var near = close[k]
                while (near != 0L) {
                    val q = lowest(near)
                    near = near and (near - 1)
                    for (m in pins[q].parts) if (!keep(m, bits(low - 1, high + 1).inv())) return false
                    val otherLow = low(q, dom, front)
                    val otherHigh = high(q, dom, front, layers)
                    if (otherLow > otherHigh) continue
                    if (otherLow > high + 1) { for (m in pins[q].parts) if (!keep(m, bits(high + 2, 62))) return false }
                    else if (otherHigh < low - 1) { for (m in pins[q].parts) if (!keep(m, bits(0, low - 2))) return false }
                    else return false
                }
            }
        }
        return true
    }

    private fun length(dom: LongArray, front: Long, layers: Int): Int {
        var sum = 0
        for (k in pins.indices) sum += max(0, high(k, dom, front, layers) - low(k, dom, front))
        return sum
    }

    private var best: IntArray? = null
    private var bestLength = Int.MAX_VALUE

    private fun search(dom: LongArray, front: Long, layers: Int, shortest: Boolean) {
        if (++visits > budget) return
        if (!narrow(dom, front, layers) || length(dom, front, layers) >= bestLength) return
        var pick = -1
        for (a in 0 until parts) if (dom[a] and (dom[a] - 1) != 0L && (pick < 0 || java.lang.Long.bitCount(dom[a]) < java.lang.Long.bitCount(dom[pick]))) pick = a
        if (pick < 0) {
            best = IntArray(parts) { lowest(dom[it]) }
            bestLength = length(dom, front, layers)
            return
        }
        var values = dom[pick]
        while (values != 0L) {
            val v = values and -values
            values = values xor v
            search(dom.copyOf().also { it[pick] = v }, front, layers, shortest)
            if (visits > budget || (best != null && !shortest)) return
        }
    }

    /** An order with [layers] layers, the one with the shortest pins if [shortest]. The second is false when the search gave up. */
    private fun solve(layers: Int, fronts: List<Long>, shortest: Boolean): Pair<Layering?, Boolean> {
        var found: Layering? = null
        bestLength = Int.MAX_VALUE
        var complete = fronts.size == 1 || pins.count { it.post } <= mostPosts // with more, not every choice of board is tried
        for (front in fronts) {
            // One post fewer in front is worth more than shorter pins.
            if (found != null && java.lang.Long.bitCount(front) > java.lang.Long.bitCount(found.front)) break
            best = null
            visits = 0
            search(LongArray(parts) { bits(1, layers) }, front, layers, shortest)
            if (visits > budget) complete = false
            best?.let { found = Layering(it, front, layers) }
            if (found != null && !shortest) break
        }
        return found to complete
    }

    private fun fronts(frame: LinkageFrame): List<Long> {
        val posts = pins.indices.filter { pins[it].post }
        if (frame == LinkageFrame.BACK) return listOf(0L)
        return (0L until (1L shl min(posts.size, mostPosts))).map { mask -> posts.indices.sumOf { if (mask shr it and 1L == 1L) 1L shl posts[it] else 0L } }
            .sortedBy { java.lang.Long.bitCount(it) }
    }

    /** Whether any number of layers would do, or null when the search gave up before it could say. */
    fun possible(frame: LinkageFrame): Boolean? = solve(most, fronts(frame), false).let { (found, complete) -> if (found != null) true else if (complete && most == 2 * parts - 1) false else null }

    /** The fewest layers, and of those the order with the shortest pins. */
    fun fewest(frame: LinkageFrame): LayerAnswer {
        val fronts = fronts(frame)
        if (possible(frame) == false) return LayerAnswer(null, most, true)
        var proved = true
        var atLeast = clique()
        for (n in atLeast..most) {
            val (found, complete) = solve(n, fronts, false)
            if (found != null) return LayerAnswer(solve(n, fronts, true).first ?: found, atLeast, false)
            if (!complete) proved = false
            if (proved) atLeast = n + 1
        }
        return LayerAnswer(null, atLeast, false)
    }

    /** The size of the largest set of pieces that all need layers of their own. */
    fun clique(): Int {
        var most = 0
        fun grow(size: Int, from: Long) {
            if (size + java.lang.Long.bitCount(from) <= most) return
            most = max(most, size)
            var left = from
            while (left != 0L) { val a = lowest(left); left = left and (left - 1); grow(size + 1, left and apart[a]) }
        }
        grow(0, if (parts == 0) 0L else bits(0, parts - 1))
        return most
    }
}

/** Every clash that [order] runs into. Nothing here is shared with the search, so it can be used to check it. */
internal fun Layering.runsInto(pins: List<LayerPin>, clashes: List<Clash>): List<Clash> = clashes.filter { c ->
    when (c.kind) {
        ClashKind.PARTS -> level[c.a] == level[c.b]
        ClashKind.PIN_PART -> level[c.b] in low(pins[c.a], c.a)..high(pins[c.a], c.a)
        // Heads and washers reach half a layer past each end.
        ClashKind.PINS -> low(pins[c.a], c.a) <= high(pins[c.b], c.b) + 1 && low(pins[c.b], c.b) <= high(pins[c.a], c.a) + 1
    }
}

/** A smallest set of the [clashes] that no order of the layers satisfies: take any one away and there is one. */
internal fun reasons(parts: Int, pins: List<LayerPin>, clashes: List<Clash>, frame: LinkageFrame): List<Clash> {
    // Keep what tells the reader most: drop pairs that are pinned together first, then those that nearly miss.
    val left = clashes.sortedByDescending { it.closest / it.need }.toMutableList()
    for (c in left.toList()) {
        val without = left - c
        if (LayerSearch(parts, pins, without).possible(frame) == false) left -= c
    }
    return left
}
