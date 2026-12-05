package afield.app.server

import afield.ai.models.LlmRegistry
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * The server side of `/llms.html`, the one place this machine registers LLMs and says which
 * registration each job uses (`~/.afield/llms.json`). Like the Routines page, every route runs a
 * stdlib-only tool — `tools/llms.py` — and passes its JSON through; the logic and its tests live
 * there, and [afield.ai.models.LlmRegistry] reads the same file for AI4. This file only turns a
 * request into an argv, refusing anything the page would never send, and hands a key or a
 * registration's fields over stdin, never the command line. Routes are loopback + same-site: the
 * answers say where this machine's keys live, and the actions change what every agent runs on.
 *
 * [installLlmRegistryImport] makes the server's first read of the registry import the settings that
 * came before it, through the same tool.
 */

private val llmName = Regex("[a-z0-9][a-z0-9._-]{0,47}")
private val llmUse = Regex("[a-z0-9][a-z0-9.*-]{0,63}")
private const val LLM_FIELDS_LIMIT = 8_000

@Serializable
data class LlmAction(
    val action: String = "",
    val use: String = "",
    val registration: String = "",
    /** The registration's fields as JSON (`{"cli": "pi", "model": ...}`), for `add` and `change`. */
    val fields: String = "",
    /** An API key for `set-key`. */
    val key: String = "",
    val deep: Boolean = false,
)

/** Why [llmActionCommand] refused [request], in words the page can show as they are. */
internal fun llmActionRefusal(request: LlmAction): String =
    if (request.action != "use" && !llmName.matches(request.registration))
        "'${request.registration}': a registration name is lower-case letters, digits, '.', '_' and '-'"
    else "not a valid ${request.action} request"

internal data class LlmCommand(val arguments: List<String>, val stdin: String? = null)

/** The `tools/llms.py` command for one action from the page, or null for anything it would never send. */
internal fun llmActionCommand(request: LlmAction): LlmCommand? {
    val name = request.registration
    return when (request.action) {
        "use" -> if (llmUse.matches(request.use) && (name.isEmpty() || llmName.matches(name)))
            LlmCommand(listOf("use", request.use) + if (name.isEmpty()) listOf("--clear") else listOf(name)) else null
        "add", "change" -> if (llmName.matches(name) && request.fields.length in 2..LLM_FIELDS_LIMIT && request.fields.trimStart().startsWith("{"))
            LlmCommand(listOf(request.action, name, "--from-json"), request.fields) else null
        "remove" -> if (llmName.matches(name)) LlmCommand(listOf("remove", name)) else null
        "set-key" -> if (llmName.matches(name) && request.key.isNotBlank() && request.key.length < 4000)
            LlmCommand(listOf("set-key", name), request.key.trim()) else null
        "check" -> if (llmName.matches(name)) LlmCommand(listOf("--json", "check", name) + if (request.deep) listOf("--deep") else emptyList()) else null
        else -> null
    }
}

private fun llmsCheckout(): Path? =
    docsImprovementCheckout()?.takeIf { Files.isRegularFile(it.resolve("tools/llms.py")) }

private const val NO_LLMS_CHECKOUT = "This Field is not running from a checkout with tools/llms.py."

private fun runLlmsTool(checkout: Path, arguments: List<String>, stdin: String? = null, timeoutSeconds: Long = 60): Pair<Int, String> {
    val process = ProcessBuilder(docsNotesPython() + listOf("tools/llms.py") + arguments)
        .directory(checkout.toFile()).redirectErrorStream(true).start()
    val output = StringBuilder()
    val reader = thread(isDaemon = true) { output.append(process.inputStream.bufferedReader().readText()) }
    process.outputStream.use { stream -> if (stdin != null) stream.write(stdin.toByteArray(Charsets.UTF_8)) }
    if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        return 124 to "tools/llms.py timed out after ${timeoutSeconds}s"
    }
    reader.join(2000)
    return process.exitValue() to output.toString()
}

/**
 * Make [LlmRegistry]'s first read on a machine without `llms.json` import the old settings
 * (`tools/llms.py migrate`), so AI4, the CLI tools and the pages agree from the start. Without a
 * checkout, AI4 keeps reading the old settings files.
 */
internal fun installLlmRegistryImport() {
    LlmRegistry.importLegacy = {
        llmsCheckout()?.let { checkout -> runLlmsTool(checkout, listOf("migrate"), timeoutSeconds = 30) }
    }
}

internal fun Route.installLlmsRoutes(policy: DocsAccessPolicy) {
    installLlmRegistryImport()
    get("/api/llms") {
        if (call.refuseUnlessSameSiteDocsClient(docsPassPolicy(policy))) return@get
        val checkout = llmsCheckout() ?: return@get call.respond(HttpStatusCode.ServiceUnavailable, NO_LLMS_CHECKOUT)
        val (code, output) = withContext(Dispatchers.IO) { runLlmsTool(checkout, listOf("state")) }
        if (code != 0) return@get call.respond(HttpStatusCode.InternalServerError, output.ifBlank { "tools/llms.py state exited $code" })
        call.respondText(output, ContentType.Application.Json)
    }
    post("/api/llms/action") {
        if (call.refuseUnlessSameSiteDocsClient(docsPassPolicy(policy))) return@post
        val checkout = llmsCheckout() ?: return@post call.respond(HttpStatusCode.ServiceUnavailable, NO_LLMS_CHECKOUT)
        val request = call.receive<LlmAction>()
        val command = llmActionCommand(request)
            ?: return@post call.respond(HttpStatusCode.BadRequest, llmActionRefusal(request))
        // A check may wait on an endpoint, or (deep) on a CLI answering a prompt.
        val timeout = if (request.action == "check") 330L else 60L
        val (code, output) = withContext(Dispatchers.IO) { runLlmsTool(checkout, command.arguments, command.stdin, timeout) }
        if (request.action == "check") return@post call.respondText(output, ContentType.Application.Json)
        if (code != 0) return@post call.respond(HttpStatusCode.Conflict, output.ifBlank { "tools/llms.py ${command.arguments.first()} exited $code" })
        val (stateCode, state) = withContext(Dispatchers.IO) { runLlmsTool(checkout, listOf("state")) }
        if (stateCode != 0) return@post call.respond(HttpStatusCode.InternalServerError, state)
        call.respondText(state, ContentType.Application.Json)
    }
}
