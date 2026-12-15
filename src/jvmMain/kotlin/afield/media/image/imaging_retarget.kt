@file:afield.runtime.completion.CompletionCategory("Imaging")

package afield.media.image

import afield.geometry.path.FLine
import afield.geometry.path.polylineFrom
import afield.math.linalg.Vec2
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Content-aware resizing: making an image narrower by taking out the parts nobody will miss,
 * instead of squeezing all of it.
 *
 * Two methods share this file and one energy, [Img.retargetEnergy]:
 *
 * - **Seam carving** (Avidan and Shamir, 2007). [Img.seamCarve] removes one pixel-wide,
 *   8-connected, top-to-bottom seam at a time, each the cheapest such path through the energy by
 *   dynamic programming. Every row loses exactly one pixel per seam, wherever the seam happens to
 *   be in that row, so a straight line that crosses many seams at different heights comes out
 *   stepped.
 * - **Calligraphic cutting** (Akleman and Wang, 2026, arXiv:2612.11431). [Img.calligraphicCut]
 *   removes a *strip*: a band of some width around a medial curve that lives in the continuous
 *   image domain. The curve is a free curve, not a pixel path, and the image either side of the
 *   strip is resampled back together, so the removed width can be fractional and varies smoothly
 *   down the strip. A line crossing the strip is shortened, not stepped.
 *
 * The medial axis is a [CutAxis], which converts to and from an [FLine], so the curve a cut chose
 * can be drawn over the picture, and a curve drawn by hand can steer a cut
 * ([Img.calligraphicCutAlong]).
 *
 * Every result carries the geometry it removed in original-image coordinates
 * ([RetargetResult.seams]), ready for [Img.drawFLines].
 */

// ==============================================================================================
// Energy
// ==============================================================================================

/**
 * The energy both methods minimise: `|dx| + |dy|` of the Sobel gradient of this image's luma.
 * Akleman and Wang report that richer energies (saliency, entropy, forward energy) did not improve
 * calligraphic cuts over this simple one, so it is the only one here; pass your own 1-channel
 * image to the `energy` parameters to protect or target a region (add a large value to protect).
 */
fun Img.retargetEnergy(): Img = sobel().magnitudeL1()

// ==============================================================================================
// Results
// ==============================================================================================

/**
 * What a content-aware resize produced.
 *
 * @property image the narrowed picture, same height and channels as the input.
 * @property seams what was removed, one entry per seam or cut, in **original-image** pixel
 *   coordinates, top to bottom: a seam carve gives one pixel path per seam, a calligraphic cut
 *   gives each cut's medial axis.
 * @property cost the total energy removed, summed over every seam or cut.
 */
class RetargetResult(val image: Img, val seams: List<FLine>, val cost: Double) {
    override fun toString(): String = "RetargetResult(${image.width}x${image.height}, ${seams.size} seams, cost ${"%.3f".format(cost)})"
}

// ==============================================================================================
// Seam carving
// ==============================================================================================

/**
 * The cheapest 8-connected top-to-bottom seam through a 1-channel [energy] image, by dynamic
 * programming: `M(x, y) = e(x, y) + min(M(x-1, y-1), M(x, y-1), M(x+1, y-1))`, then a backtrack
 * from the smallest entry in the last row. Returns one x per row; ties go to the smaller x.
 */
fun findVerticalSeam(energy: Img): IntArray {
    require(energy.channels == 1) { "seam energy must be 1-channel, got ${energy.channels}" }
    val w = energy.width
    val h = energy.height
    val m = DoubleArray(w * h)
    for (x in 0 until w) m[x] = energy.data[x].toDouble()
    for (y in 1 until h) {
        val row = y * w
        val up = row - w
        for (x in 0 until w) {
            var best = m[up + x]
            if (x > 0 && m[up + x - 1] <= best) best = m[up + x - 1]
            if (x < w - 1 && m[up + x + 1] < best) best = m[up + x + 1]
            m[row + x] = energy.data[row + x] + best
        }
    }
    val seam = IntArray(h)
    var bx = 0
    val last = (h - 1) * w
    for (x in 1 until w) if (m[last + x] < m[last + bx]) bx = x
    seam[h - 1] = bx
    for (y in h - 2 downTo 0) {
        val row = y * w
        val c = seam[y + 1]
        var pick = c
        if (c > 0 && m[row + c - 1] <= m[row + pick]) pick = c - 1
        if (c < w - 1 && m[row + c + 1] < m[row + pick]) pick = c + 1
        seam[y] = pick
    }
    return seam
}

/** This image with one pixel per row removed at `seam[y]`; one pixel narrower. */
fun Img.removeVerticalSeam(seam: IntArray): Img {
    require(seam.size == height) { "seam has ${seam.size} rows, image has $height" }
    require(width > 1) { "cannot remove a seam from a 1-pixel-wide image" }
    val out = Img(width - 1, height, channels, FloatArray((width - 1) * height * channels))
    for (y in 0 until height) {
        val s = seam[y]
        require(s in 0 until width) { "seam x ${s} outside row $y" }
        val src = y * width * channels
        val dst = y * (width - 1) * channels
        System.arraycopy(data, src, out.data, dst, s * channels)
        System.arraycopy(data, src + (s + 1) * channels, out.data, dst + s * channels, (width - s - 1) * channels)
    }
    return out
}

/**
 * Narrow this image to [targetWidth] by seam carving: repeatedly find the cheapest vertical seam
 * through [retargetEnergy] (recomputed after every removal) and take it out.
 *
 * The returned [RetargetResult.seams] are the removed seams mapped back into this image's
 * coordinates, each a polyline through pixel centres, in removal order.
 *
 * ```
 * val carved = photo.seamCarve(photo.width - 120)
 * showImgGrid("original" to photo, "seam carved" to carved.image, "seams" to photo.drawFLines(carved.seams))
 * ```
 *
 * @param energyOf how to compute the energy of the current (partly carved) image; the default is
 *   [retargetEnergy].
 */
fun Img.seamCarve(targetWidth: Int, energyOf: (Img) -> Img = { it.retargetEnergy() }): RetargetResult {
    require(targetWidth in 1..width) { "targetWidth must be in 1..$width, got $targetWidth" }
    var cur = this
    // original x of every pixel of the current image, row-major
    var origin = IntArray(width * height) { it % width }
    val seams = ArrayList<FLine>()
    var cost = 0.0
    repeat(width - targetWidth) {
        val e = energyOf(cur)
        val seam = findVerticalSeam(e)
        val w = cur.width
        val pts = ArrayList<Vec2>(height)
        for (y in 0 until height) {
            cost += e.data[y * w + seam[y]]
            pts.add(Vec2(origin[y * w + seam[y]] + 0.5f, y + 0.5f))
        }
        seams.add(polylineFrom(pts))
        val next = IntArray((w - 1) * height)
        for (y in 0 until height) {
            val s = seam[y]
            System.arraycopy(origin, y * w, next, y * (w - 1), s)
            System.arraycopy(origin, y * w + s + 1, next, y * (w - 1) + s, w - s - 1)
        }
        origin = next
        cur = cur.removeVerticalSeam(seam)
    }
    return RetargetResult(cur, seams, cost)
}

// ==============================================================================================
// Calligraphic cutting
// ==============================================================================================

/**
 * A cut's medial axis in the continuous image domain: one x per row *boundary*, `xs[i]` at height
 * `y = i`, so `xs.size == height + 1`, joined by straight segments (Akleman and Wang, Eq. 10).
 * Unlike a seam it may move any distance sideways between rows.
 */
class CutAxis(val xs: DoubleArray) {
    /** The axis x at height [y], linearly interpolated, clamped to the ends. */
    fun xAt(y: Double): Double {
        if (y <= 0) return xs[0]
        if (y >= xs.size - 1) return xs[xs.size - 1]
        val i = floor(y).toInt()
        val s = y - i
        return (1 - s) * xs[i] + s * xs[i + 1]
    }

    /** This axis as an [FLine] polyline through `(xs[i], i)`, in image pixel coordinates. */
    fun toFLine(): FLine = polylineFrom(xs.mapIndexed { i, x -> Vec2(x.toFloat(), i.toFloat()) })

    companion object {
        /**
         * Sample [line] (in image pixel coordinates, y down) at every row boundary of an image
         * [height] pixels tall: x is interpolated along the line where it crosses each height,
         * and held at the line's first or last x above or below it. The line should run top to
         * bottom once; where it crosses a height more than once the first crossing wins.
         */
        fun fromFLine(line: FLine, height: Int): CutAxis {
            val pts = line.polylines().flatten()
            require(pts.size >= 2) { "a cut axis needs a line with at least two points" }
            val sorted = if (pts.first().y <= pts.last().y) pts else pts.reversed()
            val xs = DoubleArray(height + 1) { i ->
                val y = i.toDouble()
                when {
                    y <= sorted.first().y -> sorted.first().x.toDouble()
                    y >= sorted.last().y -> sorted.last().x.toDouble()
                    else -> {
                        var x = sorted.last().x.toDouble()
                        for (k in 1 until sorted.size) {
                            val a = sorted[k - 1]; val b = sorted[k]
                            val lo = min(a.y, b.y); val hi = max(a.y, b.y)
                            if (y >= lo && y <= hi) {
                                x = if (hi - lo < 1e-9) b.x.toDouble() else a.x + (b.x - a.x) * (y - a.y) / (b.y - a.y)
                                break
                            }
                        }
                        x
                    }
                }
            }
            return CutAxis(xs)
        }
    }
}

private fun antiderivB(z: Double): Double = when {
    z <= 0 -> 0.0
    z < 1 -> z * z / 2
    else -> z - 0.5
}

/**
 * Remove one unit-width strip centred on [axis] and join the two sides, one pixel narrower.
 *
 * This is the area-weighted resampling of Akleman and Wang (Eqs. 11-14): output pixel `n` of row
 * `i` is `w I(n) + (1 - w) I(n+1)`, where `w` is the fraction of that pixel left of the join,
 * integrated in closed form over the row's straight axis segment. Every output pixel draws on at
 * most two neighbouring input pixels, for any slope.
 */
fun Img.removeUnitCut(axis: CutAxis): Img {
    require(axis.xs.size == height + 1) { "axis has ${axis.xs.size} boundaries, image needs ${height + 1}" }
    require(width > 1) { "cannot cut a 1-pixel-wide image" }
    val ow = width - 1
    val out = Img(ow, height, channels, FloatArray(ow * height * channels))
    for (i in 0 until height) {
        val x0 = axis.xs[i].coerceIn(0.5, width - 0.5)
        val x1 = axis.xs[i + 1].coerceIn(0.5, width - 0.5)
        for (n in 0 until ow) {
            val u = x0 - 0.5 - n
            val v = x1 - 0.5 - n
            val w = (if (abs(v - u) < 1e-9) u.coerceIn(0.0, 1.0) else (antiderivB(v) - antiderivB(u)) / (v - u)).toFloat()
            val a = (i * width + n) * channels
            val o = (i * ow + n) * channels
            if (w >= 1f) for (c in 0 until channels) out.data[o + c] = data[a + c]
            else if (w <= 0f) for (c in 0 until channels) out.data[o + c] = data[a + channels + c]
            else for (c in 0 until channels) out.data[o + c] = w * data[a + c] + (1 - w) * data[a + channels + c]
        }
    }
    return out
}

/**
 * Remove a strip [width] pixels wide (any positive real, fractional allowed) centred on [axis]
 * and join the sides; the result is `round(this.width - width)` pixels wide.
 *
 * The general form of [removeUnitCut]: for each output pixel the source interval it maps back to
 * (the part left of the strip unchanged, the part right of it shifted by [width]) is box-averaged
 * over the input pixels, at [subRows] heights down each row so a slanted axis is integrated rather
 * than point-sampled. With `width = 1` it agrees with [removeUnitCut] to within the sub-row
 * quadrature.
 */
fun Img.removeStrip(axis: CutAxis, width: Double, subRows: Int = 8): Img {
    require(axis.xs.size == height + 1) { "axis has ${axis.xs.size} boundaries, image needs ${height + 1}" }
    require(width > 0 && width < this.width) { "strip width must be in (0, ${this.width}), got $width" }
    val ow = (this.width - width).roundToInt().coerceAtLeast(1)
    val srcW = this.width
    val out = Img(ow, height, channels, FloatArray(ow * height * channels))
    val acc = DoubleArray(channels)
    // box integral of row i over source [lo, hi) into acc, weighted by k
    fun integrate(i: Int, lo: Double, hi: Double, k: Double) {
        if (hi <= lo) return
        var p = floor(lo).toInt()
        while (p < hi) {
            val a = max(lo, p.toDouble()); val b = min(hi, p + 1.0)
            if (b > a) {
                val pc = p.coerceIn(0, srcW - 1)
                val base = (i * srcW + pc) * channels
                for (c in 0 until channels) acc[c] += k * (b - a) * data[base + c]
            }
            p++
        }
    }
    for (i in 0 until height) for (n in 0 until ow) {
        acc.fill(0.0)
        for (s in 0 until subRows) {
            val y = i + (s + 0.5) / subRows
            val left = axis.xAt(y) - width / 2
            val k = 1.0 / subRows
            integrate(i, n.toDouble(), min(n + 1.0, left), k)
            integrate(i, max(n.toDouble(), left) + width, n + 1.0 + width, k)
        }
        val o = (i * ow + n) * channels
        for (c in 0 until channels) out.data[o + c] = acc[c].toFloat()
    }
    return out
}

/**
 * The cheapest calligraphic cut through this image, by the construction of Akleman and Wang
 * (Sec. 4.3-4.5): a layered graph whose nodes ride the image's iso-contours from row to row,
 * built once downwards and once upwards, with runs of unreliable (flat or horizontal-edge) nodes
 * resolved as lateral chains costed by the largest energy they cross. Returns the axis and its
 * cost.
 *
 * @param reliableEnergy a node follows its contour only where the gradient magnitude exceeds this
 *   (`xi1`, in luma per pixel; the paper's 0.003).
 * @param reliableRatio ... and where `|gx| / |g|` exceeds this (`xi2`, 0.3), so the contour is not
 *   too close to horizontal to step one row along.
 */
fun Img.findCalligraphicCut(reliableEnergy: Double = 0.003, reliableRatio: Double = 0.3): Pair<CutAxis, Double> {
    val g = sobel()
    val down = cutCandidate(g, +1, reliableEnergy, reliableRatio)
    val up = cutCandidate(g, -1, reliableEnergy, reliableRatio)
    return if (up.second < down.second) up else down
}

/** One direction of [findCalligraphicCut]; `d = +1` builds top to bottom, `-1` bottom to top. */
private fun cutCandidate(g: Gradient, d: Int, xi1: Double, xi2: Double): Pair<CutAxis, Double> {
    val w = g.width
    val h = g.height
    val gx = g.dx.data
    val gy = g.dy.data
    // X[k][n]: position of node n on traversal boundary k; link[k][n]: node on boundary k+1
    val X = Array(h + 1) { DoubleArray(w) }
    val link = Array(h) { IntArray(w) }
    val chain = Array(h) { BooleanArray(w) }
    val e = Array(h) { DoubleArray(w) }
    for (n in 0 until w) X[0][n] = n + 0.5
    val sum = DoubleArray(w)
    val count = IntArray(w)
    val reliable = BooleanArray(w)
    for (k in 0 until h) {
        val r = if (d > 0) k else h - 1 - k
        sum.fill(0.0); count.fill(0)
        for (n in 0 until w) {
            val ax = gx[r * w + n].toDouble()
            val ay = gy[r * w + n].toDouble()
            val mag = kotlin.math.sqrt(ax * ax + ay * ay)
            e[k][n] = mag
            reliable[n] = mag > xi1 && abs(ax) / mag > xi2
            if (reliable[n]) {
                val q = (X[k][n] - d * ay / ax).coerceIn(0.5, w - 0.5)
                val m = floor(q).toInt().coerceIn(0, w - 1)
                link[k][n] = m
                sum[m] += q; count[m]++
            }
        }
        for (n in 0 until w) X[k + 1][n] = if (count[n] > 0) sum[n] / count[n] else n + 0.5
        // unreliable: isolated ones go straight down, runs of two or more become chains
        var n = 0
        while (n < w) {
            if (reliable[n]) { n++; continue }
            var b = n
            while (b + 1 < w && !reliable[b + 1]) b++
            if (b == n) link[k][n] = n else for (j in n..b) chain[k][j] = true
            n = b + 1
        }
    }
    // energies, from the far boundary back
    var next = DoubleArray(w)
    val E = Array(h + 1) { DoubleArray(w) }
    for (k in h - 1 downTo 0) {
        val cur = E[k]
        var n = 0
        while (n < w) {
            if (!chain[k][n]) { cur[n] = e[k][n] + next[link[k][n]]; n++; continue }
            var b = n
            while (b + 1 < w && chain[k][b + 1]) b++
            var mStar = n
            for (m in n..b) if (next[m] < next[mStar]) mStar = m
            var runMax = 0.0
            for (j in mStar downTo n) { runMax = max(runMax, e[k][j]); cur[j] = next[mStar] + runMax; link[k][j] = mStar }
            runMax = e[k][mStar]
            for (j in mStar + 1..b) { runMax = max(runMax, e[k][j]); cur[j] = next[mStar] + runMax; link[k][j] = mStar }
            n = b + 1
        }
        next = cur
    }
    var c = 0
    for (n in 1 until w) if (E[0][n] < E[0][c]) c = n
    val cost = E[0][c]
    val along = DoubleArray(h + 1)
    var node = c
    for (k in 0..h) {
        along[k] = X[k][node]
        if (k < h) node = link[k][node]
    }
    val xs = if (d > 0) along else DoubleArray(h + 1) { along[h - it] }
    return CutAxis(xs) to cost
}

/**
 * Narrow this image to [targetWidth] by calligraphic cutting (Akleman and Wang, Algorithm 4): one
 * unit-width cut at a time, each the cheapest [findCalligraphicCut] through the current image,
 * resampled out with [removeUnitCut].
 *
 * [RetargetResult.seams] holds each cut's medial axis mapped back into this image's coordinates,
 * so `photo.drawFLines(result.seams)` shows where every strip came from.
 *
 * ```
 * val cut = photo.calligraphicCut(photo.width - 120)
 * showImgGrid("seam carved" to photo.seamCarve(photo.width - 120).image, "calligraphic" to cut.image)
 * ```
 */
fun Img.calligraphicCut(targetWidth: Int, reliableEnergy: Double = 0.003, reliableRatio: Double = 0.3): RetargetResult {
    require(targetWidth in 1..width) { "targetWidth must be in 1..$width, got $targetWidth" }
    var cur = this
    val axes = ArrayList<CutAxis>()
    var cost = 0.0
    repeat(width - targetWidth) {
        val (axis, c) = cur.findCalligraphicCut(reliableEnergy, reliableRatio)
        axes.add(axis)
        cost += c
        cur = cur.removeUnitCut(axis)
    }
    // map each axis back through the cuts made before it
    val seams = axes.mapIndexed { k, axis ->
        val xs = DoubleArray(height + 1) { i ->
            var x = axis.xs[i]
            for (j in k - 1 downTo 0) if (x >= axes[j].xs[i] - 0.5) x += 1.0
            x
        }
        CutAxis(xs).toFLine()
    }
    return RetargetResult(cur, seams, cost)
}

/**
 * Remove one strip [removeWidth] pixels wide whose medial axis is [axis], an [FLine] in this
 * image's pixel coordinates (drawn by hand on the drawing layer, built in box code, or taken from
 * an earlier result's [RetargetResult.seams]). The steered counterpart of [calligraphicCut]: you
 * choose the curve, [removeStrip] does the join.
 *
 * The result's single seam is the axis as it was sampled, and its cost is the gradient energy the
 * strip covered.
 */
fun Img.calligraphicCutAlong(axis: FLine, removeWidth: Double): RetargetResult {
    val sampled = CutAxis.fromFLine(axis, height)
    val e = sobelMagnitude()
    var cost = 0.0
    for (i in 0 until height) {
        val c = sampled.xAt(i + 0.5)
        val lo = floor(c - removeWidth / 2).toInt().coerceAtLeast(0)
        val hi = (floor(c + removeWidth / 2).toInt()).coerceAtMost(width - 1)
        for (x in lo..hi) cost += e.data[i * width + x]
    }
    return RetargetResult(removeStrip(sampled, removeWidth), [sampled.toFLine()], cost)
}
