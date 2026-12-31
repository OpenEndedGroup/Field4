@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.graphics.closures

import afield.document.graph.Box
import afield.graphics.shader.requestShaderUpdate
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.BufferParameters
import afield.graphics.vulkan.buffers.defaultBuffer
import java.util.WeakHashMap

/**
 * What a [ShaderMap], a [ClosureScene] and a [afield.graphics.paint.ShaderPigments] have in common: numbers that Kotlin writes before each frame and an include reads, in
 * [RecordBuffer], the shapes of closure that a shader has been given, in [Served], and names that boxes find above them, in [Named].
 */

/**
 * Some of the numbers in a frame's records: [size] of [floats], beginning at [from].
 *
 * An image that already holds the piece with this [key] at the same place is not given it again. With no key it is written every time.
 */
internal class Piece(val key: Any?, val floats: FloatArray, val from: Int = 0, val size: Int = floats.size - from)

/**
 * A storage buffer of floats for an include to read, with one copy for each image in flight, so that the GPU never reads one that is being written.
 *
 * @param name what the buffer is called in the shader, which is how the shader's request for it is recognised.
 * @param capacity how many floats it holds to begin with. It grows when a frame needs more.
 * @param nothing what a shader reads if it is bound before the first frame has been written.
 * @param frame called before each frame of a renderer that has asked for the buffer, to [write] it.
 */
internal class RecordBuffer(val name: String, val capacity: Int, private val nothing: () -> FloatArray, private val frame: (Renderer) -> Unit) {
    private val buffers = WeakHashMap<Renderer, BufferParameters>()

    /** The keys of the pieces that each image's buffer holds, and where. */
    private val held = WeakHashMap<Any, Map<Any, Int>>()
    private val producer = "$name-${System.identityHashCode(this)}"

    /** How many times a piece with a key has been written. */
    @Volatile var keyed = 0L
        private set

    /** The buffer for a shader on [renderer]. Writing it before every frame starts here. */
    @Synchronized
    fun on(renderer: Renderer): BufferParameters {
        val buffer = buffers.getOrPut(renderer) {
            defaultBuffer(name = name) {
                size = maxOf(capacity, 4).floats
                perFrame = true
            }.also { parameters -> nothing().let { n -> parameters.toBuffer(renderer).buffers.forEach { it.mapAndWrite { put(n) } } } }
        }
        // only once there is a buffer: a producer without one would fail every frame of the renderer
        renderer.geometryProducers[producer] = { frame(renderer) }
        return buffer
    }

    /** Lay [pieces] end to end in the buffer that [renderer] draws its next frame with, leaving out those it holds already. */
    fun write(renderer: Renderer, pieces: List<Piece>) {
        val buffer = synchronized(this) { buffers[renderer]!! }.toBuffer(renderer)
        val image = buffer.get()
        val size = pieces.sumOf { it.size }
        // The old memory lives until the frames that read it are done, and a shader finds the new one when it next draws.
        if (image.requestedSize < size * 4L) {
            image.realloc((size + size / 2) * 4L)
            held.remove(image)
        }
        val before = held[image].orEmpty()
        val places = pieces.runningFold(0) { at, piece -> at + piece.size }
        val new = pieces.indices.filter { pieces[it].key == null || before[pieces[it].key!!] != places[it] }
        if (new.isEmpty()) return
        buffer.mapAndWrite {
            for (i in new) {
                position(places[i])
                put(pieces[i].floats, pieces[i].from, pieces[i].size)
                if (pieces[i].key != null) keyed++
            }
        }
        held[image] = pieces.indices.filter { pieces[it].key != null }.associate { pieces[it].key!! to places[it] }
    }

    /** Stop writing: something else has taken this one's name. */
    @Synchronized
    fun retire() = buffers.keys.forEach { it.geometryProducers.remove(producer) }

    /** The declaration of the buffer, and the function `<prefix>_k(at)` that reads a number from it. */
    fun glsl(prefix: String, binding: Int) =
        "layout(std430, set = 0, binding = $binding) readonly buffer $name { float k[]; } ${prefix}_records;\n" +
            "float ${prefix}_k(int at) { return ${prefix}_records.k[at]; }\n"
}

/** The closures that each shader box was given when it was last compiled, by number. */
internal class Served {
    private val given = WeakHashMap<Box, Set<Int>>()

    /** How many times a shader has been compiled for a closure it did not have, the first time included. */
    @Volatile var compiles = 0
        private set

    /** Note that [box]'s shader is being compiled with [which]. */
    @Synchronized
    fun give(box: Box, which: Set<Int>) {
        if (given.put(box, which) != which) compiles++
    }

    /** Ask for a compile of every shader that lacks one of [live]. It happens in the background. */
    fun refresh(live: Set<Int>) =
        synchronized(this) { given.entries.filter { !it.value.containsAll(live) }.map { it.key } }.forEach { requestShaderUpdate(it) }

    companion object {
        /** With more closures than this, a compile leaves out the ones that nothing uses any more. */
        private const val KEEP = 64

        /** What to compile of the first [count] closures, when [live] are in use. */
        fun choose(count: Int, live: Set<Int>): Set<Int> = if (count <= KEEP) (0 until count).toSet() else live
    }
}

/** Things that boxes have made under a name, for the boxes beneath them to find. */
internal class Named<T : Any> {
    private val byBox = WeakHashMap<Box, MutableMap<String, T>>()

    /** What [box] has under [name], replaced by what [make] makes of it. */
    @Synchronized
    fun put(box: Box, name: String, make: (T?) -> T): T {
        require(isName(name)) { "'$name' has to work as a GLSL name: a letter, then letters, digits or _" }
        val here = byBox.getOrPut(box) { HashMap() }
        return make(here[name]).also { here[name] = it }
    }

    /** Forget that [box] has [thing] under [name], unless something else has that name now. */
    @Synchronized
    fun remove(box: Box, name: String, thing: T) {
        byBox[box]?.remove(name, thing)
    }

    /** What is called [name] in [inside] or the nearest box above it. */
    @Synchronized
    fun find(inside: Box, name: String): T? {
        val seen = hashSetOf(inside)
        var frontier = listOf(inside)
        while (frontier.isNotEmpty()) {
            frontier.firstNotNullOfOrNull { byBox[it]?.get(name) }?.let { return it }
            frontier = frontier.flatMap { it.parents }.filter { seen.add(it) }
        }
        return null
    }

    companion object {
        private val NAME = Regex("[A-Za-z][A-Za-z0-9_]*")

        /** Whether [name] can be part of the names of GLSL functions. */
        fun isName(name: String) = NAME.matches(name)
    }
}

/** A place in the text of a closure where a captured number goes. */
internal val PLACE = Regex("""\bk\[(\d+)]""")
