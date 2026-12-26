/**
 * Computes streaming statistics of shader values on the GPU and reads the results back to box code.
 *
 * [ShaderFieldStats] owns a partial buffer and a result buffer (default bindings
 * [FIELD_STATS_DEFAULT_PARTIAL_BINDING] and [FIELD_STATS_DEFAULT_RESULT_BINDING]) for a shader
 * that includes `fieldStats`. Each channel reduces to a [FieldScalarStatsSnapshot], whose
 * [FieldScalarStatsSnapshot.quantile] and [FieldScalarStatsSnapshot.cdf] read a fixed-size
 * centroid sketch; [ShaderFieldStats.scalar] and [ShaderFieldStats.state] give per-channel and
 * per-slot handles with `read()` and `latest()`.
 */

package afield.graphics.vulkan.util

import afield.document.graph.Box
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.BufferParameters
import afield.graphics.vulkan.buffers.VulkanBuffer
import afield.graphics.vulkan.buffers.buffer
import afield.graphics.vulkan.device.BarrierRecorder
import afield.graphics.vulkan.device.CommandBuffer
import afield.graphics.render.ComputeMesh
import afield.graphics.render.ComputeModule
import afield.graphics.render.ComputeModulePointer
import afield.graphics.render.Parameters
import afield.graphics.render.computeMemoryBarrier
import afield.graphics.render.graphicsMemoryBarrier
import afield.graphics.render.pointer
import afield.graphics.shader.ShaderKind
import afield.app.diagnostics.logging.lprintln
import afield.math.linalg.Rectanglef
import afield.math.linalg.Vector4f
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10
import org.lwjgl.vulkan.VK13
import org.lwjgl.vulkan.VkDependencyInfo
import org.lwjgl.vulkan.VkMemoryBarrier2
import java.nio.ByteOrder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.math.min

/**
 * The name a shader includes to get the statistics GLSL: `#include "fieldStats"`.
 *
 * The include expands differently depending on how the box was bound. A box that called
 * `fieldStatsHere` gets the recording functions as well as the reading ones; a box bound as a
 * consumer with `useFieldStats` gets only the readers. An include with no binding at all is a
 * compile error saying which of the two to call.
 */
const val FIELD_STATS_INCLUDE_NAME = "fieldStats"

/** The name of the scratch buffer the recording shader appends subgroup partials to, used to match
 * the shader's declaration to the buffer the host allocates. */
const val FIELD_STATS_PARTIAL_BUFFER_NAME = "FieldStatsPartialBuffer"

/** The name of the buffer the reduce pass writes finished statistics into, and the only one the host
 * reads back. */
const val FIELD_STATS_RESULT_BUFFER_NAME = "FieldStatsResultBuffer"

/** Default binding for the partial buffer, 61, up beside the probe's 63, where a shader's own
 * bindings are unlikely to reach. Override it on the constructor if they do. */
const val FIELD_STATS_DEFAULT_PARTIAL_BINDING = 61

/** Default binding for the result buffer, 62, next door to
 * [FIELD_STATS_DEFAULT_PARTIAL_BINDING]. */
const val FIELD_STATS_DEFAULT_RESULT_BINDING = 62

/** The name of the buffer a vertex, fragment, mesh or task shader appends the values it records to.
 * Those stages record one value per invocation with an atomic, which needs no subgroup operations, and
 * a compute pass after the render pass feeds the values through the ordinary recording. */
const val FIELD_STATS_GRAPHICS_BUFFER_NAME = "FieldStatsGraphicsBuffer"

/** Default binding for the graphics values buffer, 60, below [FIELD_STATS_DEFAULT_PARTIAL_BINDING]. */
const val FIELD_STATS_DEFAULT_GRAPHICS_BINDING = 60

/** The name of the buffer the quantile sketch is drawn from: the values of the invocations whose stable
 * id hashes under a threshold, about 8 a centroid, the same invocations frame after frame. */
const val FIELD_STATS_SAMPLE_BUFFER_NAME = "FieldStatsSampleBuffer"

/** Default binding for the sample buffer, 59. */
const val FIELD_STATS_DEFAULT_SAMPLE_BINDING = 59

/** Every buffer a statistics block may bind into a shader, which a module resolves through
 * [ShaderFieldStats.bufferFor]. */
val FIELD_STATS_BUFFER_NAMES = setOf(
    FIELD_STATS_PARTIAL_BUFFER_NAME,
    FIELD_STATS_RESULT_BUFFER_NAME,
    FIELD_STATS_GRAPHICS_BUFFER_NAME,
    FIELD_STATS_SAMPLE_BUFFER_NAME
)

/** The graphics stages that can record into a block: they append to [FIELD_STATS_GRAPHICS_BUFFER_NAME]
 * rather than reduce over subgroups, and a block they record into is reset before the render pass and
 * reduced after it. */
val FIELD_STATS_GRAPHICS_STAGES = setOf(
    ShaderKind.VERTEX_SHADER,
    ShaderKind.FRAGMENT_SHADER,
    ShaderKind.MESH_SHADER,
    ShaderKind.TASK_SHADER
)

/**
 * The blocks the graphics modules [modules] record into, each once, so a render pass can reset them
 * before it begins and reduce them after it ends. A module counts when it is drawn and its shaders
 * declare the graphics values buffer, which only a recording vertex, fragment, mesh or task shader does.
 */
internal fun graphicsFieldStatsProducers(modules: Iterable<Pair<Parameters, Collection<String>>>): List<ShaderFieldStats> =
    modules.mapNotNull { (parameters, buffers) ->
        parameters.fieldStats?.takeIf { it.producer && FIELD_STATS_GRAPHICS_BUFFER_NAME in buffers }?.stats
    }.distinct()

private val fieldStatsReadbackExecutor = Executors.newCachedThreadPool { runnable ->
    Thread(runnable, "field-stats-readback").apply { isDaemon = true }
}

/**
 * What a box remembers about the statistics block its shaders include: which block, and whether this
 * box is the one recording into it.
 *
 * One box records and any number may read, so the binding rather than the block decides which GLSL
 * `#include "fieldStats"` expands to here.
 */
data class ShaderFieldStatsBinding(
    /** The statistics block itself, which stays owned by the box that allocated it however many
     * consumers bind to it. */
    val stats: ShaderFieldStats,
    /** True for the box that records samples, which gets the recording functions and the subgroup
     * extensions they need; false for a box that only reads the reduced result. */
    val producer: Boolean
)

/**
 * One channel's statistics for one frame, as the reduce pass left them and the host read them back.
 *
 * Every number here describes the values recorded during a single frame; the block is reset at the
 * start of the next one, so this is a per-frame summary rather than a running total. Counts are
 * exact. The moments are accumulated in 32-bit floats on the GPU and widened to `Double` on the way
 * out, so they carry single precision whatever their type says.
 */
data class FieldScalarStatsSnapshot(
    /** Counts completed reduce passes since the block was created, and so identifies the frame this
     * came from. Two reads with the same generation are the same frame's numbers. */
    val generation: Long,
    /** How many shader invocations recorded into this channel, finite or not. */
    val calls: Long,
    /** How many of those values were finite. This is the denominator for [mean] and [variance], and
     * the total weight the quantile sketch is read against. */
    val finiteCount: Long,
    /** How many were NaN or infinite. Non-zero here is the signal to look for: it says the shader is
     * producing values that no average will show. */
    val invalidCount: Long,
    /** How many finite values were not exactly zero: the cheap test for whether a channel is
     * carrying anything at all. */
    val nonZeroCount: Long,
    /** The smallest finite value recorded, exactly, not read off the sketch. Positive infinity when
     * nothing finite was recorded. */
    val min: Double,
    /** The largest finite value recorded, exactly. Negative infinity when nothing finite was
     * recorded. */
    val max: Double,
    /** The mean of the finite values, [sum] over [finiteCount], and zero when there were none. */
    val mean: Double,
    /** The population variance, computed on the GPU as the mean of squares less the square of the
     * mean and clamped at zero. That form loses precision when the values are large and their spread
     * is small, which is where the clamp earns its place. */
    val variance: Double,
    /** The sum of the finite values. */
    val sum: Double,
    /** The sum of their squares. */
    val sumSquares: Double,
    /** The square root of [variance]. */
    val standardDeviation: Double,
    /** How many subgroup partials the recording pass had to throw away because the partial buffer was
     * full. Non-zero means every number here was computed from a subset, and the fix is a larger
     * `maxPartials`. */
    val droppedPartials: Long,
    /** The quantile sketch: value-and-weight pairs in ascending value order, weights summing to
     * [finiteCount], empty entries dropped. Read it through [quantile] and [cdf] rather than
     * directly. The centroids are evenly spaced order statistics of a sample of about `8 × sketchSize`
     * recorded values, taken from the invocations whose ids hash under a threshold, so the same
     * invocations are sampled every frame. The quantiles carry that sample's error, about ±1 percentile
     * point at the quartiles with 256 centroids, and it moves only as the sampled values move. */
    val centroids: List<Pair<Double, Double>>
) {
    /**
     * The value at quantile [q], read off the centroid sketch, with `q` clamped to 0..1.
     *
     * Walks the centroids accumulating weight and returns the value of the first one that reaches
     * `q` of [finiteCount], so the answer is always one of the recorded centroid values rather than
     * an interpolation between two. Returns NaN when nothing finite was recorded. The sketch is a
     * sample, so the far tails are where it is thinnest — use [min] and [max] for the true ends.
     */
    fun quantile(q: Double): Double {
        if (finiteCount == 0L || centroids.isEmpty()) return Double.NaN
        val target = q.coerceIn(0.0, 1.0) * finiteCount.toDouble()
        var cumulative = 0.0
        var answer = centroids.first().first
        for ((value, weight) in centroids) {
            answer = value
            cumulative += weight
            if (cumulative >= target) break
        }
        return answer
    }

    /**
     * The fraction of recorded values at or below [value], read off the centroid sketch and clamped
     * to 0..1.
     *
     * Sums the weight of every leading centroid whose value is at most [value] — leading, because the
     * walk stops at the first centroid above it. Returns NaN when nothing finite was recorded. The
     * inverse of [quantile] to the sketch's resolution, which is one centroid per lane.
     */
    fun cdf(value: Double): Double {
        if (finiteCount == 0L) return Double.NaN
        val weight = centroids.takeWhile { it.first <= value }.sumOf { it.second }
        return (weight / finiteCount.toDouble()).coerceIn(0.0, 1.0)
    }
}

/**
 * One smoothing slot's current reading: a statistic of a channel, carried across frames with
 * exponential smoothing instead of being recomputed from scratch.
 *
 * A per-frame mean jumps around enough to be useless for driving anything. A slot takes one statistic
 * — the mean, or a quantile — and smooths it on the GPU as part of the reduce pass, so a shader can
 * read a stable number with `fieldStatsSmoothedMean` or `fieldStatsSmoothedQuantile` and box code can
 * read the same number here. Slots are configured by the shader that uses them, not from Kotlin.
 */
data class FieldStatsStateSnapshot(
    /** Which statistic is being smoothed: 0 for an unused slot, 1 for the mean, 2 for the quantile at
     * [parameter]. */
    val mode: Int,
    /** Which channel's statistic this slot follows. */
    val channel: Int,
    /** The quantile this slot tracks when [mode] is 2, between 0 and 1. Unread for the mean. */
    val parameter: Double,
    /** How many frames it takes the smoothed value to cover half the distance to a new reading. The
     * per-frame blend is `1 - 2^(-1/halfLife)`, so larger is slower; the shader side floors it just
     * above zero. */
    val halfLife: Double,
    /** The smoothed value as of this frame. Zero on a slot that has not run yet. */
    val value: Double,
    /** Whether the slot has a real reading. A slot starts uninitialised and takes its first frame's
     * statistic whole rather than blending up from zero, and a slot whose mode, channel, quantile or
     * half-life changes restarts the same way, so a reconfigured slot does not drift from its old
     * value to its new one. */
    val initialized: Boolean
)

/**
 * A handle on one channel of a statistics block, so box code can hold onto a channel rather than
 * passing its index around.
 *
 * Obtained from [ShaderFieldStats.scalar]. It stores the index and nothing else, so two handles on
 * the same channel are interchangeable.
 */
class ShaderFieldStatsScalar internal constructor(
    private val stats: ShaderFieldStats,
    /** Which channel this handle refers to. */
    val index: Int
) {
    /** Reads the result buffer as it stands, without waiting for the GPU. See [ShaderFieldStats.read]
     * for what that means for the numbers. */
    fun read(): FieldScalarStatsSnapshot = stats.read(index)

    /** The most recent fence-synchronised read-back for this channel, or `null` if none has completed
     * yet. This is the one to call each frame. */
    fun latest(): FieldScalarStatsSnapshot? = stats.latest(index)
}

/**
 * A handle on one smoothing slot of a statistics block, obtained from [ShaderFieldStats.state].
 *
 * The slot's configuration comes from the shader; this side only reads it.
 */
class ShaderFieldStatsState internal constructor(
    private val stats: ShaderFieldStats,
    /** Which slot this handle refers to. */
    val index: Int
) {
    /** Reads the result buffer as it stands, without waiting for the GPU. */
    fun read(): FieldStatsStateSnapshot = stats.readState(index)

    /** The most recent fence-synchronised read-back for this slot, or `null` if none has completed
     * yet. */
    fun latest(): FieldStatsStateSnapshot? = stats.latestState(index)
}

/**
 * A statistics block: the two GPU buffers, the two compute passes that reset and reduce them, and the
 * read-back that brings each frame's numbers to box code.
 *
 * Allocate one through `Box.fieldStatsHere` rather than constructing it; that registers the binding
 * the `fieldStats` include reads. Per frame it resets the partial buffer before the recording shader
 * runs, reduces the partials afterwards, and — unless [cpuSnapshotsEnabled] is off — queues a
 * read-back behind the frame's fence whose result shows up in [latest].
 *
 * All of the sizing is fixed at construction, and the buffers are sized from it: a wider block costs
 * memory whether or not the shader fills it, and the partial buffer is the large one.
 */
class ShaderFieldStats(
    /** The box that owns this block. Its name and id are what a failed read-back is reported
     * against. */
    val box: Box,
    /** How many independent statistics this block tracks, 1 to 64. A channel is a slot the shader
     * chooses when it records, not a component of a vector: four channels is how you watch four
     * unrelated quantities. */
    val channels: Int = 1,
    /** How many centroids the quantile sketch keeps per channel: a power of two from 16 to 256, and
     * also the reduce pass's workgroup size. Smaller is a coarser [FieldScalarStatsSnapshot.quantile]
     * and nothing else: the counts and moments are reduced over every partial whatever this is. */
    val sketchSize: Int = 256,
    /** How many subgroup partials one channel may record in a frame before the rest are counted as
     * [FieldScalarStatsSnapshot.droppedPartials]. This is the term that dominates the partial
     * buffer's size, at 48 bytes per partial per channel, and the block is double-buffered, so that
     * figure is allocated twice over. */
    val maxPartials: Int = 65_536,
    /** How many smoothing slots the block carries, 1 to 64. Slots cost almost nothing and are
     * configured from the shader, so the default leaves room for a few without asking. */
    val stateSlots: Int = 8,
    /** The descriptor set both buffers are bound in. */
    val descriptorSet: Int = 0,
    /** Binding for the partial buffer. Change it only if the shader's own bindings reach this far
     * up. */
    val partialBinding: Int = FIELD_STATS_DEFAULT_PARTIAL_BINDING,
    /** Binding for the result buffer. */
    val resultBinding: Int = FIELD_STATS_DEFAULT_RESULT_BINDING,
    /** How many values one channel may take from vertex, fragment, mesh and task shaders in a frame,
     * past which the rest are dropped and the log says so. The buffer that holds them, 4 bytes a value
     * per channel, is allocated only once a graphics shader records. */
    val maxGraphicsValues: Int = 1 shl 20,
    /** Binding for the graphics values buffer. */
    val graphicsBinding: Int = FIELD_STATS_DEFAULT_GRAPHICS_BINDING,
    /** Binding for the sample buffer the quantile sketch is drawn from. */
    val sampleBinding: Int = FIELD_STATS_DEFAULT_SAMPLE_BINDING
) {
    init {
        require(channels in 1..64) { "channels must be in 1..64" }
        require(sketchSize in 16..256 && sketchSize.countOneBits() == 1) {
            "sketchSize must be a power of two in 16..256"
        }
        require(maxPartials >= sketchSize) { "maxPartials must be >= sketchSize" }
        require(stateSlots in 1..64) { "stateSlots must be in 1..64" }
        require(maxGraphicsValues >= 1) { "maxGraphicsValues must be at least 1" }
    }

    private val partialHeaderBytes = 32L + channels.toLong() * 16L
    private val partialRecordBytes = 48L
    private val resultHeaderBytes = 16L
    private val resultRecordBytes = 48L
    private val stateRecordBytes = 48L
    private val centroidBytes = 8L

    private val partialBufferBytes =
        partialHeaderBytes + 2L * channels * maxPartials * partialRecordBytes
    private val resultBufferBytes =
        resultHeaderBytes +
            2L * channels * resultRecordBytes +
            stateSlots * stateRecordBytes +
            2L * channels * sketchSize * centroidBytes

    /** About how many values a channel samples a frame for its sketch, and how many it can hold. */
    private val sampleTarget = 8 * sketchSize
    private val sampleCapacity = 16 * sketchSize
    private val sampleBufferBytes = channels.toLong() * 4L + channels.toLong() * sampleCapacity * 4L

    private val graphicsHeaderBytes = channels.toLong() * 4L
    private val graphicsBufferBytes = graphicsHeaderBytes + channels.toLong() * maxGraphicsValues * 4L

    private var rendererRef: Renderer? = null
    private var partialParameters: BufferParameters? = null
    private var resultParameters: BufferParameters? = null
    private var graphicsParameters: BufferParameters? = null
    private var sampleParameters: BufferParameters? = null
    private var gatherModule: ComputeModulePointer? = null
    private var resetModule: ComputeModulePointer? = null
    private var resetMesh: ComputeMesh? = null
    private var reduceMesh: ComputeMesh? = null
    private var reduceModule: ComputeModulePointer? = null
    private var initialized = false
    private val latestSnapshots = AtomicReferenceArray<FieldScalarStatsSnapshot?>(channels)
    private val latestStates = AtomicReferenceArray<FieldStatsStateSnapshot?>(stateSlots)

    /**
     * Whether each frame queues a read-back of the result buffer to the CPU. On by default.
     *
     * Turn it off for a block only the shader reads — `fieldStatsQuantile` and the smoothing slots
     * all work on the GPU without this — and [latest] then stays at whatever it last held. [read]
     * still works, since it goes to the buffer directly.
     */
    @Volatile
    var cpuSnapshotsEnabled: Boolean = true

    private val populationChannels = LinkedHashMap<String, Int>()
    private val populationCounts = HashMap<String, Int>()

    /**
     * The channel StackSL population words in [slot] record into for its [ordinal]-th population,
     * allocating one on first use, or null once every channel is taken or [reserved].
     *
     * Channels are handed out from the top down, skipping [reserved] — the channels the shader's own
     * `fieldStatsRecord(…)` calls name — so the shader keeps those to itself. The same slot and ordinal
     * get the same channel for as long as the slot keeps asking, so editing a program and running it
     * again keeps reading the history it was building.
     */
    @Synchronized
    internal fun populationChannel(slot: String, ordinal: Int, reserved: Set<Int> = emptySet()): Int? {
        val key = "$slot#$ordinal"
        populationChannels[key]?.takeIf { it !in reserved }?.let { return it }
        populationChannels.remove(key)
        val used = populationChannels.values.toSet()
        val free = (channels - 1 downTo 0).firstOrNull { it !in used && it !in reserved } ?: return null
        populationChannels[key] = free
        return free
    }

    /**
     * [slot] compiled and now measures [count] populations: its channels from ordinal [count] up go back
     * to the pool. A slot left blank, or edited to stop asking, gives its channels back this way.
     */
    @Synchronized
    internal fun populationsCompiled(slot: String, count: Int) {
        populationCounts[slot] = count
        populationChannels.keys.removeAll { it.substringBeforeLast('#') == slot && it.substringAfterLast('#').toInt() >= count }
    }

    /** [slot]'s compile failed: give back whatever it took beyond what its last good program held. */
    @Synchronized
    internal fun populationsRolledBack(slot: String) = populationsCompiled(slot, populationCounts[slot] ?: 0)

    /** Which channel each StackSL population records into, keyed `slot#n` for the slot's n-th
     * population: what to pass to [latest] to read one back on the CPU. */
    @Synchronized
    fun populationChannels(): Map<String, Int> = LinkedHashMap(populationChannels)

    /**
     * Why no channel is free, for an error a person can act on: who holds each channel of the block,
     * and the two ways out.
     */
    @Synchronized
    internal fun populationsExhaustedMessage(slot: String, reserved: Set<Int>): String {
        val holders = (channels - 1 downTo 0).joinToString(", ") { channel ->
            val holder = populationChannels.entries.firstOrNull { it.value == channel }?.key
            when {
                holder != null -> "$channel ← stack.auto.${holder.substringBeforeLast('#')}"
                channel in reserved -> "$channel ← the shader's own fieldStatsRecord"
                else -> "$channel free"
            }
        }
        return "stack.auto.$slot needs another fieldStats channel, and all $channels channels of the fieldStats block in " +
            "'${box.name}' are taken ($holders). Each distinct value a slot measures takes one channel. " +
            "Stop measuring something in one of those slots, or raise fieldStatsHere(channels = ${(channels * 2).coerceAtMost(64)})."
    }

    /**
     * How many recording passes one statistics window spans, 1 to 1024. At 1 (the default) every pass
     * records every invocation and the reduce publishes each frame. At `N`, each pass records only one
     * slice in `N` — the invocations whose `FIELD_STATS_STROBE_ID` (by default the workgroup index) is
     * the pass number modulo `N` — and the reduce publishes once the window has seen every slice. The
     * published numbers then cover the whole population, gathered over `N` frames: recording costs
     * about `1/N` as much and the statistics are `N` frames older, and smoothed over them.
     *
     * Changes take effect at the next window boundary, without recompiling anything. Define
     * `FIELD_STATS_STROBE_ID` before the include to slice by your own index, such as a particle id.
     */
    @Volatile
    var strobeFrames: Int = 1
        set(value) {
            require(value in 1..1024) { "strobeFrames must be in 1..1024, got $value" }
            field = value
        }

    /**
     * How smoothly the quantile sketch follows the population, as a half-life counted in publications
     * (frames, or windows of [strobeFrames]); 0, the default, publishes each sketch as it is.
     *
     * The sketch is read from a sample, so a publication's p90 is a percentile point or so out, and
     * moves as the sampled values move. With a half-life the reduce pass blends each new sorted sketch
     * into the last — an average of quantile curves, which is itself a quantile curve — so `rank` and
     * `p75` hold still at the cost of following a change in the population that many publications
     * late. The exact statistics (mean, deviation, min, max, counts) are never smoothed.
     */
    @Volatile
    var sketchHalfLife: Double = 0.0
        set(value) {
            require(value >= 0.0 && value.isFinite()) { "sketchHalfLife must be 0 or more publications, got $value" }
            field = value
        }

    /**
     * A deadband for the quantile sketch, in standard errors of a quantile read from the sample; 0, the
     * default, has none.
     *
     * Each publication measures how far the new curve is from the published one: each centroid's move
     * in standard errors of a quantile read from the sample, root-mean-squared over the curve, so about
     * 1 when only sampling noise moved it. Within [sketchDeadband] the published curve stands, exactly; past three times it the new curve replaces it at once; in between it
     * blends in at [sketchHalfLife], or replaces it when there is no half-life. So a stationary
     * population's percentiles hold perfectly still and a real change goes through decisively, rather
     * than everything arriving late. The whole curve moves by one amount, which keeps it sorted.
     */
    @Volatile
    var sketchDeadband: Double = 0.0
        set(value) {
            require(value >= 0.0 && value.isFinite()) { "sketchDeadband must be 0 or more standard errors, got $value" }
            field = value
        }

    private var windowFrames = 1
    private var windowPhase = 0
    private var droppedWarned = false

    internal fun partialBufferParameters(renderer: Renderer): BufferParameters {
        ensureRenderer(renderer)
        return partialParameters!!
    }

    internal fun resultBufferParameters(renderer: Renderer): BufferParameters {
        ensureRenderer(renderer)
        return resultParameters!!
    }

    internal fun sampleBufferParameters(renderer: Renderer): BufferParameters {
        ensureRenderer(renderer)
        return sampleParameters!!
    }

    /** The block's buffer called [name], one of [FIELD_STATS_BUFFER_NAMES], for a module resolving its
     * shader's storage buffers; null for any other name. */
    fun bufferFor(name: String, renderer: Renderer): BufferParameters? = when (name) {
        FIELD_STATS_PARTIAL_BUFFER_NAME -> partialBufferParameters(renderer)
        FIELD_STATS_RESULT_BUFFER_NAME -> resultBufferParameters(renderer)
        FIELD_STATS_GRAPHICS_BUFFER_NAME -> graphicsBufferParameters(renderer)
        FIELD_STATS_SAMPLE_BUFFER_NAME -> sampleBufferParameters(renderer)
        else -> null
    }

    /** The buffer vertex, fragment, mesh and task shaders append their values to, made the first time
     * one of them asks for it. */
    internal fun graphicsBufferParameters(renderer: Renderer): BufferParameters {
        ensureRenderer(renderer)
        graphicsParameters?.let { return it }
        hasGraphicsProducer = true
        return AutoDisposer.uncollected {
            buffer(from = null, name = FIELD_STATS_GRAPHICS_BUFFER_NAME) {
                size = graphicsBufferBytes
                storage()
                dest()
            }.also {
                it.toBuffer(renderer)
                graphicsParameters = it
                gatherModule = buildGatherModule(renderer)
            }
        }
    }

    @Volatile
    private var hasGraphicsProducer = false

    /**
     * Before a render pass whose vertex, fragment, mesh or task shaders record into this block: the
     * reset pass, and the graphics values emptied. Recorded outside the pass, because a dispatch and a
     * buffer fill cannot go inside one.
     */
    internal fun beforeGraphicsProducer(command: CommandBuffer, renderer: Renderer) {
        beforeProducer(command, renderer)
        val values = graphicsBufferParameters(renderer).toBuffer(renderer).getAt(0, write = false)
        VK10.vkCmdFillBuffer(command.vkCommandBuffer, values.buffer, 0L, graphicsHeaderBytes, 0)
        MemoryStack.stackPush().use { stack ->
            val barrier = VkMemoryBarrier2.calloc(1, stack)
            barrier[0]
                .sType(VK13.VK_STRUCTURE_TYPE_MEMORY_BARRIER_2)
                .srcStageMask(VK13.VK_PIPELINE_STAGE_2_TRANSFER_BIT or VK13.VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT)
                .srcAccessMask(VK13.VK_ACCESS_2_TRANSFER_WRITE_BIT or VK13.VK_ACCESS_2_SHADER_WRITE_BIT)
                .dstStageMask(VK13.VK_PIPELINE_STAGE_2_ALL_GRAPHICS_BIT)
                .dstAccessMask(VK13.VK_ACCESS_2_SHADER_READ_BIT or VK13.VK_ACCESS_2_SHADER_WRITE_BIT)
            val dependency = VkDependencyInfo.calloc(stack)
                .sType(VK13.VK_STRUCTURE_TYPE_DEPENDENCY_INFO)
                .pMemoryBarriers(barrier)
            BarrierRecorder.pipelineBarrier2(command.vkCommandBuffer, dependency, "FieldStats.beforeGraphicsProducer")
        }
    }

    /**
     * After that render pass: the gather pass reads back what the graphics shaders appended and records
     * it a subgroup at a time, as a compute shader would have, then the usual reduce. The CPU read-back
     * waits on the graphics frame's fence rather than the compute frame's.
     */
    internal fun afterGraphicsProducer(command: CommandBuffer, renderer: Renderer) {
        MemoryStack.stackPush().use { stack ->
            val barrier = VkMemoryBarrier2.calloc(1, stack)
            barrier[0]
                .sType(VK13.VK_STRUCTURE_TYPE_MEMORY_BARRIER_2)
                .srcStageMask(VK13.VK_PIPELINE_STAGE_2_ALL_GRAPHICS_BIT)
                .srcAccessMask(VK13.VK_ACCESS_2_SHADER_WRITE_BIT)
                .dstStageMask(VK13.VK_PIPELINE_STAGE_2_COMPUTE_SHADER_BIT)
                .dstAccessMask(VK13.VK_ACCESS_2_SHADER_READ_BIT or VK13.VK_ACCESS_2_SHADER_WRITE_BIT)
            val dependency = VkDependencyInfo.calloc(stack)
                .sType(VK13.VK_STRUCTURE_TYPE_DEPENDENCY_INFO)
                .pMemoryBarriers(barrier)
            BarrierRecorder.pipelineBarrier2(command.vkCommandBuffer, dependency, "FieldStats.afterGraphicsProducer")
        }
        gatherModule!!.current.render(command, Rectanglef())
        afterProducer(command, renderer, graphics = true)
        // The next pass's shaders read what the reduce wrote, this frame or the next.
        graphicsMemoryBarrier(command, resultBuffer())
    }

    internal fun beforeProducer(command: CommandBuffer, renderer: Renderer) {
        ensureRenderer(renderer)
        val partial = partialBuffer()
        val result = resultBuffer()
        if (!initialized) {
            partial.zero(command)
            result.zero(command)
            sampleBuffer().zero(command)
            initialized = true
            windowPhase = 0
        }
        if (windowPhase == 0) windowFrames = strobeFrames
        resetMesh?.push?.set(
            "control",
            Vector4f(windowPhase.toFloat(), windowFrames.toFloat(), if (windowPhase == 0) 1f else 0f, 0f)
        )
        resetModule!!.current.render(command, Rectanglef())
        computeMemoryBarrier(command, partial)
        computeMemoryBarrier(command, result)
        computeMemoryBarrier(command, sampleBuffer())
    }

    internal fun afterProducer(command: CommandBuffer, renderer: Renderer, graphics: Boolean = false) {
        ensureRenderer(renderer)
        computeMemoryBarrier(command, partialBuffer())
        computeMemoryBarrier(command, resultBuffer())
        computeMemoryBarrier(command, sampleBuffer())
        val publishing = windowPhase == windowFrames - 1
        windowPhase = if (publishing) 0 else windowPhase + 1
        if (!publishing) return
        val halfLife = sketchHalfLife
        val alpha = if (halfLife <= 0.0) 1f else (1.0 - Math.pow(2.0, -1.0 / halfLife)).toFloat()
        reduceMesh?.push?.set("control", Vector4f(alpha, sketchDeadband.toFloat(), 0f, 0f))
        reduceModule!!.current.render(command, Rectanglef())
        computeMemoryBarrier(command, resultBuffer())
        if (!cpuSnapshotsEnabled) return
        fun readBack() {
            runCatching {
                val readback = readAll()
                warnIfDropped(readback.snapshots)
                readback.snapshots.forEachIndexed(latestSnapshots::set)
                readback.states.forEachIndexed(latestStates::set)
            }.onFailure {
                lprintln(
                    "error,graphics",
                    "field stats readback failed for '${box.name}' (${box.id}): ${it.message}"
                )
            }
        }
        if (graphics) {
            // A headset eye records into its own command buffer, outside the renderer's graphics frame,
            // and has no completion to wait on here; its statistics stay on the GPU for the shaders.
            if (renderer.isRecordingGraphicsFrame)
                renderer.whenCurrentGraphicsFrameComplete { fieldStatsReadbackExecutor.submit { readBack() } }
        } else {
            renderer.afterCurrentComputeFrameSubmitted { fence ->
                fieldStatsReadbackExecutor.submit {
                    fence.fenceWait()
                    readBack()
                }
            }
        }
    }

    private fun warnIfDropped(snapshots: List<FieldScalarStatsSnapshot>) {
        if (droppedWarned) return
        val dropping = snapshots.withIndex().filter { it.value.droppedPartials > 0 }
        if (dropping.isEmpty()) return
        droppedWarned = true
        val worst = dropping.maxOf { it.value.droppedPartials + maxPartials }
        if (hasGraphicsProducer) {
            lprintln(
                "warning,graphics",
                "fieldStats in '${box.name}': channel(s) ${dropping.joinToString { it.index.toString() }} recorded more " +
                    "than the block holds in a frame, so their statistics come from a subset (counts too low; quantiles " +
                    "still sampled fairly). A vertex, fragment, mesh or task shader may append maxGraphicsValues = " +
                    "$maxGraphicsValues values a channel; raise fieldStatsHere(maxGraphicsValues = …), or maxPartials " +
                    "if a compute shader records into the same channel."
            )
            return
        }
        lprintln(
            "warning,graphics",
            "fieldStats in '${box.name}': channel(s) ${dropping.joinToString { it.index.toString() }} recorded more " +
                "subgroup partials than maxPartials = $maxPartials holds, so their statistics come from a subset " +
                "(counts too low; quantiles still sampled fairly). Raise fieldStatsHere(maxPartials = …) to at least " +
                "$worst. Strobing does not help here: a window still records every invocation once."
        )
    }

    /** A handle on channel [index], for code that would rather hold a channel than an index. Throws
     * for an index outside `0 until channels`. */
    fun scalar(index: Int): ShaderFieldStatsScalar {
        require(index in 0 until channels) { "index must be in 0 until $channels" }
        return ShaderFieldStatsScalar(this, index)
    }

    /**
     * The most recent fence-synchronised read-back for [channel], or `null` if none has completed
     * yet.
     *
     * This is the per-frame call. The read-back runs on a background thread once the frame's fence
     * has signalled, so what comes back is a frame or two old but internally consistent — every
     * number in it is from the same reduce pass. Returns `null` while the first frames are still in
     * flight, and whenever [cpuSnapshotsEnabled] has been off since the block was made.
     */
    fun latest(channel: Int = 0): FieldScalarStatsSnapshot? {
        require(channel in 0 until channels) { "channel must be in 0 until $channels" }
        return latestSnapshots.get(channel)
    }

    /**
     * Reads [channel] out of the result buffer immediately, without waiting for the GPU.
     *
     * There is no fence wait here, so this can land mid-reduce and see a frame's numbers half
     * written. It also reads all channels and slots to answer for one. Use it from a test or a
     * one-shot inspection where the frame boundary is known; use [latest] in a running box.
     */
    fun read(channel: Int = 0): FieldScalarStatsSnapshot {
        require(channel in 0 until channels) { "channel must be in 0 until $channels" }
        return readAll().snapshots[channel]
    }

    /** A handle on smoothing slot [index]. Throws for an index outside `0 until stateSlots`. */
    fun state(index: Int): ShaderFieldStatsState {
        require(index in 0 until stateSlots) { "index must be in 0 until $stateSlots" }
        return ShaderFieldStatsState(this, index)
    }

    /** The most recent fence-synchronised read-back for slot [index], or `null` if none has completed
     * yet. The per-frame call for a smoothing slot. */
    fun latestState(index: Int): FieldStatsStateSnapshot? {
        require(index in 0 until stateSlots) { "index must be in 0 until $stateSlots" }
        return latestStates.get(index)
    }

    /** Reads slot [index] out of the result buffer immediately, with the same no-fence caveat as
     * [read]. */
    fun readState(index: Int): FieldStatsStateSnapshot {
        require(index in 0 until stateSlots) { "index must be in 0 until $stateSlots" }
        return readAll().states[index]
    }

    private data class Readback(
        val snapshots: List<FieldScalarStatsSnapshot>,
        val states: List<FieldStatsStateSnapshot>
    )

    private fun readAll(): Readback {
        val header = IntArray(4)
        val snapshots = MutableList<FieldScalarStatsSnapshot?>(channels) { null }
        val states = MutableList<FieldStatsStateSnapshot?>(stateSlots) { null }

        resultBuffer().mapAndRead_bytes {
            val data = duplicate().order(ByteOrder.nativeOrder())
            repeat(4) { header[it] = data.getInt(it * 4) }
            val slot = header[0].coerceIn(0, 1)
            repeat(channels) { channel ->
                val counts = IntArray(4)
                val moments = FloatArray(4)
                val extras = FloatArray(4)
                val centroids = mutableListOf<Pair<Double, Double>>()
                val recordIndex = slot * channels + channel
                val recordOffset = resultHeaderBytes.toInt() + recordIndex * resultRecordBytes.toInt()
                repeat(4) { counts[it] = data.getInt(recordOffset + it * 4) }
                repeat(4) { moments[it] = data.getFloat(recordOffset + 16 + it * 4) }
                repeat(4) { extras[it] = data.getFloat(recordOffset + 32 + it * 4) }

                val centroidBase = resultHeaderBytes.toInt() +
                    channels * 2 * resultRecordBytes.toInt() +
                    stateSlots * stateRecordBytes.toInt() +
                    (slot * channels + channel) * sketchSize * centroidBytes.toInt()
                repeat(sketchSize) { index ->
                    val offset = centroidBase + index * centroidBytes.toInt()
                    val value = data.getFloat(offset).toDouble()
                    val weight = data.getFloat(offset + 4).toDouble()
                    if (weight > 0.0) centroids += value to weight
                }

                snapshots[channel] = FieldScalarStatsSnapshot(
                    generation = header[1].toUInt().toLong(),
                    calls = counts[0].toUInt().toLong(),
                    finiteCount = counts[1].toUInt().toLong(),
                    invalidCount = counts[2].toUInt().toLong(),
                    nonZeroCount = counts[3].toUInt().toLong(),
                    min = moments[0].toDouble(),
                    max = moments[1].toDouble(),
                    mean = moments[2].toDouble(),
                    variance = moments[3].toDouble(),
                    sum = extras[0].toDouble(),
                    sumSquares = extras[1].toDouble(),
                    standardDeviation = extras[2].toDouble(),
                    droppedPartials = extras[3].toLong(),
                    centroids = centroids
                )
            }

            val stateBase = resultHeaderBytes.toInt() + channels * 2 * resultRecordBytes.toInt()
            repeat(stateSlots) { index ->
                val offset = stateBase + index * stateRecordBytes.toInt()
                states[index] = FieldStatsStateSnapshot(
                    mode = data.getInt(offset),
                    channel = data.getInt(offset + 4),
                    parameter = data.getFloat(offset + 8).toDouble(),
                    halfLife = data.getFloat(offset + 12).toDouble(),
                    value = data.getFloat(offset + 16).toDouble(),
                    initialized = data.getInt(offset + 20) != 0
                )
            }
        }

        return Readback(
            snapshots = snapshots.map { requireNotNull(it) },
            states = states.map { requireNotNull(it) }
        )
    }

    private fun partialBuffer(): VulkanBuffer =
        partialParameters!!.toBuffer(rendererRef!!).getAt(0, write = false)

    private fun sampleBuffer(): VulkanBuffer = sampleParameters!!.toBuffer(rendererRef!!).getAt(0, write = false)

    private fun resultBuffer(): VulkanBuffer =
        resultParameters!!.toBuffer(rendererRef!!).getAt(0, write = false)

    private fun ensureRenderer(renderer: Renderer) {
        if (rendererRef === renderer && partialParameters != null) return
        rendererRef = renderer
        initialized = false
        graphicsParameters = null
        gatherModule = null
        // The block belongs to its box, not to the simulation whose construction first asks for it.
        AutoDisposer.uncollected { allocate(renderer) }
    }

    private fun allocate(renderer: Renderer) {
        partialParameters = buffer(from = null, name = FIELD_STATS_PARTIAL_BUFFER_NAME) {
            size = partialBufferBytes
            storage()
            dest()
        }.also { it.toBuffer(renderer) }

        resultParameters = buffer(from = null, name = FIELD_STATS_RESULT_BUFFER_NAME) {
            size = resultBufferBytes
            storage()
            dest()
            // CPU reads the reduced result back each frame; ask for HOST_CACHED memory
            // (streamReads) so the readback is not served from write-combined memory.
            streamReads()
        }.also { it.toBuffer(renderer) }

        sampleParameters = buffer(from = null, name = FIELD_STATS_SAMPLE_BUFFER_NAME) {
            size = sampleBufferBytes
            storage()
            dest()
        }.also { it.toBuffer(renderer) }

        resetModule = buildResetModule(renderer)
        reduceModule = buildReduceModule(renderer)
    }

    private fun resolver(renderer: Renderer): (BufferParameters) -> BufferParameters? = { requested ->
        bufferFor(requested.name, renderer)
    }

    /** The reset pass's GLSL, exposed so a test can compile it without a renderer. */
    internal fun resetShaderSource(): String = """
            #version 450
            layout(local_size_x = 64) in;

            ${statsConstants()}
            ${partialBufferDeclaration()}
            ${resultBufferDeclaration()}
            ${sampleBufferDeclaration()}

            // x: this pass's place in the window, y: the window's length, z: 1 when the window starts.
            layout(push_constant) uniform FieldStatsControl { vec4 control; } fieldStatsControl;

            void main() {
                uint channel = gl_GlobalInvocationID.x;
                if (channel == 0u) {
                    fieldStatsPartial.strobePhase = uint(fieldStatsControl.control.x);
                    fieldStatsPartial.strobeFrames = max(uint(fieldStatsControl.control.y), 1u);
                }
                if (fieldStatsControl.control.z < 0.5) return;
                uint nextSlot = 1u - fieldStatsResult.readableSlot;
                if (channel == 0u) {
                    fieldStatsPartial.activeSlot = nextSlot;
                    fieldStatsPartial.channels = FIELD_STATS_CHANNELS;
                    fieldStatsPartial.maxPartials = FIELD_STATS_MAX_PARTIALS;
                    fieldStatsPartial.sketchSize = FIELD_STATS_SKETCH_SIZE;
                    fieldStatsResult.channels = FIELD_STATS_CHANNELS;
                    fieldStatsResult.sketchSize = FIELD_STATS_SKETCH_SIZE;
                }
                if (channel < FIELD_STATS_CHANNELS) {
                    uint index = nextSlot * FIELD_STATS_CHANNELS + channel;
                    fieldStatsPartial.partialCounts[index] = 0u;
                    fieldStatsPartial.droppedPartials[index] = 0u;
                    fieldStatsSamples.sampleCounts[channel] = 0u;
                }
            }
        """.trimIndent()

    private fun buildResetModule(renderer: Renderer): ComputeModulePointer {
        val shader = resetShaderSource()

        val module = ComputeModule(
            Parameters(
                renderer = renderer,
                compute = shader,
                name = "FieldStats Reset",
                ssboResolver = resolver(renderer)
            )
        ).pointer()
        resetMesh = ComputeMesh(renderer, module).apply { x = 1 }
        module += "reset" to resetMesh!!
        return module
    }

    /** The reduce pass's GLSL, exposed so a test can compile it without a renderer. */
    internal fun reduceShaderSource(): String = """
            #version 450
            layout(local_size_x = $sketchSize) in;

            ${statsConstants()}
            ${partialBufferDeclaration()}
            ${resultBufferDeclaration()}
            ${sampleBufferDeclaration()}

            shared float sSamples[FIELD_STATS_SAMPLE_CAPACITY];
            shared float sBefore[FIELD_STATS_SKETCH_SIZE];
            shared float sDeviation[FIELD_STATS_SKETCH_SIZE];
            shared uint sCalls[FIELD_STATS_SKETCH_SIZE];
            shared uint sFinite[FIELD_STATS_SKETCH_SIZE];
            shared uint sInvalid[FIELD_STATS_SKETCH_SIZE];
            shared uint sNonZero[FIELD_STATS_SKETCH_SIZE];
            shared float sSum[FIELD_STATS_SKETCH_SIZE];
            shared float sSumSq[FIELD_STATS_SKETCH_SIZE];
            shared float sMin[FIELD_STATS_SKETCH_SIZE];
            shared float sMax[FIELD_STATS_SKETCH_SIZE];
            shared float sCentroidValue[FIELD_STATS_SKETCH_SIZE];
            shared float sCentroidWeight[FIELD_STATS_SKETCH_SIZE];
            shared uint sFilledNow;
            shared uint sFilledBefore;

            // x: how much of this sketch to blend into the last one published, 1 for none of the last.
            // y: the deadband, in standard errors of the sketch; 0 for none.
            layout(push_constant) uniform FieldStatsReduceControl { vec4 control; } fieldStatsReduceControl;

            float fieldStatsReducedQuantile(float q) {
                float totalWeight = float(sFinite[0]);
                if (totalWeight <= 0.0) return 0.0;
                float target = clamp(q, 0.0, 1.0) * totalWeight;
                float cumulative = 0.0;
                float answer = sCentroidValue[0];
                for (uint i = 0u; i < FIELD_STATS_SKETCH_SIZE; i++) {
                    if (sCentroidWeight[i] <= 0.0) break;
                    answer = sCentroidValue[i];
                    cumulative += sCentroidWeight[i];
                    if (cumulative >= target) break;
                }
                return answer;
            }

            void main() {
                uint lane = gl_LocalInvocationID.x;
                uint channel = gl_WorkGroupID.x;
                if (channel >= FIELD_STATS_CHANNELS || lane >= FIELD_STATS_SKETCH_SIZE) return;

                uint slot = fieldStatsPartial.activeSlot;
                uint countIndex = slot * FIELD_STATS_CHANNELS + channel;
                uint partialCount = min(
                    fieldStatsPartial.partialCounts[countIndex],
                    FIELD_STATS_MAX_PARTIALS
                );

                uint calls = 0u;
                uint finiteCount = 0u;
                uint invalidCount = 0u;
                uint nonZeroCount = 0u;
                float sum = 0.0;
                float sumSq = 0.0;
                float minValue = uintBitsToFloat(0x7f800000u);
                float maxValue = uintBitsToFloat(0xff800000u);

                uint base = (slot * FIELD_STATS_CHANNELS + channel) * FIELD_STATS_MAX_PARTIALS;
                uint rangeStart = lane * partialCount / FIELD_STATS_SKETCH_SIZE;
                uint rangeEnd = (lane + 1u) * partialCount / FIELD_STATS_SKETCH_SIZE;
                for (uint i = rangeStart; i < rangeEnd; i++) {
                    FieldStatsPartial partial = fieldStatsPartial.partials[base + i];
                    calls += partial.counts.x;
                    finiteCount += partial.counts.y;
                    invalidCount += partial.counts.z;
                    nonZeroCount += partial.counts.w;
                    sum += partial.moments.x;
                    sumSq += partial.moments.y;
                    minValue = min(minValue, partial.moments.z);
                    maxValue = max(maxValue, partial.moments.w);
                }

                sCalls[lane] = calls;
                sFinite[lane] = finiteCount;
                sInvalid[lane] = invalidCount;
                sNonZero[lane] = nonZeroCount;
                sSum[lane] = sum;
                sSumSq[lane] = sumSq;
                sMin[lane] = minValue;
                sMax[lane] = maxValue;
                barrier();

                for (uint stride = FIELD_STATS_SKETCH_SIZE / 2u; stride > 0u; stride >>= 1u) {
                    if (lane < stride) {
                        sCalls[lane] += sCalls[lane + stride];
                        sFinite[lane] += sFinite[lane + stride];
                        sInvalid[lane] += sInvalid[lane + stride];
                        sNonZero[lane] += sNonZero[lane + stride];
                        sSum[lane] += sSum[lane + stride];
                        sSumSq[lane] += sSumSq[lane + stride];
                        sMin[lane] = min(sMin[lane], sMin[lane + stride]);
                        sMax[lane] = max(sMax[lane], sMax[lane + stride]);
                    }
                    barrier();
                }

                // The sketch: this channel's sampled values, sorted, read off at evenly spaced ranks. The
                // sort covers only the smallest power of two that holds them; the rest are +inf already.
                uint sampleCount = min(fieldStatsSamples.sampleCounts[channel], FIELD_STATS_SAMPLE_CAPACITY);
                for (uint i = lane; i < FIELD_STATS_SAMPLE_CAPACITY; i += FIELD_STATS_SKETCH_SIZE)
                    sSamples[i] = i < sampleCount
                        ? fieldStatsSamples.sampleValues[channel * FIELD_STATS_SAMPLE_CAPACITY + i]
                        : uintBitsToFloat(0x7f800000u);
                barrier();
                uint sortSize = 2u;
                while (sortSize < sampleCount) sortSize <<= 1u;
                for (uint size = 2u; size <= sortSize; size <<= 1u) {
                    for (uint stride = size >> 1u; stride > 0u; stride >>= 1u) {
                        for (uint i = lane; i < sortSize; i += FIELD_STATS_SKETCH_SIZE) {
                            uint other = i ^ stride;
                            if (other > i) {
                                bool ascending = (i & size) == 0u;
                                float a = sSamples[i];
                                float b = sSamples[other];
                                if (ascending ? a > b : a < b) {
                                    sSamples[i] = b;
                                    sSamples[other] = a;
                                }
                            }
                        }
                        barrier();
                    }
                }
                uint filled = min(sampleCount, FIELD_STATS_SKETCH_SIZE);
                if (lane < filled) {
                    uint index = sampleCount <= FIELD_STATS_SKETCH_SIZE
                        ? lane
                        : uint((float(lane) + 0.5) * float(sampleCount) / float(FIELD_STATS_SKETCH_SIZE));
                    sCentroidValue[lane] = sSamples[min(index, sampleCount - 1u)];
                    sCentroidWeight[lane] = float(sFinite[0]) / float(filled);
                } else {
                    sCentroidValue[lane] = uintBitsToFloat(0x7f800000u);
                    sCentroidWeight[lane] = 0.0;
                }
                barrier();

                uint resultIndex = slot * FIELD_STATS_CHANNELS + channel;
                uint centroidIndex =
                    (slot * FIELD_STATS_CHANNELS + channel) * FIELD_STATS_SKETCH_SIZE + lane;

                // Smoothing: blend this sorted sketch into the one published last time, centroid by
                // centroid, when both hold the same number of centroids (so centroid i is the same quantile).
                if (lane == 0u) { sFilledNow = 0u; sFilledBefore = 0u; }
                barrier();
                vec2 before = fieldStatsResult.centroids[
                    ((1u - slot) * FIELD_STATS_CHANNELS + channel) * FIELD_STATS_SKETCH_SIZE + lane];
                if (sCentroidWeight[lane] > 0.0) atomicAdd(sFilledNow, 1u);
                if (before.y > 0.0) atomicAdd(sFilledBefore, 1u);
                barrier();
                float alpha = fieldStatsReduceControl.control.x;
                float deadband = fieldStatsReduceControl.control.y;
                bool comparable = sFilledNow == sFilledBefore && sFilledNow > 1u;

                // The deadband: how far the new curve is from the published one, as the root mean square
                // over its centroids of each one's move in standard errors of a quantile read from this many
                // samples, so about 1 when only sampling noise moved it. Within the band the published curve
                // stands; well outside it the new one replaces it at once; in between it blends in at the
                // half-life. One gain for the whole curve keeps it sorted.
                sBefore[lane] = before.x;
                sDeviation[lane] = 0.0;
                barrier();
                if (deadband > 0.0 && comparable && sCentroidWeight[lane] > 0.0) {
                    float value = sCentroidValue[lane];
                    uint n = sFilledBefore;
                    uint lo = 0u;
                    uint hi = n;
                    while (lo < hi) {
                        uint mid = (lo + hi) / 2u;
                        if (sBefore[mid] <= value) lo = mid + 1u; else hi = mid;
                    }
                    float position = lo == 0u ? -1.0 : lo >= n ? float(n) : float(lo - 1u) + (
                        sBefore[lo] > sBefore[lo - 1u]
                            ? clamp((value - sBefore[lo - 1u]) / (sBefore[lo] - sBefore[lo - 1u]), 0.0, 1.0)
                            : 0.5
                    );
                    float r = (float(lane) + 0.5) / float(n);
                    float samples = float(max(sampleCount, 1u));
                    float standardError = sqrt(max(r * (1.0 - r), 1.0 / samples) / samples);
                    float deviation = abs(position - float(lane)) / float(n) / standardError;
                    sDeviation[lane] = deviation * deviation;
                }
                barrier();
                for (uint stride = FIELD_STATS_SKETCH_SIZE / 2u; stride > 0u; stride >>= 1u) {
                    if (lane < stride) sDeviation[lane] += sDeviation[lane + stride];
                    barrier();
                }

                float published = sCentroidValue[lane];
                if (comparable && sCentroidWeight[lane] > 0.0) {
                    float gain = alpha;
                    if (deadband > 0.0) {
                        float moved = sqrt(sDeviation[0] / float(max(sFilledNow, 1u)));
                        gain = moved <= deadband ? 0.0 : moved > 3.0 * deadband ? 1.0 : alpha;
                    }
                    if (gain < 1.0) published = mix(before.x, published, gain);
                }
                fieldStatsResult.centroids[centroidIndex] = vec2(published, sCentroidWeight[lane]);

                if (lane == 0u) {
                    float n = float(sFinite[0]);
                    float mean = n > 0.0 ? sSum[0] / n : 0.0;
                    float variance = n > 0.0 ? max(sSumSq[0] / n - mean * mean, 0.0) : 0.0;
                    FieldScalarStats result;
                    result.calls = sCalls[0];
                    result.finiteCount = sFinite[0];
                    result.invalidCount = sInvalid[0];
                    result.nonZeroCount = sNonZero[0];
                    result.minValue = sMin[0];
                    result.maxValue = sMax[0];
                    result.mean = mean;
                    result.variance = variance;
                    result.sum = sSum[0];
                    result.sumSquares = sSumSq[0];
                    result.standardDeviation = sqrt(variance);
                    result.droppedPartials = float(fieldStatsPartial.droppedPartials[countIndex]);
                    fieldStatsResult.stats[resultIndex] = result;

                    if (sFinite[0] > 0u) {
                        for (uint stateSlot = 0u; stateSlot < FIELD_STATS_STATE_SLOTS; stateSlot++) {
                            FieldStatsState state = fieldStatsResult.states[stateSlot];
                            if (state.mode == FIELD_STATS_STATE_UNUSED || state.channel != channel) {
                                continue;
                            }

                            bool configurationChanged =
                                state.appliedMode != state.mode ||
                                state.appliedChannel != state.channel ||
                                state.appliedParameter != state.parameter ||
                                state.appliedHalfLife != state.halfLife;
                            float current = state.mode == FIELD_STATS_STATE_MEAN
                                ? mean
                                : fieldStatsReducedQuantile(state.parameter);
                            float halfLife = max(state.halfLife, 0.000001);
                            float alpha = 1.0 - exp2(-1.0 / halfLife);
                            state.value = state.initialized == 0u || configurationChanged
                                ? current
                                : mix(state.value, current, alpha);
                            state.initialized = 1u;
                            state.appliedMode = state.mode;
                            state.appliedChannel = state.channel;
                            state.appliedParameter = state.parameter;
                            state.appliedHalfLife = state.halfLife;
                            fieldStatsResult.states[stateSlot] = state;
                        }
                    }

                    if (channel == 0u) {
                        fieldStatsResult.readableSlot = slot;
                        atomicAdd(fieldStatsResult.generation, 1u);
                    }
                }
            }
        """.trimIndent()

    /**
     * The gather pass's GLSL, exposed so a test can compile it without a renderer: each channel's values
     * from the graphics stages, recorded as compute recording would. Each lane folds its share of the
     * values into exact counts, Kahan-summed moments, a minimum and a maximum; a subgroup then writes
     * one partial, so a channel takes [gatherGroups] × 2 partials a frame however many values there
     * were. The stages already skipped the invocations a strobe leaves out, and already put their
     * sampled values in the sample buffer, so this pass only counts.
     */
    internal fun gatherShaderSource(): String = """
            #version 450
            layout(local_size_x = 64) in;
            ${includeSource(producer = true, stage = ShaderKind.COMPUTE_SHADER)}
            ${graphicsBufferDeclaration()}

            void main() {
                uint stride = gl_NumWorkGroups.x * gl_WorkGroupSize.x;
                uint slot = fieldStatsPartial.activeSlot;
                for (uint channel = 0u; channel < FIELD_STATS_CHANNELS; channel++) {
                    uint appended = fieldStatsGraphics.graphicsCounts[channel];
                    uint kept = min(appended, FIELD_STATS_MAX_GRAPHICS_VALUES);
                    uint countIndex = slot * FIELD_STATS_CHANNELS + channel;
                    // Values past the buffer's end were never stored; count them where dropped subgroup
                    // partials go, a partial for every 32, so the log reports them.
                    if (appended > kept && gl_GlobalInvocationID.x == 0u)
                        atomicAdd(fieldStatsPartial.droppedPartials[countIndex], (appended - kept + 31u) / 32u);
                    if (kept == 0u) continue;

                    uint calls = 0u;
                    uint finite = 0u;
                    uint nonZero = 0u;
                    float sum = 0.0;
                    float sumCarry = 0.0;
                    float sumSq = 0.0;
                    float sumSqCarry = 0.0;
                    float lowest = uintBitsToFloat(0x7f800000u);
                    float highest = uintBitsToFloat(0xff800000u);
                    for (uint i = gl_GlobalInvocationID.x; i < kept; i += stride) {
                        float value = fieldStatsGraphics.graphicsValues[channel * FIELD_STATS_MAX_GRAPHICS_VALUES + i];
                        calls++;
                        if (isnan(value) || isinf(value)) continue;
                        finite++;
                        if (value != 0.0) nonZero++;
                        float y = value - sumCarry;
                        float t = sum + y;
                        sumCarry = (t - sum) - y;
                        sum = t;
                        float ySq = value * value - sumSqCarry;
                        float tSq = sumSq + ySq;
                        sumSqCarry = (tSq - sumSq) - ySq;
                        sumSq = tSq;
                        lowest = min(lowest, value);
                        highest = max(highest, value);
                    }

                    uint subgroupCalls = subgroupAdd(calls);
                    uint subgroupFinite = subgroupAdd(finite);
                    if (subgroupCalls == 0u) continue;
                    float subgroupSum = subgroupAdd(sum);
                    float subgroupSumSq = subgroupAdd(sumSq);
                    float subgroupLowest = subgroupMin(lowest);
                    float subgroupHighest = subgroupMax(highest);
                    uint subgroupNonZero = subgroupAdd(nonZero);

                    if (subgroupElect()) {
                        uint partialIndex = atomicAdd(fieldStatsPartial.partialCounts[countIndex], 1u);
                        if (partialIndex >= FIELD_STATS_MAX_PARTIALS) {
                            atomicAdd(fieldStatsPartial.droppedPartials[countIndex], 1u);
                        } else {
                            FieldStatsPartial partial;
                            partial.counts = uvec4(subgroupCalls, subgroupFinite, subgroupCalls - subgroupFinite, subgroupNonZero);
                            partial.moments = vec4(subgroupSum, subgroupSumSq, subgroupLowest, subgroupHighest);
                            partial.sketchPoint = vec4(0.0, float(subgroupFinite), 0.0, 0.0);
                            uint base = (slot * FIELD_STATS_CHANNELS + channel) * FIELD_STATS_MAX_PARTIALS;
                            fieldStatsPartial.partials[base + partialIndex] = partial;
                        }
                    }
                }
            }
        """.trimIndent()

    /** Workgroups the gather pass runs: at most 256, and few enough that their partials, two a
     * workgroup at 32 lanes a subgroup, leave room in [maxPartials]. */
    private val gatherGroups = (maxPartials / 4).coerceIn(1, 256)

    private fun buildGatherModule(renderer: Renderer): ComputeModulePointer {
        val module = ComputeModule(
            Parameters(
                renderer = renderer,
                compute = gatherShaderSource(),
                name = "FieldStats Gather",
                ssboResolver = resolver(renderer)
            )
        ).pointer()
        val mesh = ComputeMesh(renderer, module).apply { x = gatherGroups }
        module += "gather" to mesh
        return module
    }

    private fun buildReduceModule(renderer: Renderer): ComputeModulePointer {
        val shader = reduceShaderSource()

        val module = ComputeModule(
            Parameters(
                renderer = renderer,
                compute = shader,
                name = "FieldStats Reduce",
                ssboResolver = resolver(renderer)
            )
        ).pointer()
        reduceMesh = ComputeMesh(renderer, module).apply { x = channels }
        module += "reduce" to reduceMesh!!
        return module
    }

    /** Release an explicitly owned GPU-only block after the owner has waited for its GPU work. */
    internal fun releaseGpuOnly() {
        check(!cpuSnapshotsEnabled) { "GPU-only release cannot race FieldStats CPU snapshots" }
        val renderer = rendererRef ?: return
        renderer.runOnQueueThread {
            resetModule?.current?.cleanup()
            reduceModule?.current?.cleanup()
            gatherModule?.current?.cleanup()
            partialParameters?.toBuffer(renderer)?.buffers?.forEach { it.cleanup() }
            resultParameters?.toBuffer(renderer)?.buffers?.forEach { it.cleanup() }
            graphicsParameters?.toBuffer(renderer)?.buffers?.forEach { it.cleanup() }
            sampleParameters?.toBuffer(renderer)?.buffers?.forEach { it.cleanup() }
            rendererRef = null
            partialParameters = null
            resultParameters = null
            graphicsParameters = null
            sampleParameters = null
            resetModule = null
            reduceModule = null
            gatherModule = null
            initialized = false
        }
    }

    /**
     * The `fieldStats` GLSL for a shader of [stage]. A producer in a compute shader, or one whose stage
     * is not known, reduces over subgroups; a producer in a vertex, fragment, mesh or task shader appends
     * each value to the graphics buffer instead, which needs no subgroup operations (Apple's drivers have
     * none in vertex shaders), and the gather pass records them after the render pass.
     */
    internal fun includeSource(producer: Boolean, stage: ShaderKind? = null): String {
        if (producer && stage in FIELD_STATS_GRAPHICS_STAGES) return graphicsIncludeSource(stage!!)
        val producerExtensions = if (producer) """
            #extension GL_KHR_shader_subgroup_basic : require
            #extension GL_KHR_shader_subgroup_arithmetic : require
            #extension GL_KHR_shader_subgroup_ballot : require
        """.trimIndent() else ""

        val producerSource = if (producer) """
            ${partialBufferDeclaration()}
            ${sampleRecorderSource(stage ?: ShaderKind.COMPUTE_SHADER)}

            void fieldStatsConfigureState(
                uint stateSlot,
                uint mode,
                uint channel,
                float parameter,
                float halfLife
            ) {
                if (stateSlot >= FIELD_STATS_STATE_SLOTS || channel >= FIELD_STATS_CHANNELS) return;
                if (any(notEqual(gl_GlobalInvocationID, uvec3(0u)))) return;

                fieldStatsResult.states[stateSlot].mode = mode;
                fieldStatsResult.states[stateSlot].channel = channel;
                fieldStatsResult.states[stateSlot].parameter = parameter;
                fieldStatsResult.states[stateSlot].halfLife = halfLife;
            }

            #ifndef FIELD_STATS_STROBE_ID
            #define FIELD_STATS_STROBE_ID (gl_WorkGroupID.x + gl_NumWorkGroups.x * (gl_WorkGroupID.y + gl_NumWorkGroups.y * gl_WorkGroupID.z))
            #endif

            void fieldStatsRecord(uint channel, float value) {
            if (channel >= FIELD_STATS_CHANNELS) return;
            // Strobing: this pass records one slice in strobeFrames, and the window publishes once it has
            // seen them all. By workgroup by default, so whole subgroups skip together and the skip is free.
            if (fieldStatsPartial.strobeFrames > 1u &&
                uint(FIELD_STATS_STROBE_ID) % fieldStatsPartial.strobeFrames != fieldStatsPartial.strobePhase) return;

            bool finiteValue = !isnan(value) && !isinf(value);
            if (finiteValue) fieldStatsSample(channel, value);
            uint calls = subgroupBallotBitCount(subgroupBallot(true));
            uint finiteCount = subgroupAdd(finiteValue ? 1u : 0u);
            uint invalidCount = calls - finiteCount;
            uint nonZeroCount = subgroupAdd(finiteValue && value != 0.0 ? 1u : 0u);
            float sum = subgroupAdd(finiteValue ? value : 0.0);
            float sumSq = subgroupAdd(finiteValue ? value * value : 0.0);
            float minValue = subgroupMin(finiteValue ? value : uintBitsToFloat(0x7f800000u));
            float maxValue = subgroupMax(finiteValue ? value : uintBitsToFloat(0xff800000u));

            uint slot = fieldStatsPartial.activeSlot;
            uint countIndex = slot * FIELD_STATS_CHANNELS + channel;
            uint partialIndex = 0u;
            if (subgroupElect()) partialIndex = atomicAdd(fieldStatsPartial.partialCounts[countIndex], 1u);
            partialIndex = subgroupBroadcastFirst(partialIndex);

            if (subgroupElect()) {
                if (partialIndex >= FIELD_STATS_MAX_PARTIALS) {
                    atomicAdd(fieldStatsPartial.droppedPartials[countIndex], 1u);
                    return;
                }

                FieldStatsPartial partial;
                partial.counts = uvec4(calls, finiteCount, invalidCount, nonZeroCount);
                partial.moments = vec4(sum, sumSq, minValue, maxValue);
                // The sketch is drawn from the sample buffer; a partial only carries its weight.
                partial.sketchPoint = vec4(0.0, float(finiteCount), 0.0, 0.0);
                uint base = (slot * FIELD_STATS_CHANNELS + channel) * FIELD_STATS_MAX_PARTIALS;
                fieldStatsPartial.partials[base + partialIndex] = partial;
            }
            }

            void fieldStatsRecord(int channel, float value) {
                fieldStatsRecord(uint(channel), value);
            }

            void fieldStatsRecordVec4(uint firstChannel, vec4 value) {
                fieldStatsRecord(firstChannel + 0u, value.x);
                fieldStatsRecord(firstChannel + 1u, value.y);
                fieldStatsRecord(firstChannel + 2u, value.z);
                fieldStatsRecord(firstChannel + 3u, value.w);
            }
        """.trimIndent() else ""

        // Guarded, because a StackSL slot that measures a population brings this include with it and the
        // host shader may already include it too: the first copy wins and the second is empty.
        return """
        #ifndef FIELD_STATS_GLSL
        #define FIELD_STATS_GLSL
        $producerExtensions
        ${statsConstants()}
        ${resultBufferDeclaration()}
        $producerSource

        ${readerSource(configure = producer)}
        #endif
        """.trimIndent()
    }

    /** The functions that read the reduced statistics, the same in every stage. [configure] makes the
     * smoothing readers set up their slot, which only a compute producer can do. */
    private fun readerSource(configure: Boolean): String = """
        FieldScalarStats fieldStatsRead(uint channel) {
            uint slot = fieldStatsResult.readableSlot;
            return fieldStatsResult.stats[slot * FIELD_STATS_CHANNELS + channel];
        }

        float fieldStatsQuantile(uint channel, float q) {
            uint slot = fieldStatsResult.readableSlot;
            uint base = (slot * FIELD_STATS_CHANNELS + channel) * FIELD_STATS_SKETCH_SIZE;
            float totalWeight = float(fieldStatsRead(channel).finiteCount);
            if (totalWeight <= 0.0) return 0.0;
            float target = clamp(q, 0.0, 1.0) * totalWeight;
            float cumulative = 0.0;
            float answer = fieldStatsResult.centroids[base].x;
            for (uint i = 0u; i < FIELD_STATS_SKETCH_SIZE; i++) {
                vec2 point = fieldStatsResult.centroids[base + i];
                if (point.y <= 0.0) break;
                answer = point.x;
                cumulative += point.y;
                if (cumulative >= target) break;
            }
            return answer;
        }

        float fieldStatsCdf(uint channel, float value) {
            uint slot = fieldStatsResult.readableSlot;
            uint base = (slot * FIELD_STATS_CHANNELS + channel) * FIELD_STATS_SKETCH_SIZE;
            float totalWeight = float(fieldStatsRead(channel).finiteCount);
            if (totalWeight <= 0.0) return 0.0;
            float cumulative = 0.0;
            for (uint i = 0u; i < FIELD_STATS_SKETCH_SIZE; i++) {
                vec2 point = fieldStatsResult.centroids[base + i];
                if (point.y <= 0.0 || point.x > value) break;
                cumulative += point.y;
            }
            return clamp(cumulative / totalWeight, 0.0, 1.0);
        }

        float fieldStatsState(uint stateSlot) {
            if (stateSlot >= FIELD_STATS_STATE_SLOTS) return 0.0;
            return fieldStatsResult.states[stateSlot].initialized != 0u
                ? fieldStatsResult.states[stateSlot].value
                : 0.0;
        }

        float fieldStatsSmoothedMean(
            uint stateSlot,
            uint channel,
            float halfLife
        ) {
            ${if (configure) "fieldStatsConfigureState(stateSlot, FIELD_STATS_STATE_MEAN, channel, 0.0, halfLife);" else ""}
            return fieldStatsState(stateSlot);
        }

        float fieldStatsSmoothedQuantile(
            uint stateSlot,
            uint channel,
            float q,
            float halfLife
        ) {
            ${if (configure) "fieldStatsConfigureState(stateSlot, FIELD_STATS_STATE_QUANTILE, channel, clamp(q, 0.0, 1.0), halfLife);" else ""}
            return fieldStatsState(stateSlot);
        }

        // The readers below are for asking per invocation — once per particle — so each is a binary
        // search over the sorted sketch rather than the walk fieldStatsQuantile and fieldStatsCdf make.
        // They treat the filled centroids as equal-weight, which they are: each is an evenly spaced order
        // statistic of the frame's sample.

        uint fieldStatsSketchCount(uint channel) {
            uint base = (fieldStatsResult.readableSlot * FIELD_STATS_CHANNELS + channel) * FIELD_STATS_SKETCH_SIZE;
            uint lo = 0u;
            uint hi = FIELD_STATS_SKETCH_SIZE;
            while (lo < hi) {
                uint mid = (lo + hi) / 2u;
                if (fieldStatsResult.centroids[base + mid].y > 0.0) lo = mid + 1u; else hi = mid;
            }
            return lo;
        }

        float fieldStatsQuantileFast(uint channel, float q) {
            uint n = fieldStatsSketchCount(channel);
            if (n == 0u) return 0.0;
            uint base = (fieldStatsResult.readableSlot * FIELD_STATS_CHANNELS + channel) * FIELD_STATS_SKETCH_SIZE;
            float position = clamp(q, 0.0, 1.0) * float(n - 1u);
            uint i = min(uint(position), n - 1u);
            uint j = min(i + 1u, n - 1u);
            return mix(fieldStatsResult.centroids[base + i].x, fieldStatsResult.centroids[base + j].x, position - float(i));
        }

        float fieldStatsRank(uint channel, float value) {
            uint n = fieldStatsSketchCount(channel);
            if (n == 0u) return 0.5;
            uint base = (fieldStatsResult.readableSlot * FIELD_STATS_CHANNELS + channel) * FIELD_STATS_SKETCH_SIZE;
            uint lo = 0u;
            uint hi = n;
            while (lo < hi) {
                uint mid = (lo + hi) / 2u;
                if (fieldStatsResult.centroids[base + mid].x <= value) lo = mid + 1u; else hi = mid;
            }
            if (lo == 0u) return 0.0;
            if (lo >= n) return 1.0;
            float a = fieldStatsResult.centroids[base + lo - 1u].x;
            float b = fieldStatsResult.centroids[base + lo].x;
            float f = b > a ? clamp((value - a) / (b - a), 0.0, 1.0) : 0.5;
            return (float(lo - 1u) + f) / float(n - 1u);
        }

        float fieldStatsZScore(uint channel, float value) {
            FieldScalarStats s = fieldStatsRead(channel);
            return s.standardDeviation > 0.0 ? (value - s.mean) / s.standardDeviation : 0.0;
        }

        // The rarest tail the sketch can speak for: half a centroid's share. Rarer than that it cannot
        // tell apart, so the surprises below stop growing there, at log2(2n) bits: 9 at 256 centroids.
        float fieldStatsTailFloor(uint channel) {
            return 0.5 / float(max(fieldStatsSketchCount(channel), 1u));
        }

        // Bits of surprise at a value this high: -log2 of the share of last frame's values at or above it.
        float fieldStatsSurprise(uint channel, float value) {
            return -log2(max(1.0 - fieldStatsRank(channel, value), fieldStatsTailFloor(channel)));
        }

        // The same for a value this low.
        float fieldStatsLowSurprise(uint channel, float value) {
            return -log2(max(fieldStatsRank(channel, value), fieldStatsTailFloor(channel)));
        }

        // Unusual in either direction: -log2 of the two-sided tail share, 0 at the median.
        float fieldStatsTailSurprise(uint channel, float value) {
            float r = fieldStatsRank(channel, value);
            return -log2(max(2.0 * min(r, 1.0 - r), 2.0 * fieldStatsTailFloor(channel)));
        }

        // The rank mapped through the inverse normal CDF (Abramowitz and Stegun 26.2.23, within
        // 4.5e-4): a standard normal whatever the population's shape, within the sketch's tails.
        float fieldStatsGaussRank(uint channel, float value) {
            float f = fieldStatsTailFloor(channel);
            float r = clamp(fieldStatsRank(channel, value), f, 1.0 - f);
            float q = min(r, 1.0 - r);
            float t = sqrt(-2.0 * log(q));
            float z = t - (2.515517 + 0.802853 * t + 0.010328 * t * t) /
                (1.0 + 1.432788 * t + 0.189269 * t * t + 0.001308 * t * t * t);
            return r < 0.5 ? -z : z;
        }

        // (value - median) / (interquartile range / 1.349): a z-score for a normal population, but one
        // an outlier cannot squash, because the quartiles hardly move when it arrives.
        float fieldStatsRobustZScore(uint channel, float value) {
            float iqr = fieldStatsQuantileFast(channel, 0.75) - fieldStatsQuantileFast(channel, 0.25);
            return iqr > 0.0 ? (value - fieldStatsQuantileFast(channel, 0.5)) * 1.349 / iqr : 0.0;
        }

        // p25 is -1, the median 0 and p75 1, each side scaled by its own quartile, and straight on past
        // them: a value a hundred times the usual stays a hundred times out instead of stopping at rank 1.
        float fieldStatsQScore(uint channel, float value) {
            float median = fieldStatsQuantileFast(channel, 0.5);
            float span = value >= median
                ? fieldStatsQuantileFast(channel, 0.75) - median
                : median - fieldStatsQuantileFast(channel, 0.25);
            return span > 0.0 ? (value - median) / span : 0.0;
        }
    """.trimIndent()

    /** The strobe slice an invocation of [stage] falls in by default: groups of invocations that run
     * together, so whole groups skip a frame at once. */
    private fun defaultGraphicsStrobeId(stage: ShaderKind): String = when (stage) {
        ShaderKind.VERTEX_SHADER -> "(uint(gl_VertexIndex) / 64u + 7919u * uint(gl_InstanceIndex))"
        ShaderKind.FRAGMENT_SHADER -> "(uint(gl_FragCoord.x) / 8u + 4099u * (uint(gl_FragCoord.y) / 8u))"
        else -> "(gl_WorkGroupID.x + gl_NumWorkGroups.x * (gl_WorkGroupID.y + gl_NumWorkGroups.y * gl_WorkGroupID.z))"
    }

    private fun graphicsIncludeSource(stage: ShaderKind): String {
        // A helper invocation only exists to give its neighbours derivatives; it is not a fragment drawn.
        val skipHelper = if (stage == ShaderKind.FRAGMENT_SHADER) "if (gl_HelperInvocation) return;" else ""
        return """
        #ifndef FIELD_STATS_GLSL
        #define FIELD_STATS_GLSL
        ${statsConstants()}
        ${resultBufferDeclaration()}
        ${partialBufferDeclaration()}
        ${graphicsBufferDeclaration()}
        ${sampleRecorderSource(stage)}

        #ifndef FIELD_STATS_STROBE_ID
        #define FIELD_STATS_STROBE_ID ${defaultGraphicsStrobeId(stage)}
        #endif

        void fieldStatsRecord(uint channel, float value) {
            if (channel >= FIELD_STATS_CHANNELS) return;
            $skipHelper
            if (fieldStatsPartial.strobeFrames > 1u &&
                uint(FIELD_STATS_STROBE_ID) % fieldStatsPartial.strobeFrames != fieldStatsPartial.strobePhase) return;
            if (!isnan(value) && !isinf(value)) fieldStatsSample(channel, value);
            uint index = atomicAdd(fieldStatsGraphics.graphicsCounts[channel], 1u);
            if (index < FIELD_STATS_MAX_GRAPHICS_VALUES)
                fieldStatsGraphics.graphicsValues[channel * FIELD_STATS_MAX_GRAPHICS_VALUES + index] = value;
        }

        void fieldStatsRecord(int channel, float value) {
            fieldStatsRecord(uint(channel), value);
        }

        void fieldStatsRecordVec4(uint firstChannel, vec4 value) {
            fieldStatsRecord(firstChannel + 0u, value.x);
            fieldStatsRecord(firstChannel + 1u, value.y);
            fieldStatsRecord(firstChannel + 2u, value.z);
            fieldStatsRecord(firstChannel + 3u, value.w);
        }

        ${readerSource(configure = false)}
        #endif
        """.trimIndent()
    }

    private fun statsConstants(): String = """
        const uint FIELD_STATS_CHANNELS = ${channels}u;
        const uint FIELD_STATS_SKETCH_SIZE = ${sketchSize}u;
        const uint FIELD_STATS_MAX_PARTIALS = ${maxPartials}u;
        const uint FIELD_STATS_STATE_SLOTS = ${stateSlots}u;
        const uint FIELD_STATS_SAMPLE_TARGET = ${sampleTarget}u;
        const uint FIELD_STATS_SAMPLE_CAPACITY = ${sampleCapacity}u;
        const uint FIELD_STATS_STATE_UNUSED = 0u;
        const uint FIELD_STATS_STATE_MEAN = 1u;
        const uint FIELD_STATS_STATE_QUANTILE = 2u;
    """.trimIndent()

    private fun partialBufferDeclaration(): String = """
        struct FieldStatsPartial {
            uvec4 counts;
            vec4 moments;
            vec4 sketchPoint;
        };

        layout(set = $descriptorSet, binding = $partialBinding, std430) buffer $FIELD_STATS_PARTIAL_BUFFER_NAME {
            uint activeSlot;
            uint channels;
            uint maxPartials;
            uint sketchSize;
            uint strobePhase;
            uint strobeFrames;
            uint partialCounts[${channels * 2}];
            uint droppedPartials[${channels * 2}];
            FieldStatsPartial partials[];
        } fieldStatsPartial;
    """.trimIndent()

    private fun sampleBufferDeclaration(): String = """
        layout(set = $descriptorSet, binding = $sampleBinding, std430) buffer $FIELD_STATS_SAMPLE_BUFFER_NAME {
            uint sampleCounts[$channels];
            float sampleValues[];
        } fieldStatsSamples;
    """.trimIndent()

    /**
     * The GLSL that puts an invocation's value in its channel's sample when its id is one of the sampled
     * ones. The id hashes under a threshold set from last frame's count, so about [sampleTarget] values a
     * frame are kept, and the same invocations are kept every frame: the sketch's error then moves only
     * when the values do. [stage] gives the id when the shader defines neither `FIELD_STATS_SAMPLE_ID` nor
     * `FIELD_INVOCATION_ID`, the id per-invocation state keys by too.
     */
    private fun sampleRecorderSource(stage: ShaderKind): String = """
        ${sampleBufferDeclaration()}

        #ifndef FIELD_STATS_SAMPLE_ID
        #ifdef FIELD_INVOCATION_ID
        #define FIELD_STATS_SAMPLE_ID FIELD_INVOCATION_ID
        #else
        #define FIELD_STATS_SAMPLE_ID ${defaultSampleId(stage)}
        #endif
        #endif

        uint fieldStatsSampleHash(uint v) {
            v ^= v >> 16u;
            v *= 0x7feb352du;
            v ^= v >> 15u;
            v *= 0x846ca68bu;
            v ^= v >> 16u;
            return v;
        }

        void fieldStatsSample(uint channel, float value) {
            uint seen = fieldStatsResult.stats[fieldStatsResult.readableSlot * FIELD_STATS_CHANNELS + channel].finiteCount;
            if (seen > FIELD_STATS_SAMPLE_TARGET) {
                uint h = fieldStatsSampleHash(uint(FIELD_STATS_SAMPLE_ID) * 0x9E3779B9u ^ (channel + 1u) * 0x85ebca6bu);
                if (float(h) > 4294967295.0 * (float(FIELD_STATS_SAMPLE_TARGET) / float(seen))) return;
            }
            uint index = atomicAdd(fieldStatsSamples.sampleCounts[channel], 1u);
            if (index < FIELD_STATS_SAMPLE_CAPACITY)
                fieldStatsSamples.sampleValues[channel * FIELD_STATS_SAMPLE_CAPACITY + index] = value;
        }
    """.trimIndent()

    /** An invocation's id when the shader does not say: stable from frame to frame for a fixed dispatch
     * or draw, which is what keeps the sample on the same invocations. */
    private fun defaultSampleId(stage: ShaderKind): String = when (stage) {
        ShaderKind.VERTEX_SHADER -> "(uint(gl_VertexIndex) + 1000003u * uint(gl_InstanceIndex))"
        ShaderKind.FRAGMENT_SHADER -> "(uint(gl_FragCoord.x) + 65537u * uint(gl_FragCoord.y))"
        else -> "(gl_GlobalInvocationID.x + gl_NumWorkGroups.x * gl_WorkGroupSize.x * " +
            "(gl_GlobalInvocationID.y + gl_NumWorkGroups.y * gl_WorkGroupSize.y * gl_GlobalInvocationID.z))"
    }

    private fun graphicsBufferDeclaration(): String = """
        const uint FIELD_STATS_MAX_GRAPHICS_VALUES = ${maxGraphicsValues}u;

        layout(set = $descriptorSet, binding = $graphicsBinding, std430) buffer $FIELD_STATS_GRAPHICS_BUFFER_NAME {
            uint graphicsCounts[$channels];
            float graphicsValues[];
        } fieldStatsGraphics;
    """.trimIndent()

    private fun resultBufferDeclaration(): String = """
        struct FieldScalarStats {
            uint calls;
            uint finiteCount;
            uint invalidCount;
            uint nonZeroCount;
            float minValue;
            float maxValue;
            float mean;
            float variance;
            float sum;
            float sumSquares;
            float standardDeviation;
            float droppedPartials;
        };

        struct FieldStatsState {
            uint mode;
            uint channel;
            float parameter;
            float halfLife;
            float value;
            uint initialized;
            uint appliedMode;
            uint appliedChannel;
            float appliedParameter;
            float appliedHalfLife;
            uint padding0;
            uint padding1;
        };

        layout(set = $descriptorSet, binding = $resultBinding, std430) buffer $FIELD_STATS_RESULT_BUFFER_NAME {
            uint readableSlot;
            uint generation;
            uint channels;
            uint sketchSize;
            FieldScalarStats stats[${channels * 2}];
            FieldStatsState states[$stateSlots];
            vec2 centroids[];
        } fieldStatsResult;
    """.trimIndent()
}
