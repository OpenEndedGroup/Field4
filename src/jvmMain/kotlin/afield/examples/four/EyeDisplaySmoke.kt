package afield.examples.four

import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.device.DirectDisplay
import afield.graphics.vulkan.device.GpuChoice
import afield.graphics.vulkan.device.Instance
import afield.graphics.vulkan.device.PhysicalDevice
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import org.lwjgl.vulkan.EXTDisplayControl
import org.lwjgl.vulkan.NVPresentBarrier
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.eye-display.smoke
requiresDisplay: true
runner: jvm-main
entrypoint: afield.examples.four.EyeDisplaySmoke
tags: [smoke, four, gpu, multigpu, display]
timeoutSec: 180
expect:
  exitCode: 0
  stdoutContains:
    - "eye display smoke "
*/
/**
 * What the one-card-per-eye rig offers for presenting, and, when asked, whether two eyes on two
 * cards' own displays flip together.
 *
 * Always: for every Vulkan device, whether it offers `VK_NV_present_barrier` and
 * `VK_EXT_display_control`, and every display wired to it with its modes. That is the list to pick
 * an eye's display from, and on a machine without `VK_KHR_display` (macOS) it is empty and the smoke
 * passes having said so.
 *
 * With arguments `<gpu>:<display> <gpu>:<display>` (as `AFIELD_EYE_DISPLAYS` too, for the runner),
 * for example `0:0 1:0`, it opens one renderer per eye on that GPU and display, with the present
 * barrier on, draws 600 frames taking turns, and reads both displays' vblank counters each frame.
 * Two eyes that flip together keep the difference between their counters within one vblank for the
 * whole run; the smoke prints that spread, each swapchain's present-barrier state, and fails if a
 * renderer could not be made or a frame could not be drawn.
 */
object EyeDisplaySmoke {
    private const val FRAMES = 600

    @JvmStatic
    fun main(args: Array<String>) {
        Options.enableVR = false
        val eyes = (args.toList().ifEmpty { System.getenv("AFIELD_EYE_DISPLAYS")?.split(Regex("[ ,]+"))?.filter { it.isNotBlank() } ?: emptyList() })
            .map { spec ->
                val (gpu, display) = spec.split(":", limit = 2).let { it[0] to it.getOrElse(1) { "0" } }
                gpu.toInt() to display
            }

        // The report: needs a window first, because GLFW loads the Vulkan loader.
        val probeWindow = Window("eye display probe")
        val instance = Instance(false, directDisplays = true)
        val devices = PhysicalDevice.enumerate(instance)
        for (d in devices) {
            println("device ${d.describe()}")
            println("  VK_NV_present_barrier ${if (d.hasDeviceExtension(NVPresentBarrier.VK_NV_PRESENT_BARRIER_EXTENSION_NAME)) "yes" else "no"}, " +
                "VK_EXT_display_control ${if (d.hasDeviceExtension(EXTDisplayControl.VK_EXT_DISPLAY_CONTROL_EXTENSION_NAME)) "yes" else "no"}")
            val displays = DirectDisplay.list(d)
            if (displays.isEmpty()) println("  displays: none reported")
            displays.forEach { println("  display $it") }
        }
        devices.forEach { it.cleanup() }
        instance.cleanup()
        probeWindow.cleanup()

        if (eyes.isEmpty()) {
            println("eye display smoke PASSED (report only; pass <gpu>:<display> <gpu>:<display> to open two eyes)")
            exitProcess(0)
        }

        Options.presentBarrier = true
        val opened = mutableListOf<Pair<Window, Renderer>>()
        try {
            for ((gpu, display) in eyes) {
                val w = Window("eye on GPU $gpu display $display", directDisplay = DirectDisplay(display))
                opened += w to Renderer(w, gpu = GpuChoice.Index(gpu))
            }
        } catch (t: Throwable) {
            println("could not open an eye: ${t.message}")
            opened.forEach { (w, r) -> runCatching { r.cleanup() }; runCatching { w.cleanup() } }
            println("eye display smoke FAILED")
            exitProcess(1)
        }
        opened.forEachIndexed { i, (_, r) ->
            println("eye $i: ${r.physicalDevice.describe()}, ${r.swapChain.swapChainExtent.width()}x${r.swapChain.swapChainExtent.height()}, " +
                "present barrier ${r.swapChain.presentBarrierEnabled}, vblank counter ${r.swapChain.vblankCounterEnabled}")
        }

        var drawn = 0
        val offsets = mutableListOf<Long>()
        val t0 = System.nanoTime()
        runCatching {
            repeat(FRAMES) {
                opened.forEach { (w, r) -> w.pollEvents(); r.render() }
                val counts = opened.map { it.second.swapChain.vblankCount() }
                if (counts.size >= 2 && counts.all { it != null }) offsets += counts[0]!! - counts[1]!!
                drawn++
            }
        }.onFailure { println("rendering stopped after $drawn frames: $it") }
        val seconds = (System.nanoTime() - t0) / 1e9
        println("$drawn frames per eye in %.1f s (%.1f per second)".format(seconds, drawn / seconds))
        if (offsets.isNotEmpty()) {
            val spread = offsets.max() - offsets.min()
            println("vblank offset between eyes: min ${offsets.min()}, max ${offsets.max()}, spread $spread " +
                if (spread <= 1) "(flipping together)" else "(drifting: not frame locked, or not in one barrier)")
        } else println("vblank counters unavailable, so whether the eyes flip together was not measured")

        opened.reversed().forEach { (w, r) -> runCatching { r.cleanup() }; runCatching { w.cleanup() } }
        val ok = drawn == FRAMES
        println(if (ok) "eye display smoke PASSED" else "eye display smoke FAILED")
        exitProcess(if (ok) 0 else 1)
    }
}
