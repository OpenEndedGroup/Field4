package afield.graphics.vulkan

import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import org.lwjgl.glfw.GLFW
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.vsync-pacing.gpu
requiresDisplay: true
runner: jvm-main
entrypoint: afield.graphics.vulkan.VsyncPacingProbe
tags: [smoke, four, gpu, probe, present, vsync]
timeoutSec: 300
expect:
  exitCode: 0
  stdoutContains:
    - "vsync pacing PASSED"
*/
/**
 * An empty scene's frame rate with [Options.vsync] on, against the primary monitor's refresh rate.
 *
 * With vsync on the renderer should complete one frame per refresh. It once completed one per
 * three (20 fps at 60 Hz on Linux/NVIDIA under Xwayland) whatever the GPU load, which is the bug
 * this guards. The probe times [FRAMES] frames after a warm-up, prints the rate and the renderer's
 * own CPU wait spans (`wait_*`, `acquire`, `present`) so a regression says where the time went,
 * and fails below [MIN_FRACTION] of the refresh rate. Pass `--no-vsync` to time the uncapped loop
 * for comparison; that run only reports.
 */
object VsyncPacingProbe {
    private const val WARMUP = 60
    private const val FRAMES = 300

    /** A third of the refresh rate is the bug; three quarters leaves room for a loaded desktop. */
    private const val MIN_FRACTION = 0.75

    @JvmStatic
    fun main(args: Array<String>) {
        val vsync = "--no-vsync" !in args
        Options.enableVR = false
        Options.vsync = vsync
        val window = Window("Vsync Pacing Probe")
        val renderer = Renderer(window)
        var failed = false
        try {
            val refresh = GLFW.glfwGetVideoMode(GLFW.glfwGetPrimaryMonitor())?.refreshRate() ?: 0
            repeat(WARMUP) { window.pollEvents(); renderer.render() }
            CPUSpan.resetSamples()
            val submitted0 = renderer.submittedSceneFrames
            val t0 = System.nanoTime()
            repeat(FRAMES) { window.pollEvents(); renderer.render() }
            val seconds = (System.nanoTime() - t0) / 1e9
            // Count frames the renderer submitted, not render() calls: a call whose acquire times
            // out returns without a frame, and that is exactly how a pacing bug hides.
            val frames = renderer.submittedSceneFrames - submitted0
            val fps = frames / seconds
            println("vsync pacing: vsync=$vsync window=${window.width}x${window.height} refresh=${refresh}Hz " +
                "calls=$FRAMES frames=$frames fps=${"%.1f".format(fps)} calls/s=${"%.1f".format(FRAMES / seconds)}")
            CPUSpan.snapshot()
                .filter { s -> listOf("wait_", "acquire", "present", "submit").any { s.label.startsWith(it) } }
                .forEach { println("  %-32s avg %7.3f ms  p50 %7.3f  p90 %7.3f".format(it.label, it.avgMs, it.p50Ms, it.p90Ms)) }
            if (vsync && refresh > 0 && fps < MIN_FRACTION * refresh) {
                println("vsync pacing: ${"%.1f".format(fps)} fps is below ${MIN_FRACTION} x ${refresh} Hz")
                failed = true
            }
        } catch (t: Throwable) {
            t.printStackTrace()
            failed = true
        } finally {
            renderer.cleanup()
            window.cleanup()
        }
        if (failed) {
            println("vsync pacing FAILED")
            exitProcess(1)
        }
        println("vsync pacing PASSED")
        exitProcess(0)
    }
}
