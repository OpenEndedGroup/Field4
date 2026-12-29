package afield.lang.mojo

import afield.app.protocol.Execute
import afield.app.server.SessionInformation
import afield.document.graph.Box
import afield.document.graph.stopTrackedJobs
import afield.runtime.lifecycle.Runloop
import afield.tools.docs.relaunchedVideoTargetReady
import org.junit.Assume
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Mojo boxes below the editor: [MojoSource] turning a box's text into a module and Mojo's diagnostics
 * back into box lines, and — against a real Mojo compiler — [MojoCompiler] building it, the prelude
 * calling back through [MojoHost], shared [MojoBuffer]s, and Kotlin calling an `@export` function.
 *
 * The tests that need Mojo are `Assume`s: without it they are skipped, not passed. The translation
 * tests need nothing and always run. The live path (editor marks, launch, the frame loop) is
 * exercised through the backdoor; see `public/docs/mojo.md`.
 */
class MojoBoxTest {

    private val typingDeadline = MojoLsp.answerWithinMs

    /** The editor's 1.5 s is for typing; what the server answers is tested here, not how fast. */
    @BeforeTest
    fun waitForTheLanguageServer() {
        MojoLsp.answerWithinMs = 30_000L
    }

    @AfterTest
    fun restoreTheTypingDeadline() {
        MojoLsp.answerWithinMs = typingDeadline
    }

    private fun needsMojo() = Assume.assumeTrue("Mojo is not installed: ${MojoToolchain.describe()}", MojoToolchain.isAvailable)

    private class Captured(val printed: MutableList<String> = ArrayList(), val shown: MutableList<Pair<String, String>> = ArrayList())

    private fun capturing(id: String): Pair<Box, Captured> {
        val box = Box(id)
        val captured = Captured()
        box.output.proxy = { m, _, _ -> captured.printed += m.toString() }
        box.output.displayProxy = { channel, m -> captured.shown += channel to m.toString() }
        return box to captured
    }

    private fun built(code: String): MojoLibrary {
        val build = MojoCompiler.buildNow(MojoSource.translate(code))
        if (build is MojoBuild.Failed) error("did not compile:\n" + build.diagnostics.joinToString("\n") { "${it.line}: ${it.message}" } + "\n" + build.raw)
        return assertIs<MojoBuild.Ok>(build).library
    }

    private fun run(box: Box, lib: MojoLibrary): Long = MojoHost.withBox(box, null) { lib.run.invokeExact(MojoHost.table) as Long }

    // ── translation: no compiler needed ──────────────────────────────────────────────────────────

    @Test
    fun topLevelStatementsBecomeMainAndKeepTheirLines() {
        val code = """
            from std.math import sqrt

            def sq(x: Float64) -> Float64:
                return x * x

            var total = 0.0
            for i in range(4):
                total += sq(Float64(i))
            print(total, sqrt(total))
        """.trimIndent()
        val module = MojoSource.translate(code)
        val lines = module.text.split("\n")
        val mainAt = lines.indexOf("def __field_main() raises:")
        assertTrue(mainAt > 0, module.text)
        assertTrue(lines.indexOf("from std.math import sqrt") in 0 until mainAt, "imports stay above main")
        assertTrue(lines.indexOf("def sq(x: Float64) -> Float64:") in 0 until mainAt, "declarations stay above main")
        assertEquals("    var total = 0.0", lines[mainAt + 1])
        assertEquals("        total += sq(Float64(i))", lines[mainAt + 3])
        // Each module line points back at the box line it came from.
        assertEquals(6, module.boxLine(mainAt + 2), "`var total` is box line 6")
        assertEquals(9, module.boxLine(mainAt + 5), "`print` is box line 9")
        assertEquals(4, module.boxLine(lines.indexOf("    return x * x") + 1))
        assertEquals(-1, module.boxLine(1), "the prelude import is generated")
    }

    @Test
    fun aBoxWithOnlyMainRunsMainAndUpdateIsAnEntryPoint() {
        val module = MojoSource.translate("def main():\n    print(1)\n\ndef update(dt: Float64):\n    pass\n")
        assertTrue("    main()" in module.text, module.text)
        assertTrue(module.hasUpdate && module.updateTakesDt)
        assertTrue("@export(\"field_update\")" in module.text && "update(dt)" in module.text, module.text)
        val noDt = MojoSource.translate("def update():\n    pass\n")
        assertTrue(noDt.hasUpdate && !noDt.updateTakesDt && "        update()" in noDt.text, noDt.text)
    }

    @Test
    fun aMultiLineCallAtTheTopLevelStaysWhole() {
        val module = MojoSource.translate("var xs = [\n1,\n2,\n]\nprint(len(xs))\n")
        val lines = module.text.split("\n")
        val mainAt = lines.indexOf("def __field_main() raises:")
        assertEquals(listOf("    var xs = [", "    1,", "    2,", "    ]", "    print(len(xs))"), lines.subList(mainAt + 1, mainAt + 6))
    }

    @Test
    fun aFunctionWithACaptureListStaysInMainWithWhatItCaptures() {
        val module = MojoSource.translate("var b = buffer(\"x\", 8)\n\n@always_inline\ndef halve[w: Int](i: Int) {var b}:\n    b.store(i, b.load[w](i) * 0.5)\n\ndef plain(x: Int) -> Int:\n    return x\n")
        val lines = module.text.split("\n")
        val mainAt = lines.indexOf("def __field_main() raises:")
        assertTrue(lines.indexOf("def plain(x: Int) -> Int:") in 0 until mainAt, module.text)
        assertTrue(lines.indexOf("    @always_inline") > mainAt, module.text)
        assertTrue(lines.indexOf("    def halve[w: Int](i: Int) {var b}:") > mainAt, module.text)
        assertTrue(lines.indexOf("        b.store(i, b.load[w](i) * 0.5)") > mainAt, module.text)
    }

    @Test
    fun aSelectedExpressionIsPrintedWithTheBoxsDeclarationsInScope() {
        val box = "def sq(x: Int) -> Int:\n    return x * x\n\nprint(sq(3))\n"
        val module = MojoSource.translate("sq(4) + 1", asExpression = true, context = box)
        assertTrue("def sq(x: Int) -> Int:" in module.text, module.text)
        assertTrue("    print(sq(4) + 1)" in module.text, module.text)
        assertTrue("print(sq(3))" !in module.text, "the rest of the box's statements do not run")
        assertTrue("    x = 1" in MojoSource.translate("x = 1", asExpression = true).text, "an assignment is not an expression")
    }

    @Test
    fun exportsAreReadFromTheirSignatures() {
        val exports = MojoSource.exports("""
            @export("scale")
            def scale(
                xs: Pointer[Float32, MutUntrackedOrigin], n: Int, k: Float32,
            ) abi(.c):
                pass

            @export("dot")
            def dot(a: Int, b: Int) abi(.c) -> Float64:
                return 0.0
        """.trimIndent())
        assertEquals(listOf("scale", "dot"), exports.map { it.symbol })
        assertEquals(listOf("xs" to "Pointer[Float32, MutUntrackedOrigin]", "n" to "Int", "k" to "Float32"), exports[0].parameters)
        assertEquals("None", exports[0].returns)
        assertEquals("Float64", exports[1].returns)
        assertEquals(8, exports[1].line)
    }

    @Test
    fun diagnosticsLandOnTheBoxsLines() {
        val module = MojoSource.translate("def f() -> Int:\n    return 1\n\nprint(nope)\n")
        val moduleLine = module.text.split("\n").indexOf("    print(nope)") + 1
        val json = """
            Failed to initialize Crashpad.
            {"diagnostic":{"file":"/x/box.mojo","fixIts":[],"location":{"column":11,"line":$moduleLine},"ranges":[{"end":15,"start":11}],"text":"    print(nope)"},"kind":"error","message":"use of unknown declaration 'nope'"}
            {"diagnostic":{"file":"/x/box.mojo","location":{"column":1,"line":1}},"kind":"note","message":"declared here"}
            {"kind":"error","message":"failed to parse the provided Mojo source module"}
        """.trimIndent()
        val d = MojoSource.parseDiagnostics(json, module, "/x/box.mojo").single()
        assertEquals(4, d.line)
        assertEquals(11, d.column)
        assertTrue(d.message.startsWith("use of unknown declaration 'nope'") && "note: declared here" in d.message, d.message)
    }

    // ── against the real compiler ────────────────────────────────────────────────────────────────

    @Test
    fun aBoxPrintsDisplaysAndSharesABufferWithKotlin() {
        needsMojo()
        val (box, out) = capturing("mojo-print")
        val lib = built("""
            var b = buffer("mojo-test-squares", 8)
            for i in range(len(b)):
                b[i] = Float32(i * i)
            var v = b.load[4](4)
            print("sum", v.reduce_add(), b)
            display("<b>hi</b>")
            display("main", "<i>there</i>")
        """.trimIndent())
        assertEquals(0L, run(box, lib))
        assertEquals(listOf("sum 126.0 Buffer(8 floats)"), out.printed)
        assertEquals(listOf("output" to "<b>hi</b>", "main" to "<i>there</i>"), out.shown)
        val shared = mojoBuffer("mojo-test-squares")
        assertEquals(49f, shared[7], "Kotlin sees what Mojo wrote")
        shared[0] = 100f
        val again = built("print(buffer(\"mojo-test-squares\")[0])")
        run(box, again)
        assertEquals("100.0", out.printed.last(), "and Mojo sees what Kotlin wrote")
    }

    @Test
    fun aRaisedErrorComesBackAndACompileErrorLandsOnItsLine() {
        needsMojo()
        val (box, _) = capturing("mojo-errors")
        val lib = built("var x = 1\nif x == 1:\n    raise Error(\"no good\")\n")
        assertEquals(1L, run(box, lib))
        assertEquals("no good", MojoHost.takeError())

        val failed = assertIs<MojoBuild.Failed>(MojoCompiler.buildNow(MojoSource.translate("var a = 1\nprint(a)\nprint(undefined_name)\n")))
        val error = failed.diagnostics.first { it.kind == "error" }
        assertEquals(3, error.line, error.message)
        assertTrue("undefined_name" in error.message, error.message)
    }

    @Test
    fun linesBecomeFLinesAndUpdateRunsEachCall() {
        needsMojo()
        val (box, out) = capturing("mojo-lines")
        val lib = built("""
            def update(dt: Float64):
                var c = buffer("mojo-test-counter", 1)
                c[0] = c[0] + 1

            var l = Lines()
            l.color(1, 0, 0)
            l.move_to(0, 0)
            l.line_to(100, 50)
            l.new_line()
            l.circle(50, 50, 20)
            l.filled()
            show(l)
            show(l, "sized", w=640, h=360)
        """.trimIndent())
        assertEquals(0L, run(box, lib))
        assertEquals(listOf("lines", "sized"), out.shown.map { it.first })
        assertTrue("""data-afield-figure-width="640""" in out.shown[1].second, "w and h are the picture's size: ${out.shown[1].second.take(400)}")
        assertFalse("data-afield-figure-width" in out.shown[0].second, "without them it fits the panel")
        val (channel, html) = out.shown[0]
        assertEquals("lines", channel)
        assertTrue("<svg" in html, html.take(200))
        val update = assertNotNull(lib.update)
        mojoBuffer("mojo-test-counter", 1)[0] = 0f
        repeat(3) { MojoHost.withBox(box, null) { update.invokeExact(MojoHost.table, 0.016) as Long } }
        assertEquals(3f, mojoBuffer("mojo-test-counter")[0])
    }

    @Test
    fun everySliderABoxMakesIsShownTogetherAndWritesItsOwnProperty() {
        needsMojo()
        val (box, out) = capturing("mojo-sliders")
        val lib = built("""
            var a = slider("first", 0, 10, 2)
            var b = slider("second", 0, 1, 0.5)
            var c = slider("third", 1, 12, 5)
            _ = slider("first", 0, 10, 2)
            print(a, b, c)
        """.trimIndent())
        // The run's hooks: they gather its sliders, and a box that has not run whole has nothing to re-run.
        val hooks = MojoExecution(box)
        fun runWithHooks() = MojoHost.withBox(box, hooks) { lib.run.invokeExact(MojoHost.table) as Long }
        assertEquals(0L, runWithHooks())
        assertEquals("2.0 0.5 5.0", out.printed.single().trim())
        assertEquals(3, out.shown.size, "a repeated name adds nothing")
        val (channel, html) = out.shown.last()
        assertEquals("controls", channel)
        val controls = afield.ui.output.controllerControlsIn(box, "controls")
        assertEquals(listOf("first", "second", "third"), controls.map { it.label })
        controls.forEach { assertTrue(it.id in html, "${it.label} is in the panel") }

        assertNotNull(afield.ui.output.getSliderCallback(controls[1].id))(0.25)
        assertEquals(listOf(2.0, 0.25, 5.0), listOf("first", "second", "third").map { (box.getPropertyRaw(it) as Number).toDouble() })
        assertEquals(0L, runWithHooks())
        assertEquals("2.0 0.25 5.0", out.printed.last().trim())
        assertEquals(3, out.shown.size, "a re-run leaves the panel, and the slider being dragged, alone")
    }

    @Test
    fun vectorizeRunsOverASharedBuffer() {
        needsMojo()
        val (box, out) = capturing("mojo-simd")
        // The `vectorize` example on public/docs/mojo.md, at a smaller size.
        val lib = built("""
            from std.algorithm import vectorize
            from std.math import sin

            var wave = buffer("mojo-test-wave", 64)
            for i in range(len(wave)):
                wave[i] = sin(Float32(i) * 0.1)

            def halve[width: Int](i: Int) {var wave}:
                wave.store(i, wave.load[width](i) * 0.5)

            vectorize[8](len(wave), halve)

            var peak: Float32 = 0
            for i in range(len(wave)):
                peak = max(peak, wave[i])
            print("peak", peak)
        """.trimIndent())
        assertEquals(0L, run(box, lib))
        val peak = out.printed.single().removePrefix("peak ").toFloat()
        assertTrue(peak in 0.49f..0.5f, "every sample was halved: $peak")
        assertEquals((kotlin.math.sin(1.0) * 0.5).toFloat(), mojoBuffer("mojo-test-wave")[10], 1e-6f)
    }

    @Test
    fun aLaunchedBoxIsRunningUntilItIsStopped() {
        needsMojo()
        val box = Box("mojo-launch-stop")
        // A launch reports to its document's pages, so the box needs one.
        box.inside = SessionInformation(filename = "<mojo-launch-stop>", documentName = "mojolaunchstop", root = box, ephemeral = true)
        val code = """
            def update(dt: Float64):
                var c = buffer("mojo-test-launch", 1)
                c[0] = c[0] + 1
        """.trimIndent()
        // The Runloop's own framer, stepped by hand; the compile happens on another thread.
        fun step(until: () -> Boolean) {
            val deadline = System.nanoTime() + 60_000_000_000L
            while (!until()) {
                check(System.nanoTime() < deadline) { "timed out" }
                Runloop.runLoop.main.frame()
                Thread.sleep(2)
            }
        }
        val frames = mojoBuffer("mojo-test-launch", 1).also { it[0] = 0f }
        val execution = MojoExecution(box)
        execution.launchAll(box, Execute(uid = box.id, type = "launch", line = 0, code = code, singleLine = false), code, "default") {}
        assertTrue(box.jobs.any { it.isActive }, "running from the launch, while it compiles")
        step { frames[0] > 3 }
        assertTrue(box.jobs.any { it.isActive }, "running while update is called")
        val state = assertNotNull(box.currentRunningStates["default"], "and recorded on the box, as a Kotlin launch is")
        assertTrue(relaunchedVideoTargetReady(state.watermark - 1, state.watermark, state, box.jobs.size), "so a video of it can start: $state")

        execution.stop(box)
        box.stopTrackedJobs()
        step { box.jobs.isEmpty() }
        assertNull(box.currentRunningStates["default"], "a stopped box is not recorded as running")
        val stoppedAt = frames[0]
        repeat(5) { Runloop.runLoop.main.frame() }
        assertEquals(stoppedAt, frames[0], "a stopped box is not called again")
    }

    @Test
    fun kotlinCompilesAMojoBoxThatHasNotRun() {
        needsMojo()
        val (box, out) = capturing("mojo-unrun")
        box.setPropertyRaw("code", """
            @export("twice")
            def twice(x: Int) abi(.c) -> Int:
                return 2 * x

            print("ran")
        """.trimIndent())
        val execution = MojoExecution(box)
        val library = execution.libraryForCalls()
        assertEquals(42L, MojoFunction(box, "twice", library)(21))
        assertTrue(out.printed.isEmpty(), "its top-level statements wait for a run")
        assertEquals(library, execution.libraryForCalls(), "built once")

        box.setPropertyRaw("code", "var x = nonsense")
        val error = assertFailsWith<IllegalStateException> { MojoExecution(box).libraryForCalls() }
        assertTrue("line 1" in error.message!!, error.message)
    }

    @Test
    fun kotlinCallsAnExportedFunction() {
        needsMojo()
        val (box, out) = capturing("mojo-export")
        val lib = built("""
            @export("scale")
            def scale(xs: Pointer[Float32, MutUntrackedOrigin], n: Int, k: Float32) abi(.c) -> Float32:
                var total: Float32 = 0
                for i in range(n):
                    xs[unsafe_offset=i] = xs[unsafe_offset=i] * k
                    total += xs[unsafe_offset=i]
                print("scaled", n)
                return total
        """.trimIndent())
        assertNotNull(lib.symbol("scale"))
        val scale = MojoFunction(box, "scale", lib)
        val values = floatArrayOf(1f, 2f, 3f)
        assertEquals(12f, scale(values, 3, 2f))
        assertEquals(listOf(2f, 4f, 6f), values.toList(), "a Kotlin array comes back with what Mojo wrote")
        val shared = mojoBuffer("mojo-test-scale", 4).also { it.copyFrom(floatArrayOf(1f, 1f, 1f, 1f)) }
        assertEquals(40f, scale(shared, 4, 10f))
        assertEquals(10f, shared[3], "a MojoBuffer is written in place")
        assertEquals(listOf("scaled 3", "scaled 4"), out.printed, "an exported function prints into its box")
        assertNull(MojoHost.current, "the current box is cleared after a call")
    }

    @Test
    fun aReplacedBuildIsUnloadedAndKotlinCallsTheNewOne() {
        needsMojo()
        Assume.assumeTrue("AFIELD_MOJO_UNLOAD keeps every library loaded", MojoCompiler.unloads)
        val (box, _) = capturing("mojo-reload")
        fun version(n: Int) = built("""
            @export("version")
            def version(x: Int) abi(.c) -> Int:
                return x * 10 + $n
        """.trimIndent())
        val first = version(1)
        var current: MojoLibrary? = first
        val call = MojoFunction(box, "version") { current }
        assertEquals(41L, call(4))

        val second = version(2)
        val loaded = MojoCompiler.loadedCount
        current = second
        MojoCompiler.release(first)
        assertTrue(first.unloaded, "the replaced build went when its last use did")
        assertEquals(loaded - 1, MojoCompiler.loadedCount)
        assertEquals(42L, call(4), "the same Kotlin handle now calls the new build")

        MojoCompiler.retain(second)
        MojoCompiler.release(second)
        assertTrue(!second.unloaded, "a library someone still holds stays loaded")

        val again = version(1)
        assertTrue(again !== first, "running the old code again loads its cached build afresh")
        current = again
        assertEquals(41L, call(4))
        MojoCompiler.release(second)
        assertTrue(second.unloaded)
    }

    @Test
    fun theLanguageServerCompletesWhatTheBoxCanReach() {
        needsMojo()
        Assume.assumeTrue("mojo-lsp-server is not next to mojo", MojoLsp.isAvailable)
        fun offered(marked: String): List<String> {
            val cursor = marked.indexOf('|')
            val code = marked.replace("|", "")
            var start = cursor
            while (start > 0 && (code[start - 1].isLetterOrDigit() || code[start - 1] == '_')) start--
            val server = assertNotNull(MojoLsp.complete("mojo-lsp-test", code, cursor), "the server answered")
            return MojoCatalog.complete(code, code.substring(start, cursor), start > 0 && code[start - 1] == '.', server).map { it.name }
        }
        // Top-level statements: the server is sent the translated module, the cursor moved into __field_main.
        val drawing = offered("var l = Lines()\nl.|\nshow(l)\n")
        assertTrue("move_to" in drawing && "circle" in drawing && "thickness" in drawing, "Lines' members: $drawing")
        assertTrue(drawing.none { it.startsWith("_") }, "private and dunder members are left out: $drawing")
        assertEquals(listOf("fill"), offered("var b = buffer(\"x\", 4)\nb.fi|"), "a typed prefix narrows the members")
        assertTrue("upper" in offered("def main():\n    var s = String(\"hi\")\n    s.up|\n"), "the standard library's types")
        assertTrue("step_index" in offered("for step_index in range(3):\n    print(step_|)\n"), "the box's own names in scope")
        // A half-typed name inside a function body once crashed the server on its second parse; it answers each time now.
        repeat(3) { assertTrue("total_count" in offered("def f():\n    var total_count = 3\n    var y = total_|\n")) }
    }

    @Test
    fun theLanguageServerUnderlinesErrorsAndDescribesNamesOnTheBoxsLines() {
        needsMojo()
        Assume.assumeTrue("mojo-lsp-server is not next to mojo", MojoLsp.isAvailable)
        // Top-level lines move into the generated main, four spaces further in: the columns must come back.
        val code = "var total = 0.0\nprint(total, undefined_thing)\nvar n: Int = \"nope\"\n"
        val found = assertNotNull(MojoLsp.diagnose("mojo-lsp-diagnostics", code), "the server answered")
        val unknown = assertNotNull(found.singleOrNull { "undefined_thing" in it.message }, "the unknown name: $found")
        assertEquals("error", unknown.kind)
        assertEquals(2, unknown.line)
        assertEquals("print(total, ".length + 1, unknown.column)
        assertEquals("print(total, undefined_thing".length + 1, unknown.endColumn)
        assertTrue(found.any { it.line == 3 && "convert" in it.message }, "the type error on line 3: $found")
        // Fixed code clears them; asking twice about the same code does not re-send it.
        repeat(2) { assertEquals(emptyList(), MojoLsp.diagnose("mojo-lsp-diagnostics", "var total = 0.0\nprint(total)\n")) }

        val described = "def sq(x: Float64) -> Float64:\n    \"\"\"Squares x.\"\"\"\n    return x * x\n\nvar l = Lines()\nprint(sq(2.0))\n"
        val onSq = assertNotNull(MojoLsp.hover("mojo-lsp-hover", described, described.lastIndexOf("sq(") + 1), "hover on the box's own def")
        assertTrue("def sq(x: Float64) -> Float64" in onSq && "Squares x." in onSq, onSq)
        val onLines = assertNotNull(MojoLsp.hover("mojo-lsp-hover", described, described.indexOf("Lines") + 2), "hover on a prelude struct")
        assertTrue("struct Lines" in onLines && "show(lines)" in onLines, "the prelude's docstring: $onLines")
    }

    @Test
    fun theLanguageServerGivesSignaturesAndDefinitionsOnTheBoxsLines() {
        needsMojo()
        Assume.assumeTrue("mojo-lsp-server is not next to mojo", MojoLsp.isAvailable)
        val head = "def sq(x: Float64, scale: Float64 = 1.0) -> Float64:\n    \"\"\"Squares x, scaled.\"\"\"\n    return x * x * scale\n\nvar l = Lines()\n"
        fun signatures(marked: String) = (head + marked).let { MojoLsp.signatureHelp("mojo-lsp-signature", it.replace("|", ""), it.indexOf('|')) }

        // Monaco closes `(` as it is typed: a top-level call, moved into the generated main.
        val second = assertNotNull(signatures("var y = sq(2.0, |)\n"), "signatures for the box's own def")
        val sq = second.signatures[second.active]
        assertEquals("def sq(x: Float64, scale: Float64 = 1) -> Float64", sq.label)
        assertEquals("scale: Float64 = 1", sq.label.substring(sq.parameters[second.activeParameter].first, sq.parameters[second.activeParameter].second))
        assertTrue("### function" !in sq.documentation && "```" !in sq.documentation, "no heading, no label repeated: ${sq.documentation}")
        // A method: `mut self` is parameter 0, so the cursor in the first argument is parameter 1.
        val circle = assertNotNull(signatures("l.circle(|)\n"))
        assertEquals("x: Float64", circle.signatures[circle.active].let { it.label.substring(it.parameters[circle.activeParameter].first, it.parameters[circle.activeParameter].second) })
        // A line left open is closed for the question.
        assertEquals("def sq(x: Float64, scale: Float64 = 1) -> Float64", assertNotNull(signatures("var z = sq(|\n"), "an unclosed call").signatures[0].label)
        assertEquals("a(b(c))", MojoLsp.closedLine("a(b(c", 4))
        assertEquals(null, MojoLsp.closedLine("a(b)", 2))

        fun definition(marked: String, at: String) = (head + marked).let {
            MojoLsp.definition("mojo-lsp-definition", it.replace("|", ""), it.replace("|", "").lastIndexOf(at) + 1).orEmpty()
        }
        val code = "var total = sq(3.0)\nprint(total)\n"
        assertEquals(listOf(MojoLsp.Target(true, 1, 5, 7)), definition(code, "sq("), "the box's own def, on its box line and columns")
        assertEquals(listOf(MojoLsp.Target(true, 6, 5, 10)), definition(code, "total)"), "a top-level variable, back on its box line")
        val lines = definition(code, "Lines").single()
        assertTrue(!lines.inBox && MojoCompiler.preludes.getValue(lines.file!!).lines()[lines.line - 1].substring(lines.column - 1, lines.endColumn - 1) == "Lines", "the prelude's struct Lines: $lines")
        assertEquals(emptyList(), definition("from std.math import sin\nprint(sin(1.0))\n", "sin("), "the standard library ships compiled: nothing to go to")
    }

    @Test
    fun aResizedBufferKeepsWhatFitsAndTheSameHandle() {
        val held = mojoBuffer("mojo-test-resize", 4).also { it.copyFrom(floatArrayOf(1f, 2f, 3f, 4f)) }
        val before = held.segment
        val grown = mojoBuffer("mojo-test-resize", 6)
        assertTrue(grown === held, "a resize keeps the buffer object, so a Kotlin box holding it follows")
        assertEquals(listOf(1f, 2f, 3f, 4f, 0f, 0f), held.toFloatArray().toList(), "what fits is kept, the rest is zero")
        assertEquals(1f, before.getAtIndex(java.lang.foreign.ValueLayout.JAVA_FLOAT, 0), "the old memory is retired, not freed")
        mojoBuffer("mojo-test-resize", 2)
        assertEquals(listOf(1f, 2f), held.toFloatArray().toList())
    }

    // ── the GPU ──────────────────────────────────────────────────────────────────────────────────

    private val gpuKernel = """
        from field_gpu import *

        def step(p: Floats, by: Float32):
            var i = global_idx.x
            p[unsafe_offset=i] += by

        def update() raises:
            gpu_run[step](COUNT, gpu_buffer("mojo-test-gpu", COUNT), Float32(0.5))
    """.trimIndent()

    @Test
    fun aGpuKernelRunsForExactlyItsCountOverASharedBuffer() {
        needsMojo()
        val build = MojoCompiler.buildNow(MojoSource.translate(gpuKernel.replace("COUNT", "1009")))
        if (build is MojoBuild.Failed) {
            val missing = build.diagnostics.first().message
            Assume.assumeTrue(missing, "GPU kernels need" !in missing)
            error("did not compile:\n${build.raw}")
        }
        val lib = assertIs<MojoBuild.Ok>(build).library
        // 1009 is prime, so no block of threads divides it. The memory around it is a whole page, and stays 0.
        val shared = mojoBuffer("mojo-test-gpu", 1009)
        val page = java.lang.foreign.MemorySegment.ofAddress(shared.address).reinterpret(MojoBuffer.PAGE_BYTES)
        val (box, _) = capturing("mojo-test-gpu-box")
        repeat(3) {
            val status = MojoHost.withBox(box, null) { lib.update!!.invokeExact(MojoHost.table, 0.0) as Long }
            assertEquals(0L, status, MojoHost.takeError())
        }
        val floats = page.toArray(java.lang.foreign.ValueLayout.JAVA_FLOAT)
        assertTrue(floats.take(1009).all { it == 1.5f }, "each of the 1009 floats got three half steps")
        assertTrue(floats.drop(1009).all { it == 0f }, "nothing past the count was touched")
        MojoCompiler.release(lib)
    }

    @Test
    fun aBuildMissingWhatKernelsNeedSaysWhatToInstall() {
        val module = MojoSource.translate("var a = 1\n" + gpuKernel)
        assertTrue(module.usesGpu)
        assertEquals(2, module.gpuImportLine, "the error is marked on the import")
        assertFalse(MojoSource.translate("print(1)").usesGpu)
        assertTrue("prepareMojoGpu" in assertNotNull(MojoToolchain.missingForGpu("""{"kind":"error","message":"unable to locate module 'max'"}""")))
        assertTrue("downloadComponent MetalToolchain" in assertNotNull(MojoToolchain.missingForGpu("cannot execute tool 'metal' due to missing Metal Toolchain; use: xcodebuild")))
        assertNull(MojoToolchain.missingForGpu("""{"kind":"error","message":"use of unknown declaration 'x'"}"""))
    }

    @Test
    fun aBufferStartsOnAPageHoweverSmall() {
        for (n in listOf(0, 1, 4096, 4097)) {
            val b = mojoBuffer("mojo-test-page-$n", n)
            assertEquals(0L, b.address % MojoBuffer.PAGE_BYTES)
            assertEquals(n, b.asFloatBuffer().remaining())
            assertEquals(n, b.toFloatArray().size)
        }
    }
}
