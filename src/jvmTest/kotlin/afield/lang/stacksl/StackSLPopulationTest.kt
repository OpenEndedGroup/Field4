package afield.lang.stacksl

import afield.document.graph.Box
import afield.graphics.shader.Introspection
import afield.graphics.shader.ShaderKind
import afield.graphics.vulkan.util.FIELD_STATS_PARTIAL_BUFFER_NAME
import afield.graphics.vulkan.util.FIELD_STATS_RESULT_BUFFER_NAME
import afield.graphics.vulkan.util.ShaderFieldStats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Population words (`rank`, `zscore`, `p75`, `.>p75`, …) record their operand into a `fieldStats`
 * channel and read back last frame's statistics of it. These pin what the compiler emits, that one
 * operand is recorded once however many words ask about it, and that the result compiles with shaderc
 * inside a compute shader carrying the real `fieldStats` include.
 */
class StackSLPopulationTest {

    private fun compile(source: String, channels: Int = 8): StackSLCompileResult {
        var next = channels
        return StackSLCompiler.compile(
            source,
            StackSLCompileOptions(
                prefix = "program",
                includeHeader = false,
                declareSamplers = false,
                populations = StackSLPopulationOptions({ if (next > 0) --next else null })
            )
        )
    }

    @Test
    fun `without a fieldStats block the words are refused with what to call`() {
        val result = StackSLCompiler.compile("input length rank", StackSLCompileOptions(prefix = "program"))
        assertFalse(result.ok)
        assertTrue(result.diagnostics.any { "fieldStatsHere" in it.message }, result.diagnostics.joinToString())
    }

    @Test
    fun `a refusal is reported as the error`() {
        val result = StackSLCompiler.compile(
            "input length p50",
            StackSLCompileOptions(populations = StackSLPopulationOptions({ 0 }, refusal = "not in a vertex shader"))
        )
        assertFalse(result.ok)
        assertTrue(result.diagnostics.any { "not in a vertex shader" in it.message })
    }

    @Test
    fun `one operand asked about twice is recorded once on one channel`() {
        val result = compile("input length dup p25 swap p75 -")
        assertTrue(result.ok, result.diagnostics.joinToString())
        assertEquals(1, result.analysis.populations.size)
        assertEquals(7, result.analysis.populations.single().channel, "channels are handed out from the top")
        assertEquals(1, Regex("""program_popRecord\(7u""").findAll(result.glsl).count(), result.glsl)
        assertTrue("fieldStatsQuantileFast(7u, 0.25)" in result.glsl)
        assertTrue("fieldStatsQuantileFast(7u, 0.75)" in result.glsl)
    }

    @Test
    fun `two operands get two channels`() {
        val result = compile("input x rank input y zscore +")
        assertTrue(result.ok, result.diagnostics.joinToString())
        assertEquals(listOf(7, 6), result.analysis.populations.map { it.channel })
    }

    @Test
    fun `the fused comparison measures the lane it names`() {
        val result = compile("input .y>p90")
        assertTrue(result.ok, result.diagnostics.joinToString())
        assertTrue(Regex("""vec4\(program_in\.y\)""").containsMatchIn(result.glsl), result.glsl)
        assertTrue("> fieldStatsQuantileFast(7u, 0.9)" in result.glsl, result.glsl)
    }

    @Test
    fun `p0 and p100 are the exact extremes, not sketch readings`() {
        val result = compile("input x dup p0 swap p100 -")
        assertTrue(result.ok, result.diagnostics.joinToString())
        assertTrue("fieldStatsRead(7u).minValue" in result.glsl)
        assertTrue("fieldStatsRead(7u).maxValue" in result.glsl)
    }

    @Test
    fun `an unused statistic records nothing`() {
        val result = compile("input x rank drop uv")
        assertTrue(result.ok, result.diagnostics.joinToString())
        assertFalse("fieldStatsRecord" in result.glsl.substringAfter("vec4 program(vec4 program_in"))
    }

    @Test
    fun `population words cannot be redefined`() {
        val result = compile(": rank 1 ; input rank")
        assertFalse(result.ok)
    }

    @Test
    fun `the generated function compiles in a compute shader with the fieldStats include`() {
        val stats = ShaderFieldStats(Box("population-test"), channels = 8)
        val program = compile(
            """
            ?pc.speed >s
            black white <s .>p75 select
            <s rank <s zscore + <s pmean + <s psd + <s pcount + <s .<=p10 + +
            """.trimIndent()
        )
        assertTrue(program.ok, program.diagnostics.joinToString())
        assertEquals(1, program.analysis.populations.size, "every word here asks about the same value")
        val source = """
            #version 450
            layout(local_size_x = 64) in;
            layout(push_constant) uniform Push { vec4 speed; } pc;
            layout(std430, set = 0, binding = 0) buffer Out { vec4 colors[]; };
            ${stats.includeSource(producer = true)}
            ${stats.includeSource(producer = true)}
            ${program.glsl}
            void main() {
                colors[gl_GlobalInvocationID.x] = program(vec4(0.0));
            }
        """.trimIndent()
        val introspection = Introspection(source, ShaderKind.COMPUTE_SHADER, sourceName = "population")
        assertTrue(introspection.valid, "the population shader did not compile")
        val names = introspection.ssbo.map { it.name }.toSet()
        assertTrue(FIELD_STATS_PARTIAL_BUFFER_NAME in names && FIELD_STATS_RESULT_BUFFER_NAME in names, names.toString())
    }

    @Test
    fun `channels come back when a slot stops asking, and running out names who holds them`() {
        val stats = ShaderFieldStats(Box("population-churn"), channels = 4)
        val reserved = setOf(0)
        assertEquals(3, stats.populationChannel("a", 0, reserved))
        assertEquals(2, stats.populationChannel("b", 0, reserved))
        assertEquals(1, stats.populationChannel("c", 0, reserved))
        assertNull(stats.populationChannel("d", 0, reserved), "channel 0 is the shader's own")

        val message = stats.populationsExhaustedMessage("d", reserved)
        assertTrue("1 ← stack.auto.c" in message, message)
        assertTrue("0 ← the shader's own fieldStatsRecord" in message, message)
        assertTrue("fieldStatsHere(channels = 8)" in message, message)

        stats.populationsCompiled("b", 0)
        stats.populationsCompiled("c", 0)
        assertEquals(2, stats.populationChannel("d", 0, reserved))
        assertEquals(3, stats.populationChannel("a", 0, reserved), "a slot that keeps asking keeps its channel")

        stats.populationsCompiled("d", 1)
        assertEquals(1, stats.populationChannel("d", 1, reserved))
        stats.populationsRolledBack("d")
        assertEquals(mapOf("a#0" to 3, "d#0" to 2), stats.populationChannels(), "a failed compile gives back what it took")
    }

    @Test
    fun `a channel the shader starts recording into itself is taken back from StackSL`() {
        val stats = ShaderFieldStats(Box("population-reserve"), channels = 4)
        assertEquals(3, stats.populationChannel("a", 0))
        assertEquals(2, stats.populationChannel("a", 0, reserved = setOf(3)))
    }

    @Test
    fun `the host's exhaustion message is the compile error`() {
        val result = StackSLCompiler.compile(
            "input x rank",
            StackSLCompileOptions(populations = StackSLPopulationOptions({ null }, exhausted = { "who holds what" }))
        )
        assertFalse(result.ok)
        assertTrue(result.diagnostics.any { "'rank': who holds what" in it.message }, result.diagnostics.joinToString())
    }

    @Test
    fun `strobeFrames refuses what it cannot do`() {
        val stats = ShaderFieldStats(Box("population-strobe"), channels = 1)
        stats.strobeFrames = 8
        assertEquals(8, stats.strobeFrames)
        val error = assertFailsWith<IllegalArgumentException> { stats.strobeFrames = 0 }
        assertTrue("1..1024" in (error.message ?: ""))
    }

    @Test
    fun `the reset and reduce passes compile, with their window and smoothing controls`() {
        val stats = ShaderFieldStats(Box("population-passes"), channels = 8)
        val reset = Introspection(stats.resetShaderSource(), ShaderKind.COMPUTE_SHADER, sourceName = "reset")
        assertTrue(reset.valid, "the reset pass did not compile")
        assertTrue(reset.pushConstants.flatMap { b -> b.members.map { it.name } }.contains("control"))
        val reduce = Introspection(stats.reduceShaderSource(), ShaderKind.COMPUTE_SHADER, sourceName = "reduce")
        assertTrue(reduce.valid, "the reduce pass did not compile")
        assertTrue(reduce.pushConstants.flatMap { b -> b.members.map { it.name } }.contains("control"))
    }

    @Test
    fun `sketchHalfLife refuses what it cannot do`() {
        val stats = ShaderFieldStats(Box("population-halflife"), channels = 1)
        stats.sketchHalfLife = 8.0
        assertFailsWith<IllegalArgumentException> { stats.sketchHalfLife = -1.0 }
    }
}
