package afield.geometry.path

import afield.geometry.kinematics.Side
import afield.geometry.kinematics.linkage
import afield.geometry.path.LineArrangementTest.Companion.circle
import afield.geometry.path.LineArrangementTest.Companion.segment
import afield.geometry.path.LineArrangementTest.Companion.tangle
import afield.math.linalg.Vec2
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * What is wrong with the ends of a weave's bands, counted from their outlines alone.
 *
 * [steps] are corners that turn into the band by more than 25 degrees within an eighth of its width, or 60 within half of it: a clean end has none, as it
 * is two edges and one cut. Corners at a corner or a tight bend of a line itself do not count, nor where a line runs
 * back beside itself and the edges meet. [folds] are bands whose
 * outline crosses itself. [narrow] are crossings with less than nine tenths of the gap asked for between the bands of the lines
 * that cross there, as far from it as straight lines would need. Lines that only come close to each other do not count.
 * [lost] are stretches of a line with no other within a band and a gap of it, where its band is not at its full width all the same.
 * [hidden] are crossings where the line on top is not there at all.
 *
 * [bad] is all of these but [narrow]: where there is no room for the gap it is meant to close. [left] is how much of the gap is there at each of [narrow], 0 where the bands
 * overlap.
 */
internal class WeaveFaults(val crossings: Int, val steps: List<Vec2>, val folds: Int, val narrow: List<Vec2>, val hidden: Int, val lost: List<Vec2>,
                           val left: List<Double>) {
    val bad: Int get() = steps.size + folds + lost.size + hidden

    operator fun plus(o: WeaveFaults) = WeaveFaults(crossings + o.crossings, steps + o.steps, folds + o.folds, narrow + o.narrow, hidden + o.hidden, lost + o.lost, left + o.left)

    override fun toString() = "$bad bad of $crossings crossings: ${steps.size} steps, $folds folds, ${lost.size} lost, $hidden hidden; ${narrow.size} narrow gaps (${left.count { it < 0.5 }} by more than half)"

    /** One drawing of the fixed set. */
    class Case(val family: String, val name: String, val lines: List<FLine>, val gap: Double, val width: Double)

    private class Outline(val x: DoubleArray, val y: DoubleArray) {
        val minX = x.min(); val maxX = x.max(); val minY = y.min(); val maxY = y.max()
        val size get() = x.size

        fun holds(px: Double, py: Double): Boolean {
            var inside = false; var j = size - 1
            for (i in 0 until size) {
                if ((y[i] > py) != (y[j] > py) && px < (x[j] - x[i]) * (py - y[i]) / (y[j] - y[i]) + x[i]) inside = !inside
                j = i
            }
            return inside
        }

        fun distance(px: Double, py: Double): Double {
            var best = Double.MAX_VALUE; var j = size - 1
            for (i in 0 until size) {
                val ex = x[i] - x[j]; val ey = y[i] - y[j]; val l = ex * ex + ey * ey
                val u = if (l == 0.0) 0.0 else (((px - x[j]) * ex + (py - y[j]) * ey) / l).coerceIn(0.0, 1.0)
                best = min(best, hypot(x[j] + u * ex - px, y[j] + u * ey - py)); j = i
            }
            return best
        }
    }

    companion object {
        private fun outlines(band: FLine, step: Double): List<Outline> = band.exactOpenChains().map { (chain, _) ->
            val x = ArrayList<Double>(); val y = ArrayList<Double>()
            for (b in chain) {
                val length = hypot(b.p[2] - b.x0, b.p[3] - b.y0) + hypot(b.p[4] - b.p[2], b.p[5] - b.p[3]) + hypot(b.x3 - b.p[4], b.y3 - b.p[5])
                val n = (length / step).toInt().coerceIn(1, 400)
                for (k in 0 until n) { x.add(b.x(k.toDouble() / n)); y.add(b.y(k.toDouble() / n)) }
            }
            val last = chain.last()
            if (hypot(last.x3 - x[0], last.y3 - y[0]) > 1e-6) { x.add(last.x3); y.add(last.y3) }
            Outline(x.toDoubleArray(), y.toDoubleArray())
        }

        /** the points of [lines] where they have a corner, or bend tighter than [radius]. */
        private fun bends(lines: List<FLine>, radius: Double): List<Vec2> = lines.flatMap { l ->
            l.exactOpenChains().flatMap { (chain, closed) ->
                val out = ArrayList<Vec2>()
                for ((i, b) in chain.withIndex()) {
                    val a = if (i > 0) chain[i - 1] else if (closed) chain.last() else null
                    if (a != null) {
                        val s = a.tangent(1.0); val t = b.tangent(0.0)
                        if (abs(atan2(s[0] * t[1] - s[1] * t[0], s[0] * t[0] + s[1] * t[1])) > 0.1) out.add(Vec2(b.x0.toFloat(), b.y0.toFloat()))
                    }
                    if (!b.straight) for (k in 0 until 16) {
                        val s = b.tangent(k / 16.0); val t = b.tangent((k + 1) / 16.0)
                        val turn = abs(atan2(s[0] * t[1] - s[1] * t[0], s[0] * t[0] + s[1] * t[1]))
                        val length = hypot(b.x((k + 1) / 16.0) - b.x(k / 16.0), b.y((k + 1) / 16.0) - b.y(k / 16.0))
                        if (turn > length / radius) out.add(Vec2(b.x((k + 0.5) / 16).toFloat(), b.y((k + 0.5) / 16).toFloat()))
                    }
                }
                out
            }
        }

        fun of(drawing: LineArrangement, weave: LineWeave, gap: Double, width: Double): WeaveFaults {
            val fine = width / 40
            val shapes = weave.lines.map { outlines(it, fine) }
            val reach = gap + width / 2
            val bends = bends(drawing.lines, width + reach)

            val steps = ArrayList<Vec2>(); var folds = 0
            for ((band, shape) in shapes.withIndex()) for (o in shape) {
                if (shape.size == 1 && crossesItself(o)) folds++
                var area = 0.0
                for (i in 0 until o.size) { val j = (i + 1) % o.size; area += o.x[i] * o.y[j] - o.x[j] * o.y[i] }
                val inwards = if (area > 0) -1 else 1
                if (shape.size > 1) continue // a ring has no ends
                // the outline as evenly spaced points, so that a corner is a turn within a fixed length
                val x = ArrayList<Double>(); val y = ArrayList<Double>(); val every = width / 16
                var gone = 0.0
                for (i in 0 until o.size) {
                    val j = (i + 1) % o.size; val l = hypot(o.x[j] - o.x[i], o.y[j] - o.y[i])
                    while (gone < l) { x.add(o.x[i] + (o.x[j] - o.x[i]) * gone / l); y.add(o.y[i] + (o.y[j] - o.y[i]) * gone / l); gone += every }
                    gone -= l
                }
                val n = x.size
                val turn = DoubleArray(n) { i ->
                    val a = (i + n - 1) % n; val b = (i + 1) % n
                    val sx = x[i] - x[a]; val sy = y[i] - y[a]; val tx = x[b] - x[i]; val ty = y[b] - y[i]
                    atan2(sx * ty - sy * tx, sx * tx + sy * ty) * inwards
                }
                var i = 0
                while (i < n) {
                    if (max(turn[i], 0.0) + max(turn[(i + 1) % n], 0.0) > 25 * PI / 180 || (0 until 8).sumOf { max(turn[(i + it) % n], 0.0) } > 60 * PI / 180) {
                        val p = Vec2(x[i].toFloat(), y[i].toFloat())
                        if (bends.none { it.distance(p) < width + reach } && !betweenTwo(drawing.lines[weave.sources[band]], p, width / 2)) steps.add(p)
                        i += 8
                    } else i++
                }
            }

            // where each band is along its line, and where each crossing is on the lines that meet there
            class Along(val strand: Int, val from: Double, val to: Double, val length: Double)
            val lengths = drawing.allPieces.map { e -> (1..16).sumOf { hypot(e.bez.x(it / 16.0) - e.bez.x((it - 1) / 16.0), e.bez.y(it / 16.0) - e.bez.y((it - 1) / 16.0)) } }
            val met = HashMap<Int, Pair<Int, Int>>() // the piece that arrives at a crossing: which one, and which pass
            for ((c, x) in drawing.crossings.withIndex()) for ((i, t) in x.through.withIndex()) met[t.piece] = c to i
            val places = Array(drawing.crossings.size) { c -> arrayOfNulls<Pair<Int, Double>>(drawing.crossings[c].passes.size) }
            val bands = ArrayList<Along>()
            for ((s, strand) in drawing.strands.withIndex()) {
                var gone = 0.0; val cuts = ArrayList<Double>(); val whole = (strand.first..strand.last).sumOf { lengths[it] }
                for (p in strand.first..strand.last) {
                    gone += lengths[p]
                    val (c, i) = met[p] ?: continue
                    places[c][i] = s to gone
                    if (drawing.crossings[c].passes[i] != weave.crossings[c].top) cuts.add(gone)
                }
                if (cuts.isEmpty()) { bands.add(Along(s, 0.0, whole, whole)); continue }
                if (!strand.closed) bands.add(Along(s, 0.0, cuts.first(), Double.MAX_VALUE))
                for ((a, b) in cuts.zipWithNext()) bands.add(Along(s, a, b, if (strand.closed) whole else Double.MAX_VALUE))
                bands.add(if (strand.closed) Along(s, cuts.last(), cuts.first() + whole, whole) else Along(s, cuts.last(), whole, Double.MAX_VALUE))
            }
            check(bands.size == shapes.size) { "${bands.size} runs and ${shapes.size} bands" }
            // the least gap found at each crossing, as a part of the one asked for: 0 where bands overlap
            val least = DoubleArray(drawing.crossings.size) { c ->
                val x = drawing.crossings[c]; val px = x.point.x.toDouble(); val py = x.point.y.toDouble()
                // how far from the crossing two bands are nearer to each other than they should be, had the lines been straight
                val way = x.through.map { drawing.allPieces[it.next].bez.tangent(0.0) }
                var steep = 1.0
                for (a in way.indices) for (b in 0 until a) steep = min(steep, abs(way[a][0] * way[b][1] - way[a][1] * way[b][0]))
                val far = (width + gap) / max(steep, 0.02) * 1.1 + width
                fun near(i: Int) = places[c][i]!!.let { (s, at) -> bands.indices.filter { k -> bands[k].let { b -> b.strand == s && listOf(0.0, b.length, -b.length).any { at + it in b.from - far..b.to + far } } } }
                val sides = x.passes.indices.map { near(it) }
                var best = 1.0
                for (i in sides.indices) for (j in sides.indices) if (i != j) for (a in sides[i]) for (b in sides[j]) if (a != b) for (p in shapes[a]) for (q in shapes[b]) {
                    if (p.minX > q.maxX + gap || q.minX > p.maxX + gap || p.minY > q.maxY + gap || q.minY > p.maxY + gap) continue
                    for (k in 0 until p.size step 4) {
                        val u = p.x[k]; val v = p.y[k]
                        if (best == 0.0 || u < q.minX - gap || u > q.maxX + gap || v < q.minY - gap || v > q.maxY + gap || hypot(u - px, v - py) > far) continue
                        best = min(best, if (q.holds(u, v)) 0.0 else q.distance(u, v) / gap)
                    }
                }
                best
            }
            val hidden = weave.crossings.count { c ->
                shapes.indices.none { weave.sources[it] == c.top.line && shapes[it].count { o -> o.holds(c.point.x.toDouble(), c.point.y.toDouble()) } % 2 == 1 }
            }
            // places along every line, and whether the band is all there at each
            class Place(val strand: Int, val at: Double, val x: Double, val y: Double, val nx: Double, val ny: Double)
            val along = drawing.strands.indices.map { s ->
                var gone = 0.0; val strand = drawing.strands[s]
                (strand.first..strand.last).flatMap { p ->
                    val b = drawing.allPieces[p].bez; val n = max(1, (lengths[p] / (width / 3)).toInt()); val from = gone; gone += lengths[p]
                    (0 until n).map { k -> val u = (k + 0.5) / n; val t = b.tangent(u); Place(s, from + lengths[p] * u, b.x(u), b.y(u), -t[1], t[0]) }
                }
            }
            val lost = ArrayList<Vec2>()
            for ((s, line) in along.withIndex()) {
                val whole = (drawing.strands[s].first..drawing.strands[s].last).sumOf { lengths[it] }; val closed = drawing.strands[s].closed
                val own = shapes.indices.filter { weave.sources[it] == drawing.strands[s].line }
                var before = false
                for (p in line) {
                    val open = (closed || p.at in width / 4..whole - width / 4) && along.all { l -> l.all { q ->
                        val apart = abs(q.at - p.at).let { if (closed) min(it, whole - it) else it }
                        (q.strand == s && apart < 2 * (width + gap)) || hypot(q.x - p.x, q.y - p.y) > 1.1 * (width + gap)
                    } } && bends.none { hypot(it.x - p.x, it.y - p.y) < width + reach }
                    val gone = open && listOf(-0.4, 0.0, 0.4).any { q -> val x = p.x + p.nx * q * width; val y = p.y + p.ny * q * width; own.none { k -> shapes[k].count { it.holds(x, y) } % 2 == 1 } }
                    if (gone && !before) lost.add(Vec2(p.x.toFloat(), p.y.toFloat()))
                    before = gone
                }
            }
            val narrow = least.indices.filter { least[it] < 0.9 }
            return WeaveFaults(drawing.crossings.size, steps, folds, narrow.map { drawing.crossings[it].point }, hidden, lost, narrow.map { least[it] })
        }

        /** how many places on the lines, out of all looked at, no band covers. With no gap there should be none. */
        fun bare(drawing: LineArrangement, weave: LineWeave, width: Double): Pair<Int, Int> {
            val shapes = weave.lines.map { outlines(it, width / 40) }
            var bare = 0; var all = 0
            for (e in drawing.allPieces) for (k in 0..24) for (q in doubleArrayOf(-0.4, -0.2, 0.0, 0.2, 0.4)) {
                val b = e.bez; val t = b.tangent(k / 24.0); val x = b.x(k / 24.0) - t[1] * q * width; val y = b.y(k / 24.0) + t[0] * q * width
                all++
                if (shapes.none { s -> s.count { it.minX <= x && x <= it.maxX && it.holds(x, y) } % 2 == 1 }) bare++
            }
            return bare to all
        }

        /** whether [p] is on both edges of the band round [line], where the line runs back beside itself and the two edges meet. */
        private fun betweenTwo(line: FLine, p: Vec2, half: Double): Boolean {
            val d = line.exactOpenChains().flatMap { (chain, _) -> chain.flatMap { b -> (0 until 256).map { hypot(b.x(it / 256.0) - p.x, b.y(it / 256.0) - p.y) } } }
            var near = 0
            for (i in d.indices) { val a = d[(i + d.size - 1) % d.size]; val c = d[(i + 1) % d.size]; if (d[i] < a && d[i] <= c && d[i] in half * 0.9..half * 1.15) near++ }
            return near >= 2
        }

        private fun crossesItself(o: Outline): Boolean {
            val n = o.size
            // runs of the outline with their boxes, so that most pairs are never looked at
            val run = 24; val runs = (n + run - 1) / run
            val box = Array(runs) { r -> val b = doubleArrayOf(1e300, 1e300, -1e300, -1e300)
                for (i in r * run..min(n, (r + 1) * run)) { val k = i % n; b[0] = min(b[0], o.x[k]); b[1] = min(b[1], o.y[k]); b[2] = max(b[2], o.x[k]); b[3] = max(b[3], o.y[k]) }; b }
            fun side(a: Int, b: Int, c: Int) = (o.x[b] - o.x[a]) * (o.y[c] - o.y[a]) - (o.y[b] - o.y[a]) * (o.x[c] - o.x[a])
            for (r in 0 until runs) for (s in r until runs) {
                if (box[r][0] > box[s][2] || box[s][0] > box[r][2] || box[r][1] > box[s][3] || box[s][1] > box[r][3]) continue
                for (i in r * run until min(n, (r + 1) * run)) for (j in max(i + 2, s * run) until min(n, (s + 1) * run)) {
                    val i1 = (i + 1) % n; val j1 = (j + 1) % n
                    if (j1 == i) continue
                    if (side(i, i1, j) * side(i, i1, j1) < -1e-18 && side(j, j1, i) * side(j, j1, i1) < -1e-18) return true
                }
            }
            return false
        }

        // ---------------- the drawings ----------------

        private fun Vec2.turned(a: Double) = Vec2((x * cos(a) - y * sin(a)).toFloat(), (x * sin(a) + y * cos(a)).toFloat())

        private fun ropes(places: Int, step: Int, pin: Vec2, pen: (Double) -> Vec2): List<FLine> {
            tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
            val count = gcd(places, step); val rounds = places / count
            return List(count) { k ->
                cubicSplineFrom(List(60 * rounds) { i -> val t = i / 60.0; pen(t).let { Vec2(it.x - pin.x, it.y - pin.y) }.turned(2 * PI * (k + step * t) / places) }, closed = true)
            }
        }

        private val sheetMachine by lazy {
            linkage {
                ground("O", 0, 0); ground("C", 100, 0)
                crank("A", about = "O", length = 180)
                joint("B", "A" to 131.6, "C" to 170.8, side = Side.RIGHT)
                pen("P", on = "A" to "B", along = 0.625, off = 1.295)
            }
        }

        private val glassMachine by lazy {
            linkage {
                ground("O", Vec2(205f, 200f)); ground("C", Vec2(290f, 200f))
                crank("A", about = "O", at = Vec2(82f, 292f))
                joint("B", "A", "C", at = Vec2(193f, 308f))
                pen("P", on = "A" to "B", at = Vec2(173f, 159f))
            }
        }

        /** the six ropes of `steps.png` in A Machine Ties a Knot. */
        fun stepsRopes(step: Int) = ropes(6, step, Vec2(170f, 40f)) { sheetMachine.at(sheetMachine.angleAt(it))["P"] }

        /** the rope of `glass.mp4`, [t] of the way through the film. */
        fun glassRopes(t: Double) = ropes(5, 1, Vec2((247 + 22 * sin(2 * PI * t)).toFloat(), (268 - 10 * (1 - cos(2 * PI * t))).toFloat())) { glassMachine.at(glassMachine.angleAt(it))["P"] }

        /** two ropes that cross twice, with a lens [long] long and [high] high between them, and then go their own ways. */
        fun lens(long: Double, high: Double): List<FLine> = listOf(1.0, -1.0).map { s ->
            fun y(x: Double) = if (abs(x) < long / 2) cos(PI * x / long) else -PI * (abs(x) - long / 2) / long
            cubicSplineFrom(List(81) { i -> val x = -400 + 10.0 * i; Vec2(x.toFloat(), (s * high / 2 * y(x)).toFloat()) })
        }

        /** a zigzag with bends of radius [r], crossed by a slanting line through each bend. */
        private fun hairpin(r: Double): List<FLine> {
            val bend = List(13) { k -> val a = -PI / 2 + PI * k / 12; Vec2((100 + r * cos(a)).toFloat(), (r * sin(a)).toFloat()) }
            val arm = listOf(-100, -60, -20, 20, 60, 90)
            return listOf(
                cubicSplineFrom(arm.map { Vec2(it.toFloat(), (-r - (100 - it) * 0.25).toFloat()) } + bend + arm.reversed().map { Vec2(it.toFloat(), (r + (100 - it) * 0.25).toFloat()) }),
                segment(20.0, -90.0, 60.0, 90.0),
            )
        }

        /** three lines that make a triangle whose sides are [side] long, or meet in a point. */
        fun three(side: Double): List<FLine> = List(3) { k ->
            val a = 2 * PI * k / 3 + 0.1; val d = side / (2 * 1.7320508)
            segment(-d * sin(a) - 150 * cos(a), d * cos(a) - 150 * sin(a), -d * sin(a) + 150 * cos(a), d * cos(a) + 150 * sin(a))
        }

        /** The same drawings every time, by the fault each was picked to show. */
        val cases: List<Case> by lazy {
            val out = ArrayList<Case>()
            for (degrees in listOf(5, 7, 10, 15, 20, 30, 45, 60, 75, 90)) {
                val a = degrees * PI / 180
                out.add(Case("angle", "$degrees degrees", listOf(segment(-300.0, 0.0, 300.0, 0.0), segment(-300 * cos(a), -300 * sin(a), 300 * cos(a), 300 * sin(a))), 3.0, 10.0))
            }
            for (long in listOf(30.0, 60.0, 120.0, 200.0)) for (high in listOf(2.0, 5.0, 9.0, 13.0, 18.0)) out.add(Case("lens", "$long by $high", lens(long, high), 3.0, 10.0))
            // near a tangent: a circle and one that cuts it by a hair
            for (deep in listOf(0.5, 1.0, 2.0, 5.0, 10.0, 20.0)) out.add(Case("tangent", "$deep deep", listOf(circle(0.0, 0.0, 80.0), circle(130.0 - deep, 0.0, 50.0)), 3.0, 10.0))
            for (deep in listOf(0.5, 1.0, 2.0, 5.0, 10.0, 20.0)) out.add(Case("tangent", "$deep out", listOf(circle(0.0, 0.0, 80.0), circle(30.0 + deep, 0.0, 50.0)), 3.0, 10.0))
            for (side in listOf(0.0, 2.0, 5.0, 10.0, 20.0, 40.0, 60.0)) out.add(Case("three", "side $side", three(side), 3.0, 10.0))
            for (apart in listOf(6.0, 10.0, 14.0, 20.0, 30.0)) out.add(Case("close", "$apart apart",
                listOf(segment(-120.0, 0.0, 120.0, 0.0), segment(-apart / 2, -100.0, -apart / 2, 100.0), segment(apart / 2 - 20, -100.0, apart / 2 + 20, 100.0)), 3.0, 10.0))
            for (r in listOf(1.0, 3.0, 5.0, 8.0, 12.0)) out.add(Case("bend", "radius $r", hairpin(r), 3.0, 16.0))
            for (step in 0..5) out.add(Case("page", "step $step", stepsRopes(step), 3.0, 8.0))
            for (k in 0 until 14) out.add(Case("glass", "$k of 14", glassRopes(k / 14.0), 2.0, 7.0))
            for (seed in 1..20) out.add(Case("tangle", "seed $seed", listOf(tangle(Random(seed), 9, 300.0)), 3.0, 8.0))
            out
        }
    }
}
