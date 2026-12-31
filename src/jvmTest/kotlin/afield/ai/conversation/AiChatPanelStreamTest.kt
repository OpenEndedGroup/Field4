package afield.ai.conversation

import afield.ai.models.LlmProgressUpdate
import afield.app.protocol.AiChatAppend
import afield.app.protocol.AiChatLive
import afield.app.protocol.Message
import afield.app.protocol.Set_output
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlin.test.*

/** A client as outputareas2.js is one: it takes a full transcript, then appends, and says when one is missing. */
private class Panel {
    var text = ""
    var live: AiChatLive? = null

    fun receive(message: Message): Boolean {
        // Over the wire and back, as UTF-8: a lone surrogate would not survive it.
        val sent = Json.decodeFromString<Message>(Json.encodeToString(message).toByteArray().decodeToString())
        if (sent.name == "set-output") {
            val set = Json.decodeFromJsonElement<Set_output>(sent.payload!!)
            text = set.value; live = set.live
            return true
        }
        val change = Json.decodeFromJsonElement<AiChatAppend>(sent.payload!!)
        val at = live
        if (at == null || at.turn != change.turn || change.seq != at.seq + 1) return false
        text = text.substring(0, at.prefixLength + change.keep) + change.text
        live = at.copy(seq = change.seq)
        return true
    }
}

class AiChatPanelStreamTest {
    private val sent = mutableListOf<Message>()
    private fun stream(prefix: String) = AiChatPanelStream("box", prefix) { sent += it }

    private fun turn(): List<(AiLiveConversation) -> Unit> = listOf(
        { it.progress(LlmProgressUpdate("Starting AI conversation")) },
        { it.text("Looking at 😀") },
        { it.text(" the 😁 house.\n\n") },
        { it.progress(LlmProgressUpdate("Read box", phase = "tool")) },
        { it.progress(LlmProgressUpdate("Read box finished (3 ms)", "the code", phase = "tool_result")) },
        { it.user("make it blue") },
        { it.text("Done:\n```kotlin\nval a = 1\n```") },
    )

    @Test
    fun aPanelThatAppliesEveryUpdateShowsTheRenderedTranscript() {
        val prefix = "<<you>>\nMake a house\n![attachment](data:image/png;base64,${"A".repeat(200_000)})\n"
        val live = AiLiveConversation()
        val stream = stream(AiLiveConversation.head(prefix))
        val panel = Panel()
        for (step in turn()) {
            step(live)
            stream.push(live.renderTail(null))
            assertTrue(panel.receive(sent.last()))
            assertEquals(live.render(prefix, null), panel.text)
            assertEquals<Pair<String, AiChatLive?>?>(panel.text to panel.live, stream.snapshot())
        }
        stream.push(live.renderTail(null, live = false, finalText = "All done.", additions = "<<ai>>\n![tool image](data:image/png;base64,BBBB)"))
        assertTrue(panel.receive(sent.last()))
        assertEquals(live.render(prefix, null, false, "All done.", "<<ai>>\n![tool image](data:image/png;base64,BBBB)"), panel.text)
        // The last push of a turn says so even when nothing else changed.
        stream.push(panel.text.substring(AiLiveConversation.head(prefix).length), done = true)
        assertTrue(Json.decodeFromJsonElement<AiChatAppend>(sent.last().payload!!).done)
        assertNull(stream.snapshot()!!.second)
        // The chat before the reply travels once, however many updates follow.
        assertEquals(1, sent.count { it.name == "set-output" })
        assertTrue(sent.drop(1).all { Json.encodeToString(it).length < 1_000 })
    }

    @Test
    fun aStreamedReplyCostsItsOwnLengthNotItsSquare() {
        val live = AiLiveConversation()
        val stream = stream("<<you>>\nWrite\n")
        repeat(2_000) { live.text("word$it "); stream.push(live.renderTail(null)) }
        val characters = sent.drop(1).sumOf { Json.decodeFromJsonElement<AiChatAppend>(it.payload!!).text.length }
        // Each update also sends the line end after the text again.
        assertTrue(characters <= live.renderTail(null).length + 2_000, "sent $characters characters")
    }

    @Test
    fun aMissedUpdateIsNoticedAndTheSnapshotRejoins() {
        val stream = stream("<<you>>\nHi\n")
        val panel = Panel()
        stream.push("<<ai>>\na"); panel.receive(sent.last())
        stream.push("<<ai>>\nab")
        stream.push("<<ai>>\nabc")
        assertFalse(panel.receive(sent.last()))
        val (text, live) = stream.snapshot()!!
        panel.text = text; panel.live = live
        stream.push("<<ai>>\nabcd")
        assertTrue(panel.receive(sent.last()))
        assertEquals("<<you>>\nHi\n<<ai>>\nabcd", panel.text)
    }

    @Test
    fun aSurrogatePairIsNeverSplit() {
        // 😀 and 😁 share their first half.
        val a = "x\uD83D\uDE00"
        val b = "x\uD83D\uDE01"
        assertEquals(1, AiChatPanelStream.commonPrefix(a, b))
        assertEquals(1, AiChatPanelStream.commonPrefix("x\uD83D", a))
        assertEquals(3, AiChatPanelStream.commonPrefix(a, a + "y"))
    }

    @Test
    fun aChangedPrefixIsSentWhole() {
        val stream = stream("old\n")
        stream.push("<<ai>>\na")
        stream.rebase("old\n")
        stream.push("<<ai>>\nab")
        assertEquals("ai-chat-append", sent.last().name)
        stream.rebase("new\n")
        stream.push("<<ai>>\nab")
        val panel = Panel()
        panel.receive(sent.last())
        assertEquals("new\n<<ai>>\nab", panel.text)
    }

    @Test
    fun theThrottleAnswersTheLastRequest() {
        var now = 0L
        val timers = mutableListOf<Pair<Long, () -> Unit>>()
        var runs = 0
        val throttle = AiTrailingThrottle(80, { ms, block -> timers += (now + ms) to block }, { now }) { runs++ }
        throttle.request()
        assertEquals(1, runs)
        now = 10; throttle.request(); now = 20; throttle.request()
        assertEquals(1, runs)
        assertEquals(listOf(80L), timers.map { it.first })
        now = 80; timers.removeFirst().second()
        assertEquals(2, runs)
        // One that ran early leaves the timer nothing to do.
        now = 100; throttle.request(); throttle.request(now = true)
        assertEquals(3, runs)
        now = 160; timers.removeFirst().second()
        assertEquals(3, runs)
        now = 170; throttle.request(); throttle.close()
        timers.forEach { it.second() }
        throttle.request(now = true)
        assertEquals(3, runs)
    }

    @Test
    fun theReplyParsedAloneIsTheParseOfTheWhole() {
        val runModel = "<<run-model:{\"provider\":\"openai\",\"requestedModel\":\"m\"}>>\n"
        val earlier = "<<you>>\nMake a sphere\n<<ai>>\nHere:\n```kotlin\nval s = sphere()\n```\n<<progress>>\nRead box\n"
        val reply = "<<progress>>\nRead box finished (2 ms)\nbody\n<<ai>>\nPainting\r\nit red.\n<<you>>\nstop\n<<progress-open>>\nModel\n<<queued>>\nlater\n"
        for (prefix in listOf("", "text before any marker\n", "<<ai>>\n", earlier, runModel + earlier)) {
            val view = AiChatLiveParse(prefix)
            val cache = AiChatUnitCache()
            for (end in 0..reply.length) {
                // The server never sends less than a whole first marker and some of its block.
                if (end in 1..<"<<progress>>\nR".length) continue
                val tail = reply.substring(0, end)
                val blocks = view.blocks(tail)
                if (end > 0) assertEquals(parseAiChatBlocks(prefix + tail), blocks, "reply of length $end after '${prefix.take(20)}'")
                assertEquals(aiChatHistoryUnits(blocks, null), aiChatHistoryUnits(blocks, null, cache = cache))
            }
            // A reply can also change behind its end: the open row closes, a queued message goes.
            val closed = reply.replace("<<progress-open>>", "<<progress>>").substringBefore("<<queued>>")
            assertEquals(parseAiChatBlocks(prefix + closed), view.blocks(closed))
        }
    }

    @Test
    fun theFirstSendOmitsTheStartThePanelAlreadyShows() {
        val saved = "<<you>>\nlook\n<<ai>>\n![tool image](data:image/png;base64,${"Q".repeat(400_000)})\nDone.\n"
        val prefix = saved + "<<you>>\nnow blue\n<<ai>>\n"
        val stream = AiChatPanelStream("box", prefix, saved) { sent += it }
        stream.push("Working")
        val set = Json.decodeFromJsonElement<Set_output>(sent.single().payload!!)
        val base = set.live!!.base!!
        assertEquals(saved.length, base.length)
        assertEquals(prefix + "Working", saved.substring(0, base.length) + set.value, "the panel's copy plus the value is the whole")
        assertTrue(Json.encodeToString(sent.single()).length < 2000, "a few hundred bytes, not the chat")
        assertEquals(afield.app.protocol.AiChatBase.sampleOf(saved, base.length), base.sample)
        // The page computes the same number (outputareas2.js, checked in node on this string).
        val vector = "héllo wörld 😀 ".repeat(120)
        assertEquals(804164206, afield.app.protocol.AiChatBase.sampleOf(vector, vector.length - 7))
        // A panel showing a chat that differs in one picture byte gets a different sample.
        val changed = saved.replaceRange(194_000, 194_001, "R")
        assertNotEquals(base.sample, afield.app.protocol.AiChatBase.sampleOf(changed, base.length).takeIf { changed.length == saved.length })
        // After a rebase only what is still shared with the last full send is left out.
        sent.clear()
        stream.rebase(prefix + "<<progress>>\nwaiting\n")
        stream.push("More")
        val again = Json.decodeFromJsonElement<Set_output>(sent.single().payload!!).live!!.base!!
        assertEquals(prefix.length, again.length)
    }
}
