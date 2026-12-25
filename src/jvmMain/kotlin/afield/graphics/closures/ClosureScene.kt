@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.graphics.closures

import afield.document.graph.Box
import afield.graphics.shader.requestShaderUpdate
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.BufferParameters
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
     *   further away than what it has already found, so this only makes a long list faster.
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
 * @property capacity how many floats the buffer holds. A drawing takes [HEADER] and its captured numbers.
 * @property binding the buffer's binding in descriptor set 0. Give a second scene used by the same shader another.
 */
sealed class ClosureScene<P : GVec<P>>(
    val name: String,
    internal val dimensions: Int,
    private val owner: Box?,
    val capacity: Int,
    val binding: Int,
) {
    private class Part(val order: Double, val block: DrawList<*>.() -> Unit) {
        var last: DrawList<*> = DrawList<GVec2>()
        var failure: String? = null
    }

    private val lock = Any()
    private val parts = LinkedHashMap<Box?, Part>()
    private val shapes = Tags("float", "1.0E18")
    private val shades = Tags("vec3", "vec3(0.0)")
    private var liveShapes = emptySet<Int>()
    private var liveShades = emptySet<Int>()

    /** The tags each shader box was last given, shapes then shades. */
    private val served = WeakHashMap<Box, Pair<Set<Int>, Set<Int>>>()
    private val buffers = WeakHashMap<Renderer, BufferParameters>()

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

    /** How many different shapes and shades have been seen. */
    val tags: Int get() = synchronized(lock) { shapes.shapes.size + shades.shapes.size }

    internal fun put(box: Box?, order: Double, block: DrawList<P>.() -> Unit) = synchronized(lock) {
        @Suppress("UNCHECKED_CAST")
        parts[box] = Part(order, block as DrawList<*>.() -> Unit)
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

    /** Run every block and pack the records: a count, a header for each drawing, then the captured numbers. */
    @Suppress("UNCHECKED_CAST")
    internal fun pack(): FloatArray {
        val present = synchronized(lock) { parts.entries.map { it.key to it.value } }.filter { reaches(it.first) }.sortedBy { it.second.order }
        class Traced(val from: DrawList.Drawing, val shape: ClosureRecord, val shade: ClosureRecord)
        val traced = present.flatMap { (box, part) ->
            try {
                val list = DrawList<P>().also { part.block(it) }
                val records = list.drawings.map { Traced(it, traced(dimensions, it.shape), traced(dimensions, it.shade)) }
                part.last = list
                part.failure = null
                records
            } catch (e: Exception) {
                // Say so once, and keep drawing what the box last drew.
                val message = "drawInto($name): ${e.message ?: e}"
                if (part.failure != message) box?.displayError(message)
                part.failure = message
                part.last.drawings.map { Traced(it, traced(dimensions, it.shape), traced(dimensions, it.shade)) }
            }
        }
        val size = 1 + traced.sumOf { HEADER + it.shape.values.size + it.shade.values.size }
        val out = FloatArray(size)
        out[0] = traced.size.toFloat()
        var at = 1 + traced.size * HEADER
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
                d.from.within.let { b ->
                    repeat(3) { out[h + 6 + it] = b?.centre?.get(it)?.toFloat() ?: 0f }
                    out[h + 9] = b?.radius?.toFloat() ?: -1f
                }
            }
            liveShapes = s
            liveShades = c
        }
        drawings = traced.size
        floats = size
        return out
    }

    /** Pack a frame, write it to [renderer]'s buffer, and ask for a compile where a shader lacks one of its shapes. */
    private fun frame(renderer: Renderer) {
        val packed = pack()
        require(packed.size <= capacity) {
            "the closures in '$name' take ${packed.size} floats and its buffer holds $capacity: ask for more with capacity = …"
        }
        buffers[renderer]!!.toBuffer(renderer).mapAndWrite { put(packed) }
        writes++
        synchronized(lock) { served.entries.filter { (_, has) -> !has.first.containsAll(liveShapes) || !has.second.containsAll(liveShades) }.map { it.key } }
            .forEach { requestShaderUpdate(it) }
    }

    /** The buffer the include reads, for a shader on [renderer]; writing it every frame starts here. */
    internal fun bufferFor(renderer: Renderer): BufferParameters = synchronized(lock) {
        buffers.getOrPut(renderer) {
            defaultBuffer(name = bufferName(name)) {
                size = capacity.floats
                // One buffer for each image in flight, so the GPU never reads one that is being written.
                perFrame = true
            }
        }
    }.also { renderer.geometryProducers["closures-$name-${System.identityHashCode(this)}"] = { frame(renderer) } }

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
        val centre = (0 until dimensions).joinToString(", ") { "${name}_head(i, ${6 + it})" }
        append(
            """
            |float ${name}_ball(int i, $vec p) {
            |    float r = ${name}_head(i, 9);
            |    return r < 0.0 ? -1.0E18 : length(p - $vec($centre)) - r;
            |}
            |float ${name}_nearest($vec p, out int which) {
            |    float best = 1.0E18;
            |    which = -1;
            |    for (int i = 0; i < ${name}_count(); i++) {
            |        if (${name}_ball(i, p) > best) continue;
            |        float d = ${name}_shape(i, p) * ${name}_head(i, 5);
            |        if (d < best) { best = d; which = i; }
            |    }
            |    return best;
            |}
            |int ${name}_along($vec from, $vec ray, float margin, out int found[$FOUND]) {
            |    int n = 0;
            |    for (int i = 0; i < ${name}_count() && n < $FOUND; i++) {
            |        float r = ${name}_head(i, 9);
            |        $vec c = $vec($centre) - from;
            |        if (r < 0.0 || length(c - ray * max(dot(c, ray), 0.0)) < r + margin) found[n++] = i;
            |    }
            |    return n;
            |}
            |float ${name}_nearest($vec p, int found[$FOUND], int count, out int which) {
            |    float best = 1.0E18;
            |    which = -1;
            |    for (int j = 0; j < count; j++) {
            |        int i = found[j];
            |        if (${name}_ball(i, p) > best) continue;
            |        float d = ${name}_shape(i, p) * ${name}_head(i, 5);
            |        if (d < best) { best = d; which = i; }
            |    }
            |    return best;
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

        /** The most drawings `<name>_along` keeps. */
        const val FOUND = 32
        private val PLACE = Regex("""\bk\[(\d+)]""")
        private const val PREFIX = "closures_"

        fun bufferName(scene: String) = PREFIX + scene

        private val byBox = WeakHashMap<Box, MutableMap<String, ClosureScene<*>>>()

        @Synchronized
        fun here(box: Box, name: String, dimensions: Int, capacity: Int, binding: Int): ClosureScene<*> {
            require(Regex("[A-Za-z][A-Za-z0-9_]*").matches(name)) { "'$name' has to work as a GLSL name: a letter, then letters, digits or _" }
            val scenes = byBox.getOrPut(box) { HashMap() }
            val old = scenes[name]
            if (old != null && old.dimensions == dimensions && old.capacity == capacity && old.binding == binding) return old
            return (if (dimensions == 2) Closures2D(name, box, capacity, binding) else Closures3D(name, box, capacity, binding)).also { scenes[name] = it }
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
class Closures2D internal constructor(name: String, owner: Box?, capacity: Int = 65536, binding: Int = 56) :
    ClosureScene<GVec2>(name, 2, owner, capacity, binding)

/** A scene of closures over a point in space. */
class Closures3D internal constructor(name: String, owner: Box?, capacity: Int = 65536, binding: Int = 56) :
    ClosureScene<GVec3>(name, 3, owner, capacity, binding)

/**
 * This box's scene of flat closures called [name], made the first time and the same one after that.
 * Shaders in this box and the ones beneath it can `#include "closures/<name>"`, which defines:
 *
 * - `int <name>_count()`: how many drawings there are, first to last.
 * - `float <name>_shape(int i, vec2 p)` and `vec3 <name>_shade(int i, vec2 p)`: drawing `i`'s closures at `p`.
 * - `float <name>_opacity(int i)`: the number given with it.
 * - `float <name>_ball(int i, vec2 p)`: how far `p` is outside its ball; hugely negative with no ball.
 * - `float <name>_nearest(vec2 p, out int which)`: the least distance to any of them, and which it was.
 * - `int <name>_along(vec2 from, vec2 ray, float margin, out int found[32])`: how many drawings have a ball
 *   within `margin` of the ray (its direction a unit vector), and which. Those without a ball always count.
 * - `float <name>_nearest(vec2 p, int found[32], int count, out int which)`: the least distance to those.
 */
fun Box.closures2DHere(name: String, capacity: Int = 65536, binding: Int = 56): Closures2D =
    ClosureScene.here(this, name, 2, capacity, binding) as Closures2D

/** [closures2DHere] for closures over a point in space: the include's functions take a `vec3 p`. */
fun Box.closures3DHere(name: String, capacity: Int = 65536, binding: Int = 56): Closures3D =
    ClosureScene.here(this, name, 3, capacity, binding) as Closures3D

/**
 * Add this box's drawings to [scene]. [block] runs again before every frame, so a value it reads can
 * move without the box being run again. Running the box again replaces what it drew.
 *
 * @param order boxes with a lower number draw first, so later ones cover them. Equal numbers keep the order the boxes first ran in.
 */
fun <P : GVec<P>> Box.drawInto(scene: ClosureScene<P>, order: Number = 0, block: DrawList<P>.() -> Unit) =
    scene.put(this, order.toDouble(), block)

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
