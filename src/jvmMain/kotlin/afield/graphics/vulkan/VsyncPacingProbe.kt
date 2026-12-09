package afield.graphics.vulkan

import afield.math.statistics.median
import afield.math.statistics.QuantileMethod
import afield.graphics.vulkan.util.GpuProbe
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import org.lwjgl.glfw.GLFW
import org.lwjgl.system.MemoryStack
import kotlin.math.roundToInt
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
 * Frame pacing of the desktop renderer, against the primary monitor's refresh rate.
 *
 * With no arguments it is the regression check: an empty scene with [Options.vsync] on must
 * complete one frame per refresh, and the probe fails below [MIN_FRACTION] of the refresh rate. It
 * counts `Renderer.submittedSceneFrames`, not `render()` calls, because a call whose acquire timed
 * out returns without a frame. That is how a 16 ms acquire timeout dropped about one frame in
 * seventeen at 60 Hz. `--no-vsync` reports the uncapped rate instead.
 *
 * `--sweep` measures pacing under load. Each frame is given a known cost: GPU work from a
 * compute shader that spins a calibrated number of iterations, or CPU work from a busy-wait before
 * `render()`, at [LOADS] milliseconds. For each, it times frames with vsync off (the cost actually
 * achieved) and on, and prints each frame interval in refresh periods. A frame that misses 16.7 ms
 * should take two periods (33 ms) under FIFO. Three or more periods, or intervals that alternate
 * between counts (judder), would be a pacing bug. `AFIELD_PRESENT_MODE` picks the vsync-on mode.
 *
 * Both modes print the window geometry GLFW reports (video mode, work area, content scale, window
 * and framebuffer size), which is how a default window larger than its monitor shows up.
 */
object VsyncPacingProbe {
    private const val WARMUP = 60
    private const val FRAMES = 300
    private const val SWEEP_FRAMES = 90

    /** A third of the refresh rate is what a sleeping display gives; three quarters leaves room for a loaded desktop. */
    private const val MIN_FRACTION = 0.75

    /** Per-frame costs the sweep imposes, in milliseconds. */
    private val LOADS = listOf(10.0, 18.0, 25.0, 40.0)

    private val SPIN_GLSL = """#version 450
#extension GL_EXT_buffer_reference : require
layout(std430, buffer_reference) buffer SpinOut { float v[]; };
layout(local_size_x = 64) in;
layout(push_constant) uniform Push {
    SpinOut result;
    uint iters;
};
void main() {
    uint i = gl_GlobalInvocationID.x;
    float a = float(i) * 1e-6;
    for (uint k = 0u; k < iters; k++) a = fract(a * 1.000173 + 0.3183);
    result.v[i] = a;
}
"""

    @JvmStatic
    fun main(args: Array<String>) {
        val sweep = "--sweep" in args
        val vsync = "--no-vsync" !in args
        Options.enableVR = false
        Options.vsync = vsync
        val window = Window("Vsync Pacing Probe")
        val renderer = Renderer(window)
        var failed = false
        try {
            printGeometry(window)
            val refresh = GLFW.glfwGetVideoMode(GLFW.glfwGetPrimaryMonitor())?.refreshRate() ?: 0
            if (sweep) sweep(window, renderer, if (refresh > 0) refresh else 60)
            else failed = !emptyScene(window, renderer, vsync, refresh)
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

    private fun emptyScene(window: Window, renderer: Renderer, vsync: Boolean, refresh: Int): Boolean {
        repeat(WARMUP) { window.pollEvents(); renderer.render() }
        CPUSpan.resetSamples()
        val submitted0 = renderer.submittedSceneFrames
        val t0 = System.nanoTime()
        repeat(FRAMES) { window.pollEvents(); renderer.render() }
        val seconds = (System.nanoTime() - t0) / 1e9
        val frames = renderer.submittedSceneFrames - submitted0
        val fps = frames / seconds
        println("vsync pacing: vsync=$vsync window=${window.width}x${window.height} refresh=${refresh}Hz " +
            "calls=$FRAMES frames=$frames fps=${"%.1f".format(fps)} calls/s=${"%.1f".format(FRAMES / seconds)}")
        printSpans()
        if (vsync && refresh > 0 && fps < MIN_FRACTION * refresh) {
            println("vsync pacing: ${"%.1f".format(fps)} fps is below $MIN_FRACTION x $refresh Hz")
            return false
        }
        return true
    }

    private fun printSpans() {
        CPUSpan.snapshot()
            .filter { s -> listOf("wait_", "acquire", "present", "submit").any { s.label.startsWith(it) } }
            .forEach { println("  %-32s avg %7.3f ms  p50 %7.3f  p90 %7.3f".format(it.label, it.avgMs, it.p50Ms, it.p90Ms)) }
    }

    private fun printGeometry(window: Window) {
        MemoryStack.stackPush().use { s ->
            val monitor = GLFW.glfwGetPrimaryMonitor()
            val mode = GLFW.glfwGetVideoMode(monitor)
            val x = s.mallocInt(1); val y = s.mallocInt(1); val w = s.mallocInt(1); val h = s.mallocInt(1)
            GLFW.glfwGetMonitorWorkarea(monitor, x, y, w, h)
            val sx = s.mallocFloat(1); val sy = s.mallocFloat(1)
            GLFW.glfwGetMonitorContentScale(monitor, sx, sy)
            val ww = s.mallocInt(1); val wh = s.mallocInt(1)
            GLFW.glfwGetWindowSize(window.windowHandle, ww, wh)
            val fw = s.mallocInt(1); val fh = s.mallocInt(1)
            GLFW.glfwGetFramebufferSize(window.windowHandle, fw, fh)
            println("vsync pacing geometry: platform=${GLFW.glfwGetPlatform()} videoMode=${mode?.width()}x${mode?.height()}@${mode?.refreshRate()} " +
                "workarea=${x[0]},${y[0]} ${w[0]}x${h[0]} contentScale=${sx[0]}x${sy[0]} window=${ww[0]}x${wh[0]} framebuffer=${fw[0]}x${fh[0]}")
        }
    }

    /** Switch present mode by rebuilding the swapchain, which reads [Options.vsync] when it is made. */
    private fun setVsync(window: Window, renderer: Renderer, on: Boolean) {
        Options.vsync = on
        window.isResized = true
        repeat(20) { window.pollEvents(); renderer.render() }
    }

    /** Frame intervals in ms over [n] submitted frames, with [cpuMs] of busy-wait before each render. */
    private fun intervals(window: Window, renderer: Renderer, n: Int, cpuMs: Double): DoubleArray {
        repeat(10) { busy(cpuMs); window.pollEvents(); renderer.render() }
        val out = DoubleArray(n)
        var last = System.nanoTime()
        var i = 0
        var calls = 0
        while (i < n && calls < n * 4) {
            busy(cpuMs)
            window.pollEvents()
            val before = renderer.submittedSceneFrames
            renderer.render()
            calls++
            if (renderer.submittedSceneFrames > before) {
                val now = System.nanoTime()
                out[i++] = (now - last) / 1e6
                last = now
            }
        }
        return out.copyOf(i)
    }

    private fun busy(ms: Double) {
        if (ms <= 0) return
        val end = System.nanoTime() + (ms * 1e6).toLong()
        while (System.nanoTime() < end) Thread.onSpinWait()
    }

    private fun median(a: DoubleArray) = if (a.isEmpty()) 0.0 else a.median(QuantileMethod.HIGHER)

    private fun report(label: String, ms: DoubleArray, periodMs: Double) {
        val q = ms.map { (it / periodMs).roundToInt().coerceAtLeast(0) }
        val hist = q.groupingBy { it }.eachCount().toSortedMap()
        val switches = q.zipWithNext().count { (a, b) -> a != b }
        val sorted = ms.sorted()
        fun pct(p: Double) = if (sorted.isEmpty()) 0.0 else sorted[((sorted.size - 1) * p).toInt()]
        println("  %-34s n=%3d  p10 %6.2f  p50 %6.2f  p90 %6.2f  max %6.2f ms  periods %s  judder %d/%d".format(
            label, ms.size, pct(0.1), pct(0.5), pct(0.9), sorted.lastOrNull() ?: 0.0,
            hist.entries.joinToString(" ") { "${it.key}x${it.value}" }, switches, (q.size - 1).coerceAtLeast(0)))
    }

    private fun sweep(window: Window, renderer: Renderer, refresh: Int) {
        val periodMs = 1000.0 / refresh
        val vsyncMode = Options.presentModeOverride ?: "default"
        Options.presentModeOverride = null
        GpuProbe(renderer, "vsync-pacing-spin").use { probe ->
            val out = probe.fixture("spin", 64 * 256)
            var iters = 0
            probe.stage("spin", SPIN_GLSL).dispatch(groups = 256) {
                bind("result") { out }
                bind("iters") { iters }
            }

            // Calibrate iterations per GPU millisecond with vsync off, from two loaded points.
            setVsync(window, renderer, false)
            val base = median(intervals(window, renderer, 60, 0.0))
            var probeIters = 1 shl 14
            iters = probeIters
            var t = median(intervals(window, renderer, 30, 0.0))
            while (t - base < 8.0 && probeIters < (1 shl 30)) {
                probeIters *= 2; iters = probeIters
                t = median(intervals(window, renderer, 30, 0.0))
            }
            val itersPerMs = probeIters / (t - base).coerceAtLeast(0.01)
            println("vsync pacing sweep: refresh=${refresh}Hz period=${"%.2f".format(periodMs)} ms empty frame=${"%.2f".format(base)} ms " +
                "spin=${"%.0f".format(itersPerMs)} iterations per GPU ms; vsync-on present mode $vsyncMode")

            for (kind in listOf("gpu", "cpu")) for (load in LOADS) {
                iters = if (kind == "gpu") ((load - base).coerceAtLeast(0.0) * itersPerMs).toInt() else 0
                val cpuMs = if (kind == "cpu") load else 0.0
                setVsync(window, renderer, false)
                Options.presentModeOverride = null
                val off = intervals(window, renderer, SWEEP_FRAMES, cpuMs)
                Options.presentModeOverride = vsyncMode.takeIf { it != "default" }
                CPUSpan.resetSamples()
                setVsync(window, renderer, true)
                val onStart = System.nanoTime()
                val on = intervals(window, renderer, SWEEP_FRAMES, cpuMs)
                // For matching against FramePresentationLog's scanout timestamps (CLOCK_MONOTONIC).
                println("vsync pacing segment: $kind ${load.toInt()} on $onStart ${System.nanoTime()}")
                Options.presentModeOverride = null
                println("$kind ${load.toInt()} ms:")
                report("vsync off", off, periodMs)
                report("vsync on ($vsyncMode)", on, periodMs)
                printSpans()
            }
            iters = 0
        }
    }
}
