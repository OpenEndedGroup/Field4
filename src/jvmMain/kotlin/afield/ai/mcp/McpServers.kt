package afield.ai.mcp

import afield.app.diagnostics.logging.lprintln
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.request.header
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.client.StdioClientTransport
import io.modelcontextprotocol.kotlin.sdk.client.StreamableHttpClientTransport
import io.modelcontextprotocol.kotlin.sdk.shared.RequestOptions
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequest
import io.modelcontextprotocol.kotlin.sdk.types.CallToolRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ListToolsRequest
import io.modelcontextprotocol.kotlin.sdk.types.Method
import io.modelcontextprotocol.kotlin.sdk.types.PaginatedRequestParams
import io.modelcontextprotocol.kotlin.sdk.types.Tool
import io.modelcontextprotocol.kotlin.sdk.types.ToolListChangedNotification
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.future.await
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered
import kotlinx.serialization.json.JsonObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * The MCP servers configured in `~/.afield/mcp.json`, started when an AI4 conversation first asks for
 * their tools and kept running until Field exits.
 *
 * [tools] is what [afield.ai.tools.ToolRegistry] layers over its built-ins when a conversation sets
 * [afield.ai.tools.ToolExecutionContext.mcp]. It is asked many times a turn, so after the first start it
 * costs one `stat` of the config file. A server that will not start, or exits, is left out with its
 * reason ([status]), and is tried again on a later turn; the reason reaches the model through
 * [instructions], so a missing tool is never silent.
 */
object McpServers {
    private val configFile = McpConfigFile(McpConfigFile::defaultPath)
    private val servers = ConcurrentHashMap<String, McpServerConnection>()
    private val reported = ConcurrentHashMap.newKeySet<String>()

    init {
        Runtime.getRuntime().addShutdownHook(Thread({ shutdown() }, "mcp-servers-shutdown"))
    }

    /** The configured servers' tools, starting any that are not running (in parallel, each within its startup timeout). */
    fun tools(): List<McpTool> {
        val live = sync()
        val starting = live.filter { !it.running() }
        if (starting.isNotEmpty()) runBlocking(Dispatchers.IO) { starting.map { async { it.start() } }.awaitAll() }
        live.forEach { it.refreshIfStale() }
        val seen = HashSet<String>()
        return live.flatMap { it.tools() }.filter { seen.add(it.wireName) }
    }

    /** One line per server for the instructions: its own instructions when running, else why it is missing. */
    fun instructions(): String {
        tools()
        val lines = sync().mapNotNull { it.instructionLine() }
        val problems = configFile.current().problems.map { "- $it" }
        if (lines.isEmpty() && problems.isEmpty()) return ""
        return (listOf("- MCP servers (tools named <server>.<tool>; on the wire <server>__<tool>):") + lines + problems).joinToString("\n")
    }

    /** Every configured server and what state it is in. */
    fun status(): List<McpServerStatus> = sync().map { it.status() }

    /** The connection for [server] when it is configured. */
    internal fun connection(server: String): McpServerConnection? = sync().firstOrNull { it.config.name == server }

    /** Stop every server. Field's shutdown hook does this; tests call it to start clean. */
    fun shutdown() {
        servers.values.forEach { it.stop("Field is exiting") }
        servers.clear()
    }

    /** Bring [servers] in line with the file: start nothing, stop what was removed or changed. */
    private fun sync(): List<McpServerConnection> {
        val config = configFile.current()
        config.problems.filter(reported::add).forEach { lprintln("warning,ai4,mcp", it) }
        val wanted = config.servers.filter { !it.disabled }.associateBy { it.name }
        servers.entries.removeIf { (name, connection) ->
            (wanted[name] != connection.config).also { gone -> if (gone) connection.stop("its entry in mcp.json changed") }
        }
        return wanted.values.map { c -> servers.computeIfAbsent(c.name) { McpServerConnection(c) } }
    }
}

/** What [McpServers.status] reports for one server. */
data class McpServerStatus(val name: String, val state: String, val tools: List<String>, val message: String = "", val pid: Long? = null)

/** One server: its process (stdio) or HTTP session, its MCP client, and its tool list. */
internal class McpServerConnection(val config: McpServerConfig) {
    private sealed interface State {
        object Idle : State
        class Starting(val done: CompletableDeferred<Unit>) : State
        class Running(val client: Client, val process: Process?, val http: HttpClient?, val tools: List<McpTool>, val instructions: String) : State
        class Failed(val message: String, val at: Long) : State
    }

    @Volatile private var state: State = State.Idle
    @Volatile private var stale = false
    private val lock = Any()
    private val stderr = ArrayDeque<String>()

    private fun needsStart(): Boolean = when (val s = state) {
        State.Idle -> true
        is State.Starting, is State.Running -> false
        is State.Failed -> System.currentTimeMillis() - s.at > RETRY_MS
    }

    fun running(): Boolean = state is State.Running

    fun tools(): List<McpTool> = (state as? State.Running)?.tools.orEmpty()

    fun status(): McpServerStatus = when (val s = state) {
        State.Idle -> McpServerStatus(config.name, "idle", emptyList())
        is State.Starting -> McpServerStatus(config.name, "starting", emptyList())
        is State.Running -> McpServerStatus(config.name, "running", s.tools.map { it.name }, pid = s.process?.pid())
        is State.Failed -> McpServerStatus(config.name, "failed", emptyList(), s.message)
    }

    fun instructionLine(): String? = when (val s = state) {
        State.Idle, is State.Starting -> null
        is State.Running -> "  - ${config.name}: ${s.tools.size} tools." +
            s.instructions.trim().take(MAX_INSTRUCTIONS).takeIf { it.isNotEmpty() }?.let { " Its instructions: " + it.replace("\n", " ") }.orEmpty()
        is State.Failed -> "  - ${config.name}: not available (${s.message}); its tools are missing this turn."
    }

    /**
     * Start the server, do the MCP handshake and list its tools, within the startup timeout. Returns at once
     * when it is running or failed recently; waits for a start another turn already began.
     */
    suspend fun start() {
        val done = CompletableDeferred<Unit>()
        val other = synchronized(lock) {
            when (val s = state) {
                is State.Starting -> s.done
                else -> if (!needsStart()) return else { state = State.Starting(done); null }
            }
        }
        if (other != null) return other.await()
        try { launchAndList() } finally { done.complete(Unit) }
    }

    private suspend fun launchAndList() {
        synchronized(stderr) { stderr.clear() }
        var process: Process? = null
        var http: HttpClient? = null
        val client = Client(Implementation(name = "Field", version = "4"))
        try {
            withTimeout((config.startupTimeoutSec * 1000).toLong().milliseconds) {
                val transport = if (config.http) {
                    http = HttpClient(OkHttp) { install(SSE) }
                    StreamableHttpClientTransport(http!!, config.url) { config.headers.forEach { (k, v) -> header(k, v) } }
                } else {
                    process = launch()
                    val p = process!!
                    StdioClientTransport(
                        input = p.inputStream.asSource().buffered(),
                        output = p.outputStream.asSink().buffered(),
                        error = p.errorStream.asSource().buffered(),
                    ) { line -> remember(line); StdioClientTransport.StderrSeverity.IGNORE }
                }
                client.setNotificationHandler<ToolListChangedNotification>(Method.Defined.NotificationsToolsListChanged) {
                    stale = true
                    CompletableDeferred(Unit)
                }
                watchingExit(process) { client.connect(transport) }
                val tools = listAll(client, process)
                val running = State.Running(client, process, http, tools, client.serverInstructions.orEmpty())
                // Stopped while it was starting (its mcp.json entry changed, or Field is exiting): do not keep it.
                if (!synchronized(lock) { (state is State.Starting).also { if (it) state = running } }) {
                    close(running)
                    return@withTimeout
                }
                lprintln("info,ai4,mcp", "MCP server '${config.name}' started: ${tools.size} tools" +
                    (process?.let { " (pid ${it.pid()})" } ?: " (${config.url})"))
            }
            if (state is State.Running) process?.let { p -> p.onExit().thenAccept { exited(it) } }
        } catch (e: Throwable) {
            val message = failure(e, process)
            state = State.Failed(message, System.currentTimeMillis())
            lprintln("warning,ai4,mcp", "MCP server '${config.name}' did not start: $message")
            runCatching { client.close() }
            process?.let(::kill)
            http?.close()
        }
    }

    /** The tool list again after a `notifications/tools/list_changed`. */
    fun refreshIfStale() {
        val s = state as? State.Running ?: return
        if (!stale) return
        stale = false
        runCatching { runBlocking(Dispatchers.IO) { withTimeout(10.seconds) { listAll(s.client, s.process) } } }
            .onSuccess { tools -> state = State.Running(s.client, s.process, s.http, tools, s.instructions) }
            .onFailure { lprintln("warning,ai4,mcp", "MCP server '${config.name}': could not list its tools again: ${it.message}") }
    }

    /**
     * Call [tool] (the server's own name). Returns the server's result, or throws [McpCallFailure] with
     * a sentence for the model: the server is not running, it exited during the call, or the call timed out.
     */
    fun call(tool: String, arguments: JsonObject): CallToolResult {
        if (!running()) runBlocking(Dispatchers.IO) { start() }
        val s = state
        if (s is State.Failed) throw McpCallFailure("MCP server '${config.name}' is not available: ${s.message}")
        val running = s as? State.Running ?: throw McpCallFailure("MCP server '${config.name}' is not running")
        val timeout = (config.timeoutSec * 1000).toLong().milliseconds
        return runBlocking(Dispatchers.IO) {
            try {
                withTimeout(timeout + 2.seconds) {
                    watchingExit(running.process) {
                        running.client.callTool(CallToolRequest(CallToolRequestParams(tool, arguments)), RequestOptions(timeout = timeout))
                    }
                }
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                throw McpCallFailure("${config.name}.$tool timed out after ${config.timeoutSec.toInt()} s; the server is still running")
            } catch (e: McpCallFailure) {
                throw e
            } catch (e: Exception) {
                if (running.process?.isAlive == false) throw McpCallFailure(failure(e, running.process))
                if (e.message.orEmpty().contains("timed out", ignoreCase = true) || e.message.orEmpty().contains("timeout", ignoreCase = true)) {
                    throw McpCallFailure("${config.name}.$tool timed out after ${config.timeoutSec.toInt()} s; the server is still running")
                }
                throw McpCallFailure("${config.name}.$tool failed: ${e.message ?: e::class.java.simpleName}")
            }
        }
    }

    fun stop(why: String) {
        val s = synchronized(lock) { state.also { state = State.Idle } }
        if (s is State.Running) {
            lprintln("info,ai4,mcp", "stopping MCP server '${config.name}': $why")
            close(s)
        }
    }

    // ---- helpers ------------------------------------------------------------------------------------

    private fun launch(): Process {
        val env = config.env
        val command = resolveCommand(config.command, env)
        val builder = ProcessBuilder(listOf(command) + config.args)
        builder.environment().putAll(env)
        if (config.cwd.isNotBlank()) builder.directory(File(config.cwd))
        return builder.start()
    }

    /** Run [block], failing at once if [process] exits first rather than waiting out a timeout. */
    private suspend fun <T> watchingExit(process: Process?, block: suspend () -> T): T {
        if (process == null) return block()
        return kotlinx.coroutines.coroutineScope {
            val work = async { block() }
            val exit = async { process.onExit().await() }
            try {
                select {
                    work.onAwait { it }
                    exit.onAwait { kotlinx.coroutines.delay(200); throw McpCallFailure(failure(null, process)) }
                }
            } finally {
                work.cancel(); exit.cancel()
            }
        }
    }

    private suspend fun listAll(client: Client, process: Process?): List<McpTool> {
        val out = mutableListOf<Tool>()
        var cursor: String? = null
        do {
            val page = watchingExit(process) {
                client.listTools(ListToolsRequest(cursor?.let { PaginatedRequestParams(cursor = it) }))
            }
            out += page.tools
            cursor = page.nextCursor
        } while (cursor != null && out.size < 1000)
        return out.filter { config.tools.isEmpty() || it.name in config.tools }.map { McpTool(config, it) }
    }

    private fun exited(process: Process) {
        val s = state
        if (s is State.Running && s.process === process) {
            val message = failure(null, process)
            state = State.Failed(message, System.currentTimeMillis() - RETRY_MS + RESTART_AFTER_EXIT_MS)
            lprintln("warning,ai4,mcp", "MCP server '${config.name}': $message")
            runCatching { runBlocking { withTimeoutOrNull(1.seconds) { s.client.close() } } }
        }
    }

    private fun remember(line: String) = synchronized(stderr) {
        stderr.addLast(line.take(400))
        while (stderr.size > STDERR_LINES) stderr.removeFirst()
    }

    /** A sentence for the model and the log: what went wrong, with the exit code and the end of stderr. */
    private fun failure(e: Throwable?, process: Process?): String {
        if (e is McpCallFailure) return e.message.orEmpty()
        val exited = process?.let { p -> if (p.isAlive) null else runCatching { p.exitValue() }.getOrNull() }
        val tail = synchronized(stderr) { stderr.takeLast(6).joinToString(" | ") }
        return buildString {
            when {
                exited != null -> append("the server exited with code $exited")
                e is kotlinx.coroutines.TimeoutCancellationException -> append("no answer within ${config.startupTimeoutSec.toInt()} s of starting")
                e is java.io.IOException && process == null && !config.http -> append("could not run '${config.command}': ${e.message}")
                e != null -> append(e.message ?: e::class.java.simpleName)
                else -> append("the server stopped")
            }
            if (tail.isNotBlank()) append("; stderr: ").append(tail.take(800))
        }
    }

    private fun close(s: State.Running) {
        runCatching { runBlocking { withTimeoutOrNull(1.seconds) { s.client.close() } } }
        s.process?.let(::kill)
        s.http?.close()
    }

    /** End the process and anything it started (an `npx` server's `node`): politely, then by force. */
    private fun kill(process: Process) {
        val children = runCatching { process.descendants().toList() }.getOrDefault(emptyList())
        runCatching { process.outputStream.close() }
        process.destroy()
        children.forEach { it.destroy() }
        if (!process.waitFor(2, TimeUnit.SECONDS)) process.destroyForcibly()
        children.filter { it.isAlive }.forEach { it.destroyForcibly() }
    }

    companion object {
        /** A server that failed to start is tried again on the first turn after this. */
        const val RETRY_MS = 30_000L
        /** One that exited is started again on the first turn after this. */
        const val RESTART_AFTER_EXIT_MS = 2_000L
        const val STDERR_LINES = 40
        const val MAX_INSTRUCTIONS = 4000
    }
}

/** A failed MCP call, with a message written for the model to read. */
class McpCallFailure(message: String) : RuntimeException(message)
