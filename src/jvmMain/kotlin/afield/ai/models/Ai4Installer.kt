/**
 * Installs Field's AI assistant: the websocket handlers behind the box and document chat, and the code tools the model calls.
 *
 * [installAi4] registers the `ai-assist`, `ai-chat-*` and related message handlers, picks an
 * [LlmBridge] for the configured provider, and keeps one conversation thread per chat key.
 * [Ai4CodeToolProviders] implements the tools that read, edit, compile and evaluate box code,
 * shared by the chat and the MCP backdoor. The top-level helpers ([uniqueBoxOrRefuse],
 * [setupSnapshot], [clipToolText], [primitiveToolValue]) turn boxes and runtime values into
 * tool results.
 */

package afield.ai.models

import afield.ai.conversation.AiConversationGarden
import afield.ai.conversation.AiBoxConversation
import afield.ai.conversation.AiThreadContinuation
import afield.ai.conversation.AiLiveConversation
import afield.ai.conversation.AiSessionTree
import afield.ai.conversation.AiTurnInbox
import afield.ai.conversation.AiWorldUndo
import afield.ai.conversation.ContextReport
import afield.ai.conversation.DocumentChatStore
import afield.ai.conversation.IdeChatHelpers
import afield.ai.conversation.isAiTurnCancellation
import afield.ai.conversation.toMarkdown
import afield.ai.diagnostics.LogSink
import afield.ai.diagnostics.NotifyLog
import afield.ai.diagnostics.log
import afield.ai.tools.AgentExtensionRegistry
import afield.ai.tools.AgentMemoryState
import afield.ai.tools.Ai4RuntimeToolProviders
import afield.ai.tools.AttachmentResponse
import afield.ai.tools.CodeUseQueryRequest
import afield.ai.tools.CodeUseQueryResult
import afield.ai.tools.CompileDiagnostic
import afield.ai.tools.CompileKotlinRequest
import afield.ai.tools.CompileKotlinResult
import afield.ai.tools.ContextAttachment
import afield.ai.tools.DefinitionInfo
import afield.ai.tools.DocumentGuideTools
import afield.ai.tools.DocumentToolRegistry
import afield.ai.tools.EditFileRequest
import afield.ai.tools.EditFileResponse
import afield.ai.tools.EvaluateKotlinExpressionRequest
import afield.ai.tools.EvaluateKotlinExpressionResult
import afield.ai.tools.GlslIncludeLibraryIndex
import afield.ai.tools.ListContentEntry
import afield.ai.tools.ListContentsResult
import afield.ai.tools.ListDefinitionsResult
import afield.ai.tools.MacroListRequest
import afield.ai.tools.MacroListResult
import afield.ai.tools.MacroReadRequest
import afield.ai.tools.MacroReadResult
import afield.ai.tools.MacroRunRequest
import afield.ai.tools.MacroRunResult
import afield.ai.tools.MacroWriteRequest
import afield.ai.tools.MacroWriteResult
import afield.ai.tools.PreamblePropertyHint
import afield.ai.tools.SemanticRetrievalSearchRequest
import afield.ai.tools.SemanticRetrievalToolResult
import afield.ai.tools.SetupPropertyChange
import afield.ai.tools.StateTreeBrowser
import afield.ai.tools.ToolFocus
import afield.ai.tools.WorkspaceSymbolSearch
import afield.ai.tools.WorkspaceSymbolSearchResult
import afield.ai.tools.captureChatScreenshot
import afield.ai.tools.workspaceSearchForDocument
import afield.runtime.languages.GLSL_ANY_HIT
import afield.runtime.languages.GLSL_CALLABLE
import afield.runtime.languages.GLSL_CLOSEST_HIT
import afield.runtime.languages.GLSL_COMPUTE
import afield.runtime.languages.GLSL_FRAGMENT
import afield.runtime.languages.GLSL_INTERSECTION
import afield.runtime.languages.GLSL_MESH
import afield.runtime.languages.GLSL_MISS
import afield.runtime.languages.GLSL_RAY_TRACING
import afield.runtime.languages.GLSL_TASK
import afield.runtime.languages.GLSL_VERTEX
import afield.runtime.languages.KOTLIN_SCRIPT
import afield.runtime.languages.LanguageSpec
import afield.runtime.languages.NANO_ASM
import afield.runtime.languages.SLANG_ANY_HIT
import afield.runtime.languages.SLANG_CALLABLE
import afield.runtime.languages.SLANG_CLOSEST_HIT
import afield.runtime.languages.SLANG_COMPUTE
import afield.runtime.languages.SLANG_FRAGMENT
import afield.runtime.languages.SLANG_INTERSECTION
import afield.runtime.languages.SLANG_MESH
import afield.runtime.languages.SLANG_MISS
import afield.runtime.languages.SLANG_RAY_TRACING
import afield.runtime.languages.SLANG_TASK
import afield.runtime.languages.SLANG_VERTEX
import afield.runtime.languages.glslSpecForProperty

import afield.ai.agent.*
import afield.ai.conversation.*
import afield.ai.tools.*
import afield.animation.gesture.*
import afield.animation.interpolation.*
import afield.animation.keyframes.*
import afield.app.diagnostics.*
import afield.app.notifications.*
import afield.app.protocol.*
import afield.app.server.*
import afield.app.settings.*
import afield.audio.synth.*
import afield.data.table.*
import afield.document.context.*
import afield.document.graph.*
import afield.document.history.*
import afield.document.persistence.*
import afield.document.properties.*
import afield.document.workspace.*
import afield.graphics.color.*
import afield.graphics.paint.*
import afield.graphics.vulkan.*
import afield.math.functions.*
import afield.media.capture.*
import afield.media.stream.*
import afield.media.video.*
import afield.runtime.completion.*
import afield.runtime.execution.*
import afield.runtime.kotlin.*
import afield.runtime.lifecycle.*
import afield.tools.automation.*
import afield.tools.docs.*
import afield.ui.controls.*
import afield.ui.layout.*
import afield.ui.notation.*
import afield.ui.output.*
import afield.ui.output.templates.*
import afield.ui.slides.*
import afield.ui.visualization.*
import afield.runtime.completion.KotlinDefinitionRecord
import afield.runtime.completion.KotlinSourceIndex
import afield.ai.retrieval.RelatedContextDiscovery
import afield.ai.retrieval.SemanticRetrievalQueryRequest
import afield.ai.retrieval.SemanticRetrievalService
import afield.ai.tools.searchWorkspaceSymbols
import afield.graphics.vulkan.Renderer
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.util.lastWindowToOpen
import afield.graphics.vulkan.util.openWindowsSnapshot
import afield.app.diagnostics.logging.lprintln
import afield.runtime.macros.checkAtticAndExecute
import afield.runtime.macros.checkIntroductionAndExecute
import afield.runtime.macros.checkPreambleAndExecute
import afield.runtime.macros.gatherPreambleUpwards
import afield.ai.learning.*
import afield.ai.retrieval.*
import afield.animation.motion.*
import afield.app.commands.*
import afield.audio.analysis.*
import afield.data.collections.*
import afield.data.formats.*
import afield.data.graph.*
import afield.data.sorting.*
import afield.geometry.mesh.*
import afield.geometry.path.*
import afield.geometry.spatial.*
import afield.graphics.interaction.*
import afield.graphics.render.*
import afield.graphics.shader.*
import afield.graphics.text.*
import afield.graphics.vulkan.buffers.*
import afield.io.osc.*
import afield.io.process.*
import afield.lang.lambda.*
import afield.lang.python.*
import afield.lang.remotejs.*
import afield.lang.stacksl.*
import afield.math.autodiff.*
import afield.math.control.*
import afield.math.estimation.*
import afield.math.linalg.*
import afield.math.optimization.*
import afield.math.statistics.*
import afield.math.units.*
import afield.media.image.*
import afield.runtime.languages.*
import afield.simulation.agents.*
import afield.simulation.automata.*
import afield.simulation.particles.*
import afield.study.build.*
import afield.study.evidence.*
import afield.study.search.*
import afield.study.source.*
import afield.study.ui.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ScriptDiagnostic

@kotlinx.serialization.Serializable
private data class AiBoxChatRequest(
    val uid: String,
    val clear: Boolean = false,
    /** Rewind to just before this user turn (0-based, as the panel numbers its own turns); -1 = no. */
    val rewindTo: Int = -1,
    /** The panel's copy of that turn's text, so a stale panel cannot rewind the wrong turn. */
    val expectedText: String? = null,
    /** Make this branch (as `/branches` numbers them) current; -1 = no. */
    val switchTo: Int = -1,
    /** Make this saved conversation state current, by its id in the session tree; empty = no. */
    val switchToState: String = "",
    val listBranches: Boolean = false,
    /** Stop waiting for the builds a suspended turn awaited (`/stop-waiting`); the builds keep running. */
    val stopWaiting: Boolean = false,
)

@kotlinx.serialization.Serializable
private data class AiBoxChatReply(
    val uid: String,
    val history: String,
    val error: String = "",
    /** Markdown to show locally (the `/branches` table), never saved. */
    val message: String = "",
    /** The rewound turn's request, for "edit and resend" to put back in the input. */
    val userText: String = "",
    /** The turns a rewind left behind, and what of the document they changed — offered for undo, never undone unasked. */
    val abandonedTurns: List<String> = emptyList(),
    val undoableEdits: Int = 0,
    val undoableBoxes: Int = 0,
    /** A turn is running in this box now, in this Field. */
    val running: Boolean = false,
    /** What the box's suspended turn waits for (`AwaitStudyBuildsRequest`); null when it is not waiting. */
    val suspendedOn: afield.ai.agent.AiChatSuspension? = null,
    /** While a turn runs: which of its updates [history] is, so the panel can continue from it. */
    val live: AiChatLive? = null,
)

@kotlinx.serialization.Serializable
private data class AiChatCommandRequest(val uid: String, val name: String, val args: String = "")

@kotlinx.serialization.Serializable
private data class AiChatCommandReply(val uid: String, val known: Boolean, val markdown: String)

@kotlinx.serialization.Serializable
private data class AiChatRewindWorldRequest(val uid: String, val turns: List<String>)

@kotlinx.serialization.Serializable
private data class AiChatRewindWorldReply(val uid: String, val message: String, val success: Boolean)

@kotlinx.serialization.Serializable
private data class AiChatContextRequest(val uid: String, val action: String = "inspect")

@kotlinx.serialization.Serializable
private data class AiChatContextReply(val uid: String, val markdown: String, val drafts: List<AiAssist> = emptyList())

/** The composer's draft, for inline autocomplete ([afield.ai.completion.Ai4ChatAutocomplete]). */
@kotlinx.serialization.Serializable
private data class AiChatSuggestRequest(val uid: String, val property: String = "code", val draft: String, val seq: Long = 0)

/** [suggestion] follows [draft]; [disabled] means this Field has chat autocomplete off, so stop asking. */
@kotlinx.serialization.Serializable
private data class AiChatSuggestReply(
    val uid: String,
    val seq: Long,
    val draft: String,
    val suggestion: String = "",
    val disabled: Boolean = false,
    val error: String? = null
)

private val ai4Scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

internal fun macroRunToolResult(
    documentPath: String,
    req: MacroRunRequest,
    targets: List<String>
): MacroRunResult {
    val result = OperationTranscript.runMacro(documentPath, req.name, targets, req.direction, req.strict)
    return MacroRunResult(
        result.success, result.message, result.name, result.direction,
        result.targetBoxes, result.applied, result.skipped, result.errors, result.output, result.setupVerified
    )
}

// --- Pure code-tool helpers (promoted to top level so both installAi4()'s chat
// handler and Ai4CodeToolProviders/the backdoor share one implementation). These
// close over nothing request-scoped; unqualified call sites inside installAi4()
// still resolve here after the nested copies are removed. ---

data class FileRef(val document: String, val uid: String, val property: String)

fun fileRefFor(docName: String, uid: String, property: String): String =
    "afield://$docName/$uid/$property"

fun boxLabel(target: Box): String = target.name.trim().ifBlank { target.id }

/**
 * Thrown when a box *name* an agent supplied matches more than one box.
 *
 * Box names are freely duplicated in a Field document — two boxes called `render` is an ordinary
 * thing for a person to have — so a name is a label, not an identifier. Only the uid is one. Every
 * tool that accepts "a box" accepts either, and until this existed the name path resolved a duplicate
 * with `firstOrNull`: the edit landed on whichever box the document's map happened to iterate first,
 * silently, with a success result. That is the worst available outcome, because the agent is then
 * told it changed the box it asked for.
 *
 * Refusing is safe to do by throwing because *both* dispatchers already turn an exception out of a
 * provider into a per-call tool error carrying [message], and neither aborts the conversation:
 * `agent-ai-tool-call` in `agent_backdoor.kt` replies `ok=false, error=<message>`, and the OpenAI
 * harness in [OpenAiIdeCodexBridge] feeds back `{error: true, message: <message>}`. So the agent
 * reads the count and the instruction, and retries with a uid.
 *
 * The wording is copied from `tools/field_mcp.py`'s `_resolve_box`, which has always refused here —
 * including its single quotes, which are what Python's `{token!r}` produces for an ordinary name — so
 * that the canonical MCP path and the in-app paths read identically to whoever hits it.
 */
class AmbiguousBoxNameException(val name: String, val matchCount: Int) : IllegalArgumentException(
    "$matchCount boxes are named '$name'; reference one by its uid instead."
)

/**
 * The single box in [matches], or `null` if there were none — refusing rather than choosing when
 * [name] matched more than one.
 *
 * Deduplicates by uid first, so a caller that assembled [matches] from overlapping collections (the
 * chat handler searches `root + boxes.values`) cannot report the same box twice as an ambiguity.
 *
 * `null` means "no such name", which every caller already has a path for. The refusal throws instead
 * of returning, because there is no honest value to return: see [AmbiguousBoxNameException].
 */
fun uniqueBoxOrRefuse(name: String, matches: List<Box>): Box? {
    val distinct = matches.distinctBy { it.id }
    if (distinct.size > 1) throw AmbiguousBoxNameException(name, distinct.size)
    return distinct.firstOrNull()
}

fun diagnosticToCompileDiagnostic(diagnostic: ScriptDiagnostic): CompileDiagnostic {
    val location = diagnostic.location
    return CompileDiagnostic(
        severity = diagnostic.severity.name,
        message = diagnostic.message,
        line = location?.start?.line ?: -1,
        column = location?.start?.col ?: -1,
        endLine = location?.end?.line ?: -1,
        endColumn = location?.end?.col ?: -1,
        code = diagnostic.code.toString()
    )
}

data class SetupSnapshot(
    val preamble: String,
    val preambleCache: String,
    val intro: String,
    val introCache: String,
    val attic: String,
    val atticCache: String
)

fun setupSnapshot(target: Box): SetupSnapshot = SetupSnapshot(
    preamble = target.getPropertyRaw("preamble", "") as? String ?: "",
    preambleCache = target.getPropertyRaw("_preamble", "") as? String ?: "",
    intro = target.getPropertyRaw("introduction", "") as? String ?: "",
    introCache = target.getPropertyRaw("_introduction", "") as? String ?: "",
    attic = target.getPropertyRaw("attic", "") as? String ?: "",
    atticCache = target.getPropertyRaw("_attic", "") as? String ?: ""
)

fun setupChanges(before: SetupSnapshot, after: SetupSnapshot): List<SetupPropertyChange> = listOf(
    SetupPropertyChange(
        property = "preamble",
        changed = before.preamble != after.preamble,
        cacheChanged = before.preambleCache != after.preambleCache,
        beforeChars = before.preamble.length,
        afterChars = after.preamble.length
    ),
    SetupPropertyChange(
        property = "intro",
        changed = before.intro != after.intro,
        cacheChanged = before.introCache != after.introCache,
        beforeChars = before.intro.length,
        afterChars = after.intro.length
    ),
    SetupPropertyChange(
        property = "attic",
        changed = before.attic != after.attic,
        cacheChanged = before.atticCache != after.atticCache,
        beforeChars = before.attic.length,
        afterChars = after.attic.length
    )
)

fun clipToolText(value: String, requestedMaxChars: Int): String {
    val maxChars = requestedMaxChars.coerceIn(64, 100_000)
    if (value.length <= maxChars) return value
    return value.take(maxChars) + "\n...<truncated ${value.length - maxChars} chars>"
}

fun safeString(value: Any?): String = runCatching { value.toString() }
    .getOrElse { throwable -> "<toString failed: ${throwable.message ?: throwable::class.java.simpleName}>" }

fun runtimeTypeName(value: Any?): String =
    value?.let { shortenType(it::class.qualifiedName ?: it::class.java.name) } ?: "null"

fun primitiveKind(value: Any?): String = when (value) {
    null -> "null"
    is Boolean -> "Boolean"
    is Byte -> "Byte"
    is Short -> "Short"
    is Int -> "Int"
    is Long -> "Long"
    is Float -> "Float"
    is Double -> "Double"
    is Char -> "Char"
    is String -> "String"
    else -> ""
}

fun primitiveToolValue(value: Any?, maxChars: Int = 6000): Any? = when (value) {
    is String -> clipToolText(value, maxChars)
    is Boolean, is Byte, is Short, is Int, is Long, is Float, is Double -> value
    is Char -> value.toString()
    else -> null
}

/**
 * Box-scoped Kotlin code tools (CompileKotlin, EvaluateKotlin), extracted from the
 * ai-assist chat handler so the OpenAI harness and the MCP backdoor share one
 * implementation. Context is supplied via four closures; everything else resolves
 * to the promoted top-level helpers above. `refResolver` replaces the chat handler's
 * `exec`-coupled `requestedRefOrCurrent` — the backdoor passes an explicit-target
 * resolver with no "current box" fallback.
 */
class Ai4CodeToolProviders(
    private val docName: String,
    private val refResolver: (String, String) -> FileRef,
    private val boxByIdOrNull: (String) -> Box?,
    private val stagedOrCurrentSource: (Box, String, String?) -> String?,
) {
    val evaluateKotlinExpression: (EvaluateKotlinExpressionRequest) -> EvaluateKotlinExpressionResult =
        evaluateKotlinExpression@{ req ->
            val expression = req.expression.trim()
            if (expression.isBlank()) {
                return@evaluateKotlinExpression EvaluateKotlinExpressionResult(
                    success = false,
                    target = req.target,
                    boxUid = "",
                    boxName = "",
                    expression = req.expression,
                    valueKind = "error",
                    message = "Expression is empty."
                )
            }

            val ref = refResolver(req.target, "code")
            if (ref.document != docName) {
                return@evaluateKotlinExpression EvaluateKotlinExpressionResult(
                    success = false,
                    target = req.target,
                    boxUid = ref.uid,
                    boxName = "",
                    expression = expression,
                    valueKind = "error",
                    message = "Unknown document '${ref.document}'."
                )
            }
            val target = boxByIdOrNull(ref.uid)
                ?: return@evaluateKotlinExpression EvaluateKotlinExpressionResult(
                    success = false,
                    target = req.target,
                    boxUid = ref.uid,
                    boxName = "",
                    expression = expression,
                    valueKind = "error",
                    message = "Unknown box '${ref.uid}'."
                )

            lprintln("info,ai4", "Evaluating Kotlin expression for ${target.id}")
            val diagnostics = mutableListOf<CompileDiagnostic>()
            var resultValue: ResultValue? = null

            runCatching {
                runBlocking {
                    Box.withBoxContext(target) {
                        val prepared = target.ki.compileSnippet(
                            expression,
                            implicits = listOf(target),
                            onCompileError = { list ->
                                diagnostics += list.map(::diagnosticToCompileDiagnostic)
                            }
                        )
                        if (prepared != null) {
                            resultValue = withContext(Runloop.runLoop.main) {
                                prepared.eval(
                                    updateContext = false,
                                    implicits = listOf(target),
                                    onEvalError = { list ->
                                        diagnostics += list.map(::diagnosticToCompileDiagnostic)
                                    },
                                    onEvalException = { throwable ->
                                        diagnostics += CompileDiagnostic(
                                            severity = "ERROR",
                                            message = evaluationFailureMessage(throwable)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }.onFailure { throwable ->
                diagnostics += CompileDiagnostic(
                    severity = "ERROR",
                    message = evaluationFailureMessage(throwable)
                )
            }

            val targetRef = fileRefFor(docName, target.id, ref.property)
            when (val result = resultValue) {
                is ResultValue.Value -> {
                    val value = result.value
                    val kind = if (value == null) "null" else if (primitiveKind(value).isNotBlank()) "primitive" else "object"
                    val stringValue = clipToolText(safeString(value), req.maxChars)
                    val html = if (req.renderHtml) {
                        clipToolText(
                            runCatching { value.h }
                                .getOrElse { throwable ->
                                    "<pre>.h visualization failed: ${safeString(throwable.message ?: throwable::class.java.simpleName)}</pre>"
                                },
                            req.maxChars
                        )
                    } else ""
                    EvaluateKotlinExpressionResult(
                        success = true,
                        target = targetRef,
                        boxUid = target.id,
                        boxName = boxLabel(target),
                        expression = expression,
                        valueKind = kind,
                        type = runCatching { shortenType(result.type) }.getOrDefault(runtimeTypeName(value)),
                        runtimeType = runtimeTypeName(value),
                        primitiveValue = primitiveToolValue(value, req.maxChars),
                        primitiveKind = primitiveKind(value),
                        stringValue = stringValue,
                        html = html,
                        diagnostics = diagnostics,
                        message = "Expression evaluated."
                    )
                }

                is ResultValue.Unit -> EvaluateKotlinExpressionResult(
                    success = true,
                    target = targetRef,
                    boxUid = target.id,
                    boxName = boxLabel(target),
                    expression = expression,
                    valueKind = "unit",
                    type = "Unit",
                    runtimeType = "Unit",
                    stringValue = "Unit",
                    diagnostics = diagnostics,
                    message = "Expression evaluated to Unit."
                )

                is ResultValue.NotEvaluated -> EvaluateKotlinExpressionResult(
                    success = false,
                    target = targetRef,
                    boxUid = target.id,
                    boxName = boxLabel(target),
                    expression = expression,
                    valueKind = "not_evaluated",
                    diagnostics = diagnostics,
                    message = "Expression was not evaluated."
                )

                is ResultValue.Error -> EvaluateKotlinExpressionResult(
                    success = false,
                    target = targetRef,
                    boxUid = target.id,
                    boxName = boxLabel(target),
                    expression = expression,
                    valueKind = "error",
                    diagnostics = diagnostics,
                    message = result.error.message ?: result.error::class.java.name
                )

                null -> EvaluateKotlinExpressionResult(
                    success = false,
                    target = targetRef,
                    boxUid = target.id,
                    boxName = boxLabel(target),
                    expression = expression,
                    valueKind = "error",
                    diagnostics = diagnostics,
                    // The reason goes in the message: it is what the chat's tool disclosure shows (2026-10-22, the
                    // disclosure said only "Expression failed." for a NoClassDefFoundError).
                    message = if (diagnostics.isEmpty()) "Expression did not produce a result."
                        else "Expression failed: " + diagnostics.joinToString("; ") { it.message }.take(400)
                )
            }
        }

    val compileKotlin: (CompileKotlinRequest) -> CompileKotlinResult = compileKotlin@{ req ->
        val ref = refResolver(req.file, "code")
        if (ref.document != docName) {
            return@compileKotlin CompileKotlinResult(
                success = false,
                file = req.file,
                message = "Unknown document '${ref.document}'. Name the box instead (its name or uid), or use " +
                    "this document's ref form afield://$docName/<box uid>/code."
            )
        }
        if (ref.property != "code") {
            return@compileKotlin CompileKotlinResult(
                success = false,
                file = fileRefFor(docName, ref.uid, ref.property),
                message = "CompileKotlin only supports the code property; got '${ref.property}'."
            )
        }
        val target = boxByIdOrNull(ref.uid)
            ?: return@compileKotlin CompileKotlinResult(
                success = false,
                file = fileRefFor(docName, ref.uid, ref.property),
                message = "Unknown box '${ref.uid}'. Give `file` as the box's name or uid, or as afield://$docName/<box uid>/code."
            )
        // A blank `source` means "the box's code", not "compile nothing": on 2026-10-28 a local model passed
        // source="" and got success with no diagnostics for a box that did not compile, then believed it.
        val explicit = req.source?.takeIf { it.isNotBlank() }
        val source = stagedOrCurrentSource(target, ref.property, explicit)
            ?: return@compileKotlin CompileKotlinResult(
                success = false,
                file = fileRefFor(docName, target.id, ref.property),
                message = "No Kotlin source is available for ${target.id}/${ref.property}."
            )

        lprintln("info,ai4", "Compiling Kotlin for ${target.id}")

        val diagnostics = mutableListOf<CompileDiagnostic>()
        val before = setupSnapshot(target)
        var snippetsCompiled = 0
        var failed = false

        runCatching {
            runBlocking {
                Box.withBoxContext(target) {
                    val lines = source.trimEnd().lines()
                    val breaks = afield.runtime.macros.fragmentBreakIndices(lines)

                    var at = 0
                    var lineCounter = 0
                    for (breakIndex in breaks) {
                        val snippetSource = lines.subList(at, breakIndex).joinToString("\n")
                        val expanded = if (KotlinEngineConfig.offloadCompilation) {
                            withContext(target.ki.compilationDispatcher) { target.ki.applyMacros(target, snippetSource) }
                        } else {
                            target.ki.applyMacros(target, snippetSource)
                        }
                        val compiledSource = expanded.split("\n").joinToString("\n") { line ->
                            lineCounter++
                            line.replace("__line__", "${lineCounter - 1}")
                        }

                        if (req.runSetupBlocks) {
                            val setupCompileError: (List<ScriptDiagnostic>) -> Unit = { list ->
                                diagnostics += list.map(::diagnosticToCompileDiagnostic)
                            }
                            val setupEvalError: (List<ScriptDiagnostic>) -> Unit = { list ->
                                diagnostics += list.map(::diagnosticToCompileDiagnostic)
                            }
                            val setupEvalException: (Throwable) -> Unit = { throwable ->
                                diagnostics += CompileDiagnostic(
                                    severity = "ERROR",
                                    message = "Setup block exception: ${throwable.message ?: throwable::class.java.name}"
                                )
                            }
                            withContext(Runloop.runLoop.main) {
                                checkPreambleAndExecute(target, setupCompileError, setupEvalError, setupEvalException)
                                checkIntroductionAndExecute(target, setupCompileError, setupEvalError, setupEvalException)
                                checkAtticAndExecute(target, setupCompileError, setupEvalError, setupEvalException)
                            }
                        }

                        val prepared = target.ki.compileSnippet(
                            compiledSource,
                            implicits = listOf(target),
                            onCompileError = { list ->
                                diagnostics += list.map(::diagnosticToCompileDiagnostic)
                            }
                        )
                        if (prepared == null) {
                            failed = true
                            break
                        }
                        snippetsCompiled++
                        at = breakIndex
                    }
                }
            }
        }.onFailure { throwable ->
            failed = true
            diagnostics += CompileDiagnostic(
                severity = "ERROR",
                message = afield.ai.conversation.FieldStaleClasses.messageFor(throwable) ?: throwable.message ?: throwable::class.java.name
            )
        }

        val after = setupSnapshot(target)
        val hasHardDiagnostic = diagnostics.any { severity ->
            val normalized = severity.severity.uppercase()
            normalized != "DEBUG" && normalized != "INFO" && normalized != "WARNING"
        }
        // A rebuild under this Field leaves the compiler classpath it built at start pointing at rewritten classes:
        // hundreds of "Unresolved reference 'graphics'" that say one thing, so they are said once.
        val stale = afield.ai.conversation.FieldStaleClasses.summarizeMassUnresolved(diagnostics.map { it.message })
        if (stale != null) {
            lprintln("info,ai4", "compileKotlin: ${diagnostics.size} diagnostics collapsed as field-stale")
            return@compileKotlin CompileKotlinResult(
                success = false, file = fileRefFor(docName, target.id, "code"), message = stale,
                diagnostics = diagnostics.take(3), stage = afield.ai.conversation.FieldStaleClasses.STAGE,
            )
        }
        val success = !failed && !hasHardDiagnostic
        val changed = setupChanges(before, after)
        val changedNames = changed.filter { it.changed || it.cacheChanged }.joinToString(", ") { it.property }
        val message = buildString {
            append(if (success) "Kotlin compiled successfully" else "Kotlin compile failed")
            append(" for ${target.id}: ${source.length} chars of ${if (explicit != null) "the given source" else "the box's code"}; snippets=$snippetsCompiled")
            if (changedNames.isNotBlank()) append("; setup changed: $changedNames")
        }
        lprintln("info,ai4", message)

        CompileKotlinResult(
            success = success,
            file = fileRefFor(docName, target.id, "code"),
            message = message,
            diagnostics = diagnostics,
            setupChanges = changed
        )
    }
}

private const val AI4_CONNECTED_RENDER_EXAMPLE_REF = "afield://ai4-examples/connected-compute-render"

private val AI4_CONNECTED_RENDER_EXAMPLE = """
# AI4 example: connected compute box and render box

When a user asks for both particle motion and visual appearance changes, inspect the graph instead of assuming one file owns everything.

Typical layout:
- Current box: Kotlin `code` creates `computeModuleHere`, `ComputeMesh`, ping-pong buffers, and `prop<FrameBufferGroup>(outputPositions) = outData`.
- Current box: `compute` shader updates particle positions or velocity. Speed changes usually belong here, or in Kotlin params such as `m.params`.
- Connected render box: Kotlin `code` creates a graphics `moduleHere`, `Mesh`, and reads the exported positions with `m.inData = { outputPositions }`.
- Connected render box: `fragment` shader sets `uFragColor`. Color, alpha, contrast, blue/orange palette, and particle edge treatment usually belong here.

Preamble clue:
- `Box.outputPositions by Inheritance...` means `outputPositions` is a graph-relevant Field property; inspect parents/children that mention `outputPositions`.
- Common inherited setup properties can be useful for understanding how the scene is wired, but are weaker graph-discovery clues than domain-specific names like `outputPositions`.
- `Mesh.inData by BoundFromStructure...`, `ComputeMesh.params by BoundFromStructure...`, `ModulePointer.someUniform by FromUniform...`, etc. are shader binding helpers. They explain how Kotlin talks to shader push constants/uniforms, but they are not by themselves evidence that the current box owns the value.

Good workflow:
1. Call `ListContents` early and look at both the current box and graph-connected boxes.
2. Edit the compute box for motion/speed.
3. Edit the connected render box's fragment shader for color/contrast.
4. After Kotlin edits, call `CompileKotlin` on the edited `code` ref and fix errors before finalizing.
5. After shader edits, call `ReloadShaders` for each affected shader or target box. Use `visualCheck=true` when screenshot context exists, inspect the post-reload screenshot, and keep editing/reloading if the visual result is not achieved.
""".trimIndent()

fun installAi4() {
    var bridge: LlmBridge? = null
    var helpers: IdeChatHelpers? = null
    var chatBridge: LlmBridge? = null
    var chatHelpers: IdeChatHelpers? = null

    // Pick the agent engine by the /welcome provider setting. Both implement LlmBridge,
    // so IdeChatHelpers and the thread caches are provider-agnostic downstream.
    fun createIdeBridge(uiLog: LogSink): LlmBridge = afield.ai.models.createIdeBridge(uiLog)
    val threadByKey = ConcurrentHashMap<String, OpenAiIdeCodexBridge.ThreadState>()
    val chatThreadByKey = ConcurrentHashMap<String, OpenAiIdeCodexBridge.ThreadState>()
    val activeBoxChats = ConcurrentHashMap.newKeySet<String>()
    /**
     * The running turn's [AiTurnInbox] per box chat key. Its monitor also guards [activeBoxChats] wherever a
     * turn starts or ends, so a message is either queued in a live turn's inbox or starts a turn of its own.
     */
    val turnInboxes = ConcurrentHashMap<String, AiTurnInbox>()
    /** What the panels of each running box chat have been sent, by box chat key. */
    val panelStreams = ConcurrentHashMap<String, AiChatPanelStream>()
    val agentMemoryByKey = ConcurrentHashMap<String, AgentMemoryState>()
    // Box chats waiting for builds without the model; a document that loads arms the waits saved with it.
    val awaits = afield.ai.agent.StudyBuildAwaits.live
    documentReadyHooks += { info ->
        info.boxes.values.forEach { AiBoxConversation.ensurePanel(it) }
        awaits.rearm(info)
    }
    /** The last turn's [ContextReport] per box (`doc\u0000uid`), for `/context`. Metadata only, never the text. */
    val lastContextByBox = ConcurrentHashMap<String, ContextReport>()
    var bridgeRevision = aiProviderConfigRevision()

    fun invalidateBridgesAfterSettingsChange() {
        val revision = aiProviderConfigRevision()
        if (revision == bridgeRevision) return
        bridge = null
        helpers = null
        chatBridge = null
        chatHelpers = null
        threadByKey.clear()
        chatThreadByKey.clear()
        agentMemoryByKey.clear()
        bridgeRevision = revision
        lprintln("info,ai4", "AI provider settings changed; reset provider threads; saved box conversations retained")
    }

    fun langSpecForName(name: String): LanguageSpec = when {
        name.equals("Kotlin", ignoreCase = true) -> KOTLIN_SCRIPT
        name.equals(GLSL_VERTEX.name, ignoreCase = true) -> GLSL_VERTEX
        name.equals(GLSL_FRAGMENT.name, ignoreCase = true) -> GLSL_FRAGMENT
        name.equals(GLSL_MESH.name, ignoreCase = true) -> GLSL_MESH
        name.equals(GLSL_TASK.name, ignoreCase = true) -> GLSL_TASK
        name.equals(GLSL_COMPUTE.name, ignoreCase = true) -> GLSL_COMPUTE
        name.equals(SLANG_VERTEX.name, ignoreCase = true) -> SLANG_VERTEX
        name.equals(SLANG_FRAGMENT.name, ignoreCase = true) -> SLANG_FRAGMENT
        name.equals(SLANG_MESH.name, ignoreCase = true) -> SLANG_MESH
        name.equals(SLANG_TASK.name, ignoreCase = true) -> SLANG_TASK
        name.equals(SLANG_COMPUTE.name, ignoreCase = true) -> SLANG_COMPUTE
        name.startsWith("GLSL (ray", ignoreCase = true) -> GLSL_RAY_TRACING
        name.equals(GLSL_MISS.name, ignoreCase = true) -> GLSL_MISS
        name.equals(GLSL_CLOSEST_HIT.name, ignoreCase = true) -> GLSL_CLOSEST_HIT
        name.equals(GLSL_ANY_HIT.name, ignoreCase = true) -> GLSL_ANY_HIT
        name.equals(GLSL_INTERSECTION.name, ignoreCase = true) -> GLSL_INTERSECTION
        name.equals(GLSL_CALLABLE.name, ignoreCase = true) -> GLSL_CALLABLE
        name.startsWith("Slang (ray", ignoreCase = true) -> SLANG_RAY_TRACING
        name.equals(SLANG_MISS.name, ignoreCase = true) -> SLANG_MISS
        name.equals(SLANG_CLOSEST_HIT.name, ignoreCase = true) -> SLANG_CLOSEST_HIT
        name.equals(SLANG_ANY_HIT.name, ignoreCase = true) -> SLANG_ANY_HIT
        name.equals(SLANG_INTERSECTION.name, ignoreCase = true) -> SLANG_INTERSECTION
        name.equals(SLANG_CALLABLE.name, ignoreCase = true) -> SLANG_CALLABLE
        name.equals("nano", ignoreCase = true) -> NANO_ASM
        else -> LanguageSpec(
            name = name,
            wrap = { it.trimEnd() },
            unwrap = { it.trimEnd() }
        )
    }

    fun threadFor(fileKey: String, fileText: String, cacheKey: String = fileKey, history: String = "", owner: Box? = null): OpenAiIdeCodexBridge.ThreadState =
        threadByKey[cacheKey] ?: (owner?.let { AiThreadContinuation.restore(it, bridge!!, fileKey, "edit", history) }
            ?: bridge!!.startThread(fileKey, fileText + AiBoxConversation.resumeContext(history)).also { it.lastFileText = fileText })
            .also { threadByKey[cacheKey] = it }

    fun chatThreadFor(fileKey: String, fileText: String, cacheKey: String = fileKey, history: String = "", owner: Box? = null): OpenAiIdeCodexBridge.ThreadState =
        chatThreadByKey[cacheKey] ?: (owner?.let { AiThreadContinuation.restore(it, chatBridge!!, fileKey, "general", history) }
            ?: chatBridge!!.startThread(
            fileKey,
            fileText + AiBoxConversation.resumeContext(history),
            instructions = OpenAiIdeCodexBridge.defaultChatThreadInstructions
        ).also { it.lastFileText = fileText }).also { chatThreadByKey[cacheKey] = it }

    fun provisionalKey(entry: ProvisionalEntry): String = "${entry.uid}\u0000${entry.property}"

    fun provisionalDelta(
        before: Map<String, String>,
        after: List<ProvisionalEntry>
    ): List<ProvisionalEntry> =
        after.filter { entry -> before[provisionalKey(entry)] != entry.contents }

    fun markdownFence(text: String): String =
        text.replace("```", "`\u200b``")

    fun aiPanelMarkdownForArchive(panelMarkdown: String): String {
        val lines = panelMarkdown.replace("\r\n", "\n").replace("\r", "\n").lines()
        return buildString {
            lines.forEach { line ->
                when (line.trim()) {
                    "<<you>>" -> appendLine("## User")
                    "<<ai>>" -> appendLine("## Assistant")
                    "<<progress>>", "<<progress-open>>" -> appendLine("### Progress")
                    else -> appendLine(line)
                }
            }
        }.trim()
    }

    fun buildAiProposalArchiveMarkdown(
        docPath: String,
        fileKey: String,
        exec: AiAssist,
        responseId: String,
        panelMarkdown: String,
        acceptedEntries: List<ProvisionalEntry>,
        toolTranscript: List<OpenAiIdeCodexBridge.ToolTranscriptEntry>
    ): String = buildString {
        appendLine("# AI4 Proposal Archive")
        appendLine()
        appendLine("- Document: `$docPath`")
        appendLine("- Primary file: `$fileKey`")
        appendLine("- Request kind: `${exec.kind}`")
        appendLine("- Primary property: `${exec.property}`")
        appendLine("- Start line: `${exec.startLine}`")
        appendLine("- Response id: `$responseId`")
        if (exec.extraPrompt.isNotBlank()) {
            appendLine()
            appendLine("## User Request")
            appendLine()
            appendLine(exec.extraPrompt.trim())
        }
        if (acceptedEntries.isNotEmpty()) {
            appendLine()
            appendLine("## Provisional Edits")
            appendLine()
            acceptedEntries.forEach { entry ->
                appendLine("- `${entry.uid}/${entry.property}` (${entry.contents.length} chars)")
            }
        }
        appendLine()
        appendLine("## Conversation")
        appendLine()
        appendLine(aiPanelMarkdownForArchive(panelMarkdown).ifBlank { "_No visible chat transcript was recorded._" })
        appendLine()
        appendLine("## Tool Calls")
        appendLine()
        if (toolTranscript.isEmpty()) {
            appendLine("_No tool calls were made._")
        } else {
            toolTranscript.forEachIndexed { index, tool ->
                appendLine("### ${index + 1}. ${tool.name}")
                appendLine()
                appendLine("- Call id: `${tool.callId}`")
                appendLine("- Result: ${tool.resultSummary}")
                appendLine()
                appendLine("Arguments:")
                appendLine()
                appendLine("```json")
                appendLine(markdownFence(tool.argumentsJson))
                appendLine("```")
                appendLine()
                appendLine("Result:")
                appendLine()
                appendLine("```json")
                appendLine(markdownFence(tool.resultJson))
                appendLine("```")
                appendLine()
            }
        }
    }.trim()

    fun aiSetupMessage(t: Throwable): String {
        if (t is MissingOpenAiCredentialException) return t.message ?: "AI4 needs an OpenAI Platform key."
        return "AI4 could not initialize OpenAI support: ${t.message ?: t::class.java.simpleName}"
    }

    fun currentSessionInfoOrNull(): SessionInformation? =
        runCatching { thisSessionInfo.get() }.getOrNull()

    fun documentName(): String =
        currentSessionInfoOrNull()
            ?.filename
            ?.takeIf { it.isNotBlank() }
            ?.let { File(it).name }
            ?: "global-chat"

    /**
     * Messages a turn ended without delivering (the model stopped calling tools first) become the box's next
     * turn, one request for all of them, sent through `ai-assist` as the panel sent them.
     */
    fun startFollowUpTurn(info: SessionInformation, leftovers: List<AiTurnInbox.Pending>) {
        val assist = AiTurnInbox.combined(leftovers) ?: return
        ai4Scope.launch {
            val previousInfo = thisSessionInfo.get()
            val previousSession = thisSession.get()
            thisSessionInfo.set(info)
            leftovers.lastOrNull { it.session != null }?.session?.let { thisSession.set(it) }
            try {
                handle(Message("ai-assist").payload(assist)) { }
            } catch (t: Throwable) {
                lprintln("warning,ai4", "Could not start a turn for the messages sent during the last one: ${t.message ?: t::class.java.simpleName}")
            } finally {
                if (previousInfo == null) thisSessionInfo.remove() else thisSessionInfo.set(previousInfo)
                if (previousSession == null) thisSession.remove() else thisSession.set(previousSession)
            }
        }
    }

    fun parseFileRef(raw: String, defaultProperty: String? = null): FileRef? {
        if (!raw.startsWith("afield://")) return null
        val parts = raw.removePrefix("afield://").split("/", limit = 3)
        if (parts.size == 2 && defaultProperty != null) return FileRef(parts[0], parts[1], defaultProperty)
        if (parts.size != 3) return null
        return FileRef(parts[0], parts[1], parts[2])
    }

    handlers["ai-chat-screenshot"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<AiChatScreenshotRequest>(message.payload!!)
        val sessionInfo = thisSessionInfo.get()
        val target = sessionInfo.boxes[request.uid]
        val key = "${sessionInfo.filename}\u0000${request.uid}\u0000"
        if (!activeBoxChats.add(key)) {
            reply(Message("ai-chat-screenshot").payload(AiChatScreenshotResponse(false, message = "Wait for the current AI turn before taking a chat screenshot.")))
            return@mutableSetOf Handled.yes
        }
        CoroutineScope(Runloop.miscPool.asCoroutineDispatcher()).launch {
            val response = runCatching {
                captureChatScreenshot(request, sessionInfo)
            }.getOrElse { throwable ->
                lprintln("warning,ai4", "AI chat screenshot failed: ${throwable.message}")
                AiChatScreenshotResponse(
                    success = false,
                    message = throwable.message ?: throwable::class.java.simpleName
                )
            }
            try {
                if (target != null) {
                    val entry = buildString {
                        append(AiBoxConversation.read(target).trimEnd())
                        append("\n<<you>>\n/screenshot ${request.target}\n<<ai>>\n")
                        append(response.message)
                        if (response.success) append("\n\n![screenshot](${response.dataUrl})")
                    }
                    AiBoxConversation.write(target, entry)
                }
                reply(Message("ai-chat-screenshot").payload(response))
            } finally {
                activeBoxChats.remove(key)
            }
        }
        Handled.yes
    })

    // `/context` in a box's chat: what the last turn sent besides the conversation, as a table.
    handlers["ai-chat-context"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<AiChatContextRequest>(message.payload!!)
        val info = thisSessionInfo.get()
        val key = "${info.filename}\u0000${request.uid}"
        val inbox = turnInboxes["$key\u0000"]
        if (request.action.startsWith("snapshot:")) {
            val text = runCatching { afield.ai.conversation.AiRunJournal.readSnapshot(info.filename, request.action.removePrefix("snapshot:")) }
                .getOrElse { "_Could not read snapshot: ${it.javaClass.simpleName}._" }
            reply(Message("ai-chat-context").payload(AiChatContextReply(request.uid, text)))
            return@mutableSetOf Handled.yes
        }
        if (request.action in setOf("stop", "recall")) {
            val pending = if (request.action == "stop") inbox?.stop().orEmpty() else inbox?.recall().orEmpty()
            runCatching { inbox?.onQueued?.invoke() }
            reply(Message("ai-chat-context").payload(AiChatContextReply(request.uid,
                if (request.action == "stop") "_Stop requested. Already completed edits are not undone. Queued messages returned as drafts._"
                else "_Undelivered messages returned as drafts._", pending.mapNotNull { it.assist })))
            return@mutableSetOf Handled.yes
        }
        val report = lastContextByBox[key]
        val context = report?.toMarkdown()
            ?: "_No AI turn has run in this box since Field started, or the last one sent its instructions inline " +
                "(AFIELD_AI4_EPHEMERAL_INSTRUCTIONS=off, or the OpenRouter provider)._"
        val continuation = thisSessionInfo.get()?.boxes?.get(request.uid)?.let { AiThreadContinuation.diagnostics(it) }.orEmpty()
        val events = afield.ai.conversation.AiRunJournal.inspect(info.filename, request.uid)
        val pending = inbox?.queued().orEmpty()
        val queue = "**Pending input:** ${pending.count { !it.followUp }} corrections, ${pending.count { it.followUp }} follow-ups. " +
            "Use Recall queued to edit undelivered input. Queues are in memory; they do not survive a restart."
        val markdown = listOf(context, continuation, queue, events).filter { it.isNotBlank() }.joinToString("\n\n")
        reply(Message("ai-chat-context").payload(AiChatContextReply(request.uid, markdown)))
        Handled.yes
    })

    // Inline continuations for chat drafts and canvas Markdown. The box is
    // read here, on the handler's thread; only the model call runs on ai4Scope.
    fun suggestionHandler(suggestionName: String): Handler = { message, reply ->
        val request = Json.decodeFromJsonElement<AiChatSuggestRequest>(message.payload!!)
        fun answer(suggestion: String = "", disabled: Boolean = false, error: String? = null) =
            reply(Message(suggestionName).payload(AiChatSuggestReply(request.uid, request.seq, request.draft, suggestion, disabled, error)))
        val target = thisSessionInfo.get()?.boxes?.get(request.uid)
        when {
            !afield.ai.completion.Ai4ChatAutocomplete.enabled() -> answer(disabled = true)
            target == null || request.draft.isBlank() -> answer()
            suggestionName == "ai-text-frame-suggest" && target.getPropertyRaw("box_kind") != "text-frame" -> answer()
            else -> {
                val boxName = target.name
                val code = target.getPropertyRaw(request.property, "") as? String ?: ""
                val history = if (suggestionName == "ai-chat-suggest") AiBoxConversation.read(target) else ""
                ai4Scope.launch {
                    val suggestion = runCatching {
                        if (suggestionName == "ai-text-frame-suggest")
                            afield.ai.completion.Ai4ChatAutocomplete.completeTextFrame(boxName, code, request.draft)
                        else afield.ai.completion.Ai4ChatAutocomplete.complete(boxName, request.property, code, history, request.draft)
                    }
                    suggestion.onFailure { lprintln("info,ai_completions", "chat autocomplete failed: ${it.javaClass.simpleName}: ${it.message}") }
                    answer(suggestion.getOrDefault(""), error = suggestion.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName })
                }
            }
        }
        Handled.yes
    }
    handlers["ai-chat-suggest"] = mutableSetOf(suggestionHandler("ai-chat-suggest"))
    handlers["ai-text-frame-suggest"] = mutableSetOf(suggestionHandler("ai-text-frame-suggest"))

    // After a rewind, and only when the person says so: undo the document edits the abandoned turns made
    // (by their OperationTranscript origin, strictly — an edit changed since is skipped, not overwritten)
    // and delete the boxes they created.
    handlers["ai-chat-rewind-world"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<AiChatRewindWorldRequest>(message.payload!!)
        val info = thisSessionInfo.get()
        val target = info.boxes[request.uid]
        if (target == null) {
            reply(Message("ai-chat-rewind-world").payload(AiChatRewindWorldReply(request.uid, "Box no longer exists.", false)))
            return@mutableSetOf Handled.yes
        }
        val nodes = AiSessionTree.nodesInOrder(target, request.turns)
        val origins = nodes.mapNotNull { AiSessionTree.opOf(it)?.third?.takeIf { o -> o.isNotBlank() } }.toSet()
        val undone = OperationTranscript.undoOrigins(info.filename, origins)
        // Only boxes exactly as those turns left them: one a person has since edited, moved or wired stays.
        val plan = AiWorldUndo.plan(nodes, info.boxes)
        // Through the graph host, as the agent's own DeleteBox goes: the delete action needs this document as
        // its session, which a bare Runloop dispatch did not give it, so the boxes were reported deleted and kept.
        val host = afield.ai.agent.LiveFieldGraphHost
        host.onOwner(info) { plan.delete.forEach { box -> host.delete(info, box) } }
        val text = buildString {
            append(undone.message)
            if (plan.delete.isNotEmpty()) append(" Deleted ${plan.delete.size} box(es) those turns created: ${plan.delete.joinToString { it.name.ifBlank { it.id } }}.")
            if (plan.keep.isNotEmpty()) append(" Kept ${plan.keep.size} they created: " +
                plan.keep.joinToString { (box, why) -> "${box.name.ifBlank { box.id }} ($why)" } + ".")
            append(" Box deletions and provisional edits accepted since are not undone.")
        }
        reply(Message("ai-chat-rewind-world").payload(AiChatRewindWorldReply(request.uid, text, undone.success)))
        Handled.yes
    })

    // A slash command the panel does not know: an agentExtension { command(...) } in this document may.
    // `__help` lists them, for /help.
    handlers["ai-chat-command"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<AiChatCommandRequest>(message.payload!!)
        val target = thisSessionInfo.get().boxes[request.uid]
        val payload = when {
            target == null -> AiChatCommandReply(request.uid, false, "")
            request.name == "__help" -> AgentExtensionRegistry.commandHelp(target).let { lines ->
                AiChatCommandReply(request.uid, lines.isNotEmpty(), if (lines.isEmpty()) "" else "**From this document's agent extensions**\n" + lines.joinToString("\n"))
            }
            else -> AgentExtensionRegistry.runCommand(target, request.name, request.args)
                ?.let { AiChatCommandReply(request.uid, true, it) } ?: AiChatCommandReply(request.uid, false, "")
        }
        reply(Message("ai-chat-command").payload(payload))
        Handled.yes
    })

    handlers["ai-state-tree"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<StateTreeRequest>(message.payload!!)
        val info = thisSessionInfo.get()
        reply(Message("ai-state-tree").payload(StateTreeBrowser.read(info.boxes.values + info.root, request)))
        Handled.yes
    })

    handlers["ai-chat-history"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<AiBoxChatRequest>(message.payload!!)
        val info = thisSessionInfo.get()
        val target = info.boxes[request.uid] ?: info.root.takeIf { request.uid == it.id }
        if (target == null) {
            reply(Message("ai-chat-history").payload(AiBoxChatReply(request.uid, "", "Box no longer exists.")))
            return@mutableSetOf Handled.yes
        }
        val key = "${thisSessionInfo.get().filename}\u0000${target.id}\u0000"
        // Whether a turn runs, and what a suspended one waits for, so a client never reads them from refusal text.
        fun AiBoxChatReply.withState() = copy(running = key in activeBoxChats, suspendedOn = awaits.suspensionOf(info, target))
        val busy = request.clear && key in activeBoxChats
        if (key !in activeBoxChats) AiBoxConversation.recoverInterrupted(target)
        if (request.stopWaiting) {
            val stopped = awaits.cancel(info, target)
            // Panels showing the waiting row open get the saved transcript, where it is closed.
            send(Message("set-output").payload(Set_output(target.id, "outputarea", "ai-chat", AiBoxConversation.read(target))))
            val n = stopped?.jobs?.size ?: 0
            reply(Message("ai-chat-history").payload(AiBoxChatReply(request.uid, AiBoxConversation.read(target),
                message = if (stopped == null) "_This chat is not waiting for any builds._"
                    else "_Stopped waiting for ${if (n == 1) "1 build" else "$n builds"}; ${if (n == 1) "it keeps" else "they keep"} running._").withState()))
            return@mutableSetOf Handled.yes
        }
        val navigating = request.rewindTo >= 0 || request.switchTo >= 0 || request.switchToState.isNotEmpty()
        if (navigating || request.listBranches) {
            if (key in activeBoxChats) {
                reply(Message("ai-chat-history").payload(AiBoxChatReply(request.uid, AiBoxConversation.read(target),
                    "Wait for the current AI turn before rewinding or switching branches.").withState()))
                return@mutableSetOf Handled.yes
            }
            val replyPayload = runCatching {
                if (request.listBranches) {
                    AiBoxChatReply(request.uid, awaits.shown(info, target, AiBoxConversation.read(target)), message = AiSessionTree.branches(target))
                } else {
                    // The states the conversation last left, for the restore below to tell its own changes from anyone else's.
                    val expectedStates = AiSessionTree.lastKnownStates(target)
                    val moved = if (request.rewindTo >= 0) AiSessionTree.rewind(target, request.rewindTo, request.expectedText)
                        else if (request.switchToState.isNotEmpty()) AiSessionTree.switchToState(target, request.switchToState)
                        else AiSessionTree.switchTo(target, request.switchTo)
                    // The turn that waited for builds is no longer the conversation's last; its wait ends with it.
                    awaits.cancel(info, target)
                    // Branch state: provider threads are rebuilt from the new head's transcript, and agent memory
                    // is the memory of the turn the head now ends with.
                    threadByKey.keys.removeIf { it.startsWith(key) }
                    chatThreadByKey.keys.removeIf { it.startsWith(key) }
                    agentMemoryByKey.keys.removeIf { it.startsWith(key) }
                    moved.restoredMemory?.let { snap -> agentMemoryByKey[key + "code"] = AgentMemoryState().also { it.restore(snap) } }
                    lastContextByBox.remove("${info.filename}\u0000${target.id}")
                    // An extension's own world (a canvas, a simulation) follows the conversation too, unless
                    // something else changed it since; then its onConflict decides, and the reply says so.
                    val restore = AgentExtensionRegistry.restoreBranchStates(target, moved.branchStates, expectedStates)
                    AiSessionTree.noteStates(target, restore.effective)
                    send(Message("set-output").payload(Set_output(target.id, "outputarea", "ai-chat", moved.markdown)))
                    val origins = moved.abandoned.mapNotNull { AiSessionTree.opOf(it)?.third?.takeIf { o -> o.isNotBlank() } }.toSet()
                    AiBoxChatReply(request.uid, moved.markdown, userText = moved.userText,
                        message = restore.notes.joinToString("\n\n"),
                        abandonedTurns = moved.abandoned.map { (it["id"] as kotlinx.serialization.json.JsonPrimitive).content },
                        undoableEdits = OperationTranscript.countOrigins(info.filename, origins),
                        undoableBoxes = moved.abandoned.sumOf { AiSessionTree.createdBoxesOf(it).size })
                }
            }.getOrElse { AiBoxChatReply(request.uid, AiBoxConversation.read(target), it.message ?: it::class.java.simpleName) }
            reply(Message("ai-chat-history").payload(replyPayload.withState()))
            return@mutableSetOf Handled.yes
        }
        if (request.clear && !busy) {
            awaits.cancel(info, target)
            AiBoxConversation.write(target, "")
            AiSessionTree.clear(target)
            threadByKey.keys.removeIf { it.startsWith(key) }
            chatThreadByKey.keys.removeIf { it.startsWith(key) }
            agentMemoryByKey.keys.removeIf { it.startsWith(key) }
            send(Message("set-output").payload(Set_output(target.id, "outputarea", "ai-chat", "")))
        }
        // A running turn's panels are ahead of the saved transcript: answer with what they show, and its number.
        val streaming = panelStreams[key]?.snapshot()
        if (streaming != null && !request.clear) {
            reply(Message("ai-chat-history").payload(AiBoxChatReply(request.uid, streaming.first, live = streaming.second).withState()))
            return@mutableSetOf Handled.yes
        }
        // A panel opened mid-turn shows what is waiting for that turn too; the saved transcript never holds it.
        val queued = turnInboxes[key]?.queuedMarkdown().orEmpty()
        val shown = awaits.shown(info, target, AiBoxConversation.read(target)).let { if (queued.isEmpty()) it else it.trimEnd() + "\n" + queued }
        reply(Message("ai-chat-history").payload(AiBoxChatReply(
            request.uid, shown, if (busy) "Wait for the current AI turn before clearing." else ""
        ).withState()))
        Handled.yes
    })

    // Structured conversation operations use the same session/box access boundary as ai-chat-history.
    handlers["ai-garden"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<afield.ai.conversation.GardenRequest>(message.payload!!)
        val info = thisSessionInfo.get()
        val target = info.boxes[request.uid]
        val key = "${info.filename}\u0000${request.uid}\u0000"
        val result = runCatching {
            require(target != null) { "Choose an existing box." }
            when (request.action) {
                "initialize" -> AiConversationGarden.initialize(target)
                "read" -> if (key !in activeBoxChats) AiConversationGarden.recover(target) else AiConversationGarden.read(target)
                "enqueue" -> AiConversationGarden.enqueue(target, request.prompt, request.anchor, request.property, request.anchorText, request.wholeDocument).first
                "delete" -> AiConversationGarden.deleteBranch(target, request.node)
                "move" -> AiConversationGarden.moveBranch(target, request.node, request.anchor, request.beforeNode)
                "run" -> {
                    check(key !in activeBoxChats) { "This box has an agent running. The reply remains queued." }
                    val node = AiConversationGarden.read(target).nodes.single { it.id == request.node }
                    require(node.status == "queued") { "This reply is ${node.status}; reply to it to continue." }
                    handle(Message("ai-assist").payload(AiAssist(uid = target.id,
                        prompt = (target.getPropertyRaw(node.property) as? String).orEmpty(), extraPrompt = node.prompt,
                        property = node.property, kind = "general", gardenNode = node.id))) { }
                    val garden = AiConversationGarden.read(target)
                    check(garden.nodes.single { it.id == node.id }.status != "queued") { "Agent did not start. Check AI4 setup and try Play again." }
                    garden
                }
                else -> error("Unknown garden operation.")
            }
        }
        val resultGarden = result.getOrNull()
        reply(Message("ai-garden").payload(afield.ai.conversation.GardenReply(request.uid,
            resultGarden?.takeUnless { request.action == "read" && it.revision == request.knownRevision }?.let { AiConversationGarden.forDisplay(target!!, it) },
            error = result.exceptionOrNull()?.message.orEmpty(), busy = key in activeBoxChats)))
        Handled.yes
    })

    VoiceTranscriber.install()

    handlers["ai-assist"] = mutableSetOf({ message, _ ->
        invalidateBridgesAfterSettingsChange()
        val exec = Json.decodeFromJsonElement<AiAssist>(message.payload!!)
        val box = box(exec.uid)
        val gardenNode = exec.gardenNode.takeIf { it.isNotBlank() }
        if (gardenNode != null) {
            val node = AiConversationGarden.read(box).nodes.singleOrNull { it.id == gardenNode }
            if (exec.kind != "general" || node?.status != "queued" || node.prompt != exec.extraPrompt || node.property != exec.property) {
                notify("Garden reply is no longer queued or its request changed.", "AI4")
                return@mutableSetOf Handled.yes
            }
        }

        if (bridge == null) {
            val uiLog = NotifyLog()
            try {
                bridge = createIdeBridge(uiLog)
                helpers = IdeChatHelpers(bridge!!, log = uiLog)
                lprintln("info,ai4", "Initializing AI support v4")
            } catch (t: Throwable) {
                val messageText = aiSetupMessage(t)
                lprintln("warning,ai4", messageText)
                notify(messageText, "AI4 setup")
                return@mutableSetOf Handled.yes
            }
        }

        if (chatBridge == null) {
            val uiLog = NotifyLog()
            try {
                chatBridge = createIdeBridge(uiLog)
                chatHelpers = IdeChatHelpers(chatBridge!!, log = uiLog)
            } catch (t: Throwable) {
                val messageText = aiSetupMessage(t)
                lprintln("warning,ai4", messageText)
                notify(messageText, "AI4 setup")
                return@mutableSetOf Handled.yes
            }
        }

        val sessionInfo = thisSessionInfo.get()
        if (sessionInfo == null) {
            notify("AI4 unavailable: no active session context.", "AI4")
            return@mutableSetOf Handled.yes
        }

        val langName = languageNameForProperty(box, exec.property)
        val lang = langSpecForName(langName)
        val docName = File(sessionInfo.filename).name
        val docPath = sessionInfo.filename
        val documentGuides = DocumentGuideTools.forSession(sessionInfo)
        val focus = ToolFocus(docPath, box, exec.property)
        // Document-authored tools contributed by boxes via the aiTool DSL (this request's snapshot).
        val documentAiTools = DocumentToolRegistry.toolsFor(docPath)
        // Native graph + execution tools (NewBox, RunBox, PatchBoxText, ReadBoxOutput...). The editor
        // kinds' reply rewrites this box's property, so their tools refuse to write it; the general
        // chat's reply is prose, so nothing is reply-owned there.
        // This turn's edits are recorded under its own origin, so rewinding it can undo exactly them.
        val turnOrigin = "ai4:" + java.util.UUID.randomUUID().toString().take(8)
        val replyGraph = afield.ai.agent.FieldGraphTools.forTurn(sessionInfo, box, exec.property, origin = turnOrigin)
        val chatGraph = afield.ai.agent.FieldGraphTools.forTurn(sessionInfo, origin = turnOrigin)
        val escapedDocPath = Regex.escape(docPath)
        val fileKey = fileRefFor(docName, exec.uid, exec.property)
        val boxChatKey = "$docPath\u0000${box.id}\u0000"
        val conversationKey = boxChatKey + exec.property + (gardenNode?.let { "\u0000garden:$it" } ?: "")
        // The garden renders only this run's output, while the model receives its frozen ancestry.
        var gardenHistory = ""
        fun history() = if (gardenNode == null) AiBoxConversation.read(box) else gardenHistory
        fun saveHistory(text: String) {
            if (gardenNode == null) AiBoxConversation.write(box, text)
            else {
                gardenHistory = text
                AiConversationGarden.update(box, gardenNode, text)
            }
        }
        if (gardenNode != null) {
            chatGraph.gardenOwner = box
            chatGraph.onTextEdit = { target, property, before, after ->
                AiConversationGarden.edit(box, gardenNode, target, property, before, after)
            }
        }
        val textProperties = linkedSetOf(
            "contents", "notes", "textFrame",
            "code",
            "vertex",
            "fragment",
            "vertex_fragment",
            "mesh",
            "task",
            "compute",
            "raygen",
            "miss",
            "closesthit",
            "anyhit",
            "intersection",
            "callable",
            "vertex_s",
            "fragment_s",
            "mesh_s",
            "task_s",
            "compute_s",
            "raygen_s",
            "miss_s",
            "closesthit_s",
            "anyhit_s",
            "intersection_s",
            "callable_s"
        ).apply {
            if (exec.property.isNotBlank()) add(exec.property)
        }

        fun languageNameForBoxProperty(target: Box, property: String): String = when (property) {
            "code" -> target.ke.languageName
            "vertex" -> "GLSL (vertex)"
            "fragment" -> "GLSL (fragment)"
            "vertex_fragment" -> "Slang (vertex+fragment)"
            "compute" -> "GLSL (compute)"
            "mesh" -> "GLSL (mesh)"
            "task" -> "GLSL (task)"
            "raygen" -> "GLSL (ray generation)"
            "miss" -> "GLSL (miss)"
            "closesthit" -> "GLSL (closest hit)"
            "anyhit" -> "GLSL (any hit)"
            "intersection" -> "GLSL (intersection)"
            "callable" -> "GLSL (callable)"
            "vertex_s" -> "Slang (vertex)"
            "fragment_s" -> "Slang (fragment)"
            "compute_s" -> "Slang (compute)"
            "mesh_s" -> "Slang (mesh)"
            "task_s" -> "Slang (task)"
            "raygen_s" -> "Slang (ray generation)"
            "miss_s" -> "Slang (miss)"
            "closesthit_s" -> "Slang (closest hit)"
            "anyhit_s" -> "Slang (any hit)"
            "intersection_s" -> "Slang (intersection)"
            "callable_s" -> "Slang (callable)"
            "customization", "remote_js" -> "JavaScript"
            "metadata", "textFrame" -> "YAML"
            "notes" -> "Markdown"
            "contents" -> if (target.getPropertyRaw("box_kind") == "text-frame") "Markdown" else (target.getPropertyRaw("contents_language") as? String ?: "text")
            else -> languageNameForProperty(target, property)
        }

        fun boxByIdOrNull(uid: String): Box? =
            if (uid == sessionInfo.root.id) sessionInfo.root else sessionInfo.boxes[uid]

        fun textPropertyContents(target: Box, property: String): String? =
            (target.getPropertyRaw(property) as? String)?.takeIf { it.isNotBlank() }

        /**
         * Resolve what a model called a box to a box: uid, then exact label, then label ignoring case,
         * then a unique substring of a label.
         *
         * The uid tier can be `firstOrNull` because uids are unique. The two *label* tiers cannot, and
         * were `firstOrNull` until 2026-08-17: two boxes named `render` and an agent asking for `render`
         * got whichever one the document's map iterated first, silently. They go through
         * [uniqueBoxOrRefuse], which throws [AmbiguousBoxNameException] instead of picking.
         *
         * Exactness still disambiguates, and that ordering is why the tiers are worth keeping separate:
         * boxes `Foo` and `foo` are not ambiguous for `foo`, because tier 2 resolves it before the
         * case-insensitive tier ever sees both.
         *
         * The loose substring tier deliberately stays `singleOrNull` — silent `null`, no refusal. It is
         * a *guess*, not a claim about identity: several labels containing `ren` is the normal state of
         * a document, not a naming collision an author should be told to fix, and callers already
         * handle "no match".
         */
        fun resolveBoxByChatName(rawName: String): Box? {
            val requested = rawName.trim()
            if (requested.isBlank()) return null
            val boxes = (listOf(sessionInfo.root) + sessionInfo.boxes.values)
                .distinctBy { it.id }
            boxes.firstOrNull { it.id == requested }?.let { return it }
            uniqueBoxOrRefuse(requested, boxes.filter { boxLabel(it) == requested })?.let { return it }
            uniqueBoxOrRefuse(
                requested,
                boxes.filter { boxLabel(it).equals(requested, ignoreCase = true) }
            )?.let { return it }
            val partial = boxes.filter { boxLabel(it).contains(requested, ignoreCase = true) }
            return partial.singleOrNull()
        }

        /**
         * Ambiguity is swallowed here, and only here: this feeds [expandBoxSlashRefs], which rewrites
         * `/box name` inside **prose the human typed**. Throwing out of a regex replacement would abort
         * the whole chat turn over a phrase in a sentence. A `null` leaves the `/box render` text
         * standing unexpanded, which is what an unknown name has always done and is visible to both
         * the model and the author. Every *tool* target goes through [requestedRefOrCurrent] instead,
         * which lets the refusal through.
         */
        fun boxChatRef(rawName: String, rawProperty: String?): String? {
            val target = try {
                resolveBoxByChatName(rawName)
            } catch (ambiguous: AmbiguousBoxNameException) {
                null
            } ?: return null
            val property = rawProperty?.trim()?.takeIf { it.isNotBlank() } ?: "code"
            return fileRefFor(docName, target.id, property)
        }

        fun expandBoxSlashRefs(text: String): String {
            if (!text.contains("/box")) return text
            var expanded = text
            val quoted = Regex("""/box\s+"([^"]+)"(?:/([A-Za-z0-9_-]+))?""")
            expanded = quoted.replace(expanded) { match ->
                boxChatRef(match.groupValues[1], match.groupValues.getOrNull(2)) ?: match.value
            }
            val unquotedWithProperty = Regex("""/box\s+([^/\n]+?)/([A-Za-z0-9_-]+)""")
            expanded = unquotedWithProperty.replace(expanded) { match ->
                boxChatRef(match.groupValues[1], match.groupValues[2]) ?: match.value
            }
            val unquotedAtEnd = Regex("""/box\s+([^/\n]+?)\s*$""")
            expanded = unquotedAtEnd.replace(expanded) { match ->
                boxChatRef(match.groupValues[1], "code") ?: match.value
            }
            return expanded
        }

        val expandedExtraPrompt = expandBoxSlashRefs(exec.extraPrompt)
        // What the model reads. A push-to-talk prompt is a Whisper transcript, so the model is told to
        // read it for intent and repair misheard identifiers from context ("from context" is
        // `fromContext`); the chat history keeps the transcript as spoken.
        val modelUserPrompt = if (exec.dictated && expandedExtraPrompt.isNotBlank()) {
            "[Dictated by voice: this is a speech-to-text transcript and may contain recognition " +
                "errors. Read it for what was meant, using the code and conversation to correct " +
                "misheard identifiers, names and symbols. If a correction changes what you would do, " +
                "say which reading you took.]\n\n" + expandedExtraPrompt
        } else expandedExtraPrompt

        // Sent from the panel while this box's turn runs: give it to that turn (AiTurnInbox), never refuse it.
        fun queueForRunningTurn(): Boolean {
            if (gardenNode != null || !exec.queueIfBusy || exec.kind != "general") return false
            val shown = (listOf(expandedExtraPrompt.trim()) + exec.images.map { "![attachment]($it)" })
                .filter { it.isNotBlank() }.joinToString("\n\n")
            val pending = AiTurnInbox.Pending(shown, modelUserPrompt, exec.images, exec, thisSession.get(),
                fromField = exec.continuationId.isNotBlank(), followUp = exec.delivery == "follow-up")
            if (AiConversationGarden.read(box).nodes.any { it.status == "running" }) return false
            val inbox = synchronized(turnInboxes) { turnInboxes[boxChatKey]?.takeIf { it.offer(pending) } } ?: return false
            afield.ai.agent.StudyBuildAwaits.accepted(exec.continuationId)
            inbox.onQueued?.invoke()
            return true
        }
        if (boxChatKey in activeBoxChats && queueForRunningTurn()) return@mutableSetOf Handled.yes

        val agentMemory = agentMemoryByKey.computeIfAbsent(conversationKey) { AgentMemoryState() }

        val preamblePropertyRegex =
            Regex("""(?:var|val)\s+([A-Za-z0-9_.$]+)\.([A-Za-z_][A-Za-z0-9_]*)\s+by\s+([A-Za-z0-9_.$]+)(?:\s*<\s*([^>\n]+)\s*>)?""")

        fun preambleText(target: Box): String =
            (listOf("preamble", "_preamble")
                .mapNotNull { property -> target.getPropertyRaw(property) as? String }
                + listOfNotNull(runCatching { gatherPreambleUpwards(target) }.getOrNull()))
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString("\n")

        fun preambleHintsForBox(target: Box, relation: String): List<PreamblePropertyHint> =
            preamblePropertyRegex.findAll(preambleText(target)).map { match ->
                val receiver = match.groupValues[1]
                val property = match.groupValues[2]
                val delegate = match.groupValues[3].substringAfterLast('.')
                PreamblePropertyHint(
                    property = property,
                    receiver = receiver,
                    delegate = delegate,
                    type = match.groupValues.getOrNull(4).orEmpty(),
                    boxUid = target.id,
                    boxName = boxLabel(target),
                    relation = relation,
                    graphRelevant = receiver == "Box" && delegate.startsWith("Inheritance")
                )
            }.distinctBy { "${it.receiver}.${it.property}:${it.delegate}:${it.boxUid}" }.toList()

        fun inheritedBoxPropertyNames(target: Box): Set<String> =
            preambleHintsForBox(target, "current")
                .filter { it.graphRelevant }
                .map { it.property }
                .toSet()

        fun textForGraphCueSearch(target: Box): String =
            textProperties.mapNotNull { textPropertyContents(target, it) }.joinToString("\n") + "\n" + preambleText(target)

        data class RelatedBox(val box: Box, val relation: String)

        fun graphNeighborBoxes(target: Box): List<RelatedBox> {
            val seen = linkedMapOf<String, RelatedBox>()
            fun add(candidate: Box?, relation: String) {
                if (candidate == null) return
                if (candidate.id == target.id || candidate.id == "root") return
                val existing = seen[candidate.id]
                if (existing == null) {
                    seen[candidate.id] = RelatedBox(candidate, relation)
                } else if (!existing.relation.contains(relation)) {
                    seen[candidate.id] = RelatedBox(candidate, "${existing.relation}; $relation")
                }
            }
            target.parents.forEach { add(it, "connected parent of ${boxLabel(target)}") }
            target.children.forEach { add(it, "connected child of ${boxLabel(target)}") }
            sessionInfo.boxes.values.forEach { candidate ->
                if (candidate.parents.any { it.id == target.id }) add(candidate, "connected child of ${boxLabel(target)}")
                if (candidate.children.any { it.id == target.id }) add(candidate, "connected parent of ${boxLabel(target)}")
            }

            val inheritedNames = inheritedBoxPropertyNames(target)
            if (inheritedNames.isNotEmpty()) {
                sessionInfo.boxes.values.forEach { candidate ->
                    if (candidate.id == target.id || candidate.id == "root") return@forEach
                    val candidateText = textForGraphCueSearch(candidate)
                    val matches = inheritedNames
                        .filter { name -> Regex("""\b${Regex.escape(name)}\b""").containsMatchIn(candidateText) }
                        .take(4)
                    if (matches.isNotEmpty()) {
                        add(candidate, "shares inherited Box propert${if (matches.size == 1) "y" else "ies"} ${matches.joinToString(", ")} with ${boxLabel(target)}")
                    }
                }
            }

            return seen.values.sortedBy { it.box.name.ifBlank { it.box.id } }
        }

        fun contentEntriesForBox(target: Box, relation: String): List<ListContentEntry> =
            textProperties.mapNotNull { property ->
                val content = textPropertyContents(target, property) ?: return@mapNotNull null
                ListContentEntry(
                    fileRef = fileRefFor(docName, target.id, property),
                    property = property,
                    language = languageNameForBoxProperty(target, property),
                    content = content,
                    boxUid = target.id,
                    boxName = boxLabel(target),
                    relation = relation
                )
            }

        fun preambleHintDescription(target: Box): String {
            val hints = preambleHintsForBox(target, "current")
            val inherited = hints.filter { it.graphRelevant }.map { it.property }.distinct().take(8)
            val shaderDriven = hints
                .filter { !it.graphRelevant && (it.receiver.contains("Mesh") || it.receiver.contains("Module") || it.receiver == "Structure") }
                .map { "${it.receiver}.${it.property}" }
                .distinct()
                .take(8)
            return buildString {
                if (inherited.isNotEmpty()) {
                    append(" inherited Box properties: ")
                    append(inherited.joinToString(", "))
                    append(".")
                }
                if (shaderDriven.isNotEmpty()) {
                    append(" shader binding helpers: ")
                    append(shaderDriven.joinToString(", "))
                    append(".")
                }
            }.trim()
        }

        fun languageForFilePath(path: Path): String {
            val lower = path.fileName?.toString()?.lowercase().orEmpty()
            return when {
                lower.endsWith(".kt") || lower.endsWith(".kts") -> "Kotlin"
                lower.endsWith(".glsl") || lower.endsWith(".vert") || lower.endsWith(".frag")
                    || lower.endsWith(".comp") || lower.endsWith(".mesh") || lower.endsWith(".task")
                    || lower.endsWith(".rgen") || lower.endsWith(".rmiss") || lower.endsWith(".rchit")
                    || lower.endsWith(".rahit") || lower.endsWith(".rint") || lower.endsWith(".rcall") -> "GLSL"
                lower.endsWith(".slang") -> "Slang"
                lower.endsWith(".js") || lower.endsWith(".mjs") || lower.endsWith(".cjs") -> "JavaScript"
                lower.endsWith(".ts") || lower.endsWith(".tsx") -> "TypeScript"
                lower.endsWith(".java") -> "Java"
                lower.endsWith(".py") -> "Python"
                lower.endsWith(".md") -> "Markdown"
                lower.endsWith(".yaml") || lower.endsWith(".yml") -> "YAML"
                lower.endsWith(".json") -> "JSON"
                lower.endsWith(".html") -> "HTML"
                lower.endsWith(".css") -> "CSS"
                lower.endsWith(".xml") -> "XML"
                else -> "text"
            }
        }

        val listDefinitions = {
            fun definitionsForBox(target: Box): List<DefinitionInfo> {
                val langForBox = languageNameForProperty(target, "code")
                val fileRef = fileRefFor(docName, target.id, "code")
                val vars = target.ki.context.vars.values.map { v ->
                    DefinitionInfo(
                        name = v.name,
                        type = "variable",
                        fileRef = fileRef,
                        language = langForBox
                    )
                }
                val funcs = target.ki.context.functions.values.map { f ->
                    DefinitionInfo(
                        name = f.toString(true),
                        type = "function",
                        fileRef = fileRef,
                        language = langForBox
                    )
                }
                return vars + funcs
            }

            val currentDefs = definitionsForBox(box)
            val otherDefs = sessionInfo.boxes.values
                .filter { it.id != box.id }
                .sortedBy { it.name.ifBlank { it.id } }
                .flatMap { definitionsForBox(it) }

            ListDefinitionsResult(definitions = currentDefs + otherDefs)
        }

        val listFileContents = listFileContents@{
            val relatedBoxes = graphNeighborBoxes(box)
            val entries = buildList {
                addAll(contentEntriesForBox(box, "current box (${boxLabel(box)})"))
                relatedBoxes.forEach { related ->
                    addAll(contentEntriesForBox(related.box, related.relation))
                }
            }
            // An empty box is an answer, not a failure: the first thing asked of a new box is often
            // "put it in this box", and an exception there cost a local model a round (2026-10-22).
            if (entries.isEmpty()) {
                return@listFileContents ListContentsResult(
                    fileRef = fileRefFor(docName, box.id, exec.property),
                    content = "",
                    language = languageNameForBoxProperty(box, exec.property),
                    message = "Box '${boxLabel(box)}' (${box.id}) has no text yet, and no connected box has any. " +
                        "Write its ${exec.property} with SetBoxPropertyRequest, then run it with RunBoxRequest."
                )
            }
            val hints = buildList {
                addAll(preambleHintsForBox(box, "current box (${boxLabel(box)})"))
                relatedBoxes.forEach { related ->
                    addAll(preambleHintsForBox(related.box, related.relation))
                }
            }
            val primary = entries.firstOrNull { it.boxUid == box.id && it.property == exec.property }
                ?: entries.firstOrNull { it.boxUid == box.id }
                ?: entries.first()
            lprintln("info,ai4", "Listing ${entries.size} content properties for ${box.id}")
            ListContentsResult(
                fileRef = primary.fileRef,
                content = primary.content,
                language = primary.language,
                contents = entries,
                preambleHints = hints
            )
        }

        val contextAttachments: List<ContextAttachment> = buildList {
            fun addTextPropertyAttachment(target: Box, property: String, description: String) {
                val content = textPropertyContents(target, property) ?: return
                val hintDescription = preambleHintDescription(target)
                val combinedDescription = listOf(description, hintDescription)
                    .filter { it.isNotBlank() }
                    .joinToString("; ")
                add(
                    ContextAttachment(
                        fileName = fileRefFor(docName, target.id, property),
                        language = languageNameForBoxProperty(target, property),
                        code = content,
                        description = combinedDescription
                    )
                )
            }

            textProperties.forEach { property ->
                addTextPropertyAttachment(box, property, "current box ${boxLabel(box)} / $property")
            }

            val relatedBoxes = graphNeighborBoxes(box)
            relatedBoxes.forEach { related ->
                textProperties.forEach { property ->
                    addTextPropertyAttachment(
                        related.box,
                        property,
                        "${related.relation}; box ${boxLabel(related.box)} / $property"
                    )
                }
            }

            if (relatedBoxes.isNotEmpty() || exec.prompt.contains("outputPositions") || expandedExtraPrompt.contains("particles", ignoreCase = true)) {
                add(
                    ContextAttachment(
                        fileName = AI4_CONNECTED_RENDER_EXAMPLE_REF,
                        language = "Markdown",
                        code = AI4_CONNECTED_RENDER_EXAMPLE,
                        description = "example workflow for particle speed in a compute box plus color/contrast in a connected render box"
                    )
                )
            }

            val hasGraphicsProperties = listOf(
                "vertex",
                "fragment",
                "mesh",
                "task",
                "compute",
                "raygen",
                "miss",
                "closesthit",
                "anyhit",
                "intersection",
                "callable",
                "vertex_s",
                "fragment_s",
                "vertex_fragment",
                "mesh_s",
                "task_s",
                "compute_s",
                "raygen_s",
                "miss_s",
                "closesthit_s",
                "anyhit_s",
                "intersection_s",
                "callable_s"
            )
                .any { property -> textPropertyContents(box, property) != null }
            if (hasGraphicsProperties || exec.prompt.contains("moduleHere") || exec.prompt.contains("renderer")) {
                val guidePath = Paths.get(System.getProperty("user.dir")).resolve("src/VULKAN_GRAPHICS_SYSTEM.md")
                if (Files.exists(guidePath) && Files.isRegularFile(guidePath)) {
                    val guide = runCatching { Files.readString(guidePath, StandardCharsets.UTF_8) }.getOrNull()
                    if (!guide.isNullOrBlank()) {
                        add(
                            ContextAttachment(
                                fileName = guidePath.toString(),
                                language = "Markdown",
                                code = guide
                            )
                        )
                    }
                }
            }

            if (hasGraphicsProperties || glslSpecForProperty(exec.property) != null || expandedExtraPrompt.contains("include", ignoreCase = true)) {
                GlslIncludeLibraryIndex.contextAttachmentFor(expandedExtraPrompt.ifBlank { exec.prompt })?.let { add(it) }
            }
        }

        val resolveAttachment: (String) -> AttachmentResponse? = attachmentResolver@{ raw ->
            val requested = raw.trim()
            if (requested.isEmpty()) return@attachmentResolver null

            if (requested == AI4_CONNECTED_RENDER_EXAMPLE_REF) {
                return@attachmentResolver AttachmentResponse(
                    file = AI4_CONNECTED_RENDER_EXAMPLE_REF,
                    language = "Markdown",
                    content = AI4_CONNECTED_RENDER_EXAMPLE
                )
            }

            parseFileRef(requested)?.let { ref ->
                if (ref.document != docName) return@let
                val target = boxByIdOrNull(ref.uid) ?: return@let
                val content = textPropertyContents(target, ref.property) ?: return@let
                return@attachmentResolver AttachmentResponse(
                    file = fileRefFor(docName, target.id, ref.property),
                    language = languageNameForBoxProperty(target, ref.property),
                    content = content,
                    relatedExamples = listOf(AI4_CONNECTED_RENDER_EXAMPLE_REF)
                )
            }

            val requestedProperty = requested.removePrefix("/")
            if (requestedProperty in textProperties) {
                val content = textPropertyContents(box, requestedProperty) ?: return@attachmentResolver null
                return@attachmentResolver AttachmentResponse(
                    file = fileRefFor(docName, box.id, requestedProperty),
                    language = languageNameForBoxProperty(box, requestedProperty),
                    content = content
                )
            }

            GlslIncludeLibraryIndex.resolveAttachment(requested)?.let { return@attachmentResolver it }

            afield.ai.tools.resolveProxyAttachment(box.inside.boxes.values, requested)
                ?.let { return@attachmentResolver it }

            val candidatePaths = linkedSetOf<Path>()
            val requestedPath = runCatching { Paths.get(requested) }.getOrNull()
            if (requestedPath != null) {
                if (requestedPath.isAbsolute) {
                    candidatePaths.add(requestedPath.normalize())
                } else {
                    candidatePaths.add(Paths.get(System.getProperty("user.dir")).resolve(requestedPath).normalize())
                    val docDir = Paths.get(docPath).parent
                    if (docDir != null) {
                        candidatePaths.add(docDir.resolve(requestedPath).normalize())
                    }
                }
            }

            for (candidate in candidatePaths) {
                if (!Files.exists(candidate) || !Files.isRegularFile(candidate)) continue
                val isPdf = candidate.toString().endsWith(".pdf", ignoreCase = true)
                val content = if (isPdf) readFileAsText(candidate.toFile())?.first ?: continue
                    else runCatching { Files.readString(candidate, StandardCharsets.UTF_8) }.getOrNull() ?: continue
                val related = RelatedContextDiscovery.forPath(candidate.toString())
                return@attachmentResolver AttachmentResponse(
                    file = candidate.toString(),
                    language = if (isPdf) "plaintext" else languageForFilePath(candidate),
                    content = content,
                    relatedGuides = related.guides,
                    relatedExamples = related.examples
                )
            }

            null
        }

        val editOtherFile: (EditFileRequest) -> EditFileResponse = editOtherFile@{ req ->
            lprintln("info,ai4", "Editing ${req.file}")
            val ref = parseFileRef(req.file)
                ?: return@editOtherFile EditFileResponse(false, "Unsupported file ref '${req.file}'")
            if (ref.document != docName) {
                return@editOtherFile EditFileResponse(false, "Unknown document '${ref.document}'")
            }
            val target = boxByIdOrNull(ref.uid)
                ?: return@editOtherFile EditFileResponse(false, "Unknown box '${ref.uid}'")
            setProvisional(docPath, target.id, ref.property, req.newContent)
            EditFileResponse(true, "Updated ${req.file}")
        }

        val workspaceSearch = workspaceSearchForDocument(docPath) { token ->
            val proxyBox = boxByIdOrNull(token)
                ?: box.inside.boxes.values.singleOrNull { it.name == token && token.isNotBlank() }
            proxyBox?.let { owner ->
                fileProxyTargetOrNull(owner)?.takeIf { it.isDirectory }
                    ?.let { afield.ai.tools.WorkspaceSearchProxyRoot(owner.id, it.toPath()) }
            }
        }

        val workspaceSymbolSearch: (WorkspaceSymbolSearch) -> WorkspaceSymbolSearchResult = workspaceSymbolSearch@{ req ->
            val query = req.query.trim()
            if (query.isEmpty()) return@workspaceSymbolSearch WorkspaceSymbolSearchResult(emptyList())
            searchWorkspaceSymbols(
                index = KotlinSourceIndex.latestIndex ?: KotlinSourceIndex.loadIndex(),
                rawQuery = query,
                limit = req.limit,
                includeRelatedContext = req.includeRelatedContext
            )
        }

        fun requestedRefOrCurrent(raw: String, defaultProperty: String = exec.property.ifBlank { "code" }): FileRef {
            val trimmed = raw.trim()
            if (trimmed.isBlank()) return FileRef(docName, box.id, defaultProperty)
            parseFileRef(trimmed, defaultProperty = defaultProperty)?.let { return it }
            if (boxByIdOrNull(trimmed) != null) return FileRef(docName, trimmed, defaultProperty)
            resolveBoxByChatName(trimmed)?.let { return FileRef(docName, it.id, defaultProperty) }
            return FileRef(docName, box.id, trimmed.removePrefix("/").ifBlank { defaultProperty })
        }

        fun stagedOrCurrentSource(target: Box, property: String, explicitSource: String?): String? {
            if (explicitSource != null) return explicitSource
            provisionalEntries(docPath)
                .firstOrNull { it.uid == target.id && it.property == property }
                ?.let { return it.contents }
            return textPropertyContents(target, property)
        }

        val codeToolProviders = Ai4CodeToolProviders(
            docName = docName,
            refResolver = { raw, dp -> requestedRefOrCurrent(raw, dp) },
            boxByIdOrNull = { uid -> boxByIdOrNull(uid) },
            stagedOrCurrentSource = { t, prop, explicit -> stagedOrCurrentSource(t, prop, explicit) },
        )
        val evaluateKotlinExpression = codeToolProviders.evaluateKotlinExpression
        val compileKotlin = codeToolProviders.compileKotlin

        val shaderProperties = setOf(
            "vertex",
            "fragment",
            "vertex_fragment",
            "mesh",
            "task",
            "compute",
            "raygen",
            "miss",
            "closesthit",
            "anyhit",
            "intersection",
            "callable",
            "vertex_s",
            "fragment_s",
            "mesh_s",
            "task_s",
            "compute_s",
            "raygen_s",
            "miss_s",
            "closesthit_s",
            "anyhit_s",
            "intersection_s",
            "callable_s"
        )

        class LocalShaderSourceSnapshot(
            val property: String,
            val hadLocalValue: Boolean,
            val value: Any?
        )

        fun applyStagedShaderSourcesForReload(target: Box): () -> Unit {
            val stagedSources = provisionalEntries(docPath)
                .filter { it.uid == target.id && it.property in shaderProperties }
            if (stagedSources.isEmpty()) return {}

            val reloadSideEffectProperties = listOf("preamble", "_preamble", "introduction", "_introduction", "attic", "_attic")
            val snapshotProperties = (stagedSources.map { it.property } + reloadSideEffectProperties).distinct()
            val snapshots = snapshotProperties.map { property ->
                LocalShaderSourceSnapshot(
                    property = property,
                    hadLocalValue = target.properties.containsKey(property),
                    value = target.properties[property]
                )
            }
            stagedSources.forEach { staged ->
                target.setPropertyRaw(staged.property, staged.contents, doResync = false)
            }
            return {
                snapshots.forEach { snapshot ->
                    if (snapshot.hadLocalValue) {
                        target.properties[snapshot.property] = snapshot.value
                    } else {
                        target.properties.remove(snapshot.property)
                    }
                }
            }
        }

        val runtimeTools = Ai4RuntimeToolProviders(
            sessionInfo, { raw, property -> requestedRefOrCurrent(raw, property) },
            ::boxByIdOrNull, ::applyStagedShaderSourcesForReload
        )
        val listKotlinContextVariables = runtimeTools.listKotlinContextVariables
        val reloadShaders = runtimeTools.reloadShaders
        val captureRenderWindow = runtimeTools.captureRenderWindow

        val listMacros: (MacroListRequest) -> MacroListResult = { _ ->
            val result = OperationTranscript.listMacros(docPath)
            MacroListResult(result.success, result.message, result.macros)
        }

        val readMacro: (MacroReadRequest) -> MacroReadResult = { req ->
            val result = OperationTranscript.readMacro(docPath, req.name)
            MacroReadResult(
                success = result.success,
                message = if (result.success) "Loaded macro '${result.name}'." else result.message,
                name = result.name.ifBlank { req.name },
                content = if (result.success) result.content else "",
                operationCount = result.operationCount
            )
        }

        val writeMacro: (MacroWriteRequest) -> MacroWriteResult = { req ->
            val result = OperationTranscript.writeMacro(docPath, req.name, req.content)
            MacroWriteResult(
                success = result.success,
                message = result.message,
                name = result.name.ifBlank { req.name },
                operationCount = result.operationCount
            )
        }

        val runMacro: (MacroRunRequest) -> MacroRunResult = { req ->
            val targets = req.targetBoxes.map { raw ->
                val trimmed = raw.trim()
                resolveBoxByChatName(trimmed)?.id ?: trimmed
            }.filter { it.isNotBlank() }
            macroRunToolResult(docPath, req, targets)
        }

        val codeUseQuery = runtimeTools.codeUseQuery

        val semanticRetrievalSearch: (SemanticRetrievalSearchRequest) -> SemanticRetrievalToolResult = { req ->
            val result = SemanticRetrievalService.query(
                SemanticRetrievalQueryRequest(
                    query = req.query,
                    limit = req.limit,
                    corpus = req.corpus,
                    corpora = req.corpora,
                    pathPrefix = req.pathPrefix,
                    kinds = req.kinds,
                    documentName = req.documentName,
                    boxId = req.boxId,
                    property = req.property,
                    includeCapsule = req.includeCapsule,
                    includeSource = req.includeSource
                )
            )
            SemanticRetrievalToolResult(
                success = result.success,
                message = result.message,
                status = result.status,
                // Searches leave the embedder description to SemanticRetrievalStatusRequest: it was ~1k chars per call.
                model = null,
                availableCorpora = SemanticRetrievalService.availableCorpora,
                results = result.results
            )
        }

        val semanticRetrievalStatus: () -> SemanticRetrievalToolResult = {
            val status = SemanticRetrievalService.status()
            SemanticRetrievalToolResult(
                success = true,
                message = status.message,
                status = status,
                model = SemanticRetrievalService.modelInfo(),
                availableCorpora = SemanticRetrievalService.availableCorpora
            )
        }

        val semanticRetrievalRebuild: () -> SemanticRetrievalToolResult = {
            val result = SemanticRetrievalService.rebuild()
            SemanticRetrievalToolResult(
                success = result.success,
                message = result.message,
                status = result.status,
                model = SemanticRetrievalService.modelInfo(),
                availableCorpora = SemanticRetrievalService.availableCorpora
            )
        }

        fun parsedScreenshotCommand(): String? {
            val text = when (exec.kind) {
                "general", "chat" -> exec.extraPrompt.trim()
                else -> ""
            }
            val match = Regex("^/(screenshot|shot)(?:\\s+([\\s\\S]*))?$", RegexOption.IGNORE_CASE).matchEntire(text)
                ?: return null
            return match.groupValues.getOrNull(2)?.trim().orEmpty()
        }

        (if (gardenNode == null) parsedScreenshotCommand() else null)?.let { target ->
            ai4Scope.launch {
                val response = runCatching {
                    captureChatScreenshot(AiChatScreenshotRequest(uid = exec.uid, target = target), sessionInfo)
                }.getOrElse { throwable ->
                    AiChatScreenshotResponse(
                        success = false,
                        message = throwable.message ?: throwable::class.java.simpleName
                    )
                }
                val previous = history()
                val commandText = buildString {
                    append("/screenshot")
                    if (target.isNotBlank()) {
                        append(" ")
                        append(target)
                    }
                }
                val next = buildString {
                    if (previous.isNotBlank()) {
                        append(previous)
                        append("\n")
                    }
                    append("<<you>>\n")
                    append(commandText)
                    if (response.success && response.dataUrl.isNotBlank()) {
                        val title = if (response.title.isNotBlank()) " from ${response.title}" else ""
                        append("\n\n_")
                        append(response.message.ifBlank { "Captured screenshot$title" })
                        append("_\n\n![screenshot")
                        append(title)
                        append("](")
                        append(response.dataUrl)
                        append(")")
                    } else {
                        append("\n<<ai>>\n_")
                        append(response.message.ifBlank { "Screenshot failed" })
                        append("_")
                    }
                }
                saveHistory(next)
                _send(
                    Message("set-output").payload(Set_output(box.id, "outputarea", "ai-chat", next)),
                    document = escapedDocPath
                )
                _send(
                    Message("notify").payload(
                        Notify(
                            response.message.ifBlank { if (response.success) "Captured screenshot" else "Screenshot failed" },
                            "AI4"
                        )
                    ),
                    document = escapedDocPath
                )
            }
            return@mutableSetOf Handled.yes
        }

        when (exec.kind) {
            "chat" -> notify("Reading your request…", "AI4")
            "general" -> notify("Reading your request…", "AI4")
            "cursor" -> notify("Completing the code at your cursor…", "AI4")
            "rewrite" -> notify("Reworking the selected code…", "AI4")
            "error" -> notify("Investigating the error…", "AI4")
            else -> {
                notify("Unknown AI request kind '${exec.kind}'", "AI4")
                return@mutableSetOf Handled.yes
            }
        }

        val journal = afield.ai.conversation.AiRunJournal(afield.ai.conversation.AiRunJournal.file(docPath, box.id))
        val inbox = AiTurnInbox(journal)
        val started = synchronized(turnInboxes) {
            activeBoxChats.add(boxChatKey).also { if (it) turnInboxes[boxChatKey] = inbox }
        }
        if (!started) {
            // A turn began after the check above; or the box is busy with something that takes no messages.
            if (queueForRunningTurn()) return@mutableSetOf Handled.yes
            notify("This box already has an AI turn running.", "AI4")
            return@mutableSetOf Handled.yes
        }
        // A build outcome Field resumes this chat with has a turn now (StudyBuildAwaits offers it until one does).
        afield.ai.agent.StudyBuildAwaits.accepted(exec.continuationId)
        if (exec.kind == "chat" || exec.kind == "cursor" || exec.kind == "rewrite" || exec.kind == "error") {
            clearProvisional(docPath)
        }

        val provisionalBeforeAi = provisionalEntries(docPath)
            .associate { provisionalKey(it) to it.contents }

        if (gardenNode == null) AiBoxConversation.recoverInterrupted(box)
        else AiConversationGarden.status(box, gardenNode, "running")
        AiBoxConversation.running(box, true)
        // Switching property or assistance kind resumes from the shared transcript, not a stale thread.
        val currentThreads = if (exec.kind == "general") chatThreadByKey else threadByKey
        val otherThreads = if (exec.kind == "general") threadByKey else chatThreadByKey
        currentThreads.keys.removeIf { it.startsWith(boxChatKey) && it != conversationKey }
        otherThreads.keys.removeIf { it.startsWith(boxChatKey) }
        val savedHistory = if (gardenNode == null) history() else AiConversationGarden.context(box, gardenNode)
        val continuationBridge = if (exec.kind == "general") chatBridge!! else bridge!!
        // What the session tree records about this turn once it ends (AiSessionTree.recordTurn).
        val turnMeta = java.util.concurrent.atomic.AtomicReference<AiSessionTree.TurnMeta?>(null)
        val opFrom = OperationTranscript.turnBoundary(docPath)
        // How the boxes this conversation created look as the turn starts, so a later world undo can tell
        // whether a person changed one of them between turns (AiWorldUndo).
        val createdBefore = runCatching { AiWorldUndo.fingerprints(sessionInfo.boxes, AiSessionTree.createdAlongHead(box)) }.getOrDefault(emptyMap())
        // The document's extension branch states as the turn starts (AgentExtensionBuilder.branchState), taken
        // in the turn's own coroutine: a paint canvas is tens of megabytes, too slow for the message handler.
        val branchBefore = java.util.concurrent.atomic.AtomicReference<Map<String, String>>(emptyMap())
        try {
            journal.event("run.started", mapOf("box" to box.id, "kind" to exec.kind, "gardenNode" to exec.gardenNode,
                "property" to exec.property, "model" to continuationBridge.modelIdentity.toString(), "origin" to turnOrigin))
        } catch (failure: Exception) {
            synchronized(turnInboxes) { turnInboxes.remove(boxChatKey, inbox); activeBoxChats.remove(boxChatKey) }
            AiBoxConversation.running(box, false)
            notify("Could not start a durable AI run: ${failure.message}", "AI4")
            return@mutableSetOf Handled.yes
        }
        // Saves what the running reply has not saved yet, for a turn that ends without a final transcript.
        val saveUnsavedReply = java.util.concurrent.atomic.AtomicReference<() -> Unit> {}
        ai4Scope.launch {
            val turnJob = kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]!!
            inbox.onStop = { turnJob.cancel(java.util.concurrent.CancellationException("Stopped by the user")) }
            inbox.checkStopped()
            branchBefore.set(runCatching { AgentExtensionRegistry.snapshotBranchStates(box) }.getOrDefault(emptyMap()))
            val chatResult: OpenAiIdeCodexBridge.SendResult?
            val editResult: IdeChatHelpers.HighLevelResult?
            val streamActive = AtomicBoolean(false)
            var streamPrefix: String? = null
            val liveLock = Any()
            val liveConversation = AiLiveConversation()
            var livePrefix: String? = null
            var turnModel = (if (exec.kind == "general") chatBridge else bridge)?.modelIdentity

            fun baseWithoutPendingAi(): String {
                val prefix = livePrefix ?: streamPrefix ?: ""
                return prefix
                    .removeSuffix("<<ai>>\n")
                    .removeSuffix("<<ai>>")
            }

            // Fixed once the turn has begun; everything a streamed update costs is in what follows it.
            val liveHead by lazy { AiLiveConversation.head(baseWithoutPendingAi()) }

            fun renderLiveConversation(
                aiText: String = "",
                latestProgressOpen: Boolean = true,
                additions: String = ""
            ): String {
                return liveHead + liveConversation.renderTail(turnModel,
                    live = latestProgressOpen, finalText = aiText.takeIf { it.isNotEmpty() }, additions = additions)
            }

            // The panel is sent the reply plus whatever waits in the inbox, with a build wait's row open while it
            // lasts; only the transcript is saved. Sends the whole transcript once, then only what changed.
            var openRow: String? = null
            fun sendToPanel(replyTail: String, done: Boolean = false) {
                if (gardenNode != null) return // Garden reads structured updates, never replaces the linear panel.
                val panel = panelStreams.computeIfAbsent(boxChatKey) {
                    AiChatPanelStream(box.id, liveHead) { _send(it, document = escapedDocPath) }
                }
                synchronized(panel) {
                    // The waiting row may stand in an earlier turn, which only a full send can change.
                    val row = awaits.openRow(sessionInfo, box)
                    if (row != openRow) {
                        openRow = row
                        panel.rebase(if (row != null && row !in replyTail) awaits.shown(sessionInfo, box, liveHead) else liveHead)
                    }
                    val queued = inbox.queuedMarkdown()
                    panel.push(awaits.shown(sessionInfo, box, replyTail).let { if (queued.isEmpty()) it else it.trimEnd() + "\n" + queued }, done)
                }
            }

            fun saveLive() {
                val markdown = renderLiveConversation()
                saveHistory(markdown)
                if (gardenNode == null)
                    noteOutputShown(Message("set-output").payload(Set_output(box.id, "outputarea", "ai-chat", markdown)), escapedDocPath)
            }

            // Saving costs the whole transcript, so it follows the panel at its own slower pace.
            fun after(ms: Long, block: () -> Unit) {
                ai4Scope.launch {
                    kotlinx.coroutines.delay(ms)
                    runCatching(block).onFailure { lprintln("warning,ai4", "could not update a running chat: ${it.message}") }
                }
            }
            val liveSaves = AiTrailingThrottle(1_000L, ::after) { saveLive() }
            val livePushes = AiTrailingThrottle(80L, ::after) {
                if (streamActive.get()) {
                    if (gardenNode != null) saveLive()
                    else {
                        sendToPanel(liveConversation.renderTail(turnModel))
                        liveSaves.request()
                    }
                }
            }
            saveUnsavedReply.set { if (livePrefix != null) liveSaves.request(now = true) }

            /** Save and show the finished [markdown], which starts with [liveHead]; no live update follows it. */
            fun finishLive(markdown: String) {
                livePushes.close()
                liveSaves.close()
                saveHistory(markdown)
                if (gardenNode == null)
                    noteOutputShown(Message("set-output").payload(Set_output(box.id, "outputarea", "ai-chat", markdown)), escapedDocPath)
                sendToPanel(markdown.substring(liveHead.length), done = true)
            }

            fun pushLiveConversation() {
                if (streamActive.get()) livePushes.request(now = true)
            }

            inbox.onQueued = { pushLiveConversation() }
            inbox.onDelivered = { taken ->
                synchronized(liveLock) { taken.forEach { liveConversation.user(it.shown) } }
                pushLiveConversation()
            }

            fun visibleUserBlockForKind(): String = when (exec.kind) {
                "general" -> (listOf(expandedExtraPrompt.trim()) + exec.images.map { "![attachment]($it)" })
                    .filter { it.isNotBlank() }.joinToString("\n\n")
                "chat" -> expandedExtraPrompt.trim().ifBlank { "Inline chat requested." }
                "cursor" -> "Complete code at the cursor."
                "rewrite" -> "Rewrite the selected code."
                "error" -> "Fix the current error."
                else -> "AI assistance requested."
            }

            fun beginVisibleAiPanel(title: String, userBlock: String) {
                val previous = history()
                livePrefix = buildString {
                    if (previous.isNotBlank()) {
                        append(previous)
                        append("\n")
                    }
                    if (userBlock.isNotBlank()) {
                        append("<<you>>\n")
                        append(userBlock)
                        append("\n")
                    }
                    append("<<ai>>\n")
                }
                streamPrefix = livePrefix
                synchronized(liveLock) {
                    liveConversation.progress(OpenAiIdeCodexBridge.ProgressUpdate(title = title))
                }
                streamActive.set(true)
                pushLiveConversation()
            }

            val progressCallback: (OpenAiIdeCodexBridge.ProgressUpdate) -> Unit = { progress ->
                inbox.checkStopped()
                if (progress.title.isNotBlank() || !progress.phase.isNullOrBlank()) {
                    journal.event("run.progress", mapOf("title" to progress.title.take(500), "phase" to progress.phase.orEmpty()))
                }
                if (streamActive.get()) {
                    synchronized(liveLock) {
                        progress.modelIdentity?.let { turnModel = it }
                        liveConversation.progress(progress)
                    }
                    pushLiveConversation()
                }
            }

            fun sendFinalVisibleAiPanel(markdown: String, additions: String = ""): String {
                val next = renderLiveConversation(
                    aiText = markdown,
                    latestProgressOpen = false,
                    additions = additions
                )
                finishLive(next)
                return next
            }

            beginVisibleAiPanel(
                title = when (exec.kind) {
                    "general" -> "Starting AI conversation"
                    "chat" -> "Starting inline chat"
                    "cursor" -> "Starting completion"
                    "rewrite" -> "Starting rewrite"
                    "error" -> "Starting error fix"
                    else -> "Starting AI work"
                },
                userBlock = if (gardenNode == null) visibleUserBlockForKind() else ""
            )

            // Append any caller-supplied instruction (e.g. from the error-suggestion "Ask AI4"
            // buttons) to the fixed per-kind directive so cursor/rewrite/error requests can be
            // shaped without a bespoke kind.
            fun withExtraPrompt(base: String): String {
                val extra = exec.extraPrompt.trim()
                return if (extra.isEmpty()) base else "$base\n\n$extra"
            }

            try {
                val state = if (exec.kind == "general") {
                    chatThreadFor(fileKey, exec.prompt, conversationKey, savedHistory, if (gardenNode == null) box else null)
                } else {
                    threadFor(fileKey, exec.prompt, conversationKey, savedHistory, box)
                }
                // Should the hosted chain keep failing, the bridge moves the turn onto a conversation seeded as a
                // fresh thread would be: the code and this turn's bounded saved transcript.
                state.reseed = { exec.prompt + AiBoxConversation.resumeContext(savedHistory) }
                when (exec.kind) {
                    "chat" -> {
                        chatResult = null
                        editResult = helpers!!.chatInline(
                            state = state,
                            code = exec.prompt,
                            lang = lang,
                            lineNumber = exec.startLine,
                            userPrompt = modelUserPrompt,
                            attachments = contextAttachments,
                            resolveAttachment = resolveAttachment,
                            listDefinitions = listDefinitions,
                            listFileContents = listFileContents,
                            listKotlinContextVariables = listKotlinContextVariables,
                            evaluateKotlinExpression = evaluateKotlinExpression,
                            editOtherFile = editOtherFile,
                            compileKotlin = compileKotlin,
                            reloadShaders = reloadShaders,
                            captureRenderWindow = captureRenderWindow,
                            listMacros = listMacros,
                            readMacro = readMacro,
                            writeMacro = writeMacro,
                            runMacro = runMacro,
                            codeUseQuery = codeUseQuery,
                            semanticRetrievalSearch = semanticRetrievalSearch,
                            semanticRetrievalStatus = semanticRetrievalStatus,
                            semanticRetrievalRebuild = semanticRetrievalRebuild,
                            agentMemory = agentMemory,
                            documentGuides = documentGuides,
                            userMemory = afield.ai.memory.UserMemory.forPerson(),
                            chatHistory = afield.ai.memory.ChatHistory.offeredFor(docPath),
                            focus = focus,
                            fieldGraph = replyGraph,
                            inbox = inbox,
                            workspaceSymbolSearch = workspaceSymbolSearch,
                            workspaceSearch = workspaceSearch,
                            dynamicTools = documentAiTools,
                            onProgress = progressCallback
                        )
                    }

                    "general" -> {
                        chatResult = chatHelpers!!.chatGeneral(
                            maxToolRounds = exec.maxToolRounds,
                            // AwaitStudyBuildsRequest may end this turn: StudyBuildAwaits resumes it.
                            suspendable = gardenNode == null,
                            state = state,
                            code = exec.prompt,
                            lang = lang,
                            userPrompt = modelUserPrompt,
                            imageUrls = exec.images,
                            attachments = contextAttachments,
                            resolveAttachment = resolveAttachment,
                            listDefinitions = listDefinitions,
                            listFileContents = listFileContents,
                            listKotlinContextVariables = listKotlinContextVariables,
                            evaluateKotlinExpression = evaluateKotlinExpression,
                            editOtherFile = editOtherFile,
                            compileKotlin = compileKotlin,
                            reloadShaders = reloadShaders,
                            captureRenderWindow = captureRenderWindow,
                            listMacros = listMacros,
                            readMacro = readMacro,
                            writeMacro = writeMacro,
                            runMacro = runMacro,
                            codeUseQuery = codeUseQuery,
                            semanticRetrievalSearch = semanticRetrievalSearch,
                            semanticRetrievalStatus = semanticRetrievalStatus,
                            semanticRetrievalRebuild = semanticRetrievalRebuild,
                            agentMemory = agentMemory,
                            documentGuides = documentGuides,
                            userMemory = afield.ai.memory.UserMemory.forPerson(),
                            chatHistory = afield.ai.memory.ChatHistory.offeredFor(docPath),
                            focus = focus,
                            fieldGraph = chatGraph,
                            inbox = inbox,
                            workspaceSymbolSearch = workspaceSymbolSearch,
                            workspaceSearch = workspaceSearch,
                            dynamicTools = documentAiTools,
                            onTextDelta = { chunk ->
                                if (!streamActive.get() || chunk.isEmpty()) return@chatGeneral
                                synchronized(liveLock) {
                                    liveConversation.text(chunk)
                                }
                                livePushes.request()
                            },
                            onProgress = { progress ->
                                progressCallback(progress)
                            }
                        )
                        streamActive.set(false)
                        editResult = null
                    }

                    "cursor" -> {
                        chatResult = null
                        editResult = helpers!!.chatFile(
                            state = state,
                            code = exec.prompt,
                            lang = lang,
                            userPrompt = withExtraPrompt("Complete the code at <cursor>."),
                            attachments = contextAttachments,
                            resolveAttachment = resolveAttachment,
                            listDefinitions = listDefinitions,
                            listFileContents = listFileContents,
                            listKotlinContextVariables = listKotlinContextVariables,
                            evaluateKotlinExpression = evaluateKotlinExpression,
                            editOtherFile = editOtherFile,
                            compileKotlin = compileKotlin,
                            reloadShaders = reloadShaders,
                            captureRenderWindow = captureRenderWindow,
                            listMacros = listMacros,
                            readMacro = readMacro,
                            writeMacro = writeMacro,
                            runMacro = runMacro,
                            codeUseQuery = codeUseQuery,
                            semanticRetrievalSearch = semanticRetrievalSearch,
                            semanticRetrievalStatus = semanticRetrievalStatus,
                            semanticRetrievalRebuild = semanticRetrievalRebuild,
                            agentMemory = agentMemory,
                            documentGuides = documentGuides,
                            userMemory = afield.ai.memory.UserMemory.forPerson(),
                            chatHistory = afield.ai.memory.ChatHistory.offeredFor(docPath),
                            focus = focus,
                            fieldGraph = replyGraph,
                            inbox = inbox,
                            workspaceSymbolSearch = workspaceSymbolSearch,
                            workspaceSearch = workspaceSearch,
                            dynamicTools = documentAiTools,
                            onProgress = progressCallback
                        )
                    }

                    "rewrite" -> {
                        chatResult = null
                        editResult = helpers!!.chatFile(
                            state = state,
                            code = exec.prompt,
                            lang = lang,
                            userPrompt = withExtraPrompt("Rewrite only the code between <rewrite> and </rewrite>."),
                            attachments = contextAttachments,
                            resolveAttachment = resolveAttachment,
                            listDefinitions = listDefinitions,
                            listFileContents = listFileContents,
                            listKotlinContextVariables = listKotlinContextVariables,
                            evaluateKotlinExpression = evaluateKotlinExpression,
                            editOtherFile = editOtherFile,
                            compileKotlin = compileKotlin,
                            reloadShaders = reloadShaders,
                            captureRenderWindow = captureRenderWindow,
                            listMacros = listMacros,
                            readMacro = readMacro,
                            writeMacro = writeMacro,
                            runMacro = runMacro,
                            codeUseQuery = codeUseQuery,
                            semanticRetrievalSearch = semanticRetrievalSearch,
                            semanticRetrievalStatus = semanticRetrievalStatus,
                            semanticRetrievalRebuild = semanticRetrievalRebuild,
                            agentMemory = agentMemory,
                            documentGuides = documentGuides,
                            userMemory = afield.ai.memory.UserMemory.forPerson(),
                            chatHistory = afield.ai.memory.ChatHistory.offeredFor(docPath),
                            focus = focus,
                            fieldGraph = replyGraph,
                            inbox = inbox,
                            workspaceSymbolSearch = workspaceSymbolSearch,
                            workspaceSearch = workspaceSearch,
                            dynamicTools = documentAiTools,
                            onProgress = progressCallback
                        )
                    }

                    "error" -> {
                        chatResult = null
                        editResult = helpers!!.chatFile(
                            state = state,
                            code = exec.prompt,
                            lang = lang,
                            userPrompt = withExtraPrompt("Fix the error described between <error> and </error>."),
                            attachments = contextAttachments,
                            resolveAttachment = resolveAttachment,
                            listDefinitions = listDefinitions,
                            listFileContents = listFileContents,
                            listKotlinContextVariables = listKotlinContextVariables,
                            evaluateKotlinExpression = evaluateKotlinExpression,
                            editOtherFile = editOtherFile,
                            compileKotlin = compileKotlin,
                            reloadShaders = reloadShaders,
                            captureRenderWindow = captureRenderWindow,
                            listMacros = listMacros,
                            readMacro = readMacro,
                            writeMacro = writeMacro,
                            runMacro = runMacro,
                            codeUseQuery = codeUseQuery,
                            semanticRetrievalSearch = semanticRetrievalSearch,
                            semanticRetrievalStatus = semanticRetrievalStatus,
                            semanticRetrievalRebuild = semanticRetrievalRebuild,
                            agentMemory = agentMemory,
                            documentGuides = documentGuides,
                            userMemory = afield.ai.memory.UserMemory.forPerson(),
                            chatHistory = afield.ai.memory.ChatHistory.offeredFor(docPath),
                            focus = focus,
                            fieldGraph = replyGraph,
                            inbox = inbox,
                            workspaceSymbolSearch = workspaceSymbolSearch,
                            workspaceSearch = workspaceSearch,
                            dynamicTools = documentAiTools,
                            onProgress = progressCallback
                        )
                    }

                    else -> {
                        chatResult = null
                        editResult = null
                    }
                }
            } catch (e: Throwable) {
                // A failed tool round can leave a provider thread awaiting an unsent result.
                // Continue from saved text next time instead of reusing that incomplete chain.
                // That holds for an Error too: one that escaped this catch (a box tool's StackOverflowError,
                // 2026-10-18) kept the chain, and every later turn in the chat was refused.
                // A stateless provider (local, OpenRouter) is the exception: the bridge holds its whole history and
                // answers any open calls itself, so the thread is consistent after a failed request, and dropping it
                // reseeded the next turn from the prose transcript without a single tool result (2026-10-22).
                if (!(e is Exception && activeAiProviderRuntimeConfig().usesStatelessResponses)) {
                    threadByKey.remove(conversationKey)
                    chatThreadByKey.remove(conversationKey)
                }
                // An OutOfMemoryError or the like still ends the turn the way it did; invokeOnCompletion records it.
                if (e is VirtualMachineError && e !is StackOverflowError) throw e
                val outcome = if (isAiTurnCancellation(e)) "cancelled" else "failed"
                val reason = if (isAiTurnCancellation(e)) null else AiTurnFailure.of(e)
                val brief = e.message ?: e::class.java.simpleName
                AiBoxConversation.failed(box, "AI ${exec.kind} $outcome: ${reason?.oneLine ?: brief}")
                if (livePrefix != null) {
                    sendFinalVisibleAiPanel(
                        reason?.markdown("AI ${exec.kind} $outcome") ?: "*AI ${exec.kind} $outcome: $brief*"
                    )
                }
                streamActive.set(false)
                inMain {
                    notify(if (isAiTurnCancellation(e)) "Stopped. Details are in the chat." else "AI work stopped before finishing. Open the chat for the error and next steps.", "AI4")
                }
                return@launch
            }

            (chatResult?.contextReport ?: editResult?.contextReport)?.let {
                lastContextByBox["$docPath\u0000${box.id}"] = it
                journal.event("context.report", mapOf("markdown" to it.toMarkdown()))
            }
            turnMeta.set(AiSessionTree.TurnMeta(
                kind = exec.kind, property = exec.property,
                context = chatResult?.contextReport ?: editResult?.contextReport,
                model = chatResult?.modelIdentity ?: turnModel,
                inputTokens = chatResult?.inputTokens, outputTokens = chatResult?.outputTokens,
                cacheReadTokens = chatResult?.cacheReadTokens, rounds = chatResult?.rounds ?: -1,
                memory = agentMemory.snapshot(),
                world = mapOf(
                    "historyVersion" to runCatching { afield.document.history.HistoryMetrics.currentVersionIndex(docPath).toLong() }.getOrDefault(-1L),
                    "topologyGeneration" to sessionInfo.topologyGeneration.toLong(),
                ),
            ))
            inMain {
                if (chatResult != null) {
                    AiBoxConversation.completed(box, chatResult.rounds, chatResult.hitToolRoundCap)
                    chatResult.modelIdentity?.let { turnModel = it }
                    chatThreadByKey[conversationKey] = chatResult.threadState
                    val trimmedPrompt = expandedExtraPrompt.trim()
                    val attachmentMarkdown = exec.images.joinToString("\n") { url ->
                        "![attachment]($url)"
                    }.trim()
                    val userBlock = buildString {
                        if (trimmedPrompt.isNotEmpty()) append(trimmedPrompt)
                        if (attachmentMarkdown.isNotEmpty()) {
                            if (trimmedPrompt.isNotEmpty()) append("\n\n")
                            append(attachmentMarkdown)
                        }
                    }.trim()
                    val trimmedResponse = chatResult.text.trim()
                    if (livePrefix == null) {
                        livePrefix = streamPrefix ?: buildString {
                            val previous = history()
                            if (previous.isNotBlank()) {
                                append(previous)
                                append("\n")
                            }
                            if (userBlock.isNotEmpty()) {
                                append("<<you>>\n")
                                append(userBlock)
                                append("\n")
                            }
                            append("<<ai>>\n")
                        }
                    }
                    val additions = chatResult.conversationAdditions
                        .filter { it.isNotBlank() }
                        .joinToString("\n") { it.trimEnd() }
                    val checklistMarkdown = agentMemory.checklistMarkdown()
                    val suspension = chatResult.suspension
                    // A turn that ended to wait said its last words before the tool call that ended it, and they
                    // were streamed there, ahead of that call's activity; they are not repeated after it. It may
                    // also have said nothing: its waiting row says what it waits for.
                    val finalText = if (suspension != null && synchronized(liveLock) { liveConversation.hasText(trimmedResponse) }) ""
                        else trimmedResponse.ifEmpty { if (suspension != null) "" else "_(no response)_" }
                    val responseWithChecklist = buildString {
                        append(finalText)
                        if (checklistMarkdown.isNotBlank()) {
                            if (isNotEmpty()) append("\n\n")
                            append(checklistMarkdown)
                        }
                    }
                    val rendered = renderLiveConversation(
                        aiText = responseWithChecklist,
                        latestProgressOpen = false,
                        additions = additions
                    )
                    // It ends with the waiting row, saved with the wait itself; StudyBuildAwaits resumes the chat. A
                    // question needs no one to resume it: its row asks, and the person's next message is the answer.
                    val next = if (suspension == null) rendered else buildString {
                        append(rendered.trimEnd())
                        if (suspension.jobs.isNotEmpty())
                            append("\n").append(awaits.suspend(sessionInfo, box, suspension, exec.property, exec.maxToolRounds).row)
                        suspension.question?.let { append("\n").append(afield.ai.conversation.AiChatBlock.questionRow(it.question, it.choices)) }
                    }
                    finishLive(next)
                    val changedEntries = provisionalDelta(provisionalBeforeAi, provisionalEntries(docPath))
                    if (changedEntries.isNotEmpty()) {
                        setProvisionalArchive(
                            docPath,
                            changedEntries,
                            AiProvisionalArchive(
                                markdown = buildAiProposalArchiveMarkdown(
                                    docPath = docPath,
                                    fileKey = fileKey,
                                    exec = exec,
                                    responseId = chatResult.rawResponseId,
                                    panelMarkdown = next,
                                    acceptedEntries = changedEntries,
                                    toolTranscript = chatResult.toolTranscript
                                )
                            )
                        )
                    }
                    notify(if (suspension?.question != null) "The AI has a question for you in the chat."
                        else if (suspension != null) "Waiting for builds without the model; the chat carries on when they finish."
                        else "Reply ready in the chat.", "AI4")
                } else if (editResult != null) {
                    threadByKey[conversationKey] = editResult.threadState
                    markProvisional(box, exec.property, editResult.editedCode)
                    val commentary = editResult.commentary
                        .filter { it.isNotBlank() }
                        .joinToString("\n\n")
                    val finalMarkdown = buildString {
                        append("_Prepared a provisional ${exec.kind} edit for `${exec.property}`._")
                        if (commentary.isNotBlank()) {
                            append("\n\n")
                            append(commentary)
                        }
                        val checklistMarkdown = agentMemory.checklistMarkdown()
                        if (checklistMarkdown.isNotBlank()) {
                            append("\n\n")
                            append(checklistMarkdown)
                        }
                    }
                    val next = sendFinalVisibleAiPanel(finalMarkdown)
                    val changedEntries = provisionalDelta(provisionalBeforeAi, provisionalEntries(docPath))
                    if (changedEntries.isNotEmpty()) {
                        setProvisionalArchive(
                            docPath,
                            changedEntries,
                            AiProvisionalArchive(
                                markdown = buildAiProposalArchiveMarkdown(
                                    docPath = docPath,
                                    fileKey = fileKey,
                                    exec = exec,
                                    responseId = editResult.rawResponseId,
                                    panelMarkdown = next,
                                    acceptedEntries = changedEntries,
                                    toolTranscript = editResult.toolTranscript
                                )
                            )
                        )
                    }
                    streamActive.set(false)
                    notify("AI changes are ready to review.", "AI4")
                }
            }.join()
        }.invokeOnCompletion { failure ->
            runCatching { journal.event("run.ended", mapOf("outcome" to
                if (failure != null) { if (isAiTurnCancellation(failure)) "cancelled" else "failed" }
                else if (AiBoxConversation.turnFailure(box) != null) "failed" else "complete")) }
            inbox.onStop = null
            // A failed or cancelled turn is recorded too: its partial reply is in the transcript. The box stops
            // being "running" only once the turn is recorded; clearing it first let the next request (a person's,
            // or agent-task's, which waits on it) arrive while the turn still held the box, and be refused.
            runCatching {
                val opTo = OperationTranscript.turnBoundary(docPath)
                val meta = (turnMeta.get() ?: AiSessionTree.TurnMeta(kind = exec.kind, property = exec.property, memory = agentMemory.snapshot()))
                    .copy(opFrom = opFrom, opTo = opTo, origin = turnOrigin,
                        createdBoxes = (replyGraph.created.toList() + chatGraph.created.toList()).distinct(),
                        createdBefore = createdBefore,
                        createdAfter = runCatching {
                            AiWorldUndo.fingerprints(sessionInfo.boxes, AiSessionTree.createdAlongHead(box) + replyGraph.created + chatGraph.created)
                        }.getOrDefault(emptyMap()),
                        branchBefore = branchBefore.get(),
                        branchAfter = runCatching { AgentExtensionRegistry.snapshotBranchStates(box) }.getOrDefault(emptyMap()))
                runCatching { saveUnsavedReply.get().invoke() }
                if (gardenNode == null) AiSessionTree.recordTurn(box, savedHistory, history(), meta)
            }.onFailure { lprintln("warning,ai4", "session tree: could not record the turn: ${it.message}") }
            runCatching {
                val state = currentThreads[conversationKey]
                if (gardenNode != null) {
                    currentThreads.remove(conversationKey)
                    agentMemoryByKey.remove(conversationKey)
                } else if (failure == null && AiBoxConversation.turnFailure(box) == null && state != null) {
                    AiThreadContinuation.save(box, continuationBridge, state, if (exec.kind == "general") "general" else "edit")
                } else AiThreadContinuation.clear(box)
            }.onFailure { lprintln("warning,ai4", "could not checkpoint provider continuation: ${it.message}") }
            // Releasing the box must survive a failure that also breaks the reporting: a NoClassDefFoundError
            // from classes rewritten under a live JVM threw out of `failed`, and the stale key refused every
            // later turn in that box until restart.
            var undelivered = emptyList<AiTurnInbox.Pending>()
            try {
                if (failure != null) AiBoxConversation.failed(box,
                    "AI ${exec.kind} ${if (isAiTurnCancellation(failure)) "cancelled" else "failed"}: ${failure.message ?: failure::class.java.simpleName}")
            } finally {
                if (gardenNode != null) runCatching {
                    val error = failure?.message ?: AiBoxConversation.turnFailure(box)
                    AiConversationGarden.status(box, gardenNode, if (error == null) "complete" else "failed", error.orEmpty())
                }.onFailure { lprintln("warning,ai4", "garden: could not finish reply: ${it.message}") }
                AiBoxConversation.running(box, false)
                undelivered = synchronized(turnInboxes) {
                    turnInboxes.remove(boxChatKey, inbox)
                    panelStreams.remove(boxChatKey)
                    activeBoxChats.remove(boxChatKey)
                    inbox.close()
                }
            }
            if (undelivered.isNotEmpty()) startFollowUpTurn(sessionInfo, undelivered)
        }
        Handled.yes
    })
    
    // Chat interface handlers
    handlers["hello_chat"] = mutableSetOf({ message, reply ->
        val hello = Json.decodeFromJsonElement<Hello>(message.payload!!)
        lprintln("info,chat", "Chat connection from ${hello.username} for file ${hello.filename}")
        // Initialize chat state if needed
        Handled.yes
    })
    
    // The saved document chat, for the page to show what came before (DocumentChatStore).
    handlers["chat_history"] = mutableSetOf({ _, reply ->
        val markdown = DocumentChatStore.read(currentSessionInfoOrNull())
        reply(Message("chat_history").payload(kotlinx.serialization.json.buildJsonObject {
            put("markdown", kotlinx.serialization.json.JsonPrimitive(markdown))
        }))
        Handled.yes
    })

    handlers["chat_input"] = mutableSetOf({ message, reply ->
        invalidateBridgesAfterSettingsChange()
        val input = Json.decodeFromJsonElement<Chat_input>(message.payload!!)
        
        if (chatBridge == null) {
            val uiLog = NotifyLog()
            chatBridge = createIdeBridge(uiLog)
            chatHelpers = IdeChatHelpers(chatBridge!!, log = uiLog)
        }
        
        val chatSession = currentSessionInfoOrNull()
        val chatDocPath = chatSession?.filename.orEmpty()
        val documentGuides = chatSession?.let { DocumentGuideTools.forSession(it) }
        val fileKey = "chat:$chatDocPath"
        // A fresh thread (after a restart, or a settings change) is seeded from the saved document chat.
        val state = chatThreadFor(fileKey, "", history = DocumentChatStore.read(chatSession))
        state.reseed = { AiBoxConversation.resumeContext(DocumentChatStore.read(chatSession)) }
        val agentMemory = agentMemoryByKey.computeIfAbsent(fileKey) { AgentMemoryState() }
        
        ai4Scope.launch {
            try {
                // Format the user message with images if present
                val userMessage = buildString {
                    append(input.value)
                    if (input.images.isNotEmpty()) {
                        append("\n\n[User attached ${input.images.size} image(s)]")
                    }
                }
                
                // Send intermediate response
                reply(Message("chat_input").payload(Chat_input(
                    value = "<div style='opacity: 0.5;'>Thinking...</div>",
                    phase = 1
                )))
                
                val lang = LanguageSpec(
                    name = "text",
                    wrap = { it.trimEnd() },
                    unwrap = { it.trimEnd() }
                )
                val codeUseQuery: (CodeUseQueryRequest) -> CodeUseQueryResult = { req ->
                    val kind = req.kind.trim().lowercase().ifBlank { "failures" }
                    val limit = req.limit.coerceIn(1, 50)
                    when (kind) {
                        "summary", "status" -> {
                            val summary = CodeUseTelemetryService.summary()
                            CodeUseQueryResult(
                                success = summary.enabled,
                                kind = "summary",
                                message = if (summary.enabled) "Local code-use history is enabled." else summary.message,
                                summary = summary
                            )
                        }
                        "failure", "failures", "error", "errors", "exceptions" -> CodeUseQueryResult(
                            success = true,
                            kind = "failures",
                            message = "Returned retained compiler/runtime failure rows.",
                            summary = CodeUseTelemetryService.summary(),
                            failures = CodeUseTelemetryService.failures(limit)
                        )
                        "snippet", "snippets", "timeline" -> CodeUseQueryResult(
                            success = true,
                            kind = "snippets",
                            message = "Returned recent snippet rows.",
                            summary = CodeUseTelemetryService.summary(),
                            snippets = CodeUseTelemetryService.recentSnippets(limit)
                        )
                        "launch", "launches", "lifecycle", "lifecycles" -> CodeUseQueryResult(
                            success = true,
                            kind = "launches",
                            message = "Returned launch lifecycle rows.",
                            summary = CodeUseTelemetryService.summary(),
                            launches = CodeUseTelemetryService.recentLaunches(limit)
                        )
                        "symbol", "symbols" -> CodeUseQueryResult(
                            success = true,
                            kind = "symbols",
                            message = "Returned symbol rows.",
                            summary = CodeUseTelemetryService.summary(),
                            symbols = CodeUseTelemetryService.symbols(limit)
                        )
                        "unresolved" -> CodeUseQueryResult(
                            success = true,
                            kind = "unresolved",
                            message = "Returned unresolved analyzer rows.",
                            summary = CodeUseTelemetryService.summary(),
                            unresolved = CodeUseTelemetryService.unresolved(limit)
                        )
                        "line-callers", "callers", "callers-for-source-line", "source-line-callers" -> {
                            val (target, rows) = CodeUseTelemetryService.callersForSourceLine(
                                sourcePath = req.sourcePath,
                                line = req.line,
                                limit = limit
                            )
                            CodeUseQueryResult(
                                success = target != null,
                                kind = "line-callers",
                                message = if (target != null) {
                                    "Returned ${rows.size} recent Field snippet caller row(s)."
                                } else {
                                    "Could not resolve a source symbol for '${req.sourcePath}:${req.line}'."
                                },
                                summary = CodeUseTelemetryService.summary(),
                                target = target,
                                callers = rows
                            )
                        }
                        "references", "references-for-code", "code-references", "refs" -> CodeUseQueryResult(
                            success = true,
                            kind = "references-for-code",
                            message = "Returned likely Field source reference rows.",
                            summary = CodeUseTelemetryService.summary(),
                            references = CodeUseTelemetryService.referencesForCode(req.code, limit.coerceAtMost(10))
                        )
                        "related-source", "related-source-for-code", "source-bundle", "source-context" -> CodeUseQueryResult(
                            success = true,
                            kind = "related-source-for-code",
                            message = "Returned related Field source bundle rows with excerpts, usage counts, and peer callers.",
                            summary = CodeUseTelemetryService.summary(),
                            relatedSources = CodeUseTelemetryService.relatedSourceForCode(
                                code = req.code,
                                symbolLimit = limit.coerceAtMost(10),
                                callersPerSymbol = req.callersPerSymbol,
                                sourceRadiusLines = req.sourceRadiusLines
                            )
                        )
                        "semantic", "semantic-analyze", "semantic-analysis", "analyze-code", "semantic-references" -> {
                            val analysis = CodeUseTelemetryService.semanticAnalyzeCode(
                                CodeUseSemanticAnalyzeRequest(
                                    code = req.code,
                                    sourceName = req.sourceName,
                                    limit = limit.coerceAtMost(10),
                                    callersPerSymbol = req.callersPerSymbol,
                                    sourceRadiusLines = req.sourceRadiusLines
                                )
                            )
                            CodeUseQueryResult(
                                success = analysis.success,
                                kind = "semantic-analyze",
                                message = analysis.message,
                                summary = CodeUseTelemetryService.summary(),
                                references = analysis.references,
                                relatedSources = analysis.relatedSources,
                                semanticAnalysis = analysis
                            )
                        }
                        "hot", "hot-symbols", "hot-source-symbols" -> CodeUseQueryResult(
                            success = true,
                            kind = "hot-symbols",
                            message = "Returned hot source symbol rows. Confidence values are literal: k2-resolved is semantic; source-index values are conservative static matches; textual values are fallback evidence.",
                            summary = CodeUseTelemetryService.summary(),
                            hotSymbols = CodeUseTelemetryService.hotSourceSymbols(req.window, limit)
                        )
                        "early", "early-document-symbols", "open-time", "open-only" -> CodeUseQueryResult(
                            success = true,
                            kind = "early-document-symbols",
                            message = "Returned source symbol rows used early in a document and rarely afterward.",
                            summary = CodeUseTelemetryService.summary(),
                            earlySymbols = CodeUseTelemetryService.earlyDocumentSymbols(req.document, req.earlyWindowMs, limit)
                        )
                        else -> CodeUseQueryResult(
                            success = false,
                            kind = kind,
                            message = "Unknown kind '${req.kind}'. Use summary, failures, snippets, launches, symbols, unresolved, line-callers, references-for-code, related-source-for-code, semantic-analyze, hot-symbols, or early-document-symbols."
                        )
                    }
                }
                val semanticRetrievalSearch: (SemanticRetrievalSearchRequest) -> SemanticRetrievalToolResult = { req ->
                    val result = SemanticRetrievalService.query(
                        SemanticRetrievalQueryRequest(
                            query = req.query,
                            limit = req.limit,
                            corpus = req.corpus,
                            corpora = req.corpora,
                            pathPrefix = req.pathPrefix,
                            kinds = req.kinds,
                            documentName = req.documentName,
                            boxId = req.boxId,
                            property = req.property,
                            includeCapsule = req.includeCapsule,
                            includeSource = req.includeSource
                        )
                    )
                    SemanticRetrievalToolResult(
                        success = result.success,
                        message = result.message,
                        status = result.status,
                        // Searches leave the embedder description to SemanticRetrievalStatusRequest: it was ~1k chars per call.
                        model = null,
                        availableCorpora = SemanticRetrievalService.availableCorpora,
                        results = result.results
                    )
                }
                val semanticRetrievalStatus: () -> SemanticRetrievalToolResult = {
                    val status = SemanticRetrievalService.status()
                    SemanticRetrievalToolResult(
                        success = true,
                        message = status.message,
                        status = status,
                        model = SemanticRetrievalService.modelInfo(),
                        availableCorpora = SemanticRetrievalService.availableCorpora
                    )
                }
                val semanticRetrievalRebuild: () -> SemanticRetrievalToolResult = {
                    val build = SemanticRetrievalService.rebuild()
                    SemanticRetrievalToolResult(
                        success = build.success,
                        message = build.message,
                        status = build.status,
                        model = SemanticRetrievalService.modelInfo(),
                        availableCorpora = SemanticRetrievalService.availableCorpora
                    )
                }
                val result = chatHelpers!!.chatGeneral(
                    state = state,
                    code = "",
                    lang = lang,
                    userPrompt = userMessage,
                    imageUrls = input.images,
                    listMacros = { _ ->
                        val macro = OperationTranscript.listMacros(chatDocPath)
                        MacroListResult(macro.success, macro.message, macro.macros)
                    },
                    readMacro = { req ->
                        val macro = OperationTranscript.readMacro(chatDocPath, req.name)
                        MacroReadResult(macro.success, macro.message, macro.name.ifBlank { req.name }, if (macro.success) macro.content else "", macro.operationCount)
                    },
                    writeMacro = { req ->
                        val macro = OperationTranscript.writeMacro(chatDocPath, req.name, req.content)
                        MacroWriteResult(macro.success, macro.message, macro.name.ifBlank { req.name }, macro.operationCount)
                    },
                    runMacro = { req ->
                        macroRunToolResult(chatDocPath, req, req.targetBoxes.filter { it.isNotBlank() })
                    },
                    codeUseQuery = codeUseQuery,
                    semanticRetrievalSearch = semanticRetrievalSearch,
                    semanticRetrievalStatus = semanticRetrievalStatus,
                    semanticRetrievalRebuild = semanticRetrievalRebuild,
                    agentMemory = agentMemory,
                    documentGuides = documentGuides,
                    userMemory = afield.ai.memory.UserMemory.forPerson(),
                    chatHistory = afield.ai.memory.ChatHistory.offeredFor(chatDocPath),
                    dynamicTools = DocumentToolRegistry.toolsFor(chatDocPath),
                    // The document chat had no way to edit a box before: no EditFile, no graph tools.
                    fieldGraph = chatSession?.let { afield.ai.agent.FieldGraphTools.forTurn(it) }
                )

                chatThreadByKey[fileKey] = result.threadState
                DocumentChatStore.appendTurn(chatSession, input.value, result.text)
                
                // Format response with markdown
                val responseWithChecklist = buildString {
                    append(result.text)
                    val checklistMarkdown = agentMemory.checklistMarkdown()
                    if (checklistMarkdown.isNotBlank()) {
                        append("\n\n")
                        append(checklistMarkdown)
                    }
                }
                val formattedResponse = formatMarkdown(responseWithChecklist)
                
                // Send final response
                inMain {
                    reply(Message("chat_input").payload(Chat_input(
                        value = formattedResponse,
                        phase = 20
                    )))
                }
            } catch (e: Exception) {
                inMain {
                    reply(Message("chat_input").payload(Chat_input(
                        value = "<div style='color: red;'>Error: ${e.message}</div>",
                        phase = 20
                    )))
                }
            }
        }
        
        Handled.yes
    })
}

private fun formatMarkdown(text: String): String {
    // Simple markdown formatting for chat output
    var result = text
        .replace(Regex("```([\\s\\S]*?)```"), "<pre><code>$1</code></pre>")
        .replace(Regex("`([^`]+)`"), "<code>$1</code>")
        .replace(Regex("\\*\\*([^*]+)\\*\\*"), "<strong>$1</strong>")
        .replace(Regex("\\*([^*]+)\\*"), "<em>$1</em>")
        .replace("\n", "<br/>")
    return result
}

/**
 * An evaluation failure as the model and the person should read it: the exception's type as well as its
 * message. A NoClassDefFoundError's message is only a class name, which read as an error in the expression;
 * it means Field's own classes were rewritten under the running JVM (a rebuild), and the JVM keeps failing
 * that call until Field restarts.
 */
internal fun evaluationFailureMessage(throwable: Throwable): String {
    val text = "${throwable::class.java.simpleName}: ${throwable.message ?: ""}".trimEnd(':', ' ')
    return afield.ai.conversation.FieldStaleClasses.messageFor(throwable)?.let { "$text. $it" } ?: text
}
