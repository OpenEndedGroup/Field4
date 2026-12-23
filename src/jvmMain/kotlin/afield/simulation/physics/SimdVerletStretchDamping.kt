package afield.simulation.physics

import kotlin.math.sqrt

/**
 * The internal friction of a rope or a cloth: damping along each constraint, on how fast its two
 * ends move apart or together. [SimdVerlet.stretchDamping] turns it on; this is the solve behind it.
 *
 * The `damping` argument of [SimdVerlet.step] is air drag. It takes the same share of every
 * velocity, so enough of it to quiet a stiff rope also makes the rope fall slowly. Damping the
 * constraints instead leaves a falling, drifting or turning rope alone and stops only its stretching:
 * each constraint's impulses are equal, opposite and along the line between its particles, so
 * neither the momentum nor the angular momentum changes.
 *
 * Each constraint gets a dashpot of `stiffness * iterations * seconds`, that is, the damping is in
 * proportion to the stiffness. On a rope that is stiff for its mass such dashpots are far too strong
 * to apply explicitly, so the new velocities are solved for: `(M + dt C) v' = M v + dt F` by conjugate
 * gradients, preconditioned by the masses. What goes into the frame is the force the dashpots exert at
 * `v'`, added with the other forces.
 *
 * `F` is everything else that acts in the frame, the springs above all. Damping the velocities first
 * and adding the springs after would halve the stiffness a simulation can bear; this way
 * round damping only raises it. A node with a crate on it has one more force, which is known only
 * after the rigid bodies have moved, so the last frame's stands in for it ([Rider.pushX],
 * [Carrier]). Then the forces on a loaded rope at rest add up to nothing and so does the damping.
 *
 * #### Particles that belong to something heavier
 *
 * A node knotted to a rigid body moves with the body, and the solve has to know: taken for a light
 * particle it would be stopped dead each frame and dragged on by the body the next, which feeds energy
 * in. So [SimdVerletDyn4jBridge] lists those nodes as [Rider]s, and the solve puts the body's own
 * velocity and spin in place of theirs.
 */

/**
 * A rigid body as the damping solve sees it: the velocity it would have after this frame if the
 * particles tied to it did nothing. Velocities are per step, as `x - px` is.
 */
internal class Carrier(val invMass: Double, val invInertia: Double, val vx: Double, val vy: Double, val spin: Double)

/**
 * A particle the rigid bodies act on.
 *
 * @param carrier the body it is fixed to, at ([rx], [ry]) from its centre, or null if it is free.
 * @param damped `false` leaves its constraints without dashpots.
 * @param pushX the velocity the rigid bodies gave it in the last frame, per step. Zero for a fixed one.
 */
internal class Rider(
    val particle: Int,
    val carrier: Carrier?,
    val rx: Double = 0.0,
    val ry: Double = 0.0,
    val damped: Boolean = true,
    val pushX: Double = 0.0,
    val pushY: Double = 0.0
)

/** The solve, and its scratch arrays. The file overview says what it computes. */
internal class StretchDamper {
    private var a = IntArray(0)
    private var b = IntArray(0)
    private var nx = DoubleArray(0)
    private var ny = DoubleArray(0)
    private var nz = DoubleArray(0)
    private var c = DoubleArray(0)
    private var edges = 0

    private var v = DoubleArray(0)
    private var r = DoubleArray(0)
    private var p = DoubleArray(0)
    private var ap = DoubleArray(0)
    private var w = DoubleArray(0)

    private var riders: List<Rider> = emptyList()
    private var bodies: List<Carrier> = emptyList()
    private var bodyOf = IntArray(0)

    /** Adds the dashpots' forces to the accumulators. */
    fun apply(
        state: SimdVerlet.State3,
        constraints: SimdVerlet.DirectedConstraints4,
        dt: Float,
        damping: Float,
        iterations: Int,
        seconds: Float,
        attached: List<Rider>
    ) {
        riders = attached.filter { it.carrier != null }
        bodies = riders.map { it.carrier!! }.distinct()
        bodyOf = IntArray(riders.size) { bodies.indexOf(riders[it].carrier) }
        gather(state, constraints, iterations * seconds.toDouble() * dt, attached.filter { !it.damped }.map { it.particle })
        if (edges == 0) return
        // Three numbers a particle, then a velocity and a spin for each body.
        val particles = state.size * 3
        val n = particles + bodies.size * 3
        if (v.size < n) {
            v = DoubleArray(n)
            r = DoubleArray(n)
            p = DoubleArray(n)
            ap = DoubleArray(n)
            w = DoubleArray(n)
        }
        for (i in 0 until state.size) {
            val inverse = (state.invMass?.get(i) ?: 1f).toDouble()
            val kick = inverse * dt * dt
            v[3 * i] = (state.x[i] - state.px[i]).toDouble() * damping + state.ax[i] * kick
            v[3 * i + 1] = (state.y[i] - state.py[i]).toDouble() * damping + state.ay[i] * kick
            v[3 * i + 2] = (state.z[i] - state.pz[i]).toDouble() * damping + state.az[i] * kick
            w.fill(inverse, 3 * i, 3 * i + 3)
        }
        for (rider in attached) if (rider.carrier == null) {
            v[3 * rider.particle] += rider.pushX
            v[3 * rider.particle + 1] += rider.pushY
        }
        for ((k, body) in bodies.withIndex()) {
            val o = particles + 3 * k
            v[o] = body.vx
            v[o + 1] = body.vy
            v[o + 2] = body.spin
            w[o] = body.invMass
            w[o + 1] = body.invMass
            w[o + 2] = body.invInertia
        }
        // A rider is no unknown of its own. Its mass is added to its body's by `multiply`.
        val riderMass = DoubleArray(riders.size) { k ->
            val i = 3 * riders[k].particle
            val inverse = w[i]
            w.fill(0.0, i, i + 2)
            if (inverse > 0.0) 1.0 / inverse else 0.0
        }

        // What each rider would do left to itself. The body has yet to take up the difference.
        val alone = DoubleArray(riders.size * 2) { k -> v[3 * riders[k / 2].particle + k % 2] }
        spread(v, particles)
        pull(v, r, n)
        for (k in 0 until n) r[k] = -r[k]
        for ((k, rider) in riders.withIndex()) {
            val i = 3 * rider.particle
            r[i] += riderMass[k] * (alone[2 * k] - v[i])
            r[i + 1] += riderMass[k] * (alone[2 * k + 1] - v[i + 1])
        }
        collect(r, particles)
        var rz = 0.0
        for (k in 0 until n) {
            p[k] = w[k] * r[k]
            rz += r[k] * p[k]
        }
        val enough = rz * TOLERANCE * TOLERANCE
        var round = 0
        while (rz > enough && rz > 1e-300 && round++ < MAX_ROUNDS) {
            multiply(p, ap, particles, n, riderMass)
            var curvature = 0.0
            for (k in 0 until n) curvature += p[k] * ap[k]
            if (curvature <= 0.0) break
            val alpha = rz / curvature
            var next = 0.0
            for (k in 0 until n) {
                v[k] += alpha * p[k]
                r[k] -= alpha * ap[k]
                next += w[k] * r[k] * r[k]
            }
            val beta = next / rz
            for (k in 0 until n) p[k] = w[k] * r[k] + beta * p[k]
            rz = next
        }

        // The force at the velocities found. A rider hands its share on to the body through the joint.
        spread(v, particles)
        pull(v, r, n)
        val toForce = 1.0 / (dt.toDouble() * dt)
        for (i in 0 until state.size) {
            state.ax[i] -= (r[3 * i] * toForce).toFloat()
            state.ay[i] -= (r[3 * i + 1] * toForce).toFloat()
            state.az[i] -= (r[3 * i + 2] * toForce).toFloat()
        }
    }

    /** `out = (M + dt C) u` over the free particles and the bodies. */
    private fun multiply(u: DoubleArray, out: DoubleArray, particles: Int, n: Int, riderMass: DoubleArray) {
        spread(u, particles)
        pull(u, out, n)
        for ((k, rider) in riders.withIndex()) {
            val i = 3 * rider.particle
            out[i] += riderMass[k] * u[i]
            out[i + 1] += riderMass[k] * u[i + 1]
        }
        collect(out, particles)
        for (k in 0 until n) if (w[k] > 0.0) out[k] += u[k] / w[k]
        for (rider in riders) out.fill(0.0, 3 * rider.particle, 3 * rider.particle + 2)
    }

    /** Gives each rider the velocity its body has where it is tied. */
    private fun spread(u: DoubleArray, particles: Int) {
        for ((k, rider) in riders.withIndex()) {
            val o = particles + 3 * bodyOf[k]
            u[3 * rider.particle] = u[o] - u[o + 2] * rider.ry
            u[3 * rider.particle + 1] = u[o + 1] + u[o + 2] * rider.rx
        }
    }

    /** Turns the force on each rider into a force and a torque on its body. */
    private fun collect(f: DoubleArray, particles: Int) {
        for ((k, rider) in riders.withIndex()) {
            val o = particles + 3 * bodyOf[k]
            val fx = f[3 * rider.particle]
            val fy = f[3 * rider.particle + 1]
            f[o] += fx
            f[o + 1] += fy
            f[o + 2] += rider.rx * fy - rider.ry * fx
        }
    }

    /** `out = dt C u`: what the dashpots do to a set of velocities. */
    private fun pull(u: DoubleArray, out: DoubleArray, n: Int) {
        out.fill(0.0, 0, n)
        for (e in 0 until edges) {
            val i = 3 * a[e]
            val j = 3 * b[e]
            val f = c[e] * ((u[j] - u[i]) * nx[e] + (u[j + 1] - u[i + 1]) * ny[e] + (u[j + 2] - u[i + 2]) * nz[e])
            out[i] -= f * nx[e]
            out[i + 1] -= f * ny[e]
            out[i + 2] -= f * nz[e]
            out[j] += f * nx[e]
            out[j + 1] += f * ny[e]
            out[j + 2] += f * nz[e]
        }
    }

    /** The constraints wired both ways, once each. A one-way constraint has no reaction to share, so it has no dashpot. */
    private fun gather(state: SimdVerlet.State3, set: SimdVerlet.DirectedConstraints4, scale: Double, left: List<Int>) {
        edges = 0
        val n = minOf(state.size, set.size)
        if (a.size < n * 4) {
            a = IntArray(n * 4)
            b = IntArray(n * 4)
            nx = DoubleArray(n * 4)
            ny = DoubleArray(n * 4)
            nz = DoubleArray(n * 4)
            c = DoubleArray(n * 4)
        }
        for (i in 0 until n) {
            add(state, set, n, i, set.n0[i], set.s0[i], scale)
            add(state, set, n, i, set.n1[i], set.s1[i], scale)
            add(state, set, n, i, set.n2[i], set.s2[i], scale)
            add(state, set, n, i, set.n3[i], set.s3[i], scale)
        }
        if (left.isNotEmpty()) for (e in 0 until edges) if (a[e] in left || b[e] in left) c[e] = 0.0
    }

    private fun add(state: SimdVerlet.State3, set: SimdVerlet.DirectedConstraints4, n: Int, i: Int, j: Int, stiffness: Float, scale: Double) {
        if (j <= i || j >= n || stiffness <= 0f) return
        if (set.n0[j] != i && set.n1[j] != i && set.n2[j] != i && set.n3[j] != i) return
        val dx = (state.x[j] - state.x[i]).toDouble()
        val dy = (state.y[j] - state.y[i]).toDouble()
        val dz = (state.z[j] - state.z[i]).toDouble()
        val length = sqrt(dx * dx + dy * dy + dz * dz)
        if (length < 1e-9) return
        a[edges] = i
        b[edges] = j
        nx[edges] = dx / length
        ny[edges] = dy / length
        nz[edges] = dz / length
        c[edges] = stiffness * scale
        edges++
    }

    private companion object {
        /** Conjugate-gradient rounds at most. A chain needs as many as it has nodes, a cloth far fewer. */
        const val MAX_ROUNDS = 60
        const val TOLERANCE = 1e-4
    }
}
