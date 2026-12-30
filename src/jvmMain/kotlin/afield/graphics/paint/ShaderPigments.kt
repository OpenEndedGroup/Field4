@file:afield.runtime.completion.CompletionCategory("Graphics")

package afield.graphics.paint

import afield.document.graph.Box
import afield.graphics.closures.GFloat
import afield.graphics.closures.GVec3
import afield.graphics.closures.Named
import afield.graphics.closures.PLACE
import afield.graphics.closures.Piece
import afield.graphics.closures.RecordBuffer
import afield.graphics.closures.Served
import afield.graphics.closures.div
import afield.graphics.closures.evaluate
import afield.graphics.closures.exp
import afield.graphics.closures.max
import afield.graphics.closures.minus
import afield.graphics.closures.plus
import afield.graphics.closures.recordOf
import afield.graphics.closures.select
import afield.graphics.closures.sqrt
import afield.graphics.closures.times
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.buffers.BufferParameters
import afield.math.linalg.Vec4
import afield.runtime.lifecycle.LedgerSlot
import afield.runtime.lifecycle.LifecycleLedger
import afield.runtime.lifecycle.ReleasePolicy
import afield.runtime.lifecycle.RunScope
import afield.runtime.lifecycle.Runloop

/**
 * Watercolour pigments outside the paint engine: the colour of paint dried on something, for a shader and for Kotlin.
 *
 * ```kotlin
 * pigmentsHere("paint") { [Watercolors.phthaloBlue, Watercolors.cadmiumYellow] }
 * // in a shader beneath: #include "pigments/paint"  …  vec3 light = paint_over(vec2(0.4, 1.2), vec3(0.9));
 *
 * val green = (Watercolors.phthaloBlue * 0.4 + Watercolors.cadmiumYellow * 1.2).over(Vec4(0.95f, 0.95f, 0.95f, 1f))
 * ```
 *
 * [LAYER] is the one definition of the calculation. Kotlin calls it, and the shader is given the GLSL it writes. The paint engine has
 * its own, `km_layer` in `aqueous.rs`; `ShaderPigmentsTest` and `ShaderPigmentsGpuSmoke` compare the three.
 */

/**
 * How much light comes back from a Kubelka–Munk layer, in one channel. The point is (absorption, scattering, what lies beneath),
 * the first two already times the amount of pigment, and the last a linear reflectance.
 *
 * The usual form divides by the scattering, and so needs a second formula for a dye, which has none. Multiplied through by it, there is
 * one: with `b = sqrt(k (k + 2 s))` and `t = tanh(b) / b` nothing is divided by anything that can be 0, `s = 0` gives
 * `ground * exp(-2 k)` and `k = 0` gives the layer that only scatters.
 */
internal val LAYER: (GVec3) -> GFloat = { p ->
    val k = p.x
    val s = p.y
    val ground = p.z
    val b2 = k * (k + 2.0 * s)
    val b = sqrt(b2)
    val e = exp(-2.0 * b)
    // near 0 the quotient loses its digits, and the first terms of its series are exact enough for a float
    val t = select(b lt 0.05, 1.0 - b2 * (1.0 / 3 - b2 * (2.0 / 15)), (1.0 - e) / ((1.0 + e) * max(b, 1e-6)))
    (ground + t * (s - ground * (k + s))) / (1.0 + t * (k + s - ground * s))
}

/** [LAYER] in three channels: `ks` is absorption in red, green and blue, then scattering, and `ground` is linear light. */
internal fun layer(ks: DoubleArray, ground: DoubleArray) = DoubleArray(3) { evaluate(LAYER, ks[it], ks[3], ground[it])[0] }

private fun layerOver(ks: DoubleArray, ground: Vec4): Vec4 {
    val light = layer(ks, doubleArrayOf(linear(ground.x).toDouble(), linear(ground.y).toDouble(), linear(ground.z).toDouble()))
    return Vec4(srgb(light[0].toFloat()), srgb(light[1].toFloat()), srgb(light[2].toFloat()), ground.w)
}

/** Absorption in red, green and blue and then scattering, of [amounts] µg/mm² of each pigment mixed in one layer. */
private fun optics(amounts: Iterable<Pair<WaterPigment, Double>>): DoubleArray {
    val ks = DoubleArray(4)
    for ((pigment, amount) in amounts) {
        val m = maxOf(amount, 0.0)
        for (c in 0..2) ks[c] += pigment.k[c] * m
        ks[3] += pigment.s * m
    }
    return ks
}

/**
 * The colour of this paint once it has dried on [ground]. Both are sRGB, as a colour in a drawing is.
 *
 * ```kotlin
 * val paper = Vec4(0.97f, 0.96f, 0.93f, 1f)
 * val sky = (Watercolors.ultramarine * 3.0).over(paper, microns = 120.0)
 * val glazed = (Watercolors.quinacridoneRose * 2.0).over(sky, microns = 120.0)
 * ```
 *
 * It is the calculation a [PaintCanvas] sheet and a shader's `#include "pigments/…"` make, with none of the water: no edges and no grain.
 * Two paints added with `+` mix in one layer. One paint over the other's colour is a glaze.
 *
 * @param ground what lies beneath: the paper, or an earlier layer.
 * @param microns how deep the water stood, as in [PaintCanvas.wet]. The default, 1000, is a millimetre, and leaves on each mm² as many µg
 *   of a pigment as its concentration in µg/mm³.
 */
fun WaterPaint.over(ground: Vec4, microns: Double = 1000.0): Vec4 =
    layerOver(optics(pigments.map { (pigment, c) -> pigment to c * microns / 1000 }), ground)

/**
 * Some pigments for a shader to paint with: [pigmentsHere] in a box, and `#include "pigments/<name>"` in a shader beneath it.
 *
 * Their optics are in a buffer that is written before each frame, so a pigment can change, or be exchanged for another, without the
 * shader being compiled again. A different number of pigments does need a compile, which happens in the background.
 */
class ShaderPigments internal constructor(
    /** What its include and its GLSL functions are called after. */
    val name: String,
    private val owner: Box?,
    /** The buffer's binding in descriptor set 0. Give a second palette used by the same shader another. */
    val binding: Int,
    private var block: () -> List<WaterPigment>,
) {
    private val lock = Any()
    private var latest: List<WaterPigment> = emptyList()
    private var asked = -1L
    private var failure: String? = null
    private val served = Served()
    internal val records = RecordBuffer(PREFIX + name, 4 * MOST, { pack(pigments) }) { frame(it) }

    /** How many times a shader has been compiled for this palette, the first time included. */
    val compiles: Int get() = served.compiles

    /** The pigments this frame. The block given to [pigmentsHere] runs once in each tick of Field's run loop. */
    val pigments: List<WaterPigment>
        get() = synchronized(lock) {
            val now = Runloop.runLoop.frame
            if (asked != now) {
                latest = checked(block())
                asked = now
            }
            latest
        }

    private fun checked(list: List<WaterPigment>) = list.also {
        require(it.size in 1..MOST) { "a palette has from 1 to $MOST pigments, not ${it.size}" }
    }

    internal fun use(next: () -> List<WaterPigment>) = synchronized(lock) {
        latest = checked(next())
        asked = Runloop.runLoop.frame
        block = next
    }

    /**
     * The colour of a layer with [amounts] µg/mm² of each pigment, in the palette's order, over [ground], both sRGB. It is what
     * `<name>_over` gives in a shader, except that a shader's colours are linear light. Pigments left out are not there.
     */
    fun over(ground: Vec4, vararg amounts: Double): Vec4 {
        val now = pigments
        require(amounts.size <= now.size) { "${amounts.size} amounts for the ${now.size} pigments of '$name'" }
        return layerOver(optics(now.zip(amounts.asIterable())), ground)
    }

    private fun pack(list: List<WaterPigment>) = FloatArray(4 * MOST).also { all ->
        // The rest stays 0, for a shader that has not been compiled again yet after the palette became shorter.
        list.forEachIndexed { i, p ->
            for (c in 0..2) all[4 * i + c] = p.k[c].toFloat()
            all[4 * i + 3] = p.s.toFloat()
        }
    }

    private fun frame(renderer: Renderer) {
        val now = try {
            pigments.also { failure = null }
        } catch (e: Exception) {
            // Say so once, and keep the last palette that worked.
            val message = "pigmentsHere($name): ${e.message ?: e}"
            if (failure != message) owner?.displayError(message)
            failure = message
            synchronized(lock) { latest }
        }
        records.write(renderer, listOf(Piece(now, pack(now))))
        served.refresh(setOf(now.size))
    }

    /** The include's text for a shader of [box]. */
    internal fun sourceFor(box: Box): String = pigments.size.let {
        served.give(box, setOf(it))
        glsl(it, it..it)
    }

    /** What `#include "pigments/<name>"` becomes. */
    fun glsl(): String = pigments.size.let { glsl(it, it..it) }

    /** The functions for [count] pigments, taking an array of any of the sizes in [arrays]. */
    internal fun glsl(count: Int, arrays: IntRange) = buildString {
        append("#ifndef PIGMENTS_$name\n#define PIGMENTS_$name\n")
        append("const int ${name}_count = $count;\n")
        append(records.glsl(name, binding))
        append("float ${name}_channel(vec3 p) {\n$LAYER_GLSL}\n")
        append(FUNCTIONS.replace("N_", "${name}_"))
        for (n in 1..minOf(count, 4)) {
            val type = if (n == 1) "float" else "vec$n"
            val sum = (0 until n).joinToString(" + ") { "max(${if (n == 1) "amounts" else "amounts.${"xyzw"[it]}"}, 0.0) * ${name}_pigment($it)" }
            append(amounts(type, "    return $sum;\n"))
        }
        for (n in arrays) append(
            amounts("float[$n]", "    vec4 ks = vec4(0.0);\n    for (int i = 0; i < $n; i++) ks += max(amounts[i], 0.0) * ${name}_pigment(i);\n    return ks;\n"),
        )
        append("#endif\n")
    }

    private fun amounts(type: String, body: String) =
        "vec4 ${name}_optics($type amounts) {\n$body}\n" +
            "vec3 ${name}_over($type amounts, vec3 ground) { return ${name}_layer(${name}_optics(amounts), ground); }\n"

    override fun toString() = "$name: ${pigments.joinToString { it.name }}"

    internal companion object {
        const val PREFIX = "pigments_"

        /** The most pigments a palette can have. */
        const val MOST = 64

        private val palettes = Named<ShaderPigments>()

        /** [LAYER] as GLSL, a function of `vec3 p`. */
        val LAYER_GLSL: String = recordOf(LAYER).let { record -> record.shape.replace(PLACE) { "${record.values[it.groupValues[1].toInt()].toFloat()}" } }

        private const val FUNCTIONS = """// a layer of absorption ks.rgb and scattering ks.a over linear light
vec3 N_layer(vec4 ks, vec3 ground) {
    return vec3(N_channel(vec3(ks.r, ks.a, ground.r)), N_channel(vec3(ks.g, ks.a, ground.g)), N_channel(vec3(ks.b, ks.a, ground.b)));
}
// the absorption and scattering of 1 ug/mm2 of a pigment
vec4 N_pigment(int i) { return vec4(N_k(4 * i), N_k(4 * i + 1), N_k(4 * i + 2), N_k(4 * i + 3)); }
"""

        /** The palette called [name] in [inside] or the nearest box above it. */
        fun find(inside: Box, name: String): ShaderPigments? = palettes.find(inside, name)

        fun here(box: Box, name: String, binding: Int, block: () -> List<WaterPigment>): ShaderPigments {
            val palette = palettes.put(box, name) { old ->
                val same = old?.takeIf { it.binding == binding } ?: ShaderPigments(name, box, binding, block)
                same.use(block)
                if (old !== same) old?.records?.retire()
                same
            }
            // The name decides, as for a render module: running the box again or stopping it leaves the palette, and deleting it does not.
            LifecycleLedger.claim(
                "pigments", name, slot = LedgerSlot(box, PREFIX + name), owner = box, scope = RunScope.currentFor(box),
                policy = ReleasePolicy.KEYED, release = {
                    palettes.remove(box, name, palette)
                    palette.records.retire()
                },
            )
            return palette
        }
    }
}

/**
 * This box's palette of watercolour pigments called [name], made the first time and the same one after that. [pigments] runs again in
 * every frame, so a pigment can be mixed or exchanged while a shader draws with it.
 *
 * Shaders in the boxes beneath can `#include "pigments/<name>"`, which defines:
 *
 * - `vec3 <name>_over(amounts, vec3 ground)`: the colour of a layer of paint over a colour, both in linear light. The amounts are in
 *   µg/mm², in the order of the list, and mix in the layer. Put one layer's colour in as the next one's ground to glaze.
 *   They are a `float`, `vec2`, `vec3` or `vec4` of the first few pigments, or a `float[<name>_count]` of all of them.
 * - `vec4 <name>_optics(amounts)`: the layer's absorption in red, green and blue, and its scattering. These add up.
 * - `vec3 <name>_layer(vec4 optics, vec3 ground)`: the colour of a layer with that absorption and scattering.
 * - `vec4 <name>_pigment(int i)`: the absorption and scattering of 1 µg/mm² of one pigment.
 * - `int <name>_count`: how many pigments there are.
 *
 * With [Watercolors], 0.1 µg/mm² is a tint, 1 is a strong wash and 5 is nearly as deep as the pigment goes.
 *
 * The palette lasts until this box is deleted, or makes another by the same name.
 *
 * @param binding the buffer's binding in descriptor set 0. Give a second palette used by the same shader another.
 * @param pigments from 1 to 64 of them.
 */
fun Box.pigmentsHere(name: String, binding: Int = 58, pigments: () -> List<WaterPigment>): ShaderPigments =
    ShaderPigments.here(this, name, binding, pigments)

/** The text of `#include "pigments/<name>"` for a shader of [inside]; called by the shader include resolver. */
internal fun pigmentsIncludeSource(inside: Box, name: String): String {
    val key = name.removeSuffix(".glsl")
    val palette = ShaderPigments.find(inside, key) ?: throw IllegalStateException(
        "#include \"pigments/$key\": there is no palette called '$key' in this box or above it. Run pigmentsHere(\"$key\") { … } in a box above first."
    )
    return palette.sourceFor(inside)
}

/** An include with the same functions, for a palette called [name] that no box has made yet. Null when there is one, or could never be. */
internal fun missingPigmentsSource(inside: Box, name: String): String? {
    val key = name.removeSuffix(".glsl")
    if (!Named.isName(key) || ShaderPigments.find(inside, key) != null) return null
    return ShaderPigments(key, null, 58) { emptyList() }.glsl(4, 1..ShaderPigments.MOST)
}

/** The buffer called [name] in a shader of [inside], when it belongs to a palette's include. */
internal fun pigmentsBufferFor(inside: Box, name: String, renderer: () -> Renderer): BufferParameters? =
    if (!name.startsWith(ShaderPigments.PREFIX)) null
    else ShaderPigments.find(inside, name.removePrefix(ShaderPigments.PREFIX))?.records?.on(renderer())
