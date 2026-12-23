@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.lang.solidsl.study

import afield.app.protocol.Rect
import afield.document.context.fromContext
import afield.graphics.render.ComputeMesh
import afield.graphics.render.ComputeModule
import afield.graphics.render.ComputeModulePointer
import afield.graphics.render.Module
import afield.graphics.render.ModulePointer
import afield.graphics.render.Parameters
import afield.graphics.render.computeMemoryBarrier
import afield.graphics.render.fullscreenTriangle
import afield.graphics.render.graphicsMemoryBarrier
import afield.graphics.render.parameters
import afield.graphics.render.pointer
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.Target
import afield.graphics.vulkan.buffers.VulkanBuffer
import afield.graphics.vulkan.device.CommandBuffer
import afield.graphics.vulkan.device.Fence
import afield.lang.solidsl.RoughGrid
import afield.lang.solidsl.RoughRealization
import afield.lang.solidsl.RoughSolid
import afield.lang.solidsl.toGlsl
import afield.math.linalg.Rectanglef
import afield.math.linalg.Vec2
import afield.math.linalg.Vec3
import afield.media.image.Img
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10.VK_BUFFER_USAGE_STORAGE_BUFFER_BIT
import org.lwjgl.vulkan.VK10.VK_BUFFER_USAGE_TRANSFER_DST_BIT
import org.lwjgl.vulkan.VK10.VK_BUFFER_USAGE_TRANSFER_SRC_BIT
import org.lwjgl.vulkan.VK10.VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT
import org.lwjgl.vulkan.VK10.VK_MEMORY_PROPERTY_HOST_COHERENT_BIT
import org.lwjgl.vulkan.VK10.VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT
import org.lwjgl.vulkan.VK10.vkCmdCopyBuffer
import org.lwjgl.vulkan.VK12.VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT
import org.lwjgl.vulkan.VkBufferCopy
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Draws a [RoughSolid] on the GPU: one of its random surfaces, or the average over them.
 *
 * ```kotlin
 * val tracer = RoughSolidTracer(renderer, sphere(1.0).rough(0.08, 0.15)).install()
 * tracer.display()
 * ```
 *
 * [RoughSolidTracer] is the whole of it: three compute passes per sample (draw the noise on a grid,
 * bound it tile by tile, trace every pixel against it) and a running mean they add to.
 */

/**
 * A progressive picture of a [RoughSolid]. Every sample is traced against one surface, which every
 * pixel, bounce and shadow ray of that sample meets.
 *
 * With [surfaces] at 1 that is always the same surface, and the picture settles on one particular rough
 * object. Left alone, each sample draws a new one and the picture converges to the mean over all of
 * them, which is what roughness too fine to see looks like. [RoughSolid.coherence] is the range in between: the lumps
 * that are held stay sharp enough to see, and the rest averages into a soft skin on them. Sharing a surface between pixels leaves
 * each pixel's own average unbiased; it is why an unfinished average looks like a few overlaid
 * surfaces rather than like grain. Light is a sun with a soft edge and a sky, with diffuse surfaces
 * and [bounces] surfaces along a path.
 *
 * Changing any property starts the average again. The solid itself is compiled into the shader, so
 * [rough] accepts a different amplitude, length scale, cutoff or wave count for the same solid; for
 * another solid, make another tracer.
 *
 * @param resolution grid cells along the longest side of the solid with its noise. See
 *   [cellsPerLength].
 * @param width the picture's size in pixels, with [height]; zero takes half the window's, which
 *   [display] scales up.
 * @param name names the passes. A second tracer with the same name replaces the first.
 */
class RoughSolidTracer(
    val renderer: Renderer = fromContext(),
    rough: RoughSolid,
    width: Int = 0,
    height: Int = 0,
    val resolution: Int = 128,
    val name: String = "rough-solid",
) : Target, AutoCloseable {
    val width: Int = width.takeIf { it > 0 } ?: (renderer.swapChain.swapChainExtent.width() / 2).coerceAtLeast(1)
    val height: Int = height.takeIf { it > 0 } ?: (renderer.swapChain.swapChainExtent.height() / 2).coerceAtLeast(1)

    /** What is drawn. The solid has to stay the one the tracer was made with. */
    var rough: RoughSolid = rough
        set(value) {
            require(value.solid == field.solid) { "this tracer's shader is compiled for its own solid; make another tracer for a different one" }
            if (value != field) reset()
            field = value
        }

    /** Where the camera is. The section and the time in it are not used. */
    var view: SolidView = SolidView()
        set(value) { if (value != field) reset(); field = value }

    /** How many surfaces a path may touch: 1 is direct light alone. */
    var bounces: Int = 2
        set(value) { require(value in 1..8) { "bounces must be in 1..8" }; if (value != field) reset(); field = value }

    /** The fraction of light the solid reflects, linear RGB. */
    var albedo: Vec3 = Vec3(0.62f, 0.52f, 0.42f)
        set(value) { if (value != field) reset(); field = value }

    /** Height of a flat ground plane, or null for none. */
    var ground: Double? = null
        set(value) { if (value != field) reset(); field = value }

    /** The fraction of light the ground reflects, linear RGB. */
    var groundAlbedo: Vec3 = Vec3(0.34f, 0.33f, 0.32f)
        set(value) { if (value != field) reset(); field = value }

    /** Which way the sun is, from the solid. */
    var sunDirection: Vec3 = Vec3(0.85f, -0.25f, 0.5f)
        set(value) { require(value.length() > 0f); if (value != field) reset(); field = value }

    /** The sun's radius as seen from the solid, in degrees: a wider sun casts a softer shadow. */
    var sunRadius: Double = 1.5
        set(value) { require(value in 0.0..45.0); if (value != field) reset(); field = value }

    /** The brightness of a white surface facing the sun, linear RGB. */
    var sunColor: Vec3 = Vec3(1.9f, 1.68f, 1.38f)
        set(value) { if (value != field) reset(); field = value }

    /** The sky overhead and at the horizon, linear RGB. The horizon is also the backdrop. */
    var sky: Pair<Vec3, Vec3> = Vec3(0.16f, 0.24f, 0.42f) to Vec3(0.30f, 0.33f, 0.38f)
        set(value) { if (value != field) reset(); field = value }

    /** Multiplies the picture on its way to the window. Changes nothing that has been averaged. */
    var exposure: Double = 1.0

    /** Stop adding samples at this many. */
    var maxSamples: Int = Int.MAX_VALUE

    /** How many different surfaces to average over: 1 shows a single one. */
    var surfaces: Int = Int.MAX_VALUE
        set(value) { require(value >= 1) { "surfaces must be at least 1" }; if (value != field) reset(); field = value }

    /** The first surface's seed; sample `i` uses `seed + i % surfaces`. Also the seed of the part [RoughSolid.coherence] holds. */
    var seed: Long = 1L
        set(value) { if (value != field) reset(); field = value }

    /** How many samples have been averaged since the last change. */
    @Volatile var samples: Int = 0
        private set

    /** The grid the current [rough] is sampled on. */
    val grid: RoughGrid get() = rough.grid(resolution)

    /** Grid cells per length scale, the finer one if there are two. Below about 2, linear interpolation flattens the noise: raise [resolution]. */
    val cellsPerLength: Double get() = grid.cellsPerLength(min(rough.lengthScale, rough.fineLengthScale ?: rough.lengthScale))

    @Volatile private var restart = true
    private var closed = false
    private var installed = false
    private val shown = ArrayList<ModulePointer>()
    private val disposals = ArrayList<() -> Unit>()
    private val settings: List<VulkanBuffer>
    private var turn = 0
    /** The surface the grid holds now, so that one shown for many samples is sampled once. */
    private var sampled: Pair<RoughSolid, Long>? = null
    private val nodes: VulkanBuffer
    private val tiles: VulkanBuffer
    private val image: VulkanBuffer
    private val hits: VulkanBuffer
    private val passes: List<Pair<ComputeModulePointer, ComputeMesh>>

    init {
        require(this.width in 1..8192 && this.height in 1..8192) { "the picture is ${this.width} by ${this.height} pixels" }
        try {
            // One buffer of settings per frame that may still be in flight, written by the CPU.
            settings = List(renderer.numImages + 1) {
                own(VulkanBuffer(renderer, HEADER_BYTES + 2 * RoughSolid.MAX_WAVES * 20L, STORAGE,
                    VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT or VK_MEMORY_PROPERTY_HOST_COHERENT_BIT, needsDeviceAddress = true))
            }
            val side = (resolution + RoughGrid.TILE - 1) / RoughGrid.TILE * RoughGrid.TILE
            val across = side / RoughGrid.TILE
            nodes = storage((side + 1L) * (side + 1L) * (side + 1L) * 4)
            tiles = storage(across.toLong() * across * across * 16)
            image = storage(this.width.toLong() * this.height * 16)
            hits = storage(this.width.toLong() * this.height * 4)
            passes = listOf("nodes", "tiles", "trace").map(::pass)
        } catch (failure: Throwable) {
            disposals.asReversed().forEach { runCatching(it) }
            throw failure
        }
    }

    private fun own(buffer: VulkanBuffer): VulkanBuffer = buffer.also { disposals += { it.cleanup() } }

    private fun storage(size: Long) = own(VulkanBuffer(renderer, size, STORAGE, VK_MEMORY_PROPERTY_DEVICE_LOCAL_BIT, needsDeviceAddress = true))

    private fun pass(which: String): Pair<ComputeModulePointer, ComputeMesh> {
        val errors = ArrayList<String>()
        val module = ComputeModule(Parameters(
            renderer, name = "$name-$which", compute = shader(which, rough),
            errorHandler = { message, _ -> errors += message },
        )).pointer()
        disposals += { module.current.cleanup() }
        check(module.current.valid) { "the GPU refused the $which pass: ${errors.joinToString("\n")}" }
        val mesh = ComputeMesh(renderer, module)
        module += which to mesh
        mesh.push.setMembers(module.current.ci.pushConstants.flatMap { it.members })
        mesh.push["nodes"] = nodes
        mesh.push["tiles"] = tiles
        mesh.push["image"] = image
        mesh.push["hits"] = hits
        return module to mesh
    }

    /** Start the average again. */
    fun reset() { restart = true }

    /** Take a sample every frame, before the window draws. */
    fun install(): RoughSolidTracer {
        check(!closed) { "this tracer is closed" }
        if (!installed) {
            (renderer.computeList.others[name] as? RoughSolidTracer)?.close()
            renderer.computeList.others[name] = this
            installed = true
        }
        return this
    }

    /** Show the picture in the window, or in the part of it [viewport] names. */
    fun display(viewport: Rect? = null): ModulePointer {
        check(!closed) { "this tracer is closed" }
        val module = Module(parameters(renderer) {
            this.name = "${this@RoughSolidTracer.name}-display"
            vertex = SolidStudyShader.VERTEX
            fragment = DISPLAY
            depthTest = false
            depthWrite = false
            blend = false
            this.viewport = viewport
        }).pointer()
        check(module.current.valid) { "the GPU refused the display pass" }
        val mesh = fullscreenTriangle(module)
        mesh.push.bind("image") { image }
        mesh.push.bind("width") { width }
        mesh.push.bind("height") { height }
        mesh.push.bind("exposure") { if (samples > 0) exposure.toFloat() else 0f }
        mesh.push.bind("corner") { Vec2((viewport?.x ?: 0.0).toFloat(), (viewport?.y ?: 0.0).toFloat()) }
        mesh.push.bind("size") {
            val extent = renderer.swapChain.swapChainExtent
            Vec2((viewport?.w ?: extent.width().toDouble()).toFloat(), (viewport?.h ?: extent.height().toDouble()).toFloat())
        }
        module += "screen" to mesh
        renderer.renderList += "$name-display" to module
        shown += module
        disposals += { module.current.cleanup() }
        return module
    }

    /** Record one sample. [install] arranges for this to be called every frame. */
    override fun render(command: CommandBuffer, index: Int) {
        if (closed) return
        if (restart) { samples = 0; restart = false }
        if (samples >= maxSamples) return
        val now = settings[turn++ % settings.size]
        val g = grid
        // With everything held, every seed gives the same surface.
        val surface = rough to if (rough.coherence == 1.0) seed else surfaceSeed()
        val redraw = surface != sampled
        sampled = surface
        now.mapAndWrite_bytes { writeSettings(this, g) }
        val counts = listOf(
            Triple(g.cellsX / 4 + 1, g.cellsY / 4 + 1, g.cellsZ / 4 + 1),
            Triple((g.cellsX / 8 + 3) / 4, (g.cellsY / 8 + 3) / 4, (g.cellsZ / 8 + 3) / 4),
            Triple((width + 7) / 8, (height + 7) / 8, 1),
        )
        // The previous sample may still be reading the noise this one replaces.
        listOf(nodes, tiles, image).forEach { computeMemoryBarrier(command, it) }
        passes.forEachIndexed { i, (module, mesh) ->
            if (i < 2 && !redraw) return@forEachIndexed
            mesh.x = counts[i].first; mesh.y = counts[i].second; mesh.z = counts[i].third
            mesh.push["s"] = now
            module.current.render(command, Rectanglef())
            when (i) {
                0 -> computeMemoryBarrier(command, nodes)
                1 -> computeMemoryBarrier(command, tiles)
                else -> graphicsMemoryBarrier(command, image)
            }
        }
        samples++
    }

    private fun surfaceSeed(): Long = seed + samples % surfaces

    private fun writeSettings(b: ByteBuffer, g: RoughGrid) {
        b.clear()
        fun f(vararg v: Double) = v.forEach { b.putFloat(it.toFloat()) }
        fun v(a: Vec3, w: Double = 0.0) = f(a.x.toDouble(), a.y.toDouble(), a.z.toDouble(), w)
        val camera = rays()
        val waves = rough.noise(surfaceSeed(), seed).waves
        f(g.x, g.y, g.z, g.spacing)
        b.putInt(g.cellsX).putInt(g.cellsY).putInt(g.cellsZ).putInt(waves.size)
        f(rough.reach, rough.meanLipschitz, g.spacing * 0.01, rough.band(g))
        b.putInt(width).putInt(height).putInt(samples).putInt(bounces)
        f(camera.eye[0], camera.eye[1], camera.eye[2], ground ?: 0.0)
        f(camera.forward[0], camera.forward[1], camera.forward[2], if (ground != null) 1.0 else 0.0)
        f(camera.right[0], camera.right[1], camera.right[2], 0.0)
        f(camera.up[0], camera.up[1], camera.up[2], 0.0)
        v(Vec3(sunDirection).normalize(), tan(Math.toRadians(sunRadius)))
        v(sunColor); v(sky.first); v(sky.second, camera.radius * 14.0); v(albedo); v(groundAlbedo)
        for (w in waves) {
            val k = w.wavevector
            f(k.x.toDouble(), k.y.toDouble(), k.z.toDouble(), w.a, w.b)
        }
    }

    /** The camera as the shader uses it: [forward] is scaled by the focal length. */
    private class Rays(val eye: DoubleArray, val forward: DoubleArray, val right: DoubleArray, val up: DoubleArray, val radius: Double)

    private fun rays(): Rays {
        val (c, radius) = SolidStudyShader.frame(rough.solid)
        val yaw = Math.toRadians(view.yawDegrees); val pitch = Math.toRadians(view.pitchDegrees)
        val back = doubleArrayOf(sin(yaw) * cos(pitch), -cos(yaw) * cos(pitch), sin(pitch))
        val eye = DoubleArray(3) { c[it] + radius * view.distance * back[it] }
        val right = doubleArrayOf(cos(yaw), sin(yaw), 0.0)
        val up = doubleArrayOf(-sin(yaw) * sin(pitch), cos(yaw) * sin(pitch), cos(pitch))
        return Rays(eye, DoubleArray(3) { -1.7 * back[it] }, right, up, radius)
    }

    /**
     * The averaged picture as it stands: linear RGB and, in the fourth channel, the fraction of
     * surfaces that covered the pixel. Rows run from the top. Call it on the render thread.
     */
    fun readImage(): FloatArray = read(image)

    /** The picture as [display] shows it, for `montage` or a file. Call it on the render thread. */
    fun readPicture(): Img {
        val linear = readImage()
        return Img(width, height, 3, FloatArray(width * height * 3) { i ->
            val v = 1.0 - exp(-linear[i / 3 * 4 + i % 3] * exposure)
            (if (v <= 0.0031308) v * 12.92 else 1.055 * v.pow(1 / 2.4) - 0.055).toFloat()
        })
    }

    /**
     * How far the last sample's camera rays went before they met the solid, one per pixel: -1 where
     * they missed it, -2 where the march ran out of steps. The first sample's go through the pixel
     * centres, and [compareWithCpu] checks them. Call it on the render thread.
     */
    fun readHits(): FloatArray = read(hits)

    /** The noise of the last sample at the nodes of [grid], in [RoughGrid.node] order. Call it on the render thread. */
    fun readNodes(): FloatArray = read(nodes).copyOf(grid.nodeCount)

    /**
     * What [compareWithCpu] found, with lengths in the solid's units: the largest difference in the
     * noise at any of the [nodes] and how many only one side sampled ([nodesOnOne]); then, over
     * [pixels] camera rays, how many hit on both sides or on one, how many the GPU gave up on, and
     * how far apart the hits are.
     */
    data class Agreement(
        val nodes: Int, val worstNode: Double, val nodesOnOne: Int,
        val pixels: Int, val hitOnBoth: Int, val hitOnOne: Int, val exhausted: Int,
        val medianDistance: Double, val worstDistance: Double,
    )

    /**
     * Sets the last sample's noise and camera hits against [RoughRealization] on the CPU, with the same
     * seed. Meant for a tracer whose [maxSamples] is 1, since only a first sample aims at pixel
     * centres. Call it on the render thread.
     */
    fun compareWithCpu(): Agreement {
        check(samples == 1) { "compare after exactly one sample: set maxSamples to 1 and reset()" }
        val cpu: RoughRealization = rough.realization(seed, resolution)
        val gpuNodes = readNodes()
        // A node exactly at the edge of the band can round to either side of it. Neither answer can
        // change the surface, so those are counted apart.
        val onOne = gpuNodes.indices.count { (gpuNodes[it] == 0f) != (cpu.nodes[it] == 0f) }
        val worstNode = gpuNodes.indices.maxOf {
            if ((gpuNodes[it] == 0f) != (cpu.nodes[it] == 0f)) 0.0 else abs(gpuNodes[it] - cpu.nodes[it]).toDouble()
        }
        val gpuHits = readHits()
        val camera = rays()
        val distances = ArrayList<Double>()
        var one = 0
        for (y in 0 until height) for (x in 0 until width) {
            val u = ((x + 0.5) * 2 - width) / height; val v = -((y + 0.5) * 2 - height) / height
            val d = DoubleArray(3) { camera.forward[it] + camera.right[it] * u + camera.up[it] * v }
            val l = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
            val t = cpu.trace(camera.eye[0], camera.eye[1], camera.eye[2], d[0] / l, d[1] / l, d[2] / l)
            val s = gpuHits[y * width + x]
            if (t != null && s >= 0f) distances += abs(t - s) else if (t != null || s >= 0f) one++
        }
        distances.sort()
        return Agreement(gpuNodes.size, worstNode, onOne, width * height, distances.size, one, gpuHits.count { it == -2f },
            distances.getOrElse(distances.size / 2) { 0.0 }, distances.lastOrNull() ?: 0.0)
    }

    private fun read(source: VulkanBuffer): FloatArray {
        check(!closed && samples > 0) { "nothing has been drawn yet" }
        val staging = VulkanBuffer(renderer, source.requestedSize, VK_BUFFER_USAGE_TRANSFER_DST_BIT,
            VK_MEMORY_PROPERTY_HOST_VISIBLE_BIT or VK_MEMORY_PROPERTY_HOST_COHERENT_BIT)
        val command = CommandBuffer(renderer.commandPool, primary = true, oneTimeSubmit = true)
        val fence = Fence(renderer.device, signaled = false)
        try {
            command.beginRecording()
            MemoryStack.stackPush().use { stack ->
                vkCmdCopyBuffer(command.vkCommandBuffer, source.buffer, staging.buffer, VkBufferCopy.calloc(1, stack).size(source.requestedSize))
            }
            command.endRecording()
            renderer.device.waitIdle()
            MemoryStack.stackPush().use { renderer.graphQueue.submit(it.pointers(command.vkCommandBuffer), null, null, null, fence) }
            fence.fenceWait()
            return FloatArray((source.requestedSize / 4).toInt()).also { data -> staging.mapAndRead { get(data) } }
        } finally {
            fence.cleanup(); command.cleanup(); staging.cleanup()
        }
    }

    /** Stop drawing and release the GPU memory once the frames using it are done. */
    override fun close() {
        if (closed) return
        closed = true
        if (installed) renderer.computeList.others.remove(name, this)
        shown.forEach { renderer.renderList.modules.remove("$name-display", it) }
        val release = disposals.asReversed().toList()
        renderer.cleanup += Runnable { release.forEach { it() } }
    }

    companion object {
        private const val STORAGE = VK_BUFFER_USAGE_STORAGE_BUFFER_BIT or VK_BUFFER_USAGE_SHADER_DEVICE_ADDRESS_BIT or VK_BUFFER_USAGE_TRANSFER_SRC_BIT

        /** Bytes before the waves in the shader's `Sample`: fourteen vec4s. */
        private const val HEADER_BYTES = 14 * 16L

        private fun resource(file: String): String =
            checkNotNull(RoughSolidTracer::class.java.getResource("/afield/four/solidsl/$file")) { "missing packaged shader $file" }.readText()

        /** The source of one pass, `nodes`, `tiles` or `trace`, with [rough]'s solid compiled in. */
        fun shader(which: String, rough: RoughSolid): String =
            resource("rough_$which.comp").replace("//@COMMON", resource("rough_common.glsl"))
                .replace("//@SOLID", rough.solid.toGlsl("sdSolid").glsl)

        private const val DISPLAY = """
            #version 460
            #extension GL_EXT_buffer_reference : require
            layout(buffer_reference, std430, buffer_reference_align = 16) readonly buffer Image { vec4 v[]; };
            layout(push_constant) uniform Display { Image image; int width; int height; vec2 corner; vec2 size; float exposure; } pc;
            layout(location = 0) out vec4 color;
            vec3 at(ivec2 p) {
                p = clamp(p, ivec2(0), ivec2(pc.width, pc.height) - 1);
                return pc.image.v[p.y * pc.width + p.x].rgb;
            }
            void main() {
                vec2 q = (gl_FragCoord.xy - pc.corner) / pc.size * vec2(pc.width, pc.height) - 0.5;
                ivec2 i = ivec2(floor(q));
                vec2 f = q - vec2(i);
                vec3 c = mix(mix(at(i), at(i + ivec2(1, 0)), f.x), mix(at(i + ivec2(0, 1)), at(i + 1), f.x), f.y);
                c = 1.0 - exp(-c * pc.exposure);
                // Half a level of noise, scaled to linear light, so slow gradients do not band.
                float dither = fract(52.9829189 * fract(dot(gl_FragCoord.xy, vec2(0.06711056, 0.00583715)))) - 0.5;
                color = vec4(c + dither / 255.0 * 2.2 * pow(max(c, vec3(1e-3)), vec3(0.55)), 1.0);
            }
        """
    }
}
