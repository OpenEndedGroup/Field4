@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.geometry.paper

import afield.geometry.path.FLine
import afield.geometry.path.samplePoints
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.stroked
import afield.graphics.render.thickness
import afield.math.linalg.Vec3
import afield.math.linalg.vec
import java.io.File
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A strip of paper stretched between two rails, as flat triangular panels joined along rulings, and its exact
 * flat cutting pattern.
 *
 * ```kotlin
 * val strip = PaperStrip.between(railA, railB, samples = 40)   // two FLines, sampled and joined by rulings
 * val flat = strip.unfold()                                   // the cutting pattern, same edge lengths
 * threeLines(strip.surfaceLines())                            // panels coloured by how sharply they crease
 * lines(*flat.patternLines().toTypedArray())
 * File("strip.svg").writeText(flat.toSvg())
 * ```
 *
 * Every panel is a triangle with two corners on one rail and one on the other, so each panel is flat and the strip
 * always unfolds without stretching: [unfold] lays the panels down one after another, each sharing a ruling with
 * the last, and every edge keeps its 3D length. What a choice of rulings changes is how the paper bends. A smooth
 * developable surface (a cylinder, a cone, a twisted ribbon of card) bends without creasing; a poor choice of
 * rulings makes it fold sharply along some of them. [between] chooses the rulings by dynamic programming over
 * every monotone way to join the two rails, minimising the summed squared fold angle at each ruling weighted by
 * its length, the discrete bending energy of the strip (the method of K. Rose, A. Sheffer, J. Wither, M.-P. Cani
 * and B. Thibert, *Developable Surfaces from Arbitrary Sketched Boundaries*, SGP 2007). [foldAngle] reports the
 * crease left at each ruling, and [surfaceLines] colours the panels by it: blue bends smoothly, orange creases.
 *
 * The idea of a kernel restricted to surfaces sheet material can make follows Commonplace Technologies' "paper
 * surfaces" kernel (Apache-2.0); this is an independent Kotlin implementation.
 *
 * @property a The first rail's points, in order.
 * @property b The second rail's points, in order, running the same way as [a].
 * @property steps The panels in order from the `a[0]`–`b[0]` end: `true` advances along [a], `false` along [b].
 */
class PaperStrip(val a: List<Vec3>, val b: List<Vec3>, val steps: List<Boolean>) {

    init {
        require(a.size >= 2 && b.size >= 2) { "each rail needs at least two points" }
        require(steps.count { it } == a.size - 1 && steps.count { !it } == b.size - 1) {
            "steps must advance a ${a.size - 1} times and b ${b.size - 1} times"
        }
    }

    /** One flat panel: corner indices into [a] and [b], and which rail its odd corner is on. */
    class Panel(val i: Int, val j: Int, val alongA: Boolean)

    /** The panels in order; panel k joins ruling k to ruling k + 1. */
    val panels: List<Panel> = run {
        var i = 0
        var j = 0
        steps.map { s -> Panel(i, j, s).also { if (s) i++ else j++ } }
    }

    /** The rulings, `a` index to `b` index, from `(0, 0)` to the far end; there is one more than [panels]. */
    val rulings: List<Pair<Int, Int>> = listOf(0 to 0) + panels.map { if (it.alongA) (it.i + 1) to it.j else it.i to (it.j + 1) }

    /** Panel [k]'s three corners in 3D, in a winding consistent across the strip. */
    fun corners(k: Int): Triple<Vec3, Vec3, Vec3> {
        val p = panels[k]
        return if (p.alongA) Triple(a[p.i], a[p.i + 1], b[p.j]) else Triple(a[p.i], b[p.j + 1], b[p.j])
    }

    /**
     * The fold angle in radians at interior ruling [r] (1 until `rulings.size - 1`): the angle between the two
     * panels either side, 0 where the paper is flat across it. Positive and negative are the two fold directions.
     */
    fun foldAngle(r: Int): Double {
        require(r in 1 until rulings.size - 1) { "ruling $r is not interior" }
        val n0 = normal(r - 1)
        val n1 = normal(r)
        val (ai, bj) = rulings[r]
        val e = D.of(b[bj]) - D.of(a[ai])
        val s = n0.cross(n1).dot(e)
        val c = n0.dot(n1).coerceIn(-1.0, 1.0)
        return if (s >= 0) acos(c) else -acos(c)
    }

    /** The bending energy the rulings were chosen to minimise: Σ fold angle² × ruling length. */
    fun bendingEnergy(): Double = (1 until rulings.size - 1).sumOf { r ->
        val (ai, bj) = rulings[r]
        foldAngle(r).let { it * it } * (D.of(b[bj]) - D.of(a[ai])).length()
    }

    /** The paper's area in 3D, the sum of its panels' areas. */
    fun area(): Double = panels.indices.sumOf { k -> corners(k).let { (p, q, s) -> triArea(D.of(p), D.of(q), D.of(s)) } }

    private fun normal(k: Int): D {
        val (p, q, s) = corners(k)
        val n = (D.of(q) - D.of(p)).cross(D.of(s) - D.of(p))
        val l = n.length()
        return if (l < 1e-300) D(0.0, 0.0, 1.0) else n * (1.0 / l)
    }

    /**
     * Lays the strip flat, panel by panel, keeping every edge length. The first ruling lies along +y from the
     * origin and the strip runs towards +x; each panel keeps the winding it has in 3D, so the pattern never
     * mirrors.
     */
    fun unfold(): PaperPattern {
        val fa = arrayOfNulls<D>(a.size)
        val fb = arrayOfNulls<D>(b.size)
        fa[0] = D(0.0, 0.0, 0.0)
        fb[0] = D(0.0, (D.of(b[0]) - D.of(a[0])).length(), 0.0)
        for (p in panels) {
            val pa = fa[p.i]!!
            val pb = fb[p.j]!!
            if (p.alongA) {
                // winding a_i, a_{i+1}, b_j: place a_{i+1} so the flat triangle has positive area in that order
                fa[p.i + 1] = place(pa, pb, D.of(a[p.i]), D.of(b[p.j]), D.of(a[p.i + 1]), newSecond = true)
            } else {
                // winding a_i, b_{j+1}, b_j
                fb[p.j + 1] = place(pa, pb, D.of(a[p.i]), D.of(b[p.j]), D.of(b[p.j + 1]), newSecond = true)
            }
        }
        return PaperPattern(this, fa.map { it!! }, fb.map { it!! })
    }

    /**
     * The strip in 3D as FLines: one filled panel per triangle coloured by the larger crease at its two rulings
     * (blue for none, orange at [creaseScale] radians and above), the rulings, and both rails.
     */
    fun surfaceLines(creaseScale: Double = 0.35): List<FLine> {
        val out = mutableListOf<FLine>()
        for (k in panels.indices) {
            val crease = max(if (k > 0) abs(foldAngle(k)) else 0.0, if (k + 1 < rulings.size - 1) abs(foldAngle(k + 1)) else 0.0)
            val t = (crease / creaseScale).coerceIn(0.0, 1.0)
            val (p, q, s) = corners(k)
            out += FLine().apply {
                moveTo(p); lineTo(q); lineTo(s); close()
                filled = true
                stroked = false
                color = creaseColor(t, 0.85)
            }
        }
        out += FLine().apply {
            for ((ai, bj) in rulings) { moveTo(a[ai]); lineTo(b[bj]) }
            color = vec(0.1, 0.1, 0.12, 0.6)
            thickness = 1.0
        }
        for (rail in listOf(a, b)) out += FLine().apply {
            rail.forEachIndexed { n, v -> if (n == 0) moveTo(v) else lineTo(v) }
            color = vec(0.1, 0.1, 0.12, 1.0)
            thickness = 2.5
        }
        return out
    }

    /** Constructors: strips between two rails, and the exact rails of cylinders and cones. */
    companion object {
        /**
         * A strip between [railA] and [railB], each sampled at [samples] points, with the rulings that minimise
         * bending; reverse one rail if they run opposite ways.
         */
        fun between(railA: FLine, railB: FLine, samples: Int = 40): PaperStrip =
            between(railA.samplePoints(samples), railB.samplePoints(samples))

        /**
         * A strip between two point rails, rulings chosen by dynamic programming to minimise Σ fold² × ruling
         * length, with a small length term so that ties go to short rulings.
         */
        fun between(a: List<Vec3>, b: List<Vec3>): PaperStrip {
            require(a.size >= 2 && b.size >= 2) { "each rail needs at least two points" }
            val n = a.size
            val m = b.size
            val da = a.map(D::of)
            val db = b.map(D::of)
            val scale = (da.zipWithNext { p, q -> (q - p).length() }.sum() + db.zipWithNext { p, q -> (q - p).length() }.sum()) / (n + m)
            fun triNormal(i: Int, j: Int, alongA: Boolean): D {
                val nn = if (alongA) (da[i + 1] - da[i]).cross(db[j] - da[i]) else (db[j + 1] - da[i]).cross(db[j] - da[i])
                val l = nn.length()
                return if (l < 1e-300) D(0.0, 0.0, 0.0) else nn * (1.0 / l)
            }
            // cost[i][j][s]: least energy reaching ruling (i, j) by a last step along a (s = 1) or b (s = 0)
            val inf = Double.POSITIVE_INFINITY
            val cost = Array(n) { Array(m) { DoubleArray(2) { inf } } }
            val from = Array(n) { Array(m) { IntArray(2) { -1 } } }
            fun stepCost(i: Int, j: Int, last: Int, alongA: Boolean): Double {
                val len = if (alongA) (db[j] - da[i + 1]).length() else (db[j + 1] - da[i]).length()
                var c = 1e-3 * len / scale
                if (last >= 0) {
                    val prev = if (last == 1) triNormal(i - 1, j, true) else triNormal(i, j - 1, false)
                    val next = triNormal(i, j, alongA)
                    val ang = acos(prev.dot(next).coerceIn(-1.0, 1.0))
                    c += ang * ang * (db[j] - da[i]).length() / scale
                }
                return c
            }
            if (n > 1) { cost[1][0][1] = stepCost(0, 0, -1, true); from[1][0][1] = -1 }
            if (m > 1) { cost[0][1][0] = stepCost(0, 0, -1, false); from[0][1][0] = -1 }
            for (i in 0 until n) for (j in 0 until m) for (s in 0..1) {
                val c0 = cost[i][j][s]
                if (c0 == inf) continue
                if (i + 1 < n) {
                    val c = c0 + stepCost(i, j, s, true)
                    if (c < cost[i + 1][j][1]) { cost[i + 1][j][1] = c; from[i + 1][j][1] = s }
                }
                if (j + 1 < m) {
                    val c = c0 + stepCost(i, j, s, false)
                    if (c < cost[i][j + 1][0]) { cost[i][j + 1][0] = c; from[i][j + 1][0] = s }
                }
            }
            val steps = ArrayList<Boolean>(n + m - 2)
            var i = n - 1
            var j = m - 1
            var s = if (cost[i][j][1] <= cost[i][j][0]) 1 else 0
            while (i > 0 || j > 0) {
                steps += s == 1
                val prev = from[i][j][s]
                if (s == 1) i-- else j--
                s = prev
            }
            steps.reverse()
            return PaperStrip(a, b, steps)
        }

        /** The two circular rails of a cylinder of [radius] and [height] about +z, over [sweep] radians. */
        fun cylinderRails(radius: Double, height: Double, sweep: Double, samples: Int): Pair<List<Vec3>, List<Vec3>> =
            coneRails(radius, radius, height, sweep, samples)

        /**
         * The two circular rails of a cone frustum about +z, radius [r0] at z = 0 and [r1] at z = [height], over
         * [sweep] radians, sampled at the same angles so the straight generators are available as rulings.
         */
        fun coneRails(r0: Double, r1: Double, height: Double, sweep: Double, samples: Int): Pair<List<Vec3>, List<Vec3>> {
            val t = (0 until samples).map { sweep * it / (samples - 1) }
            return t.map { vec(r0 * cos(it), r0 * sin(it), 0.0) } to t.map { vec(r1 * cos(it), r1 * sin(it), height) }
        }

        internal fun creaseColor(t: Double, alpha: Double) =
            vec(0.25 + 0.72 * t, 0.55 + 0.05 * t - 0.2 * t * t, 0.9 - 0.75 * t, alpha)

        internal fun triArea(p: D, q: D, s: D) = 0.5 * (q - p).cross(s - p).length()

        /** The point at distances |s−p|, |s−q| from flat p, q, on the side that keeps winding (p, s, q) positive. */
        private fun place(fp: D, fq: D, p: D, q: D, s: D, newSecond: Boolean): D {
            val dp = (s - p).length()
            val dq = (s - q).length()
            val base = fq - fp
            val l = base.length()
            val x = (dp * dp - dq * dq + l * l) / (2 * l)
            val h = sqrt(max(0.0, dp * dp - x * x))
            val ux = base * (1.0 / l)
            val uy = D(-ux.y, ux.x, 0.0)
            // winding (p, s, q) positive means s lies to the right of p→q, i.e. along −uy
            val sign = if (newSecond) -1.0 else 1.0
            return fp + ux * x + uy * (sign * h)
        }
    }
}

/**
 * The flat cutting pattern of a [PaperStrip]: where each rail point lands in the plane (z = 0), with the outline to
 * cut and the rulings to score, as FLines or SVG.
 *
 * @property strip The strip this pattern unfolds.
 * @property a Where each point of the strip's first rail lands.
 * @property b Where each point of the second rail lands.
 */
class PaperPattern internal constructor(val strip: PaperStrip, internal val a: List<D>, internal val b: List<D>) {

    /** Where rail-a point [i] lands, as a z = 0 point. */
    fun pointA(i: Int): Vec3 = a[i].vec()

    /** Where rail-b point [j] lands, as a z = 0 point. */
    fun pointB(j: Int): Vec3 = b[j].vec()

    /** The flat area, the sum of the unfolded panels' areas; equal to [PaperStrip.area] up to rounding. */
    fun area(): Double = strip.panels.indices.sumOf { k -> flat(k).let { (p, q, s) -> PaperStrip.triArea(p, q, s) } }

    private fun flat(k: Int): Triple<D, D, D> {
        val p = strip.panels[k]
        return if (p.alongA) Triple(a[p.i], a[p.i + 1], b[p.j]) else Triple(a[p.i], b[p.j + 1], b[p.j])
    }

    /** The cut outline: along rail a, back along rail b, closed. */
    fun outline(): FLine = FLine().apply {
        a.forEachIndexed { n, v -> if (n == 0) moveTo(v.vec()) else lineTo(v.vec()) }
        b.asReversed().forEach { lineTo(it.vec()) }
        close()
        color = vec(0.1, 0.1, 0.12, 1.0)
        thickness = 2.0
    }

    /**
     * The pattern as FLines: the panels tinted by crease as in [PaperStrip.surfaceLines], the interior rulings
     * (valley folds dashed-dark, mountain folds lighter), and the outline.
     */
    fun patternLines(creaseScale: Double = 0.35): List<FLine> {
        val out = mutableListOf<FLine>()
        for (k in strip.panels.indices) {
            val c = max(
                if (k > 0) abs(strip.foldAngle(k)) else 0.0,
                if (k + 1 < strip.rulings.size - 1) abs(strip.foldAngle(k + 1)) else 0.0
            )
            val (p, q, s) = flat(k)
            out += FLine().apply {
                moveTo(p.vec()); lineTo(q.vec()); lineTo(s.vec()); close()
                filled = true
                stroked = false
                color = PaperStrip.creaseColor((c / creaseScale).coerceIn(0.0, 1.0), 0.55)
            }
        }
        val mountain = FLine().apply { color = vec(0.75, 0.2, 0.15, 0.9); thickness = 0.8 }
        val valley = FLine().apply { color = vec(0.15, 0.3, 0.75, 0.9); thickness = 0.8 }
        for (r in 1 until strip.rulings.size - 1) {
            val (ai, bj) = strip.rulings[r]
            (if (strip.foldAngle(r) >= 0) mountain else valley).apply { moveTo(a[ai].vec()); lineTo(b[bj].vec()) }
        }
        out += mountain
        out += valley
        out += outline()
        return out
    }

    /** Width and height of the pattern's bounding box. */
    fun size(): Pair<Double, Double> {
        val all = a + b
        return (all.maxOf { it.x } - all.minOf { it.x }) to (all.maxOf { it.y } - all.minOf { it.y })
    }

    /**
     * The pattern as SVG for a laser cutter or plotter, in the strip's units scaled by [unitsPerMm] (1.0 means the
     * strip is in millimetres): the outline in red to cut, rulings to score, mountain folds solid and valley folds
     * dashed, in blue.
     */
    fun toSvg(unitsPerMm: Double = 1.0, margin: Double = 5.0): String {
        val all = a + b
        val x0 = all.minOf { it.x }
        val y0 = all.minOf { it.y }
        val (w, h) = size()
        fun X(p: D) = "%.3f".format(java.util.Locale.ROOT, (p.x - x0) / unitsPerMm + margin)
        fun Y(p: D) = "%.3f".format(java.util.Locale.ROOT, (p.y - y0) / unitsPerMm + margin)
        val sb = StringBuilder()
        val wmm = w / unitsPerMm + 2 * margin
        val hmm = h / unitsPerMm + 2 * margin
        sb.append("""<svg xmlns="http://www.w3.org/2000/svg" width="${"%.3f".format(java.util.Locale.ROOT, wmm)}mm" height="${"%.3f".format(java.util.Locale.ROOT, hmm)}mm" viewBox="0 0 ${"%.3f".format(java.util.Locale.ROOT, wmm)} ${"%.3f".format(java.util.Locale.ROOT, hmm)}">""").append('\n')
        for (r in 1 until strip.rulings.size - 1) {
            val (ai, bj) = strip.rulings[r]
            val dash = if (strip.foldAngle(r) >= 0) "" else """ stroke-dasharray="2 1""""
            sb.append("""<line x1="${X(a[ai])}" y1="${Y(a[ai])}" x2="${X(b[bj])}" y2="${Y(b[bj])}" stroke="blue" stroke-width="0.1"$dash/>""").append('\n')
        }
        val pts = (a + b.asReversed()).joinToString(" ") { "${X(it)},${Y(it)}" }
        sb.append("""<polygon points="$pts" fill="none" stroke="red" stroke-width="0.1"/>""").append('\n')
        sb.append("</svg>\n")
        return sb.toString()
    }

    /** Writes [toSvg] to [file] and returns it. */
    fun writeSvg(file: File, unitsPerMm: Double = 1.0): File = file.also { it.writeText(toSvg(unitsPerMm)) }
}

/** A double-precision 3-vector for the strip arithmetic; immutable, unlike the linalg vectors. */
internal data class D(val x: Double, val y: Double, val z: Double) {
    operator fun plus(o: D) = D(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: D) = D(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Double) = D(x * s, y * s, z * s)
    fun dot(o: D) = x * o.x + y * o.y + z * o.z
    fun cross(o: D) = D(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    fun length() = sqrt(dot(this))
    fun vec(): Vec3 = vec(x, y, z)

    companion object {
        fun of(v: Vec3) = D(v.x.toDouble(), v.y.toDouble(), v.z.toDouble())
    }
}

