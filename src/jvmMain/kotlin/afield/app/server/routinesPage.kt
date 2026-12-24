package afield.app.server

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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * The server side of `/routines.html`, Field's own scheduler page: the scheduled routines in
 * `routines/`, this machine's choices for each (whether Field dispatches it, its schedule, runner,
 * model, effort and standing note), their run histories and reports, their mailboxes, and edits to
 * their definitions, which go through the landing queue like any other change.
 *
 * Every route runs `tools/routines.py` (stdlib-only, so any Python will do, found the way the docs
 * pass finds one) and passes its JSON through; the logic and its tests live there. This file only
 * turns a request into an argv, refusing anything the page would never send, and hands long text
 * (a reply, a note, a new ROUTINE.md) over stdin rather than the command line. All routes are
 * loopback + same-site: the answers carry the checkout's path and the machine's reports, and the
 * actions change what runs tonight. The `sign-in-*` actions, and the `machine` part of the status,
 * belong to the LLMs page's "Sign-in for scheduled runs" panel (`/llms.html`), which calls these
 * routes; the Routines page only warns when a runner cannot sign in.
 */

/** The routine names `routines.py` accepts; anything else is refused before a process starts. */
private val routineName = Regex("[a-z][a-z0-9-]{1,40}")

/** The schedulers `routines.py install` renders for. */
internal val routineHarnesses = setOf("prompt", "launchd", "cron")

/**
 * What `routines.py configure` and `start` take as a runner: a CLI registration from `llms.json`
 * (`claude`, `codex`, `pi`, `field`, or one with its own model, such as `claude-opus-5-6`); empty
 * clears a choice. `routines.py` refuses a name that is not registered.
 */
private val routineRunner = Regex("([a-z0-9][a-z0-9._-]{0,47})?")

internal fun isRoutineRunner(value: String): Boolean = routineRunner.matches(value)

/** The efforts `routines.py configure` and `start` take; empty clears a choice. */
internal val routineEfforts = setOf("", "off", "minimal", "low", "medium", "high", "xhigh", "max")

private val routineCron = Regex("[0-9*/,\\- ]{9,64}")
private val routineModel = Regex("([A-Za-z0-9][A-Za-z0-9._:/@\\[\\]-]{0,127})?")
// ROUTINE.md, PLAYBOOK.md or a companion beside them; routines.py refuses one that does not exist.
private val routineFile = Regex("[A-Z][A-Z_]{0,40}\\.md")
private val routineMessageId = Regex("\\d{8}-\\d{6}-\\d{6}-(routine|marc|lander)")

/** A token from `claude setup-token`, once whitespace is gone: a paste of one that the terminal
 * wrapped arrives with a line break inside it. */
private val routineSignInToken = Regex("[A-Za-z0-9._-]{20,1000}")
private const val ROUTINE_TEXT_LIMIT = 200_000

/**
 * The `routines.py` arguments for `GET /api/routines/adopt`, or `null` for a name or harness the
 * page would never send. An argv, never a shell, so this refuses nonsense rather than quoting it.
 */
internal fun routineAdoptArguments(name: String, harness: String): List<String>? =
    if (routineName.matches(name) && harness in routineHarnesses) listOf("install", name, "--harness", harness, "--json") else null

/** `GET /api/routines/detail`: everything the page shows about one routine. */
internal fun routineDetailArguments(name: String): List<String>? =
    if (routineName.matches(name)) listOf("detail", name, "--json") else null

/**
 * `GET /api/routines/report`: one report's text. `routines.py show` refuses any source that is
 * not one of the routine's own reports; this only keeps a line of text from becoming a flag.
 */
internal fun routineReportArguments(name: String, source: String, whole: Boolean = false): List<String>? =
    if (routineName.matches(name) && source.isNotBlank() && source.length <= 1000 && !source.startsWith("-") &&
        source.none { it == '\n' || it == '\r' || it == '\u0000' }
    ) {
        listOf("show", name, source, "--json") + if (whole) listOf("--whole") else emptyList()
    } else {
        null
    }

/**
 * A margin note on a routine's message: the characters `start until end` of its body (as the page
 * counted them in the text it showed), and what Marc wrote beside them. `routines.py` checks the
 * range against the message and keeps the quote with it.
 */
@Serializable
data class RoutineNote(val start: Int = -1, val end: Int = -1, val comment: String = "")

/** What `mail reply --json-stdin` reads. A class, not `buildJsonObject`, whose `put("…")` reads as a route to the ledger. */
@Serializable
internal data class RoutineReplyPayload(val body: String, val notes: List<RoutineNote>)

private val routineJson = Json { encodeDefaults = true }

/** What the page posts to `/api/routines/action`. Fields an action does not use are ignored. */
@Serializable
data class RoutineAction(
    val action: String = "",
    val name: String = "",
    val enabled: Boolean? = null,
    val schedule: String? = null,
    val runner: String? = null,
    val model: String? = null,
    val effort: String? = null,
    val note: String? = null,
    /** Another scheduler of the routine, as `status` names it, that Marc says is paused (or back on). */
    val pausedElsewhere: String? = null,
    val resumedElsewhere: String? = null,
    val id: String = "",
    val subject: String = "",
    val text: String = "",
    val file: String = "",
    val notes: List<RoutineNote> = emptyList(),
    /** A run's log, as the Runs tab lists it: what `continue` and `handoff` pick up. */
    val source: String = "",
)

/**
 * `continue` and `handoff` start a Field terminal rather than answering: the fixed command
 * `tools/routines.py resume|handoff <name> <log>`, which checks the log is the routine's own,
 * gives the agent the scheduler job's environment (the Claude token never passes through here or
 * the page) and becomes the agent in the run's folder. The page names neither command nor folder.
 */
internal fun routineTerminalArguments(request: RoutineAction): List<String>? {
    val mode = mapOf("continue" to "resume", "handoff" to "handoff")[request.action] ?: return null
    val log = routineReportArguments(request.name, request.source) ?: return null
    if (!request.source.endsWith(".log")) return null
    return listOf("tools/routines.py", mode, log[1], log[2])
}

/**
 * The folder in what `routines.py resume|handoff --print` answers, or `null` when it refused. Its
 * JSON is the last line: stderr is merged into [output], so a warning may come first.
 */
internal fun routineTerminalDirectory(output: String): Path? = runCatching {
    val answer = routineJson.parseToJsonElement(output.trim().lines().last()).jsonObject
    Path.of(answer.getValue("cwd").jsonPrimitive.content)
}.getOrNull()?.takeIf { it.isAbsolute }

private val routineLogStamp = Regex("(\\d{4})(\\d{2})(\\d{2})-(\\d{2})(\\d{2})\\d{2}-\\d+\\.log")

/** A terminal's title, with when its run started: two runs of one routine are otherwise alike. */
internal fun routineTerminalTitle(request: RoutineAction): String {
    val what = if (request.action == "continue") "its own session" else "handoff"
    val run = routineLogStamp.matchEntire(request.source.substringAfterLast('/'))?.destructured
        ?.let { (year, month, day, hour, minute) -> ", run of $year-$month-$day $hour:$minute" }.orEmpty()
    return "${request.name}: $what$run"
}

/** A `routines.py` invocation: its arguments, and what goes to its stdin. */
internal data class RoutineCommand(val arguments: List<String>, val stdin: String? = null)

/**
 * The `routines.py` invocation for [request], or `null` when anything in it is not what the page
 * would send. Values go as `--flag=value`, so one that begins with a dash stays a value.
 */
internal fun routineActionCommand(request: RoutineAction): RoutineCommand? {
    val name = request.name
    val named = routineName.matches(name)
    val subject = request.subject.trim()
    val subjectOk = subject.length <= 200 && subject.none { it == '\n' || it == '\r' }
    val textOk = request.text.length <= ROUTINE_TEXT_LIMIT && request.text.isNotBlank()
    return when (request.action) {
        "configure" -> configureCommand(request)
        "start" -> {
            val runner = request.runner.orEmpty()
            val model = request.model.orEmpty()
            val effort = request.effort.orEmpty()
            if (!named || !isRoutineRunner(runner) || !routineModel.matches(model) || effort !in routineEfforts) return null
            val flags = listOf("--runner" to runner, "--model" to model, "--effort" to effort)
                .filter { it.second.isNotEmpty() }.map { "${it.first}=${it.second}" }
            RoutineCommand(listOf("start", name, "--json") + flags)
        }
        "stop" -> if (named) RoutineCommand(listOf("stop", name, "--json")) else null
        "mail-new" -> if (named && subjectOk && textOk) {
            RoutineCommand(listOf("mail", "post", name, "--from=marc", "--subject=$subject", "--json"), request.text)
        } else {
            null
        }
        "mail-reply" -> replyCommand(request, subject, subjectOk)
        "mail-archive", "mail-reopen" -> if (named && routineMessageId.matches(request.id)) {
            RoutineCommand(listOf("mail", request.action.removePrefix("mail-"), name, request.id, "--json"))
        } else {
            null
        }
        "propose-edit" -> if (named && routineFile.matches(request.file) && subjectOk && textOk) {
            RoutineCommand(listOf("propose-edit", name, "--file=${request.file}", "--note=$subject", "--json"), request.text)
        } else {
            null
        }
        "scheduler-install" -> RoutineCommand(listOf("install-scheduler", "--apply", "--json"))
        // The token goes to stdin, never into an argument another process could read.
        "sign-in-token" -> request.text.filterNot { it.isWhitespace() }.takeIf { routineSignInToken.matches(it) }?.let {
            RoutineCommand(listOf("install-scheduler", "--apply", "--json", "--env=CLAUDE_CODE_OAUTH_TOKEN"), it + "\n")
        }
        "sign-in-forget" -> RoutineCommand(listOf("install-scheduler", "--apply", "--json", "--unset-env=CLAUDE_CODE_OAUTH_TOKEN"))
        "sign-in-check" -> if (request.runner in setOf("claude", "codex")) {
            RoutineCommand(listOf("check-sign-in", "--runner=${request.runner}", "--json"))
        } else {
            null
        }
        "scheduler-uninstall" -> RoutineCommand(listOf("uninstall-scheduler", "--json"))
        else -> null
    }
}

/**
 * `mail reply`: an answer as a whole, margin notes beside parts of the message, or both. With notes
 * the body and notes go to stdin as one JSON object (`--json-stdin`).
 */
private fun replyCommand(request: RoutineAction, subject: String, subjectOk: Boolean): RoutineCommand? {
    val notesOk = request.notes.size <= 200 && request.notes.all {
        it.start >= 0 && it.end > it.start && it.end <= ROUTINE_TEXT_LIMIT && it.comment.isNotBlank() && it.comment.length <= 20_000
    }
    val hasSomething = request.text.isNotBlank() || request.notes.isNotEmpty()
    if (!routineName.matches(request.name) || !routineMessageId.matches(request.id) || !subjectOk || !notesOk || !hasSomething ||
        request.text.length > ROUTINE_TEXT_LIMIT
    ) {
        return null
    }
    val arguments = listOf("mail", "reply", request.name, request.id, "--subject=$subject", "--json")
    if (request.notes.isEmpty()) return RoutineCommand(arguments, request.text)
    val payload = RoutineReplyPayload(request.text, request.notes)
    return RoutineCommand(arguments + "--json-stdin", routineJson.encodeToString(RoutineReplyPayload.serializer(), payload))
}

/** `configure`: only the fields the page sent become flags, so an absent one stays as it was. */
private fun configureCommand(request: RoutineAction): RoutineCommand? {
    val schedule = request.schedule?.trim()
    val valid = routineName.matches(request.name) &&
        (schedule.isNullOrEmpty() || routineCron.matches(schedule)) &&
        (request.runner == null || isRoutineRunner(request.runner)) &&
        (request.model == null || routineModel.matches(request.model)) &&
        (request.effort == null || request.effort in routineEfforts) &&
        (request.note == null || request.note.length <= 4000) &&
        listOfNotNull(request.pausedElsewhere, request.resumedElsewhere).all { label ->
            label.isNotBlank() && label.length <= 200 && label.none { it == '\n' || it == '\r' || it == '\u0000' }
        }
    if (!valid) return null
    val arguments = mutableListOf("configure", request.name, "--json")
    request.enabled?.let { arguments += "--enabled=${if (it) "yes" else "no"}" }
    schedule?.let { arguments += "--schedule=$it" }
    request.runner?.let { arguments += "--runner=$it" }
    request.model?.let { arguments += "--model=$it" }
    request.effort?.let { arguments += "--effort=$it" }
    request.pausedElsewhere?.let { arguments += "--paused-elsewhere=$it" }
    request.resumedElsewhere?.let { arguments += "--resumed-elsewhere=$it" }
    if (request.note != null) arguments += "--note-stdin"
    return RoutineCommand(arguments, request.note)
}

private fun runRoutinesTool(checkout: Path, arguments: List<String>, stdin: String? = null, timeoutSeconds: Long = 60): Pair<Int, String> {
    val process = ProcessBuilder(docsNotesPython() + listOf("tools/routines.py") + arguments)
        .directory(checkout.toFile()).redirectErrorStream(true).start()
    val output = StringBuilder()
    val reader = thread(isDaemon = true) { output.append(process.inputStream.bufferedReader().readText()) }
    process.outputStream.use { stream -> if (stdin != null) stream.write(stdin.toByteArray(Charsets.UTF_8)) }
    if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        return 124 to "tools/routines.py timed out after ${timeoutSeconds}s"
    }
    reader.join(2000)
    return process.exitValue() to output.toString()
}

private fun routinesCheckout(): Path? =
    docsImprovementCheckout()?.takeIf { Files.isRegularFile(it.resolve("tools/routines.py")) }

private const val NO_ROUTINES_CHECKOUT = "This Field is not running from a checkout with tools/routines.py."

internal fun Route.installRoutinesRoutes(policy: DocsAccessPolicy) {
    get("/api/routines") {
        if (call.refuseUnlessSameSiteDocsClient(docsPassPolicy(policy))) return@get
        val checkout = routinesCheckout() ?: return@get call.respond(HttpStatusCode.ServiceUnavailable, NO_ROUTINES_CHECKOUT)
        val (code, output) = withContext(Dispatchers.IO) { runRoutinesTool(checkout, listOf("status", "--json")) }
        if (code != 0) return@get call.respond(HttpStatusCode.InternalServerError, output.ifBlank { "tools/routines.py status exited $code" })
        call.respondText(output, ContentType.Application.Json)
    }
    get("/api/routines/adopt") {
        if (call.refuseUnlessSameSiteDocsClient(docsPassPolicy(policy))) return@get
        val checkout = routinesCheckout() ?: return@get call.respond(HttpStatusCode.ServiceUnavailable, NO_ROUTINES_CHECKOUT)
        val arguments = routineAdoptArguments(call.request.queryParameters["name"].orEmpty(), call.request.queryParameters["harness"].orEmpty())
            ?: return@get call.respond(HttpStatusCode.BadRequest, "not a routine name and harness")
        val (code, output) = withContext(Dispatchers.IO) { runRoutinesTool(checkout, arguments) }
        if (code != 0) return@get call.respond(HttpStatusCode.NotFound, output.ifBlank { "tools/routines.py install exited $code" })
        call.respondText(output, ContentType.Application.Json)
    }
    get("/api/routines/detail") {
        if (call.refuseUnlessSameSiteDocsClient(docsPassPolicy(policy))) return@get
        val checkout = routinesCheckout() ?: return@get call.respond(HttpStatusCode.ServiceUnavailable, NO_ROUTINES_CHECKOUT)
        val arguments = routineDetailArguments(call.request.queryParameters["name"].orEmpty())
            ?: return@get call.respond(HttpStatusCode.BadRequest, "not a routine name")
        val (code, output) = withContext(Dispatchers.IO) { runRoutinesTool(checkout, arguments) }
        if (code != 0) return@get call.respond(HttpStatusCode.NotFound, output.ifBlank { "tools/routines.py detail exited $code" })
        call.respondText(output, ContentType.Application.Json)
    }
    get("/api/routines/report") {
        if (call.refuseUnlessSameSiteDocsClient(docsPassPolicy(policy))) return@get
        val checkout = routinesCheckout() ?: return@get call.respond(HttpStatusCode.ServiceUnavailable, NO_ROUTINES_CHECKOUT)
        val arguments = routineReportArguments(
            call.request.queryParameters["name"].orEmpty(),
            call.request.queryParameters["source"].orEmpty(),
            whole = call.request.queryParameters["whole"] == "1",
        )
            ?: return@get call.respond(HttpStatusCode.BadRequest, "not a routine and report")
        val (code, output) = withContext(Dispatchers.IO) { runRoutinesTool(checkout, arguments) }
        if (code != 0) return@get call.respond(HttpStatusCode.NotFound, output.ifBlank { "tools/routines.py show exited $code" })
        call.respondText(output, ContentType.Application.Json)
    }
    post("/api/routines/action") {
        if (call.refuseUnlessSameSiteDocsClient(docsPassPolicy(policy))) return@post
        val checkout = routinesCheckout() ?: return@post call.respond(HttpStatusCode.ServiceUnavailable, NO_ROUTINES_CHECKOUT)
        val request = call.receive<RoutineAction>()
        if (request.action == "continue" || request.action == "handoff") {
            val arguments = routineTerminalArguments(request)
                ?: return@post call.respond(HttpStatusCode.BadRequest, "not a run log of ${request.name}")
            // The tool starts here and moves to the run's folder before it becomes the agent, so ask
            // it where that is. When it refuses, the terminal says why, and it never left here.
            val (_, answer) = withContext(Dispatchers.IO) { runRoutinesTool(checkout, arguments.drop(1) + "--print") }
            val agentDirectory = routineTerminalDirectory(answer) ?: checkout
            return@post startCodeTerminal(docsNotesPython() + arguments, checkout, routineTerminalTitle(request), 120, 36, agentDirectory)
                .fold(
                    { call.respondText(routineJson.encodeToString(TerminalInfo.serializer(), it), ContentType.Application.Json) },
                    { call.respond(HttpStatusCode.Conflict, it.message ?: "could not start a terminal") },
                )
        }
        val command = routineActionCommand(request)
            ?: return@post call.respond(HttpStatusCode.BadRequest, "not a valid ${request.action} request")
        // Proposing an edit waits for the landing queue to take it; everything else answers at once.
        // A sign-in check waits for the agent's answer.
        val timeout = if (request.action == "propose-edit" || request.action == "sign-in-check") 180L else 60L
        val (code, output) = withContext(Dispatchers.IO) { runRoutinesTool(checkout, command.arguments, command.stdin, timeout) }
        if (code != 0) {
            return@post call.respond(HttpStatusCode.Conflict, output.ifBlank { "tools/routines.py ${command.arguments.first()} exited $code" })
        }
        call.respondText(output, ContentType.Application.Json)
    }
}
