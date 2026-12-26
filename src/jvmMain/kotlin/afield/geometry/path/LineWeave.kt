/**
 * Weaving a drawing: at every crossing one line goes over and the other is cut back to go under.
 *
 * ```kotlin
 * lines(knot.arrangement().weave(gap = 7.0).lines, w = 500.0, h = 500.0, fitToSize = true)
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

import afield.math.linalg.Vec2
import kotlin.math.hypot

/** A drawing with its crossings resolved into over and under, made by [LineArrangement.weave]. */
class LineWeave internal constructor(
    /**
     * The lines, broken where they go under. Each keeps the colour, thickness and other style of the line it came
     * from; [sources] says which that was.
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
 * Pass these lines over and under each other: at each crossing one is on top, and the rest are cut back until they are
 * [gap] away from it, measured from the middle of the top line. Over and under alternate along each line wherever that
 * is possible; [LineWeave.repeats] lists where it is not.
 *
 * Where three or more lines meet in one point, one goes over and all the others are cut. Lines that touch without crossing, that end
 * on another line, or that run along each other are left alone. A gap never takes more than half of the way to the next crossing.
 *
 * [mirrored] swaps over and under everywhere. [top] decides a crossing yourself: return the position in
 * [LineArrangement.Crossing.passes] of the line to put on top, or `null` to leave it to the alternation.
 */
@JvmOverloads
fun LineArrangement.weave(gap: Number, mirrored: Boolean = false, top: (LineArrangement.Crossing) -> Int? = { null }): LineWeave =
    Weaver(this, gap.toDouble().coerceAtLeast(0.0), mirrored, top).weave()

private class Weaver(val drawing: LineArrangement, val gap: Double, val mirrored: Boolean, val choose: (LineArrangement.Crossing) -> Int?) {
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
                run.properties.putAll(style.filterKeys { it != "key" && it != "caption" })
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
        if (cuts.isEmpty()) return listOf(asLine(FLineExact.rejoin(every.map { drawing.allPieces[it].bez }), strand.closed))
        val out = ArrayList<FLine>()
        fun run(from: Stop?, to: Stop?) {
            val ids = ArrayList<Int>()
            var p = if (from == null) strand.first else drawing.pieceAfter(from.piece)
            while (true) { ids.add(p); if (p == (to?.piece ?: strand.last)) break; p = drawing.pieceAfter(p) }
            val stopAt = visits.map { it.piece }.toHashSet()
            var curve = joined(ids.map { drawing.allPieces[it].bez })
            val room = 0.45
            val startRoom = room * ids.subList(0, ids.indexOfFirst { it in stopAt }.let { if (it < 0) ids.size else it + 1 }).sumOf { length(drawing.allPieces[it].bez) }
            val endRoom = room * ids.subList(ids.subList(0, ids.size - 1).indexOfLast { it in stopAt } + 1, ids.size).sumOf { length(drawing.allPieces[it].bez) }
            if (from != null) curve = trimmed(curve, overAt(from), startRoom)
            if (to != null) curve = trimmed(curve.asReversed().map { it.reversed() }, overAt(to), endRoom).asReversed().map { it.reversed() }
            if (curve.isNotEmpty()) out.add(asLine(curve, false))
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

    private fun overAt(s: Stop): List<XBez> = crossings[s.crossing].through[upper[s.crossing]].let {
        listOf(drawing.allPieces[it.piece].bez, drawing.allPieces[it.next].bez)
    }

    private fun length(b: XBez): Double {
        if (b.straight) return hypot(b.x3 - b.x0, b.y3 - b.y0)
        return (1..16).sumOf { hypot(b.x(it / 16.0) - b.x((it - 1) / 16.0), b.y(it / 16.0) - b.y((it - 1) / 16.0)) }
    }

    /** [run] from the first point that is [gap] away from every one of [over], or [room] along if that comes first. */
    private fun trimmed(run: List<XBez>, over: List<XBez>, room: Double): List<XBez> {
        fun clear(b: XBez, t: Double): Boolean {
            val x = b.x(t); val y = b.y(t)
            // the crossing itself is on the top line, and is the start of the run
            if (hypot(x - run[0].x0, y - run[0].y0) < gap) return false
            return over.all { o -> val u = FLineExact.nearestT(o, x, y); hypot(o.x(u) - x, o.y(u) - y) >= gap }
        }
        var gone = 0.0
        for ((i, b) in run.withIndex()) {
            val steps = 24
            var x = b.x0; var y = b.y0
            for (k in 1..steps) {
                val t = k.toDouble() / steps
                val step = hypot(b.x(t) - x, b.y(t) - y)
                val full = gone + step >= room
                if (full || clear(b, t)) {
                    var lo = t - 1.0 / steps; var hi = if (full) lo + (room - gone) / step.coerceAtLeast(1e-300) / steps else t
                    if (clear(b, hi)) repeat(14) { val m = (lo + hi) / 2; if (clear(b, m)) hi = m else lo = m }
                    return listOf(b.sub(hi, 1.0)) + run.drop(i + 1)
                }
                gone += step; x = b.x(t); y = b.y(t)
            }
        }
        return emptyList()
    }

    private fun asLine(run: List<XBez>, closed: Boolean): FLine {
        if (closed) return FLineExact.toFLine(listOf(run))
        val f = FLine().moveTo(run[0].x0, run[0].y0)
        for (b in run) if (b.straight) f.lineTo(b.x3, b.y3) else f.cubicTo(b.p[2], b.p[3], b.p[4], b.p[5], b.p[6], b.p[7])
        return f
    }
}
