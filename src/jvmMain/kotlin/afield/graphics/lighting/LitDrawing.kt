@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.graphics.lighting

import afield.app.protocol.Rect
import afield.document.context.fromContext
import afield.graphics.render.ComputeModule
import afield.graphics.render.ComputeModulePointer
import afield.graphics.render.Module
import afield.graphics.render.ModulePointer
import afield.graphics.render.computeTask
import afield.graphics.render.fullscreenTriangle
import afield.graphics.render.parameters
import afield.graphics.render.pointer
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.Target
import afield.graphics.vulkan.buffers.FrameBufferGroup
import afield.graphics.vulkan.buffers.defaultBuffer
import afield.graphics.vulkan.device.CommandBuffer
import afield.graphics.vulkan.targets.RenderTarget
import afield.graphics.vulkan.targets.ownGpuResources
import afield.graphics.vulkan.util.WindowPointer
import afield.math.linalg.Rectanglef
import afield.math.linalg.Vec2
import afield.math.linalg.vec
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10
import org.lwjgl.vulkan.VK13.VK_ACCESS_2_MEMORY_READ_BIT
import org.lwjgl.vulkan.VK13.VK_ACCESS_2_MEMORY_WRITE_BIT
import org.lwjgl.vulkan.VK13.VK_ACCESS_2_SHADER_READ_BIT
import org.lwjgl.vulkan.VK13.VK_ACCESS_2_SHADER_WRITE_BIT
import org.lwjgl.vulkan.VK13.VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT
import org.lwjgl.vulkan.VK13.VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT
import org.lwjgl.vulkan.VK13.VK_STRUCTURE_TYPE_DEPENDENCY_INFO
import org.lwjgl.vulkan.VK13.VK_STRUCTURE_TYPE_MEMORY_BARRIER_2
import org.lwjgl.vulkan.VK13.vkCmdPipelineBarrier2
import org.lwjgl.vulkan.VkBufferCopy
import org.lwjgl.vulkan.VkDependencyInfo
import org.lwjgl.vulkan.VkMemoryBarrier2
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * A drawing lit on the GPU: [LitDrawing] sweeps a [LightScene] every time it changes, shows it in
 * the renderer's window, and hands the light back to box code. The method is described in
 * `DrawnLight.kt`.
 */

/**
 * Lights a flat drawing on the GPU, each frame it changes, and draws it in the window.
 *
 * ```kotlin
 * val light = LitDrawing(900, 600)
 * light.installInto()
 * light.draw {
 *     lamp(200, 300, radius = 14, color = vec(1.0, 0.7, 0.4), brightness = 24)
 *     wall(FLine().moveTo(450, 80).lineTo(450, 420))
 * }
 * println(light.at(700, 300).level)
 * ```
 *
 * [draw] replaces the whole drawing and may be called every frame. The work does not depend on what
 * is drawn, only on [width], [height] and [directionsPerBin]; a drawing identical to the last one,
 * under the same settings, is not lit again once [frames] sweeps of it have been averaged. [at] reads
 * the light of the last finished frame, a frame or two behind.
 *
 * Building another one with the same [name] on the same renderer replaces this one.
 *
 * @param view the rectangle of the drawing the grid covers
 * @param shader the source of the sweep, to change what it does
 */
class LitDrawing(
    /** Cells across. One cell to a window point is a good size to start from. */
    val width: Int = 900,
    /** Cells down. */
    val height: Int = 600,
    view: Rect = Rect(0.0, 0.0, width.toDouble(), height.toDouble()),
    /** Directions in each 45° of the circle, 1 to 16. Fixed once built. */
    val directionsPerBin: Int = 8,
    /** The renderer to build on; by default the one this box runs beneath. */
    val renderer: Renderer = fromContext(),
    /** Names the buffers and modules, so two drawings can share a renderer. */
    val name: String = "light",
    /** Columns the light crosses in one dispatch, 1 to 32. Fewer means more, smaller dispatches; see [sweepShader]. */
    val block: Int = SWEEP_BLOCK,
    shader: String = sweepShader(directionsPerBin, block),
) : Target, AutoCloseable {

    /** The drawing. [draw] is the usual way to change it; after changing it by hand, call [publish]. */
    val scene = LightScene(width, height, view)

    /** Multiplies the light before it is shown. */
    @Volatile
    var exposure: Double = 1.0

    /**
     * How many directions the light spreads over in crossing the drawing; 0 turns the blur off. See [sweepLight].
     * It hides streaks at the price of washed-out shadows, so it is for when [frames] is 1.
     */
    @Volatile
    var softness: Double = 0.0

    /**
     * How many frames of light are averaged into the picture, 1 to 8. Each frame sweeps directions
     * that lie between those of the others, so 8 directions over 4 frames show no more streaks than
     * 32 would, at the cost of 8. What it takes in exchange is time: when the drawing moves, its light
     * trails by up to `frames - 1` frames. 1 turns the averaging off.
     */
    @Volatile
    var frames: Int = 4

    /**
     * How far directions are packed toward the edges of the bins, 0 to 1. See [SweepDirections]. It closes a gap
     * that [softness] leaves on the diagonals and opens the ones along the axes, so it goes with softness.
     */
    @Volatile
    var refinement: Double = 0.0

    /** How many times light is sent on by the surfaces it falls on. Each bounce costs another sweep. */
    @Volatile
    var bounces: Int = 0

    /** Sweep every frame even when nothing has changed, to measure what it costs. */
    @Volatile
    var always: Boolean = false

    /** How many times the drawing has been swept. */
    @Volatile
    var sweeps: Long = 0L
        private set

    private val cells = width * height
    private val longest = max(width, height)

    private val sceneBuffer = defaultBuffer(name = "${name}Scene") { size = cells * 12L }.toBuffer(renderer)
    private val directionBuffer = defaultBuffer(name = "${name}Directions") { size = MAX_LIGHT_FRAMES * directionsPerBin * 16L }.toBuffer(renderer)
    private val lines = List(2) { single("Line$it", 8L * directionsPerBin * longest * 12L) }
    // the light of the eight bins, and after it the way each travels
    private val bins = single("Bins", cells * 64L)
    private val total = single("Total", cells * 4L)
    private val bounced = single("Bounced", cells * 4L)
    private val probeWidth = (width + PROBE_STEP - 1) / PROBE_STEP
    private val probeHeight = (height + PROBE_STEP - 1) / PROBE_STEP
    // for every frame that is averaged, its light in each cell; then for every frame, five floats a probe
    private val history = single("History", MAX_LIGHT_FRAMES * (cells * 4L + probeWidth * probeHeight * 20L))
    private val probeBuffer = defaultBuffer(name = "${name}Probe") {
        size = probeWidth * probeHeight * 24L
        streamReads()
    }.toBuffer(renderer)

    private fun single(suffix: String, bytes: Long): FrameBufferGroup =
        defaultBuffer(name = "$name$suffix") { size = bytes; source(); dest() }.toBuffer(renderer)

    private val sweepModule: ComputeModulePointer = ComputeModule(parameters(renderer) {
        name = "${this@LitDrawing.name}-sweep"
        compute = shader
    }).pointer()

    private val gatherModule: ComputeModulePointer = ComputeModule(parameters(renderer) {
        name = "${this@LitDrawing.name}-gather"
        compute = GATHER_SHADER
    }).pointer()

    /** Light the drawing this many times a frame, all but the last for nothing: how the smoke test times a sweep. */
    @Volatile
    internal var repeats = 1

    // the drawing last sent to the GPU, so that the same one is not sent twice; guarded by [scene]
    private var sent: IntArray? = null
    private val waiting = AtomicReference<IntArray?>(null)
    private val spare = ConcurrentLinkedQueue<IntArray>()
    private val requests = ConcurrentLinkedQueue<CompletableFuture<LightField>>()
    private var readback: FrameBufferGroup? = null
    private var readbackFrames = 0
    private var lastSettings: List<Any>? = null
    private var source: FrameBufferGroup? = null
    private var gatherMode = 0

    // the set of directions to sweep, out of how many; and how many sweeps until the average is of one drawing
    private var frame = 0
    private var averaged = 0
    private var unsettled = 0

    @Volatile
    private var probe: FloatArray? = null

    @Volatile
    private var closed = false

    init {
        require(block in 1..32) { "a dispatch crosses 1 to 32 columns, got $block" }
        sweepModule.current.meshes["$name-sweep"] = computeTask { inside, cmd, push -> recordSweep(inside, cmd, push) }
        gatherModule.current.meshes["$name-gather"] = computeTask { inside, cmd, push -> recordGather(inside, cmd, push) }
        publish()
        ownGpuResources(renderer, "light:$name", this)
    }

    /** Clears the drawing, runs [shapes] to draw it again, and lights it on the next frame. */
    fun draw(shapes: LightScene.() -> Unit) {
        synchronized(scene) {
            scene.clear()
            scene.shapes()
        }
        publish()
    }

    /** Sends the [scene] as it stands to the GPU, for the next frame, unless it is just what was sent last. */
    fun publish() = synchronized(scene) {
        val packed = scene.packed(spare.poll() ?: IntArray(cells * 3))
        val last = sent
        if (last != null && packed.contentEquals(last)) {
            spare += packed
        } else {
            sent = last?.also { packed.copyInto(it) } ?: packed.copyOf()
            waiting.getAndSet(packed)?.let { spare += it }
        }
    }

    /**
     * The light at a point of the drawing, as of the last finished frame; dark outside the drawing
     * and before the first frame. It is interpolated between every fourth cell, leaving out cells
     * inside a shape, so it can be asked for thousands of points a frame.
     */
    fun at(x: Number, y: Number): LightSample {
        val none = LightSample(0f, 0f, 0f, vec(0.0, 0.0))
        val p = probe ?: return none
        val cx = (x.toDouble() - scene.view.x) * width / scene.view.w
        val cy = (y.toDouble() - scene.view.y) * height / scene.view.h
        if (!(cx >= 0 && cy >= 0 && cx < width && cy < height)) return none
        val gx = ((cx - PROBE_STEP / 2 - 0.5) / PROBE_STEP).coerceIn(0.0, probeWidth - 1.0)
        val gy = ((cy - PROBE_STEP / 2 - 0.5) / PROBE_STEP).coerceIn(0.0, probeHeight - 1.0)
        val x0 = floor(gx).toInt()
        val y0 = floor(gy).toInt()
        val sums = FloatArray(6)
        for (j in 0..1) for (i in 0..1) {
            val o = (min(y0 + j, probeHeight - 1) * probeWidth + min(x0 + i, probeWidth - 1)) * 6
            val weight = ((if (i == 0) 1 - (gx - x0) else gx - x0) * (if (j == 0) 1 - (gy - y0) else gy - y0)).toFloat() * (p[o + 5] + 1e-4f)
            for (c in 0 until 5) sums[c] += p[o + c] * weight
            sums[5] += weight
        }
        val k = 1 / max(sums[5], 1e-12f)
        return LightSample(sums[0] * k, sums[1] * k, sums[2] * k, vec(sums[3] * k, sums[4] * k))
    }

    /** The light at a point of the drawing. */
    fun at(p: Vec2): LightSample = at(p.x, p.y)

    /**
     * All the light, in its eight parts by direction, read back from the GPU after the next frame.
     * In a box, `await()` it inside `frames { }`.
     */
    fun snapshot(): CompletableFuture<LightField> = CompletableFuture<LightField>().also { requests += it }

    /** Shows the lit drawing in [renderTarget], fitted to the window, and starts lighting it. Returns the module that draws it. */
    fun installInto(renderTarget: RenderTarget = renderer.renderList): ModulePointer {
        check(!closed) { "$name was closed (its box ran again); make a new one" }
        renderTarget.preTargets["$name-light"] = this
        val show = Module(parameters(renderer) {
            name = "${this@LitDrawing.name}-show"
            depthTest = false
            blend = false
            vertex = SHOW_VERTEX
            fragment = SHOW_FRAGMENT
        }).pointer()
        show.current.meshes["$name-show"] = fullscreenTriangle(show).apply {
            push.bind("scene") { sceneBuffer }
            push.bind("total") { total }
            push.bind("w") { width }
            push.bind("h") { height }
            push.bind("fitX") { fit()[0] }
            push.bind("fitY") { fit()[1] }
            push.bind("exposure") { exposure.toFloat() }
        }
        renderTarget += "$name-show" to show
        installed += renderTarget to show
        return show
    }

    private val installed = ArrayList<Pair<RenderTarget, ModulePointer>>()

    // the drawing's share of the window, across and down, once letterboxed
    private fun fit(): FloatArray {
        val w = max(1, renderer.window.width).toFloat()
        val h = max(1, renderer.window.height).toFloat()
        val s = min(w / width, h / height)
        return floatArrayOf(s * width / w, s * height / h)
    }

    /** The place in the drawing under a point of a window [windowWidth] by [windowHeight], in the same units as those. */
    fun windowToDrawing(x: Number, y: Number, windowWidth: Number, windowHeight: Number): Vec2 {
        val ww = windowWidth.toDouble()
        val wh = windowHeight.toDouble()
        val s = min(ww / width, wh / height)
        val cx = (x.toDouble() - (ww - s * width) / 2) / s
        val cy = (y.toDouble() - (wh - s * height) / 2) / s
        return vec(scene.view.x + cx * scene.view.w / width, scene.view.y + cy * scene.view.h / height)
    }

    /**
     * Follows the pointer over the window: [handler] runs on every frame with the place under it in
     * the drawing and whether the left button is held.
     */
    fun onPointer(handler: (at: Vec2, down: Boolean) -> Unit): WindowPointer = WindowPointer(renderer.window, "$name-pointer") { p ->
        if (p.inside || p.down) handler(windowToDrawing(p.x, p.y, p.width, p.height), p.down)
    }

    override fun render(command: CommandBuffer, index: Int) {
        if (closed || !sweepModule.current.valid || !gatherModule.current.valid) return
        val fresh = waiting.getAndSet(null)
        if (fresh != null) {
            sceneBuffer.mapAndWrite_ints { put(0, fresh, 0, fresh.size) }
            spare += fresh
        }
        val n = frames.coerceIn(1, MAX_LIGHT_FRAMES)
        val settings = listOf<Any>(softness, refinement, bounces, n, scene.ambient.x, scene.ambient.y, scene.ambient.z)
        val wanted = requests.toList()
        if (fresh != null || settings != lastSettings) unsettled = n
        if (unsettled == 0 && !always && wanted.isEmpty()) return
        lastSettings = settings
        // with nothing yet to average with, or someone waiting for the whole answer, every frame's share at once
        val now = if (averaged != n || wanted.isNotEmpty()) n else 1
        averaged = n
        unsettled = max(0, unsettled - now)
        val directions = (0 until n).flatMap { SweepDirections(directionsPerBin, refinement, it, n).packed().asList() }.toFloatArray()
        directionBuffer.mapAndWrite { put(0, directions, 0, directions.size) }

        barrier(command, everything = true)
        val answer = if (wanted.isEmpty()) null else readbackFor(n)
        repeat(now) {
            frame = (frame + 1) % n
            repeat(repeats) { light(command) }
            if (answer != null) copyBins(command, answer, it)
        }
        if (answer != null) deliver(answer, n, wanted)
        barrier(command, everything = true)

        val slot = probeBuffer.get()
        renderer.whenCurrentGraphicsFrameComplete {
            if (closed) return@whenCurrentGraphicsFrameComplete
            val out = FloatArray(probeWidth * probeHeight * 6)
            slot.mapAndRead { get(0, out, 0, out.size) }
            probe = out
            sweeps += now
        }
    }

    private fun light(command: CommandBuffer) {
        val nothing = Rectanglef(0f, 0f, 0f, 0f)
        source = null
        repeat(bounces.coerceIn(0, 8)) {
            sweepModule.render(command, nothing)
            gatherMode = 1
            gatherModule.render(command, nothing)
            source = bounced
        }
        sweepModule.render(command, nothing)
        gatherMode = 0
        gatherModule.render(command, nothing)
    }

    private fun recordSweep(inside: ComputeModule, cmd: CommandBuffer, push: ByteBuffer) {
        val scene = sceneBuffer.getGPUAddress(cmd)
        val from = source?.getGPUAddress(cmd) ?: (scene + cells * 4L)
        val a = lines[0].getGPUAddress(cmd)
        val b = lines[1].getGPUAddress(cmd)
        val exchange = angularExchange(softness, longest, block)
        val groups = (longest + 64 - block - 1) / (64 - block)
        push.order(ByteOrder.LITTLE_ENDIAN)
        for (turn in 0 until (longest + block - 1) / block) {
            push.clear()
            push.putLong(scene).putLong(from)
            push.putLong(if (turn % 2 == 0) a else b).putLong(if (turn % 2 == 0) b else a)
            push.putLong(bins.getGPUAddress(cmd)).putLong(directionBuffer.getGPUAddress(cmd) + frame * directionsPerBin * 16L)
            push.putInt(width).putInt(height).putInt(turn * block).putInt(longest)
            push.putFloat(this.scene.ambient.x).putFloat(this.scene.ambient.y).putFloat(this.scene.ambient.z).putFloat(exchange)
            push.flip()
            VK10.vkCmdPushConstants(cmd.vkCommandBuffer, inside.pipelineLayout, VK10.VK_SHADER_STAGE_COMPUTE_BIT, 0, push)
            VK10.vkCmdDispatch(cmd.vkCommandBuffer, groups, 8, 1)
            barrier(cmd)
        }
    }

    private fun recordGather(inside: ComputeModule, cmd: CommandBuffer, push: ByteBuffer) {
        push.order(ByteOrder.LITTLE_ENDIAN)
        push.clear()
        push.putLong(sceneBuffer.getGPUAddress(cmd)).putLong(bins.getGPUAddress(cmd))
        push.putLong((if (gatherMode == 1) bounced else total).getGPUAddress(cmd)).putLong(probeBuffer.get(write = true).getGPUAddress(cmd))
        val past = history.getGPUAddress(cmd)
        push.putLong(past).putLong(past + MAX_LIGHT_FRAMES * cells * 4L)
        push.putInt(width).putInt(height).putInt(probeWidth).putInt(probeHeight).putInt(gatherMode).putInt(frame).putInt(averaged)
        push.flip()
        VK10.vkCmdPushConstants(cmd.vkCommandBuffer, inside.pipelineLayout, VK10.VK_SHADER_STAGE_COMPUTE_BIT, 0, push)
        VK10.vkCmdDispatch(cmd.vkCommandBuffer, (width + 7) / 8, (height + 7) / 8, 1)
        barrier(cmd)
    }

    // room for the bins of [n] sweeps
    private fun readbackFor(n: Int): FrameBufferGroup {
        readback?.let { old ->
            if (readbackFrames == n) return old
            renderer.whenCurrentGraphicsFrameComplete { old.buffers.forEach { it.cleanup() } }
        }
        readbackFrames = n
        return defaultBuffer(name = "${name}Readback") {
            size = n * cells * 64L
            dest()
            streamReads()
        }.toBuffer(renderer).also { readback = it }
    }

    private fun copyBins(command: CommandBuffer, into: FrameBufferGroup, place: Int) {
        barrier(command, everything = true)
        MemoryStack.stackPush().use { stack ->
            val region = VkBufferCopy.calloc(1, stack).dstOffset(place * cells * 64L).size(cells * 64L)
            VK10.vkCmdCopyBuffer(command.vkCommandBuffer, bins.get().buffer, into.get().buffer, region)
        }
        barrier(command, everything = true)
    }

    private fun deliver(from: FrameBufferGroup, n: Int, wanted: List<CompletableFuture<LightField>>) {
        val slot = from.get()
        requests.removeAll(wanted.toSet())
        renderer.whenCurrentGraphicsFrameComplete {
            val packed = List(n) { IntArray(cells * 16) }
            slot.mapAndRead_ints { packed.forEachIndexed { i, p -> get(i * p.size, p, 0, p.size) } }
            // unpacked off the render thread
            wanted.forEach { f ->
                f.completeAsync {
                    averageLight(packed.map { p ->
                        LightField(
                            width, height, scene.view,
                            FloatArray(cells * 24) { unpackLight(p[it / 3], it % 3) },
                            FloatArray(cells * 16) { java.lang.Float.float16ToFloat((p[cells * 8 + it / 2] ushr (16 * (it % 2))).toShort()) },
                        )
                    })
                }
            }
        }
    }

    // compute after compute; or, with [everything], against the frames before and the drawing after
    private fun barrier(cmd: CommandBuffer, everything: Boolean = false) {
        val stage = if (everything) VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT else VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT
        val read = if (everything) VK_ACCESS_2_MEMORY_READ_BIT else VK_ACCESS_2_SHADER_READ_BIT
        val write = if (everything) VK_ACCESS_2_MEMORY_WRITE_BIT else VK_ACCESS_2_SHADER_WRITE_BIT
        MemoryStack.stackPush().use { stack ->
            val m = VkMemoryBarrier2.calloc(1, stack)
            m[0].sType(VK_STRUCTURE_TYPE_MEMORY_BARRIER_2)
                .srcStageMask(stage).srcAccessMask(write)
                .dstStageMask(stage).dstAccessMask(read or write)
            vkCmdPipelineBarrier2(cmd.vkCommandBuffer, VkDependencyInfo.calloc(stack).sType(VK_STRUCTURE_TYPE_DEPENDENCY_INFO).pMemoryBarriers(m))
        }
    }

    /** Takes the drawing out of the window and releases its buffers once the GPU is done with them. */
    override fun close() {
        if (closed) return
        closed = true
        requests.forEach { it.cancel(false) }
        for ((t, show) in installed) {
            t.preTargets.remove("$name-light", this)
            t.modules.remove("$name-show", show)
            show.current.cleanup()
        }
        installed.clear()
        sweepModule.current.cleanup()
        gatherModule.current.cleanup()
        (listOf(sceneBuffer, directionBuffer, bins, total, bounced, history, probeBuffer) + lines + listOfNotNull(readback))
            .forEach { g -> g.buffers.forEach { it.cleanup() } }
    }

    companion object {
        /** [at] is read from one cell in every this many, across and down. */
        const val PROBE_STEP: Int = 4

        private const val PACKING = """
            float exponentOf(uint v) { return exp2(float(v >> 27) - 24.0); }
            vec3 unpackLight(uint v) { return vec3(v & 511u, (v >> 9) & 511u, (v >> 18) & 511u) * exponentOf(v); }
            uint packLight(vec3 c) {
                c = clamp(c, vec3(0.0), vec3(65408.0));
                float m = max(max(c.r, c.g), max(c.b, 1.6e-5));
                int e = max(-16, int(floor(log2(m)))) + 16;
                if (floor(m * exp2(float(24 - e)) + 0.5) >= 512.0) e++;
                uvec3 q = uvec3(floor(c * exp2(float(24 - e)) + 0.5));
                return q.r | (q.g << 9) | (q.b << 18) | (uint(e) << 27);
            }
        """

        /**
         * The sweep, for [directions] to a bin. A workgroup is 64 rows of one bin and takes
         * them across [block] columns. Light moves at most one row per column, so [block] of those
         * rows are only there to be read from, and the other `64 - block` are finished.
         */
        fun sweepShader(directions: Int, block: Int = SWEEP_BLOCK): String = """
            #version 450
            #extension GL_EXT_buffer_reference : require
            #extension GL_EXT_scalar_block_layout : require
            #define K $directions
            #define BLOCK $block
            #define ROWS ${64 - block}

            layout(local_size_x = 64) in;
            layout(buffer_reference, scalar, buffer_reference_align = 4) buffer Words { uint v[]; };
            layout(buffer_reference, scalar, buffer_reference_align = 4) buffer Line { float v[]; };
            layout(buffer_reference, scalar, buffer_reference_align = 4) buffer Directions { vec4 v[]; };
            layout(push_constant, scalar) uniform Push {
                Words scene;      // log2 of the dimming per cell
                Words source;     // brightness of the surface
                Line before;      // the light leaving the last column, [bin][direction][row]
                Line after;
                Words bins;       // the answer: average arriving light, [bin][cell], then the way it travels, [bin][cell]
                Directions directions;   // slope, length, weight
                int w; int h; int first; int stride;
                vec4 ambient;     // and the share exchanged between neighbouring directions
            } push;

            // the light in the workgroup's rows, this column's and the last's
            shared vec3 light[2][64 * K];
            $PACKING

            vec3 leaving(int bin, int k, int row) {
                int i = ((bin * K + k) * push.stride + row) * 3;
                return vec3(push.before.v[i], push.before.v[i + 1], push.before.v[i + 2]);
            }

            void main() {
                int bin = int(gl_WorkGroupID.y);
                int pass = bin / 2;
                int side = bin % 2;
                int columns = pass < 2 ? push.w : push.h;
                int rows = pass < 2 ? push.h : push.w;
                int lane = int(gl_LocalInvocationID.x);
                // the rows light comes from: before ours on side 0, after them on side 1
                int row = int(gl_WorkGroupID.x) * ROWS + lane - (side == 0 ? BLOCK : 0);
                bool ours = side == 0 ? lane >= BLOCK : lane < ROWS;
                bool inside = row >= 0 && row < rows;
                int from = side == 0 ? lane - 1 : lane + 1;
                bool known = from >= 0 && from < 64;
                vec3 ambient = push.ambient.rgb;

                for (int k = 0; k < K; k++) {
                    vec3 l = ambient;
                    if (inside && push.first > 0) {
                        l = leaving(bin, k, row);
                        float weight = push.directions.v[k].z;
                        // direction 0's inner neighbour is the other side's direction 0
                        vec3 inner = k > 0 ? leaving(bin, k - 1, row) : leaving(bin ^ 1, 0, row);
                        vec3 mixed = l + (inner - l) * push.ambient.a * min(1.0, push.directions.v[max(k - 1, 0)].z / weight);
                        if (k < K - 1) mixed += (leaving(bin, k + 1, row) - l) * push.ambient.a * min(1.0, push.directions.v[k + 1].z / weight);
                        l = mixed;
                    }
                    light[0][lane * K + k] = l;
                }
                barrier();

                int count = clamp(columns - push.first, 0, BLOCK);
                int now = 0;
                for (int c = 0; c < count; c++) {
                    int u = push.first + c;
                    int cell = pass == 0 ? row * push.w + u
                             : pass == 1 ? row * push.w + push.w - 1 - u
                             : pass == 2 ? u * push.w + row
                             : (push.h - 1 - u) * push.w + row;
                    uint dense = inside ? push.scene.v[cell] : 0u;
                    vec3 density = unpackLight(dense);
                    vec3 surface = dense >> 27 == 0u ? vec3(0.0) : unpackLight(push.source.v[cell]);
                    vec3 sum = vec3(0.0);
                    vec2 flow = vec2(0.0);   // along the pass, and away from its axis
                    for (int k = 0; k < K; k++) {
                        vec4 d = push.directions.v[k];
                        vec3 straight = light[now][lane * K + k];
                        vec3 aside = known ? light[now][from * K + k] : ambient;
                        vec3 arriving = mix(straight, aside, d.x);
                        sum += arriving * d.z;
                        flow += dot(arriving, vec3(0.2126, 0.7152, 0.0722)) * d.z / d.y * vec2(1.0, d.x);
                        if (dense >> 27 != 0u) {
                            vec3 dim = exp2(-density * d.y);
                            arriving = arriving * dim + surface * (1.0 - dim);
                        }
                        light[1 - now][lane * K + k] = inside ? arriving : ambient;
                    }
                    if (ours && inside) {
                        int n = push.w * push.h;
                        push.bins.v[bin * n + cell] = packLight(sum);
                        push.bins.v[(8 + bin) * n + cell] = packHalf2x16(flow);
                    }
                    now = 1 - now;
                    barrier();
                }
                if (ours && inside) for (int k = 0; k < K; k++) {
                    int i = ((bin * K + k) * push.stride + row) * 3;
                    vec3 l = light[now][lane * K + k];
                    push.after.v[i] = l.r;
                    push.after.v[i + 1] = l.g;
                    push.after.v[i + 2] = l.b;
                }
            }
        """.trimIndent()

        /** Adds the eight bins up and averages them with the frames before; keeps every fourth cell, with its direction, for [at]; or prepares a bounce. */
        private val GATHER_SHADER = """
            #version 450
            #extension GL_EXT_buffer_reference : require
            #extension GL_EXT_scalar_block_layout : require

            layout(local_size_x = 8, local_size_y = 8) in;
            layout(buffer_reference, scalar, buffer_reference_align = 4) buffer Words { uint v[]; };
            layout(buffer_reference, scalar, buffer_reference_align = 4) buffer Floats { float v[]; };
            layout(push_constant, scalar) uniform Push {
                Words scene;
                Words bins;
                Words into;
                Floats probe;
                Words history;        // [frame][cell]
                Floats probeHistory;  // [frame][probe][5]
                int w; int h; int probeWidth; int probeHeight; int bounce;
                int frame; int frames;
            } push;
            $PACKING

            void main() {
                ivec2 at = ivec2(gl_GlobalInvocationID.xy);
                if (at.x >= push.w || at.y >= push.h) return;
                int n = push.w * push.h;
                int cell = at.y * push.w + at.x;
                vec3 sum = vec3(0.0);
                vec2 toward = vec2(0.0);
                for (int b = 0; b < 8; b++) {
                    sum += unpackLight(push.bins.v[b * n + cell]);
                    vec2 f = unpackHalf2x16(push.bins.v[(8 + b) * n + cell]);
                    if (b % 2 == 1) f.y = -f.y;
                    toward -= b < 2 ? f : b < 4 ? vec2(-f.x, f.y) : b < 6 ? f.yx : vec2(f.y, -f.x);
                }
                sum /= 8.0;
                toward /= 8.0;
                if (push.bounce == 1) {
                    push.into.v[cell] = packLight(unpackLight(push.scene.v[n + cell]) + unpackLight(push.scene.v[2 * n + cell]) * sum);
                    return;
                }
                push.history.v[push.frame * n + cell] = packLight(sum);
                vec3 mean = sum;
                for (int f = 0; f < push.frames; f++) if (f != push.frame) mean += unpackLight(push.history.v[f * n + cell]);
                push.into.v[cell] = packLight(mean / float(push.frames));
                ivec2 slot = at / $PROBE_STEP;
                // the middle cell of each four, or the last cell where the drawing ends first
                if (at == min(slot * $PROBE_STEP + ${PROBE_STEP / 2}, ivec2(push.w, push.h) - 1)) {
                    int p = slot.y * push.probeWidth + slot.x;
                    int o = p * 6;
                    float here[5] = float[5](sum.r, sum.g, sum.b, toward.x, toward.y);
                    for (int c = 0; c < 5; c++) {
                        float all = 0.0;
                        push.probeHistory.v[(push.frame * push.probeWidth * push.probeHeight + p) * 5 + c] = here[c];
                        for (int f = 0; f < push.frames; f++)
                            all += f == push.frame ? here[c] : push.probeHistory.v[(f * push.probeWidth * push.probeHeight + p) * 5 + c];
                        push.probe.v[o + c] = all / float(push.frames);
                    }
                    push.probe.v[o + 5] = push.scene.v[cell] >> 27 == 0u ? 1.0 : 0.0;
                }
            }
        """.trimIndent()

        private val SHOW_VERTEX = """
            #version 450
            layout(location = 0) out vec2 place;
            void main() {
                vec2 p = gl_VertexIndex == 0 ? vec2(-1.0, -1.0) : (gl_VertexIndex == 1 ? vec2(3.0, -1.0) : vec2(-1.0, 3.0));
                // Field's clip space has y up; the drawing's runs down
                place = vec2(p.x, -p.y);
                gl_Position = vec4(p, 0.0, 1.0);
            }
        """.trimIndent()

        private val SHOW_FRAGMENT = """
            #version 450
            #extension GL_EXT_buffer_reference : require
            #extension GL_EXT_scalar_block_layout : require

            layout(buffer_reference, scalar, buffer_reference_align = 4) buffer Words { uint v[]; };
            layout(push_constant) uniform Push {
                Words scene;
                Words total;
                int w;
                int h;
                float fitX;
                float fitY;
                float exposure;
            } push;
            layout(location = 0) in vec2 place;
            layout(location = 0) out vec4 outColor;
            $PACKING

            vec3 shown(ivec2 at) {
                at = clamp(at, ivec2(0), ivec2(push.w, push.h) - 1);
                int n = push.w * push.h;
                int cell = at.y * push.w + at.x;
                vec3 solid = 1.0 - exp2(-unpackLight(push.scene.v[cell]));
                return unpackLight(push.scene.v[2 * n + cell]) * unpackLight(push.total.v[cell]) + unpackLight(push.scene.v[n + cell]) * solid;
            }

            void main() {
                vec2 uv = place / vec2(push.fitX, push.fitY) * 0.5 + 0.5;
                if (any(lessThan(uv, vec2(0.0))) || any(greaterThan(uv, vec2(1.0)))) { outColor = vec4(0.0, 0.0, 0.0, 1.0); return; }
                vec2 p = uv * vec2(push.w, push.h) - 0.5;
                ivec2 i = ivec2(floor(p));
                vec2 f = p - vec2(i);
                // tone mapped before interpolating, so the edge of a bright lamp stays smooth
                vec3 a = 1.0 - exp(-shown(i) * push.exposure);
                vec3 b = 1.0 - exp(-shown(i + ivec2(1, 0)) * push.exposure);
                vec3 c = 1.0 - exp(-shown(i + ivec2(0, 1)) * push.exposure);
                vec3 d = 1.0 - exp(-shown(i + ivec2(1, 1)) * push.exposure);
                outColor = vec4(mix(mix(a, b, f.x), mix(c, d, f.x), f.y), 1.0);
            }
        """.trimIndent()
    }
}
