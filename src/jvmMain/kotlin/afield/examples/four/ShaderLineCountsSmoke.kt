package afield.examples.four

import afield.document.graph.Box
import afield.document.graph.documentKey
import afield.graphics.render.Mesh
import afield.graphics.render.Module
import afield.graphics.render.ModulePointer
import afield.graphics.render.parameters
import afield.graphics.render.pointer
import afield.graphics.shader.LineCounting
import afield.graphics.shader.ShaderLineCounts
import afield.graphics.shader.ShaderTexts
import afield.graphics.shader._moduleHere
import afield.graphics.shader._shader
import afield.graphics.shader._shaderLineCounts
import afield.graphics.shader._watchedLineCounts
import afield.graphics.shader.attachShader
import afield.graphics.shader.reloadShader
import afield.graphics.shader.shaderLineCountsHere
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.targets.RenderToTexture
import afield.graphics.vulkan.util.GpuProbe
import afield.graphics.vulkan.util.Options
import afield.graphics.vulkan.util.Window
import afield.runtime.bytecode.LineHeat
import afield.graphics.shader.ShaderLineHeat
import org.lwjgl.vulkan.VK10.VK_FORMAT_R8G8B8A8_UNORM
import java.util.Locale
import kotlin.system.exitProcess

/*
FIELD_TEST
id: four.shader-line-counts.smoke
requiresDisplay: true
runner: jvm-main
entrypoint: afield.examples.four.ShaderLineCountsSmoke
tags: [smoke, four, gpu, shaders]
timeoutSec: 240
expect:
  exitCode: 0
  stdoutContains: ["shader line counts PASSED"]
  stdoutNotContains: ["VUID-", "Validation Error"]
  stderrNotContains: ["VUID-", "Validation Error"]
*/

/**
 * Shader line counts against answers worked out some other way: a compute dispatch whose branches are arithmetic on the
 * invocation id, a loop that also adds up its own trips, triangles whose pixels can be counted in the picture, and
 * hidden fragments. The picture must be the same bytes counted and not. Pass `--cost` for the timing table in
 * `dev_docs/SHADER_LINE_COUNTS.md`.
 */
object ShaderLineCountsSmoke {
    private const val SIZE = 256

    private fun lineOf(source: String, text: String): Int =
        source.lines().indexOfFirst { text in it }.also { check(it >= 0) { "no line has `$text`" } } + 1

    private const val FULL = """#version 450
layout(location = 0) out vec2 uv;
layout(push_constant) uniform P { float depth; } p;
void main() {
    vec2 q = vec2((gl_VertexIndex << 1) & 2, gl_VertexIndex & 2);
    uv = q;
    gl_Position = vec4(q * 2.0 - 1.0, p.depth, 1);
}"""

    @JvmStatic
    fun main(args: Array<String>) {
        Options.enableVR = false
        Options.validate = "--cost" !in args
        val window = Window("Shader line counts")
        val renderer = Renderer(window)
        renderer.desktopPresentationEnabled = false
        window.presentationEnabled = false
        fun frames(n: Int) = repeat(n) { window.pollEvents(); renderer.render() }
        try {
            if ("--cost" in args) cost(window, renderer)
            else {
                compute(window, renderer)
                fragments(renderer, ::frames)
                val user = box(renderer, ::frames)
                renderer.cleanup()
                watchedAfterClosing(user)
                println("shader line counts PASSED")
            }
        } finally {
            renderer.cleanup()
            window.cleanup()
        }
        exitProcess(0)
    }

    // ---- known answers

    private fun compute(window: Window, renderer: Renderer) {
        val glsl = """#version 460
#extension GL_EXT_buffer_reference : require
layout(local_size_x = 64) in;
layout(buffer_reference, std430) buffer Out { float v[]; };
layout(push_constant) uniform P { Out trips; Out inner; } p;
float half_(float x) {
    if (x < 8.0)
        return 0.5 * x;
    return x * 0.25;
}
void main() {
    uint i = gl_GlobalInvocationID.x;
    float a = 0.0;
    if (i % 2u == 0u) a += 1.0; // even
    if (i % 5u == 0u)
        a += 2.0; // fifth
    else
        a += 3.0; // rest
    for (uint j = 0u; j < i % 7u; j++) { // header
        if (j == 4u) continue;
        a += half_(float(j)); // body
    }
    if (i > 100000u) {
        a = 0.0; // never
    }
    // An escape-time loop: how long it runs is the shader's own business, and it says.
    vec2 c = vec2(float(i % 64u) / 24.0 - 2.0, float(i / 64u) / 24.0), z = vec2(0.0);
    float n = 0.0;
    while (dot(z, z) < 4.0 && n < 300.0) {
        z = vec2(z.x * z.x - z.y * z.y, 2.0 * z.x * z.y) + c; // step
        n += 1.0;
    }
    // Loops in loops, left at different times by neighbours: the case where Apple's compiler merges tallies it should not.
    float inner = 0.0;
    for (uint k = 0u; k < 3u + (i * 7u) % 11u; k++) {
        uint m = i * 31u + k * 17u + 1u;
        while (m != 1u) {
            m = (m & 1u) == 0u ? m / 2u : 3u * m + 1u; // collatz
            inner += 1.0;
            if (inner > 400.0) break; // tired
        }
    }
    p.inner.v[i] = inner;
    p.trips.v[i] = n + a * 0.0;
}"""
        val ids = 0 until 1024
        val body = ids.sumOf { i -> (0 until i % 7).count { it != 4 } }
        for (mode in listOf(LineCounting.EXACT, LineCounting.HIT_OR_MISS)) {
            val counts = ShaderLineCounts(mode)
            GpuProbe(renderer, "lines-$mode", pump = { window.pollEvents(); renderer.render() }).use { probe ->
                val out = probe.fixture("trips", 1024)
                val inner = probe.fixture("inner", 1024)
                probe.stage("known", glsl) { lineCounts = counts }.dispatch(groups = 16) { bind("trips") { out }; bind("inner") { inner } }
                probe.settle(out)
                probe.pumpFrames(8)
                renderer.waitForSubmittedFrames()
                counts.stages.getValue("compute").drain()
                val trips = probe.read(out).sumOf { it.toLong() }
                val collatz = probe.read(inner).sumOf { it.toLong() }
                check(collatz == ids.sumOf { innerSteps(it) }) { "the shader took $collatz inner steps" }
                val expected = linkedMapOf(
                    "uint i =" to 1024L, "// even" to 1024L, "// fifth" to ids.count { it % 5 == 0 }.toLong(),
                    "// rest" to ids.count { it % 5 != 0 }.toLong(), "// header" to ids.sumOf { it % 7 + 1L },
                    "// body" to body.toLong(), "return 0.5" to body.toLong(), "return x * 0.25" to 0L, "// never" to 0L,
                    "// step" to trips, "// collatz" to collatz, "while (dot" to trips + 1024L,
                )
                expected.forEach { (text, want) ->
                    val got = counts.count(lineOf(glsl, text))
                    val wanted = if (mode == LineCounting.EXACT) want else if (want > 0) 1L else 0L
                    check(got == wanted) { "$mode: `$text` was counted $got times in a frame, not $wanted; ${counts.stages.getValue("compute").let { s -> "${s.frames} frames, " + s.lines().joinToString { "${it.line}: ${it.count}/${it.total}" } }}" }
                }
                val stage = counts.stages.getValue("compute")
                val step = stage.lines().single { it.line == lineOf(glsl, "// step") }
                check(step.total == stage.frames * step.count) { "$mode: ${stage.frames} frames of ${step.count} made ${step.total}" }
                // The even arm shares its line with its test, so only `least` shows the half that skipped it.
                if (mode == LineCounting.EXACT) check(stage.lines().single { it.line == lineOf(glsl, "// even") }.least == 512L)
                if (mode == LineCounting.EXACT) println("compute: ${expected.size} lines exact, the loop's $trips trips among them, over ${stage.frames} frames")
            }
        }
    }

    /** What the nested loops of [compute]'s shader do for one invocation, in Kotlin. */
    private fun innerSteps(i: Int): Long {
        var inner = 0L
        for (k in 0 until 3 + i * 7 % 11) {
            var m = i * 31L + k * 17L + 1L
            while (m != 1L) {
                m = if (m % 2L == 0L) m / 2L else 3L * m + 1L
                if (++inner > 400L) break
            }
        }
        return inner
    }

    private class Scene(val target: RenderToTexture, val name: String)

    private fun target(renderer: Renderer, name: String, size: Int = SIZE, depth: Boolean = false) = RenderToTexture(renderer) {
        width = size; height = size; useDepth = depth; format = VK_FORMAT_R8G8B8A8_UNORM; debugName = name
    }.also { renderer.renderList.preTargets[name] = it }

    private fun draw(renderer: Renderer, scene: Scene, vertexSource: String, fragmentSource: String, counts: ShaderLineCounts?, vertices: Int, depths: List<Float> = emptyList()): ModulePointer {
        val module = Module(parameters(renderer) {
            +scene.target
            name = scene.name
            depthTest = depths.isNotEmpty(); depthWrite = depths.isNotEmpty(); blend = false
            vertex = vertexSource; fragment = fragmentSource
            lineCounts = counts
        }).pointer()
        check(module.current.valid)
        (depths.ifEmpty { listOf(0f) }).forEachIndexed { i, d ->
            val mesh = Mesh(renderer, module)
            mesh.resize(vertices, 0)
            module += "mesh$i" to mesh
            if ("float depth" in vertexSource) mesh.push.bind("depth") { d }
        }
        scene.target += "draw" to module
        return module
    }

    private fun fragments(renderer: Renderer, frames: (Int) -> Unit) {
        // Slivers: most of a small triangle's quads have helper invocations, which are run and must not be counted.
        val slivers = """#version 450
layout(location = 0) out vec2 uv;
void main() {
    int t = gl_VertexIndex / 3, k = gl_VertexIndex % 3;
    vec2 at = vec2(t % 32, t / 32) / 16.0 - 1.0;
    uv = at + (k == 0 ? vec2(0.0) : k == 1 ? vec2(0.051, 0.007) : vec2(0.013, 0.043));
    gl_Position = vec4(uv, 0.0, 1.0);
}"""
        val shade = """#version 450
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 o;
void main() {
    float d = length(dFdx(uv)) * 40.0;
    if (uv.x + uv.y > 0.0)
        o = vec4(1.0, d, uv.y * 0.5 + 0.5, 1.0); // upper
    else
        o = vec4(d, 1.0, uv.x * 0.5 + 0.5, 1.0); // lower
    if (uv.x > 40.0)
        o = vec4(0.0); // never
}"""
        fun pictures(vararg counts: ShaderLineCounts?): List<ByteArray> = counts.mapIndexed { i, c ->
            val scene = Scene(target(renderer, "lines-slivers-$i"), "slivers-$i")
            draw(renderer, scene, slivers, shade, c, 32 * 32 * 3)
            frames(8)
            val future = scene.target.readPixelsAsync()
            frames(12)
            renderer.waitForSubmittedFrames()
            c?.stages?.values?.forEach { it.drain() }
            renderer.renderList.preTargets.remove("lines-slivers-$i")
            future.get()
        }
        val exact = ShaderLineCounts()
        val hit = ShaderLineCounts(LineCounting.HIT_OR_MISS)
        val lit = ShaderLineCounts(highlights = true)
        lit.highlight(null)
        val (plain, a, b, unlit) = pictures(null, exact, hit, lit)
        check(plain.contentEquals(a) && plain.contentEquals(b) && plain.contentEquals(unlit)) { "counting changed the picture" }
        val pixels = plain.toList().chunked(4)
        val upper = pixels.count { it[0] == 255.toByte() && it[3] == 255.toByte() }.toLong()
        val covered = pixels.count { it[0] == 255.toByte() || it[1] == 255.toByte() }.toLong()
        fun counted(text: String) = exact.count(lineOf(shade, text))
        check(counted("float d") == covered) { "$covered pixels were drawn and ${counted("float d")} counted" }
        check(exact.runs() == covered)
        check(counted("// upper") == upper && counted("// lower") == covered - upper) { "upper $upper: ${counted("// upper")}; lower ${covered - upper}: ${counted("// lower")}" }
        check(counted("// never") == 0L && hit.count(lineOf(shade, "// never")) == 0L && hit.count(lineOf(shade, "// upper")) == 1L)
        check(exact.runs("vertex") == 32L * 32 * 3)
        println("fragments: $covered pixels of ${32 * 32} slivers, $upper in the upper arm, all counted; the picture is the same bytes off, exact and hit-or-miss")

        // Which pixels: lit red where the line was reached, dim elsewhere.
        val again = ShaderLineCounts(highlights = true)
        val scene = Scene(target(renderer, "lines-lit"), "lit")
        draw(renderer, scene, slivers, shade, again, 32 * 32 * 3)
        again.highlight(lineOf(shade, "// upper"))
        frames(8)
        val future = scene.target.readPixelsAsync()
        frames(12)
        renderer.waitForSubmittedFrames()
        val glowing = future.get().toList().chunked(4).withIndex().filter { (_, p) -> (p[0].toInt() and 255) > 190 }
        check(glowing.size.toLong() == upper && glowing.all { (i, _) -> pixels[i][0] == 255.toByte() }) { "$upper pixels reached the line and ${glowing.size} are lit" }
        renderer.renderList.preTargets.remove("lines-lit")
        println("pixels: the ${glowing.size} lit ones are the ones that reached the line")

        // Hidden fragments: nearest first, then one behind it.
        val clear = "#version 450\nlayout(location = 0) in vec2 uv;\nlayout(location = 0) out vec4 o;\nvoid main() {\n  o = vec4(uv, 0.0, 1.0);\n}"
        for ((source, want) in listOf(clear to 1L, clear.replace("void main() {", "void main() {\n  if (uv.x < -5.0) discard;") to 2L)) {
            val c = ShaderLineCounts()
            val s = Scene(target(renderer, "lines-hidden-$want", depth = true), "hidden-$want")
            draw(renderer, s, FULL, source, c, 3, depths = listOf(0.2f, 0.8f))
            frames(10)
            renderer.waitForSubmittedFrames()
            val stage = c.stages.getValue("fragment").also { it.drain() }
            check(stage.runs == want * SIZE * SIZE && stage.afterDepthTest == (want == 1L)) { "two layers counted ${stage.runs} fragments, not ${want * SIZE * SIZE}" }
            renderer.renderList.preTargets.remove("lines-hidden-$want")
        }
        // Early ways out: the counts of a pixel that is thrown away, here or in a function, still arrive.
        val cut = """#version 450
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 o;
void half_() {
    if (uv.x < 0.5)
        discard; // left
}
void main() {
    if (uv.y < 0.25)
        discard; // top
    half_();
    o = vec4(1.0); // kept
}"""
        val c = ShaderLineCounts()
        draw(renderer, Scene(target(renderer, "lines-cut"), "cut"), FULL, cut, c, 3)
        frames(10)
        renderer.waitForSubmittedFrames()
        c.stages.getValue("fragment").drain()
        val all = SIZE.toLong() * SIZE
        for ((text, want) in mapOf("if (uv.y" to all, "// top" to all / 4, "// left" to all * 3 / 8, "// kept" to all * 3 / 8))
            check(c.count(lineOf(cut, text)) == want) { "`$text` counted ${c.count(lineOf(cut, text))} pixels, not $want" }
        renderer.renderList.preTargets.remove("lines-cut")
        println("depth: a hidden layer is left out, and counted where the shader discards")
    }

    // ---- a box: templates, an included text, the editor's watch, and off again

    private fun box(renderer: Renderer, frames: (Int) -> Unit): Box {
        val errors = mutableListOf<String>()
        val library = Box("lines-library").apply {
            name = "library"
            setPropertyRaw("fragment", "float ramp(float x) {\n    if (x > 0.5)\n        return 1.0;\n    return x;\n}\n")
        }
        val user = Box("lines-user").apply {
            name = "user"
            output.errorProxy = { message, property, line -> if (message != null) errors += "$property:$line:$message" }
        }
        library.children.add(user); user.parents.add(library)
        val text = """#version 450
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 o;
{% property "library.fragment" %}
void main() {
    o = vec4(0.0, 0.0, 0.0, 1.0);
    if (uv.x < 0.25)
        o.r = ramp(uv.y); // quarter
}"""
        val scene = Scene(target(renderer, "lines-box"), "box")
        val module = draw(renderer, scene, FULL, text.replace("{% property \"library.fragment\" %}", "float ramp(float x) { return x; }"), null, 3)
        user.attachShader(module)
        user.setPropertyRaw("fragment", text)
        check(reloadShader(user)) { "$errors" }
        fun code() = module.current.fi.code.bytecode()!!.let { b -> ByteArray(b.remaining()).also { b.get(it) } }
        val before = code()

        val counts = user.shaderLineCountsHere()
        check(reloadShader(user)) { "$errors" }
        frames(10); renderer.waitForSubmittedFrames(); counts.stages.getValue("fragment").drain()
        val quarter = SIZE.toLong() * SIZE / 4
        check(counts.count(lineOf(text, "// quarter")) == quarter) { counts.lines("fragment").toString() }
        val ramp = counts.lines("fragment").filter { it.source == "lines-library/fragment" }.associate { it.line to it.count }
        check(ramp[2] == quarter && ramp[3]!! + ramp[4]!! == quarter) { "the included text's lines: $ramp" }
        user.shaderLineCountsHere(LineCounting.OFF)
        check(user._shaderLineCounts == null && reloadShader(user))
        check(code().contentEquals(before)) { "a shader no longer counted is not what it was" }

        // The editor's way: a watch rebuilds the shader, counts come out of the publisher, and unwatching undoes it.
        for ((uid, line) in listOf("lines-user" to lineOf(text, "// quarter"), "lines-library" to 2)) {
            val editor = Any()
            LineHeat.watch(editor, uid, "fragment", user.documentKey)
            ShaderLineHeat.refresh(ShaderTexts.textId(user.documentKey, "$uid/fragment"))
            check(user._watchedLineCounts != null)
            frames(10)
            val update = LineHeat.publish().single { it.first === editor }.second
            val got = update.lines.single { it.line == line }
            check(got.label == "16.4k") { "$got" }
            check("25.0% of 65,536 pixels" in got.detail) { got.detail }
            LineHeat.unwatch(editor)
            ShaderLineHeat.refresh(ShaderTexts.textId(user.documentKey, "$uid/fragment"))
            check(user._watchedLineCounts == null && code().contentEquals(before))
        }
        // A module that names its own counts in `moduleHere { }` keeps them, when it is built and when it is reloaded.
        val own = ShaderLineCounts()
        user.setPropertyRaw("vertex", FULL)
        val named = user._moduleHere(parameters(renderer) {
            +scene.target
            depthTest = false; depthWrite = false; blend = false
            lineCounts = own
        })
        repeat(2) { reloaded ->
            check(named.current.parameters.lineCounts === own) { "moduleHere's lineCounts were overwritten (reload $reloaded)" }
            check("fragment" in own.stages) { "the counts moduleHere named were not used" }
            check(reloadShader(user)) { "$errors" }
        }
        user._moduleHere(parameters(renderer) { +scene.target; depthTest = false; depthWrite = false; blend = false })
        check(user._shaderLineCounts == null) { "a run that no longer names counts still counts" }
        user._shader = module

        check(errors.isEmpty()) { "$errors" }
        renderer.renderList.preTargets.remove("lines-box")
        println("box: lines found through a template and in the text it includes; the watch counts and leaves the same code behind")
        return user
    }

    /** A box outlives its renderer, and an editor can still ask to watch its shader. Rebuilding it would abort the JVM. */
    private fun watchedAfterClosing(user: Box) {
        val editor = Any()
        LineHeat.watch(editor, user.id, "fragment", user.documentKey)
        ShaderLineHeat.refresh(ShaderTexts.textId(user.documentKey, "${user.id}/fragment"))
        check(user._watchedLineCounts != null) { "the watch did not reach the box" }
        check(!reloadShader(user)) { "a shader was reloaded on a closed renderer" }
        LineHeat.unwatch(editor)
        ShaderLineHeat.refresh(ShaderTexts.textId(user.documentKey, "${user.id}/fragment"))
        println("closed: a watch on a shader whose renderer has gone rebuilds nothing")
    }

    // ---- what it costs

    private fun cost(window: Window, renderer: Renderer) {
        val march = """#version 450
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 o;
float map(vec3 p) {
    vec3 z = p; float dr = 1.0, r = 0.0;
    for (int i = 0; i < 6; i++) {
        r = length(z);
        if (r > 2.0) break;
        float th = acos(z.z / r) * 8.0, ph = atan(z.y, z.x) * 8.0;
        dr = pow(r, 7.0) * 8.0 * dr + 1.0;
        z = pow(r, 8.0) * vec3(sin(th) * cos(ph), sin(th) * sin(ph), cos(th)) + p;
    }
    return 0.5 * log(r) * r / dr;
}
void main() {
    vec3 at = vec3(uv * 2.4 - 1.2, -2.2), dir = normalize(vec3(uv - 0.5, 2.0));
    float t = 0.0; int n = 0;
    for (; n < 96; n++) {
        float d = map(at + dir * t);
        if (d < 0.0005) break;
        t += d;
        if (t > 4.0) break;
    }
    o = vec4(vec3(float(n) / 96.0), 1.0);
}"""
        val ways = linkedMapOf(
            "off" to null, "hit or miss" to ShaderLineCounts(LineCounting.HIT_OR_MISS), "exact" to ShaderLineCounts(),
            "exact + pixels" to ShaderLineCounts(highlights = true))
        val scenes = ways.mapValues { (name, counts) ->
            Scene(target(renderer, "cost-$name", 1024), name).also { draw(renderer, it, FULL, march, counts, 3); it.target.profileGpu = true; renderer.renderList.preTargets.remove("cost-$name") }
        }
        val samples = ways.keys.associateWith { mutableListOf<Double>() }
        // One target at a time, in turn, so a change in the machine's load falls on all four.
        repeat(6) {
            scenes.forEach { (name, scene) ->
                renderer.renderList.preTargets["cost"] = scene.target
                var last = scene.target.gpuSample?.frame ?: -1L
                var taken = 0
                while (taken < 6) {
                    window.pollEvents(); renderer.render(); Thread.sleep(1)
                    val s = scene.target.gpuSample ?: continue
                    if (s.frame == last) continue
                    last = s.frame
                    if (taken++ > 0) samples.getValue(name) += s.milliseconds
                }
                renderer.renderList.preTargets.remove("cost")
            }
        }
        val base = samples.getValue("off").sorted().let { it[it.size / 2] }
        samples.forEach { (name, s) ->
            val m = s.sorted()
            println(String.format(Locale.US, "cost %-15s median %7.2f ms  (%.2f to %.2f, n=%d)  x%.2f", name, m[m.size / 2], m.first(), m.last(), m.size, m[m.size / 2] / base))
        }
        val c = ways.getValue("exact")!!
        println("cost scene: ${c.lines("fragment").maxOf { it.count }} reaches of the busiest line, ${c.runs()} pixels, on ${renderer.physicalDevice.driverName}")
    }
}
