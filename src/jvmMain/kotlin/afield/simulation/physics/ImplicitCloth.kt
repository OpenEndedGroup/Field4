package afield.simulation.physics

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Implicit-Euler cloth posed as an optimisation, with three solvers for the same step.
 *
 * One backward-Euler step of a mass-spring sheet is the minimiser of the *incremental potential*
 *
 *   E(x) = 1/(2h²) · Σ m ‖x_i − x̃_i‖² + Σ_springs ½ k (‖x_a − x_b‖ − L)² + Σ m g y_i,
 *
 * with `x̃ = x + h·v` the inertial prediction. [energy], [gradient] and the per-vertex 3×3
 * [Hessian blocks][vertexHessian] are evaluated on a grid of structural, shear and bending
 * springs; [residual] is `‖∇E‖` over the free vertices, the number every solver is driving
 * to zero. Two iterations are provided over the same state:
 *
 * - [vbdIteration], Vertex Block Descent: a Gauss–Seidel sweep that moves one vertex at a time
 *   by a Newton step on its own 3×3 block, with a backtracking guard so no move raises E;
 * - [newtonIteration], one Newton step whose linear system is solved by preconditioned
 *   conjugate gradients on spring Hessians projected to be positive semidefinite, then a
 *   backtracking line search.
 *
 *   val c = ImplicitCloth.grid(12, 12, spacing = 0.1)
 *   repeat(60) {
 *       c.beginStep()
 *       repeat(20) { c.vbdIteration() }
 *       c.endStep()
 *   }
 *
 * Positions and velocities are flat `DoubleArray`s, three per vertex. A pinned vertex never
 * moves. Anything else that acts on one vertex at a time (a grab spring, a collider's contact
 * penalty) joins E as a [VertexPotential] in [potentials]; every solver sees it. [Cloth.stepImplicit]
 * is how a [Cloth] on a [SimdVerlet] is stepped this way, with its pins, grab and colliders.
 */
class ImplicitCloth(
    /** Vertex positions, `[x0, y0, z0, x1, ...]`. */
    val x: DoubleArray,
    /** Per-vertex mass. */
    val mass: DoubleArray,
    /** Spring endpoints, two indices per spring. */
    val springs: IntArray,
    /** Rest length per spring. */
    val restLength: DoubleArray,
    /** Stiffness per spring. */
    val stiffness: DoubleArray,
    /** `true` for a vertex that never moves. */
    val pinned: BooleanArray,
    /** Time step. */
    var h: Double = 1.0 / 60.0,
    /** Gravity, along −y. */
    var gravity: Double = 9.8,
) {
    /** Number of vertices. */
    val n: Int = mass.size

    /** Velocities, three per vertex. */
    val v = DoubleArray(3 * n)

    /** The inertial target `x + h·v` of the step in progress. */
    val xTilde = DoubleArray(3 * n)

    private val xStart = DoubleArray(3 * n)

    /**
     * A term of E that depends on one vertex at a time: `Σ_i φ(i, x_i)`. [add] returns `φ` at
     * `(x, y, z)` for vertex [i] and, when [g] / [hb] are non-null, adds its gradient (3) and a
     * positive-semidefinite 3×3 Hessian block (9, row-major) into them.
     */
    fun interface VertexPotential {
        /** See [VertexPotential]. */
        fun add(i: Int, x: Double, y: Double, z: Double, g: DoubleArray?, hb: DoubleArray?): Double
    }

    /** Extra per-vertex terms of E, summed over every vertex by every solver. */
    val potentials: MutableList<VertexPotential> = ArrayList()

    private val scratch3 = DoubleArray(3)
    private val scratch9 = DoubleArray(9)

    private fun potentialAt(i: Int, at: DoubleArray, g: DoubleArray?, hb: DoubleArray?): Double {
        var e = 0.0
        for (p in potentials) e += p.add(i, at[3 * i], at[3 * i + 1], at[3 * i + 2], g, hb)
        return e
    }

    /** For each vertex, the springs touching it (CSR offsets into [adjSprings]). */
    val adjOffset: IntArray

    /** Spring indices grouped by vertex; see [adjOffset]. */
    val adjSprings: IntArray

    init {
        val count = IntArray(n)
        for (s in 0 until springs.size / 2) {
            count[springs[2 * s]]++
            count[springs[2 * s + 1]]++
        }
        adjOffset = IntArray(n + 1)
        for (i in 0 until n) adjOffset[i + 1] = adjOffset[i] + count[i]
        adjSprings = IntArray(adjOffset[n])
        val fill = adjOffset.copyOf()
        for (s in 0 until springs.size / 2) {
            adjSprings[fill[springs[2 * s]]++] = s
            adjSprings[fill[springs[2 * s + 1]]++] = s
        }
    }

    /** Fixes the inertial target from the current state; call once before a step's iterations. */
    fun beginStep() {
        for (i in 0 until 3 * n) {
            xStart[i] = x[i]
            xTilde[i] = x[i] + h * v[i]
        }
        for (i in 0 until n) if (pinned[i]) for (c in 0..2) xTilde[3 * i + c] = x[3 * i + c]
        // start the iterations from the inertial prediction
        for (i in 0 until 3 * n) x[i] = xTilde[i]
    }

    /** Sets `v = (x − x_start)/h` after a step's iterations. */
    fun endStep() {
        for (i in 0 until 3 * n) v[i] = (x[i] - xStart[i]) / h
    }

    /** The incremental potential at [at] (default: the current positions). */
    fun energy(at: DoubleArray = x): Double {
        var e = 0.0
        val ih2 = 1.0 / (2 * h * h)
        for (i in 0 until n) {
            val dx = at[3 * i] - xTilde[3 * i]
            val dy = at[3 * i + 1] - xTilde[3 * i + 1]
            val dz = at[3 * i + 2] - xTilde[3 * i + 2]
            e += ih2 * mass[i] * (dx * dx + dy * dy + dz * dz) + mass[i] * gravity * at[3 * i + 1]
        }
        for (s in 0 until springs.size / 2) {
            val a = springs[2 * s]
            val b = springs[2 * s + 1]
            val l = dist(at, a, b) - restLength[s]
            e += 0.5 * stiffness[s] * l * l
        }
        if (potentials.isNotEmpty()) for (i in 0 until n) e += potentialAt(i, at, null, null)
        return e
    }

    /** Writes `∇E` at [at] into [out], zero at pinned vertices. */
    fun gradient(out: DoubleArray, at: DoubleArray = x) {
        val ih2 = 1.0 / (h * h)
        for (i in 0 until n) {
            for (c in 0..2) out[3 * i + c] = ih2 * mass[i] * (at[3 * i + c] - xTilde[3 * i + c])
            out[3 * i + 1] += mass[i] * gravity
        }
        if (potentials.isNotEmpty()) for (i in 0 until n) {
            scratch3.fill(0.0)
            potentialAt(i, at, scratch3, null)
            for (c in 0..2) out[3 * i + c] += scratch3[c]
        }
        for (s in 0 until springs.size / 2) {
            val a = springs[2 * s]
            val b = springs[2 * s + 1]
            val d = dist(at, a, b)
            if (d < 1e-12) continue
            val f = stiffness[s] * (d - restLength[s]) / d
            for (c in 0..2) {
                val g = f * (at[3 * a + c] - at[3 * b + c])
                out[3 * a + c] += g
                out[3 * b + c] -= g
            }
        }
        for (i in 0 until n) if (pinned[i]) for (c in 0..2) out[3 * i + c] = 0.0
    }

    /** `‖∇E‖₂` over the free vertices at the current positions. */
    fun residual(): Double {
        val g = DoubleArray(3 * n)
        gradient(g)
        return sqrt(g.sumOf { it * it })
    }

    /**
     * The gradient and 3×3 Hessian block of E with respect to vertex [i] alone, written into
     * [g] (3) and [hb] (9, row-major). Spring blocks are projected to be positive semidefinite by
     * clamping the transverse term `1 − L/ℓ` at zero.
     */
    fun vertexHessian(i: Int, g: DoubleArray, hb: DoubleArray, at: DoubleArray = x) {
        val ih2 = 1.0 / (h * h)
        for (c in 0..2) g[c] = ih2 * mass[i] * (at[3 * i + c] - xTilde[3 * i + c])
        g[1] += mass[i] * gravity
        hb.fill(0.0)
        hb[0] = ih2 * mass[i]; hb[4] = hb[0]; hb[8] = hb[0]
        for (k in adjOffset[i] until adjOffset[i + 1]) {
            val s = adjSprings[k]
            val o = if (springs[2 * s] == i) springs[2 * s + 1] else springs[2 * s]
            addSpringBlock(s, i, o, at, g, hb)
        }
        if (potentials.isNotEmpty()) potentialAt(i, at, g, hb)
    }

    private fun addSpringBlock(s: Int, i: Int, o: Int, at: DoubleArray, g: DoubleArray?, hb: DoubleArray) {
        val ux = at[3 * i] - at[3 * o]
        val uy = at[3 * i + 1] - at[3 * o + 1]
        val uz = at[3 * i + 2] - at[3 * o + 2]
        val d = sqrt(ux * ux + uy * uy + uz * uz)
        if (d < 1e-12) return
        val k = stiffness[s]
        val L = restLength[s]
        val u = doubleArrayOf(ux / d, uy / d, uz / d)
        if (g != null) for (c in 0..2) g[c] += k * (d - L) * u[c]
        val t = max(0.0, 1.0 - L / d)
        for (r in 0..2) for (c in 0..2) {
            val uu = u[r] * u[c]
            hb[3 * r + c] += k * (uu + t * ((if (r == c) 1.0 else 0.0) - uu))
        }
    }

    /**
     * One Vertex Block Descent sweep: every free vertex in index order takes a Newton step on its
     * own 3×3 block, halved until E does not rise locally.
     */
    fun vbdIteration() {
        val g = DoubleArray(3)
        val hb = DoubleArray(9)
        val d = DoubleArray(3)
        for (i in 0 until n) {
            if (pinned[i]) continue
            vertexHessian(i, g, hb)
            if (!solve3(hb, g, d)) continue
            val e0 = localEnergy(i)
            val px = x[3 * i]; val py = x[3 * i + 1]; val pz = x[3 * i + 2]
            var a = 1.0
            var accepted = false
            for (attempt in 0 until 6) {
                x[3 * i] = px - a * d[0]; x[3 * i + 1] = py - a * d[1]; x[3 * i + 2] = pz - a * d[2]
                if (localEnergy(i) <= e0) { accepted = true; break }
                a *= 0.5
            }
            if (!accepted) { x[3 * i] = px; x[3 * i + 1] = py; x[3 * i + 2] = pz }
        }
    }

    /** The terms of E that depend on vertex [i]. */
    fun localEnergy(i: Int): Double {
        var e = 0.0
        for (c in 0..2) {
            val dc = x[3 * i + c] - xTilde[3 * i + c]
            e += mass[i] * dc * dc / (2 * h * h)
        }
        e += mass[i] * gravity * x[3 * i + 1]
        for (k in adjOffset[i] until adjOffset[i + 1]) {
            val s = adjSprings[k]
            val l = dist(x, springs[2 * s], springs[2 * s + 1]) - restLength[s]
            e += 0.5 * stiffness[s] * l * l
        }
        if (potentials.isNotEmpty()) e += potentialAt(i, x, null, null)
        return e
    }

    /** Writes `H·p` into [out] for the projected Hessian at the current positions. */
    fun hessianTimes(p: DoubleArray, out: DoubleArray) {
        val ih2 = 1.0 / (h * h)
        for (i in 0 until n) for (c in 0..2) out[3 * i + c] = ih2 * mass[i] * p[3 * i + c]
        val hb = DoubleArray(9)
        for (s in 0 until springs.size / 2) {
            val a = springs[2 * s]
            val b = springs[2 * s + 1]
            addSpringBlock(s, a, b, x, null, hb.also { it.fill(0.0) })
            for (r in 0..2) {
                var acc = 0.0
                for (c in 0..2) acc += hb[3 * r + c] * (p[3 * a + c] - p[3 * b + c])
                out[3 * a + r] += acc
                out[3 * b + r] -= acc
            }
        }
        if (potentials.isNotEmpty()) for (i in 0 until n) {
            scratch9.fill(0.0)
            potentialAt(i, x, null, scratch9)
            for (r in 0..2) for (c in 0..2) out[3 * i + r] += scratch9[3 * r + c] * p[3 * i + c]
        }
        for (i in 0 until n) if (pinned[i]) for (c in 0..2) out[3 * i + c] = p[3 * i + c]
    }

    /**
     * One Newton step: solve `H d = −∇E` by Jacobi-preconditioned CG to relative tolerance
     * [cgTolerance] (at most [cgIterations] iterations), then backtrack until E falls.
     */
    fun newtonIteration(cgIterations: Int = 60, cgTolerance: Double = 1e-3) {
        val m = 3 * n
        val g = DoubleArray(m).also { gradient(it) }
        val diag = DoubleArray(m)
        val gi = DoubleArray(3)
        val hb = DoubleArray(9)
        for (i in 0 until n) {
            if (pinned[i]) { for (c in 0..2) diag[3 * i + c] = 1.0; continue }
            vertexHessian(i, gi, hb)
            for (c in 0..2) diag[3 * i + c] = hb[4 * c]
        }
        val d = DoubleArray(m)
        val r = DoubleArray(m) { -g[it] }
        val z = DoubleArray(m) { r[it] / diag[it] }
        val p = z.copyOf()
        val hp = DoubleArray(m)
        var rz = dot(r, z)
        val r0 = sqrt(dot(r, r))
        for (k in 0 until cgIterations) {
            if (sqrt(dot(r, r)) <= cgTolerance * r0) break
            hessianTimes(p, hp)
            val alpha = rz / dot(p, hp)
            for (i in 0 until m) { d[i] += alpha * p[i]; r[i] -= alpha * hp[i] }
            for (i in 0 until m) z[i] = r[i] / diag[i]
            val rzNew = dot(r, z)
            val beta = rzNew / rz
            rz = rzNew
            for (i in 0 until m) p[i] = z[i] + beta * p[i]
        }
        lineSearch(d, g)
    }

    /** Moves along [d] from the current positions, halving until E falls (Armijo, [g] = ∇E). */
    fun lineSearch(d: DoubleArray, g: DoubleArray): Double {
        val e0 = energy()
        val slope = dot(g, d)
        val base = x.copyOf()
        var a = 1.0
        repeat(12) {
            for (i in 0 until 3 * n) x[i] = base[i] + a * d[i]
            if (energy() <= e0 + 1e-4 * a * slope) return a
            a *= 0.5
        }
        base.copyInto(x)
        return 0.0
    }

    /** A grid vertex index, column [c] row [r] in a cloth made by [grid] with [width] columns. */
    fun indexOf(c: Int, r: Int, width: Int) = r * width + c

    companion object {
        /**
         * A [width] × [height] sheet hanging in the x–y plane from its top row's two corners
         * (or the whole top row with [pinTopRow]), structural and shear springs of [stiffness],
         * skip-one bending springs of [bendStiffness], total mass [totalMass].
         */
        fun grid(
            width: Int,
            height: Int,
            spacing: Double = 0.1,
            stiffness: Double = 4000.0,
            bendStiffness: Double = 40.0,
            totalMass: Double = 1.0,
            pinTopRow: Boolean = false,
        ): ImplicitCloth {
            val n = width * height
            val x = DoubleArray(3 * n)
            for (r in 0 until height) for (c in 0 until width) {
                val i = r * width + c
                x[3 * i] = c * spacing
                x[3 * i + 1] = -r * spacing
            }
            val sp = ArrayList<Int>()
            val ks = ArrayList<Double>()
            fun add(a: Int, b: Int, k: Double) { sp += a; sp += b; ks += k }
            for (r in 0 until height) for (c in 0 until width) {
                val i = r * width + c
                if (c + 1 < width) add(i, i + 1, stiffness)
                if (r + 1 < height) add(i, i + width, stiffness)
                if (c + 1 < width && r + 1 < height) {
                    add(i, i + width + 1, stiffness * 0.5)
                    add(i + 1, i + width, stiffness * 0.5)
                }
                if (c + 2 < width) add(i, i + 2, bendStiffness)
                if (r + 2 < height) add(i, i + 2 * width, bendStiffness)
            }
            val springs = sp.toIntArray()
            val rest = DoubleArray(springs.size / 2) { dist(x, springs[2 * it], springs[2 * it + 1]) }
            val pinned = BooleanArray(n) { it < width && (pinTopRow || it == 0 || it == width - 1) }
            return ImplicitCloth(x, DoubleArray(n) { totalMass / n }, springs, rest, ks.toDoubleArray(), pinned)
        }

        internal fun dist(x: DoubleArray, a: Int, b: Int): Double {
            val dx = x[3 * a] - x[3 * b]
            val dy = x[3 * a + 1] - x[3 * b + 1]
            val dz = x[3 * a + 2] - x[3 * b + 2]
            return sqrt(dx * dx + dy * dy + dz * dz)
        }

        internal fun dot(a: DoubleArray, b: DoubleArray): Double {
            var s = 0.0
            for (i in a.indices) s += a[i] * b[i]
            return s
        }

        /** Solves the symmetric 3×3 system `H d = g` by Cramer's rule; false if singular. */
        internal fun solve3(h: DoubleArray, g: DoubleArray, d: DoubleArray): Boolean {
            val det = h[0] * (h[4] * h[8] - h[5] * h[7]) - h[1] * (h[3] * h[8] - h[5] * h[6]) +
                h[2] * (h[3] * h[7] - h[4] * h[6])
            if (abs(det) < 1e-300) return false
            val inv = 1.0 / det
            d[0] = inv * (g[0] * (h[4] * h[8] - h[5] * h[7]) - h[1] * (g[1] * h[8] - h[5] * g[2]) + h[2] * (g[1] * h[7] - h[4] * g[2]))
            d[1] = inv * (h[0] * (g[1] * h[8] - h[5] * g[2]) - g[0] * (h[3] * h[8] - h[5] * h[6]) + h[2] * (h[3] * g[2] - g[1] * h[6]))
            d[2] = inv * (h[0] * (h[4] * g[2] - g[1] * h[7]) - h[1] * (h[3] * g[2] - g[1] * h[6]) + g[0] * (h[3] * h[7] - h[4] * h[6]))
            return true
        }
    }
}

/**
 * Residual and energy gap after every iteration of one implicit step, solved by VBD and by
 * Newton–CG from the same state.
 *
 * [race] builds the sheet twice with [scene], advances each by [warmup] VBD-solved steps so the
 * cloth is moving, then solves one more step with [vbdIterations] VBD sweeps and
 * [newtonIterations] Newton–CG steps, recording wall-clock seconds, `‖∇E‖` and `E − E*` after
 * every iteration (`E*` from a tightly converged Newton solve). Each solver runs [repeats] times
 * and its fastest timing is kept, so JIT warm-up does not decide the race.
 */
object ClothSolverRace {
    /** One solver's record; index 0 is the state before the first iteration. */
    class Curve(val name: String, val seconds: List<Double>, val residual: List<Double>, val energyGap: List<Double>)

    /** Runs the race; see [ClothSolverRace]. */
    fun race(
        scene: () -> ImplicitCloth = { ImplicitCloth.grid(16, 16, spacing = 0.08) },
        vbdIterations: Int = 400,
        newtonIterations: Int = 8,
        warmup: Int = 20,
        repeats: Int = 3,
    ): List<Curve> {
        fun prepared(): ImplicitCloth {
            val c = scene()
            repeat(warmup) { c.beginStep(); repeat(30) { c.vbdIteration() }; c.endStep() }
            c.beginStep()
            return c
        }
        val eStar = prepared().let { c -> repeat(30) { c.newtonIteration(400, 1e-12) }; c.energy() }
        fun run(name: String, count: Int, iter: (ImplicitCloth) -> Unit): Curve {
            var best: Curve? = null
            repeat(repeats) {
                val c = prepared()
                val ts = arrayListOf(0.0)
                val rs = arrayListOf(c.residual())
                val es = arrayListOf(c.energy() - eStar)
                var elapsed = 0L
                repeat(count) {
                    val t0 = System.nanoTime()
                    iter(c)
                    elapsed += System.nanoTime() - t0
                    ts += elapsed * 1e-9
                    rs += c.residual()
                    es += c.energy() - eStar
                }
                if (best == null || ts.last() < best.seconds.last()) best = Curve(name, ts, rs, es)
            }
            return best!!
        }
        return [
            run("VBD", vbdIterations) { it.vbdIteration() },
            run("Newton-CG", newtonIterations) { it.newtonIteration() },
        ]
    }
}
