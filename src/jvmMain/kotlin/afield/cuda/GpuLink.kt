@file:afield.runtime.completion.CompletionCategory("Graphics")
/**
 * Buffers that one renderer writes and another renderer, on another GPU, reads: the particle state
 * of a one-card-per-eye rig, simulated on card A and drawn by both, or card A's finished eye image,
 * shown through card B's outputs.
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
 * device. Every frame of renderer A ends with each mirror's whole buffer on its way to B, and B draws
 * from it [GpuLink.lag] frames later: by default one, so that neither card ever waits for the trip
 * between them. CUDA does the copies (`cuMemcpyPeerAsync`), because Vulkan cannot: memory and
 * semaphores exported from one Vulkan device can only be imported by a device with the same UUID,
 * and two cards without NVLink form no device group. With peer access between the cards the trip is
 * a single DMA over PCIe; without, the driver stages it through host memory. [GpuLink.path] says
 * which, and [GpuLink.stats] how long each step takes.
 *
 * Each frame's bytes go through three steps, on three CUDA streams, so that the long middle one
 * overlaps both cards' next frames. On card A, a snapshot copies [a][GpuLink.Mirror.a] into one of
 * two slots (on-card, a fraction of a millisecond); A's next frame waits only for that, and then may
 * overwrite `a` while the snapshot crosses the PCIe link into one of two landing slots on card B. When
 * B's frame begins, the landing slot it is due is copied into [b][GpuLink.Mirror.b] (on-card again).
 * The slots alternate, so the trip of frame *k* overlaps A's frame *k*+1 and B's frame *k*; it only
 * holds a card up if it takes longer than a frame. A mirrored eye image and the particles that drew
 * it travel together, so B shows both eyes of the same simulation step.
 *
 * Neither CPU waits. Four timeline semaphores order the GPUs, each with one signaller: A's frame
 * signals that it has written, the snapshot signals that A may write again, the landing signals that
 * B may read, and B's frame signals that it has finished reading, so no step overwrites what another
 * is still reading. Field's compute submission waits on the same semaphores as the frame's graphics,
 * so a compute pass may write [a][GpuLink.Mirror.a] too.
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

/**
 * A copy path from renderer [a] to renderer [b]. Get it with [between].
 *
 * [lag] is how many frames behind A renderer B draws: 1 (the default) lets the trip between the cards
 * overlap both cards' next frames; 0 shows B the frame A has just drawn, and B's frame then waits
 * for the whole trip.
 */
class GpuLink private constructor(val a: Renderer, val b: Renderer, val lag: Int) : AutoCloseable {
    private val cudaA = CudaVulkan.forRenderer(a)
    private val cudaB = CudaVulkan.forRenderer(b)

    /**
     * How the bytes travel: `peer` (one DMA between the cards), `staged` (the driver copies through
     * host memory, because these two cards cannot reach each other over this board's PCIe), or
     * `same-device` (both renderers are on one GPU, as on a one-GPU machine rehearsing this).
     */
    val path: String

    private val snapStream = cudaA.context.stream()   // on A: a -> snapshot slot
    private val tripStream = cudaA.context.stream()   // on A: snapshot slot -> landing slot on B
    private val landStream = cudaB.context.stream()   // on B: landing slot -> b

    // One signaller each, so every timeline's values are submitted in increasing order.
    private val aWritten = ExportedTimelineSemaphore(a)   // signalled by A's frames
    private val aSnapped = ExportedTimelineSemaphore(a)   // signalled by the snapshot, waited by A's frames
    private val bLanded = ExportedTimelineSemaphore(b)    // signalled by the landing, waited by B's frames
    private val bRead = ExportedTimelineSemaphore(b)      // signalled by B's frames
    private val cudaAWritten = cudaA.context.importSemaphore(aWritten.exportFd())
    private val cudaASnapped = cudaA.context.importSemaphore(aSnapped.exportFd())
    private val cudaBLanded = cudaB.context.importSemaphore(bLanded.exportFd())
    private val cudaBRead = cudaB.context.importSemaphore(bRead.exportFd())

    // Per slot: the snapshot in it is complete, the trip out of it is complete (so the landing slot
    // is full and the snapshot slot free), the landing out of it is complete (so it may be refilled).
    // Waiting on an event never recorded does not wait, which is what the first two copies need.
    private val snapped = List(SLOTS) { cudaA.context.event(timing = false) }
    private val tripped = List(SLOTS) { cudaA.context.event(timing = false) }
    private val landed = List(SLOTS) { cudaB.context.event(timing = false) }

    private class Timer(val snapStart: CudaDriver.CudaEvent, val snapEnd: CudaDriver.CudaEvent,
                        val tripStart: CudaDriver.CudaEvent, val tripEnd: CudaDriver.CudaEvent)
    private val timers = List(4) { Timer(cudaA.context.event(), cudaA.context.event(), cudaA.context.event(), cudaA.context.event()) }
    private val pendingTimers = ArrayDeque<Pair<Int, Long>>()

    // Per link, so a renderer can send over one link and receive over another (both directions of a pair).
    private val sendKey = "gpulink:send:${a.physicalDevice.enumerationIndex}->${b.physicalDevice.enumerationIndex}:${System.identityHashCode(this)}"
    private val receiveKey = "gpulink:receive:${a.physicalDevice.enumerationIndex}->${b.physicalDevice.enumerationIndex}:${System.identityHashCode(this)}"

    private val lock = Any()
    private val mirrors = ConcurrentHashMap<String, Mirror>()
    @Volatile private var closed = false

    /** A's frames so far, the value A's latest frame signals on its "written" timeline. */
    var framesA = 0L; private set
    /** B's frames so far. */
    var framesB = 0L; private set
    /** Copies started so far: one at the end of every frame of A once there is a mirror. */
    var copies = 0L; private set
    /** The copy renderer B's latest frame draws from: [copies] minus [lag], once B has caught up. */
    var copySeenByB = 0L; private set
    private val frameOfCopy = LongArray(8)
    /**
     * The frame of A whose contents renderer B's latest frame draws from (0 before the first): its
     * [framesA] at the time. A smoke checks against this, and an inspector can show it.
     */
    val frameSeenByB: Long get() = synchronized(lock) { if (copySeenByB == 0L) 0L else frameOfCopy[(copySeenByB % frameOfCopy.size).toInt()] }

    /**
     * Timings measured on A's streams by CUDA events. The snapshot is what A's next frame waits for;
     * the trip between the cards overlaps both cards' frames.
     */
    data class Stats(val copies: Long, val bytesPerCopy: Long, val lastCopyMs: Double, val meanCopyMs: Double,
                     val lastSnapshotMs: Double, val meanSnapshotMs: Double) {
        /** Mean throughput of the trip between the cards in GB/s (10^9 bytes per second). */
        val gigabytesPerSecond: Double get() = if (meanCopyMs > 0) bytesPerCopy / (meanCopyMs * 1e6) else 0.0
    }
    private var timedCopies = 0L
    private var tripMsTotal = 0.0
    private var lastTripMs = 0.0
    private var snapMsTotal = 0.0
    private var lastSnapMs = 0.0

    /** The timings measured so far. Timings arrive a frame or two after their copies. */
    val stats: Stats get() = synchronized(lock) {
        Stats(copies, mirrors.values.sumOf { it.bytes }, lastTripMs, if (timedCopies > 0) tripMsTotal / timedCopies else 0.0,
            lastSnapMs, if (timedCopies > 0) snapMsTotal / timedCopies else 0.0)
    }

    init {
        require(lag == 0 || lag == 1) { "GpuLink lag is 0 or 1 frames, not $lag" }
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
        a.renderList.preTargets[sendKey] = Send()
        b.renderList.preTargets[receiveKey] = Receive()
        println("GpuLink: ${devA.name} (GPU-${devA.uuidString}) -> ${devB.name} (GPU-${devB.uuidString}), path $path, lag $lag")
    }

    /**
     * A buffer pair of [bytes], [Mirror.a] on renderer A and [Mirror.b] on renderer B, with [b]
     * [Mirror.b] following [a][Mirror.a] [lag] frames behind. The same [name] returns the same pair
     * until [bytes] changes. Both are device-local storage buffers with device addresses, usable as
     * vertex buffers and as copy sources and destinations. Each mirror also holds two snapshot slots
     * on A and two landing slots on B of the same size.
     */
    fun mirror(name: String, bytes: Long): Mirror {
        check(!closed) { "This GpuLink is closed" }
        mirrors[name]?.let { if (it.bytes == bytes) return it }
        synchronized(lock) {
            mirrors.remove(name)?.let { old -> drain(); old.closeSlots() }
            val sharedA = cudaA.sharedBuffer("gpulink:$name", bytes)
            val sharedB = cudaB.sharedBuffer("gpulink:$name", bytes)
            val snaps = List(SLOTS) { cudaA.context.allocate(bytes) }
            val landings = List(SLOTS) { cudaB.context.allocate(bytes) }
            return Mirror(name, bytes, sharedA, sharedB, snaps, landings).also { mirrors[name] = it }
        }
    }

    /** One mirrored buffer: [a] on renderer A's GPU, [b] its copy on renderer B's. */
    class Mirror internal constructor(val name: String, val bytes: Long,
                                      internal val sharedA: CudaVulkan.SharedBuffer, internal val sharedB: CudaVulkan.SharedBuffer,
                                      internal val snaps: List<CudaDriver.CudaMemory>, internal val landings: List<CudaDriver.CudaMemory>) {
        /** The buffer renderer A writes and reads. */
        val a: VulkanBuffer get() = sharedA.buffer
        /** The copy renderer B reads. Writes to it are overwritten by the next landing. */
        val b: VulkanBuffer get() = sharedB.buffer
        internal fun closeSlots() { (snaps + landings).forEach { runCatching { it.close() } } }
    }

    /** Recorded into each of A's frames: wait for the last snapshot, then start this frame's copy. */
    private inner class Send : Target {
        override fun render(command: CommandBuffer, index: Int) {
            if (closed) return
            synchronized(lock) {
                // Do not overwrite A's buffers until the last snapshot has read them; say when this frame is done.
                a.externalGraphicsSync(command, aSnapped.handle, copies, wait = true)
                framesA++
                a.externalGraphicsSync(command, aWritten.handle, framesA, wait = false)
                if (mirrors.isEmpty()) return

                val copy = copies + 1
                val slot = (copy % SLOTS).toInt()
                val timer = timers[(copy % timers.size).toInt()]

                // Snapshot, once this frame has written and the trip two copies ago has left the slot.
                cudaAWritten.wait(snapStream, framesA)
                snapStream.waitFor(tripped[slot])
                timer.snapStart.record(snapStream)
                for (m in mirrors.values) snapStream.copyPeer(m.snaps[slot].pointer, cudaA.context, m.sharedA.pointer, cudaA.context, m.bytes)
                timer.snapEnd.record(snapStream)
                cudaASnapped.signal(snapStream, copy)
                snapped[slot].record(snapStream)

                // The trip, once the snapshot is in and B has landed what last used this landing slot.
                tripStream.waitFor(snapped[slot])
                tripStream.waitFor(landed[slot])
                timer.tripStart.record(tripStream)
                for (m in mirrors.values) tripStream.copyPeer(m.landings[slot].pointer, cudaB.context, m.snaps[slot].pointer, cudaA.context, m.bytes)
                timer.tripEnd.record(tripStream)
                tripped[slot].record(tripStream)

                copies = copy
                frameOfCopy[(copy % frameOfCopy.size).toInt()] = framesA
                pendingTimers.addLast((copy % timers.size).toInt() to copy)
                collectTimings()
            }
        }
    }

    /** Recorded into each of B's frames: land the copy this frame is due, and wait for it. */
    private inner class Receive : Target {
        override fun render(command: CommandBuffer, index: Int) {
            if (closed) return
            synchronized(lock) {
                val due = copies - lag
                if (due > copySeenByB && mirrors.isNotEmpty()) {
                    val slot = (due % SLOTS).toInt()
                    // Once the trip has filled the slot and B's frames so far are done reading b.
                    landStream.waitFor(tripped[slot])
                    cudaBRead.wait(landStream, framesB)
                    for (m in mirrors.values) landStream.copyPeer(m.sharedB.pointer, cudaB.context, m.landings[slot].pointer, cudaB.context, m.bytes)
                    cudaBLanded.signal(landStream, due)
                    landed[slot].record(landStream)
                    copySeenByB = due
                }
                if (copySeenByB > 0) b.externalGraphicsSync(command, bLanded.handle, copySeenByB, wait = true)
                framesB++
                b.externalGraphicsSync(command, bRead.handle, framesB, wait = false)
            }
        }
    }

    // Read every finished timing, oldest first. A timer is reused after timers.size copies, so a
    // timing still pending then is dropped rather than read from re-recorded events.
    private fun collectTimings() {
        while (pendingTimers.isNotEmpty()) {
            val (slot, copy) = pendingTimers.first()
            if (copies - copy >= timers.size) { pendingTimers.removeFirst(); continue }
            val t = timers[slot]
            if (!t.tripEnd.isComplete()) break
            pendingTimers.removeFirst()
            lastSnapMs = t.snapEnd.elapsedMs(t.snapStart).toDouble()
            lastTripMs = t.tripEnd.elapsedMs(t.tripStart).toDouble()
            snapMsTotal += lastSnapMs
            tripMsTotal += lastTripMs
            timedCopies++
        }
    }

    private fun drain() {
        runCatching { snapStream.synchronize() }
        runCatching { tripStream.synchronize() }
        runCatching { landStream.synchronize() }
    }

    override fun close() {
        if (closed) return
        closed = true
        a.renderList.preTargets.remove(sendKey)
        b.renderList.preTargets.remove(receiveKey)
        drain()
        // The mirrors' shared buffers belong to the two CudaVulkan sessions, which close with their
        // renderers; the slots are the link's own.
        mirrors.values.forEach { it.closeSlots() }
        timers.forEach { t -> listOf(t.snapStart, t.snapEnd, t.tripStart, t.tripEnd).forEach { runCatching { it.close() } } }
        (snapped + tripped + landed).forEach { runCatching { it.close() } }
        listOf(cudaAWritten, cudaASnapped, cudaBLanded, cudaBRead).forEach { runCatching { it.close() } }
        listOf(snapStream, tripStream, landStream).forEach { runCatching { it.close() } }
        listOf(aWritten, aSnapped, bLanded, bRead).forEach { runCatching { it.close() } }
        links.remove(a to b, this)
    }

    companion object {
        private const val SLOTS = 2
        private val links = ConcurrentHashMap<Pair<Renderer, Renderer>, GpuLink>()

        /**
         * The Vulkan device indices a renderer B could use to pair with [a], best first: devices
         * other than [a]'s that CUDA also sees (matched by UUID), then the rest, then [a]'s own as
         * the one-GPU rehearsal. Vulkan lists every GPU, a CPU's built-in one included and often
         * first, so "the next device" is not a safe partner. Pass one to `GpuChoice.Index`.
         */
        fun partnerCandidates(a: Renderer): List<Int> {
            val cuda = CudaDriver.loaded.getOrNull()?.devices?.map { it.uuidString }?.toSet() ?: emptySet()
            val all = afield.graphics.vulkan.device.PhysicalDevice.enumerate(a.instance)
            try {
                val own = a.physicalDevice.enumerationIndex
                val others = all.filter { it.enumerationIndex != own }
                return (others.filter { it.deviceUuid in cuda } + others.filter { it.deviceUuid !in cuda }).map { it.enumerationIndex } + own
            } finally {
                all.forEach { runCatching { it.cleanup() } }
            }
        }

        /**
         * The link from [a] to [b], made on first use and closed with either renderer, with B drawing
         * [lag] frames behind A (see [GpuLink]). Throws with the reason where there is no CUDA, or a
         * renderer's GPU is one CUDA cannot see, or the link already exists with another lag.
         */
        @JvmOverloads
        fun between(a: Renderer, b: Renderer, lag: Int = 1): GpuLink {
            require(a !== b) { "A GpuLink joins two renderers; both arguments are the same one" }
            val link = links.computeIfAbsent(a to b) {
                GpuLink(a, b, lag).also { link ->
                    // At the front: the CudaVulkan sessions registered their own close first, and the
                    // link's streams and semaphores live in their contexts.
                    a.beforeDeviceCleanup.add(0, Runnable { link.close() })
                    b.beforeDeviceCleanup.add(0, Runnable { link.close() })
                }
            }
            require(link.lag == lag) { "The GpuLink between these renderers already exists with lag ${link.lag}, not $lag" }
            return link
        }
    }
}
