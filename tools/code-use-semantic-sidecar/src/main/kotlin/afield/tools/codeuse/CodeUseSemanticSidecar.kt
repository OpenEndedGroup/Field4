@file:OptIn(org.jetbrains.kotlin.analysis.api.KaExperimentalApi::class)
@file:Suppress("OPT_IN_USAGE")

package afield.tools.codeuse

import com.intellij.openapi.util.Disposer
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiRecursiveElementWalkingVisitor
import com.sun.net.httpserver.Filter
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.jetbrains.kotlin.analysis.api.components.resolveSymbol
import org.jetbrains.kotlin.analysis.api.standalone.StandaloneAnalysisAPISession
import org.jetbrains.kotlin.analysis.api.standalone.buildStandaloneAnalysisAPISession
import org.jetbrains.kotlin.analysis.api.symbols.KaCallableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaClassLikeSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaConstructorSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaNamedClassSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaPropertySymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaSymbol
import org.jetbrains.kotlin.analysis.api.symbols.KaVariableSymbol
import org.jetbrains.kotlin.analysis.api.symbols.markers.KaNamedSymbol
import org.jetbrains.kotlin.analysis.api.symbols.sourcePsiSafe
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtLibraryModule
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtSdkModule
import org.jetbrains.kotlin.analysis.project.structure.builder.buildKtSourceModule
import org.jetbrains.kotlin.platform.jvm.JvmPlatforms
import org.jetbrains.kotlin.psi.KtCallElement
import org.jetbrains.kotlin.psi.KtConstructorCalleeExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtImportDirective
import org.jetbrains.kotlin.psi.KtPackageDirective
import org.jetbrains.kotlin.psi.KtPsiFactory
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.nio.file.Paths
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock
import kotlin.io.path.absolutePathString
import kotlin.io.path.exists
import kotlin.system.exitProcess

@Serializable
data class CodeUseSemanticAnalyzeRequest(
    val code: String,
    val sourceName: String = "AgentSnippet.kt",
    val limit: Int = 5,
    val callersPerSymbol: Int = 5,
    val sourceRadiusLines: Int = 24,
    val databasePath: String = "",
    val workspaceRoot: String = "",
    val classpathHash: String = "",
    val sourceRoots: List<String> = emptyList(),
    val classpathRoots: List<String> = emptyList(),
    val imports: List<String> = emptyList(),
    val implicitReceivers: List<String> = emptyList(),
    val timeoutMs: Long = 0L
)

@Serializable
data class CodeUseSourceReferenceRow(
    val symbolName: String,
    val kind: String,
    val sourceFile: String,
    val line: Int,
    val score: Int,
    val confidence: String,
    val evidence: String = ""
)

@Serializable
data class CodeUseRelatedSourceRow(
    val symbolName: String,
    val kind: String,
    val sourceFile: String,
    val line: Int,
    val score: Int,
    val confidence: String,
    val evidence: String,
    val sourceStartLine: Int,
    val sourceEndLine: Int,
    val sourceExcerpt: String,
    val useCount: Long,
    val uniqueSnippetCount: Long,
    val firstSeenEpochMs: Long,
    val lastSeenEpochMs: Long,
    val peerCallers: List<String> = emptyList()
)

@Serializable
data class CodeUseSemanticUseRow(
    val symbolName: String,
    val callableId: String = "",
    val kind: String = "",
    val packageName: String = "",
    val sourceFile: String = "",
    val line: Int = 0,
    val useKind: String = "",
    val receiverType: String = "",
    val snippetLine: Int = 0,
    val snippetColumn: Int = 0,
    val confidence: String = "k2-resolved",
    val evidence: String = ""
)

@Serializable
data class CodeUseSemanticUnresolvedRow(
    val text: String,
    val line: Int = 0,
    val column: Int = 0,
    val reason: String = ""
)

@Serializable
data class CodeUseSemanticAnalyzeResult(
    val success: Boolean,
    val backend: String,
    val message: String,
    val sourceName: String = "",
    val sidecarUrl: String = "",
    val resolvedUses: List<CodeUseSemanticUseRow> = emptyList(),
    val unresolvedUses: List<CodeUseSemanticUnresolvedRow> = emptyList(),
    val references: List<CodeUseSourceReferenceRow> = emptyList(),
    val relatedSources: List<CodeUseRelatedSourceRow> = emptyList()
)

@Serializable
data class HealthResult(
    val ok: Boolean,
    val backend: String,
    val workspaceRoot: String,
    /** The AA completion sessions' state. `ok` only says the HTTP server is up: on 09-28..09-30 it
     *  stayed true while every session build failed, so anything that needs completion must read this. */
    val completion: CompletionHealth? = null,
)

@Serializable
data class CompletionHealth(
    /** `idle` (nothing requested yet), `building`, `ready` (a session exists), `failed` (no session
     *  could be built), or `failing` (a session exists but the latest completion threw). */
    val state: String,
    val readySessions: Int,
    val building: Int,
    /** The most recent build failure, `Type: message`, kept until a build succeeds. */
    val lastError: String? = null,
)

/** Stage C: /complete request. The live Field runtime (KI2) supplies the box's REPL context. */
@Serializable
data class CompletionRequest(
    val snippet: String,
    val cursor: Int,
    /** The box's inherited preamble (`gatherPreambleUpwards`): `prop<>`/`@exported` decls + imports. */
    val preamble: String = "",
    /** Synthetic, JVM-analysis-safe declarations that must remain at file scope. */
    val declarations: String = "",
    /** The box's own `import` lines (added to the default REPL imports). */
    val imports: List<String> = emptyList(),
    /** The REPL imports the caller's boxes get for free — Field's `afield.document.graph.introImports`. Supersedes the
     *  analyzer's own fallback list, which exists only for callers that send none. */
    val replImports: List<String> = emptyList(),
    /** Implicit receiver types in scope (e.g. `afield.document.graph.Box`), modelled as `with(...)` scopes. */
    val implicitReceivers: List<String> = emptyList(),
    /** Field's binary classpath (jars + build/classes) — `System.getProperty("java.class.path")`. */
    val classpathRoots: List<String> = emptyList(),
    /** True for a `mainLanguage="kotlinjs"` box: filter JVM-only stdlib members that have no JS
     *  equivalent (`stream`/`spliterator`/`toArray`/…). Default false → regular Kotlin is unaffected. */
    val jsTarget: Boolean = false,
    val limit: Int = 200,
)

@Serializable
data class CompletionCandidate(
    val text: String,
    val displayText: String,
    val tail: String,
    val icon: String,
    /** Simple + qualified receiver type for dot members — drives server-side KDoc/AI-doc enrichment. */
    val receiverType: String = "",
    val receiverQualifiedName: String = "",
    /** This candidate's type fits the type expected at the caret ([AaCandidate.fitsExpected]). The
     *  server turns it into a ranking boost and, at an untyped caret, a filter. */
    val expectedTypeMatch: Boolean = false,
    /** Where the candidate is declared ([AaCandidate.declaredIn]) — the server categorises on this, so a
     *  `ComputeMesh.` panel files `also` under Kotlin instead of under the receiver's own section. */
    val declaredIn: String = "",
    /** `own` | `supertype` | `universal` | `` ([AaCandidate.proximity]); the client ranks on it. */
    val proximity: String = "",
)

@Serializable
data class CompletionResponse(
    val success: Boolean,
    val backend: String = "k2-aa",
    val message: String = "",
    val candidates: List<CompletionCandidate> = emptyList(),
)

/** Offsets refer to the unmodified editor text, end exclusive. */
@Serializable
data class EditorError(val start: Int, val end: Int, val message: String)

@Serializable
data class EditorDiagnostics(val errors: List<EditorError> = emptyList(), val retry: Boolean = false)

@Serializable
data class LoweringError(
    val region: String,
    val factory: String,
    val message: String,
    val line: Int,
    val excerpt: String,
)

/** `/lower`: the synthetic file completion would analyse for this request, and every error in it. */
@Serializable
data class LoweringResponse(
    val success: Boolean,
    val message: String = "",
    /** The lowered file. Only returned when the request asks for it (it is large). */
    val text: String = "",
    /** False when the preamble was non-blank but wouldn't parse, so only local stubs represent it. */
    val preambleInjected: Boolean = false,
    val preambleBlank: Boolean = true,
    val stubCount: Int = 0,
    val errors: List<LoweringError> = emptyList(),
)

private val json = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
    prettyPrint = false
}

fun main(args: Array<String>) {
    val config = SidecarConfig.fromArgs(args)
    val analyzer = K2SidecarAnalyzer(config)
    val server = HttpServer.create(InetSocketAddress(config.host, config.port), 0)
    server.executor = Executors.newFixedThreadPool(config.threads) { task ->
        Thread(task, "code-use-semantic-sidecar").apply { isDaemon = true }
    }
    val completionAnalyzer = K2CompletionAnalyzer(config)
    val idle = IdleShutdown(config.idleMinutes)
    // Every route goes through the idle filter, which notes the request and the Field that sent it.
    fun route(path: String, handler: (HttpExchange) -> Unit) {
        server.createContext(path) { handler(it) }.filters.add(idle.filter)
    }
    route("/health") { exchange ->
        exchange.respondJson(
            HealthResult(true, "k2-standalone", config.workspaceRoot.absolutePathString(), completionAnalyzer.health())
        )
    }
    route("/complete") { exchange ->
        if (exchange.requestMethod.uppercase() != "POST") {
            exchange.respondText(405, "POST required")
            return@route
        }
        runCatching {
            val body = exchange.requestBody.use { it.readBytes().toString(StandardCharsets.UTF_8) }
            completionAnalyzer.complete(json.decodeFromString<CompletionRequest>(body))
        }.fold(
            onSuccess = { exchange.respondJson(it) },
            onFailure = {
                exchange.respondJson(
                    CompletionResponse(false, "k2-aa", "completion failed: ${it.message ?: it.javaClass.name}"),
                    status = 200,
                )
            }
        )
    }
    route("/editor-errors") { exchange ->
        if (exchange.requestMethod != "POST") return@route exchange.respondText(405, "POST required")
        val req = json.decodeFromString<CompletionRequest>(exchange.requestBody.bufferedReader().use { it.readText() })
        exchange.respondJson(completionAnalyzer.editorErrors(req))
    }
    // The lowering invariant: type-check the synthetic file completion analyses, rather than trusting it.
    // Same request shape as /complete on purpose — a lowering that is only checked under a *different*
    // request than the one users hit is not checked at all.
    route("/lower") { exchange ->
        if (exchange.requestMethod.uppercase() != "POST") {
            exchange.respondText(405, "POST required")
            return@route
        }
        runCatching {
            val body = exchange.requestBody.use { it.readBytes().toString(StandardCharsets.UTF_8) }
            completionAnalyzer.lower(json.decodeFromString<CompletionRequest>(body))
        }.fold(
            onSuccess = { exchange.respondJson(it) },
            onFailure = {
                exchange.respondJson(
                    LoweringResponse(false, "lowering failed: ${it.message ?: it.javaClass.name}"),
                    status = 200,
                )
            }
        )
    }
    route("/analyze") { exchange ->
        if (exchange.requestMethod.uppercase() != "POST") {
            exchange.respondText(405, "POST required")
            return@route
        }
        runCatching {
            val body = exchange.requestBody.use { it.readBytes().toString(StandardCharsets.UTF_8) }
            val request = json.decodeFromString<CodeUseSemanticAnalyzeRequest>(body)
            analyzer.analyze(request)
        }.fold(
            onSuccess = { exchange.respondJson(it) },
            onFailure = {
                exchange.respondJson(
                    CodeUseSemanticAnalyzeResult(
                        success = false,
                        backend = "k2-standalone",
                        message = "sidecar analysis failed: ${it.message ?: it.javaClass.name}"
                    ),
                    status = 200
                )
            }
        )
    }
    server.start()
    println("code-use semantic sidecar listening on http://${config.host}:${config.port}")
    idle.start { reason ->
        println("code-use semantic sidecar shutting down: $reason")
        server.stop(0)
        exitProcess(0)
    }
}

/** The header a Field sets on each request to name its process (`SIDECAR_CLIENT_PID_HEADER` in Field). */
private const val CLIENT_PID_HEADER = "X-Field-Pid"

/**
 * Shuts the sidecar down once it is serving nobody.
 *
 * One sidecar serves every Field launched from a checkout, and `field.sh` starts it under nohup so the
 * next launch can reuse it. Nothing ever stopped it, so each checkout Field had run from kept one
 * alive, 1 to 9 GB with its Gradle daemon, for days after its last Field exited.
 *
 * Field names its process in [CLIENT_PID_HEADER] on every request. The sidecar exits when no process
 * it has heard from is still alive and no request has arrived for [idleMinutes], so a Field that is
 * merely quiet keeps it. A client that names no process (an older Field, a probe) is covered by the
 * time alone. [idleMinutes] of 0 or less never shuts down.
 */
private class IdleShutdown(private val idleMinutes: Long) {
    private val clients: MutableSet<Long> = ConcurrentHashMap.newKeySet()

    @Volatile
    private var lastRequestNanos = System.nanoTime()

    val filter = object : Filter() {
        override fun description() = "notes which Field asked, for the idle shutdown"

        override fun doFilter(exchange: HttpExchange, chain: Chain) {
            lastRequestNanos = System.nanoTime()
            exchange.requestHeaders.getFirst(CLIENT_PID_HEADER)?.trim()?.toLongOrNull()?.let { pid ->
                if (clients.add(pid)) println("code-use semantic sidecar serving Field pid $pid")
            }
            chain.doFilter(exchange)
        }
    }

    fun start(shutDown: (String) -> Unit) {
        if (idleMinutes <= 0) return
        thread(isDaemon = true, name = "code-use-sidecar-idle") {
            while (true) {
                Thread.sleep(30_000)
                clients.removeIf { pid -> ProcessHandle.of(pid).map { !it.isAlive }.orElse(true) }
                val idleFor = (System.nanoTime() - lastRequestNanos) / 60_000_000_000L
                if (clients.isEmpty() && idleFor >= idleMinutes) {
                    shutDown("no Field client is alive and no request for $idleFor min (--idle-minutes $idleMinutes)")
                    return@thread
                }
            }
        }
    }
}

private data class SidecarConfig(
    val host: String,
    val port: Int,
    val workspaceRoot: Path,
    val scratchRoot: Path,
    val threads: Int,
    val idleMinutes: Long,
) {
    companion object {
        fun fromArgs(args: Array<String>): SidecarConfig {
            var host = "127.0.0.1"
            var port = 17841
            var workspace = Paths.get(System.getProperty("user.dir")).toAbsolutePath().normalize()
            var scratch = workspace.resolve("build/code-use-semantic-sidecar").toAbsolutePath().normalize()
            var threads = 2
            var idleMinutes = 30L
            var idx = 0
            while (idx < args.size) {
                when (args[idx]) {
                    "--host" -> host = args.valueAfter(idx++)
                    "--port" -> port = args.valueAfter(idx++).toInt()
                    "--workspace" -> workspace = Paths.get(args.valueAfter(idx++)).toAbsolutePath().normalize()
                    "--scratch" -> scratch = Paths.get(args.valueAfter(idx++)).toAbsolutePath().normalize()
                    "--threads" -> threads = args.valueAfter(idx++).toInt().coerceIn(1, 8)
                    "--idle-minutes" -> idleMinutes = args.valueAfter(idx++).toLong()
                    "--help", "-h" -> {
                        println("Usage: --port 17841 --workspace /path/to/Field4 [--host 127.0.0.1] [--scratch path] [--idle-minutes 30]")
                        exitProcess(0)
                    }
                    else -> error("Unknown argument '${args[idx]}'")
                }
                idx++
            }
            return SidecarConfig(host, port, workspace, scratch, threads, idleMinutes)
        }

        private fun Array<String>.valueAfter(index: Int): String {
            if (index + 1 >= size) error("Missing value after ${this[index]}")
            return this[index + 1]
        }
    }
}

private class K2SidecarAnalyzer(private val config: SidecarConfig) {
    // A built standalone session indexes the whole workspace source tree (~300k lines) at build time,
    // which costs a couple of seconds. That work is identical for every request, so we build a session
    // once per (sourceRoots, classpathRoots) and keep it for the lifetime of the sidecar process. Each
    // request then analyzes its snippet as an in-memory dangling file against the pre-built module — the
    // workspace's FIR session is fetched from cache and reused, so per-request cost drops to milliseconds.
    private data class SessionKey(val sourceRoots: List<String>, val classpathRoots: List<String>)

    private class CachedSession(
        // Held only to keep the session (and its project/environment) alive for the process lifetime.
        val session: StandaloneAnalysisAPISession,
        // Any KtFile from the workspace module; used to contextualize dangling snippet files to it.
        val contextFile: KtFile,
    ) {
        // The low-level FIR caches are not designed for concurrent analysis of the same project, so
        // analysis over a shared session is serialized. Snippet turnaround is milliseconds, so this
        // does not meaningfully limit throughput at the sidecar's small thread count.
        val lock = ReentrantLock()
    }

    private val sessions = ConcurrentHashMap<SessionKey, CachedSession>()

    fun analyze(rawRequest: CodeUseSemanticAnalyzeRequest): CodeUseSemanticAnalyzeResult {
        val request = normalizeRequest(rawRequest)
        if (request.code.isBlank()) {
            return CodeUseSemanticAnalyzeResult(false, "k2-standalone", "No code was provided.", request.sourceName)
        }
        if (!request.hasSignalBearingCode()) {
            return CodeUseSemanticAnalyzeResult(
                success = true,
                backend = "k2-standalone",
                message = "No signal-bearing code was provided; import/package/preamble lines were treated as context.",
                sourceName = request.sourceName
            )
        }
        val sourceRoots = sourceRoots(request)
        val classpathRoots = classpathRoots(request)
        val cached = cachedSession(sourceRoots, classpathRoots)
            ?: return CodeUseSemanticAnalyzeResult(
                false,
                "k2-standalone",
                "No Kotlin source files were found under the configured source roots; cannot build an analysis session.",
                request.sourceName
            )
        return cached.lock.withLock {
            // Non-physical (eventSystemEnabled = false) dangling file: the platform lazily builds a
            // KaDanglingFileModule whose contextModule is the cached workspace module, and drops this
            // throwaway session on the next PSI change, so snippets never pollute the cached module.
            val snippetFile = KtPsiFactory
                .contextual(cached.contextFile, markGenerated = false, eventSystemEnabled = false)
                .createFile(safeSnippetName(request.sourceName), syntheticSource(request))
            analyzeKtFile(request, snippetFile, config.workspaceRoot)
        }
    }

    private fun cachedSession(sourceRoots: List<Path>, classpathRoots: List<Path>): CachedSession? {
        val key = SessionKey(
            sourceRoots = sourceRoots.map { it.toString() }.sorted(),
            classpathRoots = classpathRoots.map { it.toString() }.sorted()
        )
        sessions[key]?.let { return it }
        // Build under a lock so a burst of first requests doesn't build several redundant sessions.
        return synchronized(sessions) {
            sessions[key] ?: buildCachedSession(sourceRoots, classpathRoots)?.also { sessions[key] = it }
        }
    }

    private fun buildCachedSession(sourceRoots: List<Path>, classpathRoots: List<Path>): CachedSession? {
        // Never disposed: the session lives for the sidecar process. Disposer.newDisposable() is not
        // registered under any parent, so nothing disposes it out from under us.
        val disposable = Disposer.newDisposable("code-use-semantic-sidecar-session")
        val session = buildStandaloneAnalysisAPISession(disposable, unitTestMode = false) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                val sdk = buildKtSdkModule {
                    platform = JvmPlatforms.defaultJvmPlatform
                    libraryName = "jdk"
                    addBinaryRootsFromJdkHome(Paths.get(System.getProperty("java.home")), isJre = false)
                }
                val libraries = buildKtLibraryModule {
                    platform = JvmPlatforms.defaultJvmPlatform
                    libraryName = "field-classpath"
                    addRegularDependency(sdk)
                    addBinaryRoots(classpathRoots)
                }
                addModule(buildKtSourceModule {
                    platform = JvmPlatforms.defaultJvmPlatform
                    moduleName = "field-code-use"
                    addRegularDependency(sdk)
                    addRegularDependency(libraries)
                    addSourceRoots(sourceRoots)
                })
            }
        }
        val contextFile = session.modulesWithFiles.values
            .asSequence()
            .flatten()
            .filterIsInstance<KtFile>()
            .firstOrNull()
        if (contextFile == null) {
            Disposer.dispose(disposable)
            return null
        }
        return CachedSession(session, contextFile)
    }

    private fun safeSnippetName(sourceName: String): String =
        sourceName.replace(Regex("""[^A-Za-z0-9_.-]"""), "_").ifBlank { "AgentSnippet.kt" }

    private fun normalizeRequest(request: CodeUseSemanticAnalyzeRequest): CodeUseSemanticAnalyzeRequest =
        request.copy(
            code = request.code.take(80_000),
            sourceName = request.sourceName.ifBlank { "AgentSnippet.kt" },
            limit = request.limit.coerceIn(1, 50),
            callersPerSymbol = request.callersPerSymbol.coerceIn(0, 50),
            sourceRadiusLines = request.sourceRadiusLines.coerceIn(4, 120)
        )

    private fun syntheticSource(request: CodeUseSemanticAnalyzeRequest): String {
        val trimmed = request.code.trimStart()
        if (trimmed.startsWith("package ")) return request.code
        val imports = syntheticImports(request).joinToString("\n") { if (it.startsWith("import ")) it else "import $it" }
        return buildString {
            appendLine(imports)
            appendLine()
            appendLine("fun __fieldCodeUseSnippet() {")
            request.code.lineSequence().forEach { line ->
                append("    ")
                appendLine(line)
            }
            appendLine("}")
        }
    }

    private fun syntheticImports(request: CodeUseSemanticAnalyzeRequest): List<String> =
        (defaultImports + request.imports)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()

    private fun syntheticLineOffset(request: CodeUseSemanticAnalyzeRequest): Int =
        if (request.code.trimStart().startsWith("package ")) 0 else syntheticImports(request).size + 2

    private fun sourceRoots(request: CodeUseSemanticAnalyzeRequest): List<Path> {
        val roots = request.sourceRoots.ifEmpty {
            listOf("src/jvmMain/kotlin", "src/commonMain/kotlin", "src/personal/kotlin")
                .map { config.workspaceRoot.resolve(it).absolutePathString() }
        }
        return roots.mapNotNull(::pathIfExists).distinct()
    }

    private fun classpathRoots(request: CodeUseSemanticAnalyzeRequest): List<Path> {
        val explicit = request.classpathRoots.mapNotNull(::pathIfExists)
        return explicit.distinct()
    }

    private fun pathIfExists(raw: String): Path? =
        runCatching {
            val path = Paths.get(raw)
            val resolved = if (path.isAbsolute) path else config.workspaceRoot.resolve(path)
            resolved.toAbsolutePath().normalize().takeIf { it.exists() }
        }.getOrNull()

    private fun analyzeKtFile(
        request: CodeUseSemanticAnalyzeRequest,
        ktFile: KtFile,
        workspaceRoot: Path
    ): CodeUseSemanticAnalyzeResult {
        val resolved = linkedMapOf<String, CodeUseSemanticUseRow>()
        val unresolved = mutableListOf<CodeUseSemanticUnresolvedRow>()
        val lineOffset = syntheticLineOffset(request)
        withAnalysis(ktFile) {
            ktFile.accept(object : PsiRecursiveElementWalkingVisitor() {
                override fun visitElement(element: PsiElement) {
                    if (element.isImportOrPackageContext()) {
                        super.visitElement(element)
                        return
                    }
                    when (element) {
                        is KtCallElement -> {
                            val symbol = runCatching { element.resolveSymbol() }.getOrNull()
                            if (symbol != null) {
                                resolved.putUse(element, symbol, "call", workspaceRoot, lineOffset)
                                    ?.let { reason -> unresolved += element.unresolved(reason, lineOffset) }
                            } else {
                                unresolved += element.unresolved("call-unresolved", lineOffset)
                            }
                        }
                        is KtConstructorCalleeExpression -> {
                            val symbol = runCatching { element.resolveSymbol() }.getOrNull()
                            if (symbol != null) {
                                resolved.putUse(element, symbol, "constructor", workspaceRoot, lineOffset)
                                    ?.let { reason -> unresolved += element.unresolved(reason, lineOffset) }
                            }
                        }
                    }
                    super.visitElement(element)
                }
            })
        }
        val rows = resolved.values
            .filter { it.sourceFile.isNotBlank() }
            .sortedWith(compareBy<CodeUseSemanticUseRow> { it.sourceFile }.thenBy { it.line }.thenBy { it.snippetLine })
            .take(request.limit)
        val refs = rows.mapIndexed { index, row ->
            CodeUseSourceReferenceRow(
                symbolName = row.symbolName,
                kind = row.kind,
                sourceFile = row.sourceFile,
                line = row.line,
                score = 100 - index,
                confidence = row.confidence,
                evidence = row.evidence
            )
        }
        return CodeUseSemanticAnalyzeResult(
            success = true,
            backend = "k2-standalone",
            message = "K2 sidecar resolved ${resolved.size} use(s), ${unresolved.size} unresolved.",
            sourceName = request.sourceName,
            resolvedUses = rows,
            unresolvedUses = unresolved.take(50),
            references = refs
        )
    }

    private fun MutableMap<String, CodeUseSemanticUseRow>.putUse(
        element: PsiElement,
        symbol: KaSymbol,
        useKind: String,
        workspaceRoot: Path,
        lineOffset: Int
    ): String? {
        val row = symbol.toUseRow(element, useKind, workspaceRoot, lineOffset)
            ?: return "resolved-symbol-without-field-source:${symbol.symbolKind()}:${symbol.symbolName().ifBlank { symbol::class.qualifiedName.orEmpty() }}"
        this["${row.symbolName}|${row.sourceFile}|${row.line}|${row.snippetLine}|${row.snippetColumn}|$useKind"] = row
        return null
    }

    private fun KaSymbol.toUseRow(
        element: PsiElement,
        useKind: String,
        workspaceRoot: Path,
        lineOffset: Int
    ): CodeUseSemanticUseRow? {
        val psi = runCatching { sourcePsiSafe<PsiElement>() }.getOrNull()
            ?: return null
        val sourcePath = psi.containingFile?.virtualFile?.toPathOrNull()
            ?.toAbsolutePath()
            ?.normalize()
            ?: return null
        if (!sourcePath.startsWith(workspaceRoot)) return null
        val sourceLine = psi.lineAndColumn().first
        val fqName = symbolName()
        if (fqName.isBlank()) return null
        val (snippetLine, snippetColumn) = element.lineAndColumn(lineOffset)
        return CodeUseSemanticUseRow(
            symbolName = fqName,
            callableId = callableIdString(),
            kind = symbolKind(),
            packageName = fqName.substringBeforeLast('.', ""),
            sourceFile = workspaceRoot.relativize(sourcePath).toString().replace("\\", "/"),
            line = sourceLine,
            useKind = useKind,
            receiverType = "",
            snippetLine = snippetLine,
            snippetColumn = snippetColumn,
            confidence = "k2-resolved",
            evidence = element.text.take(120)
        )
    }

    private fun KaSymbol.symbolName(): String =
        callableIdString().takeIf { it.isNotBlank() }
            ?: when (this) {
                is KaConstructorSymbol -> containingClassId?.asSingleFqName()?.asString().orEmpty()
                is KaNamedClassSymbol -> classId?.asSingleFqName()?.asString().orEmpty()
                is KaNamedSymbol -> name.asString()
                else -> ""
            }

    private fun KaSymbol.callableIdString(): String =
        when (this) {
            is KaCallableSymbol -> runCatching { callableId?.asSingleFqName()?.asString().orEmpty() }.getOrDefault(callableId.toString())
            else -> ""
        }

    private fun KaSymbol.symbolKind(): String =
        when (this) {
            is KaConstructorSymbol -> "constructor"
            is KaNamedClassSymbol -> "class"
            is KaPropertySymbol -> if (isVal) "val" else "var"
            is KaCallableSymbol -> "fun"
            else -> this::class.simpleName ?: "symbol"
        }

    private fun PsiElement.unresolved(reason: String, lineOffset: Int): CodeUseSemanticUnresolvedRow {
        val (line, column) = lineAndColumn(lineOffset)
        return CodeUseSemanticUnresolvedRow(text = text.take(120), line = line, column = column, reason = reason)
    }

    private fun CodeUseSemanticAnalyzeRequest.hasSignalBearingCode(): Boolean =
        code.lineSequence().any { rawLine ->
            val trimmed = rawLine.substringBefore("//").trim()
            trimmed.isNotBlank() &&
                !trimmed.startsWith("package ") &&
                !trimmed.startsWith("import ") &&
                !trimmed.startsWith("@file:")
        }

    private fun PsiElement.isImportOrPackageContext(): Boolean {
        var current: PsiElement? = this
        while (current != null) {
            if (current is KtImportDirective || current is KtPackageDirective) return true
            current = current.parent
        }
        return false
    }

    private fun PsiElement.lineAndColumn(lineOffset: Int = 0): Pair<Int, Int> {
        val file = containingFile ?: return 0 to 0
        // Snippets are analyzed as non-physical dangling files, which have no PSI document, so fall back
        // to counting newlines in the raw file text — otherwise every snippet position collapses to 0:0.
        val document = PsiDocumentManager.getInstance(project).getDocument(file) ?: file.viewProvider.document
        val (line0, column0) = if (document != null) {
            val offset = textOffset.coerceIn(0, document.textLength)
            val line = document.getLineNumber(offset)
            line to (offset - document.getLineStartOffset(line))
        } else {
            val text = file.text
            val offset = textOffset.coerceIn(0, text.length)
            val line = text.take(offset).count { it == '\n' }
            val lineStart = text.lastIndexOf('\n', offset - 1) + 1
            line to (offset - lineStart)
        }
        return (line0 + 1 - lineOffset).coerceAtLeast(1) to column0 + 1
    }

    private val defaultImports = CompletionImports.default
}

/**
 * Stage C: K2 Analysis-API completion over HTTP. Mirrors the proven spike — a standalone AA session
 * built from Field's BINARY classpath (so receiver/member/extension scopes resolve) + the ASM symbol
 * index for binary prefix enumeration + [AaCompleter]. One session is cached per classpath root set for
 * the process lifetime; analysis over it is serialized (the FIR caches aren't concurrency-safe).
 */
private class K2CompletionAnalyzer(private val config: SidecarConfig) {
    private data class Key(val roots: List<String>)
    private class Cached(
        @Suppress("unused") val session: StandaloneAnalysisAPISession, // held to keep the project alive
        val completer: AaCompleter,
    ) {
        val lock = ReentrantLock()
    }

    private val sessions = ConcurrentHashMap<Key, Cached>()
    private val building = ConcurrentHashMap.newKeySet<Key>()
    private val buildPool = Executors.newSingleThreadExecutor { task ->
        Thread(task, "k2-completion-build").apply { isDaemon = true }
    }

    /**
     * The last failed build per classpath. Without it a failure was only a stderr line: the key left
     * [building], the next request started the same doomed build, and `/complete` kept answering
     * "session building (warming up; using K1 meanwhile)" — which is what the Kotlin 2.5 uplift's
     * missing dependencies looked like, to Field, for two days.
     */
    private class BuildFailure(val message: String, val atMs: Long)
    private val failures = ConcurrentHashMap<Key, BuildFailure>()

    /** A failed classpath is rebuilt at most this often, rather than on every keystroke. */
    private val retryAfterFailureMs = 30_000L

    /**
     * The most recent completion that threw, cleared by the next one that does not. A session can build
     * and still fail every request: under 2.5 without kotlin-reflect each completion threw
     * `KotlinReflectionNotSupportedError`, which is invisible to a build-only health check.
     */
    private class CompletionError(val message: String, val atMs: Long)
    @Volatile private var lastCompletionError: CompletionError? = null

    fun health(): CompletionHealth {
        val completionError = lastCompletionError
        val lastError = completionError?.message ?: failures.values.maxByOrNull { it.atMs }?.message
        val state = when {
            completionError != null -> "failing"
            sessions.isNotEmpty() -> "ready"
            building.isNotEmpty() -> "building"
            failures.isNotEmpty() -> "failed"
            else -> "idle"
        }
        return CompletionHealth(state, sessions.size, building.size, lastError)
    }

    private fun failureFor(roots: List<Path>): BuildFailure? = failures[keyOf(roots)]

    private fun keyOf(roots: List<Path>) = Key(roots.map { it.toString() }.sorted())

    /**
     * The scope a request is analysed under when it carries no [CompletionRequest.replImports], and what
     * the ASM index is seeded with at session build. NOT the source of truth for Field's REPL imports —
     * that is `afield.document.graph.intro`, which the live client sends per request. See [CompletionImports].
     */
    private val defaultImports = CompletionImports.default

    fun complete(req: CompletionRequest): CompletionResponse {
        if (req.snippet.isBlank()) return CompletionResponse(true, "k2-aa", "empty snippet")
        val roots = req.classpathRoots.mapNotNull(::pathIfExists).distinct()
        if (roots.isEmpty()) return CompletionResponse(false, "k2-aa", "no classpathRoots resolved on disk")
        // Non-blocking: building the AA session for a classpath takes ~1 min. Rather than stall the
        // completion request (and every keystroke) while it builds, kick the build off in the background
        // and return an empty result now — the client (AaCompletionClient) treats empty as "fall back to
        // K1", so the user gets K1 completions during the ~1-min warmup, then AA takes over transparently.
        val cached = cachedSession(roots)
            ?: return failureFor(roots)?.let {
                // Not "warming up": this classpath's session could not be built, and saying so is the only
                // way the client can tell a slow start from a broken backend.
                CompletionResponse(false, "k2-aa", "AA session build failed: ${it.message}")
            } ?: CompletionResponse(true, "k2-aa", "session building (warming up; using K1 meanwhile)")
        // A cold diagnostic pass can take seconds. Bound the wait before falling back to K1.
        if (!cached.lock.tryLock(120, java.util.concurrent.TimeUnit.MILLISECONDS))
            return CompletionResponse(true, "k2-aa", "session busy")
        val result = try {
            cached.completer.complete(
                snippet = req.snippet,
                cursor = req.cursor.coerceIn(0, req.snippet.length),
                preamble = req.preamble,
                declarations = req.declarations,
                implicitReceivers = req.implicitReceivers,
                extraImports = req.imports,
                replImports = req.replImports,
                jsTarget = req.jsTarget,
            )
        } finally {
            cached.lock.unlock()
        }
        // What survives the cap, in order of how badly the caller needs it. The candidate list is sorted
        // BY NAME, so a plain `take(limit)` cuts the alphabet: at the old client limit of 200, `s.` on a
        // String shipped everything up to `orEmpty(` and the live panel had no `substring`, `split`,
        // `trim`, `toInt` or `uppercase`. 31 of the caret sweep's misses came back with exactly the note
        // "200 candidates" — the right answer computed, then thrown away by the transport. So:
        //   1. what the user has already TYPED — a candidate matching the prefix IS the request;
        //   2. what FITS the expected type (`d.scheme = ‸` → the enum's entries, late in the alphabet and
        //      behind every `Box` member);
        //   3. name order, as before.
        // Stable sorts, so nothing else reorders.
        //
        // "Ranking is the client's job" is true WITH A PREFIX and false without one. Measured, by running
        // the shipped `fieldSuggest.js` verbatim over recorded payloads (`FieldSuggestRankTest`): at an
        // empty prefix every row scores alike, the client's sort is stable, and `MAX_VISIBLE_ITEMS = 80`
        // then keeps the first 80 — so THIS ORDER IS THE ORDER A HUMAN SEES at a bare dot. Leaving it
        // alphabetical meant `f.` on an FLine showed `Close … byVariableRibboning` and `moveTo` — server
        // index 159 of 249 — was not on screen at all, no matter how many candidates the transport shipped.
        // Raising the cap was necessary and not sufficient: it moved the cut from 200-by-alphabet to
        // 80-by-alphabet.
        //
        // So at an empty prefix, order by PROXIMITY TO THE RECEIVER, which is the one thing the client
        // cannot recover (the wire carries the caret's receiver on every row, not the declaring container):
        // the receiver's own members, then extensions declared on its own type, then the generic
        // `Any`/type-variable extensions — `also`/`apply`/`let`/`takeIf`, which apply to everything and are
        // therefore evidence of nothing — then classifiers and top-level names.
        // These are stable sorts, so the LAST one applied is the primary key: what fits the expected type
        // stays ahead of everything (`m.alphaMode = ‸` must lead with the enum's entries, which is what
        // `expectedTypesAt` exists for), and proximity is the tie-break beneath it — not the reverse, which
        // would have put an enum entry (a MEMBER) ahead of the parameter names at `Vector3f(‸`.
        val prefix = prefixAt(req.snippet, req.cursor.coerceIn(0, req.snippet.length))
        val ordered = if (prefix.isEmpty())
            result.candidates.sortedBy(::receiverProximity).sortedByDescending { it.fitsExpected }
        else result.candidates.sortedByDescending { it.fitsExpected }
            .sortedByDescending { c -> c.name.startsWith(prefix, ignoreCase = true) }
            .sortedByDescending { c -> c.name.startsWith(prefix) }
        result.error?.let {
            lastCompletionError = CompletionError(it, System.currentTimeMillis())
            System.err.println("[k2-completion] completion failed: $it")
            return CompletionResponse(false, "k2-aa", "AA completion failed: $it")
        }
        lastCompletionError = null
        val candidates = ordered.take(req.limit.coerceIn(1, 2000)).map { it.toVariant() }
        return CompletionResponse(true, "k2-aa", result.note, candidates)
    }

    /**
     * How close a candidate is to the receiver the caret is on — the empty-prefix ordering key, lower first.
     *
     * A GENERIC extension receiver (`Any`, `Any?`, or a bare type variable like `T`/`R`, which is how
     * `also`/`let`/`apply`/`takeIf`/`runCatching` arrive) applies to every receiver in the language, so its
     * presence says nothing about what the user is holding; a member of the receiver's own type says
     * everything. Between them sit extensions written FOR that type (`FLine.byThickening`,
     * `String.trimIndent`) — the API someone chose to write for this receiver.
     */
    private fun receiverProximity(c: AaCandidate): Int {
        // Read from the symbol ([AaCandidate.proximity]: the declaration's own receiver parameter or
        // containing class) rather than guessed from the rendered container text. The text heuristic below
        // was this function's whole implementation and it could only ever approximate: `container` holds the
        // type at the CARET, so an inherited member looked like an own member, and a generic receiver was
        // identified by matching the rendered name against `[A-Z][0-9]?` — which reads `T` and `R` correctly
        // and any single-letter class as generic. It stays as the fallback for the paths that don't set
        // proximity (name-position candidates, classifiers), where its answer is only ever `3` anyway.
        when (c.proximity) {
            AaCandidate.Proximity.OWN -> return 0
            AaCandidate.Proximity.SUPERTYPE -> return 1
            AaCandidate.Proximity.UNIVERSAL -> return 2
            AaCandidate.Proximity.UNKNOWN -> Unit
        }
        val container = (c.container ?: "").trim().removeSuffix("?").substringBefore('<')
        val generic = container.isEmpty() || container == "Any" ||
            Regex("""[A-Z][0-9]?""").matches(container.substringAfterLast('.'))
        return when {
            c.kind == AaCandidate.Kind.MEMBER -> 0
            c.kind == AaCandidate.Kind.EXTENSION && !generic -> 1
            c.kind == AaCandidate.Kind.EXTENSION -> 2
            else -> 3
        }
    }

    fun editorErrors(req: CompletionRequest): EditorDiagnostics {
        val roots = req.classpathRoots.mapNotNull(::pathIfExists).distinct()
        if (roots.isEmpty()) return EditorDiagnostics()
        val cached = cachedSession(roots) ?: return EditorDiagnostics(retry = true)
        if (!cached.lock.tryLock()) return EditorDiagnostics(retry = true)
        return try {
            EditorDiagnostics(cached.completer.editorErrors(req))
        } finally {
            cached.lock.unlock()
        }
    }

    /**
     * Type-check the lowering for [req] — see `AaCompleter.diagnose`. Unlike `/complete` this one is
     * allowed to BLOCK on the session build: its callers are probes and gates measuring a corpus, not a
     * keystroke, and a report that silently skipped half the corpus because the session was still warming
     * is worse than a slow one.
     */
    fun lower(req: CompletionRequest): LoweringResponse {
        if (req.snippet.isBlank()) return LoweringResponse(true, "empty snippet")
        val roots = req.classpathRoots.mapNotNull(::pathIfExists).distinct()
        if (roots.isEmpty()) return LoweringResponse(false, "no classpathRoots resolved on disk")
        val waitStarted = System.currentTimeMillis()
        var cached = cachedSession(roots)
        var waited = 0L
        while (cached == null && waited < 240_000) {
            // A build that failed after this request arrived will not be retried for a while: stop waiting.
            failureFor(roots)?.takeIf { it.atMs >= waitStarted }?.let {
                return LoweringResponse(false, "AA session build failed: ${it.message}")
            }
            Thread.sleep(500); waited += 500
            cached = cachedSession(roots)
        }
        cached ?: return LoweringResponse(false, "session build timed out after ${waited}ms")
        val result = cached.lock.withLock {
            cached.completer.diagnose(
                snippet = req.snippet,
                cursor = req.cursor.coerceIn(0, req.snippet.length),
                preamble = req.preamble,
                declarations = req.declarations,
                implicitReceivers = req.implicitReceivers,
                extraImports = req.imports,
                replImports = req.replImports,
            )
        }
        return LoweringResponse(
            success = true,
            message = result.note,
            // `limit` doubles as "send the lowered text back": a corpus sweep wants the counts only, but
            // one failing box needs the file itself to be diagnosable at all.
            text = if (req.limit > 0) result.text else "",
            preambleInjected = result.preambleInjected,
            preambleBlank = result.preambleBlank,
            stubCount = result.stubCount,
            errors = result.errors.map { LoweringError(it.region, it.factory, it.message, it.line, it.excerpt) },
        )
    }

    /** Return the cached session for [roots], or null if it isn't built yet (build kicked off in the
     *  background, at most once per classpath). Never blocks the calling request on the ~1-min build. */
    private fun cachedSession(roots: List<Path>): Cached? {
        val key = keyOf(roots)
        sessions[key]?.let { return it }
        val failed = failures[key]
        if (failed != null && System.currentTimeMillis() - failed.atMs < retryAfterFailureMs) return null
        if (building.add(key)) {
            buildPool.submit {
                val t0 = System.currentTimeMillis()
                System.err.println("[k2-completion] building AA session for ${roots.size} classpath roots … (serving K1 meanwhile)")
                try {
                    val built = build(roots)
                    if (built != null) {
                        sessions[key] = built
                        failures.remove(key)
                        System.err.println("[k2-completion] AA session ready in ${System.currentTimeMillis() - t0}ms (index: ${built.completer.indexSummary})")
                    } else {
                        failures[key] = BuildFailure("AA session build returned null (no context file)", System.currentTimeMillis())
                        System.err.println("[k2-completion] AA session build returned null (no context file)")
                    }
                } catch (t: Throwable) {
                    failures[key] = BuildFailure("${t.javaClass.simpleName}: ${t.message}", System.currentTimeMillis())
                    System.err.println("[k2-completion] session build failed: ${t.javaClass.simpleName}: ${t.message}")
                    t.printStackTrace()
                } finally {
                    building.remove(key) // allow a later request to retry if the build failed
                }
            }
        }
        return null
    }

    private fun build(roots: List<Path>): Cached? {
        // Never disposed: the session lives for the sidecar process (matches K2SidecarAnalyzer).
        val disposable = Disposer.newDisposable("k2-completion-session")
        val ctxDir = java.nio.file.Files.createTempDirectory("cmpl-ctx")
        java.nio.file.Files.writeString(ctxDir.resolve("Ctx.kt"), "package __ctx__\n")
        val session = buildStandaloneAnalysisAPISession(disposable, unitTestMode = false) {
            buildKtModuleProvider {
                platform = JvmPlatforms.defaultJvmPlatform
                val sdk = buildKtSdkModule {
                    platform = JvmPlatforms.defaultJvmPlatform
                    libraryName = "jdk"
                    addBinaryRootsFromJdkHome(Paths.get(System.getProperty("java.home")), isJre = false)
                }
                val libraries = buildKtLibraryModule {
                    platform = JvmPlatforms.defaultJvmPlatform
                    libraryName = "field-classpath"
                    addRegularDependency(sdk)
                    addBinaryRoots(roots)
                }
                addModule(buildKtSourceModule {
                    platform = JvmPlatforms.defaultJvmPlatform
                    moduleName = "cmpl-ctx"
                    addRegularDependency(sdk)
                    addRegularDependency(libraries)
                    addSourceRoots(listOf(ctxDir))
                })
            }
        }
        val contextFile = session.modulesWithFiles.values.asSequence().flatten()
            .filterIsInstance<KtFile>().firstOrNull()
            ?: run { Disposer.dispose(disposable); return null }
        val importedPackages = defaultImports.map { it.removeSuffix(".*") }.toSet()
        val index = AaSymbolIndex.buildOrLoad(roots, importedPackages, config.scratchRoot.resolve("completion-index"))
        return Cached(session, AaCompleter(contextFile, index, defaultImports, roots))
    }

    /** Map an AA candidate to a `SourceCodeCompletionVariant`-shaped row fieldSuggest can rank+render.
     *  Members carry the receiver type so the server can attach the member's KDoc / AI-draft docs. */
    private fun AaCandidate.toVariant(): CompletionCandidate {
        val type = shortenType(returnType ?: "")
        val where = declaredIn
        val prox = if (proximity == AaCandidate.Proximity.UNKNOWN) "" else proximity.name.lowercase()
        val recvQual = if (kind == AaCandidate.Kind.MEMBER || kind == AaCandidate.Kind.EXTENSION)
            (container ?: "").replace('/', '.').substringBefore('<').removeSuffix("?") else ""
        val recvSimple = recvQual.substringAfterLast('.')
        val fits = fitsExpected
        // An expected-type value is DISPLAYED bare and INSERTED qualified (`SD_COLLAPSED` →
        // `Scheme.SD_COLLAPSED`), which is the only case where the two differ for a non-method.
        insertText?.let {
            return CompletionCandidate(it, name, type, icon, recvSimple, recvQual, fits, where, prox)
        }
        return when {
            icon == "class" -> CompletionCandidate(name, name, shortenType(container ?: ""), "class", expectedTypeMatch = fits, declaredIn = where, proximity = prox)
            kind == AaCandidate.Kind.PARAM -> CompletionCandidate("$name = ", "$name = ", type, "var", expectedTypeMatch = fits, declaredIn = where, proximity = prox)
            icon == "method" -> CompletionCandidate("$name(", "$name${params ?: "(…)"}", type, "method", recvSimple, recvQual, fits, where, prox)
            else -> CompletionCandidate(name, name, type, icon, recvSimple, recvQual, fits, where, prox)
        }
    }

    private fun pathIfExists(raw: String): Path? =
        runCatching { Paths.get(raw).toAbsolutePath().normalize().takeIf { java.nio.file.Files.exists(it) } }.getOrNull()
}

private fun com.intellij.openapi.vfs.VirtualFile.toPathOrNull(): Path? =
    runCatching { Paths.get(path).toAbsolutePath().normalize() }.getOrNull()

private inline fun <reified T> HttpExchange.respondJson(value: T, status: Int = 200) {
    val bytes = json.encodeToString(value).toByteArray(StandardCharsets.UTF_8)
    responseHeaders.add("Content-Type", "application/json; charset=utf-8")
    sendResponseHeaders(status, bytes.size.toLong())
    responseBody.use { it.write(bytes) }
}

private fun HttpExchange.respondText(status: Int, text: String) {
    val bytes = text.toByteArray(StandardCharsets.UTF_8)
    responseHeaders.add("Content-Type", "text/plain; charset=utf-8")
    sendResponseHeaders(status, bytes.size.toLong())
    responseBody.use { it.write(bytes) }
}
