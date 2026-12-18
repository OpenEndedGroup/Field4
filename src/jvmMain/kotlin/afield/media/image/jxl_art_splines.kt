@file:afield.runtime.completion.CompletionCategory("Imaging")

package afield.media.image

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A `Spline ... EndSpline` block of a `jxl_from_tree` program: a centripetal Catmull-Rom curve through
 * [points], drawn as a trail of Gaussian blobs whose colour and width vary along the curve.
 *
 * JPEG XL stores these as a feature on top of the pixels, so a spline adds a soft stroke to whatever
 * the tree drew. The colour of each of the three channels and the blob width (sigma) are each given
 * as 32 DCT coefficients over the length of the curve: a constant stroke has only the first
 * coefficient set. Rendering follows libjxl's `lib/jxl/splines.cc` (BSD-3-Clause), including the
 * quantisation `jxl_from_tree` applies before writing the file, so what is drawn is what `djxl`
 * draws.
 *
 * @property colorDct three rows of 32 coefficients, red, green and blue (`X`, `Y`, `B` in libjxl's
 *   names, which are the colour channels themselves when the image is not XYB)
 * @property sigmaDct 32 coefficients of the blob radius in pixels
 * @property points control points in pixels of the (upsampled) frame, `x` then `y`
 */
class JxlSpline(val colorDct: Array<FloatArray>, val sigmaDct: FloatArray, val points: List<Pair<Float, Float>>)

private const val SQRT2 = 1.41421356237f
private const val SQRT0_5 = 0.70710678118f
private const val PI_F = 3.14159265f
/**
 * How far each blob is drawn: until it falls below `10^-DISTANCE_EXP` of its peak. libjxl builds with
 * `JXL_HIGH_PRECISION`, which makes this 5 (3 otherwise); 5 is what `djxl` 0.12 draws.
 */
private const val DISTANCE_EXP = 5f
private val CHANNEL_WEIGHT: FloatArray = [0.0042f, 0.075f, 0.07f, 0.3333f]

/** C's `std::round`: halves away from zero. */
private fun cRound(v: Float): Float = (if (v >= 0) floor(v + 0.5) else -floor(-v + 0.5)).toFloat()

/** C's `std::llround`. */
private fun llround(v: Float): Long = (if (v >= 0) floor(v + 0.5) else -floor(-v + 0.5)).toLong()

private fun adjustedQuant(a: Int): Float = if (a >= 0) 1f + 0.125f * a else 1f / (1f - 0.125f * a)
private fun invAdjustedQuant(a: Int): Float = if (a >= 0) 1f / (1f + 0.125f * a) else 1f - 0.125f * a

/**
 * The coefficients as the decoder sees them: quantised the way `jxl_from_tree` writes them (with
 * `SplineQuantizationAdjustment`, default 1), then restored with the same adjustment.
 */
private fun dequantized(s: JxlSpline, adjustment: Int): Pair<Array<FloatArray>, FloatArray> {
    val quant = adjustedQuant(adjustment)
    val invQuant = invAdjustedQuant(adjustment)
    val kMax = (Int.MAX_VALUE - 127).toFloat()
    fun toInt(v: Float): Int = cRound(min(max(v, -kMax), kMax)).toInt()
    // QuantizedSpline::Create with y_to_x = 0, y_to_b = 1, the factors jxl_from_tree passes.
    val q = Array(3) { IntArray(32) }
    for (c in intArrayOf(1, 0, 2)) {
        val factor = if (c == 2) 1f else 0f
        for (i in 0 until 32) {
            val dctFactor = if (i == 0) SQRT2 else 1f
            val invDctFactor = if (i == 0) SQRT0_5 else 1f
            val restoredY = q[1][i] * invDctFactor * CHANNEL_WEIGHT[1] * invQuant
            val decorrelated = Math.fma(-factor, restoredY, s.colorDct[c][i])
            q[c][i] = toInt(decorrelated * dctFactor * quant / CHANNEL_WEIGHT[c])
        }
    }
    val qs = IntArray(32) { i -> toInt(s.sigmaDct[i] * (if (i == 0) SQRT2 else 1f) * quant / CHANNEL_WEIGHT[3]) }
    // QuantizedSpline::Dequantize, with the same adjustment. (libjxl 0.12's jxl_from_tree writes 0
    // whatever the source says, because Splines::SetData resets it, so a piece with
    // SplineQuantizationAdjustment 20 comes out with dots 3.5 times too wide; the gallery's files
    // carry the adjustment, and this follows them.)
    val decodeInvQuant = invQuant
    val color = Array(3) { c -> FloatArray(32) { i -> q[c][i] * (if (i == 0) SQRT0_5 else 1f) * CHANNEL_WEIGHT[c] * decodeInvQuant } }
    for (i in 0 until 32) color[2][i] += color[1][i]
    val sigma = FloatArray(32) { i -> qs[i] * (if (i == 0) SQRT0_5 else 1f) * CHANNEL_WEIGHT[3] * decodeInvQuant }
    return color to sigma
}

/** libjxl's `FastCosf`: range reduction, a short polynomial on x/4 and two angle doublings. */
private fun fastCos(x: Float): Float {
    val pi2 = PI_F * 2f
    val npi2 = floor(x * (0.5f / PI_F)) * pi2
    val xmod = x - npi2
    val xpi = min(xmod, pi2 - xmod)
    val above = xpi >= PI_F / 2f
    val xh = if (above) PI_F - xpi else xpi
    val xs = xh * 0.25f
    val x2 = xs * xs
    val x4 = x2 * x2
    val pre = Math.fma(x4, 0.06960438f, Math.fma(x2, -0.84087373f, 1.68179268f))
    val s1 = Math.fma(pre, pre, -1.414213562f)
    val s2 = Math.fma(s1, s1, -1f)
    return if (above) -s2 else s2
}

/** libjxl's `FastErff`, `1 - 1/(1 + ax + bx^2 + cx^3 + dx^4)^4` with recomputed constants. */
private fun fastErf(x: Float): Float {
    val ax = abs(x)
    val d1 = Math.fma(ax, 7.77394369e-02f, 2.05260015e-04f)
    val d2 = Math.fma(d1, ax, 2.32120216e-01f)
    val d3 = Math.fma(d2, ax, 2.77820801e-01f)
    val d4 = Math.fma(d3, ax, 1f)
    val d5 = d4 * d4
    val inv = 1f / d5
    val r = Math.fma(-inv, inv, 1f)
    return if (x <= 0f) -r else r
}

private val IDCT_MULTIPLIERS = FloatArray(32) { PI_F / 32 * it }

/** `ContinuousIDCT`: the cosine interpolation of 32 coefficients at `t` in `0..31`, in four lanes as NEON sums them. */
private fun continuousIdct(dct: FloatArray, t: Float): Float {
    val lanes = FloatArray(4)
    val th = t + 0.5f
    for (i in 0 until 32) {
        val local = dct[i] * fastCos(IDCT_MULTIPLIERS[i] * th)
        lanes[i and 3] = Math.fma(SQRT2, local, lanes[i and 3])
    }
    return (lanes[0] + lanes[1]) + (lanes[2] + lanes[3])
}

private class JxlSplineSegment(
    val cx: Float, val cy: Float, val color: FloatArray, val invSigma: Float, val sigmaOver4TimesIntensity: Float,
    val maxDistance: Float, val y0: Int, val y1: Int,
)

/** `DrawCentripetalCatmullRomSpline`: 16 points per span between control points. */
private fun catmullRom(input: List<Pair<Float, Float>>): List<Pair<Float, Float>> {
    if (input.size == 1) return input
    val px = ArrayList<Float>()
    val py = ArrayList<Float>()
    px += input[0].first + (input[0].first - input[1].first); py += input[0].second + (input[0].second - input[1].second)
    for (p in input) { px += p.first; py += p.second }
    val n = input.size
    px += input[n - 1].first + (input[n - 1].first - input[n - 2].first)
    py += input[n - 1].second + (input[n - 1].second - input[n - 2].second)
    val out = ArrayList<Pair<Float, Float>>()
    for (start in 0 until px.size - 3) {
        out += px[start + 1] to py[start + 1]
        val d = FloatArray(3)
        val t = FloatArray(4)
        for (k in 0 until 3) {
            d[k] = sqrt(Math.hypot((px[start + k + 1] - px[start + k]).toDouble(), (py[start + k + 1] - py[start + k]).toDouble()).toFloat())
            t[k + 1] = t[k] + d[k]
        }
        for (i in 1 until 16) {
            val tt = Math.fma(i.toFloat() / 16, d[1], d[0])
            val ax = FloatArray(3)
            val ay = FloatArray(3)
            for (k in 0 until 3) {
                val f = (tt - t[k]) / d[k]
                ax[k] = px[start + k] + f * (px[start + k + 1] - px[start + k])
                ay[k] = py[start + k] + f * (py[start + k + 1] - py[start + k])
            }
            val bx = FloatArray(2)
            val by = FloatArray(2)
            for (k in 0 until 2) {
                val f = (tt - t[k]) / (d[k] + d[k + 1])
                bx[k] = ax[k] + f * (ax[k + 1] - ax[k])
                by[k] = ay[k] + f * (ay[k + 1] - ay[k])
            }
            val f = (tt - t[1]) / d[1]
            out += (bx[0] + f * (bx[1] - bx[0])) to (by[0] + f * (by[1] - by[0]))
        }
    }
    out += px[px.size - 2] to py[py.size - 2]
    return out
}

/** `ForEachEquallySpacedPoint`: one point per pixel of arc length, with the distance from the previous one. */
private fun equallySpaced(points: List<Pair<Float, Float>>): List<Triple<Float, Float, Float>> {
    val out = ArrayList<Triple<Float, Float, Float>>()
    var cx = points[0].first
    var cy = points[0].second
    out += Triple(cx, cy, 1f)
    var next = 0
    while (next < points.size) {
        var prevX = cx
        var prevY = cy
        var fromPrev = 0f
        while (true) {
            if (next == points.size) {
                out += Triple(prevX, prevY, fromPrev)
                return out
            }
            val dx = points[next].first - prevX
            val dy = points[next].second - prevY
            val toNext = sqrt(Math.fma(dx, dx, dy * dy))
            if (fromPrev + toNext >= 1f) {
                val f = (1f - fromPrev) / toNext
                cx = prevX + f * dx
                cy = prevY + f * dy
                out += Triple(cx, cy, 1f)
                break
            }
            fromPrev += toNext
            prevX = points[next].first
            prevY = points[next].second
            next++
        }
    }
    return out
}

/**
 * Add [splines] to the first three float planes (`w x h`, samples in `0..1`) the way libjxl's spline
 * stage does. Splines with coinciding successive control points are skipped, as libjxl refuses them.
 */
internal fun jxlDrawSplines(planes: Array<FloatArray>, w: Int, h: Int, splines: List<JxlSpline>, adjustment: Int) {
    val segments = ArrayList<JxlSplineSegment>()
    for (s in splines) {
        val (color, sigma) = dequantized(s, adjustment)
        val pts = s.points.map { cRound(it.first) to cRound(it.second) }
        if (pts.zipWithNext().any { it.first == it.second }) continue
        val drawn = equallySpaced(catmullRom(pts))
        val arcLength = (drawn.size - 2) * 1f + drawn.last().third
        if (arcLength <= 0f) continue
        val invArc = 1f / arcLength
        for ((k, p) in drawn.withIndex()) {
            val progress = min(1f, (k * 1f) * invArc)
            val col = FloatArray(3) { continuousIdct(color[it], 31 * progress) }
            val sg = continuousIdct(sigma, 31 * progress)
            val intensity = p.third
            if (!(sg.isFinite() && sg != 0f && (1f / sg).isFinite() && intensity.isFinite())) continue
            var maxColor = 0.01f
            for (c in 0 until 3) maxColor = max(maxColor, abs(col[c] * intensity))
            val md = sqrt(-2f * sg * sg * Math.fma(ln(0.1f), DISTANCE_EXP, -ln(maxColor)))
            val y0 = max(llround(p.second - md), 0L).toInt()
            val y1 = min(llround(p.second + md) + 1, h.toLong()).toInt()
            if (y1 <= y0) continue
            segments += JxlSplineSegment(p.first, p.second, col, 1f / sg, 0.25f * sg * intensity, md, y0, y1)
        }
    }
    for (seg in segments) {
        val start = llround(seg.cx - seg.maxDistance)
        val end = llround(seg.cx + seg.maxDistance)
        if (end < 0 || start >= w) continue
        val sx0 = max(0L, start).toInt()
        val sx1 = min(w.toLong(), end + 1).toInt()
        for (y in seg.y0 until seg.y1) {
            val dy = y - seg.cy
            for (x in sx0 until sx1) {
                val dx = x.toFloat() - seg.cx
                val dist = sqrt(Math.fma(dx, dx, dy * dy))
                val f = fastErf(Math.fma(dist, 0.5f, 0.353553391f) * seg.invSigma) -
                    fastErf(Math.fma(dist, 0.5f, -0.353553391f) * seg.invSigma)
                val local = seg.sigmaOver4TimesIntensity * (f * f)
                val i = y * w + x
                for (c in 0 until 3) planes[c][i] = Math.fma(seg.color[c], local, planes[c][i])
            }
        }
    }
}
