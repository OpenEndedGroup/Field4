package afield.graphics.closures

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * What lets a shader find the drawings near a point without looking at all of them. A [ClosureScene]
 * builds both parts here on the CPU, from the balls, each time it packs a frame.
 *
 * The **tree** answers "which is nearest" and "which can this ray meet". Its leaves hold up to [LEAF]
 * drawings that are near each other, every node has the box around its balls, and the nodes are written
 * depth first, each with the number of the node after its last descendant. A shader walks it with one
 * integer and no stack.
 *
 * The **squares** answer "which are near here, first to last", for a flat scene painted in order. The
 * plane is cut into squares, and each has the list of drawings whose ball comes within [REACH] of its width
 * of it, in the order they were drawn. There are coarser squares above those, twice as wide each time, for a
 * shader that asks for a wider margin, and one list of everything above them all.
 *
 * Drawings with no ball are in neither. They have a list of their own, which every search also reads.
 */
internal class ClosureIndex(private val dimensions: Int, private val balls: FloatArray) {
    /** How many drawings there are; [balls] has x, y, z and radius for each, and a negative radius means no ball. */
    private val count = balls.size / 4

    /** The drawings with no ball, in order. */
    val everywhere: IntArray = (0 until count).filter { balls[it * 4 + 3] < 0 }.toIntArray()
    private val bounded = (0 until count).filter { balls[it * 4 + 3] >= 0 }.toIntArray()

    // ---- the tree ----

    /** Drawings in the order the leaves hold them. */
    val leaves = IntArray(bounded.size)

    /** [stride] numbers for each node: the box's middle, half its size, the node to skip to, and first * 8 + count of a leaf, or -1. */
    var nodes = FloatArray(0)
        private set
    private val stride = 2 * dimensions + 2
    val nodeCount get() = nodes.size / stride

    private fun sortByPlace() {
        val lo = FloatArray(3) { Float.POSITIVE_INFINITY }
        val hi = FloatArray(3) { Float.NEGATIVE_INFINITY }
        for (i in bounded) for (a in 0 until dimensions) {
            lo[a] = min(lo[a], balls[i * 4 + a])
            hi[a] = max(hi[a], balls[i * 4 + a])
        }
        val bits = 30 / dimensions
        val steps = (1 shl bits) - 1
        val keys = LongArray(bounded.size) { n ->
            val i = bounded[n]
            var key = 0L
            for (a in 0 until dimensions) {
                val size = hi[a] - lo[a]
                val step = if (size > 0) ((balls[i * 4 + a] - lo[a]) / size * steps).toInt() else 0
                for (b in 0 until bits) if (step shr b and 1 != 0) key = key or (1L shl (b * dimensions + a))
            }
            key shl 32 or i.toLong()
        }
        keys.sort()
        for (n in keys.indices) leaves[n] = keys[n].toInt()
    }

    private fun buildTree() {
        if (leaves.isEmpty()) return
        sortByPlace()
        fun size(n: Int): Int = if (n <= LEAF) 1 else 1 + size(n / 2) + size(n - n / 2)
        val out = FloatArray(size(leaves.size) * stride)
        val lo = FloatArray(out.size / stride * dimensions)
        val hi = FloatArray(lo.size)
        var next = 0
        fun node(from: Int, to: Int): Int {
            val me = next++
            val at = me * dimensions
            if (to - from <= LEAF) {
                for (a in 0 until dimensions) {
                    lo[at + a] = Float.POSITIVE_INFINITY
                    hi[at + a] = Float.NEGATIVE_INFINITY
                }
                for (n in from until to) for (a in 0 until dimensions) {
                    val i = leaves[n] * 4
                    lo[at + a] = min(lo[at + a], balls[i + a] - balls[i + 3])
                    hi[at + a] = max(hi[at + a], balls[i + a] + balls[i + 3])
                }
                out[me * stride + 2 * dimensions + 1] = (from * 8 + to - from).toFloat()
            } else {
                val middle = from + (to - from) / 2
                val left = node(from, middle) * dimensions
                val right = node(middle, to) * dimensions
                for (a in 0 until dimensions) {
                    lo[at + a] = min(lo[left + a], lo[right + a])
                    hi[at + a] = max(hi[left + a], hi[right + a])
                }
                out[me * stride + 2 * dimensions + 1] = -1f
            }
            for (a in 0 until dimensions) {
                val middle = (lo[at + a] + hi[at + a]) / 2
                out[me * stride + a] = middle
                // Rounded up, so that a box never ends inside one of its balls.
                out[me * stride + dimensions + a] = max(hi[at + a] - middle, middle - lo[at + a]) * 1.000001f
            }
            out[me * stride + 2 * dimensions] = next.toFloat()
            return me
        }
        node(0, leaves.size)
        nodes = out
    }

    // ---- the squares ----

    /**
     * One size of square: [across] by [down] of them, [width] wide. [lists] has every square's list, one after
     * another, and [starts] says where each begins, or [NOTHING] for an empty one. Before a list's first drawing is
     * -1 - its length, and after its last is [END], so a shader can walk it from either end.
     */
    class Level(val width: Float, val across: Int, val down: Int, val starts: IntArray, val lists: IntArray)

    var left = 0f
        private set
    var bottom = 0f
        private set
    var levels = emptyList<Level>()
        private set

    private fun buildSquares() {
        if (bounded.isEmpty()) return
        var right = Float.NEGATIVE_INFINITY
        var top = Float.NEGATIVE_INFINITY
        left = Float.POSITIVE_INFINITY
        bottom = Float.POSITIVE_INFINITY
        for (i in bounded) {
            val r = balls[i * 4 + 3]
            left = min(left, balls[i * 4] - r); right = max(right, balls[i * 4] + r)
            bottom = min(bottom, balls[i * 4 + 1] - r); top = max(top, balls[i * 4 + 1] + r)
        }
        val wide = max(right - left, 1e-6f)
        val high = max(top - bottom, 1e-6f)
        val room = PER_DRAWING * bounded.size + 64
        var width = max(sqrt(wide.toDouble() * high / (SQUARES * bounded.size)).toFloat(), max(wide, high) / MOST)
        // Large balls over small squares would make very long lists: widen the squares until they fit.
        while (true) {
            var n = 0L
            for (i in bounded) {
                val across = 2 * (balls[i * 4 + 3] + REACH * width) / width + 1
                n += (min(across, wide / width + 1) * min(across, high / width + 1)).toLong() + 1
            }
            if (n <= room || width >= max(wide, high)) break
            width *= 1.25f
        }
        val sizes = ArrayList<FloatArray>()
        do {
            sizes += floatArrayOf(width, max(1f, ceil(wide / width)), max(1f, ceil(high / width)))
            width *= 2
        } while (sizes.last().let { it[1] > 2 || it[2] > 2 })
        levels = sizes.parallelStream().map { level(it[0], it[1].toInt(), it[2].toInt()) }.toList()
    }

    private inline fun squaresOf(i: Int, width: Float, across: Int, down: Int, f: (Int) -> Unit) {
        val x = balls[i * 4] - left
        val y = balls[i * 4 + 1] - bottom
        val r = balls[i * 4 + 3] + REACH * width
        val x0 = ((x - r) / width).toInt().coerceIn(0, across - 1)
        val x1 = ((x + r) / width).toInt().coerceIn(0, across - 1)
        val y0 = ((y - r) / width).toInt().coerceIn(0, down - 1)
        val y1 = ((y + r) / width).toInt().coerceIn(0, down - 1)
        for (b in y0..y1) for (a in x0..x1) {
            val dx = max(0f, max(a * width - x, x - (a + 1) * width))
            val dy = max(0f, max(b * width - y, y - (b + 1) * width))
            if (dx * dx + dy * dy <= r * r * 1.00001f) f(b * across + a)
        }
    }

    private fun level(width: Float, across: Int, down: Int): Level {
        val lengths = IntArray(across * down)
        for (i in bounded) squaresOf(i, width, across, down) { lengths[it]++ }
        val starts = IntArray(lengths.size) { NOTHING }
        var at = 0
        for (c in lengths.indices) if (lengths[c] > 0) {
            starts[c] = at + 1
            at += lengths[c] + 2
        }
        val lists = IntArray(at)
        val cursor = starts.copyOf()
        for (i in bounded) squaresOf(i, width, across, down) { lists[cursor[it]++] = i }
        for (c in lengths.indices) if (lengths[c] > 0) {
            lists[starts[c] - 1] = -1 - lengths[c]
            lists[cursor[c]] = END
        }
        return Level(width, across, down, starts, lists)
    }

    init {
        if (dimensions == 2 && bounded.size > ClosureScene.shared) {
            val tree = java.util.concurrent.CompletableFuture.runAsync { buildTree() }
            buildSquares()
            tree.join()
        } else {
            buildTree()
            if (dimensions == 2) buildSquares()
        }
    }

    // ---- into the buffer ----

    /** How many floats [put] writes. */
    val size: Int = PLACES + everywhere.size + 2 + leaves.size + nodes.size + 2 +
        (if (dimensions == 2) bounded.size + 2 else 0) + levels.sumOf { 4 + it.starts.size + it.lists.size }

    /**
     * Write everything to [out] from [at], places first: the lists' absolute positions, so that the
     * shader reads each through the same array as the records.
     */
    fun put(out: FloatArray, at: Int) {
        var next = at + PLACES
        fun ints(v: IntArray): Int {
            val from = next
            for (x in v) out[next++] = x.toFloat()
            return from
        }
        fun list(v: IntArray): Int {
            out[next++] = -1f - v.size
            return ints(v).also { out[next++] = END.toFloat() }
        }
        val nothing = list(IntArray(0))
        out[at] = list(everywhere).toFloat()
        out[at + 1] = ints(leaves).toFloat()
        out[at + 2] = next.toFloat()
        nodes.copyInto(out, next)
        next += nodes.size
        out[at + 3] = nodeCount.toFloat()
        out[at + 4] = (if (dimensions == 2) list(bounded) else nothing).toFloat()
        out[at + 5] = left
        out[at + 6] = bottom
        out[at + 7] = levels.size.toFloat()
        out[at + 8] = next.toFloat()
        var rest = next + 4 * levels.size
        for (l in levels) {
            out[next++] = l.width
            out[next++] = l.across.toFloat()
            out[next++] = l.down.toFloat()
            out[next++] = rest.toFloat()
            val lists = rest + l.starts.size
            for (s in l.starts) out[rest++] = (if (s == NOTHING) nothing else lists + s).toFloat()
            for (e in l.lists) out[rest++] = e.toFloat()
        }
        check(rest == at + size) { "the index said $size floats and wrote ${rest - at}" }
    }

    companion object {
        /** How many drawings a leaf of the tree holds, at most 7. */
        const val LEAF = 4

        /** How far past its edges a square's list looks, in widths of the square. */
        const val REACH = 0.5f

        /** The start of a square's list when it has none. */
        const val NOTHING = -1

        /** What ends a list: larger than any drawing's number, and exact as a float. */
        const val END = 1 shl 24

        /** Squares per drawing to begin with. */
        const val SQUARES = 2.0

        /** The most squares along a side. */
        const val MOST = 512f

        /** About how many entries per drawing the finest squares may have. */
        const val PER_DRAWING = 16L

        /** Floats before the lists. */
        const val PLACES = 9
    }
}
