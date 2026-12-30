@file:afield.runtime.completion.CompletionCategory("Synthesis")
package afield.audio.synth

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** What a bowed string settled into. */
enum class BowedMotion {
    /** One slip a period: Helmholtz's motion, the proper note. */
    Helmholtz,
    /** Two or more slips a period: the bow is too light, and the note is thin or whistles up an octave. */
    ManySlips,
    /** No steady period, or fewer than one slip in each: the bow is too heavy and it grates. */
    Raucous,
    /** The bow never catches the string. */
    Sliding,
}

/** One steady bowing of one string, simulated on its own and measured: the result of [bowOneString]. */
class BowedRun internal constructor(
    /** Steps per second of the traces. */
    val rate: Double,
    /** The note asked for, Hz. */
    val hz: Double,
    /** Surface velocity under the bow (m/s), friction on the string (N), slip speed (m/s), force on the bridge (N), contact temperature above the room (°C). */
    val velocity: FloatArray, val friction: FloatArray, val slip: FloatArray, val bridge: FloatArray, val temperature: FloatArray,
) {
    /** How much of the end of the run the measurements use: 40 periods, or half of it. */
    private val tail = min(velocity.size / 2, (40 * rate / hz).roundToInt())
    private val from = velocity.size - tail

    /** Slips in each period of the tail, on average. A slip that resumes within 4% of a period is one slip. */
    val slipsPerPeriod: Double
    /** Fraction of the time spent slipping, from the moment the hair lets go until it catches again. */
    val slipFraction: Double
    /**
     * Width of the slip at half its depth, as a fraction of the period. In Helmholtz's ideal this is
     * the bow's distance from the bridge; [slipFraction] is longer, since a real corner is rounded and
     * the string takes time to let go and to be caught.
     */
    val slipWidth: Double
    /** How well the velocity repeats after one period: 1 is perfectly. */
    val periodicity: Double

    init {
        val gap = (0.04 * rate / hz).toInt()
        var count = 0; var slipping = 0; var stuckFor = gap + 1
        for (i in from until velocity.size) {
            if (slip[i] != 0f) { if (stuckFor > gap) count++; stuckFor = 0; slipping++ } else stuckFor++
        }
        slipsPerPeriod = count / (tail * hz / rate)
        slipFraction = slipping.toDouble() / tail
        var fastest = 0f
        for (i in from until slip.size) fastest = max(fastest, abs(slip[i]))
        slipWidth = (from until slip.size).count { abs(slip[it]) > fastest / 2 && fastest > 0f }.toDouble() / tail
        val centre = rate / hz
        var best = -1.0
        for (lag in (centre * 0.95).toInt()..(centre * 1.06).toInt()) best = max(best, correlation(lag))
        periodicity = best
    }

    private fun correlation(lag: Int): Double {
        var xy = 0.0; var xx = 0.0; var yy = 0.0
        for (i in from until velocity.size - lag) { val x = velocity[i].toDouble(); val y = velocity[i + lag].toDouble(); xy += x * y; xx += x * x; yy += y * y }
        return xy / sqrt(xx * yy + 1e-30)
    }

    /** Which regime this is. */
    val motion: BowedMotion get() = when {
        slipFraction > 0.97 -> BowedMotion.Sliding
        periodicity < 0.9 || slipsPerPeriod < 0.9 -> BowedMotion.Raucous
        slipsPerPeriod > 1.15 -> BowedMotion.ManySlips
        else -> BowedMotion.Helmholtz
    }

    /** The note it actually sounded, Hz: how fast the bridge force's first harmonic turns against the note asked for. */
    val soundedHz: Double get() {
        fun phase(a: Int, n: Int): Double {
            var re = 0.0; var im = 0.0
            for (i in 0 until n) { val w = 0.5 - 0.5 * cos(2 * PI * i / n); val p = 2 * PI * hz * (a + i) / rate; re += w * bridge[a + i] * cos(p); im -= w * bridge[a + i] * sin(p) }
            return atan2(im, re)
        }
        val n = tail * 2 / 3; val shift = min(tail - n, (6 * rate / hz).roundToInt())
        var d = phase(velocity.size - n, n) - phase(velocity.size - n - shift, n)
        while (d > PI) d -= 2 * PI
        while (d < -PI) d += 2 * PI
        return hz + d * rate / (2 * PI * shift)
    }

    /** [soundedHz] against [hz], in cents. */
    val cents: Double get() = 1200 * log2(soundedHz / hz)

    /** Seconds until the string slips exactly once in every period from then on, or infinity if it never does. */
    val settledAfter: Double get() {
        val p = rate / hz
        val gap = (0.04 * p).toInt()
        val starts = ArrayList<Int>()
        var stuckFor = 0
        for (i in slip.indices) if (slip[i] != 0f) { if (stuckFor > gap) starts += i; stuckFor = 0 } else stuckFor++
        if (starts.size < 3 || velocity.size - starts.last() > 1.3 * p) return Double.POSITIVE_INFINITY
        var k = starts.size - 1
        while (k > 0 && abs(starts[k] - starts[k - 1] - p) < 0.15 * p) k--
        return if (starts.size - k < 10) Double.POSITIVE_INFINITY else starts[k] / rate
    }

    /** The last [periods] periods of [trace], starting as the bow catches the string. */
    fun lastPeriods(trace: FloatArray, periods: Double = 2.0): FloatArray {
        val n = (periods * rate / hz).roundToInt()
        var a = velocity.size - n
        val earliest = max(1, a - (rate / hz).roundToInt())
        while (a > earliest && !(slip[a] == 0f && slip[a - 1] != 0f)) a--
        return trace.copyOfRange(a, a + n)
    }
}

/**
 * Bows one string steadily and records what happens under the bow, with no room, no other strings
 * and no unevenness.
 *
 * With [started] the string is already in Helmholtz's motion when the bow lands, and the question is
 * whether this bowing keeps it there, as Schelleng asked. Without, it starts at rest and the bow
 * speeds up over [attack] seconds.
 *
 * @param bodyMoves False holds the bridge still.
 */
fun bowOneString(
    string: BowedString = BowedString.violin[0],
    speed: Double = 0.2,
    force: Double = 0.5,
    position: Double = 0.11,
    seconds: Double = 0.5,
    midi: Double = string.midi,
    rosin: Rosin = Rosin.Curve,
    body: BowedBody = BowedBody.violin(),
    torsion: Boolean = true,
    started: Boolean = false,
    attack: Double = 0.06,
    bodyMoves: Boolean = true,
    rate: Double = 96_000.0,
): BowedRun {
    val core = BowedCore(listOf(string), body, rate, rosin, torsion, coupled = bodyMoves)
    val s = core.strings[0]; val c = core.contacts[0]
    val hz = 440.0 * 2.0.pow((midi - 69) / 12)
    s.tune(hz, midi > string.midi + 0.02)
    s.place(position)
    if (started) { s.helmholtz(speed); c.sticking = true }
    c.force = force
    val n = (seconds * rate).toInt()
    val v = FloatArray(n); val f = FloatArray(n); val sl = FloatArray(n); val b = FloatArray(n); val t = FloatArray(n)
    for (i in 0 until n) {
        c.speed = if (started || attack <= 0) speed else speed * min(1.0, i / (attack * rate))
        core.step()
        v[i] = (s.bowVelocity + s.twistVelocity).toFloat(); f[i] = c.friction.toFloat(); sl[i] = c.slip.toFloat()
        b[i] = core.bridge.toFloat(); t[i] = core.rosin[0].temperature.toFloat()
    }
    return BowedRun(rate, hz, v, f, sl, b, t)
}

/** The largest force that lets the string slip on time: 2·Z·v / (β·(µs − µd)), Schelleng's upper limit. */
fun schellengMost(string: BowedString, speed: Double, position: Double): Double =
    2 * string.impedance * speed / (position * frictionDrop(speed, position))

/**
 * The least force that holds the string between slips: Z²·v / (2·R·β²·(µs − µd)), Schelleng's lower
 * limit, with 1/R the [body]'s conductance at the string's first harmonics, added up as the sawtooth
 * force of the string drives them.
 */
fun schellengLeast(string: BowedString, speed: Double, position: Double, body: BowedBody, midi: Double = string.midi): Double {
    val hz = 440.0 * 2.0.pow((midi - 69) / 12)
    var g = 0.0; var w = 0.0
    for (n in 1..20) { val a = 1.0 / (n * n); g += a * abs(body.conductance(n * hz)); w += a }
    return string.impedance.pow(2) * speed * (g / w) / (2 * position * position * frictionDrop(speed, position))
}

/** Sticking friction less the sliding friction at the speed the string slips back, v/β, on [Rosin.Curve]. */
private fun frictionDrop(speed: Double, position: Double): Double {
    val curve = RosinContact(Rosin.Curve, 1.0)
    return curve.mu(0.0) - curve.mu(speed / position)
}
