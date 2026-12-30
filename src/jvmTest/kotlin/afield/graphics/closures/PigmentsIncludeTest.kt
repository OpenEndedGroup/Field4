package afield.graphics.closures

import afield.document.graph.Box
import afield.graphics.paint.WaterPigment
import afield.graphics.paint.layer
import afield.graphics.paint.over
import afield.graphics.paint.pigmentsBufferFor
import afield.graphics.paint.pigmentsHere
import afield.graphics.paint.pigmentsIncludeSource
import afield.graphics.shader.ShaderKind
import afield.graphics.shader.ShaderSPIRVUtils
import afield.graphics.shader.macro_moduleHere
import afield.math.linalg.Vec4
import afield.runtime.lifecycle.BoxRunScopes
import afield.runtime.lifecycle.RunScope
import kotlin.math.abs
import kotlin.math.exp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** `pigmentsHere` and its include, with made-up pigments so that no native library is needed. `ShaderPigmentsTest` checks the colours. */
class PigmentsIncludeTest {
    private fun pigment(name: String, r: Double, g: Double, b: Double, s: Double) = WaterPigment(name, listOf(r, g, b), s, 2.0, 0.5, 0.01, 0.01)
    private val blue = pigment("blue", 7.0, 1.2, 0.2, 0.001)
    private val gold = pigment("gold", 0.002, 0.02, 1.8, 0.03)
    private val rose = pigment("rose", 0.04, 4.0, 0.6, 0.003)

    private fun family(name: String): Pair<Box, Box> {
        val owner = Box(name)
        val below = Box("$name-below")
        owner.children.add(below)
        below.parents.add(owner)
        return owner to below
    }

    private fun assertCompiles(body: String, source: String) {
        val main = "layout(location = 0) out vec4 c;\nvoid main() { vec3 g = vec3(0.9); $body }\n"
        val spirv = ShaderSPIRVUtils.compileShader("pigments.frag", "#version 450\n$source\n$main", ShaderKind.FRAGMENT_SHADER)
        assertTrue((spirv.bytecode()?.remaining() ?: 0) > 0)
    }

    @Test
    fun `boxes find a palette above them, and shaderc compiles every way to call it`() {
        val (owner, below) = family("pigments-owner")
        val paint = owner.pigmentsHere("paint") { [blue, gold, rose] }
        assertEquals(paint.glsl(), pigmentsIncludeSource(below, "paint"))
        assertCompiles(
            "vec3 under = paint_over(0.2, paint_over(vec2(0.2, 0.1), g)); float a[3] = float[3](0.1, 0.2, 0.3); " +
                "c = vec4(paint_over(a, under) + paint_over(vec3(1.0), g) + paint_layer(paint_optics(0.1) + paint_pigment(2), g), paint_count);",
            paint.glsl(),
        )
        assertFailsWith<IllegalStateException> { pigmentsIncludeSource(below, "ink") }
    }

    @Test
    fun `a pigment can change without a compile, and another one needs one`() {
        val (owner, below) = family("pigments-changing")
        val paint = owner.pigmentsHere("paint") { [blue, gold] }
        val first = pigmentsIncludeSource(below, "paint")
        assertSame(paint, owner.pigmentsHere("paint") { [rose, gold] }, "running the box again keeps the palette")
        assertEquals(first, pigmentsIncludeSource(below, "paint"))
        assertEquals(1, paint.compiles)
        owner.pigmentsHere("paint") { [rose, gold, blue] }
        assertTrue(first != pigmentsIncludeSource(below, "paint"))
        assertEquals(2, paint.compiles)
        // a button that changes the list and then asks for a colour gets the new one, in the same tick
        var list = [blue]
        val ground = Vec4(1f, 1f, 1f, 1f)
        val changing = owner.pigmentsHere("changing") { list }
        assertEquals((blue * 1.0).over(ground), changing.over(ground, 1.0))
        list = [gold]
        assertEquals((gold * 1.0).over(ground), changing.over(ground, 1.0))
        // one that cannot be used leaves the one before it
        assertFailsWith<IllegalArgumentException> { owner.pigmentsHere("paint") { [] } }
        assertEquals([rose, gold, blue], paint.pigments)
    }

    @Test
    fun `a palette outlives its box's next run, and goes with the box`() {
        val (owner, below) = family("pigments-gone")
        fun run(block: () -> Unit) {
            val scope = owner.runScopes.begin(BoxRunScopes.RUN_STRAND, "run")
            RunScope.withCurrent(scope) { block() }
            owner.runScopes.supersede(scope)
        }
        fun isThere(name: String) = runCatching { pigmentsIncludeSource(below, name) }.isSuccess
        run { owner.pigmentsHere("paint") { [blue] } }
        run { owner.pigmentsHere("paint") { [gold] } }
        // a line run on its own is a run too, for an agent, and must not take the paint from the shaders
        run { }
        assertTrue(isThere("paint"))
        owner.runScopes.closeAll()
        assertTrue(!isThere("paint"))
        assertNull(pigmentsBufferFor(below, "pigments_paint") { error("no renderer is asked for") })
    }

    @Test
    fun `a box beneath a palette that has not been made can still set what its shader pushes`() {
        val (owner, below) = family("pigments-later")
        below.setPropertyRaw(
            "fragment",
            "#version 450\n#include \"pigments/paint\"\nlayout(push_constant) uniform Push { float body; } pc;\n" +
                "layout(location = 0) out vec4 c;\nvoid main() { float a[6] = float[6](pc.body, 0, 0, 0, 0, 0); c = vec4(paint_over(a, vec3(1.0)), 1.0); }\n",
        )
        fun declared() = below.macro_moduleHere(listOf("{ }"))!!.preambleAfterImports.orEmpty()
        val shown = HashMap<String, Any?>()
        below.output.errorProxy = { message, property, _ -> shown[property] = message }
        assertTrue("var Mesh.body by" in declared())
        assertTrue("there is no palette called 'paint'" in shown["fragment"].toString(), "$shown")
        owner.pigmentsHere("paint") { [blue, gold, rose, blue, gold, rose] }
        assertTrue("var Mesh.body by" in declared())
        assertTrue(shown.values.all { it == null }, "$shown")
    }

    @Test
    fun `a layer has the limits it should`() {
        val ground = doubleArrayOf(0.9, 0.5, 0.1)
        fun check(ks: DoubleArray, expected: (Double) -> Double) =
            layer(ks, ground).forEachIndexed { i, v -> assertTrue(abs(v - expected(ground[i])) < 1e-8, "${ks.toList()} over ${ground[i]}: $v") }
        check(doubleArrayOf(0.0, 0.0, 0.0, 0.0)) { it }
        check(doubleArrayOf(0.7, 0.7, 0.7, 0.0)) { it * exp(-1.4) }
        check(doubleArrayOf(0.0, 0.0, 0.0, 2.0)) { (it + 2 * (1 - it)) / (1 + 2 * (1 - it)) }
        // thick enough, only the paint shows: 1 + K/S - sqrt((K/S)^2 + 2 K/S)
        check(doubleArrayOf(500.0, 500.0, 500.0, 1000.0)) { 1.5 - kotlin.math.sqrt(1.25) }
        // half a layer on half a layer is the whole layer
        val half = doubleArrayOf(0.3, 0.02, 1.1, 0.2)
        val twice = layer(half, layer(half, ground))
        layer(DoubleArray(4) { half[it] * 2 }, ground).forEachIndexed { i, v -> assertTrue(abs(v - twice[i]) < 1e-6, "$v against ${twice[i]}") }
    }

    @Test
    fun `paint in water and a palette's amounts agree`() {
        val (owner, _) = family("pigments-both")
        val paper = Vec4(0.95f, 0.9f, 0.85f, 1f)
        val palette = owner.pigmentsHere("paint") { [blue, gold, rose] }
        val a = palette.over(paper, 0.3, 0.0, 0.6)
        assertEquals(a, (blue * 3.0 + rose * 6.0).over(paper, microns = 100.0))
        assertEquals(a, (blue * 0.3 + rose * 0.6).over(paper))
        assertFailsWith<IllegalArgumentException> { palette.over(paper, 1.0, 1.0, 1.0, 1.0) }
    }
}
