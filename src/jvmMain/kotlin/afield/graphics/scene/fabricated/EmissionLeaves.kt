package afield.graphics.scene.fabricated

import java.util.PriorityQueue
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Where on a glowing picture a light sample should go: a quadtree cut from the image, and two tables
 * that pick one of its leaves.
 *
 * This is the sampling half of LeafAlias (Aguerre, https://arxiv.org/abs/2612.25379), which splits an
 * emissive image into at most a fixed number of rectangles, large where the picture is flat and
 * small where it is busy, and then picks a rectangle in constant time however many there are. It
 * runs on the CPU, on whichever thread supplies the image, and `PathTracingRenderer` copies the
 * result to the GPU beside the image itself.
 *
 * Three quantities have to agree or the path tracer is biased rather than noisy: the probability
 * [sample] picks a leaf with, the density [density] reports for it, and the leaf [leafAt] finds
 * under a point. The probabilities are read back from the stored single-precision table, never from
 * the weights that built it.
 *
 * Three choices differ from the paper, and `dev_docs/emitter_sampling.md` measures the last two. Where
 * the paper keeps dark leaves reachable with a floor under their density, here the image is
 * filtered by the footprint of bilinear interpolation before anything is measured, so a leaf has
 * zero probability only where the interpolated picture is black, to within rounding. And a leaf is weighted by the root mean square of its luminance rather than its mean, which is the weight that
 * minimises variance when the point inside a leaf is chosen uniformly. Third, a leaf is found by
 * default in a cumulative table kept in Z-order, which costs a search but keeps evenly spread random
 * numbers evenly spread over the picture; the paper's constant-time alias table scatters them. Both are
 * built, and [Table] chooses.
 */
class EmissionLeaves private constructor(
    /** Image width in texels. */
    val width: Int,
    /** Image height in texels. */
    val height: Int,
    /** Leaf edges fall on multiples of this many texels. */
    val blockSize: Int,
    private val rects: IntArray,
    internal val cumulative: FloatArray,
    internal val probability: FloatArray,
    internal val threshold: FloatArray,
    internal val alias: IntArray,
    internal val blockLeaf: IntArray,
    /** Mean over the image of luminance squared divided by sampling density: the second moment of one sample. */
    internal val secondMoment: Double,
    /** Mean luminance of the image as the renderer interpolates it. */
    val meanLuminance: Double,
) {
    /** One leaf in texels, left and top inclusive, with the probability of a light sample landing in it. */
    data class Leaf(val x: Int, val y: Int, val width: Int, val height: Int, val probability: Float)

    /** How a uniform number picks a leaf: a search of the cumulative table, or the paper's alias table. */
    enum class Table { ORDERED, ALIAS }

    /** A sampled point in 0..1 image coordinates, the leaf it came from, and its density over the unit square. */
    data class Sample(val u: Float, val v: Float, val leaf: Int, val density: Float)

    /** How many leaves the image was cut into. */
    val count: Int get() = probability.size

    /** Every leaf, in the order the table stores them. */
    val leaves: List<Leaf> get() = List(count) { i ->
        Leaf(left(i), top(i), right(i) - left(i), bottom(i) - top(i), probability[i])
    }

    internal val columns: Int get() = (width + blockSize - 1) / blockSize
    internal val rows: Int get() = (height + blockSize - 1) / blockSize
    internal fun left(i: Int) = rects[4 * i]
    internal fun top(i: Int) = rects[4 * i + 1]
    internal fun right(i: Int) = rects[4 * i + 2]
    internal fun bottom(i: Int) = rects[4 * i + 3]

    /** Density of [sample] inside leaf [i], per unit area of the 0..1 image square. */
    fun density(i: Int): Float =
        (probability[i].toDouble() * width * height / ((right(i) - left(i)).toDouble() * (bottom(i) - top(i)))).toFloat()

    /** The leaf under a point of the image, in 0..1 coordinates with v downwards. */
    fun leafAt(u: Float, v: Float): Int {
        val x = (u * width).toInt().coerceIn(0, width - 1) / blockSize
        val y = (v * height).toInt().coerceIn(0, height - 1) / blockSize
        return blockLeaf[y * columns + x]
    }

    /**
     * The point three uniform numbers in 0..1 choose. [selector] picks the leaf and [a], [b] the
     * position inside it. An entirely black image has nothing to choose, and answers null.
     */
    fun sample(selector: Double, a: Float, b: Float, table: Table = Table.ORDERED): Sample? {
        if (meanLuminance <= 0.0) return null
        val scaled = selector.coerceIn(0.0, 1.0) * count
        val bucket = min(scaled.toInt(), count - 1)
        val leaf = when (table) {
            Table.ALIAS -> if (scaled - bucket < threshold[bucket]) bucket else alias[bucket]
            Table.ORDERED -> {
                var low = 0
                var high = count - 1
                while (low < high) { val middle = (low + high) / 2; if (selector < cumulative[middle]) high = middle else low = middle + 1 }
                low
            }
        }
        return Sample((left(leaf) + a * (right(leaf) - left(leaf))) / width,
            (top(leaf) + b * (bottom(leaf) - top(leaf))) / height, leaf, density(leaf))
    }

    /**
     * Variance of one light sample's brightness divided by its mean squared, from the picture alone:
     * zero would be a perfect sampler. Geometry, shadows and the surface's own reflection add to it.
     */
    val relativeVariance: Double get() =
        if (meanLuminance > 0.0) max(0.0, secondMoment / (meanLuminance * meanLuminance) - 1.0) else 0.0

    /** [PAPER] splits by variance times area and weights by the mean; [RMS] is what the renderer uses. */
    internal enum class Rule { PAPER, RMS }

    companion object {
        /** Leaves an image is cut into at most, unless its texture says otherwise. */
        const val DEFAULT_BUDGET = 4000
        /** Relative variance below which the picture is no longer worth cutting. */
        private const val ENOUGH = 0.01

        /**
         * Cut a linear RGBA image into at most [budget] leaves. The wrap modes are
         * [PathTraceTexture]'s: they decide what the edge texels blend with.
         */
        internal fun build(width: Int, height: Int, rgba: FloatArray, wrapU: Int = 1, wrapV: Int = 1,
                           nearest: Boolean = false, budget: Int = DEFAULT_BUDGET, rule: Rule = Rule.RMS): EmissionLeaves {
            require(budget >= 1) { "A leaf budget needs at least one leaf" }
            // The table's inverse is one leaf index per block, so keep that map to 64k entries.
            var block = 1
            while (((width + block - 1) / block).toLong() * ((height + block - 1) / block) > 65536) block *= 2
            val columns = (width + block - 1) / block
            val rows = (height + block - 1) / block

            val (light, square) = filtered(width, height, rgba, wrapU, wrapV, nearest)
            // Summed-area tables over blocks, of luminance and of its square: any rectangle in O(1).
            val stride = columns + 1
            val first = DoubleArray(stride * (rows + 1))
            val second = DoubleArray(stride * (rows + 1))
            for (by in 0 until rows) {
                val rowFirst = DoubleArray(columns)
                val rowSecond = DoubleArray(columns)
                for (y in by * block until min(height, (by + 1) * block)) for (x in 0 until width) {
                    rowFirst[x / block] += light[y * width + x].toDouble()
                    rowSecond[x / block] += square[y * width + x].toDouble()
                }
                var a = 0.0
                var b = 0.0
                for (bx in 0 until columns) {
                    a += rowFirst[bx]
                    b += rowSecond[bx]
                    val at = (by + 1) * stride + bx + 1
                    first[at] = first[at - stride] + a
                    second[at] = second[at - stride] + b
                }
            }
            fun sum(t: DoubleArray, x0: Int, y0: Int, x1: Int, y1: Int) =
                max(0.0, t[y1 * stride + x1] - t[y0 * stride + x1] - t[y1 * stride + x0] + t[y0 * stride + x0])
            val total = sum(first, 0, 0, columns, rows)

            class Block(val x0: Int, val y0: Int, val x1: Int, val y1: Int) {
                val area = (min(width, x1 * block) - x0 * block).toDouble() * (min(height, y1 * block) - y0 * block)
                val sum = sum(first, x0, y0, x1, y1)
                val squares = sum(second, x0, y0, x1, y1)
                val rmsWeight = max(sum, sqrt(squares * area))
                val weight = if (rule == Rule.RMS) rmsWeight else sum
                // How far this block is from the weight a perfect sampler would give it.
                val gain = if (rule == Rule.RMS) rmsWeight - sum else max(0.0, squares - sum * sum / area)
                val splits get() = (x1 - x0 > 1 || y1 - y0 > 1) && gain > 1e-9 * total
            }

            val pending = PriorityQueue<Block>(compareByDescending { it.gain })
            val done = ArrayList<Block>(budget)
            var weight = 0.0
            fun place(b: Block) { if (b.splits) pending += b else done += b; weight += b.weight }
            place(Block(0, 0, columns, rows))
            // Every cut also breaks up the low-discrepancy pattern of the samples, so stop once the
            // variance left in the picture is too small to see. A flat picture is not cut at all.
            fun worthCutting() = rule == Rule.PAPER || (weight / total).let { it * it } - 1 > ENOUGH
            while (pending.isNotEmpty() && pending.size + done.size + 3 <= budget && worthCutting()) {
                val b = pending.remove()
                weight -= b.weight
                val mx = (b.x0 + b.x1 + 1) / 2
                val my = (b.y0 + b.y1 + 1) / 2
                place(Block(b.x0, b.y0, mx, my))
                if (mx < b.x1) place(Block(mx, b.y0, b.x1, my))
                if (my < b.y1) place(Block(b.x0, my, mx, b.y1))
                if (mx < b.x1 && my < b.y1) place(Block(mx, my, b.x1, b.y1))
            }
            // Z-order, so neighbouring table entries are neighbouring pieces of the picture.
            val blocks = (done + pending).sortedBy { spread(it.x0) or (spread(it.y0) shl 1) }

            val n = blocks.size
            val rects = IntArray(n * 4)
            val blockLeaf = IntArray(columns * rows)
            blocks.forEachIndexed { i, b ->
                rects[4 * i] = b.x0 * block
                rects[4 * i + 1] = b.y0 * block
                rects[4 * i + 2] = min(width, b.x1 * block)
                rects[4 * i + 3] = min(height, b.y1 * block)
                for (y in b.y0 until b.y1) blockLeaf.fill(i, y * columns + b.x0, y * columns + b.x1)
            }
            val weights = blocks.sumOf { it.weight }
            val cumulative = FloatArray(n)
            val probability = FloatArray(n)
            var running = 0.0
            var previous = 0f
            for (i in 0 until n) if (weights > 0.0) {
                running += blocks[i].weight / weights
                cumulative[i] = if (i == n - 1) 1f else running.toFloat().coerceIn(previous, 1f)
                probability[i] = cumulative[i] - previous
                previous = cumulative[i]
            }
            // Built from the rounded probabilities, so either table answers to the same density.
            val threshold = FloatArray(n)
            val alias = IntArray(n)
            aliasTable(DoubleArray(n) { probability[it].toDouble() }, threshold, alias)
            val texels = width.toDouble() * height
            var secondMoment = 0.0
            blocks.forEachIndexed { i, b ->
                if (probability[i] > 0f) secondMoment += b.squares * b.area / (probability[i] * texels * texels)
            }
            return EmissionLeaves(width, height, block, rects, cumulative, probability, threshold, alias, blockLeaf,
                secondMoment, total / texels)
        }

        /**
         * Vose's alias table for [weights], written into [threshold] and [alias], returning the
         * probabilities the finished single-precision table really has. All-zero weights give all-zero
         * probabilities.
         */
        internal fun aliasTable(weights: DoubleArray, threshold: FloatArray, alias: IntArray): FloatArray {
            val n = weights.size
            val total = weights.sum()
            if (total <= 0.0) return FloatArray(n)
            val scaled = DoubleArray(n) { weights[it] / total * n }
            val small = IntArray(n)
            val large = IntArray(n)
            var smalls = 0
            var larges = 0
            for (i in 0 until n) if (scaled[i] < 1.0) small[smalls++] = i else large[larges++] = i
            while (smalls > 0 && larges > 0) {
                val s = small[--smalls]
                val l = large[larges - 1]
                threshold[s] = scaled[s].toFloat()
                alias[s] = l
                scaled[l] -= 1.0 - scaled[s]
                if (scaled[l] < 1.0) { larges--; small[smalls++] = l }
            }
            // Rounding decides which list empties first; what is left is within rounding of one,
            // unless it is a black leaf, which must stay unreachable.
            val brightest = weights.indices.maxBy { weights[it] }
            while (larges > 0) { val l = large[--larges]; threshold[l] = 1f; alias[l] = l }
            while (smalls > 0) {
                val s = small[--smalls]
                threshold[s] = if (weights[s] > 0.0) 1f else 0f
                alias[s] = if (weights[s] > 0.0) s else brightest
            }
            val probability = DoubleArray(n)
            for (i in 0 until n) {
                probability[i] += threshold[i].toDouble() / n
                probability[alias[i]] += (1.0 - threshold[i]) / n
            }
            return FloatArray(n) { probability[it].toFloat() }
        }

        /**
         * The mean luminance, and the mean of its square, over each texel's own cell of the interpolated
         * image. Both are exact integrals. The mean is the filter [1, 6, 1] / 8 on each axis. Between a
         * texel c and its neighbour n the square integrates to (n + 2c)^2 / 24 + c^2 / 8 over the half
         * cell on that side, and the same rule applied to columns of that gives the second axis.
         */
        private fun filtered(width: Int, height: Int, rgba: FloatArray, wrapU: Int, wrapV: Int, nearest: Boolean): Pair<FloatArray, FloatArray> {
            val raw = FloatArray(width * height) {
                0.2126f * rgba[4 * it] + 0.7152f * rgba[4 * it + 1] + 0.0722f * rgba[4 * it + 2]
            }
            if (nearest) return raw to FloatArray(raw.size) { raw[it] * raw[it] }
            // Clamp and mirrored repeat both blend an edge texel with itself; plain repeat with the far edge.
            fun neighbour(i: Int, size: Int, wrap: Int) = if (wrap == 0) Math.floorMod(i, size) else i.coerceIn(0, size - 1)
            val left = IntArray(width) { neighbour(it - 1, width, wrapU) }
            val right = IntArray(width) { neighbour(it + 1, width, wrapU) }
            val across = FloatArray(raw.size)
            val before = FloatArray(raw.size)
            val after = FloatArray(raw.size)
            for (row in 0 until raw.size step width) for (x in 0 until width) {
                val c = raw[row + x]; val l = raw[row + left[x]]; val r = raw[row + right[x]]
                across[row + x] = 0.75f * c + 0.125f * (l + r)
                before[row + x] = l + 2 * c
                after[row + x] = r + 2 * c
            }
            val mean = FloatArray(raw.size)
            val square = FloatArray(raw.size)
            for (y in 0 until height) {
                val row = y * width
                val above = neighbour(y - 1, height, wrapV) * width
                val below = neighbour(y + 1, height, wrapV) * width
                for (x in 0 until width) {
                    mean[row + x] = 0.75f * across[row + x] + 0.125f * (across[above + x] + across[below + x])
                    fun down(f: FloatArray): Float {
                        val c = f[row + x]; val a = f[above + x] + 2 * c; val b = f[below + x] + 2 * c
                        return (a * a + b * b) / 24 + c * c / 4
                    }
                    square[row + x] = down(raw) / 4 + (down(before) + down(after)) / 24
                }
            }
            return mean to square
        }

        /** The low sixteen bits of [v], each moved to an even position. */
        private fun spread(v: Int): Long {
            var x = v.toLong() and 0xffff
            x = (x or (x shl 8)) and 0x00ff00ffL
            x = (x or (x shl 4)) and 0x0f0f0f0fL
            x = (x or (x shl 2)) and 0x33333333L
            x = (x or (x shl 1)) and 0x55555555L
            return x
        }
    }
}
