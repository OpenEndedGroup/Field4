package afield.lang.rectsl

import afield.document.graph.Box
import afield.graphics.shader.Introspection
import afield.graphics.shader.ShaderKind
import afield.graphics.shader.preprocess
import afield.graphics.shader.shaderIncludeResolverFor
import afield.graphics.shader.stateHere
import afield.graphics.vulkan.util.INVOCATION_STATE_BUFFER_NAMES
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * RectSL keeps per-invocation state in the box's `stateHere` block, the block StackSL's `stack.auto`
 * slots and plain GLSL's `fieldStateGet` use. A scene compiles before any box exists, so its state
 * words, in a `material` quote or a distance-field look's `memory`, are spelled by name, and the
 * module's GLSL path hands out the registers. These pin that spelling, that the shaders compile with
 * shaderc against the real include, and that the registers come from the same allocation.
 */
class RectSLInvocationStateTest {

    private val scene = """
        #rectsl
        ->wall 8 5 abstract
        ->duration 4
        material fresh '(
          <<n 1 + >>n
          input x 0.5 > age 30 / 1 min
        )
        "bar" rect 0 0 ->xy 1 2 ->wh fresh ->material ;
    """.trimIndent()

    private fun fragment(): String =
        rectMaterialShaderCode(RectAnimationOracle.compile(scene).program).exampleFragmentShader!!

    @Test
    fun `a material's state words are spelled by name, not by register`() {
        val code = rectMaterialShaderCode(RectAnimationOracle.compile(scene).program)
        assertTrue(code.ok, code.compiledMaterials.flatMap { it.stackSL.diagnostics }.joinToString())
        val material = code.compiledMaterials.single()
        assertTrue(material.keepsState)
        val glsl = material.stackSL.glsl
        assertTrue("fieldStateGet(rectmat_fresh_n)" in glsl && "fieldStateSet(rectmat_fresh_n," in glsl, glsl)
        assertTrue("fieldStateGet(rectmat_fresh_age_0)" in glsl, glsl)
        assertFalse("fieldStateRead(" in glsl || "fieldStateWrite(" in glsl, glsl)
        assertTrue(code.insertion.trimStart().startsWith("#include \"fieldState\""), code.insertion)
    }

    @Test
    fun `a material without state words needs no block`() {
        val plain = scene.replace("<<n 1 + >>n\n", "").replace("input x 0.5 > age 30 / 1 min", "uv 4.0 * sin abs")
        val code = rectMaterialShaderCode(RectAnimationOracle.compile(plain).program)
        assertFalse(code.compiledMaterials.single().keepsState)
        assertFalse("fieldState" in code.insertion, code.insertion)
    }

    @Test
    fun `the material shader compiles against the box's block and shares its registers`() {
        val box = Box("rectsl-state-material")
        val state = box.stateHere(capacity = 1920 * 1080, registers = 4)
        // A StackSL slot of the same box already holds one register.
        state.register("program", "held")
        val glsl = preprocess(box, fragment(), ShaderKind.FRAGMENT_SHADER)
        val introspection = Introspection(
            glsl, ShaderKind.FRAGMENT_SHADER, sourceName = "rectsl-state-material",
            includeResolver = shaderIncludeResolverFor(box, "fragment")
        )
        assertTrue(introspection.valid, "the material shader did not compile:\n$glsl")
        assertEquals(INVOCATION_STATE_BUFFER_NAMES, introspection.ssbo.map { it.name }.filter { it in INVOCATION_STATE_BUFFER_NAMES }.toSet())
        val map = state.registerMap()
        assertEquals(setOf("program#held", "glsl.fragment#rectmat_fresh_n", "glsl.fragment#rectmat_fresh_age_0"), map.keys)
        assertEquals(3, map.values.toSet().size)
        // Compiling again, as a re-run does, keeps them where they were.
        preprocess(box, fragment(), ShaderKind.FRAGMENT_SHADER)
        assertEquals(map, state.registerMap())
    }

    @Test
    fun `a look's memory keeps state per pixel and compiles with shaderc`() {
        val program = RectAnimationOracle.compile(scene).program
        val look = RectSLSdfLook.preset("fill").copy(name = "trail", memory = "input x 1 0.04 follow")
        val fragment = RectSLSdfShader.fragment(RectSLGlsl.emitSdf(program, "scene", look.emitOptions()), look)
        assertTrue("#include \"fieldState\"" in fragment && "fieldStateGet(rectsl_memory_follow_0)" in fragment, fragment)
        val box = Box("rectsl-state-look")
        val state = box.stateHere(capacity = 1920 * 1080, registers = 2)
        val glsl = preprocess(box, fragment, ShaderKind.FRAGMENT_SHADER)
        val introspection = Introspection(
            glsl, ShaderKind.FRAGMENT_SHADER, sourceName = "rectsl-state-look",
            includeResolver = shaderIncludeResolverFor(box, "fragment")
        )
        assertTrue(introspection.valid, "the look did not compile:\n$glsl")
        assertEquals(setOf("glsl.fragment#rectsl_memory_follow_0"), state.registerMap().keys)
    }

    @Test
    fun `a look's memory that does not compile says so`() {
        val look = RectSLSdfLook.preset("fill").copy(name = "broken", memory = "input x nosuchword")
        val program = RectAnimationOracle.compile(scene).program
        val error = assertFailsWith<IllegalArgumentException> {
            RectSLSdfShader.fragment(RectSLGlsl.emitSdf(program, "scene", look.emitOptions()), look)
        }
        assertTrue("memory did not compile" in error.message!!, error.message)
    }

    @Test
    fun `without stateHere the include says what to call`() {
        val box = Box("rectsl-state-missing")
        val error = assertFailsWith<Throwable> {
            Introspection(fragment(), ShaderKind.FRAGMENT_SHADER, includeResolver = shaderIncludeResolverFor(box, "fragment"))
        }
        assertTrue("stateHere" in error.message!!, error.message)
    }
}
