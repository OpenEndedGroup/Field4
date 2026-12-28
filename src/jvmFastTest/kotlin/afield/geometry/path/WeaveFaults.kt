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
 * [steps] are corners that turn into the band by more than 25 degrees within an eighth of its width: a clean end has none, as it
 * is two edges and one cut. Corners at a corner or a tight bend of a line itself do not count. [folds] are bands whose
 * outline crosses itself. [narrow] are crossings with less than nine tenths of the gap asked for between two bands that meet there.
 * [hidden] are crossings where the line on top is not there at all, for want of room. That is not a bad end, but it says
 * what the clean ends cost.
 */
internal class WeaveFaults(val crossings: Int, val steps: List<Vec2>, val folds: Int, val narrow: List<Vec2>, val hidden: Int,
                           /** for each of [narrow], how much of the gap asked for is there: 0 where the bands overlap. */ val left: List<Double>) {
    val bad: Int get() = steps.size + folds + narrow.size

    operator fun plus(o: WeaveFaults) = WeaveFaults(crossings + o.crossings, steps + o.steps, folds + o.folds, narrow + o.narrow, hidden + o.hidden, left + o.left)

    override fun toString() = "$bad bad of $crossings crossings: ${steps.size} steps, ${folds} folds, ${narrow.size} narrow gaps (${left.count { it < 0.5 }} by more than half); $hidden hidden"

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
                    if (max(turn[i], 0.0) + max(turn[(i + 1) % n], 0.0) > 25 * PI / 180) {
                        val p = Vec2(x[i].toFloat(), y[i].toFloat())
                        if (bends.none { it.distance(p) < width + reach }) steps.add(p)
                        i += 4
                    } else i++
                }
            }

            fun lineOf(i: Int) = weave.sources[i]
            // the least gap found at each crossing, as a part of the one asked for: 0 where bands overlap
            val least = DoubleArray(drawing.crossings.size) { 1.0 }
            // how far from each crossing its two bands are nearer to each other than they should be, had the lines been straight
            val far = DoubleArray(drawing.crossings.size) { c ->
                val t = drawing.crossings[c].through.map { drawing.allPieces[it.next].bez.tangent(0.0) }
                var s = 1.0
                for (a in t.indices) for (b in 0 until a) s = min(s, abs(t[a][0] * t[b][1] - t[a][1] * t[b][0]))
                (width + gap) / max(s, 0.02) * 1.1 + width
            }
            val meets = HashMap<Pair<Int, Int>, List<Int>>()
            fun meeting(a: Int, b: Int) = meets.getOrPut(min(a, b) to max(a, b)) {
                drawing.crossings.indices.filter { c -> drawing.crossings[c].passes.map { it.line }.let { if (a == b) it.count { l -> l == a } > 1 else a in it && b in it } }
            }
            for (a in shapes.indices) for (b in shapes.indices) if (a != b) {
                val at = meeting(lineOf(a), lineOf(b))
                if (at.isEmpty()) continue
                for (p in shapes[a]) for (q in shapes[b]) {
                    if (p.minX > q.maxX + gap || q.minX > p.maxX + gap || p.minY > q.maxY + gap || q.minY > p.maxY + gap) continue
                    for (i in 0 until p.size step 4) {
                        val x = p.x[i]; val y = p.y[i]
                        if (x < q.minX - gap || x > q.maxX + gap || y < q.minY - gap || y > q.maxY + gap) continue
                        val c = at.minBy { hypot(drawing.crossings[it].point.x - x, drawing.crossings[it].point.y - y) }
                        if (least[c] == 0.0 || hypot(drawing.crossings[c].point.x - x, drawing.crossings[c].point.y - y) > far[c]) continue
                        least[c] = min(least[c], if (q.holds(x, y)) 0.0 else q.distance(x, y) / gap)
                    }
                }
            }
            val hidden = weave.crossings.count { c ->
                shapes.indices.none { lineOf(it) == c.top.line && shapes[it].count { o -> o.holds(c.point.x.toDouble(), c.point.y.toDouble()) } % 2 == 1 }
            }
            val narrow = least.indices.filter { least[it] < 0.9 }
            return WeaveFaults(drawing.crossings.size, steps, folds, narrow.map { drawing.crossings[it].point }, hidden, narrow.map { least[it] })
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
        private fun three(side: Double): List<FLine> = List(3) { k ->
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
