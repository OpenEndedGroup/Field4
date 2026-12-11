package afield.lang.emu

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Pseudo-division logarithms and CORDIC rotation, measured against `ln`, `sin`, `cos` and a 60-digit reference. */
class Briggs8087Test {
    private val args = listOf(0.5, 0.5000001, 0.73, 0.9, 0.999999, 1.0, 1.5, 2.0, 3.0, 10.0, 1e-30, 1e30, PI)

    /** Shirriff's worked example: log of 0.73 by 14-ish stages gives about 15 bits; the sum alone misses by the remainder. */
    @Test
    fun tableSumAloneIsGoodToAboutTheStageCount() {
        for (stages in listOf(8, 16, 24)) {
            for (x in args) {
                val err = abs(Briggs8087.ln(x, stages, correct = false) - ln(x))
                assertTrue(err < Math.scalb(1.0, -stages + 1), "x=$x stages=$stages err=$err")
            }
        }
        val t = Briggs8087.trace(0.73, 16)
        assertTrue(t.remainder > 0 && t.remainder < Math.scalb(1.0, -15))
    }

    /** With the rational correction 16 stages reach the last bit of the 64-bit mantissa. */
    @Test
    fun correctedResultIsGoodToTheLastMantissaBit() {
        var worst = 0.0
        for (i in 0 until 200) {
            val x = 0.5 + 0.5 * (i + 0.5) / 200
            worst = maxOf(worst, abs(Briggs8087.errorUlps(x, 16, correct = true)))
        }
        for (x in args) worst = maxOf(worst, abs(Briggs8087.errorUlps(x, 16, correct = true)) / maxOf(1.0, abs(Math.getExponent(x).toDouble())))
        println("worst corrected error over [0.5,1) and edge cases: $worst ulps of 2^-64")
        assertTrue(worst < 16.0, "worst $worst ulps")
        for (x in args) assertEquals(ln(x), Briggs8087.ln(x, 16), 4 * Math.ulp(maxOf(abs(ln(x)), 1e-300)) + 1e-18, "x=$x")
    }

    /** Fewer stages still win most of the bits back: the correction's error falls like e^7. */
    @Test
    fun correctionGainsBitsAtEveryStageCount() {
        for (stages in listOf(4, 8, 12)) {
            val raw = abs(Briggs8087.errorUlps(0.61, stages, correct = false))
            val cor = abs(Briggs8087.errorUlps(0.61, stages, correct = true))
            assertTrue(cor * 1e6 < raw, "stages=$stages raw=$raw cor=$cor")
        }
    }

    /** Every quotient digit is 0 or 1 here, and the product never passes 1. */
    @Test
    fun pseudoDivisionStepsAreShiftAndAdd() {
        val t = Briggs8087.trace(0.73, 16)
        assertTrue(t.stages.all { it.product <= 1.0 })
        assertTrue(t.stages.zipWithNext().all { (a, b) -> b.product >= a.product })
        assertEquals(ln(1.5), Briggs8087.tableValue(1), 1e-16)
    }

    @Test
    fun cordicRotationMatchesSinAndCos() {
        var worst = 0.0
        for (i in -40..40) {
            val theta = i * 0.17
            val (s, c) = Briggs8087.sinCos(theta, 50)
            worst = maxOf(worst, abs(s - sin(theta)), abs(c - cos(theta)))
        }
        println("worst CORDIC sin/cos error at 50 stages: $worst")
        assertTrue(worst < 1e-13, "worst $worst")
        val (s8, _) = Briggs8087.sinCos(1.0, 8)
        assertTrue(abs(s8 - sin(1.0)) < 0.01)
    }

    /** The page's three figures draw: a background and ink in each. */
    @Test
    fun figuresDraw() {
        assertTrue(Briggs8087.trace(0.73, 16).staircase(shown = 10).size > 20)
        assertTrue(Briggs8087.errorCurve(maxStages = 8, samples = 4).size > 5)
        assertTrue(Briggs8087.rotationDrawing(1.0, shown = 6, stages = 24).size > 5)
    }
}
