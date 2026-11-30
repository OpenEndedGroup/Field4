package afield.ai.agent

import afield.ai.agent.InFieldAgentHarnessTest.Companion.picture
import afield.ai.tools.CarriesToolImages
import afield.app.server.SessionInformation
import afield.document.graph.Box
import afield.ui.output.webPanel
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.util.Base64
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * AI4 reading and looking at a box's `web(...)` page ([ReadWebPageRequest], [FieldGraphTools.viewOutput])
 * through a host that stands in for Field's Electron window. On 2026-11-30 the agent was asked about a
 * Wikipedia page a user had browsed to; its only look came from the independent capture browser, which
 * showed the box's first address (github.com) with a black page, and it could not say what the page held.
 */
class WebPageToolsTest {

    private fun document(): SessionInformation {
        val dir = Files.createTempDirectory("ai4-web-").toFile().apply { deleteOnExit() }
        val root = Box("root")
        root.name = "root"
        val info = SessionInformation(filename = dir.resolve("web-test").absolutePath, documentName = "web-test", root = root, ephemeral = true)
        root.inside = info
        return info
    }

    private val wikipedia = "In chess, Indian Defence or Indian Game is a broad term for a group of openings characterised by the moves " +
        "1. d4 Nf6. They are all to varying degrees hypermodern defences. " + "Filler text. ".repeat(800) + "Within Indian defences, transpositions are important."

    /** A window that shows [page] and its [shot]; [reachable] false is a document no Electron tab shows. */
    private class WindowHost(private val base: FieldGraphHost, val page: JsonElement, val shot: String, val reachable: Boolean = true) :
        FieldGraphHost by base {
        var independentCaptures = 0
        override fun readWebPage(info: SessionInformation, box: Box, channel: String): JsonElement =
            if (reachable) page else throw IllegalStateException("No live Electron tab is connected to ${info.documentName}")
        override fun screenshotWebPage(info: SessionInformation, box: Box, channel: String): String =
            if (reachable) shot else throw IllegalStateException("No live Electron tab is connected to ${info.documentName}")
        override fun captureOutput(info: SessionInformation, box: Box, settleMs: Int): BoxOutputShot {
            independentCaptures++
            return base.captureOutput(info, box, settleMs)
        }
    }

    private fun jpeg(): String {
        val out = ByteArrayOutputStream()
        ImageIO.write(picture(400, 300, "#ffffff", rects = listOf(listOf(20, 20, 200, 40, "#202020")))(), "jpeg", out)
        return "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(out.toByteArray())
    }

    private fun host(reachable: Boolean = true) = WindowHost(InFieldAgentHarnessTest.FakeHost(emptyMap()), JsonObject(mapOf(
        "url" to JsonPrimitive("https://en.wikipedia.org/wiki/Indian_Defence"), "title" to JsonPrimitive("Indian Defence - Wikipedia"),
        "selection" to JsonPrimitive(""), "visibleText" to JsonPrimitive("Indian Defence From Wikipedia, the free encyclopedia"),
        "text" to JsonPrimitive(wikipedia),
    )), jpeg(), reachable)

    /** A box whose code opened github.com, as the user's did, with its `web` output area in place. */
    private fun webBox(tools: FieldGraphTools, name: String = "Web Page"): Box {
        tools.newBox(NewBoxRequest(name, code = "web(\"https://github.com\")"))
        val box = tools.resolve(name)
        box.output.retainedAreas.put("web", webPanel("https://github.com", 1000, 640, boxId = box.id))
        return box
    }

    @Test
    fun readWebPageReadsThePageTheUserBrowsedTo() {
        val tools = FieldGraphTools(document(), host())
        webBox(tools)
        val view = tools.readWebPage(ReadWebPageRequest("Web Page", find = "indian"))
        assertTrue(view.success, view.message)
        assertEquals("web", view.channel)
        assertEquals("https://en.wikipedia.org/wiki/Indian_Defence", view.url)
        assertEquals(3, view.matches.size, view.matches.toString())
        assertTrue(view.matches.first().contains("In chess, Indian Defence"), view.matches.first())
        // A window of the text, with where to read on.
        assertEquals(6000, view.text.length)
        assertEquals(6000, view.nextOffset)
        assertTrue(view.message.contains("offset = 6000"), view.message)
        val rest = tools.readWebPage(ReadWebPageRequest("Web Page", offset = view.totalChars - 100))
        assertEquals(-1, rest.nextOffset)
        assertTrue(rest.text.endsWith("transpositions are important."))
    }

    @Test
    fun readWebPageSaysWhyItCannot() {
        val tools = FieldGraphTools(document(), host(reachable = false))
        webBox(tools)
        val unreachable = tools.readWebPage(ReadWebPageRequest("Web Page"))
        assertFalse(unreachable.success)
        assertTrue(unreachable.message.contains("No live Electron tab"), unreachable.message)

        tools.newBox(NewBoxRequest("Plain", code = "println(1)"))
        val none = tools.readWebPage(ReadWebPageRequest("Plain"))
        assertFalse(none.success)
        assertTrue(none.message.contains("shows no web page"), none.message)
        assertFalse(tools.readWebPage(ReadWebPageRequest("Web Page", channel = "other")).success)
    }

    @Test
    fun viewOutputPicturesAWebPageFromTheUsersWindow() {
        val host = host()
        val tools = FieldGraphTools(document(), host)
        webBox(tools)
        val view = tools.viewOutput(ViewBoxOutputRequest("Web Page", note = "the chess board"))
        assertTrue(view.success, view.message)
        // A box that shows only a web page needs no independent capture, which could not show it.
        assertEquals(0, host.independentCaptures)
        val images = (view as CarriesToolImages).toolImages
        assertEquals(1, images.size)
        assertTrue(images.single().caption.contains("https://en.wikipedia.org/wiki/Indian_Defence"), images.single().caption)
        assertTrue(images.single().caption.contains("the chess board"))
        assertEquals(listOf(WebPageFact("web", "https://en.wikipedia.org/wiki/Indian_Defence", "Indian Defence - Wikipedia", live = true)), view.webPages)
        assertTrue(view.message.contains("ReadWebPageRequest"), view.message)
        assertEquals(400, view.width)
    }

    @Test
    fun viewOutputWarnsWhenTheWindowCannotShowThePage() {
        val host = host(reachable = false)
        val tools = FieldGraphTools(document(), host)
        webBox(tools)
        val view = tools.viewOutput(ViewBoxOutputRequest("Web Page"))
        assertEquals(1, host.independentCaptures)
        assertFalse(view.webPages.single().live)
        assertTrue(view.message.contains("could NOT be pictured"), view.message)
        assertTrue(view.message.contains("do not describe it as the page"), view.message)
    }

    @Test
    fun occurrencesCarryTheirContext() {
        val found = occurrences("alpha beta gamma beta", "BETA", radius = 3)
        assertEquals(listOf("@6: …ha beta ga…", "@17: …ma beta"), found)
        assertTrue(occurrences("text", "").isEmpty())
    }
}
