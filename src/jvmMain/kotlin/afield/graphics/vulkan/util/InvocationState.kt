/**
 * Per-invocation state that persists from frame to frame on the GPU: what StackSL's `<<name`, `>>name`,
 * `latch`, `follow`, `age` and `rising` read and write.
 *
 * [ShaderInvocationState] owns one storage buffer of registers, a `vec4` per register per invocation
 * id, and a small status buffer the host reads to warn about ids past the capacity. Allocate one with
 * `Box.stateHere(capacity = …)` in the box that builds the module, before it; a `stack.auto` slot whose
 * program names a register then brings the GLSL with it, for compute, vertex, fragment, mesh and task
 * shaders alike.
 */

package afield.graphics.vulkan.util

import afield.app.diagnostics.logging.lprintln
import afield.document.graph.Box
import afield.graphics.render.Parameters
import afield.graphics.shader.ShaderKind
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.BufferParameters
import afield.graphics.vulkan.buffers.VulkanBuffer
import afield.graphics.vulkan.buffers.buffer
import afield.graphics.vulkan.device.BarrierRecorder
import afield.graphics.vulkan.device.CommandBuffer
import org.lwjgl.system.MemoryStack
import org.lwjgl.vulkan.VK10
import org.lwjgl.vulkan.VK13
import org.lwjgl.vulkan.VkDependencyInfo
import org.lwjgl.vulkan.VkMemoryBarrier2
import java.nio.ByteOrder
import java.util.concurrent.Executors

/** The name of the buffer that holds every register of every invocation. */
const val INVOCATION_STATE_BUFFER_NAME = "FieldInvocationStateBuffer"

/** The name of the small buffer shaders report ids past the capacity into, which the host reads. */
const val INVOCATION_STATE_STATUS_BUFFER_NAME = "FieldInvocationStateStatus"

/** The built-in include a plain GLSL shader names to use the box's state block: `#include "fieldState"`. */
const val INVOCATION_STATE_INCLUDE_NAME = "fieldState"

/** The register names a GLSL shader asks for, from its `fieldStateGet(name)` and `fieldStateSet(name, v)`. */
private val glslStateNameUse = Regex("""(?<!define )\bfieldState(?:Get|Set)\(\s*([A-Za-z_][A-Za-z0-9_]*)""")

private val glslComment = Regex("""//[^\n]*|/\*[\s\S]*?\*/""")

/** The register names [glsl] uses through `fieldStateGet(name)` and `fieldStateSet(name, v)`, in order,
 * outside comments. */
fun glslStateNames(glsl: String): Set<String> =
    glslStateNameUse.findAll(glslComment.replace(glsl, " ")).map { it.groupValues[1] }.toCollection(LinkedHashSet())

/** The slot the GLSL in shader property [property] (`compute`, `fragment`, or a module's own source property)
 * holds its named registers under, beside StackSL's `stack.auto` slots. One per property, so two modules
 * of one box, each compiled from its own property, never give back each other's registers. */
fun glslStateSlot(property: String): String = "glsl.$property"

/** Default binding for the register buffer, 58, below the fieldStats buffers. */
const val INVOCATION_STATE_DEFAULT_BINDING = 58

/** Default binding for the status buffer, 57. */
const val INVOCATION_STATE_DEFAULT_STATUS_BINDING = 57

/** Both buffers a state block binds into a shader, which a module resolves through
 * [ShaderInvocationState.bufferFor]. */
val INVOCATION_STATE_BUFFER_NAMES = setOf(INVOCATION_STATE_BUFFER_NAME, INVOCATION_STATE_STATUS_BUFFER_NAME)

/** The stages a state block can be used from: every stage with a stable invocation id. */
val INVOCATION_STATE_STAGES = setOf(
    ShaderKind.COMPUTE_SHADER,
    ShaderKind.VERTEX_SHADER,
    ShaderKind.FRAGMENT_SHADER,
    ShaderKind.MESH_SHADER,
    ShaderKind.TASK_SHADER
)

/**
 * The GLSL that defines `vec2 fieldInvocationKey()` for a shader of [stage], which StackSL's random words
 * (`rand`, `Rand`, `3.r`, …) hash; null for a stage with no stable invocation. Guarded, so two slots of
 * one shader share one copy.
 *
 * A shader that defines `FIELD_INVOCATION_ID` keys by it, split into its low and high sixteen bits so
 * each half is exact as a float: the id per-invocation state and the population sample use. Otherwise a
 * fragment shader keys by its pixel, so the key survives a resize; a vertex shader by its vertex and
 * instance; compute, mesh and task shaders by the global invocation id the state block numbers from.
 */
fun invocationKeyIncludeSource(stage: ShaderKind?): String? {
    val fallback = when (stage) {
        ShaderKind.FRAGMENT_SHADER -> "return floor(gl_FragCoord.xy);"
        ShaderKind.VERTEX_SHADER -> "return vec2(float(gl_VertexIndex), float(gl_InstanceIndex));"
        ShaderKind.COMPUTE_SHADER, ShaderKind.MESH_SHADER, ShaderKind.TASK_SHADER, null -> {
            val id = ShaderInvocationState.defaultId(ShaderKind.COMPUTE_SHADER)
            "uint fieldKeyId = $id; return vec2(float(fieldKeyId & 65535u), float(fieldKeyId >> 16u));"
        }
        else -> return null
    }
    return """
        #ifndef FIELD_INVOCATION_KEY_GLSL
        #define FIELD_INVOCATION_KEY_GLSL
        vec2 fieldInvocationKey() {
        #ifdef FIELD_INVOCATION_ID
            uint fieldKeyId = uint(FIELD_INVOCATION_ID);
            return vec2(float(fieldKeyId & 65535u), float(fieldKeyId >> 16u));
        #else
            $fallback
        #endif
        }
        #endif
    """.trimIndent() + "\n"
}

/**
 * The state blocks the modules [modules] use, each once, so a render pass can bring their frame number
 * up to date before it begins. A module counts when its shaders declare the register buffer, which only
 * a slot that names a register does.
 */
internal fun invocationStatesIn(modules: Iterable<Pair<Parameters, Collection<String>>>): List<ShaderInvocationState> =
    modules.mapNotNull { (parameters, buffers) ->
        parameters.invocationState?.takeIf { INVOCATION_STATE_BUFFER_NAME in buffers }
    }.distinct()

private val invocationStateReadbackExecutor = Executors.newCachedThreadPool { runnable ->
    Thread(runnable, "invocation-state-readback").apply { isDaemon = true }
}

/**
 * A state block: registers that each invocation of a shader keeps from one frame to the next, keyed by
 * a stable invocation id.
 *
 * Each register holds two values per id, and each value carries the frame it was written in. A read
 * takes the newer of the two written before this frame; a write goes to the other one. So a program
 * sees last frame's value whatever order it reads and writes in, an id that runs twice in one frame (a
 * vertex shaded twice, a module dispatched twice) computes and writes the same thing twice, and an id
 * that skips frames resumes from its own last value.
 *
 * The frame number advances once per renderer frame, the first time the block is used in it, so a frame
 * that does not use the block does not age it. The first frame the block is used in clears it, and in that
 * frame every program reads zero and keeps nothing: the clear is recorded with whichever module asks first,
 * and the GPU may run other modules' work before it, so a write made that frame would survive in some
 * modules and not others. Skipping it starts every module, StackSL, GLSL and RectSL alike, on the same frame. Registers are handed out to `stack.auto` slots by name and
 * kept across re-runs, so editing a program leaves the state it was building where it was.
 *
 * Allocate one through `Box.stateHere` rather than constructing it.
 */
class ShaderInvocationState(
    /** The box that owns this block, named in its warnings. */
    val box: Box,
    /** How many invocation ids the block keeps state for: ids `0 until capacity`. An id past it reads
     * zero and writes nothing, and the block logs it once. For a fragment shader the default id is the
     * pixel, `x + width * y`, so a full window needs `width * height`. */
    val capacity: Int,
    /** How many registers the block holds, 1 to 64, shared among the slots that use it. Each `<<name`
     * name, and each `latch`, `follow`, `age` and `rising`, takes one. */
    val registers: Int = 4,
    /** The descriptor set both buffers are bound in. */
    val descriptorSet: Int = 0,
    /** Binding for the register buffer. */
    val binding: Int = INVOCATION_STATE_DEFAULT_BINDING,
    /** Binding for the status buffer. */
    val statusBinding: Int = INVOCATION_STATE_DEFAULT_STATUS_BINDING
) {
    init {
        require(capacity >= 1) { "capacity must be at least 1" }
        require(registers in 1..64) { "registers must be in 1..64" }
        require(bufferBytes(capacity, registers) <= MAX_BYTES) {
            "stateHere(capacity = $capacity, registers = $registers) needs ${sizeText(bufferBytes(capacity, registers))}, " +
                "past the ${MAX_BYTES shr 20} MiB one block may hold; lower the capacity or the registers."
        }
    }

    /** Header words: the frame number, the row width a fragment id uses, 1 in the frame that clears the block,
     * one spare, then each register's first frame. */
    private val headerWords = (4 + registers + 3) / 4 * 4

    /** Words per register: two stamps and two `vec4`s per id. */
    private val registerWords = 10L * capacity

    /** Bytes the register buffer takes. */
    val bytes: Long = bufferBytes(capacity, registers)

    private var rendererRef: Renderer? = null
    private var stateParameters: BufferParameters? = null
    private var statusParameters: BufferParameters? = null
    private var initialized = false

    /** The block's frame number: advanced once per renderer frame that uses the block, from 1. */
    private var frame = 0
    private var lastRendererFrame = -1L
    /** The block frame the clear was recorded in, in which nothing reads or writes; -1 before it. */
    private var clearFrame = -1
    /** The frame from which each register's values count: a register handed to a new key starts empty. */
    private val born = IntArray(registers)

    private val registerKeys = LinkedHashMap<String, Int>()
    private val registersBySlot = HashMap<String, Set<String>>()

    @Volatile
    private var overflowWarned = false
    private var usesSinceCheck = 0

    /**
     * The register [slot] keeps [name] in, allocating one on first use, or null once all [registers] are
     * taken. The same slot and name get the same register as long as the slot keeps asking for it.
     */
    @Synchronized
    internal fun register(slot: String, name: String): Int? {
        val key = "$slot#$name"
        registerKeys[key]?.let { return it }
        val used = registerKeys.values.toSet()
        val free = (0 until registers).firstOrNull { it !in used } ?: return null
        registerKeys[key] = free
        // Whatever a previous owner left in it is older than this, so it reads as zero.
        born[free] = frame + 1
        return free
    }

    /** [slot] compiled and now uses the registers [names]: the rest of its registers go back to the pool. */
    @Synchronized
    internal fun registersCompiled(slot: String, names: Set<String>) {
        registersBySlot[slot] = names
        registerKeys.keys.removeAll { it.substringBeforeLast('#') == slot && it.substringAfterLast('#') !in names }
    }

    /** [slot]'s compile failed: give back whatever it took beyond its last good program's registers. */
    @Synchronized
    internal fun registersRolledBack(slot: String) = registersCompiled(slot, registersBySlot[slot] ?: emptySet())

    /** Which register each slot's names are kept in, keyed `slot#name`. Anonymous registers (`latch`,
     * `follow`, `age`, `rising`) are named `~word#n` for the slot's n-th such word. */
    @Synchronized
    fun registerMap(): Map<String, Int> = LinkedHashMap(registerKeys)

    /** Why no register is free, for an error a person can act on. */
    @Synchronized
    internal fun registersExhaustedMessage(slot: String): String {
        val holders = (0 until registers).joinToString(", ") { r ->
            registerKeys.entries.firstOrNull { it.value == r }?.key?.let { "$r ← ${slotText(it.substringBeforeLast('#'))} ${it.substringAfterLast('#')}" }
                ?: "$r free"
        }
        return "${slotText(slot)} needs another state register, and all $registers registers of the state block in " +
            "'${box.name}' are taken ($holders). Each `<<name` or `fieldStateGet(name)` name, and each latch, follow, age and rising, takes one. " +
            "Raise stateHere(registers = ${(registers * 2).coerceAtMost(64)}) (${sizeText(bufferBytes(capacity, (registers * 2).coerceAtMost(64)))})."
    }

    private fun slotText(slot: String) =
        if (slot.startsWith("glsl.")) "the shader in '${slot.removePrefix("glsl.")}'" else "stack.auto.$slot"

    /**
     * Hand out the registers the GLSL compiled from shader property [property] names in [glsl], through the same allocation
     * `stack.auto` slots use, and give back the ones it no longer names. Throws, with what to raise, when
     * the block has too few. Returns the register of each name.
     */
    @Synchronized
    fun glslRegisters(property: String, glsl: String): Map<String, Int> {
        val slot = glslStateSlot(property)
        val names = glslStateNames(glsl)
        val out = LinkedHashMap<String, Int>()
        for (name in names) {
            val r = register(slot, name)
            if (r == null) {
                val message = registersExhaustedMessage(slot)
                registersRolledBack(slot)
                throw IllegalStateException(message)
            }
            out[name] = r
        }
        registersCompiled(slot, names)
        return out
    }

    /**
     * What `#include "fieldState"` brings into a GLSL shader of [stage] compiled from shader property
     * [property]: [includeSource], then a `FIELD_STATE_REG_name` for each register that property names, and `fieldStateGet(name)` /
     * `fieldStateSet(name, v)` over them. A name the shader has not been scanned for is a compile error
     * naming `FIELD_STATE_REG_name`.
     */
    @Synchronized
    fun glslIncludeSource(stage: ShaderKind?, property: String): String {
        val prefix = glslStateSlot(property) + "#"
        val names = registerKeys.entries.filter { it.key.startsWith(prefix) }
        return buildString {
            appendLine(includeSource(stage))
            appendLine("#ifndef FIELD_STATE_NAMES")
            appendLine("#define FIELD_STATE_NAMES")
            for ((key, r) in names) appendLine("#define FIELD_STATE_REG_${key.removePrefix(prefix)} ${r}u")
            appendLine("#define fieldStateGet(name) fieldStateRead(FIELD_STATE_REG_##name)")
            appendLine("#define fieldStateSet(name, v) fieldStateWrite(FIELD_STATE_REG_##name, v)")
            appendLine("#endif")
        }
    }

    /** The block's buffer called [name], one of [INVOCATION_STATE_BUFFER_NAMES]; null for any other name. */
    fun bufferFor(name: String, renderer: Renderer): BufferParameters? = when (name) {
        INVOCATION_STATE_BUFFER_NAME -> { ensureRenderer(renderer); stateParameters }
        INVOCATION_STATE_STATUS_BUFFER_NAME -> { ensureRenderer(renderer); statusParameters }
        else -> null
    }

    private fun ensureRenderer(renderer: Renderer) {
        if (rendererRef === renderer && stateParameters != null) return
        rendererRef = renderer
        synchronized(this) {
            initialized = false
            clearFrame = -1
        }
        // The block belongs to its box, not to the simulation whose construction first asks for it.
        AutoDisposer.uncollected { allocate(renderer) }
        lprintln(
            "graphics",
            "stateHere in '${box.name}': ${sizeText(bytes)} for $capacity invocations × $registers registers."
        )
    }

    private fun allocate(renderer: Renderer) {
        stateParameters = buffer(from = null, name = INVOCATION_STATE_BUFFER_NAME) {
            size = bytes
            storage()
            dest()
        }.also { it.toBuffer(renderer) }
        statusParameters = buffer(from = null, name = INVOCATION_STATE_STATUS_BUFFER_NAME) {
            size = 16L
            storage()
            dest()
            streamReads()
        }.also { it.toBuffer(renderer) }
    }

    private fun stateBuffer(): VulkanBuffer = stateParameters!!.toBuffer(rendererRef!!).getAt(0, write = false)
    private fun statusBuffer(): VulkanBuffer = statusParameters!!.toBuffer(rendererRef!!).getAt(0, write = false)

    /**
     * Before a dispatch or render pass whose shaders use this block, outside any pass: the frame number
     * advanced if this is the block's first use this renderer frame, and the header written. [rowWidth] is
     * the width of the target a fragment shader draws into, which its default id needs; 0 elsewhere.
     *
     * Every use writes the header, not only the first, so whichever command buffer the GPU runs first
     * has it; the writes agree.
     */
    internal fun beforeUse(command: CommandBuffer, renderer: Renderer, rowWidth: Int = 0) {
        ensureRenderer(renderer)
        val state = stateBuffer()
        var clearNow = false
        val header = synchronized(this) {
            if (renderer.frameCounter != lastRendererFrame) {
                lastRendererFrame = renderer.frameCounter
                frame++
            }
            if (!initialized) {
                initialized = true
                clearNow = true
                clearFrame = frame
            }
            IntArray(headerWords).also {
                it[0] = frame
                it[1] = rowWidth
                it[2] = if (frame == clearFrame) 1 else 0
                born.copyInto(it, 4)
            }
        }
        MemoryStack.stackPush().use { stack ->
            fun barrier(srcStage: Long, srcAccess: Long, dstStage: Long, dstAccess: Long, label: String) {
                val barrier = VkMemoryBarrier2.calloc(1, stack)
                barrier[0]
                    .sType(VK13.VK_STRUCTURE_TYPE_MEMORY_BARRIER_2)
                    .srcStageMask(srcStage)
                    .srcAccessMask(srcAccess)
                    .dstStageMask(dstStage)
                    .dstAccessMask(dstAccess)
                val dependency = VkDependencyInfo.calloc(stack)
                    .sType(VK13.VK_STRUCTURE_TYPE_DEPENDENCY_INFO)
                    .pMemoryBarriers(barrier)
                BarrierRecorder.pipelineBarrier2(command.vkCommandBuffer, dependency, label)
            }
            // Whatever earlier shaders wrote and read finishes before the header changes under them.
            barrier(
                VK13.VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
                VK13.VK_ACCESS_2_SHADER_WRITE_BIT or VK13.VK_ACCESS_2_TRANSFER_WRITE_BIT,
                VK13.VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
                VK13.VK_ACCESS_2_SHADER_READ_BIT or VK13.VK_ACCESS_2_SHADER_WRITE_BIT or VK13.VK_ACCESS_2_TRANSFER_WRITE_BIT,
                "InvocationState.beforeHeader"
            )
            if (clearNow) {
                state.zero(command)
                statusBuffer().zero(command)
            }
            VK10.vkCmdUpdateBuffer(command.vkCommandBuffer, state.buffer, 0L, stack.ints(*header))
            barrier(
                VK13.VK_PIPELINE_STAGE_2_TRANSFER_BIT,
                VK13.VK_ACCESS_2_TRANSFER_WRITE_BIT,
                VK13.VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT,
                VK13.VK_ACCESS_2_SHADER_READ_BIT or VK13.VK_ACCESS_2_SHADER_WRITE_BIT,
                "InvocationState.afterHeader"
            )
        }
    }

    /**
     * After that dispatch or pass: every so often, until it has warned once, read the status buffer back
     * behind the frame's fence to see whether an id ran past the capacity.
     */
    internal fun afterUse(renderer: Renderer, graphics: Boolean) {
        if (overflowWarned) return
        if (usesSinceCheck++ % 60 != 0) return
        fun check() {
            if (overflowWarned) return
            runCatching {
                var count = 0
                var largest = 0
                statusBuffer().mapAndRead_bytes {
                    val data = duplicate().order(ByteOrder.nativeOrder())
                    count = data.getInt(0)
                    largest = data.getInt(4)
                }
                if (count != 0 && !overflowWarned) {
                    overflowWarned = true
                    val needed = largest.toUInt().toLong() + 1
                    lprintln(
                        "warning,graphics",
                        "stateHere in '${box.name}': invocation id ${largest.toUInt()} is past the capacity of $capacity, so ids " +
                            "from $capacity up read 0 and keep nothing. Raise stateHere(capacity = $needed) " +
                            "(${sizeText(bufferBytes(needed.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(), registers))}), " +
                            "or define FIELD_INVOCATION_ID to number the invocations from 0."
                    )
                }
            }
        }
        if (graphics) {
            if (renderer.isRecordingGraphicsFrame)
                renderer.whenCurrentGraphicsFrameComplete { invocationStateReadbackExecutor.submit { check() } }
        } else {
            renderer.afterCurrentComputeFrameSubmitted { fence ->
                invocationStateReadbackExecutor.submit {
                    fence.fenceWait()
                    check()
                }
            }
        }
    }

    /**
     * The GLSL for a shader of [stage] that uses this block: `fieldStateRead(r)` and
     * `fieldStateWrite(r, v)`, and the invocation id they key by. A shader that defines
     * `FIELD_INVOCATION_ID` before it keys by that instead. Guarded, so two slots in one shader share
     * one copy.
     */
    fun includeSource(stage: ShaderKind?): String {
        val data = headerWords
        return """
        #ifndef FIELD_STATE_GLSL
        #define FIELD_STATE_GLSL
        const uint FIELD_STATE_CAPACITY = ${capacity}u;
        const uint FIELD_STATE_REGISTERS = ${registers}u;
        const uint FIELD_STATE_DATA = ${data}u;

        layout(set = $descriptorSet, binding = $binding, std430) buffer $INVOCATION_STATE_BUFFER_NAME {
            uint words[];
        } fieldState;

        layout(set = $descriptorSet, binding = $statusBinding, std430) buffer $INVOCATION_STATE_STATUS_BUFFER_NAME {
            uint overflowCount;
            uint largestId;
            uint spare0;
            uint spare1;
        } fieldStateStatus;

        uint fieldStateId() {
        #ifdef FIELD_INVOCATION_ID
            return uint(FIELD_INVOCATION_ID);
        #else
            return ${defaultId(stage)};
        #endif
        }

        uint fieldStateBase(uint r) {
            return FIELD_STATE_DATA + r * 10u * FIELD_STATE_CAPACITY;
        }

        // Which of register r's two values for id was written most recently before this frame: 0 or 1, or 2
        // for neither (never written, or written before the register was handed to this program).
        uint fieldStateLatest(uint r, uint id) {
            uint base = fieldStateBase(r);
            uint frame = fieldState.words[0];
            uint born = fieldState.words[4u + r];
            uint s0 = fieldState.words[base + id];
            uint s1 = fieldState.words[base + FIELD_STATE_CAPACITY + id];
            bool v0 = s0 >= born && s0 < frame;
            bool v1 = s1 >= born && s1 < frame;
            if (v0 && (!v1 || s0 > s1)) return 0u;
            return v1 ? 1u : 2u;
        }

        // Register r as this invocation left it the last frame it ran; zero at first, and in the frame that
        // clears the block.
        vec4 fieldStateRead(uint r) {
            uint id = fieldStateId();
            if (id >= FIELD_STATE_CAPACITY || r >= FIELD_STATE_REGISTERS || fieldState.words[2] != 0u) return vec4(0.0);
            uint side = fieldStateLatest(r, id);
            if (side == 2u) return vec4(0.0);
            uint at = fieldStateBase(r) + 2u * FIELD_STATE_CAPACITY + (side * FIELD_STATE_CAPACITY + id) * 4u;
            return uintBitsToFloat(uvec4(fieldState.words[at], fieldState.words[at + 1u], fieldState.words[at + 2u], fieldState.words[at + 3u]));
        }

        // Register r as the next frame will read it. Written to the value fieldStateRead did not read, so
        // another invocation with this id in this frame still reads last frame's.
        void fieldStateWrite(uint r, vec4 v) {
            // Nothing is kept in the frame that clears the block: the clear may run after this.
            if (r >= FIELD_STATE_REGISTERS || fieldState.words[2] != 0u) return;
            uint id = fieldStateId();
            if (id >= FIELD_STATE_CAPACITY) {
                atomicAdd(fieldStateStatus.overflowCount, 1u);
                atomicMax(fieldStateStatus.largestId, id);
                return;
            }
            uint side = fieldStateLatest(r, id) == 0u ? 1u : 0u;
            uint base = fieldStateBase(r);
            uint at = base + 2u * FIELD_STATE_CAPACITY + (side * FIELD_STATE_CAPACITY + id) * 4u;
            uvec4 bits = floatBitsToUint(v);
            fieldState.words[at] = bits.x;
            fieldState.words[at + 1u] = bits.y;
            fieldState.words[at + 2u] = bits.z;
            fieldState.words[at + 3u] = bits.w;
            fieldState.words[base + side * FIELD_STATE_CAPACITY + id] = fieldState.words[0];
        }
        #endif
        """.trimIndent()
    }

    companion object {
        /** The most one block may allocate, 2 GiB, which also keeps every word index inside a `uint`. */
        const val MAX_BYTES = 1L shl 31

        /** What a block of [capacity] ids and [registers] registers allocates: two stamps and two `vec4`s
         * per id per register, 40 bytes, and a small header. */
        fun bufferBytes(capacity: Int, registers: Int): Long =
            (4L + registers + 3) / 4 * 16 + 40L * capacity * registers

        /** [bytes] as a person reads it: `160 MiB`, `40 KiB`. */
        internal fun sizeText(bytes: Long): String = when {
            bytes >= 1L shl 20 -> "${(bytes + (1L shl 19)) shr 20} MiB"
            bytes >= 1L shl 10 -> "${(bytes + 512) shr 10} KiB"
            else -> "$bytes bytes"
        }

        /** An invocation's id when the shader does not define `FIELD_INVOCATION_ID`: numbered from 0, so
         * the capacity is the size of the dispatch, the draw or the target. */
        internal fun defaultId(stage: ShaderKind?): String = when (stage) {
            ShaderKind.VERTEX_SHADER -> "(uint(gl_VertexIndex) + 65536u * uint(gl_InstanceIndex))"
            ShaderKind.FRAGMENT_SHADER -> "(uint(gl_FragCoord.x) + fieldState.words[1] * uint(gl_FragCoord.y))"
            else -> "(gl_GlobalInvocationID.x + gl_NumWorkGroups.x * gl_WorkGroupSize.x * " +
                "(gl_GlobalInvocationID.y + gl_NumWorkGroups.y * gl_WorkGroupSize.y * gl_GlobalInvocationID.z))"
        }
    }
}
