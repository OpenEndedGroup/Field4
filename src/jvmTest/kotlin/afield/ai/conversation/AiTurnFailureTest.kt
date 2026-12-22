package afield.ai.conversation

import com.openai.errors.OpenAIIoException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.ExecutionException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A failed turn says what failed underneath the SDK's "Request failed". */
class AiTurnFailureTest {

    /** The failure of 2026-12-22, a request sent while the laptop was waking. */
    private val offline = ExecutionException(OpenAIIoException("Request failed", UnknownHostException("api.openai.com")))

    @Test
    fun anOfflineRequestNamesTheHostAndTheRemedy() {
        val failure = AiTurnFailure.of(offline)
        assertEquals(listOf("OpenAIIoException: Request failed", "UnknownHostException: api.openai.com"), failure.causes)

        val html = aiChatMarkdownHtml(failure.markdown("AI general failed"))
        assertTrue("probably offline" in html, html)
        assertTrue("Send the message again" in html, html)
        assertTrue("<code>UnknownHostException: api.openai.com</code>" in html, html)
        assertFalse('\n' in failure.oneLine, "the box's failure property stays one line")
        assertTrue("api.openai.com" in failure.oneLine)
    }

    @Test
    fun aTimeoutAndADroppedConnectionReadDifferently() {
        fun summary(cause: Throwable) = AiTurnFailure.of(OpenAIIoException("Request failed", cause)).summary.orEmpty()
        assertTrue("in time" in summary(SocketTimeoutException("timeout")))
        assertTrue("connection" in summary(IOException("Connection reset")))
    }

    /** A tool's own network error, or any other exception, is shown and not explained as the provider's. */
    @Test
    fun anUnrecognisedFailureStillListsItsCauses() {
        val failure = AiTurnFailure.of(IllegalStateException("no such box", UnknownHostException("example.com")))
        assertNull(failure.summary)
        assertEquals(2, failure.causes.size)
        assertTrue(failure.markdown("AI edit failed").startsWith("**AI edit failed.**\n\n- `IllegalStateException: no such box`"))
    }

    @Test
    fun aCauseThatLoopsBackEnds() {
        val a = IllegalStateException("a")
        a.initCause(IllegalStateException("b", a))
        assertEquals(listOf("IllegalStateException: a", "IllegalStateException: b"), AiTurnFailure.of(a).causes)
    }
}
