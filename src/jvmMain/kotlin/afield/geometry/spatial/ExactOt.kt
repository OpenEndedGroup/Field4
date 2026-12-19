@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.geometry.spatial

import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import java.util.stream.IntStream

/**
 * Exact one-to-one optimal transport at stipple and particle scale, with a certificate.
 *
 * [matchPoints] (BSP-OT) is fast and approximate; [assignment] (Hungarian) is exact and `O(n³)`.
 * [ExactOt] sits between them: it starts from the BSP-OT pairing and repairs it into an assignment
 * whose total squared distance is provably within a stated gap of the best possible, usually zero to
 * rounding. The proof is the dual of the assignment problem: a potential `u[i]` per source and
 * `v[j]` per target with `u[i] + v[j] ≤ cost(i, j)` for *every* pair. Any such potentials bound every
 * assignment's cost from below by `Σu + Σv`, so `primal − dual` is how far the answer can possibly
 * be from optimal, measured, not estimated.
 *
 * #### Method
 *
 * The idea follows Genest and Coeurjolly, *Scalable Exact Optimal Transport Assignments* (2026): an
 * approximate bijection plus a sparse candidate graph, repaired with dual information. This
 * implementation is built from that description, not from the paper's code:
 *
 * 1. **Candidates.** Each source may go to its `neighbours` nearest targets (a k-d tree) or to its
 *    BSP-OT partner, which keeps a perfect matching inside the candidate graph.
 * 2. **Auction with ε-scaling** (Bertsekas) on that sparse graph. Targets carry prices `p[j]`;
 *    an unassigned source bids for the candidate minimising `cost + p`, raising its price by the
 *    margin over its second choice plus `ε`. The BSP-OT pairing with zero prices is already
 *    `ε`-optimal for a large enough `ε`, so the first phase starts from it, and each later phase
 *    divides `ε` and re-bids only the sources it unsettles.
 * 3. **Global pricing.** After each phase, `u[i] = min over all j of (cost(i, j) + p[j])` is found
 *    with a branch-and-bound query on the target k-d tree (each node knows its least price). If the
 *    minimiser is not one of `i`'s candidates, that edge was missing from the graph: it is added and
 *    the phase re-bids. With `v[j] = −p[j]` the potentials are feasible for every pair by
 *    construction, so the dual bound is valid for the full dense problem.
 *
 * It stops when the gap falls below [Options.tolerance] times the cost, or when `ε` reaches the
 * rounding floor; [Result.gap] says where it actually stopped.
 */
object ExactOt {
    /** Solver settings; the defaults suit stipple-sized clouds. */
    class Options(
        /** Nearest targets offered to each source before any pricing adds more. */
        val neighbours: Int = 10,
        /** Stop once `gap ≤ tolerance × primal cost`. */
        val tolerance: Double = 1e-9,
        /** `ε` is divided by this between phases. */
        val scaling: Double = 6.0,
        /** An upper limit on ε phases. */
        val maxPhases: Int = 60,
        /** Keep each phase's whole assignment in [Phase.targetOfSource], for drawing the repair. */
        val keepSnapshots: Boolean = false,
    ) {
        init {
            require(neighbours >= 1) { "neighbours must be >= 1" }
            require(tolerance >= 0.0) { "tolerance must be >= 0" }
            require(scaling > 1.0) { "scaling must be > 1" }
            require(maxPhases >= 1) { "maxPhases must be >= 1" }
        }
    }

    /** One ε phase: its assignment's cost, the dual bound and the certified gap between them. */
    class Phase(
        /** The auction's `ε` for this phase. */
        val epsilon: Double,
        /** Total squared distance of the phase's assignment. */
        val primal: Double,
        /** The dual bound `Σu + Σv`: no assignment costs less. */
        val dual: Double,
        /** Bids made in this phase. */
        val bids: Long,
        /** Edges global pricing added to the candidate graph in this phase. */
        val addedEdges: Int,
        /** The phase's assignment, when [Options.keepSnapshots] is on. */
        val targetOfSource: IntArray?,
    ) {
        /** `primal − dual`, never negative except by rounding. */
        val gap: Double get() = primal - dual
    }

    /** A bijection, its cost, and the dual certificate for it. */
    class Result internal constructor(
        /** `targetOfSource[i]` is the unique target assigned to source `i`. */
        val targetOfSource: IntArray,
        /** Total squared distance of the assignment. */
        val primalCost: Double,
        /** A lower bound on every assignment's total squared distance. */
        val dualBound: Double,
        /** Total squared distance of the BSP-OT pairing the repair started from. */
        val startCost: Double,
        /** Every ε phase in order. */
        val phases: List<Phase>,
        /** Candidate edges at the end, after pricing added any. */
        val candidateEdges: Long,
        /** Source potentials `u`; `u[i] + targetPotential[j] ≤ cost(i, j)` for every pair. */
        val sourcePotential: DoubleArray,
        /** Target potentials `v`. */
        val targetPotential: DoubleArray,
        /** Wall time of the whole solve, BSP-OT start included, in milliseconds. */
        val millis: Double,
    ) {
        /** `primalCost − dualBound`: the assignment is at most this far above optimal. */
        val gap: Double get() = (primalCost - dualBound).coerceAtLeast(0.0)

        /** [gap] relative to [primalCost]. */
        val relativeGap: Double get() = if (primalCost == 0.0) 0.0 else gap / primalCost

        /** [primalCost] divided by the number of points, or 0 for an empty match. */
        val meanSquaredDistance: Double
            get() = if (targetOfSource.isEmpty()) 0.0 else primalCost / targetOfSource.size

        /** Bids over all phases. */
        val bids: Long get() = phases.sumOf { it.bids }

        /** [to] rearranged so that element `i` is the target of source `i`. */
        fun <T> reorder(to: List<T>): List<T> {
            require(to.size == targetOfSource.size) { "reorder needs ${targetOfSource.size} targets, got ${to.size}" }
            return List(to.size) { to[targetOfSource[it]] }
        }
    }

    /**
     * Matches sources packed `dim` coordinates apiece in [from] onto targets packed the same way in
     * [to], repairing [start] (a permutation, normally a BSP-OT answer) into a certified assignment.
     */
    fun match(from: DoubleArray, to: DoubleArray, dim: Int, start: IntArray, options: Options = Options()): Result {
        val t0 = System.nanoTime()
        require(dim >= 1 && from.size % dim == 0 && from.size == to.size) { "two clouds of the same size and dimension" }
        val n = from.size / dim
        require(start.size == n) { "start must be a permutation of $n" }
        if (n == 0) return Result(IntArray(0), 0.0, 0.0, 0.0, emptyList(), 0, DoubleArray(0), DoubleArray(0), 0.0)
        require(start.sorted() == List(n) { it }) { "start must be a permutation of $n" }

        // Renumber both clouds along a Z-order curve (sources by where the start sends them), so that
        // a bid's candidates and their prices sit close together in memory. Bidding is memory-bound,
        // and this is worth several times its cost.
        val targetOrder = zOrder(to, dim, n)
        val targetRank = IntArray(n).also { r -> targetOrder.forEachIndexed { rank, j -> r[j] = rank } }
        val sourceOrder = (0 until n).sortedBy { targetRank[start[it]] }.toIntArray()
        val a = DoubleArray(n * dim) { from[sourceOrder[it / dim] * dim + it % dim] }
        val b = DoubleArray(n * dim) { to[targetOrder[it / dim] * dim + it % dim] }
        val s = IntArray(n) { targetRank[start[sourceOrder[it]]] }
        val r = Solver(a, b, dim, n, options).solve(s, t0)

        val targetOfSource = IntArray(n)
        val u = DoubleArray(n)
        val v = DoubleArray(n)
        for (q in 0 until n) {
            targetOfSource[sourceOrder[q]] = targetOrder[r.targetOfSource[q]]
            u[sourceOrder[q]] = r.sourcePotential[q]
            v[targetOrder[q]] = r.targetPotential[q]
        }
        val phases = r.phases.map { ph ->
            val snap = ph.targetOfSource?.let { t -> IntArray(n).also { o -> for (q in 0 until n) o[sourceOrder[q]] = targetOrder[t[q]] } }
            Phase(ph.epsilon, ph.primal, ph.dual, ph.bids, ph.addedEdges, snap)
        }
        return Result(targetOfSource, r.primalCost, r.dualBound, r.startCost, phases, r.candidateEdges, u, v, r.millis)
    }

    /** Indices of the packed points sorted along a Z-order (Morton) curve over their bounding box. */
    private fun zOrder(p: DoubleArray, dim: Int, n: Int): IntArray {
        val lo = DoubleArray(dim) { Double.POSITIVE_INFINITY }
        val hi = DoubleArray(dim) { Double.NEGATIVE_INFINITY }
        for (q in 0 until n) for (c in 0 until dim) { lo[c] = minOf(lo[c], p[q * dim + c]); hi[c] = maxOf(hi[c], p[q * dim + c]) }
        val bits = 60 / dim
        val code = LongArray(n) { q ->
            var m = 0L
            for (c in 0 until dim) {
                val span = hi[c] - lo[c]
                val cell = if (span > 0) ((p[q * dim + c] - lo[c]) / span * ((1L shl bits) - 1)).toLong() else 0L
                for (bit in 0 until bits) if ((cell shr bit) and 1L != 0L) m = m or (1L shl (bit * dim + c))
            }
            m
        }
        return (0 until n).sortedBy { code[it] }.toIntArray()
    }

    private class Solver(val a: DoubleArray, val b: DoubleArray, val dim: Int, val n: Int, val options: Options) {
        val tree = KdTree(b, dim, n)
        val price = DoubleArray(n)
        val owner = IntArray(n) { -1 }
        val touched = BooleanArray(n)
        lateinit var assigned: IntArray
        lateinit var candidates: Array<IntArray>

        fun cost(i: Int, j: Int): Double {
            var s = 0.0
            for (k in 0 until dim) {
                val d = a[i * dim + k] - b[j * dim + k]
                s += d * d
            }
            return s
        }

        fun solve(start: IntArray, t0: Long): Result {
            assigned = start
            for (i in 0 until n) owner[assigned[i]] = i
            // Candidates gather around where the start pairing sends each source, not around the source
            // itself: when the target cloud is shifted or squashed, the targets nearest a source are
            // the wrong ones, but the targets nearest its BSP-OT partner are the right ones.
            val k = minOf(options.neighbours, n)
            candidates = Array(n) { IntArray(0) }
            val targetNeighbours = Array(n) { IntArray(0) }
            IntStream.range(0, n).parallel().forEach { j ->
                val idx = IntArray(k)
                tree.nearest(b, j * dim, k, null, idx, DoubleArray(k))
                targetNeighbours[j] = idx
            }
            for (i in 0 until n) candidates[i] = targetNeighbours[assigned[i]]
            warmPrices(targetNeighbours)
            val startCost = primal()

            // The first ε is a twentieth of the start pairing's mean slack at the warm prices. Larger
            // starts let prices run ahead of the costs on a sparse graph and the first phase turns
            // into a price war; smaller ones make every bid move a price too little. Measured on
            // uniform clouds of 10k and 100k (dev_docs/EXACT_OT.md).
            val u = DoubleArray(n)
            var slack = 0.0
            var scale = 0.0
            for (i in 0 until n) {
                val c = cost(i, assigned[i])
                var best = Double.POSITIVE_INFINITY
                for (j in candidates[i]) best = minOf(best, cost(i, j) + price[j])
                u[i] = best
                slack += c + price[assigned[i]] - best
                scale = maxOf(scale, c)
            }
            val floor = maxOf(scale, 1e-300) * 1e-15
            var eps = maxOf(slack / n * FIRST_EPSILON, floor)
            unsettle(u, eps, null)
            val phases = ArrayList<Phase>()
            var dual = 0.0
            var p = startCost
            while (true) {
                var bids = 0L
                var added = 0
                // Re-bid every source that is not ε-happy, then price; repeat while pricing finds
                // missing edges. After the first round only the sources that just bid are priced,
                // since they are where new edges turn up; a phase ends only on a full pricing that
                // finds nothing, so the certificate always comes from every source.
                var partial = false
                while (true) {
                    touched.fill(false)
                    bids += auction(eps)
                    val grown = price(u, eps, if (partial) touched else null)
                    added += grown.size
                    if (grown.isEmpty()) {
                        if (!partial) break
                        partial = false
                        continue
                    }
                    unsettle(u, eps, grown)
                    partial = true
                }
                p = primal()
                dual = neumaier(u) - neumaier(price)
                phases += Phase(eps, p, dual, bids, added, if (options.keepSnapshots) assigned.copyOf() else null)
                if (p - dual <= options.tolerance * p || eps <= floor || phases.size >= options.maxPhases) break
                eps = maxOf(eps / options.scaling, floor)
                unsettle(u, eps, null)
            }
            val edges = candidates.sumOf { it.size.toLong() }
            return Result(
                assigned, p, dual, startCost, phases, edges, u, DoubleArray(n) { -price[it] },
                (System.nanoTime() - t0) / 1e6,
            )
        }

        /**
         * Prices that make the start pairing nearly complementary-slack. For squared distance the
         * optimal prices have gradient `∇p(y) = 2 (x − y)` at a target `y` whose source is `x`, so the
         * start pairing's displacements give a gradient at every target, and integrating it over the
         * target neighbour graph (least squares, conjugate gradients) gives prices. The auction then
         * only corrects them locally instead of building the whole slope one bid at a time.
         */
        fun warmPrices(nbr: Array<IntArray>) {
            val g = DoubleArray(n * dim)
            for (i in 0 until n) {
                val j = assigned[i]
                for (c in 0 until dim) g[j * dim + c] = 2 * (a[i * dim + c] - b[j * dim + c])
            }
            fun drop(j: Int, k: Int): Double {
                var d = 0.0
                for (c in 0 until dim) d += 0.5 * (g[j * dim + c] + g[k * dim + c]) * (b[j * dim + c] - b[k * dim + c])
                return d
            }
            val rhs = DoubleArray(n)
            val degree = DoubleArray(n)
            for (j in 0 until n) for (k in nbr[j]) if (k != j) {
                val d = drop(j, k)
                rhs[j] += d; rhs[k] -= d
                degree[j] += 1.0; degree[k] += 1.0
            }
            fun laplacian(x: DoubleArray, out: DoubleArray) {
                out.fill(0.0)
                for (j in 0 until n) for (k in nbr[j]) if (k != j) {
                    val d = x[j] - x[k]
                    out[j] += d; out[k] -= d
                }
            }
            // Jacobi-preconditioned conjugate gradients; the Laplacian's null space (a constant) does
            // not matter, prices are defined up to one.
            val x = DoubleArray(n)
            val r = rhs.copyOf()
            val z = DoubleArray(n) { if (degree[it] > 0) r[it] / degree[it] else 0.0 }
            val q = z.copyOf()
            val lq = DoubleArray(n)
            var rz = (0 until n).sumOf { r[it] * z[it] }
            val stop = rz * 1e-16
            for (iteration in 0 until WARM_ITERATIONS) {
                if (rz <= stop) break
                laplacian(q, lq)
                val qlq = (0 until n).sumOf { q[it] * lq[it] }
                if (qlq <= 0.0) break
                val alpha = rz / qlq
                for (j in 0 until n) { x[j] += alpha * q[j]; r[j] -= alpha * lq[j] }
                for (j in 0 until n) z[j] = if (degree[j] > 0) r[j] / degree[j] else 0.0
                val next = (0 until n).sumOf { r[it] * z[it] }
                val beta = next / rz
                rz = next
                for (j in 0 until n) q[j] = z[j] + beta * q[j]
            }
            val lowest = x.min()
            for (j in 0 until n) price[j] = x[j] - lowest
        }

        fun primal(): Double = neumaier(DoubleArray(n) { cost(it, assigned[it]) })

        /** Frees every source (of [only], if given) whose slack against [u] exceeds [eps]. */
        fun unsettle(u: DoubleArray, eps: Double, only: IntArray?) {
            for (i in only ?: IntArray(n) { it }) {
                val j = assigned[i]
                if (j >= 0 && cost(i, j) + price[j] - u[i] > eps) {
                    owner[j] = -1
                    assigned[i] = -1
                }
            }
        }

        /** Gauss–Seidel auction until every source holds a target; returns the number of bids. */
        fun auction(eps: Double): Long {
            val queue = IntArray(n + 1)
            var head = 0
            var tail = 0
            var size = 0
            for (i in 0 until n) if (assigned[i] < 0) { queue[tail] = i; tail = (tail + 1) % queue.size; size++ }
            var bids = 0L
            while (size > 0) {
                val i = queue[head]; head = (head + 1) % queue.size; size--
                var best = Double.POSITIVE_INFINITY
                var second = Double.POSITIVE_INFINITY
                var bj = -1
                for (j in candidates[i]) {
                    val v = cost(i, j) + price[j]
                    if (v < best) { second = best; best = v; bj = j } else if (v < second) second = v
                }
                if (second == Double.POSITIVE_INFINITY) second = best + eps
                price[bj] += second - best + eps
                val old = owner[bj]
                owner[bj] = i
                assigned[i] = bj
                bids++
                touched[i] = true
                if (old >= 0) {
                    assigned[old] = -1
                    queue[tail] = old; tail = (tail + 1) % queue.size; size++
                }
            }
            return bids
        }

        /**
         * Fills [u] with the global minimum of `cost + price` (for the sources in [only], if given;
         * otherwise all). Where that beats the best candidate by more than [eps], the candidate graph
         * is missing something that matters at this ε, and the best few targets the source lacked
         * are added. Leaving smaller misses for a finer phase keeps coarse phases from filling the
         * graph with edges their prices only briefly favour. Returns the sources that gained edges.
         *
         * Prices carry a large linear slope (the transport's mean displacement), which would make
         * the k-d tree's per-node price bounds useless. So the slope `g` is fitted and taken out:
         * `|x − y|² + g·y = |(x − g/2) − y|² + |x|² − |x − g/2|²`, and the query runs at `x − g/2`
         * against the residual prices, which vary on the scale of the point spacing.
         */
        fun price(u: DoubleArray, eps: Double, only: BooleanArray?): IntArray {
            val g = slope()
            val residual = DoubleArray(n) { j ->
                var r = price[j]
                for (c in 0 until dim) r -= g[c] * b[j * dim + c]
                r
            }
            tree.updateMinWeight(residual)
            val m = minOf(PRICED, n)
            val missing = arrayOfNulls<IntArray>(n)
            IntStream.range(0, n).parallel().forEach { i ->
                if (only != null && !only[i]) return@forEach
                val q = DoubleArray(dim)
                var shift = 0.0
                for (c in 0 until dim) {
                    val x = a[i * dim + c]
                    q[c] = x - g[c] / 2
                    shift += x * x - q[c] * q[c]
                }
                val idx = IntArray(m)
                val v = DoubleArray(m)
                tree.nearest(q, 0, m, residual, idx, v)
                // The exact value, not the shifted one, so rounding in the shift never leaks into u.
                u[i] = cost(i, idx[0]) + price[idx[0]]
                var local = Double.POSITIVE_INFINITY
                for (j in candidates[i]) local = minOf(local, cost(i, j) + price[j])
                if (v[0] + shift < local - eps) missing[i] = idx.filter { it >= 0 && it !in candidates[i] }.toIntArray()
            }
            val grown = ArrayList<Int>()
            for (i in 0 until n) missing[i]?.let { if (it.isNotEmpty()) { candidates[i] = candidates[i] + it; grown += i } }
            return grown.toIntArray()
        }

        /** The least-squares slope `g` of the prices over target position, `price ≈ c + g·y`. */
        fun slope(): DoubleArray {
            val d = dim + 1
            val m = Array(d) { DoubleArray(d) }
            val r = DoubleArray(d)
            val row = DoubleArray(d)
            for (j in 0 until n) {
                for (c in 0 until dim) row[c] = b[j * dim + c]
                row[dim] = 1.0
                for (x in 0 until d) {
                    r[x] += row[x] * price[j]
                    for (y in 0 until d) m[x][y] += row[x] * row[y]
                }
            }
            // Gaussian elimination with partial pivoting on the small normal equations.
            for (col in 0 until d) {
                var piv = col
                for (x in col + 1 until d) if (kotlin.math.abs(m[x][col]) > kotlin.math.abs(m[piv][col])) piv = x
                if (kotlin.math.abs(m[piv][col]) < 1e-300) return DoubleArray(dim)
                val t = m[piv]; m[piv] = m[col]; m[col] = t
                val tr = r[piv]; r[piv] = r[col]; r[col] = tr
                for (x in col + 1 until d) {
                    val f = m[x][col] / m[col][col]
                    for (y in col until d) m[x][y] -= f * m[col][y]
                    r[x] -= f * r[col]
                }
            }
            val sol = DoubleArray(d)
            for (x in d - 1 downTo 0) {
                var acc = r[x]
                for (y in x + 1 until d) acc -= m[x][y] * sol[y]
                sol[x] = acc / m[x][x]
            }
            return DoubleArray(dim) { sol[it] }
        }
    }

    private fun neumaier(x: DoubleArray): Double {
        var s = 0.0
        var c = 0.0
        for (v in x) {
            val t = s + v
            c += if (kotlin.math.abs(s) >= kotlin.math.abs(v)) (s - t) + v else (v - t) + s
            s = t
        }
        return s + c
    }

    /** A k-d tree over packed points that answers k-best queries of `distance² + weight[j]`. */
    private class KdTree(val pts: DoubleArray, val dim: Int, n: Int) {
        val perm = IntArray(n) { it }
        private val lo = ArrayList<Int>()
        private val hi = ArrayList<Int>()
        private val left = ArrayList<Int>()
        private val right = ArrayList<Int>()
        private val boxes = ArrayList<DoubleArray>()
        lateinit var minWeight: DoubleArray
        lateinit var loA: IntArray
        lateinit var hiA: IntArray
        lateinit var leftA: IntArray
        lateinit var rightA: IntArray

        init {
            build(0, n)
            loA = lo.toIntArray(); hiA = hi.toIntArray(); leftA = left.toIntArray(); rightA = right.toIntArray()
            minWeight = DoubleArray(loA.size)
        }

        private fun build(s: Int, e: Int): Int {
            val node = lo.size
            lo += s; hi += e; left += -1; right += -1
            val box = DoubleArray(2 * dim) { if (it < dim) Double.POSITIVE_INFINITY else Double.NEGATIVE_INFINITY }
            for (q in s until e) for (k in 0 until dim) {
                val v = pts[perm[q] * dim + k]
                if (v < box[k]) box[k] = v
                if (v > box[dim + k]) box[dim + k] = v
            }
            boxes += box
            if (e - s > LEAF) {
                var axis = 0
                for (k in 1 until dim) if (box[dim + k] - box[k] > box[dim + axis] - box[axis]) axis = k
                val m = (s + e) / 2
                select(s, e - 1, m, axis)
                val l = build(s, m)
                val r = build(m, e)
                left[node] = l; right[node] = r
            }
            return node
        }

        private fun select(s0: Int, e0: Int, m: Int, axis: Int) {
            var s = s0
            var e = e0
            while (s < e) {
                val pivot = pts[perm[(s + e) ushr 1] * dim + axis]
                var i = s
                var j = e
                while (i <= j) {
                    while (pts[perm[i] * dim + axis] < pivot) i++
                    while (pts[perm[j] * dim + axis] > pivot) j--
                    if (i <= j) { val t = perm[i]; perm[i] = perm[j]; perm[j] = t; i++; j-- }
                }
                if (m <= j) e = j else if (m >= i) s = i else return
            }
        }

        fun updateMinWeight(w: DoubleArray) {
            for (node in loA.indices.reversed()) {
                minWeight[node] = if (leftA[node] < 0) {
                    var m = Double.POSITIVE_INFINITY
                    for (q in loA[node] until hiA[node]) m = minOf(m, w[perm[q]])
                    m
                } else minOf(minWeight[leftA[node]], minWeight[rightA[node]])
            }
        }

        private fun boxDistance(node: Int, q: DoubleArray, o: Int): Double {
            val box = boxes[node]
            var s = 0.0
            for (k in 0 until dim) {
                val x = q[o + k]
                val d = if (x < box[k]) box[k] - x else if (x > box[dim + k]) x - box[dim + k] else 0.0
                s += d * d
            }
            return s
        }

        /** The [k] smallest `distance² + w[j]` from the point at `q[o..]`, ascending, into [idx]/[value]. */
        fun nearest(q: DoubleArray, o: Int, k: Int, w: DoubleArray?, idx: IntArray, value: DoubleArray) {
            idx.fill(-1)
            value.fill(Double.POSITIVE_INFINITY)
            visit(0, q, o, k, w, idx, value)
        }

        private fun visit(node: Int, q: DoubleArray, o: Int, k: Int, w: DoubleArray?, idx: IntArray, value: DoubleArray) {
            if (leftA[node] < 0) {
                for (s in loA[node] until hiA[node]) {
                    val j = perm[s]
                    var d = if (w == null) 0.0 else w[j]
                    for (c in 0 until dim) {
                        val t = q[o + c] - pts[j * dim + c]
                        d += t * t
                    }
                    if (d < value[k - 1]) {
                        var p = k - 1
                        while (p > 0 && value[p - 1] > d) { value[p] = value[p - 1]; idx[p] = idx[p - 1]; p-- }
                        value[p] = d; idx[p] = j
                    }
                }
                return
            }
            val l = leftA[node]
            val r = rightA[node]
            val bl = boxDistance(l, q, o) + (if (w == null) 0.0 else minWeight[l])
            val br = boxDistance(r, q, o) + (if (w == null) 0.0 else minWeight[r])
            if (bl <= br) {
                if (bl < value[k - 1]) visit(l, q, o, k, w, idx, value)
                if (br < value[k - 1]) visit(r, q, o, k, w, idx, value)
            } else {
                if (br < value[k - 1]) visit(r, q, o, k, w, idx, value)
                if (bl < value[k - 1]) visit(l, q, o, k, w, idx, value)
            }
        }

        companion object {
            const val LEAF = 8
        }
    }

    /** Targets pricing offers a source once it finds the source's candidates lack the best one. */
    private const val PRICED = 4

    /** Conjugate-gradient steps spent integrating the start pairing's price gradient. */
    private const val WARM_ITERATIONS = 1000

    /** The first ε as a fraction of the start pairing's mean slack. */
    private const val FIRST_EPSILON = 0.05
}

/**
 * Matches [from] onto [to] one-to-one exactly, with a certificate: the BSP-OT pairing of
 * [matchPoints] repaired by [ExactOt] until [ExactOt.Result.gap], the most its total squared distance
 * can exceed the optimum, is below `tolerance` times the cost. The answer [assignment] would give,
 * for clouds far larger than [assignment] can take.
 */
fun matchPointsExact(
    from: List<Vec2>,
    to: List<Vec2>,
    neighbours: Int = 10,
    tolerance: Double = 1e-9,
    keepSnapshots: Boolean = false,
): ExactOt.Result {
    require(from.size == to.size) { "matchPointsExact needs two clouds of the same size, got ${from.size} and ${to.size}" }
    val t0 = System.nanoTime()
    val start = matchPoints(from, to).targetOfSource
    fun pack(p: List<Vec2>) = DoubleArray(p.size * 2) { if (it % 2 == 0) p[it / 2].x.toDouble() else p[it / 2].y.toDouble() }
    val r = ExactOt.match(pack(from), pack(to), 2, start, ExactOt.Options(neighbours, tolerance, keepSnapshots = keepSnapshots))
    return r.withMillis((System.nanoTime() - t0) / 1e6)
}

/** The [Vec3] form of [matchPointsExact], starting from the 3D [matchPoints]. */
@JvmName("matchPointsExact3")
fun matchPointsExact(
    from: List<Vec3>,
    to: List<Vec3>,
    neighbours: Int = 12,
    tolerance: Double = 1e-9,
    keepSnapshots: Boolean = false,
): ExactOt.Result {
    require(from.size == to.size) { "matchPointsExact needs two clouds of the same size, got ${from.size} and ${to.size}" }
    val t0 = System.nanoTime()
    val start = matchPoints(from, to).targetOfSource
    fun pack(p: List<Vec3>) = DoubleArray(p.size * 3) {
        val v = p[it / 3]
        when (it % 3) {
            0 -> v.x.toDouble()
            1 -> v.y.toDouble()
            else -> v.z.toDouble()
        }
    }
    val r = ExactOt.match(pack(from), pack(to), 3, start, ExactOt.Options(neighbours, tolerance, keepSnapshots = keepSnapshots))
    return r.withMillis((System.nanoTime() - t0) / 1e6)
}

private fun ExactOt.Result.withMillis(ms: Double) = ExactOt.Result(
    targetOfSource, primalCost, dualBound, startCost, phases, candidateEdges, sourcePotential, targetPotential, ms,
)
