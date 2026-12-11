@file:afield.runtime.completion.CompletionCategory("Simulation")

package afield.lang.emu

import afield.geometry.path.FLine
import afield.graphics.render.color
import afield.graphics.render.filled
import afield.graphics.render.stroked
import afield.graphics.render.thickness
import afield.graphics.text.layoutText
import afield.graphics.text.toFLines
import afield.graphics.text.typeface
import afield.math.linalg.Vec4
import afield.math.linalg.vec
import java.awt.Font
import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max

/**
 * How the Intel 8087 takes a logarithm, rebuilt as shift-and-add arithmetic on a 64-bit
 * fixed-point mantissa: Briggs's radix method (1624), which Meggitt (1962) called pseudo-division.
 *
 * To find ln m for m in [0.5, 1), multiply m by factors (1 + 2^-k), each one only a shift and an
 * add, for as long as the product stays at or below 1, and add up the tabulated ln(1 + 2^-k) of
 * every factor used. When the product reaches 1 the sum is -ln m. After n stages a remainder
 * 1 - e is left over with e below about 2^-n; [ln] then corrects for it with a rational function,
 * which is what lets 16 table stages give a 64-bit answer instead of a 16-bit one.
 *
 * All arithmetic is on integers holding [FRAC] fractional bits, as the 8087's 64-bit significand
 * does, so every intermediate here is a bit pattern you can print. The 8087 itself works in
 * base-2 logarithms (FYL2X) and tabulates log2(1 + 2^-k); this version uses natural logarithms so
 * the result can be checked against `ln` directly, which changes only the table. The correction is
 * a [3/2] Padé form of atanh, in the spirit of the 8087's rational step rather than a copy of its
 * microcode. After Ken Shirriff, "The Intel 8087 chip: logarithm algorithms" (righto.com, 2026).
 *
 * [sinCos] is the same shift-and-add loop turned sideways: Volder's CORDIC rotation (1959), which
 * turns a vector by ±atan(2^-k) at each stage.
 *
 * ```kotlin
 * val t = Briggs8087.trace(0.73, stages = 16)
 * println(t.factors)           // how many times each (1 + 2^-k) was used
 * println(t.corrected - ln(0.73))
 * lines(t.staircase(shown = 8))
 * ```
 */
object Briggs8087 {
    /** Fractional bits of the fixed-point mantissa: the 8087's 64-bit significand. */
    const val FRAC = 64

    private val ONE: BigInteger = BigInteger.ONE.shiftLeft(FRAC)
    private val mc = MathContext(60)
    private val bigTwoPowFrac = BigDecimal(ONE)

    /** ln(1 + 2^-k) for k = 1..80, rounded to [FRAC] fractional bits: the constant ROM. */
    val table: List<BigInteger> = (0..80).map { k ->
        if (k == 0) lnBig(BigDecimal(2)).toFixed() else lnBig(BigDecimal.ONE + BigDecimal.ONE.divide(BigDecimal(2).pow(k))).toFixed()
    }

    /** ln 2 rounded to [FRAC] fractional bits, for the exponent. */
    val ln2Fixed: BigInteger = table[0]

    /** The tabulated ln(1 + 2^-k) as a Double, for drawing and for a Briggs-style table. */
    fun tableValue(k: Int): Double = table[k].toDouble() / ONE.toDouble()

    /** One stage of pseudo-division: factor (1 + 2^-[k]) used [taken] times, leaving [product] and [sum]. */
    data class Stage(val k: Int, val taken: Int, val product: Double, val sum: Double, val productBits: BigInteger)

    /**
     * The whole run for one argument: [mantissa] in [0.5, 1) and [exponent] with x = mantissa·2^exponent,
     * then each [stages] entry, [cordicOnly] (the table sum alone, ignoring the remainder), and
     * [corrected] (with the rational correction). Both results are ln x.
     */
    class Trace(
        val x: Double,
        val mantissa: Double,
        val exponent: Int,
        val stages: List<Stage>,
        val cordicOnly: Double,
        val corrected: Double,
        /** Corrected ln x as a fixed-point integer with [FRAC] fractional bits. */
        val correctedFixed: BigInteger,
        /** The remainder e = 1 - product after the last stage. */
        val remainder: Double,
    ) {
        /** How many times each factor (1 + 2^-k), k = 1, 2, ..., was used: the quotient digits. */
        val factors: List<Int> get() = stages.map { it.taken }

        /** The staircase figure for this run with the first [shown] stages drawn; see [Briggs8087.staircase]. */
        fun staircase(shown: Int = stages.size, w: Double = 620.0, h: Double = 380.0): List<FLine> = Briggs8087.staircase(this, shown, w, h)
    }

    /**
     * Runs pseudo-division on [x] (> 0) for [stages] stages, k = 1..stages, and returns every step.
     */
    fun trace(x: Double, stages: Int = 16): Trace {
        require(x > 0.0 && x.isFinite()) { "ln needs a positive finite argument, got $x" }
        require(stages in 1..80) { "stages must be in 1..80, got $stages" }
        val exponent = Math.getExponent(x) + 1
        val mantissa = Math.scalb(x, -exponent) // in [0.5, 1)
        var product = BigDecimal(mantissa).multiply(bigTwoPowFrac).toBigInteger()
        var sum = BigInteger.ZERO
        val out = ArrayList<Stage>()
        for (k in 1..stages) {
            var taken = 0
            while (true) {
                val next = product + product.shiftRight(k) // multiply by (1 + 2^-k): a shift and an add
                if (next > ONE) break
                product = next
                sum += table[k]
                taken++
            }
            out += Stage(k, taken, product.toDouble() / ONE.toDouble(), sum.toDouble() / ONE.toDouble(), product)
        }
        val e = ONE - product
        val exp = ln2Fixed.multiply(BigInteger.valueOf(exponent.toLong()))
        val cordicFixed = exp - sum
        val correctedFixed = cordicFixed + lnOneMinus(e)
        return Trace(
            x, mantissa, exponent, out,
            cordicFixed.toDouble() / ONE.toDouble(),
            correctedFixed.toDouble() / ONE.toDouble(),
            correctedFixed,
            e.toDouble() / ONE.toDouble(),
        )
    }

    /** ln [x] by pseudo-division over [stages] stages, with the rational correction unless [correct] is false. */
    fun ln(x: Double, stages: Int = 16, correct: Boolean = true): Double = trace(x, stages).let { if (correct) it.corrected else it.cordicOnly }

    /**
     * The error of the fixed-point result against a 60-digit reference, in units of 2^-[FRAC]
     * (the last bit of the mantissa). [correct] picks CORDIC plus correction or the table sum alone.
     */
    fun errorUlps(x: Double, stages: Int = 16, correct: Boolean = true): Double {
        val t = trace(x, stages)
        val fixed = if (correct) t.correctedFixed else ln2Fixed.multiply(BigInteger.valueOf(t.exponent.toLong())) - t.stages.sumOf { table[it.k].multiply(BigInteger.valueOf(it.taken.toLong())) }
        val truth = lnBig(BigDecimal(x)).multiply(bigTwoPowFrac)
        return BigDecimal(fixed).subtract(truth).toDouble()
    }

    // ln(1 - e) = -2 atanh(z), z = e / (2 - e); atanh(z) ≈ z (15 - 4z²) / (15 - 9z²), error O(z^7).
    private fun lnOneMinus(e: BigInteger): BigInteger {
        if (e.signum() == 0) return BigInteger.ZERO
        val z = e.shiftLeft(FRAC).divide(ONE.shiftLeft(1) - e)
        val z2 = z.multiply(z).shiftRight(FRAC)
        val num = z.multiply(ONE.multiply(BigInteger.valueOf(15)) - z2.multiply(BigInteger.valueOf(4))).shiftRight(FRAC)
        val den = ONE.multiply(BigInteger.valueOf(15)) - z2.multiply(BigInteger.valueOf(9))
        return num.shiftLeft(FRAC).divide(den).shiftLeft(1).negate()
    }

    private fun BigDecimal.toFixed(): BigInteger = multiply(bigTwoPowFrac).setScale(0, RoundingMode.HALF_EVEN).toBigIntegerExact()

    /** ln of a positive [x] to 60 significant digits, by 2·atanh((x-1)/(x+1)) after scaling into [0.5, 1]. */
    fun lnBig(x: BigDecimal): BigDecimal {
        require(x.signum() > 0)
        var m = x
        var shifts = 0
        val two = BigDecimal(2)
        while (m > BigDecimal.ONE) { m = m.divide(two, mc); shifts++ }
        while (m < BigDecimal("0.5")) { m = m.multiply(two, mc); shifts-- }
        val core = atanhSeries(m.subtract(BigDecimal.ONE).divide(m.add(BigDecimal.ONE), mc)).multiply(two, mc)
        if (shifts == 0) return core
        val ln2 = atanhSeries(BigDecimal.ONE.divide(BigDecimal(3), mc)).multiply(two, mc)
        return core.add(ln2.multiply(BigDecimal(shifts), mc), mc)
    }

    private fun atanhSeries(z: BigDecimal): BigDecimal {
        val z2 = z.multiply(z, mc)
        var term = z
        var sum = BigDecimal.ZERO
        var n = 1
        val eps = BigDecimal.ONE.movePointLeft(70)
        while (term.abs() > eps) {
            sum = sum.add(term.divide(BigDecimal(n), mc), mc)
            term = term.multiply(z2, mc)
            n += 2
        }
        return sum
    }

    private fun atanSeries(z: BigDecimal): BigDecimal {
        val z2 = z.multiply(z, mc).negate()
        var term = z
        var sum = BigDecimal.ZERO
        var n = 1
        val eps = BigDecimal.ONE.movePointLeft(70)
        while (term.abs() > eps) {
            sum = sum.add(term.divide(BigDecimal(n), mc), mc)
            term = term.multiply(z2, mc)
            n += 2
        }
        return sum
    }

    // ---- CORDIC rotation: the same loop, turned sideways ----

    private const val RF = 60
    private val RONE = 1L shl RF

    private val atanBig: List<BigDecimal> = (0..62).map { k ->
        if (k == 0) {
            atanSeries(BigDecimal.ONE.divide(BigDecimal(5), mc)).multiply(BigDecimal(4), mc).subtract(atanSeries(BigDecimal.ONE.divide(BigDecimal(239), mc)), mc)
        } else atanSeries(BigDecimal.ONE.divide(BigDecimal(2).pow(k), mc))
    }

    /** atan(2^-k) for k = 0..62 with [RF] = 60 fractional bits, the rotation table. */
    val atanTable: LongArray = LongArray(atanBig.size) { atanBig[it].multiply(BigDecimal(RONE)).setScale(0, RoundingMode.HALF_EVEN).toLong() }

    /** 1/K for [stages] stages: the CORDIC gain removed up front, as a Double. */
    fun gain(stages: Int): Double {
        var k = BigDecimal.ONE
        for (i in 0 until stages) k = k.multiply(BigDecimal.ONE.add(BigDecimal.ONE.divide(BigDecimal(4).pow(i))), mc)
        return BigDecimal.ONE.divide(k.sqrt(mc), mc).toDouble()
    }

    /** One rotation stage: the vector ([x], [y]) after turning by [direction]·atan(2^-[k]), and the angle still to go. */
    data class Turn(val k: Int, val direction: Int, val x: Double, val y: Double, val remaining: Double)

    /**
     * Rotates (1/K, 0) towards angle [theta] by [stages] shift-and-add stages and returns every
     * vector along the way; the last one is (cos θ, sin θ). [theta] is reduced into [-π, π] and
     * folded into [-π/2, π/2] first.
     */
    fun rotation(theta: Double, stages: Int = 40): List<Turn> {
        require(stages in 1..62)
        var t = theta - 2 * PI * floor((theta + PI) / (2 * PI))
        var flip = 1L
        if (t > PI / 2) { t -= PI; flip = -1L } else if (t < -PI / 2) { t += PI; flip = -1L }
        var x = BigDecimal(gain(stages)).multiply(BigDecimal(RONE)).toLong()
        var y = 0L
        var z = BigDecimal(t).multiply(BigDecimal(RONE)).toLong()
        val out = ArrayList<Turn>()
        out += Turn(-1, 0, flip * x.toDouble() / RONE, 0.0, z.toDouble() / RONE)
        for (k in 0 until stages) {
            val d = if (z >= 0) 1 else -1
            val nx = x - d * (y shr k)
            val ny = y + d * (x shr k)
            x = nx; y = ny
            z -= d * atanTable[k]
            out += Turn(k, d, flip * x.toDouble() / RONE, flip * y.toDouble() / RONE, z.toDouble() / RONE)
        }
        return out
    }

    /** (cos θ, sin θ) by [stages] CORDIC rotation stages. */
    fun sinCos(theta: Double, stages: Int = 40): Pair<Double, Double> = rotation(theta, stages).last().let { it.y to it.x }

    // ---- drawings ----

    private val paper = vec(0.07, 0.07, 0.09, 1.0)
    private val grid = vec(0.22, 0.22, 0.26, 1.0)
    private val amber = vec(1.0, 0.72, 0.25, 1.0)
    private val cyan = vec(0.35, 0.8, 1.0, 1.0)
    private val dim = vec(0.55, 0.55, 0.6, 1.0)
    private val green = vec(0.45, 1.0, 0.55, 1.0)

    private fun label(text: String, x: Double, y: Double, colour: Vec4, size: Double = 12.0): List<FLine> = runCatching {
        layoutText(text, typeface(Font.MONOSPACED, size))
            .toFLines(color = colour, thickness = 0.0, filled = true, stroked = false)
            .map { line -> line.transform { p -> vec(p.x + x, p.y + y, p.z) } }
    }.getOrElse { emptyList() }

    private fun rect(x: Double, y: Double, w: Double, h: Double, c: Vec4, fill: Boolean = true) = FLine().apply {
        moveTo(x, y).lineTo(x + w, y).lineTo(x + w, y + h).lineTo(x, y + h).close()
        if (fill) { filled = true; stroked = false } else thickness = 1.0
        color = c
    }

    /**
     * The convergence figure for [t]: in the upper panel the product climbing a staircase towards 1
     * (amber) and the sum of table logs climbing towards -ln m (cyan), both on a scale where the
     * gap still to go is drawn as log2 of the distance, so every stage that halves the gap is a
     * step of the same height; below, the quotient digits as a row of lamps, one per k, lit when
     * that factor was used. Stages after [shown] are drawn faint.
     */
    fun staircase(t: Trace, shown: Int = t.stages.size, w: Double = 620.0, h: Double = 380.0): List<FLine> {
        val n = t.stages.size
        val out = ArrayList<FLine>()
        out += rect(0.0, 0.0, w, h, paper)
        val left = 56.0; val right = w - 16.0; val top = 30.0; val bottom = h - 90.0
        val target = -ln(t.mantissa)
        val maxBits = max(4.0, n + 4.0)
        fun xAt(i: Int) = left + (right - left) * i / n
        // gap to go, as bits: 0 at the bottom (gap = 1/2) to maxBits at the top
        fun yAt(gap: Double) = bottom - (bottom - top) * ((-ln(max(abs(gap), 1e-300)) / ln(2.0)).coerceIn(0.0, maxBits) / maxBits)
        for (b in 0..maxBits.toInt() step 4) {
            val y = bottom - (bottom - top) * b / maxBits
            out += FLine().apply { moveTo(left, y).lineTo(right, y); color = grid; thickness = 0.6 }
            out += label("2^-$b", 8.0, y + 4, dim, 10.0)
        }
        // the two gaps are nearly equal (ln(1 - e) ≈ -e), so the product is drawn wide and the sum on top of it
        fun series(value: (Int) -> Double, colour: Vec4, width: Double): List<FLine> {
            val bright = FLine().apply { color = colour; thickness = width }
            val faint = FLine().apply { color = vec(colour.x, colour.y, colour.z, 0.25); thickness = 1.0 }
            var prevY = yAt(value(0))
            bright.moveTo(xAt(0), prevY)
            for (i in 1..n) {
                val y = yAt(value(i))
                val line = if (i <= shown) bright else faint
                if (i == shown + 1) faint.moveTo(xAt(i - 1), prevY)
                line.lineTo(xAt(i), prevY).lineTo(xAt(i), y)
                prevY = y
            }
            return listOf(faint, bright)
        }
        out += series({ i -> 1.0 - (if (i == 0) t.mantissa else t.stages[i - 1].product) }, amber, 7.0)
        out += series({ i -> target - (if (i == 0) 0.0 else t.stages[i - 1].sum) }, cyan, 2.0)
        val s = t.stages.getOrNull(shown - 1)
        out += label("product  " + "%.12f".format(s?.product ?: t.mantissa), left, 18.0, amber)
        out += label("sum of logs  " + "%.12f".format(s?.sum ?: 0.0) + "   -ln m = " + "%.12f".format(target), left + 230, 18.0, cyan)
        // quotient digits: one lamp per k
        val lampY = h - 60.0
        out += label("k", 8.0, lampY + 14, dim, 11.0)
        for (i in 1..n) {
            val st = t.stages[i - 1]
            val cx = (xAt(i - 1) + xAt(i)) / 2
            val r = minOf(9.0, (right - left) / n * 0.35)
            val on = st.taken > 0
            val c = if (i > shown) grid else if (on) green else vec(0.15, 0.3, 0.18, 1.0)
            out += FLine().apply {
                moveTo(cx - r, lampY).lineTo(cx + r, lampY).lineTo(cx + r, lampY + 2 * r).lineTo(cx - r, lampY + 2 * r).close()
                filled = true; stroked = false; color = c
            }
            if (st.taken > 1 && i <= shown) out += label("×${st.taken}", cx - r, lampY - 4, green, 9.0)
            if (n <= 24 || i % 4 == 0) out += label("$i", cx - 6, lampY + 2 * r + 14, if (i == shown) amber else dim, 10.0)
        }
        out += label("gap still to go, log scale", left, h - 8.0, dim, 10.0)
        return out
    }

    /**
     * Error against a 60-digit reference, as log2 of the worst |error| over [samples] arguments
     * spread across [0.5, 1), for 1..[maxStages] stages: the table sum alone (amber) and with the
     * rational correction (cyan). The floor at the bottom is the last bit of the 64-bit mantissa.
     */
    fun errorCurve(maxStages: Int = 24, samples: Int = 40, w: Double = 620.0, h: Double = 320.0): List<FLine> {
        val xs = (0 until samples).map { 0.5 + 0.5 * (it + 0.5) / samples }
        fun worst(stages: Int, correct: Boolean) = xs.maxOf { abs(errorUlps(it, stages, correct)) }
        val raw = (1..maxStages).map { log2Err(worst(it, false)) }
        val cor = (1..maxStages).map { log2Err(worst(it, true)) }
        val out = ArrayList<FLine>()
        out += rect(0.0, 0.0, w, h, paper)
        val left = 56.0; val right = w - 16.0; val top = 24.0; val bottom = h - 40.0
        val hi = 0.0; val lo = -FRAC - 4.0
        fun xAt(i: Int) = left + (right - left) * (i - 1) / (maxStages - 1)
        fun yAt(e: Double) = top + (bottom - top) * (hi - e.coerceIn(lo, hi)) / (hi - lo)
        for (b in 0..FRAC step 16) {
            val y = yAt(-b.toDouble())
            out += FLine().apply { moveTo(left, y).lineTo(right, y); color = grid; thickness = 0.6 }
            out += label("2^-$b", 8.0, y + 4, dim, 10.0)
        }
        for (i in listOf(1, 8, 16, maxStages)) out += label("$i", xAt(i) - 4, bottom + 16, dim, 10.0)
        out += label("stages", right - 50, bottom + 30, dim, 10.0)
        fun curve(v: List<Double>, c: Vec4) = FLine().apply {
            v.forEachIndexed { i, e -> if (i == 0) moveTo(xAt(1), yAt(e)) else lineTo(xAt(i + 1), yAt(e)) }
            color = c; thickness = 2.0
        }
        out += curve(raw, amber)
        out += curve(cor, cyan)
        out += label("table sum alone", right - 200, yAt(-36.0), amber)
        out += label("with rational correction", right - 200, yAt(-56.0), cyan)
        return out
    }

    // errors in ulps of 2^-FRAC to log2 of the absolute error
    private fun log2Err(ulps: Double) = if (ulps < 0.5) -FRAC - 1.0 else ln(ulps) / ln(2.0) - FRAC

    /**
     * The rotation figure: the unit circle, the target angle [theta] as a thin line, and the
     * vector after each of the first [shown] stages, fanning in on the target; the latest one bright.
     */
    fun rotationDrawing(theta: Double, shown: Int = 8, stages: Int = 24, size: Double = 380.0): List<FLine> {
        val turns = rotation(theta, stages)
        val out = ArrayList<FLine>()
        out += rect(0.0, 0.0, size, size, paper)
        val c = size / 2; val r = size * 0.4
        out += FLine().apply {
            for (i in 0..128) { val a = 2 * PI * i / 128; val px = c + r * kotlin.math.cos(a); val py = c - r * kotlin.math.sin(a); if (i == 0) moveTo(px, py) else lineTo(px, py) }
            color = grid; thickness = 1.0
        }
        out += FLine().apply { moveTo(c - r - 10, c).lineTo(c + r + 10, c).moveTo(c, c - r - 10).lineTo(c, c + r + 10); color = grid; thickness = 0.6 }
        out += FLine().apply { moveTo(c, c).lineTo(c + (r + 14) * kotlin.math.cos(theta), c - (r + 14) * kotlin.math.sin(theta)); color = dim; thickness = 0.8 }
        val upto = shown.coerceIn(0, stages)
        for (i in 0..upto) {
            val tn = turns[i]
            // the vector carries the gain 1/K, so it sits on the unit circle only at the end
            val px = c + r * tn.x; val py = c - r * tn.y
            val latest = i == upto
            val a = if (latest) 1.0 else 0.2 + 0.5 * i / max(1, upto)
            out += FLine().apply { moveTo(c, c).lineTo(px, py); color = vec(amber.x, amber.y, amber.z, a); thickness = if (latest) 2.5 else 1.0 }
            if (latest) out += FLine().apply {
                moveTo(px - 3, py - 3).lineTo(px + 3, py - 3).lineTo(px + 3, py + 3).lineTo(px - 3, py + 3).close(); filled = true; stroked = false; color = amber
            }
        }
        val last = turns[upto]
        // stage n (1-based, as on the slider) is the turn by atan(2^-k) with k = n - 1
        val caption = if (upto == 0) "stage 0  start at (1/K, 0)" else "stage $upto  turned by ${if (last.direction >= 0) "+" else "-"}atan(2^-${upto - 1})"
        out += label(caption, 10.0, 18.0, amber, 11.0)
        out += label("angle to go " + "%+.9f".format(last.remaining), 10.0, 34.0, cyan, 11.0)
        out += label("cos " + "%.9f".format(last.x) + "  sin " + "%.9f".format(last.y), 10.0, size - 12, dim, 11.0)
        return out
    }
}
