package afield.ai.conversation

import afield.app.protocol.Chat_input
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class AiChatMarkdownTransportTest {
    @Test
    fun documentChatCarriesSourceUntilRendering() {
        val source = "<b>literal</b> & &lt; **bold** and `<T>`"
        val response = Json.decodeFromString<Chat_input>(Json.encodeToString(Chat_input(source, 20)))
        assertEquals(source, response.value)
        assertFalse(response.failed)
        val html = aiChatMarkdownHtml(response.value)
        assertContains(html, "&lt;b&gt;literal&lt;/b&gt; &amp; &amp;lt;")
        assertContains(html, "<strong>bold</strong>")
        assertContains(html, "<code>&lt;T&gt;</code>")
    }

    @Test
    fun errorRepliesAreDistinguishableWithoutInspectingTheirText() {
        val error = Chat_input("Error: <T> & **literal**", 20, failed = true)
        assertEquals(error, Json.decodeFromString<Chat_input>(Json.encodeToString(error)))
        assertFalse(Json.decodeFromString<Chat_input>("""{"value":"hi","phase":0}""").failed)
    }
}
