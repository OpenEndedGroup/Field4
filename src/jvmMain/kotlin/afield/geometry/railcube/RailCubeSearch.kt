package afield.geometry.railcube

import kotlin.math.abs
import kotlin.math.min

/**
 * Depth-first search for every Rail Cube layout an inventory can make, or for the best-scoring one.
 *
 * The search places blocks one at a time from the cross and backs out of a branch as soon as it
 * cannot close:
 *
 * - **collision**: a block overlapping track or the train's clearance;
 * - **distance**: the origin further away (Manhattan) than the remaining blocks can travel;
 * - **parity**: every block moves the train to a cube of the other checkerboard colour, so distance
 *   and remaining blocks must agree in parity;
 * - **turns**: each curve is a quarter turn, so getting back to the start orientation needs at least a
 *   certain number of curves, and the rest must cancel in pairs;
 * - **endings**: with seven blocks left the end pose must be reachable at all, and with six or fewer
 *   the search stops guessing and only tries the precomputed endings that land exactly on the start
 *   with exactly the blocks in hand;
 * - **score** (in [Mode.BEST]): orientations can only grow by one per remaining curve, and the side
 *   and repeats can only grow, so a branch whose best case cannot beat the best so far is dropped.
 *
 * The cross is only taken the second time at the origin heading +y. Taking it at -y is the same layout
 * walked in the other order around its two loops, so this halves the work without losing a layout.
 *
 * The search is incremental: [step] does a bounded amount of work and returns, so a box can run it a
 * few thousand nodes per frame, draw [currentRoute] as it goes, and scrub through [solutions].
 *
 * ```kotlin
 * val search = RailCubeSearch(RailInventory(2, 3, 3, 0, 0))
 * search.runToEnd()
 * println("${search.solutionCount} layouts")
 * ```
 */
class RailCubeSearch(
    /** The blocks to use, every one of them. */
    val inventory: RailInventory,
    /** Count every layout, or look for the best score. */
    val mode: Mode = Mode.COUNT,
    /** Turn every pruning rule off except collisions (for checking that the pruning loses nothing). */
    val prune: Boolean = true,
    /** How many layouts to keep (all are counted). */
    val keep: Int = 10_000,
    /** Blocks every layout must start with after the cross, to search the completions of a partial layout. */
    val prefix: String = "",
) {
    /** What the search is for. */
    enum class Mode {
        /** Count every layout. */
        COUNT,
        /** Find the best score, and every layout tied with it. */
        BEST,
    }

    /** One finished layout. Metrics are filled in [Mode.BEST], and on demand by [RailLayout.metrics]. */
    data class Found(val route: String, val metrics: RailMetrics?)

    private val total = inventory.length

    // ---- the integer world ----------------------------------------------------------------------

    private companion object {
        const val G = 128
        const val OFF = 64
        fun idx(x: Int, y: Int, z: Int) = ((x + OFF) * G + (y + OFF)) * G + (z + OFF)
        fun off(v: V3i) = (v.x * G + v.y) * G + v.z

        val ORIENTS: List<RailOrientation> = RailOrientation.ALL
        val ORIENT_ID: Map<RailOrientation, Int> = ORIENTS.withIndex().associate { it.value to it.index }
        val START_ID = ORIENT_ID.getValue(RailCube.START.orientation)
        val CROSS_RETURN: Set<Int> = setOf(
            ORIENT_ID.getValue(RailOrientation(V3i(0, 0, -1), V3i(0, 1, 0))),
            ORIENT_ID.getValue(RailOrientation(V3i(0, 0, -1), V3i(0, -1, 0))),
        )
        val CANONICAL_CROSS = ORIENT_ID.getValue(RailOrientation(V3i(0, 0, -1), V3i(0, 1, 0)))
        val PIECES = RailPiece.entries
        val NP = PIECES.size

        // Per (orientation, piece): next orientation, world displacement, material and train offsets.
        val NEXT = IntArray(24 * NP)
        val DX = IntArray(24 * NP); val DY = IntArray(24 * NP); val DZ = IntArray(24 * NP)
        val MAT = arrayOfNulls<IntArray>(24 * NP)
        val TRAIN = arrayOfNulls<IntArray>(24 * NP)
        // Per orientation: the world cells' min/max are needed for the bounding box.
        val MATV = arrayOfNulls<List<V3i>>(24 * NP)

        /** Quarter turns needed to reach each orientation from the start orientation. */
        val TURNS = IntArray(24) { -1 }

        init {
            for ((o, orient) in ORIENTS.withIndex()) for ((p, piece) in PIECES.withIndex()) {
                val k = o * NP + p
                NEXT[k] = ORIENT_ID.getValue(orient.compose(piece.turn))
                val d = orient.toWorld(piece.delta)
                DX[k] = d.x; DY[k] = d.y; DZ[k] = d.z
                MATV[k] = piece.material.map(orient::toWorld)
                MAT[k] = MATV[k]!!.map(::off).toIntArray()
                TRAIN[k] = piece.train.map { off(orient.toWorld(it)) }.toIntArray()
            }
            TURNS[START_ID] = 0
            val queue = ArrayDeque(listOf(START_ID))
            while (queue.isNotEmpty()) {
                val o = queue.removeFirst()
                for (p in PIECES.filter { it.isCurve }) {
                    val n = NEXT[o * NP + p.ordinal]
                    if (TURNS[n] < 0) { TURNS[n] = TURNS[o] + 1; queue.addLast(n) }
                }
            }
        }

        // Per orientation: its frame rows (heading, left, up) and the start orientation seen from it.
        val FRAME = IntArray(24 * 9).also { a ->
            for ((o, r) in ORIENTS.withIndex()) {
                listOf(r.heading, r.left, r.up).forEachIndexed { row, v -> a[o * 9 + row * 3] = v.x; a[o * 9 + row * 3 + 1] = v.y; a[o * 9 + row * 3 + 2] = v.z }
            }
        }
        val REL_O = IntArray(24) { ORIENT_ID.getValue(ORIENTS[it].relative(RailCube.START.orientation)) }

        /** The start pose seen from (x, y, z, o): position and orientation packed into one Long. */
        fun relativeKey(x: Int, y: Int, z: Int, o: Int): Long {
            val f = o * 9
            val rx = -(FRAME[f] * x + FRAME[f + 1] * y + FRAME[f + 2] * z)
            val ry = -(FRAME[f + 3] * x + FRAME[f + 4] * y + FRAME[f + 5] * z)
            val rz = -(FRAME[f + 6] * x + FRAME[f + 7] * y + FRAME[f + 8] * z)
            return ((rx + 64L) shl 14) or ((ry + 64L) shl 7) or (rz + 64L) or (REL_O[o].toLong() shl 21)
        }

        fun countsKey(c: IntArray) = (c[0].toLong() shl 0) or (c[1].toLong() shl 4) or (c[2].toLong() shl 8) or
            (c[3].toLong() shl 12) or (c[4].toLong() shl 16)

        // Single blocks in the order I L R O S X.
        val SINGLES = listOf(3, 1, 2, 4, 0, 5).map { byteArrayOf(it.toByte()) }

        const val TAIL = 6
        const val REACH = 7

        /** Endings of up to [TAIL] blocks (no cross), keyed by the blocks they use and where they land. */
        val TAILS: Map<Long, List<ByteArray>> by lazy {
            val out = HashMap<Long, MutableList<ByteArray>>()
            val word = IntArray(TAIL)
            fun visit(n: Int, x: Int, y: Int, z: Int, o: Int, counts: IntArray) {
                // From the identity start, landing at (x,y,z,o) means: the target seen from a pose is (x,y,z,o).
                val key = (((x + 64L) shl 14) or ((y + 64L) shl 7) or (z + 64L) or (o.toLong() shl 21)) or (countsKey(counts) shl 26)
                out.getOrPut(key) { ArrayList() }.add(ByteArray(n) { word[it].toByte() })
                if (n == TAIL) return
                for (p in 0 until 5) {
                    val k = o * NP + p
                    word[n] = p; counts[p]++
                    visit(n + 1, x + DX[k], y + DY[k], z + DZ[k], NEXT[k], counts)
                    counts[p]--
                }
            }
            visit(0, 0, 0, 0, START_ID, IntArray(5))
            out
        }

        /** (blocks left, relative start pose) pairs that some sequence of that many blocks can reach. */
        val REACHABLE: Set<Long> by lazy {
            val out = HashSet<Long>()
            var layer = setOf(Triple(V3i(0, 0, 0), START_ID, 0))
            for (n in 0..REACH) {
                for ((p, o) in layer) out += (n.toLong() shl 32) or (((p.x + 64L) shl 14) or ((p.y + 64L) shl 7) or (p.z + 64L) or (o.toLong() shl 21))
                layer = layer.flatMap { (p, o) ->
                    (0 until 5).map { pc -> val k = o * NP + pc; Triple(V3i(p.x + DX[k], p.y + DY[k], p.z + DZ[k]), NEXT[k], 0) }
                }.toSet()
            }
            out
        }
    }

    // ---- mutable search state -------------------------------------------------------------------

    private val material = ByteArray(G * G * G)
    private val train = ByteArray(G * G * G)
    private val left = intArrayOf(inventory.s, inventory.l, inventory.r, inventory.i, inventory.o, inventory.crosses - 1)
    private val depthCap = total + 1
    private val px = IntArray(depthCap); private val py = IntArray(depthCap); private val pz = IntArray(depthCap)
    private val po = IntArray(depthCap)
    private val route = IntArray(depthCap)
    private var log = IntArray(1024)
    private var logSize = 0
    private val bounds = Array(depthCap) { IntArray(6) }
    private val seenCount = IntArray(24)
    private val seen = IntArray(depthCap)
    private val repeats = IntArray(depthCap)
    private var depth = 0 // pieces placed after the initial cross
    // Where the log stood before each placement, so undo knows how far to unwind.
    private val markStack = IntArray(depthCap + 1)
    private var markBefore = 0

    private val trainBound = inventory.s + 4 * inventory.l + 4 * inventory.r + inventory.i + 3 * inventory.o + 1

    private class Frame(val choices: List<ByteArray>, var next: Int = 0, var pushed: Int = 0)
    private val frames = ArrayList<Frame>()

    /** Nodes (blocks placed) so far. */
    var nodes = 0L
        private set

    /** Layouts found so far. */
    var solutionCount = 0L
        private set

    /** The first [keep] layouts found (in [Mode.BEST], those tied with the best). */
    val solutions = ArrayList<Found>()

    /** The best score so far ([Mode.BEST]). */
    var bestScore = Int.MIN_VALUE
        private set

    /** Whether the whole tree has been searched. */
    val finished: Boolean get() = frames.isEmpty()

    init {
        require(inventory.crosses == 2) { "a layout passes the cross exactly twice" }
        // The cross block sits at the origin, its train cell above it.
        material[idx(0, 0, 0)] = 1
        train[idx(0, 0, 1)] = 1
        val k = START_ID * NP + RailPiece.X.ordinal
        px[0] = DX[k]; py[0] = DY[k]; pz[0] = DZ[k]; po[0] = NEXT[k]
        seenCount[START_ID]++; seen[0] = 1
        if (seenCount[po[0]]++ == 0) seen[0]++
        route[0] = RailPiece.X.ordinal
        val parityOk = inventory.s % 2 == 0 && (inventory.l + inventory.r + inventory.i + inventory.o) % 2 == 0
        val prefixFits = prefix.all { c -> placeLogged(RailPiece.of(c).ordinal) }
        if ((parityOk || !prune) && prefixFits) frames += Frame(choicesHere())
    }

    private fun remaining() = left[0] + left[1] + left[2] + left[3] + left[4] + left[5]

    private fun choicesHere(): List<ByteArray> {
        val n = remaining()
        if (!prune || n > TAIL) return SINGLES
        val key = relativeKey(px[depth], py[depth], pz[depth], po[depth]) or
            (countsKey(intArrayOf(left[0] + left[5], left[1], left[2], left[3], left[4])) shl 26)
        val tails = TAILS[key] ?: return emptyList()
        if (left[5] == 0) return tails
        // One straight in each ending can be the second pass of the cross.
        return tails.flatMap { t -> t.indices.filter { t[it].toInt() == 0 }.map { i -> t.copyOf().also { it[i] = RailPiece.X.ordinal.toByte() } } }
    }

    /** Whether the train at (x,y,z,o) with the blocks left can still close the loop. */
    private fun reachable(x: Int, y: Int, z: Int, o: Int): Boolean {
        val n = remaining()
        val c = left[5]
        val distance = abs(x) + abs(y) + abs(z)
        if (distance > left[0] + 3 * (left[1] + left[2] + left[3]) + left[4] + c) return false
        if ((distance + n) % 2 != 0) return false
        if (distance == 0) {
            if (n == 0) return o == START_ID
            if (c != 1 || o !in CROSS_RETURN) return false
        }
        val rel = relativeKey(x, y, z, o)
        val turns = TURNS[((rel shr 21) and 31).toInt()]
        val curves = left[1] + left[2] + left[3] + left[4]
        if (curves < turns || (curves - turns) % 2 != 0) return false
        if (n <= REACH && ((n.toLong() shl 32) or rel) !in REACHABLE) return false
        return true
    }

    /** Put [p] down at the current pose, or return false and change nothing. */
    private fun place(p: Int): Boolean {
        val have = left[p]
        if (have == 0) return false
        val x = px[depth]; val y = py[depth]; val z = pz[depth]; val o = po[depth]
        val k = o * NP + p
        val nx = x + DX[k]; val ny = y + DY[k]; val nz = z + DZ[k]; val no = NEXT[k]
        nodes++
        left[p]--
        if (prune && !reachable(nx, ny, nz, no)) { left[p]++; return false }
        val here = idx(x, y, z)
        val b = bounds[depth]
        val nb = bounds[depth + 1]
        b.copyInto(nb)
        if (p == RailPiece.X.ordinal) {
            if (x != 0 || y != 0 || z != 0 || o !in CROSS_RETURN || o != CANONICAL_CROSS) { left[p]++; return false }
        } else {
            val m = MAT[k]!!; val t = TRAIN[k]!!
            for (d in m) { val c = here + d; if (material[c].toInt() != 0 || train[c].toInt() != 0) { left[p]++; return false } }
            for (d in t) { if (material[here + d].toInt() != 0) { left[p]++; return false } }
            if (logSize + m.size + t.size + 2 > log.size) log = log.copyOf(log.size * 2)
            for (d in m) { material[here + d] = 1; log[logSize++] = here + d }
            log[logSize++] = -1
            for (d in t) { train[here + d]++; log[logSize++] = here + d }
            log[logSize++] = -2
            for (v in MATV[k]!!) {
                val cx = x + v.x; val cy = y + v.y; val cz = z + v.z
                if (cx < nb[0]) nb[0] = cx; if (cx > nb[1]) nb[1] = cx
                if (cy < nb[2]) nb[2] = cy; if (cy > nb[3]) nb[3] = cy
                if (cz < nb[4]) nb[4] = cz; if (cz > nb[5]) nb[5] = cz
            }
        }
        depth++
        px[depth] = nx; py[depth] = ny; pz[depth] = nz; po[depth] = no
        route[depth] = p
        seen[depth] = seen[depth - 1] + if (seenCount[no]++ == 0) 1 else 0
        repeats[depth] = repeats[depth - 1] + if (depth >= 2 && route[depth - 1] == p && route[depth - 2] == p) 1 else 0
        markStack[depth] = markBefore
        return true
    }

    private fun placeLogged(p: Int): Boolean {
        markBefore = logSize
        return place(p)
    }

    private fun undo() {
        val p = route[depth]
        val no = po[depth]
        if (--seenCount[no] < 0) error("orientation bookkeeping underflow")
        val start = markStack[depth]
        if (p != RailPiece.X.ordinal) {
            // Unwind train cells, then material cells.
            var i = logSize - 1
            check(log[i] == -2)
            i--
            while (log[i] != -1) { train[log[i]]--; i-- }
            i--
            while (i >= start) { material[log[i]] = 0; i-- }
        }
        logSize = start
        left[p]++
        depth--
    }

    private fun complete() = remaining() == 0 && px[depth] == 0 && py[depth] == 0 && pz[depth] == 0 && po[depth] == START_ID

    private fun upperBound(): Int {
        val b = bounds[depth]
        val side = maxOf(b[1] - b[0], b[3] - b[2], b[5] - b[4]) + 1
        val curves = left[1] + left[2] + left[3] + left[4]
        return trainBound + min(24, seen[depth] + curves) - side - repeats[depth] + 10
    }

    /** The blocks placed so far, from the cross. */
    fun currentRoute(): String = (0..depth).joinToString("") { PIECES[route[it]].letter.toString() }

    /** Do up to [budget] units of work (one unit tries one choice). Returns true while there is more to do. */
    fun step(budget: Int = 10_000): Boolean {
        var work = 0
        while (frames.isNotEmpty() && work < budget) {
            work++
            val top = frames.last()
            repeat(top.pushed) { undo() }
            top.pushed = 0
            if (top.next >= top.choices.size) { frames.removeAt(frames.size - 1); continue }
            val seq = top.choices[top.next++]
            var ok = true
            for (b in seq) {
                if (placeLogged(b.toInt())) top.pushed++ else { ok = false; break }
            }
            if (!ok) { repeat(top.pushed) { undo() }; top.pushed = 0; continue }
            if (remaining() == 0) {
                if (complete()) found()
                continue
            }
            if (mode == Mode.BEST && solutionCount > 0 && upperBound() < bestScore) continue
            frames += Frame(choicesHere())
        }
        return frames.isNotEmpty()
    }

    /** Search everything (or until [maxNodes]); returns whether it finished. */
    fun runToEnd(maxNodes: Long = Long.MAX_VALUE): Boolean {
        while (step() && nodes < maxNodes) { /* keep going */ }
        return finished
    }

    private fun found() {
        val letters = currentRoute()
        when (mode) {
            Mode.COUNT -> {
                solutionCount++
                if (solutions.size < keep) solutions += Found(letters, null)
            }
            Mode.BEST -> {
                val b = bounds[depth]
                val side = maxOf(b[1] - b[0], b[3] - b[2], b[5] - b[4]) + 1
                // Cheapest test first: even a knot cannot lift this one to the best so far.
                if (solutionCount > 0 && trainBound + seen[depth] - side - repeats[depth] + 10 < bestScore) { solutionCount++; return }
                solutionCount++
                val metrics = RailLayout.parse(letters).metrics()
                if (metrics.score > bestScore) { bestScore = metrics.score; solutions.clear() }
                if (metrics.score == bestScore && solutions.size < keep) solutions += Found(letters, metrics)
            }
        }
    }
}
