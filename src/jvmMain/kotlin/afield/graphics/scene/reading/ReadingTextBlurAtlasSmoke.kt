package afield.graphics.scene.reading

import afield.graphics.text.Typefaces
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.targets.MultiviewStereoTarget
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import afield.math.linalg.*
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.*
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.reading.text-blur-atlas
runner: jvm-main
entrypoint: afield.graphics.scene.reading.ReadingTextBlurAtlasSmoke
requiresDisplay: true
tags: [smoke, vulkan, stereo, reading]
timeoutSec: 300
expect:
  exitCode: 0
  stdoutContains:
    - "Reading text blur atlas PASSED"
  stdoutNotContains:
    - "VUID-"
    - "Validation Error"
  stderrNotContains:
    - "VUID-"
    - "Validation Error"
*/
/**
 * One hundred blurred runs of mixed lengths and capacities share one atlas. Measures construction,
 * preparation and bytes, then checks real readbacks: each probed word's cached blur is a Gaussian
 * of its own analytic Slug image (energy kept, wider, falling off monotonically, right side up),
 * from both atlas pages, with green still carrying coverage. `--arg runs=150 --arg measure` only measures.
 */
object ReadingTextBlurAtlasSmoke {
    private val vocabulary = listOf(
        "spring", "glyph", "fjord", "quickly", "weather", "proof", "lemma", "every", "bounded", "sequence",
        "has", "a", "convergent", "subsequence", "hence", "the", "limit", "point", "lies", "in", "closure",
        "of", "set", "compact", "therefore", "by", "induction", "we", "obtain", "claim",
    )

    @JvmStatic
    fun main(args: Array<String>) {
        // Arguments: an optional field-slug path, then runs=N, minimum=M (text_one uses 512), measure.
        val options = args.filter { '=' in it }.associate { it.substringBefore('=') to it.substringAfter('=') }
        val count = options["runs"]?.toInt() ?: 100
        val measureOnly = "measure" in args
        val helper = args.firstOrNull { '=' !in it && it != "measure" }
        Options.enableVR = false
        Options.enableHDR = false
        Options.validate = true
        val window = Window("Reading text blur atlas")
        val renderer = Renderer(window)
        val stereo = MultiviewStereoTarget(renderer, 800, 600, withDepth = false)
        stereo.stereoCamera.base.at = Vector3f(0f, 0f, 2.35f)
        stereo.stereoCamera.base.target = Vector3f()
        val capacities = listOf(.3f, .6f, 1f, 1.5f, 2.5f)
        val random = java.util.Random(11)
        val phrases = LinkedHashSet<String>()
        // The first runs are single words, the probes; the rest are phrases of up to five words (one Slug atlas per run).
        vocabulary.take(4).forEach { phrases.add(it) }
        while (phrases.size < count) phrases.add(List(1 + random.nextInt(5)) { vocabulary[random.nextInt(vocabulary.size)] }.joinToString(" "))
        val graph = readingDiagram {
            for ((i, phrase) in phrases.take(count).withIndex())
                text("t$i", phrase, point("p$i", 100f + 3f * i, 0f, pinned = true)) { blurCapacity = capacities[i % capacities.size] }
        }
        val slugStart = System.nanoTime()
        val player = ReadingDiagramPlayer.prepare(graph, Typefaces.named("Serif", 100),
            File(helper ?: "native/field-slug/build/field-slug"), diagramScore(graph, 10.0) {})
        player.playback.playing = false
        val slugMs = (System.nanoTime() - slugStart) / 1e6
        check(player.blurRequests.size == count) { "Expected $count blur requests, found ${player.blurRequests.size}" }

        val constructStart = System.nanoTime()
        val config = ReadingTextBlurConfig(minimumSize = options["minimum"]?.toInt() ?: 128)
        val drawing = StereoDiagramRenderer(renderer, stereo, player, textBlurConfig = config)
        val constructMs = (System.nanoTime() - constructStart) / 1e6
        drawing.followReader = false
        val cache = requireNotNull(drawing.textBlurCache)

        fun frame() {
            val before = renderer.frameCounter
            val deadline = System.nanoTime() + 5_000_000_000L
            do {
                window.pollEvents()
                renderer.render()
                check(renderer.lastRenderFailure == null) { renderer.lastRenderFailure.toString() }
            } while (renderer.frameCounter == before && System.nanoTime() < deadline)
            check(renderer.frameCounter > before) { "No frame submitted" }
        }
        fun decode(bytes: ByteArray): FloatArray {
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            return FloatArray(bytes.size / 2) { java.lang.Float.float16ToFloat(b.getShort(it * 2)) }
        }
        val w = drawing.compositor.sharp.width
        val h = drawing.compositor.sharp.height
        /** The left eye's RGBA scene before compositing. */
        fun scene(): FloatArray {
            val request = drawing.compositor.sharp.readPixelsAsync()
            val deadline = System.nanoTime() + 15_000_000_000L
            while (!request.isDone && System.nanoTime() < deadline) frame()
            check(request.isDone) { "Scene readback timed out" }
            return decode(request.get()).copyOf(w * h * 4)
        }
        fun save(name: String) {
            val path = File(System.getProperty("java.io.tmpdir"), "reading-blur-atlas-$name.jpg")
            val request = drawing.compositor.sharp.saveJpgAsync(path.absolutePath)
            val deadline = System.nanoTime() + 15_000_000_000L
            while (!request.isDone && System.nanoTime() < deadline) frame()
            check(request.isDone) { "Image save timed out" }
            request.get()
            println("saved ${path.absolutePath}")
        }

        try {
            // Preparation runs inside the first frame; the last level's readback is queued behind it.
            val last = cache.levels.last().readPixelsAsync()
            val prepareStart = System.nanoTime()
            frame()
            val firstFrameMs = (System.nanoTime() - prepareStart) / 1e6
            val deadline = System.nanoTime() + 60_000_000_000L
            while (!last.isDone && System.nanoTime() < deadline) frame()
            check(last.isDone) { "Text blur preparation never completed" }
            val prepareMs = (System.nanoTime() - prepareStart) / 1e6
            val lastLevel = decode(last.get())
            check(lastLevel.all { it.isFinite() } && lastLevel.any { it > 0f }) { "Widest level is empty" }
            val atlas = cache.atlas
            println(
                "Text blur atlas: runs=$count atlas=${atlas.width}x${atlas.height}x${atlas.pages} first level=${drawing.textBlurConfig.firstLevel} " +
                    "bytes=${drawing.textBlurCacheBytes} (${"%.1f".format(drawing.textBlurCacheBytes / 1048576.0)} MiB) " +
                    "pipelines=${drawing.textBlurPreparationPasses}+1 slug=${"%.0f".format(slugMs)}ms construct=${"%.0f".format(constructMs)}ms " +
                    "firstFrame=${"%.0f".format(firstFrameMs)}ms prepared=${"%.0f".format(prepareMs)}ms",
            )
            check(drawing.textBlurCacheBytes == atlas.bytes && drawing.textBlurCacheBytes <= drawing.maximumTextBlurBytes)
            check(drawing.textBlurPreparationPasses == 1 + 2 * (ReadingBlurLevels.count - drawing.textBlurConfig.firstLevel))
            check(drawing.textBlurPreparationCount == 1)
            if (measureOnly) {
                println("Reading text blur atlas MEASURED")
                return
            }
            // The packer chooses one page or two by bytes; 100 runs fit on one 4448x4288 page, so either is correct.

            // Probe single words on every page the packer used, one at a time at the origin.
            // Short probes (every vocabulary word but 'a' has an ascender or descender) show an upside-down cache.
            val probes = (0 until count).filter { phrases.elementAt(it).length >= 5 }
                .groupBy { atlas.entries[it].page }.values.flatMap { page -> page.sortedBy { phrases.elementAt(it).length }.take(2) }
            check(probes.all { phrases.elementAt(it).length <= 24 }) { "Probes too long to stay in view: ${probes.map { phrases.elementAt(it) }}" }
            check(probes.map { atlas.entries[it].page }.toSet().size == atlas.pages) { "Probes do not cover every page" }
            frame()
            val background = scene()
            for (probe in probes) {
                val text = graph.text("t$probe")
                graph.point("p$probe").rest.x = 0f
                player.resetPositions()
                text.blur = 0f
                val sharp = scene()
                // Half the capacity, at most a quarter em: fully cached, and the halo stays in view.
                val radius = min(.25f, .5f * text.blurCapacity)
                text.blur = radius
                val blurred = scene()
                if (probe == probes.first()) save("blurred-${phrases.elementAt(probe)}")
                text.blur = 0f
                if (probe == probes.first()) save("sharp-${phrases.elementAt(probe)}")
                check(drawing.textBlurNeedsRebuild.not())
                graph.point("p$probe").rest.x = 100f + 3f * probe
                player.resetPositions()

                val s = FloatArray(w * h) { max(0f, sharp[it * 4] - background[it * 4]) }
                val b = FloatArray(w * h) { max(0f, blurred[it * 4] - background[it * 4]) }
                val green = FloatArray(w * h) { blurred[it * 4 + 1] - background[it * 4 + 1] }
                val sharpEnergy = s.sum()
                val blurredEnergy = b.sum()
                check(sharpEnergy > 50f) { "Probe ${phrases.elementAt(probe)} is not visible" }
                // Nothing may touch the image border, or energy would leave the frame.
                val border = (0 until w).sumOf { (b[it] + b[(h - 1) * w + it]).toDouble() } + (0 until h).sumOf { (b[it * w] + b[it * w + w - 1]).toDouble() }
                check(border < 1e-3 * blurredEnergy) { "Blurred probe reaches the image border" }
                val energy = blurredEnergy / sharpEnergy
                fun footprint(image: FloatArray) = (.02f * image.max()).let { floor -> image.count { it > floor } }
                val widening = footprint(b).toDouble() / footprint(s)
                // Green is control coverage; with neutral appearance light equals coverage.
                val greenError = (0 until w * h).maxOf { abs(green[it] - b[it]) }
                // Fit a CPU Gaussian of the sharp image; it must also beat the vertically flipped word.
                val c = crop(s, b, w, h)
                val fit = fitGaussian(c.sharp, c.blurred, c.w, c.h)
                val flipped = gaussianError(flipVertically(c.sharp, c.w, c.h), c.blurred, c.w, c.h, fit.first)
                // Monotone falloff right of the word along its middle row.
                val rows = (0 until h).filter { y -> (0 until w).any { s[y * w + it] > 0f } }
                val middle = (rows.first() + rows.last()) / 2
                val right = (0 until w).last { x -> rows.any { y -> s[y * w + x] > 0f } }
                val profile = (right until w).map { b[middle * w + it] }
                val rises = profile.zipWithNext().maxOf { (a, c) -> c - a }
                println(
                    "probe '${phrases.elementAt(probe)}' page=${atlas.entries[probe].page} capacity=${text.blurCapacity} blur=$radius " +
                        "energy=${"%.3f".format(energy)} widening=${"%.2f".format(widening)} sigma=${"%.2f".format(fit.first)}px " +
                        "fitError=${"%.3f".format(fit.second)} flippedError=${"%.3f".format(flipped)} rise=${"%.4f".format(rises)} green=${"%.4f".format(greenError)}",
                )
                check(abs(energy - 1) < .08) { "Cached blur changed energy: $energy" }
                check(widening > 1.3) { "Cached blur did not widen the word: $widening" }
                check(fit.first > 1f && fit.second < .15f) { "Not a Gaussian of the sharp word: sigma=${fit.first} error=${fit.second}" }
                check(fit.second < .7f * flipped) { "Cached blur is upside down: ${fit.second} vs flipped $flipped" }
                check(rises < .01f * b.max()) { "Falloff is not monotone: $rises" }
                check(greenError < 4e-3f) { "Green no longer carries coverage: $greenError" }
            }
            // Contrast shapes light only; green stays identical.
            val probe = probes.first()
            graph.point("p$probe").rest.x = 0f
            player.resetPositions()
            graph.text("t$probe").blur = .2f
            val linear = scene()
            drawing.textBlurConfig.appearance.y = 1.8f
            val shaped = scene()
            drawing.textBlurConfig.appearance.y = 1f
            check(linear.indices.filter { it % 4 == 1 }.all { linear[it] == shaped[it] }) { "Appearance changed green control data" }
            check(shaped.indices.filter { it % 4 == 0 }.sumOf { shaped[it].toDouble() } < .9 * linear.indices.filter { it % 4 == 0 }.sumOf { linear[it].toDouble() })
            // Exceeding a run's capacity asks for a rebuild instead of drawing a wrong blur.
            graph.text("t$probe").blur = graph.text("t$probe").blurCapacity * 1.5f
            frame()
            check(drawing.textBlurNeedsRebuild) { "Exceeding capacity did not request a rebuild" }
            graph.text("t$probe").blur = 0f
            frame()
            check(drawing.textBlurPreparationCount == 1) { "Preparation repeated" }
            println("Reading text blur atlas PASSED: $count runs, ${drawing.textBlurCacheBytes / 1048576} MiB, ${drawing.textBlurPreparationPasses}+1 pipelines, prepared in ${"%.0f".format(prepareMs)} ms")
        } finally {
            drawing.close()
            repeat(40) { frame() }
            renderer.renderList.preTargets.remove("stereo-multiview", stereo)
            renderer.cleanup()
        }
        exitProcess(0)
    }

    private class Crop(val sharp: FloatArray, val blurred: FloatArray, val w: Int, val h: Int)

    /** Both images inside the blurred support (everything above 1e-5 of its peak) plus a margin. */
    private fun crop(sharp: FloatArray, blurred: FloatArray, w: Int, h: Int): Crop {
        val peak = blurred.max()
        val inside = (0 until w * h).filter { blurred[it] > 1e-5f * peak || sharp[it] > 0f }
        val x0 = max(0, inside.minOf { it % w } - 8)
        val x1 = min(w - 1, inside.maxOf { it % w } + 8)
        val y0 = max(0, inside.minOf { it / w } - 8)
        val y1 = min(h - 1, inside.maxOf { it / w } + 8)
        val cw = x1 - x0 + 1
        val ch = y1 - y0 + 1
        fun cut(image: FloatArray) = FloatArray(cw * ch) { image[(y0 + it / cw) * w + x0 + it % cw] }
        return Crop(cut(sharp), cut(blurred), cw, ch)
    }

    private fun flipVertically(image: FloatArray, w: Int, h: Int): FloatArray {
        val rows = (0 until h).filter { y -> (0 until w).any { image[y * w + it] > 0f } }
        val (a, z) = rows.first() to rows.last()
        return FloatArray(w * h) { i ->
            val y = i / w
            if (y in a..z) image[(a + z - y) * w + i % w] else 0f
        }
    }

    private fun blur(image: FloatArray, w: Int, h: Int, sigma: Float): FloatArray {
        val r = ceil(4 * sigma).toInt()
        val k = FloatArray(2 * r + 1) { exp(-.5f * (it - r).toFloat().pow(2) / (sigma * sigma)) }.let { k -> val t = k.sum(); FloatArray(k.size) { k[it] / t } }
        val a = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var t = 0f
            for (j in -r..r) { val xx = x + j; if (xx in 0 until w) t += image[y * w + xx] * k[j + r] }
            a[y * w + x] = t
        }
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var t = 0f
            for (j in -r..r) { val yy = y + j; if (yy in 0 until h) t += a[yy * w + x] * k[j + r] }
            out[y * w + x] = t
        }
        return out
    }

    /** Relative L2 error of a CPU Gaussian of [sharp] against [blurred], over [blurred]'s support. */
    private fun gaussianError(sharp: FloatArray, blurred: FloatArray, w: Int, h: Int, sigma: Float): Float {
        val g = blur(sharp, w, h, sigma)
        var e = 0.0
        var n = 0.0
        for (i in g.indices) { e += (g[i] - blurred[i]).toDouble().pow(2); n += blurred[i].toDouble().pow(2) }
        return sqrt(e / n).toFloat()
    }

    /** Best screen-space sigma by golden-section search, and its relative L2 error. */
    private fun fitGaussian(sharp: FloatArray, blurred: FloatArray, w: Int, h: Int): Pair<Float, Float> {
        var a = .5f
        var b = 24f
        val g = (sqrt(5f) - 1) / 2
        var c = b - g * (b - a)
        var d = a + g * (b - a)
        var fc = gaussianError(sharp, blurred, w, h, c)
        var fd = gaussianError(sharp, blurred, w, h, d)
        repeat(14) {
            if (fc < fd) { b = d; d = c; fd = fc; c = b - g * (b - a); fc = gaussianError(sharp, blurred, w, h, c) }
            else { a = c; c = d; fc = fd; d = a + g * (b - a); fd = gaussianError(sharp, blurred, w, h, d) }
        }
        return if (fc < fd) c to fc else d to fd
    }
}
