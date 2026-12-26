/**
 * Weaving a drawing: at every crossing one line goes over and the other is cut back to go under.
 *
 * ```kotlin
 * lines(knot.arrangement().weave(gap = 3.0, width = 12.0).lines, w = 500.0, h = 500.0, fitToSize = true)
 * ```
 *
 * [LineArrangement.weave] alternates over and under along every line. Closed lines can always do that, however
 * many there are and however they tangle. Two-colour the faces, and let the line with a dark face on its right
 * as it leaves a crossing be the upper one there: by the next crossing the dark face is still on that side, but
 * the line is arriving, not leaving, so it is the lower one. A line that stops part way can break
 * the pattern, as it changes the count of crossings on the lines it meets. Each place where a line has to go over
 * (or under) twice running is listed in [LineWeave.repeats].
 *
 * Tests: `LineWeaveTest`.
 */

package afield.geometry.path

import afield.graphics.render.filled
import afield.graphics.render.stroked
import afield.math.linalg.Vec2
import kotlin.math.abs
import kotlin.math.hypot

/** A drawing with its crossings resolved into over and under, made by [LineArrangement.weave]. */
class LineWeave internal constructor(
    /**
     * The lines, broken where they go under, or closed outlines of bands when a width was asked for. Each keeps the
     * colour and other style of the line it came from; [sources] says which that was.
     */
    val lines: List<FLine>,
    /** For each of [lines], the index of the input line it is a piece of. */
    val sources: List<Int>,
    /** Every crossing, with which line is on top. */
    val crossings: List<Over>,
    /** Where a line goes over twice running, or under twice running. Empty when the weave alternates everywhere. */
    val repeats: List<Repeat>,
) {
    /** One resolved crossing: [top] goes over all of [under]. */
    class Over internal constructor(
        /** Where it is. */
        val point: Vec2,
        /** The line that goes over. */
        val top: LineArrangement.Pass,
        /** The lines that go under: one, or more where several lines meet in a point. */
        val under: List<LineArrangement.Pass>,
    )

    /** Line number [line] is [over] (or under) at both of two neighbouring crossings, at node parameters [from] and [to]. */
    data class Repeat(
        /** Index of the line in [LineArrangement.lines]. */
        val line: Int,
        /** Node parameter of the first crossing. */
        val from: Float,
        /** Node parameter of the second. */
        val to: Float,
        /** Whether the line is on top at both, or underneath at both. */
        val over: Boolean,
    )

    /** Whether every line goes over and under in turn. */
    val alternates: Boolean get() = repeats.isEmpty()

    override fun toString(): String = "LineWeave(${lines.size} pieces, ${crossings.size} crossings, ${repeats.size} repeats)"
}

/**
 * Pass these lines over and under each other: at each crossing one is on top, and the rest are cut back to leave a
 * [gap] beside it. Over and under alternate along each line wherever that is possible; [LineWeave.repeats] lists where it is not.
 *
 * With a [width], every line becomes a filled band that wide, and the [gap] is the clear space between the edge of the
 * band on top and the band beneath, whose end is cut to follow it. Without one the pieces are lines, and the gap is measured from the
 * middle of the top line, so allow for the thickness you draw them with.
 *
 * Where three or more lines meet in one point, one goes over and all the others are cut. Lines that touch without crossing, that end
 * on another line, or that run along each other are left alone. A cut never takes more than half of the way to the next crossing.
 *
 * [mirrored] swaps over and under everywhere. [top] decides a crossing yourself: return the position in
 * [LineArrangement.Crossing.passes] of the line to put on top, or `null` to leave it to the alternation.
 */
@JvmOverloads
fun LineArrangement.weave(gap: Number, width: Number = 0.0, mirrored: Boolean = false, top: (LineArrangement.Crossing) -> Int? = { null }): LineWeave =
    Weaver(this, gap.toDouble().coerceAtLeast(0.0), width.toDouble().coerceAtLeast(0.0), mirrored, top).weave()

private class Weaver(
    val drawing: LineArrangement, gap: Double, val width: Double, val mirrored: Boolean, val choose: (LineArrangement.Crossing) -> Int?,
) {
    /** how far from the middle of the top line a cut end lies. */
    val reach = gap + width / 2

    /** a line's visit to a crossing: pass number [pass] of crossing [crossing], at the end of piece [piece]. */
    class Stop(val piece: Int, val crossing: Int, val pass: Int)

    val crossings = drawing.crossings
    val upper = IntArray(crossings.size) { -1 }
    val fixed = BooleanArray(crossings.size)

    fun isOver(s: Stop) = upper[s.crossing] == s.pass

    fun weave(): LineWeave {
        val at = HashMap<Int, Stop>()
        for ((c, x) in crossings.withIndex()) for ((i, t) in x.through.withIndex()) at[t.piece] = Stop(t.piece, c, i)
        val stops = drawing.strands.map { s -> (s.first..s.last).mapNotNull { at[it] } }
        for ((c, x) in crossings.withIndex()) choose(x)?.let {
            require(it in x.passes.indices) { "top returned $it for a crossing of ${x.passes.size} lines" }
            upper[c] = it; fixed[c] = true
        }
        alternate(stops)

        val pieces = ArrayList<FLine>(); val sources = ArrayList<Int>(); val repeats = ArrayList<LineWeave.Repeat>()
        for ((s, strand) in drawing.strands.withIndex()) {
            val visits = stops[s]
            for ((a, b) in neighbours(visits, strand.closed)) if (isOver(a) == isOver(b))
                repeats.add(LineWeave.Repeat(strand.line, drawing.paramEnd(a.piece).toFloat(), drawing.paramEnd(b.piece).toFloat(), isOver(a)))
            for (run in runs(strand, visits)) {
                val style = drawing.lines[strand.line].properties
                // one key or caption would now be on several lines
                run.properties.putAll(style.filterKeys { it != "key" && it != "caption" && (width == 0.0 || it != "thickness") })
                if (width > 0) { run.filled = true; run.stroked = false }
                pieces.add(run); sources.add(strand.line)
            }
        }
        val overs = crossings.mapIndexed { c, x -> LineWeave.Over(x.point, x.passes[upper[c]], x.passes.filterIndexed { i, _ -> i != upper[c] }) }
        return LineWeave(pieces, sources, overs, repeats)
    }

    private fun neighbours(visits: List<Stop>, closed: Boolean): List<Pair<Stop, Stop>> =
        visits.zipWithNext() + if (closed && visits.isNotEmpty()) listOf(visits.last() to visits.first()) else emptyList()

    /** choose the upper line at every crossing so that neighbouring visits along a line differ. */
    private fun alternate(stops: List<List<Stop>>) {
        // between crossings of two lines, "one over, one under" says whether the two choices are equal or opposite
        class Link(val other: Int, val opposite: Int)
        val links = Array(crossings.size) { ArrayList<Link>(4) }
        val many = BooleanArray(crossings.size) { crossings[it].passes.size > 2 }
        val beside = HashMap<Long, ArrayList<Stop>>() // for crossings of more than two lines: each pass's neighbours
        fun key(s: Stop) = s.crossing.toLong() shl 8 or s.pass.toLong()
        for ((s, visits) in stops.withIndex()) for ((a, b) in neighbours(visits, drawing.strands[s].closed)) {
            if (many[a.crossing]) beside.getOrPut(key(a)) { ArrayList() }.add(b)
            if (many[b.crossing]) beside.getOrPut(key(b)) { ArrayList() }.add(a)
            if (many[a.crossing] || many[b.crossing] || a.crossing == b.crossing) continue
            val opposite = 1 xor a.pass xor b.pass
            links[a.crossing].add(Link(b.crossing, opposite)); links[b.crossing].add(Link(a.crossing, opposite))
        }
        val queue = ArrayDeque<Int>()
        fun spread() {
            while (queue.isNotEmpty()) {
                val c = queue.removeFirst()
                for (l in links[c]) if (upper[l.other] < 0) { upper[l.other] = upper[c] xor l.opposite; queue.add(l.other) }
            }
        }
        for (c in crossings.indices) if (fixed[c] && !many[c]) queue.add(c)
        spread()
        for (c in crossings.indices) if (!many[c] && upper[c] < 0) { upper[c] = if (mirrored) 1 else 0; queue.add(c); spread() }
        // where not every link can hold, turn over any crossing that breaks more of its links than it keeps
        var turned = true; var rounds = 0
        while (turned && rounds++ < 100) {
            turned = false
            for (c in crossings.indices) {
                if (many[c] || fixed[c]) continue
                val held = links[c].count { upper[c] xor it.opposite == upper[it.other] }
                if (2 * held < links[c].size) { upper[c] = 1 - upper[c]; turned = true }
            }
        }
        // three or more lines at a point: on top goes the one whose neighbouring crossings most want it there
        for (c in crossings.indices) if (many[c] && !fixed[c])
            upper[c] = crossings[c].passes.indices.maxBy { p ->
                beside[c.toLong() shl 8 or p.toLong()].orEmpty().sumOf { s -> if (upper[s.crossing] < 0) 0 else if (isOver(s)) -1 else 1 as Int }
            }
    }

    /** the parts of a strand between the places it goes under, each cut back at the ends. */
    private fun runs(strand: LineArrangement.Strand, visits: List<Stop>): List<FLine> {
        val cuts = visits.filter { !isOver(it) }
        val every = (strand.first..strand.last).toList()
        if (cuts.isEmpty()) {
            val whole = FLineExact.rejoin(every.map { drawing.allPieces[it].bez })
            return listOf(if (width == 0.0) asLine(whole, strand.closed) else if (strand.closed) ring(whole) else band(whole, whole, whole, null, null))
        }
        val stopAt = visits.map { it.piece }.toHashSet()
        val out = ArrayList<FLine>()
        fun run(from: Stop?, to: Stop?) {
            val ids = ArrayList<Int>()
            var p = if (from == null) strand.first else drawing.pieceAfter(from.piece)
            while (true) { ids.add(p); if (p == (to?.piece ?: strand.last)) break; p = drawing.pieceAfter(p) }
            val curve = joined(ids.map { drawing.allPieces[it].bez })
            val startRoom = ROOM * ids.subList(0, ids.indexOfFirst { it in stopAt }.let { if (it < 0) ids.size else it + 1 }).sumOf { length(drawing.allPieces[it].bez) }
            val endRoom = ROOM * ids.subList(ids.subList(0, ids.size - 1).indexOfLast { it in stopAt } + 1, ids.size).sumOf { length(drawing.allPieces[it].bez) }
            val start = from?.let { Top(it, curve.first().tangent(0.0), startRoom) }
            val end = to?.let { Top(it, curve.last().tangent(1.0).let { t -> doubleArrayOf(-t[0], -t[1]) }, endRoom) }
            fun cut(c: List<XBez>): List<XBez> {
                val headless = if (start == null) c else start.cut(c)
                return if (end == null) headless else back(end.cut(back(headless)))
            }
            val middle = cut(curve)
            if (middle.isEmpty()) return
            if (width == 0.0) out.add(asLine(middle, false))
            else out.add(band(cut(side(curve, width / 2, false)), middle, cut(side(curve, -width / 2, false)), start, end))
        }
        if (!strand.closed) run(null, cuts.first())
        for ((a, b) in cuts.zipWithNext()) run(a, b)
        run(cuts.last(), if (strand.closed) cuts.first() else null)
        return out
    }

    /** neighbouring pieces of one segment put back together, without treating the run as a loop. */
    private fun joined(run: List<XBez>): List<XBez> {
        val out = ArrayList<XBez>()
        for (b in run) {
            val a = out.lastOrNull()
            if (a != null && a.origin != null && a.origin === b.origin && a.ot1 == b.ot0) { out.removeAt(out.size - 1); out.addAll(FLineExact.rejoin(listOf(a, b))) }
            else out.add(b)
        }
        return out
    }

    private fun back(run: List<XBez>): List<XBez> = run.asReversed().map { it.reversed() }

    private fun length(b: XBez): Double {
        if (b.straight) return hypot(b.x3 - b.x0, b.y3 - b.y0)
        return (1..16).sumOf { hypot(b.x(it / 16.0) - b.x((it - 1) / 16.0), b.y(it / 16.0) - b.y((it - 1) / 16.0)) }
    }

    /**
     * The line on top at the crossing [stop], seen from a run that leaves it towards [away] and goes under. The run may be cut at most
     * [room] along.
     */
    private inner class Top(stop: Stop, away: DoubleArray, val room: Double) {
        private val over = crossings[stop.crossing].through[upper[stop.crossing]].let {
            listOf(drawing.allPieces[it.piece].bez, drawing.allPieces[it.next].bez)
        }
        private val x = over[1].x0
        private val y = over[1].y0
        private val side = over[1].tangent(0.0).let { if (it[0] * away[1] - it[1] * away[0] >= 0) 1 else -1 }

        /** whether (px, py) is on the run's side of the top line and far enough from it. */
        private fun clear(px: Double, py: Double): Boolean {
            if (hypot(px - x, py - y) < reach) return false // the top line goes through the crossing
            var best = Double.MAX_VALUE; var ahead = false
            for (o in over) {
                val u = FLineExact.nearestT(o, px, py)
                val dx = px - o.x(u); val dy = py - o.y(u); val d = hypot(dx, dy)
                if (d < best) { best = d; ahead = o.tangent(u).let { it[0] * dy - it[1] * dx } * side >= 0 }
            }
            return ahead && best >= reach
        }

        /** [run] from the first point that is clear of the top line, or from [room] along if that comes first. */
        fun cut(run: List<XBez>): List<XBez> {
            var gone = 0.0
            for ((i, b) in run.withIndex()) {
                val steps = 24
                var px = b.x0; var py = b.y0
                for (k in 1..steps) {
                    val t = k.toDouble() / steps
                    val step = hypot(b.x(t) - px, b.y(t) - py)
                    val full = gone + step >= room
                    if (full || clear(b.x(t), b.y(t))) {
                        var lo = t - 1.0 / steps; var hi = if (full) lo + (room - gone) / step.coerceAtLeast(1e-300) / steps else t
                        if (clear(b.x(hi), b.y(hi))) repeat(14) { val m = (lo + hi) / 2; if (clear(b.x(m), b.y(m))) hi = m else lo = m }
                        return listOf(b.sub(hi, 1.0)) + run.drop(i + 1)
                    }
                    gone += step; px = b.x(t); py = b.y(t)
                }
            }
            return emptyList()
        }
    }

    /** the edge of the band round [curve], [d] to one side. */
    private fun side(curve: List<XBez>, d: Double, closed: Boolean): List<XBez> {
        val tolerance = width * 2e-3
        val o = FLineExact.offsetContour(curve, d, tolerance, FLineStrokeJoin.ROUND, 4.0, closed)
        return if (closed) o else FLineExact.removeInvertedLoops(o, curve, d, tolerance)
    }

    /** the closed outline between two edges, whose cut ends bow with the line they go under. */
    private fun band(left: List<XBez>, middle: List<XBez>, right: List<XBez>, start: Top?, end: Top?): FLine {
        val a = if (left === middle) side(middle, width / 2, false) else left
        val b = back(if (right === middle) side(middle, -width / 2, false) else right)
        if (a.isEmpty() || b.isEmpty()) return FLine()
        fun cap(from: XBez, to: XBez, x: Double, y: Double, bow: Boolean): XBez {
            if (!bow) return XBez.line(from.x3, from.y3, to.x0, to.y0)
            // the parabola through both corners and the cut end of the middle line
            val cx = 2 * x - (from.x3 + to.x0) / 2; val cy = 2 * y - (from.y3 + to.y0) / 2
            return XBez(doubleArrayOf(from.x3, from.y3, (from.x3 + 2 * cx) / 3, (from.y3 + 2 * cy) / 3, (to.x0 + 2 * cx) / 3, (to.y0 + 2 * cy) / 3, to.x0, to.y0), false)
        }
        return FLineExact.toFLine(listOf(a + cap(a.last(), b.first(), middle.last().x3, middle.last().y3, end != null) + b +
            cap(b.last(), a.first(), middle.first().x0, middle.first().y0, start != null)))
    }

    /** a closed line that is never cut: two outlines, the inner one wound the other way. */
    private fun ring(curve: List<XBez>): FLine {
        val edges = listOf(side(curve, width / 2, true), side(curve, -width / 2, true)).filter { it.isNotEmpty() }
        val outer = edges.maxByOrNull { abs(FLineExact.area(listOf(it))) }
        return FLineExact.toFLine(edges.map { if (it === outer) it else back(it) })
    }

    private fun asLine(run: List<XBez>, closed: Boolean): FLine {
        if (closed) return FLineExact.toFLine(listOf(run))
        val f = FLine().moveTo(run[0].x0, run[0].y0)
        for (b in run) if (b.straight) f.lineTo(b.x3, b.y3) else f.cubicTo(b.p[2], b.p[3], b.p[4], b.p[5], b.p[6], b.p[7])
        return f
    }

    private companion object {
        /** the most of the way to the next crossing that a cut may take. */
        const val ROOM = 0.45
    }
}
