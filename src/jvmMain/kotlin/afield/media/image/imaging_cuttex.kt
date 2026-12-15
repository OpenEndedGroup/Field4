@file:afield.runtime.completion.CompletionCategory("Imaging")

package afield.media.image

import afield.geometry.path.FLine
import afield.geometry.path.polylineFrom
import afield.graphics.render.color
import afield.math.linalg.Vec2
import afield.math.linalg.Vec4
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * An image stored as a few hundred anisotropic Gaussian kernels, each optionally clipped by a
 * **cut line**, fitted to a reference picture by gradient descent.
 *
 * After CutTex (arXiv:2612.07945, CC BY 4.0), which stores a mesh's colour as heat kernels on the
 * surface and adds a learned cut per kernel so text, barcodes and hard edges stay sharp. This file
 * is the 2D, image-plane version of the method, written from the paper's description (not its
 * code): the surface is the plane, so a heat kernel is an ordinary elliptical Gaussian.
 *
 * Each kernel has a centre, two log-scales and a rotation (its ellipse), an RGB colour, a *virtual
 * height* `h` and a cut line given by a normal angle `phi` and an offset `o`. Its weight at a point
 * `p`, with `d = p - centre` and `n = (cos phi, sin phi)`, is
 *
 * ```text
 * w(p) = exp(-q(d)/2) * sigmoid((n.d + o) / tau) * exp(h)
 * ```
 *
 * and the picture is the normalized blend `sum(w_i c_i) / sum(w_i)`. The sigmoid keeps the side of
 * the line that `n` points into; `tau` is its softness in pixels, annealed during the fit so the
 * gradient can find the line first and the edge is crisp at the end. `exp(h)` is the virtual
 * height: where two kernels overlap, the higher one dominates. With `cuts = false` the sigmoid is
 * dropped, which is the plain normalized-Gaussian (HKTex-like) baseline at the same kernel count.
 *
 * The gradient is analytic (`CutTexTest` checks it against finite differences), and the optimizer
 * is Adam with a per-parameter step size, because positions are in pixels and angles in radians.
 *
 * ```kotlin
 * val card = cutTexTestCard(96, 96)
 * val fit = card.fitCutTex(CutTexOptions(kernels = 256))
 * showImgGrid("reference" to card, "kernels" to fit.render(), columns = 2)
 * ```
 */

/** Values per kernel in [CutTexFit.params]: cx, cy, log sx, log sy, theta, r, g, b, h, phi, o. */
const val CUTTEX_STRIDE = 11

/**
 * How [fitCutTex] runs.
 *
 * @property kernels how many kernels; they start on a jittered grid.
 * @property iterations Adam steps.
 * @property cuts `false` drops the cut lines (the HKTex-like baseline).
 * @property heights `true` also learns the virtual heights. Off by default: on the hard-edged
 *   test card they cost 3.8 dB of PSNR for 0.5 dB in the edge band (see `CutTexTest` and `dev_docs/CUTTEX.md`).
 * @property tauStart cut softness in pixels at the first step.
 * @property tauEnd cut softness at the last step, and the one [CutTexFit.render] uses.
 * @property learningRate a global multiplier on the per-parameter step sizes. 0.25 was the best of
 *   1, 0.5, 0.25 and 0.1 for both the cut and the no-cut fit on the test card; at 1 the no-cut fit
 *   diverges after about 200 steps.
 * @property seed jitter seed; the fit is deterministic given it.
 */
data class CutTexOptions(
    val kernels: Int = 256,
    val iterations: Int = 800,
    val cuts: Boolean = true,
    val heights: Boolean = false,
    val tauStart: Double = 1.5,
    val tauEnd: Double = 0.25,
    val learningRate: Double = 0.25,
    val seed: Int = 1,
)

/**
 * A fitted kernel image.
 *
 * @property width reference width in pixels.
 * @property height reference height in pixels.
 * @property params [CUTTEX_STRIDE] values per kernel, see [CUTTEX_STRIDE].
 * @property options what the fit ran with.
 * @property losses mean squared error per step, ready for `showSignals("loss" to fit.losses)`.
 */
class CutTexFit(
    val width: Int,
    val height: Int,
    val params: DoubleArray,
    val options: CutTexOptions,
    val losses: List<Double>,
) {
    /** Number of kernels. */
    val kernelCount: Int get() = params.size / CUTTEX_STRIDE

    /**
     * The kernels rendered at [scale] times the reference resolution (kernels are continuous, so
     * a larger scale is a sharper enlargement, not a resample), with cut softness [tau] in
     * reference pixels.
     */
    fun render(scale: Double = 1.0, tau: Double = options.tauEnd): Img {
        val w = max(1, (width * scale).toInt()); val h = max(1, (height * scale).toInt())
        val acc = cutTexAccumulate(params, w, h, scale, tau, options.cuts)
        return Img(w, h, 3, acc.image())
    }

    /**
     * Every kernel as FLines in the coordinates [Img.drawFLines] expects (pixel centres on
     * integers, so half a pixel left and up of the fit's own pixel-corner coordinates): its one-sigma ellipse in the kernel's
     * colour and, when cuts are on, the part of its cut line inside two sigma, in white.
     */
    fun kernelFLines(): List<FLine> {
        val out = ArrayList<FLine>()
        for (k in 0 until kernelCount) {
            val b = k * CUTTEX_STRIDE
            val cx = params[b] - 0.5; val cy = params[b + 1] - 0.5
            val sx = exp(params[b + 2]); val sy = exp(params[b + 3]); val th = params[b + 4]
            val ct = cos(th); val st = sin(th)
            val pts = (0..32).map { i ->
                val a = i * 2 * Math.PI / 32
                val u = sx * cos(a); val v = sy * sin(a)
                Vec2((cx + ct * u - st * v).toFloat(), (cy + st * u + ct * v).toFloat())
            }
            val e = polylineFrom(pts)
            e.color = Vec4(params[b + 5].toFloat().coerceIn(0f, 1f), params[b + 6].toFloat().coerceIn(0f, 1f),
                params[b + 7].toFloat().coerceIn(0f, 1f), 1f)
            out += e
            if (options.cuts) {
                val phi = params[b + 9]; val o = params[b + 10]
                val nx = cos(phi); val ny = sin(phi)
                val r = 2 * max(sx, sy)
                if (abs(o) < r) {
                    // n.d = -o is the line; walk along its tangent, clipped to the 2-sigma disc
                    val px = cx - nx * o; val py = cy - ny * o
                    val half = sqrt(r * r - o * o)
                    val l = polylineFrom(listOf(Vec2((px + ny * half).toFloat(), (py - nx * half).toFloat()), Vec2((px - ny * half).toFloat(), (py + nx * half).toFloat())))
                    l.color = Vec4(1f, 1f, 1f, 1f)
                    out += l
                }
            }
        }
        return out
    }

    /** How many kernels have a cut line crossing their two-sigma disc. */
    val activeCuts: Int
        get() = if (!options.cuts) 0 else (0 until kernelCount).count { k ->
            val b = k * CUTTEX_STRIDE
            abs(params[b + 10]) < 2 * max(exp(params[b + 2]), exp(params[b + 3]))
        }
}

/**
 * Fits [CutTexOptions.kernels] kernels to this picture (RGB or gray, values `0..1`), see the file
 * overview. [onStep] is called every step with the step index and the fit so far; return `false`
 * to stop early. Use it to watch the fit converge.
 */
fun Img.fitCutTex(options: CutTexOptions = CutTexOptions(), onStep: ((Int, CutTexFit) -> Boolean)? = null): CutTexFit {
    val ref = toRgbArray()
    val w = width; val h = height
    val n = options.kernels
    require(n >= 1) { "kernels must be at least 1" }
    val p = cutTexInit(this, ref, n, options)
    // per-parameter step sizes: px, px, log, log, rad, colour x3, height, rad, px
    val spacing = sqrt(w * h / n.toDouble())
    val base = doubleArrayOf(0.02 * spacing, 0.02 * spacing, 0.02, 0.02, 0.03, 0.01, 0.01, 0.01, 0.005, 0.04, 0.02 * spacing)
    val m1 = DoubleArray(p.size); val m2 = DoubleArray(p.size)
    val grad = DoubleArray(p.size)
    val losses = ArrayList<Double>(options.iterations)
    val minLs = ln(0.3); val maxLs = ln(4 * spacing)
    for (it in 0 until options.iterations) {
        val t = if (options.iterations > 1) it / (options.iterations - 1.0) else 1.0
        val tau = options.tauStart * Math.pow(options.tauEnd / options.tauStart, t)
        val loss = cutTexLossAndGradient(p, ref, w, h, tau, options.cuts, grad)
        losses += loss
        val b1 = 0.9; val b2 = 0.999
        val c1 = 1 - Math.pow(b1, it + 1.0); val c2 = 1 - Math.pow(b2, it + 1.0)
        for (i in p.indices) {
            val slot = i % CUTTEX_STRIDE
            if (!options.cuts && (slot == 9 || slot == 10)) continue
            if (!options.heights && slot == 8) continue
            m1[i] = b1 * m1[i] + (1 - b1) * grad[i]
            m2[i] = b2 * m2[i] + (1 - b2) * grad[i] * grad[i]
            p[i] -= options.learningRate * base[slot] * (m1[i] / c1) / (sqrt(m2[i] / c2) + 1e-12)
            if (slot == 2 || slot == 3) p[i] = p[i].coerceIn(minLs, maxLs)
            if (slot == 8) p[i] = p[i].coerceIn(-8.0, 8.0)
        }
        if (onStep != null && !onStep(it, CutTexFit(w, h, p.copyOf(), options, losses.toList()))) break
    }
    return CutTexFit(w, h, p, options, losses)
}

/**
 * A hard-edged RGB test picture: barcode bars, a rotated square, a disc and a diagonal split, the
 * kind of content a plain Gaussian blend blurs.
 */
fun cutTexTestCard(width: Int = 96, height: Int = 96): Img = Img.generateRGB(width, height) { x, y ->
    val u = (x + 0.5) / width; val v = (y + 0.5) / height
    val bars = intArrayOf(1, 0, 1, 1, 0, 0, 1, 0, 1, 1, 1, 0, 0, 1, 0, 1)
    when {
        v < 0.28 -> if (bars[(u * bars.size).toInt().coerceIn(0, bars.size - 1)] == 1) Triple(0.08f, 0.08f, 0.1f) else Triple(0.95f, 0.94f, 0.9f)
        else -> {
            val dx = u - 0.3; val dy = v - 0.62
            val ca = cos(0.5); val sa = sin(0.5)
            val ru = ca * dx + sa * dy; val rv = -sa * dx + ca * dy
            val disc = (u - 0.72) * (u - 0.72) + (v - 0.62) * (v - 0.62) < 0.17 * 0.17
            when {
                abs(ru) < 0.14 && abs(rv) < 0.14 -> Triple(0.85f, 0.2f, 0.15f)
                disc -> Triple(0.15f, 0.35f, 0.85f)
                u + v > 1.55 -> Triple(0.95f, 0.8f, 0.2f)
                else -> Triple(0.95f, 0.94f, 0.9f)
            }
        }
    }
}

/**
 * PSNR of [this] against [reference] counted only on the reference's edge band: pixels within one
 * pixel of a reference pixel whose luma gradient exceeds a quarter of the largest. A blurred,
 * misplaced or ringing edge all score low here even when the flat regions are right, so this is
 * the number that says whether hard edges survived.
 */
fun Img.edgePsnr(reference: Img): Double {
    require(width == reference.width && height == reference.height) { "edgePsnr needs matching sizes" }
    val r = lumaArray(reference)
    fun gm(x: Int, y: Int): Double {
        val gx = r[y * width + min(x + 1, width - 1)] - r[y * width + max(x - 1, 0)]
        val gy = r[min(y + 1, height - 1) * width + x] - r[max(y - 1, 0) * width + x]
        return sqrt(gx * gx + gy * gy)
    }
    var maxG = 0.0
    for (y in 0 until height) for (x in 0 until width) maxG = max(maxG, gm(x, y))
    val edge = BooleanArray(width * height)
    for (y in 0 until height) for (x in 0 until width) if (gm(x, y) > 0.25 * maxG)
        for (yy in max(0, y - 1)..min(height - 1, y + 1)) for (xx in max(0, x - 1)..min(width - 1, x + 1)) edge[yy * width + xx] = true
    val a = toRgbArray(); val b = reference.toRgbArray()
    var s = 0.0; var n = 0
    for (i in 0 until width * height) if (edge[i]) for (c in 0 until 3) {
        val d = a[i * 3 + c].coerceIn(0.0, 1.0) - b[i * 3 + c]; s += d * d; n++
    }
    if (n == 0 || s == 0.0) return Double.POSITIVE_INFINITY
    return 10.0 * kotlin.math.log10(n / s)
}

// ---- internals ------------------------------------------------------------------------------

private fun Img.toRgbArray(): DoubleArray {
    val out = DoubleArray(width * height * 3)
    for (i in 0 until width * height) for (c in 0 until 3)
        out[i * 3 + c] = data[i * channels + if (channels >= 3) c else 0].toDouble()
    return out
}

private fun lumaArray(img: Img): DoubleArray {
    val rgb = img.toRgbArray()
    return DoubleArray(img.width * img.height) { 0.299 * rgb[it * 3] + 0.587 * rgb[it * 3 + 1] + 0.114 * rgb[it * 3 + 2] }
}

private fun cutTexInit(img: Img, ref: DoubleArray, n: Int, o: CutTexOptions): DoubleArray {
    val w = img.width; val h = img.height
    val rnd = Random(o.seed)
    val cols = max(1, Math.round(sqrt(n * w / h.toDouble())).toInt())
    val rows = (n + cols - 1) / cols
    val spacing = sqrt(w * h / n.toDouble())
    val luma = lumaArray(img)
    val p = DoubleArray(n * CUTTEX_STRIDE)
    for (k in 0 until n) {
        val b = k * CUTTEX_STRIDE
        val cx = ((k % cols) + 0.5 + 0.3 * (rnd.nextDouble() - 0.5)) * w / cols
        val cy = ((k / cols) + 0.5 + 0.3 * (rnd.nextDouble() - 0.5)) * h / rows
        val ix = cx.toInt().coerceIn(0, w - 1); val iy = cy.toInt().coerceIn(0, h - 1)
        p[b] = cx; p[b + 1] = cy
        p[b + 2] = ln(0.6 * spacing); p[b + 3] = ln(0.6 * spacing); p[b + 4] = 0.0
        for (c in 0 until 3) p[b + 5 + c] = ref[(iy * w + ix) * 3 + c]
        p[b + 8] = 0.0
        // cut normal points up the luma gradient at the centre when there is one, else random
        val gx = luma[iy * w + min(ix + 1, w - 1)] - luma[iy * w + max(ix - 1, 0)]
        val gy = luma[min(iy + 1, h - 1) * w + ix] - luma[max(iy - 1, 0) * w + ix]
        val toward = if (luma[iy * w + ix] > 0.5) 1.0 else -1.0
        p[b + 9] = if (gx * gx + gy * gy > 1e-6) atan2(toward * gy, toward * gx) else rnd.nextDouble() * 2 * Math.PI
        p[b + 10] = 1.5 * 0.6 * spacing
    }
    return p
}

internal class CutTexAccum(val w: Int, val h: Int) {
    val weight = DoubleArray(w * h)
    val colour = DoubleArray(w * h * 3)
    fun out(i: Int, c: Int): Double = colour[i * 3 + c] / (weight[i] + CUTTEX_EPS)
    fun image(): FloatArray = FloatArray(w * h * 3) { out(it / 3, it % 3).toFloat() }
}

private const val CUTTEX_EPS = 1e-6
private const val CUTTEX_QMAX = 18.0

/** Calls [f] with (pixel index, w, q-parts...) for every pixel inside kernel [k]'s footprint. */
private inline fun forKernelPixels(
    p: DoubleArray, k: Int, w: Int, h: Int, scale: Double, tau: Double, cuts: Boolean,
    f: (i: Int, wt: Double, dx: Double, dy: Double, u: Double, v: Double, m: Double) -> Unit,
) {
    val b = k * CUTTEX_STRIDE
    val cx = p[b]; val cy = p[b + 1]
    val sx = exp(p[b + 2]); val sy = exp(p[b + 3]); val th = p[b + 4]
    val ct = cos(th); val st = sin(th)
    val eh = exp(p[b + 8])
    val nx = cos(p[b + 9]); val ny = sin(p[b + 9]); val off = p[b + 10]
    val r = sqrt(CUTTEX_QMAX) * max(sx, sy)
    val x0 = max(0, ((cx - r) * scale).toInt()); val x1 = min(w - 1, ((cx + r) * scale).toInt() + 1)
    val y0 = max(0, ((cy - r) * scale).toInt()); val y1 = min(h - 1, ((cy + r) * scale).toInt() + 1)
    for (py in y0..y1) for (px in x0..x1) {
        val dx = (px + 0.5) / scale - cx; val dy = (py + 0.5) / scale - cy
        val u = ct * dx + st * dy; val v = -st * dx + ct * dy
        val q = (u / sx) * (u / sx) + (v / sy) * (v / sy)
        if (q > CUTTEX_QMAX) continue
        val m = if (cuts) 1.0 / (1.0 + exp(-(nx * dx + ny * dy + off) / tau)) else 1.0
        f(py * w + px, exp(-0.5 * q) * m * eh, dx, dy, u, v, m)
    }
}

internal fun cutTexAccumulate(p: DoubleArray, w: Int, h: Int, scale: Double, tau: Double, cuts: Boolean): CutTexAccum {
    val acc = CutTexAccum(w, h)
    for (k in 0 until p.size / CUTTEX_STRIDE) {
        val b = k * CUTTEX_STRIDE
        val r = p[b + 5]; val g = p[b + 6]; val bl = p[b + 7]
        forKernelPixels(p, k, w, h, scale, tau, cuts) { i, wt, _, _, _, _, _ ->
            acc.weight[i] += wt
            acc.colour[i * 3] += wt * r; acc.colour[i * 3 + 1] += wt * g; acc.colour[i * 3 + 2] += wt * bl
        }
    }
    return acc
}

/** Mean squared error over all samples, and its exact gradient into [grad]. */
internal fun cutTexLossAndGradient(p: DoubleArray, ref: DoubleArray, w: Int, h: Int, tau: Double, cuts: Boolean, grad: DoubleArray): Double {
    val acc = cutTexAccumulate(p, w, h, 1.0, tau, cuts)
    val n = w * h * 3
    val gOut = DoubleArray(n); val out = DoubleArray(n)
    var loss = 0.0
    for (i in 0 until w * h) for (c in 0 until 3) {
        val o = acc.out(i, c); out[i * 3 + c] = o
        val d = o - ref[i * 3 + c]
        loss += d * d; gOut[i * 3 + c] = 2 * d / n
    }
    grad.fill(0.0)
    for (k in 0 until p.size / CUTTEX_STRIDE) {
        val b = k * CUTTEX_STRIDE
        val sx = exp(p[b + 2]); val sy = exp(p[b + 3]); val th = p[b + 4]
        val ct = cos(th); val st = sin(th)
        val phi = p[b + 9]; val nx = cos(phi); val ny = sin(phi)
        val cr = p[b + 5]; val cg = p[b + 6]; val cb = p[b + 7]
        var gcx = 0.0; var gcy = 0.0; var gsx = 0.0; var gsy = 0.0; var gth = 0.0
        var gr = 0.0; var gg = 0.0; var gb = 0.0; var gh = 0.0; var gphi = 0.0; var goff = 0.0
        forKernelPixels(p, k, w, h, 1.0, tau, cuts) { i, wt, dx, dy, u, v, m ->
            val inv = 1.0 / (acc.weight[i] + CUTTEX_EPS)
            val g0 = gOut[i * 3]; val g1 = gOut[i * 3 + 1]; val g2 = gOut[i * 3 + 2]
            gr += g0 * wt * inv; gg += g1 * wt * inv; gb += g2 * wt * inv
            val dLdw = (g0 * (cr - out[i * 3]) + g1 * (cg - out[i * 3 + 1]) + g2 * (cb - out[i * 3 + 2])) * inv
            val dlw = dLdw * wt // dL / d log w
            gh += dlw
            // log gaussian = -q/2
            val dq = -0.5 * dlw
            val dqdu = 2 * u / (sx * sx); val dqdv = 2 * v / (sy * sy)
            gcx += dq * (dqdu * -ct + dqdv * st)
            gcy += dq * (dqdu * -st + dqdv * -ct)
            gth += dq * (dqdu * v + dqdv * -u)
            gsx += dq * (-2 * u * u / (sx * sx))
            gsy += dq * (-2 * v * v / (sy * sy))
            if (cuts) {
                val dz = dlw * (1 - m) / tau // dL / dz, z = (n.d + off) / tau, times tau
                gcx += dz * -nx; gcy += dz * -ny
                gphi += dz * (-sin(phi) * dx + cos(phi) * dy)
                goff += dz
            }
        }
        grad[b] = gcx; grad[b + 1] = gcy; grad[b + 2] = gsx; grad[b + 3] = gsy; grad[b + 4] = gth
        grad[b + 5] = gr; grad[b + 6] = gg; grad[b + 7] = gb; grad[b + 8] = gh; grad[b + 9] = gphi; grad[b + 10] = goff
    }
    return loss / n
}
