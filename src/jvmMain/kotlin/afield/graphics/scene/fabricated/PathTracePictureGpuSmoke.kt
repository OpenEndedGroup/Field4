package afield.graphics.scene.fabricated

import afield.document.workspace.loaderFile
import afield.graphics.scene.fabricated.PathTraceEmitterGpuSmoke.HEIGHT
import afield.graphics.scene.fabricated.PathTraceEmitterGpuSmoke.Shot
import afield.graphics.scene.fabricated.PathTraceEmitterGpuSmoke.WIDTH
import afield.graphics.scene.fabricated.PathTraceEmitterGpuSmoke.agree
import afield.graphics.scene.fabricated.PathTraceEmitterGpuSmoke.awaitSamples
import afield.graphics.scene.fabricated.PathTraceEmitterGpuSmoke.converge
import afield.graphics.scene.fabricated.PathTraceEmitterGpuSmoke.luminance
import afield.graphics.scene.fabricated.PathTraceEmitterGpuSmoke.rmse
import afield.graphics.scene.fabricated.PathTraceEmitterGpuSmoke.show
import afield.graphics.scene.fabricated.PathTraceEmitterGpuSmoke.writePng
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.util.Camera
import afield.math.linalg.Vector3f
import afield.media.image.Img
import afield.media.video.videoFrames
import kotlinx.coroutines.delay
import java.io.File


/**
 * Real GPU checks for `PathTracingRenderer.textureEmitterSampling`: a room lit by nothing but a
 * picture, rendered three ways that have to agree.
 *
 * The sharp comparison is between the two direct samplers, by leaf and uniformly by triangle. They
 * transport exactly the same paths at the same `maxBounces` and both converge quickly, so a wrong
 * density shows at a fraction of a percent. The comparison against BSDF sampling alone is blunter,
 * because that render is noisy, but it shares nothing with either; it is judged as in
 * [PathTraceEmitterGpuSmoke], by whether the disagreement shrinks as samples are added.
 *
 * Error at equal samples is then reported for several pictures. How much the leaves help is a
 * property of the picture: a flat one gains nothing. The footage is a frame of the hand-tinted
 * *Annabelle Serpentine Dance* that ships with fieldcv and the title card of *Ballet mécanique*, and
 * two synthetic pictures bracket them.
 */
object PathTracePictureGpuSmoke {
    private const val FILM = "python/fieldcv/samples/annabelle_serpentine_dance.mp4"

    private const val TITLES = "python/fieldcv/samples/ballet_mecanique_swing.mp4"

    private fun frame(at: Double, film: String = FILM) = videoFrames(loaderFile(film).path, width = 480, start = at, duration = 0.2).first()

    /** The opening title of *Ballet mécanique*: thin white handwriting on black. */
    private fun title() = frame(1.0, TITLES)

    /** Nine tenths of a percent of the picture lit. */
    private fun spot() = Img(480, 360, 1, FloatArray(480 * 360) { if (it % 480 in 340..379 && it / 480 in 60..99) 1f else 0f })
    private fun flat() = Img(480, 360, 1, FloatArray(480 * 360) { if (it == 0) 0.99f else 1f })

    /** A screen on the back wall over a floor, a side wall and two spheres, one rough metal. */
    private fun room(picture: Img?, brightness: Float = 10f, budget: Int = EmissionLeaves.DEFAULT_BUDGET): Pair<PathTraceScene, PathTraceScreen> {
        val scene = PathTraceScene()
        val floor = scene.material(PathTraceMaterial.plastic(0.7f, 0.7f, 0.7f, 0.45f))
        val wall = scene.material(PathTraceMaterial.diffuse(0.6f, 0.6f, 0.6f))
        val metal = scene.material(PathTraceMaterial.metal(0.9f, 0.85f, 0.8f, 0.4f))
        scene.quad(Vector3f(-4f, 0f, -3f), Vector3f(-4f, 0f, 4f), Vector3f(4f, 0f, 4f), Vector3f(4f, 0f, -3f), floor)
        scene.quad(Vector3f(-4f, 0f, 4f), Vector3f(-4f, 0f, -3f), Vector3f(-4f, 4f, -3f), Vector3f(-4f, 4f, 4f), wall)
        scene.sphere(Vector3f(-1.2f, 0.7f, -0.4f), 0.7f, wall, 40, 20)
        scene.sphere(Vector3f(1.3f, 0.6f, 0.2f), 0.6f, metal, 40, 20)
        val screen = scene.screen(Vector3f(-2f, 0.6f, -2.9f), Vector3f(2f, 0.6f, -2.9f), Vector3f(2f, 3.6f, -2.9f), Vector3f(-2f, 3.6f, -2.9f),
            480, 360, brightness, budget)
        if (picture != null) screen.show(picture)
        return scene to screen
    }
    private fun camera(renderer: Renderer) = Camera(renderer).also {
        it.at.set(0.8f, 1.9f, 6.2f); it.target.set(-0.2f, 1.1f, 0f); it.p.fov = 0.8
    }

    /** One picture on two panels, one mirrored and one flipped, facing each other over a sphere. */
    private fun mirrored(picture: Img): PathTraceScene = PathTraceScene().apply {
        val linear = FloatArray(480 * 360 * 4) { if (it % 4 == 3) 1f else picture.data[it / 4 * 3 + it % 4].let { v -> v * v } }
        val image = texture(PathTraceTexture(480, 360, linear, wrapU = 2, wrapV = 2))
        val glow = material(PathTraceMaterial.emissive(6f, 6f, 6f).copy(emissionTexture = image))
        val white = material(PathTraceMaterial.diffuse(0.7f, 0.7f, 0.7f))
        quad(Vector3f(-4f, 0f, -4f), Vector3f(-4f, 0f, 4f), Vector3f(4f, 0f, 4f), Vector3f(4f, 0f, -4f), white)
        sphere(Vector3f(0f, 0.8f, 0f), 0.8f, white, 40, 20)
        texturedQuad(Vector3f(-2.4f, 0.3f, 1.5f), Vector3f(-2.4f, 0.3f, -1.5f), Vector3f(-2.4f, 2.6f, -1.5f), Vector3f(-2.4f, 2.6f, 1.5f), glow, across = -1f)
        texturedQuad(Vector3f(2.4f, 2.6f, -1.5f), Vector3f(2.4f, 2.6f, 1.5f), Vector3f(2.4f, 0.3f, 1.5f), Vector3f(2.4f, 0.3f, -1.5f), glow)
    }

    private enum class Sampler { LEAVES, ALIAS, TRIANGLES, NONE }

    private fun PathTracingRenderer.use(sampler: Sampler) {
        emitterSampling = sampler != Sampler.NONE
        textureEmitterSampling = sampler == Sampler.LEAVES || sampler == Sampler.ALIAS
        leafTable = if (sampler == Sampler.ALIAS) EmissionLeaves.Table.ALIAS else EmissionLeaves.Table.ORDERED
    }

    private suspend fun shot(renderer: Renderer, backend: PathTracingRenderer.Backend, scene: PathTraceScene, sampler: Sampler,
                             target: Int, perFrame: Int): Shot =
        // Direct sampling reaches one segment past maxBounces, so none at four matches either at three.
        converge(renderer, backend, scene, PathTraceEnvironment.constant(0f), camera(renderer), sampler != Sampler.NONE,
            if (sampler == Sampler.NONE) 4 else 3, target, perFrame) { use(sampler) }

    /** The render thread can fit in one dispatch too many before it is paused, so ask again until it does not. */
    private suspend fun exactly(samples: Int, take: suspend () -> Shot): Shot {
        repeat(40) { take().let { if (it.samples == samples) return it } }
        error("Never stopped on exactly $samples samples")
    }

    /** Surfaces lit by the picture: not the background, and not the picture itself. */
    private fun lit(reference: Shot) = (0 until WIDTH * HEIGHT).filter {
        luminance(reference.pixels, it) in 0.002..3.0 && reference.pixels[it * 4 + 3] == 1f
    }

    /** The two scenes the samplers are compared in, by name. */
    internal val agreementScenes: Map<String, () -> PathTraceScene> = mapOf(
        "dance" to { room(frame(6.0)).first }, "mirrored panels" to { mirrored(frame(2.0)) })

    internal suspend fun agreement(renderer: Renderer, backend: PathTracingRenderer.Backend, name: String) {
        val scene = agreementScenes.getValue(name)()
        val leaves = shot(renderer, backend, scene, Sampler.LEAVES, 16384, 64)
        val triangles = shot(renderer, backend, scene, Sampler.TRIANGLES, 16384, 64)
        val pixels = lit(leaves)
        val sharp = agree(leaves.pixels, triangles.pixels, pixels)
        println("$name, leaves against triangles at ${leaves.samples} samples: $sharp")
        // The whole-image bounds are what notices a wrong density or weight: PathTraceSensitivity measured each at 1%
        // against 0.0002 or less with no fault. A 1% error in a weight moves the BSDF comparison by 0.00045 or more.
        check(sharp.global < 0.0005) { "$name: whole-image disagreement ${sharp.global}" }
        check(sharp.worstTileValue < 0.01) { "$name: tile ${sharp.worstTile} disagrees by ${sharp.worstTileValue}" }
        val alias = agree(shot(renderer, backend, scene, Sampler.ALIAS, 16384, 64).pixels, triangles.pixels, pixels)
        println("$name, the alias table against triangles: $alias")
        check(alias.global < 0.0005 && alias.worstTileValue < 0.01) { "$name: the alias table disagrees: $alias" }
        val blunt = agree(leaves.pixels, shot(renderer, backend, scene, Sampler.NONE, 32768, 64).pixels, pixels)
        val blunter = agree(leaves.pixels, shot(renderer, backend, scene, Sampler.NONE, 2048, 64).pixels, pixels)
        println("$name, leaves against BSDF sampling alone at 32768 samples: $blunt")
        println("$name, the same at 2048 samples: $blunter")
        check(blunt.global < 0.0003) { "$name: whole-image disagreement with BSDF sampling ${blunt.global}" }
        check(blunter.median / blunt.median > 2.4) { "$name: the disagreement did not shrink like noise: ${blunter.median} to ${blunt.median}" }
        println("PASS $name: three samplers converge to one image over ${pixels.size} lit pixels")
    }

    private suspend fun error(renderer: Renderer, backend: PathTracingRenderer.Backend, name: String, scene: PathTraceScene, leaves: EmissionLeaves): Double {
        val reference = shot(renderer, backend, scene, Sampler.LEAVES, 32768, 64)
        val pixels = lit(reference)
        val rows = listOf(4, 64).map { n ->
            val (leaf, triangle, alias) = listOf(Sampler.LEAVES, Sampler.TRIANGLES, Sampler.ALIAS).map {
                rmse(exactly(n) { shot(renderer, backend, scene, it, n, 1) }.pixels, reference.pixels, pixels)
            }
            println("$name at $n samples, ${pixels.size} lit pixels: RMSE ${show(triangle)} by triangle, ${show(leaf)} by leaf, " +
                "ratio ${show(triangle / leaf)} (alias table ${show(alias)}); ${leaves.count} leaves leave relative variance ${show(leaves.relativeVariance)}")
            triangle to leaf
        }
        val (byTriangle, byLeaf) = rows.last()
        return byTriangle / byLeaf
    }

    /** Variance left in the picture by each way of cutting it, without a GPU: the paper's rule beside this one's. */
    fun rules() {
        for ((name, picture) in listOf("dance 2 s" to frame(2.0), "dance 6 s" to frame(6.0), "dance 12 s" to frame(12.0), "title card" to title(), "spot" to spot())) {
            val rgba = room(picture).second.picture.texture.pixels
            fun variance(budget: Int, rule: EmissionLeaves.Rule) =
                EmissionLeaves.build(480, 360, rgba, budget = budget, rule = rule).relativeVariance
            println("$name: relative variance, uniform ${show(variance(1, EmissionLeaves.Rule.RMS))}; paper / rms at " +
                listOf(64, 250, 1000, 4000).joinToString { b ->
                    "$b leaves ${show(variance(b, EmissionLeaves.Rule.PAPER))} / ${show(variance(b, EmissionLeaves.Rule.RMS))}"
                })
        }
    }

    /** A film played into a running tracer ends at the same image as a tracer built with its last frame. */
    private suspend fun live(renderer: Renderer, backend: PathTracingRenderer.Backend) {
        val pictures = listOf(null, spot(), frame(2.0), frame(6.0), flat(), null, frame(12.0))
        val black = Img(480, 360, 1, FloatArray(480 * 360))
        val (scene, screen) = room(spot())
        val played = converge(renderer, backend, scene, PathTraceEnvironment.constant(0f), camera(renderer), true, 3, 1, 16) { lightHistory = 8 }
        check(played.samples > 0)
        val tracer = PathTracingRenderer(renderer, scene, PathTraceEnvironment.constant(0f), WIDTH, HEIGHT, camera(renderer), backend, name = "picture-live")
        val shot = tracer.use {
            tracer.maxBounces = 3; tracer.pixelJitter = 0f; tracer.samplesPerFrame = 16
            tracer.install(); awaitSamples(tracer, 32)
            for (picture in pictures) {
                val generation = tracer.resetGeneration
                screen.show(picture ?: black)
                while (tracer.resetGeneration == generation) delay(2)
                check(tracer.lastResetReason == "emission changed") { tracer.lastResetReason }
                delay(40)
            }
            val generation = tracer.resetGeneration
            awaitSamples(tracer, 16384)
            screen.show(pictures.last()!!)
            delay(60)
            check(tracer.resetGeneration == generation) { "Showing the same picture again must not restart the image" }
            tracer.paused = true
            Shot(tracer.readLinear(), tracer.samples, tracer.emitterCount)
        }
        val fresh = shot(renderer, backend, room(pictures.last()).first, Sampler.LEAVES, 16384, 64)
        val result = agree(shot.pixels, fresh.pixels, lit(fresh))
        println("after ${pictures.size} pictures, against a tracer built with the last: $result")
        check(result.global < 0.002 && result.worstTileValue < 0.01) { "A played film must end where a still one starts: $result" }
        println("PASS live pictures reach the GPU whole: image, leaves and probabilities")
    }

    /** Paths per second with each sampler, by the wall clock: the tracer is the only work the GPU has. */
    private suspend fun cost(renderer: Renderer, backend: PathTracingRenderer.Backend) {
        val rates = Sampler.entries.associateWith { mutableListOf<Double>() }
        repeat(5) {
            for (sampler in Sampler.entries) {
                val tracer = PathTracingRenderer(renderer, room(frame(6.0)).first, PathTraceEnvironment.constant(0f), 640, 360, camera(renderer), backend, name = "picture-cost")
                tracer.use {
                    tracer.maxBounces = 3; tracer.samplesPerFrame = 16
                    tracer.use(sampler)
                    tracer.install(); awaitSamples(tracer, 320)
                    val from = tracer.samples; val start = System.nanoTime()
                    awaitSamples(tracer, from + 1600)
                    rates.getValue(sampler) += (System.nanoTime() - start) / 1e6 / (tracer.samples - from)
                }
            }
        }
        println("milliseconds per sample at 640x360, three bounces, median of five: " +
            rates.entries.joinToString { (s, r) -> "${s.name.lowercase()} ${show(r.sorted()[2])} (${show(r.min())} to ${show(r.max())})" })
        val (_, screen) = room(null)
        val times = videoFrames(loaderFile(FILM).path, width = 480, start = 3.0, duration = 3.0).map { screen.show(it); screen.prepareMillis }.toList()
        println("CPU time to prepare a 480x360 picture, over ${times.size} film frames: median ${show(times.sorted()[times.size / 2])} ms, worst after warm-up ${show(times.drop(30).max())} ms")
    }

    /** The rooms at a size someone can read: four samples by leaf, four by triangle, and the converged image. */
    private suspend fun captures(renderer: Renderer, backend: PathTracingRenderer.Backend, out: File) {
        val width = 480; val height = 360
        suspend fun save(name: String, scene: PathTraceScene, sampler: Sampler, target: Int, perFrame: Int) {
            val tracer = PathTracingRenderer(renderer, scene, PathTraceEnvironment.constant(0f), width, height, camera(renderer), backend, name = "picture-capture")
            tracer.use {
                tracer.maxBounces = 3; tracer.samplesPerFrame = perFrame
                tracer.use(sampler)
                tracer.install(); awaitSamples(tracer, target)
                tracer.paused = true
                writePng(tracer.readLinear(), width, height, 1f, File(out, "$name.png"))
            }
        }
        for ((name, scene) in agreementScenes.mapKeys { it.key.substringBefore(' ') } + ("spot" to { room(spot(), 100f).first })) {
            save("${name}_leaves_4spp", scene(), Sampler.LEAVES, 4, 1)
            save("${name}_triangles_4spp", scene(), Sampler.TRIANGLES, 4, 1)
            save("${name}_reference", scene(), Sampler.LEAVES, 512, 4)
        }
        println("PASS picture captures at ${width}x$height in ${out.absolutePath}")
    }

    private fun backends(renderer: Renderer) = listOf(PathTracingRenderer.Backend.COMPUTE_BVH) +
        if (renderer.device.supportsRayQuery) listOf(PathTracingRenderer.Backend.RAY_QUERY) else emptyList()

    /**
     * The checks that catch a wrong image, on each backend the device has: the samplers agree, and a played film ends where a still
     * one starts. Call from a suspend body beneath a live renderer, or through [RayTracingGpuAudit]'s `--stage=pictures`.
     */
    suspend fun run(renderer: Renderer) {
        val backends = backends(renderer)
        for (backend in backends) {
            println("== picture backend $backend")
            for (name in agreementScenes.keys) agreement(renderer, backend, name)
            live(renderer, backend)
        }
        println("PASS path-traced picture GPU smoke on ${backends.joinToString()}")
    }

    /**
     * How much each sampler gains, what it costs, and pictures of the rooms under [outputDirectory]. It takes many minutes and
     * no catalog test runs it: [RayTracingGpuAudit]'s `--stage=picture-sweep` does.
     */
    suspend fun sweep(renderer: Renderer, outputDirectory: String) {
        rules()
        val backends = backends(renderer)
        for (backend in backends) {
            println("== picture backend $backend")
            val ratios = listOf("dance 2 s" to frame(2.0), "dance 6 s" to frame(6.0), "dance 12 s" to frame(12.0), "title card" to title(),
                "spot" to spot(), "flat" to flat())
                .associate { (name, picture) -> room(picture, if (name == "spot") 100f else 10f).let { (scene, screen) -> name to error(renderer, backend, name, scene, screen.leaves) } }
            check(ratios.getValue("spot") > 3.0) { "A small bright region should gain a lot: $ratios" }
            check(ratios.getValue("dance 6 s") > 1.0 && ratios.getValue("flat") > 0.9) { "$ratios" }
            for (budget in listOf(64, 1000)) room(frame(6.0), budget = budget).let { (scene, screen) ->
                error(renderer, backend, "dance 6 s cut to $budget", scene, screen.leaves)
            }
            cost(renderer, backend)
            captures(renderer, backend, File(outputDirectory, backend.name.lowercase()))
        }
        println("PASS path-traced picture sweep on ${backends.joinToString()}")
    }
}
