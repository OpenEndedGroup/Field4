@file:afield.runtime.completion.CompletionCategory("Graphics")
/**
 * Buffers that one renderer writes and another renderer, on another GPU, reads the same frame: the
 * particle state of a one-card-per-eye rig, simulated on card A and drawn by both.
 *
 * ```kotlin
 * val link = GpuLink.between(left, right)       // two renderers, usually on two cards
 * val positions = link.mirror("positions", N * 16L)
 * stepModule.outData = { positions.a }           // card A's compute writes here
 * eyeA.inData = { positions.a }                  // card A's eye reads it in place
 * eyeB.inData = { positions.b }                  // card B's eye reads the copy
 * ```
 *
 * [GpuLink.Mirror.a] and [GpuLink.Mirror.b] are ordinary [VulkanBuffer]s, one on each renderer's
 * device. At the end of every frame of renderer A, each mirror's whole buffer is copied from A to B,
 * and renderer B's next frame waits for that copy before it starts. CUDA does the copy
 * (`cuMemcpyPeerAsync`), because Vulkan cannot: memory and semaphores exported from one Vulkan device
 * can only be imported by a device with the same UUID, and two cards without NVLink form no device
 * group. With peer access between the cards it is a single DMA over PCIe; without, the driver stages
 * it through host memory. [GpuLink.path] says which, and [GpuLink.stats] how long each copy takes.
 *
 * Neither CPU waits. Four timeline semaphores order the GPUs, each with one signaller: A's frame
 * signals that it has written, A's CUDA stream copies once it has and signals that it has copied, B's
 * frame waits for that copy and signals that it has finished reading, and the next copy waits for
 * that, so a copy never overwrites what B is drawing from, and A's next frame never overwrites what a
 * copy is still reading. The cost of that last rule is that a copy sits between two of A's frames:
 * at 25 GB/s a 160 MB mirror adds about 6 ms to A's frame.
 *
 * The two renderers must take turns, one frame of A then one of B, as a loop that calls
 * `a.render(); b.render()` does. Linux with NVIDIA GPUs only, through [CudaVulkan]; elsewhere
 * [GpuLink.between] throws with the reason. The rig test is `afield.examples.four.GpuLinkSmoke`.
 */

package afield.cuda

import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.Target
import afield.graphics.vulkan.buffers.VulkanBuffer
import afield.graphics.vulkan.device.CommandBuffer
import afield.graphics.vulkan.device.ExportedTimelineSemaphore
import java.util.concurrent.ConcurrentHashMap

/** A copy path from renderer [a] to renderer [b]. Get it with [between]. */
class GpuLink private constructor(val a: Renderer, val b: Renderer) : AutoCloseable {
    private val cudaA = CudaVulkan.forRenderer(a)
    private val cudaB = CudaVulkan.forRenderer(b)

    /**
     * How the bytes travel: `peer` (one DMA between the cards), `staged` (the driver copies through
     * host memory, because these two cards cannot reach each other over this board's PCIe), or
     * `same-device` (both renderers are on one GPU, as on a one-GPU machine rehearsing this).
     */
    val path: String

    private val streamA = cudaA.context.stream()
    private val streamB = cudaB.context.stream()

    // One signaller each, so every timeline's values are submitted in increasing order.
    private val aWritten = ExportedTimelineSemaphore(a)   // signalled by A's frames
    private val aCopied = ExportedTimelineSemaphore(a)    // signalled by the copy, waited by A's frames
    private val bCopied = ExportedTimelineSemaphore(b)    // signalled after the copy, waited by B's frames
    private val bRead = ExportedTimelineSemaphore(b)      // signalled by B's frames
    private val cudaAWritten = cudaA.context.importSemaphore(aWritten.exportFd())
    private val cudaACopied = cudaA.context.importSemaphore(aCopied.exportFd())
    private val cudaBCopied = cudaB.context.importSemaphore(bCopied.exportFd())
    private val cudaBRead = cudaB.context.importSemaphore(bRead.exportFd())
    private val copiedOnA = cudaA.context.event(timing = false)
    private val readOnB = cudaB.context.event(timing = false)
    private val timers = List(4) { cudaA.context.event() to cudaA.context.event() }
    private val pendingTimers = ArrayDeque<Pair<Int, Long>>()

    private val lock = Any()
    private val mirrors = ConcurrentHashMap<String, Mirror>()
    @Volatile private var closed = false

    /** A's frames so far, the value A's latest frame signals on its "written" timeline. */
    var framesA = 0L; private set
    /** B's frames so far. */
    var framesB = 0L; private set
    /**
     * Copies enqueued so far. B's frame recorded after A's frame *k* waits for copy *k*, so this is
     * also the number of the A frame whose contents B's next frame will see.
     */
    var copies = 0L; private set

    /** Copy timings, measured on A's stream by CUDA events. */
    data class Stats(val copies: Long, val bytesPerCopy: Long, val lastCopyMs: Double, val meanCopyMs: Double) {
        /** Mean throughput in GB/s (10^9 bytes per second). */
        val gigabytesPerSecond: Double get() = if (meanCopyMs > 0) bytesPerCopy / (meanCopyMs * 1e6) else 0.0
    }
    private var timedCopies = 0L
    private var timedMsTotal = 0.0
    private var lastMs = 0.0

    /** The copy timings measured so far. Timings arrive a frame or two after their copies. */
    val stats: Stats get() = synchronized(lock) {
        Stats(copies, mirrors.values.sumOf { it.bytes }, lastMs, if (timedCopies > 0) timedMsTotal / timedCopies else 0.0)
    }

    init {
        val devA = cudaA.device
        val devB = cudaB.device
        path = when {
            devA.ordinal == devB.ordinal -> "same-device"
            devA.canAccessPeer(devB) && devB.canAccessPeer(devA) -> {
                cudaA.context.enablePeerAccess(cudaB.context)
                cudaB.context.enablePeerAccess(cudaA.context)
                "peer"
            }
            else -> "staged"
        }
        a.renderList.preTargets[SEND] = Send()
        b.renderList.preTargets[RECEIVE] = Receive()
        println("GpuLink: ${devA.name} (GPU-${devA.uuidString}) -> ${devB.name} (GPU-${devB.uuidString}), path $path")
    }

    /**
     * A buffer pair of [bytes], [Mirror.a] on renderer A and [Mirror.b] on renderer B, kept equal
     * once per frame of A. The same [name] returns the same pair until [bytes] changes. Both are
     * device-local storage buffers with device addresses, usable as vertex buffers and as copy
     * sources and destinations.
     */
    fun mirror(name: String, bytes: Long): Mirror {
        check(!closed) { "This GpuLink is closed" }
        mirrors[name]?.let { if (it.bytes == bytes) return it }
        synchronized(lock) {
            val sharedA = cudaA.sharedBuffer("gpulink:$name", bytes)
            val sharedB = cudaB.sharedBuffer("gpulink:$name", bytes)
            return Mirror(name, bytes, sharedA, sharedB).also { mirrors[name] = it }
        }
    }

    /** One mirrored buffer: [a] on renderer A's GPU, [b] its copy on renderer B's. */
    class Mirror internal constructor(val name: String, val bytes: Long,
                                      internal val sharedA: CudaVulkan.SharedBuffer, internal val sharedB: CudaVulkan.SharedBuffer) {
        /** The buffer renderer A writes and reads. */
        val a: VulkanBuffer get() = sharedA.buffer
        /** The copy renderer B reads. Writes to it are overwritten by the next copy. */
        val b: VulkanBuffer get() = sharedB.buffer
    }

    /** Recorded into each of A's frames: order the frame against the copies, then enqueue the next copy. */
    private inner class Send : Target {
        override fun render(command: CommandBuffer, index: Int) {
            if (closed) return
            synchronized(lock) {
                // Do not overwrite A's buffers until the last copy has read them; say when this frame is done.
                a.externalGraphicsSync(command, aCopied.handle, copies, wait = true)
                framesA++
                a.externalGraphicsSync(command, aWritten.handle, framesA, wait = false)
                if (mirrors.isEmpty()) return

                // B must have finished drawing from the last copy before this one lands on it.
                cudaBRead.wait(streamB, framesB)
                readOnB.record(streamB)

                cudaAWritten.wait(streamA, framesA)
                streamA.waitFor(readOnB)
                val slot = (copies % timers.size).toInt()
                timers[slot].first.record(streamA)
                for (m in mirrors.values) {
                    streamA.copyPeer(m.sharedB.pointer, cudaB.context, m.sharedA.pointer, cudaA.context, m.bytes)
                }
                timers[slot].second.record(streamA)
                copies++
                cudaACopied.signal(streamA, copies)
                copiedOnA.record(streamA)

                streamB.waitFor(copiedOnA)
                cudaBCopied.signal(streamB, copies)

                pendingTimers.addLast(slot to copies)
                collectTimings()
            }
        }
    }

    /** Recorded into each of B's frames: wait for the latest copy, and say when the frame is done with it. */
    private inner class Receive : Target {
        override fun render(command: CommandBuffer, index: Int) {
            if (closed) return
            synchronized(lock) {
                b.externalGraphicsSync(command, bCopied.handle, copies, wait = true)
                framesB++
                b.externalGraphicsSync(command, bRead.handle, framesB, wait = false)
            }
        }
    }

    // Read every finished timing, oldest first. A slot is reused after timers.size copies, so a
    // timing still pending then is dropped rather than read from a re-recorded event.
    private fun collectTimings() {
        while (pendingTimers.isNotEmpty()) {
            val (slot, copy) = pendingTimers.first()
            if (copies - copy >= timers.size) { pendingTimers.removeFirst(); continue }
            val (start, end) = timers[slot]
            if (!end.isComplete()) break
            pendingTimers.removeFirst()
            lastMs = end.elapsedMs(start).toDouble()
            timedMsTotal += lastMs
            timedCopies++
        }
    }

    override fun close() {
        if (closed) return
        closed = true
        a.renderList.preTargets.remove(SEND)
        b.renderList.preTargets.remove(RECEIVE)
        runCatching { streamA.synchronize() }
        runCatching { streamB.synchronize() }
        // The mirrors' buffers belong to the two CudaVulkan sessions, which close with their renderers.
        timers.forEach { (s, e) -> runCatching { s.close() }; runCatching { e.close() } }
        runCatching { copiedOnA.close() }; runCatching { readOnB.close() }
        listOf(cudaAWritten, cudaACopied, cudaBCopied, cudaBRead).forEach { runCatching { it.close() } }
        runCatching { streamA.close() }; runCatching { streamB.close() }
        listOf(aWritten, aCopied, bCopied, bRead).forEach { runCatching { it.close() } }
        links.remove(a to b, this)
    }

    companion object {
        private const val SEND = "gpulink:send"
        private const val RECEIVE = "gpulink:receive"
        private val links = ConcurrentHashMap<Pair<Renderer, Renderer>, GpuLink>()

        /**
         * The link from [a] to [b], made on first use and closed with either renderer. Throws with the
         * reason where there is no CUDA, or a renderer's GPU is one CUDA cannot see.
         */
        fun between(a: Renderer, b: Renderer): GpuLink {
            require(a !== b) { "A GpuLink joins two renderers; both arguments are the same one" }
            return links.computeIfAbsent(a to b) {
                GpuLink(a, b).also { link ->
                    // At the front: the CudaVulkan sessions registered their own close first, and the
                    // link's streams and semaphores live in their contexts.
                    a.beforeDeviceCleanup.add(0, Runnable { link.close() })
                    b.beforeDeviceCleanup.add(0, Runnable { link.close() })
                }
            }
        }
    }
}
