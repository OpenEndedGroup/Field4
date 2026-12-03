package afield.graphics.scene.reading

import afield.graphics.render.*
import afield.graphics.shader.fromViews
import afield.graphics.text.slug.SlugBuffer
import afield.graphics.texture.TextureSampler
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.*
import afield.graphics.vulkan.device.CommandBuffer
import afield.graphics.vulkan.targets.MultiviewStereoTarget
import afield.graphics.vulkan.targets.RenderToTexture
import afield.math.linalg.*
import org.lwjgl.vulkan.VK10.*

/**
 * Every blurred run shares one atlas ([ReadingBlurAtlas]): one base mask and one horizontal and one
 * vertical texture per stored Gaussian level, each with one or two array layers ("pages") written
 * through multiview. Each preparation pass draws one quad per run into that run's rectangle, so the
 * pipeline count is fixed however many runs blur, and storage follows the runs' padded areas. The
 * cache never contains an eye image: current eye poses apply only when sampling it. Preparation
 * records once before the scene, outside any active rendering pass; blurred labels then draw as
 * instances of a single mesh from a per-frame label buffer.
 */
internal class ReadingTextBlurCache(
    private val renderer: Renderer,
    private val stereo: MultiviewStereoTarget,
    private val output: RenderToTexture,
    requested: Map<ReadingText, Float>,
    private val slugData: Map<ReadingText, SlugBuffer>,
    private val maximumLabels: Int,
    private val config: ReadingTextBlurConfig,
    planned: ReadingBlurAtlas? = null,
) : AutoCloseable {
    private val shapes = requested.keys.toList()
    val atlas = planned ?: requireNotNull(ReadingBlurAtlas.plan(requested, config)) { "No blurred text to cache" }
    private val index = HashMap<ReadingText, Int>().apply { shapes.forEachIndexed { i, s -> put(s, i) } }
    private val first = config.firstLevel

    init {
        require(atlas.entries.size == shapes.size && atlas.config == config)
    }

    private val entries =
        defaultBuffer(name = "reading-blur-atlas-entries") {
                size = shapes.size.toLong() * ENTRY_BYTES
                hosted()
                addressable()
            }
            .toBuffer(renderer)
    private val labelBuffer =
        defaultBuffer(name = "reading-blur-atlas-labels") {
                size = maximumLabels.coerceAtLeast(1).toLong() * LABEL_BYTES
                perFrame = true
                hosted()
                addressable()
            }
            .toBuffer(renderer)
    private val sampler = TextureSampler(renderer, mipLevels = 1, anisotropyEnable = false)
    private val targets = ArrayList<RenderToTexture>()
    private val preparationModules = ArrayList<ModulePointer>()

    private fun target(w: Int, h: Int, name: String) =
        RenderToTexture(renderer) {
                width = w
                height = h
                colorLayerCount = atlas.pages
                forceColorArrayView = true
                multiviewViewMask = (1 shl atlas.pages) - 1
                format = VK_FORMAT_R16_SFLOAT
                useDepth = false
                colorSampled = true
                colorTransferSrc = true
                clearColor = vec(0f, 0f, 0f, 0f)
                debugName = name
            }
            .also { targets.add(it) }

    /** The base mask, then the stored levels from [ReadingTextBlurConfig.firstLevel] to 15. */
    internal val levels = ArrayList<RenderToTexture>()

    private fun pass(target: RenderToTexture, fragment: String, source: RenderToTexture? = null): Mesh {
        val module =
            Module(
                    parameters(renderer) {
                        name = target.parameters.debugName
                        +target
                        vertex = ReadingShaders.source("text_mask_vertex")
                        this.fragment = fragment
                        depthTest = false
                        depthWrite = false
                        blend = false
                        textureResolver = { texture ->
                            if (texture.name == "source" && source != null)
                                fromViews(listOf(source), texture.name, sampler)
                            else null
                        }
                    },
                )
                .pointer()
        val mesh = Mesh(renderer, module).resize(6, 0)
        mesh.instanceCount = shapes.size
        mesh.push["entries"] = entries
        module += "runs" to mesh
        target += "prepare" to module
        check(module.current.valid) { "Cannot prepare text blur: ${target.parameters.debugName}" }
        preparationModules.add(module)
        return mesh
    }

    val drawModule: ModulePointer
    private val drawMesh: Mesh
    private var prepared = false
    private var closed = false
    var preparationCount = 0
        private set

    /** Pipelines recorded by one preparation: the same for one run or a thousand. */
    val preparationPasses get() = preparationModules.size

    val bytes: Long
        get() = targets.sumOf { it.width.toLong() * it.height * atlas.pages * 2L }

    init {
        val base = target(atlas.width, atlas.height, "reading-text-mask")
        levels.add(base)
        pass(base, ReadingShaders.source("text_mask_fragment"))
        var previous = base
        var previousLevel = 0
        for (level in first until ReadingBlurLevels.count) {
            val width = atlas.levelWidth(level)
            val height = atlas.levelHeight(level)
            val horizontal = target(width, previous.height, "reading-text-gaussian-$level-h")
            val vertical = target(width, height, "reading-text-gaussian-$level-v")
            val sigma = ReadingBlurLevels.increment(level, previousLevel)
            pass(horizontal, ReadingShaders.source("text_gaussian_fragment"), previous).push["pass"] =
                Vector4f(previous.width.toFloat(), previous.height.toFloat(), sigma, 0f)
            pass(vertical, ReadingShaders.source("text_gaussian_fragment"), horizontal).push["pass"] =
                Vector4f(horizontal.width.toFloat(), horizontal.height.toFloat(), sigma, 1f)
            levels.add(vertical)
            previous = vertical
            previousLevel = level
        }
        check(bytes == atlas.bytes) { "Text blur atlas allocated $bytes bytes, planned ${atlas.bytes}" }
        drawModule =
            Module(
                    parameters(renderer) {
                        name = "reading-local-text-blur"
                        stereo.configure(this)
                        +output
                        vertex = ReadingShaders.source("text_blur_vertex")
                        fragment = ReadingShaders.source("text_blur_fragment")
                        depthTest = false
                        depthWrite = false
                        blend = true
                        srcColor = VK_BLEND_FACTOR_ONE
                        dstColor = VK_BLEND_FACTOR_ONE
                        srcAlpha = VK_BLEND_FACTOR_ONE
                        dstAlpha = VK_BLEND_FACTOR_ONE
                        textureResolver = { texture ->
                            // Unstored fine levels are never sampled; bind the narrowest stored one.
                            val n = texture.name.removePrefix("mask").toIntOrNull()
                            if (n != null && n in 1 until ReadingBlurLevels.count)
                                fromViews(listOf(levels[(n - first).coerceAtLeast(0) + 1]), texture.name, sampler)
                            else null
                        }
                    },
                )
                .pointer()
        check(drawModule.current.valid) { "Cannot build the cached text blur drawing module" }
        drawModule.current.liveUniformStructures.getValue("TextBlurTone").bind("appearance") { config.appearance }
        drawMesh = Mesh(renderer, drawModule)
        drawMesh.resize(0, 0)
        drawMesh.push.bindPushConstant("labels", { labelBuffer }) { error("Missing text blur push-constant member") }
        drawMesh.push["entries"] = entries
        drawMesh.push["clipPlane"] = Vector4f()
        drawModule += "blurred-words" to drawMesh
    }

    private fun capacity(i: Int) = atlas.entries[i].capacity

    fun mix(shape: ReadingText, radius: Float): ReadingBlurLevels.Mix? {
        val i = index[shape] ?: return null
        return ReadingBlurLevels.mix(radius.coerceAtMost(capacity(i)), capacity(i), first)
    }

    fun supports(shape: ReadingText, radius: Float): Boolean {
        val i = index[shape] ?: return false
        return radius <= capacity(i)
    }

    fun prepare(command: CommandBuffer, index: Int) {
        if (prepared || closed) return
        entries.mapAndWrite_bytes {
            clear()
            for ((i, shape) in shapes.withIndex()) {
                val entry = atlas.entries[i]
                val uv = atlas.uv(entry)
                putLong(slugData.getValue(shape).getGPUAddress(command))
                putLong(0L)
                putFloat(entry.bounds.x)
                putFloat(entry.bounds.y)
                putFloat(entry.bounds.z)
                putFloat(entry.bounds.w)
                putFloat(entry.sigma)
                putFloat(config.maximumRadius.toFloat())
                putFloat(config.sigmaCutoff)
                putFloat(entry.page.toFloat())
                putFloat(uv.x)
                putFloat(uv.y)
                putFloat(uv.z)
                putFloat(uv.w)
            }
        }
        for (target in targets) target.render(command, index)
        prepared = true
        preparationCount++
    }

    /** One record per blurred label, then one instanced draw: O(labels) per frame. */
    fun update(labels: List<ReadingLabel>, model: Matrix4f, colour: Vector4f, encode: (Vector4f) -> Vector4f = { it }) {
        var count = 0
        val local = Matrix4f()
        labelBuffer.mapAndWrite_bytes {
            clear()
            for (word in labels) {
                if (count >= maximumLabels) break
                if (word.blur <= 0f) continue
                val i = index[word.shape] ?: continue
                val mix = ReadingBlurLevels.mix(word.blur.coerceAtMost(capacity(i)), capacity(i), first)
                val tint = encode(Vector4f(colour).mul(word.color).apply { w *= word.opacity * mix.cached })
                if (tint.w == 0f) continue
                local.set(model).translate(word.position).rotate(word.orientation).rotateZ(word.rotation).scale(word.scale)
                putFloat(local.m00); putFloat(local.m01); putFloat(local.m02); putFloat(local.m03)
                putFloat(local.m10); putFloat(local.m11); putFloat(local.m12); putFloat(local.m13)
                putFloat(local.m20); putFloat(local.m21); putFloat(local.m22); putFloat(local.m23)
                putFloat(local.m30); putFloat(local.m31); putFloat(local.m32); putFloat(local.m33)
                putFloat(tint.x); putFloat(tint.y); putFloat(tint.z); putFloat(tint.w)
                putFloat(mix.low.toFloat()); putFloat(mix.high.toFloat()); putFloat(mix.fraction); putFloat(i.toFloat())
                count++
            }
        }
        drawMesh.resize(if (count == 0) 0 else 6, 0)
        drawMesh.instanceCount = count.coerceAtLeast(1)
        blurredLabels = count
    }

    /** Labels drawn from the cache in the latest frame. */
    var blurredLabels = 0
        private set

    /** Frost captures set a clip plane per surface; push constants keep each capture's own plane. */
    fun setClipPlane(plane: Vector4f) {
        drawMesh.push["clipPlane"] = Vector4f(plane)
    }

    override fun close() {
        if (closed) return
        closed = true
        // The retired draw pipeline and descriptors can still be used by submitted eye frames.
        renderer.cleanup.add {
            preparationModules.forEach { it.current.cleanup() }
            drawModule.current.cleanup()
            entries.buffers.forEach { it.cleanup() }
            labelBuffer.buffers.forEach { it.cleanup() }
            sampler.cleanup()
            targets.forEach { target ->
                target.imageViewArray.forEach { it.imageView.cleanup() }
                target.colorImageRefs.filterNotNull().forEach { it.cleanup() }
            }
        }
    }

    companion object {
        /** Slug address, padding, padded bounds, metrics (sigma, tap limit, cutoff, page), atlas UV rectangle. */
        const val ENTRY_BYTES = 64L

        /** Text-local to world matrix, tint, levels (low, high, fraction, entry index). */
        const val LABEL_BYTES = 96L
    }
}
