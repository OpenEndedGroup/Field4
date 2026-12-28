package afield.ai.completion

/**
 * Language-model autocomplete for box Kotlin code.
 *
 * [Ai4KotlinAutocomplete.complete] marks the cursor in the code, wraps it as a Kotlin script and asks
 * a fast model for three short candidates, each with a one-line note, returned as
 * [KotlinCompletionCandidate]s. One model thread is kept per file key, so later requests in the same
 * editor reuse the conversation. The Kotlin counterpart of `Ai4GlslAutocomplete`.
 *
 * The model is `AFIELD_KOTLIN_AUTOCOMPLETE_MODEL`, defaulting to the fast model.
 */

import afield.ai.models.LlmBridge
import afield.ai.models.LlmReasoningEffort
import afield.ai.models.LlmThreadState
import afield.ai.models.aiProviderConfigRevision
import afield.ai.models.createLlmBridge
import afield.ai.models.Ai4ModelDefaults
import afield.runtime.languages.KOTLIN_SCRIPT
import afield.ai.diagnostics.SilentLog
import java.util.concurrent.ConcurrentHashMap

private fun kotlinCompletionThreadInstructions(): String = """
You are an IDE autocomplete engine for Kotlin.

Rules:
- Output 3 candidate completions separated by a line containing only: ---
- Each candidate is ONLY the text to insert at <cursor>.
- After the candidates, output a notes block starting with the line: <<<notes>>>
- In the notes block, provide brief notes for candidates 1, 2, and 3 (one line each).
- Do not include markdown or backticks.
- Do not repeat existing code around the cursor.
- Keep each candidate short (a few lines max) and syntactically valid.
- Prefer helpful completions over empty output.
- Do not call tools; output plain text only.
""".trimIndent()

private fun kotlinCompletionPrompt(
    line: Int,
    column: Int,
    codeWithCursor: String
): String = """
Return 3 completion candidates separated by a line containing only: ---
Then include a notes block that starts with: <<<notes>>>
Format the notes as:
1) ...
2) ...
3) ...
Cursor: line $line, column $column

Kotlin script:
$codeWithCursor
""".trimIndent()

data class KotlinCompletionCandidate(
    val text: String,
    val documentation: String
)

object Ai4KotlinAutocomplete {
    @Volatile private var bridgeRevision = -1L
    @Volatile private var activeBridge: LlmBridge? = null
    private val threadByKey = ConcurrentHashMap<String, LlmThreadState>()

    @Synchronized
    private fun bridge(): LlmBridge {
        val revision = aiProviderConfigRevision()
        activeBridge?.takeIf { bridgeRevision == revision }?.let { return it }
        val fastModel = System.getenv("AFIELD_KOTLIN_AUTOCOMPLETE_MODEL")
            ?: Ai4ModelDefaults.modelFor("ai4.autocomplete")
        return createLlmBridge(
            model = fastModel,
            log = SilentLog,
            reasoningEffort = LlmReasoningEffort.LOW,
            use = "ai4.autocomplete"
        ).also {
            threadByKey.clear()
            activeBridge = it
            bridgeRevision = revision
        }
    }

    fun complete(
        fileKey: String,
        code: String,
        line: Int,
        column: Int,
        position: Int,
        maxOutputTokens: Long = 320
    ): List<KotlinCompletionCandidate> {
        val lang = KOTLIN_SCRIPT
        val safePos = position.coerceIn(0, code.length)
        val codeWithCursor = code.substring(0, safePos) + "<cursor>" + code.substring(safePos)
        val wrapped = lang.wrap(codeWithCursor)

        val bridge = bridge()
        val state = threadByKey[fileKey] ?: bridge.startThread(
            fileKey,
            lang.wrap(code),
            instructions = kotlinCompletionThreadInstructions()
        ).also { threadByKey[fileKey] = it }

        val prompt = kotlinCompletionPrompt(line, column, wrapped)
        val result = bridge.send(state, prompt, maxOutputTokens = maxOutputTokens)
        return parseCompletionReply(result.text, result.commentary)
            .map { KotlinCompletionCandidate(it.text, it.documentation) }
    }
}
