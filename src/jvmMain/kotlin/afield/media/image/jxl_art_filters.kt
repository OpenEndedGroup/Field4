@file:afield.runtime.completion.CompletionCategory("Imaging")

package afield.media.image

import kotlin.math.max
import kotlin.math.min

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

/** The frame's colour transform, `XYB` or `CbYCr` in the tree header. */
enum class JxlColorTransform {
    /** The channels are RGB (after any `RCT`). */
    None,
    /** The channels are libjxl's perceptual XYB, stored as Y, X and B-Y and scaled by `XYBFactors`. */
    XYB,
    /** The channels are Cb, Y and Cr (full-range BT.601, JFIF). */
    YCbCr,
}

/**
 * The colour stages of libjxl's render pipeline: integer samples to floats (`dec_modular.cc`,
 * `ModularImageToDecodedRect`), and the YCbCr and XYB stages (`stage_ycbcr.cc`, `stage_xyb.cc` with
 * `dec_xyb-inl.h`'s `XybToRgb`), then sRGB encoding (`stage_from_linear.cc`). libjxl v0.12.0,
 * BSD-3-Clause, Copyright the JPEG XL Project Authors.
 */
internal object JxlColorStages {
    /**
     * libjxl's dequantisation factors for XYB: `1 / factor`, stored in the frame as a half float of
     * `128 / factor` (`DequantMatricesSetCustomDC`). `jxl_from_tree`'s defaults are 65536, 4096 and 4096.
     */
    fun xybDequant(factors: FloatArray): FloatArray = FloatArray(3) {
        val dc = 1f / factors[it]
        java.lang.Float.float16ToFloat(java.lang.Float.floatToFloat16(dc * 128f)) * (1f / 128f)
    }

    /** Modular channels to float planes: XYB is stored as Y, X, B-Y; everything else is `v / maxval`. */
    fun toFloat(ints: Array<IntArray>, nc: Int, ct: JxlColorTransform, maxFactor: Float, xybFactors: FloatArray): Array<FloatArray> {
        if (ct != JxlColorTransform.XYB || nc < 3) return Array(nc) { c -> FloatArray(ints[c].size) { ints[c][it] * maxFactor } }
        val q = xybDequant(xybFactors)
        val y = ints[0]
        return Array(nc) { c ->
            when (c) {
                0 -> FloatArray(y.size) { ints[1][it] * q[0] }
                1 -> FloatArray(y.size) { y[it] * q[1] }
                2 -> FloatArray(y.size) { (ints[2][it] + y[it]) * q[2] }
                else -> FloatArray(y.size) { ints[c][it] * maxFactor }
            }
        }
    }

    /** Cb, Y, Cr to R, G, B in place. */
    fun yCbCrToRgb(p: Array<FloatArray>) {
        val c128 = 128.0f / 255
        val crcr = 1.402f
        val cgcb = -0.114f * 1.772f / 0.587f
        val cgcr = -0.299f * 1.402f / 0.587f
        val cbcb = 1.772f
        val (p0, p1, p2) = Triple(p[0], p[1], p[2])
        for (i in p0.indices) {
            val y = p1[i] + c128
            val cb = p0[i]
            val cr = p2[i]
            p0[i] = Math.fma(crcr, cr, y)
            p1[i] = Math.fma(cgcr, cr, Math.fma(cgcb, cb, y))
            p2[i] = Math.fma(cbcb, cb, y)
        }
    }

    private val inverseOpsin = floatArrayOf(
        11.031566901960783f, -9.866943921568629f, -0.16462299647058826f,
        -3.254147380392157f, 4.418770392156863f, -0.16462299647058826f,
        -3.6588512862745097f, 2.7129230470588235f, 1.9459282392156863f,
    )
    private const val OPSIN_BIAS = 0.0037930732552754493f

    /**
     * XYB to sRGB in place: the inverse opsin transform to linear light (intensity target 255), then
     * libjxl's sRGB encoding `TF_SRGB::EncodedFromDisplay`. (Its `FastLinearToSRGB`, which
     * libjxl uses without `JXL_HIGH_PRECISION`, matched neither XYB piece of the gallery against
     * Homebrew's `djxl` 0.12.0; this one matches both, as exact division does for EPF.)
     */
    fun xybToSrgb(p: Array<FloatArray>) {
        val negBias = -OPSIN_BIAS
        val biasCbrt = Math.cbrt(negBias.toDouble()).toFloat()
        // InitSIMDInverseMatrix scales by 255 / intensity target, which jxl_from_tree leaves at 255.
        val m = FloatArray(9) { inverseOpsin[it] * (255.0f / 255f) }
        val (p0, p1, p2) = Triple(p[0], p[1], p[2])
        for (i in p0.indices) {
            val ox = p0[i]
            val oy = p1[i]
            val gr = (oy + ox) - biasCbrt
            val gg = (oy - ox) - biasCbrt
            val gb = p2[i] - biasCbrt
            val mr = Math.fma(gr * gr, gr, negBias)
            val mg = Math.fma(gg * gg, gg, negBias)
            val mb = Math.fma(gb * gb, gb, negBias)
            var r = m[0] * mr
            var g = m[3] * mr
            var b = m[6] * mr
            r = Math.fma(m[1], mg, r); g = Math.fma(m[4], mg, g); b = Math.fma(m[7], mg, b)
            r = Math.fma(m[2], mb, r); g = Math.fma(m[5], mb, g); b = Math.fma(m[8], mb, b)
            p0[i] = srgbEncode(r)
            p1[i] = srgbEncode(g)
            p2[i] = srgbEncode(b)
        }
    }

    private val srgbP = floatArrayOf(-5.135152395e-04f, 5.287254571e-03f, 3.903842876e-01f, 1.474205315e+00f, 7.352629620e-01f)
    private val srgbQ = floatArrayOf(1.004519624e-02f, 3.036675394e-01f, 1.340816930e+00f, 9.258482155e-01f, 2.424867759e-02f)

    /** `TF_SRGB::EncodedFromDisplay`: a rational polynomial in `sqrt(x)`, odd-symmetric. */
    fun srgbEncode(v: Float): Float {
        val x = Math.abs(v)
        val mag = if (x > 0.0031308f) {
            val s = Math.sqrt(x.toDouble()).toFloat()
            var yp = srgbP[4]
            var yq = srgbQ[4]
            for (k in 3 downTo 0) { yp = Math.fma(yp, s, srgbP[k]); yq = Math.fma(yq, s, srgbQ[k]) }
            yp / yq
        } else x * 12.92f
        return Math.copySign(mag, v)
    }
}

/**
 * `Noise`: libjxl's synthetic grain, added after upsampling and splines (v0.12.0 `dec_noise.cc`,
 * `render_pipeline/stage_noise.cc`, `xorshift128plus-inl.h`, BSD-3-Clause and MIT, Copyright the
 * JPEG XL Project Authors). Each group fills three planes with uniform floats in `[1, 2)` from a
 * xorshift128+ generator seeded by the group's position, the planes are high-passed with a 5x5
 * kernel, and the result is scaled by a strength looked up from the 8-point `Noise` table at each
 * pixel's intensity. As in libjxl the stage treats channels 0..2 as X, Y and B even when they are
 * RGB, so on an RGB picture the grain is tinted.
 */
internal object JxlNoise {
    /** The `Noise` values as the frame stores them: ten bits, `round(v * 1024) / 1024`, at most 1023/1024. */
    fun quantise(lut: FloatArray): FloatArray = FloatArray(8) {
        val v = min(max(lut[it], 0f), 1023.4999f / 1024f)
        Math.round(v * 1024f) / 1024f
    }

    private fun splitMix64(z0: Long): Long {
        var z = z0
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    /** Xorshift128Plus with 8 lanes, seeded as in libjxl's four-seed constructor. */
    private class Rng(seed1: Int, seed2: Int, seed3: Int, seed4: Int) {
        val s0 = LongArray(8)
        val s1 = LongArray(8)
        init {
            val golden = -0x61c8864680b583ebL
            s0[0] = splitMix64(((seed1.toLong() and 0xffffffffL) shl 32) + (seed2.toLong() and 0xffffffffL) + golden)
            s1[0] = splitMix64(((seed3.toLong() and 0xffffffffL) shl 32) + (seed4.toLong() and 0xffffffffL) + golden)
            for (i in 1 until 8) { s0[i] = splitMix64(s0[i - 1]); s1[i] = splitMix64(s1[i - 1]) }
        }
        /** 16 random 32-bit words: each 64-bit output split low half first (the memcpy on a little-endian machine). */
        fun fill(out: IntArray) {
            for (i in 0 until 8) {
                var a = s0[i]
                val b = s1[i]
                val bits = a + b
                s0[i] = b
                a = a xor (a shl 23)
                out[2 * i] = bits.toInt()
                out[2 * i + 1] = (bits ushr 32).toInt()
                a = a xor (b xor ((a ushr 18) xor (b ushr 5)))
                s1[i] = a
            }
        }
    }

    private fun bitsToFloat(b: Int): Float = java.lang.Float.intBitsToFloat((b ushr 9) or 0x3F800000)

    /** RandomImage: rows of whole 16-float batches, then one more batch for the rest of the row. */
    private fun randomRect(rng: Rng, plane: FloatArray, stride: Int, x0: Int, y0: Int, w: Int, h: Int) {
        val batch = IntArray(16)
        for (y in 0 until h) {
            val row = (y0 + y) * stride + x0
            var x = 0
            while (x + 16 < w) {
                rng.fill(batch)
                for (i in 0 until 16) plane[row + x + i] = bitsToFloat(batch[i])
                x += 16
            }
            rng.fill(batch)
            var k = 0
            while (x < w) { plane[row + x] = bitsToFloat(batch[k++]); x++ }
        }
    }

    private fun mirror(x: Int, size: Int): Int {
        var v = x
        while (v < 0 || v >= size) v = if (v < 0) -v - 1 else 2 * size - 1 - v
        return v
    }

    /** Add the grain to channels 0..2 of [p], `w` by `h`, a frame cut into groups of [groupDim]. */
    fun add(p: Array<FloatArray>, w: Int, h: Int, groupDim: Int, lutIn: FloatArray) {
        val lut = quantise(lutIn)
        if (lut.none { Math.abs(it) > 1e-3f }) return
        val rnd = Array(3) { FloatArray(w * h) }
        val gx = (w + groupDim - 1) / groupDim
        val gy = (h + groupDim - 1) / groupDim
        for (j in 0 until gy) for (i in 0 until gx) {
            val x0 = i * groupDim
            val y0 = j * groupDim
            // Random3Planes(visible_frame_index, nonvisible_frame_index, x0, y0); FrameDecoder counts the
            // frame before decoding it, so a single-frame picture is visible frame 1.
            val rng = Rng(1, 0, x0, y0)
            for (c in 0 until 3) randomRect(rng, rnd[c], w, x0, y0, min(groupDim, w - x0), min(groupDim, h - y0))
        }
        // ConvolveNoiseStage: 4 * (1 - box), mirrored at the frame edges.
        val conv = Array(3) { FloatArray(w * h) }
        val xm = IntArray(w + 4) { mirror(it - 2, w) }
        val ym = IntArray(h + 4) { mirror(it - 2, h) }
        val k16 = 0.16.toFloat()
        val k384 = (-3.84).toFloat()
        for (c in 0 until 3) {
            val src = rnd[c]
            for (y in 0 until h) {
                val r = IntArray(5) { ym[y + it] * w }
                for (x in 0 until w) {
                    var others = 0f
                    for (d in -2..2) {
                        val xx = xm[x + d + 2]
                        others += src[r[0] + xx]
                        others += src[r[1] + xx]
                        others += src[r[3] + xx]
                        others += src[r[4] + xx]
                    }
                    others += src[r[2] + xm[x]]
                    others += src[r[2] + xm[x + 1]]
                    others += src[r[2] + xm[x + 3]]
                    others += src[r[2] + xm[x + 4]]
                    conv[c][y * w + x] = Math.fma(others, k16, src[r[2] + x] * k384)
                }
            }
        }
        // AddNoiseStage, with the default colour correlation (Y to X 0, Y to B 1).
        val norm = 0.22f
        val rgCorr = 0.9921875f
        val rgNCorr = 0.0078125f
        val (px, py, pb) = Triple(p[0], p[1], p[2])
        for (i in 0 until w * h) {
            val vx = px[i]
            val vy = py[i]
            val sg = strength(lut, (vy - vx) * 0.5f)
            val sr = strength(lut, (vy + vx) * 0.5f)
            val nr = conv[0][i] * norm
            val ng = conv[1][i] * norm
            val nc = conv[2][i] * norm
            val red = sr * Math.fma(rgNCorr, nr, rgCorr * nc)
            val green = sg * Math.fma(rgNCorr, ng, rgCorr * nc)
            val rg = red + green
            px[i] = Math.fma(0f, rg, red - green) + vx
            py[i] = vy + rg
            pb[i] = Math.fma(1f, rg, pb[i])
        }
    }

    /** StrengthEvalLut, clamped to `0..1`. */
    private fun strength(lut: FloatArray, v: Float): Float {
        val scaled = max(0f, v * 6f)
        var fl = Math.floor(scaled.toDouble()).toFloat()
        var frac = scaled - fl
        if (scaled >= 7f) { fl = 6f; frac = 1f }
        val k = fl.toInt()
        val low = lut[k]
        val hi = lut[k + 1]
        return min(max(Math.fma(hi - low, frac, low), 0f), 1f)
    }
}
