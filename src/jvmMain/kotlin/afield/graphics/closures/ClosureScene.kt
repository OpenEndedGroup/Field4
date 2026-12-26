@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.graphics.closures

import afield.document.graph.Box
import afield.graphics.shader.requestShaderUpdate
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.BufferParameters
import afield.graphics.vulkan.buffers.VulkanBuffer
import afield.graphics.vulkan.buffers.defaultBuffer
import afield.lang.solidsl.SolidExpr
import afield.lang.solidsl.bounds
import afield.lang.solidsl.slope
import afield.math.linalg.Vector2fc
import afield.math.linalg.Vector3fc
import java.util.WeakHashMap
import kotlin.math.sqrt

/**
 * A list of closures drawn by one shader: [ClosureScene], which boxes fill with [drawInto].
 *
 * ```kotlin
 * // in a box beneath the renderer
 * prop<Closures2D>(garden)
 * garden = closures2DHere("garden")
 *
 * // in a box beneath that one
 * drawInto(garden) {
 *     draw({ p -> length(p - vec(0.2, 0.1)) - 0.3 }, { p -> mix(pink, white, length(p)) })
 * }
 * ```
 *
 * A shader in any box beneath writes `#include "closures/garden"` and calls `garden_shape(i, p)` and
 * `garden_shade(i, p)`. Before each frame the blocks run again, each closure becomes a
 * [ClosureRecord], and the numbers are written to a buffer. A shape is numbered the first time it is
 * seen, and that number is its tag; the include has one function for each tag and a `switch` that calls it.
 * Only a tag the shader does not have yet needs a compile, which happens in the background: the rest
 * of the picture keeps drawing, and the new closure appears when it is ready.
 */

/** A disc or ball that a drawing stays inside. See [DrawList.draw]. */
class Ball internal constructor(internal val centre: DoubleArray, internal val radius: Double)

/** The disc of [radius] about [centre]. */
fun ball(centre: Vector2fc, radius: Number) = Ball(doubleArrayOf(centre.x().toDouble(), centre.y().toDouble(), 0.0), radius.toDouble())

/** The ball of [radius] about [centre]. */
fun ball(centre: Vector3fc, radius: Number) =
    Ball(doubleArrayOf(centre.x().toDouble(), centre.y().toDouble(), centre.z().toDouble()), radius.toDouble())

/** What a [drawInto] block adds to: the drawings of one box, in order. */
class DrawList<P : GVec<P>> internal constructor() {
    internal class Drawing(val shape: (Any) -> GFloat, val shade: (Any) -> GVec3, val opacity: Double, val step: Double, val within: Ball?)

    internal val drawings = ArrayList<Drawing>()

    /**
     * Draw what is inside [shape], coloured by [shade].
     *
     * @param shape a signed distance: negative inside, positive outside.
     * @param shade the linear colour at a point.
     * @param opacity how much it covers what is under it, for a shader that asks `<name>_opacity(i)`.
     * @param within a [ball] the shape stays inside. The shader skips the closure where the ball is
     *   further away than what it has already found, so this only makes a long list faster. The tighter
     *   it fits the more it helps, and a drawing with no ball is looked at by every pixel.
     * @param step for a shader that marches a ray: how much of the distance is safe to move by. Less than
     *   1 for a [shape] that can overstate it.
     */
    @Suppress("UNCHECKED_CAST")
    fun draw(shape: (P) -> GFloat, shade: (P) -> GVec3, opacity: Number = 1.0, within: Ball? = null, step: Number = 1.0) {
        drawings += Drawing(shape as (Any) -> GFloat, shade as (Any) -> GVec3, opacity.toDouble(), step.toDouble(), within)
    }
}

/** Draw [solid], coloured by [shade]. How far a ray may step, and the ball around it, come from the solid. */
fun DrawList<GVec3>.draw(solid: SolidExpr, shade: (GVec3) -> GVec3, opacity: Number = 1.0) {
    val b = solid.bounds()
    val around = b?.let { ball(it.center, 0.5 * sqrt((it.size.x * it.size.x + it.size.y * it.size.y + it.size.z * it.size.z).toDouble())) }
    draw({ p -> solid.distance(p) }, shade, opacity, around, solid.slope().stepScale)
}

/** The shapes one `switch` has seen, by number. Numbers are never reused. */
private class Tags(val returns: String, val otherwise: String) {
    private val numbers = HashMap<String, Int>()
    val shapes = ArrayList<String>()
    fun of(shape: String): Int = numbers.getOrPut(shape) { shapes.add(shape); shapes.size - 1 }
}

/**
 * Closures from any number of boxes, as one buffer of records and one piece of GLSL.
 *
 * Make one with [closures2DHere] or [closures3DHere].
 *
 * @property name what its include and its GLSL functions are called after.
 * @property capacity how many floats the buffer holds to begin with. It grows when a frame needs more.
 * @property binding the buffer's binding in descriptor set 0. Give a second scene used by the same shader another.
 * @property along how many drawings `<name>_along` has room for: the length of the array a shader gives it.
 */
sealed class ClosureScene<P : GVec<P>>(
    val name: String,
    internal val dimensions: Int,
    private val owner: Box?,
    val capacity: Int,
    val binding: Int,
    val along: Int,
) {
    private class Part(val order: Double, val still: Boolean, val block: DrawList<*>.() -> Unit) {
        var last: List<Traced>? = null
        var failure: String? = null
    }

    /** One drawing with its closures taken apart. */
    private class Traced(val from: DrawList.Drawing, val shape: ClosureRecord, val shade: ClosureRecord)

    /** A frame's records: the first [size] of [floats], which is kept and written over by the next frame. */
    private class Packed(var floats: FloatArray = FloatArray(0), var size: Int = 0) {
        /** Goes up when [floats] changes, and what it was made from. */
        var version = 0L
        var from: List<List<Traced>> = emptyList()
    }

    private val packed = Packed()

    private val lock = Any()
    private val parts = LinkedHashMap<Box?, Part>()
    private val shapes = Tags("float", "1.0E18")
    private val shades = Tags("vec3", "vec3(0.0)")
    private var liveShapes = emptySet<Int>()
    private var liveShades = emptySet<Int>()

    /** The tags each shader box was last given, shapes then shades. */
    private val served = WeakHashMap<Box, Pair<Set<Int>, Set<Int>>>()
    private val buffers = WeakHashMap<Renderer, BufferParameters>()

    /** The [Packed.version] each buffer was last given. */
    private val written = WeakHashMap<VulkanBuffer, Long>()

    /** How many times a shader has been compiled because it needed a shape it did not have, the first time included. */
    @Volatile var compiles = 0
        private set

    /** How many drawings the last frame had. */
    @Volatile var drawings = 0
        private set

    /** How many floats the last frame's records took. */
    @Volatile var floats = 0
        private set

    /** How many frames have been written to the buffer. */
    @Volatile var writes = 0L
        private set

    /** How many milliseconds of CPU time the last frame's drawings took: running the blocks, taking the closures apart and packing them. */
    @Volatile var milliseconds = 0.0
        private set

    /** How many different shapes and shades have been seen. */
    val tags: Int get() = synchronized(lock) { shapes.shapes.size + shades.shapes.size }

    internal fun put(box: Box?, order: Double, still: Boolean = false, block: DrawList<P>.() -> Unit) = synchronized(lock) {
        @Suppress("UNCHECKED_CAST")
        parts[box] = Part(order, still, block as DrawList<*>.() -> Unit)
    }

    /** Take [box]'s drawings out. Disconnecting the box from the scene's box hides them until it is connected again. */
    fun remove(box: Box) { synchronized(lock) { parts.remove(box) } }

    private fun reaches(box: Box?): Boolean {
        if (box == null || owner == null || box === owner) return true
        val seen = hashSetOf(box)
        var frontier = listOf(box)
        while (frontier.isNotEmpty()) {
            frontier = frontier.flatMap { it.parents }.filter { seen.add(it) }
            if (owner in seen) return true
        }
        return false
    }

    /**
     * Take the closures of [drawings] apart. A long list is shared among threads: a closure only computes, so
     * the order they are called in does not matter. If one needs something from this thread after all, the
     * list is done again here, where it either works or fails for a reason worth showing.
     */
    private fun trace(drawings: List<DrawList.Drawing>): List<Traced> {
        fun one(d: DrawList.Drawing) = Traced(d, traced(dimensions, d.shape), traced(dimensions, d.shade)).also {
            // A string keeps its hash, so looking the shape up later costs one comparison.
            it.shape.shape.hashCode(); it.shade.shape.hashCode()
        }
        if (drawings.size < shared) return drawings.map { one(it) }
        val context = Box.context.get()
        return try {
            java.util.Arrays.asList(*arrayOfNulls<Traced>(drawings.size)).also { out ->
                java.util.stream.IntStream.range(0, drawings.size).parallel().forEach { i ->
                    val before = Box.context.get()
                    Box.context.set(context)
                    try { out[i] = one(drawings[i]) } finally { Box.context.set(before) }
                }
            }.map { it!! }
        } catch (_: Exception) {
            drawings.map { one(it) }
        }
    }

    /** Run every block that has to run again, and take its closures apart. */
    @Suppress("UNCHECKED_CAST")
    private fun traceAll(): List<List<Traced>> {
        val present = synchronized(lock) { parts.entries.map { it.key to it.value } }.filter { reaches(it.first) }.sortedBy { it.second.order }
        return present.map { (box, part) ->
            part.last?.takeIf { part.still } ?: try {
                trace(DrawList<P>().also { part.block(it) }.drawings).also {
                    part.last = it
                    part.failure = null
                }
            } catch (e: Exception) {
                complain(box, part, "drawInto($name): ${e.message ?: e}")
                part.last.orEmpty()
            }
        }
    }

    /** Say what is wrong once, and keep drawing what the box last drew. */
    private fun complain(box: Box?, part: Part?, message: String) {
        if ((part?.failure ?: failure) == message) return
        if (part != null) part.failure = message else failure = message
        box?.displayError(message)
    }
    private var failure: String? = null

    /**
     * Run the blocks and pack the records: a count, a header for each drawing, the [ClosureIndex], then the
     * captured numbers. When nothing was drawn again, the last frame's records are the answer.
     */
    private fun packFrame(): Packed {
        val began = System.nanoTime()
        val lists = traceAll()
        if (packed.size > 0 && lists.size == packed.from.size && lists.indices.all { lists[it] === packed.from[it] }) {
            milliseconds = (System.nanoTime() - began) / 1e6
            return packed
        }
        val traced = lists.flatten()
        val balls = FloatArray(traced.size * 4)
        traced.forEachIndexed { i, d ->
            val b = d.from.within
            repeat(3) { balls[i * 4 + it] = b?.centre?.get(it)?.toFloat() ?: 0f }
            balls[i * 4 + 3] = b?.radius?.toFloat() ?: -1f
        }
        val index = ClosureIndex(dimensions, balls)
        val size = 1 + index.size + traced.sumOf { HEADER + it.shape.values.size + it.shade.values.size }
        // Places in the buffer are written as floats, which count exactly up to here.
        require(size <= ClosureIndex.END) { "the closures in '$name' take $size floats, and a scene can hold ${ClosureIndex.END}: draw fewer, or make a second scene" }
        if (packed.floats.size < size) packed.floats = FloatArray(size + size / 4)
        val out = packed.floats
        out[0] = traced.size.toFloat()
        var at = 1 + traced.size * HEADER
        index.put(out, at)
        at += index.size
        fun put(values: DoubleArray): Float {
            val from = at
            values.forEach { out[at++] = it.toFloat() }
            return from.toFloat()
        }
        synchronized(lock) {
            val s = HashSet<Int>(); val c = HashSet<Int>()
            traced.forEachIndexed { i, d ->
                val h = 1 + i * HEADER
                val shape = shapes.of(d.shape.shape).also { s += it }
                val shade = shades.of(d.shade.shape).also { c += it }
                out[h] = shape.toFloat()
                out[h + 1] = put(d.shape.values)
                out[h + 2] = shade.toFloat()
                out[h + 3] = put(d.shade.values)
                out[h + 4] = d.from.opacity.toFloat()
                out[h + 5] = d.from.step.toFloat()
                balls.copyInto(out, h + 6, i * 4, i * 4 + 4)
            }
            liveShapes = s
            liveShades = c
        }
        drawings = traced.size
        floats = size
        packed.size = size
        packed.version++
        packed.from = lists
        milliseconds = (System.nanoTime() - began) / 1e6
        return packed
    }

    /** A copy of the records of one frame. */
    internal fun pack(): FloatArray = synchronized(packed) { packFrame().let { it.floats.copyOf(it.size) } }

    /** Pack a frame, write it to [renderer]'s buffer, and ask for a compile where a shader lacks one of its shapes. */
    private fun frame(renderer: Renderer) {
        synchronized(packed) { write(renderer) }
        writes++
        synchronized(lock) { served.entries.filter { (_, has) -> !has.first.containsAll(liveShapes) || !has.second.containsAll(liveShades) }.map { it.key } }
            .forEach { requestShaderUpdate(it) }
    }

    private fun write(renderer: Renderer) {
        val now = try {
            packFrame()
        } catch (e: IllegalArgumentException) {
            // Too many for any buffer. The renderer must not lose its frame over it, so the last one stays.
            complain(owner, null, "${e.message}")
            if (packed.size == 0) return
            packed
        }
        val buffer = buffers[renderer]!!.toBuffer(renderer)
        val image = buffer.get()
        if (written[image] != now.version) {
            // The old memory lives until the frames that read it are done, and a shader finds the new one when it next draws.
            if (image.requestedSize < now.size * 4L) image.realloc((now.size + now.size / 2) * 4L)
            buffer.mapAndWrite { put(now.floats, 0, now.size) }
            written[image] = now.version
        }
    }

    /** Stop writing: another scene has taken this one's name. */
    private fun retire() = synchronized(lock) { buffers.keys.forEach { it.geometryProducers.remove(producer) } }
    private val producer = "closures-$name-${System.identityHashCode(this)}"

    /** The buffer the include reads, for a shader on [renderer]; writing it every frame starts here. */
    internal fun bufferFor(renderer: Renderer): BufferParameters = synchronized(lock) {
        buffers.getOrPut(renderer) {
            defaultBuffer(name = bufferName(name)) {
                size = capacity.floats
                // One buffer for each image in flight, so the GPU never reads one that is being written.
                perFrame = true
            }.also { parameters ->
                // A shader may be bound before its first frame of records is written, and would walk whatever was there.
                val nothing = FloatArray(1 + ClosureIndex(dimensions, FloatArray(0)).size)
                ClosureIndex(dimensions, FloatArray(0)).put(nothing, 1)
                parameters.toBuffer(renderer).buffers.forEach { it.mapAndWrite { put(nothing) } }
            }
        }
    }.also { renderer.geometryProducers[producer] = { frame(renderer) } }

    /** The include's text for a shader of [box]. */
    internal fun sourceFor(box: Box?): String {
        // A list of shapes that no box draws any more would only make the compile slower.
        if (box != null && synchronized(lock) { shapes.shapes.size + shades.shapes.size } == 0) pack()
        return synchronized(lock) {
            fun choose(tags: Tags, live: Set<Int>) = if (tags.shapes.size <= KEEP) tags.shapes.indices.toSet() else live
            val s = choose(shapes, liveShapes); val c = choose(shades, liveShades)
            if (box != null && served.put(box, s to c) != (s to c)) compiles++
            glsl(s, c)
        }
    }

    /** The include's text with every shape seen so far: what `#include "closures/<name>"` becomes. */
    fun glsl(): String = synchronized(lock) { glsl(shapes.shapes.indices.toSet(), shades.shapes.indices.toSet()) }

    private fun glsl(s: Set<Int>, c: Set<Int>) = buildString {
        val vec = "vec$dimensions"
        fun functions(kind: String, tags: Tags, which: Set<Int>, header: Int) {
            for (tag in which.sorted()) {
                append("${tags.returns} ${name}_$kind$tag($vec p, int o) {\n")
                append(tags.shapes[tag].replace(PLACE) { "${name}_k(o + ${it.groupValues[1]})" })
                append("}\n")
            }
            append("${tags.returns} ${name}_$kind(int i, $vec p) {\n")
            append("    int o = int(${name}_head(i, ${header + 1}));\n")
            append("    switch (int(${name}_head(i, $header))) {\n")
            for (tag in which.sorted()) append("        case $tag: return ${name}_$kind$tag(p, o);\n")
            append("        default: return ${tags.otherwise};\n    }\n}\n")
        }
        append("#ifndef CLOSURES_$name\n#define CLOSURES_$name\n")
        append("layout(std430, set = 0, binding = $binding) readonly buffer ${bufferName(name)} { float k[]; } ${name}_records;\n")
        append("float ${name}_k(int at) { return ${name}_records.k[at]; }\n")
        append("float ${name}_head(int i, int n) { return ${name}_k(1 + i * $HEADER + n); }\n")
        append("int ${name}_count() { return int(${name}_k(0)); }\n")
        append("float ${name}_opacity(int i) { return ${name}_head(i, 4); }\n")
        functions("shape", shapes, s, 0)
        functions("shade", shades, c, 2)
        val END = "${ClosureIndex.END}.0"
        val NODE = 2 * dimensions + 2
        fun read(from: Int) = (from until from + dimensions).joinToString(", ") { "${name}_k(at + $it)" }
        val centre = (0 until dimensions).joinToString(", ") { "${name}_head(i, ${6 + it})" }
        append(
            """
            |float ${name}_ball(int i, $vec p) {
            |    float r = ${name}_head(i, 9);
            |    return r < 0.0 ? -1.0E18 : length(p - $vec($centre)) - r;
            |}
            |int ${name}_place(int n) { return int(${name}_k(1 + ${name}_count() * $HEADER + n)); }
            |float ${name}_best = 0.0;
            |int ${name}_found = -1;
            |void ${name}_try(int i, $vec p) {
            |    if (${name}_ball(i, p) > ${name}_best) return;
            |    float d = ${name}_shape(i, p) * ${name}_head(i, 5);
            |    if (d < ${name}_best || (d == ${name}_best && i < ${name}_found)) { ${name}_best = d; ${name}_found = i; }
            |}
            |float ${name}_box(int at, $vec p) {
            |    $vec q = abs(p - $vec(${read(0)})) - $vec(${read(dimensions)});
            |    return length(max(q, 0.0)) + min(${if (dimensions == 2) "max(q.x, q.y)" else "max(q.x, max(q.y, q.z))"}, 0.0);
            |}
            |float ${name}_nearest($vec p, out int which) {
            |    int recent = ${name}_found;
            |    ${name}_best = 1.0E18;
            |    ${name}_found = -1;
            |    for (int e = ${name}_place(0); ${name}_k(e) < $END; e++) ${name}_try(int(${name}_k(e)), p);
            |    if (recent >= 0) ${name}_try(recent, p); // a ray's next step is likely to be near the same drawing
            |    int leaves = ${name}_place(1), nodes = ${name}_place(2), count = ${name}_place(3), n = 0;
            |    for (int step = 0; step < count && n < count; step++) {
            |        int at = nodes + n * $NODE;
            |        if (${name}_box(at, p) > ${name}_best) { n = int(${name}_k(at + ${NODE - 2})); continue; }
            |        int leaf = int(${name}_k(at + ${NODE - 1}));
            |        if (leaf >= 0) for (int j = 0; j < leaf % 8; j++) ${name}_try(int(${name}_k(leaves + leaf / 8 + j)), p);
            |        n++;
            |    }
            |    which = ${name}_found;
            |    return ${name}_best;
            |}
            |""".trimMargin(),
        )
        if (dimensions == 2) append(
            """
            |int ${name}_next(vec2 p, float margin, inout ivec2 at) {
            |    for (int step = 0; step <= ${name}_count(); step++) {
            |        int near = int(${name}_k(at.x)), i = min(near, int(${name}_k(at.y)));
            |        if (i >= $END) break;
            |        if (i == near) at.x++; else at.y++;
            |        if (${name}_ball(i, p) <= margin) return i;
            |    }
            |    return -1;
            |}
            |int ${name}_previous(vec2 p, float margin, inout ivec2 at) {
            |    for (int step = 0; step <= ${name}_count(); step++) {
            |        int near = int(${name}_k(at.x)), i = max(near, int(${name}_k(at.y)));
            |        if (i < 0) break;
            |        if (i == near) at.x--; else at.y--;
            |        if (${name}_ball(i, p) <= margin) return i;
            |    }
            |    return -1;
            |}
            |ivec2 ${name}_lists(vec2 p, float margin) {
            |    ivec2 at = ivec2(${name}_place(4), ${name}_place(0));
            |    vec2 q = p - vec2(${name}_k(1 + ${name}_count() * $HEADER + 5), ${name}_k(1 + ${name}_count() * $HEADER + 6));
            |    int level = ${name}_place(8), levels = ${name}_place(7);
            |    for (int l = 0; l < levels; l++) {
            |        float wide = ${name}_k(level + 4 * l);
            |        if (margin > wide * ${ClosureIndex.REACH}) continue;
            |        ivec2 size = ivec2(int(${name}_k(level + 4 * l + 1)), int(${name}_k(level + 4 * l + 2)));
            |        ivec2 c = clamp(ivec2(floor(q / wide)), ivec2(0), size - 1);
            |        at.x = int(${name}_k(int(${name}_k(level + 4 * l + 3)) + c.y * size.x + c.x));
            |        break;
            |    }
            |    return at;
            |}
            |int ${name}_first(vec2 p, float margin, out ivec2 at) {
            |    at = ${name}_lists(p, margin);
            |    return ${name}_next(p, margin, at);
            |}
            |int ${name}_last(vec2 p, float margin, out ivec2 at) {
            |    at = ${name}_lists(p, margin);
            |    at -= ivec2(int(${name}_k(at.x - 1)), int(${name}_k(at.y - 1))) + 2;
            |    return ${name}_previous(p, margin, at);
            |}
            |""".trimMargin(),
        )
        append(
            """
            |const int ${name}_room = $along;
            |int ${name}_along($vec from, $vec ray, float margin, out int found[$along]) {
            |    int n = 0;
            |    for (int e = ${name}_place(0); ${name}_k(e) < $END; e++) {
            |        if (n < $along) found[n] = int(${name}_k(e));
            |        n++;
            |    }
            |    int leaves = ${name}_place(1), nodes = ${name}_place(2), count = ${name}_place(3), m = 0;
            |    for (int step = 0; step < count && m < count; step++) {
            |        int at = nodes + m * $NODE;
            |        $vec b = $vec(${read(0)}) - from;
            |        if (length(b - ray * max(dot(b, ray), 0.0)) > length($vec(${read(dimensions)})) + margin) { m = int(${name}_k(at + ${NODE - 2})); continue; }
            |        int leaf = int(${name}_k(at + ${NODE - 1}));
            |        if (leaf >= 0) for (int j = 0; j < leaf % 8; j++) {
            |            int i = int(${name}_k(leaves + leaf / 8 + j));
            |            $vec c = $vec($centre) - from;
            |            if (length(c - ray * max(dot(c, ray), 0.0)) >= ${name}_head(i, 9) + margin) continue;
            |            if (n < $along) found[n] = i;
            |            n++;
            |        }
            |        m++;
            |    }
            |    return n;
            |}
            |float ${name}_nearest($vec p, int found[$along], int count, out int which) {
            |    if (count > $along) return ${name}_nearest(p, which);
            |    ${name}_best = 1.0E18;
            |    ${name}_found = -1;
            |    for (int j = 0; j < count; j++) ${name}_try(found[j], p);
            |    which = ${name}_found;
            |    return ${name}_best;
            |}
            |#endif
            |""".trimMargin(),
        )
    }

    override fun toString() =
        "$name: $drawings drawings, $tags shapes and shades, $floats floats, ${if (compiles == 1) "compiled once" else "compiled $compiles times"}, $writes frames"

    internal companion object {
        /** Floats in a drawing's header: tag and place for shape and shade, opacity, step, and its ball. */
        const val HEADER = 10

        /** With more shapes than this, a compile leaves out the ones nothing draws. */
        const val KEEP = 64

        /** With this many drawings or more, a box's closures are taken apart by several threads. */
        internal var shared = 512
        private val PLACE = Regex("""\bk\[(\d+)]""")
        private const val PREFIX = "closures_"

        fun bufferName(scene: String) = PREFIX + scene

        private val byBox = WeakHashMap<Box, MutableMap<String, ClosureScene<*>>>()

        @Synchronized
        fun here(box: Box, name: String, dimensions: Int, capacity: Int, binding: Int, along: Int): ClosureScene<*> {
            require(Regex("[A-Za-z][A-Za-z0-9_]*").matches(name)) { "'$name' has to work as a GLSL name: a letter, then letters, digits or _" }
            require(along > 0) { "along = $along: a ray's list needs room for at least one drawing" }
            val scenes = byBox.getOrPut(box) { HashMap() }
            val old = scenes[name]
            if (old != null && old.dimensions == dimensions && old.binding == binding && old.along == along) return old
            old?.retire()
            return (if (dimensions == 2) Closures2D(name, box, capacity, binding, along) else Closures3D(name, box, capacity, binding, along)).also { scenes[name] = it }
        }

        /** The scene called [name] in [inside] or the nearest box above it. */
        @Synchronized
        fun find(inside: Box, name: String): ClosureScene<*>? {
            val seen = hashSetOf(inside)
            var frontier = listOf(inside)
            while (frontier.isNotEmpty()) {
                frontier.firstNotNullOfOrNull { byBox[it]?.get(name) }?.let { return it }
                frontier = frontier.flatMap { it.parents }.filter { seen.add(it) }
            }
            return null
        }
    }
}

/** A scene of closures over a point of the plane. */
class Closures2D internal constructor(name: String, owner: Box?, capacity: Int = 65536, binding: Int = 56, along: Int = 32) :
    ClosureScene<GVec2>(name, 2, owner, capacity, binding, along)

/** A scene of closures over a point in space. */
class Closures3D internal constructor(name: String, owner: Box?, capacity: Int = 65536, binding: Int = 56, along: Int = 32) :
    ClosureScene<GVec3>(name, 3, owner, capacity, binding, along)

/**
 * This box's scene of flat closures called [name], made the first time and the same one after that.
 * Shaders in this box and the ones beneath it can `#include "closures/<name>"`, which defines:
 *
 * - `int <name>_count()`: how many drawings there are, first to last.
 * - `float <name>_shape(int i, vec2 p)` and `vec3 <name>_shade(int i, vec2 p)`: drawing `i`'s closures at `p`.
 * - `float <name>_opacity(int i)`: the number given with it.
 * - `float <name>_ball(int i, vec2 p)`: how far `p` is outside its ball; hugely negative with no ball.
 * - `float <name>_nearest(vec2 p, out int which)`: the least distance to any of them, and which it was.
 * - `int <name>_first(vec2 p, float margin, out ivec2 at)` and `int <name>_next(vec2 p, float margin, inout ivec2 at)`:
 *   the drawings whose ball comes within `margin` of `p`, first to last, then -1. Those with no ball are among them.
 *   `<name>_last` and `<name>_previous` go from the last to the first. Only a flat scene has these four.
 * - `int <name>_along(vec2 from, vec2 ray, float margin, out int found[<name>_room])`: how many drawings have a ball
 *   within `margin` of the ray (its direction a unit vector), and which. Those without a ball always count. When
 *   there are more than `<name>_room` (the parameter [along]), `found` holds only that many of them.
 * - `float <name>_nearest(vec2 p, int found[<name>_room], int count, out int which)`: the least distance to those,
 *   or to the whole list when `count` says that `found` could not hold them all.
 *
 * None of them looks at every drawing: they read an index of the balls that is packed with the records.
 *
 * @param capacity how many floats the buffer holds to begin with. It grows when a frame needs more.
 * @param binding the buffer's binding in descriptor set 0. Give a second scene used by the same shader another.
 * @param along `<name>_room`, how many drawings a ray's list holds. Rays that meet more are slower, never wrong.
 */
fun Box.closures2DHere(name: String, capacity: Int = 65536, binding: Int = 56, along: Int = 32): Closures2D =
    ClosureScene.here(this, name, 2, capacity, binding, along) as Closures2D

/** [closures2DHere] for closures over a point in space: the include's functions take a `vec3 p`. */
fun Box.closures3DHere(name: String, capacity: Int = 65536, binding: Int = 56, along: Int = 32): Closures3D =
    ClosureScene.here(this, name, 3, capacity, binding, along) as Closures3D

/**
 * Add this box's drawings to [scene]. [block] runs again before every frame, so a value it reads can
 * move without the box being run again. Running the box again replaces what it drew.
 *
 * @param order boxes with a lower number draw first, so later ones cover them. Equal numbers keep the order the boxes first ran in.
 * @param still run [block] once, and draw the same thing until the box runs again. A long list that does not
 *   move then costs nothing on the CPU.
 */
fun <P : GVec<P>> Box.drawInto(scene: ClosureScene<P>, order: Number = 0, still: Boolean = false, block: DrawList<P>.() -> Unit) =
    scene.put(this, order.toDouble(), still, block)

/** The text of `#include "closures/<name>"` for a shader of [inside]; called by the shader include resolver. */
internal fun closuresIncludeSource(inside: Box, name: String): String {
    val key = name.removeSuffix(".glsl")
    val scene = ClosureScene.find(inside, key) ?: throw IllegalStateException(
        "#include \"closures/$key\": there is no scene of closures called '$key' in this box or above it. Run closures2DHere(\"$key\") or closures3DHere(\"$key\") in a box above first."
    )
    return scene.sourceFor(inside)
}

/** The buffer called [name] in a shader of [inside], when it belongs to a scene's include. */
internal fun closuresBufferFor(inside: Box, name: String, renderer: () -> Renderer): BufferParameters? =
    if (!name.startsWith(ClosureScene.bufferName(""))) null
    else ClosureScene.find(inside, name.removePrefix(ClosureScene.bufferName("")))?.bufferFor(renderer())
