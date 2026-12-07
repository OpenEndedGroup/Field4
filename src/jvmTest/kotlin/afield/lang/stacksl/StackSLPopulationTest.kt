package afield.lang.stacksl

import afield.document.graph.Box
import afield.graphics.shader.Introspection
import afield.graphics.shader.ShaderKind
import afield.graphics.vulkan.util.FIELD_STATS_BUFFER_NAMES
import afield.graphics.vulkan.util.FIELD_STATS_GRAPHICS_BUFFER_NAME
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
            <s surprise <s lowsurprise + <s tailsurprise + <s gaussrank + <s rzscore + <s qscore + +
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

    private fun graphicsProgram() = compile("black white input .x>p75 select")

    @Test
    fun `a vertex shader's slot records through the graphics buffer`() {
        val stats = ShaderFieldStats(Box("population-vertex"), channels = 8, maxGraphicsValues = 4096)
        val program = graphicsProgram()
        assertTrue(program.ok, program.diagnostics.joinToString())
        val source = """
            #version 450
            layout(location = 0) out vec4 color;
            ${stats.includeSource(producer = true, stage = ShaderKind.VERTEX_SHADER)}
            ${program.glsl}
            void main() {
                color = program(vec4(float(gl_VertexIndex)));
                gl_Position = vec4(0.0, 0.0, 0.0, 1.0);
            }
        """.trimIndent()
        val introspection = Introspection(source, ShaderKind.VERTEX_SHADER, sourceName = "population-vertex")
        assertTrue(introspection.valid, "the vertex shader did not compile")
        val names = introspection.ssbo.map { it.name }.toSet()
        assertTrue(FIELD_STATS_GRAPHICS_BUFFER_NAME in names && FIELD_STATS_RESULT_BUFFER_NAME in names, names.toString())
        assertFalse("GL_KHR_shader_subgroup" in stats.includeSource(producer = true, stage = ShaderKind.VERTEX_SHADER),
            "a vertex shader on Apple's drivers has no subgroup operations")
    }

    @Test
    fun `a fragment shader's slot records through the graphics buffer, skipping helper invocations`() {
        val stats = ShaderFieldStats(Box("population-fragment"), channels = 8)
        val program = graphicsProgram()
        val include = stats.includeSource(producer = true, stage = ShaderKind.FRAGMENT_SHADER)
        assertTrue("gl_HelperInvocation" in include)
        val source = """
            #version 450
            layout(location = 0) out vec4 outColor;
            $include
            ${program.glsl}
            void main() {
                outColor = program(vec4(gl_FragCoord.xy, 0.0, 1.0));
            }
        """.trimIndent()
        val introspection = Introspection(source, ShaderKind.FRAGMENT_SHADER, sourceName = "population-fragment")
        assertTrue(introspection.valid, "the fragment shader did not compile")
    }

    @Test
    fun `the gather pass compiles and records every graphics value`() {
        val stats = ShaderFieldStats(Box("population-gather"), channels = 8)
        val gather = Introspection(stats.gatherShaderSource(), ShaderKind.COMPUTE_SHADER, sourceName = "gather")
        assertTrue(gather.valid, "the gather pass did not compile")
        val names = gather.ssbo.map { it.name }.toSet()
        assertEquals(FIELD_STATS_BUFFER_NAMES, names)
    }

    @Test
    fun `no fieldStats buffer member shadows a member of the Structure box code gets for it`() {
        // A box's preamble makes a Structure for each of its shader's buffers, with a property per
        // member, so a member named like one of Structure's own (`values`) stops the box compiling.
        val stats = ShaderFieldStats(Box("population-members"), channels = 8)
        val gather = Introspection(stats.gatherShaderSource(), ShaderKind.COMPUTE_SHADER, sourceName = "gather")
        val structureMembers = afield.graphics.vulkan.buffers.Structure::class.members
            .filter { it.visibility != kotlin.reflect.KVisibility.PRIVATE }
            .map { it.name }.toSet()
        val clashes = gather.ssbo.flatMap { b -> b.members.map { it.name } }.filter { it in structureMembers }
        assertTrue(clashes.isEmpty(), "fieldStats buffer members shadow Structure members: $clashes")
    }

    @Test
    fun `maxGraphicsValues refuses what it cannot hold`() {
        assertFailsWith<IllegalArgumentException> { ShaderFieldStats(Box("population-graphics"), maxGraphicsValues = 0) }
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
    fun `sketchDeadband refuses what it cannot do`() {
        val stats = ShaderFieldStats(Box("population-deadband"), channels = 1)
        stats.sketchDeadband = 2.0
        assertEquals(2.0, stats.sketchDeadband)
        assertFailsWith<IllegalArgumentException> { stats.sketchDeadband = -1.0 }
        assertFailsWith<IllegalArgumentException> { stats.sketchDeadband = Double.NaN }
    }

    @Test
    fun `every buffer a block binds is one bufferFor resolves`() {
        val stats = ShaderFieldStats(Box("population-buffers"), channels = 2)
        val compute = Introspection(
            "#version 450\nlayout(local_size_x = 64) in;\n${stats.includeSource(producer = true)}\nvoid main() { fieldStatsRecord(0u, 1.0); }",
            ShaderKind.COMPUTE_SHADER, sourceName = "buffers"
        )
        assertTrue(compute.valid)
        assertTrue(compute.ssbo.map { it.name }.toSet().all { it in FIELD_STATS_BUFFER_NAMES })
        assertTrue(afield.graphics.vulkan.util.FIELD_STATS_SAMPLE_BUFFER_NAME in compute.ssbo.map { it.name },
            "the compute recorder samples into the sample buffer")
    }

    @Test
    fun `sketchHalfLife refuses what it cannot do`() {
        val stats = ShaderFieldStats(Box("population-halflife"), channels = 1)
        stats.sketchHalfLife = 8.0
        assertFailsWith<IllegalArgumentException> { stats.sketchHalfLife = -1.0 }
    }
}
