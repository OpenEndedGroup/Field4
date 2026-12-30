@file:afield.runtime.completion.CompletionCategory("Synthesis")
package afield.audio.synth

import afield.audio.modal.DrumModes
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The physics under [BowedStrings]: strings as banks of modes, a body as a bank of resonances, and
 * one bow contact with a friction law that sticks and slips.
 *
 * Each string is a set of sideways modes, sin(nπx/L), and a set of twisting ones. Between contacts
 * every mode is advanced by its exact solution, a decaying rotation, so no time step is too long for
 * a mode and none can blow up. The strings pull on the body through the bridge and the body moves the
 * end of every string: that exchange is a spring-like force applied once a step between the exact
 * rotations (a symplectic split), and it is how unplayed strings are set ringing.
 *
 * The bow is one point. At each step the friction force that is consistent with the string's velocity
 * after it has acted is found directly ([BowedCore]), with the rule that contact keeps sticking until
 * it cannot and then keeps slipping until it cannot (McIntyre and Woodhouse). Friction this steep would
 * make an explicit integrator unstable; solving for it makes it a scalar root with a known bracket.
 *
 * Sources: string constants, Graham Percival's measured violin set (PhD thesis, Glasgow 2013, Table 3.10);
 * damping, torsion and the bow-force limits, Mansour, Woodhouse and Scavone (Acta Acustica 2016 and 2017);
 * the friction curve, Smith and Woodhouse (2000); the thermal law's two fits, Woodhouse and Galluzzo (2025),
 * as given on euphonics.org. The body is synthetic: a plausible set of violin resonances, not a measurement.
 */
class BowedString(
    /** The note of the open string, as a MIDI number. */
    val midi: Double,
    /** Tension in newtons, at [length] and [density]. */
    val tension: Double,
    /** Mass per unit length, kg/m. */
    val density: Double,
    /** Bending stiffness EI, N·m². */
    val stiffness: Double,
    /** Sounding length of the open string, metres. */
    val length: Double = 0.325,
    /** Friction-like loss: 1/Q at low frequency. A finger on the string triples it. */
    val lossInternal: Double = 2.2e-4,
    /** Air loss, 1/s. */
    val lossAir: Double = 0.11,
    /** Loss in bending, which damps the high modes. */
    val lossBending: Double = 0.12,
    /** Torsional wave speed over sideways wave speed. */
    val torsionSpeed: Double = 5.2,
    /** Torsional wave impedance over sideways wave impedance. */
    val torsionImpedance: Double = 3.0,
    /** Q of every torsional mode. */
    val torsionQ: Double = 34.0,
) {
    /** Frequency of the open string, Hz. */
    val openHz: Double get() = 440.0 * 2.0.pow((midi - 69.0) / 12.0)

    /** Wave impedance √(T·ρ), kg/s: how hard the string is to move. */
    val impedance: Double get() = sqrt(tension * density)

    companion object {
        private fun wire(midi: Double, tension: Double, gramsPerMetre: Double, mm: Double, gpa: Double, length: Double) =
            BowedString(midi, tension, gramsPerMetre * 1e-3, gpa * 1e9 * PI * (mm * 1e-3).pow(4) / 64.0, length)

        /** The four strings of Percival's "violin I": G3, D4, A4, E5. */
        val violin: List<BowedString> = listOf(
            wire(55.0, 45.1, 2.79, 0.85, 4.79, 0.325),
            wire(62.0, 57.5, 1.61, 0.88, 4.56, 0.322),
            wire(69.0, 59.2, 0.72, 0.60, 19.5, 0.325),
            wire(76.0, 73.8, 0.41, 0.33, 62.5, 0.319),
        )
    }
}

/**
 * The instrument's body: resonances seen at the bridge, each with a frequency, a Q and an effective
 * mass, and how loudly each reaches the left and right ear.
 */
class BowedBody(
    val hz: DoubleArray,
    val q: DoubleArray,
    /** Effective mass of each resonance at the bridge, kg. */
    val mass: DoubleArray,
    val left: DoubleArray,
    val right: DoubleArray,
) {
    init {
        require(hz.isNotEmpty()) { "a body needs at least one resonance" }
        require(q.size == hz.size && mass.size == hz.size && left.size == hz.size && right.size == hz.size) { "one value per resonance" }
        require(hz.all { it > 0 } && q.all { it > 0 } && mass.all { it > 0 }) { "frequencies, Qs and masses are positive" }
    }

    /** Real part of the bridge admittance at [f] Hz, (m/s)/N: its inverse is the resistance the string works against. */
    fun conductance(f: Double): Double {
        val w = 2 * PI * f
        var re = 0.0
        for (k in hz.indices) {
            val wk = 2 * PI * hz[k]
            val a = wk * wk - w * w
            val b = w * wk / q[k]
            re += w * b / (a * a + b * b) / mass[k]
        }
        return re
    }

    /** Size of the bridge admittance at [f] Hz, in dB re 1 (m/s)/N. */
    fun admittanceDb(f: Double): Double {
        val w = 2 * PI * f
        var re = 0.0; var im = 0.0
        for (k in hz.indices) {
            val wk = 2 * PI * hz[k]
            val a = wk * wk - w * w
            val b = w * wk / q[k]
            val d = (a * a + b * b) * mass[k]
            re += w * b / d; im += w * a / d
        }
        return 10 * kotlin.math.log10(re * re + im * im)
    }

    companion object {
        /**
         * A synthetic violin body: an air resonance at 275 Hz and three low plate resonances where
         * violins have theirs (405, 455 and 540 Hz), then resonances about 90 Hz apart up to 7 kHz,
         * livelier around 2.5 kHz (the "bridge hill"). [seed] scatters the upper ones: another seed is
         * another violin.
         */
        fun violin(seed: Long = 1): BowedBody {
            val rnd = java.util.Random(seed)
            val hz = ArrayList<Double>(); val q = ArrayList<Double>(); val m = ArrayList<Double>()
            val l = ArrayList<Double>(); val r = ArrayList<Double>()
            fun add(f: Double, quality: Double, mass: Double, a: Double, b: Double) { hz += f; q += quality; m += mass; l += a; r += b }
            add(275.0, 18.0, 0.9, 1.0, 1.0)
            add(405.0, 40.0, 0.8, 0.5, 0.4)
            add(455.0, 40.0, 0.35, 1.0, 0.9)
            add(540.0, 42.0, 0.35, 0.9, 1.0)
            var f = 680.0
            while (f < 7000.0) {
                val hill = 1.0 + 3.0 * exp(-(log2(f / 2500.0) / 0.45).pow(2))
                val mass = 0.25 * exp(0.5 * rnd.nextGaussian()) / hill * max(1.0, f / 3500.0).pow(2)
                fun ear() = (if (rnd.nextBoolean()) 1.0 else -1.0) * (0.4 + 0.6 * rnd.nextDouble())
                add(f, 35.0 + 25.0 * rnd.nextDouble(), mass, ear(), ear())
                f += 90.0 * (0.4 + 1.2 * rnd.nextDouble())
            }
            return BowedBody(hz.toDoubleArray(), q.toDoubleArray(), m.toDoubleArray(), l.toDoubleArray(), r.toDoubleArray())
        }

        /**
         * A body from a drawn outline: the modes of a [DrumModes] membrane, tuned so the lowest is
         * [lowestHz], pushed by the bridge at ([bridgeX], [bridgeY]) and heard at two points either
         * side of it. [mass] is the whole plate's mass in kg. A mode that is still at the bridge
         * cannot be driven, and drops out.
         */
        fun drawn(modes: DrumModes, bridgeX: Double, bridgeY: Double, lowestHz: Double = 270.0, mass: Double = 0.4, quality: Double = 25.0): BowedBody {
            val area = modes.mesh.area
            val f = modes.frequencies(lowestHz)
            val hz = ArrayList<Double>(); val m = ArrayList<Double>(); val l = ArrayList<Double>(); val r = ArrayList<Double>()
            val spread = 0.2 * sqrt(area)
            // 0.3 brings a drawn body to about the level of [violin].
            val heard = 0.3 * sqrt(area)
            for (k in 0 until modes.count) {
                // Shapes have unit mass over the area, so 1/(area·φ²) is a mode's share of the plate at the bridge.
                val at = modes.valueAt(k, bridgeX, bridgeY)
                val share = area * at * at
                if (share < 1e-3 || f[k] > 9000.0) continue
                hz += f[k]; m += mass / share
                l += sign(at) * modes.valueAt(k, bridgeX - spread, bridgeY) * heard
                r += sign(at) * modes.valueAt(k, bridgeX + spread, bridgeY) * heard
            }
            require(hz.isNotEmpty()) { "no mode of this outline moves at ($bridgeX, $bridgeY); is the bridge inside it?" }
            return BowedBody(hz.toDoubleArray(), DoubleArray(hz.size) { quality }, m.toDoubleArray(), l.toDoubleArray(), r.toDoubleArray())
        }
    }
}

/** Which friction law the bow uses. */
enum class Rosin {
    /** Friction depends on sliding speed alone: 1.2 when stuck, falling to 0.35 (Smith and Woodhouse's curve). */
    Curve,

    /**
     * Friction depends on sliding speed and on the temperature of the contact, which sliding heats
     * and sticking cools (Woodhouse and Galluzzo's fits). The rosin is weaker just after a slip than
     * just before, so force against speed is a loop rather than a line.
     */
    Thermal,
}

/** The friction coefficient and its state at one contact. */
internal class RosinContact(val law: Rosin, dt: Double) {
    /** Contact temperature above the room, °C. Stays 0 for [Rosin.Curve]. */
    var temperature = 0.0
        private set
    /** Strength of the rosin at this temperature, against its strength where the two fits cross. */
    private var strength = if (law == Rosin.Curve) 1.0 else softness(0.0)

    private val heat = DoubleArray(LUMPS)
    private val rate = DoubleArray(LUMPS) { 30.0 * LUMP_RATIO.pow(it) }
    // 1/√(πt) as a sum of exponentials: ∫ s^(-1/2) e^(-st) ds / π, on a geometric grid of s.
    private val share = DoubleArray(LUMPS) { sqrt(rate[it]) * ln(LUMP_RATIO) / PI }
    private val step = dt

    /** Friction coefficient that must be exceeded to break the contact. */
    val limit: Double get() = mu(0.0)

    fun mu(s: Double): Double = when (law) {
        Rosin.Curve -> 0.4 * exp(-s / 0.01) + 0.45 * exp(-s / 0.1) + 0.35
        Rosin.Thermal -> 0.5 * (s + 0.27).pow(-0.4) * strength
    }

    fun slope(s: Double): Double = when (law) {
        Rosin.Curve -> -40.0 * exp(-s / 0.01) - 4.5 * exp(-s / 0.1)
        Rosin.Thermal -> -0.2 * (s + 0.27).pow(-1.4) * strength
    }

    /** One step at slip speed [s] under friction coefficient [mu]: heat in, heat out. */
    fun warm(s: Double, mu: Double) {
        if (law == Rosin.Curve) return
        val q = HEATING * mu * s
        // Fresh cold rosin carried through the contact shortens every lump's memory, which is what
        // makes the steady temperature go as mu·√speed.
        val carried = s / CONTACT_LENGTH
        var t = 0.0
        for (i in 0 until LUMPS) {
            val r = rate[i] + carried
            // Implicit step: stable at any rate.
            heat[i] = (heat[i] + step * share[i] * q) / (1.0 + step * r)
            t += heat[i]
        }
        temperature = t
        strength = softness(t)
    }

    fun reset() { heat.fill(0.0); temperature = 0.0; if (law == Rosin.Thermal) strength = softness(0.0) }

    companion object {
        private const val LUMPS = 6
        private const val LUMP_RATIO = 6.0
        private const val CONTACT_LENGTH = 2.5e-4
        /** Steady temperature is CROSS_SCALE · mu · √speed: set so the two fits cross at 26.2 °C. */
        private const val CROSS_SCALE = 236.0
        // The steady state of a lump sum with rates r_i + v/l is mu·v·√(l/v) to within the grid's ripple.
        private val HEATING = CROSS_SCALE / sqrt(CONTACT_LENGTH)

        /** Steady friction over the sudden-slip fit: the strength of the rosin as a function of its steady temperature. */
        private val table: DoubleArray = run {
            val n = 512
            val out = DoubleArray(n)
            var v = 0.0
            for (i in 0 until n) {
                val t = i * TOP / (n - 1)
                while (v < 50.0 && steadyTemperature(v) < t) v = max(1e-7, v * 1.002)
                out[i] = 0.4 * ((v + 0.27) / (v + 0.011)).pow(0.4)
            }
            out
        }
        private const val TOP = 70.0
        private fun steadyTemperature(v: Double) = CROSS_SCALE * 0.2 * (v + 0.011).pow(-0.4) * sqrt(v)
        internal fun softness(t: Double): Double {
            val x = (t / TOP).coerceIn(0.0, 1.0) * (table.size - 1)
            val i = min(x.toInt(), table.size - 2)
            return table[i] + (x - i) * (table[i + 1] - table[i])
        }
    }
}

/** One string's modes and everything precomputed about where it is touched. */
internal class StringModes(val spec: BowedString, val rate: Double, val topHz: Double, val torsion: Boolean) {
    private val dt = 1.0 / rate
    private val most = max(1, (topHz / spec.openHz).toInt())
    private val mostTwist = if (torsion) max(1, (topHz / (spec.openHz * spec.torsionSpeed)).toInt()) else 0
    /** Sideways modes in use. */
    var n = 0; private set
    var nTwist = 0; private set

    // State: re = ω·displacement, im = velocity + σ·displacement. A step is a decaying rotation of (re, im).
    val re = DoubleArray(most); val im = DoubleArray(most)
    private val a = DoubleArray(most); private val b = DoubleArray(most)
    private val omega = DoubleArray(most); private val sigma = DoubleArray(most)
    /** Force on the bridge per unit of re, and velocity given to a mode per unit bridge displacement and time. */
    private val pull = DoubleArray(most); private val push = DoubleArray(most)
    private val shape = DoubleArray(most); private val shapeLag = DoubleArray(most)
    private val touchShape = DoubleArray(most); private val touchLag = DoubleArray(most)
    private val tre = DoubleArray(mostTwist); private val tim = DoubleArray(mostTwist)
    private val ta = DoubleArray(mostTwist); private val tb = DoubleArray(mostTwist)
    private val tshape = DoubleArray(mostTwist); private val tlag = DoubleArray(mostTwist)
    // What one newton held for a whole step adds to a mode's (re, im), before the shape and the mass.
    private val holdRe = DoubleArray(most); private val holdIm = DoubleArray(most)
    private val tholdRe = DoubleArray(mostTwist); private val tholdIm = DoubleArray(mostTwist)
    // The same with the shape and the mass in: at the bow, for the twist, and at the light finger.
    private val bowRe = DoubleArray(most); private val bowIm = DoubleArray(most)
    private val twistRe = DoubleArray(mostTwist); private val twistIm = DoubleArray(mostTwist)
    private val touchRe = DoubleArray(most); private val touchIm = DoubleArray(most)

    var hz = 0.0; private set
    private var stopped = false
    private var inverseMass = 0.0
    private var inverseTwist = 0.0
    /** Static pull-back of the string on the bridge per metre. */
    var bridgeStiffness = 0.0; private set
    var lengthNow = spec.length; private set
    private var at = -1.0
    private var touchPoint = -1.0
    /** Surface velocity gained at the bow by the end of a step in which one newton is held there. */
    var bowMobility = 0.0; private set
    private var sidewaysMobility = 0.0
    private var bowFromBridge = 0.0
    private var touchMobility = 0.0; private var touchFromBridge = 0.0; private var bowFromTouch = 0.0
    var bowVelocity = 0.0; private set
    var twistVelocity = 0.0; private set

    // The tension that makes the spec's length and density sound the spec's note.
    private val speed = 2.0 * spec.length * spec.openHz
    private val tension = spec.density * speed * speed
    val impedance = spec.density * speed

    init { tune(spec.openHz, false); place(0.12); touchAt(0.5) }

    /** Sound [f] Hz by stopping the string shorter; [finger] adds a fingertip's damping. */
    fun tune(f: Double, finger: Boolean) {
        val target = f.coerceIn(spec.openHz * 0.5, topHz * 0.5)
        if (target == hz && finger == stopped) return
        hz = target; stopped = finger
        val len = speed / (2 * target)
        lengthNow = len
        val old = n
        n = min(most, max(1, (topHz / target).toInt()))
        for (i in n until old) { re[i] = 0.0; im[i] = 0.0 }
        inverseMass = 2.0 / (spec.density * len)
        val k1 = PI / len
        val loss = if (finger) 3 * spec.lossInternal else spec.lossInternal
        for (i in 0 until n) {
            val k = (i + 1) * k1
            val bend = spec.stiffness * k * k
            val w = (i + 1) * 2 * PI * target * sqrt((1 + bend / tension) / (1 + spec.stiffness * k1 * k1 / tension))
            // Valette's damping: internal friction, air, and bending (Mansour et al. part 1, eq. 6).
            val inverseQ = (tension * (loss + spec.lossAir / w) + bend * spec.lossBending) / (tension + bend)
            val s = 0.5 * w * inverseQ
            val wd = sqrt(max(w * w - s * s, 1.0))
            val e = exp(-s * dt)
            a[i] = e * cos(wd * dt); b[i] = e * sin(wd * dt)
            omega[i] = wd; sigma[i] = s
            pull[i] = tension * k / wd
            // ∫ e^(−σs)(sin, cos)(ωs) ds over the step.
            val d = s * s + wd * wd
            holdIm[i] = (s * (1 - a[i]) + wd * b[i]) / d
            holdRe[i] = (wd * (1 - a[i]) - s * b[i]) / d
            push[i] = tension * k * inverseMass
        }
        bridgeStiffness = tension * (2.0 * n + 1.0) / len
        if (torsion) {
            val f1 = target * spec.torsionSpeed
            val oldTwist = nTwist
            nTwist = min(mostTwist, (topHz / f1).toInt())
            for (i in nTwist until oldTwist) { tre[i] = 0.0; tim[i] = 0.0 }
            // Z = ρc for either kind of wave, so a mode's effective mass is Z/(4 f1).
            inverseTwist = 4.0 * f1 / (spec.torsionImpedance * impedance)
            for (i in 0 until nTwist) {
                val w = 2 * PI * f1 * (i + 1)
                val s = 0.5 * w / spec.torsionQ
                val wd = sqrt(w * w - s * s)
                val e = exp(-s * dt)
                ta[i] = e * cos(wd * dt); tb[i] = e * sin(wd * dt)
                tlag[i] = s / wd
                val d = s * s + wd * wd
                tholdIm[i] = (s * (1 - ta[i]) + wd * tb[i]) / d
                tholdRe[i] = (wd * (1 - ta[i]) - s * tb[i]) / d
            }
        }
        val p = at; val t = touchPoint
        at = -1.0; touchPoint = -1.0
        if (p >= 0) place(p)
        if (t >= 0) touchAt(t)
    }

    /** Put the bow at [beta], a fraction of the sounding length from the bridge. */
    fun place(beta: Double) {
        if (beta == at) return
        at = beta
        fill(shape, shapeLag, beta)
        var g = 0.0; var c = 0.0
        for (i in 0 until n) {
            bowRe[i] = shape[i] * holdRe[i] * inverseMass; bowIm[i] = shape[i] * holdIm[i] * inverseMass
            g += shape[i] * bowIm[i] - shapeLag[i] * bowRe[i]; c += shape[i] * push[i]
        }
        sidewaysMobility = g
        bowMobility = sidewaysMobility
        bowFromBridge = c
        for (i in 0 until nTwist) {
            tshape[i] = sin((i + 1) * PI * beta)
            twistRe[i] = tshape[i] * tholdRe[i] * inverseTwist; twistIm[i] = tshape[i] * tholdIm[i] * inverseTwist
            bowMobility += tshape[i] * (twistIm[i] - tlag[i] * twistRe[i])
        }
        crossTouch()
    }

    /** Put a light finger at [fraction] of the sounding length from the bridge. */
    fun touchAt(fraction: Double) {
        if (fraction == touchPoint) return
        touchPoint = fraction
        fill(touchShape, touchLag, fraction)
        var g = 0.0; var c = 0.0
        for (i in 0 until n) {
            touchRe[i] = touchShape[i] * holdRe[i] * inverseMass; touchIm[i] = touchShape[i] * holdIm[i] * inverseMass
            g += touchShape[i] * touchIm[i] - touchLag[i] * touchRe[i]; c += touchShape[i] * push[i]
        }
        touchMobility = g; touchFromBridge = c
        crossTouch()
    }

    private fun crossTouch() {
        var c = 0.0
        for (i in 0 until n) c += shape[i] * touchIm[i] - shapeLag[i] * touchRe[i]
        bowFromTouch = c
    }

    private fun fill(s: DoubleArray, lag: DoubleArray, x: Double) {
        // sin(nθ) by the Chebyshev recurrence.
        val c = 2 * cos(PI * x)
        var s0 = 0.0; var s1 = sin(PI * x)
        for (i in 0 until n) { s[i] = s1; lag[i] = s1 * sigma[i] / omega[i]; val s2 = c * s1 - s0; s0 = s1; s1 = s2 }
    }

    /** Every mode's exact motion over one step. */
    fun advance() {
        rotate(re, im, a, b, n)
        if (nTwist > 0) rotate(tre, tim, ta, tb, nTwist)
    }

    fun bridgeForce(): Double = dot(pull, re, n)

    /** Reads the velocity at the bow and applies the light finger; [bridge] is bridge displacement × dt. */
    fun listen(bridge: Double, touch: Double): Double {
        var v = dot(shape, im, n) - dot(shapeLag, re, n) + bowFromBridge * bridge
        touchForce = 0.0
        if (touch > 0) {
            val u = dot(touchShape, im, n) - dot(touchLag, re, n) + touchFromBridge * bridge
            // The damper acts on the velocity it leaves behind, so it can only take energy out.
            touchForce = -touch * u / (1 + touch * touchMobility)
            v += bowFromTouch * touchForce
        }
        bowVelocity = v
        twistVelocity = if (nTwist > 0) dot(tshape, tim, nTwist) - dotScaled(nTwist) else 0.0
        return v + twistVelocity
    }
    private var touchForce = 0.0

    /** No bow and no finger this step. */
    fun listenNothing() { touchForce = 0.0 }

    private fun dotScaled(n: Int): Double { var s = 0.0; for (i in 0 until n) s += tshape[i] * tlag[i] * tre[i]; return s }

    /** Applies the step's forces: the bridge's movement, the light finger, and [bow] newtons at the bow. */
    fun apply(bridge: Double, bow: Double) {
        if (touchForce != 0.0) for (i in 0 until n) { re[i] += touchRe[i] * touchForce; im[i] += touchIm[i] * touchForce }
        if (bow != 0.0) {
            for (i in 0 until n) { re[i] += bowRe[i] * bow; im[i] += push[i] * bridge + bowIm[i] * bow }
            for (i in 0 until nTwist) { tre[i] += twistRe[i] * bow; tim[i] += twistIm[i] * bow }
            bowVelocity += sidewaysMobility * bow
            twistVelocity += (bowMobility - sidewaysMobility) * bow
        } else for (i in 0 until n) im[i] += push[i] * bridge
    }

    /** The string's sideways displacement at [points] evenly spaced places, bridge first, in metres. */
    fun displacement(points: Int): FloatArray = displacementOf(re, omega, n, points)

    fun copyDisplacements(into: FloatArray, from: Int) { for (i in 0 until n) into[from + i] = (re[i] / omega[i]).toFloat() }

    /** Sets the string moving as Helmholtz's ideal: one corner going round, at bow speed [v] at the bow. */
    fun helmholtz(v: Double) {
        // The velocity at the bow is v while it sticks and −v(1−β)/β for the fraction β of each period
        // it slips: a pulse train, whose nth harmonic is 2v/(βπn)·sin(nπβ). The signs put this
        // moment halfway through sticking.
        for (i in 0 until n) {
            val k = i + 1
            re[i] = 0.0
            im[i] = (if (k % 2 == 1) 2.0 else -2.0) * v / (at * PI * k)
        }
        tre.fill(0.0); tim.fill(0.0)
    }

    fun energy(): Double {
        var e = 0.0
        for (i in 0 until n) e += re[i] * re[i] + im[i] * im[i]
        return 0.5 * e / inverseMass
    }

    fun reset() { re.fill(0.0); im.fill(0.0); tre.fill(0.0); tim.fill(0.0) }

    fun settle() { flush(re); flush(im); flush(tre); flush(tim) }

    companion object {
        fun flush(x: DoubleArray) { for (i in x.indices) if (abs(x[i]) < 1e-25) x[i] = 0.0 }

        fun rotate(re: DoubleArray, im: DoubleArray, a: DoubleArray, b: DoubleArray, n: Int) {
            for (i in 0 until n) {
                val x = re[i]; val y = im[i]
                re[i] = a[i] * x + b[i] * y
                im[i] = a[i] * y - b[i] * x
            }
        }

        /** Four running sums, so the loop is not one long chain of dependent additions. */
        fun dot(x: DoubleArray, y: DoubleArray, n: Int): Double {
            var s0 = 0.0; var s1 = 0.0; var s2 = 0.0; var s3 = 0.0
            var i = 0
            val m = n - 3
            while (i < m) {
                s0 += x[i] * y[i]; s1 += x[i + 1] * y[i + 1]; s2 += x[i + 2] * y[i + 2]; s3 += x[i + 3] * y[i + 3]
                i += 4
            }
            while (i < n) { s0 += x[i] * y[i]; i++ }
            return s0 + s1 + s2 + s3
        }

        fun displacementOf(re: DoubleArray, omega: DoubleArray, n: Int, points: Int): FloatArray = FloatArray(points) { p ->
            val x = p.toDouble() / (points - 1)
            var y = 0.0
            for (i in 0 until n) y += re[i] / omega[i] * sin((i + 1) * PI * x)
            y.toFloat()
        }
    }
}

/** What the bow is doing to the string during one step. */
internal class BowContact {
    /** Bow speed (m/s), bow force (N). */
    var speed = 0.0
    var force = 0.0
    var sticking = false
    /** Friction force on the string (N) and slip speed of the bow over it (m/s), from the last step. */
    var friction = 0.0
    var slip = 0.0
}

/**
 * Strings, body and bow advanced together, one step at a time, at [rate] steps a second. It knows
 * nothing about notes or blocks; [BowedStrings] drives it.
 */
internal class BowedCore(
    specs: List<BowedString>,
    val body: BowedBody,
    val rate: Double,
    law: Rosin = Rosin.Curve,
    torsion: Boolean = true,
    topHz: Double = 16_000.0,
    /** False holds the bridge still, for an ideal string on its own. */
    val coupled: Boolean = true,
) {
    private val dt = 1.0 / rate
    val strings = Array(specs.size) { StringModes(specs[it], rate, topHz, torsion) }
    val contacts = Array(specs.size) { BowContact() }
    val rosin = Array(specs.size) { RosinContact(law, dt) }
    /** Light-finger damping on each string, kg/s; 0 is no finger. */
    val touch = DoubleArray(specs.size)
    private val m = body.hz.size
    private val bre = DoubleArray(m); private val bim = DoubleArray(m)
    private val ba = DoubleArray(m); private val bb = DoubleArray(m)
    private val inverseOmega = DoubleArray(m); private val inverseMass = DoubleArray(m)
    private val hearL = DoubleArray(m); private val hearR = DoubleArray(m)
    /** Force of all strings on the bridge at the last step, N. */
    var bridge = 0.0; private set
    var bridgeDisplacement = 0.0; private set
    var left = 0.0; private set
    var right = 0.0; private set

    init {
        for (k in 0 until m) {
            val w = 2 * PI * body.hz[k]
            val s = 0.5 * w / body.q[k]
            val wd = sqrt(max(w * w - s * s, 1.0))
            val e = exp(-s * dt)
            ba[k] = e * cos(wd * dt); bb[k] = e * sin(wd * dt)
            inverseOmega[k] = 1.0 / wd; inverseMass[k] = 1.0 / body.mass[k]
            hearL[k] = body.left[k]; hearR[k] = body.right[k]
        }
    }

    fun step() {
        val ns = strings.size
        var f = 0.0; var stiff = 0.0
        for (s in 0 until ns) { val st = strings[s]; st.advance(); f += st.bridgeForce(); stiff += st.bridgeStiffness }
        StringModes.rotate(bre, bim, ba, bb, m)
        val y = if (coupled) StringModes.dot(inverseOmega, bre, m) else 0.0
        bridgeDisplacement = y
        bridge = f - stiff * y
        val j = bridge * dt
        for (k in 0 until m) bim[k] += inverseMass[k] * j
        val yt = y * dt
        for (s in 0 until ns) {
            val st = strings[s]; val c = contacts[s]
            if (c.force > 0.0) {
                val v = st.listen(yt, touch[s])
                st.apply(yt, rub(c, rosin[s], v, st.bowMobility))
            } else {
                c.sticking = false; c.friction = 0.0; c.slip = 0.0
                rosin[s].warm(0.0, 0.0)
                if (touch[s] > 0.0) st.listen(yt, touch[s]) else st.listenNothing()
                st.apply(yt, 0.0)
            }
        }
        left = StringModes.dot(hearL, bim, m)
        right = StringModes.dot(hearR, bim, m)
    }

    /**
     * The friction force that agrees with the velocity it produces. The string's surface would move
     * at [free] without it and gains [give] per newton. Sticking needs |bow − free|/give newtons;
     * if the rosin can supply that, and the contact was already sticking or no slip is possible, it
     * sticks. Slipping solves slip + give·N·mu(slip) = |bow − free| for the largest slip, by Newton
     * from above: the left side is convex, so the iteration comes down onto that root or shows there is none.
     */
    private fun rub(c: BowContact, r: RosinContact, free: Double, give: Double): Double {
        val gap = c.speed - free
        val size = abs(gap)
        val load = give * c.force
        if (c.sticking && size <= load * r.limit) return stick(c, r, gap / give)
        var s = size
        var found = false
        for (i in 0 until 12) {
            val h = s + load * r.mu(s) - size
            if (h < 1e-9) { found = s > 0; break }
            val d = 1 + load * r.slope(s)
            if (d <= 1e-6) break
            s -= h / d
            if (s <= 0) break
            if (i == 11) found = true
        }
        if (!found && size <= load * r.limit) return stick(c, r, gap / give)
        if (!found) s = max(s, 0.0)
        c.sticking = false
        c.slip = s * sign(gap)
        val mu = r.mu(s)
        c.friction = c.force * mu * sign(gap)
        r.warm(s, mu)
        return c.friction
    }

    private fun stick(c: BowContact, r: RosinContact, force: Double): Double {
        c.sticking = true; c.slip = 0.0; c.friction = force
        r.warm(0.0, 0.0)
        return force
    }

    /** Drops motion too small to matter, before it decays into slow denormal numbers. */
    fun settle() {
        for (s in strings) s.settle()
        StringModes.flush(bre); StringModes.flush(bim)
    }

    fun reset() {
        for (s in strings) s.reset()
        for (c in contacts) { c.sticking = false; c.friction = 0.0; c.slip = 0.0 }
        for (r in rosin) r.reset()
        bre.fill(0.0); bim.fill(0.0); left = 0.0; right = 0.0; bridge = 0.0
    }
}
