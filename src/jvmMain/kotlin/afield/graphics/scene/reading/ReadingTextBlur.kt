package afield.graphics.scene.reading

import kotlin.math.*
import afield.math.linalg.Vector4f

/**
 * Quality of the shared text blur atlas. Cached masks are local to the run, never a previous-eye
 * image.
 *
 * Every blurred run is drawn into the atlas at a density tied to its own blur capacity: its widest
 * Gaussian (capacity × em) spans [texelsPerSigma] base texels, scaled by `sqrt(width × height)`
 * relative to the 2048 × 1024 reference (so the older "cache size" knobs still trade resolution
 * for memory). Storage is therefore proportional to the run's padded area measured in units of
 * its own blur.
 *
 * Levels whose Gaussian is narrower than one base texel (capacity / [texelsPerSigma] ems: about a
 * headset pixel at reading distance for the default and typical capacities) are not stored; the
 * analytic Slug crossfade covers them. A level is downsampled only while its own Gaussian still
 * spans at least `minimumSize / 128` of its texels, and no faster than once every
 * [levelsPerHalving] levels.
 */
data class ReadingTextBlurConfig(
    /** With [height], scales [texelsPerSigma] by `sqrt(width × height / (2048 × 1024))`. */
    val width: Int = 2048,
    val height: Int = 1024,
    /** Downsampled levels keep their Gaussian at least `minimumSize / 128` texels wide (128 → one). */
    val minimumSize: Int = 128,
    val levelsPerHalving: Int = 2,
    val maximumRadius: Int = 128,
    val sigmaCutoff: Float = 4f,
    /** Base texels across one widest Gaussian (capacity × em), before the width/height scale. */
    val texelsPerSigma: Float = 32f,
) {
    /** Linear light gain and post-blur coverage exponent; (1,1) preserves the normalized masks. */
    val appearance = Vector4f(1f, 1f, 0f, 0f)

    init {
        require(width >= minimumSize && height >= minimumSize && minimumSize >= 32)
        require(width <= 8192 && height <= 8192)
        require(levelsPerHalving in 1..8 && maximumRadius in 4..512)
        require(sigmaCutoff.isFinite() && sigmaCutoff in 2f..6f)
        require(texelsPerSigma.isFinite() && texelsPerSigma in 4f..512f)
        require(sigmaTexels in 4f..1024f) { "Text blur density of $sigmaTexels texels per sigma is out of range" }
    }

    /** Effective base texels across a run's widest Gaussian. */
    val sigmaTexels: Float get() = texelsPerSigma * sqrt(width.toFloat() * height / (2048f * 1024f))

    /** Smallest Gaussian, in its own level's texels, that a downsampled level keeps. */
    val minimumLevelSigma: Float get() = max(1f, minimumSize / 128f)

    /** Padding on each side of a run, in multiples of its widest Gaussian. */
    val paddingSigmas: Float get() = max(4f, sigmaCutoff)

    /** First stored level: the narrowest Gaussian spanning at least one base texel. */
    val firstLevel: Int
        get() = (1 until ReadingBlurLevels.count).first { sigmaTexels * ReadingBlurLevels.sigma(it) >= 1f - 1e-4f }

    /** Power-of-two downsampling of [level] relative to the base mask; zero below [firstLevel]. */
    fun shift(level: Int): Int {
        require(level in 0 until ReadingBlurLevels.count)
        if (level < firstLevel) return 0
        val bySigma = floor(log2(sigmaTexels * ReadingBlurLevels.sigma(level) / minimumLevelSigma) + 1e-4f).toInt()
        return min(max(0, bySigma), (level - firstLevel + 1) / levelsPerHalving)
    }

    /** Rectangles align to the coarsest level's texel grid, so they cover whole texels in every level. */
    val alignment: Int get() = 1 shl shift(ReadingBlurLevels.count - 1)

    /** The atlas these runs and capacities (in ems) will occupy, exactly as the renderer builds it. */
    fun estimatedBytes(requests: Map<ReadingText, Float>): Long = ReadingBlurAtlas.plan(requests, this)?.bytes ?: 0L

    /**
     * Nominal storage for [shapeCount] six-em runs at a capacity of one em. The renderer checks its
     * budget against [estimatedBytes] for the actual runs.
     */
    fun estimatedBytes(shapeCount: Int): Long {
        require(shapeCount >= 0)
        if (shapeCount == 0) return 0L
        return ReadingBlurAtlas.plan(List(shapeCount) { ReadingBlurAtlas.Run(Vector4f(0f, -25f, 600f, 100f), 100f, 1f) }, this).bytes
    }
}

/**
 * Shelf-packed placement of every blurred run in one atlas of one or two array layers ("pages").
 * Coordinates are base-level texels; level `l` divides each of them by `2^shift(l)` exactly, so a
 * run has the same normalized rectangle in every level.
 */
internal class ReadingBlurAtlas(
    val config: ReadingTextBlurConfig,
    val entries: List<Entry>,
    val width: Int,
    val height: Int,
    val pages: Int,
) {
    /** A run to place: unpadded font-space bounds, em size in font units, capacity in ems. */
    data class Run(val bounds: Vector4f, val em: Float, val capacity: Float)

    /** Padded font-space [bounds] map exactly onto the texel rectangle ([x], [y], [w], [h]) of [page]. */
    data class Entry(
        val page: Int,
        val x: Int,
        val y: Int,
        val w: Int,
        val h: Int,
        val bounds: Vector4f,
        /** Widest Gaussian in font units. */
        val sigma: Float,
        /** Capacity in ems, after the half-em minimum. */
        val capacity: Float,
    ) {
        fun overlaps(o: Entry) = page == o.page && x < o.x + o.w && o.x < x + w && y < o.y + o.h && o.y < y + h
    }

    fun levelWidth(level: Int) = width shr config.shift(level)

    fun levelHeight(level: Int) = height shr config.shift(level)

    /** Normalized rectangle of [entry]: the same in every level. */
    fun uv(entry: Entry) =
        Vector4f(
            entry.x / width.toFloat(),
            entry.y / height.toFloat(),
            (entry.x + entry.w) / width.toFloat(),
            (entry.y + entry.h) / height.toFloat(),
        )

    /** Texture sizes in creation order: the base mask, then each stored level's horizontal and vertical pass. */
    val targetSizes: List<Pair<Int, Int>>
        get() = buildList {
            add(width to height)
            var previousHeight = height
            for (level in config.firstLevel until ReadingBlurLevels.count) {
                add(levelWidth(level) to previousHeight)
                add(levelWidth(level) to levelHeight(level))
                previousHeight = levelHeight(level)
            }
        }

    /** R16F, every page of every target. */
    val bytes: Long get() = targetSizes.sumOf { (w, h) -> w.toLong() * h } * pages * 2L

    companion object {
        const val maximumPageSize = 8192

        /** Null when nothing blurs. */
        fun plan(requests: Map<ReadingText, Float>, config: ReadingTextBlurConfig): ReadingBlurAtlas? =
            if (requests.isEmpty()) null else plan(requests.map { (shape, capacity) -> run(shape, capacity) }, config)

        fun run(shape: ReadingText, capacity: Float): Run {
            val w = shape.slug.words
            val bounds = Vector4f(Float.fromBits(w[8]), Float.fromBits(w[9]), Float.fromBits(w[10]), Float.fromBits(w[11]))
            return Run(bounds, shape.layout?.typeface?.size?.toFloat() ?: 100f, capacity)
        }

        private class Size(val index: Int, val w: Int, val h: Int, val bounds: Vector4f, val sigma: Float, val capacity: Float)

        fun plan(runs: List<Run>, config: ReadingTextBlurConfig): ReadingBlurAtlas {
            require(runs.isNotEmpty())
            val align = config.alignment
            fun up(v: Double) = ceil(v / align - 1e-6).toInt().coerceAtLeast(1) * align
            val sizes = runs.mapIndexed { i, run ->
                // As before the atlas, capacities below half an em share the half-em reservation.
                val capacity = max(.5f, run.capacity)
                val sigma = capacity * run.em
                val b = run.bounds
                require(sigma.isFinite() && sigma > 0f) { "Text blur reservation is too large" }
                require(listOf(b.x, b.y, b.z, b.w).all { it.isFinite() } && b.z >= b.x && b.w >= b.y) { "Text run has no bounds" }
                val perUnit = config.sigmaTexels.toDouble() / sigma
                val pad = config.paddingSigmas.toDouble() * sigma
                val w = up((b.z - b.x + 2 * pad) * perUnit)
                val h = up((b.w - b.y + 2 * pad) * perUnit)
                require(w <= maximumPageSize && h <= maximumPageSize) {
                    "A text run of ${b.z - b.x} font units is too long to blur at capacity $capacity"
                }
                // Centre the run and widen its padded bounds to cover exactly w × h texels.
                val cx = (b.x + b.z) * .5
                val cy = (b.y + b.w) * .5
                val hw = w * .5 / perUnit
                val hh = h * .5 / perUnit
                Size(i, w, h, Vector4f((cx - hw).toFloat(), (cy - hh).toFloat(), (cx + hw).toFloat(), (cy + hh).toFloat()), sigma, capacity)
            }
            // Tallest first; shelves fill a page left to right and top to bottom, then the next page.
            val order = sizes.sortedWith(compareByDescending<Size> { it.h }.thenByDescending { it.w })
            val area = sizes.sumOf { it.w.toLong() * it.h }
            val widest = sizes.maxOf { it.w }
            val tallest = sizes.maxOf { it.h }

            fun attempt(side: Int, pages: Int): List<Entry>? {
                val placed = arrayOfNulls<Entry>(sizes.size)
                var page = 0
                var x = 0
                var y = 0
                var shelf = 0
                for (s in order) {
                    if (x + s.w > side) {
                        y += shelf
                        x = 0
                        shelf = 0
                    }
                    if (y + s.h > side) {
                        if (++page >= pages) return null
                        x = 0
                        y = 0
                        shelf = 0
                    }
                    placed[s.index] = Entry(page, x, y, s.w, s.h, s.bounds, s.sigma, s.capacity)
                    x += s.w
                    shelf = max(shelf, s.h)
                }
                return placed.map { it!! }
            }

            var best: ReadingBlurAtlas? = null
            for (pages in 1..2) {
                var side = up(maxOf(widest.toDouble(), tallest.toDouble(), sqrt(area.toDouble() / pages)))
                while (side <= maximumPageSize) {
                    val placed = attempt(side, pages)
                    if (placed != null) {
                        // Trim to the used extent; the trimmed size stays a multiple of the alignment.
                        val candidate = ReadingBlurAtlas(config, placed, placed.maxOf { it.x + it.w }, placed.maxOf { it.y + it.h }, pages)
                        // Two pages of half the area cost the same bytes in smaller textures; prefer them.
                        if (best == null || candidate.bytes < best.bytes * (if (pages > best.pages) 1.03 else 1.0)) best = candidate
                        break
                    }
                    if (side == maximumPageSize) break
                    side = min(maximumPageSize, up(side * 1.0625))
                }
            }
            return requireNotNull(best) {
                "Blurred text needs more than two $maximumPageSize×$maximumPageSize atlas pages; reduce blur capacities or texelsPerSigma"
            }
        }
    }
}

/**
 * Variance-matched interpolation between Gaussian masks. The narrowest interval uses analytic Slug.
 */
internal object ReadingBlurLevels {
    const val count = 16

    data class Mix(val low: Int, val high: Int, val fraction: Float, val cached: Float)

    fun sigma(level: Int): Float {
        require(level in 0 until count)
        return if (level == 0) 0f else 2f.pow((level - (count - 1)) * .5f)
    }

    /** [first] is the narrowest stored level; below its width the cache fades into analytic Slug. */
    fun mix(radius: Float, capacity: Float, first: Int = 1): Mix {
        require(radius.isFinite() && radius >= 0f && capacity.isFinite() && capacity > 0f)
        require(first in 1 until count)
        require(radius <= capacity * 1.00001f) {
            "Text blur $radius exceeds prepared capacity $capacity; rebuild Drawing"
        }
        val r = (radius / capacity).coerceIn(0f, 1f)
        if (r == 0f) return Mix(first, first, 0f, 0f)
        if (r < sigma(first)) return Mix(first, first, 0f, (r / sigma(first)).pow(2))
        val low = (count - 1 + 2 * log2(r)).toInt().coerceIn(first, count - 1)
        val high = (low + 1).coerceAtMost(count - 1)
        val a = sigma(low).pow(2)
        val b = sigma(high).pow(2)
        return Mix(low, high, if (b > a) ((r * r - a) / (b - a)).coerceIn(0f, 1f) else 0f, 1f)
    }

    /** Incremental Gaussian from the stored level [from] (0 for the base mask) to [level]. */
    fun increment(level: Int, from: Int = level - 1) = sqrt(max(0f, sigma(level).pow(2) - sigma(from).pow(2)))
}
