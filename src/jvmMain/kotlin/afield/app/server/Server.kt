@file:OptIn(DelicateCoroutinesApi::class)

package afield.app.server

import afield.document.graph.openKey
import afield.math.statistics.sortedQuantile
import afield.math.statistics.QuantileMethod
import afield.document.text.TEXT_FRAME_REVIEW
import afield.document.text.TEXT_RUN_ANCHOR
import afield.document.text.reviewTextSuggestion
import afield.app.protocol.TextFrameReviewReply
import afield.app.protocol.TextFrameReviewRequest
import afield.document.text.applyTextRunClipboardEdit
import afield.document.text.textRunSources
import afield.document.text.validateTextRunAnchor
import afield.animation.keyframes.Handle
import afield.app.diagnostics.named
import afield.app.protocol.AgentOpenDocument
import afield.app.protocol.LinesDrag
import afield.app.protocol.LinesView
import afield.app.protocol.FLineHoverEvent
import afield.data.table.cell
import afield.data.table.div
import afield.data.table.minus
import afield.data.table.plus
import afield.data.table.rem
import afield.data.table.times
import afield.document.properties.PropertyBag
import afield.document.workspace.WelcomeEntry
import afield.runtime.execution.BoxExecution
import afield.runtime.execution.launches
import afield.runtime.execution.plus
import afield.runtime.kotlin.cache
import afield.runtime.lifecycle.Frames
import afield.runtime.lifecycle.ReleasePolicy
import afield.runtime.lifecycle.RunScope
import afield.runtime.lifecycle.forever
import afield.runtime.lifecycle.loop
import afield.runtime.lifecycle.plus
import afield.runtime.lifecycle.rem
import afield.runtime.lifecycle.then
import afield.tools.docs.DocsUiDriver
import afield.tools.docs.DocsUiRecorder
import afield.tools.docs.format
import afield.tools.docs.screenshot
import afield.ui.notation.custom
import afield.ui.notation.long
import afield.ui.notation.string
import afield.ui.notation.with
import afield.ui.output.button
import afield.ui.output.checkbox
import afield.ui.output.getFileUploadData
import afield.ui.output.history
import afield.ui.output.logs
import afield.ui.output.md
import afield.ui.output.slider
import afield.ui.output.templates.templates
import afield.ui.output.toggle
import afield.ui.output.transcript
import afield.ui.output.tree
import afield.ui.visualization.ToHTML
import afield.ui.visualization.h
import afield.ui.visualization.h2
import afield.ui.visualization.typed

import afield.ai.tools.AiToolUseImprovementMonitor
import afield.app.diagnostics.CodeUseSemanticAnalyzeRequest
import afield.app.diagnostics.CodeUseTelemetryService
import afield.app.diagnostics.LatencySpans
import afield.app.notifications.notify
import afield.app.protocol.AgentOpenPlaywrightResponse
import afield.app.protocol.AllLayersResult
import afield.app.protocol.CheckboxUpdate
import afield.app.protocol.ColorUpdate
import afield.app.protocol.Completion
import afield.app.protocol.CompletionInteractionEvent
import afield.app.protocol.CompletionRequest
import afield.app.protocol.KotlinDiagnosticsRequest
import afield.app.protocol.KotlinDiagnosticsResponse
import afield.runtime.completion.AaCompletionClient
import afield.app.protocol.CompletionResolveRequest
import afield.app.protocol.CompletionResolveResult
import afield.app.protocol.ControllerControl
import afield.app.protocol.ControllerSelectionState
import afield.app.protocol.CopyBoxes
import afield.app.protocol.CopyBoxesResult
import afield.app.protocol.CustomMarkingFire
import afield.app.protocol.CustomMarkingRequest
import afield.app.protocol.CustomMarkingResponse
import afield.app.protocol.DebugProbeEvent
import afield.app.protocol.DebugProbeRequest
import afield.app.protocol.DebugSourceProbeRequest
import afield.app.protocol.ExportDocumentResult
import afield.app.protocol.FLineAddLine
import afield.app.protocol.FLineAppendLine
import afield.app.protocol.FLineBeginLine
import afield.app.protocol.FLineClearSession
import afield.app.protocol.FLineClick
import afield.app.protocol.FLineEndLine
import afield.app.protocol.FLineTranslatePoints
import afield.app.protocol.FileUploadUpdate
import afield.app.protocol.Handled
import afield.app.protocol.Hello
import afield.app.protocol.LineNoteReply
import afield.app.protocol.LineNoteRequest
import afield.app.protocol.LineNoteSegment
import afield.app.protocol.LiveOutputIframeReply
import afield.app.protocol.MacroTranscriptCommandRequest
import afield.app.protocol.MacroTranscriptCommandResponse
import afield.app.protocol.Message
import afield.app.protocol.Metadata
import afield.app.protocol.Notify
import afield.app.protocol.PasteBoxes
import afield.app.protocol.PasteBoxesResult
import afield.app.protocol.PerformActionResult
import afield.app.protocol.Perform_action
import afield.app.protocol.ProvisionalAcceptedValue
import afield.app.protocol.ProvisionalTarget
import afield.app.protocol.SetActiveLayer
import afield.app.protocol.SetVisibleLayers
import afield.app.protocol.Set_animated_rect
import afield.app.protocol.Set_rect
import afield.app.protocol.Set_rects
import afield.app.protocol.Rect
import afield.app.protocol.Set_string
import afield.app.protocol.SharedUiIntent
import afield.app.protocol.SlideShowCommand
import afield.app.protocol.SliderUpdate
import afield.app.protocol.SourceCardRequest
import afield.app.protocol.SourceCardResult
import afield.app.protocol.SourceFileResponse
import afield.app.protocol.StringUpdate
import afield.app.protocol.SymbolContextRequest
import afield.app.protocol.StackSLRegion
import afield.app.protocol.StackSLRegionsRequest
import afield.app.protocol.StackSLRegionsResponse
import afield.app.protocol.Vec2Update
import afield.app.protocol._send
import afield.app.protocol.computeIfAbsent
import afield.app.protocol.handle
import afield.app.protocol.handlers
import afield.app.protocol.payload
import afield.app.protocol.put
import afield.app.protocol.rawHandlers
import afield.app.protocol.send
import afield.app.settings.PersistentString
import afield.app.settings.PersonalLayer
import afield.app.settings.UserKeybindingsManager
import afield.audio.synth.*
import afield.data.table.get
import afield.document.graph.Box
import afield.document.graph.actionTable
import afield.document.graph.autorun
import afield.document.graph.box
import afield.document.graph.collectAllNestedBoxes
import afield.document.graph.currentActionProperty
import afield.document.graph.doResync
import afield.document.graph.formatBoxCountMessage
import afield.document.graph.gather
import afield.document.graph.isTrue
import afield.document.graph.layerFrames
import afield.document.graph.layers
import afield.document.graph.needsResync
import afield.document.graph.nested
import afield.document.graph.notes
import afield.document.graph.offline
import afield.document.graph.retireBoxes
import afield.document.graph.stopTrackedJobs
import afield.document.graph.syncExecutionStatus
import afield.document.graph.textPropertyValue
import afield.document.persistence.DocumentShutdownFlush
import afield.document.persistence.FileWatchManager
import afield.document.persistence.SavingContext
import afield.document.properties.PropertyDependencies
import afield.document.workspace.AgentWorktreeActionRequest
import afield.document.workspace.AgentWorktreeActionResponse
import afield.document.workspace.AiProviderModelSettings
import afield.document.workspace.LocalAiConnectionRequest
import afield.document.workspace.AiSettingsStatus
import afield.document.workspace.AiSettingsUpdateRequest
import afield.document.workspace.AiSettingsUpdateResponse
import afield.document.workspace.AiToolUseImprovementClearRequest
import afield.document.workspace.AiToolUseImprovementRunRequest
import afield.document.workspace.DocumentTagsUpdateRequest
import afield.document.workspace.DuplicateDocumentRequest
import afield.document.workspace.FieldPreferences
import afield.document.workspace.FieldPreferencesUpdateRequest
import afield.runtime.lifecycle.BoxInstrumentation
import afield.runtime.lifecycle.BoxInstrumentationRequest
import afield.document.workspace.FieldPreferencesUpdateResponse
import afield.document.workspace.GcPauseStats
import afield.document.workspace.MavenDependencyRequest
import afield.document.workspace.MavenRepositoryRequest
import afield.document.workspace.MavenResolveRequest
import afield.document.workspace.OscEditorLearnRequest
import afield.document.workspace.OscEditorLearnResponse
import afield.document.workspace.ProjectAddDocumentRequest
import afield.document.workspace.ProjectCreateRequest
import afield.document.workspace.ProjectDeleteRequest
import afield.document.workspace.RevealDocumentRequest
import afield.document.workspace.RevealDocumentResponse
import afield.document.workspace.RunningDocumentEntry
import afield.document.workspace.RuntimeAotCacheStatus
import afield.document.workspace.RuntimeInfo
import afield.document.workspace.StartingPointOpenRequest
import afield.document.workspace.WelcomeChangelogEntry
import afield.document.workspace.WelcomeChangelogResponse
import afield.document.workspace.WelcomeDocsResponse
import afield.document.workspace.WorkspaceLastDocument
import afield.document.workspace.WorkspaceSearchResponse
import afield.document.workspace.WorkspaceSwitchRequest
import afield.document.workspace.WorkspaceSwitchResponse
import afield.document.workspace.acceptAllProvisional
import afield.document.workspace.acceptProvisional
import afield.document.workspace.addDocumentToWorkspaceProject
import afield.document.workspace.createWorkspaceProject
import afield.document.workspace.defaultImportClassBlacklist
import afield.document.workspace.deleteWorkspaceProject
import afield.document.workspace.duplicateWorkspaceDocument
import afield.document.workspace.exportTaggedDocumentsZip
import afield.document.workspace.listWorkspaceProjects
import afield.document.workspace.metadata
import afield.document.workspace.openStartingPointIntoWorkspace
import afield.document.workspace.parseRecentDocuments
import afield.document.workspace.recordAcceptedProvisionalValue
import afield.document.workspace.registerTemplate
import afield.document.workspace.rejectAllProvisional
import afield.document.workspace.rejectProvisional
import afield.document.workspace.resolveWorkspaceDocumentDir
import afield.document.workspace.searchStartingPoints
import afield.document.workspace.searchTemplateStartingPoints
import afield.document.workspace.searchWorkspace
import afield.document.workspace.sendProvisionalSet
import afield.document.workspace.startingPoints
import afield.document.workspace.summarizeWelcomeCandidate
import afield.document.workspace.templateStartingPoints
import afield.document.workspace.updateDocumentTags
import afield.document.workspace.updateRecentDocuments
import afield.document.workspace.welcomeDir
import afield.document.workspace.welcomeDirCandidates
import afield.graphics.vulkan.*
import afield.media.stream.*
import afield.media.video.*
import afield.runtime.completion.CompletionDocDrafts
import afield.runtime.completion.CompletionInteractionLogger
import afield.runtime.completion.GlslCompletionSupport
import afield.runtime.completion.KotlinCompletionSupport
import afield.runtime.execution.KotlinExecution
import afield.runtime.kotlin.CompletionTokenBounds
import afield.runtime.kotlin.MavenClasspathManager
import afield.runtime.kotlin.getTokenBounds
import afield.runtime.kotlin.initializeClassCache
import afield.runtime.lifecycle.Runloop
import afield.runtime.lifecycle.early
import afield.runtime.lifecycle.end
import afield.runtime.lifecycle.frames
import afield.runtime.lifecycle.gather
import afield.runtime.lifecycle.inMain
import afield.runtime.lifecycle.installHandlers
import afield.runtime.lifecycle.map
import afield.runtime.lifecycle.plugins
import afield.runtime.lifecycle.runAll
import afield.tools.automation.AgentWorktreeManager
import afield.tools.automation.FlightRecorder
import afield.tools.automation.OperationTranscript
import afield.ui.output.LiveOutputIframeBridge
import afield.ui.output.column
import afield.ui.output.controllerControlsForBox
import afield.ui.output.getCheckboxCallback
import afield.ui.output.getColorCallback
import afield.ui.output.getFLineClickCallback
import afield.ui.output.getFileUploadCallback
import afield.ui.output.getSliderCallback
import afield.ui.output.deliverControlCallback
import afield.ui.output.getStringCallback
import afield.ui.output.getVec2Callback
import afield.ui.output.stats
import afield.ui.output.storeFileUploadData
import afield.ui.output.templates.filter
import afield.ui.output.toIntersection
import afield.ui.output.update
import afield.ui.output.updateControllerControlValue
import afield.ui.slides.SlideShowInstance
import afield.ui.slides.slideShow
import afield.ui.visualization.DataFrameVisualizer
import afield.ui.visualization.ValueVisualizer
import afield.ui.visualization.registerArrayControlUpdateHandler
import afield.ui.output.registerFileChooserHandler

import afield.ai.compat.Ai4CompletionDoc
import afield.ai.completion.AI4_AUTO_NAME_PROPERTY
import afield.ai.completion.AI4_AUTO_NAME_SIGNATURE_PROPERTY
import afield.ai.models.AiSettingsSaveRequest
import afield.ai.models.aiProviderStatus
import afield.ai.models.checkLocalAiConnection
import afield.ai.models.localAiFeedback
import afield.ai.models.aiSettingsEnvironmentOverrides
import afield.ai.models.readLocalAiCredential
import afield.ai.models.configuredAiBaseUrl
import afield.ai.models.configuredAiModelSettings
import afield.ai.models.saveAiSettings
import afield.ai.completion.Ai4KotlinAutocomplete
import afield.ai.retrieval.SemanticRetrievalQueryRequest
import afield.ai.retrieval.SemanticRetrievalService
import afield.ai.retrieval.SemanticRetrievalConfigSaveRequest
import afield.ai.retrieval.SemanticRetrievalDeleteCacheRequest
import afield.ai.retrieval.SemanticRetrievalDownloadRequest
import afield.app.diagnostics.debug.RuntimeDebugProbeService
import afield.media.stream.FieldRTTStreamer
import afield.graphics.vulkan.util.FramePresentationLog
import afield.graphics.vulkan.util.Options
import afield.geometry.path.getFLineEditSession
import afield.app.diagnostics.logging.SaveReloadLog
import afield.app.diagnostics.logging.lblock
import afield.app.diagnostics.logging.lprint
import afield.app.diagnostics.logging.lprintln
import afield.lang.python.PythonInterface
import afield.lang.python.PythonSettingsRequest
import afield.app.server.refreshFileProxyBoxes
import afield.app.server.refuseUnlessSameSiteDocsClient
import afield.app.server.installFieldAudioProxyRoutes
import afield.app.server.installByteViewerRoutes
import afield.app.server.installSignalViewerRoutes
import afield.app.server.installDocsAnnotationRoutes
import afield.app.server.installTerminalRoutes
import afield.media.webrtc.installWebRTCSignalingRoutes
import afield.app.server.docsAccessPolicy
import afield.app.server.SEC_FETCH_SITE_HEADER
import afield.app.server.DocsAccessPolicy
import afield.app.server.docsFlagEnabled
import afield.app.server.isSameSiteRequest
import afield.app.server.installDocumentGuideRoutes
import afield.ai.conversation.chatlog.installChatlogRoutes
import afield.app.server.installControllerRoutes
import afield.app.server.broadcastControllerControlUpdates
import afield.app.server.recordControllerOutputMessage
import afield.app.server.recordControllerSelection
import afield.app.server.FileProxyWriteResult
import afield.app.server.writeFileProxyContents
import afield.runtime.execution.begin
import afield.app.commands.Action
import com.sun.management.GarbageCollectionNotificationInfo
import com.aallam.openai.api.BetaOpenAI
import com.microsoft.playwright.*
import com.microsoft.playwright.options.LoadState
import com.microsoft.playwright.options.WaitUntilState
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.http.content.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.autohead.*
import io.ktor.server.plugins.compression.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.plugins.partialcontent.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.websocket.*
import io.ktor.websocket.*
import io.ktor.websocket.Frame
import kotlinx.coroutines.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import afield.math.linalg.Vector2f
import afield.math.linalg.Vector4f
import java.awt.Desktop
import java.io.File
import java.lang.management.ManagementFactory
import java.net.BindException
import java.net.URI
import java.net.ServerSocket
import java.net.URLEncoder
import java.nio.file.Paths
import java.security.KeyStore
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.management.Notification
import javax.management.NotificationEmitter
import javax.management.openmbean.CompositeData
import kotlin.concurrent.thread
import kotlin.system.exitProcess
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import afield.ui.escapeHtmlText

/**
 * The Field server: the Ktor HTTPS and WebSocket application that holds open documents, runs box
 * code and answers the browser's RPC messages.
 *
 * [Server] starts the HTTPS listener (and the loopback HTTP mirror), mounts the `/ws` socket and
 * the static and iframe routes such as `/browse`, `/inspect` and `/logs`, and installs the message
 * handlers. Each connected browser has a [SessionInformation] for the document it shows;
 * [sessions] maps sockets to those, and [documents] maps document names to them.
 * [OutputBackPressure] limits how much box output is in flight to a client at once. Command-line
 * options such as `--workspace` and `--document` are read here as [home] and [documentArgument].
 */


/***
 */

private val serverStartedAtEpochMs = System.currentTimeMillis()

@Serializable
private data class FieldInstanceInfo(
    val repoRoot: String,
    val startedAtEpochMs: Long,
    val pid: Long,
    /**
     * The workspace directory *this server* resolves document names against — [home], canonicalised.
     *
     * Reported because no client could previously find it out. An agent client passes its own
     * `--workspace` argument, but that argument only ever reaches a server the client **launched**;
     * when it attaches to a server someone else started, its `--workspace` decides nothing and this
     * `home` decides everything (`resolveDocumentTarget` in `agent_backdoor.kt` builds a session key
     * as `home + "/" + documentName`). Without this field `field_backdoor.py status` could only echo
     * the request back, which made "verify the workspace before editing" a check that could not fail.
     */
    val workspace: String,
)

private object GcPauseMonitor {
    private const val sampleCapacity = 2048
    private val lock = Any()
    private val pauseDurationsMs = ArrayDeque<Long>()
    private val observedCount = AtomicLong(0)
    private val latestPauseMs = AtomicLong(0)

    @Volatile
    private var collectorCount = 0

    @Volatile
    private var monitoring = false

    init {
        start()
    }

    private fun start() {
        val collectors = ManagementFactory.getGarbageCollectorMXBeans()
        collectorCount = collectors.size
        collectors.forEach { collector ->
            val emitter = collector as? NotificationEmitter ?: return@forEach
            emitter.addNotificationListener(
                { notification: Notification, _ ->
                    if (notification.type != GarbageCollectionNotificationInfo.GARBAGE_COLLECTION_NOTIFICATION) {
                        return@addNotificationListener
                    }
                    val userData = notification.userData as? CompositeData ?: return@addNotificationListener
                    val info = GarbageCollectionNotificationInfo.from(userData)
                    record(info.gcInfo.duration)
                },
                null,
                null
            )
        }
        monitoring = collectors.any { it is NotificationEmitter }
    }

    private fun record(durationMs: Long) {
        latestPauseMs.set(durationMs)
        observedCount.incrementAndGet()
        synchronized(lock) {
            pauseDurationsMs.addLast(durationMs)
            while (pauseDurationsMs.size > sampleCapacity) {
                pauseDurationsMs.removeFirst()
            }
        }
    }

    fun stats(): GcPauseStats {
        val snapshot = synchronized(lock) { pauseDurationsMs.toList() }
        if (snapshot.isEmpty()) {
            return GcPauseStats(
                monitoring = monitoring,
                collectorCount = collectorCount,
                observedCount = observedCount.get(),
                sampleCapacity = sampleCapacity,
                latestPauseMs = latestPauseMs.get()
            )
        }

        val sorted = snapshot.sorted()
        fun percentile(percent: Double): Double =
            sortedQuantile(sorted.size, percent, QuantileMethod.NEAREST_RANK) { sorted[it].toDouble() }

        val median = sortedQuantile(sorted.size, 0.5) { sorted[it].toDouble() }

        return GcPauseStats(
            monitoring = monitoring,
            collectorCount = collectorCount,
            observedCount = observedCount.get(),
            sampleCount = snapshot.size,
            sampleCapacity = sampleCapacity,
            medianPauseMs = median,
            p95PauseMs = percentile(0.95),
            maxPauseMs = sorted.last(),
            latestPauseMs = latestPauseMs.get()
        )
    }
}

private val gcPauseMonitor = GcPauseMonitor

private fun systemProperty(name: String): String = System.getProperty(name).orEmpty()

private fun booleanSystemProperty(name: String): Boolean =
    systemProperty(name).trim().lowercase() in setOf("1", "true", "yes", "on", "enabled")

private fun firstRuntimeArgValue(inputArguments: List<String>, prefix: String): String =
    inputArguments.firstOrNull { it.startsWith(prefix) }?.removePrefix(prefix).orEmpty()

private fun currentAotCacheStatus(inputArguments: List<String>): RuntimeAotCacheStatus {
    val activeCache = firstRuntimeArgValue(inputArguments, "-XX:AOTCache=")
    if (activeCache.isNotBlank()) {
        return RuntimeAotCacheStatus(
            state = "working",
            summary = "working",
            cachePath = activeCache,
            autoGenerate = booleanSystemProperty("afield.aot.autoGenerate"),
            attempted = true,
            detail = "JVM launched with -XX:AOTCache."
        )
    }

    val outputCache = firstRuntimeArgValue(inputArguments, "-XX:AOTCacheOutput=")
    if (outputCache.isNotBlank()) {
        return RuntimeAotCacheStatus(
            state = "rebuilding",
            summary = "rebuilding",
            cachePath = outputCache,
            autoGenerate = true,
            attempted = true,
            detail = "Training JVM is writing -XX:AOTCacheOutput."
        )
    }

    val state = systemProperty("afield.aot.state").ifBlank { "not-attempted" }
    val cachePath = systemProperty("afield.aot.cache.path")
    val summary = systemProperty("afield.aot.summary").ifBlank {
        when (state) {
            "disabled" -> "not attempted"
            "missing" -> "missing"
            "stale" -> "stale"
            else -> "not attempted"
        }
    }
    val detail = systemProperty("afield.aot.detail")

    return RuntimeAotCacheStatus(
        state = state,
        summary = summary,
        cachePath = cachePath,
        autoGenerate = booleanSystemProperty("afield.aot.autoGenerate"),
        attempted = booleanSystemProperty("afield.aot.attempted"),
        detail = detail
    )
}

private fun currentRuntimeInfo(): RuntimeInfo {
    val runtime = Runtime.getRuntime()
    val runtimeMxBean = ManagementFactory.getRuntimeMXBean()
    val inputArguments = runtimeMxBean.inputArguments
    return RuntimeInfo(
        javaVersion = systemProperty("java.version"),
        javaRuntimeName = systemProperty("java.runtime.name"),
        javaRuntimeVersion = systemProperty("java.runtime.version"),
        javaVmName = systemProperty("java.vm.name"),
        javaVmVendor = systemProperty("java.vm.vendor"),
        javaVmVersion = systemProperty("java.vm.version"),
        javaVendor = systemProperty("java.vendor"),
        javaHome = systemProperty("java.home"),
        runtimeVersion = Runtime.version().toString(),
        osName = systemProperty("os.name"),
        osVersion = systemProperty("os.version"),
        osArch = systemProperty("os.arch"),
        processId = ProcessHandle.current().pid(),
        uptimeMs = System.currentTimeMillis() - serverStartedAtEpochMs,
        inputArguments = inputArguments,
        availableProcessors = runtime.availableProcessors(),
        maxMemoryBytes = runtime.maxMemory(),
        totalMemoryBytes = runtime.totalMemory(),
        freeMemoryBytes = runtime.freeMemory(),
        aotCacheStatus = currentAotCacheStatus(inputArguments),
        gcPauseStats = gcPauseMonitor.stats(),
        runloopTimingStats = Runloop.runLoop.timingStats(),
        runloopSchedulingStatus = Runloop.runLoop.schedulingStatus(),
        boxInstrumentation = BoxInstrumentation.status()
    )
}

class SessionInformation(
    val filename: String,
    val documentName: String = filename,
    var boxes: ConcurrentHashMap<String, Box> = ConcurrentHashMap<String, Box>(),
    var root: Box,
    // ConcurrentHashMap.newKeySet, not mutableSetOf: doResync's `enqueue` and syncExecutionStatus
    // fan out over this set on the main runloop, while the websocket frame loop sweeps closed sockets
    // out of it (`sessions.entries.removeIf { ... detachDocumentSession(...) }`) on a Ktor IO thread and
    // the backdoor adds to it. Fan-out order across clients is not meaningful. See PropertyBag.kt for
    // the family this belongs to.
    var sessions: MutableSet<WebSocketSession> = ConcurrentHashMap.newKeySet<WebSocketSession>(),
    var topologyGeneration: Int = 0,
    var autorunTriggered: Boolean = false,
    val ephemeral: Boolean = false,
    /**
     * This session may read its document but must never write back to it.
     *
     * Distinct from [ephemeral], which also means "not a real document at all": no welcome
     * listing, a synthesised session key, `scratch=1` in the client URL, dropped from `documents`
     * on detach. A read-only session is a genuine named document opened with the write path
     * switched off, so it stays listed, keeps its real path, and looks normal to the client.
     *
     * Defaults from [ReadOnlyDocuments.global] so `./field.sh --read-only` covers every session in
     * the process without each construction site having to know about it.
     */
    val readOnly: Boolean = ReadOnlyDocuments.global
) {
    /** Shared Kotlin declarations and their classloader belong to this document session. */
    val documentTypes = afield.runtime.kotlin.DocumentTypes(this)

    /** The latest `viewport` a browser reported for this document; see [Box.viewport]. */
    @Volatile
    var viewport: Rect? = null

    /** The latest per-pane visible world rects a browser reported; see [Box.viewports]. */
    @Volatile
    var viewports: List<Rect> = emptyList()

    /**
     * Keep this document's windows and running boxes when its last client leaves; see
     * `AgentOpenDocument.keepRunning`. Set by an automation client that asked for it.
     */
    @Volatile
    var keepRunningWhenDetached: Boolean = false

    /**
     * False when nothing in this session may reach the document's directory on disk.
     *
     * One predicate for the four write gates: the autosave loop, `set-string`'s sidecar marking,
     * `Box.setPropertyRaw`'s, and the agent backdoor's.
     */
    val writesToDisk: Boolean get() = !ephemeral && !readOnly

    @Volatile
    var loading: Boolean = false

    /**
     * Whether this document was already on disk when it was first opened.
     *
     * Set once by `attachDocumentSession`, *before* the load that creates the directory, and
     * reported to agents as `documentExisted`. Sticky for the life of the session on purpose:
     * a later `agent-snapshot` should answer the same question the same way.
     */
    @Volatile
    var documentExisted: Boolean = false

    /** Whether the open that produced this session joined a document already held in memory. */
    @Volatile
    var attachedToLiveDocument: Boolean = false

    // Sessions the agent backdoor created/loaded. Used to skip AI auto box-naming for them — an
    // agent's boxes have deliberate names (e.g. window/sender) that the auto-namer must not rewrite.
    @Volatile
    var agentManaged: Boolean = false

    /**
     * Whether a person is looking at this document now: some attached client is neither an agent
     * backdoor socket nor the headless capture browser ([automationSockets]). Unlike [agentManaged],
     * which stays set once an agent has touched the document, this follows who is attached.
     */
    val watchedByPerson: Boolean get() = sessions.any { it !in automationSockets }

    // Track sidecar-bearing properties that need to be written to disk on next save.
    val pendingSidecarSaves = ConcurrentHashMap.newKeySet<Pair<String, String>>()

    /**
     * [afield.document.persistence.PersistedFingerprint] of this document when it last matched disk:
     * set when the loader has read it and at every save; null for a document never read or saved.
     * A save is due when the current fingerprint differs, even with nothing in [pendingSidecarSaves].
     */
    @Volatile
    var savedFingerprint: Long? = null

    /** The per-property hashes behind [savedFingerprint], for the unmarked-edit tripwire. */
    @Volatile
    var savedFingerprintEntries: Map<Pair<String, String>, Long>? = null
    private val pendingSidecarSaveVersions = ConcurrentHashMap<Pair<String, String>, Long>()
    private val propertySyncSequences = ConcurrentHashMap<Pair<String, String>, AtomicLong>()
    private val pendingPropertySyncOrigins = ConcurrentHashMap<Pair<String, String>, PropertySyncOrigin>()

    // Layers system state
    var visibleLayers: MutableSet<String> = mutableSetOf("default")
    var activeLayer: String? = null

    private val fileWatchLock = Any()
    private var _fileWatchManager: FileWatchManager? = null

    /**
     * What watches this document's folder, started when first asked for. There is one: a second, made when two saves
     * asked together, is told of no save, so it takes each for an outside edit and puts the file back over later changes.
     */
    val fileWatchManager: FileWatchManager
        get() = synchronized(fileWatchLock) {
            _fileWatchManager ?: FileWatchManager(this).also {
                it.start()
                _fileWatchManager = it
            }
        }

    fun markSidecarPending(uid: String, property: String) {
        val key = uid to property
        pendingSidecarSaves += key
        pendingSidecarSaveVersions[key] = System.nanoTime()
    }

    fun hasPendingSidecarSave(uid: String, property: String): Boolean {
        return pendingSidecarSaves.contains(uid to property)
    }

    fun pendingSidecarSnapshot(): Map<Pair<String, String>, Long> {
        return pendingSidecarSaves.associateWith { pendingSidecarSaveVersions[it] ?: 0L }
    }

    fun clearSavedSidecars(snapshot: Map<Pair<String, String>, Long>) {
        snapshot.forEach { (key, version) ->
            if (pendingSidecarSaveVersions[key] == version) {
                pendingSidecarSaves.remove(key)
                pendingSidecarSaveVersions.remove(key)
            }
        }
    }

    fun recordPropertySyncOrigin(uid: String, property: String, value: String, clientId: String?, clientSequence: Long?) {
        if (clientId == null || clientSequence == null) return
        pendingPropertySyncOrigins[uid to property] = PropertySyncOrigin(value, clientId, clientSequence)
    }

    fun nextSetStringSync(uid: String, property: String, value: String): Set_string {
        val key = uid to property
        val sequence = propertySyncSequences
            .computeIfAbsent(key) { AtomicLong(0L) }
            .incrementAndGet()
        val origin = pendingPropertySyncOrigins[key]
            ?.takeIf { it.value == value }
            ?.also { pendingPropertySyncOrigins.remove(key, it) }
        return Set_string(
            uid = uid,
            property = property,
            value = value,
            syncSequence = sequence,
            clientId = origin?.clientId,
            clientSequence = origin?.clientSequence
        )
    }

    /**
     * Tear this document's runtime down: stop every running box, dispose any Field 4
     * renderer/window its boxes own, and dispose each box's Kotlin engine.
     *
     * Renderers so closing a document (or detaching its last session) releases the native
     * GLFW/Vulkan surface instead of leaking it into `Window.openWindows`; engines so re-opening
     * scratch documents in a long-lived session does not leak FIR/metadata per box. Running boxes
     * because disposing an engine does not stop what it launched: a `loop {}`, an audio patch or a
     * process used to outlive its document's last client, still running on an engine that was gone.
     *
     * Whether to tear down at all is the caller's decision, not this function's: the detach path,
     * `cleanupDetachedSession`, returns before calling this for a named document whose
     * [keepRunningWhenDetached] is set, which is how that flag keeps "windows and running boxes"
     * as its KDoc says. Called, this always tears down.
     */
    fun cleanup() {
        afield.document.workspace.KitRuntime.deactivate(this)
        if (File(filename, afield.document.workspace.KitInstances.RECORD).isFile) autorunTriggered = false
        synchronized(fileWatchLock) {
            _fileWatchManager?.stop()
            _fileWatchManager = null
        }
        retireBoxes(boxes.values.toList(), "session-cleanup")
        // A closed document leaves no reactive bookkeeping behind: write its dependency record
        // (so the next open still remembers it), then drop the in-memory copies.
        runCatching { PropertyDependencies.flush(this, force = true) }
        PropertyDependencies.forget(filename)
        afield.runtime.lifecycle.ReactiveRuns.forgetDocument(filename)
    }
}

private data class PropertySyncOrigin(
    val value: String,
    val clientId: String,
    val clientSequence: Long
)

private fun readWelcomeChangelog(limit: Int = 30): WelcomeChangelogResponse {
    return try {
        val process = ProcessBuilder(
            "git",
            "log",
            "--pretty=format:%h%x09%ct%x09%s",
            "-n",
            limit.coerceIn(1, 100).toString()
        )
            .directory(File("."))
            .redirectErrorStream(true)
            .start()

        if (!process.waitFor(2, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            return WelcomeChangelogResponse(emptyList())
        }

        if (process.exitValue() != 0) {
            return WelcomeChangelogResponse(emptyList())
        }

        val entries = process.inputStream.bufferedReader().useLines { lines ->
            lines.mapNotNull { line ->
                val parts = line.split('\t', limit = 3)
                if (parts.size != 3) return@mapNotNull null
                val committedEpochMs = (parts[1].toLongOrNull() ?: return@mapNotNull null) * 1000L
                WelcomeChangelogEntry(
                    hash = parts[0],
                    committedEpochMs = committedEpochMs,
                    summary = parts[2]
                )
            }.toList()
        }
        WelcomeChangelogResponse(entries)
    } catch (_: Exception) {
        WelcomeChangelogResponse(emptyList())
    }
}

fun updateBoxVisibility(box: Box, sessionInfo: SessionInformation) {
    val boxLayers = parseLayersList(box.layers)
    val isVisible = boxLayers.any { layer -> sessionInfo.visibleLayers.contains(layer) }
    box.visible = isVisible
}

fun parseLayersList(layersString: String): List<String> {
    return layersString.split(",").map { it.trim() }.filter { it.isNotEmpty() }
}

/**
 * Run once for each document when it has loaded, beside its autorun boxes ([scheduleAutorunBoxes]). AI4 uses it
 * to arm the build waits saved with its box chats again after a restart.
 */
val documentReadyHooks = java.util.concurrent.CopyOnWriteArrayList<(SessionInformation) -> Unit>()

fun SessionInformation.scheduleAutorunBoxes(delayMs: Long = 500L) {
    if (autorunTriggered) return
    afield.document.workspace.KitRuntime.activate(this)
    autorunTriggered = true
    val ordered = afield.document.workspace.KitRuntime.launchBoxes(this).orEmpty()
    autorunBoxes(boxes.values.filterNot { it in ordered }, delayMs)
    documentReadyHooks.forEach { hook ->
        runCatching { hook(this) }.onFailure { lprintln("warning,server", "document-ready hook failed for $documentName: ${it.message}") }
    }
}

fun SessionInformation.autorunBoxes(targetBoxes: Collection<Box>, delayMs: Long = 500L) {
    GlobalScope.launch {
        delay(delayMs)

        // Wait for all boxes to be online before starting autorun
        val allBoxes = boxes.values.filter { it.id != "root" && !it.getPropertyRaw("_tombstone").isTrue() }
        var attempts = 0
        while (allBoxes.any { it.offline } && attempts < 100) {
            delay(100)
            attempts++
        }
        // Autorun code may use a shared Kotlin box's classes, which exist once that box has run.
        documentTypes.awaitRestored()

        // Each box is judged on its own: one box whose autorun cannot be read must not end autorun
        // for the rest of the document, which is what a ClassCastException here used to do.
        targetBoxes.filter { box ->
            try {
                box.autorun && box.id != "root" && !box.getPropertyRaw("_tombstone").isTrue()
            } catch (t: Throwable) {
                lprintln("warning,autorun", "autorun skipped ${box.name}: ${t.message}")
                false
            }
        }
            .forEach { box ->
                launch {
                    try {
                        box.begin()
                    } catch (t: Throwable) {
                        lprintln("warning,autorun", "autorun failed for ${box.name}: ${t.message}")
                    }
                }
            }
    }
}

var sessions = ConcurrentHashMap<WebSocketSession, SessionInformation>()
var documents = ConcurrentHashMap<String, SessionInformation>()

/**
 * Open documents without writing back to them.
 *
 * Field documents get committed to repositories — this one ships six under
 * `dev_docs/agents/demos/` and a hundred more under `public/docs/assets/` — and opening one used
 * to dirty the working tree it came from. `SavingContext.save` fans out to seven producers and
 * none of them asks whose directory it is writing into.
 *
 * Two ways in, because there were two things missing. [global] is the launch-time switch:
 * `./field.sh --read-only`, or `AFIELD_READ_ONLY=1`, or `-Dafield.readOnly=true`. Per-session is
 * [SessionInformation.readOnly], which the agent backdoor's `open --read-only` sets so an agent
 * can inspect a committed demo in an otherwise normal Field.
 *
 * [blocksWritesTo] is the funnel guard. The four session-level gates stop the *interactive* save
 * loop, but `SavingContext.save` has eight call sites and some of them (`Ai4AutoBoxNamer`,
 * `FileWatchManager`) reach disk without going near the autosave loop. Checking at the funnel too
 * costs one map lookup per save and means a new call site cannot reopen the hole.
 */
object ReadOnlyDocuments {
    /**
     * Every session in this process is read-only.
     *
     * `by lazy` and not a `val` initialiser: `Server.args` is assigned in `main`, which runs after
     * class initialisation of anything the server object graph touches on the way there.
     */
    val global: Boolean by lazy {
        val fromArgs = flag("read-only")
        val fromProperty = System.getProperty("afield.readOnly")?.isAffirmative() == true
        val fromEnv = System.getenv("AFIELD_READ_ONLY")?.isAffirmative() == true
        (fromArgs || fromProperty || fromEnv).also {
            if (it) {
                lprintln(
                    "info,server",
                    "read-only documents: this Field will not write back to any document it opens"
                )
            }
        }
    }

    private fun String.isAffirmative(): Boolean =
        trim().lowercase() !in setOf("", "0", "false", "no", "off")

    /**
     * True when [documentPath] must not be written.
     *
     * Falls back to [global] when no session is open on that path, which is what a headless
     * `SavingContext.save` from a tool looks like.
     */
    fun blocksWritesTo(documentPath: String): Boolean {
        if (global) return true
        val info = documents[documentPath] ?: documents.values.firstOrNull { it.filename == documentPath }
        return info?.readOnly == true
    }

    /**
     * True when nothing [box] does may reach the filesystem.
     *
     * The box-shaped entry point, for producers that have a box rather than a path: the `saved {}`
     * delegate and the file-proxy writers. Those are not on `SavingContext.save`'s fan-out, so
     * neither [blocksWritesTo] at the funnel nor the session-level `writesToDisk` gates could see
     * them, and until 2026-09-07 all three wrote in a read-only session
     * (`ReadOnlyWriteSurfaceTest` records what each one did).
     *
     * A box with no initialised session falls back to [global] rather than to "writable". That is
     * the direction a new escape comes in from — a producer reached through a detached box — and
     * defaulting the other way would make the fallback the hole.
     *
     * Deliberately **not** `!info.writesToDisk`: that would also block `ephemeral` sessions, whose
     * whole point is a scratch document in a temp directory that nobody minds being written to.
     * Read-only is the surprising flag, and the only one this needs to honour.
     */
    fun blocksWritesFrom(box: Box): Boolean =
        global || (box.isInsideInitialized() && box.inside.readOnly)

    /**
     * True when the *ambient* session must not write, for producers that take no box either.
     *
     * `createProxyTarget` is the case: it reads `thisSessionInfo` rather than being handed a
     * session, because the drop handler runs inside a socket's coroutine context.
     */
    fun blocksWritesFromCurrentSession(): Boolean =
        global || runCatching { thisSessionInfo.get()?.readOnly == true }.getOrDefault(false)

    /**
     * Record that a write was refused, so a refusal is never a silent no-op.
     *
     * Two channels because they answer different questions. `SaveReloadLog` is where the save/reload
     * story already lives and is what you read after the fact to find out why a file did not change;
     * `lprintln` puts it in front of whoever is watching the console now. `save-refused-read-only`
     * is the neighbouring event name used by `SavingContext.save`.
     */
    fun refuseWrite(producer: String, target: String) {
        SaveReloadLog.log("write-refused-read-only", "producer=$producer target=$target")
        lprintln("info,saving", "read-only: $producer refused to write $target")
    }
}
/**
 * File-proxy boxes whose read-only write refusal has already been shown to the user.
 *
 * Box uids, so the notification is once per proxy box rather than once per keystroke — `set-string`
 * arrives per edit. Process-wide and never pruned: it holds one string per proxy box a user has
 * tried to edit in a read-only session, which is not a leak worth a listener.
 */
private val refusedFileProxyWritesReported = ConcurrentHashMap.newKeySet<String>()

private val welcomeEventSessions = ConcurrentHashMap.newKeySet<WebSocketSession>()

// Sessions grouped by an arbitrary shared-UI context name (Hello.shaderSelectionContext; the
// query/field name predates UI intents). Every socket sharing a context receives each other's
// selection changes and short-lived UI intents, so e.g. an editor-only dock and a canvas-only
// dock behave like two projections of one workspace. Server-mediated because separate WKWebView
// processes (the visionOS docks) can't share BroadcastChannel/localStorage.
private val selectionContextSessions = ConcurrentHashMap<String, MutableSet<WebSocketSession>>()

private fun joinSelectionContext(context: String, session: WebSocketSession) {
    selectionContextSessions.getOrPut(context) { ConcurrentHashMap.newKeySet() }.add(session)
}

private fun leaveSelectionContexts(session: WebSocketSession) {
    selectionContextSessions.values.forEach { it.remove(session) }
    selectionContextSessions.entries.removeIf { it.value.isEmpty() }
}

private fun selectionContextOf(session: WebSocketSession): String? =
    selectionContextSessions.entries.firstOrNull { it.value.contains(session) }?.key

/** The newest `line-note` request for each box, so the worker skips the ones the editor has moved past. */
private val lineNoteRequests = ConcurrentHashMap<String, LineNoteRequest>()

/** Where line notes are drawn: a provider usually renders, and must not hold up a socket or the main thread. */
private val lineNoteWorker = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "line-notes").apply { isDaemon = true } }

private val aiKotlinNotifyThrottle = ConcurrentHashMap<String, Long>()
private val aiKotlinCompletionsInFlight = AtomicInteger(0)

var min_frame_delay = 1L

/**
 * Tracks per-session back pressure for output messages.
 * When the frontend is slow to acknowledge outputs, the pending count rises.
 * Once it reaches [maxPending], new outputs are held in a rolling buffer of size [bufferSize].
 * Messages that overflow the buffer are counted as truly skipped.
 * When pressure eases, the buffered messages are flushed after the skip notification —
 * they are never counted as skipped.
 *
 * A client that loses acknowledgements would otherwise hold its slots for good. When every slot is
 * taken and none has come back for [stallMillis], the slots are taken back and output goes on.
 */
data class OutputBackPressureSnapshot(
    val pending: Int,
    val skipped: Int,
    val buffered: Int,
    val maxPending: Int,
    val bufferSize: Int
)

class OutputBackPressure(
    val maxPending: Int = 8,
    val bufferSize: Int = 4,
    val stallMillis: Long = 10_000,
    private val now: () -> Long = { System.nanoTime() / 1_000_000 }
) {
    /** When a slot was last taken from none or given back; a full house older than [stallMillis] is a stall. */
    @Volatile private var lastProgress = now()

    /** True while a check for a stall is waiting to run, so that one session has at most one. */
    internal val stallCheckWaiting = java.util.concurrent.atomic.AtomicBoolean(false)

    private val pending = java.util.concurrent.atomic.AtomicInteger(0)
    private val skipped = java.util.concurrent.atomic.AtomicInteger(0)
    /**
     * One buffered frame. [slotted] frames are back-pressured outputs and take a pending slot when
     * they leave; unslotted ones (see [enqueueBehind]) only wait their turn.
     */
    private data class Entry(val key: String?, val frame: String, val slotted: Boolean = true)

    /** A frame [drainFrames] released, and whether it took a pending slot. */
    data class Drained(val frame: String, val slotted: Boolean)

    /** Buffered frames in send order; guarded by synchronized(this). */
    private val buffer = kotlin.collections.ArrayDeque<Entry>()

    /**
     * Try to acquire a send slot.
     * Returns the number of previously *truly* skipped messages (≥ 0) if a slot is available,
     * or -1 if the caller should buffer the message instead (back-pressured).
     */
    fun tryAcquire(): Int {
        // Atomically increment only if below the limit, avoiding a TOCTOU race.
        val prev = pending.getAndUpdate { current -> if (current >= maxPending) current else current + 1 }
        if (prev >= maxPending) return -1
        if (prev == 0) lastProgress = now()
        return skipped.getAndSet(0)
    }

    /**
     * Buffer a message for later delivery (call when [tryAcquire] returns -1).
     *
     * A message with a [coalesceKey] (a `set-output`: one box's one output panel) removes the
     * buffered message with the same key and joins the tail, since only the newest content of a
     * panel is worth showing. It does not take the old entry's slot: that would move it ahead of
     * frames buffered between the two (a clear, a line), reordering what the box sent. It is
     * never evicted to make room: evicting it would lose a panel, not a
     * line. Otherwise the rolling buffer holds the last [bufferSize] unkeyed messages; older
     * entries are evicted and their count is added to [skipped] so the frontend knows how many
     * were truly dropped.
     */
    fun bufferMessage(message: String, coalesceKey: String? = null) {
        synchronized(this) {
            if (coalesceKey != null) {
                val i = buffer.indexOfFirst { it.key == coalesceKey }
                if (i >= 0) buffer.removeAt(i)
                buffer.addLast(Entry(coalesceKey, message))
                return
            }
            if (buffer.count { it.key == null && it.slotted } >= bufferSize) {
                buffer.removeAt(buffer.indexOfFirst { it.key == null && it.slotted })
                skipped.incrementAndGet()   // evicted from buffer — truly skipped
            }
            buffer.addLast(Entry(null, message))
        }
    }

    /**
     * Queue a frame that is not back-pressured (an `output-control` clear or open, say) behind
     * the buffered outputs, so it cannot overtake them. Returns false, queueing nothing, when the
     * buffer is empty: the caller sends it directly. The frame takes no slot, is never evicted
     * and never coalesces.
     */
    fun enqueueBehind(message: String): Boolean = synchronized(this) {
        if (buffer.isEmpty()) return false
        buffer.addLast(Entry(null, message, slotted = false))
        true
    }

    /** The skipped count since it was last taken, reset to zero. */
    fun takeSkipped(): Int = skipped.getAndSet(0)

    fun hasBufferedMessages(): Boolean = synchronized(this) {
        buffer.isNotEmpty()
    }

    fun snapshot(): OutputBackPressureSnapshot = synchronized(this) {
        OutputBackPressureSnapshot(
            pending = pending.get(),
            skipped = skipped.get(),
            buffered = buffer.size,
            maxPending = maxPending,
            bufferSize = bufferSize
        )
    }

    fun isDrained(): Boolean = snapshot().let {
        it.pending == 0 && it.buffered == 0 && it.skipped == 0
    }

    /**
     * Drain the rolling buffer, acquiring a pending slot for each recoverable message.
     * Returns messages that were successfully acquired; messages that still cannot
     * acquire a slot remain buffered for the next acknowledgement cycle.
     */
    fun drainBuffer(): List<String> = drainFrames().map { it.frame }

    /** [drainBuffer], saying which frames took a slot; unslotted frames leave as soon as they reach the head. */
    fun drainFrames(): List<Drained> {
        val result = mutableListOf<Drained>()
        synchronized(this) {
            if (pending.get() >= maxPending && now() - lastProgress >= stallMillis) {
                pending.set(0)
                lastProgress = now()
            }
            while (buffer.isNotEmpty()) {
                val head = buffer.first()
                if (head.slotted) {
                    val prev = pending.getAndUpdate { cur -> if (cur >= maxPending) cur else cur + 1 }
                    if (prev >= maxPending) break
                    if (prev == 0) lastProgress = now()
                }
                buffer.removeFirst()
                result.add(Drained(head.frame, head.slotted))
            }
        }
        return result
    }

    /** Release a pending slot — call when the frontend acknowledges receipt. */
    fun release() {
        // Guard against going negative if extra ACKs arrive (e.g., duplicate messages).
        pending.updateAndGet { maxOf(0, it - 1) }
        lastProgress = now()
    }

    fun releaseAndDrain(): Pair<Int, List<Drained>> {
        release()
        val skipCount = skipped.getAndSet(0)
        return skipCount to drainFrames()
    }
}

/** Per-WebSocketSession back pressure state for output messages. */
val sessionOutputPressure = ConcurrentHashMap<WebSocketSession, OutputBackPressure>()

/** True once every client attached to this document has handled all output sent so far. */
internal fun SessionInformation.outputsDelivered(): Boolean =
    sessions.all { session -> sessionOutputPressure[session]?.isDrained() != false }

private fun defaultWorkspacePath(): String =
    File(System.getProperty("user.home"), "Documents/AFieldWorkspace").absolutePath

private fun fieldUserConfigDir(): File {
    val osName = System.getProperty("os.name").lowercase(Locale.US)
    return if (osName.contains("windows")) {
        val appData = System.getenv("APPDATA")?.takeIf { it.isNotBlank() }
            ?: File(System.getProperty("user.home"), "AppData/Roaming").absolutePath
        File(appData, "AField")
    } else {
        File(System.getProperty("user.home"), ".afield")
    }
}

/** The machine-wide record every checkout shared before it became per checkout; still read as a fallback. */
private fun machineWorkspacePreferenceFile(): File =
    File(fieldUserConfigDir(), "last-workspace.txt")

/**
 * Where this checkout remembers its last workspace: `AFIELD_WORKSPACE_PREFERENCE_FILE` (set by
 * `field.sh`/`field.ps1` to `.afield-local/last-workspace.txt` beside the script), else that same
 * file when the server runs from a checkout (`./gradlew runJvm`), else the machine-wide file.
 */
private fun workspacePreferenceFile(): File {
    System.getenv("AFIELD_WORKSPACE_PREFERENCE_FILE")?.trim()?.takeIf { it.isNotEmpty() }?.let { return File(it) }
    val checkout = File(System.getProperty("user.dir"))
    if (File(checkout, "field.sh").isFile) return File(checkout, ".afield-local/last-workspace.txt")
    return machineWorkspacePreferenceFile()
}

private fun workspaceRestartLogFile(): File =
    File(fieldUserConfigDir(), "workspace-restart.log")

private fun readPersistedWorkspacePath(): String? =
    listOf(workspacePreferenceFile(), machineWorkspacePreferenceFile()).distinct().firstNotNullOfOrNull { file ->
        runCatching {
            file.takeIf { it.exists() }?.readText(Charsets.UTF_8)?.trim()?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

private fun shouldPersistWorkspacePath(): Boolean {
    val setting = System.getenv("AFIELD_SKIP_WORKSPACE_PERSIST")?.trim()?.lowercase(Locale.US)
        ?: System.getProperty("afield.skipWorkspacePersist")?.trim()?.lowercase(Locale.US)
        ?: return true
    return setting !in setOf("1", "true", "yes", "on", "enabled")
}

private fun currentAiSettingsStatus(): AiSettingsStatus {
    val status = aiProviderStatus()
    fun models(provider: String): AiProviderModelSettings = configuredAiModelSettings(provider).let {
        AiProviderModelSettings(it.flagshipModel, it.fastModel, it.fallbackModel)
    }
    return AiSettingsStatus(
        hasOpenAiPlatformKey = status.hasOpenAiPlatformKey,
        hasOpenRouterApiKey = status.hasOpenRouterApiKey,
        provider = status.provider,
        source = status.source,
        configPath = status.configPath,
        openRouterConfigPath = status.openRouterConfigPath,
        baseUrl = status.baseUrl,
        openRouterBaseUrl = configuredAiBaseUrl("openrouter"),
        localBaseUrl = configuredAiBaseUrl("local"),
        hasLocalApiKey = readLocalAiCredential() != null,
        environmentOverrides = aiSettingsEnvironmentOverrides(),
        flagshipModel = status.modelSettings.flagshipModel,
        fastModel = status.modelSettings.fastModel,
        fallbackModel = status.modelSettings.fallbackModel,
        modelsByProvider = mapOf(
            "openai" to models("openai"),
            "openrouter" to models("openrouter"),
            "anthropic" to models("anthropic"),
            "local" to models("local")
        )
    )
}

private val preferencesJson = Json { ignoreUnknownKeys = true }

private fun defaultFieldPreferences(): FieldPreferences =
    FieldPreferences(
        profiling = Options.profiling,
        framePresentationLog = Options.framePresentationLog,
        logShadercSource = Options.logShadercSource,
        enableVR = Options.enableVR,
        enableHDR = Options.enableHDR,
        openXRDebugInput = Options.openXRDebugInput,
        validate = Options.validate
    )

private fun normalizeFieldPreferences(preferences: FieldPreferences): FieldPreferences {
    val sticky = when (preferences.editorPropertyStickiness.trim().lowercase(Locale.US)) {
        "per-box", "perbox" -> "per-box"
        "global" -> "global"
        else -> "none"
    }

    fun normalizeOscAddress(address: String): String {
        val trimmed = address.trim()
        return when {
            trimmed.isBlank() -> ""
            trimmed.startsWith("/") -> trimmed
            else -> "/$trimmed"
        }
    }

    val importClassBlacklist = preferences.importClassBlacklist
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinctBy { it.lowercase(Locale.US) }
        .take(200)
        .ifEmpty { defaultImportClassBlacklist }

    val instrumentation = BoxInstrumentation.Mode.parse(preferences.boxInstrumentation)
        ?: if (preferences.boxInterrupt) BoxInstrumentation.Mode.WATCHDOG else BoxInstrumentation.Mode.OFF

    return preferences.copy(
        boxInstrumentation = instrumentation.key,
        boxInterrupt = instrumentation != BoxInstrumentation.Mode.OFF,
        editorPropertyStickiness = sticky,
        oscEditorPort = preferences.oscEditorPort.coerceIn(1, 65535),
        oscEditorFloatAddress = normalizeOscAddress(preferences.oscEditorFloatAddress),
        oscEditorLaunchAddress = normalizeOscAddress(preferences.oscEditorLaunchAddress),
        oscEditorStopAddress = normalizeOscAddress(preferences.oscEditorStopAddress),
        oscEditorDebounceMs = preferences.oscEditorDebounceMs.coerceIn(0, 5_000),
        oscEditorMaxExecutionMs = preferences.oscEditorMaxExecutionMs.coerceIn(0, 60_000),
        importClassBlacklist = importClassBlacklist
    )
}

private fun applyFieldPreferences(preferences: FieldPreferences) {
    val framePresentationLogWasEnabled = Options.framePresentationLog
    CodeUseTelemetryService.configureQuietMode(preferences.quietMode)
    BoxInstrumentation.applyPreference(
        BoxInstrumentation.Mode.parse(preferences.boxInstrumentation)
            ?: if (preferences.boxInterrupt) BoxInstrumentation.Mode.WATCHDOG else BoxInstrumentation.Mode.OFF
    )
    Options.profiling = if (Options.captureCompatibility) false else preferences.profiling
    Options.framePresentationLog = preferences.framePresentationLog
    Options.logShadercSource = preferences.logShadercSource
    Options.enableVR = preferences.enableVR
    Options.enableHDR = preferences.enableHDR
    Options.openXRDebugInput = preferences.openXRDebugInput
    Options.validate = if (Options.captureCompatibility) false else Options.validateOverride ?: preferences.validate
    if (preferences.framePresentationLog && !framePresentationLogWasEnabled) {
        FramePresentationLog.start(
            outputPath = Options.framePresentationLogPath,
            waitAfterPresent = Options.framePresentationLogWaitAfterPresent,
            append = false
        )
    } else if (!preferences.framePresentationLog && FramePresentationLog.enabled) {
        FramePresentationLog.stop()
    }
    OscEditorBackdoor.configure(preferences)
}

private fun persistWorkspacePath(path: String) {
    if (!shouldPersistWorkspacePath()) return
    runCatching {
        val workspace = displayWorkspacePath(path)
        val file = workspacePreferenceFile()
        file.parentFile?.mkdirs()
        file.writeText("$workspace\n", Charsets.UTF_8)
    }.onFailure {
        lprintln("warning,workspace", "could not persist last workspace: ${it.message}")
    }
}

val home = option("workspace") { readPersistedWorkspacePath() ?: defaultWorkspacePath() }
val app = option("app") { File(".").absolutePath }

/**
 * `--document <name>`: the document a fresh window should open, instead of the welcome page and
 * instead of whatever was open last. Blank when not given; normalised to a document name by
 * [startupDocumentNameFrom].
 */
val documentArgument = option("document") { "" }

private fun expandWorkspacePath(path: String): String {
    val trimmed = path.trim()
    if (trimmed.isBlank()) throw IllegalArgumentException("workspace path is blank")
    val userHome = System.getProperty("user.home")
    return when {
        trimmed == "~" -> userHome
        trimmed.startsWith("~/") -> userHome + trimmed.removePrefix("~")
        else -> trimmed
    }
}

private fun canonicalWorkspaceFile(path: String): File {
    val workspace = Paths.get(expandWorkspacePath(path)).toAbsolutePath().normalize().toFile()
    if (workspace.exists() && !workspace.isDirectory) {
        throw IllegalArgumentException("workspace path is not a directory")
    }
    if (!workspace.exists() && !workspace.mkdirs()) {
        throw IllegalArgumentException("could not create workspace directory")
    }
    return workspace.canonicalFile
}

private fun displayWorkspacePath(path: String): String {
    val workspace = Paths.get(expandWorkspacePath(path)).toAbsolutePath().normalize().toFile()
    return if (workspace.exists()) workspace.canonicalFile.absolutePath else workspace.absolutePath
}

internal fun argsWithWorkspace(args: List<String>, workspace: String): List<String> {
    val updated = mutableListOf<String>()
    var replaced = false
    var index = 0
    while (index < args.size) {
        val arg = args[index]
        when {
            arg.equals("--document", ignoreCase = true) -> index += if (index + 1 < args.size) 2 else 1
            arg.startsWith("--document=", ignoreCase = true) -> index += 1

            arg.equals("--workspace", ignoreCase = true) -> {
                updated += arg
                updated += workspace
                replaced = true
                index += if (index + 1 < args.size) 2 else 1
            }

            arg.startsWith("--workspace=", ignoreCase = true) -> {
                updated += "--workspace"
                updated += workspace
                replaced = true
                index += 1
            }

            else -> {
                updated += arg
                index += 1
            }
        }
    }
    if (!replaced) {
        updated += "--workspace"
        updated += workspace
    }
    return updated
}

private fun relaunchWithWorkspace(workspace: String) {
    val projectDir = File(app).canonicalFile
    val isWindows = System.getProperty("os.name").lowercase(Locale.US).contains("windows")
    val wrapper = File(projectDir, if (isWindows) "gradlew.bat" else "gradlew")

    if (wrapper.exists()) {
        val logFile = workspaceRestartLogFile()
        logFile.parentFile?.mkdirs()
        val launcher = File(projectDir, "field.sh")
        val powershellLauncher = File(projectDir, "field.ps1")
        val processBuilder = if (isWindows) {
            if (powershellLauncher.exists()) {
                ProcessBuilder(
                    "cmd",
                    "/c",
                    "start",
                    "\"Field4\"",
                    "powershell.exe",
                    "-ExecutionPolicy",
                    "Bypass",
                    "-File",
                    powershellLauncher.absolutePath
                ).directory(projectDir)
            } else {
                ProcessBuilder("cmd", "/c", "start", "\"Field4\"", wrapper.absolutePath, "runDesktop")
                    .directory(projectDir)
            }
        } else if (launcher.exists()) {
            ProcessBuilder(
                "sh",
                "-c",
                "nohup ./field.sh >> \"\$1\" 2>&1 < /dev/null &",
                "field4-relaunch",
                logFile.absolutePath
            ).directory(projectDir)
        } else {
            ProcessBuilder(
                "sh",
                "-c",
                "nohup ./gradlew runDesktop >> \"\$1\" 2>&1 < /dev/null &",
                "field4-relaunch",
                logFile.absolutePath
            ).directory(projectDir)
        }
        processBuilder.start()
        lprintln("info,server", "relaunching Field via ${wrapper.absolutePath}; restart log: ${logFile.absolutePath}")
        return
    }

    val info = ProcessHandle.current().info()
    val command = info.command().orElseThrow {
        IllegalStateException("current Java command is unavailable")
    }
    val arguments = argsWithWorkspace(info.arguments().orElse(emptyArray()).toList(), workspace)
    if (arguments.none { it == "-cp" || it.startsWith("@") } || arguments.none { it == "afield.app.server.Server" }) {
        throw IllegalStateException("current Java command line is incomplete; no Gradle wrapper fallback is available")
    }

    val logFile = workspaceRestartLogFile()
    logFile.parentFile?.mkdirs()
    ProcessBuilder(listOf(command) + arguments)
        .directory(projectDir)
        .redirectOutput(ProcessBuilder.Redirect.appendTo(logFile))
        .redirectError(ProcessBuilder.Redirect.appendTo(logFile))
        .start()
    lprintln("info,server", "relaunching Field via current Java command; restart log: ${logFile.absolutePath}")
}

/** Save the current workspace and restart through its launcher so kit build inputs take effect. */
private fun restartForKits() {
    afield.document.workspace.KitRestarts.prepare(File(app).canonicalFile, ::restartPreparedKitHost)
}

private fun restartPreparedKitHost() {
    val directory = File(app).canonicalFile
    val windows = System.getProperty("os.name").startsWith("Windows")
    val launcher = File(directory, if (windows) "field.ps1" else "field.sh")
    require(launcher.isFile) { "This Field installation has no launcher for rebuilding kit runtimes" }
    val log = workspaceRestartLogFile().also { it.parentFile.mkdirs() }
    thread(name = "field-kit-restart", isDaemon = false) {
        Thread.sleep(300)
        afield.document.persistence.DocumentShutdownFlush.flushPendingDocumentSaves()
        persistWorkspacePath(home)
        runCatching { Server.ourServer.stop(500, 2000) }
        // Keep existing Electron/browser windows: they reconnect to the same host after the build.
        val command = if (windows) listOf("powershell.exe", "-ExecutionPolicy", "Bypass", "-File", launcher.path,
            "--server-only", "--workspace", home) else listOf("bash", launcher.path, "--server-only", "--workspace", home)
        val builder = ProcessBuilder(command).directory(directory).redirectOutput(ProcessBuilder.Redirect.appendTo(log))
            .redirectError(ProcessBuilder.Redirect.appendTo(log))
        builder.environment()["AFIELD_SKIP_BUILD"] = "1"
        builder.start()
        exitProcess(0)
    }
}

private fun launchFieldDesktopFromProject(projectDir: File, reason: String) {
    val canonicalProject = projectDir.canonicalFile
    val isWindows = System.getProperty("os.name").lowercase(Locale.US).contains("windows")
    val wrapper = File(canonicalProject, if (isWindows) "gradlew.bat" else "gradlew")
    if (!wrapper.exists()) {
        throw IllegalArgumentException("No Gradle wrapper found in ${canonicalProject.absolutePath}")
    }
    val launcher = File(canonicalProject, "field.sh")
    val powershellLauncher = File(canonicalProject, "field.ps1")
    val logFile = workspaceRestartLogFile()
    logFile.parentFile?.mkdirs()
    val processBuilder = if (isWindows) {
        if (powershellLauncher.exists()) {
            ProcessBuilder(
                "cmd",
                "/c",
                "start",
                "\"Field4\"",
                "powershell.exe",
                "-ExecutionPolicy",
                "Bypass",
                "-File",
                powershellLauncher.absolutePath
            ).directory(canonicalProject)
        } else {
            ProcessBuilder("cmd", "/c", "start", "\"Field4\"", wrapper.absolutePath, "runDesktop")
                .directory(canonicalProject)
        }
    } else if (launcher.exists()) {
        ProcessBuilder(
            "sh",
            "-c",
            "nohup ./field.sh >> \"\$1\" 2>&1 < /dev/null &",
            "field4-worktree-relaunch",
            logFile.absolutePath
        ).directory(canonicalProject)
    } else {
        ProcessBuilder(
            "sh",
            "-c",
            "nohup ./gradlew runDesktop >> \"\$1\" 2>&1 < /dev/null &",
            "field4-worktree-relaunch",
            logFile.absolutePath
        ).directory(canonicalProject)
    }
    configureAgentWorktreeLaunchEnvironment(processBuilder)
    processBuilder.start()
    lprintln(
        "info,server",
        "launching Field from ${canonicalProject.absolutePath} ($reason); restart log: ${logFile.absolutePath}"
    )
}

private fun configureAgentWorktreeLaunchEnvironment(processBuilder: ProcessBuilder) {
    val env = processBuilder.environment()
    val fieldPort = chooseAvailableLocalPort()
    val httpPort = chooseAvailableLocalPort(excluding = setOf(fieldPort))
    env["PORT"] = fieldPort.toString()
    env["AFIELD_HTTP_PORT"] = httpPort.toString()
    env["AFIELD_PORT_FALLBACK_COUNT"] = "1"

    // A generated worktree needs its own semantic sidecar. Inheriting the parent
    // server's sidecar URL/port can point at the wrong checkout or collide with
    // the launcher-managed sidecar port derived from the worktree path.
    env.remove("AFIELD_CODE_USE_SEMANTIC_SIDECAR_URL")
    env.remove("AFIELD_CODE_USE_SEMANTIC_SIDECAR_PORT")
}

private fun chooseAvailableLocalPort(excluding: Set<Int> = emptySet()): Int {
    repeat(16) {
        val port = ServerSocket(0).use { socket -> socket.localPort }
        if (port !in excluding) return port
    }
    throw IllegalStateException("Could not allocate a local port for generated worktree launch.")
}

val preferSystemBrowser: Boolean = (System.getenv("AFIELD_SYSTEM_BROWSER")
    ?: System.getProperty("afield.systemBrowser") ?: "true").lowercase() != "false"
val visibleBackdoorPlaywright: Boolean = (System.getenv("AFIELD_PLAYWRIGHT_VISIBLE")
    ?: System.getProperty("afield.playwright.visible") ?: "false").lowercase() == "true"
internal val outputBackPressureLogMode: String = (System.getenv("AFIELD_OUTPUT_BACKPRESSURE_LOG")
    ?: System.getProperty("afield.outputBackpressureLog") ?: "summary").trim().lowercase(Locale.US)
internal val outputBackPressureLogEnabled: Boolean = outputBackPressureLogMode !in setOf("false", "0", "off", "none")
internal val outputBackPressureTraceLogEnabled: Boolean =
    outputBackPressureLogMode in setOf("true", "1", "yes", "on", "trace", "debug", "verbose")
internal val outputBackPressureLogIntervalMillis: Long =
    if (outputBackPressureTraceLogEnabled) 500L else 5_000L
internal val outputBackPressureLogTimes = ConcurrentHashMap<String, Long>()

/**
 * One bounded sender for ephemeral values such as meters.
 *
 * A render/audio loop can update many controls faster than a browser can consume websocket frames.
 * Keep only the newest value per control id and run at most one drain coroutine: memory is bounded by
 * the number of live controls, and a slow client cannot create one coroutine per update.
 */
internal class ConflatedMessagePump(
    private val scope: CoroutineScope,
    private val sender: suspend (String) -> Unit
) {
    private val pending = ConcurrentHashMap<String, String>()
    private val draining = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)

    fun offer(key: String, message: String) {
        if (closed.get()) return
        pending[key] = message
        if (closed.get()) {
            pending.remove(key, message)
            return
        }
        startDrain()
    }

    internal fun pendingCount(): Int = pending.size
    internal fun isDraining(): Boolean = draining.get()

    private fun startDrain() {
        if (!draining.compareAndSet(false, true)) return
        scope.launch {
            try {
                while (pending.isNotEmpty()) {
                    val batch = pending.entries.map { it.key to it.value }
                    for ((key, message) in batch) {
                        // If a newer value replaced this snapshot, leave it for the next pass.
                        if (!pending.remove(key, message)) continue
                        try {
                            sender(message)
                        } catch (_: Exception) {
                            closed.set(true)
                            pending.clear()
                            return@launch
                        }
                    }
                }
            } finally {
                draining.set(false)
                // Close the offer-vs-finally race: an offer can land after the loop saw empty but
                // before draining became false.
                if (!closed.get() && pending.isNotEmpty()) startDrain()
            }
        }
    }
}

internal val controlUpdateScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
internal val sessionControlUpdatePumps = ConcurrentHashMap<WebSocketSession, ConflatedMessagePump>()

internal fun controlUpdateId(message: Message): String? =
    message.payload?.let { payload ->
        runCatching { Json.decodeFromJsonElement<ControllerControl>(payload).id }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
    }

internal fun sendConflatedControlUpdate(session: WebSocketSession, message: Message, encoded: String) {
    val controlId = controlUpdateId(message) ?: return
    sessionControlUpdatePumps.computeIfAbsent(session) {
        ConflatedMessagePump(
            scope = controlUpdateScope,
            sender = {
                NetStats.sent(it.length)
                session.send(it)
            }
        )
    }.offer(controlId, encoded)
}

/**
 * One "outputs skipped" toast per session per interval, carrying the running total.
 *
 * A loop that draws faster than the browser can consume skips an output on nearly every frame, and
 * one toast per skip is one websocket frame plus one forced layout in notify.js at frame rate —
 * enough CPU to be visible next to the animation it is describing. Accumulate instead: how many were
 * dropped is the interesting part, not when each one was.
 *
 * A gap longer than [burstResetMillis] ends a burst, so the next toast counts from zero rather than
 * from whatever an earlier animation left behind. The trailing [schedule] makes sure the last skips
 * of a burst still get reported once the loop stops.
 */
internal class SkippedOutputNotifier(
    private val intervalMillis: Long,
    private val burstResetMillis: Long,
    private val clock: () -> Long = System::currentTimeMillis,
    private val schedule: (Long, () -> Unit) -> Unit,
    private val emit: (Long) -> Unit
) {
    private val lock = Any()
    private var burstTotal = 0L      // skipped in the current burst
    private var reportedTotal = 0L   // of those, how many a delivered toast has mentioned
    private var lastNoteAt = 0L
    private var lastEmitAt = 0L
    private var flushScheduled = false

    fun note(count: Int) {
        if (count <= 0) return
        val now = clock()
        var emitTotal = 0L
        var waitMillis = -1L
        synchronized(lock) {
            if (lastNoteAt != 0L && now - lastNoteAt > burstResetMillis) {
                burstTotal = 0
                reportedTotal = 0
            }
            lastNoteAt = now
            burstTotal += count
            val sinceEmit = now - lastEmitAt
            if (lastEmitAt == 0L || sinceEmit >= intervalMillis) {
                lastEmitAt = now
                reportedTotal = burstTotal
                emitTotal = burstTotal
            } else if (!flushScheduled) {
                flushScheduled = true
                waitMillis = intervalMillis - sinceEmit
            }
        }
        if (emitTotal > 0) emit(emitTotal) else if (waitMillis >= 0) schedule(waitMillis) { flush() }
    }

    private fun flush() {
        var emitTotal = 0L
        synchronized(lock) {
            flushScheduled = false
            if (burstTotal > reportedTotal) {
                reportedTotal = burstTotal
                lastEmitAt = clock()
                emitTotal = burstTotal
            }
        }
        if (emitTotal > 0) emit(emitTotal)
    }
}

internal val skippedOutputNotifyScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
internal val sessionSkippedOutputNotifiers = ConcurrentHashMap<WebSocketSession, SkippedOutputNotifier>()

/** How long a session waits between "outputs skipped" toasts. 0 sends every one, as it used to. */
internal val skippedOutputNotifyIntervalMillis: Long =
    (System.getenv("AFIELD_OUTPUT_SKIP_NOTIFY_MS") ?: System.getProperty("afield.outputSkipNotifyMs"))
        ?.trim()?.toLongOrNull()?.coerceAtLeast(0L) ?: 3_000L

/** A quiet gap this long ends one burst of skipping. */
internal const val skippedOutputBurstResetMillis = 5_000L

@OptIn(DelicateCoroutinesApi::class)
internal fun sendSkippedOutputNotify(session: WebSocketSession, total: Long) {
    val text = if (total == 1L) "(1 output skipped)" else "($total outputs skipped)"
    val encoded = Json.encodeToString(Message("notify").payload(Notify(text, "output-backpressure")))
    skippedOutputNotifyScope.launch {
        runCatching { session.send(encoded) }
    }
}

/**
 * Record outputs the browser never saw. Nothing is sent here unless a toast is due — see
 * [SkippedOutputNotifier].
 */
internal fun noteSkippedOutputs(session: WebSocketSession, skipCount: Int) {
    if (skipCount <= 0) return
    sessionSkippedOutputNotifiers.computeIfAbsent(session) { s ->
        SkippedOutputNotifier(
            intervalMillis = skippedOutputNotifyIntervalMillis,
            burstResetMillis = skippedOutputBurstResetMillis,
            schedule = { waitMillis, action ->
                skippedOutputNotifyScope.launch {
                    delay(waitMillis)
                    action()
                }
            },
            emit = { total -> sendSkippedOutputNotify(s, total) }
        )
    }.note(skipCount)
}

internal fun outputBackPressureMessageName(message: Message): String {
    return if (message.originalName.isNullOrBlank()) message.name else "${message.name}/${message.originalName}"
}

internal fun outputBackPressureLog(
    session: WebSocketSession,
    event: String,
    message: Message? = null,
    pressure: OutputBackPressure? = sessionOutputPressure[session],
    detail: String = "",
    force: Boolean = false
) {
    if (!outputBackPressureLogEnabled) return
    val now = System.currentTimeMillis()
    val sessionId = Integer.toHexString(System.identityHashCode(session))
    val key = "$sessionId:$event"
    val forceNow = force && (outputBackPressureTraceLogEnabled || event.endsWith("failed-release"))
    if (!forceNow) {
        val previous = outputBackPressureLogTimes[key] ?: 0L
        if (now - previous < outputBackPressureLogIntervalMillis) return
        outputBackPressureLogTimes[key] = now
    } else {
        outputBackPressureLogTimes[key] = now
    }
    val snapshot = pressure?.snapshot()
    val state = if (snapshot == null) {
        "pending=<none> buffered=<none> skipped=<none>"
    } else {
        "pending=${snapshot.pending}/${snapshot.maxPending} buffered=${snapshot.buffered}/${snapshot.bufferSize} skipped=${snapshot.skipped}"
    }
    val msg = message?.let { " message=${outputBackPressureMessageName(it)}" } ?: ""
    val suffix = detail.takeIf { it.isNotBlank() }?.let { " $it" } ?: ""
    lprintln("debug,output-backpressure", "session=$sessionId event=$event$msg $state$suffix")
}


/**
 * One sender per websocket session that runs its sends one at a time, in the order they were
 * submitted. `sendWithOutputBackPressure` used to start a `GlobalScope.launch` per message, and
 * those coroutines raced on the default dispatcher, so two messages sent back to back could reach
 * the browser swapped: a box's `display("a", ..)` then `display("b", ..)` built its output panels
 * in either order (and a `set-output` could overtake the `output-control` sent after it).
 *
 * Head-of-line blocking is intended: one slow send holds every later frame for that session
 * (and only that session) until it completes. Order is the point; a stalled socket was already
 * stalling that client's output.
 */
internal class OrderedSessionSender(scope: CoroutineScope) {
    private val queue = kotlinx.coroutines.channels.Channel<suspend () -> Unit>(kotlinx.coroutines.channels.Channel.UNLIMITED)
    private val consumer = scope.launch {
        for (send in queue) {
            try { send() } catch (c: CancellationException) { throw c } catch (_: Throwable) { }
        }
    }

    fun submit(send: suspend () -> Unit) { queue.trySend(send) }

    fun close() { queue.close() }
}

@OptIn(DelicateCoroutinesApi::class)
private val sessionOrderedSenders = ConcurrentHashMap<WebSocketSession, OrderedSessionSender>()

/** Queue [send] behind everything already queued for [session]; see [OrderedSessionSender]. */
@OptIn(DelicateCoroutinesApi::class)
internal fun sendInOrder(session: WebSocketSession, send: suspend () -> Unit) {
    sendInOrder(sessionOrderedSenders, session, session.outgoing.isClosedForSend, send)
}

/**
 * A send that arrives after the session closed is dropped rather than recreating the sender the
 * close handler removed, which would otherwise live (and hold the session) forever.
 */
@OptIn(DelicateCoroutinesApi::class)
internal fun <K : Any> sendInOrder(
    senders: ConcurrentHashMap<K, OrderedSessionSender>,
    key: K,
    closed: Boolean,
    send: suspend () -> Unit,
    scope: CoroutineScope = GlobalScope
) {
    if (closed) {
        senders.remove(key)?.close()
        return
    }
    senders.computeIfAbsent(key) { OrderedSessionSender(scope) }.submit(send)
}

@OptIn(DelicateCoroutinesApi::class)
internal fun sendWithOutputBackPressure(
    session: WebSocketSession,
    message: Message,
    encoded: String = Json.encodeToString(message)
) {
    if (message.name == "control-value-update") {
        sendConflatedControlUpdate(session, message, encoded)
        return
    }
    NetStats.sent(encoded.length) // one text frame per session; _send() fans out through here
    if (!message.takesOutputSlot()) {
        // While outputs wait in this session's buffer, this frame waits behind them; checking and
        // sending under the pressure's lock keeps it from slipping between a drain and its send.
        val pressure = sessionOutputPressure[session]
        if (pressure == null) {
            sendInOrder(session) { session.send(encoded) }
        } else synchronized(pressure) {
            if (!pressure.enqueueBehind(encoded)) sendInOrder(session) { session.send(encoded) }
        }
        return
    }

    val bp = sessionOutputPressure.getOrPut(session) { OutputBackPressure() }
    // Frames leave in the order they were sent: this one joins the tail of the buffer, and the
    // buffer drains from its head as far as there are slots. Taking and queueing happen under the
    // pressure's lock, so a concurrent send or ack cannot interleave its share ahead of ours.
    val skipCount: Int
    val toSend: List<OutputBackPressure.Drained>
    synchronized(bp) {
        bp.bufferMessage(encoded, outputCoalesceKey(message))
        toSend = bp.drainFrames()
        skipCount = if (toSend.isEmpty()) 0 else bp.takeSkipped()
        if (toSend.isNotEmpty()) sendBuffered(session, bp, message, toSend)
    }
    if (toSend.isEmpty()) {
        outputBackPressureLog(session, "buffer", message, bp, detail = "encodedBytes=${encoded.length}")
        checkForStalledOutput(session, bp)
        return
    }
    if (skipCount > 0 || toSend.size > 1) {
        outputBackPressureLog(
            session,
            "send-with-buffer",
            message,
            bp,
            detail = "drained=${toSend.size - 1} skippedToNotify=$skipCount encodedBytes=${encoded.length}",
            force = true
        )
    }
    noteSkippedOutputs(session, skipCount)
}

/** A `set-output` replaces its own panel's buffered content; nothing else coalesces. */
internal fun outputCoalesceKey(message: Message): String? {
    if (message.name != "set-output") return null
    val payload = message.payload as? kotlinx.serialization.json.JsonObject ?: return null
    fun field(name: String) = (payload[name] as? kotlinx.serialization.json.JsonPrimitive)?.content
    val uid = field("uid") ?: return null
    return "$uid\u0000${field("property")}\u0000${field("channel")}"
}

private fun sendBuffered(session: WebSocketSession, bp: OutputBackPressure, message: Message?, frames: List<OutputBackPressure.Drained>) {
    sendInOrder(session) {
        var sent = 0
        try {
            for (frame in frames) {
                session.send(frame.frame)
                sent++
            }
        } catch (_: Exception) {
            // Only the frames that took a slot give one back.
            repeat(frames.drop(sent).count { it.slotted }) { bp.release() }
            outputBackPressureLog(
                session,
                "send-failed-release",
                message,
                bp,
                detail = "released=${frames.size - sent}",
                force = true
            )
        }
    }
}

/**
 * Output is waiting for a slot. If the client never frees one (its acknowledgements were lost), no
 * later message may come along to notice, so look again after the stall time until nothing waits.
 */
@OptIn(DelicateCoroutinesApi::class)
private fun checkForStalledOutput(session: WebSocketSession, bp: OutputBackPressure) {
    if (!bp.stallCheckWaiting.compareAndSet(false, true)) return
    GlobalScope.launch {
        delay(bp.stallMillis)
        bp.stallCheckWaiting.set(false)
        if (sessionOutputPressure[session] !== bp) return@launch
        synchronized(bp) {
            val buffered = bp.drainFrames()
            if (buffered.isNotEmpty()) sendBuffered(session, bp, null, buffered)
        }
        if (bp.hasBufferedMessages()) checkForStalledOutput(session, bp)
    }
}

@OptIn(DelicateCoroutinesApi::class)
private fun releaseAndFlushOutputBackPressure(session: WebSocketSession) {
    val bp = sessionOutputPressure[session] ?: return
    val skipCount: Int
    val buffered: List<OutputBackPressure.Drained>
    synchronized(bp) {
        val drained = bp.releaseAndDrain()
        skipCount = drained.first
        buffered = drained.second
        if (buffered.isNotEmpty()) sendBuffered(session, bp, null, buffered)
    }
    outputBackPressureLog(
        session,
        "ack",
        pressure = bp,
        detail = "drained=${buffered.size} skippedToNotify=$skipCount",
        force = skipCount > 0 || buffered.isNotEmpty()
    )
    // Skips alone have nothing to send here — the accumulator decides when a toast is due.
    noteSkippedOutputs(session, skipCount)
}

@OptIn(DelicateCoroutinesApi::class)
internal fun broadcastWelcomeEvent(reason: String) {
    val event = """{"type":"welcome-refresh","reason":${Json.encodeToString(reason)}}"""
    welcomeEventSessions.removeIf { session ->
        if (session.outgoing.isClosedForSend) return@removeIf true
        GlobalScope.launch {
            runCatching { session.send(event) }
        }
        false
    }
}


private val workspaceLastDocument by lazy {
    WorkspaceLastDocument(File(displayWorkspacePath(home)), File(fieldUserConfigDir(), "last-documents"))
}

var lastFn: String?
    get() = runCatching { workspaceLastDocument.read() }.getOrElse {
        lprintln("warning,workspace", "could not read last document: ${it.message}")
        null
    }
    set(value) {
        runCatching { workspaceLastDocument.remember(value) }.onFailure {
            lprintln("warning,workspace", "could not remember last document: ${it.message}")
        }
    }
var recentFns by PersistentString { "" }
var fieldPreferencesJson by PersistentString { "" }

private fun appRouteDocumentToken(documentName: String): String {
    val trimmed = documentName.trim()
    val path = if (trimmed.startsWith("http://", ignoreCase = true) ||
        trimmed.startsWith("https://", ignoreCase = true)
    ) {
        runCatching { URI(trimmed).path }.getOrNull()?.takeIf { it.isNotEmpty() } ?: trimmed
    } else {
        trimmed
    }
    return path
        .substringBefore('?')
        .substringBefore('#')
        .replace('\\', '/')
        .trim('/')
        .lowercase(Locale.US)
}

internal fun isFieldAppRouteDocumentName(documentName: String?): Boolean {
    val trimmed = documentName?.trim().takeUnless { it.isNullOrEmpty() } ?: return false
    val token = appRouteDocumentToken(trimmed)
    if (token == "welcome.html") return true
    if (token != "welcome") return false
    return trimmed.startsWith("/") ||
            trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
}

/**
 * A document name out of whatever `--document` was handed. Documents live one level below the
 * workspace, so a path names one by its last segment — `myDoc`, `/some/workspace/myDoc` and
 * `/some/workspace/myDoc/metadata.edn` all mean `myDoc`. The launchers already normalise this (and
 * check the document exists, which cannot be done from here without deciding whether to create
 * it), but `./gradlew runJvm --args="--document ..."` reaches this code directly, so both spellings
 * have to agree.
 */
private fun startupDocumentNameFrom(raw: String): String? {
    var path = raw.trim().replace('\\', '/').trimEnd('/')
    val leaf = path.substringAfterLast('/')
    if (leaf.equals(SavingContext.METADATA_EDN, true) || leaf.equals(SavingContext.METADATA_JSON, true)) {
        path = path.removeSuffix(leaf).trimEnd('/')
    }
    val name = path.substringAfterLast('/')
    return name.takeIf {
        it.isNotEmpty() && it != "." && it != ".." && !isFieldAppRouteDocumentName(it)
    }
}

/** The document named on the command line, if one was. */
private fun commandLineStartupDocumentName(): String? = startupDocumentNameFrom(documentArgument)

/** The document this Field last had open, if it was a document and not the welcome page. */
private fun lastOpenedDocumentName(): String? =
    lastFn?.trim()?.takeIf { it.isNotEmpty() && !isFieldAppRouteDocumentName(it) }

/**
 * The document a window opened now should show. `--document` wins over the last-opened one: naming
 * a document at launch is an explicit instruction, and the point of it is to arrive in that
 * document rather than in whatever the previous session left behind.
 */
private fun desktopStartupDocumentName(): String? =
    commandLineStartupDocumentName() ?: lastOpenedDocumentName()

@Volatile
private var cachedFieldPreferencesRaw: String? = null

@Volatile
private var cachedFieldPreferences: FieldPreferences? = null

internal fun currentFieldPreferences(): FieldPreferences {
    val raw = fieldPreferencesJson.orEmpty().trim()
    val cached = cachedFieldPreferences
    if (cached != null && cachedFieldPreferencesRaw == raw) return cached

    val decoded = if (raw.isBlank()) {
        defaultFieldPreferences()
    } else {
        runCatching { preferencesJson.decodeFromString<FieldPreferences>(raw) }
            .getOrElse { defaultFieldPreferences() }
    }
    return normalizeFieldPreferences(decoded).also {
        cachedFieldPreferencesRaw = raw
        cachedFieldPreferences = it
    }
}

private fun persistFieldPreferences(preferences: FieldPreferences) {
    val normalized = normalizeFieldPreferences(preferences)
    val encoded = preferencesJson.encodeToString(normalized)
    fieldPreferencesJson = encoded
    cachedFieldPreferencesRaw = encoded.trim()
    cachedFieldPreferences = normalized
    applyFieldPreferences(normalized)
}

internal fun recordRecentDocument(documentName: String) {
    if (isFieldAppRouteDocumentName(documentName)) return
    recentFns = updateRecentDocuments(recentFns, documentName)
}

@OptIn(DelicateCoroutinesApi::class)
internal fun _sendToPeerSessions(
    message: Message,
    sessionInfo: SessionInformation? = thisSessionInfo.get(),
    current: WebSocketSession? = thisSession.get()
) {
    val info = sessionInfo ?: return
    val encoded = Json.encodeToString(message)
    info.sessions.forEach { session ->
        if (session == current) return@forEach
        sendWithOutputBackPressure(session, message, encoded)
    }
}


val thisSession = ThreadLocal<WebSocketSession>()
val thisSessionInfo = ThreadLocal<SessionInformation>()
var globalPlaywright: Playwright? = null
var globalPlaywrightBrowser: Browser? = null
var globalPlaywrightBrowserContext: BrowserContext? = null
var globalPlaywriteContext: Page? = null
// `playwright-open --electron` makes the capture page this checkout's Electron app instead of the
// shared Chromium (afield.tools.docs.ElectronCaptureBrowser); the choice lasts until the next explicit open.
@Volatile var playwrightUsesElectron: Boolean = false
var globalElectronCapture: afield.tools.docs.ElectronCaptureBrowser? = null
var globalServerPort: Int = 9092
var globalLoopbackHttpPort: Int? = null
private const val PLAYWRIGHT_NAVIGATION_TIMEOUT_MS = 12_000.0
private const val PLAYWRIGHT_READY_TIMEOUT_MS = 45_000.0
private const val PLAYWRIGHT_ATTACH_ATTEMPTS = 3
internal const val PLAYWRIGHT_VIEWPORT_WIDTH = 2200
internal const val PLAYWRIGHT_VIEWPORT_HEIGHT = 2800
private const val PLAYWRIGHT_DEVICE_SCALE_FACTOR = 2.0
// When the last task on the Playwright thread finished, for the idle release of the shared page.
private val lastPlaywrightTaskEndNanos = AtomicLong(System.nanoTime())
private val playwrightExecutor = object : java.util.concurrent.ThreadPoolExecutor(
    1, 1, 0L, java.util.concurrent.TimeUnit.MILLISECONDS, java.util.concurrent.LinkedBlockingQueue(),
    { runnable -> Thread(runnable, "afield-playwright").apply { isDaemon = true } }
) {
    override fun afterExecute(r: Runnable?, t: Throwable?) {
        lastPlaywrightTaskEndNanos.set(System.nanoTime())
    }
}
// Single dispatcher over the dedicated "afield-playwright" thread. Everything that
// touches the Playwright Page must run here; DocsUiDriver / DocsUiRecorder marshal
// onto this dispatcher so a script running on the main runloop thread can drive the
// page safely (Playwright's Page is bound to its owning thread).
internal val playwrightDispatcher = playwrightExecutor.asCoroutineDispatcher()
internal val playwrightScope = CoroutineScope(SupervisorJob() + playwrightDispatcher)
private val workspaceSearchDispatcher = Executors.newFixedThreadPool(
    (System.getenv("AFIELD_WORKSPACE_SEARCH_THREADS")?.trim()?.toIntOrNull() ?: 2).coerceIn(1, 4)
) { runnable ->
    Thread(runnable, "afield-workspace-search").apply {
        isDaemon = true
    }
}.asCoroutineDispatcher()
private val workspaceSearchGeneration = AtomicLong(0)

private data class PlaywrightPageHandle(
    val page: Page,
    val createdBrowser: Boolean,
    val createdContext: Boolean,
    val createdPage: Boolean
)

private fun jsonStringLiteral(value: String?): String = if (value == null) "null" else Json.encodeToString(value)

private fun initialFramePreviewSessionKey(file: String?, scratch: Boolean, sessionKey: String?): String? {
    val explicitSessionKey = sessionKey?.trim().takeIf { !it.isNullOrEmpty() }
    if (explicitSessionKey != null) return explicitSessionKey
    if (scratch) return null
    val documentName = file?.trim().takeIf { !it.isNullOrEmpty() } ?: "default"
    if (documentName.startsWith("http://", ignoreCase = true) ||
        documentName.startsWith("https://", ignoreCase = true)
    ) return null
    return File(home, documentName).path
}

private fun indexInitialFramePreviewScript(file: String?, scratch: Boolean, sessionKey: String?): String {
    val target = initialFramePreviewSessionKey(file, scratch, sessionKey) ?: return ""
    // A newly named document has no preview yet; this is ordinary first-use, not a warning.
    if (!File(target).exists()) return ""
    val frames = runCatching { SavingContext().readInitialBoxFrames(target) }
        .onFailure { lprintln("warning,server", "could not read initial frame preview for index $target: ${it.message}") }
        .getOrDefault(emptyList())
    if (frames.isEmpty()) return ""

    val framesJson = Json.encodeToString(frames)
    return """
<script id="field-initial-frame-preview">
(() => {
  const frames = $framesJson;
  if (!Array.isArray(frames) || frames.length === 0) return;
  window.__fieldInitialFrameCount = frames.length;
  window.__fieldInitialPlaceholderCount = frames.length;
  const splash = document.getElementById("splash-screen");
  if (splash) {
    splash.classList.add("hidden");
    splash.style.display = "none";
  }
  const layer = document.createElement("div");
  layer.className = "box-placeholder-layer";
  layer.setAttribute("aria-hidden", "true");
  layer.setAttribute("data-origin", "html");
  for (const initial of frames) {
    if (!initial || initial.uid === "root" || !initial.frame) continue;
    const frame = initial.frame;
    const node = document.createElement("div");
    node.className = "box-placeholder";
    node.setAttribute("aria-hidden", "true");
    node.dataset.uid = initial.uid;
    node.uid = initial.uid;
    node.style.transform = `translate(${'$'}{frame.x || 0}px, ${'$'}{frame.y || 0}px)`;
    node.style.width = `${'$'}{frame.w || 0}px`;
    node.style.height = `${'$'}{frame.h || 0}px`;
    if (!frame.w && !frame.h) node.style.display = "none";
    layer.appendChild(node);
  }
  document.body.appendChild(layer);
})();
</script>
""".trim()
}

private fun injectInitialFramePreview(html: String, call: ApplicationCall): String {
    // An editor-only view hides the canvas entirely, so the box-placeholder pre-render would just
    // flash stray boxes before Monaco appears. Skip it there.
    if (call.request.queryParameters.contains("editorOnly")) return html
    val file = call.request.queryParameters["file"]
    val scratch = call.request.queryParameters["scratch"]?.trim()?.lowercase(Locale.US) in setOf("1", "true", "yes")
    val sessionKey = call.request.queryParameters["sessionKey"]
    val script = indexInitialFramePreviewScript(file, scratch, sessionKey)
    if (script.isBlank()) return html
    val marker = "<div class=\"centered-container cheatsheet-hidden\" id=\"cheatsheet\">"
    return if (html.contains(marker)) {
        html.replace(marker, "$script\n\n$marker")
    } else {
        html.replace("<body>", "<body>\n$script")
    }
}

private fun closeGlobalPlaywrightPageState() {
    runCatching { globalPlaywrightBrowserContext?.close() }
    globalPlaywrightBrowserContext = null
    globalPlaywriteContext = null
}

/**
 * Close the shared Playwright page when nothing is left to drive it; the browser stays warm, and the
 * next `--with-playwright` opens a fresh context, as a change of document already does.
 *
 * The page is a live Field client, so it receives every `set-output` of the document it shows.
 * Playwright-Java reads its driver's pipe only while one of its calls is in flight, so between calls
 * the node driver queues, in its own memory, an event for every websocket frame the page receives. A
 * page left on a document whose box redraws `lines()` every frame (about 20 MB/s) grew the driver by
 * about 70 GB an hour, billed to `java`, after the backdoor process that opened it had exited.
 *
 * Runs on the Playwright thread and checks again there, so a backdoor client that arrived in the
 * meantime keeps its page.
 */
internal fun releaseIdlePlaywrightPage(reason: String) {
    playwrightScope.launch {
        if (backdoorSockets.isNotEmpty()) return@launch
        if (globalPlaywrightBrowserContext == null && globalPlaywriteContext == null && globalElectronCapture == null) return@launch
        closeGlobalPlaywrightPageState()
        runCatching { globalElectronCapture?.close() }
        globalElectronCapture = null
        lprintln("info,server", "closed the shared Playwright page: $reason")
    }
}

/** How long the shared page may sit unused, with no backdoor client connected, before it is closed. */
private const val PLAYWRIGHT_IDLE_RELEASE_SECONDS = 90L

// The shared page is also opened without a backdoor client (a drive-UI op in a macro run from the
// UI), and then nothing closes a socket to release it: release it once it has been idle a while.
private val playwrightIdleReaper = Executors.newSingleThreadScheduledExecutor { runnable ->
    Thread(runnable, "afield-playwright-idle").apply { isDaemon = true }
}.also { reaper ->
    reaper.scheduleWithFixedDelay({
        val idleSeconds = (System.nanoTime() - lastPlaywrightTaskEndNanos.get()) / 1_000_000_000L
        if (idleSeconds >= PLAYWRIGHT_IDLE_RELEASE_SECONDS && backdoorSockets.isEmpty() &&
            (globalPlaywriteContext != null || globalElectronCapture != null)
        ) releaseIdlePlaywrightPage("unused for ${idleSeconds}s with no backdoor client")
    }, 30L, 30L, java.util.concurrent.TimeUnit.SECONDS)
}

private fun resetGlobalPlaywrightState() {
    closeGlobalPlaywrightPageState()
    runCatching { globalPlaywrightBrowser?.close() }
    runCatching { globalElectronCapture?.close() }
    globalElectronCapture = null
    runCatching { globalPlaywright?.close() }
    globalPlaywrightBrowser = null
    globalPlaywright = null
}

internal fun buildPlaywrightDocumentUrl(info: SessionInformation, port: Int = globalServerPort): String {
    val params = mutableListOf(
        "file=${URLEncoder.encode(info.documentName, "UTF-8")}",
        "user=playwright"
    )
    if (info.ephemeral) {
        params += "scratch=1"
        params += "sessionKey=${URLEncoder.encode(info.filename, "UTF-8")}"
    }
    return "https://localhost:${port}/index.html?${params.joinToString("&")}"
}

private fun loopbackHttpPortFor(httpsPort: Int): Int? {
    val raw = System.getenv("AFIELD_HTTP_PORT")?.trim()
    if (raw != null && raw.lowercase() in setOf("", "0", "off", "false", "none", "disabled")) {
        return null
    }
    if (raw != null) {
        return raw.toIntOrNull()?.takeIf { it in 1..65535 }
            ?: error("AFIELD_HTTP_PORT must be a port number or one of off,false,none,disabled; got '$raw'")
    }
    return (httpsPort + 10_000).takeIf { it <= 65535 }
}

/**
 * The one server-owned Chromium, launched on first use. The global backdoor/docs page and AI4's
 * box-output capture page ([afield.ai.agent.BoxOutputCapture]) each open their own context in it.
 * Returns the browser and whether this call launched it. Call on the Playwright thread.
 */
internal fun ensureSharedPlaywrightBrowser(): Pair<Browser, Boolean> {
    var createdBrowser = false
    val browser = globalPlaywrightBrowser ?: run {
        val pw = globalPlaywright ?: Playwright.create().also { globalPlaywright = it }
        createdBrowser = true
        // Enable hardware GL for the capture browser. Headless chromium defaults to
        // SwiftShader (software rasterization), which pegs the CPU rasterizing docs
        // capture content and makes a MODE=always build ~2.5x slower (~230s vs ~130s
        // on forth+fline; 23min vs 9min full). --enable-gpu + --ignore-gpu-blocklist
        // gets it onto the real GPU; on macOS force the Metal ANGLE backend (verified
        // ANGLE Metal + the 2.5x). If no GPU is available (e.g. some CI), chromium
        // falls back to software rendering on its own, so this only ever helps.
        val browserArgs = buildList {
            add("--disable-background-timer-throttling")
            add("--disable-backgrounding-occluded-windows")
            add("--disable-renderer-backgrounding")
            // Keep Chromium's normal frame pacing. Uncapping RAF also disables GPU
            // vsync and makes idle animated capture pages saturate a CPU/GPU core.
            add("--enable-gpu")
            add("--ignore-gpu-blocklist")
            if (System.getProperty("os.name").orEmpty().lowercase(Locale.US).contains("mac")) {
                add("--use-angle=metal")
            }
        }
        pw.chromium().launch(
            BrowserType.LaunchOptions()
                .setHeadless(!visibleBackdoorPlaywright)
                .setArgs(browserArgs)
        ).also { globalPlaywrightBrowser = it }
    }

    return browser to createdBrowser
}

// The Electron app's own Field tab. Its context is Electron's default session, so it is never closed
// here (closeGlobalPlaywrightPageState only closes a context this server created); the viewport is set
// to the capture viewport by emulation, and the device scale factor is the display's own.
private fun ensureElectronPlaywrightPage(targetUrl: String): PlaywrightPageHandle {
    closeGlobalPlaywrightPageState()
    val pw = globalPlaywright ?: Playwright.create().also { globalPlaywright = it }
    val existing = globalElectronCapture?.takeIf { it.alive }
    val capture = existing ?: run {
        runCatching { globalElectronCapture?.close() }
        afield.tools.docs.ElectronCaptureBrowser.launch(pw, targetUrl).also { globalElectronCapture = it }
    }
    val page = capture.fieldPage(globalServerPort)
    // The same viewport and scale factor as a Chromium capture context. Playwright's setViewportSize
    // cannot set a scale factor on an attached page (it kept the window's, 0.83 for a viewport larger
    // than the window), so ask CDP directly.
    page.context().newCDPSession(page).send(
        "Emulation.setDeviceMetricsOverride",
        com.google.gson.JsonObject().apply {
            addProperty("width", PLAYWRIGHT_VIEWPORT_WIDTH)
            addProperty("height", PLAYWRIGHT_VIEWPORT_HEIGHT)
            addProperty("deviceScaleFactor", PLAYWRIGHT_DEVICE_SCALE_FACTOR)
            addProperty("mobile", false)
        }
    )
    globalPlaywriteContext = page
    return PlaywrightPageHandle(
        page = page,
        createdBrowser = existing == null,
        createdContext = false,
        createdPage = existing == null
    )
}

private fun ensurePlaywrightPageOnce(targetUrl: String): PlaywrightPageHandle {
    if (playwrightUsesElectron) return ensureElectronPlaywrightPage(targetUrl)
    var createdContext = false
    var createdPage = false

    val (browser, createdBrowser) = ensureSharedPlaywrightBrowser()

    val currentPage = globalPlaywriteContext?.takeIf { !it.isClosed() }
    if (currentPage != null && currentPage.url() == targetUrl) {
        return PlaywrightPageHandle(
            page = currentPage,
            createdBrowser = createdBrowser,
            createdContext = false,
            createdPage = false
        )
    }

    // A docs capture normally targets a new ephemeral scratch document. Reusing one Chromium
    // context by navigation carried WebGL/compositor state from every earlier capture into the
    // next one; after a long video corpus that could wedge Page.screenshot even though the Field
    // session itself was healthy. Keep the browser process warm, but isolate each target URL in a
    // fresh context/page. Same-session calls still take the fast path above.
    closeGlobalPlaywrightPageState()
    val context = browser.newContext(
        Browser.NewContextOptions()
            .setViewportSize(PLAYWRIGHT_VIEWPORT_WIDTH, PLAYWRIGHT_VIEWPORT_HEIGHT)
            .setScreenSize(PLAYWRIGHT_VIEWPORT_WIDTH, PLAYWRIGHT_VIEWPORT_HEIGHT)
            .setDeviceScaleFactor(PLAYWRIGHT_DEVICE_SCALE_FACTOR)
            .setIgnoreHTTPSErrors(true)
    )
    globalPlaywrightBrowserContext = context
    createdContext = true

    val page = context.newPage()
    globalPlaywriteContext = page
    createdPage = true

    return PlaywrightPageHandle(
        page = page,
        createdBrowser = createdBrowser,
        createdContext = createdContext,
        createdPage = createdPage
    )
}

private fun ensurePlaywrightPage(targetUrl: String): PlaywrightPageHandle =
    runCatching {
        ensurePlaywrightPageOnce(targetUrl)
    }.getOrElse { firstFailure ->
        lprintln("warning,server", "resetting Playwright after failure: ${firstFailure.message}")
        resetGlobalPlaywrightState()
        ensurePlaywrightPageOnce(targetUrl)
    }

internal fun playwrightSessionReadyScript(info: SessionInformation) = """
    () => {
      const overlay = document.getElementById("overlaycanvas");
      const currentUrl = String(window.location && window.location.href ? window.location.href : "");
      return !!document.body &&
        !!overlay &&
        !currentUrl.startsWith("about:") &&
        window.fieldClientOpen === true &&
        window.fieldBackdoorDisconnectedOverlayActive !== true &&
        window.fieldBackdoorUiReady === true &&
        typeof window.fieldBackdoorPrepareWindowScreenshot === "function" &&
        typeof window.fieldBackdoorPrepareBoxScreenshot === "function" &&
        window.currentDocumentFilename === ${jsonStringLiteral(info.documentName)} &&
        window.currentDocumentSessionKey === ${jsonStringLiteral(if (info.ephemeral) info.filename else null)} &&
        window.currentDocumentScratch === ${if (info.ephemeral) "true" else "false"};
    }
""".trimIndent()

private fun playwrightSessionStatus(page: Page): String =
    runCatching {
        page.evaluate(
            """
            () => JSON.stringify({
              href: String(window.location && window.location.href ? window.location.href : ""),
              readyState: String(document.readyState || ""),
              hasBody: !!document.body,
              hasOverlay: !!document.getElementById("overlaycanvas"),
              fieldClientOpen: window.fieldClientOpen === true,
              disconnectedOverlayActive: window.fieldBackdoorDisconnectedOverlayActive === true,
              uiReady: window.fieldBackdoorUiReady === true,
              currentDocumentFilename: window.currentDocumentFilename ?? null,
              currentDocumentSessionKey: window.currentDocumentSessionKey ?? null,
              currentDocumentScratch: window.currentDocumentScratch ?? null,
              boxCount: document.querySelectorAll(".box").length
            })
            """.trimIndent()
        ) as? String
    }.getOrNull() ?: "<unavailable>"

private fun isPlaywrightSessionHealthy(page: Page, info: SessionInformation): Boolean =
    runCatching {
        page.evaluate(playwrightSessionReadyScript(info)) as? Boolean
    }.getOrDefault(false) == true

private fun ensurePlaywrightForSessionOnce(info: SessionInformation): AgentOpenPlaywrightResponse {
    val targetUrl = buildPlaywrightDocumentUrl(info)
    val handle = ensurePlaywrightPage(targetUrl)
    val page = handle.page
    val currentUrl = runCatching { page.url() }.getOrDefault("")
    val navigated = handle.createdPage || currentUrl != targetUrl || !isPlaywrightSessionHealthy(page, info)
    if (navigated) {
        page.navigate(
            targetUrl,
            Page.NavigateOptions()
                .setTimeout(PLAYWRIGHT_NAVIGATION_TIMEOUT_MS)
                .setWaitUntil(WaitUntilState.COMMIT)
        )
    }
    // After the first committed response, rely on explicit Field-side readiness markers
    // instead of Playwright's own load-state heuristics.
    runCatching {
        page.waitForFunction(
            playwrightSessionReadyScript(info),
            null,
            Page.WaitForFunctionOptions()
                .setTimeout(PLAYWRIGHT_READY_TIMEOUT_MS)
        )
    }.getOrElse { failure ->
        lprintln(
            "warning,server",
            "Playwright readiness wait failed for ${info.documentName} (${info.filename}) at ${page.url()}: ${failure.message}; status=${
                playwrightSessionStatus(
                    page
                )
            }"
        )
        throw failure
    }
    if (visibleBackdoorPlaywright) {
        runCatching { page.bringToFront() }
    }

    return AgentOpenPlaywrightResponse(
        ok = true,
        documentName = info.documentName,
        scratch = info.ephemeral,
        sessionKey = info.filename,
        url = page.url(),
        createdBrowser = handle.createdBrowser,
        createdContext = handle.createdContext,
        createdPage = handle.createdPage,
        navigated = navigated,
        ready = true
    )
}

@Synchronized
internal fun ensurePlaywrightForSession(info: SessionInformation): AgentOpenPlaywrightResponse {
    var lastFailure: Throwable? = null
    repeat(PLAYWRIGHT_ATTACH_ATTEMPTS) { attempt ->
        runCatching {
            return ensurePlaywrightForSessionOnce(info)
        }.onFailure { failure ->
            lastFailure = failure
            lprintln(
                "warning,server",
                "resetting Playwright after session attach failure ${attempt + 1}/$PLAYWRIGHT_ATTACH_ATTEMPTS for ${info.documentName}: ${failure.message}"
            )
            resetGlobalPlaywrightState()
        }
    }
    throw lastFailure ?: IllegalStateException("Playwright session attach failed without an exception")
}

internal fun ensurePlaywrightForSessionIfNeeded(info: SessionInformation): AgentOpenPlaywrightResponse {
    val currentPage = globalPlaywriteContext?.takeIf { !it.isClosed() }
    val targetUrl = buildPlaywrightDocumentUrl(info)
    val currentUrl = currentPage?.let { runCatching { it.url() }.getOrNull() }
    if (currentPage != null && currentUrl == targetUrl && isPlaywrightSessionHealthy(currentPage, info)) {
        return AgentOpenPlaywrightResponse(
            ok = true,
            documentName = info.documentName,
            scratch = info.ephemeral,
            sessionKey = info.filename,
            url = currentUrl,
            createdBrowser = false,
            createdContext = false,
            createdPage = false,
            navigated = false,
            ready = true
        )
    }
    return ensurePlaywrightForSession(info)
}

class Server {
    companion object {

        @Serializable
        data class OfflineImportRequest(
            val recommendedName: String? = null,
            val ednText: String? = null,
            val sourceUrl: String? = null,
            /** The whole document as a zip, base64: `metadata.edn` with its sidecars and folders. */
            val zipBase64: String? = null
        )

        @Serializable
        data class OfflineImportResponse(
            val documentName: String,
            val openUrl: String,
            val projectUrl: String
        )

        lateinit var ourServer: EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration>
        var ai_assistant: String? by PersistentString()
        var ai_thread: String? by PersistentString()

        var args: Array<String> = emptyArray()

        private fun openSystemBrowser(url: String) {
            try {
                if (Desktop.isDesktopSupported()) {
                    val d = Desktop.getDesktop()
                    if (d.isSupported(Desktop.Action.BROWSE)) {
                        d.browse(URI(url))
                        return
                    }
                }
            } catch (t: Throwable) {
                lprintln("warning,server", "Failed Desktop browse: ${t.message}")
            }

            val command = when {
                Options.isMac -> listOf("open", url)
                Options.isWindows -> listOf("rundll32", "url.dll,FileProtocolHandler", url)
                else -> listOf("xdg-open", url)
            }

            try {
                ProcessBuilder(command).start()
            } catch (t: Throwable) {
                lprintln("warning,server", "Failed to launch system browser via $command: ${t.message}")
            }
        }

        /** [file] in the application the OS opens it with: a folder in the file manager, a `.md` in the Markdown viewer. */
        private fun openWithSystemDefault(file: File) {
            val command = when {
                Options.isMac -> listOf("open", file.absolutePath)
                Options.isWindows -> listOf("rundll32", "url.dll,FileProtocolHandler", file.absolutePath)
                else -> listOf("xdg-open", file.absolutePath)
            }
            try {
                ProcessBuilder(command).start()
                return
            } catch (t: Throwable) {
                lprintln("warning,server", "Failed to open ${file.absolutePath} via $command: ${t.message}")
            }
            try {
                if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) Desktop.getDesktop().open(file)
            } catch (t: Throwable) {
                lprintln("warning,server", "Desktop open failed for ${file.absolutePath}: ${t.message}")
            }
        }

        /**
         * Shows [target] selected in Finder, Explorer, or the Linux desktop's file manager.
         *
         * On Linux the freedesktop `FileManager1.ShowItems` call is the one that selects the item
         * (Nautilus, Dolphin, Nemo, Thunar and Caja answer it); `xdg-open` on a file would open the
         * file in its editor instead, so the fallback opens the folder that holds it.
         */
        internal fun revealInSystemFileManager(target: File) {
            val file = target.canonicalFile
            if (!Options.isMac && !Options.isWindows && showItemsOverDbus(file)) return
            val folder = if (file.isDirectory) file else (file.parentFile ?: file)
            val commands = when {
                Options.isMac -> listOf(listOf("open", "-R", file.absolutePath))
                Options.isWindows -> listOf(listOf("explorer.exe", "/select,${file.absolutePath}"))
                else -> listOf(
                    listOf("xdg-open", folder.absolutePath),
                    listOf("gio", "open", folder.absolutePath)
                )
            }

            for (command in commands) {
                try {
                    ProcessBuilder(command).start()
                    return
                } catch (t: Throwable) {
                    lprintln("warning,server", "File manager launch failed (${command.joinToString(" ")}): ${t.message}")
                }
            }

            try {
                if (Desktop.isDesktopSupported()) {
                    val d = Desktop.getDesktop()
                    if (d.isSupported(Desktop.Action.OPEN)) {
                        d.open(file)
                        return
                    }
                }
            } catch (t: Throwable) {
                lprintln("warning,server", "Desktop open failed for ${file.absolutePath}: ${t.message}")
            }

            throw IllegalStateException("could not launch file manager")
        }

        /** True when a file manager on the session bus took the `ShowItems` request. */
        private fun showItemsOverDbus(file: File): Boolean = try {
            val process = ProcessBuilder(
                "dbus-send", "--session", "--print-reply", "--dest=org.freedesktop.FileManager1",
                "/org/freedesktop/FileManager1", "org.freedesktop.FileManager1.ShowItems",
                "array:string:${file.toURI()}", "string:"
            ).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
            if (!process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) { process.destroy(); false }
            else process.exitValue() == 0
        } catch (t: Throwable) {
            lprintln("warning,server", "FileManager1.ShowItems unavailable: ${t.message}")
            false
        }

        private fun ensureLocalKeystore(target: File, password: String, alias: String): File {
            if (target.exists()) return target

            target.parentFile?.mkdirs()
            val keytool = Paths.get(System.getProperty("java.home"), "bin", "keytool").toFile()

            val command = listOf(
                keytool.absolutePath,
                "-genkeypair",
                "-alias", alias,
                "-keyalg", "RSA",
                "-keysize", "2048",
                "-storetype", "PKCS12",
                "-keystore", target.absolutePath,
                "-storepass", password,
                "-keypass", password,
                "-validity", "3650",
                "-dname", "CN=localhost, OU=Field, O=Field, L=Local, ST=Local, C=US",
                "-ext", "SAN=DNS:localhost,DNS:mi2,IP:127.0.0.1"
            )

            val process = ProcessBuilder(command).inheritIO().start()
            val exit = process.waitFor()
            if (exit != 0) error("Failed to generate keystore: keytool exited with $exit")

            return target
        }

        private fun isPortBindException(error: Throwable): Boolean {
            val seen = Collections.newSetFromMap(IdentityHashMap<Throwable, Boolean>())
            val queue = ArrayDeque<Throwable>()
            queue.add(error)

            while (queue.isNotEmpty()) {
                val current = queue.removeFirst()
                if (!seen.add(current)) continue
                if (current is BindException) return true

                current.cause?.let { queue.add(it) }
                current.suppressed.forEach { queue.add(it) }
            }
            return false
        }

        @OptIn(DelicateCoroutinesApi::class, BetaOpenAI::class)
        fun server() {
            lprintln("info,startup", "preparing runtime…")
            Options.doVulkanSDK()

            lprintln("info,server", "app directory is $app")
            initializeClassCache()
            applyFieldPreferences(currentFieldPreferences())

            runAll(plugins)
            runAll(installHandlers)
            UserThemeManager.start()
            UserKeybindingsManager.start()
            NetStats.start() // pinned "net" row: WebSocket packet/KB rates to/from the front end
            SemanticRetrievalService.startIdleRebuildWatcher() // rebuilds a stale semantic index once the workspace is quiet

            // The loop below saves every ~5 s; this saves what it has not reached when Field stops.
            DocumentShutdownFlush.install()

            inMain {
                while (true) {
                    try {
                        val now = System.currentTimeMillis()
                        while (System.currentTimeMillis() - now < 1000 * 5) {
                            delay(500)
                            doResync()
                            syncExecutionStatus()
                        }

                        documents.forEach { _, info ->
                            if (!info.writesToDisk) return@forEach
                            if (info.loading) return@forEach
                            refreshFileProxyBoxes(info, notifyMissing = false)
                            // Box-to-box reads recorded since the last tick, beside metadata.edn.
                            PropertyDependencies.flush(info)
                            // Persist marked edits, and unmarked ones the fingerprint sees (in-place mutation, writes during load).
                            DocumentShutdownFlush.saveIfPending(info, inline = false, reason = "autosave", log = false)
                        }
                    } catch (t: Throwable) {
                        lprintln("error,server", "exception inside saving / resync loop -- will retry")
                        t.printStackTrace()
                    }
                }
            }

            inMain {
                var t = System.currentTimeMillis()
                while (true) {
                    yield()
                    val now = System.currentTimeMillis()
                    if (now - t < min_frame_delay) {
                        Thread.sleep(min_frame_delay - (now - t))
                    }
                    t = System.currentTimeMillis()
                }
            }

            // The new browser asks only after its document DOM is ready. Replay panels to
            // that session, without re-running code or disturbing existing viewers.
            handlers["replay-output-areas"] = mutableSetOf({ _, _ ->
                val info = thisSessionInfo.get()
                val session = thisSession.get()
                val boxes = (info.boxes.values + info.root).distinctBy { it.id }
                    .filterNot { it.getPropertyRaw("_tombstone").isTrue() }
                val messages = boxes.flatMap { box ->
                    box.output.retainedAreas.snapshot(box.id) + controllerControlsForBox(box).map {
                        Message("control-value-update").payload(it)
                    }
                } + listOfNotNull(
                    afield.ui.slides.PresentationArrangement.outstandingRequestFor(info),
                    afield.ui.slides.WaitingPresentations.stateFor(info),
                )
                if (session != null) GlobalScope.launch {
                    for (item in messages) session.send(Json.encodeToString(item))
                }
                Handled.yes
            })

            handlers["initialize"] = mutableSetOf({ message, reply ->
                sendProvisionalSet(thisSessionInfo.get().filename)

                Handled.yes
            })

            handlers["macro-transcript-command"] = mutableSetOf({ message, reply ->
                val request = Json.decodeFromJsonElement<MacroTranscriptCommandRequest>(message.payload!!)
                val documentPath = thisSessionInfo.get().filename
                val command = request.command.trim().lowercase()
                val session = thisSession.get()
                val sessionInfo = thisSessionInfo.get()

                fun macroResultForRequest(): OperationTranscript.MacroResult = when (command) {
                    "state", "status" -> OperationTranscript.macroState(documentPath, request.scope, request.projectName)
                    "start", "mark-start" -> OperationTranscript.markStart(request.label, request.selection)
                    "end", "save", "mark-end", "end-and-save" ->
                        OperationTranscript.markEndAndSave(request.name, request.label, request.scope, request.projectName)
                    "list" -> OperationTranscript.listMacros(documentPath, request.scope, request.projectName)
                    "read", "load" -> OperationTranscript.readMacro(documentPath, request.name, request.scope, request.projectName)
                    "reveal", "reveal-scope", "reveal-macros" -> {
                        val dir = OperationTranscript.macroDirectory(documentPath, request.scope, request.projectName)
                        if (dir.success && dir.path.isNotBlank()) {
                            runCatching {
                                revealInSystemFileManager(File(dir.path))
                                dir.copy(message = "Revealed ${dir.scope} macro folder.")
                            }.getOrElse {
                                OperationTranscript.MacroResult(false, "Could not reveal ${dir.scope} macro folder: ${it.message ?: "unknown error"}.")
                            }
                        } else {
                            dir
                        }
                    }
                    "transcript-page", "page", "entries" -> {
                        val hideWaits = request.mode.split(",", " ", ";").any {
                            it.equals("hide-wait", ignoreCase = true) ||
                                it.equals("hide-waits", ignoreCase = true) ||
                                it.equals("no-wait", ignoreCase = true) ||
                                it.equals("no-waits", ignoreCase = true)
                        }
                        OperationTranscript.transcriptPage(
                            documentPath,
                            request.offset,
                            request.limit,
                            includeWaits = !hideWaits
                        )
                    }
                    "undo-transcript-selection", "undo-selection" ->
                        OperationTranscript.undoTranscriptSelection(
                            documentPath = documentPath,
                            indices = request.indices,
                            strict = !request.mode.equals("generous", ignoreCase = true)
                        )
                    "ai-undo-prompt", "prompt-undo-selection" ->
                        OperationTranscript.aiUndoPrompt(documentPath, request.indices, request.selection)
                    "write" -> OperationTranscript.writeMacro(
                        documentPath,
                        request.name,
                        request.content,
                        request.scope,
                        request.projectName
                    )
                    "promote" -> OperationTranscript.promoteMacro(
                        documentPath,
                        request.name,
                        request.scope,
                        request.projectName
                    )
                    "save-transcript-selection", "save-selection", "save-selected" ->
                        OperationTranscript.saveTranscriptSelectionAsMacro(
                            documentPath = documentPath,
                            name = request.name,
                            indices = request.indices,
                            selection = request.selection,
                            scope = request.scope,
                            projectName = request.projectName
                        )
                    "rename" -> OperationTranscript.renameMacro(
                        documentPath,
                        request.name,
                        request.newName,
                        request.scope,
                        request.projectName
                    )
                    "delete", "remove" -> OperationTranscript.deleteMacro(
                        documentPath,
                        request.name,
                        request.scope,
                        request.projectName
                    )
                    "run", "step" -> {
                        val run = OperationTranscript.runMacro(
                            documentPath = documentPath,
                            name = request.name,
                            targetBoxes = request.selection,
                            direction = "do",
                            scope = request.scope,
                            projectName = request.projectName,
                            replay = OperationTranscript.MacroReplayOptions(
                                asCopy = request.asCopy,
                                offsetX = request.offsetX,
                                offsetY = request.offsetY,
                                step = if (command == "step") request.step.coerceAtLeast(0) else -1
                            )
                        )
                        OperationTranscript.MacroResult(
                            success = run.success,
                            message = run.message,
                            name = run.name,
                            operationCount = run.applied,
                            scope = request.scope,
                            projectName = request.projectName,
                            direction = run.direction,
                            applied = run.applied,
                            skipped = run.skipped,
                            errors = run.errors,
                            output = run.output,
                            setupVerified = run.setupVerified
                        )
                    }
                    // A `field-macro` block in a guide or box note: the YAML travels with the request.
                    "run-content" -> {
                        val run = OperationTranscript.runMacroContent(
                            documentPath = documentPath,
                            content = request.content,
                            label = request.label.ifBlank { request.name },
                            targetBoxes = request.selection
                        )
                        OperationTranscript.MacroResult(
                            success = run.success,
                            message = run.message,
                            name = run.name,
                            operationCount = run.applied,
                            scope = request.scope,
                            direction = run.direction,
                            applied = run.applied,
                            skipped = run.skipped,
                            errors = run.errors,
                            output = run.output,
                            setupVerified = run.setupVerified
                        )
                    }
                    "undo" -> {
                        val run = OperationTranscript.runMacro(
                            documentPath = documentPath,
                            name = request.name,
                            targetBoxes = request.selection,
                            direction = "undo",
                            scope = request.scope,
                            projectName = request.projectName
                        )
                        OperationTranscript.MacroResult(
                            success = run.success,
                            message = run.message,
                            name = run.name,
                            operationCount = run.applied,
                            scope = request.scope,
                            projectName = request.projectName,
                            direction = run.direction,
                            applied = run.applied,
                            skipped = run.skipped,
                            errors = run.errors,
                            output = run.output,
                            setupVerified = run.setupVerified
                        )
                    }
                    else -> OperationTranscript.MacroResult(false, "Unknown macro command '${request.command}'.")
                }

                fun sendMacroResult(result: OperationTranscript.MacroResult) {
                    val detail = result.errors.firstOrNull()?.let { " First error: $it" }.orEmpty()
                    notify(result.message + detail, if (result.success) "macro" else "error")
                    reply(
                        Message("macro-transcript-command").payload(
                            MacroTranscriptCommandResponse(
                                success = result.success,
                                message = result.message,
                                name = result.name,
                                path = result.path,
                                operationCount = result.operationCount,
                                macros = result.macros,
                                content = result.content,
                                recording = result.recording,
                                draft = result.draft,
                                selection = result.selection,
                                documentMacros = result.documentMacros,
                                projectMacros = result.projectMacros,
                                workspaceMacros = result.workspaceMacros,
                                projectName = result.projectName,
                                scope = result.scope,
                                direction = result.direction,
                                applied = result.applied,
                                skipped = result.skipped,
                                errors = result.errors,
                                entries = result.entries,
                                offset = result.offset,
                                limit = result.limit,
                                total = result.total,
                                hasMore = result.hasMore,
                                prompt = result.prompt,
                                output = result.output,
                                setupVerified = result.setupVerified
                            )
                        )
                    )
                }

                if (command == "run" || command == "undo") {
                    notify("${if (command == "undo") "Undoing" else "Running"} macro '${escapeHtmlText(request.name)}'...", "macro")
                    GlobalScope.launch(Dispatchers.IO) {
                        thisSession.set(session)
                        thisSessionInfo.set(sessionInfo)
                        try {
                            sendMacroResult(macroResultForRequest())
                        } catch (t: Throwable) {
                            lprintln("error,operation-transcript", "Macro command '${request.command}' failed: ${t.message}")
                            lprintln("error,operation-transcript", t.stackTraceToString())
                            sendMacroResult(
                                OperationTranscript.MacroResult(
                                    false,
                                    "Macro '${request.name}' failed: ${t.message ?: t.javaClass.simpleName}.",
                                    name = request.name,
                                    scope = request.scope,
                                    projectName = request.projectName,
                                    errors = listOf(t.message ?: t.javaClass.name)
                                )
                            )
                        } finally {
                            thisSession.remove()
                            thisSessionInfo.remove()
                        }
                    }
                    return@mutableSetOf Handled.yes
                }

                sendMacroResult(macroResultForRequest())
                Handled.yes
            })


            handlers["hello"] = mutableSetOf({ message, reply ->
                val hello = Json.decodeFromJsonElement<Hello>(message.payload!!)
                lprintln("info,server", "adding a session for $hello to ${thisSession.get()}")
                launchDocumentSessionAttach(
                    session = thisSession.get(),
                    documentName = hello.filename,
                    username = hello.username,
                    scratch = hello.scratch,
                    sessionKey = hello.sessionKey
                )

                hello.shaderSelectionContext?.takeIf { it.isNotBlank() }?.let {
                    joinSelectionContext(it, thisSession.get())
                }

                Handled.yes
            })

            handlers["live-output-iframe-ready"] = mutableSetOf({ _, _ ->
                LiveOutputIframeBridge.ready(thisSession.get())
                Handled.yes
            })
            handlers["live-output-iframe-reply"] = mutableSetOf({ message, _ ->
                LiveOutputIframeBridge.reply(
                    thisSession.get(), Json.decodeFromJsonElement<LiveOutputIframeReply>(message.payload!!)
                )
                Handled.yes
            })

            handlers["web-profile-event"] = mutableSetOf({ message, _ ->
                afield.ui.output.WebProfileEvents.dispatch(thisSessionInfo.get(), message.payload!!)
                Handled.yes
            })

            handlers["text-frame-review"] = mutableSetOf({ message, reply ->
                val result = runCatching {
                    val info = thisSessionInfo.get()
                    check(!info.readOnly && !ReadOnlyDocuments.global) { "This document is read-only." }
                    val req = Json.decodeFromJsonElement<TextFrameReviewRequest>(message.payload!!)
                    val target = info.boxes[req.uid]?.takeUnless { it.getPropertyRaw("_tombstone").isTrue() }
                        ?: error("That frame is no longer in this document.")
                    target.reviewTextSuggestion(req.action, req.id, req.comment)
                    doResync()
                }
                reply(Message("text-frame-review").payload(TextFrameReviewReply(result.isSuccess, result.exceptionOrNull()?.message.orEmpty())))
                Handled.yes
            })

            handlers["set-string"] = mutableSetOf({ message, reply ->

                val set = Json.decodeFromJsonElement<Set_string>(message.payload!!)
                if (set.property == TEXT_FRAME_REVIEW) return@mutableSetOf Handled.yes
                val isEditorStateProperty = set.property.endsWith("_editorState")
                // A uid the server has never seen is a box the canvas just made (`createBox` sends
                // its name first): record it as a `create`, not as an edit from nothing.
                // A uid the server has never seen is a box the canvas just made (`createBox` sends its
                // name, frame and code at once): the macro recorder records its `create` the moment
                // it exists, and the values that follow fold into it.
                val targetBox = box(set.uid, onCreated = { OperationTranscript.recordCreate(it) })
                thisSessionInfo.get().recordPropertySyncOrigin(
                    set.uid,
                    set.property,
                    set.value,
                    set.clientId,
                    set.clientSequence
                )

                val oldValue = if (set.property == "name") {
                    targetBox.name
                } else {
                    targetBox.getPropertyRaw(set.property)?.toString().orEmpty()
                }

                if (set.property == "contents" && fileProxyTargetOrNull(targetBox)?.isDirectory == true) {
                    refreshFileProxyBox(targetBox)
                    needsResync.add(targetBox to "contents")
                    if (refusedFileProxyWritesReported.add(set.uid))
                        notify("Directory proxy contents are a generated catalogue; read files through the proxy instead.", "error")
                    return@mutableSetOf Handled.yes
                }

                if (set.property == "name") {
                    lprintln("debug,server", "got set-string for name ${set.value}")
                    targetBox.name = set.value
                    OperationTranscript.recordEdit(targetBox, set.property, oldValue, targetBox.name)
                    if (targetBox.getPropertyRaw(AI4_AUTO_NAME_PROPERTY).isTrue()) {
                        targetBox.setPropertyRaw(AI4_AUTO_NAME_PROPERTY, false)
                    }
                    targetBox.setPropertyRaw(AI4_AUTO_NAME_SIGNATURE_PROPERTY, "", doResync = false)
                } else {
                    if (set.property == "contents") {
                        try {
                            // The return value used to be dropped. A read-only refusal now reaches
                            // the user, once per proxy box per process: `set-string` arrives per
                            // edit, and a notification per keystroke would be its own bug.
                            if (writeFileProxyContents(targetBox, set.value) == FileProxyWriteResult.Refused &&
                                refusedFileProxyWritesReported.add(set.uid)
                            ) {
                                notify(
                                    "Read-only: \"${targetBox.name}\" was not written to disk",
                                    "error"
                                )
                            }
                        } catch (e: Exception) {
                            notify(e.message ?: "Could not write file proxy contents", "error")
                        }
                    }
                    // Monaco view/cursor state should persist with the document, but live rebroadcast
                    // makes multiple clients on the same box fight over their local editor position.
                    // `textPropertyValue`: text spelling a Boolean, for a Boolean property, is stored as one.
                    val value = if (set.property == TEXT_RUN_ANCHOR) {
                        val boxes = thisSessionInfo.get().boxes
                        validateTextRunAnchor(set.value) { boxes[it] }
                    } else textPropertyValue(targetBox, set.property, set.value)
                    val clipboardEdit = set.textRunClipboard
                    val movedPassage = set.property == "contents" && clipboardEdit != null && run {
                        val boxes = thisSessionInfo.get().boxes
                        applyTextRunClipboardEdit(targetBox, set.value, clipboardEdit,
                            knownPassage = { id -> boxes.values.any { box -> box.textRunSources().any { it.id == id } } },
                            boxByUid = { boxes[it] })
                    }
                    if (!movedPassage) targetBox.setPropertyRaw(set.property, value, doResync = !isEditorStateProperty)
                    OperationTranscript.recordEdit(
                        targetBox,
                        set.property,
                        oldValue,
                        targetBox.getPropertyRaw(set.property)?.toString().orEmpty()
                    )
                    // Warm the K1 completion delegate as the user edits a Kotlin box, so error suggestions
                    // and completion are warm by run time. Kotlin boxes only: `ki` builds a Kotlin engine on
                    // first touch, which in a Clojure box ran on the runloop ahead of its own completion.
                    if (set.property == "code" && targetBox.ke is KotlinExecution) {
                        targetBox.ki.warmCompletionAsync()
                    }
                }

                // If this is a sidecar-backed property, mark it for persistence.
                if (Box.ioSeparateProperties.containsKey(set.property) && thisSessionInfo.get().writesToDisk) {
                    thisSessionInfo.get().markSidecarPending(set.uid, set.property)
                }

                Handled.yes
            })
            handlers["provisional-accept"] = mutableSetOf({ message, reply ->
                val target = Json.decodeFromJsonElement<ProvisionalTarget>(message.payload!!)
                acceptProvisional(thisSessionInfo.get().filename, target.uid, target.property)
                Handled.yes
            })
            handlers["provisional-record-accepted-value"] = mutableSetOf({ message, reply ->
                val target = Json.decodeFromJsonElement<ProvisionalAcceptedValue>(message.payload!!)
                recordAcceptedProvisionalValue(
                    thisSessionInfo.get().filename,
                    target.uid,
                    target.property,
                    target.value
                )
                Handled.yes
            })
            handlers["provisional-reject"] = mutableSetOf({ message, reply ->
                val target = Json.decodeFromJsonElement<ProvisionalTarget>(message.payload!!)
                rejectProvisional(thisSessionInfo.get().filename, target.uid, target.property)
                Handled.yes
            })
            handlers["provisional-accept-all"] = mutableSetOf({ message, reply ->
                acceptAllProvisional(thisSessionInfo.get().filename)
                Handled.yes
            })
            handlers["provisional-reject-all"] = mutableSetOf({ message, reply ->
                rejectAllProvisional(thisSessionInfo.get().filename)
                Handled.yes
            })
            handlers["set-viewport"] = mutableSetOf({ message, reply ->
                val set = Json.decodeFromJsonElement<Set_rect>(message.payload!!)
                try {
                    thisSessionInfo.get().viewport = set.value
                    thisSessionInfo.get().boxes.forEach {
                        it.value.viewport = set.value
                    }
                    doResync()
                    Handled.yes
                } catch (n: NullPointerException) {
                    // this is fine, we're just early on the set-viewport
                    Handled.yes
                }
            })

            handlers["set-viewports"] = mutableSetOf({ message, reply ->
                val set = Json.decodeFromJsonElement<Set_rects>(message.payload!!)
                thisSessionInfo.get()?.viewports = set.values.map { it.value }
                Handled.yes
            })

            handlers["set-rect"] = mutableSetOf({ message, reply ->

                val set = Json.decodeFromJsonElement<Set_rect>(message.payload!!)

                // Updates box frame or property; resyncs on main thread
                if (set.property == "frame") {
                    val b = box(set.uid, onCreated = { OperationTranscript.recordCreate(it) })
                    val oldFrame = b.frame
                    b.frame = set.value
                    OperationTranscript.recordMove(b, oldFrame, b.frame)
                    inMain {
                        doResync() // subsequent calls do nothing, so this effectively combines multiple moves to the same update
                    }
                } else {
                    val b = box(set.uid)
                    val oldValue = b.getPropertyRaw(set.property)?.toString().orEmpty()
                    b.setPropertyRaw(set.property, set.value, doResync = true)
                    OperationTranscript.recordEdit(
                        b,
                        set.property,
                        oldValue,
                        b.getPropertyRaw(set.property)?.toString().orEmpty()
                    )
                    inMain {
                        doResync()
                    }
                }

                Handled.yes
            })

            handlers["set-rects"] = mutableSetOf({ message, reply ->
                val set = Json.decodeFromJsonElement<Set_rects>(message.payload!!)

                if (set.values.isEmpty()) return@mutableSetOf Handled.yes

                val frameUpdates = mutableListOf<Set_rect>()
                var hasNonFrameUpdates = false

                set.values.forEach { update ->
                    if (update.property == "frame") {
                        val b = box(update.uid, onCreated = { OperationTranscript.recordCreate(it) })
                        val oldFrame = b.frame
                        b.frame = update.value
                        OperationTranscript.recordMove(b, oldFrame, b.frame)
                        needsResync.remove(b to "frame")
                        frameUpdates += Set_rect(uid = update.uid, property = "frame", value = b.frame)
                    } else {
                        hasNonFrameUpdates = true
                        val b = box(update.uid)
                        val oldValue = b.getPropertyRaw(update.property)?.toString().orEmpty()
                        b.setPropertyRaw(update.property, update.value, doResync = true)
                        OperationTranscript.recordEdit(
                            b,
                            update.property,
                            oldValue,
                            b.getPropertyRaw(update.property)?.toString().orEmpty()
                        )
                    }
                }

                if (frameUpdates.isNotEmpty()) {
                    val messageOut = Message("set-rects").payload(Set_rects(frameUpdates))
                    thisSessionInfo.get().sessions.forEach { _send(it, messageOut) }
                }

                if (hasNonFrameUpdates) {
                    inMain {
                        doResync()
                    }
                }

                Handled.yes
            })

            handlers["kotlin-diagnostics"] = mutableSetOf({ message, reply ->
                val request = Json.decodeFromJsonElement<KotlinDiagnosticsRequest>(message.payload!!)
                val target = thisSessionInfo.get().boxes[request.uid]
                GlobalScope.launch(Dispatchers.IO) {
                    val result = runCatching {
                        if (target?.ke is KotlinExecution) AaCompletionClient.editorErrors(target, request.code)
                        else KotlinDiagnosticsResponse()
                    }.getOrDefault(KotlinDiagnosticsResponse())
                    reply(Message("kotlin-diagnostics").payload(result.copy(uid = request.uid, version = request.version)))
                }
                Handled.yes
            })

            handlers["complete"] = mutableSetOf({ message, reply ->

                val exec = Json.decodeFromJsonElement<CompletionRequest>(message.payload!!)

                val box = box(exec.uid)

                box.ke.complete(box, exec, reply)

                Handled.yes
            })

            // What one line of a box's program shows (afield.ui.output.LineNotes), for the completion popup
            // and the notes beside the cursor. Providers usually render a picture, so they run on a
            // thread of their own, one at a time; the newest request for a box replaces any still waiting.
            handlers["line-note"] = mutableSetOf({ message, reply ->
                val request = Json.decodeFromJsonElement<LineNoteRequest>(message.payload!!)
                val box = box(request.uid, createIfMissing = false)
                lineNoteRequests[box.openKey] = request
                lineNoteWorker.execute {
                    if (lineNoteRequests[box.openKey] !== request) {
                        reply(Message("line-note").payload(LineNoteReply(request.uid, request.property, request.line)))
                        return@execute
                    }
                    val note = runCatching { afield.ui.output.LineNotes.note(box, request.property, request.allCode, request.line) }
                        .onFailure { lprintln("warning,study", "line note for '${box.name}' line ${request.line} failed: $it") }
                        .getOrNull()
                    reply(Message("line-note").payload(LineNoteReply(request.uid, request.property, request.line,
                        note?.caption.orEmpty(),
                        note?.png?.let { "data:image/png;base64," + java.util.Base64.getEncoder().encodeToString(it) }.orEmpty(),
                        note?.volatile == true,
                        note?.meta.orEmpty(),
                        note?.value.orEmpty().map { LineNoteSegment(it.text, it.strong) },
                        note?.imageScale ?: 1)))
                }
                Handled.yes
            })

            // The browser owns the final completion ordering, so it reports request, presentation,
            // and outcome events after ranking/merging rather than asking this server to guess what
            // was visible. Enrich those events with server-only box context before appending them.
            handlers["completion-interaction"] = mutableSetOf({ message, _ ->
                val event = Json.decodeFromJsonElement<CompletionInteractionEvent>(message.payload!!)
                val target = box(event.uid)
                val info = thisSessionInfo.get()
                CompletionInteractionLogger.record(
                    event = event,
                    box = target,
                    documentName = info.documentName,
                    documentPath = info.filename
                )
                Handled.yes
            })

            handlers["symbol-context"] = mutableSetOf({ message, reply ->
                val exec = Json.decodeFromJsonElement<SymbolContextRequest>(message.payload!!)
                val box = box(exec.uid)

                GlobalScope.launch(Dispatchers.Default) {
                    val result = box.ke.describeSymbolContext(box, exec)
                    reply(Message("symbol-context").payload(result))
                }

                Handled.yes
            })

            // Which strings of a box's code are StackSL: `#stacksl` ones and those assigned to its
            // `stack.auto` slots. The editor colours them; only the server knows the slots.
            handlers["stacksl-regions"] = mutableSetOf({ message, reply ->
                val request = Json.decodeFromJsonElement<StackSLRegionsRequest>(message.payload!!)
                val box = box(request.uid)

                GlobalScope.launch(Dispatchers.Default) {
                    val regions = runCatching {
                        afield.lang.stacksl.study.EmbeddedStackSL.regions(request.code, afield.lang.stacksl.study.EmbeddedStackSL.slots(box))
                            .map { StackSLRegion(it.bodyStart, it.bodyEnd, it.slot) }
                    }.getOrDefault(emptyList())
                    reply(Message("stacksl-regions").payload(StackSLRegionsResponse(regions)))
                }

                Handled.yes
            })

            handlers["glsl-context"] = mutableSetOf({ message, reply ->
                val exec = Json.decodeFromJsonElement<SymbolContextRequest>(message.payload!!)
                val box = box(exec.uid)

                GlobalScope.launch(Dispatchers.Default) {
                    reply(Message("glsl-context").payload(GlslCompletionSupport.describeContext(box, exec)))
                }

                Handled.yes
            })

            handlers["debug-probe"] = mutableSetOf({ message, reply ->
                val request = Json.decodeFromJsonElement<DebugProbeRequest>(message.payload!!)
                val box = box(request.uid)

                GlobalScope.launch(Dispatchers.Default) {
                    val execution = box.ke as? KotlinExecution
                    if (execution == null) {
                        reply(
                            Message("debug-probe-event").payload(
                                DebugProbeEvent(
                                    requestId = request.requestId,
                                    uid = request.uid,
                                    phase = "error",
                                    symbol = request.symbol,
                                    line = request.line,
                                    html = "Debug probes are only available for Kotlin boxes.",
                                    channel = "debug probe",
                                    annotation = "<i>debug</i>",
                                    done = true
                                )
                            )
                        )
                        return@launch
                    }

                    RuntimeDebugProbeService.startProbe(box, request, execution, reply)
                }

                Handled.yes
            })

            // Source-location probe: no box, any loaded class/file. Used by the MCP
            // bridge so agents can inspect runtime values anywhere in src/.
            handlers["debug-source-probe"] = mutableSetOf({ message, reply ->
                val request = Json.decodeFromJsonElement<DebugSourceProbeRequest>(message.payload!!)
                GlobalScope.launch(Dispatchers.Default) {
                    RuntimeDebugProbeService.startSourceProbe(request, reply)
                }
                Handled.yes
            })

            handlers["complete-kotlin-ai"] = mutableSetOf({ message, reply ->
                val exec = Json.decodeFromJsonElement<CompletionRequest>(message.payload!!)
                val box = box(exec.uid)
                lprintln(
                    "info,ai_completions",
                    "kotlin-ai request uid=${exec.uid} prop=${exec.property} line=${exec.line} col=${exec.column} pos=${exec.position} len=${exec.allCode.length}"
                )
                val bounds = runCatching {
                    getTokenBounds(exec.allCode, exec.position)
                }.getOrElse { CompletionTokenBounds(exec.position, exec.position) }
                val activeToken = exec.allCode
                    .substring(bounds.start.coerceIn(0, exec.allCode.length), bounds.end.coerceIn(0, exec.allCode.length))
                    .trim()

                fun normalizeAiInsertion(raw: String): String {
                    if (activeToken.isBlank() || raw.isBlank()) return raw
                    if (raw.trimStart().startsWith(activeToken)) return raw
                    val identifierToken = activeToken.all { it.isLetterOrDigit() || it == '_' }
                    val startsLikeIdentifier = raw.firstOrNull()?.let { it.isLetterOrDigit() || it == '_' } == true
                    return if (identifierToken && startsLikeIdentifier) activeToken + raw else raw
                }

                if (box.ke !is KotlinExecution) {
                    lprintln("info,ai_completions", "kotlin-ai skip: box is not KotlinExecution (uid=${exec.uid})")
                    reply(
                        Message("complete-kotlin-ai").payload(
                            Completion(
                                boundsStart = bounds.start,
                                boundsEnd = bounds.end,
                                metadata = emptyList()
                            )
                        )
                    )
                    return@mutableSetOf Handled.yes
                }

                val activeAiCompletions = aiKotlinCompletionsInFlight.incrementAndGet()
                val throttleKey = "${exec.uid}:${exec.property}"
                val now = System.currentTimeMillis()
                val last = aiKotlinNotifyThrottle[throttleKey] ?: 0L
                if (activeAiCompletions == 1 || now - last > 1500) {
                    aiKotlinNotifyThrottle[throttleKey] = now
                    notify("Kotlin AI completion… <<spinner>>", "*ai_completions")
                }

                val docName = File(thisSessionInfo.get().filename).name
                val fileKey = "afield://$docName/${exec.uid}/${exec.property}"

                GlobalScope.launch(Dispatchers.IO) {
                    try {
                        val t0 = System.nanoTime()
                        val candidates = runCatching {
                            Ai4KotlinAutocomplete.complete(
                                fileKey = fileKey,
                                code = exec.allCode,
                                line = exec.line,
                                column = exec.column,
                                position = exec.position
                            )
                        }.onFailure {
                            lprintln(
                                "warning,ai_completions",
                                "kotlin-ai failed uid=${exec.uid}: ${it.javaClass.simpleName}: ${it.message}"
                            )
                        }.getOrElse { emptyList() }
                        val ms = (System.nanoTime() - t0) / 1_000_000
                        lblock(
                            "info, ai_completions", "responses are"

                        ) {
                            lprint(
                                "info, ai_completions",
                                "kotlin-ai response uid=${exec.uid} prop=${exec.property} candidates=${candidates.size} in ${ms}ms"
                            )
                            candidates.forEach {
                                lprint("info, ai_completions", "${it.text} ${it.documentation}")
                            }
                        }

                        val metadata = candidates.take(3).mapIndexed { idx, candidate ->
                            val insertion = normalizeAiInsertion(candidate.text)
                            val display = insertion.lineSequence().firstOrNull()?.trim().orEmpty()
                            val doc = buildString {
                                val notes = candidate.documentation.ifBlank { "GPT-5.1-codex-mini" }
                                append(notes.trim())
                                if (insertion.isNotBlank()) {
                                    append("\n\n```kotlin\n")
                                    append(insertion.trimEnd())
                                    append("\n```")
                                }
                            }.trimEnd()

                            Metadata(
                                icon = "keyword",
                                tail = "AI ${idx + 1}",
                                text = insertion,
                                displayText = if (display.isNotEmpty()) display else "AI completion ${idx + 1}",
                                documentation = doc,
                                category = "ai"
                            )
                        }

                        reply(
                            Message("complete-kotlin-ai").payload(
                                Completion(
                                    boundsStart = bounds.start,
                                    boundsEnd = bounds.end,
                                    metadata = metadata
                                )
                            )
                        )
                    } finally {
                        val remaining = aiKotlinCompletionsInFlight.decrementAndGet()
                        if (remaining <= 0) {
                            aiKotlinCompletionsInFlight.set(0)
                            notify("Kotlin AI completion finished", "*ai_completions")
                        }
                    }
                }

                Handled.yes
            })

            handlers["resolve-completion"] = mutableSetOf({ message, reply ->
                val exec = Json.decodeFromJsonElement<CompletionResolveRequest>(message.payload!!)
                val docName = File(thisSessionInfo.get().filename).name
                val fileKey = "afield://$docName/${exec.uid}/${exec.property}"

                GlobalScope.launch(Dispatchers.IO) {
                    val doc = runCatching {
                        Ai4CompletionDoc.resolveDoc(
                            fileKey = fileKey,
                            label = exec.label,
                            displayText = exec.displayText,
                            insertText = exec.insertText,
                            detail = exec.detail,
                            existingDoc = exec.existingDocumentation,
                            allCode = exec.allCode,
                            line = exec.line,
                            column = exec.column,
                            documentationSourceName = exec.documentationSourceName,
                            documentationSourcePath = exec.documentationSourcePath,
                            documentationSourceLine = exec.documentationSourceLine
                        )
                    }.getOrElse { "" }
                    val linked = runCatching { KotlinCompletionSupport.linkifyKDocSymbols(doc) }.getOrDefault(doc)
                    reply(Message("resolve-completion").payload(CompletionResolveResult(linked)))
                }

                Handled.yes
            })

            handlers["resolve-source"] = mutableSetOf({ message, reply ->
                val req = Json.decodeFromJsonElement<SourceCardRequest>(message.payload!!)
                GlobalScope.launch(Dispatchers.IO) {
                    val card = runCatching {
                        KotlinCompletionSupport.resolveSourceCard(
                            symbol = req.symbol.ifBlank { null },
                            path = req.path.ifBlank { null },
                            line = req.line
                        )
                    }.getOrElse { SourceCardResult() }
                    reply(Message("resolve-source").payload(card))
                }
                Handled.yes
            })


            handlers["perform-action"] = mutableSetOf(
                { message, reply: (Message) -> Unit ->
                    val exec = Json.decodeFromJsonElement<Perform_action>(message.payload!!)
                    val selected = exec.uid_currentSelection.mapNotNull { box(it, createIfMissing = false) }
                    val selectedActions = selected
                        .flatMap { it.gather<MutableMap<String, Action>>("actions").entries }
                        .associate { it.key to it.value }
                    val action = actionTable[exec.uid_action] ?: selectedActions[exec.uid_action]?.let { selectedAction ->
                        { selection: List<Box> -> selectedAction.target(selection) }
                    }
                    if (action == null) {
                        lprintln("warning,server", "no such action '${exec.uid_action}'")
                        reply(
                            Message("perform-action").payload(
                                PerformActionResult(
                                    actionId = exec.uid_action,
                                    found = false,
                                    success = false,
                                    selectedUids = selected.map { it.id },
                                    availableActionIds = selectedActions.keys.sorted(),
                                    error = "no such action '${exec.uid_action}'"
                                )
                            )
                        )
                    } else {
                        val previousProperty = currentActionProperty.get()
                        currentActionProperty.set(exec.uid_property.ifBlank { "code" })
                        try {
                            action.invoke(selected)
                            reply(
                                Message("perform-action").payload(
                                    PerformActionResult(
                                        actionId = exec.uid_action,
                                        found = true,
                                        success = true,
                                        selectedUids = selected.map { it.id },
                                        availableActionIds = selectedActions.keys.sorted()
                                    )
                                )
                            )
                        } catch (t: Throwable) {
                            reply(
                                Message("perform-action").payload(
                                    PerformActionResult(
                                        actionId = exec.uid_action,
                                        found = true,
                                        success = false,
                                        selectedUids = selected.map { it.id },
                                        availableActionIds = selectedActions.keys.sorted(),
                                        error = t.message ?: t.javaClass.name
                                    )
                                )
                            )
                            throw t
                        } finally {
                            currentActionProperty.set(previousProperty)
                        }
                    }
                    Handled.yes
                })

            handlers["copy-boxes"] = mutableSetOf({ message, reply ->
                val req = Json.decodeFromJsonElement<CopyBoxes>(message.payload!!)
                val info = thisSessionInfo.get()
                val boxes = req.uids.mapNotNull { uid ->
                    if (uid == "root") info.root else info.boxes[uid]
                }.toSet()
                val boxesWithNested = collectAllNestedBoxes(boxes)
                val edn = SavingContext().exportEdnPackage(boxesWithNested, info.filename)
                val filename = File(info.filename).nameWithoutExtension.ifBlank { "document" }
                val countMessage = formatBoxCountMessage(boxes.size, boxesWithNested.size, "Copied")
                notify("$countMessage to clipboard", "copy")
                reply(Message("copy-boxes").payload(CopyBoxesResult(edn, filename)))
                Handled.yes
            })

            handlers["export-document"] = mutableSetOf({ _, reply ->
                val info = thisSessionInfo.get()
                // Include root box in export to preserve root properties like bookmarks
                val allBoxes = info.boxes.values.toMutableSet()
                allBoxes.add(info.root)
                val edn = SavingContext().exportEdnPackage(allBoxes, info.filename)
                val filename = File(info.filename).nameWithoutExtension.ifBlank { "document" }
                reply(Message("export-document").payload(ExportDocumentResult(edn, filename)))
                Handled.yes
            })

            handlers["export-web-document"] = mutableSetOf({ _, reply ->
                val info = thisSessionInfo.get()
                val source = afield.document.workspace.exportWebDocument(info)
                val native = afield.document.workspace.nativePublicationTargets(info)
                controlUpdateScope.launch {
                    reply(Message("export-web-document").payload(
                        afield.document.workspace.captureNativePublication(source, native)
                    ))
                }
                Handled.yes
            })

            handlers["paste-boxes"] = mutableSetOf({ message, reply ->
                val req = Json.decodeFromJsonElement<PasteBoxes>(message.payload!!)
                val info = thisSessionInfo.get()
                val usedIds = info.boxes.keys
                val ctx = SavingContext()
                val transferIds = ctx.readEdnTransfersFromString(req.edn, recordInto = info.filename).map { it.id }.toSet()
                // Keep refs to boxes that already exist in this document, but only remap ids that belong to
                // the pasted payload itself.
                val allowedRefIds = transferIds + usedIds + "root"
                val idMap = mutableMapOf<String, String>()
                val filter: (String) -> String = { source ->
                    when {
                        source == "root" -> "root"
                        source !in transferIds -> source
                        else -> idMap.getOrPut(source) {
                            if (usedIds.contains(source)) UUID.randomUUID().toString() else source
                        }
                    }
                }

                val newBoxes = ctx.loadFromEdnText(req.edn, info.filename, filter, allowedRefIds)

                // Only translate top-level boxes, not nested children. Nested boxes have frames that are
                // relative to their parent's position (offset by -parent.x, -(parent.y + parent.h)).
                // Translating them would incorrectly add the offset twice since they move with their parent.
                val nestedBoxes = newBoxes.flatMap { it.nested }.toSet()
                newBoxes.forEach { b ->
                    if (b.id != "root" && b !in nestedBoxes) {
                        b.frame = b.frame.copy(x = b.frame.x + 10.0, y = b.frame.y + 10.0)
                    }
                    b.resyncAll()
                }
                info.topologyGeneration++
                doResync()
                notify("Pasted ${newBoxes.size} box${if (newBoxes.size == 1) "" else "es"} (+10,+10)", "paste")
                info.autorunBoxes(newBoxes)
                reply(Message("paste-boxes").payload(PasteBoxesResult(newBoxes.map { it.id })))
                Handled.yes
            })

            handlers["slideshow-command"] = mutableSetOf({ message, reply ->
                val cmd = Json.decodeFromJsonElement<SlideShowCommand>(message.payload!!)
                val info = thisSessionInfo.get()

                // The slideshow whose step is on screen in this document; before any step has been
                // shown, fall back to the first box holding one (a document may hold several guides).
                val candidates = info.boxes.values.mapNotNull { it.getPropertyRaw("slideShow") as? SlideShowInstance }
                    .filter { !cmd.guideOnly || it.presentationOptions == null }
                val slideShow = if (cmd.slideshowId.isNotBlank()) candidates.firstOrNull { it.slideshowId == cmd.slideshowId }
                    else SlideShowInstance.activeIn(info.root)?.takeIf { it in candidates } ?: candidates.firstOrNull()
                if (slideShow != null) GlobalScope.launch { slideShow.command(cmd.command) }
                Handled.yes
            })

            // Arrange Boxes by Presentation (palette): lay the document out by the talk's sections.
            // The server knows the order, the client the size of every output panel; see
            // afield.ui.slides.PresentationArrangement.
            handlers["arrange-by-presentation"] = mutableSetOf({ _, _ ->
                val info = thisSessionInfo.get()
                val shows = info.boxes.values.mapNotNull { it.getPropertyRaw("slideShow") as? SlideShowInstance }
                    .filter { it.presentationOptions != null }
                val show = SlideShowInstance.activeIn(info.root)?.takeIf { it in shows } ?: shows.firstOrNull()
                if (show == null) notify("Run the Presentation box first: its talk decides the order", "layout")
                else GlobalScope.launch { afield.ui.slides.PresentationArrangement.arrange(show) }
                Handled.yes
            })

            handlers["presentation-shown"] = mutableSetOf({ message, _ ->
                afield.ui.slides.WaitingPresentations.shown(thisSessionInfo.get(),
                    Json.decodeFromJsonElement<afield.app.protocol.PresentationShown>(message.payload!!).slideshowId)
                Handled.yes
            })

            handlers["arrange-boxes-result"] = mutableSetOf({ message, _ ->
                afield.ui.slides.PresentationArrangement.complete(
                    Json.decodeFromJsonElement<afield.app.protocol.ArrangeBoxesResult>(message.payload!!))
                Handled.yes
            })

            handlers["controller-selection"] = mutableSetOf({ message, reply ->
                val selection = Json.decodeFromJsonElement<ControllerSelectionState>(message.payload!!)
                recordControllerSelection(thisSessionInfo.get(), selection)
                // Fan the selection out to peers sharing this session's selection context
                // (never back to the originator, or it would echo).
                val me = thisSession.get()
                selectionContextOf(me)?.let { context ->
                    selectionContextSessions[context]?.forEach { peer ->
                        if (peer != me) _send(peer, message)
                    }
                }
                Handled.yes
            })

            handlers["shared-ui-intent"] = mutableSetOf({ message, _ ->
                // Validate before relaying so a malformed payload cannot poison every peer in the
                // context. Intents are ephemeral and never applied by the server itself.
                Json.decodeFromJsonElement<SharedUiIntent>(message.payload!!)
                val me = thisSession.get()
                selectionContextOf(me)?.let { context ->
                    selectionContextSessions[context]?.forEach { peer ->
                        if (peer != me) _send(peer, message)
                    }
                }
                Handled.yes
            })

            handlers["slider-update"] = mutableSetOf({ message, reply ->
                val update = Json.decodeFromJsonElement<SliderUpdate>(message.payload!!)
                lprintln("debug,slider", "Received slider update: ${update.sliderId} = ${update.value}")
                val updatedControls = updateControllerControlValue(update.sliderId) { it.copy(value = update.value) }
                broadcastControllerControlUpdates(updatedControls, thisSessionInfo.get().filename)

                // Get the callback for this slider and invoke it
                val callback = getSliderCallback(update.sliderId)
                if (callback != null) {
                    // Newest value wins, one callback of a box at a time, off this socket's consumer (ControlCallbackLanes).
                    deliverControlCallback(update.sliderId) { callback(update.value) }
                } else {
                    lprintln("warning,slider", "No callback registered for slider: ${update.sliderId}")
                }

                Handled.yes
            })

            handlers["vec2-update"] = mutableSetOf({ message, reply ->
                val update = Json.decodeFromJsonElement<Vec2Update>(message.payload!!)
                lprintln("debug,controls", "Received vec2 update: ${update.controlId} = (${update.x}, ${update.y})")
                val updatedControls =
                    updateControllerControlValue(update.controlId) { it.copy(x = update.x, y = update.y) }
                broadcastControllerControlUpdates(updatedControls, thisSessionInfo.get().filename)

                val callback = getVec2Callback(update.controlId)
                if (callback != null) {
                    // Newest value wins, one callback of a box at a time, off this socket's consumer (ControlCallbackLanes).
                    deliverControlCallback(update.controlId) { callback(Vector2f(update.x.toFloat(), update.y.toFloat())) }
                } else {
                    lprintln("warning,controls", "No callback registered for vec2: ${update.controlId}")
                }

                Handled.yes
            })

            handlers["checkbox-update"] = mutableSetOf({ message, reply ->
                val update = Json.decodeFromJsonElement<CheckboxUpdate>(message.payload!!)
                lprintln("debug,controls", "Received checkbox update: ${update.controlId} = ${update.value}")
                val updatedControls = updateControllerControlValue(update.controlId) { it.copy(checked = update.value) }
                broadcastControllerControlUpdates(updatedControls, thisSessionInfo.get().filename)

                val callback = getCheckboxCallback(update.controlId)
                if (callback != null) {
                    // Newest value wins, one callback of a box at a time, off this socket's consumer (ControlCallbackLanes).
                    deliverControlCallback(update.controlId) { callback(update.value) }
                } else {
                    lprintln("warning,controls", "No callback registered for checkbox: ${update.controlId}")
                }

                Handled.yes
            })

            registerButtonUpdateHandler() // afield/ButtonControlHandler.kt — see its KDoc
            registerArrayControlUpdateHandler() // afield/visualizers.kt
            registerFileChooserHandler() // afield/ui/output/FileChooser.kt
            handlers["fline-click"] = mutableSetOf({ message, reply ->
                val click = Json.decodeFromJsonElement<FLineClick>(message.payload!!)
                lprintln("debug,fline", "Received FLine click: ${click.callbackId}")

                val callback = getFLineClickCallback(click.callbackId)
                if (callback != null) {
                    val intersection = click.toIntersection()
                    GlobalScope.launch {
                        try {
                            callback(intersection)
                        } catch (e: Exception) {
                            lprintln("error,fline", "Error in FLine click callback: ${e.message}")
                            e.printStackTrace()
                        }
                    }
                } else {
                    lprintln("warning,fline", "No callback registered for FLine: ${click.callbackId}")
                }

                Handled.yes
            })

            handlers["lines-drag"] = mutableSetOf({ message, _ ->
                val drag = Json.decodeFromJsonElement<LinesDrag>(message.payload!!)
                // In order per drawing, off this thread; a queued move is replaced by a newer one.
                afield.ui.visualization.receiveLinesDrag(drag)
                Handled.yes
            })

            handlers["lines-view"] = mutableSetOf({ message, _ ->
                // Latest wins per drawing, off this thread: only where a pan or zoom ended up matters.
                afield.ui.visualization.receiveLinesView(Json.decodeFromJsonElement<LinesView>(message.payload!!))
                Handled.yes
            })

            handlers["fline-hover"] = mutableSetOf({ message, _ ->
                val hover = Json.decodeFromJsonElement<FLineHoverEvent>(message.payload!!)
                val callback = afield.ui.output.getFLineHoverCallback(hover.callbackId)
                if (callback != null) {
                    // In order, off this socket: leaving one mark and entering the next arrive together.
                    deliverControlCallback(hover.callbackId, edge = true) {
                        callback(afield.graphics.render.FLineHover(hover.entered, hover.key, hover.label, hover.lineIndex))
                    }
                }
                Handled.yes
            })

            handlers["custom-marking-request"] = mutableSetOf({ message, reply ->
                val request = Json.decodeFromJsonElement<CustomMarkingRequest>(message.payload!!)
                val info = thisSessionInfo.get()
                val box = info.boxes[request.uid]
                if (box != null) {
                    val entries = prepareCustomMarkingEntries(box)
                    val response = CustomMarkingResponse(request.uid, entries)
                    reply(Message(message.replyTo ?: "custom-marking-response").payload(response))
                }
                Handled.yes
            })

            handlers["nest-list-request"] = mutableSetOf({ message, reply ->
                val request = Json.decodeFromJsonElement<afield.app.protocol.NestListRequest>(message.payload!!)
                val info = thisSessionInfo.get()
                val nest = info.boxes[request.uid]
                if (nest != null) {
                    val rows = nestListRows(nest, File(info.filename).takeIf { it.isDirectory })
                    reply(
                        Message(message.replyTo ?: "nest-list-response")
                            .payload(afield.app.protocol.NestListResponse(request.uid, rows))
                    )
                }
                Handled.yes
            })

            handlers["custom-marking-fire"] = mutableSetOf({ message, reply ->
                val fire = Json.decodeFromJsonElement<CustomMarkingFire>(message.payload!!)
                val ownerSession = thisSessionInfo.get()
                val ownerSocket = thisSession.get()
                GlobalScope.launch(Runloop.runLoop.main + thisSessionInfo.asContextElement(ownerSession) + thisSession.asContextElement(ownerSocket)) {
                    try {
                        fireCustomMarkingCallback(fire.callbackId)
                    } catch (e: Exception) {
                        lprintln("error,custom-marking", "Error in custom marking callback: ${e.message}")
                        e.printStackTrace()
                    }
                }
                Handled.yes
            })

            handlers["fline-edit-translate"] = mutableSetOf({ message, reply ->
                val update = Json.decodeFromJsonElement<FLineTranslatePoints>(message.payload!!)
                val session = getFLineEditSession(update.sessionId)
                if (session == null) {
                    lprintln("warning,fline", "No edit session registered for FLine session: ${update.sessionId}")
                    return@mutableSetOf Handled.yes
                }

                // Applied in websocket order, so the fline-edit-commit that follows a drag sees every delta.
                try {
                    session.translate(update)
                } catch (e: Exception) {
                    lprintln("error,fline", "Error applying FLine edit translation: ${e.message}")
                    e.printStackTrace()
                }

                Handled.yes
            })

            handlers["fline-edit-commit"] = mutableSetOf({ message, reply ->
                val id = (message.payload as? kotlinx.serialization.json.JsonObject)?.get("sessionId")
                    ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
                val session = id?.let { getFLineEditSession(it) } ?: return@mutableSetOf Handled.yes
                // As threeLines does: the snapshot and the callback both happen here, in websocket order.
                runCatching { session.commit() }.onFailure { lprintln("error,fline", "onEditCommitted failed: ${it.message}") }
                Handled.yes
            })

            handlers["fline-edit-add-line"] = mutableSetOf({ message, reply ->
                val update = Json.decodeFromJsonElement<FLineAddLine>(message.payload!!)
                val session = getFLineEditSession(update.sessionId)
                if (session == null) {
                    lprintln("warning,fline", "No edit session registered for FLine session: ${update.sessionId}")
                    return@mutableSetOf Handled.yes
                }

                try {
                    session.addLine(update)
                } catch (e: Exception) {
                    lprintln("error,fline", "Error adding FLine to edit session: ${e.message}")
                    e.printStackTrace()
                }

                Handled.yes
            })

            handlers["fline-edit-begin-line"] = mutableSetOf({ message, reply ->
                val update = Json.decodeFromJsonElement<FLineBeginLine>(message.payload!!)
                val session = getFLineEditSession(update.sessionId)
                if (session == null) {
                    lprintln("warning,fline", "No edit session registered for FLine session: ${update.sessionId}")
                    return@mutableSetOf Handled.yes
                }

                try {
                    session.beginLine(update)
                } catch (e: Exception) {
                    lprintln("error,fline", "Error beginning live FLine stroke: ${e.message}")
                    e.printStackTrace()
                }

                Handled.yes
            })

            handlers["fline-edit-append-line"] = mutableSetOf({ message, reply ->
                val update = Json.decodeFromJsonElement<FLineAppendLine>(message.payload!!)
                val session = getFLineEditSession(update.sessionId)
                if (session == null) {
                    lprintln("warning,fline", "No edit session registered for FLine session: ${update.sessionId}")
                    return@mutableSetOf Handled.yes
                }

                try {
                    session.appendLine(update)
                } catch (e: Exception) {
                    lprintln("error,fline", "Error appending live FLine stroke: ${e.message}")
                    e.printStackTrace()
                }

                Handled.yes
            })

            handlers["fline-edit-end-line"] = mutableSetOf({ message, reply ->
                val update = Json.decodeFromJsonElement<FLineEndLine>(message.payload!!)
                val session = getFLineEditSession(update.sessionId)
                if (session == null) {
                    lprintln("warning,fline", "No edit session registered for FLine session: ${update.sessionId}")
                    return@mutableSetOf Handled.yes
                }

                try {
                    session.endLine(update)
                } catch (e: Exception) {
                    lprintln("error,fline", "Error ending live FLine stroke: ${e.message}")
                    e.printStackTrace()
                }

                Handled.yes
            })

            handlers["fline-edit-clear"] = mutableSetOf({ message, reply ->
                val update = Json.decodeFromJsonElement<FLineClearSession>(message.payload!!)
                val session = getFLineEditSession(update.sessionId)
                if (session == null) {
                    lprintln("warning,fline", "No edit session registered for FLine session: ${update.sessionId}")
                    return@mutableSetOf Handled.yes
                }

                try {
                    session.clear()
                } catch (e: Exception) {
                    lprintln("error,fline", "Error clearing FLine edit session: ${e.message}")
                    e.printStackTrace()
                }

                Handled.yes
            })

            handlers["string-update"] = mutableSetOf({ message, reply ->
                val update = Json.decodeFromJsonElement<StringUpdate>(message.payload!!)
                lprintln("debug,controls", "Received string update: ${update.controlId} = ${update.value}")
                val updatedControls = updateControllerControlValue(update.controlId) { it.copy(text = update.value) }
                broadcastControllerControlUpdates(updatedControls, thisSessionInfo.get().filename)

                val callback = getStringCallback(update.controlId)
                if (callback != null) {
                    // Newest value wins, one callback of a box at a time, off this socket's consumer (ControlCallbackLanes).
                    deliverControlCallback(update.controlId) { callback(update.value) }
                } else {
                    lprintln("warning,controls", "No callback registered for string: ${update.controlId}")
                }

                Handled.yes
            })

            handlers["file-upload-update"] = mutableSetOf({ message, reply ->
                val update = Json.decodeFromJsonElement<FileUploadUpdate>(message.payload!!)
                lprintln(
                    "debug,controls",
                    "Received file upload: ${update.controlId} with ${update.files.size} file(s)"
                )

                // Always store for polling (Python widgets read via getFileUploadData)
                storeFileUploadData(update.controlId, update.files)

                // Also call explicit callback if registered (Kotlin widgets)
                val callback = getFileUploadCallback(update.controlId)
                if (callback != null) {
                    GlobalScope.launch {
                        try {
                            callback(update.files)
                        } catch (e: Exception) {
                            lprintln("error,controls", "Error in file upload callback: ${e.message}")
                            e.printStackTrace()
                        }
                    }
                }

                Handled.yes
            })

            handlers["color-update"] = mutableSetOf({ message, reply ->
                val update = Json.decodeFromJsonElement<ColorUpdate>(message.payload!!)
                lprintln(
                    "debug,controls",
                    "Received color update: ${update.controlId} = rgba(${update.r}, ${update.g}, ${update.b}, ${update.a})"
                )
                val updatedControls = updateControllerControlValue(update.controlId) {
                    it.copy(
                        r = update.r,
                        g = update.g,
                        b = update.b,
                        a = update.a,
                        value = update.a
                    )
                }
                broadcastControllerControlUpdates(updatedControls, thisSessionInfo.get().filename)

                val callback = getColorCallback(update.controlId)
                if (callback != null) {
                    // Newest value wins, one callback of a box at a time, off this socket's consumer (ControlCallbackLanes).
                    deliverControlCallback(update.controlId) { callback(
                                Vector4f(
                                    update.r.toFloat(),
                                    update.g.toFloat(),
                                    update.b.toFloat(),
                                    update.a.toFloat()
                                )
                            ) }
                } else {
                    lprintln("warning,controls", "No callback registered for color: ${update.controlId}")
                }

                Handled.yes
            })

            // Layers system handlers
            handlers["set-visible-layers"] = mutableSetOf({ message, reply ->
                val update = Json.decodeFromJsonElement<SetVisibleLayers>(message.payload!!)
                lprintln("debug,layers", "Setting visible layers: ${update.layers}, animated: ${update.animated}")
                thisSessionInfo.get().visibleLayers.clear()
                thisSessionInfo.get().visibleLayers.addAll(update.layers)
                // Update visibility of all boxes based on their layers
                thisSessionInfo.get().boxes.values.forEach { box ->
                    updateBoxVisibility(box, thisSessionInfo.get())
                }

                // If animated, send custom visibility change messages
                if (update.animated) {
                    thisSessionInfo.get().boxes.values.forEach { box ->
                        // A JsonObject, not a Map<String, Any>: kotlinx.serialization has no serializer
                        // for Any, so the map threw here and no box faded (docs/layers.md capture).
                        val visibilityMessage = Message("set-visibility-animated").payload(
                            kotlinx.serialization.json.JsonObject(
                                mapOf(
                                    "uid" to kotlinx.serialization.json.JsonPrimitive(box.id),
                                    "visible" to kotlinx.serialization.json.JsonPrimitive(box.visible),
                                    "duration" to kotlinx.serialization.json.JsonPrimitive(update.duration),
                                )
                            )
                        )
                        box.inside.sessions.forEach { _send(it, visibilityMessage) }
                    }
                } else {
                    doResync()
                }
                Handled.yes
            })

            // Active-layer switch = save-then-apply. Before changing the active
            // layer we snapshot the current frame of every box that belongs to the
            // OLD active layer into box.layerFrames[oldActiveLayer], then apply the
            // saved frames for the NEW active layer. Net effect: moving a box while
            // a layer is active auto-records its position for that layer, and
            // switching layers captures/restores positions round-trip. A layer's
            // first activation just uses whatever positions boxes already have.
            // Known gap: deactivating (layer = null) leaves boxes at their last
            // position; original frames are not tracked/restored.
            handlers["set-active-layer"] = mutableSetOf({ message, reply ->
                val update = Json.decodeFromJsonElement<SetActiveLayer>(message.payload!!)
                lprintln("debug,layers", "Setting active layer: ${update.layer}, animated: ${update.animated}")
                val oldActiveLayer = thisSessionInfo.get().activeLayer

                // No-op if the active layer is unchanged.
                if (update.layer == oldActiveLayer) {
                    Handled.yes
                } else {

                    // When leaving an active layer, save current positions to that layer's frames
                    if (oldActiveLayer != null) {
                        thisSessionInfo.get().boxes.values.forEach { box ->
                            // Only save if box is visible in the old layer
                            val boxLayers = parseLayersList(box.layers)
                            if (boxLayers.contains(oldActiveLayer)) {
                                box.layerFrames[oldActiveLayer] = box.frame
                                // An in-place write to the map: no property set, so mark it.
                                box.notePersistentChange("layerFrames")
                                lprintln(
                                    "debug,layers",
                                    "Saved frame for box ${box.id} in layer $oldActiveLayer: ${box.frame}"
                                )
                            }
                        }
                    }

                    thisSessionInfo.get().activeLayer = update.layer

                    // Apply frame overrides for the new active layer
                    if (update.layer != null) {
                        thisSessionInfo.get().boxes.values.forEach { box ->
                            val layerFrame = box.layerFrames[update.layer]
                            if (layerFrame != null) {
                                box.frame = layerFrame
                                lprintln(
                                    "debug,layers",
                                    "Applied frame for box ${box.id} from layer ${update.layer}: ${layerFrame}"
                                )

                                // Send animated rect if animation is requested
                                if (update.animated) {
                                    val animMessage = Message("set-animated-rect").payload(
                                        Set_animated_rect(box.id, "frame", layerFrame, update.duration)
                                    )
                                    box.inside.sessions.forEach { _send(it, animMessage) }
                                }
                            }
                        }
                    }

                    // Do regular resync if not animated (for non-frame properties and boxes without layer frames)
                    if (!update.animated) {
                        doResync()
                    }

                    Handled.yes
                }
            })

            handlers["get-all-layers"] = mutableSetOf({ message, reply ->
                val allLayers = mutableSetOf<String>()
                thisSessionInfo.get().boxes.values.forEach { box ->
                    val layers = parseLayersList(box.layers)
                    allLayers.addAll(layers)
                    allLayers.addAll(box.layerFrames.keys)
                }
                if (allLayers.isEmpty()) {
                    allLayers.add("default")
                }
                reply(Message("get-all-layers").payload(AllLayersResult(allLayers.sorted())))
                Handled.yes
            })

            handlers["output-ack"] = mutableSetOf({ _, _ ->
                // Release one pending output slot for this session and flush any rolling-buffer output
                // that can now fit through the pressure gate.
                releaseAndFlushOutputBackPressure(thisSession.get())
                Handled.yes
            })


            registerTemplate(home)
            persistWorkspacePath(home)
            afield.document.workspace.KitRuntime.start()
            installKitFirstOpen()

            val preferredPort = System.getenv("PORT")?.trim()?.toIntOrNull() ?: 9092
            val portFallbackCount =
                System.getenv("AFIELD_PORT_FALLBACK_COUNT")?.trim()?.toIntOrNull()?.coerceAtLeast(1) ?: 20
            var port = preferredPort
            // Desktop use stays local. Remote shells (including visionOS) opt into LAN binding.
            val httpsHost = fieldServerBindHost()
            val lanDiscovery = FieldLanDiscovery()
            lprintln("info,startup", "HTTPS bind: $httpsHost:$preferredPort")
            val keystorePath =
                System.getenv("AFIELD_KEYSTORE_PATH") ?: File(app, "config/field4-local.p12").absolutePath
            val keystorePassword = System.getenv("AFIELD_KEYSTORE_PASS") ?: "changeit"
            val keystoreAlias = System.getenv("AFIELD_KEYSTORE_ALIAS") ?: "field4"
            val keystoreFile = ensureLocalKeystore(File(keystorePath), keystorePassword, keystoreAlias)
            val keyStore = KeyStore.getInstance("PKCS12").apply {
                load(keystoreFile.inputStream(), keystorePassword.toCharArray())
            }

            fun createServer(bindPort: Int): EmbeddedServer<NettyApplicationEngine, NettyApplicationEngine.Configuration> {
                return embeddedServer(Netty, configure = {
                    // Serve HTTP/1.1 unless -Dafield.http2=true asks otherwise.
                    //
                    // Ktor's Netty engine used to wedge a whole h2 connection whenever a client
                    // cancelled one stream. NettyHttp2Handler is @Sharable, so its activeRequests
                    // counter is connection-global, and context.flush() is gated on that counter
                    // reaching zero. A cancelled stream never ran the decrement, so from then on no
                    // response on that connection was ever flushed — including the terminating
                    // END_STREAM DATA frame. Compression strips Content-Length from gzipped replies,
                    // so the browser could not tell the body was complete and held it open forever:
                    // a document tab that commits its navigation and then stays black, parser still
                    // parked on the plotly <script> in <head>. The welcome page triggers it readily,
                    // cancelling an in-flight search on every keystroke. Captured in a NetLog as a
                    // stream that took all 3,586,005 decompressed bytes and stopped, against a
                    // healthy load on the same connection ending in {"fin": true, "size": 0}.
                    //
                    // That is KTOR-9711, which Ktor 3.5.2 claims to fix by decrementing in
                    // respondWithFailure too. It is not enough for us. Measured on 3.5.2 with
                    // -Dafield.http2=true, driving the real welcome page: 4 of 15 open-a-document
                    // trials still wedged for the full 120s patience, and the split is exactly on
                    // whether a search fetch was aborted in flight at click time (4/4 hangs had two
                    // in flight, 11/11 successes had none). 3.5.2 also re-gated the flush on
                    // activeRequests == streamingResponses, so the counters can still fail to meet.
                    // The @Sharable connection-global state that produced the bug is untouched
                    // upstream and KTOR-6151 (Netty + HTTPS + Compression hangs) is still open.
                    //
                    // So HTTP/1.1 stays the default on merit, not superstition. It also fails safe:
                    // Content-Length and the chunked terminator turn a truncated response into an
                    // error rather than a silent hang, and the clients that would benefit from h2
                    // multiplexing are on a local network where it buys very little. Re-check with
                    // the flag if upstream moves.
                    //
                    // (This sentence used to read "Field only ever serves loopback". That was false
                    // — `httpsHost` fifteen lines below is `0.0.0.0` — and it was the kind of false
                    // that spreads, because it is exactly the assumption a route author reaches for
                    // when deciding whether an endpoint needs authentication. One of them did:
                    // `docsAnnotations.kt` shipped an unauthenticated POST that spawned a coding
                    // agent with write access to a checkout. Field serves the local network on
                    // purpose — the visionOS shell's WKWebViews load `/welcome` and `/index.html`
                    // from another device, see dev_docs/vision_frontend.md — so the binding is not
                    // the bug and narrowing it would break a real client. Routes that must not be
                    // reachable from another device have to say so themselves; see
                    // dev_docs/DOCS_IMPROVEMENT_AGENT.md.)
                    enableHttp2 = System.getProperty("afield.http2").toBoolean()
                    loopbackHttpPortFor(bindPort)?.let { localHttpPort ->
                        connector {
                            this.host = "127.0.0.1"
                            this.port = localHttpPort
                        }
                    }
                    // Tailscale Serve's own way in, on a port the system picks; see FieldTailnet.
                    if (FieldTailnet.command != null) {
                        connector {
                            this.host = "127.0.0.1"
                            this.port = 0
                        }
                    }
                    sslConnector(
                        keyStore = keyStore,
                        keyAlias = keystoreAlias,
                        keyStorePassword = { keystorePassword.toCharArray() },
                        privateKeyPassword = { keystorePassword.toCharArray() }
                    ) {
                        this.host = httpsHost
                        this.port = bindPort
                    }
                }) {
                    installTailnetGuard()
                    install(ContentNegotiation) {
                        json()
                    }

                    // The CORS block, the opt-in same-site write guard, and the startup line
                    // that says which of them you have. All three are at the bottom of this
                    // file, where a test can install the real thing instead of a copy.
                    installFieldApiCors()

                    // Patchy's threaded WebAssembly build needs SharedArrayBuffer. Field's Electron
                    // app turns that on directly (electron/main.js), so the headers that isolate a
                    // page are opt-in: AFIELD_CROSS_ORIGIN_ISOLATION=1, for Patchy in an external
                    // browser. They apply to every Field page and block every cross-origin iframe
                    // in every output area, so a Patchy install alone never turns them on.
                    val crossOriginIsolation = System.getenv("AFIELD_CROSS_ORIGIN_ISOLATION") == "1"
                    val patchyInstalledSite = File(System.getProperty("user.home"), ".field4/patchy-web/site")
                    val patchyWebRoot = System.getenv("AFIELD_PATCHY_WEB_ROOT")?.takeIf { it.isNotBlank() }
                        ?.let { File(it).canonicalFile }
                        ?: patchyInstalledSite.takeIf { File(it, "field-patchy.json").isFile }?.canonicalFile
                    if (patchyWebRoot != null) {
                        require(File(patchyWebRoot, "patchy.html").isFile) {
                            "AFIELD_PATCHY_WEB_ROOT must contain patchy.html"
                        }
                    }
                    if (crossOriginIsolation) {
                        intercept(ApplicationCallPipeline.Setup) {
                            call.response.header("Cross-Origin-Opener-Policy", "same-origin")
                            call.response.header("Cross-Origin-Embedder-Policy", "require-corp")
                        }
                    }

                    intercept(ApplicationCallPipeline.Setup) {
                        if (call.request.path() == "/api/import-offline-doc") {
                            call.response.headers.append("Access-Control-Allow-Private-Network", "true")
                            call.response.headers.append(HttpHeaders.Vary, "Origin")
                            call.response.headers.append(HttpHeaders.Vary, "Access-Control-Request-Private-Network")
                        }
                    }

                    install(Compression) {
                        gzip()
                        // The welcome-docs stream flushes one NDJSON line per document as it is
                        // parsed; routing it through the gzip buffer would coalesce those flushes
                        // and defeat the point of streaming, so leave it uncompressed.
                        excludeContentType(ContentType.parse("application/x-ndjson"))
                        // Three.js geometry buffers: float data barely compresses, and gzip would cost a
                        // core for as long as a large scene takes to stream.
                        excludeContentType(ContentType.parse(afield.graphics.three.THREE_BUFFERS_CONTENT_TYPE))
                    }

                    install(WebSockets) {
                        pingPeriod = 10.seconds
                        timeout = 30.minutes
                        maxFrameSize = Long.MAX_VALUE
                        masking = false
                    }

                    install(PartialContent)
                    install(AutoHeadResponse)

                    routing {
                        lanDiscovery.installRoutes(this)
                        installFieldDirectoryRoutes()
                        PatchyWebStorage.routes(this)
                        get("/health") {
                            call.respondText("ok", ContentType.Text.Plain)
                        }

                        // `/health` only says that some Field owns the port. Agent/test clients need
                        // this identity before reuse, or a sibling worktree's healthy JVM can execute
                        // the wrong bytecode and report a false green. The workspace is here for the
                        // same reason one step further out: which checkout is answering does not say
                        // where this server's documents live.
                        get("/api/instance-info") {
                            call.respond(
                                FieldInstanceInfo(
                                    repoRoot = File(".").canonicalFile.absolutePath,
                                    startedAtEpochMs = serverStartedAtEpochMs,
                                    pid = ProcessHandle.current().pid(),
                                    // Same idiom as `/api/workspace-switch` below: canonical when the
                                    // directory exists, absolute when it does not, never the raw
                                    // option string, so a client can compare it with its own path.
                                    workspace = displayWorkspacePath(home),
                                )
                            )
                        }

                        installFieldAudioProxyRoutes()
                        installSignalViewerRoutes()
                        installByteViewerRoutes()
                        installDocsAnnotationRoutes()
                        installDocumentGuideRoutes()
                        installTextFrameAssetRoutes()
                        installKitRoutes(::restartForKits)
                        installChatlogRoutes()

                        installControllerRoutes(::currentFieldPreferences)
                        installDrawingOnRoutes()
                        installSpatialInkRoutes()

                        get("/app-url") {
                            val preferences = currentFieldPreferences().also(::applyFieldPreferences)
                            val requestScheme = call.request.local.scheme
                            val requestPort = call.request.local.serverPort
                            val baseUrl = "$requestScheme://localhost:$requestPort"
                            // A document named on the command line opens regardless of the
                            // auto-open preference — this launch asked for it. The last-opened
                            // document is still only reopened when that preference says to.
                            val startupDocument = commandLineStartupDocumentName()
                                ?: lastOpenedDocumentName()
                                    ?.takeIf { preferences.autoOpenLastDocumentInDesktop }
                            val url = if (startupDocument != null) {
                                val target = URLEncoder.encode(startupDocument, "UTF-8")
                                "$baseUrl/index.html?file=$target"
                            } else {
                                "$baseUrl/welcome"
                            }
                            call.respondText(url, ContentType.Text.Plain)
                        }

                        get("/api/welcome-docs") {
                            val preferences = currentFieldPreferences().also(::applyFieldPreferences)
                            val recentDocuments = parseRecentDocuments(recentFns)
                            val liveSessions = documents.values
                                .asSequence()
                                .filter { it.sessions.isNotEmpty() }
                                .toList()
                            val liveWorkspaceCounts = liveSessions
                                .filter { !it.ephemeral }
                                .groupingBy { it.documentName }
                                .fold(0) { count, info -> count + info.sessions.size }
                            val runningExecutionCounts = documents.values
                                .asSequence()
                                .filter { !it.ephemeral }
                                .map { info ->
                                    info.documentName to info.boxes.values.count { box ->
                                        box.currentRunningStates.isNotEmpty() ||
                                                box.jobs.any { job -> !job.isCancelled && job.isActive }
                                    }
                                }
                                .filter { (_, count) -> count > 0 }
                                .groupBy({ it.first }, { it.second })
                                .mapValues { (_, counts) -> counts.sum() }
                            val workspaceDocs = withContext(workspaceSearchDispatcher) {
                                welcomeDir(home, recentDocuments)
                            }
                            val projects = withContext(workspaceSearchDispatcher) {
                                listWorkspaceProjects(home)
                            }
                            val docs = workspaceDocs.map {
                                it.copy(
                                    runningSessionCount = liveWorkspaceCounts[it.filename] ?: 0,
                                    runningExecutionCount = runningExecutionCounts[it.filename] ?: 0
                                )
                            }
                            val fallback = desktopStartupDocumentName() ?: "welcome"
                            val defaultDocument = docs.firstOrNull()?.filename ?: fallback
                            val allTags = docs.flatMap { it.tags }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
                            val workspaceDocumentNames = docs.mapTo(linkedSetOf()) { it.filename }
                            val runningDocuments = liveSessions
                                .filter { it.documentName !in workspaceDocumentNames }
                                .sortedWith(
                                    compareByDescending<SessionInformation> { it.sessions.size }
                                        .thenBy { it.documentName.lowercase() }
                                        .thenBy { it.filename.lowercase() }
                                )
                                .map { info ->
                                    val params = mutableListOf(
                                        "file=${URLEncoder.encode(info.documentName, "UTF-8")}",
                                        "sessionKey=${URLEncoder.encode(info.filename, "UTF-8")}"
                                    )
                                    if (info.ephemeral) {
                                        params += "scratch=1"
                                    }
                                    RunningDocumentEntry(
                                        documentName = info.documentName,
                                        sessionCount = info.sessions.size,
                                        ephemeral = info.ephemeral,
                                        openUrl = "/index.html?${params.joinToString("&")}"
                                    )
                                }
                            val currentWorkspace = runCatching { File(home).canonicalFile.absolutePath }
                                .getOrElse { File(home).absolutePath }
                            val defaultWorkspace = runCatching { displayWorkspacePath(defaultWorkspacePath()) }
                                .getOrElse { defaultWorkspacePath() }
                            // Non-blocking snapshots: these return the last computed value instantly
                            // and refresh in the background, so the welcome poll never runs the
                            // telemetry SQLite scans or the semantic corpus rescan on a request or
                            // workspace-search dispatcher thread (which would otherwise stall a
                            // document the user clicks right after the list appears).
                            val codeUseSummary = CodeUseTelemetryService.summarySnapshot()
                            val semanticSettings = SemanticRetrievalService.settingsStatusSnapshot()
                            val startingPointEntries = withContext(workspaceSearchDispatcher) {
                                startingPoints()
                            }
                            val templateEntries = withContext(workspaceSearchDispatcher) {
                                templateStartingPoints()
                            }
                            call.respond(
                                WelcomeDocsResponse(
                                    docs,
                                    fallback,
                                    defaultDocument,
                                    allTags,
                                    runningDocuments,
                                    startingPointEntries,
                                    templateEntries,
                                    currentWorkspace,
                                    defaultWorkspace,
                                    currentAiSettingsStatus(),
                                    preferences,
                                    projects,
                                    currentRuntimeInfo(),
                                    PythonInterface.currentPythonSettingsStatus(),
                                    CompletionDocDrafts.summary(),
                                    AiToolUseImprovementMonitor.status(),
                                    codeUseSummary,
                                    semanticSettings
                                )
                            )
                        }

                        // Streaming counterpart to /api/welcome-docs: emits one WelcomeEntry per
                        // line (NDJSON) as each document's metadata is summarized, in the same
                        // sorted order, so the welcome screen can paint documents as they arrive
                        // instead of blocking on the whole workspace scan.
                        get("/api/welcome-docs/stream") {
                            val recentDocuments = parseRecentDocuments(recentFns)
                            val liveWorkspaceCounts = documents.values
                                .asSequence()
                                .filter { it.sessions.isNotEmpty() && !it.ephemeral }
                                .groupingBy { it.documentName }
                                .fold(0) { count, info -> count + info.sessions.size }
                            val runningExecutionCounts = documents.values
                                .asSequence()
                                .filter { !it.ephemeral }
                                .map { info ->
                                    info.documentName to info.boxes.values.count { box ->
                                        box.currentRunningStates.isNotEmpty() ||
                                                box.jobs.any { job -> !job.isCancelled && job.isActive }
                                    }
                                }
                                .filter { (_, count) -> count > 0 }
                                .groupBy({ it.first }, { it.second })
                                .mapValues { (_, counts) -> counts.sum() }

                            val candidates = withContext(workspaceSearchDispatcher) {
                                welcomeDirCandidates(home, recentDocuments)
                            }

                            call.respondTextWriter(ContentType.parse("application/x-ndjson")) {
                                val now = System.currentTimeMillis()
                                val savingContext = SavingContext()
                                for (candidate in candidates) {
                                    val entry = withContext(workspaceSearchDispatcher) {
                                        summarizeWelcomeCandidate(candidate, now, savingContext)
                                    } ?: continue
                                    val merged = entry.copy(
                                        runningSessionCount = liveWorkspaceCounts[entry.filename] ?: 0,
                                        runningExecutionCount = runningExecutionCounts[entry.filename] ?: 0
                                    )
                                    write(Json.encodeToString(merged))
                                    write("\n")
                                    flush()
                                }
                            }
                        }

                        get("/api/ai-tool-use-improvement") {
                            call.respond(AiToolUseImprovementMonitor.status())
                        }

                        get("/api/ai-tool-use-improvement/view") {
                            call.respond(AiToolUseImprovementMonitor.view())
                        }

                        post("/api/ai-tool-use-improvement") {
                            try {
                                val request = runCatching { call.receive<AiToolUseImprovementRunRequest>() }
                                    .getOrElse { AiToolUseImprovementRunRequest() }
                                call.respond(AiToolUseImprovementMonitor.start(request.dryRun, request.proposalCount))
                            } catch (e: Exception) {
                                lprintln("error,server", "AI tool-use improvement launch failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf("error" to "AI tool-use improvement launch failed")
                                )
                            }
                        }

                        post("/api/ai-tool-use-improvement/clear-reviewed") {
                            try {
                                val request = runCatching { call.receive<AiToolUseImprovementClearRequest>() }
                                    .getOrElse { AiToolUseImprovementClearRequest() }
                                call.respond(AiToolUseImprovementMonitor.clearReviewed(request.recentOnly))
                            } catch (e: Exception) {
                                lprintln("error,server", "AI tool-use log clear failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf("error" to "AI tool-use log clear failed")
                                )
                            }
                        }

                        get("/api/agent-worktrees") {
                            call.respond(AgentWorktreeManager.listProposals(File(app).canonicalFile))
                        }

                        post("/api/agent-worktrees/delete") {
                            try {
                                val request = call.receive<AgentWorktreeActionRequest>()
                                val response = AgentWorktreeManager.deleteProposal(File(app).canonicalFile, request.id)
                                call.respond(if (response.success) HttpStatusCode.OK else HttpStatusCode.BadRequest, response)
                                if (response.success) broadcastWelcomeEvent("agent-worktree-deleted")
                            } catch (e: Exception) {
                                lprintln("error,server", "agent worktree delete failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    AgentWorktreeActionResponse(false, message = e.message ?: "delete failed")
                                )
                            }
                        }

                        post("/api/agent-worktrees/merge") {
                            try {
                                val request = call.receive<AgentWorktreeActionRequest>()
                                val response = AgentWorktreeManager.mergeProposal(File(app).canonicalFile, request.id)
                                call.respond(if (response.success) HttpStatusCode.OK else HttpStatusCode.BadRequest, response)
                                if (response.success) broadcastWelcomeEvent("agent-worktree-merged")
                            } catch (e: Exception) {
                                lprintln("error,server", "agent worktree merge failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    AgentWorktreeActionResponse(false, message = e.message ?: "merge failed")
                                )
                            }
                        }

                        post("/api/agent-worktrees/restart") {
                            try {
                                val request = call.receive<AgentWorktreeActionRequest>()
                                val proposal = AgentWorktreeManager.proposal(File(app).canonicalFile, request.id)
                                    ?: throw IllegalArgumentException("Unknown generated worktree '${request.id}'")
                                val projectDir = File(proposal.path).canonicalFile
                                if (!projectDir.isDirectory) {
                                    throw IllegalArgumentException("Generated worktree is missing: ${proposal.path}")
                                }
                                call.respond(
                                    AgentWorktreeActionResponse(
                                        true,
                                        proposal,
                                        "Restarting Field from generated worktree ${proposal.id}."
                                    )
                                )

                                thread(name = "field-agent-worktree-switch", isDaemon = false) {
                                    try {
                                        Thread.sleep(200)
                                    } catch (_: InterruptedException) {
                                    }
                                    val launched = runCatching {
                                        launchFieldDesktopFromProject(projectDir, "agent worktree ${proposal.id}")
                                    }.onFailure {
                                        lprintln("error,server", "agent worktree restart failed: ${it.message}")
                                    }
                                    if (launched.isFailure) return@thread
                                    runCatching {
                                        if (this@Companion::ourServer.isInitialized) {
                                            ourServer.stop(500, 2000)
                                        }
                                    }
                                    exitProcess(0)
                                }
                            } catch (e: Exception) {
                                lprintln("error,server", "agent worktree restart failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    AgentWorktreeActionResponse(false, message = e.message ?: "restart failed")
                                )
                            }
                        }

                        get("/api/welcome-changelog") {
                            val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 30
                            val response = withContext(workspaceSearchDispatcher) {
                                readWelcomeChangelog(limit)
                            }
                            call.respond(response)
                        }

                        get("/api/perf/spans") {
                            val after = call.request.queryParameters["since"]?.toLongOrNull() ?: 0L
                            call.respond(LatencySpans.since(after))
                        }

                        get("/api/code-use/summary") {
                            call.respond(CodeUseTelemetryService.summary())
                        }

                        get("/api/code-use/snippets") {
                            val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 100
                            call.respond(CodeUseTelemetryService.recentSnippets(limit))
                        }

                        get("/api/code-use/launches") {
                            val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 100
                            call.respond(CodeUseTelemetryService.recentLaunches(limit))
                        }

                        get("/api/code-use/failures") {
                            val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 100
                            call.respond(CodeUseTelemetryService.failures(limit))
                        }

                        get("/api/code-use/symbols") {
                            val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 100
                            call.respond(CodeUseTelemetryService.symbols(limit))
                        }

                        get("/api/code-use/unresolved") {
                            val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 100
                            call.respond(CodeUseTelemetryService.unresolved(limit))
                        }

                        post("/api/code-use/analyze") {
                            try {
                                val request = call.receive<CodeUseSemanticAnalyzeRequest>()
                                call.respond(CodeUseTelemetryService.semanticAnalyzeCode(request))
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid code-use semantic analysis request"))
                                )
                            } catch (e: Exception) {
                                lprintln("error,server", "Code-use semantic analysis failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf("error" to "Code-use semantic analysis failed")
                                )
                            }
                        }

                        get("/api/semantic-search/status") {
                            call.respond(SemanticRetrievalService.status())
                        }

                        get("/api/semantic-search/model") {
                            call.respond(SemanticRetrievalService.modelInfo())
                        }

                        get("/api/semantic-search/settings") {
                            call.respond(SemanticRetrievalService.settingsStatus())
                        }

                        post("/api/semantic-search/settings") {
                            try {
                                val request = call.receive<SemanticRetrievalConfigSaveRequest>()
                                call.respond(SemanticRetrievalService.saveConfig(request))
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid semantic search settings"))
                                )
                            } catch (e: Exception) {
                                lprintln("error,server", "Semantic search settings save failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf("error" to "Semantic search settings save failed")
                                )
                            }
                        }

                        post("/api/semantic-search/download") {
                            try {
                                val request = call.receive<SemanticRetrievalDownloadRequest>()
                                call.respond(SemanticRetrievalService.downloadPreset(request))
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid semantic search download request"))
                                )
                            } catch (e: Exception) {
                                lprintln("error,server", "Semantic search model download failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf("error" to (e.message ?: "Semantic search model download failed"))
                                )
                            }
                        }

                        post("/api/semantic-search/cache/delete") {
                            try {
                                val request = call.receive<SemanticRetrievalDeleteCacheRequest>()
                                call.respond(SemanticRetrievalService.deleteCache(request))
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid semantic search cache request"))
                                )
                            } catch (e: Exception) {
                                lprintln("error,server", "Semantic search cache delete failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf("error" to "Semantic search cache delete failed")
                                )
                            }
                        }

                        post("/api/semantic-search/rebuild") {
                            try {
                                call.respond(SemanticRetrievalService.startRebuild())
                            } catch (e: Exception) {
                                lprintln("error,server", "Semantic retrieval rebuild failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf("error" to "Semantic retrieval rebuild failed")
                                )
                            }
                        }

                        post("/api/semantic-search/query") {
                            try {
                                val request = call.receive<SemanticRetrievalQueryRequest>()
                                call.respond(SemanticRetrievalService.query(request))
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid semantic retrieval query"))
                                )
                            } catch (e: Exception) {
                                lprintln("error,server", "Semantic retrieval query failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf("error" to "Semantic retrieval query failed")
                                )
                            }
                        }

                        get("/api/maven-classpath") {
                            call.respond(MavenClasspathManager.status())
                        }

                        get("/api/maven-search") {
                            try {
                                val query = call.request.queryParameters["q"].orEmpty()
                                val rows = call.request.queryParameters["rows"]?.toIntOrNull() ?: 12
                                call.respond(MavenClasspathManager.search(query, rows))
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid Maven search"))
                                )
                            } catch (e: Exception) {
                                lprintln("error,server", "Maven search failed: ${e.message}")
                                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "Maven search failed"))
                            }
                        }

                        post("/api/maven-repositories") {
                            try {
                                val request = call.receive<MavenRepositoryRequest>()
                                call.respond(MavenClasspathManager.addRepository(request.url))
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid Maven repository"))
                                )
                            }
                        }

                        delete("/api/maven-repositories") {
                            try {
                                val url = call.request.queryParameters["url"].orEmpty()
                                call.respond(MavenClasspathManager.removeRepository(url))
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid Maven repository"))
                                )
                            }
                        }

                        post("/api/maven-dependencies") {
                            try {
                                val request = call.receive<MavenDependencyRequest>()
                                call.respond(MavenClasspathManager.addDependency(request.coordinate))
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid Maven coordinate"))
                                )
                            } catch (e: Exception) {
                                lprintln("error,server", "Maven dependency add failed: ${e.message}")
                                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "Maven dependency add failed"))
                            }
                        }

                        delete("/api/maven-dependencies") {
                            try {
                                val coordinate = call.request.queryParameters["coordinate"].orEmpty()
                                call.respond(MavenClasspathManager.removeDependency(coordinate))
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid Maven coordinate"))
                                )
                            }
                        }

                        post("/api/maven-resolve") {
                            try {
                                val request = call.receive<MavenResolveRequest>()
                                call.respond(MavenClasspathManager.resolve(request.coordinates))
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid Maven resolve request"))
                                )
                            } catch (e: Exception) {
                                lprintln("error,server", "Maven resolve failed: ${e.message}")
                                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "Maven resolve failed"))
                            }
                        }

                        post("/api/maven-upgrade") {
                            try {
                                call.respond(MavenClasspathManager.upgradeDependencies())
                            } catch (e: Exception) {
                                lprintln("error,server", "Maven upgrade failed: ${e.message}")
                                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "Maven upgrade failed"))
                            }
                        }

                        get("/api/ai-local-feedback") {
                            call.response.header("Cache-Control", "no-store")
                            call.respondText(withContext(Dispatchers.IO) { localAiFeedback() }, ContentType.Application.Json)
                        }

                        post("/api/ai-local-connection") {
                            if (!isSameSiteRequest(call.request.header("Sec-Fetch-Site"),
                                    call.request.header("Origin"), call.request.header("Host"))) {
                                call.respond(HttpStatusCode.Forbidden, mapOf("error" to "Open local AI settings from Field's welcome page."))
                                return@post
                            }
                            try {
                                val request = call.receive<LocalAiConnectionRequest>()
                                call.respond(withContext(Dispatchers.IO) { checkLocalAiConnection(request) })
                            } catch (e: Exception) {
                                call.respond(HttpStatusCode.BadRequest, mapOf("error" to when (e) {
                                    is IllegalArgumentException -> (e.message ?: "Invalid local endpoint.")
                                    else -> "Could not reach the model server from Field. Check its address, port, firewall and whether it is running."
                                }))
                            }
                        }

                        post("/api/ai-settings") {
                            try {
                                val request = call.receive<AiSettingsUpdateRequest>()
                                val status = saveAiSettings(
                                    AiSettingsSaveRequest(
                                        provider = request.provider,
                                        openAiPlatformKey = request.openAiPlatformKey,
                                        openRouterApiKey = request.openRouterApiKey,
                                        openRouterBaseUrl = request.openRouterBaseUrl,
                                        flagshipModel = request.flagshipModel,
                                        fastModel = request.fastModel,
                                        fallbackModel = request.fallbackModel,
                                        localBaseUrl = request.localBaseUrl,
                                        localApiKey = request.localApiKey
                                    )
                                )
                                call.respond(
                                    AiSettingsUpdateResponse(
                                        hasOpenAiPlatformKey = status.hasOpenAiPlatformKey,
                                        hasOpenRouterApiKey = status.hasOpenRouterApiKey,
                                        provider = status.provider,
                                        source = status.source,
                                        configPath = status.configPath,
                                        openRouterConfigPath = status.openRouterConfigPath,
                                        baseUrl = status.baseUrl,
                                        flagshipModel = status.modelSettings.flagshipModel,
                                        fastModel = status.modelSettings.fastModel,
                                        fallbackModel = status.modelSettings.fallbackModel,
                                        message = if (aiSettingsEnvironmentOverrides().isEmpty()) "AI settings saved; the next AI request will use ${status.provider}."
                                            else "Saved. Environment overrides are active; remove them and restart Field to use these settings.",
                                        localBaseUrl = configuredAiBaseUrl("local"),
                                        hasLocalApiKey = readLocalAiCredential() != null,
                                        environmentOverrides = aiSettingsEnvironmentOverrides()
                                    )
                                )
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid AI settings"))
                                )
                            } catch (e: Exception) {
                                lprintln("error,server", "saving AI settings failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf("error" to "could not save AI settings")
                                )
                            }
                        }

                        get("/api/python-settings") {
                            call.respond(PythonInterface.currentPythonSettingsStatus())
                        }

                        // The welcome page's Vulkan panel. Probing starts a JVM (~0.5 s), so the result
                        // is kept for the life of the server; `?refresh=1` re-probes after an install.
                        // Loopback + same-site: the answer carries home-directory paths, and an
                        // unguarded refresh would let any open website start JVMs here.
                        get("/api/vulkan-status") {
                            if (call.refuseUnlessSameSiteDocsClient(afield.app.server.docsAccessPolicy)) return@get
                            val refresh = call.request.queryParameters["refresh"] == "1"
                            call.respond(withContext(Dispatchers.IO) { afield.graphics.vulkan.util.VulkanProbe.status(refresh) })
                        }

                        // Every optional native library (Ceres, Manifold, Csound, the geometry
                        // modules, ...): present or not, and how to install each, for the welcome
                        // page. Library objects only look for files, so this loads no native code.
                        get("/api/native-libraries-status") {
                            if (call.refuseUnlessSameSiteDocsClient(afield.app.server.docsAccessPolicy)) return@get
                            call.respond(withContext(Dispatchers.IO) { afield.runtime.NativeLibraries.status() })
                        }

                        // The geometry slice of the above, in the shape the welcome page read before
                        // it listed every library.
                        get("/api/native-geometry-status") {
                            if (call.refuseUnlessSameSiteDocsClient(afield.app.server.docsAccessPolicy)) return@get
                            call.respond(withContext(Dispatchers.IO) { afield.geometry.network.NativeGeometry.status() })
                        }

                        // Field's own agent, headless: POST an AgentTaskRequest, get an AgentTaskResult.
                        // `?document=<name>` runs it in that open document; otherwise in a scratch one
                        // that is discarded afterwards. Runs code and may spend model tokens, so it has
                        // its own loopback + Host-allowlist + same-site guard (agentRouteAccess.kt), not
                        // the docs-annotation policy, whose opt-ins must not open this.
                        post("/api/agent-task") {
                            afield.app.server.agentRouteRefusal(
                                call.fieldPeerAddress(), call.request.headers[HttpHeaders.Host],
                                call.request.headers["Sec-Fetch-Site"], call.request.headers[HttpHeaders.Origin]
                            )?.let { refusal -> call.respond(HttpStatusCode.Forbidden, mapOf("error" to refusal)); return@post }
                            val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
                            val response = try {
                                val request = json.decodeFromString<afield.ai.agent.AgentTaskRequest>(call.receiveText())
                                val document = call.request.queryParameters["document"]
                                json.encodeToString(withContext(Dispatchers.IO) { runAgentTaskHeadless(request, document) })
                            } catch (e: Exception) {
                                call.respond(HttpStatusCode.BadRequest, mapOf("error" to (e.message ?: e.javaClass.simpleName)))
                                return@post
                            }
                            call.respondText(response, ContentType.Application.Json)
                        }

                        post("/api/agent-eval") {
                            afield.app.server.agentRouteRefusal(
                                call.fieldPeerAddress(), call.request.headers[HttpHeaders.Host],
                                call.request.headers["Sec-Fetch-Site"], call.request.headers[HttpHeaders.Origin]
                            )?.let { refusal -> call.respond(HttpStatusCode.Forbidden, mapOf("error" to refusal)); return@post }
                            val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
                            val response = try {
                                val request = json.decodeFromString<afield.ai.agent.AgentEvalRequest>(call.receiveText().ifBlank { "{}" })
                                json.encodeToString(withContext(Dispatchers.IO) { runAgentEvalHeadless(request) })
                            } catch (e: Exception) {
                                // A 400 with only the message hid where an eval broke; keep the trace in the log.
                                lprintln("warning,ai4", "agent-eval failed: ${e.stackTraceToString().take(3000)}")
                                call.respond(HttpStatusCode.BadRequest, mapOf("error" to (e.message ?: e.javaClass.simpleName)))
                                return@post
                            }
                            call.respondText(response, ContentType.Application.Json)
                        }

                        post("/api/python-settings") {
                            try {
                                val request = call.receive<PythonSettingsRequest>()
                                call.respond(PythonInterface.savePythonSettings(request))
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid Python settings"))
                                )
                            } catch (e: SerializationException) {
                                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid Python settings payload"))
                            } catch (e: Exception) {
                                lprintln("error,server", "saving Python settings failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf("error" to "could not save Python settings")
                                )
                            }
                        }

                        post("/api/python-install-jep") {
                            try {
                                val request = call.receive<PythonSettingsRequest>()
                                call.respond(PythonInterface.installJep(request))
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid Python settings"))
                                )
                            } catch (e: SerializationException) {
                                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid Python settings payload"))
                            } catch (e: Exception) {
                                lprintln("error,server", "installing jep failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf("error" to (e.message ?: "could not install jep"))
                                )
                            }
                        }

                        post("/api/preferences") {
                            try {
                                val request = call.receive<FieldPreferencesUpdateRequest>()
                                persistFieldPreferences(request.preferences)
                                call.respond(
                                    FieldPreferencesUpdateResponse(
                                        preferences = currentFieldPreferences(),
                                        message = "Preferences saved. Renderer and desktop startup changes may need a restart or fresh window."
                                    )
                                )
                            } catch (e: SerializationException) {
                                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid preferences payload"))
                            } catch (e: Exception) {
                                lprintln("error,server", "saving preferences failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf("error" to "could not save preferences")
                                )
                            }
                        }

                        get("/api/box-instrumentation") {
                            call.respond(BoxInstrumentation.status())
                        }

                        // Set what Field does to compiled Kotlin box code: {"mode": "watchdog"|"instrument"|"off",
                        // "persist": true} saves it as the /welcome preference; "persist": false sets it for this
                        // session only (a blank mode then clears the session value). Answers with the new status.
                        post("/api/box-instrumentation") {
                            // Same-site only: a page on another origin must not be able to turn the
                            // runaway-box watchdog off. curl and the backdoor send no Origin and pass.
                            if (!isSameSiteRequest(call.request.header("Sec-Fetch-Site"),
                                    call.request.header("Origin"), call.request.header("Host"))) {
                                call.respond(HttpStatusCode.Forbidden, mapOf("error" to "Change box code instrumentation from Field's welcome page."))
                                return@post
                            }
                            try {
                                val request = call.receive<BoxInstrumentationRequest>()
                                val mode = BoxInstrumentation.Mode.parse(request.mode)
                                if (mode == null && (request.persist || !request.mode.isNullOrBlank())) {
                                    call.respond(HttpStatusCode.BadRequest, mapOf("error" to "mode must be watchdog, instrument or off"))
                                    return@post
                                }
                                if (request.persist) {
                                    BoxInstrumentation.clearSession()
                                    persistFieldPreferences(currentFieldPreferences().copy(boxInstrumentation = mode!!.key))
                                } else if (mode == null) {
                                    BoxInstrumentation.clearSession()
                                } else {
                                    BoxInstrumentation.mode = mode
                                }
                                call.respond(BoxInstrumentation.status())
                            } catch (e: SerializationException) {
                                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid box-instrumentation payload"))
                            }
                        }

                        post("/api/osc-editor-learn") {
                            val preferencesBeforeLearn = currentFieldPreferences()
                            var pausedBackdoor = false
                            try {
                                val request = call.receive<OscEditorLearnRequest>()
                                val learnPort = request.port.coerceIn(1, 65535)
                                if (preferencesBeforeLearn.oscEditorEnabled && preferencesBeforeLearn.oscEditorPort == learnPort) {
                                    pausedBackdoor = true
                                    OscEditorBackdoor.stop()
                                }

                                val address = OscEditorBackdoor.learnNextAddress(
                                    learnPort,
                                    request.timeoutMs,
                                    request.ignoreAddresses.toSet()
                                )
                                if (address.isNullOrBlank()) {
                                    call.respond(
                                        HttpStatusCode.RequestTimeout,
                                        mapOf("error" to "no OSC message received")
                                    )
                                } else {
                                    call.respond(
                                        OscEditorLearnResponse(
                                            address = address,
                                            message = "Learned $address."
                                        )
                                    )
                                }
                            } catch (e: Exception) {
                                lprintln("error,server", "OSC learn failed: ${e.message}")
                                call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "OSC learn failed"))
                            } finally {
                                if (pausedBackdoor) {
                                    OscEditorBackdoor.configure(currentFieldPreferences())
                                }
                            }
                        }

                        post("/api/workspace-switch") {
                            try {
                                val request = call.receive<WorkspaceSwitchRequest>()
                                val target = canonicalWorkspaceFile(request.path)
                                val current = runCatching { File(home).canonicalFile }
                                    .getOrElse { File(home).absoluteFile }

                                if (target == current) {
                                    persistWorkspacePath(target.absolutePath)
                                    call.respond(
                                        WorkspaceSwitchResponse(
                                            workspace = target.absolutePath,
                                            current = true,
                                            restarting = false,
                                            message = "Already using this workspace."
                                        )
                                    )
                                    return@post
                                }

                                call.respond(
                                    WorkspaceSwitchResponse(
                                        workspace = target.absolutePath,
                                        current = false,
                                        restarting = true,
                                        message = "Restarting Field with the selected workspace."
                                    )
                                )

                                persistWorkspacePath(target.absolutePath)
                                thread(name = "field-workspace-switch", isDaemon = false) {
                                    try {
                                        Thread.sleep(200)
                                    } catch (_: InterruptedException) {
                                    }

                                    lprintln(
                                        "info,server",
                                        "switching workspace from ${current.absolutePath} to ${target.absolutePath}"
                                    )
                                    runCatching {
                                        if (this@Companion::ourServer.isInitialized) {
                                            ourServer.stop(500, 2000)
                                        }
                                    }.onFailure {
                                        lprintln(
                                            "warning,server",
                                            "error while stopping server for workspace switch: ${it.message}"
                                        )
                                    }

                                    runCatching {
                                        relaunchWithWorkspace(target.absolutePath)
                                    }.onFailure {
                                        lprintln(
                                            "error,server",
                                            "failed to relaunch with workspace ${target.absolutePath}: ${it.message}"
                                        )
                                    }

                                    exitProcess(0)
                                }
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid workspace path"))
                                )
                            } catch (e: Exception) {
                                lprintln("error,server", "workspace switch failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf("error" to "workspace switch failed")
                                )
                            }
                        }

                        put("/api/document-tags") {
                            try {
                                val request = call.receive<DocumentTagsUpdateRequest>()
                                val response = withContext(workspaceSearchDispatcher) {
                                    updateDocumentTags(home, request.filename, request.tags)
                                }
                                call.respond(response)
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid tag update"))
                                )
                            }
                        }

                        post("/api/duplicate-document") {
                            try {
                                val request = call.receive<DuplicateDocumentRequest>()
                                val response = withContext(workspaceSearchDispatcher) {
                                    duplicateWorkspaceDocument(home, request.sourceFilename, request.newFilename)
                                }
                                recordRecentDocument(response.filename)
                                broadcastWelcomeEvent("document-duplicated")
                                call.respond(response)
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid duplicate request"))
                                )
                            }
                        }

                        // Copy a bundled starting point (materialized agent transcript) into the
                        // user's workspace under a fresh name and return it, so the welcome screen
                        // can "open" a read-only example scene without mutating the bundle.
                        post("/api/starting-points/open") {
                            try {
                                val name = call.request.queryParameters["name"].orEmpty()
                                    .ifBlank { call.receive<StartingPointOpenRequest>().name }
                                val response = withContext(workspaceSearchDispatcher) {
                                    openStartingPointIntoWorkspace(home, name)
                                }
                                recordRecentDocument(response.filename)
                                broadcastWelcomeEvent("starting-point-opened")
                                call.respond(response)
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid starting-point request"))
                                )
                            }
                        }

                        post("/api/reveal-document") {
                            try {
                                val request = call.receive<RevealDocumentRequest>()
                                val documentDir = withContext(workspaceSearchDispatcher) {
                                    resolveWorkspaceDocumentDir(home, request.filename)
                                }
                                revealInSystemFileManager(documentDir)
                                call.respond(
                                    RevealDocumentResponse(
                                        filename = documentDir.name,
                                        path = documentDir.absolutePath,
                                        message = "Revealed ${documentDir.name}."
                                    )
                                )
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid reveal request"))
                                )
                            } catch (e: Exception) {
                                lprintln("error,server", "document reveal failed: ${e.message}")
                                call.respond(
                                    HttpStatusCode.InternalServerError,
                                    mapOf("error" to "could not reveal this document")
                                )
                            }
                        }

                        // A link or a file path a tool page shows (a routine's log, a terminal):
                        // opened by the OS's default handler, never in a Field tab. Loopback and
                        // same-site, since it starts programs on this machine.
                        post("/api/open-external") {
                            if (call.refuseUnlessSameSiteDocsClient(docsPassPolicy(docsAccessPolicy))) return@post
                            val request = call.receive<OpenExternalRequest>()
                            when (val target = externalOpenTarget(request.target)) {
                                null -> call.respond(HttpStatusCode.BadRequest, "not a web address or an absolute path: ${request.target.take(200)}")
                                is ExternalOpenTarget.Web -> {
                                    withContext(Dispatchers.IO) { openSystemBrowser(target.url) }
                                    call.respond(OpenExternalResponse(target.url))
                                }
                                is ExternalOpenTarget.Path -> {
                                    if (!target.file.exists()) return@post call.respond(HttpStatusCode.NotFound, "no such file: ${target.file.path}")
                                    withContext(Dispatchers.IO) { openWithSystemDefault(target.file) }
                                    call.respond(OpenExternalResponse(target.file.path))
                                }
                            }
                        }

                        post("/api/projects") {
                            try {
                                val request = call.receive<ProjectCreateRequest>()
                                val response = withContext(workspaceSearchDispatcher) {
                                    createWorkspaceProject(home, request.name, request.documents)
                                }
                                broadcastWelcomeEvent("project-created")
                                call.respond(response)
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid project request"))
                                )
                            }
                        }

                        post("/api/projects/add-document") {
                            try {
                                val request = call.receive<ProjectAddDocumentRequest>()
                                val response = withContext(workspaceSearchDispatcher) {
                                    addDocumentToWorkspaceProject(home, request.projectName, request.filename)
                                }
                                broadcastWelcomeEvent("project-updated")
                                call.respond(response)
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid project update"))
                                )
                            }
                        }

                        post("/api/projects/delete") {
                            try {
                                val request = call.receive<ProjectDeleteRequest>()
                                val response = withContext(workspaceSearchDispatcher) {
                                    deleteWorkspaceProject(home, request.name)
                                }
                                broadcastWelcomeEvent("project-deleted")
                                call.respond(response)
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid project delete"))
                                )
                            }
                        }

                        get("/api/export-tagged-documents") {
                            try {
                                val tag = call.request.queryParameters["tag"].orEmpty()
                                val archive = withContext(workspaceSearchDispatcher) {
                                    exportTaggedDocumentsZip(home, tag)
                                }
                                call.response.headers.append(
                                    HttpHeaders.ContentDisposition,
                                    "attachment; filename=\"${archive.filename}\""
                                )
                                call.response.headers.append("X-Field-Document-Count", archive.documentCount.toString())
                                call.respondBytes(archive.bytes, ContentType.parse("application/zip"))
                            } catch (e: IllegalArgumentException) {
                                call.respond(
                                    HttpStatusCode.BadRequest,
                                    mapOf("error" to (e.message ?: "invalid export request"))
                                )
                            }
                        }

                        // Text search over the documentation Markdown (titles, headings, code
                        // examples, prose) for Open Anything; see afield.tools.docs.DocsSearch.
                        get("/api/docs-search") {
                            val query = call.request.queryParameters["q"].orEmpty()
                            val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: 40
                            val response = withContext(workspaceSearchDispatcher) {
                                afield.tools.docs.DocsSearch.search(query, limit = limit)
                            }
                            call.respond(response)
                        }

                        get("/api/workspace-search") {
                            val query = call.request.queryParameters["q"].orEmpty()
                            val maxDocuments = call.request.queryParameters["maxDocuments"]?.toIntOrNull() ?: 50
                            val maxMatchesPerDocument =
                                call.request.queryParameters["maxMatchesPerDocument"]?.toIntOrNull() ?: 5
                            val maxScanMillis =
                                call.request.queryParameters["maxScanMillis"]?.toLongOrNull() ?: 3_000L

                            val searchGeneration = workspaceSearchGeneration.incrementAndGet()
                            val response = try {
                                withContext(workspaceSearchDispatcher) {
                                    val requestJob = coroutineContext.job
                                    val cancellationCheck: () -> Unit = {
                                        if (!requestJob.isActive) throw CancellationException("workspace search cancelled")
                                        if (workspaceSearchGeneration.get() != searchGeneration) {
                                            throw CancellationException("workspace search superseded")
                                        }
                                    }
                                    val workspaceHits = searchWorkspace(
                                        base = home,
                                        rawQuery = query,
                                        maxDocuments = maxDocuments,
                                        maxMatchesPerDocument = maxMatchesPerDocument,
                                        maxScanMillis = maxScanMillis,
                                        cancellationCheck = cancellationCheck
                                    )
                                    // Also surface the bundled starting points (materialized agent
                                    // transcripts) so a search finds ready-to-open example scenes,
                                    // even though they live outside the user's workspace. Tagged
                                    // kind="starting-point" so the client can open them via copy.
                                    val startingHits = searchStartingPoints(
                                        rawQuery = query,
                                        maxDocuments = maxDocuments,
                                        maxMatchesPerDocument = maxMatchesPerDocument,
                                        maxScanMillis = maxScanMillis,
                                        cancellationCheck = cancellationCheck
                                    )
                                    // Same treatment for the bundled document templates, tagged
                                    // kind="template" so the client opens them via the shared copy
                                    // route and groups them under "Templates".
                                    val templateHits = searchTemplateStartingPoints(
                                        rawQuery = query,
                                        maxDocuments = maxDocuments,
                                        maxMatchesPerDocument = maxMatchesPerDocument,
                                        maxScanMillis = maxScanMillis,
                                        cancellationCheck = cancellationCheck
                                    )
                                    val bundledDocuments = startingHits.documents + templateHits.documents
                                    if (bundledDocuments.isEmpty()) workspaceHits
                                    else workspaceHits.copy(
                                        documents = workspaceHits.documents + bundledDocuments,
                                        totalDocuments = workspaceHits.totalDocuments +
                                            startingHits.totalDocuments + templateHits.totalDocuments,
                                        totalMatches = workspaceHits.totalMatches +
                                            startingHits.totalMatches + templateHits.totalMatches,
                                        truncated = workspaceHits.truncated ||
                                            startingHits.truncated || templateHits.truncated
                                    )
                                }
                            } catch (e: CancellationException) {
                                if (workspaceSearchGeneration.get() == searchGeneration) throw e
                                WorkspaceSearchResponse(
                                    query = query.trim(),
                                    documents = emptyList(),
                                    totalDocuments = 0,
                                    totalMatches = 0,
                                    truncated = true
                                )
                            }
                            call.respond(response)
                        }

                        // Raw source view (Stage B): serves a window of a project source file
                        // (under ./src) or a classpath -sources.jar entry, for the doc panel's
                        // "view source" and semantic-search "open source". Guarding lives in
                        // KotlinCompletionSupport.readSourceExcerpt.
                        get("/api/source") {
                            val path = call.request.queryParameters["path"].orEmpty()
                            val line = call.request.queryParameters["line"]?.toIntOrNull() ?: -1
                            val context = call.request.queryParameters["context"]?.toIntOrNull() ?: 60
                            if (path.isBlank()) {
                                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "path required"))
                                return@get
                            }
                            val result = runCatching {
                                KotlinCompletionSupport.readSourceExcerpt(path, line, context)
                            }.getOrElse { SourceFileResponse() }
                            call.respond(result)
                        }

                        route("/welcome") {
                            handle {
                                val originalContent =
                                    File("./src/commonMain/resources/welcome.html").readText(Charsets.UTF_8)
                                val modifiedContent = filter(originalContent)
                                call.respondText(modifiedContent, ContentType.Text.Html)
                            }
                        }

                        route("/code-use") {
                            handle {
                                val originalContent =
                                    File("./src/commonMain/resources/code-use.html").readText(Charsets.UTF_8)
                                val modifiedContent = filter(originalContent)
                                call.respondText(modifiedContent, ContentType.Text.Html)
                            }
                        }

                        // Experimental visionOS front end — PLACEHOLDER / reserved fork point
                        // (see dev_docs/vision_frontend.md). The Kotlin/JS fork is deferred: KMP won't
                        // give a clean second bundle sharing only commonMain, and the native shell points
                        // at /welcome + /index.html first anyway. This route serves a static placeholder so
                        // the prefix is claimed and documented; it grows a real bundle at first divergence.
                        // Served raw: we deliberately skip filter()/injectInitialFramePreview().
                        route("/vision") {
                            handle {
                                val indexFile = File("./src/jsVision/resources/index.html")
                                if (indexFile.exists()) {
                                    call.respondText(indexFile.readText(Charsets.UTF_8), ContentType.Text.Html)
                                } else {
                                    call.respond(HttpStatusCode.NotFound, "vision index.html not found")
                                }
                            }

                            // Thin lifecycle control for the streaming docks: toggle an open
                            // document's graphics/streaming boxes on/off over HTTP, so a stream can
                            // be started/stopped without hand-running boxes in the editor. Content
                            // stays in the boxes (e.g. a FieldRTTStreamer box); this only flips them.
                            //   POST /vision/stream?action=start&doc=<name>[&boxes=uid1,uid2]
                            //   POST /vision/stream?action=stop&doc=<name>
                            // The document must already be open (attached). `boxes` is an ordered
                            // list (renderer-owning box first); default is every non-root box.
                            post("/stream") {
                                val q = call.request.queryParameters
                                val action = (q["action"] ?: "start").lowercase()
                                val docName = q["doc"]
                                val info = documents.values.firstOrNull {
                                    docName == null || it.documentName == docName || it.filename == docName
                                }
                                if (info == null) {
                                    call.respond(HttpStatusCode.NotFound,
                                        "no open document" + (docName?.let { " named '$it'" } ?: "") +
                                            "; open it first")
                                    return@post
                                }
                                val boxSpec = q["boxes"]
                                val targets = if (!boxSpec.isNullOrBlank())
                                    boxSpec.split(",").mapNotNull { uid -> info.boxes[uid.trim()] }
                                else info.boxes.values.filter {
                                    it.id != "root" && !it.getPropertyRaw("_tombstone").isTrue()
                                }.sortedByDescending { it.name.equals("window", ignoreCase = true) }
                                if (targets.isEmpty()) {
                                    call.respond(HttpStatusCode.BadRequest,
                                        "no matching boxes in '${info.documentName}'")
                                    return@post
                                }
                                when (action) {
                                    "start" -> GlobalScope.launch {
                                        // Begin in order (renderer-owning box first), with a beat
                                        // between so a window box's Renderer is up before a
                                        // dependent box inherits it.
                                        targets.forEach { box ->
                                            runCatching { box.begin() }.onFailure {
                                                lprintln("warning,vision-stream",
                                                    "begin ${box.name}: ${it.message}")
                                            }
                                            delay(400)
                                        }
                                    }
                                    "stop" -> targets.reversed().forEach { box ->
                                        // Close the encoder + drop the streamer from the render list
                                        // before stopping the box, so the co-process doesn't orphan.
                                        (box.getPropertyRaw("streamer") as? FieldRTTStreamer)
                                            ?.let { runCatching { it.stop() } }
                                        runCatching { stop(box) }.onFailure {
                                            lprintln("warning,vision-stream",
                                                "stop ${box.name}: ${it.message}")
                                        }
                                    }
                                    else -> {
                                        call.respond(HttpStatusCode.BadRequest,
                                            "action must be 'start' or 'stop'")
                                        return@post
                                    }
                                }
                                call.respondText(
                                    """{"ok":true,"action":"$action","document":"${info.documentName}",""" +
                                        """"boxes":[${targets.joinToString(",") { "\"${it.name}\"" }}]}""",
                                    ContentType.Application.Json
                                )
                            }
                        }

                        // Cross-origin bridge used only after the offline viewer's explicit
                        // "Open in Field" click. It sanitizes the suggested directory name,
                        // chooses a non-colliding child of the current workspace, and writes
                        // the submitted EDN verbatim as metadata.edn. It neither parses nor
                        // executes the document here; opening/running the imported document is
                        // a separate Field action. CORS is intentionally enabled for static
                        // documentation sites, so this is a write-capable localhost endpoint,
                        // not part of the viewer's read-only security boundary.
                        post("/api/import-offline-doc") {
                            try {
                                val payload = call.receive<OfflineImportRequest>()
                                val rawName = payload.recommendedName ?: "imported-document"
                                val zip = payload.zipBase64?.let { java.util.Base64.getDecoder().decode(it) }
                                val ednText = payload.ednText
                                if (zip == null && ednText == null) throw IllegalArgumentException("missing ednText")

                                fun sanitize(base: String): String {
                                    val cleaned = base.lowercase().replace(Regex("[^a-z0-9_-]+"), "-").trim('-')
                                    return cleaned.ifBlank { "imported-document" }
                                }

                                val baseName = sanitize(rawName.removeSuffix(".edn"))
                                var candidate = baseName
                                var counter = 2
                                while (File(home, candidate).exists()) {
                                    candidate = "${baseName}_${counter}"
                                    counter++
                                }

                                val targetDir = File(home, candidate)
                                targetDir.mkdirs()

                                if (zip != null) {
                                    // The whole document, sidecars and folders included.
                                    runCatching { unpackDocumentZip(zip, targetDir) }.onFailure {
                                        targetDir.deleteRecursively()
                                        throw IllegalArgumentException(it.message ?: "bad document zip")
                                    }
                                } else {
                                    // Persist the incoming EDN as-is; Field will expand sidecar files on next save.
                                    File(targetDir, SavingContext.METADATA_EDN).writeText(ednText!!)
                                }

                                val encodedName = URLEncoder.encode(candidate, "UTF-8")
                                // Answer on the connector the import arrived on. An offline viewer
                                // served over plain HTTP can only reach the loopback HTTP connector
                                // (Field's certificate is self-signed, so a cross-origin fetch to the
                                // HTTPS port fails), and handing it back HTTPS links would drop the
                                // user straight into the certificate interstitial.
                                val base = "${call.request.local.scheme}://localhost:${call.request.local.serverPort}"
                                val openUrl = "$base/index.html?file=${encodedName}"
                                val projectUrl = "$base/${encodedName}/${SavingContext.METADATA_EDN}"

                                call.respond(OfflineImportResponse(candidate, openUrl, projectUrl))
                            } catch (ex: Exception) {
                                lprintln("error,server", "offline import failed: ${ex.message}")
                                call.respond(HttpStatusCode.BadRequest, ex.message ?: "import failed")
                            }
                        }

                        post("/api/shutdown-instance") {
                            call.respond(HttpStatusCode.OK, "Shutting down this Field instance")

                            thread(name = "field-instance-shutdown", isDaemon = true) {
                                try {
                                    Thread.sleep(150)
                                } catch (_: InterruptedException) {
                                }

                                runCatching {
                                    if (this@Companion::ourServer.isInitialized) {
                                        ourServer.stop(500, 2000)
                                    }
                                }

                                exitProcess(0)
                            }
                        }

                        // /terminal.html's pty sessions (terminal.kt); here, beside the other WebSockets, because
                        // the docs-route test apps install no WebSockets plugin.
                        installTerminalRoutes(docsAccessPolicy)

                        // WebRTC sources and sinks: the pages' signalling relay and aaaframe bridge.
                        installWebRTCSignalingRoutes()

                        webSocket("/welcome-events") {
                            welcomeEventSessions.add(this)
                            runCatching { send("""{"type":"welcome-refresh","reason":"connected"}""") }
                            try {
                                for (frame in incoming) {
                                    if (frame is Frame.Close) break
                                }
                            } finally {
                                welcomeEventSessions.remove(this)
                            }
                        }

                        webSocket("/ws") {
                            if (refuseCrossSiteFieldWebSocket("/ws")) return@webSocket
                            val ts = this
                            thisSession.set(ts)
                            // The headless capture browser is automation, not a person watching.
                            if ("HeadlessChrome" in call.request.headers[HttpHeaders.UserAgent].orEmpty()) automationSockets.add(ts)
                            // Runs in arrival order what has to be; see MessageOrder. Everything else starts at once.
                            val lanes = EditLanes(
                                warn = { lprintln("warning,server", "/ws: $it") },
                                stall = { _send(ts, Message("notify").payload(stallNotice(it))) },
                            )
                            try {
                                for (frame in incoming) {
                                    if (frame is Frame.Text) {
                                        val text = frame.readText()
                                        NetStats.received(frame.data.size) // front end -> backend, raw wire bytes
                                        sessions.entries.removeIf { (session, info) ->
                                            if (session.outgoing.isClosedForSend) {
                                                detachDocumentSession(session, info)
                                                true
                                            } else false
                                        }

                                        var message: Message? = null
                                        try {
                                            message = Json.decodeFromString<Message>(text)
                                        } catch (t: SerializationException) {
                                        }

                                        if (message == null) {
                                            val dispatch: suspend CoroutineScope.(LaneTurn) -> Unit = {
                                                thisSession.set(ts)
                                                thisSessionInfo.set(sessions.get(ts))
                                                try {
                                                    rawHandlers.values.forEach {
                                                        it.forEach {
                                                            it(text)
                                                        }
                                                    }
                                                } catch (t: Throwable) {
                                                    t.printStackTrace()
                                                }
                                            }
                                            val place = rawPlace(text)
                                            dispatchInOrder(lanes, place, LaneMessage("a frame of ${place?.lanes?.first()}"), dispatch)
                                        } else {
                                            val dispatch: suspend CoroutineScope.(LaneTurn) -> Unit = { turn ->
                                                thisSession.set(ts)
                                                thisSessionInfo.set(sessions.get(ts))
                                                try {
                                                    val reply = { message2: Message ->
                                                        val message3 =
                                                            message.replyTo?.let { message2.toName(it) } ?: message2
                                                        val m = Json.encodeToString(message3)
                                                        // Keeps _print() responsive while user code hogs the main execution thread,
                                                        // but still applies output back pressure when the browser falls behind.
                                                        sendWithOutputBackPressure(ts, message3, m)
                                                    }
                                                    val (left, withdrawn) = partFor(turn, message)
                                                    withdrawn.forEach { launchWithdrawn(it, reply) }
                                                    // Whoever asked has the answer from the first time.
                                                    if (left != null) handle(left, if (turn.only == null) reply else { _ -> })
                                                } catch (t: Throwable) {
                                                    t.printStackTrace()
                                                }
                                            }
                                            val what = LaneMessage(described(message)) { describedPlainly(message, sessions[ts]?.boxes.orEmpty()) }
                                            dispatchInOrder(lanes, messagePlace(message), what, dispatch)
                                        }
                                    }
                                }
                            } finally {
                                // Before the document is detached: the last edits sent ahead of a reload still count.
                                lanes.finish()
                                LiveOutputIframeBridge.gone(ts)
                                detachDocumentSession(ts)
                                backdoorSocketClosed(ts)
                                leaveSelectionContexts(ts)
                                afield.graphics.three.detachThreeSession(ts)
                                afield.ui.visualization.treemap.detachTreemapSession(ts)
                                afield.graphics.visionos.detachVisionMetalGlobalListener(ts)
                                afield.graphics.visionos.VisionPoseStream.detach(ts)
                                // Clean up back pressure state for this session.
                                sessionOutputPressure.remove(ts)
                                sessionOrderedSenders.remove(ts)?.close()
                                sessionControlUpdatePumps.remove(ts)
                                sessionSkippedOutputNotifiers.remove(ts)
                            }
                        }
                        route("/dir") {
                            handle {
                                val originalContent =
                                    File("./src/commonMain/resources/dir.html").readText(Charsets.UTF_8)
                                val modifiedContent = filter(originalContent)
                                call.respondText(modifiedContent, ContentType.Text.Html)
                            }
                        }
                        route("/browse") {
                            handle {
                                val originalContent =
                                    File("./src/commonMain/resources/browser.html").readText(Charsets.UTF_8)
                                val modifiedContent = filter(originalContent)
                                call.respondText(modifiedContent, ContentType.Text.Html)
                            }
                        }
                        route("/tree") {
                            handle {
                                val originalContent =
                                    File("./src/commonMain/resources/tree.html").readText(Charsets.UTF_8)
                                val modifiedContent = filter(originalContent)
                                call.respondText(modifiedContent, ContentType.Text.Html)
                            }
                        }
                        route("/h2-explorer") {
                            handle {
                                val originalContent =
                                    File("./src/commonMain/resources/h2_explorer.html").readText(Charsets.UTF_8)
                                val modifiedContent = filter(originalContent)
                                call.respondText(modifiedContent, ContentType.Text.Html)
                            }
                        }
                        route("/lazy-value-fragment") {
                            handle {
                                val root = call.request.queryParameters["root"]
                                val kind = call.request.queryParameters["kind"]
                                val offset = call.request.queryParameters["offset"]?.toIntOrNull()
                                val depth = call.request.queryParameters["depth"]?.toIntOrNull() ?: 0

                                if (root.isNullOrBlank() || kind.isNullOrBlank() || offset == null) {
                                    call.respond(
                                        HttpStatusCode.BadRequest,
                                        "missing or invalid lazy value fragment parameters"
                                    )
                                    return@handle
                                }

                                val html = ValueVisualizer.renderLazyFragment(root, kind, offset, depth)
                                if (html == null) {
                                    call.respond(HttpStatusCode.NotFound, "unknown or expired lazy value token")
                                    return@handle
                                }

                                call.respondText(html, ContentType.Text.Html)
                            }
                        }
                        route("/inspect") {
                            handle {
                                val originalContent =
                                    File("./src/commonMain/resources/inspector.html").readText(Charsets.UTF_8)
                                val modifiedContent = filter(originalContent)
                                call.respondText(modifiedContent, ContentType.Text.Html)
                            }
                        }
                        route("/logs") {
                            handle {
                                val originalContent =
                                    File("./src/commonMain/resources/logs.html").readText(Charsets.UTF_8)
                                val modifiedContent = filter(originalContent)
                                call.respondText(modifiedContent, ContentType.Text.Html)
                            }
                        }
                        route("/keyframe") {
                            handle {
                                val originalContent =
                                    File("./src/commonMain/resources/keyframe_editor.html").readText(Charsets.UTF_8)
                                val modifiedContent = filter(originalContent)
                                call.respondText(modifiedContent, ContentType.Text.Html)
                            }
                        }
                        route("/three-review-image") {
                            get {
                                if (call.refuseUnlessSameSiteDocsClient(DocsAccessPolicy())) return@get
                                val uid = call.request.queryParameters["uid"] ?: ""
                                val hash = call.request.queryParameters["sha256"] ?: ""
                                val bytes = afield.graphics.three.threeGeometryReviewImage(uid, hash)
                                if (bytes == null) call.respond(HttpStatusCode.NotFound)
                                else call.respondBytes(bytes, ContentType.Image.PNG)
                            }
                        }
                        route("/three-buffers") {
                            get {
                                // The arrays a `three/geometry` description refers to, written from the
                                // payload as they stream. A superseded generation is gone: the viewer
                                // has been sent the description that replaced it. The trust is the
                                // websocket's that sent the description — remote native clients allowed,
                                // cross-site browser reads refused by installFieldApiSameSiteGuard.
                                val uid = call.request.queryParameters["uid"] ?: ""
                                val generation = call.request.queryParameters["generation"] ?: ""
                                // `only=3,7` asks for just those buffers: a viewer reusing the arrays it holds.
                                val only = call.request.queryParameters["only"]?.split(',')?.mapNotNull { it.trim().toIntOrNull() }
                                val all = afield.graphics.three.threeGeometryBuffers(uid, generation)
                                val buffers = if (only == null) all else all?.subset(only)
                                if (buffers == null) call.respond(HttpStatusCode.NotFound, "No current geometry for that view and generation")
                                else {
                                    call.response.header(HttpHeaders.CacheControl, "private, max-age=3600, immutable")
                                    call.respondOutputStream(ContentType.parse(afield.graphics.three.THREE_BUFFERS_CONTENT_TYPE),
                                        HttpStatusCode.OK, buffers.bytes) { buffers.writeTo(this) }
                                }
                            }
                        }
                        route("/treemap-buffers") {
                            get {
                                // A treemap frame's arrays (TreemapView.kt), encoded as `/three-buffers` encodes
                                // geometry, with the same `only=` subsets for a viewer reusing arrays it holds.
                                val uid = call.request.queryParameters["uid"] ?: ""
                                val generation = call.request.queryParameters["generation"] ?: ""
                                val only = call.request.queryParameters["only"]?.split(',')?.mapNotNull { it.trim().toIntOrNull() }
                                val all = afield.ui.visualization.treemap.treemapBuffers(uid, generation)
                                val buffers = if (only == null) all else all?.subset(only)
                                if (buffers == null) call.respond(HttpStatusCode.NotFound, "No current frame for that treemap and generation")
                                else {
                                    call.response.header(HttpHeaders.CacheControl, "private, max-age=3600, immutable")
                                    call.respondOutputStream(ContentType.parse(afield.graphics.three.THREE_BUFFERS_CONTENT_TYPE),
                                        HttpStatusCode.OK, buffers.bytes) { buffers.writeTo(this) }
                                }
                            }
                        }
                        route("/three-gltfpack") {
                            post {
                                // The three viewer's Export GLB, compressed by Field's optional gltfpack
                                // (afield.geometry.mesh.Gltfpack). 404 when none is installed: the viewer
                                // then keeps its uncompressed GLB.
                                if (call.refuseUnlessSameSiteDocsClient(DocsAccessPolicy())) return@post
                                if (!afield.geometry.mesh.Gltfpack.available) { call.respond(HttpStatusCode.NotFound, "gltfpack is not installed"); return@post }
                                val glb = call.receive<ByteArray>()
                                if (glb.size > 512 * 1024 * 1024) { call.respond(HttpStatusCode.PayloadTooLarge); return@post }
                                val packed = withContext(Dispatchers.IO) { runCatching { afield.geometry.mesh.Gltfpack.compress(glb) } }
                                packed.fold(
                                    { call.respondBytes(it, ContentType.parse("model/gltf-binary")) },
                                    { call.respond(HttpStatusCode.UnprocessableEntity, it.message ?: "gltfpack failed") },
                                )
                            }
                        }
                        route("/three-review") {
                            get {
                                if (call.refuseUnlessSameSiteDocsClient(DocsAccessPolicy())) return@get
                                val uid = call.request.queryParameters["uid"] ?: ""
                                val review = afield.graphics.three.threeGeometryReviews(uid, call.request.queryParameters["includeResolved"] == "true")
                                if (review == null) call.respond(HttpStatusCode.NotFound, "Unknown geometry view")
                                else call.respondText(review.toString(), ContentType.Application.Json)
                            }
                        }
                        route("/three-review-note") {
                            post {
                                if (call.refuseUnlessSameSiteDocsClient(DocsAccessPolicy())) return@post
                                if (call.request.contentType().withoutParameters() != ContentType.Application.Json) {
                                    call.respond(HttpStatusCode.UnsupportedMediaType); return@post
                                }
                                val uid = call.request.queryParameters["uid"] ?: ""
                                val text = call.receiveText()
                                if (text.length > 32_000) { call.respond(HttpStatusCode.PayloadTooLarge); return@post }
                                val result = runCatching {
                                    val request = Json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject
                                        ?: throw IllegalArgumentException("Review update must be an object")
                                    withContext(Runloop.runLoop.main) { afield.graphics.three.updateThreeGeometryReview(uid, request) }
                                }
                                when {
                                    result.isFailure -> call.respondText(result.exceptionOrNull()?.message ?: "Invalid review update",
                                        status = if (result.exceptionOrNull() is IllegalStateException) HttpStatusCode.Conflict else HttpStatusCode.BadRequest)
                                    result.getOrNull() == null -> call.respond(HttpStatusCode.NotFound, "Unknown geometry view")
                                    else -> call.respondText(result.getOrThrow().toString(), ContentType.Application.Json)
                                }
                            }
                        }
                        route("/three-review-ask") {
                            post {
                                // The viewer's Ask AI: the same reference record as Copy reference, checked
                                // against the view and handed to the AI4 composer as a quotable chip.
                                if (call.refuseUnlessSameSiteDocsClient(DocsAccessPolicy())) return@post
                                if (call.request.contentType().withoutParameters() != ContentType.Application.Json) {
                                    call.respond(HttpStatusCode.UnsupportedMediaType); return@post
                                }
                                val uid = call.request.queryParameters["uid"] ?: ""
                                val text = call.receiveText()
                                if (text.length > 128_000) { call.respond(HttpStatusCode.PayloadTooLarge); return@post }
                                val result = runCatching {
                                    val record = Json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject
                                        ?: throw IllegalArgumentException("A reference must be an object")
                                    withContext(Runloop.runLoop.main) { afield.graphics.three.askAboutThreeGeometry(uid, record) }
                                }
                                when {
                                    result.isFailure -> call.respondText(result.exceptionOrNull()?.message ?: "Invalid reference", status = HttpStatusCode.BadRequest)
                                    result.getOrNull() == null -> call.respond(HttpStatusCode.NotFound, "Unknown geometry view")
                                    else -> call.respondText(Json.encodeToString(afield.app.protocol.GeometryReferenceAsk.serializer(), result.getOrThrow()!!), ContentType.Application.Json)
                                }
                            }
                        }
                        route("/threejs") {
                            handle {
                                val originalContent =
                                    File("./src/commonMain/resources/threejs_viewer.html").readText(Charsets.UTF_8)
                                val modifiedContent = filter(originalContent)
                                call.respondText(modifiedContent, ContentType.Text.Html)
                            }
                        }
                        route("/treemap") {
                            get {
                                val originalContent =
                                    File("./src/commonMain/resources/treemap_viewer.html").readText(Charsets.UTF_8)
                                call.respondText(filter(originalContent), ContentType.Text.Html)
                            }
                        }
                        route("/history") {
                            handle {
                                val originalContent =
                                    File("./src/commonMain/resources/history.html").readText(Charsets.UTF_8)
                                val modifiedContent = filter(originalContent)
                                call.respondText(modifiedContent, ContentType.Text.Html)
                            }
                        }

                        route("/history-screenshot") {
                            get {
                                val document = call.request.queryParameters["file"]?.takeIf { it.isNotBlank() }
                                val relativePath = call.request.queryParameters["path"]?.takeIf { it.isNotBlank() }
                                if (document == null || relativePath == null) {
                                    call.respond(HttpStatusCode.BadRequest, "missing file or path")
                                    return@get
                                }

                                val workspaceRoot = File(home).canonicalFile
                                val liveDocument = documents[document]
                                    ?: documents.values.firstOrNull {
                                        it.documentName == document ||
                                                it.filename == document ||
                                                File(it.filename).name == document
                                    }
                                val documentDir = if (liveDocument != null) {
                                    File(liveDocument.filename).canonicalFile
                                } else {
                                    val requested = File(document)
                                    if (requested.isAbsolute) requested.canonicalFile else File(
                                        workspaceRoot,
                                        document
                                    ).canonicalFile
                                }
                                val screenshotRoot = File(documentDir, "history_screenshots").canonicalFile
                                val file = File(documentDir, relativePath).canonicalFile
                                val insideWorkspace = documentDir == workspaceRoot ||
                                        documentDir.path.startsWith(workspaceRoot.path + File.separator)
                                val liveDocumentAllowed =
                                    liveDocument != null && documentDir == File(liveDocument.filename).canonicalFile
                                if ((!insideWorkspace && !liveDocumentAllowed) ||
                                    !file.path.startsWith(screenshotRoot.path + File.separator) ||
                                    file.extension.lowercase() !in setOf("png", "jpg", "jpeg") ||
                                    !file.isFile ||
                                    file.length() <= 8
                                ) {
                                    call.respond(HttpStatusCode.NotFound, "history screenshot not found")
                                    return@get
                                }

                                call.respondFile(file)
                            }
                        }

                        // Viewer tools and other modules from src/personal/web, extension roots' web/
                        // folders and AFIELD_WEB_DIRS; see ExtensionWeb.
                        installExtensionWebRoute()
                        route("/min") {
                            get("{...}") {
                                val relativeUri = URI(call.request.uri).path.removePrefix("/min/")
                                val roots = listOf(
                                    File("./src/jsMain/resources/monaco/min").canonicalFile
                                )
                                val file = roots.asSequence()
                                    .map { root -> root to File(root, relativeUri).canonicalFile }
                                    .firstOrNull { (root, candidate) ->
                                        candidate.isFile &&
                                                (candidate == root || candidate.path.startsWith(root.path + File.separator))
                                    }
                                    ?.second

                                if (file != null) {
                                    call.respondFile(file)
                                } else {
                                    call.respond(HttpStatusCode.NotFound, "Monaco asset not found")
                                }
                            }
                        }
                        get("/index.html") {
                            val directories = listOf(
                                File("./build/kotlin-webpack/js/productionExecutable/"),
                                File("./src/jsMain/resources/"),
                                File("./src/commonMain/resources/"),
                            )
                            val indexFile = directories
                                .map { File(it, "index.html") }
                                .firstOrNull { it.exists() }

                            if (indexFile != null) {
                                val originalContent = indexFile.readText(Charsets.UTF_8)
                                lprintln("info,server", "serving index file from ${indexFile.absolutePath}")
                                val modifiedContent = injectInitialFramePreview(filter(originalContent), call)
                                call.respondText(modifiedContent, ContentType.Text.Html)
                            } else {
                                call.respond(HttpStatusCode.NotFound, "index.html not found")
                            }
                        }
                        // Interactive Field sessions are development sessions: explicitly
                        // forbid browser caching so a reload always sees rebuilt JS and
                        // edited source resources. Merely omitting Cache-Control for
                        // Electron still permits heuristic caching in Chromium.
                        //
                        // The headless docs/capture browser is the one exception. It reloads
                        // Field for every capture, while assets are immutable for that
                        // runner-owned server, so caching avoids repeatedly transferring the
                        // multi-MB bundle and fonts during a single capture run.
                        val assetCache: StaticContentConfig<File>.() -> Unit = {
                            modify { file, call ->
                                val userAgent = call.request.headers[HttpHeaders.UserAgent].orEmpty()
                                if ("HeadlessChrome" !in userAgent) {
                                    call.response.headers.append(HttpHeaders.CacheControl, "no-store")
                                    return@modify
                                }
                                val seconds = when (file.extension.lowercase()) {
                                    "mjs", "js", "css", "wasm", "map" -> 3600
                                    "woff2", "woff", "ttf", "otf", "eot" -> 604800
                                    "png", "jpg", "jpeg", "gif", "svg", "webp", "ico" -> 86400
                                    else -> 0
                                }
                                if (seconds > 0)
                                    call.response.headers.append(HttpHeaders.CacheControl, "public, max-age=$seconds")
                            }
                        }
                        staticFiles(remotePath = "", dir = File("./build/js/packages/afield/kotlin"), block = assetCache)
                        staticFiles(remotePath = "", dir = File("./src/jsMain/resources/"), block = assetCache)
                        staticFiles(remotePath = "", dir = File("./src/jsMain/resources/monaco"), block = assetCache)
                        staticFiles(remotePath = "", dir = File("./src/commonMain/resources/"), block = assetCache)
                        if (patchyWebRoot != null) {
                            staticFiles(remotePath = "/patchy", dir = patchyWebRoot, block = assetCache)
                        }
                        // The shared sample assets — the CC0 Khronos ToyCar GLB and the Venice sunset
                        // environment — committed once under the documentation tree and used by both
                        // JVM boxes (which read them off disk) and *head* boxes, which cannot: a
                        // browser or headset head can only fetch over http. `mapDirectory` reads as
                        // the answer to that and is not — it sends a `files.map` message no route in
                        // the tree consumes, and `DynamicDirectoryRoutes.addRoute` behind `/local`
                        // has no callers (dev_docs/server_surface_inventory.md). So this mount is
                        // what makes `loadGLTF("/sample-assets/ToyCar.glb", …)` resolve in
                        // `remotear_scene_motion`. Narrow on purpose: one directory of assets that
                        // are already published on the documentation site, not the docs tree at
                        // large, and Ktor's own containment check applies as it does above.
                        staticFiles(
                            remotePath = "/sample-assets",
                            dir = File("./public/docs/assets/fabricate_demo"),
                            block = assetCache,
                        )

                        val indexHtmlInterceptor = createRouteScopedPlugin("IndexHtmlInterceptor") {
                            onCall { call ->
                                var effectivePath = URI(call.request.uri).path
                                if (effectivePath.endsWith("/")) effectivePath = effectivePath + "index.html"
                                if (effectivePath.endsWith("index.html")) {
                                    // List directories in the order you want to search for index.html
                                    val directories = listOf(
                                        File("./build/kotlin-webpack/js/productionExecutable/"),
                                        File("./src/jsMain/resources/"),
                                        File("./src/commonMain/resources/"),
//                                    File("./build/vite/dist/")
                                    )

                                    val indexFile = directories.map { File(it, effectivePath.trim('.', '/')) }
                                        .firstOrNull { it.exists() }

                                    if (indexFile != null) {
                                        val originalContent = indexFile.readText(Charsets.UTF_8)

                                        lprintln("info,server", "serving index file from ${indexFile.absolutePath}")

                                        val modifiedContent = injectInitialFramePreview(filter(originalContent), call)
                                        call.respondText(modifiedContent, ContentType.Text.Html)
                                    }
                                }
                            }
                        }
                        route("/") {
                            install(indexHtmlInterceptor)
                            staticFiles(remotePath = "", dir = File(home))
                        }

                        route("/project") {
                            get("{...}") {
                                lprintln("debug,server", "routing /project for ${call.request.uri}")
                                // Serve regular files whose canonical path is inside the canonical workspace.
                                // Path.startsWith is component-aware; a string prefix check would incorrectly
                                // accept a sibling such as `/tmp/workspace-evil` for workspace `/tmp/workspace`.
                                val fullUri = call.request.uri
                                val pathOnly = URI(fullUri).path
                                val relativeUri = pathOnly.removePrefix("/project/")

                                val file = File(home, relativeUri)
                                val workspacePath = File(home).canonicalFile.toPath()
                                val filePath = file.canonicalFile.toPath()
                                if (file.exists() && file.isFile && filePath.startsWith(workspacePath)) {
                                    call.respondFile(file)
                                } else {
                                    lprintln(
                                        "warning,server",
                                        "project file not found or outside project directory: $relativeUri"
                                    )
                                    call.respond(HttpStatusCode.NotFound, "File not found in project directory")
                                }
                            }
                        }

                        route("/local") {
                            get("{...}") {
                                lprintln("debug,server", "routing /local dynamically ${call.request.uri}")
                                // Obtain the full request URI, strip any query or fragment, and remove the "/local" prefix
                                val fullUri = call.request.uri
                                val pathOnly = URI(fullUri).path
                                val relativeUri = pathOnly.removePrefix("/local/")

                                // Check the dynamic mappings for a matching prefix
                                val match = dynamicRoutes.getRoutes().entries.filter { relativeUri.startsWith(it.key) }
                                    .maxByOrNull { it.key.length } // use longest match if overlapping

                                if (match != null) {
                                    // Remove the mapping prefix to get the file's relative path
                                    val fileRelativePath = relativeUri.removePrefix(match.key)
                                    val file = File(match.value, fileRelativePath)
                                    if (file.exists() && file.isFile) {
                                        call.respondFile(file)
                                        return@get
                                    } else {
                                        lprintln("warning,server", "route found but missing file $fileRelativePath")
                                        call.respond(HttpStatusCode.NotFound, "File '${file}' not found")
                                        return@get
                                    }
                                }
                                lprintln(
                                    "warning,server",
                                    "failed to find route for $fullUri; checked ${dynamicRoutes.getRoutes().entries}"
                                )
                                call.respond(HttpStatusCode.NotFound, "No dynamic route for $fullUri")
                            }
                        }
                    }

                }
            }

            var started = false
            var bindFailure: Throwable? = null
            for (offset in 0 until portFallbackCount) {
                val candidatePort = preferredPort + offset
                port = candidatePort
                try {
                    ourServer = createServer(candidatePort)
                    ourServer.start(wait = false)
                    started = true
                    if (offset > 0) {
                        lprintln(
                            "warning,server",
                            "Requested port ${preferredPort} was unavailable; using fallback port ${candidatePort}"
                        )
                    }
                    break
                } catch (t: Throwable) {
                    if (!isPortBindException(t)) throw t
                    bindFailure = t
                    val mirror = loopbackHttpPortFor(candidatePort)?.let { " (or its HTTP mirror on $it)" } ?: ""
                    lprintln("warning,server", "Port ${candidatePort}${mirror} is already in use; trying next port")
                }
            }

            if (!started) {
                val last = preferredPort + portFallbackCount - 1
                val message = "Unable to bind Field server to any port in ${preferredPort}..${last}. " +
                    "Another Field is probably running (lsof -nP -iTCP:${preferredPort} -sTCP:LISTEN). " +
                    "To use a different port: PORT=<port> ./field.sh (the HTTP mirror follows at PORT+10000; " +
                    "set AFIELD_HTTP_PORT=<port> or AFIELD_HTTP_PORT=off to move or disable it; " +
                    "AFIELD_PORT_FALLBACK_COUNT=<n> widens the range tried)."
                lprintln("error,server", message)
                throw IllegalStateException(message, bindFailure)
            }

            globalServerPort = port
            globalLoopbackHttpPort = loopbackHttpPortFor(port)
            runCatching { lanDiscovery.advertise(httpsHost, port) }
                .onSuccess { advert ->
                    if (advert != null) ourServer.monitor.subscribe(ApplicationStopping) { advert.close() }
                }
                .onFailure { lprintln("warning,server", "Field LAN discovery could not advertise: ${it.message}") }
            val repoRoot = File(".").canonicalFile
            val tailnetPort = kotlinx.coroutines.runBlocking { ourServer.engine.resolvedConnectors() }
                .map { it.port }.firstOrNull { it != port && it != globalLoopbackHttpPort }
            val publication = FieldTailnet.publish(
                FieldInstance(
                    pid = ProcessHandle.current().pid(),
                    port = port,
                    workspace = displayWorkspacePath(home),
                    repoRoot = repoRoot.absolutePath,
                    branch = checkedOutBranch(repoRoot.toPath()),
                    startedAtEpochMs = serverStartedAtEpochMs,
                    processStartedAtEpochMs = ProcessHandle.current().info().startInstant().orElse(null)?.toEpochMilli(),
                ),
                tailnetPort,
            )
            ourServer.monitor.subscribe(ApplicationStopping) { publication.close() }
            lprintln("info,startup", "server listening on https://localhost:$port")
            val initialURL = desktopStartupDocumentName()
                ?.let { "https://localhost:${port}/index.html?file=${URLEncoder.encode(it, "UTF-8")}" }
                ?: "https://localhost:${port}/welcome"
            lprintln("info,server", asciiWelcome)
            lprintln("info,server", "welcome to Field, ß-033")
            lprintln(
                "info,server",
                if (commandLineStartupDocumentName() != null) "document: $initialURL"
                else "last document: $initialURL"
            )
            lprintln("info,server", "welcome page: https://localhost:${port}/welcome")
            globalLoopbackHttpPort?.let { httpPort ->
                val automationUrl = desktopStartupDocumentName()
                    ?.let { "http://localhost:${httpPort}/index.html?file=${URLEncoder.encode(it, "UTF-8")}" }
                    ?: "http://localhost:${httpPort}/welcome"
                lprintln("info,server", "local automation page: $automationUrl")
            }
            lprintln("info,server", "---")

            if (preferSystemBrowser) {
//                    thread { openSystemBrowser(initialURL) }
            } else {
                thread {
                    lprintln("info,startup", "opening UI window…")
                    Playwright.create().let { pw ->
                        globalPlaywright = pw
                        val browser = pw.chromium().launch(
                            BrowserType.LaunchOptions()
                                .setHeadless(false)
                                .setArgs(
                                    listOf(
                                        "--app=${initialURL}",
                                    )
                                )
                        )
                        globalPlaywrightBrowser = browser
                        val ctx = browser.newContext(
                            Browser.NewContextOptions()
                                .setViewportSize(null)
                                .setIgnoreHTTPSErrors(true)
                        )
                        globalPlaywrightBrowserContext = ctx
                        val page = ctx.newPage()
                        page.navigate(initialURL)
                        page.waitForLoadState(LoadState.NETWORKIDLE)
                        lprintln("info,server", "network idle")

                        globalPlaywriteContext = page
                    }
                }
            }
        }


        /**
         * Stop [box] — the stop button, `stop-box`/`stop-all`, a transcript's stop, and the stop pass
         * of [retireBoxes]. When this returns, "stopped" means:
         *
         * - the box's language has been told to stop ([BoxExecution.stop]: a Python cell's tasks
         *   cancelled, a Pd patch's generation bumped, Kotlin's jobs cancelled);
         * - every launch of every strand is invalidated (the launch epoch and each strand's generation
         *   are bumped), so work still queued for one is refused when it arrives;
         * - its jobs are cancelled — cancelled, not finished: a coroutine unwinds on its next
         *   suspension, over later Runloop ticks, and a `Frames` end phase may run after this returns;
         * - its stop hooks have run, and every [RunScope] it has has released what it holds as
         *   [ReleasePolicy.RUNNING] — audio patches, feeders, child processes, jobs — now,
         *   synchronously ([stopTrackedJobs]). What its runs registered under a key (render modules,
         *   Runloop hooks) or as a control callback stays: a re-run replaces those and deleting the
         *   box releases them ([retireBoxes]);
         * - a renderer it owns is being torn down: its dependents are stopped now and the device is
         *   freed on the render thread once their jobs unwind, bounded at 2 s ([disposeBoxRenderer]),
         *   which is why that runs before the job barrier rather than after it.
         *
         * It does not dispose the box's engine: a stopped box can be run again. Deleting a box, a
         * history restore or a document's last client leaving go further, through [retireBoxes].
         * `lifecycle-census` is how to check the result.
         */
        fun stop(box: Box, entrypoint: String = "server.stop") {
            FlightRecorder.recordStopEntrypoint(entrypoint, box)
            // If the runloop is blocked, this stop waits for it; the box's marker says so.
            StopWatch.watch(box)
            box.ke.stop(box)
            // If this box owns a Field 4 Renderer (e.g. the agent graphics-context box),
            // cancelling its jobs never disposes the native window/surface. Do that now — before the
            // barrier below, because the teardown snapshots the owner's jobs to wait for them.
            disposeBoxRenderer(box)
            // Kotlin's stop is this already; the other languages stop their own work but not the
            // box-level jobs, hooks and run scopes, which every box has whatever its language.
            // Idempotent, so running it after Kotlin's costs an epoch number.
            box.stopTrackedJobs()
            broadcastWelcomeEvent("running")
        }

        @JvmStatic
        fun main(args: Array<String>) {
//            if (System.getProperty("java.awt.headless") == null) {
//                val envHeadless = System.getenv("AFIELD_HEADLESS")?.lowercase()
//                val shouldBeHeadless = envHeadless == "1" || envHeadless == "true" || envHeadless == "yes"
//                System.setProperty("java.awt.headless", if (shouldBeHeadless) "true" else "false")
//            }

//            if (System.getProperty("java.awt.headless") != "true") {
//                try {
//                    Toolkit.getDefaultToolkit()
//                    lprintln("info,server", "AWT toolkit initialized on main thread")
//                } catch (e: Throwable) {
//                    lprintln("warn,server", "AWT init failed: ${e.message}")
//                }
//            }
//            val logEawt = System.getenv("AFIELD_LOG_EAWT")?.lowercase() in listOf("1", "true", "yes")
//            if (logEawt) {
//                val loader = Thread.currentThread().contextClassLoader
//                val eawtResource = loader?.getResource("com/apple/eawt/QuitHandler.class")
//                lprintln("info,server", "eawt QuitHandler resource: ${eawtResource ?: "<missing>"}")
//                lprintln("info,server", "context classloader: ${loader ?: "<null>"}")
//            }

//            Configuration.GLFW_CHECK_THREAD0.set(false)

            // Pin a "startup" channel (plus any AFIELD_PIN_CHANNELS) to a non-scrolling region at the
            // top of the terminal so the boot stages annotate in place; degrades to plain stdout on
            // non-TTYs. The startup row collapses a few seconds after the first frame renders.
            // First, before anything can start a thread: `field.sh` backgrounds this JVM from a
            // non-interactive shell, which hands it SIGINT as *ignored*, and HotSpot then never
            // installs its own handler — so `kill -INT` did nothing. See [InterruptSignal].
            val interruptSignal = InterruptSignal.install()

            afield.app.diagnostics.logging.PinnedConsole.installWithStartup()
            lprintln("info,startup", "booting Field…")
            if (interruptSignal != InterruptSignal.Outcome.ALREADY_HANDLED) {
                lprintln("info,startup", "SIGINT: $interruptSignal")
            }

            // Kotlin DataFrame is a third-party type, so it reaches `.h`/`.h2`/`display` through the
            // value registries rather than by implementing ToHTML. Idempotent; see
            // [DataFrameVisualizer].
            DataFrameVisualizer.install()

            // src/personal is not on -cp; it hangs off the app loader in its own layer. Make that
            // layer the context classloader before anything else starts, so the things that reach
            // for it by convention -- ClassGraph scans, ServiceLoader, Clojure's dynamic loader,
            // threads spawned from here on -- see personal code the way they did when it was on the
            // classpath. Threads created before this point (there are none) would keep the old one.
            if (PersonalLayer.isPresent) {
                Thread.currentThread().contextClassLoader = PersonalLayer.current
            }

            runAll(early)

            Companion.args = args

            thread {
                server()
            }

            Runloop.runLoop.start()

        }

    }
}

fun languageNameForProperty(box: Box, property: String): String {
    if (property == "code") return box.ke.languageName
    else return when (property) {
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
        "stackSL" -> "StackSL"
        "rectSL" -> "RectSL"
        else -> "Kotlin"
    }
}

/**
 * Field's cross-origin posture: what an arbitrary website you have open in another tab is
 * allowed to do to a running Field.
 *
 * Five directives, and none of what they decide is visible from the five lines. Written
 * out here rather than inline in `createServer` so that a route-level test can install the
 * real object — `DocsAnnotationRouteSecurityTest` does exactly that, and a copy of this
 * block re-typed into a test file would be a test of the copy. `FieldApiCorsExposureTest`
 * pins the directive list literally.
 *
 * `anyHost()` is the load-bearing one and it is deliberate: `POST /api/import-offline-doc`
 * is called by `offline-viewer.js` from whatever origin the offline bundle happens to be
 * served from (`dev_docs/OFFLINE_DEPLOYMENT.md`), which is a genuine cross-origin consumer
 * and the reason this cannot simply be narrowed. What it costs is stated plainly in
 * `dev_docs/DOCS_IMPROVEMENT_AGENT.md`: with `anyHost()` standing, every other `/api/…`
 * route — around three dozen of them mutating — is reachable from any page you visit, and
 * a route that must not be has to refuse for itself. `docsAnnotations.kt` is the worked
 * example of doing that: loopback for another machine, and `Sec-Fetch-Site`/`Origin` for
 * another *site*.
 *
 * Note what is absent. `allowMethod(HttpMethod.Put)` is not here, which is the only reason
 * `PUT /api/docs-annotations/{id}/resolve` was never cross-site reachable — an accident of
 * configuration, not a defence, and it is not what that route relies on now. `anyHeader()`
 * is not here either: it would let a web page send any custom header past the preflight.
 */
internal fun Application.installFieldApiCors() {
    install(CORS) {
        allowHeader(HttpHeaders.ContentType)
        allowMethod(HttpMethod.Get)
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Delete)
        anyHost()
    }
    installFieldApiSameSiteGuard()
}

/** Browser-origin protection is on by default; `0` is an explicit compatibility opt-out. */
internal const val FIELD_API_REQUIRE_SAME_SITE_ENV = "AFIELD_API_REQUIRE_SAME_SITE"

/** `-D` equivalent of [FIELD_API_REQUIRE_SAME_SITE_ENV], and it wins when both are set. */
internal const val FIELD_API_REQUIRE_SAME_SITE_PROPERTY = "afield.api.requireSameSite"

/** Bind locally unless a remote client has been explicitly enabled. */
internal fun fieldServerBindHost(setting: String? = System.getenv("AFIELD_BIND_HOST")): String =
    setting?.trim()?.takeIf { it.isNotEmpty() } ?: "127.0.0.1"

/** Current posture of the application-wide browser-origin guard. */
internal fun fieldApiRequiresSameSite(
    property: String? = System.getProperty(FIELD_API_REQUIRE_SAME_SITE_PROPERTY),
    environment: String? = System.getenv(FIELD_API_REQUIRE_SAME_SITE_ENV),
): Boolean = docsFlagEnabled(property, environment?.takeIf { it.isNotBlank() } ?: "true")

/**
 * Applies the same-site guard's browser-origin policy to a command WebSocket upgrade.
 *
 * WebSockets begin as GET requests, and [installFieldApiSameSiteGuard] deliberately leaves
 * `Sec-Fetch-Mode: websocket` alone so the refusal happens *here* instead — where it can close with
 * a reason a client can read (`101` then `1008`) rather than answering a bare 403. Command channels
 * call this inside their upgrade. A native client with no browser origin headers remains allowed;
 * the switch still does not authenticate the LAN surface.
 */
internal suspend fun DefaultWebSocketServerSession.refuseCrossSiteFieldWebSocket(path: String): Boolean {
    if (!fieldApiRequiresSameSite()) return false
    if (isSameSiteRequest(
            call.request.headers[SEC_FETCH_SITE_HEADER],
            call.request.headers[HttpHeaders.Origin],
            call.request.headers[HttpHeaders.Host],
        )
    ) {
        return false
    }
    lprintln(
        "warning,server",
        "Refused a cross-site WebSocket upgrade for $path from " +
            "origin=${call.request.headers[HttpHeaders.Origin] ?: "<none>"} " +
            "($FIELD_API_REQUIRE_SAME_SITE_ENV is set)",
    )
    close(
        CloseReason(
            CloseReason.Codes.VIOLATED_POLICY,
            "Cross-site WebSocket refused by $FIELD_API_REQUIRE_SAME_SITE_ENV",
        )
    )
    return true
}

/**
 * Paths that must keep working cross-origin when the guard is on. Exactly one, and it is the
 * reason `anyHost()` is in the CORS block at all: the offline viewer POSTs a document here
 * from whatever origin its bundle happens to be served from. See `offline-viewer.js`.
 */
private val fieldApiSameSiteExemptPaths = setOf("/api/import-offline-doc")

/**
 * The browser-set signal for *how* a request was initiated. Like `Sec-Fetch-Site` it is a
 * forbidden header name, so a page cannot forge it.
 */
internal const val SEC_FETCH_MODE_HEADER = "Sec-Fetch-Mode"

/**
 * Reads that stay exempt from the same-site guard, and the reason each one is — because the
 * decision "this read needs no guard" is worth recording somewhere a reviewer can find it.
 *
 * `docsAnnotations.kt` guards its own reads with [refuseCrossSiteDocsRequest], and it owns a
 * deliberate opt-in hatch — `DOCS_ANNOTATIONS_ALLOW_CROSS_SITE` — that *permits* cross-site
 * `GET /api/docs-annotations` so a docs page served from somewhere else can list annotations.
 * A blanket refusal here would quietly close that hatch while its own switch still claimed to
 * hold it open, which is the "guard eats a feature" failure `FieldApiWriteGuardTest` warns is
 * likeliest for a switch like this one. So these paths defer to the route that already decided.
 *
 * `/api/docs-improvement/pass…` (`docsPass.kt`) guards its reads the same way, with both
 * annotation hatches forced shut, so it is listed by its exact prefix too.
 */
private val fieldApiSelfGuardedReadPrefixes = listOf("/api/docs-annotations", "/api/docs-improvement/pass")

/**
 * Annotation writes have their own machine and site policy, including an explicit cross-site
 * opt-in. Defer only the routes that actually install that policy; a new or lookalike API path
 * must still meet the application-wide guard until it has its own route-level protection.
 */
internal fun fieldApiWriteNeedsSameSite(method: HttpMethod, path: String): Boolean = when (method) {
    HttpMethod.Post -> path != "/api/docs-annotations"
    HttpMethod.Put -> !Regex("^/api/docs-annotations/[^/]+/resolve$").matches(path)
    HttpMethod.Delete -> !Regex("^/api/docs-annotations/[^/]+$").matches(path)
    else -> true
}

/**
 * Whether a *read* should be held to the same-site rule.
 *
 * The exposure this closes is a page you have open **reading** Field's answer: `anyHost()` in
 * [installFieldApiCors] makes every `GET /api/…` response readable cross-origin, so a `fetch`
 * from `evil.example` gets the body. That shape is `Sec-Fetch-Mode: cors` (or `same-origin`,
 * or absent-with-an-`Origin`), and it is the shape refused here.
 *
 * Two modes are deliberately *not* refused, and neither is an oversight:
 *
 *  - **`navigate`.** A cross-site GET navigation — clicking a link into Field, or `window.open`
 *    — sends `Sec-Fetch-Site: cross-site` and **no `Origin`**, so [isSameSiteRequest] calls it
 *    cross-site and would refuse it. But the response lands in a *Field-origin* document; the
 *    page that initiated it cannot read a byte. Refusing would break every link into Field
 *    (including the `Open ↗` links the docs pages are built around) and close nothing.
 *  - **`websocket`.** Upgrades are GETs, and [refuseCrossSiteFieldWebSocket] already applies
 *    this same policy at the upgrade, where it can close with a reason a client can read
 *    (`101` then `1008`). Refusing here instead would turn that documented handshake into a
 *    bare 403 and move the check away from the code that explains it.
 *
 * A request with no `Sec-Fetch-Mode` at all falls through to the ordinary same-site test, which
 * treats "no `Origin`, no `Sec-Fetch-Site`" as same-site — so `curl`, the visionOS shell and
 * every other non-browser client are unaffected here exactly as they are for writes.
 */
private fun fieldApiReadNeedsSameSite(secFetchMode: String?, path: String): Boolean {
    when (secFetchMode?.trim()?.lowercase()) {
        "navigate", "websocket" -> return false
        else -> Unit
    }
    return fieldApiSelfGuardedReadPrefixes.none { path == it || path.startsWith("$it/") }
}

/**
 * An opt-in refusal of cross-site writes **and reads** across the whole API, and — whether you
 * opt in or not — one line at startup saying what this server is currently offering the network.
 *
 * ## The read half, and why it was missing
 *
 * Until 2026-08-20 this guard skipped `GET`/`HEAD` outright, on the stated grounds that it "is
 * about writes". That was a real gap rather than a conservative choice, and it was demonstrated
 * rather than argued: with this switch fully on, a page on a foreign origin still got **200 and
 * the absolute path of the checkout** from `GET /api/instance-info`.
 *
 * The reason a read is not a lesser exposure than a write is [installFieldApiCors]. `anyHost()`
 * plus `allowMethod(Get)` makes every read's *response body* readable cross-origin, so the
 * attacker does not merely reach the route, it gets the answer: `/api/instance-info` leaks the
 * path of your checkout **and**, since `FieldInstanceInfo` grew its fourth field, the path of the
 * workspace your documents live in; `/api/welcome-changelog` your commit messages, `/api/source` and
 * `/api/workspace-search` source text. Hardening here had been organised around mutation — the
 * CORS census counts mutating routes, this interceptor skipped reads — so "unguarded" was the
 * default for reads and nothing recorded the decision that a given read did not need a guard.
 * [fieldApiSelfGuardedReadPrefixes] and [fieldApiReadNeedsSameSite] are where that decision now
 * lives.
 *
 * ## Desktop and remote use
 *
 * The guard is on by default and HTTPS binds loopback. `AFIELD_BIND_HOST=0.0.0.0` enables
 * remote clients such as visionOS; it does not add authentication. A native client with no
 * browser-origin headers remains allowed. `AFIELD_API_REQUIRE_SAME_SITE=0` explicitly restores
 * cross-origin compatibility for tools that need it.
 */
internal fun Application.installFieldApiSameSiteGuard() {
    val required = fieldApiRequiresSameSite()
    if (!required) {
        lprintln(
            "warning,server",
            "Cross-site browser protection is disabled ($FIELD_API_REQUIRE_SAME_SITE_ENV=0). " +
                "Field's HTTP API and command WebSockets are unauthenticated. HTTPS binds " +
                "${fieldServerBindHost()}; remote access needs a trusted network or firewall. " +
                "See public/docs/server_surface.md.",
        )
        return
    }
    lprintln(
        "server",
        "Browser-origin protection is enabled: cross-site HTTP writes and reads are refused, except " +
            "${fieldApiSameSiteExemptPaths.joinToString()}, top-level navigations, and the routes that guard " +
            "themselves (${fieldApiSelfGuardedReadPrefixes.joinToString()}); cross-site browser upgrades to " +
            "/ws and /controllers/ws are refused at the upgrade. This does NOT authenticate the API — a " +
            "client that sends no Origin, which includes every curl on this network, is unaffected.",
    )
    intercept(ApplicationCallPipeline.Plugins) {
        // The CORS preflight passes untouched: a preflight the plugin above is going to answer
        // must not be intercepted first, or the exemption below would be exempting a request the
        // browser had already given up on.
        if (call.request.httpMethod == HttpMethod.Options) return@intercept
        val path = call.request.path()
        if (path in fieldApiSameSiteExemptPaths) return@intercept
        // Reads used to pass untouched here, on the grounds that this guard "is about writes".
        // That was the read gap: `anyHost()` makes every read's *response* readable cross-origin,
        // so a page you have open could `fetch` the checkout path out of `GET /api/instance-info`
        // with this switch fully on. Reads are now held to the same rule, minus the shapes that
        // cannot leak or that guard themselves — see [fieldApiReadNeedsSameSite].
        if (call.request.httpMethod == HttpMethod.Get || call.request.httpMethod == HttpMethod.Head) {
            if (!fieldApiReadNeedsSameSite(call.request.headers[SEC_FETCH_MODE_HEADER], path)) return@intercept
        } else if (!fieldApiWriteNeedsSameSite(call.request.httpMethod, path)) {
            return@intercept
        }
        if (isSameSiteRequest(
                call.request.headers[SEC_FETCH_SITE_HEADER],
                call.request.headers[HttpHeaders.Origin],
                call.request.headers[HttpHeaders.Host],
            )
        ) {
            return@intercept
        }
        lprintln(
            "warning,server",
            "Refused a cross-site ${call.request.httpMethod.value} $path from " +
                "origin=${call.request.headers[HttpHeaders.Origin] ?: "<none>"} " +
                "($FIELD_API_REQUIRE_SAME_SITE_ENV is set)",
        )
        val kind = if (call.request.httpMethod == HttpMethod.Get || call.request.httpMethod == HttpMethod.Head) {
            "reads"
        } else {
            "writes"
        }
        call.respond(
            HttpStatusCode.Forbidden,
            "Field is refusing cross-site $kind. For tools that require this access, explicitly " +
                "allow cross-site clients with $FIELD_API_REQUIRE_SAME_SITE_ENV=0.",
        )
        finish()
    }
}

/** What `POST /api/open-external` reads: a web address, or an absolute path with an optional `:line[:column]`. */
@Serializable
internal data class OpenExternalRequest(val target: String = "")

/** What `POST /api/open-external` answers: the address or file it handed to the OS. */
@Serializable
internal data class OpenExternalResponse(val opened: String)

/** What [externalOpenTarget] makes of a link a tool page showed. */
internal sealed interface ExternalOpenTarget {
    data class Web(val url: String) : ExternalOpenTarget
    data class Path(val file: File) : ExternalOpenTarget
}

/**
 * [raw] as something the OS can open, or `null`: an `http(s)` address, or an absolute path (also
 * `~/…` and `file:` URLs). A path's trailing `:line` or `:line:column`, as compilers and agents write
 * it, is dropped unless a file by the whole name exists. Only these: a page cannot ask for an app
 * by name, a relative path, or another scheme.
 */
internal fun externalOpenTarget(raw: String, home: String = System.getProperty("user.home")): ExternalOpenTarget? {
    val text = raw.trim()
    if (Regex("""^https?://[^\s]+$""", RegexOption.IGNORE_CASE).matches(text)) {
        return runCatching { URI(text) }.getOrNull()?.takeIf { !it.host.isNullOrEmpty() }?.let { ExternalOpenTarget.Web(text) }
    }
    val path = when {
        text.startsWith("file:") -> runCatching { File(URI(text)).path }.getOrNull() ?: return null
        text == "~" || text.startsWith("~/") -> home + text.removePrefix("~")
        else -> text
    }
    if (path.isEmpty() || path.contains('\u0000') || !File(path).isAbsolute) return null
    val whole = File(path)
    if (whole.exists()) return ExternalOpenTarget.Path(whole)
    val stripped = path.replace(Regex("""(?::\d+){1,2}$"""), "")
    return ExternalOpenTarget.Path(File(stripped))
}
