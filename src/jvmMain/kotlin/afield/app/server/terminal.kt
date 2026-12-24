package afield.app.server

import afield.ai.models.LlmRegistry
import afield.app.diagnostics.logging.lprintln
import com.pty4j.PtyProcess
import com.pty4j.PtyProcessBuilder
import com.pty4j.WinSize
import com.pty4j.unix.UnixPtyProcess
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.websocket.DefaultWebSocketServerSession
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readBytes
import io.ktor.websocket.readText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import java.lang.foreign.Arena
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.ValueLayout
import java.lang.invoke.MethodHandle
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.UUID
import kotlin.concurrent.thread

/**
 * A real terminal in the browser: `/terminal.html` (xterm.js) over the `/pty/<id>` WebSocket, with
 * a pseudo-terminal (pty4j) on this side.
 *
 * Its first job is running an interactive agent (`claude` or `codex`) on one handoff batch of the
 * documentation revision pass, started from that batch on `/docs-pass.html` with one sentence of
 * direction, so the agent works through the batch's handoffs and the human answers it in place
 * instead of copying a command into a terminal of their own.
 *
 * This hands out a process on this machine, so the boundary is the revision pass's and nothing
 * looser: loopback and same-site, with the annotation hatches forced shut, on every route here and
 * on the WebSocket upgrade. And the client never names a command or a directory: it picks one of
 * the [TerminalLaunch] kinds, and the server builds the argv and finds the directory. There is no
 * "run this shell line".
 *
 * #### Protocol on `/pty/<id>`
 *
 * Server to client, binary frames are terminal output, the scrollback first on every connect so a
 * reload re-attaches; a text frame `{"type":"exit","code":N}` ends it. A text frame
 * `{"type":"replay","shown":N}` precedes the scrollback: a page has already had its first N bytes, so
 * the queries in them were answered then, and answering again would type into the program. Client to
 * server, binary or text frames are keystrokes, except a text frame that is a JSON object with
 * `"type":"resize"`, which carries `cols` and `rows`, and the grid's `width` and `height` in CSS
 * pixels. Closing the page detaches; the process keeps running until it exits or is killed through
 * `POST /api/terminal/<id>/kill`.
 */

/**
 * What the page may start. [kind] is `claude` (in the checkout, [text] as an optional first
 * message), `handoff-batch` (in [batch]'s open session worktree, [text] as the human's direction),
 * `land-watch` (`tools/land.py status --watch` in the checkout, for /land.html; [text] is ignored;
 * plain glyphs, since xterm.js has no Nerd Font), or `refactor-batch`, which `refactorPass.kt`
 * plans instead and which needs an imported refactor plan.
 */
@Serializable
data class TerminalLaunch(val kind: String, val text: String = "", val batch: String = "", val cols: Int = 120, val rows: Int = 36)

@Serializable
data class TerminalInfo(
    val id: String,
    val kind: String,
    val title: String,
    val directory: String,
    val startedAtEpochMs: Long,
    val running: Boolean,
    val exitCode: Int? = null,
    /** The handoff batch a `handoff-batch` terminal works on, so the page can show it there. */
    val batch: String = "",
    /** Pages attached to it now; 0 for one whose page was closed and which runs on detached. */
    val viewers: Int = 0,
    /** When it last printed anything, 0 before any: how long a detached agent has been waiting. */
    val lastOutputAtEpochMs: Long = 0,
)

/**
 * What a launch runs, and where. [agentDirectory] is where the agent ends up, which the pages show
 * and resolve printed paths against; it differs from [directory] when argv is a launcher that moves.
 */
internal data class TerminalPlan(val argv: List<String>, val directory: Path, val title: String, val agentDirectory: Path = directory)

private val terminalJson = Json { encodeDefaults = true; explicitNulls = true; ignoreUnknownKeys = true }

/**
 * The argv and directory for [launch], or a readable refusal. Pure, so the tests can pin it:
 * [sessionWorktree] answers "where is this batch's open session", and nothing else is consulted.
 */
internal fun terminalPlan(launch: TerminalLaunch, checkout: Path, agent: String, uv: String = "uv", agentArgs: List<String> = emptyList(),
                          sessionWorktree: (String) -> Path?): Result<TerminalPlan> {
    val text = launch.text.trim()
    if (text.length > 4000 || text.any { it.code < 0x20 && it != '\n' && it != '\t' }) {
        return Result.failure(IllegalArgumentException("the text must be at most 4000 characters, without control characters"))
    }
    return when (launch.kind) {
        // The kind keeps its old name on the wire; it starts whichever agent [fieldAgent] names.
        "claude" -> if (agent == FIELD_AI4_AGENT) fieldAi4Plan(text, checkout, uv, "Field AI4")
            else Result.success(TerminalPlan(listOf(agent) + agentArgs + if (text.isEmpty()) emptyList() else listOf(text), checkout, Path.of(agent).fileName.toString()))
        "handoff-batch" -> {
            if (launch.batch !in docsPassBatches) return Result.failure(IllegalArgumentException("unknown batch '${launch.batch}'"))
            val worktree = sessionWorktree(launch.batch)
                ?: return Result.failure(IllegalStateException("the ${launch.batch} batch has no open session; start one first"))
            val title = "${launch.batch}" + if (text.isEmpty()) "" else ": ${text.take(60)}"
            if (agent == FIELD_AI4_AGENT) fieldAi4Plan(handoffBatchBrief(text), worktree, uv, title)
            else Result.success(TerminalPlan(listOf(agent) + agentArgs + handoffBatchBrief(text), worktree, title))
        }
        "land-watch" -> Result.success(TerminalPlan(listOf("/usr/bin/env", "FIELD_LAND_PLAIN=1", uv, "run", "python", "tools/land.py", "status", "--watch"), checkout, "landing queue"))
        else -> Result.failure(IllegalArgumentException("unknown terminal kind '${launch.kind}'"))
    }
}

/** What [fieldAgent] returns for Field's own agent: not an executable, a choice [terminalPlan] expands. */
internal const val FIELD_AI4_AGENT = "field"

/**
 * A terminal that runs one AI4 job over [dir] with `tools/field_repo_agent.py`. AI4 has no interactive
 * terminal client, so it needs a prompt: an empty one is refused rather than opening a shell that does nothing.
 */
private fun fieldAi4Plan(prompt: String, dir: Path, uv: String, title: String): Result<TerminalPlan> =
    if (prompt.isBlank()) Result.failure(IllegalArgumentException("Field's own agent runs one prompt at a time; type what it should do"))
    else Result.success(TerminalPlan(listOf(uv, "run", "--project", ".", "--group", "backdoor", "python", "tools/field_repo_agent.py",
        "--root", ".", "--write", "**", "--prompt", prompt), dir, title))

/** The first message for a `handoff-batch` terminal: the session brief, then the human's sentence. */
internal fun handoffBatchBrief(direction: String): String {
    val said = if (direction.isEmpty()) "" else "\n\nThe human's direction for this batch:\n\n> ${direction.replace("\n", "\n> ")}"
    return """
        |Read HANDOFF_SESSION.md, then work through its handoffs in order.$said
        |
        |Do not stop between handoffs to ask for confirmation: the human is watching this terminal and
        |has said what they want. Close each handoff as the brief describes when it is done, and land
        |the branch through the queue as it says. Stop only on a real failure (a build error, a capture
        |showing Field's error marker, a lander bounce) or a decision the direction does not cover, and
        |then say exactly what it is.
    """.trimMargin()
}

/** The open session worktree for [batch], from the file `docs_notes.py handoff-session` writes. */
internal fun handoffSessionWorktree(checkout: Path, batch: String): Path? = runCatching {
    val sessions = Json.parseToJsonElement(Files.readString(checkout.resolve(".field-backdoor/docs-pass/sessions.json")))
    (sessions as kotlinx.serialization.json.JsonArray).map { it.jsonObject }
        .lastOrNull { it["batch"]?.jsonPrimitive?.content == batch }
        ?.get("worktree")?.jsonPrimitive?.content?.let { Path.of(it) }
}.getOrNull()?.takeIf { Files.isDirectory(it) }

/**
 * The coding agent Field starts for [use] (`handoff`: the docs-pass and Routines terminals; `docs.revise`):
 * `claude`, `codex`, `pi`, or `field` (AI4 itself, [FIELD_AI4_AGENT]). With an LLM registry
 * (`~/.afield/llms.json`) that is [use]'s registration, as `tools/llms.py` resolves it, so the landing
 * queue and the docs revision pass agree with the terminals here. Before the registry: `FIELD_AGENT`,
 * else the first word of `~/.afield/agent`, else `claude`.
 */
internal fun fieldAgent(env: Map<String, String> = System.getenv(), file: Path = Paths.get(System.getProperty("user.home"), ".afield", "agent"),
                        use: String = "handoff"): String {
    val agents = setOf("claude", "codex", "pi", FIELD_AI4_AGENT)
    if (LlmRegistry.exists()) {
        runCatching { LlmRegistry.resolve(use, env = env).registration.cli }.getOrNull()?.takeIf { it in agents }?.let { return it }
    }
    val fromFile = runCatching { Files.readString(file).trim().split(Regex("\\s+")).first() }.getOrDefault("")
    return listOf(env["FIELD_AGENT"].orEmpty(), fromFile).map { it.trim().lowercase() }.firstOrNull { it in agents } ?: "claude"
}

/** The model, effort and extra arguments [use]'s registration adds to its CLI ([LlmRegistry.cliArgs]); none before the registry. */
internal fun fieldAgentArgs(use: String = "handoff"): List<String> =
    if (!LlmRegistry.exists()) emptyList() else runCatching { LlmRegistry.cliArgs(LlmRegistry.resolve(use).registration) }.getOrDefault(emptyList())

/** [name] on PATH or in the usual install places: a Field started from the Dock has a thin PATH. */
internal fun terminalExecutable(name: String): String {
    val home = System.getProperty("user.home")
    // pi installs with npm, so under nvm it lives in ~/.nvm/versions/node/<version>/bin.
    val nvm = runCatching { Files.list(Paths.get(home, ".nvm", "versions", "node")).use { s -> s.map { it.resolve("bin").resolve(name) }.toList() } }
        .getOrDefault(emptyList()).sortedDescending()
    val candidates = System.getenv("PATH").orEmpty().split(java.io.File.pathSeparator).filter { it.isNotBlank() }.map { Paths.get(it, name) } +
        listOf(Paths.get(home, ".local", "bin", name), Paths.get(home, ".claude", "local", name), Paths.get("/opt/homebrew/bin", name), Paths.get("/usr/local/bin", name)) + nvm
    return candidates.firstOrNull { Files.isExecutable(it) }?.toString() ?: name
}

/** The child's environment: this JVM's, with a real TERM, a PATH that reaches the tools, and no nesting markers. */
internal fun terminalEnvironment(base: Map<String, String>): Map<String, String> {
    val home = System.getProperty("user.home")
    val env = base.toMutableMap()
    // A Field launched by an agent carries these, and `claude` refuses to start "inside" one.
    listOf("CLAUDECODE", "CLAUDE_CODE_ENTRYPOINT", "CLAUDE_CODE_SSE_PORT", "CLAUDE_CODE_CHILD_SESSION").forEach(env::remove)
    // The terminal Field was launched from names itself in these. An image program that believes them
    // sends what that terminal can draw and this one cannot, instead of asking.
    env.keys.removeAll { name -> OTHER_TERMINALS.any(name::startsWith) }
    env["TERM"] = "xterm-256color"
    env["COLORTERM"] = "truecolor"
    env["TERM_PROGRAM"] = "field-terminal"
    env.putIfAbsent("LANG", "en_US.UTF-8")
    val extra = listOf("$home/.local/bin", "/opt/homebrew/bin", "/usr/local/bin")
    val path = env["PATH"].orEmpty().split(java.io.File.pathSeparator).filter { it.isNotBlank() }
    env["PATH"] = (path + extra.filter { it !in path }).joinToString(java.io.File.pathSeparator)
    return env
}

private val OTHER_TERMINALS = listOf("KITTY_", "GHOSTTY_", "WEZTERM_", "ITERM_", "LC_TERMINAL", "TERM_PROGRAM", "TERM_SESSION_ID", "KONSOLE_", "TMUX", "VSCODE_")

/**
 * Follows terminal output byte by byte, telling text from escape sequences: CSI, and the strings
 * (OSC, DCS, APC) that carry titles, links and images. An image is one long sequence, or a run of
 * kitty chunks, and a cut inside it would show the rest as base64 text.
 */
internal class TerminalSequenceScanner {
    private enum class State { TEXT, ESCAPE, INTERMEDIATE, CSI, STRING, STRING_ESCAPE }

    private var state = State.TEXT
    private var osc = false
    /** The head of an APC string, as far as its `;`: a kitty command's keys. Null once past it, or in another string. */
    private var keys: StringBuilder? = null
    private var moreChunks = false

    /** True between sequences, and not between the chunks of one kitty image. */
    val between: Boolean get() = state == State.TEXT && !moreChunks

    /** Takes [byte]; true if it is text rather than part of a sequence. */
    fun accept(byte: Byte): Boolean {
        val c = byte.toInt() and 0xff
        when (state) {
            State.TEXT -> {
                if (c != ESC) { moreChunks = false; return true }
                state = State.ESCAPE
            }
            State.ESCAPE -> escape(c)
            State.INTERMEDIATE -> if (c !in 0x20..0x2f) state = State.TEXT
            State.CSI -> if (c == ESC) state = State.ESCAPE else if (c in 0x40..0x7e || c == CAN || c == SUB) state = State.TEXT
            State.STRING -> when {
                c == ESC -> state = State.STRING_ESCAPE
                c == CAN || c == SUB || (osc && c == BEL) -> state = State.TEXT
                c == ';'.code -> endKeys()
                else -> keys?.let { if (it.length < 512) it.append(c.toChar()) }
            }
            // ESC \ ends the string; ESC and anything else abandons it for a new sequence.
            State.STRING_ESCAPE -> { endKeys(); if (c == '\\'.code) state = State.TEXT else escape(c) }
        }
        return false
    }

    private fun escape(c: Int) {
        osc = c == ']'.code
        keys = if (c == '_'.code) StringBuilder() else null
        state = when (c) {
            '['.code -> State.CSI
            ']'.code, 'P'.code, '_'.code, '^'.code, 'X'.code -> State.STRING
            in 0x20..0x2f -> State.INTERMEDIATE
            ESC -> State.ESCAPE
            else -> State.TEXT
        }
    }

    private fun endKeys() {
        val text = keys?.toString() ?: return
        keys = null
        if (text.startsWith("G")) moreChunks = "m=1" in text.drop(1).split(',')
    }

    private companion object { const val ESC = 0x1b; const val BEL = 0x07; const val CAN = 0x18; const val SUB = 0x1a }
}

/** The last [limit] bytes or so of a terminal's output, trimmed to half that between sequences, never inside an image. */
internal class TerminalScrollback(private val limit: Int = 16 * 1024 * 1024) : ByteArrayOutputStream() {
    fun append(bytes: ByteArray) {
        write(bytes, 0, bytes.size)
        if (count > limit) trim(count - limit / 2)
    }

    /** The last [n] bytes, or all there are; without copying the rest, since [FieldTerminal][afield.ui.output.FieldTerminal] polls it. */
    fun last(n: Long): ByteArray = buf.copyOfRange(count - n.coerceIn(0, count.toLong()).toInt(), count)

    private fun trim(from: Int) {
        val scanner = TerminalSequenceScanner()
        var cut = 0
        while (cut < count && !(cut >= from && scanner.between && buf[cut].toInt() and 0xc0 != 0x80)) scanner.accept(buf[cut++])
        // One sequence fills it all: what follows is its tail, so open a string that swallows that.
        val kept = if (cut < count || scanner.between) buf.copyOfRange(cut, count) else UNFINISHED
        reset()
        write(kept, 0, kept.size)
    }

    private companion object { val UNFINISHED = "\u001b_~".toByteArray() }
}

/** A terminal's scrollback for a page that attaches; a page has already had its first [shown] bytes. */
private class TerminalReplay(val bytes: ByteArray, val shown: Int)

private class TerminalSession(val info: TerminalInfo, val process: PtyProcess) {
    private val lock = Any()
    private val scrollback = TerminalScrollback()
    private val subscribers = mutableSetOf<Channel<ByteArray>>()
    @Volatile var exitCode: Int? = null
    /** When output last arrived, 0 before any; [writeToTerminal] waits for a shell to settle on it. */
    @Volatile
    var lastOutputAtMs = 0L
    /** Code's writes, in order, off the caller's thread. */
    val writer: java.util.concurrent.ExecutorService by lazy {
        java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "terminal-write-${info.id}").apply { isDaemon = true } }
    }

    /** Subscribes, returning the scrollback so far; the channel then gets everything after it. */
    fun attach(channel: Channel<ByteArray>): TerminalReplay = synchronized(lock) {
        if (exitCode == null) subscribers += channel else channel.close()
        val bytes = scrollback.toByteArray()
        val shown = (bytes.size - (totalBytes - shownBytes)).coerceIn(0, bytes.size.toLong()).toInt()
        shownBytes = totalBytes
        TerminalReplay(bytes, shown)
    }

    fun detach(channel: Channel<ByteArray>) = synchronized(lock) { subscribers -= channel }

    /** Bytes ever published; the scrollback holds the last of them. */
    var totalBytes = 0L
        private set
    /** How many of [totalBytes] some page has had. */
    private var shownBytes = 0L

    /** The output after byte [offset] of everything published (as much of it as the scrollback kept), and the new offset. */
    fun outputSince(offset: Long): Pair<ByteArray, Long> = synchronized(lock) {
        scrollback.last(totalBytes - offset) to totalBytes
    }

    fun publish(bytes: ByteArray) = synchronized(lock) {
        lastOutputAtMs = System.currentTimeMillis()
        totalBytes += bytes.size
        scrollback.append(bytes)
        // A subscriber that cannot keep up is dropped rather than waited for; reconnecting replays the scrollback.
        subscribers.removeAll { channel ->
            val dropped = !channel.trySend(bytes).isSuccess
            if (dropped) channel.close()
            dropped
        }
        if (subscribers.isNotEmpty()) shownBytes = totalBytes
    }

    fun finish(code: Int) = synchronized(lock) {
        exitCode = code
        subscribers.forEach { it.close() }
        subscribers.clear()
    }

    fun snapshot() = synchronized(lock) {
        info.copy(running = exitCode == null, exitCode = exitCode, viewers = subscribers.size, lastOutputAtEpochMs = lastOutputAtMs)
    }
}

/**
 * Sets the pty's size, with [width] and [height] in pixels, which image programs divide by the grid
 * to learn a cell's size. pty4j's own setter drops the pixels, so on macOS and Linux this is the
 * `TIOCSWINSZ` ioctl on its descriptor; anywhere else, or if that fails, it is pty4j's.
 */
internal fun PtyProcess.resizeTerminal(cols: Int, rows: Int, width: Int, height: Int) {
    val set = width > 0 && height > 0 && this is UnixPtyProcess && runCatching {
        Arena.ofConfined().use { arena ->
            // struct winsize { unsigned short ws_row, ws_col, ws_xpixel, ws_ypixel; }
            val size = arena.allocate(8, 2)
            listOf(rows, cols, width, height).forEachIndexed { i, n -> size.set(ValueLayout.JAVA_SHORT, i * 2L, n.toShort()) }
            setWindowSizeIoctl.invokeWithArguments(pty.masterFD, TIOCSWINSZ, size) as Int == 0
        }
    }.getOrDefault(false)
    if (!set) winSize = WinSize(cols, rows)
}

private val TIOCSWINSZ = if (System.getProperty("os.name").startsWith("Mac")) 0x80087467L else 0x5414L

private val setWindowSizeIoctl: MethodHandle by lazy {
    val linker = Linker.nativeLinker()
    linker.downcallHandle(linker.defaultLookup().find("ioctl").get(),
        FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.JAVA_INT, ValueLayout.JAVA_LONG, ValueLayout.ADDRESS), Linker.Option.firstVariadicArg(2))
}

private object TerminalSessions {
    private const val MAX_RUNNING = 4
    private const val MAX_KEPT = 12
    private val sessions = LinkedHashMap<String, TerminalSession>()

    init {
        Runtime.getRuntime().addShutdownHook(Thread { synchronized(this) { sessions.values.toList() }.forEach { kill(it) } })
    }

    @Synchronized fun get(id: String) = sessions[id]

    @Synchronized fun list() = sessions.values.map { it.snapshot() }

    fun start(launch: TerminalLaunch, plan: TerminalPlan): Result<TerminalInfo> {
        val command = plan.argv
        val directory = plan.directory
        synchronized(this) {
            if (sessions.values.count { it.exitCode == null } >= MAX_RUNNING) {
                // Closing a terminal's page only detaches it, so "close one" would not help: it has to be ended.
                return Result.failure(IllegalStateException("$MAX_RUNNING terminals are already running; end one on /terminals.html first"))
            }
        }
        val process = try {
            PtyProcessBuilder(command.toTypedArray())
                .setDirectory(directory.toString())
                .setEnvironment(terminalEnvironment(System.getenv()))
                .setInitialColumns(launch.cols.coerceIn(20, 500))
                .setInitialRows(launch.rows.coerceIn(5, 200))
                .setConsole(false)
                .start()
        } catch (error: Exception) {
            return Result.failure(IllegalStateException("could not start ${command.first()}: $error"))
        }
        val id = UUID.randomUUID().toString()
        val info = TerminalInfo(id, launch.kind, plan.title, plan.agentDirectory.toString(), System.currentTimeMillis(), true, batch = launch.batch)
        val session = TerminalSession(info, process)
        lprintln("server", "Terminal $id (${launch.kind}) in $directory: ${command.first()}")
        synchronized(this) {
            sessions[id] = session
            sessions.entries.filter { it.value.exitCode != null }.dropLast(MAX_KEPT).forEach { sessions.remove(it.key) }
        }
        thread(name = "terminal-$id", isDaemon = true) {
            val buffer = ByteArray(16 * 1024)
            val input = process.inputStream
            try {
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    if (n > 0) session.publish(buffer.copyOf(n))
                }
            } catch (_: java.io.IOException) {
                // The pty closes under the reader when the process exits.
            }
            val code = process.waitFor()
            session.publish("\r\n[process exited with code $code]\r\n".toByteArray())
            session.finish(code)
            lprintln("server", "Terminal $id exited with $code")
        }
        return Result.success(session.snapshot())
    }

    fun kill(session: TerminalSession) {
        if (session.exitCode != null) return
        // pty4j's process has no ProcessHandle of its own (`toHandle()` throws), so look it up by pid.
        runCatching { ProcessHandle.of(session.process.pid()).ifPresent { it.descendants().forEach(ProcessHandle::destroy) } }
        session.process.destroy()
    }
}

private suspend fun DefaultWebSocketServerSession.refuseUnlessTerminalClient(policy: DocsAccessPolicy): Boolean {
    val pass = docsPassPolicy(policy)
    val refusal = refuseDocsAnnotationRequest(pass, call.request.local.remoteAddress)
        ?: refuseCrossSiteDocsRequest(pass, call.request.headers[SEC_FETCH_SITE_HEADER], call.request.headers[HttpHeaders.Origin], call.request.headers[HttpHeaders.Host])
        ?: return false
    lprintln("warning,server", "Refused a terminal WebSocket from ${call.request.local.remoteAddress} origin=${call.request.headers[HttpHeaders.Origin] ?: "<none>"}")
    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, refusal.reason.take(120)))
    return true
}

private suspend fun ApplicationCall.respondTerminal(info: TerminalInfo) =
    respondText(terminalJson.encodeToString(TerminalInfo.serializer(), info), ContentType.Application.Json)

/** The terminal's routes; every one of them is the revision pass's boundary, loopback + same-site. */
internal fun Route.installTerminalRoutes(policy: DocsAccessPolicy) {
    val pass = docsPassPolicy(policy)
    get("/api/terminal") {
        if (call.refuseUnlessSameSiteDocsClient(pass)) return@get
        call.respondText(terminalJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(TerminalInfo.serializer()), TerminalSessions.list()), ContentType.Application.Json)
    }
    post("/api/terminal") {
        if (call.refuseUnlessSameSiteDocsClient(pass)) return@post
        val checkout = docsImprovementCheckout()
            ?: return@post call.respond(HttpStatusCode.ServiceUnavailable, "The checkout is not usable; set $DOCS_IMPROVEMENT_DIRECTORY_ENV.")
        val launch = call.receive<TerminalLaunch>()
        val planned = if (launch.kind == "refactor-batch") refactorTerminalPlan(launch, checkout, terminalExecutable("uv"))
            else terminalPlan(launch, checkout, fieldAgent().let { if (it == FIELD_AI4_AGENT) it else terminalExecutable(it) }, terminalExecutable("uv"),
                fieldAgentArgs()) { handoffSessionWorktree(checkout, it) }
        val plan = planned
            .getOrElse { return@post call.respond(HttpStatusCode.BadRequest, it.message ?: "bad request") }
        TerminalSessions.start(launch, plan)
            .onSuccess { call.respondTerminal(it) }
            .onFailure { call.respond(HttpStatusCode.Conflict, it.message ?: "could not start") }
    }
    post("/api/terminal/{id}/kill") {
        if (call.refuseUnlessSameSiteDocsClient(pass)) return@post
        val session = TerminalSessions.get(call.parameters["id"].orEmpty()) ?: return@post call.respond(HttpStatusCode.NotFound, "no such terminal")
        TerminalSessions.kill(session)
        call.respondTerminal(session.snapshot())
    }
    webSocket("/pty/{id}") {
        if (refuseUnlessTerminalClient(policy)) return@webSocket
        val session = TerminalSessions.get(call.parameters["id"].orEmpty())
            ?: return@webSocket close(CloseReason(CloseReason.Codes.CANNOT_ACCEPT, "no such terminal"))
        val output = Channel<ByteArray>(capacity = 1024)
        val replay = session.attach(output)
        if (replay.bytes.isNotEmpty()) {
            send(Frame.Text("""{"type":"replay","shown":${replay.shown}}"""))
            send(Frame.Binary(true, replay.bytes))
        }
        val writer = launch {
            for (bytes in output) send(Frame.Binary(true, bytes))
            session.exitCode?.let { send(Frame.Text("""{"type":"exit","code":$it}""")) }
        }
        val stdin = session.process.outputStream
        try {
            for (frame in incoming) {
                val bytes = when (frame) {
                    is Frame.Binary -> frame.readBytes()
                    is Frame.Text -> {
                        val text = frame.readText()
                        if (text.startsWith("{\"type\":\"resize\"")) {
                            runCatching {
                                val o = Json.parseToJsonElement(text).jsonObject
                                fun pixels(name: String) = (o[name]?.jsonPrimitive?.int ?: 0).coerceIn(0, 65535)
                                session.process.resizeTerminal(o["cols"]!!.jsonPrimitive.int.coerceIn(20, 500), o["rows"]!!.jsonPrimitive.int.coerceIn(5, 200), pixels("width"), pixels("height"))
                            }
                            continue
                        }
                        text.toByteArray()
                    }
                    else -> continue
                }
                if (session.exitCode == null) withContext(Dispatchers.IO) { runCatching { stdin.write(bytes); stdin.flush() } }
            }
        } finally {
            session.detach(output)
            output.close()
            writer.join()
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Terminals that box code starts (`Box.terminal(...)` in afield/ui/output/terminalOutput.kt). Box code
// already runs anything it likes on this machine, so here, unlike the HTTP launch route above, the
// caller names the argv and the directory. The browser half is the same /terminal.html and /pty/<id>.
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Starts [argv] in [directory] on a pty, under the same running-terminal cap as the pages' terminals.
 * [agentDirectory] is the folder to report, for a launcher that changes folder before it runs the agent.
 */
internal fun startCodeTerminal(
    argv: List<String>, directory: Path, title: String, cols: Int, rows: Int, agentDirectory: Path = directory,
): Result<TerminalInfo> {
    require(argv.isNotEmpty()) { "a terminal needs a command" }
    return TerminalSessions.start(TerminalLaunch("box", cols = cols, rows = rows), TerminalPlan(argv, directory, title, agentDirectory))
}

/**
 * Types [bytes] into terminal [id], as if from the keyboard; false if it is gone or has exited.
 * The write is queued until the program has printed something and been quiet for a moment: a
 * shell discards what is typed before its line editor starts, which is exactly when a box that
 * has just started one writes to it.
 */
internal fun writeToTerminal(id: String, bytes: ByteArray): Boolean {
    val session = TerminalSessions.get(id) ?: return false
    if (session.exitCode != null) return false
    session.writer.execute {
        val deadline = System.currentTimeMillis() + 5000
        while (session.exitCode == null && System.currentTimeMillis() < deadline &&
            (session.lastOutputAtMs == 0L || System.currentTimeMillis() - session.lastOutputAtMs < 300)) Thread.sleep(50)
        if (session.exitCode == null) runCatching { session.process.outputStream.apply { write(bytes); flush() } }
    }
    return true
}

/** Ends terminal [id] and its children; a no-op for one that has already exited. */
internal fun killTerminal(id: String) { TerminalSessions.get(id)?.let(TerminalSessions::kill) }

/** Terminal [id]'s state, or null once it has been forgotten. */
internal fun terminalInfo(id: String): TerminalInfo? = TerminalSessions.get(id)?.snapshot()

/** Bytes terminal [id] has printed so far, or 0 if it is gone: a mark for [terminalOutputSince]. */
internal fun terminalOutputMark(id: String): Long = TerminalSessions.get(id)?.totalBytes ?: 0L

/** What terminal [id] printed after [mark], and the next mark; null once it is forgotten. */
internal fun terminalOutputSince(id: String, mark: Long): Pair<ByteArray, Long>? = TerminalSessions.get(id)?.outputSince(mark)

/** True once terminal [id] has printed something and then been quiet for [quietMs], or has exited. */
internal fun terminalSettled(id: String, quietMs: Long = 300): Boolean {
    val session = TerminalSessions.get(id) ?: return true
    if (session.exitCode != null) return true
    return session.lastOutputAtMs != 0L && System.currentTimeMillis() - session.lastOutputAtMs >= quietMs
}
