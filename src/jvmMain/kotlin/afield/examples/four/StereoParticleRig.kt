package afield.examples.four

import afield.cuda.CudaDriver
import afield.cuda.GpuLink
import afield.graphics.render.ComputeMesh
import afield.graphics.render.ComputeModule
import afield.graphics.render.Mesh
import afield.graphics.render.Module
import afield.graphics.render.parameters
import afield.graphics.render.pointer
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.Target
import afield.graphics.vulkan.buffers.VulkanBuffer
import afield.graphics.vulkan.device.CommandBuffer
import afield.graphics.vulkan.device.DirectDisplay
import afield.graphics.vulkan.device.GpuChoice
import afield.graphics.vulkan.device.vkLayout
import afield.graphics.vulkan.targets.RenderToTexture
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.util.bypassWindowManager
import afield.graphics.vulkan.util.useX11Display
import afield.math.linalg.Rectanglef
import afield.math.linalg.vec
import afield.media.image.saveRgbPng
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil
import org.lwjgl.vulkan.VK13.*
import org.lwjgl.vulkan.VkBufferCopy
import org.lwjgl.vulkan.VkBufferImageCopy
import org.lwjgl.vulkan.VkMemoryBarrier
import java.io.File
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.stereo-particle-rig.smoke
requiresDisplay: true
runner: jvm-main
entrypoint: afield.examples.four.StereoParticleRig
tags: [smoke, four, gpu, multigpu, cuda, stereo]
timeoutSec: 300
expect:
  exitCode: 0
  stdoutContains:
    - "stereo particle rig "
*/
/**
 * The one-card-per-eye pipeline with nothing else in it: a self-contained rig test that has the
 * same shape as a stereo particle piece, so the two-GPU plumbing can be measured and broken on
 * its own.
 *
 * Card A simulates, draws the left eye, and composites both eyes into the window it presents (the
 * wall); card B draws the right eye from the particles it is sent and sends the image back. The
 * particle state crosses A to B and the eye image B to A, so each direction of the PCIe link carries
 * one of them. Every frame:
 *
 * 1. **Physics** (compute, card A): damped Verlet over a 3D gradient-noise force field, held inside
 *    a wide ellipsoid. Each particle is two `vec4`s, position and previous position, with the frame
 *    its trail starts at in the second one's `w`. A teleport (`respawn=` of them each frame, at
 *    random) moves a particle with no velocity and sets that frame to now; [Rig.resetTrails] sets
 *    it for every particle. It travels with the state, so card B's trails restart on the same frame.
 * 2. **History** (compute): each particle's position goes into its own ring of `history` points, at
 *    one shared ring position recorded in a 16-byte header (`head`, `filled`, `frame`, `length`).
 * 3. **Eyes** (render to texture, one per card): point sprites per particle, and each particle's
 *    trail as `LINES` through its ring, from two cameras a small distance apart.
 * 4. **A to B** ([GpuLink], one frame behind so that neither card waits): the particle state and,
 *    with `rings=copy`, the history rings. With `rings=rebuild` (the default) card B runs the same
 *    history pass on the copied state instead, which builds the same rings without sending them.
 * 5. **B to A** (a second [GpuLink], the other way, also one frame behind): card B's finished eye.
 * 6. **Compositor** (card A's window): card B's eye as it arrived, beside or below card A's own eye
 *    of the same simulation step, which card A keeps for the three frames that takes.
 *
 * Every 120 frames it reports the frame rate, the trip time between the cards, its bandwidth, and
 * how long card A waited for its snapshot. [Rig.finish] checks that card B's history rings hold
 * exactly what card A's held a frame earlier (for 32 particles across the whole ring), which tests
 * the copies, their order and the lag together, and writes both eyes as B saw them to
 * `build/stereo-particle-rig/`.
 *
 * Arguments, as `key=value`: `particles` (100000), `history` (16), `respawn` (0.0005, the fraction
 * of particles teleported each frame), `eye` (`3072x512`, the size of
 * each eye's image; the rig's is `12288x2048`), `frames` (300, for [main]), `rings=rebuild|copy`,
 * `gpuA` and `gpuB` (a [GpuChoice]: index, UUID or name), `layout=side-by-side|over-under`,
 * `outputs=DP-6,DP-0,DP-2,DP-4` (card B's displays, left to right, opened directly with no window
 * manager: both eyes go into one wall texture as wide as all of them and each display shows its
 * slice, with the present barrier on), and `window=x,y,w,h` / `windowA=x,y,w,h` to place the
 * ordinary windows when there are no `outputs`, `display=:0.1` to open the windows on that X
 * screen (the wall's) whatever display Field started on; a placed `window=` bypasses the window
 * manager there, so it covers the whole screen instead of one monitor. With two cards, card A makes no window surface at
 * all (`Renderer(presents = false)`), since under X a card that drives no screen cannot present.
 * On the residency rig: `eye=12816x2048 layout=over-under outputs=DP-6,DP-0,DP-2,DP-4`, with
 * `gpuA` the 03:00 card and `gpuB` the 01:00 card. Without CUDA, or with one GPU, both eyes
 * are drawn on card A and the composite reads A's buffers in place: the same passes, with no link.
 *
 * From a box, keep it running until the box stops:
 *
 * ```kotlin
 * val rig = StereoParticleRig.Rig(listOf("particles=1000000", "eye=12288x2048"))
 * frames {
 *     try {
 *         while (rig.open) { rig.frame(); kotlinx.coroutines.yield() }
 *     } finally { rig.close() }
 * }
 * ```
 */
object StereoParticleRig {
    private const val STATE_BYTES = 32L
    private const val HISTORY_HEADER = 16L
    private const val SAMPLED = 32
    private const val LEFT_RING = 6

    /** Runs `frames` frame pairs, checks the last one, and exits 0 if everything held. */
    @JvmStatic
    fun main(args: Array<String>) {
        Options.enableVR = false
        val frames = args.firstNotNullOfOrNull { it.removePrefix("frames=").takeIf { v -> v != it }?.toInt() } ?: 300
        val ok = runCatching {
            Rig(args.toList()).use { rig ->
                // A scene cut a third of the way in: every trail restarts, on both cards.
                repeat(frames - 1) { if (it == frames / 3) rig.resetTrails(); rig.frame() }
                rig.finish()
            }
        }.onFailure { println("stereo particle rig: ${it.message}"); it.printStackTrace() }.getOrDefault(false)
        println(if (ok) "stereo particle rig PASSED" else "stereo particle rig FAILED")
        exitProcess(if (ok) 0 else 1)
    }

    /**
     * The two cards, their windows, the link and every pass, built from [args]; [frame] draws one
     * frame on each card, [finish] draws a last one and checks it, [close] releases everything.
     * Reports go to [report], `println` by default.
     */
    class Rig(args: List<String>, private val report: (String) -> Unit = ::println) : AutoCloseable {
        private val opts = args.mapNotNull { a -> a.split("=", limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        val particles = opts["particles"]?.toInt() ?: 100_000
        val historyLength = opts["history"]?.toInt() ?: 16
        private val eyeSize = (opts["eye"] ?: "3072x512").split("x").map { it.toInt() }
        val eyeW = eyeSize[0]
        val eyeH = eyeSize[1]
        val copyRings = opts["rings"] == "copy"
        /** Sprite diameter in pixels (4 on a 2048-tall eye by default) and opacity (0.4). */
        val pointSize: Float = opts["pointSize"]?.toFloat() ?: (eyeSize[1] / 512f)
        val pointBrightness: Float = opts["pointBrightness"]?.toFloat() ?: 0.4f
        /** Trail opacity at the particle's end of the trail (0.35); it fades to nothing along the trail. */
        val lineBrightness: Float = opts["lineBrightness"]?.toFloat() ?: 0.35f
        /** The history rings take a point every this many frames (1): `history` points then span `history` x this frames. */
        val historyEvery: Int = (opts["historyEvery"]?.toInt() ?: 1).coerceAtLeast(1)
        /**
         * `camera=ods`: 360 degrees in x with push-broom stereo (omnidirectional stereo on a
         * cylinder), the particles on a ring of radius `ring=` (3) around the viewer, eyes `ipd=`
         * (0.064) apart. Otherwise a flat stereo pair looking at an ellipsoid.
         */
        val ods = opts["camera"] == "ods"
        /**
         * `tenBit=1`: a 10-bit path. Eyes render in 16-bit float, are packed sRGB-encoded to
         * 10:10:10:2 (4 bytes a pixel, as RGBA8) for the buffers and the B-to-A trip, and the
         * composite goes to a 10-bit swapchain when the screen offers one (under X: depth 30).
         */
        val tenBit = opts["tenBit"].let { it == "1" || it == "true" }
        /**
         * How many frames behind each link's receiver draws: A to B (`lagToB`, 1) and B to A
         * (`lagToA`, 2). Two on the way back means card A never waits for card B's newest eye.
         */
        val lagToB: Int = opts["lagToB"]?.toInt() ?: 1
        val lagToA: Int = opts["lagToA"]?.toInt() ?: 2
        val ipd: Float = opts["ipd"]?.toFloat() ?: 0.064f
        val ringRadius: Float = opts["ring"]?.toFloat() ?: 3f
        private val defines = if (!ods) "" else {
            // The ring as high as the eye sees at its radius (tan of half the vertical view is pi / aspect), a little less.
            val ringHeight = ringRadius * Math.PI.toFloat() / (eyeSize[0].toFloat() / eyeSize[1]) * 0.8f
            listOf("ODS" to "1", "HALF_IPD" to ipd / 2, "RING_R" to ringRadius, "RING_W" to ringRadius * 0.4f, "RING_H" to ringHeight)
                .joinToString("") { (k, v) -> "#define $k ${if (v is Float) "%.6f".format(java.util.Locale.ROOT, v) else v}\n" }
        }
        private val historyBytes = HISTORY_HEADER + particles.toLong() * historyLength * 16
        private val eyeBytes = eyeW.toLong() * eyeH * 4

        val overUnder = opts["layout"] == "over-under"
        // `display=:0.1`: Field's native windows on that X screen (the wall's), whatever display Field started on.
        private val previousDisplay = opts["display"]?.let { useX11Display(it) }
        /** Card A's outputs as direct displays, left to right (`outputs=DP-6,DP-0,...`); empty for one ordinary window. */
        val outputs: List<String> = opts["outputs"]?.split(",")?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
        /** Card A's windows, which show the composite: one per output, or one window (`window=x,y,w,h`, borderless). */
        val windowsA: List<Window> = if (outputs.isEmpty()) listOf(placedWindow("stereo rig: card A (composite)", opts["window"], borderless = true))
            else outputs.map { Window("stereo rig: $it", directDisplay = DirectDisplay(it)) }
        /** Card A: physics, history, the left eye, and the composite of both eyes, which it presents. */
        val a: Renderer
        /** Card B's window: hidden and given a size, since card B never presents. Null with one card. */
        val windowB: Window?
        /** Card B: the right eye, from the particles it is sent, returned to A as an image. Null with one card. */
        val b: Renderer?
        /** Particle state (and with `rings=copy` the history rings), card A to card B. */
        val toB: GpuLink?
        /** Card B's finished eye back to card A: the other direction of the PCIe link. */
        val toA: GpuLink?
        private val right: Renderer

        /** Frame pairs drawn so far. */
        var frames = 0L; private set
        /** The latest report line. */
        var status = ""; private set
        /** False once a window is closed or [close] has run. */
        val open: Boolean get() = !closed && windowsA.none { it.shouldClose() }
        private var closed = false

        private var frameA = 0
        /** Each frame this fraction of the particles teleports somewhere new, and its trail restarts there. */
        val respawn: Float = opts["respawn"]?.toFloat() ?: 0.0005f
        @Volatile private var resetFrame = 0

        /** Restarts every particle's trail from the next frame on: a scene cut. Card B sees it with the particles. */
        fun resetTrails() { resetFrame = frameA + 1 }

        // Card A's own eye images, by simulation step, so the composite can pair the one B's
        // returning eye shows. With both links one frame behind it is three steps old.
        private val leftRing: List<VulkanBuffer>
        private val leftRingStep = IntArray(LEFT_RING)
        // The simulation step card B's eye showed, by B's frame number on the B-to-A link.
        private val stepOfBFrame = LongArray(8)
        /** The simulation step the latest composite shows, in both eyes. */
        var compositeStep = 0L; private set
        private var leftSlot = 0
        /** False when the composite could not find A's eye of the step B's eye shows (only while starting). */
        var pairedExactly = false; private set

        private var lastFrame = false
        private var headA = -1
        private val ringBytes = historyLength * 16L
        private val sampledParticles = (0 until SAMPLED).map { (it.toLong() * (particles - 1) / (SAMPLED - 1)).toInt() }
        private val readbacks: List<VulkanBuffer>
        private val ringReadA: VulkanBuffer
        private val ringReadB: VulkanBuffer
        private val startReadA: VulkanBuffer
        private val startReadB: VulkanBuffer
        private val leftRead: VulkanBuffer
        private val rightRead: VulkanBuffer
        private var tLast = System.nanoTime()
        // Each eye's render pass, timed on its own card (sampled every 60 frames).
        private var leftEyeTarget: RenderToTexture? = null
        private var rightEyeTarget: RenderToTexture? = null

        init {
            // Card A presents. With outputs, every one of its swapchains joins NVIDIA's present barrier.
            if (outputs.isNotEmpty() && opts["presentBarrier"] != "false") Options.presentBarrier = true
            if (tenBit) windowsA.forEach { it.tenBit = true }
            a = Renderer(windowsA.first(), windowsA.drop(1), gpu = opts["gpuA"]?.let(GpuChoice::parse) ?: Options.gpu)
            report("card A's swapchain: format ${a.swapChain.surfaceFormat.imageFormat}" +
                (if (tenBit) if (a.swapChain.surfaceFormat.imageFormat in TEN_BIT_FORMATS) " (10-bit)" else " (asked for 10-bit; the screen offers none)" else ""))

            // Card B, when there is CUDA and a second GPU it can link to, both ways. It makes no window
            // surface: under X a card that drives no screen cannot present anyway.
            var foundWindow: Window? = null
            var foundRenderer: Renderer? = null
            var foundLinks: Pair<GpuLink, GpuLink>? = null
            val noLink = CudaDriver.loaded.exceptionOrNull()?.let { "no CUDA (${it.message})" }
            if (noLink == null) {
                val candidates = opts["gpuB"]?.let { listOf(it) }
                    ?: GpuLink.partnerCandidates(a).filter { it != a.physicalDevice.enumerationIndex }.map { "$it" }
                for (c in candidates) {
                    val w = placedWindow("stereo rig: card B (right eye)", "0,0,640,360", borderless = false)
                    val r = runCatching { Renderer(w, gpu = GpuChoice.parse(c), presents = false) }
                        .onFailure { e -> report("no renderer on GPU $c: ${e.message}") }.getOrNull()
                    val l = r?.let {
                        runCatching { GpuLink.between(a, it, lag = lagToB) to GpuLink.between(it, a, lag = lagToA) }
                            .onFailure { e -> report("no link with ${r.physicalDevice.describe()}: ${e.message}") }.getOrNull()
                    }
                    if (l != null) { foundWindow = w; foundRenderer = r; foundLinks = l; break }
                    runCatching { r?.cleanup() }; w.cleanup()
                }
            }
            foundWindow?.let { org.lwjgl.glfw.GLFW.glfwHideWindow(it.windowHandle) }
            windowB = foundWindow
            b = foundRenderer
            toB = foundLinks?.first
            toA = foundLinks?.second
            right = b ?: a
            report("card A (physics, left eye, composite): ${a.physicalDevice.describe()}")
            report(if (b != null) "card B (right eye, no window): ${b.physicalDevice.describe()}; links ${toB!!.path}, each one frame behind"
                else "one card: both eyes on card A (${noLink ?: "no second GPU CUDA can link to"})")
            report("$particles particles, history $historyLength (${historyBytes / 1_000_000} MB), eyes ${eyeW}x$eyeH (${eyeBytes / 1_000_000} MB), " +
                "rings ${if (b == null) "in place" else if (copyRings) "copied" else "rebuilt on B"}")

            // Buffers. A to B: the state (and rings). B to A: B's eye. Without a link, A's buffers in place.
            val n = particles
            val stateMirror = toB?.mirror("state", n * STATE_BYTES)
            val historyMirror = if (toB != null && copyRings) toB.mirror("history", historyBytes) else null
            val rightMirror = toA?.mirror("rightEye", eyeBytes)
            val stateA = stateMirror?.a ?: storage(a, n * STATE_BYTES)
            val historyA = historyMirror?.a ?: storage(a, historyBytes)
            val stateB = stateMirror?.b ?: stateA
            val historyB = historyMirror?.b ?: if (b != null) storage(b, historyBytes) else historyA
            val rightPixelsB = rightMirror?.a ?: storage(a, eyeBytes)     // where card B (or A, alone) puts its eye
            val rightPixelsA = rightMirror?.b ?: rightPixelsB             // what card A composites
            leftRing = List(LEFT_RING) { storage(a, eyeBytes) }

            // Card A: count frames in a target (push lambdas may run more than once a dispatch), then physics, history, left eye.
            a.renderList.preTargets["rig:tick"] = Target { _, _ -> frameA++ }
            a.renderList.preTargets["rig:physics"] = physicsPass(a, stateA, n, respawn, { frameA }, { resetFrame }, defines)
            a.renderList.preTargets["rig:physics-barrier"] = barrier()
            a.renderList.preTargets["rig:history"] = historyPass(a, stateA, historyA, n, historyLength, historyEvery) { frameA }
            a.renderList.preTargets["rig:history-barrier"] = barrier()
            var packSlot = 0
            val leftEye = eye(a, "left", stateA, historyA, n, historyLength, eyeW, eyeH, eyeSign = -1f, pointSize, pointBrightness, lineBrightness, defines, historyEvery, tenBit)
            leftEye.profileGpu = true
            leftEyeTarget = leftEye
            val packLeft = if (tenBit) packPass(a, leftEye, eyeW, eyeH) { leftRing[packSlot] } else null
            a.renderList.preTargets["rig:left-eye"] = Target { command, index ->
                leftEye.render(command, index)
                val slot = frameA % LEFT_RING
                leftRingStep[slot] = frameA
                packSlot = slot
                if (tenBit) packLeft!!.render(command, index)
                else leftEye.recordColorTransferSource(command) { image -> copyImageToBuffer(command, image, leftRing[slot], eyeW, eyeH) }
            }
            a.renderList.preTargets["rig:left-eye-barrier"] = barrier()

            // Card B (or A again): history from the copied state when rebuilding, then the right eye, to its buffer.
            if (toB != null && !copyRings) {
                var built = 0L
                var seen = 0L
                right.renderList.preTargets["rig:seen"] = Target { _, _ -> seen = toB.frameSeenByB }
                val pass = historyPass(right, stateB, historyB, n, historyLength, historyEvery) { seen.toInt() }
                right.renderList.preTargets["rig:history-b"] = Target { command, index ->
                    if (seen > built) { pass.render(command, index); built = seen }
                }
                right.renderList.preTargets["rig:history-b-barrier"] = barrier()
            }
            val rightEye = eye(right, "right", stateB, historyB, n, historyLength, eyeW, eyeH, eyeSign = 1f, pointSize, pointBrightness, lineBrightness, defines, historyEvery, tenBit)
            rightEye.profileGpu = true
            rightEyeTarget = rightEye
            val packRight = if (tenBit) packPass(right, rightEye, eyeW, eyeH) { rightPixelsB } else null
            right.renderList.preTargets["rig:right-eye"] = Target { command, index ->
                rightEye.render(command, index)
                if (tenBit) packRight!!.render(command, index)
                else rightEye.recordColorTransferSource(command) { image -> copyImageToBuffer(command, image, rightPixelsB, eyeW, eyeH) }
                // The step this image shows, under the number the B-to-A link gives this frame of B's.
                if (toA != null) stepOfBFrame[(toA.framesA % stepOfBFrame.size).toInt()] = toB!!.frameSeenByB
            }
            right.renderList.preTargets["rig:right-eye-barrier"] = barrier()

            // Card A: which of its own eyes goes with the right eye it now has, then the composite.
            a.renderList.preTargets["rig:pair"] = Target { _, _ ->
                val step = if (toA == null) frameA.toLong()
                    else toA.frameSeenByB.let { bf -> if (bf == 0L) 0L else stepOfBFrame[(bf % stepOfBFrame.size).toInt()] }
                val slot = (step % LEFT_RING).toInt()
                pairedExactly = step > 0 && leftRingStep[slot].toLong() == step
                compositeStep = step
                leftSlot = if (pairedExactly) slot else frameA % LEFT_RING
            }
            val left = { leftRing[leftSlot] }
            // 10-bit pixels are sRGB-encoded: straight out to a 10-bit swapchain, decoded for an sRGB one.
            val decode = { tenBit && a.swapChain.surfaceFormat.imageFormat !in TEN_BIT_FORMATS }
            if (outputs.isNotEmpty()) report(wall(a, left, { rightPixelsA }, eyeW, eyeH, overUnder, tenBit, decode))
            else compositor(a, left, { rightPixelsA }, eyeW, eyeH, overUnder, tenBit, decode)

            // Readbacks for the last frame: both eyes as A composites them, and 32 particles' rings and trail starts on each card.
            ringReadA = hostBuffer(a, HISTORY_HEADER + SAMPLED * ringBytes)
            ringReadB = hostBuffer(right, HISTORY_HEADER + SAMPLED * ringBytes)
            leftRead = hostBuffer(a, eyeBytes)
            rightRead = hostBuffer(a, eyeBytes)
            startReadA = hostBuffer(a, SAMPLED * STATE_BYTES)
            startReadB = hostBuffer(right, SAMPLED * STATE_BYTES)
            readbacks = listOf(ringReadA, ringReadB, leftRead, rightRead, startReadA, startReadB)
            a.renderList.preTargets["rig:readback-a"] = Target { command, _ ->
                if (lastFrame) {
                    copyRings(command, historyA, ringReadA, sampledParticles, ringBytes)
                    copyParticles(command, stateA, startReadA, sampledParticles)
                    copyBuffer(command, leftRing[leftSlot], leftRead, eyeBytes)
                    copyBuffer(command, rightPixelsA, rightRead, eyeBytes)
                    hostBarrier(command)
                    headA = frameA
                }
            }
            right.renderList.preTargets["rig:readback-b"] = Target { command, _ ->
                if (!lastFrame) return@Target
                copyRings(command, historyB, ringReadB, sampledParticles, ringBytes)
                copyParticles(command, stateB, startReadB, sampledParticles)
            }
        }

        /** One frame on card A, then one on card B; every 120 frames, a report line with each direction of the link. */
        fun frame() {
            check(!closed) { "This rig is closed" }
            windowsA.first().pollEvents(); a.render()
            b?.render()
            frames++
            if (frames % 120 == 0L) {
                val now = System.nanoTime()
                val fps = 120 / ((now - tLast) / 1e9)
                tLast = now
                fun leg(name: String, l: GpuLink?, waiter: String) = l?.stats?.let {
                    "; $name %d MB in %.2f ms (%.1f GB/s), $waiter waits %.2f ms"
                        .format(it.bytesPerCopy / 1_000_000, it.meanCopyMs, it.gigabytesPerSecond, it.meanSnapshotMs)
                } ?: ""
                val eyeMs = listOf(leftEyeTarget, rightEyeTarget).map { t -> t?.gpuSample?.milliseconds?.let { "%.1f".format(it) } ?: "?" }
                status = "frame $frames: %.1f frame pairs/s".format(fps) + "; eye GPU ms: left (A) ${eyeMs[0]}, right (B) ${eyeMs[1]}" +
                    leg("A→B", toB, "A") + leg("B→A", toA, "B") +
                    (if (b != null) "; composite shows step ${frameA - compositeStep} frames old${if (pairedExactly) "" else " (not yet paired)"}" else "")
                report(status)
            }
        }

        /**
         * Draws a last frame with readbacks, then checks that card B's rings and trail starts are card
         * A's a frame earlier (the same frame with one card), that the composite paired both eyes of one
         * step, and that both eyes drew something; writes the eyes, as A composites them, to [out].
         */
        fun finish(out: File = File("build/stereo-particle-rig")): Boolean {
            lastFrame = true
            try { frame() } finally { lastFrame = false }
            a.graphQueue.waitIdle(); b?.graphQueue?.waitIdle()
            val lag = if (b != null) 1 else 0
            val (ringOk, ringReport) = compareRings(ringReadA, ringReadB, historyLength, headA, lag, historyEvery, sampledParticles)
            report(ringReport)
            val (startsOk, startsReport) = compareStarts(startReadA, startReadB, headA, lag, resetFrame)
            report(startsReport)
            report("composite: both eyes of step $compositeStep at A's frame $headA (${headA - compositeStep} frames old), " +
                if (pairedExactly) "paired exactly" else "NOT paired")
            out.mkdirs()
            savePng(leftRead, eyeW, eyeH, File(out, "left.png"), tenBit)
            savePng(rightRead, eyeW, eyeH, File(out, "right.png"), tenBit)
            val lit = litFraction(leftRead, eyeBytes, tenBit) to litFraction(rightRead, eyeBytes, tenBit)
            report("$frames frame pairs; eyes written to ${out.absolutePath}: left %.1f%% lit, right %.1f%% lit".format(lit.first * 100, lit.second * 100))
            return ringOk && startsOk && pairedExactly && lit.first > 0.001 && lit.second > 0.001
        }

        override fun close() {
            if (closed) return
            closed = true
            runCatching { a.graphQueue.waitIdle() }; runCatching { b?.graphQueue?.waitIdle() }
            readbacks.forEach { runCatching { it.cleanup() } }
            runCatching { b?.cleanup() }; runCatching { a.cleanup() }
            runCatching { windowB?.cleanup() }; windowsA.forEach { runCatching { it.cleanup() } }
        }
    }

    /**
     * A window at `x,y,w,h` in desktop pixels when [placement] gives one (borderless when asked:
     * the output window covers its displays exactly), otherwise Field's default window.
     */
    private fun placedWindow(title: String, placement: String?, borderless: Boolean): Window {
        val r = placement?.split(",")?.map { it.trim().toDouble() }?.takeIf { it.size == 4 }
            ?: return Window(title)
        val w = Window(title, initialDimensions = afield.app.protocol.Rect(r[0], r[1], r[2], r[3]))
        if (borderless) {
            val x11 = runCatching { org.lwjgl.glfw.GLFW.glfwGetPlatform() == org.lwjgl.glfw.GLFW.GLFW_PLATFORM_X11 }.getOrDefault(false)
            if (x11) {
                // Straight out of the window manager: anything asked of it first (undecorate, move,
                // resize) lets it fit the window to one monitor, and the swapchain would follow.
                w.bypassWindowManager(r[0].toInt(), r[1].toInt(), r[2].toInt(), r[3].toInt())
            } else {
                org.lwjgl.glfw.GLFW.glfwSetWindowAttrib(w.windowHandle, org.lwjgl.glfw.GLFW.GLFW_DECORATED, org.lwjgl.glfw.GLFW.GLFW_FALSE)
                org.lwjgl.glfw.GLFW.glfwSetWindowPos(w.windowHandle, r[0].toInt(), r[1].toInt())
                org.lwjgl.glfw.GLFW.glfwSetWindowSize(w.windowHandle, r[2].toInt(), r[3].toInt())
            }
        }
        return w
    }

    private fun storage(r: Renderer, bytes: Long) = VulkanBuffer(r, bytes,
        VK_BUFFER_USAGE_STORAGE_BUFFER_BIT or VK_BUFFER_USAGE_TRANSFER_SRC_BIT or VK_BUFFER_USAGE_TRANSFER_DST_BIT or VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT,
        VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT, needsDeviceAddress = true)

    private val bounds = Rectanglef(0f, 0f, 0f, 0f)

    // A shader with [defines] (`#define` lines) after its #version line.
    private fun withDefines(source: String, defines: String) = if (defines.isEmpty()) source else source.replaceFirst("\n", "\n$defines")

    private fun physicsPass(r: Renderer, state: VulkanBuffer, n: Int, respawn: Float, frame: () -> Int, resetFrame: () -> Int, defines: String): Target {
        val module = ComputeModule(parameters(r) { name = "rig-physics"; compute = withDefines(PHYSICS, defines) }).pointer()
        ComputeMesh(r, module).apply {
            x = (n + 255) / 256; y = 1; z = 1
            push.bind("state") { state }
            push.bind("count") { n }
            push.bind("frame") { frame() }
            push.bind("dt") { 1f / 60f }
            push.bind("damping") { 0.985f }
            push.bind("noiseScale") { 0.9f }
            push.bind("strength") { 6f }
            push.bind("respawn") { respawn }
            push.bind("resetFrame") { resetFrame() }
            module.current.meshes["rig-physics"] = this
        }
        return Target { command, _ -> module.render(command, bounds) }
    }

    private fun historyPass(r: Renderer, state: VulkanBuffer, history: VulkanBuffer, n: Int, length: Int, every: Int, frame: () -> Int): Target {
        val module = ComputeModule(parameters(r) { name = "rig-history-${r.physicalDevice.enumerationIndex}"; compute = HISTORY }).pointer()
        ComputeMesh(r, module).apply {
            x = (n + 255) / 256; y = 1; z = 1
            push.bind("state") { state }
            push.bind("history") { history }
            push.bind("count") { n }
            push.bind("frame") { frame() }
            push.bind("len") { length }
            push.bind("every") { every }
            module.current.meshes["rig-history"] = this
        }
        return Target { command, _ -> module.render(command, bounds) }
    }

    /** One eye: a texture with trails (`LINES`) and point sprites drawn into it, additively. */
    private fun eye(r: Renderer, which: String, state: VulkanBuffer, history: VulkanBuffer, n: Int, length: Int,
                    w: Int, h: Int, eyeSign: Float, pointSize: Float, pointBrightness: Float, lineBrightness: Float, defines: String,
                    historyEvery: Int, float16: Boolean): RenderToTexture {
        val rtt = RenderToTexture(r) {
            width = w; height = h
            format = if (float16) VK_FORMAT_R16G16B16A16_SFLOAT else VK_FORMAT_R8G8B8A8_UNORM
            useDepth = false
            clearFirst = true
            clearColor = vec(0.0, 0.0, 0.0, 1.0)
            colorTransferSrc = true
        }
        rtt.setDefaultSampler()
        fun additive(p: afield.graphics.render.Parameters) = p.apply {
            depthTest = false
            blend = true
            srcColor = VK_BLEND_FACTOR_SRC_ALPHA; dstColor = VK_BLEND_FACTOR_ONE; colorBlendOp = VK_BLEND_OP_ADD
            srcAlpha = VK_BLEND_FACTOR_ONE; dstAlpha = VK_BLEND_FACTOR_ONE; alphaBlendOp = VK_BLEND_OP_ADD
        }
        val camera: Mesh.() -> Unit = {
            push.bind("eyeSign") { eyeSign }
            push.bind("aspect") { w / h.toFloat() }
            push.bind("count") { n }
        }
        val trails = Module(additive(parameters(r) {
            name = "rig-trails-$which"; +rtt; primitiveType = lines; vertex = withDefines(TRAIL_VERTEX, defines); fragment = COLOR_FRAGMENT
        })).pointer()
        Mesh(r, trails).apply {
            resize(n * length * 2, 0, trails)
            push.bind("history") { history }
            push.bind("state") { state }
            push.bind("brightness") { lineBrightness }
            push.bind("every") { historyEvery }
            camera()
            trails.current.meshes["rig-trails"] = this
        }
        val sprites = Module(additive(parameters(r) {
            name = "rig-sprites-$which"; +rtt; primitiveType = points; vertex = withDefines(SPRITE_VERTEX, defines); fragment = SPRITE_FRAGMENT
        })).pointer()
        Mesh(r, sprites).apply {
            resize(n, 0, sprites)
            push.bind("state") { state }
            push.bind("pointSize") { pointSize }
            push.bind("brightness") { pointBrightness }
            camera()
            sprites.current.meshes["rig-sprites"] = this
        }
        rtt += "trails" to trails
        rtt += "sprites" to sprites
        return rtt
    }

    /**
     * The window: both eyes from their pixels on card A (its own eye from the ring, card B's as it
     * arrived), side by side or, with [overUnder], left above right.
     */
    private fun compositor(r: Renderer, leftPixels: () -> VulkanBuffer, rightPixels: () -> VulkanBuffer, w: Int, h: Int, overUnder: Boolean,
                           packed10: Boolean = false, decode: () -> Boolean = { false }) {
        val module = Module(parameters(r) {
            name = "rig-compositor"
            depthTest = false
            vertex = FULLSCREEN_VERTEX
            fragment = COMPOSITOR_FRAGMENT
        }).pointer()
        Mesh(r, module).apply {
            resize(3, 0, module)
            push.bind("left") { leftPixels() }
            push.bind("right") { rightPixels() }
            push.bind("width") { w }
            push.bind("height") { h }
            push.bind("overUnder") { if (overUnder) 1 else 0 }
            push.bind("packed10") { if (packed10) 1 else 0 }
            push.bind("decode") { if (decode()) 1 else 0 }
            module.current.meshes["rig-compositor"] = this
        }
        r.renderList += "rig-compositor" to module
    }

    /**
     * Card A's outputs as one wall: both eyes are composited (side by side, or over-under) into one
     * texture as wide as all the outputs together, before any output draws, and each output then
     * shows its own slice of it, pixel for pixel. The composite happens in the first window's frame,
     * where the link's own waits cover card B's returned eye; the outputs read only card A's texture.
     */
    private fun wall(r: Renderer, leftPixels: () -> VulkanBuffer, rightPixels: () -> VulkanBuffer, w: Int, h: Int, overUnder: Boolean,
                     packed10: Boolean = false, decode: () -> Boolean = { false }): String {
        val extents = r.windows.indices.map { i -> r.windowContext(i).swapChain.swapChainExtent.let { it.width() to it.height() } }
        val wallW = extents.sumOf { it.first }
        val wallH = extents.maxOf { it.second }
        val wall = RenderToTexture(r) {
            width = wallW; height = wallH
            format = VK_FORMAT_R8G8B8A8_UNORM
            useDepth = false
            clearFirst = true
            clearColor = vec(0.0, 0.0, 0.0, 1.0)
        }
        wall.setDefaultSampler(anisotropyEnable = false, filter = VK_FILTER_NEAREST)
        val composite = Module(parameters(r) {
            name = "rig-wall-composite"; +wall
            depthTest = false
            vertex = FULLSCREEN_VERTEX
            fragment = COMPOSITOR_FRAGMENT
        }).pointer()
        Mesh(r, composite).apply {
            resize(3, 0, composite)
            push.bind("left") { leftPixels() }
            push.bind("right") { rightPixels() }
            push.bind("width") { w }
            push.bind("height") { h }
            push.bind("overUnder") { if (overUnder) 1 else 0 }
            push.bind("packed10") { if (packed10) 1 else 0 }
            push.bind("decode") { if (decode()) 1 else 0 }
            composite.current.meshes["rig-wall-composite"] = this
        }
        wall += "composite" to composite
        r.renderList.preTargets["rig:wall"] = wall
        r.renderList.preTargets["rig:wall-barrier"] = barrier()
        var x0 = 0
        extents.forEachIndexed { i, (ew, _) ->
            val left = x0
            val slice = Module(parameters(r) {
                name = "rig-slice-$i"
                depthTest = false
                vertex = FULLSCREEN_VERTEX
                fragment = SLICE_FRAGMENT
                textures("wall" to wall)
            }).pointer()
            Mesh(r, slice).apply {
                resize(3, 0, slice)
                push.bind("x0") { left }
                slice.current.meshes["rig-slice-$i"] = this
            }
            r.renderTargetFor(i) += "rig-slice" to slice
            x0 += ew
        }
        return "wall ${wallW}x$wallH over ${extents.size} outputs (" + r.windows.indices.joinToString(", ") { i ->
            val sc = r.windowContext(i).swapChain
            "${extents[i].first}x${extents[i].second}, present barrier ${sc.presentBarrierEnabled}"
        } + "), eyes ${if (overUnder) "over-under" else "side by side"}"
    }

    private val TEN_BIT_FORMATS = setOf(VK_FORMAT_A2B10G10R10_UNORM_PACK32, VK_FORMAT_A2R10G10B10_UNORM_PACK32)

    /** Packs [eye] into the buffer [dst] gives, as 10:10:10:2 sRGB-encoded pixels. */
    private fun packPass(r: Renderer, eye: RenderToTexture, w: Int, h: Int, dst: () -> VulkanBuffer): Target {
        val module = ComputeModule(parameters(r) {
            name = "rig-pack-${r.physicalDevice.enumerationIndex}"
            compute = PACK
            textures("eye" to eye)
        }).pointer()
        ComputeMesh(r, module).apply {
            x = (w + 15) / 16; y = (h + 15) / 16; z = 1
            push.bind("pixels") { dst() }
            push.bind("width") { w }
            push.bind("height") { h }
            module.current.meshes["rig-pack"] = this
        }
        return Target { command, _ -> module.render(command, bounds) }
    }

    private fun barrier() = Target { command, _ ->
        MemoryStack.stackPush().use { s ->
            val all = VkMemoryBarrier.calloc(1, s).`sType$Default`()
                .srcAccessMask(VK_ACCESS_SHADER_WRITE_BIT or VK_ACCESS_TRANSFER_WRITE_BIT or VK_ACCESS_COLOR_ATTACHMENT_WRITE_BIT)
                .dstAccessMask(VK_ACCESS_SHADER_READ_BIT or VK_ACCESS_SHADER_WRITE_BIT or VK_ACCESS_TRANSFER_READ_BIT or VK_ACCESS_TRANSFER_WRITE_BIT)
            vkCmdPipelineBarrier(command.vkCommandBuffer, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, VK_PIPELINE_STAGE_ALL_COMMANDS_BIT, 0, all, null, null)
        }
    }

    private fun hostBarrier(command: CommandBuffer) = MemoryStack.stackPush().use { s ->
        val toHost = VkMemoryBarrier.calloc(1, s).`sType$Default`().srcAccessMask(VK_ACCESS_TRANSFER_WRITE_BIT).dstAccessMask(VK_ACCESS_HOST_READ_BIT)
        vkCmdPipelineBarrier(command.vkCommandBuffer, VK_PIPELINE_STAGE_TRANSFER_BIT, VK_PIPELINE_STAGE_HOST_BIT, 0, toHost, null, null)
    }

    private fun hostBuffer(r: Renderer, bytes: Long) = VulkanBuffer(r, bytes, VK_BUFFER_USAGE_TRANSFER_DST_BIT,
        VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT or VK_MEMORY_PROPERTY_HOST_COHERENT_BIT)

    private fun copyImageToBuffer(command: CommandBuffer, image: Long, dst: VulkanBuffer, w: Int, h: Int) = MemoryStack.stackPush().use { s ->
        val region = VkBufferImageCopy.calloc(1, s)
        region[0].bufferOffset(0).bufferRowLength(0).bufferImageHeight(0)
        region[0].imageSubresource().aspectMask(VK_IMAGE_ASPECT_COLOR_BIT).mipLevel(0).baseArrayLayer(0).layerCount(1)
        region[0].imageExtent().set(w, h, 1)
        vkCmdCopyImageToBuffer(command.vkCommandBuffer, image, vkLayout(VK_IMAGE_LAYOUT_TRANSFER_SRC_OPTIMAL), dst.buffer, region)
    }

    private fun copyBuffer(command: CommandBuffer, src: VulkanBuffer, dst: VulkanBuffer, bytes: Long) = MemoryStack.stackPush().use { s ->
        vkCmdCopyBuffer(command.vkCommandBuffer, src.buffer, dst.buffer, VkBufferCopy.calloc(1, s).also { it[0].srcOffset(0).dstOffset(0).size(bytes) })
    }

    // The header, then each sampled particle's whole ring.
    // Each sampled particle's two vec4s: position, and previous position with the trail start in w.
    private fun copyParticles(command: CommandBuffer, state: VulkanBuffer, dst: VulkanBuffer, particles: List<Int>) =
        MemoryStack.stackPush().use { s ->
            val regions = VkBufferCopy.calloc(particles.size, s)
            particles.forEachIndexed { i, p -> regions[i].srcOffset(p * STATE_BYTES).dstOffset(i * STATE_BYTES).size(STATE_BYTES) }
            vkCmdCopyBuffer(command.vkCommandBuffer, state.buffer, dst.buffer, regions)
            hostBarrier(command)
        }

    /**
     * Card B's trail starts are card A's a frame earlier: equal, except a particle A teleported in
     * its newest frame (start = that frame), which B has not been sent yet. After a reset, every start
     * is at least the reset frame.
     */
    private fun compareStarts(ra: VulkanBuffer, rb: VulkanBuffer, frameA: Int, lag: Int, resetFrame: Int): Pair<Boolean, String> {
        val wa = MemoryUtil.memIntBuffer(ra.map(), (ra.requestedSize / 4).toInt())
        val wb = MemoryUtil.memIntBuffer(rb.map(), (rb.requestedSize / 4).toInt())
        val startsA = (0 until SAMPLED).map { wa[it * 8 + 7] }
        val startsB = (0 until SAMPLED).map { wb[it * 8 + 7] }
        val newest = startsA.indices.count { startsA[it] == frameA && lag > 0 }
        val differ = startsA.indices.count { startsA[it] != startsB[it] && !(lag > 0 && startsA[it] == frameA) }
        val teleported = startsA.count { it > maxOf(1, resetFrame) }
        val belowReset = if (resetFrame > 0) startsA.count { it < resetFrame } else 0
        val ok = differ == 0 && belowReset == 0
        return ok to "trail starts: $teleported of $SAMPLED sampled particles teleported since " +
            (if (resetFrame > 0) "the reset at frame $resetFrame" else "the start") + ", $newest in A's newest frame; " +
            "$differ differ between the cards" + (if (resetFrame > 0) ", $belowReset start before the reset" else "")
    }

    private fun copyRings(command: CommandBuffer, history: VulkanBuffer, dst: VulkanBuffer, particles: List<Int>, ringBytes: Long) =
        MemoryStack.stackPush().use { s ->
            val regions = VkBufferCopy.calloc(particles.size + 1, s)
            regions[0].srcOffset(0).dstOffset(0).size(HISTORY_HEADER)
            particles.forEachIndexed { i, p ->
                regions[i + 1].srcOffset(HISTORY_HEADER + p * ringBytes).dstOffset(HISTORY_HEADER + i * ringBytes).size(ringBytes)
            }
            vkCmdCopyBuffer(command.vkCommandBuffer, history.buffer, dst.buffer, regions)
            hostBarrier(command)
        }

    /** B's header says it is [lag] frames behind A's, and every ring slot but the one A wrote since holds the same bits. */
    private fun compareRings(ra: VulkanBuffer, rb: VulkanBuffer, length: Int, frameA: Int, lag: Int, every: Int = 1,
                             particles: List<Int> = emptyList()): Pair<Boolean, String> {
        val wa = MemoryUtil.memIntBuffer(ra.map(), (ra.requestedSize / 4).toInt())
        val wb = MemoryUtil.memIntBuffer(rb.map(), (rb.requestedSize / 4).toInt())
        val headerA = (0 until 4).map { wa[it] }
        val headerB = (0 until 4).map { wb[it] }
        // The slot card A wrote in its newest frame, for a particle whose phase that frame was; B has not seen it yet.
        fun skip(p: Int) = if (lag == 0 || (particles.getOrElse(p) { 0 } % every) != frameA % every) -1 else (frameA / every) % length
        var compared = 0
        var differ = 0
        for (p in 0 until SAMPLED) for (slot in 0 until length) {
            if (slot == skip(p)) continue
            val base = 4 + (p * length + slot) * 4
            compared++
            if ((0 until 3).any { wa[base + it] != wb[base + it] }) differ++
        }
        val headersOk = headerA[2] == frameA && headerB[2] == frameA - lag && headerB[3] == length
        val ok = headersOk && differ == 0 && compared > 0
        return ok to "history rings: A header ${headerA} (frame $frameA), B header ${headerB}; " +
            "$compared ring points compared, $differ differ" + if (ok) "" else " (expected B $lag frame(s) behind A)"
    }

    private fun litFraction(buf: VulkanBuffer, bytes: Long, packed10: Boolean = false): Double {
        val px = MemoryUtil.memIntBuffer(buf.map(), (bytes / 4).toInt())
        val colour = if (packed10) 0x3fffffff else 0xffffff
        var lit = 0
        for (i in 0 until px.capacity()) if ((px[i] and colour) != 0) lit++
        return lit.toDouble() / px.capacity()
    }

    private fun savePng(buf: VulkanBuffer, w: Int, h: Int, file: File, packed10: Boolean = false) {
        val px = MemoryUtil.memIntBuffer(buf.map(), w * h)
        saveRgbPng(file, w, h) { x, y ->
            val v = px[y * w + x]
            if (packed10) (((v shr 2) and 0xff) shl 16) or (((v shr 12) and 0xff) shl 8) or ((v shr 22) and 0xff)
            else ((v and 0xff) shl 16) or (v and 0xff00) or ((v shr 16) and 0xff)
        }
    }

    // ---- shaders ----

    private const val NOISE = """
vec3 hash3(vec3 p) {
    p = vec3(dot(p, vec3(127.1, 311.7, 74.7)), dot(p, vec3(269.5, 183.3, 246.1)), dot(p, vec3(113.5, 271.9, 124.6)));
    return -1.0 + 2.0 * fract(sin(p) * 43758.5453123);
}
// 3D gradient (Perlin) noise, quintic fade
float gnoise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    vec3 u = f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
    return mix(mix(mix(dot(hash3(i), f), dot(hash3(i + vec3(1, 0, 0)), f - vec3(1, 0, 0)), u.x),
                   mix(dot(hash3(i + vec3(0, 1, 0)), f - vec3(0, 1, 0)), dot(hash3(i + vec3(1, 1, 0)), f - vec3(1, 1, 0)), u.x), u.y),
               mix(mix(dot(hash3(i + vec3(0, 0, 1)), f - vec3(0, 0, 1)), dot(hash3(i + vec3(1, 0, 1)), f - vec3(1, 0, 1)), u.x),
                   mix(dot(hash3(i + vec3(0, 1, 1)), f - vec3(0, 1, 1)), dot(hash3(i + vec3(1, 1, 1)), f - vec3(1, 1, 1)), u.x), u.y), u.z);
}
"""

    // The domain: an ellipsoid five units wide, one high and one deep, to fill a 6:1 eye.
    private const val DOMAIN = "const vec3 DOMAIN = vec3(5.0, 1.0, 1.0);"

    private const val PHYSICS = """#version 460
#extension GL_EXT_buffer_reference : require
layout(local_size_x = 256) in;
layout(std430, buffer_reference) buffer State { vec4 s[]; };
layout(push_constant) uniform P { State state; uint count; uint frame; float dt; float damping; float noiseScale; float strength; float respawn; uint resetFrame; } pc;
$NOISE
$DOMAIN
#ifdef ODS
// A ring around the viewer: radius RING_R, RING_W deep and RING_H high each way.
vec3 seedPoint(vec3 r) {
    float angle = r.x * 3.14159265, radius = RING_R + r.y * RING_W * 0.9;
    return vec3(sin(angle) * radius, r.z * RING_H * 0.9, -cos(angle) * radius);
}
vec3 contain(vec3 p) {
    vec2 outward = p.xz / max(length(p.xz), 1e-4);
    float radial = length(p.xz) - RING_R;
    vec3 back = vec3(0.0);
    if (abs(radial) > RING_W) back -= vec3(outward.x, 0.0, outward.y) * (radial - sign(radial) * RING_W);
    if (abs(p.y) > RING_H) back.y -= p.y - sign(p.y) * RING_H;
    return back * 40.0;
}
#else
// The ellipsoid in front of the flat camera.
vec3 seedPoint(vec3 r) { return r * DOMAIN * 0.9; }
vec3 contain(vec3 p) {
    float out_ = length(p / DOMAIN) - 1.0;
    return out_ > 0.0 ? -normalize(p / (DOMAIN * DOMAIN)) * out_ * 40.0 : vec3(0.0);
}
#endif
// An integer hash (lowbias32): an even roll per particle and frame.
uint mix32(uint x) { x ^= x >> 16; x *= 0x7feb352du; x ^= x >> 15; x *= 0x846ca68bu; x ^= x >> 16; return x; }
// The second vec4 is the previous position, and in w (as uint bits) the frame this particle's trail
// starts at: the history before it is not this particle's. It crosses to card B with the rest of the
// state, so B's rebuilt rings and drawn trails restart on exactly the frame A's do.
void main() {
    uint i = gl_GlobalInvocationID.x;
    if (i >= pc.count) return;
    if (pc.frame <= 1u) {
        // Seed inside the domain from the particle's index.
        vec3 p = seedPoint(hash3(vec3(float(i) * 0.013, float(i % 977u) * 0.17, 3.7)));
        pc.state.s[2u * i] = vec4(p, 1.0);
        pc.state.s[2u * i + 1u] = vec4(p, uintBitsToFloat(pc.frame));
        return;
    }
    // Teleport: a fraction of the particles jump somewhere new each frame, with no velocity and a new trail.
    float roll = float(mix32(i * 0x9E3779B9u ^ mix32(pc.frame))) / 4294967296.0;
    if (roll < pc.respawn) {
        vec3 np = seedPoint(hash3(vec3(float(i) * 0.013, float(pc.frame) * 0.71, 9.1)));
        pc.state.s[2u * i] = vec4(np, 1.0);
        pc.state.s[2u * i + 1u] = vec4(np, uintBitsToFloat(pc.frame));
        return;
    }
    vec3 p = pc.state.s[2u * i].xyz;
    vec4 prev4 = pc.state.s[2u * i + 1u];
    vec3 prev = prev4.xyz;
    // resetFrame restarts every trail from that frame on.
    uint start = max(floatBitsToUint(prev4.w), pc.resetFrame);
    float t = float(pc.frame) * pc.dt * 0.2;
    vec3 q = p * pc.noiseScale;
    vec3 a = vec3(gnoise(q + vec3(0.0, 0.0, t)), gnoise(q + vec3(31.4, 0.0, t)), gnoise(q + vec3(0.0, 47.2, t))) * pc.strength;
    // A soft wall: pull back in, harder the further outside the domain.
    a += contain(p);
    vec3 next = p + (p - prev) * pc.damping + a * pc.dt * pc.dt;
    pc.state.s[2u * i] = vec4(next, 1.0);
    pc.state.s[2u * i + 1u] = vec4(p, uintBitsToFloat(start));
}
"""

    private const val HISTORY = """#version 460
#extension GL_EXT_buffer_reference : require
layout(local_size_x = 256) in;
layout(std430, buffer_reference) buffer State { vec4 s[]; };
layout(std430, buffer_reference) buffer History { uint head; uint filled; uint frame; uint len; vec4 p[]; };
layout(push_constant) uniform P { State state; History history; uint count; uint frame; uint len; uint every; } pc;
void main() {
    uint i = gl_GlobalInvocationID.x;
    // A point every `every` frames, strobed: particle i takes its point on the frames where
    // frame % every == i % every, so the trails do not all step on the same frame. The slot and the
    // header come from the frame number, not from a read, so card B's rebuilt rings match card A's.
    uint point = pc.frame / pc.every;
    uint head = point % pc.len;
    if (i == 0u) {
        pc.history.head = head;
        pc.history.filled = min(point + 1u, pc.len);
        pc.history.frame = pc.frame;
        pc.history.len = pc.len;
    }
    if (i >= pc.count || pc.frame % pc.every != i % pc.every) return;
    pc.history.p[i * pc.len + head] = vec4(pc.state.s[2u * i].xyz, 1.0);
}
"""

    // camera=ods: omnidirectional (push-broom) stereo on a cylinder. Otherwise two parallel cameras,
    // 0.06 apart, converging on z = 0 by shifting the image.
    private const val PROJECT = """
$DOMAIN
#ifdef ODS
// x is 360 degrees of azimuth around the vertical axis (0 = straight ahead, -z; the wrap point is
// directly behind), each column seen by an eye on a circle of radius HALF_IPD looking along it:
// left eye at phi + asin(r/d), right eye at phi - asin(r/d). y is the cylinder's perspective, scaled
// so the eye's height is what its aspect gives (12816 x 2048: about 53 degrees).
vec4 project(vec3 p, float eyeSign, float aspect) {
    const float PI = 3.14159265;
    float d = max(length(p.xz), HALF_IPD * 1.001);
    float theta = atan(p.x, -p.z) - eyeSign * asin(HALF_IPD / d);
    theta = mod(theta + PI, 2.0 * PI) - PI;
    float rho = sqrt(d * d - HALF_IPD * HALF_IPD);
    return vec4(theta / PI, -p.y * aspect / (rho * PI), 0.5, 1.0);
}
#else
vec4 project(vec3 p, float eyeSign, float aspect) {
    const float distance = 2.6, f = 2.1, separation = 0.06;
    vec3 v = p - vec3(eyeSign * separation * 0.5, 0.0, distance);
    float z = max(-v.z, 0.05);
    float x = v.x * f / (z * aspect) + eyeSign * f * separation * 0.5 / (distance * aspect);
    return vec4(x * aspect / DOMAIN.x * 1.2, -v.y * f / z, 0.5, 1.0);
}
#endif
"""

    // A particle's trail: its current position, then its ring from the newest point back, as LINES.
    private const val TRAIL_VERTEX = """#version 460
#extension GL_EXT_buffer_reference : require
layout(std430, buffer_reference) buffer State { vec4 s[]; };
layout(std430, buffer_reference) buffer History { uint head; uint filled; uint frame; uint len; vec4 p[]; };
layout(push_constant) uniform P { History history; State state; float brightness; float eyeSign; float aspect; uint count; uint every; } pc;
layout(location = 0) out vec4 color;
$PROJECT
// The frame this particle last took a ring point on: its phase is particle % every.
uint lastPointFrame(uint particle) {
    uint f = pc.history.frame;
    return f - (f + pc.every - particle % pc.every) % pc.every;
}
// Point a of the trail: 0 is where the particle is now, 1 its ring's newest point, and so on back.
vec3 trailPoint(uint particle, uint a) {
    if (a == 0u) return pc.state.s[2u * particle].xyz;
    uint len = pc.history.len;
    uint point = lastPointFrame(particle) / pc.every - (a - 1u);
    return pc.history.p[particle * len + point % len].xyz;
}
void main() {
    uint len = pc.history.len;
    uint perParticle = len * 2u;
    uint particle = uint(gl_VertexIndex) / perParticle;
    uint k = uint(gl_VertexIndex) % perParticle;
    uint segment = k / 2u;           // 0 is the newest
    uint a = segment + (k & 1u);     // this end's point along the trail
    // How much of this particle's ring is its own: the points taken since its trail last started (a
    // teleport, a reset), plus where it is now.
    uint start = particle < pc.count ? floatBitsToUint(pc.state.s[2u * particle + 1u].w) : 0u;
    uint phase = particle % pc.every;
    uint last = particle < pc.count ? lastPointFrame(particle) : 0u;              // its newest point's frame
    uint firstFrame = start + (phase + pc.every - start % pc.every) % pc.every;    // its first point at or after the start
    uint own = last >= firstFrame ? min((last - firstFrame) / pc.every + 1u, pc.history.len) : 0u;
    if (particle >= pc.count || segment >= own) { gl_Position = vec4(2.0, 2.0, 2.0, 1.0); color = vec4(0.0); return; }
    gl_Position = project(trailPoint(particle, a), pc.eyeSign, pc.aspect);
#ifdef ODS
    // A segment across the wrap point: put its older end on the newer end's side, past the edge.
    if ((k & 1u) == 1u) {
        float xn = project(trailPoint(particle, a - 1u), pc.eyeSign, pc.aspect).x;
        if (gl_Position.x - xn > 1.0) gl_Position.x -= 2.0; else if (gl_Position.x - xn < -1.0) gl_Position.x += 2.0;
    }
#endif
    float fade = 1.0 - float(a) / float(len + 1u);
    color = vec4(vec3(0.25, 0.55, 1.0) * fade, pc.brightness * fade);
}
"""

    private const val COLOR_FRAGMENT = """#version 460
layout(location = 0) in vec4 color;
layout(location = 0) out vec4 outColor;
void main() { outColor = color; }
"""

    private const val SPRITE_VERTEX = """#version 460
#extension GL_EXT_buffer_reference : require
layout(std430, buffer_reference) buffer State { vec4 s[]; };
layout(push_constant) uniform P { State state; float pointSize; float brightness; float eyeSign; float aspect; uint count; } pc;
layout(location = 0) out vec4 color;
$PROJECT
void main() {
    uint i = uint(gl_VertexIndex);
    vec3 p = pc.state.s[2u * i].xyz;
    vec3 v = p - pc.state.s[2u * i + 1u].xyz;
    gl_Position = project(p, pc.eyeSign, pc.aspect);
    gl_PointSize = pc.pointSize;
    float speed = clamp(length(v) * 60.0, 0.0, 1.0);
    color = vec4(mix(vec3(1.0, 0.85, 0.6), vec3(1.0, 0.4, 0.2), speed), pc.brightness);
}
"""

    private const val SPRITE_FRAGMENT = """#version 460
layout(location = 0) in vec4 color;
layout(location = 0) out vec4 outColor;
void main() {
    float d = length(gl_PointCoord - vec2(0.5));
    float a = smoothstep(0.5, 0.15, d);
    if (a <= 0.0) discard;
    outColor = vec4(color.rgb, color.a * a);
}
"""

    private const val FULLSCREEN_VERTEX = """#version 460
layout(location = 0) out vec2 uv;
void main() {
    vec2 p = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    uv = p;
    gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);
}
"""

    // One output's slice of the wall, pixel for pixel.
    private const val SLICE_FRAGMENT = """#version 460
layout(push_constant) uniform P { uint x0; } pc;
layout(set = 0, binding = 0) uniform sampler2D wall;
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 outColor;
void main() {
    outColor = vec4(texelFetch(wall, ivec2(int(pc.x0) + int(gl_FragCoord.x), int(gl_FragCoord.y)), 0).rgb, 1.0);
}
"""

    private const val COMPOSITOR_FRAGMENT = """#version 460
#extension GL_EXT_buffer_reference : require
layout(std430, buffer_reference) buffer Pixels { uint px[]; };
layout(push_constant) uniform P { Pixels left; Pixels right; uint width; uint height; uint overUnder; uint packed10; uint decode; } pc;
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 outColor;
// RGBA8 (linear, for an sRGB swapchain to encode), or 10:10:10:2 holding sRGB-encoded values.
vec3 unpack(uint px) {
    return pc.packed10 == 1u ? vec3(px & 1023u, (px >> 10) & 1023u, (px >> 20) & 1023u) / 1023.0 : unpackUnorm4x8(px).rgb;
}
vec3 srgbDecode(vec3 c) { return mix(c / 12.92, pow((c + 0.055) / 1.055, vec3(2.4)), step(0.04045, c)); }
void main() {
    // Which eye this pixel shows, and where in that eye: left half / right half, or top / bottom.
    bool leftEye = pc.overUnder == 1u ? uv.y < 0.5 : uv.x < 0.5;
    vec2 e = pc.overUnder == 1u ? vec2(uv.x, fract(uv.y * 2.0)) : vec2(fract(uv.x * 2.0), uv.y);
    uvec2 q = uvec2(min(e.x, 0.9999) * float(pc.width), min(e.y, 0.9999) * float(pc.height));
    uint px = leftEye ? pc.left.px[q.y * pc.width + q.x] : pc.right.px[q.y * pc.width + q.x];
    vec3 rgb = unpack(px);
    outColor = vec4(pc.decode == 1u ? srgbDecode(rgb) : rgb, 1.0);
}

"""

    // An eye (16-bit float) to its buffer as 10:10:10:2, sRGB-encoded so the 10 bits go where the eye sees them.
    private const val PACK = """#version 460
#extension GL_EXT_buffer_reference : require
layout(local_size_x = 16, local_size_y = 16) in;
layout(std430, buffer_reference) buffer Pixels { uint px[]; };
layout(push_constant) uniform P { Pixels pixels; uint width; uint height; } pc;
layout(set = 0, binding = 0) uniform sampler2D eye;
vec3 srgbEncode(vec3 c) {
    c = clamp(c, 0.0, 1.0);
    return mix(c * 12.92, 1.055 * pow(c, vec3(1.0 / 2.4)) - 0.055, step(0.0031308, c));
}
void main() {
    uvec2 q = gl_GlobalInvocationID.xy;
    if (q.x >= pc.width || q.y >= pc.height) return;
    uvec3 u = uvec3(round(srgbEncode(texelFetch(eye, ivec2(q), 0).rgb) * 1023.0));
    pc.pixels.px[q.y * pc.width + q.x] = u.r | (u.g << 10) | (u.b << 20) | (3u << 30);
}
"""
}
