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
 * No GPU waits on the other API's unfinished work. Two threads per link drive the copies: a sender
 * that waits (on the CPU) for each frame of A to finish, then queues its snapshot and its trip, and
 * a receiver that waits for each trip to arrive, and for B to finish the frame that last read
 * [b][GpuLink.Mirror.b], then queues the landing. The frames themselves only wait on what CUDA
 * signals: A's next frame on the snapshot, B's frame on the landing it is due. (A CUDA stream that
 * waited on a Vulkan frame still running on the same card competed with it for the card once frames
 * ran long, and the rig fell from 60 to 1 fps.)
 *
 * The two renderers take turns, one submission each, in either order. A pair of links can
 * move particle state in one direction and return a finished eye in the other. Linux with
 * NVIDIA GPUs only, through [CudaVulkan]; elsewhere
 * [GpuLink.between] throws with the reason. The rig test is `afield.examples.four.GpuLinkSmoke`.
 */

package afield.cuda

import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.Target
import afield.graphics.vulkan.buffers.VulkanBuffer
import afield.graphics.vulkan.device.CommandBuffer
import afield.graphics.vulkan.device.ExportedTimelineSemaphore
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.withLock

/**
 * A copy path from renderer [a] to renderer [b]. Get it with [between].
 *
 * [lag] is how many frames behind A renderer B draws: 1 (the default) lets the trip between the cards
 * overlap both cards' next frames; 2 also keeps B's frame from ever waiting on the trip of A's
 * latest frame; 0 shows B the frame A has just drawn, and B's frame then waits for the whole trip.
 *
 * The copies are driven from two threads, never by CUDA waiting on Vulkan: a sender that waits (on
 * the CPU) for each frame of A to finish and then queues its snapshot and its trip, and a receiver
 * that waits for each trip to finish, and for B to finish the frame that last read the buffer, and
 * then queues the landing. A CUDA stream that waited on unfinished Vulkan work on the same card
 * competed with that work for the card once frames ran long: the rig went from 60 to 1 fps.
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
    private val aWritten = ExportedTimelineSemaphore(a)   // signalled by A's frames, waited by the sender (CPU)
    private val aSnapped = ExportedTimelineSemaphore(a)   // signalled by the snapshot, waited by A's frames
    private val bLanded = ExportedTimelineSemaphore(b)    // signalled by the landing, waited by B's frames
    private val bRead = ExportedTimelineSemaphore(b)      // signalled by B's frames, waited by the receiver (CPU)
    private val cudaASnapped = cudaA.context.importSemaphore(aSnapped.exportFd())
    private val cudaBLanded = cudaB.context.importSemaphore(bLanded.exportFd())

    // Slots: copy c uses slot c % slots for its snapshot (on A) and its landing (on B).
    private val slots = maxOf(2, lag + 1)
    private val snapped = List(slots) { cudaA.context.event(timing = false) }
    private val tripped = List(slots) { cudaA.context.event(timing = false) }
    private val landed = List(slots) { cudaB.context.event(timing = false) }

    private class Timer(val snapStart: CudaDriver.CudaEvent, val snapEnd: CudaDriver.CudaEvent,
                        val tripStart: CudaDriver.CudaEvent, val tripEnd: CudaDriver.CudaEvent)
    private val timers = List(4) { Timer(cudaA.context.event(), cudaA.context.event(), cudaA.context.event(), cudaA.context.event()) }
    private val pendingTimers = ArrayDeque<Pair<Int, Long>>()

    private val lock = java.util.concurrent.locks.ReentrantLock()
    private val copiesLanded = lock.newCondition()
    private val landingRequested = lock.newCondition()
    private data class LandingRequest(val throughCopy: Long, val afterReadFrame: Long)
    private val landingRequests = ArrayDeque<LandingRequest>()
    private val mirrors = ConcurrentHashMap<String, Mirror>()
    @Volatile private var closed = false
    @Volatile private var failure: Throwable? = null

    // A's frames to copy, in order, for the sender; copies whose trip is queued, for the receiver.
    private val toSend = java.util.concurrent.LinkedBlockingQueue<Long>()
    private val toLand = java.util.concurrent.LinkedBlockingQueue<Long>()
    private var lastQueued = 0L          // the last A frame queued for a copy
    @Volatile private var landedCopies = 0L

    /** A's frames so far, the value A's latest frame signals on its "written" timeline. */
    var framesA = 0L; private set
    /** B's frames so far. */
    var framesB = 0L; private set
    /** Copies whose trip has been queued so far. A copy is numbered by the frame of A it copies. */
    @Volatile var copies = 0L; private set
    /** The copy (the frame of A) renderer B's latest frame draws from: A's frames minus [lag], once there is one. */
    var copySeenByB = 0L; private set
    /** The frame of A whose contents renderer B's latest frame draws from (0 before the first). */
    val frameSeenByB: Long get() = copySeenByB

    /**
     * A number every copy carries with it: called once in each of A's frames, as the frame's copy is
     * queued, and [stampSeenByB] gives it back on B's side for the copy B's latest frame draws from. By
     * default A's frame number, so it equals [frameSeenByB]. A link that sends back an image drawn from
     * something another link brought in stamps it with what that was, so the far end knows which
     * simulation step the image shows:
     *
     * ```kotlin
     * toA.stamp = { toB.frameSeenByB }   // card B's eye shows the step card B was sent
     * ```
     *
     * It is read in the same frame hook that queues the copy, after any link this renderer receives
     * on (made earlier) has updated.
     */
    var stamp: () -> Long = { framesA }

    /** The [stamp] of the copy renderer B's latest frame draws from (0 before the first). */
    var stampSeenByB = 0L; private set
    private val stamps = LongArray(16)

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
    val stats: Stats get() = lock.withLock {
        Stats(copies, mirrors.values.sumOf { it.bytes }, lastTripMs, if (timedCopies > 0) tripMsTotal / timedCopies else 0.0,
            lastSnapMs, if (timedCopies > 0) snapMsTotal / timedCopies else 0.0)
    }

    private val sender: Thread
    private val receiver: Thread

    init {
        require(lag in 0..3) { "GpuLink lag is 0 to 3 frames, not $lag" }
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
        sender = Thread({ pump { sendLoop() } }, "gpulink-send ${a.physicalDevice.enumerationIndex}->${b.physicalDevice.enumerationIndex}").apply { isDaemon = true; start() }
        receiver = Thread({ pump { landLoop() } }, "gpulink-land ${a.physicalDevice.enumerationIndex}->${b.physicalDevice.enumerationIndex}").apply { isDaemon = true; start() }
        println("GpuLink: ${devA.name} (GPU-${devA.uuidString}) -> ${devB.name} (GPU-${devB.uuidString}), path $path, lag $lag")
    }

    // Per link, so a renderer can send over one link and receive over another (both directions of a pair).
    private val sendKey get() = "gpulink:send:${a.physicalDevice.enumerationIndex}->${b.physicalDevice.enumerationIndex}:${System.identityHashCode(this)}"
    private val receiveKey get() = "gpulink:receive:${a.physicalDevice.enumerationIndex}->${b.physicalDevice.enumerationIndex}:${System.identityHashCode(this)}"

    /**
     * A buffer pair of [bytes], [Mirror.a] on renderer A and [Mirror.b] on renderer B, with [b]
     * [Mirror.b] following [a][Mirror.a] [lag] frames behind. The same [name] returns the same pair
     * until [bytes] changes. Both are device-local storage buffers with device addresses, usable as
     * vertex buffers and as copy sources and destinations. Each mirror also holds snapshot slots on
     * A and landing slots on B of the same size. Make mirrors before the frames that use them.
     */
    fun mirror(name: String, bytes: Long): Mirror {
        check(!closed) { "This GpuLink is closed" }
        mirrors[name]?.let { if (it.bytes == bytes) return it }
        lock.withLock {
            mirrors.remove(name)?.let { old -> drain(); old.closeSlots() }
            val sharedA = cudaA.sharedBuffer("gpulink:$name", bytes)
            val sharedB = cudaB.sharedBuffer("gpulink:$name", bytes)
            val snaps = List(slots) { cudaA.context.allocate(bytes) }
            val landings = List(slots) { cudaB.context.allocate(bytes) }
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

    /** Recorded into each of A's frames: wait for the last snapshot, say when this frame is done, queue its copy. */
    private inner class Send : Target {
        override fun render(command: CommandBuffer, index: Int) {
            if (closed) return
            failure?.let { throw IllegalStateException("GpuLink stopped: $it", it) }
            lock.withLock {
                // Do not overwrite A's buffers until the last snapshot has read them; say when this frame is done.
                a.externalGraphicsSync(command, aSnapped.handle, lastQueued, wait = true)
                framesA++
                a.externalGraphicsSync(command, aWritten.handle, framesA, wait = false)
                stamps[(framesA % stamps.size).toInt()] = stamp()
                if (mirrors.isEmpty()) return
                lastQueued = framesA
                toSend.put(framesA)
            }
        }
    }

    /** Recorded into each of B's frames: wait for the copy this frame is due, and say when the frame is done. */
    private inner class Receive : Target {
        override fun render(command: CommandBuffer, index: Int) {
            if (closed) return
            failure?.let { throw IllegalStateException("GpuLink stopped: $it", it) }
            lock.withLock {
                val due = lastQueued - lag
                if (due > copySeenByB) {
                    // This submission will read the newly selected copy. The preceding B
                    // submission is the last that can still read the old contents of mirror.b.
                    landingRequests.addLast(LandingRequest(due, framesB))
                    landingRequested.signal()
                    copySeenByB = due
                }
                if (copySeenByB > 0) stampSeenByB = stamps[(copySeenByB % stamps.size).toInt()]
                if (copySeenByB > 0) b.externalGraphicsSync(command, bLanded.handle, copySeenByB, wait = true)
                framesB++
                b.externalGraphicsSync(command, bRead.handle, framesB, wait = false)
            }
        }
    }

    // The sender: for each frame of A, once it has finished, its snapshot and then its trip.
    private fun sendLoop() {
        while (!closed) {
            val k = toSend.poll(100, java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue
            if (!waitTimeline(a, aWritten, k)) return
            val slot = (k % slots).toInt()
            // The slot's previous copy has to have left it: its trip, and its landing on B.
            if (k > slots) {
                lock.withLock { while (landedCopies < k - slots && !closed) copiesLanded.await(100, java.util.concurrent.TimeUnit.MILLISECONDS) }
                if (closed) return
                tripped[slot].synchronize()
                landed[slot].synchronize()
            }
            val current = lock.withLock { mirrors.values.toList() }
            val timer = timers[(k % timers.size).toInt()]
            timer.snapStart.record(snapStream)
            for (m in current) snapStream.copyPeer(m.snaps[slot].pointer, cudaA.context, m.sharedA.pointer, cudaA.context, m.bytes)
            timer.snapEnd.record(snapStream)
            cudaASnapped.signal(snapStream, k)
            snapped[slot].record(snapStream)
            tripStream.waitFor(snapped[slot])
            timer.tripStart.record(tripStream)
            for (m in current) tripStream.copyPeer(m.landings[slot].pointer, cudaB.context, m.snaps[slot].pointer, cudaA.context, m.bytes)
            timer.tripEnd.record(tripStream)
            tripped[slot].record(tripStream)
            lock.withLock {
                copies = k
                pendingTimers.addLast((k % timers.size).toInt() to k)
                collectTimings()
            }
            toLand.put(k)
        }
    }

    // The receiver: for each trip, once it has arrived and B has finished the frame that last read b, the landing.
    private fun landLoop() {
        while (!closed) {
            val k = toLand.poll(100, java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue
            val slot = (k % slots).toInt()
            tripped[slot].synchronize()
            val afterReadFrame = lock.withLock {
                while (landingRequests.isEmpty() && !closed) landingRequested.await()
                if (closed) return
                val request = landingRequests.first()
                check(k <= request.throughCopy)
                // If B advanced past a copy, that copy shares the same retirement boundary.
                if (k == request.throughCopy) landingRequests.removeFirst()
                request.afterReadFrame
            }
            if (afterReadFrame > 0 && !waitTimeline(b, bRead, afterReadFrame)) return
            val current = lock.withLock { mirrors.values.toList() }
            for (m in current) landStream.copyPeer(m.sharedB.pointer, cudaB.context, m.landings[slot].pointer, cudaB.context, m.bytes)
            cudaBLanded.signal(landStream, k)
            landed[slot].record(landStream)
            lock.withLock { landedCopies = k; copiesLanded.signalAll() }
        }
    }

    private fun pump(body: () -> Unit) {
        try { body() } catch (t: Throwable) {
            if (!closed) { failure = t; System.err.println("GpuLink stopped: $t") }
        }
    }

    // Waits on the CPU until [semaphore] reaches [value]; false if the link closed first.
    private fun waitTimeline(r: Renderer, semaphore: ExportedTimelineSemaphore, value: Long): Boolean =
        org.lwjgl.system.MemoryStack.stackPush().use { s ->
            val info = org.lwjgl.vulkan.VkSemaphoreWaitInfo.calloc(s).`sType$Default`()
                .semaphoreCount(1).pSemaphores(s.longs(semaphore.handle)).pValues(s.longs(value))
            while (!closed) {
                when (val rc = org.lwjgl.vulkan.VK12.vkWaitSemaphores(r.device.vkDevice, info, 100_000_000L)) {
                    org.lwjgl.vulkan.VK10.VK_SUCCESS -> return@use true
                    org.lwjgl.vulkan.VK10.VK_TIMEOUT -> {}
                    else -> throw IllegalStateException("vkWaitSemaphores returned $rc")
                }
            }
            false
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
        lock.withLock {
            copiesLanded.signalAll()
            landingRequested.signalAll()
        }
        runCatching { sender.join(2000) }
        runCatching { receiver.join(2000) }
        a.renderList.preTargets.remove(sendKey)
        b.renderList.preTargets.remove(receiveKey)
        drain()
        // The mirrors' shared buffers belong to the two CudaVulkan sessions, which close with their
        // renderers; the slots are the link's own.
        mirrors.values.forEach { it.closeSlots() }
        timers.forEach { t -> listOf(t.snapStart, t.snapEnd, t.tripStart, t.tripEnd).forEach { runCatching { it.close() } } }
        (snapped + tripped + landed).forEach { runCatching { it.close() } }
        listOf(cudaASnapped, cudaBLanded).forEach { runCatching { it.close() } }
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
