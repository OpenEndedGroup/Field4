package afield.simulation.physics

import afield.geometry.path.FLine
import afield.math.linalg.Vec3
import afield.math.linalg.Vector3fc
import afield.math.linalg.vec
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A geometrically exact elastic rod whose unknowns are a handful of **strain-mode amplitudes**
 * rather than particles: the Geometric Variable Strain (GVS) model, after Mathew, Armanini,
 * Hmida and Renda, with contact as in *Contact Mechanics of Highly Deformable and Dynamic Robots
 * via Strain-Based Modeling* (arXiv:2612.15202, CC BY 4.0). Built from the method; no SoRoSim
 * code is used.
 *
 * Where [Strand] is a chain of particles held together by constraints, a `CosseratRod` is a
 * curve whose shape is *integrated* from its strain. Along the arclength `X ∈ [0, length]` each
 * cross-section carries a frame `g(X) ∈ SE(3)` with `g' = g·ξ̂`, and the strain twist
 * `ξ = (κ, ε)` — twist and two curvatures, stretch and two shears, in the section's own frame —
 * is a sum of Legendre polynomials:
 *
 *     ξ(X) = ξ* + Σ_mode Σ_k P_k(2X/length − 1) · q[mode, k]
 *
 * with `ξ* = (0, 0, 0, 1, 0, 0)` the straight, unstretched rod along its local x axis. Four
 * active modes at degree 4 give 16 numbers, and a rod of 16 numbers bends, twists and whips the
 * way a real one does, because the kinematics are exact: each of [segments] pieces is crossed
 * by a fourth-order Magnus step (two Gauss points and their commutator) through the SE(3)
 * exponential, so a bend of a full turn costs no more than a bend of a degree.
 *
 *     val rod = CosseratRod(length = 0.6, radius = 0.01, youngsModulus = 2e6)
 *     rod.obstacles += CosseratRod.Obstacle.ground()
 *     loop { rod.step(); show(rod.lines()) }
 *
 * #### One step is a minimisation
 *
 * As in [ImplicitCloth], a backward-Euler step is the minimiser of an incremental potential, here
 * over the strain amplitudes `q` (and, for a free rod, the six numbers of its base pose):
 *
 *     E(q) = Σ m/2h² ‖x(q) − x̃‖²  +  ½ qᵀKq  +  η/2h (q − qₙ)ᵀK(q − qₙ)  −  Σ m g·x(q)
 *            + ½ k_c Σ penetration²  +  μλ Σ smoothed‖slip‖  +  ½ k_t Σ (cable overrun)²
 *
 * `x̃ = xₙ + h·vₙ` is the inertial prediction of the mass points (four per node, set in the cross
 * section so that together they carry the disc's mass *and* its rotational inertia, which is what
 * gives twist a mass), `K = ∫ Bᵀ Σ B dX` the modal stiffness from `Σ = diag(GJ, EI, EI, EA, GA, GA)`,
 * and `η` [damping] a Kelvin–Voigt time constant. Gauss–Newton solves it, with the Jacobian of the
 * kinematics by central differences (`n` is small, so `2n` integrations a Newton iteration are
 * cheap) and a backtracking line search on `E` itself, so no iteration raises it.
 *
 * #### Contact
 *
 * Each node is a sphere of [radius]. Penetration of a sphere into an [Obstacle] or, for nodes
 * further apart along the rod than their own size, into another node's sphere ([selfContact]) is
 * a compliant penalty of stiffness [contactStiffness]: the step stays one smooth, strongly convex
 * problem near the solution, and a resting rod sits a predictable `m·g/k_c` deep. Friction is
 * Coulomb with the normal force lagged from the previous pass ([frictionPasses] re-solves with
 * the new forces) and the slip smoothed below `frictionSmoothing·h`, which is static friction
 * expressed as a very slow creep.
 *
 * #### Tendons
 *
 * [addTendon] routes a cable through eyelets at an offset in every cross-section. A cable only
 * pulls: when its routed length exceeds [Tendon.targetLength] it adds `½ k_t (ℓ − target)²`, and
 * shortening the target bends the rod toward the cable's side — a continuum arm driven by length.
 *
 * @param basePosition where the base sits.
 * @param baseDirection the direction the straight rod leaves its base in.
 */
class CosseratRod(
    /** Rest length of the rod. */
    val length: Double = 1.0,
    /** Cross-section radius; also the radius of each contact sphere. */
    val radius: Double = 0.01,
    /** Young's modulus, Pa. */
    val youngsModulus: Double = 1e6,
    /** Poisson's ratio; sets the shear modulus `G = E / 2(1 + ν)`. */
    val poissonRatio: Double = 0.45,
    /** Density, kg/m³. */
    val density: Double = 1100.0,
    /** Which strain components have modes. */
    val modes: List<Mode> = listOf(Mode.TWIST, Mode.BEND_Y, Mode.BEND_Z, Mode.STRETCH),
    /** Legendre polynomials per mode: `degree = 1` is constant strain, `3` reaches quadratic. */
    val degree: Int = 4,
    /** Pieces the kinematics are integrated over; also the number of contact spheres less one. */
    val segments: Int = 24,
    /** `true` holds the base frame still (a cantilever); `false` gives the base six free DOF. */
    val clamped: Boolean = true,
    basePosition: Vector3fc = vec(0, 0, 0),
    baseDirection: Vector3fc = vec(1, 0, 0),
) {
    /** A component of the strain twist `ξ = (κ, ε)`, by its index in `ξ`. */
    enum class Mode(val index: Int) { TWIST(0), BEND_Y(1), BEND_Z(2), STRETCH(3), SHEAR_Y(4), SHEAR_Z(5) }

    /** Something a rod's node spheres cannot enter. */
    sealed class Obstacle {
        /** The half space behind the plane through [point] with outward [normal]. */
        class Plane(val point: DoubleArray, normal: DoubleArray) : Obstacle() {
            val normal: DoubleArray = normal.let { val l = norm(it); doubleArrayOf(it[0] / l, it[1] / l, it[2] / l) }
        }

        /** A solid ball. */
        class Ball(val centre: DoubleArray, val radius: Double) : Obstacle()

        companion object {
            /** The ground: the plane `y = height`, solid below. */
            fun ground(height: Double = 0.0): Obstacle = Plane(doubleArrayOf(0.0, height, 0.0), doubleArrayOf(0.0, 1.0, 0.0))

            /** A ball at `(x, y, z)`. */
            fun ball(x: Number, y: Number, z: Number, radius: Number): Obstacle =
                Ball(doubleArrayOf(x.toDouble(), y.toDouble(), z.toDouble()), radius.toDouble())
        }
    }

    /** A cable through eyelets at `(offsetY, offsetZ)` in every cross-section; see the class notes. */
    inner class Tendon internal constructor(val offsetY: Double, val offsetZ: Double, internal val slot: Int) {
        /** The cable pulls when its routed length exceeds this; starts at the rest length. */
        var targetLength: Double = restLength()

        /** Routed length at rest (the straight rod). */
        fun restLength(): Double = length

        /** Current routed length: the polyline through the eyelets. */
        fun length(): Double = synchronized(lock) { routedLength(points, this) }

        /** The routed cable as a polyline. */
        fun line(): FLine = synchronized(lock) {
            val l = FLine()
            for (i in 0..segments) {
                val o = 3 * (i * stride + 5 + slot)
                if (i == 0) l.moveTo(points[o].toFloat(), points[o + 1].toFloat(), points[o + 2].toFloat())
                else l.lineTo(points[o].toFloat(), points[o + 1].toFloat(), points[o + 2].toFloat())
            }
            l
        }
    }

    private val lock = Any()

    /** Cross-section area, second moment and polar moment. */
    val area = Math.PI * radius * radius
    val secondMoment = Math.PI * radius * radius * radius * radius / 4
    val polarMoment = 2 * secondMoment
    val shearModulus = youngsModulus / (2 * (1 + poissonRatio))

    /** `diag(GJ, EI, EI, EA, GA, GA)`, the section stiffness. */
    val sectionStiffness = doubleArrayOf(
        shearModulus * polarMoment, youngsModulus * secondMoment, youngsModulus * secondMoment,
        youngsModulus * area, shearModulus * area, shearModulus * area,
    )

    private val baseDofs = if (clamped) 0 else 6

    /** Number of strain amplitudes. */
    val strainDofs = modes.size * degree

    /** Number of generalised coordinates: strain amplitudes, plus six for a free base. */
    val dofs = baseDofs + strainDofs

    /** Generalised coordinates: for a free rod `[θ(3), Δp(3)]` of the base first, then `q[mode·degree + k]`. */
    val q = DoubleArray(dofs)

    private val baseR = DoubleArray(9)
    private val baseP = DoubleArray(3)

    /** Time step, s. */
    var h = 1.0 / 240.0

    /** Gravity along −y, m/s². */
    var gravity = 9.81

    /** Kelvin–Voigt damping time constant, s: `0` leaves only implicit Euler's own dissipation. */
    var damping = 0.0

    /** Penalty stiffness of contact, N/m per sphere. The default sinks a resting node `radius/2000`. */
    var contactStiffness: Double

    /** Coulomb friction coefficient. */
    var friction = 0.5

    /** Slip below `frictionSmoothing·h` (m) is treated as viscous, the stand-in for sticking. */
    var frictionSmoothing = 1e-3

    /** Re-solves per step with the normal forces of the previous solve, for friction. */
    var frictionPasses = 2

    /** Whether non-neighbouring node spheres push each other apart. */
    var selfContact = true

    /** Cable stiffness, N/m, for every tendon. */
    var tendonStiffness = 1e4

    /** Gauss–Newton iterations per pass at most. */
    var maxIterations = 12

    /** Obstacles every node sphere is kept out of. */
    val obstacles = mutableListOf<Obstacle>()

    /** The tendons added with [addTendon]. */
    val tendons = mutableListOf<Tendon>()

    private val segmentLength = length / segments
    private var stride = 5
    private val nodeMass = DoubleArray(segments + 1) { i ->
        density * area * segmentLength * if (i == 0 || i == segments) 0.5 else 1.0
    }

    /** Modal stiffness `∫ Bᵀ Σ B dX`, `strainDofs²`, row-major. */
    val stiffness: DoubleArray = DoubleArray(strainDofs * strainDofs)

    private var points = DoubleArray(0)
    private var velocity = DoubleArray(0)
    private val qPrev = DoubleArray(dofs)
    private var frictionNormals = HashMap<Long, DoubleArray>()

    init {
        require(degree >= 1 && segments >= 2)
        val d = doubleArrayOf(baseDirection.x().toDouble(), baseDirection.y().toDouble(), baseDirection.z().toDouble())
        frameFromDirection(d, baseR)
        baseP[0] = basePosition.x().toDouble(); baseP[1] = basePosition.y().toDouble(); baseP[2] = basePosition.z().toDouble()
        // Exact for polynomial products up to degree 2·10 − 1.
        val (gx, gw) = gaussLegendre(10)
        for (gi in gx.indices) {
            val s = gx[gi]
            val w = gw[gi] * length / 2
            val p = legendre(s)
            for ((mi, m) in modes.withIndex()) for (k in 0 until degree)
                for (k2 in 0 until degree) {
                    val r = mi * degree + k
                    val c = mi * degree + k2
                    stiffness[r * strainDofs + c] += w * sectionStiffness[m.index] * p[k] * p[k2]
                }
        }
        contactStiffness = 2000 * (density * area * segmentLength) * 9.81 / radius
        rebuild()
    }

    private fun rebuild() {
        stride = 5 + tendons.size
        points = forward(q)
        velocity = DoubleArray(points.size)
    }

    /** Adds a cable through eyelets at `(offsetY, offsetZ)` in every cross-section. Resets velocities. */
    fun addTendon(offsetY: Double, offsetZ: Double = 0.0): Tendon = synchronized(lock) {
        val t = Tendon(offsetY, offsetZ, tendons.size)
        tendons += t
        rebuild()
        t
    }

    /** Sets the amplitude of polynomial [k] of [mode] (a configuration jump: velocities are zeroed). */
    fun setStrain(mode: Mode, k: Int, value: Double) = synchronized(lock) {
        val mi = modes.indexOf(mode)
        require(mi >= 0) { "$mode is not one of this rod's modes $modes" }
        q[baseDofs + mi * degree + k] = value
        points = forward(q)
        velocity.fill(0.0)
    }

    /** The strain twist `(κx, κy, κz, εx, εy, εz)` at arclength [x]. */
    fun strainAt(x: Double): DoubleArray = synchronized(lock) { strain(q, x) }

    /** Sets every mass point moving at `(vx, vy, vz)`. */
    fun setVelocity(vx: Double, vy: Double, vz: Double) = synchronized(lock) {
        for (i in 0 until velocity.size / 3) { velocity[3 * i] = vx; velocity[3 * i + 1] = vy; velocity[3 * i + 2] = vz }
    }

    // ---------------------------------------------------------------- kinematics

    private fun legendre(s: Double): DoubleArray {
        val p = DoubleArray(max(degree, 2))
        p[0] = 1.0
        if (p.size > 1) p[1] = s
        for (k in 2 until p.size) p[k] = ((2 * k - 1) * s * p[k - 1] - (k - 1) * p[k - 2]) / k
        return p
    }

    private fun strain(qv: DoubleArray, x: Double): DoubleArray {
        val xi = doubleArrayOf(0.0, 0.0, 0.0, 1.0, 0.0, 0.0)
        val p = legendre(2 * x / length - 1)
        for ((mi, m) in modes.withIndex()) {
            var s = 0.0
            for (k in 0 until degree) s += p[k] * qv[baseDofs + mi * degree + k]
            xi[m.index] += s
        }
        return xi
    }

    /** Node centres, the four mass points of each section and each tendon eyelet, `3·stride` per node. */
    private fun forward(qv: DoubleArray, framesOut: DoubleArray? = null): DoubleArray {
        val out = DoubleArray(3 * stride * (segments + 1))
        val r = baseR.copyOf()
        val p = baseP.copyOf()
        if (!clamped) {
            val dr = DoubleArray(9); val tmp = DoubleArray(3)
            expSE3(qv[0], qv[1], qv[2], 0.0, 0.0, 0.0, dr, tmp)
            val rr = DoubleArray(9); mul33(baseR, dr, rr); rr.copyInto(r)
            p[0] += qv[3]; p[1] += qv[4]; p[2] += qv[5]
        }
        val dR = DoubleArray(9); val dp = DoubleArray(3); val r2 = DoubleArray(9)
        val c1 = 0.5 - sqrt(3.0) / 6; val c2 = 0.5 + sqrt(3.0) / 6
        val a = radius / sqrt(2.0)
        for (i in 0..segments) {
            emit(out, i, r, p, a)
            framesOut?.let { r.copyInto(it, 9 * i) }
            if (i == segments) break
            val x0 = i * segmentLength
            val e1 = strain(qv, x0 + c1 * segmentLength)
            val e2 = strain(qv, x0 + c2 * segmentLength)
            val hh = segmentLength
            val k = sqrt(3.0) / 12 * hh * hh
            // [ξ1, ξ2] = (ω1×ω2, ω1×v2 − ω2×v1)
            val wx = hh / 2 * (e1[0] + e2[0]) + k * (e1[1] * e2[2] - e1[2] * e2[1])
            val wy = hh / 2 * (e1[1] + e2[1]) + k * (e1[2] * e2[0] - e1[0] * e2[2])
            val wz = hh / 2 * (e1[2] + e2[2]) + k * (e1[0] * e2[1] - e1[1] * e2[0])
            val vx = hh / 2 * (e1[3] + e2[3]) + k * ((e1[1] * e2[5] - e1[2] * e2[4]) - (e2[1] * e1[5] - e2[2] * e1[4]))
            val vy = hh / 2 * (e1[4] + e2[4]) + k * ((e1[2] * e2[3] - e1[0] * e2[5]) - (e2[2] * e1[3] - e2[0] * e1[5]))
            val vz = hh / 2 * (e1[5] + e2[5]) + k * ((e1[0] * e2[4] - e1[1] * e2[3]) - (e2[0] * e1[4] - e2[1] * e1[3]))
            expSE3(wx, wy, wz, vx, vy, vz, dR, dp)
            for (j in 0..2) p[j] += r[3 * j] * dp[0] + r[3 * j + 1] * dp[1] + r[3 * j + 2] * dp[2]
            mul33(r, dR, r2); r2.copyInto(r)
        }
        return out
    }

    private fun emit(out: DoubleArray, i: Int, r: DoubleArray, p: DoubleArray, a: Double) {
        val o = 3 * stride * i
        for (j in 0..2) out[o + j] = p[j]
        // Columns 1 and 2 of R are the section's y and z directions.
        val sy = doubleArrayOf(a, -a, 0.0, 0.0)
        val sz = doubleArrayOf(0.0, 0.0, a, -a)
        for (m in 0..3) for (j in 0..2) out[o + 3 * (1 + m) + j] = p[j] + r[3 * j + 1] * sy[m] + r[3 * j + 2] * sz[m]
        for ((t, tendon) in tendons.withIndex())
            for (j in 0..2) out[o + 3 * (5 + t) + j] = p[j] + r[3 * j + 1] * tendon.offsetY + r[3 * j + 2] * tendon.offsetZ
    }

    private fun routedLength(pts: DoubleArray, t: Tendon): Double {
        var l = 0.0
        for (i in 0 until segments) {
            val a = 3 * (i * stride + 5 + t.slot); val b = 3 * ((i + 1) * stride + 5 + t.slot)
            l += sqrt(sq(pts[b] - pts[a]) + sq(pts[b + 1] - pts[a + 1]) + sq(pts[b + 2] - pts[a + 2]))
        }
        return l
    }

    // ---------------------------------------------------------------- the step

    private inner class Context(val xStart: DoubleArray, val xTilde: DoubleArray, val inertia: Boolean) {
        val normals = HashMap<Long, DoubleArray>() // key → (nx, ny, nz, λ)
    }

    private fun selfPairMinGap(): Int = max(2, kotlin.math.ceil(2.5 * radius / segmentLength).toInt() + 1)

    /** Visits every penetrating (node, obstacle) pair: `f(node, obstacleIndex, depth, n)`. */
    private inline fun contacts(pts: DoubleArray, f: (Int, Int, Double, DoubleArray) -> Unit) {
        val n = DoubleArray(3)
        for (i in 0..segments) {
            val o = 3 * stride * i
            for ((oi, ob) in obstacles.withIndex()) {
                val d: Double
                when (ob) {
                    is Obstacle.Plane -> {
                        val dist = (pts[o] - ob.point[0]) * ob.normal[0] + (pts[o + 1] - ob.point[1]) * ob.normal[1] + (pts[o + 2] - ob.point[2]) * ob.normal[2]
                        d = radius - dist; ob.normal.copyInto(n)
                    }
                    is Obstacle.Ball -> {
                        val dx = pts[o] - ob.centre[0]; val dy = pts[o + 1] - ob.centre[1]; val dz = pts[o + 2] - ob.centre[2]
                        val l = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-12)
                        d = radius + ob.radius - l; n[0] = dx / l; n[1] = dy / l; n[2] = dz / l
                    }
                }
                if (d > 0) f(i, oi, d, n)
            }
        }
    }

    private fun energy(qv: DoubleArray, pts: DoubleArray, ctx: Context): Double {
        var e = 0.0
        val qs = baseDofs
        for (r in 0 until strainDofs) for (c in 0 until strainDofs) {
            val k = stiffness[r * strainDofs + c]
            if (k == 0.0) continue
            e += 0.5 * k * qv[qs + r] * qv[qs + c]
            if (ctx.inertia && damping > 0) e += 0.5 * damping / h * k * (qv[qs + r] - qPrev[qs + r]) * (qv[qs + c] - qPrev[qs + c])
        }
        for (i in 0..segments) {
            val m4 = nodeMass[i] / 4
            for (m in 1..4) {
                val o = 3 * (stride * i + m)
                if (ctx.inertia) e += m4 / (2 * h * h) * (sq(pts[o] - ctx.xTilde[o]) + sq(pts[o + 1] - ctx.xTilde[o + 1]) + sq(pts[o + 2] - ctx.xTilde[o + 2]))
                e += m4 * gravity * pts[o + 1]
            }
        }
        contacts(pts) { _, _, d, _ -> e += 0.5 * contactStiffness * d * d }
        if (ctx.inertia) e += frictionEnergy(pts, ctx)
        if (selfContact) forSelfPairs(pts) { _, _, d, _ -> e += 0.5 * contactStiffness * d * d }
        for (t in tendons) {
            val over = routedLength(pts, t) - t.targetLength
            if (over > 0) e += 0.5 * tendonStiffness * over * over
        }
        return e
    }

    private fun frictionEnergy(pts: DoubleArray, ctx: Context): Double {
        var e = 0.0
        val eps = frictionSmoothing * h
        for ((key, nl) in ctx.normals) {
            val o = 3 * stride * (key shr 16).toInt()
            val u = slip(pts, ctx.xStart, o, nl)
            val y = norm(u)
            e += friction * nl[3] * if (y < eps) y * y / (2 * eps) else y - eps / 2
        }
        return e
    }

    private fun slip(pts: DoubleArray, x0: DoubleArray, o: Int, n: DoubleArray): DoubleArray {
        val dx = pts[o] - x0[o]; val dy = pts[o + 1] - x0[o + 1]; val dz = pts[o + 2] - x0[o + 2]
        val dn = dx * n[0] + dy * n[1] + dz * n[2]
        return doubleArrayOf(dx - dn * n[0], dy - dn * n[1], dz - dn * n[2])
    }

    private inline fun forSelfPairs(pts: DoubleArray, f: (Int, Int, Double, DoubleArray) -> Unit) {
        val gap = selfPairMinGap()
        val n = DoubleArray(3)
        for (i in 0..segments) for (j in i + gap..segments) {
            val a = 3 * stride * i; val b = 3 * stride * j
            val dx = pts[a] - pts[b]; val dy = pts[a + 1] - pts[b + 1]; val dz = pts[a + 2] - pts[b + 2]
            val l2 = dx * dx + dy * dy + dz * dz
            if (l2 >= 4 * radius * radius) continue
            val l = sqrt(l2).coerceAtLeast(1e-12)
            n[0] = dx / l; n[1] = dy / l; n[2] = dz / l
            f(i, j, 2 * radius - l, n)
        }
    }

    /** One Gauss–Newton solve of the step posed by [ctx], starting from and writing into [q]. */
    private fun solve(ctx: Context) {
        val n = dofs
        val eps = 1e-7
        var pts = forward(q)
        var e0 = energy(q, pts, ctx)
        val jac = Array(n) { DoubleArray(0) }
        val grad = DoubleArray(n)
        val hess = DoubleArray(n * n)
        val gp = DoubleArray(pts.size)
        val hp = DoubleArray(9 * (pts.size / 3)) // 3×3 per point
        for (iter in 0 until maxIterations) {
            for (c in 0 until n) {
                val s = q[c]
                q[c] = s + eps; val fp = forward(q)
                q[c] = s - eps; val fm = forward(q)
                q[c] = s
                jac[c] = DoubleArray(fp.size) { (fp[it] - fm[it]) / (2 * eps) }
            }
            gp.fill(0.0); hp.fill(0.0)
            pointTerms(pts, ctx, gp, hp)
            grad.fill(0.0); hess.fill(0.0)
            val np = pts.size / 3
            val tmp = DoubleArray(3)
            for (c in 0 until n) {
                val jc = jac[c]
                var g = 0.0
                for (k in gp.indices) g += jc[k] * gp[k]
                grad[c] = g
            }
            // Jᵀ H J, H block diagonal; only points with a non-zero block contribute.
            for (pi in 0 until np) {
                val ho = 9 * pi
                var any = false
                for (k in 0 until 9) if (hp[ho + k] != 0.0) { any = true; break }
                if (!any) continue
                val o = 3 * pi
                for (c in 0 until n) {
                    val jc = jac[c]
                    for (a in 0..2) tmp[a] = hp[ho + 3 * a] * jc[o] + hp[ho + 3 * a + 1] * jc[o + 1] + hp[ho + 3 * a + 2] * jc[o + 2]
                    for (r in 0..c) {
                        val jr = jac[r]
                        hess[r * n + c] += jr[o] * tmp[0] + jr[o + 1] * tmp[1] + jr[o + 2] * tmp[2]
                    }
                }
            }
            // Non-separable residual terms: self contact pairs and tendons, as k·aaᵀ in point space.
            val residuals = mutableListOf<Triple<Double, Double, DoubleArray>>() // (k, r, ∂r/∂q)
            if (selfContact) forSelfPairs(pts) { i, j, d, nn ->
                val a = DoubleArray(n)
                val oa = 3 * stride * i; val ob = 3 * stride * j
                for (c in 0 until n) { val jc = jac[c]; a[c] = -(nn[0] * (jc[oa] - jc[ob]) + nn[1] * (jc[oa + 1] - jc[ob + 1]) + nn[2] * (jc[oa + 2] - jc[ob + 2])) }
                residuals += Triple(contactStiffness, d, a)
            }
            for (t in tendons) {
                val over = routedLength(pts, t) - t.targetLength
                if (over <= 0) continue
                val a = DoubleArray(n)
                for (i in 0 until segments) {
                    val pa = 3 * (i * stride + 5 + t.slot); val pb = 3 * ((i + 1) * stride + 5 + t.slot)
                    val dx = pts[pb] - pts[pa]; val dy = pts[pb + 1] - pts[pa + 1]; val dz = pts[pb + 2] - pts[pa + 2]
                    val l = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-12)
                    for (c in 0 until n) { val jc = jac[c]; a[c] += (dx * (jc[pb] - jc[pa]) + dy * (jc[pb + 1] - jc[pa + 1]) + dz * (jc[pb + 2] - jc[pa + 2])) / l }
                }
                residuals += Triple(tendonStiffness, over, a)
            }
            for ((k, rv, a) in residuals) {
                for (c in 0 until n) {
                    grad[c] += k * rv * a[c]
                    for (r in 0..c) hess[r * n + c] += k * a[r] * a[c]
                }
            }
            val stiffScale = 1 + if (ctx.inertia) damping / h else 0.0
            for (r in 0 until strainDofs) for (c in 0 until strainDofs) {
                val k = stiffness[r * strainDofs + c]
                if (k == 0.0) continue
                grad[baseDofs + r] += k * q[baseDofs + c] + if (ctx.inertia && damping > 0) damping / h * k * (q[baseDofs + c] - qPrev[baseDofs + c]) else 0.0
                if (r <= c) hess[(baseDofs + r) * n + baseDofs + c] += stiffScale * k
            }
            for (r in 0 until n) for (c in 0 until r) hess[r * n + c] = hess[c * n + r]
            val step = choleskySolve(hess, grad, n) ?: break
            var gdotp = 0.0
            for (c in 0 until n) gdotp -= grad[c] * step[c]
            if (gdotp >= 0) break
            var alpha = 1.0
            val q0 = q.copyOf()
            var accepted = false
            for (ls in 0 until 20) {
                for (c in 0 until n) q[c] = q0[c] - alpha * step[c]
                val p1 = forward(q)
                val e1 = energy(q, p1, ctx)
                if (e1 <= e0 + 1e-4 * alpha * gdotp) { pts = p1; e0 = e1; accepted = true; break }
                alpha *= 0.5
            }
            if (!accepted) { q0.copyInto(q); break }
            var maxStep = 0.0
            for (c in 0 until n) maxStep = max(maxStep, abs(alpha * step[c]))
            if (maxStep < 1e-10) break
        }
    }

    private fun pointTerms(pts: DoubleArray, ctx: Context, gp: DoubleArray, hp: DoubleArray) {
        for (i in 0..segments) {
            val m4 = nodeMass[i] / 4
            for (m in 1..4) {
                val pi = stride * i + m
                val o = 3 * pi
                if (ctx.inertia) {
                    val w = m4 / (h * h)
                    for (j in 0..2) { gp[o + j] += w * (pts[o + j] - ctx.xTilde[o + j]); hp[9 * pi + 4 * j] += w }
                }
                gp[o + 1] += m4 * gravity
            }
        }
        contacts(pts) { i, _, d, n ->
            val pi = stride * i; val o = 3 * pi
            for (a in 0..2) {
                gp[o + a] -= contactStiffness * d * n[a]
                for (b in 0..2) hp[9 * pi + 3 * a + b] += contactStiffness * n[a] * n[b]
            }
        }
        if (ctx.inertia) {
            val eps = frictionSmoothing * h
            for ((key, nl) in ctx.normals) {
                val pi = stride * (key shr 16).toInt(); val o = 3 * pi
                val u = slip(pts, ctx.xStart, o, nl)
                val w = friction * nl[3] / max(norm(u), eps)
                for (a in 0..2) {
                    gp[o + a] += w * u[a]
                    for (b in 0..2) hp[9 * pi + 3 * a + b] += w * ((if (a == b) 1.0 else 0.0) - nl[a] * nl[b])
                }
            }
        }
    }

    private fun collectNormals(pts: DoubleArray, into: HashMap<Long, DoubleArray>) {
        into.clear()
        contacts(pts) { i, oi, d, n -> into[(i.toLong() shl 16) or oi.toLong()] = doubleArrayOf(n[0], n[1], n[2], contactStiffness * d) }
    }

    /** Advances the rod by one time step [h]. */
    fun step() = synchronized(lock) {
        val xStart = points.copyOf()
        val xTilde = DoubleArray(points.size) { xStart[it] + h * velocity[it] }
        q.copyInto(qPrev)
        val ctx = Context(xStart, xTilde, inertia = true)
        ctx.normals.putAll(frictionNormals)
        val q0 = q.copyOf()
        solve(ctx)
        val passes = if (obstacles.isEmpty()) 1 else frictionPasses
        for (pass in 1 until passes) {
            val fresh = HashMap<Long, DoubleArray>()
            collectNormals(forward(q), fresh)
            if (fresh.isEmpty() && ctx.normals.isEmpty()) break
            ctx.normals.clear(); ctx.normals.putAll(fresh)
            q0.copyInto(q)
            solve(ctx)
        }
        val next = forward(q)
        collectNormals(next, frictionNormals)
        for (k in next.indices) velocity[k] = (next[k] - xStart[k]) / h
        points = next
        foldBase()
    }

    /** Advances by [duration] seconds in steps of [h]. */
    fun advance(duration: Double) {
        val n = max(1, kotlin.math.round(duration / h).toInt())
        repeat(n) { step() }
    }

    /** Minimises elastic, gravity, contact and tendon energy with no inertia: the rod at rest. Clamped rods only. */
    fun solveStatic(iterations: Int = 200) = synchronized(lock) {
        require(clamped) { "a free rod has no static equilibrium without contact; step it instead" }
        val keep = maxIterations
        maxIterations = iterations
        solve(Context(points, points, inertia = false))
        maxIterations = keep
        points = forward(q)
        velocity.fill(0.0)
    }

    private fun foldBase() {
        if (clamped) return
        val dr = DoubleArray(9); val tmp = DoubleArray(3); val rr = DoubleArray(9)
        expSE3(q[0], q[1], q[2], 0.0, 0.0, 0.0, dr, tmp)
        mul33(baseR, dr, rr); rr.copyInto(baseR)
        for (j in 0..2) { baseP[j] += q[3 + j]; q[j] = 0.0; q[3 + j] = 0.0 }
    }

    // ---------------------------------------------------------------- readouts

    /** Node centres along the rod, base first. */
    fun centreline(): List<Vec3> = synchronized(lock) {
        (0..segments).map { val o = 3 * stride * it; vec(points[o], points[o + 1], points[o + 2]) }
    }

    /** Node [i]'s centre as doubles. */
    fun node(i: Int): DoubleArray = synchronized(lock) { val o = 3 * stride * i; doubleArrayOf(points[o], points[o + 1], points[o + 2]) }

    /** The rod's free end. */
    fun tip(): DoubleArray = node(segments)

    /** The centreline as one polyline. */
    fun lines(): List<FLine> = synchronized(lock) {
        val l = FLine()
        for (i in 0..segments) {
            val o = 3 * stride * i
            if (i == 0) l.moveTo(points[o].toFloat(), points[o + 1].toFloat(), points[o + 2].toFloat())
            else l.lineTo(points[o].toFloat(), points[o + 1].toFloat(), points[o + 2].toFloat())
        }
        listOf(l)
    }

    /**
     * Short ticks along each section's y axis, every [every] nodes: twist made visible, since the
     * centreline alone cannot show it.
     */
    fun sectionTicks(every: Int = 2, size: Double = 3 * radius): List<FLine> = synchronized(lock) {
        val frames = DoubleArray(9 * (segments + 1))
        forward(q, frames)
        (0..segments step every).map { i ->
            val o = 3 * stride * i
            val f = 9 * i
            FLine().moveTo(points[o].toFloat(), points[o + 1].toFloat(), points[o + 2].toFloat())
                .lineTo((points[o] + size * frames[f + 1]).toFloat(), (points[o + 1] + size * frames[f + 4]).toFloat(), (points[o + 2] + size * frames[f + 7]).toFloat())
        }
    }

    /** Kinetic energy of the mass points, J. */
    fun kineticEnergy(): Double = synchronized(lock) {
        var e = 0.0
        for (i in 0..segments) for (m in 1..4) {
            val o = 3 * (stride * i + m)
            e += 0.5 * nodeMass[i] / 4 * (sq(velocity[o]) + sq(velocity[o + 1]) + sq(velocity[o + 2]))
        }
        e
    }

    /** Elastic plus gravitational potential energy, J. */
    fun potentialEnergy(): Double = synchronized(lock) {
        var e = 0.0
        for (r in 0 until strainDofs) for (c in 0 until strainDofs) e += 0.5 * stiffness[r * strainDofs + c] * q[baseDofs + r] * q[baseDofs + c]
        for (i in 0..segments) for (m in 1..4) e += nodeMass[i] / 4 * gravity * points[3 * (stride * i + m) + 1]
        e
    }

    /** Deepest penetration of any node sphere into any obstacle, m; `≤ 0` when nothing touches. */
    fun penetration(): Double = synchronized(lock) {
        var d = Double.NEGATIVE_INFINITY
        if (obstacles.isEmpty()) return@synchronized d
        for (i in 0..segments) {
            val o = 3 * stride * i
            for (ob in obstacles) {
                val di = when (ob) {
                    is Obstacle.Plane -> radius - ((points[o] - ob.point[0]) * ob.normal[0] + (points[o + 1] - ob.point[1]) * ob.normal[1] + (points[o + 2] - ob.point[2]) * ob.normal[2])
                    is Obstacle.Ball -> radius + ob.radius - sqrt(sq(points[o] - ob.centre[0]) + sq(points[o + 1] - ob.centre[1]) + sq(points[o + 2] - ob.centre[2]))
                }
                d = max(d, di)
            }
        }
        d
    }

    /** Total mass, kg. */
    val mass: Double get() = nodeMass.sum()

    companion object {
        internal fun sq(x: Double) = x * x
        internal fun norm(v: DoubleArray) = sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2])

        /** `exp` of the se(3) twist `(ω, v)`: rotation into [r] (row-major), translation into [p]. */
        internal fun expSE3(wx: Double, wy: Double, wz: Double, vx: Double, vy: Double, vz: Double, r: DoubleArray, p: DoubleArray) {
            val t2 = wx * wx + wy * wy + wz * wz
            val t = sqrt(t2)
            val a: Double; val b: Double; val c: Double
            if (t < 1e-4) {
                a = 1 - t2 / 6; b = 0.5 - t2 / 24; c = 1.0 / 6 - t2 / 120
            } else {
                a = sin(t) / t; b = (1 - cos(t)) / t2; c = (t - sin(t)) / (t2 * t)
            }
            // [ω] and [ω]²
            val w = doubleArrayOf(0.0, -wz, wy, wz, 0.0, -wx, -wy, wx, 0.0)
            val w2 = DoubleArray(9); mul33(w, w, w2)
            for (k in 0 until 9) {
                val id = if (k % 4 == 0) 1.0 else 0.0
                r[k] = id + a * w[k] + b * w2[k]
            }
            val v = doubleArrayOf(vx, vy, vz)
            for (j in 0..2) {
                var s = v[j]
                for (k in 0..2) s += (b * w[3 * j + k] + c * w2[3 * j + k]) * v[k]
                p[j] = s
            }
        }

        internal fun mul33(a: DoubleArray, b: DoubleArray, out: DoubleArray) {
            for (i in 0..2) for (j in 0..2) out[3 * i + j] = a[3 * i] * b[j] + a[3 * i + 1] * b[3 + j] + a[3 * i + 2] * b[6 + j]
        }

        /** A rotation whose first column is [d] (normalised). */
        internal fun frameFromDirection(d: DoubleArray, r: DoubleArray) {
            val l = norm(d)
            val x = doubleArrayOf(d[0] / l, d[1] / l, d[2] / l)
            val up = if (abs(x[2]) < 0.9) doubleArrayOf(0.0, 0.0, 1.0) else doubleArrayOf(1.0, 0.0, 0.0)
            // z ⟂ x from up, y = z × x
            var z = doubleArrayOf(up[0] - x[0] * (up[0] * x[0] + up[1] * x[1] + up[2] * x[2]), up[1] - x[1] * (up[0] * x[0] + up[1] * x[1] + up[2] * x[2]), up[2] - x[2] * (up[0] * x[0] + up[1] * x[1] + up[2] * x[2]))
            val zl = norm(z); z = doubleArrayOf(z[0] / zl, z[1] / zl, z[2] / zl)
            val y = doubleArrayOf(z[1] * x[2] - z[2] * x[1], z[2] * x[0] - z[0] * x[2], z[0] * x[1] - z[1] * x[0])
            for (j in 0..2) { r[3 * j] = x[j]; r[3 * j + 1] = y[j]; r[3 * j + 2] = z[j] }
        }

        internal fun gaussLegendre(n: Int): Pair<DoubleArray, DoubleArray> {
            val x = DoubleArray(n); val w = DoubleArray(n)
            for (i in 0 until n) {
                var z = cos(Math.PI * (i + 0.75) / (n + 0.5))
                var dp = 0.0
                repeat(100) {
                    var p0 = 1.0; var p1 = z
                    for (k in 2..n) { val p2 = ((2 * k - 1) * z * p1 - (k - 1) * p0) / k; p0 = p1; p1 = p2 }
                    dp = n * (z * p1 - p0) / (z * z - 1)
                    val dz = p1 / dp
                    z -= dz
                    if (abs(dz) < 1e-15) return@repeat
                }
                x[i] = z; w[i] = 2 / ((1 - z * z) * dp * dp)
            }
            return x to w
        }

        /** Solves `H x = g` for symmetric positive definite `H` (n×n, row-major), adding a little diagonal if needed. */
        internal fun choleskySolve(hIn: DoubleArray, g: DoubleArray, n: Int): DoubleArray? {
            var maxDiag = 0.0
            for (i in 0 until n) maxDiag = max(maxDiag, abs(hIn[i * n + i]))
            var reg = 0.0
            repeat(8) {
                val l = DoubleArray(n * n)
                var ok = true
                outer@ for (i in 0 until n) for (j in 0..i) {
                    var s = hIn[i * n + j] + if (i == j) reg else 0.0
                    for (k in 0 until j) s -= l[i * n + k] * l[j * n + k]
                    if (i == j) {
                        if (s <= 0) { ok = false; break@outer }
                        l[i * n + i] = sqrt(s)
                    } else l[i * n + j] = s / l[j * n + j]
                }
                if (ok) {
                    val y = DoubleArray(n)
                    for (i in 0 until n) { var s = g[i]; for (k in 0 until i) s -= l[i * n + k] * y[k]; y[i] = s / l[i * n + i] }
                    val x = DoubleArray(n)
                    for (i in n - 1 downTo 0) { var s = y[i]; for (k in i + 1 until n) s -= l[k * n + i] * x[k]; x[i] = s / l[i * n + i] }
                    return x
                }
                reg = if (reg == 0.0) 1e-12 * max(maxDiag, 1e-30) else reg * 100
            }
            return null
        }
    }
}
