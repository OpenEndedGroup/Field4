package afield.examples.four

import afield.document.graph.Box
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import afield.simulation.agents.ShaderSmokeSystem
import afield.simulation.agents.SmokeDivergenceReport
import afield.simulation.agents.SmokePressureSolver
import kotlin.system.exitProcess

/*
FIELD_TEST
id: alife.smoke.multigrid
requiresDisplay: true
runner: jvm-main
entrypoint: afield.examples.four.SmokeMultigridSmoke
tags: [smoke, four, alife, fluid, pressure, multigrid, gpu]
timeoutSec: 300
expect:
  exitCode: 0
  stdoutContains:
    - "smoke multigrid tests PASSED"
*/
/**
 * Runs Box of Smoke's two pressure solvers on a real renderer, on the page's 256 x 384 grid, and
 * asserts what `afield_four_graphics.md#box-of-smoke-multigrid` says about them. The divergence is
 * `ShaderSmokeSystem.measureDivergence`'s: the velocity is read back before and after the frame's
 * projection and its divergence recomputed on the CPU, so the GPU does not grade its own solve.
 *
 * Every setting is a cold start (`warmStart = false`), where each frame solves from zero pressure,
 * so one frame stands for the setting. What it checks:
 *
 * - the field going in is divergent (a solver passes anything on a field of zeros), and the GPU's
 *   divergence pass agrees with the CPU's;
 * - each extra V-cycle cuts what is left by at least 3x (measured: about 9x and 50x), where a
 *   multigrid whose coarse grids did nothing would behave like two more Jacobi sweeps;
 * - two V-cycles leave at most a quarter of what 40 Jacobi sweeps leave (measured: a tenth), and
 *   four V-cycles at most a twentieth of what 160 sweeps leave (measured: about a two-hundredth);
 * - four V-cycles take the divergence down at least 1000x (measured: about 7000x);
 * - the default, warm-started Jacobi 40, still works (at least 5x; measured 26x).
 *
 * GPU times are printed, not asserted: a single sample under load varies by about 2x.
 */
object SmokeMultigridSmoke {
    private var failures = 0

    @JvmStatic
    fun main(args: Array<String>) {
        Options.enableVR = false
        Options.doVulkanSDK()

        val window = Window("Field · smoke multigrid")
        val renderer = Renderer(window)
        val host = Box("smoke-multigrid").apply {
            name = "smoke-multigrid"
            setPropertyRaw("renderer", renderer, doResync = false)
            setPropertyRaw("window", window, doResync = false)
        }

        try {
            Box.withBoxContextNow(host) { solvers(renderer, window) }
        } catch (t: Throwable) {
            println("FAIL: ${t.message}")
            t.printStackTrace()
            failures++
        } finally {
            runCatching { renderer.cleanup() }
            runCatching { window.cleanup() }
        }

        println(if (failures == 0) "smoke multigrid tests PASSED" else "smoke multigrid tests FAILED ($failures)")
        exitProcess(if (failures == 0) 0 else 1)
    }

    private fun solvers(renderer: Renderer, window: Window) {
        val smoke = ShaderSmokeSystem(renderer) { name = "smoke-multigrid" }
        smoke.installInto(withPreview = false)
        val s = smoke.settings

        // let the plume rise first, so the field has large-scale structure to project
        pump(renderer, window, 120)
        val warm = measure(smoke, renderer, window)

        fun cold(solver: SmokePressureSolver, n: Int): SmokeDivergenceReport {
            s.warmStart = false
            s.pressureSolver = solver
            if (solver == SmokePressureSolver.MULTIGRID) s.multigridCycles = n else s.pressureIterations = n
            pump(renderer, window, 3)
            return measure(smoke, renderer, window)
        }

        val jacobi40 = cold(SmokePressureSolver.JACOBI, 40)
        val jacobi160 = cold(SmokePressureSolver.JACOBI, 160)
        val mg = (1..4).associateWith { cold(SmokePressureSolver.MULTIGRID, it) }
        val all = listOf(warm, jacobi40, jacobi160) + mg.values
        all.forEach { println(" -- $it") }
        println(" -- last pressure GPU time ${smoke.pressureMilliseconds?.let { "%.2f ms".format(it) } ?: "not sampled"} (not asserted)")

        expect("every divergence is finite", all.all { listOf(it.rmsBefore, it.rmsAfter, it.maxBefore, it.maxAfter).all(Float::isFinite) })
        expect("the field going in is divergent (rms > 1e-2)", all.all { it.rmsBefore > 1e-2f })
        expect("the GPU divergence pass agrees with the CPU's to 1e-5", all.all { it.divergencePassError < 1e-5f })
        expect("warm-started Jacobi 40 still cuts the divergence at least 5x", warm.reduction > 5f)
        expect("160 Jacobi sweeps leave less than 40", jacobi160.rmsAfter < jacobi40.rmsAfter)
        for (n in 1..3) {
            expect("V-cycle ${n + 1} leaves at most a third of what $n left", mg.getValue(n + 1).rmsAfter * 3f < mg.getValue(n).rmsAfter)
        }
        expect("2 V-cycles leave at most a quarter of what 40 Jacobi sweeps leave", mg.getValue(2).rmsAfter * 4f < jacobi40.rmsAfter)
        expect("4 V-cycles leave at most a twentieth of what 160 Jacobi sweeps leave", mg.getValue(4).rmsAfter * 20f < jacobi160.rmsAfter)
        expect("4 V-cycles cut the divergence at least 1000x", mg.getValue(4).reduction > 1000f)
    }

    // ── plumbing ─────────────────────────────────────────────────────────────

    private fun measure(smoke: ShaderSmokeSystem, renderer: Renderer, window: Window): SmokeDivergenceReport {
        val report = smoke.measureDivergence()
        repeat(120) {
            if (report.isDone) return report.join()
            pump(renderer, window, 1)
        }
        error("the divergence readback did not complete in 120 frames")
    }

    private fun pump(renderer: Renderer, window: Window, frames: Int) {
        repeat(frames) {
            window.pollEvents()
            renderer.render()
        }
    }

    private fun expect(what: String, ok: Boolean) {
        println("${if (ok) "ok  " else "FAIL"} $what")
        if (!ok) failures++
    }
}
