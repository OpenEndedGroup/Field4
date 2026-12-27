/**
 * The faces of a drawing: every region that a set of [FLine]s divides the plane into, with the curves kept.
 *
 * ```kotlin
 * val drawing = [circle, star, scribble].arrangement()
 * lines(drawing.faces.map { it.outline.apply { filled = true; color = palette[it.index % 5] } })
 * ```
 *
 * [arrangement] takes any lines, closed or open, crossing themselves or each other, and cuts them where they
 * meet with the cutter behind [booleanExact]. What comes back is a [LineArrangement]: its [LineArrangement.Face]s,
 * the [LineArrangement.Edge]s between them and the [LineArrangement.Crossing]s where lines pass through each
 * other. A face's outline is made of pieces of the original segments, so a cubic you drew is still a cubic. Each
 * edge says which line it is a piece of, and over which node parameters.
 *
 * From there: [LineArrangement.twoColouring] and [LineArrangement.colouring] colour faces so that neighbours
 * differ, [LineArrangement.region] joins the faces a rule picks into one outline, [LineArrangement.weave]
 * passes the lines over and under each other, and [FaceTracker] keeps track of faces while the drawing moves.
 *
 * Everything happens in the xy plane, and z is dropped. Sides are given as they look on Field's canvas, where y
 * points down: the left of an edge is where [FLineLocation.normal2D] points.
 *
 * Tests: `LineArrangementTest`, `LineWeaveTest`, `FaceTrackerTest`. Notes: `dev_docs/fline_exact_booleans.md`.
 */

package afield.geometry.path

import afield.app.diagnostics.logging.lprintln
import afield.math.linalg.Vec2
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** The faces, edges and crossings of these lines drawn over each other; see [LineArrangement]. */
fun Collection<FLine>.arrangement(): LineArrangement = LineArrangement(toList())

/** The faces, edges and crossings of this one line, where it crosses itself; see [LineArrangement]. */
fun FLine.arrangement(): LineArrangement = LineArrangement(listOf(this))

/**
 * A drawing taken apart into [faces], [edges] and [vertices], built by [arrangement].
 *
 * Lines that run along each other share one edge, which then has several [Edge.sources]. Lines that end in the
 * middle of nowhere bound nothing: such an edge has the same face on both sides, and is not part of its outline.
 */
class LineArrangement internal constructor(
    /** The lines, in the order they were given; every `line` number below is an index into this. */
    val lines: List<FLine>,
) {
    /** A stretch of an input line: number [line], from node parameter [from] to [to] (see [FLineLocation.t]). */
    data class Source(
        /** Index of the line in [LineArrangement.lines]. */
        val line: Int,
        /** Node parameter where the edge starts on that line. */
        val from: Float,
        /** Node parameter where it ends: less than [from] when the edge runs against the line. */
        val to: Float,
    )

    /** A place where edges end: where lines cross or touch, where one stops, or the start of an uncrossed loop. */
    inner class Vertex internal constructor(internal val id: Int) {
        /** Where it is. */
        val point: Vec2 get() = Vec2(vx[id].toFloat(), vy[id].toFloat())

        /** How many edge ends meet here: 1 where a line stops, 4 at an ordinary crossing. */
        val degree: Int get() = around[id].size
    }

    /** One line going through a [Crossing]: line number [line], at node parameter [at]. */
    data class Pass(
        /** Index of the line in [LineArrangement.lines]. */
        val line: Int,
        /** Node parameter of the crossing on that line. */
        val at: Float,
    )

    /** A point where lines, or parts of one line, go through each other rather than just touching. */
    class Crossing internal constructor(
        /** Where they cross. */
        val point: Vec2,
        /** The lines going through, two of them unless three or more meet at one point. A self-crossing lists its line twice. */
        val passes: List<Pass>,
        internal val vertex: Int,
        internal val through: List<Through>,
    )

    /** A piece of the drawing from one [Vertex] to the next, with nothing crossing it on the way. */
    inner class Edge internal constructor(
        /** Position in [LineArrangement.edges]. */
        val index: Int,
        internal val halves: IntArray,
        /**
         * The stretches of input lines this edge is. Usually one; two when an edge runs through the point where a
         * closed line starts and ends, and one or more per line where lines run along each other.
         */
        val sources: List<Source>,
        /** Where it starts. */
        val start: Vertex,
        /** Where it ends; the same as [start] for a loop. */
        val end: Vertex,
    ) {
        /** The face on the left going from [start] to [end], as seen on the canvas (y down). */
        val left: Face get() = faceOfHalf(halves[0] xor 1)

        /** The face on the right going from [start] to [end], as seen on the canvas (y down). */
        val right: Face get() = faceOfHalf(halves[0])

        /** Whether it separates two faces, rather than sticking out into one. */
        val divides: Boolean get() = left !== right

        /** The edge as a line, made of pieces of the original segments. */
        val path: FLine by lazy(LazyThreadSafetyMode.PUBLICATION) {
            val pieces = halves.map { curveOf(it) }
            FLine().also { f ->
                f.moveTo(pieces[0].x0, pieces[0].y0)
                for (b in pieces) if (b.straight) f.lineTo(b.x3, b.y3) else f.cubicTo(b.p[2], b.p[3], b.p[4], b.p[5], b.p[6], b.p[7])
            }
        }
    }

    /** A region of the plane that no line passes through. */
    inner class Face internal constructor(
        /** Position in [LineArrangement.faces]; -1 for [LineArrangement.outside]. */
        val index: Int,
        internal val cycles: IntArray,
        /** Its area, holes taken out. Infinite for the outside. */
        val area: Double,
    ) {
        /** How many edges you have to cross, at least, to get here from the outside. */
        var depth: Int = 0
            internal set

        /**
         * How many times each closed line goes round this face, one number per line of [LineArrangement.lines], with
         * [windingNumber2D]'s sign. An open line, or the open part of a line, goes round nothing: 0.
         */
        var winding: IntArray = IntArray(0)
            internal set

        /** Whether this is the unbounded face round the whole drawing. */
        val isOutside: Boolean get() = index < 0

        internal val halves: List<Int> get() = cycles.flatMap { cycleHalves(it) }

        /**
         * The face as a closed line: its outer boundary first, then its holes, wound the other way so that either
         * fill rule leaves them empty. Each segment is a piece of an original one. Lines that only stick out into
         * the face are left out. Every call returns the same [FLine], so style it freely.
         * Empty for the outside.
         */
        val outline: FLine by lazy(LazyThreadSafetyMode.PUBLICATION) {
            if (isOutside) FLine() else FLineExact.toFLine(trace(halves) { it === this })
        }

        /** The edges round it, holes included, and any that stick out into it. */
        val edges: List<Edge> by lazy(LazyThreadSafetyMode.PUBLICATION) { halves.map { this@LineArrangement.edges[edgeOfHalf[it]] }.distinct() }

        /** The faces it shares an edge with, not counting the outside and not counting faces it only touches at a point. */
        val neighbours: List<Face> by lazy(LazyThreadSafetyMode.PUBLICATION) {
            halves.map { faceOfHalf(it xor 1) }.filter { it !== this && !it.isOutside }.distinct()
        }

        /** Whether it shares an edge with the outside. */
        val isOnOutside: Boolean get() = halves.any { faceOfHalf(it xor 1).isOutside }

        /** Its centre of mass, exact on the curves. For a crescent or a ring this can lie outside the face; see [inside]. */
        val centroid: Vec2 by lazy(LazyThreadSafetyMode.PUBLICATION) {
            var mx = 0.0; var my = 0.0
            for (h in halves) {
                val b = pieces[h shr 1].bez; val sign = if (h and 1 == 0) 1 else -1
                for (k in GAUSS_X.indices) {
                    val x = b.x(GAUSS_X[k]) - originX; val y = b.y(GAUSS_X[k]) - originY
                    mx += sign * GAUSS_W[k] * x * x * b.dy(GAUSS_X[k]) / 2
                    my -= sign * GAUSS_W[k] * y * y * b.dx(GAUSS_X[k]) / 2
                }
            }
            if (isOutside || area <= 0.0) Vec2(0f, 0f) else Vec2((mx / area + originX).toFloat(), (my / area + originY).toFloat())
        }

        /** The point inside the face with the most room round it, near enough: somewhere to put a label. */
        val inside: Vec2 by lazy(LazyThreadSafetyMode.PUBLICATION) { insidePoint(this) }

        override fun toString(): String = if (isOutside) "Face(outside)" else "Face($index, area ${"%.4g".format(area)}, depth $depth)"
    }

    /** the way one strand goes through a vertex: the half-edges it arrives and leaves along, both pointing out of it. */
    internal class Through(val piece: Int, val next: Int, val back: Int, val out: Int, val line: Int, val at: Float)

    // ---------------- the pieces: one cubic each, cut at every meeting ----------------

    private val segs = ArrayList<XBez>()
    private val segLine = ArrayList<Int>()
    private val segNode = ArrayList<Int>()
    private val segPath = ArrayList<Int>()

    /** the first and last piece of each subpath, and whether it comes back to where it started. */
    internal class Strand(val line: Int, val first: Int, val last: Int, val closed: Boolean)

    internal val vx: List<Double>
    internal val vy: List<Double>
    internal val eps: Double

    /** every piece in drawing order, coincident ones included; `rep` and `flipped` point at the one kept of each. */
    internal val allPieces: List<FLineExact.Edge>
    internal val strands: List<Strand>
    internal val strandOf: IntArray
    private val rep: IntArray
    private val flipped: BooleanArray

    /** the distinct pieces; half-edge `2k` runs along piece `k`, half-edge `2k + 1` back again. */
    internal val pieces: List<FLineExact.Edge>
    private val usesOf: Array<IntArray>

    /** the half-edges leaving each vertex, counter-clockwise with y up. */
    internal val around: Array<IntArray>
    private val nextHalf: IntArray
    private val cycleOf: IntArray
    private val cycleStart: IntArray
    private val faceOfCycle: IntArray
    private val edgeOfHalf: IntArray
    private val originX: Double
    private val originY: Double

    /** Every bounded face. */
    val faces: List<Face>

    /** The unbounded face round everything. */
    val outside: Face

    /** Every edge. */
    val edges: List<Edge>

    /** Every point where an edge starts or ends. */
    val vertices: List<Vertex>

    /** How many separate pieces the drawing is in: groups of lines that do not touch each other. */
    val components: Int

    /**
     * Whether the pieces fitted together: Euler's formula holds for every connected part, and every closed line's
     * winding number comes out the same whichever way you walk to a face. False means that the drawing had
     * lines so nearly on top of each other that a crossing was lost to rounding, and some faces may be wrong.
     * That is also logged, at most once a second.
     */
    val isConsistent: Boolean

    init {
        var path = 0
        for ((l, line) in lines.withIndex()) {
            for (i in 1 until line.nodes.size) {
                if (line.nodes[i] is FLine.MoveTo) { path++; continue }
                val s = line.drawnSegmentEndingAt(i) ?: continue
                val b = XBez(doubleArrayOf(s.p0.x.toDouble(), s.p0.y.toDouble(), s.p1.x.toDouble(), s.p1.y.toDouble(),
                    s.p2.x.toDouble(), s.p2.y.toDouble(), s.p3.x.toDouble(), s.p3.y.toDouble()), s.straight)
                if (b.p.any { !it.isFinite() }) { path++; continue }
                if (max(b.maxX() - b.minX(), b.maxY() - b.minY()) > 1e-12) { segs.add(b); segLine.add(l); segNode.add(i); segPath.add(path) }
                if (line.nodes[i] is FLine.Close) path++
            }
            path++
        }
        originX = segs.firstOrNull()?.x0 ?: 0.0; originY = segs.firstOrNull()?.y0 ?: 0.0

        // Stored points are floats, so far from the origin the drawing itself is only this accurate.
        val reach = segs.maxOfOrNull { max(max(abs(it.minX()), abs(it.maxX())), max(abs(it.minY()), abs(it.maxY()))) } ?: 0.0
        val cut = if (segs.isEmpty()) FLineExact.Cut(emptyList(), emptyList(), emptyList(), 1e-9)
        else FLineExact.cutAll(segs, IntArray(segs.size) { it }, max(FLineExact.extentOf(segs), reach) * 2e-7)
        vx = cut.vx; vy = cut.vy; eps = cut.eps
        allPieces = cut.edges
        val n = allPieces.size

        strandOf = IntArray(n)
        strands = ArrayList<Strand>().also { out ->
            var i = 0
            while (i < n) {
                var j = i
                while (j + 1 < n && segPath[allPieces[j + 1].src] == segPath[allPieces[i].src]) j++
                for (k in i..j) strandOf[k] = out.size
                out.add(Strand(segLine[allPieces[i].src], i, j, allPieces[i].v0 == allPieces[j].v1))
                i = j + 1
            }
        }

        // pieces that trace the same curve become one
        rep = IntArray(n); flipped = BooleanArray(n)
        val kept = ArrayList<FLineExact.Edge>()
        val between = HashMap<Long, IntArray>()
        val uses = ArrayList<IntArray>()
        for (i in 0 until n) {
            val e = allPieces[i]
            val key = min(e.v0, e.v1).toLong() shl 32 or max(e.v0, e.v1).toLong()
            val twins = between[key]
            val twin = twins?.firstOrNull { sameTrace(kept[it].bez, e.bez) }
            if (twin == null) {
                rep[i] = kept.size
                between[key] = (twins ?: IntArray(0)) + kept.size
                kept.add(e); uses.add(intArrayOf(i))
            } else {
                rep[i] = twin; flipped[i] = runsBack(kept[twin], e); uses[twin] = uses[twin] + i
            }
        }
        pieces = kept; usesOf = uses.toTypedArray()

        around = aroundVertices()
        val halves = 2 * pieces.size
        nextHalf = IntArray(halves)
        for (list in around) for (i in list.indices) nextHalf[list[i] xor 1] = list[(i + list.size - 1) % list.size]

        // walk each side of every piece: one closed walk per boundary of a face
        cycleOf = IntArray(halves) { -1 }
        val starts = ArrayList<Int>(); val areas = ArrayList<Double>()
        for (h in 0 until halves) {
            if (cycleOf[h] >= 0) continue
            var c = h; var a = 0.0
            do { cycleOf[c] = starts.size; a += areaUnder(c); c = nextHalf[c] } while (c != h)
            starts.add(h); areas.add(a)
        }
        cycleStart = starts.toIntArray()

        // connected parts, and the one walk of each that goes round its outside
        val parent = IntArray(vx.size) { it }
        fun root(v: Int): Int { var r = v; while (parent[r] != r) { parent[r] = parent[parent[r]]; r = parent[r] }; return r }
        for (p in pieces) parent[root(p.v0)] = root(p.v1)
        val partOf = HashMap<Int, Int>()
        val partOfCycle = IntArray(starts.size) { c -> root(pieces[starts[c] shr 1].v0).let { partOf.getOrPut(it) { partOf.size } } }
        components = partOf.size
        val outer = IntArray(components) { -1 }
        for (c in starts.indices) partOfCycle[c].let { if (outer[it] < 0 || areas[c] < areas[outer[it]]) outer[it] = c }

        // Euler's formula, part by part
        val balance = IntArray(components)
        for (c in starts.indices) balance[partOfCycle[c]]++
        for (p in pieces) balance[partOf.getValue(root(p.v0))]--
        for (v in vx.indices) if (around[v].isNotEmpty()) balance[partOf.getValue(root(v))]++
        var consistent = balance.all { it == 2 }

        // Every other walk bounds a face. A part drawn inside a face of another is a hole in it.
        faceOfCycle = IntArray(starts.size) { -1 }
        val bounding = starts.indices.filter { outer[partOfCycle[it]] != it }
        for ((f, c) in bounding.withIndex()) faceOfCycle[c] = f
        val boxes = Array(bounding.size) { boxOf(bounding[it]) }
        val holes = Array(bounding.size) { ArrayList<Int>(0) }
        val outsideWalks = ArrayList<Int>()
        for (part in 0 until components) {
            val v = pieces[starts[outer[part]] shr 1].v0
            val holder = if (components == 1) -1 else holderOf(vx[v], vy[v], bounding, boxes, areas) { partOfCycle[it] != part }
            faceOfCycle[outer[part]] = holder
            if (holder < 0) outsideWalks.add(outer[part]) else holes[holder].add(outer[part])
        }
        faces = bounding.indices.map { f -> Face(f, intArrayOf(bounding[f]) + holes[f], areas[bounding[f]] + holes[f].sumOf { areas[it] }) }
        outside = Face(-1, outsideWalks.toIntArray(), Double.POSITIVE_INFINITY)

        // edges: runs of pieces with nothing but the same lines carrying on between them
        edgeOfHalf = IntArray(halves)
        val ends = HashMap<Int, Vertex>()
        val seen = BooleanArray(pieces.size)
        edges = ArrayList<Edge>().also { out ->
            for (k in pieces.indices) {
                if (seen[k]) continue
                var first = 2 * k
                while (true) { // back to where the run starts
                    val before = onwards(first xor 1) ?: break
                    first = before xor 1
                    if (first == 2 * k) break
                }
                val run = ArrayList<Int>(); var h = first
                while (true) {
                    run.add(h); seen[h shr 1] = true
                    h = onwards(h) ?: break
                    if (h == first) break
                }
                for (r in run) { edgeOfHalf[r] = out.size; edgeOfHalf[r xor 1] = out.size }
                out.add(Edge(out.size, run.toIntArray(), sourcesOf(run),
                    ends.getOrPut(origin(run.first())) { Vertex(origin(run.first())) }, ends.getOrPut(origin(run.last() xor 1)) { Vertex(origin(run.last() xor 1)) }))
            }
        }
        vertices = ends.values.sortedBy { it.id }
        consistent = walkInwards() && consistent
        isConsistent = consistent
        if (!consistent) warnInconsistent()
    }

    // ---------------- building ----------------

    private fun sameTrace(a: XBez, b: XBez): Boolean {
        if (a.straight && b.straight) return true // same two ends
        val near = eps * 50
        fun on(p: XBez, q: XBez) = listOf(0.25, 0.5, 0.75).all { t ->
            val x = p.x(t); val y = p.y(t)
            if (!q.boxHolds(x, y, near)) return@all false
            val u = FLineExact.nearestT(q, x, y)
            hypot(q.x(u) - x, q.y(u) - y) <= near
        }
        return on(a, b) && on(b, a)
    }

    private fun runsBack(a: FLineExact.Edge, b: FLineExact.Edge): Boolean {
        if (a.v0 != a.v1) return a.v0 != b.v0
        fun apart(t: Double) = hypot(a.bez.x(0.25) - b.bez.x(t), a.bez.y(0.25) - b.bez.y(t))
        return apart(0.75) < apart(0.25)
    }

    /** the input pieces that run along half-edge [h], either way. */
    internal fun usesOf(h: Int): IntArray = usesOf[h shr 1]

    internal fun origin(h: Int) = if (h and 1 == 0) pieces[h shr 1].v0 else pieces[h shr 1].v1

    /**
     * Pieces that leave a vertex in the same direction (circles that touch) cannot be put in order by their
     * tangents. Since no two pieces cross, the order in which they first leave a circle round the vertex is the
     * order at the vertex itself, for any circle they all get out of.
     */
    private fun aroundVertices(): Array<IntArray> {
        val count = IntArray(vx.size)
        for (p in pieces) { count[p.v0]++; count[p.v1]++ }
        val out = Array(vx.size) { IntArray(count[it]) }
        count.fill(0)
        for (h in 0 until 2 * pieces.size) { val v = origin(h); out[v][count[v]++] = h }
        val angle = DoubleArray(2 * pieces.size)
        for (v in out.indices) {
            val list = out[v]
            if (list.size < 3) continue // two are in order either way round
            val radius = 0.5 * list.minOf { reachOf(it) }
            for (h in list) angle[h] = exitAngle(h, radius)
            out[v] = list.sortedBy { angle[it] }.toIntArray()
        }
        return out
    }

    private fun away(h: Int, t: Double): Double {
        val b = pieces[h shr 1].bez; val v = origin(h); val s = if (h and 1 == 0) t else 1 - t
        return hypot(b.x(s) - vx[v], b.y(s) - vy[v])
    }

    private fun reachOf(h: Int): Double = if (pieces[h shr 1].bez.straight) away(h, 1.0) else (1..8).maxOf { away(h, it / 8.0) }

    private fun exitAngle(h: Int, radius: Double): Double {
        val b = pieces[h shr 1].bez; val v = origin(h)
        var t = 1.0
        if (!b.straight) {
            var hi = 1.0
            for (k in 1..32) if (away(h, k / 32.0) >= radius) { hi = k / 32.0; break }
            var lo = hi - 1.0 / 32
            repeat(40) { val m = (lo + hi) / 2; if (away(h, m) >= radius) hi = m else lo = m }
            t = hi
        }
        val s = if (h and 1 == 0) t else 1 - t
        return atan2(b.y(s) - vy[v], b.x(s) - vx[v])
    }

    /** the area between a half-edge and the origin, whose sum round a walk is the area inside it. */
    private fun areaUnder(h: Int): Double {
        val b = pieces[h shr 1].bez; val p = b.p
        val a = if (b.straight) 0.5 * ((p[0] - originX) * (p[7] - originY) - (p[6] - originX) * (p[1] - originY))
        else GAUSS_X.indices.sumOf { k ->
            val t = GAUSS_X[k]
            0.5 * GAUSS_W[k] * ((b.x(t) - originX) * b.dy(t) - (b.y(t) - originY) * b.dx(t))
        }
        return if (h and 1 == 0) a else -a
    }

    internal fun cycleHalves(cycle: Int): List<Int> {
        val out = ArrayList<Int>(); val start = cycleStart[cycle]; var h = start
        do { out.add(h); h = nextHalf[h] } while (h != start)
        return out
    }

    private fun boxOf(cycle: Int): DoubleArray {
        val box = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)
        for (h in cycleHalves(cycle)) {
            val b = pieces[h shr 1].bez
            box[0] = min(box[0], b.minX()); box[1] = min(box[1], b.minY()); box[2] = max(box[2], b.maxX()); box[3] = max(box[3], b.maxY())
        }
        return box
    }

    /** the smallest face whose outer walk goes round (x, y), or -1. */
    private fun holderOf(x: Double, y: Double, walks: List<Int>, boxes: Array<DoubleArray>, areas: List<Double>, allowed: (Int) -> Boolean): Int {
        var best = -1
        for (f in walks.indices) {
            val b = boxes[f]
            if (x < b[0] || x > b[2] || y < b[1] || y > b[3] || (best >= 0 && areas[walks[f]] >= areas[walks[best]]) || !allowed(walks[f])) continue
            if (goesRound(walks[f], x, y)) best = f
        }
        return best
    }

    private fun goesRound(cycle: Int, x: Double, y: Double): Boolean =
        cycleHalves(cycle).sumOf { h -> FLineExact.windingOf(pieces[h shr 1].bez, x, y).let { if (h and 1 == 0) it else -it } } != 0

    /** the piece after [piece] along its line, or -1 where the line stops. */
    internal fun pieceAfter(piece: Int): Int = strands[strandOf[piece]].let { if (piece < it.last) piece + 1 else if (it.closed) it.first else -1 }

    internal fun pieceBefore(piece: Int): Int = strands[strandOf[piece]].let { if (piece > it.first) piece - 1 else if (it.closed) it.last else -1 }

    /** the half-edge that runs the way [piece] was drawn. */
    internal fun halfAlong(piece: Int): Int = 2 * rep[piece] + if (flipped[piece]) 1 else 0

    /** the half-edge that carries on from the end of [h], or null at a real vertex. */
    private fun onwards(h: Int): Int? {
        val here = around[origin(h xor 1)]
        if (here.size != 2) return null
        val on = if (here[0] == h xor 1) here[1] else here[0]
        val uses = usesOf[h shr 1]
        if (uses.size != usesOf[on shr 1].size) return null
        for (u in uses) {
            val along = halfAlong(u) == h
            val next = if (along) pieceAfter(u) else pieceBefore(u)
            if (next < 0 || halfAlong(next) != (if (along) on else on xor 1)) return null
        }
        return on
    }

    /** node parameters where [piece] starts and ends on its line. */
    internal fun paramStart(piece: Int): Double = segNode[allPieces[piece].src] - 1 + allPieces[piece].bez.ot0
    internal fun paramEnd(piece: Int): Double = segNode[allPieces[piece].src] - 1 + allPieces[piece].bez.ot1

    private fun sourcesOf(run: List<Int>): List<Source> {
        val out = ArrayList<Source>()
        for (u in usesOf[run[0] shr 1]) {
            var piece = u
            val along = halfAlong(u) == run[0]
            var from = if (along) paramStart(piece) else paramEnd(piece)
            var to = if (along) paramEnd(piece) else paramStart(piece)
            for (k in 1 until run.size) {
                val next = if (along) pieceAfter(piece) else pieceBefore(piece)
                if ((next > piece) != along) { // through the point where the line starts and ends
                    out.add(Source(strands[strandOf[piece]].line, from.toFloat(), to.toFloat()))
                    from = if (along) paramStart(next) else paramEnd(next)
                }
                piece = next
                to = if (along) paramEnd(piece) else paramStart(piece)
            }
            out.add(Source(strands[strandOf[piece]].line, from.toFloat(), to.toFloat()))
        }
        return out
    }

    internal fun faceOfHalf(h: Int): Face = faceOfCycle[cycleOf[h]].let { if (it < 0) outside else faces[it] }

    /** set depths and windings by walking inwards from the outside; false when two ways in disagree. */
    private fun walkInwards(): Boolean {
        var agree = true
        val closedLines = BooleanArray(lines.size)
        for (s in strands) if (s.closed) closedLines[s.line] = true
        val anyClosed = closedLines.any { it }
        val none = IntArray(lines.size)
        val seen = BooleanArray(faces.size)
        outside.winding = none
        val queue = ArrayDeque<Face>(); queue.add(outside)
        while (queue.isNotEmpty()) {
            val f = queue.removeFirst()
            for (h in f.halves) {
                val g = faceOfHalf(h xor 1)
                if (g === f) continue
                // f is on the left of h with y up, so crossing to its right takes one off for each line along h
                val fresh = !g.isOutside && !seen[g.index]
                if (!anyClosed) { if (fresh) g.winding = none }
                else {
                    val w = f.winding.copyOf()
                    for (u in usesOf[h shr 1]) strands[strandOf[u]].let { if (it.closed) w[it.line] += if (halfAlong(u) == h) -1 else 1 }
                    if (fresh) g.winding = w else if (!g.winding.contentEquals(w)) agree = false
                }
                if (fresh) { seen[g.index] = true; g.depth = f.depth + 1; queue.add(g) }
            }
        }
        return agree && seen.all { it }
    }

    // ---------------- asking ----------------

    internal fun curveOf(h: Int): XBez = pieces[h shr 1].bez.let { if (h and 1 == 0) it else it.reversed() }

    private val faceBoxes by lazy(LazyThreadSafetyMode.PUBLICATION) { Array(faces.size) { boxOf(faces[it].cycles[0]) } }

    /** The face that [point] is in: [outside] when no bounded face holds it. */
    fun faceAt(point: Vec2): Face {
        val x = point.x.toDouble(); val y = point.y.toDouble()
        var best = outside
        for (f in faces) {
            val b = faceBoxes[f.index]
            if (x < b[0] || x > b[2] || y < b[1] || y > b[3]) continue
            // holes are taken out by the smaller faces in them, which are tested by the same rule
            if ((best.isOutside || f.area < best.area) && goesRound(f.cycles[0], x, y) && f.cycles.drop(1).none { goesRound(it, x, y) }) best = f
        }
        return best
    }

    /** the walk round every part of the plane that [keep] accepts, with it on the left (y up). */
    private fun trace(from: List<Int>, keep: (Face) -> Boolean): List<List<XBez>> {
        fun borders(h: Int) = keep(faceOfHalf(h)) && !keep(faceOfHalf(h xor 1))
        val done = HashSet<Int>()
        val loops = ArrayList<List<XBez>>()
        for (start in from) {
            if (start in done || !borders(start)) continue
            val loop = ArrayList<XBez>(); var h = start
            do {
                done.add(h); loop.add(curveOf(h))
                h = nextHalf[h]
                while (!borders(h)) h = nextHalf[h xor 1]
            } while (h != start)
            loops.add(FLineExact.rejoin(loop))
        }
        return loops
    }

    /**
     * The faces that [keep] picks, joined into one closed line: edges between two picked faces are gone, and
     * holes are wound the other way. This is a fill rule, or a boolean of any number of lines:
     *
     * ```kotlin
     * scribble.arrangement().region { it.winding[0] > 0 }                      // positive winding only
     * [a, b, c].arrangement().region { f -> f.winding.count { it != 0 } == 2 } // where exactly two overlap
     * ```
     */
    fun region(keep: (Face) -> Boolean): FLine {
        val kept = BooleanArray(faces.size) { keep(faces[it]) }
        return FLineExact.toFLine(trace((0 until 2 * pieces.size).toList()) { !it.isOutside && kept[it.index] })
    }

    /**
     * A colour, 0 or 1, for every face, so that faces sharing an edge always differ and those next to the outside
     * are 1. `null` when that is impossible. It always works for closed lines, however tangled, and fails
     * when some vertex has an odd number of edges, as where a line stops at another.
     */
    fun twoColouring(): IntArray? {
        val colour = IntArray(faces.size) { faces[it].depth and 1 }
        return if (edges.all { !it.divides || (it.left.depth xor it.right.depth) and 1 == 1 }) colour else null
    }

    /**
     * A colour from 0 until [colours] for every face, so that faces sharing an edge always differ, with the colours
     * used about equally often. Four are always enough in principle, and five in practice too: should the search
     * for four fail on some face it gives that face the next number up.
     *
     * [keep] can name the colour a face should have if possible (or -1 for no preference): give it last frame's colours and
     * only faces that now clash are changed. [FaceTracker.colours] does this for a moving drawing.
     */
    @JvmOverloads
    fun colouring(colours: Int = 4, keep: (Face) -> Int = { -1 }): IntArray {
        require(colours >= 1) { "colouring needs at least one colour" }
        val next = Array(faces.size) { f -> faces[f].neighbours.let { n -> IntArray(n.size) { n[it].index } } }
        return colourMap(next, colours, IntArray(faces.size) { keep(faces[it]) }) { faces[it].area }
    }

    /** Every point where lines go through each other. A line that only touches another, or ends on it, does not cross it. */
    val crossings: List<Crossing> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        val passing = HashMap<Int, ArrayList<Through>>()
        for (p in allPieces.indices) {
            val q = pieceAfter(p)
            val v = allPieces[p].v1
            if (q < 0 || around[v].size < 4) continue
            passing.getOrPut(v) { ArrayList() }.add(Through(p, q, halfAlong(p) xor 1, halfAlong(q), strands[strandOf[p]].line, paramEnd(p).toFloat()))
        }
        passing.keys.sorted().mapNotNull { v ->
            val all = passing.getValue(v)
            val place = around[v].withIndex().associate { (i, h) -> h to i }
            fun across(a: Through, b: Through): Boolean {
                val a0 = place.getValue(a.back); val a1 = place.getValue(a.out); val b0 = place.getValue(b.back); val b1 = place.getValue(b.out)
                if (a0 == a1 || b0 == b1 || b0 == a0 || b0 == a1 || b1 == a0 || b1 == a1) return false
                return (b0 in min(a0, a1)..max(a0, a1)) != (b1 in min(a0, a1)..max(a0, a1))
            }
            val real = all.filter { a -> all.any { it !== a && across(a, it) } }
            if (real.isEmpty()) null
            else Crossing(Vec2(vx[v].toFloat(), vy[v].toFloat()), real.map { Pass(it.line, it.at) }, v, real)
        }
    }

    /** the roomiest of a few points across the face, moved to where there is most room round it. */
    private fun insidePoint(f: Face): Vec2 {
        if (f.isOutside) return Vec2(0f, 0f)
        val box = faceBoxes[f.index]
        val round = f.halves.filter { it and 1 == 0 || faceOfHalf(it xor 1) !== f }
        fun room(x: Double, y: Double, enough: Double = 0.0): Double {
            var d = Double.MAX_VALUE
            for (h in round) {
                val b = pieces[h shr 1].bez
                if (!b.boxHolds(x, y, d)) continue
                val u = FLineExact.nearestT(b, x, y); d = min(d, hypot(b.x(u) - x, b.y(u) - y))
                if (d <= enough) return d
            }
            return d
        }
        fun within(x: Double, y: Double) = goesRound(f.cycles[0], x, y) && f.cycles.drop(1).none { goesRound(it, x, y) }
        var bx = f.centroid.x.toDouble(); var by = f.centroid.y.toDouble()
        var best = if (within(bx, by)) room(bx, by) else -1.0
        for (k in 1..7) {
            val y = box[1] + (box[3] - box[1]) * (k / 8.0 + 0.0013)
            val hits = ArrayList<Pair<Double, Boolean>>()
            for (h in round) FLineExact.rowCrossings(pieces[h shr 1].bez, y) { hits.add(it to (faceOfHalf(h xor 1) !== f)) }
            hits.sortBy { it.first }
            var inside = false
            for (i in 0 until hits.size - 1) {
                if (hits[i].second) inside = !inside
                if (!inside || hits[i + 1].first - hits[i].first < 2 * best) continue
                val x = (hits[i].first + hits[i + 1].first) / 2
                room(x, y, best).let { if (it > best) { best = it; bx = x; by = y } }
            }
        }
        var step = max(box[2] - box[0], box[3] - box[1]) / 8
        while (step > best * 0.05 && best > 0) {
            var moved = false
            for (k in 0 until 8) {
                val x = bx + step * kotlin.math.cos(k * Math.PI / 4); val y = by + step * kotlin.math.sin(k * Math.PI / 4)
                val r = room(x, y, best)
                if (r > best && within(x, y)) { best = r; bx = x; by = y; moved = true; break }
            }
            if (!moved) step /= 2
        }
        return Vec2(bx.toFloat(), by.toFloat())
    }

    override fun toString(): String =
        "LineArrangement(${lines.size} lines: ${faces.size} faces, ${edges.size} edges, ${vertices.size} vertices, ${crossings.size} crossings${if (isConsistent) "" else ", INCONSISTENT"})"

    private fun warnInconsistent() {
        val now = System.nanoTime(); val last = lastWarning.get()
        if (last != 0L && now - last < 1_000_000_000L || !lastWarning.compareAndSet(last, now)) return
        lprintln("warning,fline", "Some faces of this drawing may be wrong: a crossing was lost to rounding. ${lines.size} lines, ${faces.size} faces, ${edges.size} edges (LineArrangement.isConsistent is false)")
    }

    private companion object {
        /** when a drawing that moves last said that it was inconsistent, so that it does not say so every frame. */
        val lastWarning = AtomicLong()

        /** five-point Gauss-Legendre on 0..1: exact to degree 9, enough for the centroid of a cubic outline. */
        val GAUSS_X: DoubleArray
        val GAUSS_W: DoubleArray

        init {
            val a = sqrt(5 - 2 * sqrt(10.0 / 7)) / 3; val b = sqrt(5 + 2 * sqrt(10.0 / 7)) / 3
            val wa = (322 + 13 * sqrt(70.0)) / 900; val wb = (322 - 13 * sqrt(70.0)) / 900
            GAUSS_X = doubleArrayOf((1 - b) / 2, (1 - a) / 2, 0.5, (1 + a) / 2, (1 + b) / 2)
            GAUSS_W = doubleArrayOf(wb / 2, wa / 2, 64.0 / 225, wa / 2, wb / 2)
        }
    }
}

/**
 * Colour the graph [next] with [colours] colours, starting from [start] (-1 for none), changing as little of it as
 * it can. A vertex with no colour free looks for a chain of two colours to swap (Kempe's argument), and failing that
 * takes one from its neighbours, which then look again.
 */
internal fun colourMap(next: Array<IntArray>, colours: Int, start: IntArray, size: (Int) -> Double): IntArray {
    val n = next.size
    val colour = IntArray(n) { start[it].let { c -> if (c in 0 until colours) c else -1 } }
    // of two clashing neighbours, the smaller gives way
    for (v in 0 until n) for (w in next[v]) if (colour[v] >= 0 && colour[v] == colour[w]) colour[if (size(v) < size(w)) v else w] = -1

    // least connected last: each then has few coloured neighbours when its turn comes
    val degree = IntArray(n) { next[it].size }
    val buckets = Array((degree.maxOrNull() ?: 0) + 1) { ArrayDeque<Int>() }
    for (v in 0 until n) buckets[degree[v]].add(v)
    val removed = BooleanArray(n); val order = ArrayList<Int>(n)
    var b = 0
    while (order.size < n) {
        b = 0
        while (buckets[b].isEmpty()) b++
        val v = buckets[b].removeFirst()
        if (removed[v] || degree[v] != b) continue
        removed[v] = true; order.add(v)
        for (w in next[v]) if (!removed[w]) { degree[w]--; buckets[degree[w]].add(w) }
    }

    val used = IntArray(colours)
    for (c in colour) if (c >= 0) used[c]++
    fun give(v: Int, c: Int) { if (colour[v] in 0 until colours) used[colour[v]]--; colour[v] = c; if (c in 0 until colours) used[c]++ }
    val random = java.util.Random(7)
    val waiting = ArrayDeque<Int>()
    for (v in order.asReversed()) if (colour[v] < 0) waiting.add(v)
    var budget = 40 * waiting.size + 400
    val mark = IntArray(n) { -1 }; var stamp = 0
    while (waiting.isNotEmpty()) {
        val v = waiting.removeFirst()
        if (colour[v] >= 0) continue
        val free = (0 until colours).filter { c -> next[v].none { colour[it] == c } }
        if (free.isNotEmpty()) { give(v, free.minBy { used[it] }); continue }
        var chain: List<Int>? = null; var pair = 0 to 0
        for (p in 0 until colours) for (q in 0 until colours) if (p != q) {
            // recolour p to q and back in every chain that touches v through p, unless one comes back to v through q
            stamp++
            val flood = ArrayList<Int>()
            for (w in next[v]) if (colour[w] == p && mark[w] != stamp) { mark[w] = stamp; flood.add(w) }
            var i = 0; var clear = true
            while (i < flood.size && clear && flood.size < (chain?.size ?: Int.MAX_VALUE)) {
                for (w in next[flood[i]]) if (mark[w] != stamp && (colour[w] == p || colour[w] == q)) { mark[w] = stamp; flood.add(w) }
                i++
            }
            clear = i == flood.size && flood.none { colour[it] == q && v in next[it] }
            if (clear && flood.size < (chain?.size ?: Int.MAX_VALUE)) { chain = flood; pair = p to q }
        }
        if (chain != null) {
            for (w in chain) give(w, if (colour[w] == pair.first) pair.second else pair.first)
            give(v, pair.first)
        } else if (budget-- > 0) {
            val c = if (random.nextInt(4) == 0) random.nextInt(colours) else (0 until colours).minBy { c -> next[v].count { colour[it] == c } }
            for (w in next[v]) if (colour[w] == c) { give(w, -1); waiting.add(w) }
            give(v, c)
        } else {
            var c = colours
            while (next[v].any { colour[it] == c }) c++
            colour[v] = c
        }
    }
    return colour
}
