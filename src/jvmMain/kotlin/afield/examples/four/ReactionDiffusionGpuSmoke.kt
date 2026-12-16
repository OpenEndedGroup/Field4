package afield.examples.four

import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import afield.simulation.agents.GRAY_SCOTT_WORMS
import afield.simulation.agents.RD_GRAY_SCOTT
import afield.simulation.agents.RD_BARKLEY
import afield.simulation.agents.RD_RULES
import afield.simulation.agents.RdCpuStepper
import afield.simulation.agents.rdGallery
import afield.simulation.agents.ReactionDiffusionGpu
import afield.simulation.agents.apply
import afield.simulation.agents.grayScottSeed
import afield.simulation.agents.morphology
import afield.simulation.agents.stepTimes
import afield.simulation.agents.toRdState
import kotlin.math.abs
import kotlin.system.exitProcess

/*
FIELD_TEST
id: alife.reaction-diffusion-gpu.smoke
requiresDisplay: true
runner: jvm-main
entrypoint: afield.examples.four.ReactionDiffusionGpuSmoke
tags: [smoke, four, gpu, compute, alife, reaction-diffusion]
timeoutSec: 300
expect:
  exitCode: 0
  stdoutContains:
    - "reaction diffusion gpu tests PASSED"
*/
/**
 * That the GPU reaction–diffusion engine computes the same Gray–Scott as the CPU stepper, cell for
 * cell, and that every rule in the catalogue runs without blowing up.
 *
 * ### Parity, by the GPU's own step count
 *
 * The engine counts the dispatches it has executed in a buffer, so the test does not have to know
 * how many frames ran: it renders some frames, waits on the compute fences, reads the state and
 * the count, and steps the CPU `GrayScottState` exactly that many times from the same seed. The
 * two use the same Laplacian, coefficients, clamp and step, and differ only in summation order
 * and fused multiply-adds, which over a few hundred steps is worth well under 1e-3.
 *
 * ### Not trivially equal
 *
 * Agreement between two runs that never left the starting state would prove nothing, so the test
 * also requires that the state moved a long way from the seed, and that `morphology()` reads the
 * same number of features on both.
 *
 * ### The catalogue
 *
 * Every rule in `RD_RULES` runs a few hundred frames from its own seed, and must stay finite and
 * keep some spatial variation: the cheapest test that a rate expression or a timestep is wrong.
 *
 * ### Every rule against the CPU
 *
 * `RdCpuStepper` reads each rule's own rate expressions on the CPU. Each catalogue rule starts
 * from its starting state on both, the GPU takes 32 steps (with a stamp in the first), the CPU
 * takes as many with the same stamp, and the worst cell difference, relative to the field's range,
 * must stay under 1e-3. Few steps, because Barkley and Ginzburg–Landau amplify rounding
 * differences: what is checked is the rule, not the chaos. The CPU stepper's Gray–Scott must
 * also match `GrayScottState.step`.
 *
 * ### Edits and release
 *
 * `edit { }` paints into the engine's buffers through its host-op pause; `close()` takes the
 * engine out of the renderer, leaves a newer engine of the same name in place, and releases its
 * buffers.
 *
 * ### Running it
 *
 * ```
 * tools/run_field_tests.py --id alife.reaction-diffusion-gpu.smoke
 * ```
 */
object ReactionDiffusionGpuSmoke {

    private const val SIDE = 128

    @JvmStatic
    fun main(args: Array<String>) {
        Options.enableVR = false
        val window = Window("Reaction Diffusion GPU Smoke")
        val renderer = Renderer(window)
        try {
            var failures = 0
            failures += checkParity(renderer, window)
            failures += checkCpuGrayScott()
            failures += checkCatalogue(renderer, window)
            failures += checkCatalogueParity(renderer, window)
            failures += checkEditAndClose(renderer, window)
            failures += checkGallery(renderer, window)
            if (failures > 0) {
                println("reaction diffusion gpu tests FAILED ($failures)")
                exitProcess(1)
            }
            println("reaction diffusion gpu tests PASSED")
        } finally {
            renderer.cleanup()
            window.cleanup()
        }
        exitProcess(0)
    }

    private fun run(renderer: Renderer, window: Window, frames: Int) {
        repeat(frames) {
            window.pollEvents()
            renderer.render()
        }
        renderer.windowContext().computeFences.forEach { it.fenceWait() }
    }

    private fun checkParity(renderer: Renderer, window: Window): Int {
        println("--- Gray-Scott parity, GPU against GrayScottState.step")
        val seed = grayScottSeed(SIDE, SIDE, patches = 6, patchSize = 14, seed = 11L)
        val rd = ReactionDiffusionGpu(RD_GRAY_SCOTT, SIDE, SIDE, renderer, name = "rd-parity")
        rd.apply(GRAY_SCOTT_WORMS)
        rd.upload(seed.toRdState())
        rd.substeps = 8
        rd.installInto(withDraw = true)
        // the upload waits a few idle frames, then 60 frames of 8 steps
        run(renderer, window, renderer.numImages + 3 + 60)
        rd.running = false
        run(renderer, window, renderer.numImages + 2)
        val gpu = rd.readUnsynchronized()
        rd.removeFrom()

        val steps = gpu.steps.toInt()
        println("  GPU took $steps steps")
        val t0 = System.nanoTime()
        val cpu = seed.stepTimes(GRAY_SCOTT_WORMS, steps)
        println("  CPU took the same $steps in ${"%.0f".format((System.nanoTime() - t0) / 1e6)} ms")

        var worst = 0.0
        var moved = 0.0
        for (i in 0 until SIDE * SIDE) {
            worst = maxOf(worst, abs(gpu.data[i * 4] - cpu.u.data[i]).toDouble(), abs(gpu.data[i * 4 + 1] - cpu.v.data[i]).toDouble())
            moved = maxOf(moved, abs(cpu.v.data[i] - seed.v.data[i]).toDouble())
        }
        val gpuMorph = gpu.field("v").morphology()
        val cpuMorph = cpu.v.morphology()
        println("  worst |GPU - CPU| over u and v: ${"%.3g".format(worst)}; largest change in v from the seed: ${"%.3f".format(moved)}")
        println("  GPU morphology: $gpuMorph")
        println("  CPU morphology: $cpuMorph")

        var failures = 0
        if (steps < 200) { println("  FAIL: only $steps steps ran"); failures++ }
        if (steps % 2 != 0) { println("  FAIL: an odd step count $steps; frames must end in state A"); failures++ }
        if (worst > 1e-3) { println("  FAIL: GPU and CPU differ by $worst"); failures++ }
        if (moved < 0.1) { println("  FAIL: the state barely moved ($moved), so agreement proves little"); failures++ }
        if (gpuMorph.blobCount != cpuMorph.blobCount) {
            println("  FAIL: morphology disagrees, ${gpuMorph.blobCount} against ${cpuMorph.blobCount} features"); failures++
        }
        if (failures == 0) println("  ok")
        return if (failures > 0) 1 else 0
    }

    private fun checkCatalogue(renderer: Renderer, window: Window): Int {
        var failures = 0
        for ((name, rule) in RD_RULES) {
            val rd = ReactionDiffusionGpu(rule, SIDE, SIDE, renderer, name = "rd-cat-${rule.fields.size}-${name.length}")
            rd.substeps = 32
            rd.stamp(SIDE / 2.0, SIDE / 2.0, 6.0)
            rd.installInto(withDraw = false)
            run(renderer, window, 150)
            rd.running = false
            run(renderer, window, renderer.numImages + 2)
            val s = rd.readUnsynchronized()
            rd.removeFrom()
            val f = s.field()
            val finite = s.data.all { it.isFinite() }
            val range = f.max() - f.min()
            println("--- $name: ${s.steps} steps, primary field ${rule.fields[rule.primaryField]} in " +
                "${"%.3f".format(f.min())}..${"%.3f".format(f.max())}")
            if (!finite) { println("  FAIL: non-finite values"); failures++ }
            if (range < 1e-3) { println("  FAIL: the field is flat"); failures++ }
            // a rule whose timestep is too large runs into its upper clamp everywhere
            val top = rule.clamp[rule.primaryField]?.endInclusive
            if (top != null) {
                val pinned = f.data.count { it >= top - 1e-3 }.toDouble() / f.data.size
                if (pinned > 0.5) { println("  FAIL: ${"%.0f".format(pinned * 100)} % of cells sit at the clamp $top"); failures++ }
            }
        }
        return if (failures > 0) 1 else 0
    }

    /** The interpreted Gray-Scott against the hand-written GrayScottState.step, 200 steps. */
    private fun checkCpuGrayScott(): Int {
        println("--- RdCpuStepper Gray-Scott against GrayScottState.step")
        val seed = grayScottSeed(64, 64, patches = 4, patchSize = 10, seed = 3L)
        val cpu = RdCpuStepper(RD_GRAY_SCOTT, 64, 64)
        listOf("F" to GRAY_SCOTT_WORMS.feed, "k" to GRAY_SCOTT_WORMS.kill, "Du" to GRAY_SCOTT_WORMS.du, "Dv" to GRAY_SCOTT_WORMS.dv)
            .forEach { (k, v) -> cpu[k] = v }
        cpu.load(seed.toRdState()).step(200)
        val ref = seed.stepTimes(GRAY_SCOTT_WORMS, 200)
        var worst = 0.0
        for (i in 0 until 64 * 64) {
            worst = maxOf(worst, abs(cpu.state[i * 4] - ref.u.data[i]).toDouble(), abs(cpu.state[i * 4 + 1] - ref.v.data[i]).toDouble())
        }
        println("  worst |interpreted - GrayScottState| after 200 steps: ${"%.3g".format(worst)}")
        if (worst > 1e-4) { println("  FAIL"); return 1 }
        println("  ok")
        return 0
    }

    /** Every catalogue rule, GPU against RdCpuStepper, from the same start with the same stamp. */
    private fun checkCatalogueParity(renderer: Renderer, window: Window): Int {
        println("--- every rule, GPU against RdCpuStepper")
        val side = 96
        var failures = 0
        for ((name, rule) in RD_RULES) {
            val rd = ReactionDiffusionGpu(rule, side, side, renderer, name = "rd-par-${rule.fields.size}-${name.length}")
            val start = rd.startingState()
            rd.upload(start)
            rd.substeps = 32
            rd.stamp(side / 2.0, side / 2.0, 5.0)
            rd.installInto(withDraw = false)
            // the upload waits a few idle frames; then exactly one frame of 32 steps, then pause
            var frames = 0
            while (rd.framesStepped < 1 && frames < 200) { run(renderer, window, 1); frames++ }
            rd.running = false
            run(renderer, window, renderer.numImages + 2)
            val gpu = rd.readUnsynchronized()
            rd.removeFrom()
            rd.close()
            val steps = (gpu.steps).toInt()
            val cpu = RdCpuStepper(rule, side, side).load(start).step(steps, side / 2.0, side / 2.0, 5.0)
            var worst = 0.0
            var lo = Double.MAX_VALUE
            var hi = -Double.MAX_VALUE
            var moved = 0.0
            for (i in 0 until side * side) for (f in rule.fields.indices) {
                val c = cpu.state[i * 4 + f].toDouble()
                worst = maxOf(worst, abs(gpu.data[i * 4 + f] - c))
                moved = maxOf(moved, abs(c - start[i * 4 + f]))
                lo = minOf(lo, c); hi = maxOf(hi, c)
            }
            val range = maxOf(hi - lo, 1e-6)
            val rel = worst / range
            println("  $name: $steps steps, worst |GPU - CPU| ${"%.3g".format(worst)} over a range of ${"%.3g".format(range)} " +
                "(relative ${"%.3g".format(rel)}); largest change from the start ${"%.3g".format(moved)}")
            if (steps != 32) { println("  FAIL: $steps steps, expected 32"); failures++ }
            if (rel > 1e-3) { println("  FAIL: GPU and CPU disagree"); failures++ }
            if (moved < 1e-3) { println("  FAIL: nothing moved, agreement proves little"); failures++ }
        }
        if (failures == 0) println("  ok")
        return if (failures > 0) 1 else 0
    }

    /** edit {} reaches the GPU state; close() removes only its own registration and frees the buffers. */
    private fun checkEditAndClose(renderer: Renderer, window: Window): Int {
        println("--- edit and close")
        var failures = 0
        val rd = ReactionDiffusionGpu(RD_GRAY_SCOTT, 64, 64, renderer, name = "rd-edit")
        rd.running = false
        rd.installInto(withDraw = true)
        rd.edit { fill(afield.media.image.CellRect(10, 10, 8, 8), floatArrayOf(0.25f, 0.75f)) }
        run(renderer, window, renderer.numImages + 6)
        val s = rd.readUnsynchronized()
        val v = s.data[(12 * 64 + 12) * 4 + 1]
        println("  v inside the edited square: $v")
        if (abs(v - 0.75f) > 1e-6) { println("  FAIL: the edit did not reach the GPU buffer"); failures++ }
        val newer = ReactionDiffusionGpu(RD_GRAY_SCOTT, 64, 64, renderer, name = "rd-edit")
        newer.installInto(withDraw = true)
        rd.close()
        val kept = renderer.computeList.others["rd-edit-simulation"] === newer && renderer.renderList.modules.containsKey("rd-edit-draw")
        val released = rd.stateA.buffers.all { it.isReleased } && rd.stateB.buffers.all { it.isReleased } && rd.counter.buffers.all { it.isReleased }
        println("  newer engine kept: $kept; closed engine's buffers released: $released")
        if (!kept) { println("  FAIL: closing the old engine removed the newer one"); failures++ }
        if (!released) { println("  FAIL: buffers not released"); failures++ }
        run(renderer, window, 10)
        val steps = newer.stepsTaken()
        newer.close()
        println("  newer engine stepped $steps after the old one closed")
        if (steps < 40) { println("  FAIL: the newer engine stopped"); failures++ }
        if (failures == 0) println("  ok")
        return if (failures > 0) 1 else 0
    }

    /** rdGallery tiles two engines into the window, each following the pointer; both must step. */
    private fun checkGallery(renderer: Renderer, window: Window): Int {
        println("--- gallery")
        val engines = rdGallery([RD_GRAY_SCOTT, RD_BARKLEY], width = 64, height = 64, columns = 2, substeps = 4, renderer = renderer)
        // the pointer brush registers on the window's poll; with no button held it must not stamp or stall
        val pointer = engines[0].followPointer()
        run(renderer, window, 30)
        println("  pointer polled: ${pointer.polled}")
        val steps = engines.map { it.stepsTaken() }
        engines.forEach { it.removeFrom() }
        println("  steps per tile: $steps; tiles ${engines.map { it.tile.toList() }}")
        if (steps.any { it < 40 }) { println("  FAIL: a gallery tile did not step"); return 1 }
        if (engines[1].tile[0] != 0.5) { println("  FAIL: the second tile is not on the right half"); return 1 }
        println("  ok")
        return 0
    }
}
