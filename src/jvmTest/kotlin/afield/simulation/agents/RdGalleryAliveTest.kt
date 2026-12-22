package afield.simulation.agents

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Every rule in the reaction-diffusion catalogue must have patterned by frame 300 of `rdGallery`
 * at its default 32 steps a frame, not merely by frame 3000.
 *
 * The metric is the spatial standard deviation of the rule's primary field, as `RdCpuStepper` (the
 * GPU engine's cell-for-cell CPU reference) steps it from the rule's own starting state on a 64 x 64
 * torus. At frame 300 it must be at least half of its value at frame 1000, when every rule in the
 * catalogue has settled into its pattern. A rule whose fastest Turing mode grows too slowly per
 * step, as Schnakenberg and Gierer-Meinhardt once did (std 0.017 and 0.006 against a settled
 * 0.9), shows a uniform tile for the first several hundred frames and fails here.
 */
class RdGalleryAliveTest {
    private val side = 64
    private val stepsPerFrame = 32

    @Test fun everyRuleHasPatternedByFrame300() {
        val failures = ArrayList<String>()
        for ((name, rule) in RD_RULES) {
            val start = rule.startingState(side, side)
            val cpu = RdCpuStepper(rule, side, side).load(start)
            cpu.step(300 * stepsPerFrame)
            val at300 = cpu.field().stdDev().toDouble()
            cpu.step(700 * stepsPerFrame)
            val at1000 = cpu.field().stdDev().toDouble()
            println("$name: std of ${rule.fields[rule.primaryField]} at frame 300 ${"%.4f".format(at300)}, at frame 1000 ${"%.4f".format(at1000)}")
            if (!(at300.isFinite() && at1000 > 1e-3 && at300 >= 0.5 * at1000)) failures += "$name ($at300 at 300, $at1000 at 1000)"
        }
        assertTrue(failures.isEmpty(), "flat at frame 300: $failures")
    }
}
