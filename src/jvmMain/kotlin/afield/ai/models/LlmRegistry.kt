/**
 * The Field server's reader of the LLM registry: which registration each *use* of a model gets.
 *
 * A registration names one way of reaching a model — a coding-agent CLI Field shells out to
 * (`cli`: `claude`, `codex`, `pi`, `field`) or an API endpoint AI4 talks to (`provider`: `openai`,
 * `openrouter`, `anthropic`, `local`) — and a use is one job: `ai4.chat`, `ai4.box-names`,
 * `handoff`, `docs.revise`, ... The uses, their parents and the starting registrations are the
 * catalog `llms_catalog.json` (in `src/commonMain/resources`, read by `tools/llms.py` too); this
 * machine's registrations and choices are `~/.afield/llms.json`, which `tools/llms.py` and the
 * `/llms.html` page write. `tools/llms.py` is the reference implementation: it also imports the
 * settings that came before (the server asks it to, through [importLegacy], on first use), and
 * `tools/test_llms.py` and `LlmRegistryTest` hold both to the same answers.
 *
 * [resolve] follows `llms.resolve`: `FIELD_LLM_<USE>` then the file's choice for the use and each
 * parent below the root; the root's `FIELD_LLM_<ROOT>` (`FIELD_AGENT` for `agent`); a suggestion;
 * the root's choice; then the catalog default of the nearest level that has one. A name that is not
 * registered, or is the wrong kind, is skipped and reported.
 *
 * Until `llms.json` exists (a Field that never ran the import, or a test that writes the old files),
 * [exists] is false and AI4 reads its old settings files as it always did (`OpenAiCredentials.kt`).
 */

package afield.ai.models

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.util.concurrent.TimeUnit

/** One registration from `llms.json`; [key] lists where an API registration's key comes from, in order. */
data class LlmRegistration(
    val name: String,
    val cli: String = "",
    val provider: String = "",
    val model: String = "",
    val effort: String = "",
    val baseUrl: String = "",
    val key: List<Map<String, String>> = emptyList(),
    val contextTokens: Int? = null,
    val args: List<String> = emptyList()
) {
    val kind: String get() = if (cli.isNotBlank()) "cli" else "api"
}

/** The registration [use] gets, and [source], which says why (`llms.json: ai4.fast (inherited from ai4.fast)`). */
data class ResolvedLlm(val use: String, val registration: LlmRegistration, val source: String, val problems: List<String> = emptyList()) {
    val name: String get() = registration.name
}

object LlmRegistry {
    private val json = Json { ignoreUnknownKeys = true }
    private val migrations = listOf("agent", "ai4", "routines")

    /** Run once, when the file is missing or its import of the old settings is unfinished: the server sets it to `tools/llms.py migrate`. */
    @Volatile var importLegacy: (() -> Unit)? = null
    @Volatile private var importTried = false

    val catalog: JsonObject by lazy {
        val text = LlmRegistry::class.java.getResourceAsStream("/llms_catalog.json")?.bufferedReader()?.readText()
            ?: error("llms_catalog.json is missing from the classpath")
        json.parseToJsonElement(text).jsonObject
    }

    fun configDir(): File =
        System.getProperty("afield.ai.configDir")?.let(::File)
            ?: System.getenv("AFIELD_CONFIG_DIR")?.takeIf { it.isNotBlank() }?.let(::File)
            ?: File(System.getProperty("user.home"), ".afield")

    /** `llms.json`: in `afield.ai.configDir` when a test sets that, else `AFIELD_LLMS_FILE`, else [configDir]'s. */
    fun file(): File {
        System.getProperty("afield.ai.configDir")?.let { return File(it, "llms.json") }
        System.getenv("AFIELD_LLMS_FILE")?.takeIf { it.isNotBlank() }?.let { return File(it.replaceFirst(Regex("^~"), System.getProperty("user.home"))) }
        return File(configDir(), "llms.json")
    }

    /** Whether this machine has a registry: until it does, AI4 reads its old settings files. */
    fun exists(): Boolean {
        val f = file()
        if (!f.isFile || !complete(f)) runImportOnce()
        return f.isFile
    }

    /** Changes whenever the file does, so a cached client or bridge knows to rebuild. */
    fun revision(): Long = file().lastModified()

    /** (path, modification time) of the last file found complete, so [exists] parses it once per change. */
    @Volatile private var completeStamp: Pair<String, Long>? = null

    private fun complete(f: File): Boolean {
        val stamp = f.absolutePath to f.lastModified()
        if (completeStamp == stamp) return true
        val done = runCatching {
            json.parseToJsonElement(f.readText()).jsonObject["migrated"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
        }.getOrDefault(emptyList())
        return migrations.all { it in done }.also { if (it) completeStamp = stamp }
    }

    private fun runImportOnce() {
        if (importTried || System.getenv("AFIELD_LLMS_IMPORT") == "off") return
        synchronized(this) {
            if (importTried) return
            importTried = true
            runCatching { importLegacy?.invoke() }
        }
    }

    data class Data(val registrations: Map<String, LlmRegistration>, val uses: Map<String, String>)

    fun load(): Data {
        val f = file()
        val root = if (exists()) runCatching { json.parseToJsonElement(f.readText()).jsonObject }.getOrNull() else null
        if (root == null) {
            val seeds = catalog["seeds"]!!.jsonObject.mapValues { (name, v) -> registration(name, v.jsonObject) }
            return Data(seeds, emptyMap())
        }
        val regs = root["registrations"]?.jsonObject.orEmpty()
            .filter { (name, v) -> NAME.matches(name) && v is JsonObject }
            .mapValues { (name, v) -> registration(name, v.jsonObject) }
        val uses = root["uses"]?.jsonObject.orEmpty().mapNotNull { (k, v) -> (v as? JsonPrimitive)?.contentOrNull?.let { k to it } }.toMap()
        return Data(regs, uses)
    }

    private val NAME = Regex("[a-z0-9][a-z0-9._-]{0,47}")

    private fun registration(name: String, o: JsonObject): LlmRegistration {
        fun s(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull.orEmpty()
        return LlmRegistration(
            name = name, cli = s("cli"), provider = s("provider"), model = s("model"), effort = s("effort"),
            baseUrl = s("baseUrl").trimEnd('/'),
            key = (o["key"] as? JsonArray)?.mapNotNull { e -> (e as? JsonObject)?.mapValues { (it.value as? JsonPrimitive)?.contentOrNull.orEmpty() } }.orEmpty(),
            contextTokens = (o["contextTokens"] as? JsonPrimitive)?.intOrNull,
            args = (o["args"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty()
        )
    }

    private fun spec(use: String): JsonObject? = catalog["uses"]!!.jsonArray.map { it.jsonObject }.firstOrNull { s ->
        val name = s["use"]!!.jsonPrimitive.content
        name == use || (name.endsWith(".*") && use.startsWith(name.dropLast(1)) && NAME.matches(use.substring(name.length - 1)))
    }

    /** [use], then its parent, then its parent's parent. */
    fun chain(use: String): List<String> {
        val out = mutableListOf<String>()
        var current = use
        var s = spec(use) ?: throw IllegalArgumentException("'$use' is not a use Field knows (tools/llms.py uses lists them)")
        while (current !in out) {
            out += current
            current = (s["parent"] as? JsonPrimitive)?.contentOrNull ?: break
            s = spec(current) ?: break
        }
        return out
    }

    fun kindOf(use: String): String = spec(use)?.get("kind")?.jsonPrimitive?.content ?: "api"

    fun envName(use: String): String = "FIELD_LLM_" + use.uppercase().replace(Regex("[^A-Z0-9]+"), "_").trim('_')

    fun resolve(use: String, suggestion: String = "", data: Data = load(), env: Map<String, String> = System.getenv()): ResolvedLlm {
        val chain = chain(use)
        val kind = kindOf(use)
        val problems = mutableListOf<String>()
        val defaults = catalog["defaults"]!!.jsonObject
        fun accept(name: String?, where: String): ResolvedLlm? {
            val n = name?.trim().orEmpty()
            if (n.isEmpty()) return null
            val reg = data.registrations[n] ?: run { problems += "$where names '$n', which is not registered"; return null }
            if (reg.kind != kind) {
                problems += "$where names '$n', a${if (reg.kind == "api") "n API" else " CLI"} registration; $use needs a${if (kind == "api") "n API" else " CLI"} one"
                return null
            }
            return ResolvedLlm(use, reg, where, problems)
        }
        val root = chain.last()
        for (level in chain.dropLast(1)) {
            val inherited = if (level == use) "" else " (inherited from $level)"
            (accept(env[envName(level)], envName(level) + inherited) ?: accept(data.uses[level], "llms.json: $level$inherited"))?.let { return it }
        }
        val inherited = if (root == use) "" else " (inherited from $root)"
        val rootEnv = env[envName(root)]?.takeIf { it.isNotBlank() }
        val (value, where) = if (rootEnv == null && root == "agent") env["FIELD_AGENT"] to "FIELD_AGENT" else rootEnv to envName(root)
        accept(value?.lowercase(), where + inherited)?.let { return it }
        if (suggestion.isNotBlank()) {
            accept(suggestion, "suggested by $use")?.let { return it }
        }
        accept(data.uses[root], "llms.json: $root$inherited")?.let { return it }
        for (level in chain) {
            accept((defaults[level] as? JsonPrimitive)?.contentOrNull, "default" + if (level == use) "" else " (inherited from $level)")?.let { return it }
        }
        throw IllegalStateException("No ${kind.uppercase()} registration for $use: " + problems.ifEmpty { listOf("none chosen") }.joinToString("; "))
    }

    // --- CLI registrations -----------------------------------------------------------------

    /** The flags that give an interactive or one-shot CLI run [reg]'s model, effort and extra arguments (`llms.model_args`). */
    fun cliArgs(reg: LlmRegistration): List<String> {
        val efforts = catalog["clis"]?.jsonObject?.get(reg.cli)?.jsonObject?.get("efforts")?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
        val effort = when {
            reg.effort.isBlank() -> ""
            reg.effort in efforts -> reg.effort
            reg.effort == "max" && "xhigh" in efforts -> "xhigh"
            else -> ""
        }
        val model = reg.model
        return when (reg.cli) {
            "claude" -> listOfNotNull(model.ifBlank { null }?.let { listOf("--model", it) }, effort.ifBlank { null }?.let { listOf("--effort", it) }).flatten()
            "codex" -> listOfNotNull(model.ifBlank { null }?.let { listOf("--model", it) }, effort.ifBlank { null }?.let { listOf("-c", "model_reasoning_effort=$it") }).flatten()
            "pi" -> listOfNotNull(model.ifBlank { null }?.let { listOf("--model", it) }, effort.ifBlank { null }?.let { listOf("--thinking", it) }).flatten()
            "field" -> model.ifBlank { null }?.let { listOf("--model", it) }.orEmpty()
            else -> emptyList()
        } + reg.args
    }

    // --- API registrations -----------------------------------------------------------------

    private fun providerSpec(provider: String): JsonObject? = catalog["providers"]?.jsonObject?.get(provider)?.jsonObject

    fun baseUrl(reg: LlmRegistration): String =
        reg.baseUrl.ifBlank { providerSpec(reg.provider)?.get("baseUrl")?.jsonPrimitive?.content.orEmpty() }.trimEnd('/')

    fun keySources(reg: LlmRegistration): List<Map<String, String>> =
        reg.key.ifEmpty {
            providerSpec(reg.provider)?.get("key")?.jsonArray?.map { e -> e.jsonObject.mapValues { it.value.jsonPrimitive.content } }.orEmpty()
        }

    /** A key file's path; `~/.afield/...` is [configDir], as `tools/llms.py` reads it. */
    fun expand(path: String): File = when {
        path.startsWith("~/.afield/") -> File(configDir(), path.removePrefix("~/.afield/"))
        path.startsWith("~/") -> File(System.getProperty("user.home"), path.removePrefix("~/"))
        else -> File(path)
    }

    /**
     * (key, where it came from) for [reg], or null. An `ant` source is handled by the Anthropic client,
     * which mints and refreshes its token ([anthropicClientFor]); here it answers `ant:<profile>`.
     */
    fun readKey(reg: LlmRegistration, env: Map<String, String> = System.getenv()): Pair<String, String>? {
        for (source in keySources(reg)) {
            source["env"]?.let { name -> env[name]?.trim()?.takeIf { it.isNotBlank() }?.let { return it to name } }
            source["file"]?.let { path ->
                val f = expand(path)
                runCatching { f.takeIf { it.isFile }?.readText()?.trim()?.takeIf { it.isNotBlank() } }.getOrNull()?.let { return it to f.absolutePath }
            }
            source["ant"]?.let { profile -> return "" to "ant:$profile" }
            source["command"]?.let { command ->
                runCommand(command.split(Regex("\\s+")).filter { it.isNotBlank() })?.let { return it to command }
            }
        }
        return null
    }

    private fun runCommand(argv: List<String>): String? = runCatching {
        val process = ProcessBuilder(argv).redirectErrorStream(false).start()
        val out = process.inputStream.bufferedReader().readText().trim()
        if (!process.waitFor(30, TimeUnit.SECONDS)) { process.destroyForcibly(); return null }
        out.lines().lastOrNull()?.trim()?.takeIf { process.exitValue() == 0 && it.isNotBlank() }
    }.getOrNull()

    /** What AI4 builds a client from, for an API registration. */
    fun runtimeConfig(resolved: ResolvedLlm): AiProviderRuntimeConfig {
        val reg = resolved.registration
        val provider = reg.provider.ifBlank { "openai" }
        val key = readKey(reg)
        val (apiKey, source) = when {
            key != null -> key
            provider == "local" -> "local-no-key-required" to "Local endpoint (no API key)"
            else -> throw MissingOpenAiCredentialException(
                "AI4 has no key for '${reg.name}' (${resolved.use}): looked in " +
                    keySources(reg).joinToString(", ") { s -> s["env"]?.let { "$$it" } ?: s["file"] ?: s["command"] ?: "ant" } +
                    ". Save one on Field's LLMs page, or with tools/llms.py set-key ${reg.name}."
            )
        }
        return AiProviderRuntimeConfig(
            provider = provider, apiKey = apiKey, source = source,
            baseUrl = if (provider == "local") normalizeLocalAiBaseUrl(baseUrl(reg)) else baseUrl(reg),
            modelSettings = AiModelSettings(flagshipModel = reg.model, reasoningEffort = reg.effort),
            registration = reg.name, use = resolved.use, contextTokens = reg.contextTokens
        )
    }
}
