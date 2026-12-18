@file:afield.runtime.completion.CompletionCategory("Imaging")

package afield.media.image

/**
 * The loop filters of a JPEG XL frame, `Gaborish` and `EPF`, as libjxl's render pipeline runs them
 * on a modular (lossless) frame: on the first three channels as floats (`v / maxval`), at frame
 * resolution, before upsampling and splines. Followed from libjxl v0.12.0
 * `lib/jxl/render_pipeline/stage_gaborish.cc`, `stage_epf.cc`, `lib/jxl/loop_filter.cc` and
 * `lib/jxl/epf.h` (BSD-3-Clause, Copyright the JPEG XL Project Authors), with the default
 * (non-custom) weights a `jxl_from_tree` header writes.
 *
 * Every stage reads its input with libjxl's `Mirror` at the image edges, and the arithmetic keeps
 * libjxl's float order and fused multiply-adds so that `djxl`'s samples come out exactly. EPF
 * divides by its weight sum exactly (`1 / w`, then a multiply): with NEON's 8-bit `vrecpe` estimate
 * instead, none of the gallery's six EPF pieces matched `djxl` 0.12.0 on Apple silicon.
 */
internal object JxlLoopFilters {
    // LoopFilter defaults: gab_*_weight1 = 1.1 * 0.104699568, gab_*_weight2 = 1.1 * 0.055680538.
    private val gabW1 = (1.1 * 0.104699568f).toFloat()
    private val gabW2 = (1.1 * 0.055680538f).toFloat()
    private val epfChannelScale = floatArrayOf(40f, 5f, 3.5f)
    private const val EPF_PASS2_SIGMA_SCALE = 6.5f
    private val epfBorderSadMul = 0.6666666666666666.toFloat()
    // epf.h: kInvSigmaNum, divided by LoopFilter.epf_sigma_for_modular (1.0 for jxl_from_tree).
    private const val INV_SIGMA = -1.1715728752538099024f

    private fun mirror(x: Int, size: Int): Int {
        var v = x
        while (v < 0 || v >= size) v = if (v < 0) -v - 1 else 2 * size - 1 - v
        return v
    }

    /** The 3x3 Gaborish smoothing of channels 0..2 of [p] (`w` by `h`), in place. */
    fun gaborish(p: Array<FloatArray>, w: Int, h: Int) {
        val div = 1f + 4f * (gabW1 + gabW2)
        val mul = 1f / div
        val w0 = 1f * mul
        val w1 = gabW1 * mul
        val w2 = gabW2 * mul
        val xs = IntArray(w + 2) { mirror(it - 1, w) }
        for (c in 0 until 3) {
            val src = p[c]
            val out = FloatArray(w * h)
            for (y in 0 until h) {
                val rt = mirror(y - 1, h) * w
                val rm = y * w
                val rb = mirror(y + 1, h) * w
                for (x in 0 until w) {
                    val xl = xs[x]
                    val xr = xs[x + 2]
                    val sum0 = src[rm + x]
                    val sum1 = (src[rm + xl] + src[rm + xr]) + (src[rt + x] + src[rb + x])
                    val sum2 = (src[rt + xl] + src[rt + xr]) + (src[rb + xl] + src[rb + xr])
                    out[rm + x] = Math.fma(sum2, w2, Math.fma(sum1, w1, sum0 * w0))
                }
            }
            p[c] = out
        }
    }

    /** EPF with [iters] passes (1 or 2 run stage One, 2 adds stage Two, 3 adds stage Zero first). */
    fun epf(p: Array<FloatArray>, w: Int, h: Int, iters: Int) {
        if (iters >= 3) epf0(p, w, h)
        if (iters >= 1) epf1(p, w, h)
        if (iters >= 2) epf2(p, w, h)
    }

    private fun invSigma(x: Int, y: Int, sm: Float): Float {
        val bsm = sm * epfBorderSadMul
        val border = y % 8 == 0 || y % 8 == 7 || x % 8 == 0 || x % 8 == 7
        return INV_SIGMA * (if (border) bsm else sm)
    }

    private fun weight(sad: Float, invSigma: Float): Float = maxOf(Math.fma(sad, invSigma, 1f), 0f)

    /** Stage One: a plus-shaped kernel whose weights compare 3x3 plus-shaped neighbourhoods. */
    private fun epf1(p: Array<FloatArray>, w: Int, h: Int) {
        val out = Array(3) { FloatArray(w * h) }
        val sm = 1.65f
        val xm = IntArray(w + 4) { mirror(it - 2, w) }
        val ym = IntArray(h + 4) { mirror(it - 2, h) }
        for (y in 0 until h) for (x in 0 until w) {
            fun at(c: Int, dx: Int, dy: Int): Float = p[c][ym[y + dy + 2] * w + xm[x + dx + 2]]
            var sad0 = 0f
            var sad1 = 0f
            var sad2 = 0f
            var sad3 = 0f
            for (c in 0 until 3) {
                // pIJ is the pixel at (x + I - 2, y + J - 2), as stage_epf.cc names them.
                val p20 = at(c, 0, -2)
                val p21 = at(c, 0, -1)
                val p11 = at(c, -1, -1)
                val p31 = at(c, 1, -1)
                val p02 = at(c, -2, 0)
                val p12 = at(c, -1, 0)
                val p22 = at(c, 0, 0)
                val p32 = at(c, 1, 0)
                val p42 = at(c, 2, 0)
                val p13 = at(c, -1, 1)
                val p23 = at(c, 0, 1)
                val p33 = at(c, 1, 1)
                val p24 = at(c, 0, 2)
                var s0 = Math.abs(p20 - p21)
                var s1 = Math.abs(p11 - p21)
                var s2 = Math.abs(p31 - p21)
                s1 += Math.abs(p02 - p12)
                s0 += Math.abs(p11 - p12)
                var t = Math.abs(p12 - p22)
                s1 += t
                s2 += t
                t = Math.abs(p22 - p21)
                var s3 = t
                s0 += t
                s0 += Math.abs(p31 - p32)
                t = Math.abs(p22 - p32)
                s1 += t
                s2 += t
                s2 += Math.abs(p42 - p32)
                s3 += Math.abs(p13 - p12)
                t = Math.abs(p22 - p23)
                s0 += t
                s3 += t
                s1 += Math.abs(p13 - p23)
                s2 += Math.abs(p33 - p23)
                s3 += Math.abs(p33 - p32)
                s3 += Math.abs(p24 - p23)
                val scale = epfChannelScale[c]
                sad0 = Math.fma(s0, scale, sad0)
                sad1 = Math.fma(s1, scale, sad1)
                sad2 = Math.fma(s2, scale, sad2)
                sad3 = Math.fma(s3, scale, sad3)
            }
            val inv = invSigma(x, y, sm)
            accumulate(p, out, w, x, y, xm, ym, floatArrayOf(sad0, sad1, sad2, sad3), inv)
        }
        for (c in 0 until 3) p[c] = out[c]
    }

    /** Stage Two: the same plus-shaped kernel, weighted by the difference of single pixels. */
    private fun epf2(p: Array<FloatArray>, w: Int, h: Int) {
        val out = Array(3) { FloatArray(w * h) }
        val sm = (EPF_PASS2_SIGMA_SCALE * 1.65).toFloat()
        val xm = IntArray(w + 4) { mirror(it - 2, w) }
        val ym = IntArray(h + 4) { mirror(it - 2, h) }
        val sads = FloatArray(4)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            for ((k, d) in PLUS.withIndex()) {
                val j = ym[y + d[1] + 2] * w + xm[x + d[0] + 2]
                var sad = Math.abs(p[0][j] - p[0][i]) * epfChannelScale[0]
                sad = Math.fma(Math.abs(p[1][j] - p[1][i]), epfChannelScale[1], sad)
                sad = Math.fma(Math.abs(p[2][j] - p[2][i]), epfChannelScale[2], sad)
                sads[k] = sad
            }
            accumulate(p, out, w, x, y, xm, ym, sads, invSigma(x, y, sm))
        }
        for (c in 0 until 3) p[c] = out[c]
    }

    /** Stage Zero (only with `EPF 3`; no gallery piece uses it, so no `djxl` comparison covers it): a 5x5 plus of twelve neighbours, each weighted by a 3x3-plus SAD. */
    private fun epf0(p: Array<FloatArray>, w: Int, h: Int) {
        val out = Array(3) { FloatArray(w * h) }
        val sm = (0.9f * 1.65).toFloat()
        val xm = IntArray(w + 6) { mirror(it - 3, w) }
        val ym = IntArray(h + 6) { mirror(it - 3, h) }
        val offs = arrayOf(
            intArrayOf(-2, 0), intArrayOf(-1, -1), intArrayOf(-1, 0), intArrayOf(-1, 1), intArrayOf(0, -2), intArrayOf(0, -1),
            intArrayOf(0, 1), intArrayOf(0, 2), intArrayOf(1, -1), intArrayOf(1, 0), intArrayOf(1, 1), intArrayOf(2, 0),
        )
        // plus_off, {row, column} like offs.
        val plus5 = arrayOf(intArrayOf(0, 0), intArrayOf(-1, 0), intArrayOf(0, -1), intArrayOf(1, 0), intArrayOf(0, 1))
        for (y in 0 until h) for (x in 0 until w) {
            fun at(c: Int, dx: Int, dy: Int): Float = p[c][ym[y + dy + 3] * w + xm[x + dx + 3]]
            val inv = invSigma(x, y, sm)
            var wsum = 1f
            val acc = FloatArray(3) { at(it, 0, 0) }
            for (o in offs) {
                // offs are {row, column} in stage_epf.cc.
                var sad = 0f
                for (c in 0 until 3) {
                    var s = 0f
                    for (q in plus5) s += Math.abs(at(c, q[1], q[0]) - at(c, q[1] + o[1], q[0] + o[0]))
                    sad = Math.fma(s, epfChannelScale[c], sad)
                }
                val wt = weight(sad, inv)
                wsum += wt
                for (c in 0 until 3) acc[c] = Math.fma(wt, at(c, o[1], o[0]), acc[c])
            }
            val r = 1f / wsum
            for (c in 0 until 3) out[c][y * w + x] = acc[c] * r
        }
        for (c in 0 until 3) p[c] = out[c]
    }

    // Top, left, right, bottom: the order AddPixel is called in.
    private val PLUS = arrayOf(intArrayOf(0, -1), intArrayOf(-1, 0), intArrayOf(1, 0), intArrayOf(0, 1))

    private fun accumulate(
        p: Array<FloatArray>, out: Array<FloatArray>, w: Int, x: Int, y: Int,
        xm: IntArray, ym: IntArray, sads: FloatArray, inv: Float,
    ) {
        val pad = (xm.size - w) / 2
        val i = y * w + x
        var wsum = 1f
        var X = p[0][i]
        var Y = p[1][i]
        var B = p[2][i]
        for (k in 0 until 4) {
            val d = PLUS[k]
            val j = ym[y + d[1] + pad] * w + xm[x + d[0] + pad]
            val wt = weight(sads[k], inv)
            wsum += wt
            X = Math.fma(wt, p[0][j], X)
            Y = Math.fma(wt, p[1][j], Y)
            B = Math.fma(wt, p[2][j], B)
        }
        val r = 1f / wsum
        out[0][i] = X * r
        out[1][i] = Y * r
        out[2][i] = B * r
    }
}
