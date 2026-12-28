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
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sqrt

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
 * on another line, or that run along each other are left alone.
 *
 * There is not always room for a band and its gap. Two bands that cross, and cross back with the other one on top, share out the space between
 * them: each gets narrower towards the crossing where it goes under, and the gap stays the same all the way. Where lines are closer still, the gap is
 * kept and the bands give way: one may shrink to a sliver, or be missing at a crossing where it should be on top. A band is only
 * allowed into the gap when nothing would be left of it otherwise. Without a width, a cut takes less than half of the way to the next crossing.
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

    /** the visit that each piece ends with, if any. */
    private val visitAt = HashMap<Int, Stop>()

    /** the visits along each strand, and the strand that each piece is of. */
    private var stops: List<List<Stop>> = emptyList()
    private val strandOf by lazy { HashMap<Int, Int>().also { for ((s, strand) in drawing.strands.withIndex()) for (p in strand.first..strand.last) it[p] = s } }

    fun isOver(s: Stop) = upper[s.crossing] == s.pass

    fun weave(): LineWeave {
        for ((c, x) in crossings.withIndex()) for ((i, t) in x.through.withIndex()) visitAt[t.piece] = Stop(t.piece, c, i)
        stops = drawing.strands.map { s -> (s.first..s.last).mapNotNull { visitAt[it] } }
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
            if (width == 0.0) return listOf(asLine(whole, strand.closed))
            return listOf(if (strand.closed) ring(whole) else outline(Edges(side(whole, width / 2, false), side(whole, -width / 2, false)), null, null))
        }
        val out = ArrayList<FLine>()
        fun run(from: Stop?, to: Stop?) {
            val ids = ArrayList<Int>()
            var p = if (from == null) strand.first else drawing.pieceAfter(from.piece)
            while (true) { ids.add(p); if (p == (to?.piece ?: strand.last)) break; p = drawing.pieceAfter(p) }
            val curve = joined(ids.map { drawing.allPieces[it].bez })
            // how far along the crossings are that the run goes over: the first and the last
            val along = DoubleArray(ids.size + 1)
            for ((k, id) in ids.withIndex()) along[k + 1] = along[k] + length(drawing.allPieces[id].bez)
            val length = along.last()
            val met = ids.indices.filter { it < ids.size - 1 && ids[it] in visitAt }
            val first = met.firstOrNull()?.let { Meeting(visitAt.getValue(ids[it]), along[it + 1]) }
            val last = met.lastOrNull()?.let { Meeting(visitAt.getValue(ids[it]), length - along[it + 1]) }
            val stops = met.mapTo(HashSet()) { crossings[visitAt.getValue(ids[it]).crossing].vertex }
            val own = ids.toHashSet()
            if (width == 0.0) {
                fun top(at: Stop, away: DoubleArray, next: Meeting?): Top = Top(at, away, 0.45 * (next?.along ?: length), stops, own)
                val headless = if (from == null) curve else top(from, curve.first().tangent(0.0), first).cut(curve)
                out.add(asLine(if (to == null) headless else back(top(to, backwards(curve), last).cut(back(headless))), false))
                return
            }
            val path = Path(curve); val pathBack = Path(back(curve))
            val lensAtStart = from?.let { lens(strand, visits, it, 1) }; val lensAtEnd = to?.let { lens(strand, visits, it, -1) }
            // Two bands that cross twice in a row share out the space between, all of it if they stay close. Otherwise a cut may take what it
            // needs, so long as it leaves something of the run.
            fun room(own: Meeting?, others: Meeting?, othersLens: Lens?, free: Boolean): Double {
                val most = if (othersLens != null && othersLens.steps == 1) maxOf(0.95 * (length - others!!.along), if (othersLens.isWide) 0.45 * length else 0.0) else if (free) 0.9 * length else 0.45 * length
                // a line that comes straight back to the same crossing is on top there
                return if (own != null && own.returns) minOf(most, 0.45 * own.along) else most
            }
            val edges = Edges(side(curve, width / 2, false), side(curve, -width / 2, false))
            val startTop = from?.let {
                val m = first?.copy(returns = first.stop.crossing == it.crossing)
                Top(it, curve.first().tangent(0.0), room(m, last, lensAtEnd, to == null), stops, own, lensAtStart, earlier(strand, visits, it, 1), share(it, 1, lensAtStart))
            }
            val endTop = to?.let {
                val m = last?.copy(returns = last.stop.crossing == it.crossing)
                Top(it, backwards(curve), room(m, first, lensAtStart, from == null), stops, own, lensAtEnd, earlier(strand, visits, it, -1), share(it, -1, lensAtEnd))
            }
            fun start(strict: Boolean) = startTop?.end(path, edges, to == null, strict)
            fun end(strict: Boolean) = endTop?.end(pathBack, edges.turned(), from == null, strict)
            var start = start(false); var end = end(false)
            // what the run gives up where it is on top, to a line underneath that has no room to be on top of another
            val given = met.flatMap { givesUp(visitAt.getValue(ids[it])) } + beyond(strand, visits, from, -1) + beyond(strand, visits, to, 1)
            // where the two cuts run into each other, what is left is found from both at once
            val meet = start != null && end != null && (start.left == null || start.right == null || end.left == null || end.right == null || start.leftAt + end.rightAt > length || start.rightAt + end.leftAt > length)
            if (meet || startTop?.broken == true || endTop?.broken == true || given.isNotEmpty()) {
                val left = left(path, pathBack, edges, startTop, endTop, given)
                if (left != null) { out.add(left); return }
                // nothing is: then the middle shows, too close to its neighbours
                start = start(true); end = end(true)
            }
            out.add(outline(edges, start, end))
        }
        if (!strand.closed) run(null, cuts.first())
        for ((a, b) in cuts.zipWithNext()) run(a, b)
        run(cuts.last(), if (strand.closed) cuts.first() else null)
        return out
    }

    /**
     * The places where a line went under another shortly before [stop], going against [way] along it, and may still be under it there: shallow crossings
     * reach a long way. Each comes with the direction it leaves in.
     */
    private fun earlier(strand: LineArrangement.Strand, visits: List<Stop>, stop: Stop, way: Int): List<Earlier> {
        val out = ArrayList<Earlier>()
        val here = visits.indexOf(stop); val at = crossings[stop.crossing].point
        for (k in 1..minOf(6, visits.size - 1)) {
            val i = here - way * k
            if (!strand.closed && i !in visits.indices) break
            val s = visits[i.mod(visits.size)]
            if (isOver(s) || s.crossing == stop.crossing) continue
            val piece = if (way > 0) drawing.pieceAfter(s.piece) else s.piece
            val leaves = drawing.allPieces[piece].bez.let { if (way > 0) it.tangent(0.0) else it.tangent(1.0).let { t -> doubleArrayOf(-t[0], -t[1]) } }
            val top = crossings[s.crossing].through[upper[s.crossing]]
            val across = drawing.allPieces[top.next].bez.tangent(0.0)
            val shared = lens(strand, visits, s, way); val share = share(s, way, shared)
            // a steep crossing is soon over
            if (share == null && abs(across[0] * leaves[1] - across[1] * leaves[0]) > 0.6) continue
            // as if both were straight: how far from the other line the band is by now
            val c = crossings[s.crossing].point
            if (abs(across[0] * (at.y - c.y) - across[1] * (at.x - c.x)) > 2 * (width / 2 + reach) || hypot((at.x - c.x).toDouble(), (at.y - c.y).toDouble()) > 12 * (width / 2 + reach)) continue
            if (shared != null && shared.steps <= k) continue
            out.add(Earlier(s, leaves, shared, share))
        }
        return out
    }

    private val shareAt = HashMap<Int, Share?>()

    /**
     * How a line that goes under at [under] and the one on top of it there divide what lies between, going [way] along the first, when that goes over
     * something else so soon that a cut would take its place there. Null when there is room enough, or a [lens] already divides it.
     */
    private fun share(under: Stop, way: Int, lens: Lens?): Share? = if (lens != null || width == 0.0) null else shareAt.getOrPut(under.piece * 2 + (way + 1) / 2) {
        val x = crossings[under.crossing]; val full = width / 2 + reach
        val over = x.through[upper[under.crossing]]
        val ups = walk(over.next, 1, x.vertex, 12 * full); val downs = walk(over.piece, -1, x.vertex, 12 * full)
        val lows = walk(if (way > 0) drawing.pieceAfter(under.piece) else under.piece, way, x.vertex, 12 * full)
        val upperWall = Wall(back(downs.first) + ups.first, 1).also { it.eitherSide = true }; val lowerWall = Wall(lows.first, 1).also { it.eitherSide = true }
        fun near(at: List<Stop>, wall: Wall) = at.filter { isOver(it) }.mapNotNull { s ->
            val p = crossings[s.crossing].point; val u = ((reach - wall.distance(p.x.toDouble(), p.y.toDouble())) / (reach / 2)).coerceIn(0.0, 1.0)
            if (u == 0.0 || hypot((p.x - x.point.x).toDouble(), (p.y - x.point.y).toDouble()) > 2.0 * full) null else doubleArrayOf(p.x.toDouble(), p.y.toDouble(), u * u * (3 - 2 * u))
        }
        val lower = near(lows.second, upperWall)
        if (lower.isEmpty()) return@getOrPut null
        val c = doubleArrayOf(x.point.x.toDouble(), x.point.y.toDouble(), 1.0)
        Share(upperWall, lowerWall, lower, near(ups.second + downs.second, lowerWall) + listOf(c), lower.maxOf { hypot(it[0] - c[0], it[1] - c[1]) } + 6 * full)
    }

    /** a line from piece [first] on, for about [most], and the crossings it comes to. It stops where it comes back to [vertex]. */
    private fun walk(first: Int, way: Int, vertex: Int, most: Double): Pair<List<XBez>, List<Stop>> {
        val out = ArrayList<XBez>(); val met = ArrayList<Stop>()
        var p = first; var gone = 0.0
        while (p >= 0 && gone < most) {
            val piece = drawing.allPieces[p]
            out.add(if (way > 0) piece.bez else piece.bez.reversed()); gone += length(piece.bez)
            if ((if (way > 0) piece.v1 else piece.v0) == vertex) break
            val before = if (way > 0) p else drawing.pieceBefore(p)
            if (gone < most) visitAt[before]?.let { met.add(it) }
            p = if (way > 0) drawing.pieceAfter(p) else before
        }
        return out to met
    }

    /** the shares that the line on top at [stop] has with those underneath. */
    private fun givesUp(stop: Stop): List<Share> = crossings[stop.crossing].through.withIndex().filter { it.index != stop.pass }.flatMap { (i, t) ->
        val under = visitAt.getValue(t.piece); listOfNotNull(share(under, 1, lensOf(under, 1)), share(under, -1, lensOf(under, -1)))
    }

    private fun lensOf(under: Stop, way: Int): Lens? = strandOf.getValue(under.piece).let { lens(drawing.strands[it], stops[it], under, way) }

    /** the same for the last few crossings that a run's line is on top at before the run starts at [end], or after it ends there. */
    private fun beyond(strand: LineArrangement.Strand, visits: List<Stop>, end: Stop?, way: Int): List<Share> {
        val here = visits.indexOf(end ?: return emptyList()); val at = crossings[end.crossing].point
        return (1..minOf(4, visits.size - 1)).mapNotNull { k -> visits.getOrNull(if (strand.closed) (here + way * k).mod(visits.size) else here + way * k) }
            .filter { isOver(it) && crossings[it.crossing].point.distance(at) < 4 * (width / 2 + reach) }.flatMap { givesUp(it) }
    }

    /**
     * How two bands divide a place that both would have. The one on top has it near the crossing of the two, and near others in [theirs] where it is on top. The one underneath has it
     * near those in [mine], where that one is on top of something else. In between it goes from one to the other, and the gap is the same all the way.
     */
    private inner class Share(val upperWall: Wall, val lowerWall: Wall, val mine: List<DoubleArray>, val theirs: List<DoubleArray>, val reaches: Double) {
        /** the lower band has no claim on what is further from its own crossings than this. */
        private fun fade(far: Double) = 1 - ((far / (width / 2 + reach) - 0.4) / (1.0 - 0.4)).coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

        /** how much of the place is the lower band's. */
        private fun part(x: Double, y: Double): Double {
            fun pull(from: List<DoubleArray>) = from.sumOf { p -> p[2] / ((x - p[0]).pow(2) + (y - p[1]).pow(2) + width * width * 1e-4).pow(1.0) }
            val a = pull(mine.map { p -> doubleArrayOf(p[0], p[1], p[2] * fade(hypot(x - p[0], y - p[1]))) }); return if (a == 0.0) 0.0 else a / (a + pull(theirs))
        }

        /** how far inside what the lower band has a place is, [q] from the middle of that and [far] from that of the other. */
        fun lower(x: Double, y: Double, q: Double, far: Double = upperWall.distance(x, y)): Double = part(x, y).let { (1 - it) * (far - reach + (reach - width / 2) * 4 * it * (1 - it)) + it * (width / 2 - abs(q)) }

        /** the same for the upper one. */
        fun upper(x: Double, y: Double, q: Double): Double = part(x, y).let { (1 - it) * (width / 2 - abs(q)) + it * (lowerWall.distance(x, y) - reach + (reach - width / 2) * 4 * it * (1 - it)) }.let { if (abs(q) >= width * 0.499 && it > -width * 2e-3) maxOf(it, 0.0) else it }
    }

    /** the first crossing a run comes to from one of its ends, how far [along] it is, and whether it is the one the run started at. */
    private data class Meeting(val stop: Stop, val along: Double, val returns: Boolean = false)

    private fun backwards(curve: List<XBez>) = curve.last().tangent(1.0).let { doubleArrayOf(-it[0], -it[1]) }

    /** a crossing where a line goes under, just before another one: the direction it leaves in, and what the two share from there. */
    private class Earlier(val stop: Stop, val away: DoubleArray, val lens: Lens?, val share: Share?)

    private val lensAt = HashMap<Int, Lens?>()

    /**
     * What a line and the one on top of it at [under] share from there, going [way] along it, if the next time they meet it is this line that is on top. Other lines may
     * go through between. Null when they do not meet again soon, or this line goes under again.
     */
    private fun lens(strand: LineArrangement.Strand, visits: List<Stop>, under: Stop, way: Int): Lens? = lensAt.getOrPut(under.piece * 2 + (way + 1) / 2) {
        val here = visits.indexOf(under); val vertex = crossings[under.crossing].vertex
        val ahead = HashMap<Int, Int>() // the crossings to come, by how many visits away
        for (k in 1..8) {
            val i = here + way * k
            if (!strand.closed && i !in visits.indices) break
            val v = crossings[visits[i.mod(visits.size)].crossing].vertex
            if (v == vertex) break
            ahead.putIfAbsent(v, k)
        }
        if (ahead.isEmpty()) return@getOrPut null
        val mine = ArrayList<XBez>(); val lengths = ArrayList<Double>() // to each of those crossings
        var p = if (way > 0) drawing.pieceAfter(under.piece) else under.piece
        while (p >= 0 && lengths.size < ahead.values.max()) {
            val piece = drawing.allPieces[p]
            mine.add(if (way > 0) piece.bez else piece.bez.reversed())
            // the piece that arrives at a crossing going forwards is the one that leaves it going back
            if ((if (way > 0) p else drawing.pieceBefore(p)) in stopAt) lengths.add(mine.sumOf { length(it) })
            p = if (way > 0) drawing.pieceAfter(p) else drawing.pieceBefore(p)
        }
        fun meets(first: Int, backwards: Boolean): Lens? {
            val theirs = ArrayList<XBez>(); var q = first; var gone = 0.0
            while (q >= 0 && gone < 2.5 * lengths.last() + reach) {
                val piece = drawing.allPieces[q]
                theirs.add(if (backwards) piece.bez.reversed() else piece.bez); gone += length(piece.bez)
                val v = if (backwards) piece.v0 else piece.v1
                if (v == vertex) return null
                ahead[v]?.let { k ->
                    if (!isOver(visits[(here + way * k).mod(visits.size)]) || k > lengths.size || gone > 2.5 * lengths[k - 1] + reach) return null
                    var far = 0.0
                    val part = mine.takeWhile { (far < lengths[k - 1] * (1 - 1e-9)).also { _ -> far += length(it) } }
                    return Lens(Path(part), lengths[k - 1], theirs, k, backwards)
                }
                q = if (backwards) drawing.pieceBefore(q) else drawing.pieceAfter(q)
            }
            return null
        }
        val top = crossings[under.crossing].through[upper[under.crossing]]
        listOfNotNull(meets(top.next, false), meets(top.piece, true)).filter { it.steps == 1 || !it.isWide }.minByOrNull { it.far }
    }

    /** every piece that arrives at a crossing. */
    private val stopAt by lazy { HashSet<Int>().also { for (x in crossings) for (t in x.through) it.add(t.piece) } }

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

    /** the two edges of a band, both running the way its line does. */
    private class Edges(val left: List<XBez>, val right: List<XBez>)

    private fun Edges.turned() = Edges(back(right), back(left))

    /** the end of a band: where on its two edges it starts, and the [cap] from the left one to the right one. A null edge is all cut away. */
    private class End(val left: Spot?, val right: Spot?, val cap: List<XBez>, val leftAt: Double, val rightAt: Double)

    /** a place on a chain: segment [i], parameter [t]. */
    private class Spot(val i: Int, val t: Double)

    /** a curve by distance along it. */
    private inner class Path(val curve: List<XBez>) {
        private val n = 16
        private val gone = DoubleArray(curve.size * n + 1)
        init {
            for ((i, b) in curve.withIndex()) for (k in 1..n)
                gone[i * n + k] = gone[i * n + k - 1] + hypot(b.x(k / 16.0) - b.x((k - 1) / 16.0), b.y(k / 16.0) - b.y((k - 1) / 16.0))
        }
        val length get() = gone.last()

        /** x, y, the unit normal, on the side of the left edge, and [s] itself, for the place [s] along. */
        fun at(s: Double): DoubleArray {
            var lo = 0; var hi = gone.size - 1
            while (hi - lo > 1) { val m = (lo + hi) / 2; if (gone[m] <= s) lo = m else hi = m }
            val part = if (gone[hi] > gone[lo]) ((s - gone[lo]) / (gone[hi] - gone[lo])).coerceIn(0.0, 1.0) else 0.0
            val b = curve[lo / n]; val t = (lo % n + part) / n
            val way = b.tangent(t)
            return doubleArrayOf(b.x(t), b.y(t), way[1], -way[0], s)
        }
    }

    /**
     * The space between two bands that cross, and cross back [length] along with the other one on top. They may lie closer there than there is room for, so
     * a line is drawn down it, and each band keeps to its own side: half the gap away. The line starts out beside the band that is on top here ([over])
     * and ends up beside the one that is on top there, going from one to the other mostly where they are furthest apart. The other
     * band finds the same line from its own end. The second crossing is [steps] crossings on, and [backwards] says that the line on top
     * reaches it going against its own direction.
     */
    private inner class Lens(path: Path, val length: Double, over: List<XBez>, val steps: Int, val backwards: Boolean) {
        /** how far apart the two lines get. */
        val far: Double
        private val quiet: Double
        private val shares: DoubleArray

        /** the line down the middle, drawn the way [over] runs. */
        val split: Wall

        init {
            val n = 48
            val other = Path(over)
            val mine = Array(n + 1) { path.at(length * it / n) }; val theirs = Array(n + 1) { other.at(other.length * it / n) }
            val a = Wall(theirs.asList().zipWithNext { p, q -> XBez.line(p[0], p[1], q[0], q[1]) }, 1); val b = Wall(mine.asList().zipWithNext { p, q -> XBez.line(p[0], p[1], q[0], q[1]) }, 1)
            val apart = DoubleArray(n + 1) { minOf(abs(a.distance(mine[it][0], mine[it][1])), abs(b.distance(theirs[it][0], theirs[it][1]))) }
            // which side of each line the other is on, by the area between them
            val side = (1..n).sumOf { k -> (theirs[k][0] - theirs[k - 1][0]) * (mine[k][1] - theirs[k][1]) - (theirs[k][1] - theirs[k - 1][1]) * (mine[k][0] - theirs[k][0]) }.let { if (it >= 0) 1 else -1 }
            far = apart.max()
            // the more room there is in the middle, the more of the change can wait until there
            val haste = 2 * (far / (width / 2 + reach)).coerceIn(1.0, 4.0).pow(2)
            val share = DoubleArray(n + 1)
            for (k in 1..n) share[k] = share[k - 1] + (apart[k - 1] / far.coerceAtLeast(1e-300)).pow(haste) + (apart[k] / far.coerceAtLeast(1e-300)).pow(haste)
            val all = share[n].coerceAtLeast(1e-300)
            for (k in 1..n) share[k] /= all
            shares = share
            quiet = length * ((1..n).firstOrNull { share[it] > 0.02 }?.let { it - 1 } ?: n) / n
            // normals point to the right of [side]
            val off = (reach + width / 2) / 2 * side
            val points = List(n + 1) { k ->
                val a = theirs[k]; val b = mine[k]
                doubleArrayOf((a[0] - a[2] * off) * (1 - share[k]) + (b[0] + b[2] * off) * share[k], (a[1] - a[3] * off) * (1 - share[k]) + (b[1] + b[3] * off) * share[k])
            }
            // and straight on a little at both ends
            fun on(at: DoubleArray, from: DoubleArray, sign: Int) = doubleArrayOf(at[0] - sign * from[3] * 2 * reach, at[1] + sign * from[2] * 2 * reach)
            val line = listOf(on(points[0], theirs[0], -1)) + points + listOf(on(points[n], mine[n], 1))
            split = Wall(line.zipWithNext { a, b -> XBez.line(a[0], a[1], b[0], b[1]) }, side)
        }

        /** how far (x, y) is inside what this band has. There is no telling beyond the second crossing. */
        fun room(x: Double, y: Double): Double = split.distance(x, y).let { if (split.nearest == split.curve.size - 1) 1e300 else it - (reach - width / 2) / 2 + width * 4e-3 }

        /** whether the bands get clear of each other between the two crossings. */
        val isWide get() = far > width / 2 + reach

        /** how far along the line down the middle has not left the band on top, near enough. */
        val unshared get() = quiet

        /** how far along all the space is the other band's, near enough. */
        val given get() = length * shares.indexOfFirst { it > 0.98 } / (shares.size - 1)
    }

    /** one line that a band has to keep clear of, as a run of points near enough together to stand for it. */
    private inner class Wall(val curve: List<XBez>, val side: Int) {
        private val x: DoubleArray
        private val y: DoubleArray
        private val of: IntArray // which of [curve] each stretch is from
        private val boxes: DoubleArray

        init {
            val px = ArrayList<Double>(); val py = ArrayList<Double>(); val from = ArrayList<Int>()
            px.add(curve[0].x0); py.add(curve[0].y0)
            for ((i, b) in curve.withIndex()) {
                val bow = 6 * maxOf(hypot(b.p[0] - 2 * b.p[2] + b.p[4], b.p[1] - 2 * b.p[3] + b.p[5]), hypot(b.p[2] - 2 * b.p[4] + b.p[6], b.p[3] - 2 * b.p[5] + b.p[7]))
                val n = if (b.straight) 1 else ceil(sqrt(bow / (8 * reach * 1e-4))).toInt().coerceIn(1, 256)
                for (k in 1..n) { px.add(b.x(k.toDouble() / n)); py.add(b.y(k.toDouble() / n)); from.add(i) }
            }
            x = px.toDoubleArray(); y = py.toDoubleArray(); of = from.toIntArray()
            boxes = DoubleArray((of.size + GROUP - 1) / GROUP * 4)
            for (g in 0 until boxes.size / 4) {
                val r = g * GROUP..minOf(of.size, (g + 1) * GROUP)
                boxes[4 * g] = r.minOf { x[it] }; boxes[4 * g + 1] = r.minOf { y[it] }; boxes[4 * g + 2] = r.maxOf { x[it] }; boxes[4 * g + 3] = r.maxOf { y[it] }
            }
        }

        private var near = 0

        /** whether both sides of it are the right side. */
        var eitherSide = false

        /** which piece of [curve] the last answer of [distance] was nearest to. */
        val nearest get() = of[near]

        /** how far (px, py) is from the line, less than nothing on the wrong side of it. */
        fun distance(px: Double, py: Double): Double {
            var best = Double.MAX_VALUE; var u = 0.0
            for (g in 0 until boxes.size / 4) {
                val ox = maxOf(boxes[4 * g] - px, px - boxes[4 * g + 2], 0.0); val oy = maxOf(boxes[4 * g + 1] - py, py - boxes[4 * g + 3], 0.0)
                if (ox * ox + oy * oy >= best) continue
                for (i in g * GROUP until minOf(of.size, (g + 1) * GROUP)) {
                    val ex = x[i + 1] - x[i]; val ey = y[i + 1] - y[i]; val l = ex * ex + ey * ey
                    val v = if (l == 0.0) 0.0 else (((px - x[i]) * ex + (py - y[i]) * ey) / l).coerceIn(0.0, 1.0)
                    val dx = px - x[i] - v * ex; val dy = py - y[i] - v * ey; val d = dx * dx + dy * dy
                    if (d < best) { best = d; near = i; u = v }
                }
            }
            // past its ends a line has no sides
            if (eitherSide || near == 0 && u == 0.0 || near == of.size - 1 && u == 1.0) return sqrt(best)
            // at a point between two stretches, go by the way the line turns there
            var wx = x[near + 1] - x[near]; var wy = y[near + 1] - y[near]
            val other = if (u == 0.0) near - 1 else if (u == 1.0) near + 1 else -1
            if (other in of.indices) {
                val a = hypot(wx, wy).coerceAtLeast(1e-300); val b = hypot(x[other + 1] - x[other], y[other + 1] - y[other]).coerceAtLeast(1e-300)
                wx = wx / a + (x[other + 1] - x[other]) / b; wy = wy / a + (y[other + 1] - y[other]) / b
            }
            val beside = wx * (py - y[near] - u * (y[near + 1] - y[near])) - wy * (px - x[near] - u * (x[near + 1] - x[near]))
            return if (beside * side >= 0) sqrt(best) else -sqrt(best)
        }
    }

    /**
     * The line on top at the crossing [stop], seen from a run that leaves it towards [away] and goes under. A cut may take the run's first
     * [room], and by the end of that the run is whole again. With a [lens], the piece of the top line from here to where the run goes over it, the
     * two bands share the space between them instead.
     */
    private inner class Top(private val stop: Stop, away: DoubleArray, val room: Double, private val stops: Set<Int>, private val own: Set<Int>, private val lens: Lens? = null, earlier: List<Earlier> = emptyList(), private val share: Share? = null) {
        private val crossing = crossings[stop.crossing]
        /** whether the line on top is the run itself further on, so that there is no keeping clear of it all the way. */
        private var joins = false

        /** the line on top on the other side of the crossing from the lens. */
        private var outer: Wall? = null
        private val top = wall(crossing, upper[stop.crossing], away)

        /** the whole of the lens is in the run, so that the sharing is over by the time the run ends. */
        private val inside = lens != null && lens.steps == 1

        /**
         * What else the run has to clear: where more than two lines meet, the ones underneath that come first, and any line it went under just
         * before and has not got clear of yet.
         */
        private val rest: List<(Double, Double, Double) -> Double> = if (width == 0.0) emptyList() else
            (0 until stop.pass).filter { it != upper[stop.crossing] }.map { val w = wall(crossing, it, away); { x: Double, y: Double, _: Double -> w.distance(x, y) - reach } } +
                earlier.map { e ->
                    if (e.lens != null) { x: Double, y: Double, _: Double -> e.lens.room(x, y) }
                    else if (e.share != null) { x: Double, y: Double, q: Double -> e.share.lower(x, y, q) }
                    else wall(crossings[e.stop.crossing], upper[e.stop.crossing], e.away).also { it.eitherSide = true }.let { w -> { x: Double, y: Double, _: Double -> w.distance(x, y) - reach } }
                }.filter { it(crossing.point.x.toDouble(), crossing.point.y.toDouble(), 0.0) < width / 2 }

        /** a line through the crossing, either side of it, as far as a cut can reach. */
        private fun wall(crossing: LineArrangement.Crossing, pass: Int, away: DoubleArray): Wall {
            val through = crossing.through[pass]
            val way = drawing.allPieces[through.next].bez.tangent(0.0); val across = way[0] * away[1] - way[1] * away[0]
            // for a crossing that the run has already left behind, as far as the two bands can still be too close
            val most = if (crossing === this.crossing) reach + maxOf(room, lens?.length ?: 0.0)
            else hypot((crossing.point.x - this.crossing.point.x).toDouble(), (crossing.point.y - this.crossing.point.y).toDouble()) + 2 * (reach + width / 2) / abs(across).coerceAtLeast(0.05)
            fun walk(first: Int, backwards: Boolean): List<XBez> {
                val ids = ArrayList<Int>(); val ends = ArrayList<Double>() // each piece, and how far along its end is
                var p = first; var gone = 0.0; var loop = Double.MAX_VALUE
                while (p >= 0 && gone < 2 * most) {
                    if (p in own && ids.isNotEmpty()) { loop = gone; break } // round to the run itself
                    val piece = drawing.allPieces[p]
                    gone += length(piece.bez); ids.add(p); ends.add(gone)
                    val v = if (backwards) piece.v0 else piece.v1
                    if (v == crossing.vertex) { loop = gone; break }
                    if (v in stops) { if (lens == null || crossing !== this.crossing || lens.backwards != backwards) loop = gone; break } // the run goes over it there
                    p = if (backwards) drawing.pieceBefore(p) else drawing.pieceAfter(p)
                }
                // a line that comes back to this crossing, or to the run further on, arrives as the line underneath, so look no further than half way
                val far = minOf(most, loop / 2)
                val used = ids.take(ends.count { it < far } + 1)
                if (used.none { it in own }) return used.map { drawing.allPieces[it].bez }
                // the line on top turns into the run itself: only as far along that as the cut can reach
                if (crossing === this.crossing) joins = true else used.filter { it !in own }.takeIf { it.isNotEmpty() }?.let { u -> return u.map { drawing.allPieces[it].bez } }
                val bez = drawing.allPieces[used.last()].bez.let { if (backwards) it.reversed() else it }
                val before = ends.getOrElse(used.size - 2) { 0.0 }; val part = bez.sub(0.0, if (crossing === this.crossing) spot(listOf(bez), far - before).t.coerceIn(1e-6, 1.0) else 1e-6)
                return used.dropLast(1).map { drawing.allPieces[it].bez } + if (backwards) part.reversed() else part
            }
            val before = walk(through.piece, true).asReversed(); val after = walk(through.next, false)
            if (lens != null && crossing === this.crossing && pass == upper[stop.crossing]) outer = Wall(if (lens.backwards) after else before, 1).also { it.eitherSide = true }
            return Wall(before + after, if (across >= 0) 1 else -1)
        }

        /** how much further than it has to be (px, py) is from the line on top, and from the [others]. */
        private fun clear(px: Double, py: Double, q: Double): Double = minOf(share?.lower(px, py, q, top.distance(px, py)) ?: (top.distance(px, py) - reach), others(px, py, q))

        private fun others(px: Double, py: Double, q: Double): Double { var d = 1e300; for (r in rest) d = minOf(d, r(px, py, q)); return d }

        /** the same with the space shared, where it is. */
        private fun room(px: Double, py: Double, q: Double): Double = if (lens == null) clear(px, py, q) else minOf(maxOf(lens.room(px, py), abs(top.distance(px, py)) - reach), outer!!.distance(px, py) - reach, others(px, py, q))

        /** where along [run] it is first clear of the lines on top, looking no further than [most]; null when it is not by then. */
        private fun clears(run: List<XBez>, most: Double): Spot? {
            var gone = 0.0
            for ((i, b) in run.withIndex()) {
                val steps = 24
                var px = b.x0; var py = b.y0
                for (k in 1..steps) {
                    val t = k.toDouble() / steps
                    val x = b.x(t); val y = b.y(t)
                    gone += hypot(x - px, y - py); px = x; py = y
                    if (clear(x, y, width / 2) >= 0) {
                        var lo = t - 1.0 / steps; var hi = t
                        repeat(20) { val m = (lo + hi) / 2; if (clear(b.x(m), b.y(m), width / 2) >= 0) hi = m else lo = m }
                        return Spot(i, hi)
                    }
                    if (gone > most) return null
                }
            }
            return null
        }

        /** [run] from the first point that is clear of the top line, or from [room] along if that comes first. */
        fun cut(run: List<XBez>): List<XBez> {
            val at = clears(run, room) ?: spot(run, room)
            return listOf(run[at.i].sub(at.t, 1.0)) + run.drop(at.i + 1)
        }

        /** whether the band comes too near the line on top again after it has been clear of it, [s] along, and before it is on top itself. */
        private fun comesBack(path: Path, lens: Lens, s: Double): Boolean = (1..24).any { k ->
            val p = path.at(minOf(path.length, s + (lens.given - s) * k / 24))
            s < lens.given && (clear(p[0] + p[2] * width / 2, p[1] + p[3] * width / 2, width / 2) < -0.03 * reach || clear(p[0] - p[2] * width / 2, p[1] - p[3] * width / 2, width / 2) < -0.03 * reach)
        }

        private fun place(edge: List<XBez>, at: Spot): Double = (0 until at.i).sumOf { length(edge[it]) } + at.t * length(edge[at.i])

        private fun spot(run: List<XBez>, along: Double): Spot {
            var gone = 0.0
            for ((i, b) in run.withIndex()) for (k in 1..24) {
                val step = hypot(b.x(k / 24.0) - b.x((k - 1) / 24.0), b.y(k / 24.0) - b.y((k - 1) / 24.0))
                if (gone + step >= along) return Spot(i, (k - 1 + (along - gone) / step.coerceAtLeast(1e-300)) / 24)
                gone += step
            }
            return Spot(run.size - 1, 1.0)
        }

        /** the edge of the gap beside the top line, from (ax, ay) to (bx, by), or null when they are not both on it. */
        private fun along(ax: Double, ay: Double, bx: Double, by: Double): List<XBez>? {
            top.distance(ax, ay); val i = top.nearest
            top.distance(bx, by); val j = top.nearest
            val part = top.curve.subList(maxOf(0, minOf(i, j) - 1), minOf(top.curve.size, maxOf(i, j) + 2))
            val near = reach * 0.02
            // offsets are to the side of normal2D, which is the other way round from [side]
            val edge = FLineExact.offsetContour(part, -reach * top.side, reach * 2e-3, FLineStrokeJoin.ROUND, 4.0, false)
            fun find(x: Double, y: Double): Spot? {
                val at = nearest(edge, x, y)
                return if (hypot(edge[at.i].x(at.t) - x, edge[at.i].y(at.t) - y) <= near) at else null
            }
            val a = find(ax, ay) ?: return null
            val b = find(bx, by) ?: return null
            return cutOut(edge, a, b).also {
                it.first().p[0] = ax; it.first().p[1] = ay; it.last().p[6] = bx; it.last().p[7] = by
            }
        }

        /** Where the band round [path], which starts at this crossing, first shows. [free] says that it ends in the open. */
        fun end(path: Path, edges: Edges, free: Boolean, strict: Boolean): End {
            if (share != null && !strict) {
                shows = { at, x, y, q -> if (at[4] > share.reaches) 1e300 else room(x, y, q) }
                broken = true
                return End(spot(edges.left, 0.0), spot(edges.right, 0.0), emptyList(), 0.0, 0.0)
            }
            // as far as the space is not shared or short, the end is cut along the top line
            val clean = if (strict) minOf(room, 0.45 * path.length) else minOf(lens?.unshared ?: 1e300, if (inside) 1e300 else if (free) path.length else room)
            val l = clears(edges.left, clean); val r = clears(edges.right, clean)
            if (l != null && r != null && (lens == null || !comesBack(path, lens, maxOf(place(edges.left, l), place(edges.right, r))))) {
                val a = edges.left[l.i]; val b = edges.right[r.i]
                along(a.x(l.t), a.y(l.t), b.x(r.t), b.y(r.t))?.let { cap ->
                    if (cap.all { c -> doubleArrayOf(0.25, 0.5, 0.75).all { others(c.x(it), c.y(it), width / 2) >= -0.03 * reach } }) {
                        val leftAt = place(edges.left, l); val rightAt = place(edges.right, r)
                        shows = { at, x, y, q -> if (at[4] > 1.3 * maxOf(leftAt, rightAt) + width / 4) 1e300 else clear(x, y, q) }
                        return End(l, r, cap, leftAt, rightAt)
                    }
                }
            }
            if ((inside || free) && !strict) {
                val most = if (inside) lens!!.length else path.length
                shows = { at, x, y, q -> if (at[4] > most) 1e300 else room(x, y, q) }
                trace(path, edges, most, inside, shows)?.let { return it }
                // the cut leaves the band more than once
                broken = true
                return End(spot(edges.left, 0.0), spot(edges.right, 0.0), emptyList(), 0.0, 0.0)
            }
            shows = ::short
            strength = if (strict || joins) 1.0 else 0.0
            if (!leaves(path)) { // as little more of the band as makes a third of its width show
                var lo = 0.0; var hi = 1.0
                repeat(12) { strength = (lo + hi) / 2; if (leaves(path)) hi = strength else lo = strength }
                strength = hi
            }
            return trace(path, edges, room, strength == 1.0, ::short)
                ?: spot(edges.left, room).let { a -> spot(edges.right, room).let { b ->
                    val p = edges.left[a.i]; val q = edges.right[b.i]
                    End(a, b, listOf(XBez.line(p.x(a.t), p.y(a.t), q.x(b.t), q.y(b.t))), room, room)
                } }
        }

        /** how far inside what is left of the band a place is, by this end alone, once [end] has found it. */
        var shows: (at: DoubleArray, x: Double, y: Double, q: Double) -> Double = { _, _, _, _ -> 1e300 }
            private set

        /** whether [end] found no single cut. */
        var broken = false
            private set

        /** how much of the cut is called off by [room] along. */
        private var strength = 1.0

        /** whether a third of the band is showing most of the way to [room]. */
        private fun leaves(path: Path): Boolean {
            val at = path.at(room * 0.7)
            return (0..12).count { k -> val q = width * (0.5 - k / 12.0); short(at, at[0] + at[2] * q, at[1] + at[3] * q, q) >= 0 } >= 5
        }

        private fun smooth(u: Double) = u.coerceIn(0.0, 1.0).let { it * it * (3 - 2 * it) }

        /**
         * How far inside what is left of the band (x, y) is, when there is not the room to cut all of it away. It is the plain cut to begin with, and further along less of one, by [strength].
         * [at] is the place on the line, [q] the distance from it towards the left edge.
         */
        private fun short(at: DoubleArray, x: Double, y: Double, q: Double): Double {
            val part = strength * smooth((at[4] / room - 0.3) / 0.4)
            if (part >= 1) return width / 2
            // how fast the distance to the top line grows towards the left edge
            val slope = if (part == 0.0) 0.0 else ((top.distance(at[0] + at[2] * width * 0.01, at[1] + at[3] * width * 0.01) - top.distance(at[0], at[1])) / (width * 0.01)).coerceIn(-1.0, 1.0)
            var cut = room(x, y, q)
            // which side of the top line this is only means something near it, and the run may go on far past that
            if (at[4] > room && cut < 0) cut += (minOf(abs(top.distance(x, y)) - reach, others(x, y, q)) - cut).coerceAtLeast(0.0) * smooth((at[4] - room) / (2 * width))
            return (1 - part) * cut + part * (width / 2 + slope * q)
        }

        /**
         * The end of a band where a plain cut will not do. [inside] says how far a point is inside what is left of the band, less than nothing where it is cut away. The end is where
         * that is nothing, followed over a grid along and across the band, on the side that the rest of the band is on.
         *
         * With [whole] all of the band is there again [most] along. Returns null when none of it is.
         */
        private fun trace(path: Path, edges: Edges, most: Double, whole: Boolean, inside: (at: DoubleArray, x: Double, y: Double, q: Double) -> Double): End? {
            val grid = Grid(path, most, 80, if (whole) 1.0 else null, inside)
            val points = ArrayList<DoubleArray>(); val columns = grid.columns
            var i: Int; val j: Int; val from: Int
            val leftWhole = grid.stays(columns, 0)
            if (leftWhole) {
                i = columns; while (i > 0 && grid.stays(i, 0)) i--
                points.add(grid.between(i, 0, i + 1, 0)); j = 0; from = 0
            } else {
                var row = 0; while (row <= ROWS && !grid.stays(columns, row)) row++
                if (row > ROWS) return null
                points.add(grid.between(columns, row - 1, columns, row)); i = columns - 1; j = row - 1; from = 1
            }
            val out = grid.follow(i, j, from, points)
            if (out == 0 || out == 3) return null
            val rightWhole = out == 2
            val l = if (leftWhole) nearest(edges.left, points.first()) else null
            val r = if (rightWhole) nearest(edges.right, points.last()) else null
            val at = points.first()[2] to points.last()[2]
            l?.let { points[0] = doubleArrayOf(edges.left[it.i].x(it.t), edges.left[it.i].y(it.t)) }
            r?.let { points[points.size - 1] = doubleArrayOf(edges.right[it.i].x(it.t), edges.right[it.i].y(it.t)) }
            return End(l, r, through(points), at.first, at.second)
        }
    }

    /**
     * A band as a grid of places along and across it, up to [most] along, for finding where it stops: [inside] says how far a place is inside what is left of the band, less
     * than nothing where it is cut away. None of the band is there at the start. At the end all of it is, or none, by the sign of [last], or [inside] says.
     */
    private inner class Grid(val path: Path, most: Double, limit: Int, last: Double?, val inside: (at: DoubleArray, x: Double, y: Double, q: Double) -> Double) {
        val columns = ceil(most / (width / 4)).toInt().coerceIn(16, limit)

        inner class Column(val s: Double) {
            val at = path.at(s)
            fun x(q: Double) = at[0] + at[2] * q
            fun y(q: Double) = at[1] + at[3] * q
            fun stays(q: Double): Double = inside(at, x(q), y(q), q)
        }

        private fun across(j: Double) = width / 2 - width * j / ROWS
        private val grid = Array(columns + 1) { Column(most * it / columns) }
        private val value = Array(columns + 1) { i ->
            val middle = if (i == 0) -1.0 else if (i == columns && last != null) last else grid[i].stays(0.0)
            // a place is no nearer to anything than the middle is, but for the way there
            if (i == 0 || i == columns && last != null || middle > width * 0.6) DoubleArray(ROWS + 1) { middle }
            else DoubleArray(ROWS + 1) { j -> if (2 * j == ROWS) middle else grid[i].stays(across(j.toDouble())) }
        }
        fun stays(i: Int, j: Int) = value[i][j] >= 0

        /** the place between two neighbours where the band stops: x, y, and how far along. */
        fun between(i: Int, j: Int, i2: Int, j2: Int): DoubleArray {
            var lo = 0.0; var hi = 1.0; var a = value[i][j]; var b = value[i2][j2]
            fun column(u: Double) = if (i == i2) grid[i] else Column(grid[i].s + (grid[i2].s - grid[i].s) * u)
            fun row(u: Double) = across(j + (j2 - j) * u)
            var u = 0.5
            repeat(10) { k ->
                u = if (k % 3 == 2) (lo + hi) / 2 else (lo + (hi - lo) * a / (a - b)).coerceIn(lo, hi)
                val v = column(u).stays(row(u))
                if ((v >= 0) == (a >= 0)) { lo = u; a = v } else { hi = u; b = v }
            }
            val c = column(u); val q = row(u)
            return doubleArrayOf(c.x(q), c.y(q), c.s)
        }

        /** where [follow] left the grid. */
        var column = 0
            private set

        /**
         * Follow the end of the band into the cell ([i0], [j0]) by its side [from0] and on until it leaves the grid, adding to [points]. Returns the side it left by: 0 the left edge
         * of the band, 1 the last column, 2 the right edge, 3 the first column.
         */
        fun follow(i0: Int, j0: Int, from0: Int, points: MutableList<DoubleArray>): Int {
            var i = i0; var j = j0; var from = from0
            for (guard in 0..4 * (columns + 1) * (ROWS + 1)) {
                val corner = booleanArrayOf(stays(i, j), stays(i + 1, j), stays(i + 1, j + 1), stays(i, j + 1)) // going round
                val open = (0..3).filter { it != from && corner[it] != corner[(it + 1) % 4] }
                val to = if (open.size == 1) open[0] else if (corner[from]) (from + 3) % 4 else (from + 1) % 4
                column = i
                when (to) {
                    0 -> { points.add(between(i, j, i + 1, j)); if (j-- == 0) return 0 }
                    1 -> { points.add(between(i + 1, j, i + 1, j + 1)); if (++i == columns) return 1 }
                    2 -> { points.add(between(i, j + 1, i + 1, j + 1)); if (++j == ROWS) return 2 }
                    else -> { points.add(between(i, j, i, j + 1)); if (i-- == 0) return 3 }
                }
                from = (to + 2) % 4
            }
            return 3
        }
    }

    /**
     * What is left of a run whose two ends are cut so far that they run into each other: the largest part that both of them leave. Null when there is nothing
     * that reaches an edge of the band.
     */
    private fun left(path: Path, pathBack: Path, edges: Edges, start: Top?, end: Top?, given: List<Share>): FLine? {
        val length = path.length
        val grid = Grid(path, length, 160, -1.0) { at, x, y, q -> minOf(start?.shows?.invoke(at, x, y, q) ?: 1e300, end?.shows?.invoke(pathBack.at(length - at[4]), x, y, -q) ?: 1e300, given.minOfOrNull { it.upper(x, y, q) } ?: 1e300) }
        // the places on the two edges where the band stops or starts, each with the one that the cut from there leads to
        class Turn(val row: Int, val column: Int, val at: DoubleArray) { var cut: List<DoubleArray> = emptyList(); var over: Turn? = null; var beside: Turn? = null }
        val turns = ArrayList<Turn>()
        for (row in 0..1) {
            var last: Turn? = null; val j = row * ROWS
            for (i in 0 until grid.columns) if (grid.stays(i, j) != grid.stays(i + 1, j)) {
                val t = Turn(row, i, grid.between(i, j, i + 1, j)); turns.add(t)
                if (last == null) last = t else { t.beside = last; last.beside = t; last = null }
            }
        }
        for (t in turns) if (t.over == null) {
            val points = arrayListOf(t.at)
            val out = grid.follow(t.column, t.row * (ROWS - 1), 2 * t.row, points)
            val other = turns.firstOrNull { it.row * 2 == out && it.column == grid.column } ?: return null
            points[points.size - 1] = other.at
            t.over = other; t.cut = points; other.over = t; other.cut = points.asReversed()
        }
        val spots = turns.associateWith { t -> nearest(if (t.row == 0) edges.left else edges.right, t.at) }
        for ((t, s) in spots) { val b = (if (t.row == 0) edges.left else edges.right)[s.i]; t.at[0] = b.x(s.t); t.at[1] = b.y(s.t) }
        val seen = HashSet<Turn>(); val parts = ArrayList<List<XBez>>()
        for (first in turns) if (first !in seen) {
            val part = ArrayList<XBez>(); var t = first
            do {
                seen.add(t); part.addAll(through(t.cut))
                val o = t.over!!; seen.add(o)
                val next = o.beside!!
                part.addAll(cutOut(if (o.row == 0) edges.left else edges.right, spots.getValue(o), spots.getValue(next)))
                t = next
            } while (t !== first && t !in seen)
            parts.add(part)
        }
        return parts.maxByOrNull { abs(FLineExact.area(listOf(it))) }?.takeIf { abs(FLineExact.area(listOf(it))) > width * width / 50 }?.let { FLineExact.toFLine(listOf(it)) }
    }

    /** the place on an edge nearest to (x, y, distance along the run), looking no further along the edge than that allows. */
    private fun nearest(edge: List<XBez>, p: DoubleArray): Spot {
        var gone = 0.0; val most = 1.6 * p[2] + 4 * width
        return nearest(edge.takeWhile { b -> (gone < most).also { gone += length(b) } }, p[0], p[1])
    }

    private fun nearest(chain: List<XBez>, x: Double, y: Double): Spot {
        var best = Double.MAX_VALUE; var at = Spot(0, 0.0)
        for ((i, b) in chain.withIndex()) {
            if (!b.boxHolds(x, y, best)) continue
            val u = FLineExact.nearestT(b, x, y); val d = hypot(b.x(u) - x, b.y(u) - y)
            if (d < best) { best = d; at = Spot(i, u) }
        }
        return at
    }

    /** a smooth curve through [points], leaving out any that are nearly on top of the last. */
    private fun through(points: List<DoubleArray>): List<XBez> {
        val p = ArrayList<DoubleArray>()
        for ((k, a) in points.withIndex()) {
            if (k == points.size - 1) { while (p.size > 1 && hypot(p.last()[0] - a[0], p.last()[1] - a[1]) < width / 16) p.removeAt(p.size - 1); p.add(a) }
            else if (p.isEmpty() || hypot(p.last()[0] - a[0], p.last()[1] - a[1]) >= width / 16) p.add(a)
        }
        fun apart(a: DoubleArray, b: DoubleArray) = hypot(a[0] - b[0], a[1] - b[1])
        if (p.size < 3) return listOf(XBez.line(p.first()[0], p.first()[1], p.last()[0], p.last()[1]))
        // the way through a point is that of the circle through it and its neighbours
        fun way(a: DoubleArray, b: DoubleArray, c: DoubleArray, at: Int): DoubleArray {
            val u = apart(a, b); val v = apart(b, c)
            val ux = (b[0] - a[0]) / u; val uy = (b[1] - a[1]) / u; val vx = (c[0] - b[0]) / v; val vy = (c[1] - b[1]) / v
            val mx = (ux * v + vx * u) / (u + v); val my = (uy * v + vy * u) / (u + v)
            return if (at == 1) doubleArrayOf(mx, my) else if (at == 0) doubleArrayOf(ux, uy) else doubleArrayOf(vx, vy)
        }
        val ways = p.indices.map { k -> val m = k.coerceIn(1, p.size - 2); way(p[m - 1], p[m], p[m + 1], k - m + 1) }
        return (0 until p.size - 1).map { k ->
            val a = p[k]; val b = p[k + 1]; val h = apart(a, b) / 3
            XBez(doubleArrayOf(a[0], a[1], a[0] + ways[k][0] * h, a[1] + ways[k][1] * h, b[0] - ways[k + 1][0] * h, b[1] - ways[k + 1][1] * h, b[0], b[1]), false)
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

    /** the part of [chain] from one place to another, which may lie either way along it. */
    private fun cutOut(chain: List<XBez>, a: Spot, b: Spot): List<XBez> {
        if (a.i > b.i || (a.i == b.i && a.t > b.t)) return back(cutOut(chain, b, a))
        if (a.i == b.i) return listOf(chain[a.i].sub(a.t, b.t))
        return listOf(chain[a.i].sub(a.t, 1.0)) + chain.subList(a.i + 1, b.i) + chain[b.i].sub(0.0, b.t)
    }

    /** the closed outline of a band: its two edges between its two ends. [end] was found going the other way. */
    private fun outline(edges: Edges, start: End?, end: End?): FLine {
        fun part(edge: List<XBez>, a: Spot?, b: Spot?): List<XBez> {
            val from = a ?: Spot(0, 0.0); val to = b?.let { Spot(edge.size - 1 - it.i, 1 - it.t) } ?: Spot(edge.size - 1, 1.0)
            if (from.i > to.i || (from.i == to.i && from.t >= to.t)) return emptyList()
            return cutOut(edge, from, to)
        }
        val left = if (start != null && start.left == null || end != null && end.right == null) emptyList() else part(edges.left, start?.left, end?.right)
        val right = if (start != null && start.right == null || end != null && end.left == null) emptyList() else part(edges.right, start?.right, end?.left)
        val parts = listOf(left, end?.cap?.let { back(it) }.orEmpty(), back(right), start?.cap?.let { back(it) }.orEmpty()).filter { it.isNotEmpty() }
        val out = ArrayList<XBez>()
        for ((k, p) in parts.withIndex()) {
            out.addAll(p)
            val b = parts[(k + 1) % parts.size].first(); val a = p.last()
            if (hypot(a.x3 - b.x0, a.y3 - b.y0) > 1e-9) out.add(XBez.line(a.x3, a.y3, b.x0, b.y0))
        }
        return FLineExact.toFLine(listOf(out))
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
        /** how many stretches of a [Wall] share a box. */
        const val GROUP = 8

        /** how many rows a [Grid] has across a band. */
        const val ROWS = 8
    }
}
