package afield.graphics.shader

import afield.app.diagnostics.logging.lprintln
import afield.document.graph.Box
import afield.document.graph.documentKey
import afield.document.graph.openKeyOf
import afield.document.graph.visitParents
import afield.document.properties.Delegation
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.BufferParameters
import afield.graphics.vulkan.buffers.VulkanBuffer
import afield.graphics.vulkan.buffers.buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * How often each line of a running GLSL shader is reached.
 *
 * `shaderLineCountsHere()` in a box, before its module, compiles the box's shaders with a counter in every branch and
 * loop ([SpirvLineCounter]); [ShaderLineCounts.lines] then gives the last finished frame's count for each line, and
 * [ShaderLineCounts.highlight] lights the pixels that reached one of them. The editor's *Toggle Live Line Heat* does the
 * same for the shader property that is open, with no code ([ShaderLineHeat]). A shader nobody counts is compiled
 * exactly as before.
 *
 * The counters live in a storage buffer per swapchain image and only ever go up. When an image comes round again its
 * earlier frame has finished, so reading the difference then gives that frame's exact counts without waiting for the GPU.
 */

/** One line of a counted shader, in its most recent finished frame. */
data class ShaderLineCount(
    /** Where the line is: `boxId/property` for a box's shader, else the source or include name. */
    val source: String,
    /** The line number in that source, from 1. */
    val line: Int,
    /** How many times the line was reached in the frame; with [LineCounting.HIT_OR_MISS], 1 or 0. */
    val count: Long,
    /** The same, over every frame since counting began. */
    val total: Long,
    /** The least-run part of the line: below [count] where a `? :`, `&&` or loop header has a part that ran less. */
    val least: Long,
)

/**
 * The text a stage was compiled from, line by line, and where the author wrote each of those lines. Template slots
 * and included properties make the two differ; a line with no origin (generated code) is not reported.
 */
internal class ShaderSourceLines(
    val text: String,
    val origins: Array<SpirvLine?>,
    /** The source the stage's own text is reported under, as against what it includes. */
    val main: String,
) {
    companion object {
        /** Stands for a stage whose GLSL was generated from Slang: its lines are nobody's. */
        val slang = ShaderSourceLines("", emptyArray(), "slang")

        /** A source compiled as written. */
        fun identity(name: String, text: String): ShaderSourceLines =
            ShaderSourceLines(text, Array(text.count { it == '\n' } + 1) { SpirvLine(name, it + 1) }, name)
    }
}

/**
 * The counters of one compiled stage: what each stands for, its buffers, and what has been read from them.
 *
 * @param document the document of the box this was compiled for, whose texts its lines come from
 */
class ShaderLineProgram internal constructor(
    /** The stage, as the property it is written in: `fragment`, `compute`, … */
    val stage: String,
    /** Exact counts, or only whether each line was reached. */
    val mode: LineCounting,
    internal val spirv: CountedSpirv,
    private val origins: List<Set<SpirvLine>>,
    /** The [ShaderLineCount.source] of the stage's own text, as against what it includes. */
    val source: String,
    document: String = "",
) {
    /** The storage buffer's binding. It is kept off the introspection's own lists, so generated bindings never see it. */
    internal val block = Introspected.UBO("FieldLineCounts_$stage", spirv.dataWords * 4, spirv.set, spirv.binding, emptyList())

    /**
     * Whether hidden fragments are left out. True when the depth test runs before the shader; false for a fragment
     * shader that discards, writes depth or writes memory, which runs and is counted even where something nearer covers it.
     */
    val afterDepthTest: Boolean get() = spirv.afterDepthTest

    /** Whether [ShaderLineCounts.highlight] can tint this stage's output. */
    val canHighlight: Boolean get() = spirv.canHighlight

    private val slots = spirv.slots.size
    private val slotsByLine: Map<SpirvLine, IntArray> = HashMap<SpirvLine, MutableList<Int>>().also { map ->
        origins.forEachIndexed { slot, lines -> lines.forEach { map.getOrPut(it) { mutableListOf() } += slot } }
    }.mapValues { it.value.toIntArray() }

    /** Each box text this stage was compiled from, as it was then: its box may hold an edit that has not been run. */
    private val compiledFrom: Map<String, String> = origins.flatten().map { it.file }.distinct()
        .mapNotNull { key -> ShaderTexts.textAt(ShaderTexts.textId(document, key))?.let { key to it } }.toMap()

    /** The text at [key] as this stage was compiled from it, or null when no box holds it. */
    internal fun compiledText(key: String): String? = compiledFrom[key]

    private val frame = LongArray(slots)
    private val total = LongArray(slots)

    /** Finished frames read so far. */
    @Volatile
    var frames = 0L
        private set

    @Volatile
    private var chosen: IntArray = IntArray(0)

    private inner class Buffers(val renderer: Renderer) {
        val parameters: BufferParameters = buffer(from = null, name = block.name) {
            size = spirv.dataWords * 4L
            storage()
            // The GPU adds to it and the CPU reads it back every frame, so it wants cached host memory.
            streamReads()
            perFrame = true
        }.also { it.allocatedByModule = true }
        val group = parameters.toBuffer(renderer).also { group ->
            group.buffers.forEach { b -> b.mapAndWrite_bytes { while (hasRemaining()) put(0) } }
        }
        val seen = Array(group.buffers.size) { LongArray(slots) }
        val usedInFrame = LongArray(group.buffers.size) { -1 }
        val lit = arrayOfNulls<IntArray>(group.buffers.size)
        val released: Boolean get() = group.buffers.any { it.isReleased }
    }

    private val buffers = WeakHashMap<Renderer, Buffers>()

    @Synchronized
    private fun buffersFor(renderer: Renderer): Buffers =
        buffers[renderer]?.takeIf { !it.released } ?: Buffers(renderer).also { buffers[renderer] = it }

    internal fun bufferParameters(renderer: Renderer): BufferParameters = buffersFor(renderer).parameters

    internal fun bufferForImage(renderer: Renderer, image: Int): VulkanBuffer = buffersFor(renderer).group.getAt(image)

    /** Called before [image]'s commands are recorded, when whatever this image last ran has finished. */
    internal fun beforeUse(renderer: Renderer, image: Int) {
        val b = buffersFor(renderer)
        synchronized(this) {
            val at = image % b.usedInFrame.size
            val now = renderer.frameCounter
            // A second draw in the same frame adds to the same counters, which the GPU has not finished with.
            if (b.usedInFrame[at] == now) return
            if (b.usedInFrame[at] >= 0) read(b, at)
            b.usedInFrame[at] = now
            val want = chosen
            if (canHighlight && b.lit[at] !== want) {
                b.group.buffers[at].mapAndWrite_bytes {
                    val d = duplicate().order(ByteOrder.nativeOrder())
                    d.putInt(0, if (want.isEmpty()) 0 else 1)
                    for (s in 0 until slots) d.putInt((1 + 2 * slots + s) * 4, if (s in want) 1 else 0)
                }
                b.lit[at] = want
            }
        }
    }

    private fun read(b: Buffers, at: Int) {
        val seen = b.seen[at]
        val target = b.group.buffers[at]
        target.mapAndReadBytes((1L + 2 * slots) * 4) {
            val d = duplicate().order(ByteOrder.nativeOrder())
            for (s in 0 until slots) {
                val low = d.getInt((1 + s) * 4).toLong() and 0xffffffffL
                val high = d.getInt((1 + slots + s) * 4).toLong() and 0xffffffffL
                val value = (high shl 32) or low
                frame[s] = value - seen[s]
                total[s] += frame[s]
                seen[s] = value
            }
        }
        if (mode == LineCounting.HIT_OR_MISS) {
            target.mapAndWrite_bytes {
                val d = duplicate().order(ByteOrder.nativeOrder())
                for (s in 0 until slots) d.putInt((1 + s) * 4, 0)
            }
            seen.fill(0)
        }
        frames++
    }

    /**
     * Read every frame that has finished but whose image has not come round again. Call it when the renderer is idle
     * (`renderer.waitForSubmittedFrames()`), to have the last frames of something that has stopped.
     */
    @Synchronized
    fun drain() {
        buffers.values.forEach { b ->
            if (b.released) return@forEach
            b.usedInFrame.withIndex().filter { it.value >= 0 }.sortedBy { it.value }.forEach { (at, _) ->
                read(b, at)
                b.usedInFrame[at] = -1
            }
        }
    }

    /** [drain], but only for a shader that has not been drawn for long enough that its frames must have finished. */
    internal fun drainIfStopped() {
        val stopped = synchronized(this) {
            buffers.values.any { b ->
                val last = b.usedInFrame.max()
                last >= 0 && b.renderer.frameCounter > last + 3L * b.usedInFrame.size
            }
        }
        if (stopped) drain()
    }

    /** How many times the shader itself ran in the last finished frame: pixels, vertices or compute invocations. */
    val runs: Long @Synchronized get() = frame[spirv.entry]

    /** Every line that has code, in source order. A line that is not here has none: see [absentLines]. */
    @Synchronized
    fun lines(source: String? = null): List<ShaderLineCount> = slotsByLine
        .filter { (line, _) -> source == null || line.file == source }
        .map { (line, at) ->
            ShaderLineCount(line.file, line.line, at.maxOf { frame[it] }, at.maxOf { total[it] }, at.minOf { frame[it] })
        }.sortedWith(compareBy({ it.source }, { it.line }))

    /** Light the pixels that reach [line] of [source], or none. Refuses a line with no code. */
    internal fun choose(source: String?, line: Int?) {
        chosen = if (line == null) IntArray(0) else requireNotNull(slotsByLine[SpirvLine(source ?: this.source, line)]) {
            "Line $line of the $stage shader has no code of its own to be reached."
        }
    }

    companion object {
        private val definition = Regex("""(?m)^[ \t]*(?:[A-Za-z_]\w*[ \t]+)*?[A-Za-z_]\w*[ \t]+([A-Za-z_]\w*)[ \t]*\(([^;{}()]*)\)\s*\{""")
        private val notNames = setOf("if", "for", "while", "switch", "layout", "return", "else")
    }

    /**
     * The lines of [text] that belong to functions the compiler left out, because nothing calls them or an `#if`
     * excludes them. They cannot run, and have no counter to say so.
     */
    fun absentLines(text: String): List<Int> {
        val clean = blankGlslComments(text)
        val out = sortedSetOf<Int>()
        definition.findAll(clean).forEach { m ->
            val name = m.groupValues[1]
            if (name in notNames || name in spirv.functions) return@forEach
            var depth = 0
            var end = -1
            for (i in m.range.last until clean.length) {
                if (clean[i] == '{') depth++
                if (clean[i] == '}' && --depth == 0) { end = i; break }
            }
            if (end < 0) return@forEach
            val from = clean.substring(0, m.groups[1]!!.range.first).count { it == '\n' } + 1
            val to = clean.substring(0, end).count { it == '\n' } + 1
            out += from..to
        }
        return out.toList()
    }
}

/** [source] with every comment turned to spaces, newlines kept. */
internal fun blankGlslComments(source: String): String {
    val out = StringBuilder(source)
    var i = 0
    while (i < source.length) {
        val end = when {
            source.startsWith("//", i) -> source.indexOf('\n', i).let { if (it < 0) source.length else it }
            source.startsWith("/*", i) -> source.indexOf("*/", i + 2).let { if (it < 0) source.length else it + 2 }
            else -> { i++; continue }
        }
        for (c in i until end) if (out[c] != '\n') out[c] = ' '
        i = end
    }
    return out.toString()
}

/**
 * Line counting for the shaders of one box or one module: whether they are counted exactly, what each stage found, and
 * which line's pixels are lit.
 *
 * In a box, `shaderLineCountsHere()` makes it. For a [afield.graphics.render.Module] built directly, set
 * `lineCounts = ShaderLineCounts()` in its parameters.
 */
class ShaderLineCounts(
    /** Exact counts, or only whether each line was reached, which costs less. */
    val mode: LineCounting = LineCounting.EXACT,
    /** Build the fragment stage so that [highlight] works. It costs a little more for each line reached. */
    val highlights: Boolean = false,
) {
    private val programs = ConcurrentHashMap<String, ShaderLineProgram>()

    /** The document of the box these counts are for ([afield.document.graph.documentKey]); blank for a module of its own. */
    internal var document: String = ""

    /** `graphics`, `compute` or `mesh` when that module's own parameters named these counts; null from `shaderLineCountsHere()`. */
    internal var givenBy: String? = null

    @Volatile
    private var lit: Triple<String, String?, Int>? = null

    /** The counted stages, by the property each is written in. */
    val stages: Map<String, ShaderLineProgram> get() = programs

    /** Why a stage is not counted, by property, for the ones that could not be. */
    val refusals: MutableMap<String, String> = ConcurrentHashMap()

    /** Every line of [stage] that has code, with its counts from the last finished frame. */
    fun lines(stage: String = onlyStage()): List<ShaderLineCount> = programs[stage]?.lines() ?: emptyList()

    /** How many times line [line] of [stage] was reached in the last finished frame, or null if it has no code. */
    fun count(line: Int, stage: String = onlyStage()): Long? =
        programs[stage]?.let { p -> p.lines(p.source).firstOrNull { it.line == line }?.count }

    /** How many times [stage] ran in the last finished frame. */
    fun runs(stage: String = onlyStage()): Long = programs[stage]?.runs ?: 0L

    private fun onlyStage(): String = programs.keys.singleOrNull() ?: if (programs.containsKey("fragment")) "fragment" else "compute"

    /**
     * Dim the picture and light the pixels whose fragment shader reached [line]; null puts the picture back. It needs
     * `highlights = true`, and a colour output at location 0.
     */
    fun highlight(line: Int?, source: String? = null) {
        val fragment = programs["fragment"]
        require(line == null || highlights) { "Ask for shaderLineCountsHere(highlights = true) to light the pixels that reach a line." }
        fragment?.choose(source, line)
        lit = line?.let { Triple("fragment", source, it) }
    }

    /**
     * Count [introspection]: compile its text again with debug lines, add the counters, and put the result in place of
     * the code it was going to run. A stage that cannot be counted runs as it was, with the reason in [refusals].
     */
    internal fun count(introspection: Introspection, stage: String, lines: ShaderSourceLines) {
        if (!introspection.valid || mode == LineCounting.OFF) return
        refusals.remove(stage)
        programs.remove(stage)
        if (stage in cannotWrite) return refuse(stage, "this GPU's driver does not let a $stage shader write memory")
        try {
            if (lines === ShaderSourceLines.slang) throw CannotCountLines("it is written in Slang, and only GLSL lines are counted")
            if (Regex("""\b__LINE__\b""").containsMatchIn(lines.text)) {
                throw CannotCountLines("it uses __LINE__, whose value counting would change")
            }
            val root = "field/counted/$stage.glsl"
            val resolver = introspection.includeResolver
            val compiled = ShaderSPIRVUtils.compileShader(
                ShaderCompileSource(
                    root, withoutLineDirectives(lines.text),
                    resolver?.let { real -> ShaderIncludeResolver { r -> real.resolve(r)?.let { it.copy(source = withoutLineDirectives(it.source)) } } },
                ), introspection.kind, debugLines = true
            )
            val counted = try {
                SpirvLineCounter.instrument(compiled.bytecode()!!, introspection.kind, mode, highlights)
            } finally {
                compiled.free()
            }
            val origins = counted.slots.map { slot ->
                slot.mapNotNullTo(LinkedHashSet()) { at ->
                    if (at.file == root) lines.origins.getOrNull(at.line - 1) else SpirvLine(ShaderTexts.keyOf(at.file), at.line)
                }
            }
            val program = ShaderLineProgram(stage, mode, counted, origins, lines.main, document)
            introspection.count(program, ShaderSPIRVUtils.wrapBytecode(counted.words))
            programs[stage] = program
            lit?.let { (at, source, line) -> if (at == stage) runCatching { program.choose(source, line) } }
        } catch (e: CannotCountLines) {
            refuse(stage, e.message ?: "it cannot be counted")
        } catch (e: CompilerError) {
            refuse(stage, "its text did not compile a second time: ${e.message}")
        }
    }

    internal fun refuse(stage: String, why: String) {
        refusals[stage] = why
        lprintln("warning,graphics", "the $stage shader is running without line counts: $why")
    }

    private fun withoutLineDirectives(text: String): String =
        if (!text.contains("#")) text else text.split("\n").joinToString("\n") { if (lineDirective.containsMatchIn(it)) "" else it }

    private companion object {
        val lineDirective = Regex("""^\s*#\s*line\b""")
    }
}

/** The stage's name as the property it is written in. */
internal fun shaderStageName(kind: ShaderKind): String = when (kind) {
    ShaderKind.VERTEX_SHADER -> "vertex"
    ShaderKind.FRAGMENT_SHADER -> "fragment"
    ShaderKind.GEOMETRY_SHADER -> "geometry"
    ShaderKind.COMPUTE_SHADER -> "compute"
    ShaderKind.MESH_SHADER -> "mesh"
    ShaderKind.TASK_SHADER -> "task"
    ShaderKind.RAYGEN_SHADER -> "raygen"
    ShaderKind.ANY_HIT_SHADER -> "anyhit"
    ShaderKind.CLOSEST_HIT_SHADER -> "closesthit"
    ShaderKind.MISS_SHADER -> "miss"
    ShaderKind.INTERSECTION_SHADER -> "intersection"
    ShaderKind.CALLABLE_SHADER -> "callable"
}

/** Stages in which a device opened by this process has no atomics, so nothing can be counted. A device adds to it as it opens. */
internal val cannotWrite: MutableSet<String> = ConcurrentHashMap.newKeySet()

/** [this], counted by [counts] when there are any: for a module compiling a stage from its own parameters. */
internal fun Introspection.countedBy(counts: ShaderLineCounts?, lines: ShaderSourceLines? = null): Introspection {
    if (counts != null && lineCounts == null) {
        counts.count(this, shaderStageName(kind), lines?.takeIf { it === ShaderSourceLines.slang || it.text == source } ?: ShaderSourceLines.identity(sourceName, source))
    }
    return this
}

/** The counters of these stages, checked against each other's bindings: they share one pipeline layout. */
internal fun lineProgramsOf(vararg stages: Introspection): List<ShaderLineProgram> {
    val programs = stages.mapNotNull { it.lineCounts }
    programs.forEach { p ->
        stages.forEach { s ->
            val clash = (s.ubos + s.ssbo + s.textures + s.images + s.accelerationStructures)
                .firstOrNull { it.set == p.block.set && it.binding == p.block.binding }
            require(clash == null) {
                "`${clash!!.name}` is at binding ${clash.binding}, which counting the ${p.stage} shader's lines needs. Bindings below ${SpirvLineCounter.FIRST_BINDING} are free of it."
            }
        }
    }
    return programs
}

// ---- which box text a compiled line came from ---------------------------------------------------------------------

/**
 * Which box property each piece of shader text was written in. A box may run a shader its parent holds, and pull in a
 * third box's text; the editor shows a line in the box that owns it.
 */
internal object ShaderTexts {
    /** A template line's origin while the template runs: a comment at its end, taken off again before compiling. */
    private const val MARK = "//@field-line "

    private val keysByName = ConcurrentHashMap<String, String>()
    private val users = ConcurrentHashMap<String, CopyOnWriteArrayList<java.lang.ref.WeakReference<Box>>>()

    private val owners = ConcurrentHashMap<String, java.lang.ref.WeakReference<Box>>()

    /** The box the text [id] is written in, once some shader has been made from it. */
    fun ownerAt(id: String): Box? = owners[id]?.get()

    /** A text as one shader names it. It is unique in a document and no further: see [textId]. */
    fun key(uid: String, property: String) = "$uid/$property"

    /** The text [key] of the open [document], as the maps here know it. Two copies of a document hold the same keys. */
    fun textId(document: String, key: String) = openKeyOf(document, key)

    /** The text [id] as its box holds it now. */
    fun textAt(id: String): String? = ownerAt(id)?.getPropertyRaw(id.substringAfterLast('/'), null) as? String

    /** The key of the box text the compiler knows as [name], or [name] itself when it is no box's. */
    fun keyOf(name: String): String = keysByName[name] ?: name

    /** The box that holds the [property] text [box] sees: itself, or the ancestor it inherits it from. */
    fun ownerOf(box: Box, property: String): Box {
        if (!(box.getPropertyRaw(property, null) as? String).isNullOrBlank()) return box
        var found: Box? = null
        box.visitParents { if (found == null && !(it.getPropertyRaw(property, null) as? String).isNullOrBlank()) found = it }
        return found ?: box
    }

    /** Note that [user]'s shader is made partly from the text called [name], which is [box]'s [property]. */
    fun used(user: Box, box: Box, property: String, name: String): String {
        val owner = ownerOf(box, property)
        val key = key(owner.id, property)
        keysByName[name] = key
        // Under the user's document too: text inherited from above the documents is asked for from inside one.
        for (document in setOf(owner.documentKey, user.documentKey)) owners[textId(document, key)] = java.lang.ref.WeakReference(owner)
        val boxes = users.computeIfAbsent(textId(owner.documentKey, key)) { CopyOnWriteArrayList() }
        if (boxes.none { it.get() === user }) boxes += java.lang.ref.WeakReference(user)
        return key
    }

    /** The boxes whose shaders use the text [id]. */
    fun usersOf(id: String): List<Box> =
        users[id]?.mapNotNull { it.get() }?.filter { it.getPropertyRaw("_tombstone", null) != true } ?: emptyList()

    /** The [textId] of every text [user]'s shaders are made from. */
    fun textsOf(user: Box): Set<String> = users.filterValues { list -> list.any { it.get() === user } }.keys

    /** [source] with each line's place written at its end, where a comment there is harmless. */
    fun mark(source: String, key: String): String = source.split("\n").mapIndexed { i, line ->
        val slot = line.contains("{%") || line.contains("%}") || line.contains("stack.auto") ||
            Regex("""\{\{""").findAll(line).count() != Regex("""\}\}""").findAll(line).count()
        val end = if (line.endsWith('\r')) "\r" else ""
        val bare = line.removeSuffix("\r")
        if (slot || bare.endsWith("\\")) line else "$bare$MARK$key:${i + 1}$end"
    }.joinToString("\n")

    /** The expanded text as it would have been without [mark], and where each of its lines came from. */
    fun unmark(expanded: String, main: String): ShaderSourceLines {
        val lines = expanded.split("\n")
        val origins = arrayOfNulls<SpirvLine>(lines.size)
        val text = lines.mapIndexed { i, line ->
            val at = line.indexOf(MARK)
            if (at < 0) line else {
                val origin = line.substring(at + MARK.length).substringBefore(MARK)
                origins[i] = SpirvLine(origin.substringBeforeLast(':'), origin.substringAfterLast(':').trim().toIntOrNull() ?: -1)
                line.substring(0, at) + if (line.endsWith('\r')) "\r" else ""
            }
        }
        return ShaderSourceLines(text.joinToString("\n"), origins, main)
    }
}

// ---- boxes --------------------------------------------------------------------------------------------------------

/** The line counting this box's own code asked for with [shaderLineCountsHere], or null. */
var Box._shaderLineCounts by Delegation<ShaderLineCounts?>()

/** The line counting the editor asked for, while it shows live line heat for a shader this box runs. */
internal var Box._watchedLineCounts by Delegation<ShaderLineCounts?>()

/**
 * Count how often each line of this box's shaders is reached. Call it before `moduleHere`, `computeModuleHere` or their
 * relatives, and read the answer from what it returns:
 *
 * ```kotlin
 * val counts = shaderLineCountsHere()
 * val module = moduleHere { }
 * // ... once frames have been drawn
 * counts.lines("fragment")
 * ```
 *
 * [mode] chooses between exact counts and the cheaper [LineCounting.HIT_OR_MISS]; [highlights] builds in what
 * [ShaderLineCounts.highlight] needs. Counting stays on for the box until this is called with [LineCounting.OFF], from
 * when its shaders are compiled as they were. Shaders in Slang are not counted, nor are ray tracing pipelines.
 */
fun Box.shaderLineCountsHere(mode: LineCounting = LineCounting.EXACT, highlights: Boolean = false): ShaderLineCounts =
    ShaderLineCounts(mode, highlights).also { it.document = documentKey; _shaderLineCounts = it.takeIf { mode != LineCounting.OFF } }
