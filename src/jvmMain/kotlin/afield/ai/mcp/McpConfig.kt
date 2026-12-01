package afield.ai.mcp

import afield.ai.tools.ToolEffect
import afield.ai.tools.ToolExposure
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/**
 * One MCP server from `~/.afield/mcp.json`. Either [command] (stdio) or [url] (streamable HTTP) is set.
 *
 * The file uses the `mcpServers` shape Claude Code, Claude Desktop and Cursor read, so an entry can be
 * copied between them; the keys after `env` / `headers` are Field's own and the others ignore them.
 */
data class McpServerConfig(
    /** The key in `mcpServers`; the namespace of the server's tools (`novelty` → `novelty.rank`). */
    val name: String,
    val command: String = "",
    val args: List<String> = emptyList(),
    val env: Map<String, String> = emptyMap(),
    val cwd: String = "",
    val url: String = "",
    val headers: Map<String, String> = emptyMap(),
    /** How long one tool call may take before it fails with a timeout. */
    val timeoutSec: Double = 120.0,
    /** How long starting the server, its handshake and its tool list may take. */
    val startupTimeoutSec: Double = 30.0,
    /** DIRECT sends every schema with every request; DEFERRED lists the names and loads schemas on request. */
    val exposure: ToolExposure = ToolExposure.DIRECT,
    /** What every tool of this server does, as you declare it; null = undeclared (see [McpTool.meta]). */
    val effects: Set<ToolEffect>? = null,
    /** Per-tool declarations by the server's own tool name, overriding [effects]. */
    val toolEffects: Map<String, Set<ToolEffect>> = emptyMap(),
    /** Only these tools (the server's own names); empty = all. */
    val tools: Set<String> = emptySet(),
    val disabled: Boolean = false,
) {
    val http: Boolean get() = url.isNotBlank()
}

/** What the file held: the servers it configures and anything wrong with it, said once per server. */
data class McpConfig(val servers: List<McpServerConfig>, val problems: List<String> = emptyList())

/**
 * The config file, re-read when its modification time or size changes, so an edit applies to the next
 * AI turn without a restart. Between changes a read costs one `stat`.
 */
internal class McpConfigFile(private val path: () -> Path) {
    private data class Stamp(val path: Path, val modified: Long, val size: Long)
    @Volatile private var cached: Pair<Stamp?, McpConfig>? = null

    fun current(): McpConfig {
        val p = path()
        val stamp = runCatching {
            if (Files.isRegularFile(p)) Stamp(p, Files.getLastModifiedTime(p).toMillis(), Files.size(p)) else null
        }.getOrNull()
        cached?.let { (seen, config) -> if (seen == stamp) return config }
        val config = if (stamp == null) McpConfig(emptyList()) else readMcpConfig(Files.readString(p), p.toString())
        cached = stamp to config
        return config
    }

    companion object {
        /** `-Dafield.mcp.config`, else `AFIELD_MCP_CONFIG`, else `~/.afield/mcp.json`. */
        fun defaultPath(): Path =
            (System.getProperty("afield.mcp.config")?.takeIf { it.isNotBlank() }
                ?: System.getenv("AFIELD_MCP_CONFIG")?.takeIf { it.isNotBlank() })
                ?.let { Path.of(it) }
                ?: Path.of(System.getProperty("user.home"), ".afield", "mcp.json")
    }
}

private val SERVER_NAME = Regex("[A-Za-z0-9_-]{1,32}")

/** Parse the file's text. A bad entry is skipped with a problem naming it; the rest still load. */
fun readMcpConfig(text: String, source: String = "mcp.json"): McpConfig {
    val root = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrElse {
        return McpConfig(emptyList(), listOf("$source is not a JSON object: ${it.message}"))
    }
    val servers = (root["mcpServers"] ?: root["servers"]) as? JsonObject
        ?: return McpConfig(emptyList(), listOf("$source has no \"mcpServers\" object"))
    val problems = mutableListOf<String>()
    val out = servers.mapNotNull { (name, value) ->
        runCatching {
            require(name.matches(SERVER_NAME)) { "a server name is letters, digits, _ and -, at most 32" }
            val o = value as? JsonObject ?: error("not an object")
            fun str(key: String) = (o[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
            fun strings(key: String) = (o[key] as? JsonArray).orEmpty().map { (it as JsonPrimitive).content }
            fun map(key: String) = (o[key] as? JsonObject).orEmpty().mapValues { (it.value as JsonPrimitive).content }
            fun effects(e: kotlinx.serialization.json.JsonElement) = (e as JsonArray).map {
                val n = (it as JsonPrimitive).content.trim().uppercase()
                runCatching { ToolEffect.valueOf(n) }.getOrElse { error("unknown effect '$n'; one of ${ToolEffect.entries.joinToString()}") }
            }.toSet()
            val config = McpServerConfig(
                name = name,
                command = str("command"),
                args = strings("args"),
                env = map("env"),
                cwd = str("cwd"),
                url = str("url"),
                headers = map("headers"),
                timeoutSec = (o["timeoutSec"] as? JsonPrimitive)?.doubleOrNull ?: 120.0,
                startupTimeoutSec = (o["startupTimeoutSec"] as? JsonPrimitive)?.doubleOrNull ?: 30.0,
                exposure = str("exposure").takeIf { it.isNotBlank() }?.let {
                    runCatching { ToolExposure.valueOf(it.trim().uppercase()) }.getOrElse { _ -> error("exposure is direct or deferred") }
                }?.also { require(it == ToolExposure.DIRECT || it == ToolExposure.DEFERRED) { "exposure is direct or deferred" } }
                    ?: ToolExposure.DIRECT,
                effects = o["effects"]?.let(::effects),
                toolEffects = (o["toolEffects"] as? JsonObject).orEmpty().mapValues { effects(it.value) },
                tools = strings("tools").toSet(),
                disabled = (o["disabled"] as? JsonPrimitive)?.booleanOrNull == true ||
                    (o["enabled"] as? JsonPrimitive)?.booleanOrNull == false,
            )
            require(config.command.isNotBlank() != config.url.isNotBlank()) { "give either \"command\" or \"url\"" }
            config
        }.onFailure { problems += "$source: server '$name' skipped: ${it.message}" }.getOrNull()
    }
    return McpConfig(out, problems)
}

/**
 * [command] resolved the way a shell would, against the server's own `PATH` when its `env` sets one.
 * Field launched from the Dock has a short `PATH`, so a bare `npx` that works in a terminal may not be
 * found; an absolute path always is.
 */
internal fun resolveCommand(command: String, env: Map<String, String>): String {
    if (command.contains(File.separatorChar) || command.contains('/')) return command
    val path = env["PATH"] ?: System.getenv("PATH").orEmpty()
    val exts = if (File.separatorChar == '\\') listOf("", ".exe", ".cmd", ".bat") else listOf("")
    return path.split(File.pathSeparatorChar).asSequence().filter { it.isNotBlank() }
        .flatMap { dir -> exts.asSequence().map { File(dir, command + it) } }
        .firstOrNull { it.isFile && it.canExecute() }?.path ?: command
}
