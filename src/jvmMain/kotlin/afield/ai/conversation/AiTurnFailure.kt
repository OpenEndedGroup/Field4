package afield.ai.conversation

import com.anthropic.errors.AnthropicIoException
import com.anthropic.errors.AnthropicServiceException
import com.openai.errors.OpenAIIoException
import com.openai.errors.OpenAIServiceException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.net.http.HttpTimeoutException
import java.nio.channels.UnresolvedAddressException
import java.util.concurrent.CompletionException
import java.util.concurrent.ExecutionException
import javax.net.ssl.SSLException

/**
 * What the chat says when a turn fails: what went wrong in words, what to do about it, and every cause.
 *
 * The provider SDKs wrap a network failure as "Request failed" and keep the reason in the cause. The chat
 * and the tool I/O log both printed only the outermost message, so on 2026-12-22 a request sent as a laptop
 * woke read "OpenAIIoException: Request failed", and nothing on disk said what had actually failed.
 */
internal data class AiTurnFailure(
    /** One sentence for the person, or null when the failure is not one of the kinds recognised here. */
    val summary: String?,
    /** What to try next, or null when there is nothing better to say than the causes. */
    val advice: String?,
    /** Every distinct cause, outermost first, as `Type: message`. */
    val causes: List<String>,
) {
    /** One line, for the box's failure property and anything that reads it. */
    val oneLine: String
        get() = listOfNotNull(summary, causes.joinToString(" ← ").ifBlank { null }).joinToString(" ")

    /** The chat panel's version. [title] says which turn, e.g. `AI general failed`. */
    fun markdown(title: String): String = buildString {
        append("**$title.**")
        listOfNotNull(summary, advice).joinToString(" ").ifBlank { null }?.let { append(" $it") }
        if (causes.isNotEmpty()) {
            append("\n\n")
            // A code span, so a message's own markdown is shown rather than read.
            causes.forEach { append("- `${it.replace('`', '\'')}`\n") }
        }
    }.trimEnd()

    companion object {
        private const val MAX_CAUSE_CHARS = 1_000

        fun of(failure: Throwable): AiTurnFailure {
            val seen = mutableSetOf<Throwable>()
            val chain = generateSequence(failure) { it.cause }.takeWhile { seen.add(it) }.take(12).toList()
            val (summary, advice) = explain(chain)
            return AiTurnFailure(summary, advice, causesOf(chain))
        }

        /** The chain without the wrappers an executor adds, whose message only repeats the cause's. */
        private fun causesOf(chain: List<Throwable>): List<String> = chain
            .filterNot { (it is ExecutionException || it is CompletionException) && it.cause != null }
            .map { e ->
                val message = e.message.orEmpty().replace(Regex("\\s+"), " ").trim()
                val name = e::class.java.name.substringAfterLast('.')
                (if (message.isEmpty()) name else "$name: $message").take(MAX_CAUSE_CHARS)
            }
            .distinct()

        private fun explain(chain: List<Throwable>): Pair<String?, String?> {
            // This exception's own message already says what happened to the answer.
            if (chain.any { it is PartialModelResponseException }) return null to null
            val status = chain.firstNotNullOfOrNull {
                (it as? OpenAIServiceException)?.statusCode() ?: (it as? AnthropicServiceException)?.statusCode()
            }
            if (status != null) return when (status) {
                401, 403 -> "The model provider refused the API key or its permissions (HTTP $status)." to "Check the key for this model in `/llms.html`."
                429 -> "The model provider's rate limit or quota was reached (HTTP 429)." to null
                in 500..599 -> "The model provider had an error of its own (HTTP $status)." to "Send the message again in a moment."
                else -> "The model provider refused the request (HTTP $status)." to null
            }
            // Only a request to the provider is explained: a tool's own network error is not one.
            if (chain.none { it is OpenAIIoException || it is AnthropicIoException }) return null to null
            val retry = "Send the message again once the network is back."
            return when {
                chain.any { it is UnknownHostException || it is UnresolvedAddressException } ->
                    "The model provider's address could not be looked up, so this computer was probably offline (just woken from sleep, for example)." to retry
                chain.any { it is SocketTimeoutException || it is HttpTimeoutException } ->
                    "The model provider did not answer in time." to "Send the message again."
                chain.any { it is ConnectException || it is NoRouteToHostException } ->
                    "Could not connect to the model provider." to retry
                chain.any { it is SSLException } ->
                    "The secure connection to the model provider failed." to "A proxy, VPN or network sign-in page can cause this."
                else -> "The connection to the model provider failed before an answer came back." to retry
            }
        }
    }
}
