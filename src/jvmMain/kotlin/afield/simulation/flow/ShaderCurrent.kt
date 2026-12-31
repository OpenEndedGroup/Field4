@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.simulation.flow

import afield.document.graph.Box
import afield.graphics.closures.Named
import afield.graphics.closures.Piece
import afield.graphics.closures.RecordBuffer
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.BufferParameters
import afield.runtime.lifecycle.LedgerSlot
import afield.runtime.lifecycle.LifecycleLedger
import afield.runtime.lifecycle.ReleasePolicy
import afield.runtime.lifecycle.RunScope

/**
 * A [Current] for a shader to use: [currentHere] in a box, and `#include "currents/<name>"` in a shader beneath it.
 *
 * Its eddies are in a buffer that is written before a frame whenever they have changed, so the flow can be a different one every frame,
 * with any number of eddies, and the shader is never compiled again.
 */
class ShaderCurrent internal constructor(
    /** What its include and its GLSL functions are called after. */
    val name: String,
    private val owner: Box?,
    /** The buffer's binding in descriptor set 0. Give a second current used by the same shader another. */
    val binding: Int,
    private var block: () -> Current,
) {
    private var latest = Current(emptyList())
    private var failure: String? = null
    internal val records = RecordBuffer(PREFIX + name, 4096, { pack(Current(emptyList())) }) { frame(it) }

    /** The current as it is now. This runs the block given to [currentHere], as each frame does. */
    val current: Current get() = synchronized(this) { block().also { latest = it } }

    internal fun use(next: () -> Current) = synchronized(this) {
        latest = next()
        block = next
    }

    private fun frame(renderer: Renderer) {
        val now = try {
            current.also { failure = null }
        } catch (e: Exception) {
            // Say so once, and keep the last one that worked.
            val message = "currentHere($name): ${e.message ?: e}"
            if (failure != message) owner?.displayError(message)
            failure = message
            synchronized(this) { latest }
        }
        records.write(renderer, listOf(Piece(now, pack(now))))
    }

    /** What `#include "currents/<name>"` becomes. */
    fun glsl(): String = buildString {
        append("#ifndef CURRENTS_$name\n#define CURRENTS_$name\n")
        append(records.glsl(name, binding))
        append(FUNCTIONS.replace("N_", "${name}_"))
        append("#endif\n")
    }

    override fun toString() = "$name: $latest"

    internal companion object {
        const val PREFIX = "currents_"

        /** Floats before the grid: how many eddies, the drift, the grid's corner, square and size, and where the eddies begin. */
        const val HEADER = 9

        private val all = Named<ShaderCurrent>()

        private val FUNCTIONS = """int N_count() { return int(N_k(0)); }
// centre, radius, and the strength that multiplies the kernel
vec4 N_eddy(int i) { int at = int(N_k(8)) + 4 * i; return vec4(N_k(at), N_k(at + 1), N_k(at + 2), N_k(at + 3)); }
// the velocity at p, how it changes around p, and the stream function
void N_sample(vec2 p, out vec2 velocity, out mat2 gradient, out float stream) {
    velocity = vec2(N_k(1), N_k(2));
    gradient = mat2(0.0);
    stream = velocity.x * p.y - velocity.y * p.x;
    ivec2 size = ivec2(int(N_k(6)), int(N_k(7)));
    vec2 q = floor((p - vec2(N_k(3), N_k(4))) / N_k(5));
    if (q.x < 0.0 || q.y < 0.0 || q.x >= float(size.x) || q.y >= float(size.y)) return;
    int cell = $HEADER + int(q.y) * size.x + int(q.x);
    int end = int(N_k(cell + 1));
    for (int n = int(N_k(cell)); n < end; n++) {
        vec4 e = N_eddy(int(N_k(n)));
        vec2 y = (p - e.xy) / e.z;
        float r2 = dot(y, y);
        if (r2 >= 1.0) continue;
        float r = sqrt(r2), near = 1.0 - r, near4 = near * near * near * near;
        float a = -56.0 * near4 * near * (5.0 * r + 1.0), b = 1680.0 * near4;
        velocity += e.w * e.z * a * vec2(y.y, -y.x);
        gradient += e.w * mat2(b * y.x * y.y, -a - b * y.x * y.x, a + b * y.y * y.y, -b * y.x * y.y);
        stream += e.w * e.z * e.z * near4 * near * near * (35.0 * r2 + 18.0 * r + 3.0);
    }
}
vec2 N_velocity(vec2 p) { vec2 v; mat2 g; float s; N_sample(p, v, g, s); return v; }
mat2 N_gradient(vec2 p) { vec2 v; mat2 g; float s; N_sample(p, v, g, s); return g; }
float N_vorticity(vec2 p) { mat2 g = N_gradient(p); return g[0][1] - g[1][0]; }
float N_stream(vec2 p) { vec2 v; mat2 g; float s; N_sample(p, v, g, s); return s; }
// where the flow takes p in a short time, by the classical Runge-Kutta step; a negative time goes back
vec2 N_carry(vec2 p, float seconds) {
    vec2 a = N_velocity(p);
    vec2 b = N_velocity(p + a * seconds * 0.5);
    vec2 c = N_velocity(p + b * seconds * 0.5);
    vec2 d = N_velocity(p + c * seconds);
    return p + (a + 2.0 * b + 2.0 * c + d) * seconds / 6.0;
}
"""

        /** The numbers the include reads. */
        fun pack(current: Current): FloatArray {
            val grid = current.grid
            val lists = HEADER + grid.starts.size
            val eddies = lists + grid.items.size
            val out = FloatArray(eddies + 4 * current.eddies.size)
            [
                current.eddies.size, current.drift.x, current.drift.y, grid.x0, grid.y0, grid.cell, grid.nx, grid.ny, eddies,
            ].forEachIndexed { i, v -> out[i] = v.toFloat() }
            grid.starts.forEachIndexed { i, v -> out[HEADER + i] = (lists + v).toFloat() }
            grid.items.forEachIndexed { i, v -> out[lists + i] = v.toFloat() }
            current.eddies.forEachIndexed { i, e ->
                out[eddies + 4 * i] = e.x.toFloat()
                out[eddies + 4 * i + 1] = e.y.toFloat()
                out[eddies + 4 * i + 2] = e.radius.toFloat()
                out[eddies + 4 * i + 3] = e.strength.toFloat()
            }
            return out
        }

        /** The current called [name] in [inside] or the nearest box above it. */
        fun find(inside: Box, name: String): ShaderCurrent? = all.find(inside, name)

        fun here(box: Box, name: String, binding: Int, block: () -> Current): ShaderCurrent {
            val current = all.put(box, name) { old ->
                val same = old?.takeIf { it.binding == binding } ?: ShaderCurrent(name, box, binding, block)
                same.use(block)
                if (old !== same) old?.records?.retire()
                same
            }
            // As for a palette of pigments: running the box again or stopping it leaves the current, and deleting it does not.
            LifecycleLedger.claim(
                "currents", name, slot = LedgerSlot(box, PREFIX + name), owner = box, scope = RunScope.currentFor(box),
                policy = ReleasePolicy.KEYED, release = {
                    all.remove(box, name, current)
                    current.records.retire()
                },
            )
            return current
        }
    }
}

/**
 * This box's current called [name], for shaders. [current] runs again before every frame, so the flow can be dragged, redrawn or
 * animated while a shader uses it.
 *
 * ```kotlin
 * currentHere("river") { river } // `river` is a var that something else assigns
 * ```
 *
 * Shaders in this box and the boxes beneath can `#include "currents/<name>"`, which defines:
 *
 * - `vec2 <name>_velocity(vec2 p)`: which way the flow moves at `p` and how fast, in units a second.
 * - `vec2 <name>_carry(vec2 p, float seconds)`: where it takes `p` in a short time, or where `p` came from if `seconds` is below 0.
 * - `mat2 <name>_gradient(vec2 p)`: how the velocity changes, so that `gradient * d` is the difference a small step `d` makes.
 * - `float <name>_vorticity(vec2 p)`: how fast it spins, positive from x towards y.
 * - `float <name>_stream(vec2 p)`: the stream function, whose contours the flow runs along.
 * - `void <name>_sample(vec2 p, out vec2 velocity, out mat2 gradient, out float stream)`: all of those at the cost of one.
 * - `int <name>_count()` and `vec4 <name>_eddy(int i)`: the eddies, as centre, radius and [strength][Eddy.strength].
 *
 * A point asks only the eddies near it, whatever their number.
 *
 * The current lasts until this box is deleted, or makes another by the same name. Give the block the same [Current] object while
 * nothing has changed, and nothing is written to the GPU.
 *
 * @param binding the buffer's binding in descriptor set 0. Give a second current used by the same shader another.
 */
fun Box.currentHere(name: String, binding: Int = 59, current: () -> Current): ShaderCurrent = ShaderCurrent.here(this, name, binding, current)

/** The text of `#include "currents/<name>"` for a shader of [inside]; called by the shader include resolver. */
internal fun currentsIncludeSource(inside: Box, name: String): String {
    val key = name.removeSuffix(".glsl")
    val current = ShaderCurrent.find(inside, key) ?: throw IllegalStateException(
        "#include \"currents/$key\": there is no current called '$key' in this box or above it. Run currentHere(\"$key\") { … } in a box above first."
    )
    return current.glsl()
}

/** An include with the same functions, for a current called [name] that no box has made yet. Null when there is one, or could never be. */
internal fun missingCurrentSource(inside: Box, name: String): String? {
    val key = name.removeSuffix(".glsl")
    if (!Named.isName(key) || ShaderCurrent.find(inside, key) != null) return null
    return ShaderCurrent(key, null, 59) { Current(emptyList()) }.glsl()
}

/** The buffer called [name] in a shader of [inside], when it belongs to a current's include. */
internal fun currentsBufferFor(inside: Box, name: String, renderer: () -> Renderer): BufferParameters? =
    if (!name.startsWith(ShaderCurrent.PREFIX)) null
    else ShaderCurrent.find(inside, name.removePrefix(ShaderCurrent.PREFIX))?.records?.on(renderer())
