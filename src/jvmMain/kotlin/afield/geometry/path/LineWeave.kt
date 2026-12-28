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
 * the line is arriving, not leaving, so it is the lower one. The rule does not mind which line comes first or where it
 * starts, so a drawing that moves keeps its overs and unders. A line that stops part way can break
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
        // Going by the shade of a face, not by which line comes first, keeps a weave the same way up while its drawing moves.
        val shade = drawing.twoColouring()
        fun leavesDarkOnItsRight(way: LineArrangement.Through) = shade == null || drawing.faceOfHalf(way.out).let { !it.isOutside && shade[it.index] == 1 }
        for (c in crossings.indices) if (!many[c] && upper[c] < 0) {
            upper[c] = if (leavesDarkOnItsRight(crossings[c].through[0]) != mirrored) 0 else 1
            queue.add(c); spread()
        }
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
                beside[c.toLong() shl 8 or p.toLong()].orEmpty().sumOf { s ->
                    val wants: Int = if (upper[s.crossing] < 0) 0 else if (isOver(s)) -1 else 1
                    wants
                }
            }
    }

    /** the parts of a strand between the places it goes under, each cut back at the ends. */
    private fun runs(strand: LineArrangement.Strand, visits: List<Stop>): List<FLine> {
        val cuts = visits.filter { !isOver(it) }
        val every = (strand.first..strand.last).toList()
        if (cuts.isEmpty()) {
            val whole = FLineExact.rejoin(every.map { drawing.allPieces[it].bez })
            return listOf(if (width == 0.0) asLine(whole, strand.closed) else if (strand.closed) ring(whole) else band(whole, side(whole, width / 2, false), side(whole, -width / 2, false), null, null))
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
            out.add(if (width == 0.0) asLine(cut(curve), false) else band(curve, cut(side(curve, width / 2, false)), cut(side(curve, -width / 2, false)), start, end))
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
        private val through = crossings[stop.crossing].through[upper[stop.crossing]]
        private val vertex = crossings[stop.crossing].vertex
        private val from = drawing.allPieces[through.next].bez
        private val x = from.x0
        private val y = from.y0

        /** the top line either side of the crossing, as far as a cut can reach: it may be made of many short segments. */
        private val over = walk(through.piece, true).asReversed() + walk(through.next, false)

        private fun walk(first: Int, backwards: Boolean): List<XBez> {
            val ids = ArrayList<Int>(); val ends = ArrayList<Double>() // each piece, and how far along its end is
            var p = first; var gone = 0.0; var loop = Double.MAX_VALUE
            while (p >= 0 && gone < 2 * (room + reach)) {
                val piece = drawing.allPieces[p]
                gone += length(piece.bez); ids.add(p); ends.add(gone)
                if ((if (backwards) piece.v0 else piece.v1) == vertex) { loop = gone; break }
                p = if (backwards) drawing.pieceBefore(p) else drawing.pieceAfter(p)
            }
            // a loop that comes back to this crossing arrives as the line underneath, so look no further than half way round it
            val far = minOf(room + reach, loop / 2)
            return ids.take(ends.count { it < far } + 1).map { drawing.allPieces[it].bez }
        }

        private val side = from.tangent(0.0).let { if (it[0] * away[1] - it[1] * away[0] >= 0) 1 else -1 }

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

        /** the edge of the gap beside the top line, from (ax, ay) to (bx, by), or null when they are not both on it. */
        fun along(ax: Double, ay: Double, bx: Double, by: Double): List<XBez>? {
            val near = reach * 0.02
            // offsets are to the side of normal2D, which is the other way round from [side]
            val edge = FLineExact.offsetContour(over, -reach * side, reach * 2e-3, FLineStrokeJoin.ROUND, 4.0, false)
            fun find(x: Double, y: Double): Pair<Int, Double>? {
                val i = edge.indices.minBy { val u = FLineExact.nearestT(edge[it], x, y); hypot(edge[it].x(u) - x, edge[it].y(u) - y) }
                val u = FLineExact.nearestT(edge[i], x, y)
                return if (hypot(edge[i].x(u) - x, edge[i].y(u) - y) <= near) i to u else null
            }
            val a = find(ax, ay) ?: return null
            val b = find(bx, by) ?: return null
            return cutOut(edge, a, b).also {
                it.first().p[0] = ax; it.first().p[1] = ay; it.last().p[6] = bx; it.last().p[7] = by
            }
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
            return listOf(point(run.last().x3, run.last().y3)) // the inner edge of a tight bend can be shorter than the cut
        }
    }

    private fun point(x: Double, y: Double) = XBez.line(x, y, x, y)

    /** the edge of the band round [curve], [d] to one side. */
    private fun side(curve: List<XBez>, d: Double, closed: Boolean): List<XBez> {
        val tolerance = width * 2e-3
        val o = FLineExact.offsetContour(curve, d, tolerance, FLineStrokeJoin.ROUND, 4.0, closed)
        if (closed) return o
        return FLineExact.removeInvertedLoops(o, curve, d, tolerance).ifEmpty {
            // a loop tighter than the band is wide: its inner edge shrinks to a point
            val x = (o.first().x0 + o.last().x3) / 2; val y = (o.first().y0 + o.last().y3) / 2
            listOf(point(x, y))
        }
    }

    /** the part of [curve] between its points nearest to (ax, ay) and (bx, by), looking no further than [reach] from its start. */
    private fun between(curve: List<XBez>, reach: Double, ax: Double, ay: Double, bx: Double, by: Double): List<XBez> {
        var gone = 0.0
        val near = curve.takeWhile { (gone < reach).also { _ -> gone += length(it) } }
        fun find(x: Double, y: Double) = near.indices.map { it to FLineExact.nearestT(near[it], x, y) }
            .minBy { (i, u) -> hypot(near[i].x(u) - x, near[i].y(u) - y) }
        return cutOut(near, find(ax, ay), find(bx, by))
    }

    /** the part of [chain] from one (segment, parameter) to another, which may lie either way along it. */
    private fun cutOut(chain: List<XBez>, a: Pair<Int, Double>, b: Pair<Int, Double>): List<XBez> {
        if (a.first > b.first || (a.first == b.first && a.second > b.second)) return back(cutOut(chain, b, a))
        if (a.first == b.first) return listOf(chain[a.first].sub(a.second, b.second))
        return listOf(chain[a.first].sub(a.second, 1.0)) + chain.subList(a.first + 1, b.first) + chain[b.first].sub(0.0, b.second)
    }

    /** the closed outline between two edges of [curve], whose cut ends follow the line they go under. */
    private fun band(curve: List<XBez>, left: List<XBez>, right: List<XBez>, start: Top?, end: Top?): FLine {
        fun cap(from: XBez, to: XBez, under: Top?, inwards: () -> List<XBez>): List<XBez> {
            if (under == null) return listOf(XBez.line(from.x3, from.y3, to.x0, to.y0))
            under.along(from.x3, from.y3, to.x0, to.y0)?.let { return it }
            // an edge ran out of room before it was clear of the gap: step across to the line itself and follow that
            val own = between(inwards(), under.room / ROOM, from.x3, from.y3, to.x0, to.y0)
            return listOf(XBez.line(from.x3, from.y3, own.first().x0, own.first().y0)) + own + XBez.line(own.last().x3, own.last().y3, to.x0, to.y0)
        }
        val b = back(right)
        return FLineExact.toFLine(listOf(left + cap(left.last(), b.first(), end) { back(curve) } + b + cap(b.last(), left.first(), start) { curve }))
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
