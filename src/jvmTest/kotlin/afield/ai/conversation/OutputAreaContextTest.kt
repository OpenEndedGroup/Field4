package afield.ai.conversation

import afield.ai.agent.FieldGraphTools
import afield.ai.agent.InFieldAgentHarnessTest
import afield.ai.tools.ToolExecutionContext
import afield.ai.tools.ToolFocus
import afield.app.protocol.payload
import afield.app.server.SessionInformation
import afield.document.graph.Box
import afield.ui.output.OutputAreaNote
import afield.ui.output.WebHistoryWriter
import afield.ui.output.controlGroup
import afield.ui.output.markerNotes
import afield.ui.output.outputAreaNotes
import afield.ui.output.bop
import afield.document.graph.__m
import afield.ui.visualization.sparkline
import afield.ui.visualization.clearSparkline
import afield.audio.synth.pat
import afield.audio.synth.patHighlight
import afield.ui.output.slider
import afield.ui.output.web
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Output areas describing themselves to AI4 ([OutputAreaNote], [outputAreaContext]): a web page by the
 * address it shows now, controls by their values now, and only through tools the turn has.
 */
class OutputAreaContextTest {

    private fun document(): SessionInformation {
        val dir = Files.createTempDirectory("ai4-output-areas-").toFile().apply { deleteOnExit() }
        val root = Box("root")
        root.name = "root"
        val info = SessionInformation(filename = dir.resolve("areas").absolutePath, documentName = "areas", root = root, ephemeral = true)
        root.inside = info
        return info
    }

    /** A box in [info] whose displays land in its retained panels, as a run's do. */
    private fun box(info: SessionInformation, name: String): Box {
        val tools = FieldGraphTools(info, InFieldAgentHarnessTest.FakeHost(emptyMap()))
        tools.newBox(afield.ai.agent.NewBoxRequest(name, code = "println(1)"))
        val box = tools.resolve(name)
        box.output.displayProxy = { channel, value -> box.output.retainedAreas.put(channel, value.toString()) }
        return box
    }

    private fun context(info: SessionInformation, focus: Box? = null) = ToolExecutionContext(
        fieldGraph = FieldGraphTools(info, InFieldAgentHarnessTest.FakeHost(emptyMap())),
        focus = focus?.let { ToolFocus(info.filename, it, "code") },
    )

    @Test
    fun aNoteHoldsOnlyWhileItsPanelDoes() {
        val info = document()
        val box = box(info, "Panel")
        box.display("main", "<div id='sig-1'>one</div>")
        box.output.retainedAreas.describe("main", "sig-1") { OutputAreaNote("the first panel") }
        assertEquals(listOf("main" to "the first panel"), outputAreaNotes(box).map { it.first to it.second.text })
        // Something else displayed into the channel retires the note, whichever order they came in.
        box.display("main", "<div>two</div>")
        assertTrue(outputAreaNotes(box).isEmpty())
        box.output.retainedAreas.describe("main", "sig-3") { OutputAreaNote("the third panel") }
        box.display("main", "<div id='sig-3'>three</div>")
        assertEquals("the third panel", outputAreaNotes(box).single().second.text)
        box.output.retainedAreas.control("clear", "main")
        assertTrue(outputAreaNotes(box).isEmpty())
        // A note that throws or says nothing is left out.
        box.display("x", "<b id='s'>x</b>")
        box.output.retainedAreas.describe("x", "s") { error("broken") }
        assertTrue(outputAreaNotes(box).isEmpty())
    }

    @Test
    fun aWebPageSaysTheAddressThePersonBrowsedTo() {
        val info = document()
        val box = box(info, "Web Page")
        box.web("https://github.com")
        val first = outputAreaNotes(box).single().second
        assertEquals("a web page at https://github.com", first.text)
        assertEquals(listOf("ReadWebPageRequest", "ViewBoxOutputRequest"), first.tools)

        fun report(vararg pairs: Pair<String, String>) = WebHistoryWriter.report(info,
            JsonObject(pairs.associate { (k, v) -> k to JsonPrimitive(v) } + mapOf("boxUid" to JsonPrimitive(box.id), "channel" to JsonPrimitive("web"))))
        // The browser's own spelling of the first address is not browsing on.
        report("kind" to "visit", "url" to "https://github.com/")
        assertEquals("a web page at https://github.com/", outputAreaNotes(box).single().second.text)
        report("kind" to "visit", "url" to "https://en.wikipedia.org/wiki/Indian_Defence")
        report("kind" to "title", "url" to "https://en.wikipedia.org/wiki/Indian_Defence", "title" to "Indian Defence - Wikipedia")
        val now = outputAreaNotes(box).single().second
        assertEquals("a web page at https://en.wikipedia.org/wiki/Indian_Defence — \"Indian Defence - Wikipedia\" " +
            "(the code opened https://github.com; the person browsed on)", now.text)
    }

    @Test
    fun controlsSayTheirValuesAndHowCodeMovesThem() {
        val info = document()
        val box = box(info, "Synth")
        box.controlGroup("controls") {
            slider("gain", min = 0.3, max = 2.0, initialValue = 0.7) {}
            checkbox("mute", initialValue = false) {}
        }
        val note = outputAreaNotes(box).single().second
        assertEquals("controls: 'gain' 0.7 (0.3 to 2), 'mute' off", note.text)
        assertEquals("setControl(\"gain\", 2.0)", note.code)

        val lone = box(info, "Lone")
        var heard = 0.0
        lone.slider("speed", min = 0.0, max = 10.0, initialValue = 4.0, channel = "speed") { heard = it }
        assertTrue(outputAreaNotes(lone).single().second.text.startsWith("a slider 'speed' at 4 (0 to 10)"))
        assertEquals("", outputAreaNotes(lone).single().second.code)
        assertEquals(0.0, heard)
    }

    @Test
    fun theTurnHearsOnlyOfToolsItHas() {
        val info = document()
        val web = box(info, "Web Page")
        web.web("https://example.org")
        val synth = box(info, "Synth")
        synth.controlGroup("controls") { slider("gain", min = 0.0, max = 1.0, initialValue = 0.5) {} }

        val all = outputAreaContext(context(info, focus = synth)) { true }
        assertNotNull(all)
        val lines = all.text.trim().lines()
        assertEquals("Output areas and editor markers showing now (as this turn starts; the current box's first):", lines[0])
        // The focused box first.
        assertTrue(lines[1].startsWith("- 'Synth' / controls: controls: 'gain' 0.5 (0 to 1)."), lines[1])
        assertTrue(lines[1].endsWith("Code: EvaluateKotlinExpressionRequest(target = 'Synth', `setControl(\"gain\", 1.0)`)."), lines[1])
        assertTrue(lines[2].contains("Tools: ReadWebPageRequest, ViewBoxOutputRequest."), lines[2])
        assertEquals(Stability.VOLATILE, all.stability)

        val noCode = outputAreaContext(context(info)) { it == "ViewBoxOutputRequest" }!!.text
        assertFalse("EvaluateKotlinExpressionRequest" in noCode, noCode)
        assertFalse("ReadWebPageRequest" in noCode, noCode)
        assertTrue("Tools: ViewBoxOutputRequest." in noCode, noCode)

        assertNull(outputAreaContext(context(document())) { true })
        assertNull(outputAreaContext(ToolExecutionContext()) { true })
    }

    @Test
    fun aDisplayEntryReadsAsItsNoteNotItsHtml() {
        val info = document()
        val box = box(info, "Synth")
        box.controlGroup("controls") { slider("gain", min = 0.0, max = 1.0, initialValue = 0.5) {} }
        val tools = FieldGraphTools(info, InFieldAgentHarnessTest.FakeHost(emptyMap()))
        afield.app.diagnostics.BoxOutputLog.observeBroadcast(afield.app.protocol.Message("set-output")
            .payload(afield.app.protocol.Set_output(box.id, "outputarea", "controls", "<div><svg>…ticks…</svg></div>")), info.filename)
        val read = tools.readOutput(afield.ai.agent.ReadBoxOutputRequest("Synth"))
        val shown = read.entries.single { it.kind == "display" }.text
        assertEquals("[panel] controls: 'gain' 0.5 (0 to 1)", shown)
    }

    @Test
    fun editorMarkersSayWhatTheyDraw() {
        val info = document()
        val box = box(info, "Synth")
        box.code = "var t = 0.0\nloop {\n    __m(\"lfo\").sparkline(sin(t))\n    val steps = __m(\"steps\").bop(\"x . x x\")\n    pat(\"bd sd\").respond { e -> __m(\"drums\").patHighlight(e) }\n}"
        val lfo = box.__m("lfo")
        for (i in 0 until 48) lfo.sparkline(-1.0 + i / 24.0)
        val steps = box.__m("steps").bop("x . x x")
        steps.bop(4)
        val event = pat("bd sd").scheduled(clock = null).first { it.sourceText == "sd" }
        box.__m("drums").patHighlight(event)

        val notes = markerNotes(box).map { it.first to it.second.text }
        assertEquals("line 3" to "`__m(\"lfo\")` sparkline: 40 samples, latest 0.958, range -0.667..0.958, rising", notes[0])
        assertEquals("line 4" to "`__m(\"steps\")` bop string \"x . x x\" (7 characters): glyph over index 4 'x'", notes[1])
        assertEquals("line 5", notes[2].first)
        assertTrue(notes[2].second.startsWith("`__m(\"drums\")` pattern highlight: sounding `sd` at characters 3..5 of \"bd sd\""), notes[2].second)

        // They follow the box's panels in the turn's fragment, line by line.
        val text = outputAreaContext(context(info, focus = box)) { true }!!.text
        assertTrue("- 'Synth' / line 3: `__m(\"lfo\")` sparkline: 40 samples" in text, text)
        // A person sees the same lines from a box, without tool names.
        assertEquals(text.trim(), box.agentOutputAreaLines())

        // Cleared state, and a marker whose text has left the code, retire their lines.
        lfo.clearSparkline()
        steps.clear()
        assertEquals(listOf("line 5"), markerNotes(box).map { it.first })
        box.code = "println(1)"
        assertTrue(markerNotes(box).isEmpty())
    }
}
