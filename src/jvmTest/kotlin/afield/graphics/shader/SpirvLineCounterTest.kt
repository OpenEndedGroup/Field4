package afield.graphics.shader

import afield.runtime.bytecode.LineHeat
import org.lwjgl.system.MemoryStack
import org.lwjgl.system.MemoryUtil
import org.lwjgl.util.spvc.Spvc
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [SpirvLineCounter] over GLSL written to be awkward: which lines share a counter, which have none, and that every
 * counted module is one SPIRV-Cross can read and glslang can compile again.
 */
class SpirvLineCounterTest {
    private fun compile(source: String, kind: ShaderKind, resolver: ShaderIncludeResolver? = null, lines: Boolean = true): ByteArray {
        val spirv = ShaderSPIRVUtils.compileShader(ShaderCompileSource("test", source, resolver), kind, debugLines = lines)
        return ByteArray(spirv.bytecode()!!.remaining()).also { spirv.bytecode()!!.get(it); spirv.free() }
    }

    private fun direct(bytes: ByteArray): ByteBuffer =
        ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder()).also { it.put(bytes); it.flip() }

    /** The GLSL SPIRV-Cross reads [bytes] as. Throws when it is not a well-formed module. */
    private fun decompile(bytes: ByteArray): String = MemoryStack.stackPush().use { stack ->
        val p = stack.mallocPointer(1)
        check(Spvc.spvc_context_create(p) == 0)
        val context = p[0]
        try {
            val words = direct(bytes).asIntBuffer()
            fun ok(result: Int) = check(result == 0) { Spvc.spvc_context_get_last_error_string(context) ?: "spvc $result" }
            ok(Spvc.spvc_context_parse_spirv(context, words, words.remaining().toLong(), p))
            ok(Spvc.spvc_context_create_compiler(context, Spvc.SPVC_BACKEND_GLSL, p[0], Spvc.SPVC_CAPTURE_MODE_TAKE_OWNERSHIP, p))
            val compiler = p[0]
            ok(Spvc.spvc_compiler_create_compiler_options(compiler, p))
            val options = p[0]
            ok(Spvc.spvc_compiler_options_set_uint(options, Spvc.SPVC_COMPILER_OPTION_GLSL_VERSION, 460))
            ok(Spvc.spvc_compiler_options_set_bool(options, Spvc.SPVC_COMPILER_OPTION_GLSL_VULKAN_SEMANTICS, true))
            ok(Spvc.spvc_compiler_install_compiler_options(compiler, options))
            ok(Spvc.spvc_compiler_compile(compiler, p))
            MemoryUtil.memUTF8(p[0])
        } finally {
            Spvc.spvc_context_destroy(context)
        }
    }

    private fun count(source: String, kind: ShaderKind, mode: LineCounting = LineCounting.EXACT, highlight: Boolean = false, resolver: ShaderIncludeResolver? = null): CountedSpirv {
        val counted = SpirvLineCounter.instrument(direct(compile(source, kind, resolver)), kind, mode, highlight)
        val back = decompile(counted.words)
        compile(back, kind, lines = false)
        return counted
    }

    private fun CountedSpirv.slotsOf(line: Int, file: String = "test") = slots.indices.filter { SpirvLine(file, line) in slots[it] }.toSet()

    private val fragmentHead = "#version 460\nlayout(location = 0) in vec2 uv;\nlayout(location = 0) out vec4 o;\n"

    @Test
    fun unbracedArmsAreCountedApart() {
        val c = count(fragmentHead + """void main() {
            float a = uv.x;
            if (a > 0.5)
                a = 1.0;
            else if (a > 0.2)
                a = 2.0;
            else
                for (int i = 0; i < 4; i++)
                    a += float(i);
            o = vec4(a);
        }""", ShaderKind.FRAGMENT_SHADER)
        val arms = listOf(6, 7, 9, 12, 13).map { c.slotsOf(it) }
        assertTrue(arms.all { it.isNotEmpty() })
        assertEquals(arms.sumOf { it.size }, arms.flatten().toSet().size, "each arm has counters of its own: $arms")
        assertEquals(setOf(c.entry), c.slotsOf(5))
        assertTrue(c.slotsOf(10).isEmpty(), "a bare else has no code")
    }

    @Test
    fun theLineAfterAnEarlyExitIsCountedApart() {
        val c = count(fragmentHead + """float f(float x) {
            if (x < 0.1) return 0.0;
            return x * 2.0;
        }
        void main() {
            if (uv.x > 0.9) discard;
            o = vec4(f(uv.y));
        }""", ShaderKind.FRAGMENT_SHADER)
        assertTrue(c.slotsOf(6).intersect(c.slotsOf(5)).isEmpty())
        assertTrue(c.entry !in c.slotsOf(10))
        assertEquals(c.slotsOf(4).single(), c.slotsOf(5).min(), "a function's header counts its calls")
    }

    @Test
    fun aCallThatMayDiscardSplitsTheBlockAfterIt() {
        val c = count(fragmentHead + """void maybe(float x) {
            if (x > 0.5) discard;
        }
        void outer(float x) {
            maybe(x);
        }
        void main() {
            float a = uv.x;
            outer(a);
            a += 1.0;
            o = vec4(a);
        }""", ShaderKind.FRAGMENT_SHADER)
        assertEquals(setOf(c.entry), c.slotsOf(11))
        assertTrue(c.entry !in c.slotsOf(13), "a pixel discarded inside outer() never reaches the next line")
        assertEquals(c.slotsOf(13), c.slotsOf(14))
    }

    @Test
    fun switchCasesFallThroughAndMacrosHoldTheirLines() {
        val c = count(fragmentHead + """#define TWICE(x) if ((x) > 0.5) { \
                x *= 2.0; \
            }
        void main() { /* a { comment } */ float a = uv.x; // if (a) {
            TWICE(a)
            #if 0
            a = 100.0;
            #endif
            switch (int(a * 3.0)) {
                case 0: a = 1.0; break;
                case 1:
                    a = 2.0;
                default:
                    a = 3.0;
            }
            do { a -= 1.0; } while (a > 3.0);
            o = vec4(a);
        }""", ShaderKind.FRAGMENT_SHADER)
        assertTrue(c.slotsOf(8).size >= 2, "a macro's arms are on the line that uses it")
        assertTrue(c.slotsOf(4).isEmpty())
        assertTrue(c.slotsOf(10).isEmpty(), "an #if 0 line has no code")
        assertTrue(c.slotsOf(15).isNotEmpty() && c.slotsOf(17).isNotEmpty())
        assertTrue(c.slotsOf(15).intersect(c.slotsOf(17)).isEmpty())
    }

    @Test
    fun anIncludedLineIsReportedInItsOwnText() {
        val resolver = ShaderIncludeResolver { ShaderIncludeResolution("lib.glsl", "float lib(float x) {\n  if (x > 0.5)\n    return 1.0;\n  return x;\n}\n") }
        val c = count(fragmentHead + "#include \"lib\"\nvoid main() {\n  o = vec4(lib(uv.x));\n}\n", ShaderKind.FRAGMENT_SHADER, resolver = resolver)
        assertTrue(c.slotsOf(3, "lib.glsl").isNotEmpty())
        assertNotEquals(c.slotsOf(3, "lib.glsl"), c.slotsOf(4, "lib.glsl"))
        assertTrue(c.slotsOf(3).isEmpty())
        assertEquals(setOf(c.entry), c.slotsOf(6))
    }

    @Test
    fun everyStageAndModeSurvivesARoundTrip() {
        val compute = """#version 460
            #extension GL_EXT_buffer_reference : require
            layout(local_size_x = 8) in;
            layout(buffer_reference, std430) buffer Data { float v[]; };
            layout(push_constant) uniform P { Data data; int n; } p;
            shared float s;
            void main() {
                float t = 0.0;
                while (true) { t += 1.0; if (t > float(p.n)) break; else continue; }
                barrier();
                p.data.v[gl_GlobalInvocationID.x] = t > 3.0 && p.n > 2 ? t : -t;
            }"""
        val vertex = "#version 460\nlayout(location=0) in vec3 position;\nvoid main() {\n  gl_Position = vec4(position, 1.0);\n  if (gl_VertexIndex > 3) gl_Position.x *= 2.0;\n}"
        for (mode in listOf(LineCounting.EXACT, LineCounting.HIT_OR_MISS)) {
            count(compute, ShaderKind.COMPUTE_SHADER, mode)
            count(vertex, ShaderKind.VERTEX_SHADER, mode)
            assertTrue(count(fragmentHead + "void main() {\n  if (uv.x > 0.5) { o = vec4(1.0); return; }\n  o = vec4(uv, 0.0, 1.0);\n}", ShaderKind.FRAGMENT_SHADER, mode, highlight = true).canHighlight)
        }
    }

    @Test
    fun theDepthTestComesFirstOnlyWhereNothingCouldTell() {
        fun early(body: String, head: String = "") = count(fragmentHead + head + "void main() {\n$body\n}", ShaderKind.FRAGMENT_SHADER).afterDepthTest
        assertTrue(early("o = vec4(uv, 0, 1);"))
        assertFalse(early("if (uv.x > 0.5) discard; o = vec4(1);"))
        assertFalse(early("gl_FragDepth = uv.x; o = vec4(1);"))
        assertFalse(early("b.x = 1.0; o = vec4(1);", "layout(std430, binding = 3) buffer B { float x; } b;\n"))
        assertTrue(early("o = vec4(b.x);", "layout(std430, binding = 3) buffer B { float x; } b;\n"))
    }

    @Test
    fun theCountersTakeABindingTheStageLeavesFree() {
        val mine = SpirvLineCounter.FIRST_BINDING + ShaderKind.FRAGMENT_SHADER.ordinal
        val c = count(fragmentHead + "layout(std430, binding = $mine) buffer B { float x; } b;\nvoid main() { o = vec4(b.x); }", ShaderKind.FRAGMENT_SHADER)
        assertNotEquals(mine, c.binding)
    }

    @Test
    fun countingLeavesTheUncountedCompileAlone() {
        val source = fragmentHead + "void main() {\n  if (uv.x > 0.5) o = vec4(1.0); else o = vec4(0.0);\n}"
        // Not `compile`: with validation on, the debug information in the code names its source, and this one differs.
        val before = Introspection(source, ShaderKind.FRAGMENT_SHADER).code.bytecode()!!.let { b -> ByteArray(b.remaining()).also { b.get(it) } }
        val counts = ShaderLineCounts()
        val counted = Introspection(source, ShaderKind.FRAGMENT_SHADER).countedBy(counts)
        val after = ByteArray(counted.code.bytecode()!!.remaining()).also { counted.code.bytecode()!!.get(it) }
        assertFalse(before.contentEquals(after))
        assertTrue(counted.ssbo.isEmpty(), "the box's bindings never see the counters")
        assertEquals(1, counted.storage.size)
        for (off in listOf(null, ShaderLineCounts(LineCounting.OFF))) {
            val plain = Introspection(source, ShaderKind.FRAGMENT_SHADER).countedBy(off)
            assertContentEquals(before, ByteArray(plain.code.bytecode()!!.remaining()).also { plain.code.bytecode()!!.get(it) })
            assertNull(plain.lineCounts)
        }
    }

    @Test
    fun aCompileErrorIsStillAtTheAuthorsLine() {
        val e = assertFailsWith<CompilerError> { Introspection(fragmentHead + "void main() {\n  o = nothing;\n}", ShaderKind.FRAGMENT_SHADER).countedBy(ShaderLineCounts()) }
        assertEquals(5, numberFromErrorMessage(e.message))
    }

    @Test
    fun templatesMoveLinesAndTheirOriginsFollow() {
        val source = "#version 460\r\nfloat a = 1;\n{% property \"x\" %}\n#define M \\\n  2\nfloat b = {{ k }};\n"
        val expanded = ShaderTexts.mark(source, "u/fragment")
            .replace("{% property \"x\" %}", ShaderTexts.mark("one\ntwo", "v/fragment")).replace("{{ k }}", "3")
        val lines = ShaderTexts.unmark(expanded, "u/fragment")
        assertEquals("#version 460\r\nfloat a = 1;\none\ntwo\n#define M \\\n  2\nfloat b = 3;\n", lines.text)
        assertEquals(
            listOf(SpirvLine("u/fragment", 1), SpirvLine("u/fragment", 2), SpirvLine("v/fragment", 1), SpirvLine("v/fragment", 2), null,
                SpirvLine("u/fragment", 5), SpirvLine("u/fragment", 6), SpirvLine("u/fragment", 7)),
            lines.origins.toList())
    }

    @Test
    fun anUncalledFunctionIsKnownToBeAbsent() {
        val source = fragmentHead + "// float ghost() {\nfloat used(float x) {\n  return x;\n}\nfloat never(\n  float x) {\n  if (x > 1.0) { return 2.0; }\n  return x;\n}\nvoid main() {\n  o = vec4(used(uv.x));\n}"
        val counts = ShaderLineCounts()
        Introspection(source, ShaderKind.FRAGMENT_SHADER).countedBy(counts)
        assertEquals((8..12).toList(), counts.stages.getValue("fragment").absentLines(source))
    }

    @Test
    fun whatCannotBeCountedIsRefusedAndRunsAsItWas() {
        val source = fragmentHead + "void main() {\n  o = vec4(float(__LINE__));\n}"
        val counts = ShaderLineCounts()
        val i = Introspection(source, ShaderKind.FRAGMENT_SHADER).countedBy(counts)
        assertNull(i.lineCounts)
        assertTrue(counts.refusals.getValue("fragment").contains("__LINE__"))
    }

    /** `moduleHere { lineCounts = ... }` was overwritten by the box's own setting, which is usually none. */
    @Test
    fun countsNamedByAModuleBecomeItsBoxesUntilARunStopsNamingThem() {
        val box = afield.document.graph.Box("names-its-own-counts")
        val own = ShaderLineCounts()
        adoptModuleLineCounts(box, own, "graphics")
        assertTrue(box._shaderLineCounts === own)
        adoptModuleLineCounts(box, null, "compute")
        assertTrue(box._shaderLineCounts === own, "the box's compute module says nothing about its graphics one")
        adoptModuleLineCounts(box, null, "graphics")
        assertEquals(null, box._shaderLineCounts)

        val here = box.shaderLineCountsHere()
        adoptModuleLineCounts(box, null, "graphics")
        assertTrue(box._shaderLineCounts === here, "shaderLineCountsHere() lasts until it is called with OFF")
    }

    @Test
    fun labelsFitTheMargin() {
        assertEquals(listOf("9,999", "10.0k", "123k", "2.1M", "4.3G"), listOf(9_999L, 10_000L, 123_456L, 2_073_600L, 4_294_967_296L).map(ShaderLineHeat::compact))
        assertTrue(ShaderLineHeat.isShader("fragment") && ShaderLineHeat.isShader("compute_s") && !ShaderLineHeat.isShader("code"))
        assertEquals(LineHeat.codeHash("a\r\nb"), LineHeat.codeHash("a\nb"))
    }

    /** Every complete GLSL stage kept as a file here that compiles by itself: counted, it must still be a valid module. */
    @Test
    fun anEditNotYetRunMovesTheCountsWithTheirLinesAndLeavesItsOwnWithout() {
        fun places(now: String) = (1..4).map(ShaderLineHeat.linesNow("a\nb\nc\nd", now))
        assertEquals(listOf(1, 2, 3, 4), places("a\nb\nc\nd"))
        assertEquals(listOf(1, null, 3, 4), places("a\nB\nc\nd"))
        assertEquals(listOf(1, 2, 4, 5), places("a\nb\nnew\nc\nd"))
        assertEquals(listOf(1, null, 2, 3), places("a\nc\nd"))
        assertEquals(listOf(1, 2, 3, 5), places("a\nb\nc\nc\nd"), "a repeated line is matched once")
    }

    @Test
    fun theRepositorysOwnShadersSurvive() {
        val kinds = mapOf("frag" to ShaderKind.FRAGMENT_SHADER, "vert" to ShaderKind.VERTEX_SHADER, "comp" to ShaderKind.COMPUTE_SHADER,
            "mesh" to ShaderKind.MESH_SHADER, "task" to ShaderKind.TASK_SHADER, "fragment" to ShaderKind.FRAGMENT_SHADER, "vertex" to ShaderKind.VERTEX_SHADER, "compute" to ShaderKind.COMPUTE_SHADER)
        val dump = System.getenv("AFIELD_LINE_COUNT_SWEEP")?.let(::File)?.also { it.mkdirs() }
        var files = 0; var compiled = 0; var counted = 0; var slots = 0
        val failures = mutableListOf<String>()
        listOf("src/jvmMain/resources", "src/commonMain/resources", "public/docs/assets", "templates").map(::File).forEach { root ->
            root.walkTopDown().onEnter { it.name != "node_modules" }.filter { it.isFile && it.extension in setOf("glsl", "frag", "vert", "comp", "mesh", "task") }.forEach { file ->
                val kind = kinds[file.extension] ?: Regex("_(fragment|vertex|compute|mesh|task)_?\\.glsl$").find(file.name)?.let { kinds[it.groupValues[1]] } ?: return@forEach
                files++
                val source = file.readText()
                val plain = runCatching { compile(source, kind) }.getOrNull() ?: return@forEach
                compiled++
                try {
                    val c = SpirvLineCounter.instrument(direct(plain), kind, LineCounting.EXACT, highlight = kind == ShaderKind.FRAGMENT_SHADER)
                    slots += c.slots.size
                    dump?.resolve("${compiled}_${file.nameWithoutExtension.takeLast(60)}.spv")?.writeBytes(c.words)
                    if (kind != ShaderKind.MESH_SHADER && kind != ShaderKind.TASK_SHADER) decompile(c.words)
                    counted++
                } catch (t: Throwable) {
                    failures += "${file.path}: ${t.message}"
                }
            }
        }
        println("line counter sweep: $files files, $compiled compile by themselves, $counted of those counted, $slots counters")
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
        assertTrue(compiled > 20, "the sweep found only $compiled shaders to try")
    }
}
