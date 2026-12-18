package afield.lang.stacksl

import afield.document.graph.Box
import afield.graphics.shader.Introspection
import afield.graphics.shader.ShaderKind
import afield.graphics.vulkan.util.ShaderInvocationState
import afield.graphics.vulkan.util.invocationKeyIncludeSource
import afield.lang.stacksl.cpu.CpuRaster
import afield.lang.stacksl.cpu.StackSLCpu
import afield.lang.stacksl.cpu.StackSLIntervals
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * StackSL's random words (`StackSLRandom.kt`), run on the CPU backend over a raster of invocations and
 * measured: each distribution's moments, the lowercase words changing with time while the capitalised
 * ones hold, streams that are independent unless `@k` shares them, the suffix forms, the refusal on a
 * host with no key, and the GLSL compiling with shaderc in each stage beside its key include.
 */
class StackSLRandomTest {

    private val size = 96

    /** A template that hands the program `vec4(uv, 0, time)` and returns its value unclamped. */
    private fun template(time: Float) = """
        #version 450
        layout(location = 0) in vec2 fragUV;
        layout(location = 0) out vec4 outColor;

        {{ stack.auto.program }}

        void main() {
            outColor = program(vec4(fragUV, 0.0, $time));
        }
    """.trimIndent()

    private fun render(program: String, time: Float = 1.25f): CpuRaster =
        StackSLCpu.renderFragment(StackSLCpu.expandStackAuto(template(time), program), size, size)

    private fun lane(raster: CpuRaster, channel: Int): DoubleArray =
        DoubleArray(raster.width * raster.height) { raster.rgba[it * 4 + channel].toDouble() }

    private fun mean(v: DoubleArray) = v.average()
    private fun variance(v: DoubleArray): Double { val m = mean(v); return v.sumOf { (it - m) * (it - m) } / v.size }
    private fun correlation(a: DoubleArray, b: DoubleArray): Double {
        val ma = mean(a); val mb = mean(b)
        var ab = 0.0; var aa = 0.0; var bb = 0.0
        for (i in a.indices) { ab += (a[i] - ma) * (b[i] - mb); aa += (a[i] - ma) * (a[i] - ma); bb += (b[i] - mb) * (b[i] - mb) }
        return ab / sqrt(aa * bb)
    }

    private fun compile(source: String, key: String? = STACKSL_INVOCATION_KEY_CALL, state: StackSLStateOptions? = null,
                        populations: StackSLPopulationOptions? = null) =
        StackSLCompiler.compile(source, StackSLCompileOptions(prefix = "program", includeHeader = false, declareSamplers = false,
            invocationKey = key, state = state, populations = populations))

    @Test
    fun `rand is uniform on 0 to 1 with independent lanes and pixels`() {
        val r = render("rand")
        val x = lane(r, 0)
        assertTrue(x.all { it >= 0.0 && it < 1.0 })
        assertEquals(0.5, mean(x), 0.01)
        assertEquals(1.0 / 12.0, variance(x), 0.004)
        // Ten equal bins, each within 15% of its share.
        val bins = IntArray(10).also { b -> x.forEach { b[(it * 10).toInt().coerceIn(0, 9)]++ } }
        bins.forEach { assertEquals(x.size / 10.0, it.toDouble(), x.size / 10.0 * 0.15) }
        for (a in 0 until 4) for (b in a + 1 until 4) assertTrue(abs(correlation(lane(r, a), lane(r, b))) < 0.03, "lanes $a and $b correlate")
        // The pixel to the right.
        val right = DoubleArray(x.size) { i -> if (i % size == size - 1) x[i - 1] else x[i + 1] }
        assertTrue(abs(correlation(x, right)) < 0.03, "neighbouring pixels correlate")
    }

    @Test
    fun `lowercase draws again when time moves and capitalised holds`() {
        val fresh = lane(render("rand", 1.0f), 0) to lane(render("rand", 1.0f + 1f / 60f), 0)
        val fixed = lane(render("Rand", 1.0f), 0) to lane(render("Rand", 7.5f), 0)
        assertTrue(abs(correlation(fresh.first, fresh.second)) < 0.03, "rand did not change between frames")
        assertTrue(fixed.first.contentEquals(fixed.second), "Rand changed with time")
        assertTrue(lane(render("rand", 1.0f), 0).contentEquals(fresh.first), "rand is not a function of its moment")
    }

    @Test
    fun `each occurrence has its own stream and @k shares one`() {
        val own = lane(render("Rand x Rand x vec2"), 0) to lane(render("Rand x Rand x vec2"), 1)
        assertTrue(abs(correlation(own.first, own.second)) < 0.03)
        val shared = render("Rand@3 x Rand@3 x vec2")
        assertTrue(lane(shared, 0).contentEquals(lane(shared, 1)), "two @3 draws differ")
        val error = compile("Rand@300")
        assertFalse(error.ok)
    }

    @Test
    fun `a suffix scales the token and keeps its draw when the number changes`() {
        val three = lane(render("3.R"), 0)
        val four = lane(render("4.R"), 0)
        assertTrue(three.all { it >= 0.0 && it < 3.0 })
        for (i in three.indices) assertEquals(three[i] * 4.0 / 3.0, four[i], 1e-5)
        // The same draw as `3 Rand *` in the same position.
        assertTrue(three.contentEquals(lane(render("3 Rand *"), 0)))
        // Any token, here a mark and a definition.
        assertTrue(compile("input x >bar <bar.r 3 * input x *").ok)
        val definition = compile(": sz drop 2 ; sz.R")
        assertTrue(definition.ok, definition.diagnostics.joinToString())
        val range = lane(render("0.2..0.8.r"), 0)
        assertTrue(range.all { it >= 0.2 - 1e-6 && it <= 0.8 + 1e-6 })
        assertEquals(0.5, mean(range), 0.01)
    }

    @Test
    fun `existing dot words and channel suffixes keep their meaning`() {
        val gradient = compile("input gradient.r", key = null)
        assertTrue(gradient.analysis.requiredHelpers.none { it == "random" }, "gradient.r became a random draw")
        val red = compile("3r", key = null)
        assertTrue(red.ok && !red.analysis.usesInvocationKey, "3r is still the red channel")
        assertTrue(compile("red blue 0.5 mix.c", key = null).ok)
        assertTrue(compile("0.5 0.6 ema.sc", key = null).ok)
    }

    @Test
    fun `a program's own definition or mark of a random word's name wins`() {
        val defined = compile(": disc drop 0.5 ; p disc", key = null)
        assertTrue(defined.ok && !defined.analysis.usesInvocationKey, defined.diagnostics.joinToString())
        val marked = compile("input x >coin coin", key = null)
        assertTrue(marked.ok && !marked.analysis.usesInvocationKey, marked.diagnostics.joinToString())
        assertFalse(compile(": uv drop 0.5 ; uv", key = null).ok, "an older builtin can still not be shadowed")
    }

    @Test
    fun `a host with no key refuses the words`() {
        for (program in listOf("rand", "3.r", "Gauss", "0.5 coin", "id", "0.1..0.2.R")) {
            val result = compile(program, key = null)
            assertFalse(result.ok, "$program compiled with no key")
            assertTrue(result.diagnostics.any { "invocation's key" in it.message }, result.diagnostics.joinToString())
        }
        assertTrue(compile("rand").analysis.usesInvocationKey)
        assertFalse(compile("uv fbm").analysis.usesInvocationKey)
    }

    @Test
    fun `the distributions have their moments`() {
        val gauss = lane(render("gauss"), 0)
        assertEquals(0.0, mean(gauss), 0.03)
        assertEquals(1.0, variance(gauss), 0.05)
        val jitter = lane(render("jitter"), 0)
        assertTrue(jitter.all { it >= -1.0 && it < 1.0 })
        assertEquals(0.0, mean(jitter), 0.02)
        val expo = lane(render("expo"), 0)
        assertTrue(expo.all { it >= 0.0 })
        assertEquals(1.0, mean(expo), 0.04)
        for ((lambda, tolerance) in listOf(4.0 to 0.1, 50.0 to 0.5)) {
            val counts = lane(render("$lambda poisson"), 0)
            assertTrue(counts.all { it >= 0.0 && it == floor(it) }, "poisson($lambda) gave a non-count")
            assertEquals(lambda, mean(counts), tolerance)
            assertEquals(lambda, variance(counts), lambda * 0.1)
        }
        val coin = lane(render("0.3 coin"), 0)
        assertTrue(coin.all { it == 0.0 || it == 1.0 })
        assertEquals(0.3, mean(coin), 0.02)
        assertEquals(0.5, mean(lane(render("coin"), 0)), 0.02)
        val dice = lane(render("dice"), 0)
        assertEquals((0..5).map { it.toDouble() }.toSet(), dice.toSet())
        assertEquals(2.5, mean(dice), 0.06)
        val either = render("red blue 0.25 either")
        val reds = lane(either, 0)
        assertTrue(reds.indices.all { (reds[it] == 1.0) != (either.rgba[it * 4 + 2] == 1.0f) }, "either mixed the channels")
        assertEquals(0.25, mean(reds), 0.02)
    }

    @Test
    fun `the shapes are on and inside the unit sphere and disc`() {
        val sphere = render("sphere")
        val ball = render("ball")
        val disc = render("disc")
        val n = size * size
        var meanZ = 0.0
        var insideHalf = 0
        for (i in 0 until n) {
            val s = sphere.rgba
            val len = sqrt((s[i * 4] * s[i * 4] + s[i * 4 + 1] * s[i * 4 + 1] + s[i * 4 + 2] * s[i * 4 + 2]).toDouble())
            assertEquals(1.0, len, 1e-4)
            assertEquals(0f, s[i * 4 + 3])
            meanZ += s[i * 4 + 2]
            val b = ball.rgba
            val r = sqrt((b[i * 4] * b[i * 4] + b[i * 4 + 1] * b[i * 4 + 1] + b[i * 4 + 2] * b[i * 4 + 2]).toDouble())
            assertTrue(r <= 1.0 + 1e-5)
            if (r < 0.5) insideHalf++
            val d = disc.rgba
            assertTrue(d[i * 4] * d[i * 4] + d[i * 4 + 1] * d[i * 4 + 1] <= 1f + 1e-5f)
            assertEquals(0f, d[i * 4 + 2])
        }
        assertEquals(0.0, meanZ / n, 0.02)
        // A uniform ball has an eighth of its points inside half its radius.
        assertEquals(0.125, insideHalf.toDouble() / n, 0.015)
    }

    @Test
    fun `hold steps and wander glides`() {
        val a = lane(render("0.5 hold", 3.0f), 0)
        val b = lane(render("0.5 hold", 3.01f), 0)
        val same = a.indices.count { a[it] == b[it] }
        // Staggered: about 2% of invocations change in a hundredth of a second when each changes every half second.
        assertTrue(same > a.size * 0.95 && same < a.size, "hold changed $same of ${a.size}")
        val w0 = lane(render("2 wander", 3.0f), 0)
        val w1 = lane(render("2 wander", 3.001f), 0)
        assertTrue(w0.indices.all { abs(w0[it] - w1[it]) < 0.02 }, "wander jumped")
        assertTrue(w0.all { it in 0.0..1.0 })
    }

    @Test
    fun `id is the key, and the CPU key is a pixel grid over fragUV`() {
        val r = render("id")
        // Column 3 of a 96-pixel raster has fragUV.x 3.5/96; rows count the other way up, as fragUV.y does.
        val i = 5 * size + 3
        assertEquals(floor(3.5 / size * 4096).toFloat(), r.rgba[i * 4])
        assertTrue(r.rgba[i * 4 + 1] in setOf(floor(5.5 / size * 4096).toFloat(), floor((size - 5.5) / size * 4096).toFloat()))
        val keys = (0 until size * size).map { r.rgba[it * 4] to r.rgba[it * 4 + 1] }.toSet()
        assertEquals(size * size, keys.size, "two pixels share a key")
    }

    @Test
    fun `an interval bound holds the draw inside its range`() {
        val glsl = StackSLCpu.expandStackAuto(template(1f), "0.25 rand * 0.5 +")
        val bound = StackSLIntervals.enclosePixels(glsl, 0, 0, 15, 15, size, size)
        assertTrue(bound.certified, bound.toString())
        assertTrue(bound.lo[0] >= 0.5f - 1e-6f && bound.hi[0] <= 0.75f + 1e-6f, bound.toString())
    }

    @Test
    fun `definitions draw a stream per call site that edits elsewhere do not move`() {
        val twice = render(": jit drop Rand ; input jit x input jit x vec2")
        assertTrue(abs(correlation(lane(twice, 0), lane(twice, 1))) < 0.03, "two calls drew the same stream")
        // A draw added after the calls leaves both calls' streams where they were.
        val more = render(": jit drop Rand ; input jit x input jit x vec2 Rand drop")
        assertTrue(lane(twice, 0).contentEquals(lane(more, 0)) && lane(twice, 1).contentEquals(lane(more, 1)))
    }

    @Test
    fun `the GLSL compiles with shaderc in every stage beside its key include`() {
        val program = compile("rand jitter + gauss + expo + 3 poisson + coin + dice + sphere + ball + disc + " +
            "red blue either + 0.5 hold + 2 wander + id + 0.1..0.2.R + Rand@1 +")
        assertTrue(program.ok, program.diagnostics.joinToString())
        for (stage in listOf(ShaderKind.COMPUTE_SHADER, ShaderKind.VERTEX_SHADER, ShaderKind.FRAGMENT_SHADER)) {
            val include = invocationKeyIncludeSource(stage)!!
            // Twice, as two slots of one shader bring it: the guard keeps one copy.
            val source = stageSource(stage, include + include, program.glsl)
            assertTrue(Introspection(source, stage, sourceName = "random-$stage").valid, "the $stage did not compile")
            val withId = stageSource(stage, "#define FIELD_INVOCATION_ID 7u\n$include", program.glsl)
            assertTrue(Introspection(withId, stage, sourceName = "random-id-$stage").valid, "the $stage with FIELD_INVOCATION_ID did not compile")
        }
        assertNull(invocationKeyIncludeSource(ShaderKind.GEOMETRY_SHADER))
    }

    @Test
    fun `walk keeps its sum in a state register and compiles with the state include`() {
        val state = ShaderInvocationState(Box("random-walk"), capacity = 64, registers = 4)
        val names = mutableMapOf<String, Int>()
        val result = compile("0.1 walk", state = StackSLStateOptions({ names.getOrPut(it) { names.size } }))
        assertTrue(result.ok, result.diagnostics.joinToString())
        assertEquals(1, result.analysis.stateRegisters.size)
        assertTrue("fieldStateRead" in result.glsl && "fieldStateWrite" in result.glsl)
        val include = state.includeSource(ShaderKind.COMPUTE_SHADER) + "\n" + invocationKeyIncludeSource(ShaderKind.COMPUTE_SHADER)
        assertTrue(Introspection(stageSource(ShaderKind.COMPUTE_SHADER, include, result.glsl), ShaderKind.COMPUTE_SHADER,
            sourceName = "random-walk").valid)
        assertFalse(compile("0.1 walk").ok, "walk compiled with no state block")
    }

    @Test
    fun `the population draws record their operand and read the sketch`() {
        val result = compile("input x 0.3 pquant input y pdraw + input x Pnormal +", populations = StackSLPopulationOptions({ it }))
        assertTrue(result.ok, result.diagnostics.joinToString())
        assertEquals(2, result.analysis.populations.size, "input x is one population, input y another")
        assertTrue("fieldStatsQuantileFast(0u, clamp(" in result.glsl)
        assertTrue(".standardDeviation" in result.glsl)
        assertFalse(compile("input x pdraw").ok, "pdraw compiled with no fieldStats block")
        assertNotEquals(compile("input x pdraw", populations = StackSLPopulationOptions({ it })).glsl,
            compile("input x Pdraw", populations = StackSLPopulationOptions({ it })).glsl)
    }

    @Test
    fun `every program in the random-number sections of the docs compiles`() {
        val root = java.io.File(System.getProperty("user.dir"))
        val pages = listOf("public/docs/stacksl_cheatsheet.md", "public/docs/stacksl_examples.md").map { java.io.File(root, it) }
        if (pages.any { !it.exists() }) return // partial checkout
        val programs = pages.flatMap { page ->
            val section = page.readText().substringAfter("\n## Random numbers\n").substringBefore("\n## ")
            Regex("```diffstatic \\{data-lang=stacksl}\n(.*?)```", RegexOption.DOT_MATCHES_ALL).findAll(section)
                .flatMap { it.groupValues[1].lines() }
                .map { it.substringBefore("#").trim() }
                .filter { it.isNotEmpty() }
                .toList()
        }
        assertTrue(programs.size >= 10, "found only ${programs.size} programs: the scrape looks broken")
        for (program in programs) {
            val names = mutableMapOf<String, Int>()
            val result = compile(program, state = StackSLStateOptions({ names.getOrPut(it) { names.size } }),
                populations = StackSLPopulationOptions({ it }))
            assertTrue(result.ok, "`$program` does not compile: " + result.diagnostics.joinToString())
        }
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
}
