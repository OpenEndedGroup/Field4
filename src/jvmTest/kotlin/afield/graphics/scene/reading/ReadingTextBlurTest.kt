package afield.graphics.scene.reading

import afield.geometry.path.FLine
import afield.graphics.text.*
import afield.graphics.text.slug.SlugPath
import afield.math.linalg.Vector4f
import kotlin.math.*
import kotlin.test.*

class ReadingTextBlurTest {
    @Test
    fun interpolationPreservesVarianceAndReturnsToAnalyticSlug() {
        val capacity = 1.6f
        for (first in listOf(1, ReadingTextBlurConfig().firstLevel, 11)) {
            assertEquals(0f, ReadingBlurLevels.mix(0f, capacity, first).cached)
            for (i in 1..1000) {
                val radius = capacity * i / 1000f
                val mix = ReadingBlurLevels.mix(radius, capacity, first)
                assertTrue(mix.low >= first, "level ${mix.low} is not stored when the first is $first")
                val a = ReadingBlurLevels.sigma(mix.low).pow(2)
                val b = ReadingBlurLevels.sigma(mix.high).pow(2)
                val variance = (a + (b - a) * mix.fraction) * mix.cached
                assertEquals((radius / capacity).pow(2), variance, 2e-6f)
                assertTrue(mix.fraction in 0f..1f && mix.cached in 0f..1f)
            }
            assertEquals(15, ReadingBlurLevels.mix(capacity, capacity, first).high)
        }
        assertFailsWith<IllegalArgumentException> { ReadingBlurLevels.mix(2f, 1f) }
        assertFailsWith<IllegalArgumentException> { ReadingBlurLevels.mix(Float.NaN, 1f) }
    }

    @Test
    fun incrementalGaussiansAccumulateFromTheFirstStoredLevel() {
        for (config in listOf(ReadingTextBlurConfig(), ReadingTextBlurConfig(256, 128), ReadingTextBlurConfig(texelsPerSigma = 256f))) {
            var variance = 0f
            var previous = 0
            for (level in config.firstLevel until ReadingBlurLevels.count) {
                variance += ReadingBlurLevels.increment(level, previous).pow(2)
                assertEquals(ReadingBlurLevels.sigma(level).pow(2), variance, 1e-6f)
                previous = level
            }
        }
    }

    @Test
    fun levelScheduleStoresOnlyResolvedLevelsAndHalvesExactly() {
        for (config in listOf(
            ReadingTextBlurConfig(),
            ReadingTextBlurConfig(2048, 1024, 512, 2),
            ReadingTextBlurConfig(512, 256, 64, 3, 96, 4.5f),
            ReadingTextBlurConfig(texelsPerSigma = 128f, levelsPerHalving = 1),
        )) {
            val k = config.sigmaTexels
            val first = config.firstLevel
            // The first stored Gaussian spans a base texel; the one before it would not.
            assertTrue(k * ReadingBlurLevels.sigma(first) >= 1f - 1e-4f)
            if (first > 1) assertTrue(k * ReadingBlurLevels.sigma(first - 1) < 1f)
            var previous = 0
            for (level in first until ReadingBlurLevels.count) {
                val shift = config.shift(level)
                assertTrue(shift - previous in 0..1, "levels never more than halve: $config $level")
                assertTrue(shift <= (level - first + 1) / config.levelsPerHalving)
                val own = k * ReadingBlurLevels.sigma(level) / (1 shl shift)
                assertTrue(own >= (if (shift > 0) config.minimumLevelSigma else 1f) - 1e-3f, "level $level spans $own texels")
                previous = shift
            }
            assertEquals(1 shl config.shift(15), config.alignment)
        }
        assertEquals(5, ReadingTextBlurConfig().firstLevel)
        assertEquals(32, ReadingTextBlurConfig().alignment)
    }

    private fun mixedRuns(count: Int, seed: Long = 7): List<ReadingBlurAtlas.Run> {
        val random = java.util.Random(seed)
        return List(count) {
            val em = listOf(64f, 100f, 160f)[random.nextInt(3)]
            val length = em * (.5f + random.nextFloat() * 14f)
            ReadingBlurAtlas.Run(Vector4f(-3f, -.25f * em, length, .8f * em), em, listOf(.2f, .5f, .8f, 1.2f, 2f, 3f)[random.nextInt(6)])
        }
    }

    @Test
    fun atlasPacksWithoutOverlapAlignedPaddedAndAtTheSameUvInEveryLevel() {
        for (config in listOf(ReadingTextBlurConfig(), ReadingTextBlurConfig(512, 256, 64, 3, 96, 4.5f), ReadingTextBlurConfig(sigmaCutoff = 6f))) {
            for (count in listOf(1, 2, 25, 150)) {
                val runs = mixedRuns(count)
                val atlas = ReadingBlurAtlas.plan(runs, config)
                val align = config.alignment
                assertEquals(0, atlas.width % align)
                assertEquals(0, atlas.height % align)
                assertTrue(atlas.pages in 1..2 && atlas.width <= ReadingBlurAtlas.maximumPageSize && atlas.height <= ReadingBlurAtlas.maximumPageSize)
                for ((i, e) in atlas.entries.withIndex()) {
                    val run = runs[i]
                    assertTrue(e.page in 0 until atlas.pages && e.x >= 0 && e.y >= 0 && e.x + e.w <= atlas.width && e.y + e.h <= atlas.height)
                    assertTrue(e.x % align == 0 && e.y % align == 0 && e.w % align == 0 && e.h % align == 0)
                    // Padding of at least cutoff x maximum sigma keeps every level zero at the rectangle's edge.
                    val pad = config.sigmaCutoff * e.sigma * (1 - 1e-5f)
                    assertEquals(kotlin.math.max(.5f, run.capacity) * run.em, e.sigma)
                    assertTrue(e.bounds.x <= run.bounds.x - pad && e.bounds.y <= run.bounds.y - pad)
                    assertTrue(e.bounds.z >= run.bounds.z + pad && e.bounds.w >= run.bounds.w + pad)
                    // Padded bounds map exactly onto the rectangle at the run's own density.
                    val perUnit = config.sigmaTexels / e.sigma
                    assertEquals(e.w.toFloat(), (e.bounds.z - e.bounds.x) * perUnit, e.w * 1e-4f)
                    assertEquals(e.h.toFloat(), (e.bounds.w - e.bounds.y) * perUnit, e.h * 1e-4f)
                    val uv = atlas.uv(e)
                    for (level in config.firstLevel until ReadingBlurLevels.count) {
                        val shift = config.shift(level)
                        val w = atlas.levelWidth(level)
                        val h = atlas.levelHeight(level)
                        assertEquals(atlas.width, w shl shift)
                        assertEquals(atlas.height, h shl shift)
                        assertEquals(uv.x, (e.x shr shift) / w.toFloat())
                        assertEquals(uv.y, (e.y shr shift) / h.toFloat())
                        assertEquals(uv.z, ((e.x + e.w) shr shift) / w.toFloat())
                        assertEquals(uv.w, ((e.y + e.h) shr shift) / h.toFloat())
                    }
                    for (o in atlas.entries.subList(i + 1, atlas.entries.size)) assertFalse(e.overlaps(o), "$e overlaps $o")
                }
            }
        }
    }

    @Test
    fun atlasMemoryFollowsTextAreaAndStaysInBudget() {
        val config = ReadingTextBlurConfig()
        fun run(length: Float, capacity: Float = 1f) = ReadingBlurAtlas.Run(Vector4f(0f, -25f, length, 75f), 100f, capacity)
        fun bytes(runs: List<ReadingBlurAtlas.Run>) = ReadingBlurAtlas.plan(runs, config).bytes
        fun area(runs: List<ReadingBlurAtlas.Run>) = ReadingBlurAtlas.plan(runs, config).entries.sumOf { it.w.toLong() * it.h }
        // Twice the runs, about twice the memory; a long line costs more than a short word.
        val short = List(60) { run(300f) }
        val doubled = List(120) { run(300f) }
        val ratio = bytes(doubled).toDouble() / bytes(short)
        assertTrue(ratio in 1.7..2.4, "120/60 runs cost $ratio")
        assertTrue(area(List(60) { run(3000f) }) > 2 * area(short))
        // Packing waste stays bounded: allocated base texels within 1.6x of the rectangles.
        for (count in listOf(25, 70, 150)) {
            val runs = mixedRuns(count)
            val atlas = ReadingBlurAtlas.plan(runs, config)
            val used = atlas.entries.sumOf { it.w.toLong() * it.h }
            val allocated = atlas.width.toLong() * atlas.height * atlas.pages
            assertTrue(allocated <= used * 1.6 + config.alignment * config.alignment * 4, "$count runs: $allocated texels for $used")
            assertTrue(atlas.bytes < 2L * 1024 * 1024 * 1024 / 4, "$count runs need ${atlas.bytes} bytes")
            println("atlas $count mixed runs: ${atlas.width}x${atlas.height}x${atlas.pages}, ${atlas.bytes / (1024 * 1024)} MiB, fill ${used * 100 / allocated}%")
        }
        assertEquals(0L, config.estimatedBytes(0))
        assertEquals(0L, config.estimatedBytes(emptyMap()))
        assertTrue(config.estimatedBytes(2) > config.estimatedBytes(1))
        assertFailsWith<IllegalArgumentException> { ReadingTextBlurConfig(levelsPerHalving = 0) }
        assertFailsWith<IllegalArgumentException> { ReadingTextBlurConfig(maximumRadius = 513) }
        assertFailsWith<IllegalArgumentException> { ReadingTextBlurConfig(sigmaCutoff = Float.NaN) }
        assertFailsWith<IllegalArgumentException> { ReadingTextBlurConfig(texelsPerSigma = 1f) }
        // A run too long for one page at its density is refused with a reason, not silently clipped.
        assertFailsWith<IllegalArgumentException> { ReadingBlurAtlas.plan(listOf(run(1e6f, .5f)), config) }
    }

    private fun graph() = readingDiagram {
        val p = point("p", 0, 0, pinned = true)
        text("word", "weather", p) { blur = .1f }
    }

    @Test
    fun slowBlurInAndOutIsSeekableAndIndependentOfOpacity() {
        val graph = graph()
        val word = graph.text("word")
        val score =
            diagramScore(graph, 24.0) {
                blurIn(word, at = 0.0, seconds = 6.0, radius = .8f)
                blurOut(word, at = 14.0, seconds = 8.0, radius = 1.2f)
            }
        assertEquals(.8f, score.pose(word, 0.0).blur)
        assertEquals(0f, score.pose(word, 6.0).blur)
        assertEquals(.6f, score.pose(word, 18.0).blur, 1e-6f)
        assertEquals(1.2f, score.pose(word, 22.0).blur)
        assertEquals(.8f, score.pose(word, 0.0).blur)
        for (t in listOf(0.0, 3.0, 6.0, 18.0, 22.0)) assertEquals(1f, score.pose(word, t).opacity)
        assertEquals(2f, score.blurCapacities.getValue(word))
        assertEquals(.1f, word.blur)
        assertEquals(0f, word.blurCapacity) // rescoring never mutates the graph's reservation
    }

    @Test
    fun labelsCarryBlurAndPreparedCapacityAccountsForBaseAndScore() {
        val graph = graph()
        val word = graph.text("word")
        val font = Typefaces.named("Serif", 100)
        val layout = layoutText(word.text, font)
        val atlas =
            SlugPath.decode(
                requireNotNull(javaClass.getResource("/afield/slug/curved-hole.bin")).readBytes(),
            )
        val shape = ReadingText(word.text, layout.advanceWidth.toFloat(), FLine(), atlas, layout)
        val score =
            diagramScore(graph, 20.0) { blurIn(word, at = 0.0, seconds = 5.0, radius = .8f) }
        val player = ReadingDiagramPlayer(graph, font, mapOf(word.text to shape), score)
        player.playback.playing = false
        player.update(0.0)
        assertEquals(.9f, player.labels.single().blur, 1e-6f)
        assertEquals(.9f, player.blurRequests.getValue(shape), 1e-6f)
        player.playback.seek(5.0)
        player.update(0.0)
        assertEquals(.1f, player.labels.single().blur, 1e-6f)
        word.blurCapacity = 2f
        assertEquals(2f, player.blurRequests.getValue(shape))
        assertFailsWith<IllegalArgumentException> { word.blur = -1f }
        assertFailsWith<IllegalArgumentException> { word.blurCapacity = Float.POSITIVE_INFINITY }
    }
}
