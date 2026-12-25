package afield.lang.mojo

import afield.app.protocol.Completion
import afield.app.protocol.CompletionRequest
import afield.app.protocol.Execute
import afield.app.protocol.ExecuteSymbol
import afield.app.protocol.IsRunning
import afield.app.protocol.Message
import afield.app.protocol.Handled
import afield.app.protocol.Metadata
import afield.app.protocol.MojoDiagnosticsRequest
import afield.app.protocol.MojoDiagnosticsResponse
import afield.app.protocol.MojoEditorMarker
import afield.app.protocol.MojoDefinitionResponse
import afield.app.protocol.MojoDefinitionTarget
import afield.app.protocol.MojoHoverResponse
import afield.app.protocol.MojoPositionRequest
import afield.app.protocol.MojoSignature
import afield.app.protocol.MojoSignatureResponse
import afield.app.protocol.Output
import afield.app.protocol.payload
import afield.app.protocol.SymbolContextRequest
import afield.app.protocol.SymbolContextResponse
import afield.app.protocol.handlers
import afield.app.protocol.send
import afield.app.server.thisSession
import afield.document.graph.Box
import afield.document.graph.RunningState
import afield.document.graph.captureLaunchEpoch
import afield.document.graph.registerLaunchJob
import afield.document.properties.Delegation
import afield.runtime.MainLanguageRuntime
import afield.runtime.TopologyWatcher
import afield.runtime.applyRuntimeToggle
import afield.runtime.execution.BoxExecution
import afield.runtime.execution.ExecutionTrace
import afield.runtime.execution.configureOutputProxies
import afield.runtime.execution.dispatchExecutionOutput
import afield.runtime.isMainLanguage
import afield.runtime.lifecycle.AnimationClock
import afield.runtime.lifecycle.BoxRunScopes
import afield.runtime.lifecycle.RunScope
import afield.runtime.lifecycle.Runloop
import afield.runtime.lifecycle.RunsAt
import afield.runtime.lifecycle.early
import afield.runtime.lifecycle.inMain
import afield.runtime.lifecycle.plugins
import afield.runtime.registerMainLanguageRuntime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * Mojo as a Field box language: [MojoExecution] compiles a box's text into a shared library, loads it into
 * Field's JVM and runs it; [installMojoLanguage] registers Mojo as a Main Language.
 *
 * `MojoBoxTest` drives Mojo boxes end to end.
 */

/** How a launched box is recorded and announced while `update` is being called, as for a Kotlin box. */
private const val ACTIVE_LAUNCH_MODE = "launch"

/**
 * Mojo as a box language: set a box's Main Language to Mojo and its children hold Mojo.
 *
 * Mojo is compiled, not interpreted, so a run is a build: the box's text is translated by
 * [MojoSource.translate] (top-level statements become the body of a generated `main`), compiled by
 * [MojoCompiler] with `mojo build --emit shared-lib`, loaded into this JVM with FFM and called.
 * Builds are cached by content, so running an unchanged box again is instant, and a build takes
 * seconds rather than minutes because a box is one small module.
 *
 * - **Run** builds and calls the box's top-level statements (or its `main()`).
 * - **Launch** does the same and then, if the box defines `update(dt: Float64)`, calls it once a
 *   Runloop frame until stop. State that must survive an edit lives in a shared `buffer(...)`,
 *   which Field owns: change the code, launch again, and the particles are where they were.
 * - **A selection** builds with the rest of the box's declarations in scope; a single expression is
 *   printed, so selecting `sq(3.0)` shows its value.
 * - A compiler error is marked on its line; warnings are underlined. A raised error is marked on the
 *   box. Moving a `slider` re-runs a box that is not launched.
 * - A Kotlin box calls this box's `@export` functions with `mojo("name")["symbol"](args)`
 *   ([MojoBindings]) and shares memory with it through [mojoBuffer].
 *
 * Mojo runs in Field's own process: a Mojo box that writes through a bad pointer can take Field
 * down, as a native library can. The prelude's `Buffer` is the safe way to share memory.
 */
class MojoExecution(val inside: Box) : BoxExecution, MojoHost.Hooks {

    override val languageName: String get() = "mojo"

    /** The library the last whole run loaded, holding one use of it; a slider re-runs it, and Kotlin calls go to it. */
    @Volatile
    var library: MojoLibrary? = null
        private set

    /** Sliders shown in this run, by name in order, so `update` calling `slider` each frame doesn't rebuild them. */
    private val shownSliders = LinkedHashMap<String, MojoHost.Slider>()

    @Volatile
    private var launchedGeneration: Int? = null

    override fun executeAll(inside: Box, execute: Execute, reply: (Message) -> Unit) =
        runMojo(inside, execute, execute.code, "run", reply, fragment = false, launch = false, strand = execute.strand)

    override fun launchAll(inside: Box, execute: Execute, code: String, strand: String, reply: (Message) -> Unit) =
        runMojo(inside, execute, code, "launch", reply, fragment = false, launch = true, strand = strand)

    override fun executeFragment(inside: Box, execute: Execute, reply: (Message) -> Unit) =
        runMojo(inside, execute, execute.code, "fragment", reply, fragment = true, launch = false, strand = execute.strand)

    override fun executeSymbol(inside: Box, executeSymbol: ExecuteSymbol, reply: (Message) -> Unit) {
        executeFragment(inside, Execute(uid = executeSymbol.uid, type = "fragment", line = executeSymbol.line,
            code = executeSymbol.symbol, singleLine = true), reply)
    }

    private fun runMojo(
        inside: Box, execute: Execute, code: String, mode: String, reply: (Message) -> Unit,
        fragment: Boolean, launch: Boolean, strand: String,
    ) {
        val originSession = thisSession.get()
        val trace = ExecutionTrace.forEngine(inside, execute, mode, reply)
        val offset = execute.line
        val epoch = inside.captureLaunchEpoch()
        val job = inMain {
            configureOutputProxies(inside, trace.reply, originSession)
            clearErrorStatus(inside, trace.reply, originSession)
            if (!MojoToolchain.isAvailable) {
                inside.displayError(MojoToolchain.describe(), line = offset + 1, property = "code")
                trace.finish(false, "Mojo is not installed")
                return@inMain
            }
            val module = try {
                if (fragment) {
                    val whole = inside.getPropertyRaw("code") as? String
                    val selectionDeclares = MojoSource.exports(code).isNotEmpty() || code.lineSequence().any { Regex("""^(def|struct|trait|comptime|from|import)\b""").containsMatchIn(it) }
                    MojoSource.translate(code, asExpression = true, context = if (selectionDeclares) null else whole)
                } else MojoSource.translate(code)
            } catch (t: Throwable) {
                inside.displayError("could not read this as Mojo: ${t.message}", line = offset + 1, property = "code")
                trace.finish(false, "translation failed")
                return@inMain
            }

            val compiling = !MojoCompiler.isLoaded(module)
            if (compiling) inside.display("*mojo", status("compiling…"))
            val build: MojoBuild = withContext(NonCancellable + Dispatchers.IO) { MojoCompiler.build(module).get() }
            if (!isActive) { // stopped while it compiled
                if (build is MojoBuild.Ok) MojoCompiler.release(build.library)
                return@inMain
            }

            // Warnings first: errors painted after them stay visible.
            build.diagnostics.filter { it.kind == "warning" && it.line > 0 }.forEach { d ->
                runCatching { inside.output.warningProxy(d.message, offset + d.line, d.column, offset + d.line, d.endColumn) }
            }
            when (build) {
                is MojoBuild.Failed -> {
                    inside.display("*mojo", status("did not compile"))
                    val errors = build.diagnostics.filter { it.kind == "error" }
                    errors.forEach { d -> inside.displayError(d.message, "code", if (d.line > 0) offset + d.line else offset + 1) }
                    trace.finish(false, errors.firstOrNull()?.message ?: "mojo build failed")
                    return@inMain
                }
                is MojoBuild.Ok -> {
                    val version = MojoToolchain.version ?: "?"
                    inside.display("*mojo", status(if (build.cached) "Mojo $version · cached build" else "Mojo $version · compiled in ${"%.1f".format(build.seconds)} s"))
                    MojoToolchain.versionWarning()?.let { inside.println(it) }
                }
            }
            // This run holds one use of the library. A whole run hands it to `library`, giving back the
            // previous build's, which unloads it unless a frame loop or a Kotlin call still has it.
            val lib = build.library

            val generation = if (fragment) inside.runGeneration[strand] ?: -1
                else (inside.runGeneration.getOrPut(strand) { -1 } + 1).also { inside.runGeneration[strand] = it }
            if (!fragment) {
                val previous = library
                library = lib
                if (previous != null) MojoCompiler.release(previous)
                shownSliders.clear()
                launchedGeneration = null
            }
            val scope = when {
                fragment -> inside.runScopes.ambient()
                launch -> inside.runScopes.begin(strand, "launch")
                else -> inside.runScopes.begin(BoxRunScopes.RUN_STRAND, "run")
            }
            val ok = try {
                RunScope.withCurrent(scope) { callRun(lib) }
            } finally {
                if (fragment) MojoCompiler.release(lib)
            }
            if (!fragment && scope != null) inside.runScopes.supersede(scope)
            if (!ok) { trace.finish(false, "the box raised an error"); return@inMain }

            if (!launch || lib.update == null) {
                if (!launch && !fragment && lib.update != null) {
                    runCatching { inside.println("(launch the box to call update every frame)") }
                }
                trace.finish(true)
                return@inMain
            }

            launchedGeneration = generation
            // Recorded as well as sent: a page that connects later, and a video capture, read it from the box.
            inside.currentRunningStates[strand] = RunningState(generation, ACTIVE_LAUNCH_MODE)
            send(Message("is-running").payload(IsRunning(execute.uid, true, generation, strand, ACTIVE_LAUNCH_MODE)))
            trace.finish(true)
            // The frame loop holds its own use: running the box again ends this loop at its next frame,
            // and only then can this build go.
            MojoCompiler.retain(lib)
            val loop = inMain {
                var last = AnimationClock.nowSeconds()
                while (inside.runGeneration[strand] == generation) {
                    val now = AnimationClock.nowSeconds()
                    // Never negative: a video capture's clock starts from zero.
                    val dt = maxOf(0.0, now - last)
                    last = now
                    val status = RunScope.withCurrent(scope) {
                        MojoHost.withBox(inside, this@MojoExecution) { lib.update.invokeExact(MojoHost.table, dt) as Long }
                    }
                    if (status != 0L) {
                        inside.displayError(MojoHost.takeError() ?: "update failed", "code", -1)
                        break
                    }
                    yield()
                }
            }
            // On completion rather than in a `finally`: a stop can cancel the loop before it starts.
            loop.invokeOnCompletion {
                MojoCompiler.release(lib)
                if (launchedGeneration == generation) launchedGeneration = null
                if (inside.currentRunningStates[strand]?.watermark == generation) inside.currentRunningStates.remove(strand)
                send(Message("is-running").payload(IsRunning(execute.uid, false, generation, strand, ACTIVE_LAUNCH_MODE)))
            }
            track(loop, epoch)
        }
        job.invokeOnCompletion { if (it is CancellationException) trace.finish(false, "stopped") }
        // A launch counts as running from here, compile included, so whatever launched it can stop it.
        if (launch) track(job, epoch)
    }

    /** Make [job] one of the box's jobs until it ends: what a stop cancels, and what says the box is running. */
    private fun track(job: Job, epoch: Int) {
        if (inside.registerLaunchJob(job, epoch)) job.invokeOnCompletion { inside.jobs.remove(job) }
    }

    /**
     * The library Kotlin calls go to. A box that has not run yet is built and loaded here, on this thread,
     * without running its top-level statements, so a document's Kotlin box works as soon as it is opened.
     */
    @Synchronized
    internal fun libraryForCalls(): MojoLibrary {
        library?.let { return it }
        val build = MojoCompiler.buildNow(MojoSource.translate(inside.getPropertyRaw("code") as? String ?: ""))
        if (build is MojoBuild.Failed) {
            val error = build.diagnostics.firstOrNull { it.kind == "error" }
            throw IllegalStateException("'${inside.name}' does not compile: ${error?.let { "line ${it.line}: ${it.message}" } ?: "mojo build failed"}")
        }
        return (build as MojoBuild.Ok).library.also { library = it }
    }

    /** Call [lib]'s `field_run` for this box; a raised error is marked and returns false. */
    private fun callRun(lib: MojoLibrary): Boolean {
        val status = MojoHost.withBox(inside, this) { lib.run.invokeExact(MojoHost.table) as Long }
        if (status != 0L) {
            inside.displayError(MojoHost.takeError() ?: "the box raised an error", "code", -1)
            return false
        }
        return true
    }

    override fun addSlider(box: Box, slider: MojoHost.Slider): List<MojoHost.Slider>? =
        if (shownSliders.putIfAbsent(slider.name, slider) == null) shownSliders.values.toList() else null

    override fun sliderMoved(box: Box, name: String, value: Double) {
        // A launched box reads its sliders in `update`; any other box runs again with the new value.
        if (launchedGeneration != null) return
        inMain {
            // Read on the main thread, where a newer run replaces it, so it is still loaded here.
            val lib = library ?: return@inMain
            RunScope.withCurrent(inside.runScopes.ambient()) { callRun(lib) }
        }
    }

    override fun stop(inside: Box) {
        inside.runGeneration.keys.toList().forEach { strand ->
            inside.runGeneration[strand] = (inside.runGeneration[strand] ?: 0) + 1
        }
    }

    override fun complete(inside: Box, completionRequest: CompletionRequest, reply: (Message) -> Unit) {
        val code = completionRequest.allCode
        val cursor = completionRequest.position.coerceIn(0, code.length)
        var start = cursor
        while (start > 0 && (code[start - 1].isLetterOrDigit() || code[start - 1] == '_')) start--
        val prefix = code.substring(start, cursor)
        val member = start > 0 && code[start - 1] == '.'
        // Off the socket's thread: the language server answers in about 0.1 s, or the catalog does after 1.5 s.
        MojoLsp.executor.execute {
            val server = if (MojoLsp.isAvailable) runCatching { MojoLsp.complete(inside.id, code, cursor) }.getOrNull() else null
            val candidates = MojoCatalog.complete(code, prefix, member, server)
            if (candidates.isEmpty()) return@execute
            reply(Message("complete").payload(Completion(boundsStart = start, boundsEnd = cursor,
                metadata = candidates.map { c ->
                    Metadata(icon = c.kind, tail = c.signature ?: c.kind, documentation = c.doc, text = c.name, displayText = c.name)
                })))
        }
    }

    /**
     * The editor's context badge for the name at the cursor: the language server's signature line for
     * it (`def sq(x: Float64) -> Float64`, `var total: Float64`). Hovering the name shows the rest.
     */
    override fun describeSymbolContext(inside: Box, request: SymbolContextRequest): SymbolContextResponse {
        if (!MojoLsp.isAvailable) return SymbolContextResponse()
        val markdown = runCatching { MojoLsp.hover(inside.id, request.allCode, request.position) }.getOrNull()
            ?: return SymbolContextResponse()
        val signature = markdown.substringAfter("```mojo\n", "").substringBefore('\n').trim()
            .removePrefix("(function) ").removePrefix("(variable) ").takeIf { it.isNotEmpty() }
            ?: return SymbolContextResponse()
        val escaped = signature.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        return SymbolContextResponse(symbol = signature, html = "<span style='font-family: var(--mono, monospace)'>$escaped</span>")
    }

    private fun clearErrorStatus(inside: Box, reply: (Message) -> Unit, originSession: io.ktor.websocket.WebSocketSession?) {
        dispatchExecutionOutput(inside, reply,
            Output(uid = inside.id, line = -1, kind = "err", property = "code", html = "", frame = Runloop.runLoop.frame.toInt()),
            originSession = originSession)
    }

    private fun status(text: String) =
        "<span style='font-family: var(--mono, monospace); opacity: 0.7'>${text.replace("&", "&amp;").replace("<", "&lt;")}</span>"
}

var Box.isMojoRoot by Delegation<Boolean?>()

@RunsAt(early)
fun installMojoLanguage() {
    Box.ioPersistentProperties.add("isMojoRoot")
    registerMainLanguageRuntime(
        MainLanguageRuntime(
            id = "mojo",
            label = "Mojo",
            runtimeClass = MojoExecution::class,
            setLegacyRoot = { box, enabled -> box.isMojoRoot = enabled },
            applyTopology = ::mojoTopologyNeedsUpdating,
        ),
    )
    installMojoEditorHandlers()
}

/**
 * The newest request each box's editor sent to have its code checked, by sequence number, so a check
 * that newer typing overtook is skipped. Two tabs may have the box open, each on a socket of its own,
 * and `/ws` promises no order for this message, so this is the highest seen, not the last.
 */
private val newestDiagnostics = java.util.concurrent.ConcurrentHashMap<String, Long>()

/**
 * `mojo-diagnostics` (as-you-type errors), `mojo-hover`, `mojo-signature` and `mojo-definition`, all
 * answered by [MojoLsp] on its own thread. The editor sends the code it holds, which can be ahead
 * of the box's `code` property.
 */
private fun installMojoEditorHandlers() {
    handlers["mojo-diagnostics"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<MojoDiagnosticsRequest>(message.payload!!)
        newestDiagnostics.merge(request.uid, request.sequence, ::maxOf)
        MojoLsp.executor.execute {
            val response = when {
                (newestDiagnostics[request.uid] ?: 0) > request.sequence -> MojoDiagnosticsResponse(request.uid, request.version, skipped = true)
                !MojoLsp.isAvailable -> MojoDiagnosticsResponse(request.uid, request.version, available = false)
                else -> {
                    val found = runCatching { MojoLsp.diagnose(request.uid, request.code) }.getOrNull()
                    if (found == null) MojoDiagnosticsResponse(request.uid, request.version, skipped = true)
                    else MojoDiagnosticsResponse(request.uid, request.version, found.map {
                        MojoEditorMarker(it.line, it.column, it.endColumn, it.message, it.kind)
                    })
                }
            }
            reply(Message("mojo-diagnostics").payload(response))
        }
        Handled.yes
    })
    handlers["mojo-hover"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<MojoPositionRequest>(message.payload!!)
        MojoLsp.executor.execute {
            val markdown = if (MojoLsp.isAvailable) runCatching { MojoLsp.hover(request.uid, request.code, request.position) }.getOrNull() else null
            reply(Message("mojo-hover").payload(MojoHoverResponse(request.uid, request.position, markdown.orEmpty())))
        }
        Handled.yes
    })
    handlers["mojo-signature"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<MojoPositionRequest>(message.payload!!)
        MojoLsp.executor.execute {
            val help = if (MojoLsp.isAvailable) runCatching { MojoLsp.signatureHelp(request.uid, request.code, request.position) }.getOrNull() else null
            reply(Message("mojo-signature").payload(MojoSignatureResponse(
                request.uid, request.position,
                signatures = help?.signatures.orEmpty().map { s -> MojoSignature(s.label, s.documentation, s.parameters.map { listOf(it.first, it.second) }) },
                activeSignature = help?.active ?: 0,
                activeParameter = help?.activeParameter ?: 0,
            )))
        }
        Handled.yes
    })
    handlers["mojo-definition"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<MojoPositionRequest>(message.payload!!)
        MojoLsp.executor.execute {
            val targets = if (MojoLsp.isAvailable) runCatching { MojoLsp.definition(request.uid, request.code, request.position) }.getOrNull().orEmpty() else emptyList()
            reply(Message("mojo-definition").payload(MojoDefinitionResponse(
                request.uid, request.position,
                targets = targets.map { MojoDefinitionTarget(it.inBox, it.line, it.column, it.endColumn) },
                prelude = targets.firstNotNullOfOrNull { it.file }?.let { MojoCompiler.preludes[it] }.orEmpty(),
            )))
        }
        Handled.yes
    })
}

@RunsAt(plugins)
fun installMojoLanguagePlugin() {
    TopologyWatcher("mojo") { mojoTopologyNeedsUpdating(it) }.start()
}

fun mojoTopologyNeedsUpdating(values: Collection<Box>) {
    applyRuntimeToggle(
        boxes = values,
        isRoot = { it.isMojoRoot == true || it.isMainLanguage("mojo") },
        runtimeClass = MojoExecution::class,
        newExecution = { child -> MojoExecution(child) },
        language = "Mojo",
        customization = "",
        notifyCategory = "mojo",
        onDetach = { child -> (child.ke as? MojoExecution)?.stop(child) },
    )
}
