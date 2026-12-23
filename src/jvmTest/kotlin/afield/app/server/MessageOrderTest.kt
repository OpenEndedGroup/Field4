package afield.app.server

import afield.app.protocol.Message
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import java.util.Collections
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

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
            dispatchInOrder(lanes, messagePlace(message)) {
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
        message("stop-box", """{"uid":"new"}"""),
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
}
