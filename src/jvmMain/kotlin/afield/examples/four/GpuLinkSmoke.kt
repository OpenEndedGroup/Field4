package afield.examples.four

import afield.cuda.CudaDriver
import afield.cuda.GpuLink
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.Target
import afield.graphics.vulkan.buffers.VulkanBuffer
import afield.graphics.vulkan.device.GpuChoice
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil
import org.lwjgl.vulkan.VK13.*
import org.lwjgl.vulkan.VkBufferCopy
import org.lwjgl.vulkan.VkMemoryBarrier
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.gpu-link.smoke
requiresDisplay: true
runner: jvm-main
entrypoint: afield.examples.four.GpuLinkSmoke
tags: [smoke, four, gpu, multigpu, cuda]
timeoutSec: 240
expect:
  exitCode: 0
  stdoutContains:
    - "gpu link smoke "
*/
/**
 * That a [GpuLink] mirror really carries each frame of renderer A to renderer B, in order, and how
 * fast: the rig test for one card per eye.
 *
 * Every frame, renderer A fills the whole of a mirror's buffer [a][GpuLink.Mirror.a] with a value
 * unique to that frame. Every frame, renderer B copies three 4 KiB slices of [b][GpuLink.Mirror.b]
 * (start, middle, end) into memory the CPU can read, and once that frame has finished the CPU checks
 * every word against the value of the A frame that B's frame was promised ([GpuLink.frameSeenByB]).
 * A stale copy, a torn copy (part old, part new), or a copy that landed after B drew from it all show
 * up as a wrong word. The smoke then prints the copy path (`peer` is one DMA between the cards,
 * `staged` is through host memory, `same-device` is one GPU), the trip's time and bandwidth, and the
 * snapshot's time, which is all A's next frame waits for.
 *
 * Without CUDA (macOS, no NVIDIA driver) it prints `gpu link smoke SKIPPED` with the reason and
 * exits 0. With one NVIDIA GPU both renderers open it, which still exercises every semaphore.
 * Arguments: the mirror size in MiB (256 by default), the lag (1 by default), and
 * the submission order (`receiver-first` by default, or `sender-first`). The receiver-first
 * order exercises the finished-eye return path in a stereo rig.
 */
object GpuLinkSmoke {
    private const val TICKS = 240
    private const val SLICE = 4096L
    private const val MAGIC = 0x5EED0000

    @JvmStatic
    fun main(args: Array<String>) {
        Options.enableVR = false
        CudaDriver.loaded.onFailure {
            println("gpu link smoke SKIPPED: no CUDA here (${it.message})")
            exitProcess(0)
        }
        val mib = args.firstOrNull()?.toLongOrNull() ?: 256L
        val lag = args.getOrNull(1)?.toIntOrNull() ?: 1
        val order = args.getOrNull(2) ?: "receiver-first"
        val submitReceiverFirst = when (order) {
            "receiver-first" -> true
            "sender-first" -> false
            else -> error("Unknown submission order $order")
        }
        val size = mib * 1024 * 1024

        val windowA = Window("GPU link A")
        val a = Renderer(windowA)
        val windowB = Window("GPU link B")
        val b = GpuLink.partnerCandidates(a).firstNotNullOfOrNull { i ->
            runCatching { Renderer(windowB, gpu = GpuChoice.Index(i)) }.getOrNull()
        } ?: run { println("gpu link smoke FAILED: no second renderer"); exitProcess(1) }
        println("A on ${a.physicalDevice.describe()}")
        println("B on ${b.physicalDevice.describe()}")

        val link = runCatching { GpuLink.between(a, b, lag) }.getOrElse {
            println("gpu link smoke SKIPPED: ${it.message}")
            exitProcess(0)
        }
        val mirror = link.mirror("probe", size)

        // A: fill the whole buffer with this frame's value. The link's own target, registered first,
        // has already counted this frame.
        a.renderList.preTargets["probe:fill"] = Target { command, _ ->
            vkCmdFillBuffer(command.vkCommandBuffer, mirror.a.buffer, 0, VK_WHOLE_SIZE, MAGIC xor link.framesA.toInt())
        }

        // B: copy three slices of its mirror into a readable slot, and check the slot when the frame is done.
        val slots = List(8) {
            VulkanBuffer(b, 3 * SLICE, VK_BUFFER_USAGE_TRANSFER_DST_BIT,
                VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT or VK_MEMORY_PROPERTY_HOST_COHERENT_BIT)
        }
        var verified = 0
        var mismatched = 0
        var firstMismatch: String? = null
        var bFrame = 0
        b.renderList.preTargets["probe:readback"] = Target { command, _ ->
            val slot = slots[bFrame++ % slots.size]
            val promised = link.frameSeenByB
            if (promised == 0L) return@Target
            MemoryStack.stackPush().use { s ->
                val regions = VkBufferCopy.calloc(3, s)
                listOf(0L, (size / 2) / 4 * 4, size - SLICE).forEachIndexed { i, src ->
                    regions[i].srcOffset(src).dstOffset(i * SLICE).size(SLICE)
                }
                vkCmdCopyBuffer(command.vkCommandBuffer, mirror.b.buffer, slot.buffer, regions)
                val toHost = VkMemoryBarrier.calloc(1, s).`sType$Default`()
                    .srcAccessMask(VK_ACCESS_TRANSFER_WRITE_BIT).dstAccessMask(VK_ACCESS_HOST_READ_BIT)
                vkCmdPipelineBarrier(command.vkCommandBuffer, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_HOST_BIT, 0, toHost, null, null)
            }
            val expected = MAGIC xor promised.toInt()
            b.whenCurrentGraphicsFrameComplete {
                val words = MemoryUtil.memIntBuffer(slot.map(), (3 * SLICE / 4).toInt())
                var bad = 0
                for (i in 0 until words.capacity()) if (words[i] != expected) bad++
                if (bad == 0) verified++ else {
                    mismatched++
                    if (firstMismatch == null) firstMismatch = "B frame promised A's frame $promised saw ${"%08x".format(words[0])}.. " +
                        "where ${"%08x".format(expected)} was expected ($bad of ${words.capacity()} words wrong)"
                }
            }
        }

        var drawn = 0
        val t0 = System.nanoTime()
        runCatching {
            repeat(TICKS) {
                windowA.pollEvents()
                windowB.pollEvents()
                if (submitReceiverFirst) {
                    b.render()
                    a.render()
                } else {
                    a.render()
                    b.render()
                }
                drawn++
            }
        }.onFailure { println("rendering stopped after $drawn frame pairs: $it") }
        val seconds = (System.nanoTime() - t0) / 1e9
        a.graphQueue.waitIdle(); b.graphQueue.waitIdle()

        val stats = link.stats
        println("path ${link.path}, $order, lag $lag; ${stats.copies} copies of ${mib} MiB; trip %.2f ms mean, %.2f ms last, %.1f GB/s; %d frame pairs in %.1f s (%.1f per second)"
            .format(stats.meanCopyMs, stats.lastCopyMs, stats.gigabytesPerSecond, drawn, seconds, drawn / seconds))
        println("A waits for its snapshot: %.2f ms mean, %.2f ms last (the trip overlaps A's next frame)"
            .format(stats.meanSnapshotMs, stats.lastSnapshotMs))
        println("B frames checked: $verified correct, $mismatched wrong" + (firstMismatch?.let { "; first: $it" } ?: ""))

        val ok = drawn == TICKS && mismatched == 0 && verified >= TICKS - 20
        runCatching { b.renderList.preTargets.remove("probe:readback"); a.renderList.preTargets.remove("probe:fill") }
        slots.forEach { runCatching { it.cleanup() } }
        runCatching { b.cleanup() }; runCatching { a.cleanup() }
        windowB.cleanup(); windowA.cleanup()
        println(if (ok) "gpu link smoke PASSED" else "gpu link smoke FAILED")
        exitProcess(if (ok) 0 else 1)
    }
}
