package afield.graphics.scene.reading

import afield.graphics.render.*
import afield.graphics.shader.fromViews
import afield.graphics.texture.TextureSampler
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.*
import afield.graphics.vulkan.device.CommandBuffer
import afield.graphics.vulkan.targets.MultiviewStereoTarget
import afield.graphics.vulkan.targets.RenderToTexture
import afield.math.linalg.*
import kotlin.math.abs
import org.lwjgl.vulkan.VK10.*

/**
 * A bounded, reusable pool of captures. Each capture re-renders what lies behind one plane and
 * blurs it; every frosted pane in that plane (within [coplanarTolerance]) with the same blur and
 * black level shares it, so a wall of caption panes costs one capture. Captures never include
 * frost, so panels do not recursively blur. When more captures are wanted than [maximumSurfaces]
 * or [budgetBytes] allow, the least visible (opacity times projected area) are dropped and named
 * once on standard output.
 */
class ReadingFrostRenderer
internal constructor(
    private val renderer: Renderer,
    private val stereo: MultiviewStereoTarget,
    private val output: RenderToTexture,
    private var sources: Map<String, ModulePointer>,
    private val clip: (Vector4f) -> Unit,
) : AutoCloseable {
    var enabled = true
    /** Power-mean blur space: 1 is linear light; >1 gives brighter highlights more influence. */
    var blurGamma = 1f
    /** Captures (planes), not panes: coplanar panes share one. Memory is bounded by [budgetBytes] too. */
    var maximumSurfaces = 8
    var budgetBytes = 1024L * 1024 * 1024
    var warmFrames = 120L
    /** Panes whose clip planes differ by less than this many metres (and ~2° in normal) share a capture. */
    var coplanarTolerance = .001f
    /** False keeps one capture per pane, as before sharing existed. */
    var shareCoplanar = true
    /** Panes drawn this frame. */
    var activeSurfaces = 0
        private set

    /** Captures recorded this frame; at most [activeSurfaces]. */
    var activeCaptures = 0
        private set

    /** Visible panes not drawn this frame. */
    var omittedSurfaces = 0
        private set

    private var warnedOmitted = 0

    var recordedFrame = -1L
        private set

    var recordedCommand = 0L
        private set

    /** Includes resources waiting for their GPU retirement fence. */
    val allocatedBytes
        get() = slots.size * bytesPerSlot + retiringBytes

    private var retiringBytes = 0L
    val allocatedSurfaces
        get() = slots.size

    private val bytesPerSlot =
        (output.width.toLong() * output.height +
            2L * (output.width / 2).coerceAtLeast(1) * (output.height / 2).coerceAtLeast(1)) * 16L
    private val slots = ArrayList<Slot>()
    private var nextId = 0
    private var closed = false

    /** One visible pane this frame, with its eye-facing clip plane and capture key. */
    private class Pending(
        val surface: ReadingFrostSurface,
        val world: Matrix4f,
        val plane: Vector4f,
        val sigma: Float,
        val blackLevel: Float,
        val priority: Float,
    )

    private inner class Slot(val id: Int) {
        var owners: Set<Any> = emptySet()
        var lastUse = renderer.frameCounter
        private val sampler = TextureSampler(renderer, mipLevels = 1, anisotropyEnable = false)

        private fun target(w: Int, h: Int, suffix: String) = RenderToTexture(renderer) {
            width = w
            height = h
            colorLayerCount = 2
            multiviewViewMask = 3
            format = VK_FORMAT_R16G16B16A16_SFLOAT
            useDepth = false
            colorSampled = true
            colorTransferSrc = true
            clearColor = vec(0f, 0f, 0f, 0f)
            debugName = "reading-frost-$id-$suffix"
        }

        val sharp = target(output.width, output.height, "sharp")
        private val horizontal = target((output.width / 2).coerceAtLeast(1), (output.height / 2).coerceAtLeast(1), "h")
        private val blurred = target(horizontal.width, horizontal.height, "v")
        private val blurModules = ArrayList<ModulePointer>()
        private val blurMeshes = ArrayList<Mesh>()

        /** One draw per pane, each with its own outline buffer; unused ones draw nothing. */
        private inner class Panel(val index: Int) {
            var capacity = 256L
            var shape = shapeBuffer()
            val mesh = Mesh(renderer, drawModule).resize(0, 0)

            fun shapeBuffer() =
                defaultBuffer(name = "reading-frost-$id-shape-$index") {
                        size = capacity
                        perFrame = true
                        hosted()
                        addressable()
                    }
                    .toBuffer(renderer)

            init {
                mesh.push["shape"] = shape
                drawModule += "panel-$index" to mesh
            }
        }

        var sigma = 5f
        private var blackLevel = 0f
        val drawModule: ModulePointer
        private val panels = ArrayList<Panel>()
        val key = "reading-frost-$id"

        init {
            sharp.modules.putAll(sources)
            for ((target, source) in listOf(horizontal to sharp, blurred to horizontal)) {
                val module = Module(
                    parameters(renderer) {
                        name = target.parameters.debugName
                        +target
                        vertex = ReadingShaders.source("fullscreen_vertex")
                        fragment = ReadingShaders.source("frost_blur_fragment")
                        depthTest = false
                        depthWrite = false
                        blend = false
                        textureResolver = { texture ->
                            if (texture.name == "source") fromViews(listOf(source), texture.name, sampler) else null
                        }
                    },
                ).pointer()
                val mesh = Mesh(renderer, module).resize(3, 0)
                module += "blur" to mesh
                target += "blur" to module
                blurModules.add(module)
                blurMeshes.add(mesh)
                check(module.current.valid) { "Cannot build frost Gaussian pass" }
            }
            drawModule = Module(
                parameters(renderer) {
                    name = key
                    stereo.configure(this)
                    +output
                    vertex = ReadingShaders.source("frost_vertex")
                    fragment = ReadingShaders.source("frost_fragment")
                    depthTest = false
                    depthWrite = false
                    blend = true
                    srcColor = VK_BLEND_FACTOR_ONE
                    dstColor = VK_BLEND_FACTOR_ONE
                    srcAlpha = VK_BLEND_FACTOR_ONE
                    dstAlpha = VK_BLEND_FACTOR_ONE
                    textureResolver = { texture ->
                        when (texture.name) {
                            "sharpBehind" -> fromViews(listOf(sharp), texture.name, sampler)
                            "blurredBehind" -> fromViews(listOf(blurred), texture.name, sampler)
                            else -> null
                        }
                    }
                },
            ).pointer()
            panels.add(Panel(0))
            check(drawModule.current.valid) { "Cannot build frost replacement pass" }
            val tone = drawModule.current.liveUniformStructures.getValue("FrostTone")
            tone.bind("blackLevel") { blackLevel }
            tone.bind("globalBlackLevel") { 0f }
        }

        private fun write(panel: Panel, pending: Pending) {
            val surface = pending.surface
            val geometry = surface.geometry
            val bytes = 16L + (geometry.edges.size + geometry.rectlets.size) * 16L
            if (bytes > panel.capacity) {
                val old = panel.shape
                while (panel.capacity < bytes) panel.capacity *= 2
                panel.shape = panel.shapeBuffer()
                renderer.cleanup.add { old.buffers.forEach { it.cleanup() } }
            }
            panel.shape.mapAndWrite_bytes {
                clear()
                putInt(geometry.edges.size)
                putInt(geometry.rectlets.size)
                putInt(if (geometry.evenOdd) 1 else 0)
                putInt(0)
                for (e in geometry.edges) {
                    putFloat(e.a.x.toFloat())
                    putFloat(e.a.y.toFloat())
                    putFloat(e.b.x.toFloat())
                    putFloat(e.b.y.toFloat())
                }
                for (r in geometry.rectlets) {
                    putFloat(r.left.toFloat())
                    putFloat(r.bottom.toFloat())
                    putFloat(r.right.toFloat())
                    putFloat(r.top.toFloat())
                }
            }
            val settings = surface.settings
            val mesh = panel.mesh
            mesh.push["shape"] = panel.shape
            mesh.push["model"] = pending.world
            mesh.push["bounds"] = Vector4f(
                geometry.left.toFloat(),
                geometry.bottom.toFloat(),
                geometry.right.toFloat(),
                geometry.top.toFloat(),
            )
            mesh.push["settings"] = Vector4f(
                (surface.opacity * settings.opacity).coerceIn(0f, 1f),
                settings.brightness.takeIf { it.isFinite() }?.coerceIn(0f, 8f) ?: 1f,
                sigma,
                output.width.toFloat() / stereo.eyeWidth,
            )
            mesh.resize(6, 0)
        }

        fun update(group: List<Pending>) {
            val lead = group.first()
            blackLevel = lead.blackLevel
            sigma = lead.sigma
            while (panels.size < group.size) panels.add(Panel(panels.size))
            for ((i, panel) in panels.withIndex()) {
                val pending = group.getOrNull(i)
                if (pending == null) panel.mesh.resize(0, 0) else write(panel, pending)
            }
            check(drawModule.current.valid) { "Cannot build frost replacement pass" }
            // Both Gaussian axes use half-size output pixels, including the first reduction.
            blurMeshes[0].push["stepSigma"] = Vector4f(
                1f / horizontal.width,
                0f,
                sigma * horizontal.width / sharp.width,
                blurGamma.takeIf { it.isFinite() }?.coerceIn(.25f, 4f) ?: 1f,
            )
            blurMeshes[1].push["stepSigma"] = Vector4f(
                0f,
                1f / blurred.height,
                sigma * blurred.height / sharp.height,
                blurGamma.takeIf { it.isFinite() }?.coerceIn(.25f, 4f) ?: 1f,
            )
            lastUse = renderer.frameCounter
            owners = group.mapTo(HashSet()) { it.surface.owner }
            output.modules[key] = drawModule
        }

        fun render(command: CommandBuffer, index: Int) {
            sharp.render(command, index)
            // Initialize both sampled images even at zero sigma; descriptors stay valid on toggles.
            horizontal.render(command, index)
            blurred.render(command, index)
        }

        fun detach() {
            output.modules.remove(key, drawModule)
        }

        fun retire() {
            detach()
            retiringBytes += bytesPerSlot
            sharp.modules.clear() // borrowed scene modules belong to StereoDiagramRenderer
            // Pipelines/descriptors can be in flight too: retire the whole slot in one fence queue.
            renderer.cleanup.add {
                (blurModules + drawModule).forEach { it.current.cleanup() }
                panels.forEach { panel -> panel.shape.buffers.forEach { it.cleanup() } }
                sampler.cleanup()
                for (target in listOf(sharp, horizontal, blurred)) {
                    target.imageViewArray.forEach { it.imageView.cleanup() }
                    target.colorImageRefs.filterNotNull().forEach { it.cleanup() }
                }
                retiringBytes -= bytesPerSlot
            }
        }
    }

    private fun ownerName(owner: Any) = when (owner) {
        is DiagramTextFrame -> owner.path.id
        is DiagramItem -> owner.id
        else -> owner.toString()
    }

    /** Panes that may share one capture: same plane within tolerance, same blur and black level. */
    private fun sharable(a: Pending, b: Pending): Boolean {
        if (!shareCoplanar) return false
        val tolerance = coplanarTolerance.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
        return a.plane.x * b.plane.x + a.plane.y * b.plane.y + a.plane.z * b.plane.z > .9995f &&
            abs(a.plane.w - b.plane.w) <= tolerance &&
            abs(a.sigma - b.sigma) <= 1e-3f &&
            abs(a.blackLevel - b.blackLevel) <= 1e-4f
    }

    /** Called before main scene recording, using the same eye UBO and submitted command buffer. */
    internal fun prepare(command: CommandBuffer, index: Int, surfaces: List<ReadingFrostSurface>, model: Matrix4f) {
        if (closed) return
        slots.forEach { it.detach() }
        val left = stereo.eyeViewMatrix(0).invert()
        val right = stereo.eyeViewMatrix(1).invert()
        val eye = Vector3f(left.m30 + right.m30, left.m31 + right.m31, left.m32 + right.m32).mul(.5f)
        val pending = if (!enabled) emptyList() else surfaces.mapNotNull { surface ->
            val area = projectedArea(surface, model) ?: return@mapNotNull null
            val settings = surface.settings
            val world = Matrix4f(model).mul(surface.localToDiagram)
            Pending(
                surface,
                world,
                readingFrostClipPlane(world, eye, settings.clipEpsilon.takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: .002f),
                settings.blurPixels.takeIf { it.isFinite() }?.coerceIn(0f, 32f) ?: 0f,
                settings.blackLevel.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f,
                (surface.opacity * settings.opacity).coerceIn(0f, 1f) * area,
            )
        }
        // Most visible first, so a dropped capture is always the faintest.
        val groups = ArrayList<MutableList<Pending>>()
        for (p in pending.sortedByDescending { it.priority }) {
            val group = groups.firstOrNull { sharable(it.first(), p) }
            if (group != null) group.add(p) else groups.add(mutableListOf(p))
        }
        val wanted = pending.mapTo(HashSet()) { it.surface.owner }
        val inUse = HashSet<Slot>()
        val drawn = ArrayList<List<Pending>>()
        activeSurfaces = 0
        activeCaptures = 0
        try {
            for (group in groups.take(maximumSurfaces.coerceAtLeast(0))) {
                val owners = group.mapTo(HashSet()) { it.surface.owner }
                val slot =
                    slots.firstOrNull { it !in inUse && it.owners.any { o -> o in owners } }
                        ?: slots.firstOrNull { it !in inUse && it.owners.none { o -> o in wanted } }
                        ?: if (slots.size < maximumSurfaces && allocatedBytes + bytesPerSlot <= budgetBytes)
                            Slot(nextId++).also { slots.add(it) }
                        else null
                if (slot == null) continue
                inUse.add(slot)
                slot.update(group)
                clip(group.first().plane)
                slot.render(command, index)
                activeSurfaces += group.size
                activeCaptures++
                drawn.add(group)
            }
        } finally {
            clip(Vector4f())
        }
        omittedSurfaces = pending.size - activeSurfaces
        if (omittedSurfaces > warnedOmitted) {
            warnedOmitted = omittedSurfaces
            val shown = drawn.flatten().mapTo(HashSet()) { it.surface.owner }
            val missing = pending.filter { it.surface.owner !in shown }.map { ownerName(it.surface.owner) }
            println(
                "Reading frost: ${pending.size} panes need ${groups.size} captures; drew $activeCaptures " +
                    "(maximumSurfaces $maximumSurfaces, ${budgetBytes / (1024 * 1024)} MiB budget at " +
                    "${bytesPerSlot / (1024 * 1024)} MiB each). Dropped the least visible: ${missing.joinToString()}",
            )
        }
        val retired = slots.filter {
            it !in inUse &&
                (renderer.frameCounter - it.lastUse >= warmFrames ||
                    allocatedBytes > budgetBytes ||
                    slots.size > maximumSurfaces)
        }
        retired.forEach { it.retire() }
        slots.removeAll(retired.toSet())
        recordedFrame = renderer.frameCounter
        recordedCommand = command.vkCommandBuffer.address()
    }

    /**
     * The larger eye's projected area of the pane's bounds in normalized device units (4 is the
     * whole view), or null when it is behind an eye or outside both views.
     */
    private fun projectedArea(surface: ReadingFrostSurface, model: Matrix4f): Float? {
        val g = surface.geometry
        if (g.edges.isEmpty()) return null
        var best: Float? = null
        for (eye in 0..1) {
            val m =
                stereo.eyeProjectionMatrix(eye).mul(stereo.eyeViewMatrix(eye)).mul(model).mul(surface.localToDiagram)
            val corners =
                listOf(g.left to g.bottom, g.right to g.bottom, g.right to g.top, g.left to g.top).map { (x, y) ->
                    m.transform(Vector4f(x.toFloat(), y.toFloat(), 0f, 1f))
                }
            val visible = corners.all { it.w > 1e-5f && it.z > 0f } &&
                !(corners.all { it.x < -it.w } ||
                    corners.all { it.x > it.w } ||
                    corners.all { it.y < -it.w } ||
                    corners.all { it.y > it.w } ||
                    corners.all { it.z > it.w })
            if (!visible) continue
            var area = 0f
            for (i in corners.indices) {
                val a = corners[i]
                val b = corners[(i + 1) % corners.size]
                area += (a.x / a.w) * (b.y / b.w) - (b.x / b.w) * (a.y / a.w)
            }
            val clipped = (abs(area) * .5f).coerceIn(1e-6f, 4f)
            best = maxOf(best ?: 0f, clipped)
        }
        return best
    }

    /** Captures borrow the current text modules; refresh them before retiring a replaced cache. */
    internal fun updateSources(replacement: Map<String, ModulePointer>) {
        sources = replacement.toMap()
        slots.forEach { slot -> slot.sharp.modules.apply { clear(); putAll(sources) } }
    }

    override fun close() {
        if (closed) return
        closed = true
        slots.forEach { it.retire() }
        slots.clear()
    }
}
