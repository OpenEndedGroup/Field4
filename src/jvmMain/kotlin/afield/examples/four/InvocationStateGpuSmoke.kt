package afield.examples.four

import afield.document.graph.Box
import afield.graphics.shader.ShaderKind
import afield.graphics.shader._stateHere
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.util.GpuProbe
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import afield.lang.rectsl.RectAnimationOracle
import afield.lang.rectsl.rectMaterialShaderCode
import afield.lang.stacksl.StackSLCompileOptions
import afield.lang.stacksl.StackSLCompiler
import afield.lang.stacksl.StackSLStateOptions
import kotlin.math.abs
import kotlin.math.pow
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.invocation-state.gpu
requiresDisplay: true
runner: jvm-main
entrypoint: afield.examples.four.InvocationStateGpuSmoke
tags: [smoke, four, gpu, compute, stacksl, glsl, rectsl]
timeoutSec: 180
expect:
  exitCode: 0
  stdoutContains:
    - "invocation state GPU check passed"
*/

/**
 * StackSL state words, plain GLSL's `fieldStateGet` / `fieldStateSet`, and a RectSL material's state words, on the GPU: `latch`, `age`, `rising`, `follow` and a `<<n 1 + >>n` counter, run by
 * two compute modules that share one `stateHere` block and both run every frame, through a scripted
 * input level.
 *
 * What it pins: the counter steps once per frame however many modules use the block (it advances exactly
 * as the renderer's frame counter does, and both modules read the same values); `latch` holds between its
 * thresholds and only there; `age` and `rising` count and pulse on the frame the input crosses; `follow`
 * is `1 - 0.75^k` after `k` frames; and ids past the capacity keep nothing.
 */
object InvocationStateGpuSmoke {
    private const val CAPACITY = 1024
    private const val INVOCATIONS = CAPACITY + 64

    @JvmStatic
    fun main(args: Array<String>) {
        Options.enableVR = false
        val window = Window("Invocation state GPU")
        val renderer = Renderer(window)
        var failed: Int
        try {
            val pump = { window.pollEvents(); renderer.render() }
            failed = GpuProbe(renderer, "invocation-state", pump).use { probe -> run(probe, renderer) }
        } finally {
            renderer.cleanup()
            window.cleanup()
        }
        exitProcess(failed)
    }

    private fun run(probe: GpuProbe, renderer: Renderer): Int {
        val box = Box("invocation-state-smoke").apply { name = "invocation-state-smoke" }
        val state = box._stateHere(capacity = CAPACITY, registers = 8)

        val programs = linkedMapOf(
            "count" to "<<n 1 + >>n <<n",
            "hold" to "input x 0.8 0.7 latch",
            "held" to "input x 0.8 > age",
            "rose" to "input x 0.8 > rising",
            "env" to "1 0.25 0.1 follow"
        )
        val glsl = programs.map { (slot, source) ->
            val result = StackSLCompiler.compile(
                source,
                StackSLCompileOptions(
                    prefix = slot, includeHeader = false, declareSamplers = false,
                    state = StackSLStateOptions({ name -> state.register(slot, name) })
                )
            )
            check(result.ok) { "stack.auto.$slot did not compile: ${result.diagnostics.joinToString()}" }
            state.registersCompiled(slot, result.analysis.stateRegisters.map { it.name }.toSet())
            result.glsl
        }.joinToString("\n")

        val shader = """
            #version 450
            #extension GL_EXT_buffer_reference : require
            layout(local_size_x = 64) in;
            layout(std430, buffer_reference) buffer Vec4s { vec4 v[]; };
            layout(push_constant) uniform Push {
                Vec4s marks;
                Vec4s extra;
                float level;
                uint frame;
            } pc;
            ${state.includeSource(ShaderKind.COMPUTE_SHADER)}
            $glsl
            void main() {
                uint i = gl_GlobalInvocationID.x;
                vec4 x = vec4(pc.level);
                pc.marks.v[i] = vec4(count(x).x, hold(x).x, held(x).x, rose(x).x);
                pc.extra.v[i] = vec4(env(x).x, float(pc.frame), 0.0, 0.0);
            }
        """.trimIndent()

        var level = 0.9f
        val outputs = listOf("a", "b").map { name ->
            val marks = probe.fixture("$name.marks", INVOCATIONS * 4)
            val extra = probe.fixture("$name.extra", INVOCATIONS * 4)
            // Two modules on one block, so the frame number has to hold across both in a frame.
            val stage = probe.stage("state $name", shader) {
                invocationState = state
                ssboResolver = { requested -> state.bufferFor(requested.name, renderer) }
            }.dispatch(groups = INVOCATIONS / 64) {
                bind("marks") { marks }
                bind("extra") { extra }
                bind("level") { level }
                bind("frame") { renderer.frameCounter.toInt() }
            }
            check(stage.valid) { "the state shader did not compile" }
            marks to extra
        }

        // A plain GLSL module on the same block: `fieldStateGet(name)` / `fieldStateSet(name, v)` get their
        // register from the allocation the StackSL slots above used, so its counter must agree with theirs.
        val glslBody = """
            void main() {
                uint i = gl_GlobalInvocationID.x;
                vec4 g = fieldStateGet(glslCount);
                fieldStateSet(glslCount, g + vec4(1.0));
                // Beside it, StackSL's count register read from GLSL, and the block's frame number.
                pc.out_.v[i] = vec4(g.x, fieldStateRead(COUNT_REGISTER).x, float(fieldState.words[0]),
                    float(fieldState.words[4u + COUNT_REGISTER]) * 100.0 + float(fieldState.words[4u + FIELD_STATE_REG_glslCount]));
            }
        """.trimIndent()
        val glslRegisters = state.glslRegisters("glslA", glslBody)
        // A second GLSL module's names, then the first recompiled: the second keeps its register.
        val wake = state.glslRegisters("glslB", glslBody.replace("glslCount", "wake")).getValue("wake")
        state.glslRegisters("glslA", glslBody)
        check(state.registerMap()["glsl.glslB#wake"] == wake) { "recompiling one GLSL module gave back another's register: ${state.registerMap()}" }
        state.glslRegisters("glslB", "")
        check(glslRegisters.keys == setOf("glslCount") && glslRegisters.values.single() !in
            state.registerMap().filterKeys { !it.startsWith("glsl.") }.values) { "the GLSL name did not get a register of its own: ${state.registerMap()}" }
        val glslShader = """
            #version 450
            #extension GL_EXT_buffer_reference : require
            layout(local_size_x = 64) in;
            layout(std430, buffer_reference) buffer Vec4s { vec4 v[]; };
            layout(push_constant) uniform Push { Vec4s out_; } pc;
            ${state.glslIncludeSource(ShaderKind.COMPUTE_SHADER, "glslA")}
            const uint COUNT_REGISTER = ${state.registerMap().getValue("count#n")}u;
            $glslBody
        """.trimIndent()
        val glslOut = probe.fixture("glsl.out", INVOCATIONS * 4)
        val glslStage = probe.stage("state glsl", glslShader) {
            invocationState = state
            ssboResolver = { requested -> state.bufferFor(requested.name, renderer) }
        }.dispatch(groups = INVOCATIONS / 64) {
            bind("out_") { glslOut }
        }
        check(glslStage.valid) { "the GLSL state shader did not compile" }

        // A RectSL material on the same block: its StackSL quote is compiled with the scene, before any
        // block, so its `<<n` is spelled `fieldStateGet(rectmat_count_n)` and gets its register here, from
        // the same allocation, when the module's GLSL is scanned.
        val rectsl = rectMaterialShaderCode(
            RectAnimationOracle.compile(
                "#rectsl\n->wall 4 4 abstract\nmaterial count '( <<n 1 + >>n <<n )\n\"r\" rect 1 ->square count ->material ;\n"
            ).program
        ).compiledMaterials.single()
        check(rectsl.ok && rectsl.keepsState) { "the RectSL material did not compile: ${rectsl.stackSL.diagnostics.joinToString()}" }
        val rectslBody = """
            ${rectsl.stackSL.glsl}
            void main() {
                uint i = gl_GlobalInvocationID.x;
                pc.out_.v[i] = vec4(rectmat_count(vec4(0.0)).x, float(fieldState.words[0]), 0.0, 0.0);
            }
        """.trimIndent()
        state.glslRegisters("rectslA", rectslBody)
        check("glsl.rectslA#rectmat_count_n" in state.registerMap()) { "the RectSL name did not get a register: ${state.registerMap()}" }
        val rectslOut = probe.fixture("rectsl.out", INVOCATIONS * 4)
        val rectslStage = probe.stage("state rectsl", """
            #version 450
            #extension GL_EXT_buffer_reference : require
            layout(local_size_x = 64) in;
            layout(std430, buffer_reference) buffer Vec4s { vec4 v[]; };
            layout(push_constant) uniform Push { Vec4s out_; } pc;
            ${state.glslIncludeSource(ShaderKind.COMPUTE_SHADER, "rectslA")}
            $rectslBody
        """.trimIndent()) {
            invocationState = state
            ssboResolver = { requested -> state.bufferFor(requested.name, renderer) }
        }.dispatch(groups = INVOCATIONS / 64) {
            bind("out_") { rectslOut }
        }
        check(rectslStage.valid) { "the RectSL state shader did not compile" }

        data class Reading(val count: Float, val hold: Float, val age: Float, val rose: Float, val env: Float, val frame: Float,
                           val overflowCount: Float, val overflowHold: Float)

        var glslLead: Float? = null
        var rectslLeadAtStart: Float? = null
        fun read(): Reading {
            probe.idle()
            val (marksA, extraA) = outputs[0]
            val (marksB, extraB) = outputs[1]
            val a = probe.read(marksA)
            val b = probe.read(marksB)
            val ea = probe.read(extraA)
            val eb = probe.read(extraB)
            // Every id under the capacity agrees with id 0, and the second module with the first.
            for (i in 0 until CAPACITY) for (c in 0 until 4) {
                if (a[i * 4 + c] != a[c]) probe.fail("id $i lane $c reads ${a[i * 4 + c]}, id 0 reads ${a[c]}")
                if (b[i * 4 + c] != a[i * 4 + c]) probe.fail("the second module reads ${b[i * 4 + c]} at id $i lane $c, the first ${a[i * 4 + c]}")
            }
            probe.exactly("second module's follow", eb[0], ea[0])
            val g = probe.read(glslOut)
            probe.exactly("the GLSL counter has counted every frame of the block before this one", g[0], g[2] - 1)
            probe.exactly("GLSL reads StackSL's register as StackSL does", g[1], a[0])
            // StackSL's counter is one behind: read from GLSL its register holds the same, and both registers
            // were handed out before the first frame, so the StackSL modules missed the block's first frame
            // (a harness start-up question, not the read and write). It must step with the GLSL one after.
            println("glsl-vs-stacksl: glsl g=${g[0]} stacksl-reg-from-glsl=${g[1]} stacksl count=${a[0]} block frame=${g[2]} born(count*100+glsl)=${g[3]} renderer frame=${ea[1]}")
            val lead = g[0] - a[0]
            if (glslLead == null) glslLead = lead
            probe.exactly("the GLSL module's fieldStateGet steps with StackSL's <<n", lead, glslLead)
            probe.atMost("and starts at most a frame apart", abs(lead), 1.0)
            for (i in 0 until CAPACITY) if (g[i * 4] != g[0]) probe.fail("the GLSL module reads ${g[i * 4]} at id $i, ${g[0]} at id 0")
            if (g[CAPACITY * 4] != 0f) probe.fail("the GLSL module keeps a count past the capacity: ${g[CAPACITY * 4]}")
            // The RectSL material's counter: its own register, stepping with the others.
            val r = probe.read(rectslOut)
            println("rectsl-vs-stacksl: rectsl count=${r[0]} stacksl count=${a[0]} glsl count=${g[0]} block frame=${r[1]}")
            val rectslLead = r[0] - a[0]
            if (rectslLeadAtStart == null) rectslLeadAtStart = rectslLead
            probe.exactly("the RectSL material's <<n steps with StackSL's", rectslLead, rectslLeadAtStart)
            probe.atMost("and starts at most a frame apart", abs(rectslLead), 1.0)
            for (i in 0 until CAPACITY) if (r[i * 4] != r[0]) probe.fail("the RectSL module reads ${r[i * 4]} at id $i, ${r[0]} at id 0")
            if (r[CAPACITY * 4] != 0f) probe.fail("the RectSL module keeps a count past the capacity: ${r[CAPACITY * 4]}")
            val over = CAPACITY * 4
            return Reading(a[0], a[1], a[2], a[3], ea[0], ea[1], a[over], a[over + 1])
        }

        fun phase(newLevel: Float, frames: Int): Reading {
            level = newLevel
            probe.pumpFrames(frames)
            return read()
        }

        val start = phase(0.9f, 6)
        probe.exactly("latch above on", start.hold, 1f)
        probe.exactly("age counts the frames it has been on", start.age, start.count + 1)
        probe.exactly("rising is over after the first frame", start.rose, 0f)
        probe.atMost("follow is 1 - 0.75^k", abs(start.env - (1.0 - 0.75.pow(start.count.toDouble() + 1))), 1e-5)
        probe.exactly("an id past the capacity keeps no count", start.overflowCount, 0f)

        val band = phase(0.75f, 4)
        probe.exactly("the counter steps once a frame, as the renderer's frame counter does", band.count - start.count, band.frame - start.frame)
        probe.atLeast("frames ran", band.count - start.count, 4)
        probe.exactly("latch holds inside the band", band.hold, 1f)
        probe.exactly("an id past the capacity does not hold", band.overflowHold, 0f)
        probe.exactly("age is 0 while off", band.age, 0f)

        val off = phase(0.6f, 2)
        probe.exactly("latch releases below off", off.hold, 0f)
        val stillOff = phase(0.75f, 2)
        probe.exactly("latch stays off inside the band", stillOff.hold, 0f)

        val on = phase(0.85f, 1)
        probe.exactly("latch turns on above on", on.hold, 1f)
        probe.exactly("rising on the frame it turns on", on.rose, 1f)
        probe.exactly("age 1 on the first frame", on.age, 1f)
        val next = phase(0.85f, 1)
        probe.exactly("rising only on that frame", next.rose, 0f)
        probe.exactly("age 2 on the second", next.age, 2f)
        probe.exactly("the counter still steps once a frame", next.count - start.count, next.frame - start.frame)

        val verdict = probe.verdict("invocation state")
        if (verdict == 0) println("invocation state GPU check passed (StackSL, GLSL and RectSL): count=${next.count} frames=${next.frame - start.frame + start.count}")
        return verdict
    }
}
