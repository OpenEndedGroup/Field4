@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.graphics.closures

import afield.document.graph.Box
import afield.geometry.conformal.MeshMap
import afield.geometry.conformal.TriangleFinder
import afield.geometry.marbling.Comb
import afield.geometry.marbling.Drop
import afield.geometry.marbling.InkShape
import afield.geometry.marbling.Inside
import afield.geometry.marbling.MarblingSequence
import afield.geometry.marbling.RingTine
import afield.geometry.marbling.Stylus
import afield.geometry.marbling.Swirl
import afield.geometry.marbling.Wave
import afield.geometry.path.Bending
import afield.geometry.path.MapPoint
import afield.geometry.path.PlaneMap
import afield.geometry.path.planeMap
import afield.geometry.path.PlaneMapSequence
import afield.geometry.path.Reversed
import afield.geometry.spatial.DensityTransport
import afield.geometry.spatial.LpFanMap
import afield.graphics.render.FLineContentKey
import afield.graphics.shader.requestShaderUpdate
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.BufferParameters
import afield.graphics.vulkan.buffers.defaultBuffer
import afield.math.linalg.Vec2
import afield.math.linalg.Vec4
import afield.media.image.Affine2D
import afield.media.image.Homography
import afield.runtime.lifecycle.Runloop
import java.util.IdentityHashMap
import java.util.WeakHashMap
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sinh
import kotlin.math.sqrt

/**
 * A [PlaneMap] a shader can run: [mapHere] in a box, and `#include "maps/<name>"` in a shader beneath it.
 *
 * ```kotlin
 * prop<ShaderMap>(warp)
 * warp = mapHere("warp") { Swirl(vec(200, 150), angle = sin(renderer.frameCounter / 60.0), radius = 80.0) then table }
 * ```
 *
 * The map becomes a list of steps, each a number that says what kind of step it is followed by its own numbers, in a buffer that is
 * written before each frame. The include is a loop over that list and one function for each kind of step. All of Field's own
 * steps are always in it, so numbers can move and steps can come and go without the shader being compiled again. Only a
 * [gpuMap] whose closure does something no earlier one did needs a compile, which happens in the background; until it is ready
 * that map finds nothing.
 *
 * A [DensityTransport] brings a grid of numbers as large as its picture. The grid goes to the graphics card once, and again
 * only if a different picture takes its place. A [MeshMap] brings its triangles, which go once as well, and the places their corners
 * have moved to, which go in every frame that they move.
 *
 * What a shader cannot have is a map whose code Kotlin cannot see into, `planeMap { }` and `complexMap { }`. Write those with
 * [gpuMap] and [gpuComplexMap]. An [LpFanMap] runs backwards, which is what a picture needs, and not forwards, where every point
 * is the end of a search.
 */
class ShaderMap internal constructor(
    /** What its include and its GLSL functions are called after. */
    val name: String,
    private val owner: Box?,
    /** How many floats its buffer holds to begin with. It grows when a map needs more. */
    val capacity: Int,
    /** The buffer's binding in descriptor set 0. Give a second map used by the same shader another. */
    val binding: Int,
    private var block: () -> PlaneMap,
) : PlaneMap {
    private val lock = Any()
    private var latest: PlaneMap? = null
    private var asked = -1L
    private var failure: String? = null

    /**
     * The last map that could be written, without its grids. This first one has no steps, and leaves every point where it is.
     * In the buffer the [grids] lie between the first four numbers and the rest.
     */
    internal var packed = floatArrayOf(4f, 4f, 4f, 4f)
        private set

    /** The grids of numbers that [packed] refers to, in the order they lie in the buffer. */
    private var grids = listOf<FloatArray>()

    /** The grids each image's buffer holds already, and where. */
    private val held = WeakHashMap<Any, Map<FloatArray, Int>>()

    private val closures = LinkedHashMap<String, Int>()
    private var live = emptySet<Int>()

    /** The closures each shader box was last given. */
    private val served = WeakHashMap<Box, Set<Int>>()
    private val buffers = WeakHashMap<Renderer, BufferParameters>()

    /** How many times a shader has been compiled for this map, the first time included. */
    @Volatile var compiles = 0
        private set

    /** How many steps the last frame's map had. */
    @Volatile var steps = 0
        private set

    /** How many floats they took. */
    @Volatile var floats = 0
        private set

    /** How many frames have been written to the buffer. */
    @Volatile var writes = 0L
        private set

    /** How many times a grid has been written: once in each image for a picture, and in every frame for a mesh that moves. */
    @Volatile var gridWrites = 0L
        private set

    /**
     * The map this frame. The block given to [mapHere] runs once in each tick of Field's run loop, so lines carried through
     * this and pixels drawn with it in the same frame agree.
     */
    val map: PlaneMap
        get() = synchronized(lock) {
            val now = Runloop.runLoop.frame
            latest?.takeIf { asked == now } ?: block().also { latest = it; asked = now }
        }

    override val bending: Bending get() = map.bending
    override fun push(p: MapPoint) = map.push(p)
    override fun pull(p: MapPoint): Boolean = map.pull(p)

    internal fun use(next: () -> PlaneMap) = synchronized(lock) {
        val before = block
        block = next
        latest = null
        try {
            pack(map)
        } catch (e: Exception) {
            // keep showing what worked
            block = before
            latest = null
            throw e
        }
    }

    /** Write [map] out as numbers: where the two lists of steps are, then the steps. */
    internal fun pack(map: PlaneMap): FloatArray = synchronized(lock) {
        val used = HashSet<Int>()
        val places = IdentityHashMap<FloatArray, Int>()
        var room = 0
        val needed = gridsOf(map).onEach { grid ->
            places[grid] = StepWriter.FIRST + room
            room += grid.size
        }
        // Places in the buffer are written as floats, which count exactly up to here.
        require(room <= LARGEST) { "the pictures in the map '$name' take $room floats, and a map can hold $LARGEST: make them smaller" }
        val out = StepWriter(room, places) { shape -> closures.getOrPut(shape) { closures.size }.also { used += it } }
        out.put(map, forwards = false)
        val middle = out.here
        val back = out.steps
        val bothWays = try {
            out.put(map, forwards = true)
            true
        } catch (_: UnsupportedOperationException) {
            out.cut(middle)
            false
        }
        require(out.here <= LARGEST) { "the map '$name' takes ${out.here} floats, and a map can hold $LARGEST: give it fewer steps" }
        packed = out.finish(StepWriter.FIRST + room, middle, if (bothWays) middle else -1, out.here)
        grids = needed
        live = used
        steps = back
        floats = room + packed.size
        packed
    }

    /** Everything the buffer holds for the last map, grids included. */
    internal fun whole(): FloatArray = synchronized(lock) {
        packed.copyOf(StepWriter.FIRST) + grids.fold(FloatArray(0)) { all, grid -> all + grid } + packed.copyOfRange(StepWriter.FIRST, packed.size)
    }

    /** Pack this frame's map, write it to [renderer]'s buffer, and ask for a compile where a shader lacks one of its closures. */
    private fun frame(renderer: Renderer) {
        try {
            pack(map)
            failure = null
        } catch (e: Exception) {
            // Say so once, and keep drawing the last map that worked.
            val message = "mapHere($name): ${e.message ?: e}"
            if (failure != message) owner?.displayError(message)
            failure = message
        }
        val (now, tables) = synchronized(lock) { packed to grids }
        val room = tables.sumOf { it.size }
        val size = room + now.size
        val buffer = buffers[renderer]!!.toBuffer(renderer)
        val image = buffer.get()
        // The old memory lives until the frames that read it are done, and a shader finds the new one when it next draws.
        if (image.requestedSize < size * 4L) {
            image.realloc((room + now.size + now.size / 2) * 4L)
            held.remove(image)
        }
        val known = held[image].orEmpty()
        val holds = IdentityHashMap<FloatArray, Int>()
        buffer.mapAndWrite {
            put(now, 0, StepWriter.FIRST)
            var at = StepWriter.FIRST
            for (table in tables) {
                if (known[table] != at) {
                    position(at)
                    put(table)
                    gridWrites++
                }
                holds[table] = at
                at += table.size
            }
            position(at)
            put(now, StepWriter.FIRST, now.size - StepWriter.FIRST)
        }
        held[image] = holds
        writes++
        synchronized(lock) { served.entries.filter { !it.value.containsAll(live) }.map { it.key } }.forEach { requestShaderUpdate(it) }
    }

    /** The buffer the include reads, for a shader on [renderer]; writing it every frame starts here. */
    internal fun bufferFor(renderer: Renderer): BufferParameters = synchronized(lock) {
        buffers.getOrPut(renderer) {
            defaultBuffer(name = PREFIX + name) {
                size = max(capacity, 4).floats
                // One buffer for each image in flight, so the GPU never reads one that is being written.
                perFrame = true
            }.also { parameters ->
                // A shader may be bound before its first frame is written, and would walk whatever was there.
                parameters.toBuffer(renderer).buffers.forEach { it.mapAndWrite { put(floatArrayOf(4f, 4f, 4f, 4f)) } }
            }
        }
    }.also { renderer.geometryProducers["maps-$name-${System.identityHashCode(this)}"] = { frame(renderer) } }

    /** The include's text for a shader of [box]. */
    internal fun sourceFor(box: Box): String = synchronized(lock) {
        val which = if (closures.size <= KEEP) closures.values.toSet() else live
        if (served.put(box, which) != which) compiles++
        glsl(which)
    }

    /** What `#include "maps/<name>"` becomes, with every closure seen so far. */
    fun glsl(): String = synchronized(lock) { glsl(closures.values.toSet()) }

    private fun glsl(which: Set<Int>) = buildString {
        append("#ifndef MAPS_$name\n#define MAPS_$name\n")
        append("layout(std430, set = 0, binding = $binding) readonly buffer $PREFIX$name { float k[]; } ${name}_records;\n")
        append("float ${name}_k(int at) { return ${name}_records.k[at]; }\n")
        append((FINE + ORIGIN + TRIANGLE).replace("N_", "${name}_"))
        for (slopes in listOf(true, false)) {
            for ((shape, tag) in closures) if (tag in which) append(closure(shape, tag, slopes))
            fun case(tag: Int, call: String) = "        case $tag: return $call;\n"
            val cases = StepWriter.KINDS.entries.joinToString("") { (tag, f) -> case(tag, "N_$f(p/*d*/, d/*.*/, o)") } +
                which.sorted().joinToString("") { case(StepWriter.CLOSURE + it, "N_closure$it(p/*d*/, d/*.*/, o)") }
            append(variant(STEPS.replace("/*cases*/", cases), slopes))
        }
        append(variant(INK, true))
        append("#endif\n")
    }

    /** With slopes the marked parts stay, and without them they go. */
    private fun variant(text: String, slopes: Boolean): String =
        (if (slopes) text.replace("/*d*/", "").replace("/*.*/", "") else text.replace(MARKED, ""))
            .replace("N_", "${name}_").lines().filter { it.isNotBlank() }.joinToString("\n", postfix = "\n")

    private fun closure(shape: String, tag: Int, slopes: Boolean): String {
        fun k(n: Int) = "${name}_k(o + $n)"
        val call = "${name}_closure$tag"
        val plain = shape.replace(PLACE) { k(it.groupValues[1].toInt()) }
        if (!slopes) return "vec2 ${call}_at(vec2 p, int o) {\n$plain}\nbool $call(inout vec2 p, int o) {\n    p = ${call}_at(p, o);\n    return ${name}_fine(p);\n}\n"
        val sloped = SlopedShape.of(shape)
        val body = sloped?.glsl(::k)?.let { "vec2 ${call}_at(vec2 p, inout mat2 d, int o) {\n$it}\n" }
            ?: """
            |vec2 ${call}_only(vec2 p, int o) {
            |$plain}
            |vec2 ${call}_at(vec2 p, inout mat2 d, int o) {
            |    // more than plain arithmetic, so its slope comes from two neighbours each way
            |    float h = 1.0E-3 * max(max(abs(p.x), abs(p.y)), 1.0E-3);
            |    vec2 x = (${call}_only(p + vec2(h, 0.0), o) - ${call}_only(p - vec2(h, 0.0), o)) / (2.0 * h);
            |    vec2 y = (${call}_only(p + vec2(0.0, h), o) - ${call}_only(p - vec2(0.0, h), o)) / (2.0 * h);
            |    d = mat2(x, y) * d;
            |    return ${call}_only(p, o);
            |}
            |""".trimMargin()
        return body + "bool $call(inout vec2 p, inout mat2 d, int o) {\n    p = ${call}_at(p, d, o);\n    return ${name}_fine(p);\n}\n"
    }

    override fun toString() =
        "$name: $steps steps, $floats floats${if (gridWrites > 0) " (grids written $gridWrites times)" else ""}, ${if (compiles == 1) "compiled once" else "compiled $compiles times"}, $writes frames"

    internal companion object {
        /** With more closures than this, a compile leaves out the ones the map does not have. */
        private const val KEEP = 64
        private const val PREFIX = "maps_"

        /** The most floats a map can take: 2 to the 24. */
        private const val LARGEST = 1 shl 24

        val NAME = Regex("[A-Za-z][A-Za-z0-9_]*")
        private val PLACE = Regex("""\bk\[(\d+)]""")
        private val MARKED = Regex("""/\*d\*/.*?/\*\.\*/""", RegexOption.DOT_MATCHES_ALL)
        private val byBox = WeakHashMap<Box, MutableMap<String, ShaderMap>>()

        @Synchronized
        fun here(box: Box, name: String, capacity: Int, binding: Int, block: () -> PlaneMap): ShaderMap {
            require(NAME.matches(name)) { "'$name' has to work as a GLSL name: a letter, then letters, digits or _" }
            val maps = byBox.getOrPut(box) { HashMap() }
            val old = maps[name]?.takeIf { it.capacity == capacity && it.binding == binding }
            return (old ?: ShaderMap(name, box, capacity, binding, block)).also {
                it.use(block)
                maps[name] = it
            }
        }

        /** The map called [name] in [inside] or the nearest box above it. */
        @Synchronized
        fun find(inside: Box, name: String): ShaderMap? {
            val seen = hashSetOf(inside)
            var frontier = listOf(inside)
            while (frontier.isNotEmpty()) {
                frontier.firstNotNullOfOrNull { byBox[it]?.get(name) }?.let { return it }
                frontier = frontier.flatMap { it.parents }.filter { seen.add(it) }
            }
            return null
        }

        /** Not infinite and a number, asked of the bits: a compiler may assume that nothing else ever happens, and fold `isnan` away. */
        private const val FINE = """
bool N_fine(vec2 q) {
    uvec2 b = floatBitsToUint(q) & 0x7f800000u;
    return b.x != 0x7f800000u && b.y != 0x7f800000u;
}
mat2 N_outer(vec2 a, vec2 b) { return mat2(a * b.x, a * b.y); }
"""

        /** The spline of a [DensityTransport]: the same with slopes as without, so it is written once. */
        private const val ORIGIN = """
// Where the light that lands at q came from, and how that changes with q: across, both, down. The numbers are at o + 2, as below.
vec2 N_origin(vec2 q, int o, inout vec3 h) {
    int wide = int(N_k(o + 3));
    vec2 to = vec2(N_k(o + 7), N_k(o + 8));
    vec2 inv = vec2(N_k(o + 3), N_k(o + 4)) / to;
    vec2 scale = vec2(N_k(o + 5), N_k(o + 6)) / to;
    vec2 g = q * inv - 0.5;
    vec2 cell = clamp(floor(g), vec2(-1.0), vec2(N_k(o + 3), N_k(o + 4)) - 1.0);
    vec2 t = g - cell;
    vec2 s = 1.0 - t;
    // cubic B-splines over four pixels, and their slopes and curvatures over the three steps between them
    vec4 wx = vec4(s.x * s.x * s.x, 4.0 - 6.0 * t.x * t.x + 3.0 * t.x * t.x * t.x, 4.0 - 6.0 * s.x * s.x + 3.0 * s.x * s.x * s.x, t.x * t.x * t.x) / 6.0;
    vec4 wy = vec4(s.y * s.y * s.y, 4.0 - 6.0 * t.y * t.y + 3.0 * t.y * t.y * t.y, 4.0 - 6.0 * s.y * s.y + 3.0 * s.y * s.y * s.y, t.y * t.y * t.y) / 6.0;
    vec3 ax = vec3(0.5 * s.x * s.x, 0.5 + t.x * s.x, 0.5 * t.x * t.x);
    vec3 ay = vec3(0.5 * s.y * s.y, 0.5 + t.y * s.y, 0.5 * t.y * t.y);
    vec3 bx = vec3(-s.x, 1.0 - 2.0 * t.x, t.x);
    vec3 by = vec3(-s.y, 1.0 - 2.0 * t.y, t.y);
    int row = int(N_k(o + 2)) + 2 * (int(cell.x) + 1 + (int(cell.y) + 1) * (wide + 4));
    vec2 u = vec2(0.0);
    h = vec3(0.0);
    for (int j = 0; j < 4; j++) {
        vec3 across = vec3(N_k(row), N_k(row + 2), N_k(row + 4));
        u.x += wy[j] * dot(ax, across);
        h.x += wy[j] * dot(bx, across);
        if (j < 3) {
            vec4 down = vec4(N_k(row + 1), N_k(row + 3), N_k(row + 5), N_k(row + 7));
            u.y += ay[j] * dot(wx, down);
            h.y += ay[j] * dot(ax, vec3(down.y - down.x, down.z - down.y, down.w - down.z));
            h.z += by[j] * dot(wx, down);
        }
        row += 2 * (wide + 4);
    }
    h = h * vec3(inv.x * inv.x, inv.x * inv.y, inv.y * inv.y) + vec3(scale.x, 0.0, scale.y);
    return scale * q + u * inv;
}
"""

        /** Which triangle a place is in: the same with slopes as without, so it is written once. */
        private const val TRIANGLE = """
vec2 N_corner(int from, int triangle, int which) {
    int i = from + 2 * int(N_k(triangle + which));
    return vec2(N_k(i), N_k(i + 1));
}
// Where the first triangle around p is written, or -1, and how far along its two sides p is. The numbers are at o, as below.
int N_triangle(vec2 p, int o, out vec2 along) {
    along = vec2(0.0);
    int from = int(N_k(o + 1));
    int columns = int(N_k(o + 5));
    int rows = int(N_k(o + 6));
    vec2 g = (p - vec2(N_k(o + 7), N_k(o + 8))) * vec2(N_k(o + 9), N_k(o + 10));
    if (!N_fine(g)) return -1;
    int square = int(N_k(o + 3)) + int(clamp(g.y, 0.0, float(rows - 1))) * columns + int(clamp(g.x, 0.0, float(columns - 1)));
    int first = int(N_k(square));
    int last = min(int(N_k(square + 1)), first + 4096); // so the loop ends whatever the buffer holds
    int best = -1;
    float most = -1.0E30;
    for (int e = first; e < last; e++) {
        int t = int(N_k(o)) + 3 * int(N_k(int(N_k(o + 4)) + e));
        vec2 a = N_corner(from, t, 0);
        vec2 b = N_corner(from, t, 1) - a;
        vec2 c = N_corner(from, t, 2) - a;
        vec2 q = p - a;
        float area = b.x * c.y - c.x * b.y;
        if (area == 0.0) continue;
        vec2 s = vec2(q.x * c.y - c.x * q.y, b.x * q.y - q.x * b.y) / area;
        float inside = min(min(s.x, s.y), 1.0 - s.x - s.y);
        // on an edge, rounding can put p outside the triangles on both sides of it
        float slack = 1.0E-5 + N_k(o + 11) * (length(b) + length(c)) / abs(area);
        if (inside > max(most, -slack)) {
            best = t;
            most = inside;
            along = s;
        }
        if (inside >= 0.0) break;
    }
    return best;
}
"""

        /** One function for each kind of step, and the loop. Parts between `d` marks are about slopes. */
        private const val STEPS = """
// m * p + t
bool N_affine(inout vec2 p/*d*/, inout mat2 d/*.*/, int o) {
    mat2 m = mat2(N_k(o), N_k(o + 1), N_k(o + 2), N_k(o + 3));
    p = m * p + vec2(N_k(o + 4), N_k(o + 5));
    /*d*/d = m * d;/*.*/
    return true;
}
// nine numbers, a row at a time
bool N_homography(inout vec2 p/*d*/, inout mat2 d/*.*/, int o) {
    vec2 h = vec2(N_k(o + 6), N_k(o + 7));
    float w = dot(h, p) + N_k(o + 8);
    if (w == 0.0) return false;
    mat2 m = mat2(N_k(o), N_k(o + 3), N_k(o + 1), N_k(o + 4));
    p = (m * p + vec2(N_k(o + 2), N_k(o + 5))) / w;
    /*d*/d = (m * d - N_outer(p, h * d)) / w;/*.*/
    return N_fine(p);
}
// ink (4), centre (2), radius squared, negative on the way back, radius
bool N_drop(inout vec2 p/*d*/, inout mat2 d/*.*/, int o) {
    vec2 c = vec2(N_k(o + 4), N_k(o + 5));
    float s = N_k(o + 6);
    vec2 q = p - c;
    float d2 = dot(q, q);
    if (d2 + s <= 0.0) return false; // new ink: there was nothing here before
    if (d2 < 1.0E-18) {
        p = c + vec2(N_k(o + 7), 0.0);
        return true;
    }
    float g = sqrt((d2 + s) / d2);
    p = c + q * g;
    /*d*/d = g * d - N_outer(q, q * d) * (s / (d2 * d2 * g));/*.*/
    return true;
}
// direction (2), how far, width, where the tine runs
bool N_tine(inout vec2 p/*d*/, inout mat2 d/*.*/, int o) {
    vec2 m = vec2(N_k(o), N_k(o + 1));
    vec2 n = vec2(-m.y, m.x);
    float u = (dot(n, p) - N_k(o + 4)) / N_k(o + 3);
    float w = 1.0 + u * u;
    p += m * (N_k(o + 2) / w);
    /*d*/d += N_outer(m, n * d) * (-2.0 * N_k(o + 2) * u / (N_k(o + 3) * w * w));/*.*/
    return true;
}
// direction (2), how far, spacing, where a tine runs, 2 sinh(pi width / spacing) squared
bool N_comb(inout vec2 p/*d*/, inout mat2 d/*.*/, int o) {
    vec2 m = vec2(N_k(o), N_k(o + 1));
    vec2 n = vec2(-m.y, m.x);
    float gap = N_k(o + 3);
    float less = N_k(o + 5);
    float v = (dot(n, p) - N_k(o + 4)) / gap;
    float a = 3.14159265 * (v - floor(v + 0.5));
    float s = sin(a);
    float c = cos(a);
    float w = less + 2.0 * s * s;
    float f = N_k(o + 2) * (less / w);
    p += m * (f * c * c);
    /*d*/d += N_outer(m, n * d) * (-f * ((less + 2.0) / w) * s * c * (6.28318531 / gap));/*.*/
    return true;
}
// sway (2), across over length (2), phase in turns
bool N_wave(inout vec2 p/*d*/, inout mat2 d/*.*/, int o) {
    vec2 shift = vec2(N_k(o), N_k(o + 1));
    vec2 n = vec2(N_k(o + 2), N_k(o + 3));
    float a = 6.28318531 * fract(dot(n, p) + N_k(o + 4));
    p += shift * sin(a);
    /*d*/d += N_outer(shift, n * d) * (6.28318531 * cos(a));/*.*/
    return true;
}
// centre (2), angle, 1 / radius squared
bool N_swirl(inout vec2 p/*d*/, inout mat2 d/*.*/, int o) {
    vec2 q = p - vec2(N_k(o), N_k(o + 1));
    float inv = N_k(o + 3);
    float e = dot(q, q) * inv;
    if (e > 30.0) return true;
    float a = N_k(o + 2) * exp(-e);
    float s = sin(a);
    float c = cos(a);
    mat2 turn = mat2(c, s, -s, c);
    vec2 r = turn * q;
    p += r - q;
    /*d*/d = turn * d + N_outer(vec2(-r.y, r.x), q * d) * (-2.0 * a * inv);/*.*/
    return true;
}
// centre (2), radius, angle on the circle, width
bool N_ring(inout vec2 p/*d*/, inout mat2 d/*.*/, int o) {
    vec2 q = p - vec2(N_k(o), N_k(o + 1));
    float l = length(q);
    float u = (l - N_k(o + 2)) / N_k(o + 4);
    float fall = 1.0 / (1.0 + u * u);
    float a = N_k(o + 3) * fall;
    float s = sin(a);
    float c = cos(a);
    mat2 turn = mat2(c, s, -s, c);
    vec2 r = turn * q;
    p += r - q;
    /*d*/d = turn * d + N_outer(vec2(-r.y, r.x), q * d) * (-2.0 * a * fall * u / (N_k(o + 4) * max(l, 1.0E-12)));/*.*/
    return true;
}
// how many edges, then the way out (2), how far out and the weight of each
bool N_fan(inout vec2 p/*d*/, inout mat2 d/*.*/, int o) {
    int edges = int(N_k(o));
    vec2 g = vec2(0.0);
    /*d*/mat2 slope = mat2(0.0);/*.*/
    for (int i = 0; i < edges; i++) {
        int e = o + 1 + 4 * i;
        vec2 n = vec2(N_k(e), N_k(e + 1));
        float s = N_k(e + 2) - dot(n, p);
        if (s <= 0.0) return false; // outside the polygon
        g += n * (N_k(e + 3) / s);
        /*d*/slope += N_outer(n, n) * (N_k(e + 3) / (s * s));/*.*/
    }
    float g2 = dot(g, g);
    if (g2 == 0.0) return false;
    float turn = atan(g.y, g.x);
    p = vec2(turn < 0.0 ? turn + 6.28318531 : turn, -0.5 * log(g2));
    /*d*/d = mat2(-g.y, -g.x, g.x, -g.y) * (slope * d) / g2;/*.*/
    return true;
}
// how far along the light is before and after, where its grid is, the grid's size (2), the source's (2), the target's (2)
bool N_transport(inout vec2 p/*d*/, inout mat2 d/*.*/, int o) {
    float a = N_k(o);
    float b = N_k(o + 1);
    vec2 from = vec2(N_k(o + 5), N_k(o + 6));
    vec2 to = vec2(N_k(o + 7), N_k(o + 8));
    vec2 size = mix(from, to, a);
    vec2 over = abs(p / size - 0.5);
    if (!(max(over.x, over.y) <= 0.500001)) return false; // outside the picture
    p = clamp(p, vec2(0.0), size);
    // q is the place where the light lands: look for the one that is at p now
    vec2 q = p / size * to;
    vec3 h;
    vec2 s = N_origin(q, o, h);
    vec2 e = p - mix(s, q, a);
    float far = dot(e, e);
    float near = 1.0E-14 * dot(size, size);
    for (int i = 0; i < 40 && far > near; i++) {
        vec3 m = (1.0 - a) * h + vec3(a, 0.0, a);
        vec2 go = vec2(m.z * e.x - m.y * e.y, m.x * e.y - m.y * e.x) / (m.x * m.z - m.y * m.y);
        bool better = false;
        for (int k = 0; k < 12 && !better; k++) {
            vec2 q1 = clamp(q + go, vec2(0.0), to);
            vec3 h1;
            vec2 s1 = N_origin(q1, o, h1);
            vec2 e1 = p - mix(s1, q1, a);
            if (dot(e1, e1) < far) {
                q = q1;
                h = h1;
                s = s1;
                e = e1;
                far = dot(e1, e1);
                better = true;
            }
            go *= 0.5;
        }
        if (!better) break;
    }
    p = mix(s, q, b);
    /*d*/vec3 m = (1.0 - a) * h + vec3(a, 0.0, a);
    vec3 n = (1.0 - b) * h + vec3(b, 0.0, b);
    vec2 scale = from / to;
    float det = max(m.x * m.z - m.y * m.y, 1.0E-4 * scale.x * scale.y);
    d = mat2(n.x, n.y, n.y, n.z) * (mat2(m.z, -m.y, -m.y, m.x) * d) / det;/*.*/
    return true;
}
// where the triangles are, their corners now and afterwards, where each square's triangles start and where they are listed; how many
// squares there are (2), the corner of the first (2), how many to a unit (2), and how far off a float can be
bool N_mesh(inout vec2 p/*d*/, inout mat2 d/*.*/, int o) {
    vec2 s;
    int t = N_triangle(p, o, s);
    if (t < 0) return false; // outside the mesh
    int to = int(N_k(o + 2));
    vec2 u = N_corner(to, t, 0);
    mat2 sides = mat2(N_corner(to, t, 1) - u, N_corner(to, t, 2) - u);
    p = u + sides * s;
    /*d*/int from = int(N_k(o + 1));
    vec2 a = N_corner(from, t, 0);
    vec2 b = N_corner(from, t, 1) - a;
    vec2 c = N_corner(from, t, 2) - a;
    d = sides * (mat2(c.y, -b.y, -c.x, b.x) * d) / (b.x * c.y - c.x * b.y);/*.*/
    return true;
}
bool N_nothing(inout vec2 p/*d*/, inout mat2 d/*.*/, int o) { return false; }
bool N_same(inout vec2 p/*d*/, inout mat2 d/*.*/, int o) { return true; }
bool N_step(inout vec2 p/*d*/, inout mat2 d/*.*/, int kind, int o) {
    switch (kind) {
/*cases*/
        default: return false;
    }
}
// where the steps after the group at `at` begin, if p is outside its box, and otherwise the first step inside it
int N_group(vec2 p, int at/*d*/, mat2 d/*.*/) {
    bool outside = p.x < N_k(at + 2) || p.y < N_k(at + 3) || p.x > N_k(at + 4) || p.y > N_k(at + 5);
    return max(outside ? int(N_k(at + 6)) : int(N_k(at + 1)), at + 7);
}
bool N_run(inout vec2 p/*d*/, inout mat2 d/*.*/, int list) {
    int at = int(N_k(list));
    int end = int(N_k(list + 1));
    if (at < 0) return false;
    while (at < end) {
        int kind = int(N_k(at));
        if (kind == 0) {
            at = N_group(p, at/*d*/, d/*.*/);
            continue;
        }
        if (!N_step(p/*d*/, d/*.*/, kind, at + 2)) return false;
        at = max(int(N_k(at + 1)), at + 2); // always onwards, so the loop ends whatever the buffer holds
    }
    return true;
}
bool N_pull(inout vec2 p/*d*/, inout mat2 d/*.*/) { return N_run(p/*d*/, d/*.*/, 0); }
bool N_push(inout vec2 p/*d*/, inout mat2 d/*.*/) { return N_run(p/*d*/, d/*.*/, 2); }
"""

        /** The walk back through a marbling bath, picking up the ink on the way. */
        private const val INK = """
// How much of the pixel is inside the ink at o, from -1 or less, all, to 1 or more, none.
float N_outside(vec2 p, mat2 d, int kind, int o) {
    if (kind == 3) {
        if (N_k(o + 6) > 0.0) return 1.0;
        vec2 q = p - vec2(N_k(o + 4), N_k(o + 5));
        float l = length(q);
        return 2.0 * (l - N_k(o + 7)) / max(length(q / max(l, 1.0E-20) * d), 1.0E-20);
    }
    // a filled line: its box (4), how many strips, where each strip's edges are, the edges
    float wide = max(length(d[0]), length(d[1]));
    if (p.x < N_k(o + 4) - wide || p.y < N_k(o + 5) - wide || p.x > N_k(o + 6) + wide || p.y > N_k(o + 7) + wide) return 1.0;
    int strips = int(N_k(o + 8));
    int strip = clamp(int((p.y - N_k(o + 5)) / max(N_k(o + 7) - N_k(o + 5), 1.0E-20) * float(strips)), 0, strips - 1);
    int last = int(N_k(o + 10 + strip));
    bool inside = false;
    float best = 1.0E30;
    vec2 near = vec2(1.0, 0.0);
    for (int e = int(N_k(o + 9 + strip)); e < last; e += 4) {
        vec2 a = vec2(N_k(e), N_k(e + 1));
        vec2 ab = vec2(N_k(e + 2), N_k(e + 3)) - a;
        vec2 ap = p - a;
        if ((ap.y < 0.0) != (ap.y < ab.y) && ap.x < ap.y / ab.y * ab.x) inside = !inside;
        vec2 away = ap - ab * clamp(dot(ap, ab) / max(dot(ab, ab), 1.0E-20), 0.0, 1.0);
        float l = dot(away, away);
        if (l < best) {
            best = l;
            near = away;
        }
    }
    float l = sqrt(best);
    return (inside ? -2.0 : 2.0) * l / max(length(near / max(l, 1.0E-20) * d), 1.0E-20);
}
vec4 N_ink(inout vec2 p, inout mat2 d) {
    vec4 ink = vec4(0.0);
    int at = int(N_k(0));
    int end = int(N_k(1));
    while (at < end) {
        int kind = int(N_k(at));
        if (kind == 0) {
            at = N_group(p, at, d);
            continue;
        }
        int o = at + 2;
        if (kind == 3 || kind == 9) {
            float cover = clamp(0.5 - 0.5 * N_outside(p, d, kind, o), 0.0, 1.0);
            ink += (1.0 - ink.a) * cover * vec4(N_k(o), N_k(o + 1), N_k(o + 2), 1.0);
            if (ink.a > 0.996) return vec4(ink.rgb / ink.a, 1.0);
            if (kind == 3 && cover > 0.0) {
                // what is left of the pixel is what lies just outside the rim
                vec2 c = vec2(N_k(o + 4), N_k(o + 5));
                vec2 q = p - c;
                float l = max(length(q), 1.0E-20);
                float rim = N_k(o + 7) + 0.25 * length(q / l * d);
                p = c + q * (max(l, rim) / l);
            }
        }
        if (!N_step(p, d, kind, o)) return vec4(ink.rgb, 1.0);
        at = max(int(N_k(at + 1)), at + 2); // always onwards, so the loop ends whatever the buffer holds
    }
    return ink;
}
"""
    }
}

/** The grids of numbers in [map], each once: first those that stay as they are, so that ones that change size do not move them. */
private fun gridsOf(map: PlaneMap): List<FloatArray> {
    val found = LinkedHashSet<FloatArray>()
    val moving = LinkedHashSet<FloatArray>()
    fun look(at: PlaneMap) {
        when (at) {
            is ShaderMap -> look(at.map)
            is PlaneMapSequence -> at.maps.forEach { look(it) }
            is Reversed -> look(at.map)
            is DensityTransport -> found += at.steps
            is DensityTransport.Part -> found += at.transport.steps
            is MeshMap -> {
                found += at.mesh.corners
                found += at.here.numbers
                moving += at.there.numbers
            }
            is MeshMap.Back -> look(at.map)
        }
    }
    look(map)
    return (found + moving).toList()
}

/**
 * Writes a map as steps: a kind, where the next step starts, and the step's own numbers.
 *
 * @param room how many floats of grids lie in the buffer before the steps.
 * @param places where each of those grids starts.
 */
private class StepWriter(val room: Int, val places: Map<FloatArray, Int>, val closure: (String) -> Int) {
    private var k = FloatArray(1024)
    private var size = FIRST

    /** Where in the buffer the next number goes. */
    val here get() = room + size
    var steps = 0
        private set

    private fun add(v: Double) {
        if (size == k.size) k = k.copyOf(size * 2)
        k[size++] = v.toFloat()
    }

    private inline fun step(kind: Int, numbers: () -> Unit) {
        val at = size
        add(kind.toDouble())
        add(0.0)
        numbers()
        k[at + 1] = here.toFloat()
        steps++
    }

    private fun step(kind: Int, vararg numbers: Double) = step(kind) { for (v in numbers) add(v) }

    /** Forget everything from [to] on. */
    fun cut(to: Int) { size = to - room }

    fun finish(from: Int, middle: Int, again: Int, end: Int): FloatArray {
        k[0] = from.toFloat()
        k[1] = middle.toFloat()
        k[2] = again.toFloat()
        k[3] = end.toFloat()
        return k.copyOf(size)
    }

    /** What is inside only has an effect within the box, so a point outside goes straight to what follows. */
    private inline fun within(x0: Double, y0: Double, x1: Double, y1: Double, inside: () -> Unit) {
        val at = size
        for (v in doubleArrayOf(GROUP.toDouble(), 0.0, x0, y0, x1, y1, 0.0)) add(v)
        k[at + 1] = here.toFloat()
        inside()
        k[at + 6] = here.toFloat()
    }

    fun put(map: PlaneMap, forwards: Boolean) {
        val way = if (forwards) 1.0 else -1.0
        fun all(maps: List<PlaneMap>) { for (m in if (forwards) maps else maps.asReversed()) put(m, forwards) }
        when (map) {
            is ShaderMap -> put(map.map, forwards)
            is PlaneMapSequence -> all(map.maps)
            is MarblingSequence -> all(ArrayList(map.maps))
            is Reversed -> put(map.map, !forwards)
            is GpuMap -> {
                val f = (if (forwards) map.forwards else map.backwards) ?: throw UnsupportedOperationException(
                    if (forwards) "this map only runs backwards"
                    else "a shader has to run a map backwards, from a pixel to where it came from: give gpuMap or gpuComplexMap an `inverse`"
                )
                val record = traced(2, f)
                step(CLOSURE + closure(record.shape), *record.values)
            }
            is Affine2D ->
                if (!forwards && map.determinant() == 0.0) step(NOTHING)
                else if (forwards) step(AFFINE, map.a, map.b, map.c, map.d, map.e, map.f)
                else map.determinant().let { det ->
                    step(
                        AFFINE, map.d / det, -map.b / det, -map.c / det, map.a / det,
                        (map.c * map.f - map.d * map.e) / det, (map.b * map.e - map.a * map.f) / det,
                    )
                }
            is Homography -> {
                val m = if (forwards) map.m else map.adjugate()
                // only its direction matters, so keep it a size that floats like
                val size = sqrt(m.sumOf { it * it })
                if (size == 0.0) step(NOTHING) else step(HOMOGRAPHY, *DoubleArray(9) { m[it] / size })
            }
            is Drop -> {
                val c = map.color
                step(
                    DROP, c.x.toDouble(), c.y.toDouble(), c.z.toDouble(), c.w.toDouble(), map.center.x.toDouble(), map.center.y.toDouble(),
                    way * map.radius * map.radius, map.radius,
                )
            }
            is Comb -> comb(map, way)
            is Wave -> {
                val s = map.shift
                val length = hypot(s.x.toDouble(), s.y.toDouble()) * map.length
                if (length > 0.0) step(WAVE, way * s.x, way * s.y, -s.y / length, s.x / length, map.phase - floor(map.phase))
            }
            is Swirl -> swirl(map, way)
            is RingTine -> step(RING, map.center.x.toDouble(), map.center.y.toDouble(), map.radius, way * map.shift / map.radius, map.width)
            is Stylus -> if (map.swirls.isNotEmpty()) within(map.x0, map.y0, map.x1, map.y1) {
                val order = if (forwards) map.swirls else map.swirls.asReversed()
                // beyond this a swirl does nothing at all, so a few at a time can be passed over
                val reach = sqrt(30.0) * map.radius * (1 + 1e-5)
                for (few in order.chunked(8)) within(
                    few.minOf { it.center.x } - reach, few.minOf { it.center.y } - reach,
                    few.maxOf { it.center.x } + reach, few.maxOf { it.center.y } + reach,
                ) { for (s in few) swirl(s, way) }
            }
            is InkShape -> if (!forwards) step(SHAPE) { shape(map) }
            is LpFanMap -> {
                if (forwards) throw UnsupportedOperationException("a shader can run an LpFanMap backwards only")
                val fan = map.polygon
                step(FAN) {
                    add(fan.edgeCount.toDouble())
                    for (i in 0 until fan.edgeCount) for (v in doubleArrayOf(fan.normalX[i], fan.normalY[i], fan.bound[i], map.weights[i])) add(v)
                }
            }
            is DensityTransport -> transport(map, if (forwards) 0.0 else 1.0, if (forwards) 1.0 else 0.0)
            is DensityTransport.Part -> if (forwards) transport(map.transport, map.before, map.after) else transport(map.transport, map.after, map.before)
            is MeshMap -> if (forwards) mesh(map, map.here, map.there) else mesh(map, map.there, map.here)
            is MeshMap.Back -> put(map.map, !forwards)
            else -> throw UnsupportedOperationException(
                "a shader cannot run this map, because Kotlin cannot see into its code. Write planeMap { } as gpuMap { }, and complexMap { } as gpuComplexMap { }"
            )
        }
    }

    private fun comb(map: Comb, way: Double) {
        val length = hypot(map.shift.x.toDouble(), map.shift.y.toDouble())
        if (length == 0.0) return
        val mx = map.shift.x / length
        val my = map.shift.y / length
        val origin = -my * map.through.x + mx * map.through.y
        val gap = map.spacing
        if (gap == null) return step(TINE, mx, my, way * length, map.width, origin)
        val less = 2 * sinh(min(PI * map.width / gap, 30.0)).let { it * it }
        step(COMB, mx, my, way * length, gap, origin - gap * floor(origin / gap), less)
    }

    /** From where light is after a fraction [a] of its way to where it is after [b]. */
    private fun transport(map: DensityTransport, a: Double, b: Double) = step(
        TRANSPORT, a, b, places.getValue(map.steps).toDouble(), map.width.toDouble(), map.height.toDouble(),
        map.fromWidth, map.fromHeight, map.toWidth, map.toHeight,
    )

    /** From the triangle a place is in, with its corners as [from] has them, to where [to] has them. */
    private fun mesh(map: MeshMap, from: TriangleFinder, to: TriangleFinder) {
        val start = places.getValue(from.numbers)
        val squares = start + 2 * from.x.size
        step(
            MESH, places.getValue(map.mesh.corners).toDouble(), start.toDouble(), places.getValue(to.numbers).toDouble(),
            squares.toDouble(), (squares + from.columns * from.rows + 1).toDouble(), from.columns.toDouble(), from.rows.toDouble(),
            from.x0, from.y0, from.columns / from.wide, from.rows / from.tall, from.reach / (1 shl 22),
        )
    }

    private fun swirl(map: Swirl, way: Double) =
        step(SWIRL, map.center.x.toDouble(), map.center.y.toDouble(), way * map.angle, 1 / (map.radius * map.radius))

    /** The edges of a filled line, listed again for each of a stack of strips so that a pixel looks only at those beside it. */
    private fun shape(map: InkShape) {
        val c = map.color
        for (v in floatArrayOf(c.x, c.y, c.z, c.w)) add(v.toDouble())
        val start = here
        val local = shapes.getOrPut(FLineContentKey.of(map.line)) {
            val inside = Inside(map.line)
            val b = inside.bounds
            val n = (inside.edges.size / 8).coerceIn(1, 400)
            val margin = 0.5 * b.h / n
            val strips = (0 until n).map { i ->
                val y = b.y + b.h * i / n
                inside.edges.filter { min(it[1], it[3]) <= y + b.h / n + margin && max(it[1], it[3]) >= y - margin }
            }
            val at = strips.runningFold(5 + n + 1) { sum, s -> sum + 4 * s.size }
            Outline(doubleArrayOf(b.x, b.y, b.x + b.w, b.y + b.h, n.toDouble()), at, strips.flatten())
        }
        for (v in local.head) add(v)
        for (v in local.at) add((start + v).toDouble())
        for (e in local.edges) for (v in e) add(v)
    }

    private class Outline(val head: DoubleArray, val at: List<Int>, val edges: List<DoubleArray>)

    companion object {
        /** Where the steps begin, after the ends of the two lists. */
        const val FIRST = 4
        private const val GROUP = 0
        private const val AFFINE = 1
        private const val HOMOGRAPHY = 2
        private const val DROP = 3
        private const val TINE = 4
        private const val COMB = 5
        private const val WAVE = 6
        private const val SWIRL = 7
        private const val RING = 8
        private const val SHAPE = 9
        private const val FAN = 10
        private const val NOTHING = 11
        private const val TRANSPORT = 12
        private const val MESH = 13

        /** Closures are numbered from here. */
        const val CLOSURE = 16

        /** The GLSL function for each kind of step. An [InkShape] moves nothing. */
        val KINDS = mapOf(
            AFFINE to "affine", HOMOGRAPHY to "homography", DROP to "drop", TINE to "tine", COMB to "comb", WAVE to "wave", SWIRL to "swirl",
            RING to "ring", SHAPE to "same", FAN to "fan", NOTHING to "nothing",
            TRANSPORT to "transport", MESH to "mesh",
        )

        /** Outlines already cut into strips, by what the line looks like. */
        private val shapes = object : LinkedHashMap<Long, Outline>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: Map.Entry<Long, Outline>) = size > 64
        }
    }
}

/**
 * This box's map called [name], made the first time and the same one after that. [map] runs again in every frame, so numbers it
 * reads can move, and steps can be added to it, without the shader being compiled again.
 *
 * What comes back is a [PlaneMap] itself: `line.through(warp)` bends lines with the map the pixels are drawn with.
 *
 * Shaders in this box and the ones beneath it can `#include "maps/<name>"`, which defines:
 *
 * - `bool <name>_pull(inout vec2 p)`: moves `p` back to where it came from. False where nothing lands, and `p` then means nothing.
 * - `bool <name>_pull(inout vec2 p, inout mat2 d)`: and carries `d` with it, whose columns are how `p` changes from one pixel to the
 *   next: `mat2(dFdx(p), dFdy(p))`. Hand them to `textureGrad` to filter the parts of the picture that shrink.
 * - `bool <name>_push(inout vec2 p)`, and with `d`: the way forwards, for moving vertices. False if the map has no way forwards.
 * - `vec4 <name>_ink(inout vec2 p, inout mat2 d)`: the way back through a marbling bath. It returns the ink over the pixel, with
 *   smooth edges, and how much of the pixel that covers. The rest is whatever lay at `p` before the bath began.
 *
 * @param capacity how many floats the buffer holds to begin with. It grows when a map needs more. A drop, a comb or a swirl takes about ten.
 * @param binding the buffer's binding in descriptor set 0. Give a second map used by the same shader another.
 */
fun Box.mapHere(name: String, capacity: Int = 65536, binding: Int = 57, map: () -> PlaneMap): ShaderMap =
    ShaderMap.here(this, name, capacity, binding, map)

/** The text of `#include "maps/<name>"` for a shader of [inside]; called by the shader include resolver. */
internal fun mapsIncludeSource(inside: Box, name: String): String {
    val key = name.removeSuffix(".glsl")
    val map = ShaderMap.find(inside, key) ?: throw IllegalStateException(
        "#include \"maps/$key\": there is no map called '$key' in this box or above it. Run mapHere(\"$key\") { … } in a box above first."
    )
    return map.sourceFor(inside)
}

/** An include with the same functions, for a map called [name] that no box has made yet. Null when there is one, or could never be. */
internal fun missingMapSource(inside: Box, name: String): String? {
    val key = name.removeSuffix(".glsl")
    if (!ShaderMap.NAME.matches(key) || ShaderMap.find(inside, key) != null) return null
    return ShaderMap(key, null, 4, 57) { planeMap { it } }.glsl()
}

/** The buffer called [name] in a shader of [inside], when it belongs to a map's include. */
internal fun mapsBufferFor(inside: Box, name: String, renderer: () -> Renderer): BufferParameters? =
    if (!name.startsWith("maps_")) null else ShaderMap.find(inside, name.removePrefix("maps_"))?.bufferFor(renderer())
