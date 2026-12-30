package afield.simulation.vehicles

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

/**
 * Pacejka's Magic Formula, the empirical curve almost every driving game and vehicle-dynamics
 * textbook uses for the force a tyre makes as it slips:
 *
 *     y(x) = D · sin(C · atan(B·x − E·(B·x − atan(B·x))))
 *
 * `x` is the slip (a slip ratio for the longitudinal force, a slip angle in radians for the lateral
 * one) and `y` is the force as a fraction of the vertical load, so a [MagicFormula] with `D = 1.0`
 * is a coefficient of friction. The four letters each own one feature of the curve:
 *
 * - [B], the *stiffness factor*, stretches the curve along `x`; `B·C·D` is its slope at zero slip.
 * - [C], the *shape factor*, sets how far the curve falls after its peak: near 1.3 for lateral force
 *   and 1.65 for longitudinal, and with `C ≤ 1` there is no peak at all.
 * - [D], the *peak factor*, is the height of the peak.
 * - [E], the *curvature factor*, moves the peak and sharpens or softens the fall after it.
 *
 *     val lateral = MagicFormula(b = 14.0, c = 1.5, d = 1.0, e = 0.3)
 *     println(lateral.peakSlip())   // the slip angle of the most grip, in radians
 *     println(lateral(0.05))        // the friction coefficient at 0.05 rad
 *
 * The curve is odd, `y(−x) = −y(x)`, so one formula serves slip in both directions.
 */
data class MagicFormula(
    /** The stiffness factor. */
    val b: Double,
    /** The shape factor. */
    val c: Double,
    /** The peak factor: the most force the curve makes, as a fraction of load. */
    val d: Double,
    /** The curvature factor; values below 1 keep the curve single-peaked. */
    val e: Double,
) {
    /** The Magic Formula at slip [x]. */
    operator fun invoke(x: Double): Double {
        val bx = b * x
        return d * sin(c * atan(bx - e * (bx - atan(bx))))
    }

    /** The slope at zero slip, `B·C·D`: the cornering (or braking) stiffness per unit load. */
    val stiffness: Double get() = b * c * d

    /**
     * The positive slip at which the curve peaks, or [Double.POSITIVE_INFINITY] when `C ≤ 1` and it
     * rises for ever.
     *
     * The peak is where the sine's argument reaches π/2, that is where
     * `B·x − E·(B·x − atan(B·x)) = tan(π / 2C)`. With `E = 0` that is `x = tan(π / 2C) / B` in closed
     * form; otherwise the left side is solved by bisection, since it increases with `x` for `E < 1`.
     */
    fun peakSlip(): Double {
        if (c <= 1.0) return Double.POSITIVE_INFINITY
        val target = tan(PI / (2 * c))
        if (e == 0.0) return target / b
        fun inner(x: Double): Double {
            val bx = b * x
            return bx - e * (bx - atan(bx))
        }
        var lo = 0.0
        var hi = target / b
        var grow = 0
        while (inner(hi) < target && grow++ < 60) hi *= 2
        repeat(80) {
            val mid = 0.5 * (lo + hi)
            if (inner(mid) < target) lo = mid else hi = mid
        }
        return 0.5 * (lo + hi)
    }

    /** The value at [peakSlip]: [d] whenever the curve has a peak. */
    fun peakValue(): Double = if (c <= 1.0) d * sin(c * PI / 2) else d

    /** [n] + 1 samples of the curve from `0` to [xMax], as (slip, value) pairs, for plotting. */
    fun samples(xMax: Double, n: Int = 120): List<Pair<Double, Double>> =
        (0..n).map { i -> (xMax * i / n).let { it to invoke(it) } }

    companion object {
        /** A typical dry-road longitudinal curve: peak friction at a slip ratio of about 0.1. */
        val LONGITUDINAL = MagicFormula(b = 16.0, c = 1.65, d = 1.0, e = 0.3)

        /** A typical dry-road lateral curve: peak friction at a slip angle of about 0.15 rad (8 degrees). */
        val LATERAL = MagicFormula(b = 14.0, c = 1.5, d = 1.0, e = 0.3)
    }
}

/**
 * A tyre: a longitudinal and a lateral [MagicFormula], load sensitivity, and the rule that combines
 * them when the tyre brakes or drives while it corners.
 *
 * **Load sensitivity.** A tyre pressed down twice as hard makes less than twice the force: its
 * friction coefficient falls as load rises. Here `μ(Fz) = μ0 · (1 − loadSensitivity · (Fz / nominalLoad − 1))`,
 * the linear form most games use, floored at a tenth of `μ0`. This is what makes load transfer
 * matter: moving weight from the inside tyre to the outside one loses more grip on the inside than
 * it gains on the outside, so a car that rolls more grips less.
 *
 * **Combined slip.** A tyre has one budget of friction, shared between driving and cornering. [force]
 * uses the normalised-slip method: each slip is divided by the slip at its own peak, the two are
 * combined into one length `ρ = hypot(κ / κpeak, α / αpeak)`, each curve is read at `ρ` times its own peak
 * slip, and the result is shared out in proportion to the two normalised slips. In pure slip that
 * gives back each curve exactly; in combined slip the force stays inside the ellipse with semi-axes
 * `μx·Fz` and `μy·Fz` — the friction ellipse — and a tyre spinning up under power loses its side grip.
 */
data class Tire(
    /** Force along the wheel as a function of slip ratio. */
    val longitudinal: MagicFormula = MagicFormula.LONGITUDINAL,
    /** Force across the wheel as a function of slip angle, in radians. */
    val lateral: MagicFormula = MagicFormula.LATERAL,
    /** The load, in newtons, at which the curves' [MagicFormula.d] is the friction coefficient. */
    val nominalLoad: Double = 4000.0,
    /** How fast friction falls with load; `0` is a tyre whose force is exactly proportional to load. */
    val loadSensitivity: Double = 0.15,
) {
    /** The friction scale at vertical load [fz]: 1 at [nominalLoad], less above it, more below. */
    fun loadScale(fz: Double): Double =
        (1 - loadSensitivity * (fz / nominalLoad - 1)).coerceAtLeast(0.1)

    /** The most longitudinal force the tyre can make at load [fz]. */
    fun maxFx(fz: Double): Double = fz * loadScale(fz) * longitudinal.peakValue()

    /** The most lateral force the tyre can make at load [fz]. */
    fun maxFy(fz: Double): Double = fz * loadScale(fz) * lateral.peakValue()

    /** Pure longitudinal force at slip ratio [kappa] and load [fz]. */
    fun fx(kappa: Double, fz: Double): Double = fz * loadScale(fz) * longitudinal(kappa)

    /** Pure lateral force at slip angle [alpha] (radians) and load [fz]. */
    fun fy(alpha: Double, fz: Double): Double = fz * loadScale(fz) * lateral(alpha)

    /**
     * The combined force at slip ratio [kappa], slip angle [alpha] and load [fz], as `(Fx, Fy)` in the
     * wheel's frame. A positive slip ratio (the tread moving faster than the road) drives forward; a
     * positive slip angle pushes toward positive `y`.
     */
    fun force(kappa: Double, alpha: Double, fz: Double): Pair<Double, Double> {
        if (fz <= 0.0) return 0.0 to 0.0
        val kp = longitudinal.peakSlip().takeIf { it.isFinite() } ?: 1.0
        val ap = lateral.peakSlip().takeIf { it.isFinite() } ?: 1.0
        val sx = kappa / kp
        val sy = alpha / ap
        val rho = hypot(sx, sy)
        if (rho < 1e-9) return 0.0 to 0.0
        val scale = fz * loadScale(fz)
        val fx = scale * longitudinal(rho * kp) * sx / rho
        val fy = scale * lateral(rho * ap) * sy / rho
        return fx to fy
    }

    /**
     * How much of the friction ellipse the force `(fx, fy)` uses at load [fz]: 0 is rolling free, 1
     * is the edge of the ellipse, the most this tyre can do.
     */
    fun usage(fx: Double, fy: Double, fz: Double): Double {
        val mx = maxFx(fz)
        val my = maxFy(fz)
        if (mx <= 0 || my <= 0) return 0.0
        return hypot(fx / mx, fy / my)
    }
}
