package afield.app.server

import afield.app.protocol.Message
import afield.document.graph.Box
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** What each `/ws` message waits for, told by running stand-in handlers through [dispatchInOrder] as the socket does. */
class MessageOrderTest {
    private fun message(name: String, payload: String = "{}") = Message(name).also { it.payload = Json.parseToJsonElement(payload) }
    private fun setString(uid: String) = message("set-string", """{"uid":"$uid","property":"code","value":"1"}""")
    private fun setRects(vararg uids: String) =
        message("set-rects", uids.joinToString(",", """{"values":[""", "]}") { """{"uid":"$it","property":"frame"}""" })

    /** The order [messages] run in when each handler takes [spin] as long as the one sent after it. */
    private fun ran(vararg messages: Message, spin: (Int) -> Long = { (messages.size - it) * 5L }): List<String> = runBlocking {
        val log = Collections.synchronizedList(mutableListOf<String>())
        val lanes = EditLanes()
        val done = messages.map { CompletableDeferred<Unit>() }
        messages.forEachIndexed { i, message ->
            dispatchInOrder(lanes, messagePlace(message), LaneMessage(message.name)) {
                Thread.sleep(spin(i))
                log += message.name
                done[i].complete(Unit)
            }
        }
        withTimeout(10_000) { done.forEach { it.await() } }
        lanes.finish()
        log.toList()
    }

    private fun assertInOrder(vararg messages: Message) = assertEquals(messages.map { it.name }, ran(*messages))

    @Test
    fun `a new box exists before it is connected, and is connected before it runs`() = assertInOrder(
        setString("new"),
        message("set-rect", """{"uid":"new","property":"frame"}"""),
        message("perform-action", """{"uid_currentSelection":["parent","new"],"uid_action":"-connect"}"""),
        message("launch-all", """{"uid":"new"}"""),
    )

    /** With nothing queued ahead of the launch: a stop waits for one only a quarter of a second, so a long queue on a loaded machine lets it pass. */
    @Test
    fun `a stop waits a moment for the launch before it`() = assertEquals(
        listOf("launch-all", "stop-box"),
        ran(message("launch-all", """{"uid":"new"}"""), message("stop-box", """{"uid":"new"}"""), spin = { 0L }),
    )

    @Test
    fun `a group move is in order with moves of its boxes`() =
        assertInOrder(setRects("a", "b"), message("set-rect", """{"uid":"b","property":"frame"}"""), setRects("b", "c"))

    @Test
    fun `a layer is shown after the boxes are put on it`() =
        assertInOrder(setString("a"), setRects("a", "b"), message("set-visible-layers"), message("set-active-layer"), setString("c"))

    @Test
    fun `a stroke is in order`() = assertInOrder(
        message("fline-edit-begin-line", """{"sessionId":"s"}"""),
        message("fline-edit-append-line", """{"sessionId":"s"}"""),
        message("fline-edit-end-line", """{"sessionId":"s"}"""),
        message("fline-edit-commit", """{"sessionId":"s"}"""),
    )

    @Test
    fun `a run and a review see the text typed before them`() = assertInOrder(
        setString("a"), message("text-frame-review", """{"uid":"a"}"""), message("button-update"), message("slider-update"),
    )

    /** A handler may be waiting for any of these, or a person may need them to get out of a hang. */
    @Test
    fun `replies, acknowledgements and the interrupt never wait`() {
        listOf("exec_1234", "reply_abc", "output-ack", "interrupt-box", "live-output-iframe-reply", "arrange-boxes-result")
            .forEach { assertNull(messagePlace(message(it)), it) }
        assertNull(rawPlace("""{"address":"r17","payload":{"value":3}}"""))
    }

    @Test
    fun `raw frames are in order for the view that sent them`() {
        assertEquals(listOf("raw:box_k"), rawPlace("""{"channel":"__keyframes__", "debug_uid": "box_k","type":"keyframes"}""")?.lanes)
        assertEquals(listOf("raw:__visionpose__"), rawPlace("""{"channel":"__visionpose__","index":4}""")?.lanes)
    }

    /** Dispatches [message] as the socket does: without the launches that were stopped while it waited. */
    private fun CoroutineScope.send(lanes: EditLanes, message: Message, handler: suspend (Message) -> Unit = {}) =
        dispatchInOrder(lanes, messagePlace(message), LaneMessage(described(message))) { turn ->
            partFor(turn, message).first?.let { handler(it) }
        }

    @Test
    fun `an action that never returns does not stop the next one`() = runBlocking {
        val lanes = EditLanes(patienceMillis = 300)
        val hang = CompletableDeferred<Unit>()
        val connected = CompletableDeferred<Unit>()
        send(lanes, message("perform-action")) { hang.await() }
        send(lanes, message("perform-action")) { connected.complete(Unit) }
        try { withTimeout(5_000) { connected.await() } } finally { hang.complete(Unit); lanes.finish() }
    }

    @Test
    fun `a box whose edit never returns does not stop the document, even with another edit behind it`() = runBlocking {
        val lanes = EditLanes(patienceMillis = 300)
        val hang = CompletableDeferred<Unit>()
        val connected = CompletableDeferred<Unit>()
        send(lanes, setString("a")) { hang.await() }
        send(lanes, setString("a"))
        send(lanes, message("perform-action")) { connected.complete(Unit) }
        try { withTimeout(5_000) { connected.await() } } finally { hang.complete(Unit); lanes.finish() }
    }

    /** Whatever hangs, one more of the same gets through, and so does everything else. */
    @Test
    fun `no message holds another for good`() = runBlocking {
        val hang = CompletableDeferred<Unit>()
        val held = MESSAGE_ORDER.keys.filter { name ->
            val stuck = message(name, """{"uid":"a","property":"p","sessionId":"s","values":[{"uid":"a","property":"p"}],"executions":[{"uid":"a"}]}""")
            if (messagePlace(stuck)?.lanes.orEmpty().isEmpty()) return@filter false
            val lanes = EditLanes(patienceMillis = 1)
            send(lanes, stuck) { hang.await() }
            val through = listOf(stuck, message("perform-action"), setString("a"), message("button-update")).map { next ->
                CompletableDeferred<Unit>().also { done -> send(lanes, next) { done.complete(Unit) } }
            }
            kotlinx.coroutines.withTimeoutOrNull(5_000) { through.forEach { it.await() } } == null
        }
        assertEquals(emptyList(), held)
        hang.complete(Unit)
        Unit
    }

    @Test
    fun `a launch stopped while it waits does not start`() = runBlocking {
        val lanes = EditLanes()
        val log = Collections.synchronizedList(mutableListOf<String>())
        send(lanes, setString("other")) { Thread.sleep(800); log += "edit" }
        send(lanes, message("launch-all", """{"uid":"a"}""")) { log += "launch" }
        send(lanes, message("stop-box", """{"uid":"a"}""")) { log += "stop" }
        lanes.finish()
        assertEquals(listOf("stop", "edit"), log.toList())
    }

    @Test
    fun `a stop takes one box out of a group launch, and does not touch a run`() = runBlocking {
        val lanes = EditLanes()
        val log = Collections.synchronizedList(mutableListOf<String>())
        send(lanes, setString("other")) { Thread.sleep(800) }
        send(lanes, message("launch-batch", """{"executions":[{"uid":"a"},{"uid":"b"}]}""")) { log += it.payload.toString() }
        send(lanes, message("execute-fragment", """{"uid":"a"}""")) { log += it.name }
        send(lanes, message("stop-box", """{"uid":"a"}"""))
        lanes.finish()
        assertEquals(listOf("""{"executions":[{"uid":"b"}]}""", "execute-fragment"), log.toList())
    }

    @Test
    fun `an edit dropped when its page closes is reported with its name and box`() = runBlocking {
        val said = Collections.synchronizedList(mutableListOf<String>())
        val thread = java.util.concurrent.Executors.newSingleThreadExecutor()
        val lanes = EditLanes(thread.asCoroutineDispatcher(), warn = { said += it })
        val hang = java.util.concurrent.CountDownLatch(1)
        send(lanes, setString("a")) { hang.await() }
        kotlinx.coroutines.delay(50)
        send(lanes, setString("a"))
        lanes.finish(timeoutMillis = 100)
        assertTrue("set-string code (box a) was dropped: its page closed while it was waiting" in said, said.toString())
        hang.countDown()
        thread.shutdown()
    }

    @Test
    fun `a message is described without its value`() {
        assertEquals("set-string code (box a)", described(setString("a")))
        assertEquals("set-rects (box a, b, c and 1 more)", described(setRects("a", "b", "c", "d")))
        assertEquals("perform-action -connect (box p, q)",
            described(message("perform-action", """{"uid_currentSelection":["p","q"],"uid_action":"-connect"}""")))
    }

    @Test
    fun `a box's values are set again one by one, and a pasted passage is not`() {
        val place = messagePlace(setRects("a", "b"))!!
        assertEquals(listOf("a/frame", "b/frame"), place.values)
        assertTrue(place.repeatable)
        assertEquals(setRects("b").payload, partFor(LaneTurn(only = setOf("b/frame")), setRects("a", "b")).first?.payload)
        assertFalse(messagePlace(message("set-string", """{"uid":"a","property":"contents","textRunClipboard":{"id":"1"}}"""))!!.repeatable)
        assertEquals(emptyList(), messagePlace(message("notation-scene"))!!.values)
    }

    @Test
    fun `a stall is told in the names a person knows`() {
        val boxes = mapOf("1" to Box("1").also { it.name = "Sketch <1>" }, "2" to Box("2").also { it.name = "Notes" })
        fun told(message: Message, ended: Long? = null) = stallNotice(Stall(7, LaneMessage("") { describedPlainly(message, boxes) }, 5, ended))
        val action = message("perform-action", """{"uid_currentSelection":["1"],"uid_action":"-tidy"}""")
        assertTrue("Action 'tidy' on 'Sketch &lt;1&gt;' has been running since <<timeago:5>>" in told(action).text, told(action).text)
        assertTrue("Action 'tidy' on 'Sketch &lt;1&gt;' finished after 25 s" in told(action, 25_300).text)
        assertEquals(listOf(true, false), listOf(told(action), told(action, 25_300)).map { "notify-ongoing" in it.text })
        assertEquals(told(action).category, told(action, 25_300).category)
        assertEquals("Moving 'Notes'", describedPlainly(message("set-rect", """{"uid":"2","property":"frame"}"""), boxes))
        assertEquals("The edit to 'code' of 'Notes'", describedPlainly(message("set-string", """{"uid":"2","property":"code"}"""), boxes))
        assertEquals("Launching a box", describedPlainly(message("launch-all", """{"uid":"gone"}"""), boxes))
        assertEquals("'set-active-layer'", describedPlainly(message("set-active-layer"), boxes))
    }
}
