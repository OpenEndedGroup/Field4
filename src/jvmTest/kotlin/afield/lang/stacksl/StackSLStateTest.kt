package afield.lang.stacksl

import afield.document.graph.Box
import afield.graphics.shader.Introspection
import afield.graphics.shader.ShaderKind
import afield.graphics.shader._invocationState
import afield.graphics.shader.macro_stateHere
import afield.graphics.shader.stateHere
import afield.graphics.vulkan.util.INVOCATION_STATE_BUFFER_NAME
import afield.graphics.vulkan.util.INVOCATION_STATE_BUFFER_NAMES
import afield.graphics.vulkan.util.ShaderInvocationState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * State words (`<<name`, `>>name`, `latch`, `follow`, `age`, `rising`) keep a register per invocation
 * from one frame to the next in a `stateHere` block. These pin what the compiler emits, how registers are
 * handed out and given back, and that the result compiles with shaderc in each stage against the real
 * include.
 */
class StackSLStateTest {

    private fun compile(source: String, state: ShaderInvocationState? = null, slot: String = "program"): StackSLCompileResult {
        val names = mutableMapOf<String, Int>()
        return StackSLCompiler.compile(
            source,
            StackSLCompileOptions(
                prefix = slot,
                includeHeader = false,
                declareSamplers = false,
                state = StackSLStateOptions({ name ->
                    if (state != null) state.register(slot, name) else names.getOrPut(name) { names.size }
                })
            )
        )
    }

    @Test
    fun `without a state block the words are refused with what to call`() {
        val result = StackSLCompiler.compile("input x 0.5 0.4 latch", StackSLCompileOptions(prefix = "program"))
        assertFalse(result.ok)
        assertTrue(result.diagnostics.any { "stateHere" in it.message }, result.diagnostics.joinToString())
    }

    @Test
    fun `a register is read as last frame's and written for the next`() {
        val result = compile("<<n 1 + >>n <<n")
        assertTrue(result.ok, result.diagnostics.joinToString())
        assertEquals(listOf("n"), result.analysis.stateRegisters.map { it.name })
        assertEquals(1, Regex("""fieldStateRead\(0u\)""").findAll(result.glsl).count(), result.glsl)
        assertTrue(Regex("""fieldStateWrite\(0u, _program_v\d+\);""").containsMatchIn(result.glsl), result.glsl)
    }

    @Test
    fun `a write that does not reach the result is still kept`() {
        val result = compile("<<n 1 + >>n input")
        assertTrue(result.ok, result.diagnostics.joinToString())
        assertTrue("fieldStateWrite(0u," in result.glsl, result.glsl)
    }

    @Test
    fun `a register read and never written, or written and never read, is a warning`() {
        val read = compile("<<a")
        assertTrue(read.ok)
        assertTrue(read.diagnostics.any { "never written" in it.message }, read.diagnostics.joinToString())
        val written = compile("input >>b input")
        assertTrue(written.ok)
        assertTrue(written.diagnostics.any { "never read" in it.message }, written.diagnostics.joinToString())
    }

    @Test
    fun `each stateful word keeps a register of its own`() {
        val result = compile("input x 0.8 0.7 latch input x 0.8 0.7 latch + input x age + input x rising + input 1 0.1 follow +")
        assertTrue(result.ok, result.diagnostics.joinToString())
        assertEquals(
            listOf("~latch#0", "~latch#1", "~age#2", "~rising#3", "~follow#4"),
            result.analysis.stateRegisters.map { it.name }
        )
        assertEquals(5, Regex("""fieldStateWrite\(""").findAll(result.glsl).count())
    }

    @Test
    fun `a definition called twice keeps two registers`() {
        val result = compile(": hold 0.8 0.7 latch ; input x hold input y hold +")
        assertTrue(result.ok, result.diagnostics.joinToString())
        assertEquals(2, result.analysis.stateRegisters.size, result.analysis.stateRegisters.toString())
    }

    private fun stageSource(stage: ShaderKind, include: String, glsl: String): String = when (stage) {
        ShaderKind.COMPUTE_SHADER -> """
            #version 450
            layout(local_size_x = 64) in;
            layout(std430, set = 0, binding = 0) buffer Out { vec4 colors[]; };
            $include
            $glsl
            void main() { colors[gl_GlobalInvocationID.x] = program(vec4(float(gl_GlobalInvocationID.x))); }
        """
        ShaderKind.VERTEX_SHADER -> """
            #version 450
            layout(location = 0) out vec4 color;
            $include
            $glsl
            void main() { color = program(vec4(float(gl_VertexIndex))); gl_Position = vec4(0.0, 0.0, 0.0, 1.0); }
        """
        else -> """
            #version 450
            layout(location = 0) out vec4 outColor;
            $include
            $glsl
            void main() { outColor = program(vec4(gl_FragCoord.xy, 0.0, 1.0)); }
        """
    }.trimIndent()

    @Test
    fun `the words compile in compute, vertex and fragment shaders with the state include`() {
        val state = ShaderInvocationState(Box("state-stages"), capacity = 4096, registers = 8)
        val program = compile(
            "input x 0.8 0.7 latch input x 0.5 > age + input x 0.5 > rising + input 1 0.033 follow + <<h 1 + >>h <<h +",
            state
        )
        assertTrue(program.ok, program.diagnostics.joinToString())
        for (stage in listOf(ShaderKind.COMPUTE_SHADER, ShaderKind.VERTEX_SHADER, ShaderKind.FRAGMENT_SHADER)) {
            // Twice: a second slot in the same shader brings the include again, and the guard keeps one copy.
            val include = state.includeSource(stage) + "\n" + state.includeSource(stage)
            val introspection = Introspection(stageSource(stage, include, program.glsl), stage, sourceName = "state-$stage")
            assertTrue(introspection.valid, "the $stage did not compile")
            assertEquals(INVOCATION_STATE_BUFFER_NAMES, introspection.ssbo.map { it.name }.filter { it in INVOCATION_STATE_BUFFER_NAMES }.toSet())
        }
    }

    @Test
    fun `a shader keys state by its own id when it defines FIELD_INVOCATION_ID`() {
        val state = ShaderInvocationState(Box("state-id"), capacity = 64)
        val program = compile("<<n 1 + >>n <<n", state)
        val source = stageSource(
            ShaderKind.COMPUTE_SHADER,
            "#define FIELD_INVOCATION_ID (gl_GlobalInvocationID.x / 2u)\n" + state.includeSource(ShaderKind.COMPUTE_SHADER),
            program.glsl
        )
        assertTrue(Introspection(source, ShaderKind.COMPUTE_SHADER, sourceName = "state-id").valid)
    }

    @Test
    fun `no state buffer member shadows a member of the Structure box code gets for it`() {
        val state = ShaderInvocationState(Box("state-members"), capacity = 64)
        val program = compile("<<n 1 + >>n <<n", state)
        val introspection = Introspection(
            stageSource(ShaderKind.COMPUTE_SHADER, state.includeSource(ShaderKind.COMPUTE_SHADER), program.glsl),
            ShaderKind.COMPUTE_SHADER, sourceName = "state-members"
        )
        val structureMembers = afield.graphics.vulkan.buffers.Structure::class.members
            .filter { it.visibility != kotlin.reflect.KVisibility.PRIVATE }
            .map { it.name }.toSet()
        val clashes = introspection.ssbo.filter { it.name in INVOCATION_STATE_BUFFER_NAMES }
            .flatMap { b -> b.members.map { it.name } }.filter { it in structureMembers }
        assertTrue(clashes.isEmpty(), "state buffer members shadow Structure members: $clashes")
    }

    @Test
    fun `a slot keeps its registers across compiles and gives back the ones it stops using`() {
        val state = ShaderInvocationState(Box("state-allocation"), capacity = 16, registers = 2)
        val first = compile("<<a 1 + >>a <<b 1 + >>b + <<a <<b + +", state, slot = "color")
        assertTrue(first.ok, first.diagnostics.joinToString())
        state.registersCompiled("color", first.analysis.stateRegisters.map { it.name }.toSet())
        val a = state.registerMap().getValue("color#a")

        val second = compile("<<a 2 + >>a <<a", state, slot = "color")
        assertTrue(second.ok)
        state.registersCompiled("color", second.analysis.stateRegisters.map { it.name }.toSet())
        assertEquals(a, state.registerMap()["color#a"], "an edited program keeps its register's state")
        assertNull(state.registerMap()["color#b"], "a name the program stopped using goes back")

        assertEquals(1 - a, state.register("speed", "x"))
        assertNull(state.register("speed", "y"), "two registers, both taken")
        val message = state.registersExhaustedMessage("speed")
        assertTrue("stateHere(registers = 4)" in message && "stack.auto.color a" in message, message)
    }

    @Test
    fun `the host's exhaustion message is the compile error`() {
        val result = StackSLCompiler.compile(
            "input 0.5 0.4 latch",
            StackSLCompileOptions(state = StackSLStateOptions({ null }, exhausted = { "all 4 registers are taken" }))
        )
        assertFalse(result.ok)
        assertTrue(result.diagnostics.any { "all 4 registers are taken" in it.message })
    }

    @Test
    fun `stateHere refuses what it cannot hold`() {
        assertFailsWith<IllegalArgumentException> { ShaderInvocationState(Box("state-big"), capacity = 100_000_000, registers = 4) }
        assertFailsWith<IllegalArgumentException> { ShaderInvocationState(Box("state-registers"), capacity = 16, registers = 0) }
        assertEquals(40L * 1_000_000 * 4 + 16 * 2, ShaderInvocationState.bufferBytes(1_000_000, 4))
    }

    @Test
    fun `the docs' examples compile`() {
        var channel = 8
        val options = StackSLCompileOptions(
            prefix = "program", includeHeader = false, declareSamplers = false,
            populations = StackSLPopulationOptions({ if (channel > 0) --channel else null }),
            state = StackSLStateOptions({ 0 })
        )
        val examples = listOf(
            "black white input z rank 0.8 0.7 latch select",
            "black white input length rank 0.8 0.7 latch select",
            "black white input z input 40 * noise4 0.15 * + .>p75 select",
            "black white input z input 40 * noise4 0.15 * + rank 0.8 0.7 latch select",
            "input z input 40 * noise4 0.15 * + .>p75 1 0.05 follow",
            "<<n 1 + >>n <<n",
            "input length .>p90 age 5 >=          // above p90 for five frames running",
            "input length .>p90 rising            // 1 on the frame it gets there",
            "input length surprise 4 > 0.1 0.01 follow   // builds while rare, drains slowly while not",
            "<<held >h\ninput length rank  0.8 <h 0.01 * 0.2 min -  >  =on\n<h 1 + <on * >>held",
            "0.08 white input z rank 0.9 0.8 latch select",
            "input .z>p90 1 0.05 follow"
        )
        for (example in examples) {
            channel = 8
            val result = StackSLCompiler.compile(example, options)
            assertTrue(result.ok && result.diagnostics.none { it.severity == StackSLSeverity.WARNING },
                "$example: ${result.diagnostics.joinToString()}")
        }
        val held = StackSLCompiler.compile(examples[9], options)
        assertTrue("fieldStateWrite(0u," in held.glsl && "fieldStateRead(0u)" in held.glsl, held.glsl)
    }

    @Test
    fun `stateHere keeps its block while the numbers match, and its macro takes only literals`() {
        val box = Box("state-here")
        val first = box.stateHere(capacity = 1_000)
        assertTrue(first === box.stateHere(capacity = 1_000), "re-running the box keeps the block and its state")
        assertTrue(first === box._invocationState)
        val wider = box.stateHere(capacity = 1_000, registers = 2)
        assertFalse(first === wider, "a change makes a fresh block")

        val insert = box.macro_stateHere(listOf("(capacity = 36_864, registers = 3)"))
        assertEquals("_stateHere(capacity = 36_864, registers = 3)", insert.here)
        assertEquals(36_864, box._invocationState!!.capacity)
        assertEquals(3, box._invocationState!!.registers)
        assertFailsWith<IllegalArgumentException> { box.macro_stateHere(listOf("(capacity = n)")) }
        assertFailsWith<IllegalArgumentException> { box.macro_stateHere(listOf("()")) }
    }

    @Test
    fun `the register buffer is named in the include`() {
        val include = ShaderInvocationState(Box("state-name"), capacity = 16).includeSource(ShaderKind.COMPUTE_SHADER)
        assertTrue(INVOCATION_STATE_BUFFER_NAME in include)
    }
}
