package afield.document.graph

import afield.app.protocol.IsRunning
import afield.app.protocol.LinesDrag
import afield.app.protocol.Message
import afield.app.protocol.payload
import afield.app.server.SessionInformation
import afield.app.server.documents
import afield.ui.output.getSliderCallback
import afield.app.server.nestListRows
import afield.app.server.sessions
import afield.app.server.thisSession
import afield.app.server.thisSessionInfo
import afield.animation.interpolation.interpolantNamed
import afield.animation.interpolation.registerInterpolant
import afield.graphics.render.fline
import afield.graphics.render.onClick
import afield.graphics.shader.ShaderTexts
import afield.runtime.execution.BoxBodyRun
import afield.runtime.lifecycle.LifecycleLedger
import afield.runtime.lifecycle.lifecycleCensus
import afield.ui.output.FieldTerminal
import afield.ui.output.controlGroup
import afield.ui.output.controllerControlsForBox
import afield.ui.output.midiLearn
import afield.ui.output.savedControlId
import afield.ui.output.terminal
import afield.ui.output.updateControllerControlValue
import afield.ui.visualization.deliverLinesDrag
import afield.ui.visualization.lines
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketExtension
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.readText
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.channels.SendChannel
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.coroutines.CoroutineContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Two documents open at once whose boxes have the same ids, as a copied document's do: neither may reach the other's
 * state. Every test here fails when [openKey] leaves the document out. `dev_docs/workspace/BOX_IDENTITY.md` has the rule.
 */
class TwoCopiesOfADocumentTest {
    private class Page : WebSocketSession {
        val received = CopyOnWriteArrayList<String>()
        override val coroutineContext: CoroutineContext = Job()
        override var masking = false
        override var maxFrameSize = Long.MAX_VALUE
        override val incoming: ReceiveChannel<Frame> = Channel()
        override val outgoing: SendChannel<Frame> = Channel()
        override val extensions: List<WebSocketExtension<*>> = emptyList()
        override suspend fun send(frame: Frame) { received += (frame as Frame.Text).readText() }
        override suspend fun flush() {}
        @Deprecated("Use cancel() instead.", ReplaceWith("cancel()")) override fun terminate() {}
    }

    private inner class Copy(name: String) {
        val info = SessionInformation(Files.createTempDirectory("two-copies-$name").toString(), name, root = Box("root")).also {
            it.root.inside = it
            documents[it.filename] = it
        }
        val box = Box("twin").also { it.inside = info; info.boxes[it.id] = it }
        val shown = CopyOnWriteArrayList<String>()
        val page = Page().also { sessions[it] = info; info.sessions += it }
        init { box.output.displayProxy = { _, html -> shown += html.toString() } }
    }

    private val a = Copy("original")
    private val b = Copy("copy")
    private val terminals = mutableListOf<FieldTerminal>()

    @AfterTest fun close() {
        terminals.forEach { runCatching { it.kill() } }
        for (c in listOf(a, b)) {
            LifecycleLedger.entries().filter { it.ownerKey == c.box.openKey }.forEach { it.close() }
            sessions.remove(c.page); documents.remove(c.info.filename)
            needsResync.removeAll { (box, _) -> box === c.box || box === c.info.root }
        }
        thisSession.remove(); thisSessionInfo.remove(); Box.context.remove()
    }

    private fun Copy.idOnPage(attribute: String) = Regex("$attribute=\"([^\"]+)\"").find(shown.last())!!.groupValues[1]

    @Test fun theIdentityHasTheDocumentInItAndNoPathOnThePage() {
        assertNotEquals(a.box.openKey, b.box.openKey)
        assertNotEquals(a.info.root.openKey, b.info.root.openKey, "every document's root is called root")
        assertNotEquals(a.box.documentScope, b.box.documentScope)
        assertEquals(a.box.documentScope, a.info.root.documentScope)
        assertTrue(Regex("[0-9a-f-]{36}").matches(a.box.documentScope), a.box.documentScope)
        val (loose, other) = Box("twin") to Box("twin")
        assertEquals("", loose.documentKey)
        assertEquals(loose.documentScope, loose.documentScope)
        assertNotEquals(loose.documentScope, other.documentScope, "boxes in no document do not share a scope")
        assertTrue("_documentScope" in loose.properties)
        assertFalse(Box.persistentPropertiesFor(null).any { "_documentScope".matches(it.toRegex()) }, "a scope is never saved")
    }

    @Test fun aMessageAboutABoxGoesToItsOwnDocumentsPages() {
        sendToDocument(a.box, Message("is-running").payload(IsRunning("twin", true, 1)))
        // Sent after it on both pages, so once it has arrived anything else has too.
        sendToDocument(metaroot, Message("is-running").payload(IsRunning(METAROOT_ID, true, 1)))
        val deadline = System.nanoTime() + 5_000_000_000
        fun Copy.heard(id: String) = page.received.any { "\"is-running\"" in it && "\"$id\"" in it }
        while (System.nanoTime() < deadline && !(a.heard(METAROOT_ID) && b.heard(METAROOT_ID))) Thread.sleep(5)
        assertTrue(a.heard(METAROOT_ID) && b.heard(METAROOT_ID), "the metaroot is above both documents")
        assertTrue(a.heard("twin"))
        assertFalse(b.heard("twin"), "the copy was told its own box is running")
    }

    @Test fun aSliderRunsItsOwnBoxAndIsSavedThere() {
        val moved = mutableListOf<String>()
        for ((name, c) in listOf("a" to a, "b" to b))
            c.box.controlGroup("knobs") { slider("speed", min = 0.0, max = 10.0, initialValue = 1.0) { if (it != 1.0) moved += "$name $it" } }
        val id = a.idOnPage("data-slider-id")
        assertNotEquals(id, b.idOnPage("data-slider-id"))
        getSliderCallback(id)!!.invoke(7.5)
        updateControllerControlValue(id) { it.copy(value = 7.5) }
        assertEquals(listOf("a 7.5"), moved)
        assertEquals(7.5, controllerControlsForBox(a.box).single().value)
        assertEquals(1.0, controllerControlsForBox(b.box).single().value)
        assertTrue("7.5" in a.box.properties["_controlGroupValues"].toString())
        assertFalse("7.5" in b.box.properties["_controlGroupValues"].toString())
        // The file says the same whichever document it is in, so copying or moving one changes nothing in it.
        assertEquals(savedControlId(id), savedControlId(b.idOnPage("data-slider-id")))
        assertTrue("id=${savedControlId(id)}," in a.box.properties["_controlGroupValues"].toString())
    }

    @Test fun aRerunKeepsAControlsId() {
        fun draw(): String { a.box.controlGroup("knobs") { slider("speed", min = 0.0, max = 1.0, initialValue = 0.5) { } }; return a.idOnPage("data-slider-id") }
        assertEquals(draw(), draw())
    }

    @Test fun aDragReachesItsOwnDrawing() {
        val dragged = mutableListOf<String>()
        for ((name, c) in listOf("a" to a, "b" to b))
            c.box.lines(fline { moveTo(0.0, 0.0); lineTo(50.0, 20.0) }, channel = "main", onDrag = { dragged += name })
        assertTrue(deliverLinesDrag(LinesDrag(a.idOnPage("data-afield-drag"), "start", 1.0, 1.0)))
        assertEquals(listOf("a"), dragged)
    }

    @Test fun aClickableLineRunsItsOwnCallback() {
        for (c in listOf(a, b)) c.box.lines(fline { moveTo(0.0, 0.0); lineTo(9.0, 9.0); onClick = { } }, channel = "main")
        assertNotEquals(a.idOnPage("data-fline-callback-id"), b.idOnPage("data-fline-callback-id"))
    }

    @Test fun aTerminalOutlivesTheCopysTerminal() {
        val first = a.box.terminal("main", "cat").also { terminals += it }
        val second = b.box.terminal("main", "cat").also { terminals += it }
        assertNotEquals(first.id, second.id)
        assertTrue(first.running, "the copy's terminal ended this one")
        val third = a.box.terminal("main", "cat").also { terminals += it }
        assertTrue(third.running && second.running)
        val deadline = System.nanoTime() + 5_000_000_000
        while (first.running && System.nanoTime() < deadline) Thread.sleep(20)
        assertFalse(first.running, "a rerun still replaces the box's own")
    }

    @Test fun shaderTextsAreSeparate() {
        for (c in listOf(a, b)) {
            c.box.properties["fragment"] = "// ${c.info.documentName}"
            ShaderTexts.used(c.box, c.box, "fragment", "field/twin/fragment.glsl")
        }
        val key = ShaderTexts.key("twin", "fragment")
        assertEquals(listOf(a.box), ShaderTexts.usersOf(ShaderTexts.textId(a.box.documentKey, key)))
        assertEquals("// original", ShaderTexts.textAt(ShaderTexts.textId(a.box.documentKey, key)))
        assertEquals("// copy", ShaderTexts.textAt(ShaderTexts.textId(b.box.documentKey, key)))
    }

    @Test fun keyTypesAreSeparate() {
        a.box.registerInterpolant("ease", "") { 1.0 }
        b.box.registerInterpolant("ease", "") { 2.0 }
        assertNotSame(interpolantNamed(a.box, "ease"), interpolantNamed(b.box, "ease"))
    }

    @Test fun midiMapsAreSeparate() {
        assertNotSame(a.box.midiLearn("knobs"), b.box.midiLearn("knobs"))
        assertSame(a.box.midiLearn("knobs"), a.box.midiLearn("knobs"))
    }

    @Test fun onlyTheBoxWhoseBodyRunsIsRunningIt() = BoxBodyRun.during(a.box) {
        assertTrue(BoxBodyRun.isRunning(a.box))
        assertFalse(BoxBodyRun.isRunning(b.box))
    }

    @Test fun aNestsEditTimesAreItsOwn() {
        for ((c, code) in listOf(a to "one", b to "two")) {
            val inner = Box("inner").also { it.inside = c.info; it.properties["code"] = code; c.info.boxes[it.id] = it }
            c.box.nested.add(inner)
            inner.nested // the listing asks for it, and a box that has just gained the property reads as edited
        }
        nestListRows(a.box, null); nestListRows(b.box, null)
        assertEquals(nestListRows(a.box, null).map { it.modified }, nestListRows(a.box, null).map { it.modified })
        assertTrue(nestListRows(a.box, null).all { it.modified == null }, "the copy's text read as an edit of this one's")
    }

    @Test fun theCensusCountsEachBoxsOwn() {
        val held = LifecycleLedger.claim("two-copies-test", "thing", owner = a.box, live = { true })
        try {
            fun owned(c: Copy) = lifecycleCensus(listOf(c.box), false).getValue("boxes").toString()
            assertTrue("two-copies-test:thing" in owned(a), owned(a))
            assertFalse("two-copies-test:thing" in owned(b), owned(b))
        } finally { held.close() }
    }
}
