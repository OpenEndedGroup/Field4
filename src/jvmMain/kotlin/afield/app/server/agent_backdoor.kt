package afield.app.server

import afield.app.diagnostics.named
import afield.app.notifications.notify
import afield.data.table.div
import afield.data.table.minus
import afield.data.table.plus
import afield.data.table.rem
import afield.data.table.times
import afield.document.graph.layerFrames
import afield.document.graph.openKey
import afield.document.graph.sendToDocument
import afield.runtime.execution.plus
import afield.runtime.kotlin.KotlinInterface
import afield.runtime.kotlin.KotlinInterface2
import afield.runtime.lifecycle.loop
import afield.runtime.lifecycle.plus
import afield.runtime.lifecycle.rem
import afield.runtime.lifecycle.then
import afield.tools.automation.AgentJvmMainLauncher
import afield.tools.docs.screenshot
import afield.ui.notation.double
import afield.ui.notation.long
import afield.ui.notation.string
import afield.ui.notation.with
import afield.ui.output.button
import afield.ui.output.md
import afield.ui.output.transcript
import afield.ui.output.tree

import afield.ai.conversation.images
import afield.app.protocol.AgentAiToolCallRequest
import afield.app.protocol.AgentAiToolCallResponse
import afield.app.protocol.AgentAiToolsListResponse
import afield.app.protocol.AgentBoxScreenshot
import afield.app.protocol.AgentBoxSnapshot
import afield.app.protocol.AgentBoxVideo
import afield.app.protocol.AgentCreateBox
import afield.app.protocol.AgentCreateBoxResponse
import afield.app.protocol.AgentDocumentSnapshot
import afield.app.protocol.AgentGetPropertyRequest
import afield.app.protocol.AgentGetPropertyResponse
import afield.app.protocol.AgentGraphicsContextResponse
import afield.app.protocol.AgentNativeWindowRecord
import afield.app.protocol.AgentNativeWindowScreenshot
import afield.app.protocol.AgentOpenDocument
import afield.app.protocol.AgentOpenEditorRequest
import afield.app.protocol.AgentOpenEditorResponse
import afield.app.protocol.AgentOpenPlaywrightResponse
import afield.app.protocol.AgentPlaywrightInputRequest
import afield.app.protocol.AgentPlaywrightInputResponse
import afield.app.protocol.AgentRunJvmMainRequest
import afield.app.protocol.AgentRunJvmMainResponse
import afield.app.protocol.AgentSaveDocumentResponse
import afield.app.protocol.AgentScreenshotResponse
import afield.app.protocol.AgentSetPropertyRequest
import afield.app.protocol.AgentSetPropertyResponse
import afield.app.protocol.AgentToolImage
import afield.app.protocol.AgentVideoResponse
import afield.app.protocol.AgentWaitFramesRequest
import afield.app.protocol.AgentWaitFramesResponse
import afield.app.protocol.AgentWindowScreenshot
import afield.app.protocol.AgentWindowVideo
import afield.app.protocol.DocumentLoadStatus
import afield.app.protocol.Execute
import afield.app.protocol.Expected_box_count
import afield.app.protocol.Handled
import afield.app.protocol.InitialBoxFrame
import afield.app.protocol.IsRunning
import afield.app.protocol.Message
import afield.app.protocol.Notify
import afield.app.protocol.Rect
import afield.app.protocol.SessionWriteStatus
import afield.app.protocol._send
import afield.app.protocol.handlers
import afield.app.protocol.payload
import afield.app.protocol.put
import afield.app.protocol.send
import afield.app.settings.PersonalLayer
import afield.app.settings.UserKeybindingsManager
import afield.audio.synth.*
import afield.data.table.detachSpreadsheetClient
import afield.data.table.get
import afield.document.context.ContextResolution
import afield.document.graph.Box
import afield.document.graph.RunningState
import afield.document.graph.attachRootToMetaroot
import afield.document.graph.autorun
import afield.document.graph.box
import afield.document.graph.captureLaunchEpoch
import afield.document.graph.detachRootFromMetaroot
import afield.document.graph.doResync
import afield.document.graph.hasSomethingToStop
import afield.document.graph.isTrue
import afield.document.graph.layers
import afield.document.graph.needsResync
import afield.document.graph.nested
import afield.document.graph.nestedIn
import afield.document.graph.notes
import afield.document.graph.offline
import afield.document.graph.preamble
import afield.document.graph.registerLaunchJob
import afield.document.graph.stopTrackedJobs
import afield.document.graph.textPropertyValue
import afield.document.persistence.SavingContext
import afield.document.workspace.clearProvisional
import afield.document.workspace.metadata
import afield.graphics.vulkan.*
import afield.media.capture.NativeCaptureBox
import afield.media.capture.NativeCaptureTargetException
import afield.media.capture.resolveNativeCaptureByTitle
import afield.media.capture.resolveNativeCaptureTarget
import afield.media.stream.*
import afield.media.video.*
import afield.runtime.execution.KotlinExecution
import afield.runtime.lifecycle.Runloop
import afield.runtime.lifecycle.RunsAt
import afield.runtime.lifecycle.frames
import afield.runtime.lifecycle.inMain
import afield.runtime.lifecycle.installHandlers
import afield.runtime.lifecycle.lifecycleCensus
import afield.runtime.lifecycle.map
import afield.runtime.lifecycle.newRoot
import afield.runtime.lifecycle.runAll
import afield.tools.automation.OperationTranscript
import afield.tools.docs.captureBoxScreenshot
import afield.tools.docs.captureBoxVideo
import afield.tools.docs.captureWindowScreenshot
import afield.tools.docs.captureWindowVideo
import afield.tools.docs.openEditorForCapture
import afield.tools.docs.performPlaywrightInput
import afield.tools.docs.recordDirect
import afield.tools.docs.raiseAndScreenshot
import afield.ui.output.templates.filter
import afield.graphics.vulkan.Renderer
import afield.ai.completion.AI4_AUTO_NAME_PROPERTY
import afield.ai.tools.Ai4BackdoorTools
import afield.ai.tools.aiToolMapper
import afield.audio.synth.musicClock
import afield.audio.synth.patClock
import afield.graphics.vulkan.util.Window
import afield.graphics.vulkan.util.openWindowsSnapshot
import afield.app.diagnostics.logging.lprintln
import afield.app.commands.Action
import afield.app.commands.actions
import afield.app.server.refreshFileProxyBoxes
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.doubleOrNull
import java.io.BufferedReader
import java.io.File
import java.io.FileNotFoundException
import java.nio.charset.Charset
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.roundToLong
import afield.ui.escapeHtmlText

private data class DocumentTarget(
    val sessionKey: String,
    val documentName: String,
    val scratch: Boolean,
    /** Open the real document, but with the write-back path switched off. */
    val readOnly: Boolean = false
)

private data class CapturedProcessResult(
    val exitCode: Int?,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean
)

private val agentBackdoorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

private const val AGENT_GRAPHICS_CONTEXT_ID = "agent_graphics_context"
private const val AGENT_GRAPHICS_CONTEXT_NAME = "renderer"
private const val INITIAL_FRAME_PREVIEW_PAINT_PAUSE_MS = 100L

private fun nativeCaptureWindow(info: SessionInformation, uid: String?, windowTitle: String? = null): Window {
    val open = openWindowsSnapshot().toSet()
    val bindings = info.boxes.mapValues { (_, box) ->
        // Inspect existing engines only: capture selection must never initialize a REPL.
        val values = box.properties.values.toList() + box.liveKi?.context?.vars?.values.orEmpty().map { it.value }
        val windows = values.mapNotNull {
            when (it) {
                is Window -> it
                is Renderer -> it.window
                else -> null
            }
        }.filter { it in open }.distinct()
        val parents = box.parents.filter { info.boxes[it.id] === it }.map { it.id }
        NativeCaptureBox(parents, windows, box.name)
    }
    return if (!windowTitle.isNullOrBlank()) resolveNativeCaptureByTitle(bindings, windowTitle) { it.title }
    else resolveNativeCaptureTarget(bindings, uid) { it.title }
}

/** Crop the image at [path] to `[x, y, width, height]` in place, clamped to the image; returns the size kept. */
internal fun cropCapturedImage(path: String, crop: List<Int>): Pair<Int, Int> {
    require(crop.size == 4) { "crop is [x, y, width, height]" }
    val file = File(path)
    val image = javax.imageio.ImageIO.read(file) ?: error("Could not read the capture at $path to crop it")
    val x = crop[0].coerceIn(0, image.width - 1)
    val y = crop[1].coerceIn(0, image.height - 1)
    val w = crop[2].coerceIn(1, image.width - x)
    val h = crop[3].coerceIn(1, image.height - y)
    val kept = java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB)
    kept.createGraphics().apply { drawImage(image.getSubimage(x, y, w, h), 0, 0, null); dispose() }
    val format = file.extension.lowercase().let { if (it == "jpg" || it == "jpeg") "jpg" else "png" }
    check(javax.imageio.ImageIO.write(kept, format, file)) { "No $format writer for the cropped capture" }
    return w to h
}

private fun String.isHttpUrl(): Boolean =
    startsWith("http://", ignoreCase = true) || startsWith("https://", ignoreCase = true)

private fun cleanupDetachedSession(info: SessionInformation) {
    if (info.sessions.isNotEmpty()) return
    // An automation client asked for this named document to keep running between its invocations.
    if (info.keepRunningWhenDetached && !info.ephemeral) return
    // The document stays in `documents`, so the autosave loop would still reach these edits, but
    // only if Field outlives the next tick; closing a document is the moment to write them.
    afield.document.persistence.DocumentShutdownFlush.saveIfPending(info, inline = false, reason = "detach")
    detachRootFromMetaroot(info.root)
    info.cleanup()
    if (info.ephemeral) {
        documents.entries.removeIf { it.value === info }
        clearProvisional(info.filename)
    }
}

/**
 * The websockets that are not a person: agent-backdoor clients (marked when they attach with
 * `agentManaged`) and the headless capture browser (marked by its user agent when it connects).
 * [SessionInformation.watchedByPerson] is any other client. A socket leaves it when it detaches.
 */
internal val automationSockets: MutableSet<WebSocketSession> = java.util.concurrent.ConcurrentHashMap.newKeySet()

/**
 * The agent-backdoor clients among [automationSockets], kept until the websocket itself closes (a
 * client that switches document stays in). The server's shared Playwright page exists to be driven
 * by one of these, so when the last one closes [releaseIdlePlaywrightPage] closes the page.
 */
internal val backdoorSockets: MutableSet<WebSocketSession> = java.util.concurrent.ConcurrentHashMap.newKeySet()

/** Called when a `/ws` socket closes: the last backdoor client leaving releases the shared page. */
internal fun backdoorSocketClosed(session: WebSocketSession) {
    if (backdoorSockets.remove(session) && backdoorSockets.isEmpty()) releaseIdlePlaywrightPage("the last backdoor client left")
}

internal fun detachDocumentSession(
    session: WebSocketSession,
    info: SessionInformation? = sessions.remove(session)
): SessionInformation? {
    automationSockets.remove(session)
    val target = info ?: return null
    detachSpreadsheetClient(session)
    target.sessions.remove(session)
    cleanupDetachedSession(target)
    broadcastWelcomeEvent("session-detached")
    return target
}

private fun registerDocumentSession(session: WebSocketSession, info: SessionInformation) {
    val previous = sessions.put(session, info)
    if (previous != null && previous !== info) {
        previous.sessions.remove(session)
        cleanupDetachedSession(previous)
    }
    thisSessionInfo.set(info)
    info.sessions.add(session)
    UserThemeManager.sendTo(session)
    UserKeybindingsManager.sendTo(session)
    sendSessionWriteStatus(session, info)
    broadcastWelcomeEvent("session-attached")
}

/**
 * Tell the client whether this session's work will be kept.
 *
 * Here rather than in the `hello` handler because this is the one function every attach path funnels
 * through — interactive `hello`, the agent backdoor's `open`, the Playwright page the docs capture
 * drives — and it is already where per-session config is pushed (`UserThemeManager`,
 * `UserKeybindingsManager`). The `hello` handler would have been wrong as well as narrower:
 * `launchDocumentSessionAttach` is a coroutine launch, so the handler returns before the session
 * exists and would have had nothing to report on.
 *
 * Sent for writable sessions too — see [SessionWriteStatus].
 */
private fun sendSessionWriteStatus(session: WebSocketSession, info: SessionInformation) {
    _send(
        session,
        Message("set-session-write-status").payload(
            SessionWriteStatus(
                readOnly = info.readOnly,
                documentName = info.documentName,
                reason = if (info.readOnly) {
                    "This document is open read-only. Nothing you change here will be saved."
                } else {
                    ""
                }
            )
        )
    )
}

private fun resolveDocumentTarget(
    documentName: String?,
    scratch: Boolean,
    sessionKey: String? = null,
    readOnly: Boolean = false
): DocumentTarget {
    val trimmed = documentName?.trim().takeIf { !it.isNullOrEmpty() }
    val explicitSessionKey = sessionKey?.trim().takeIf { !it.isNullOrEmpty() }
    if (explicitSessionKey != null) {
        val existing = documents[explicitSessionKey]
        return DocumentTarget(
            sessionKey = explicitSessionKey,
            documentName = trimmed ?: existing?.documentName ?: explicitSessionKey.substringAfterLast("/"),
            scratch = scratch || existing?.ephemeral == true,
            readOnly = readOnly || existing?.readOnly == true
        )
    }
    if (scratch || trimmed == null) {
        val displayName = trimmed ?: "scratch"
        val syntheticPath = File(home, ".agent-scratch/${UUID.randomUUID()}").absolutePath
        return DocumentTarget(
            sessionKey = syntheticPath,
            documentName = displayName,
            scratch = true
        )
    }
    // The one route to a real, named, existing document. Before `readOnly` existed there was no
    // way to reach one without the write-back path: asking for `scratch` above throws the name
    // away and synthesises a new directory, so "open midi_clip without touching it" was not
    // expressible.
    return DocumentTarget(
        sessionKey = home + "/" + trimmed,
        documentName = trimmed,
        scratch = false,
        readOnly = readOnly
    )
}

private fun createSessionInformation(target: DocumentTarget, agentManaged: Boolean): SessionInformation {
    val root = Box("root")
    root.name = "root"
    root.visible = false
    root.patClock = musicClock()

    runAll(newRoot, root)

    val info = SessionInformation(
        filename = target.sessionKey,
        documentName = target.documentName,
        root = root,
        ephemeral = target.scratch,
        readOnly = target.readOnly || ReadOnlyDocuments.global
    )
    // Only genuine agent-backdoor loads are agent-managed: keep the agent's box names
    // (no AI auto-rename). Interactive browser sessions (the `hello` handshake) must NOT set
    // this, or AI auto box-naming is disabled for every normal terminal-launched session.
    info.agentManaged = agentManaged
    root.inside = info
    attachRootToMetaroot(root)
    return info
}

/**
 * A scratch document with no websocket attached, for a task handed to Field's own agent over HTTP or
 * by the eval runner. It is registered in [documents] like any other so the Runloop, the output log and
 * the tools treat it normally; [closeHeadlessDocument] drops it again.
 */
internal fun openHeadlessScratchDocument(name: String = "agent-task"): SessionInformation {
    val target = resolveDocumentTarget(name, scratch = true)
    File(home).mkdirs()
    val info = createSessionInformation(target, agentManaged = true)
    info.documentExisted = false
    info.attachedToLiveDocument = false
    documents[target.sessionKey] = info
    return info
}

/**
 * Stop everything in a headless document and forget it — unless a browser has since attached to it.
 *
 * AI4's own capture page ([afield.ai.agent.BoxOutputCapture]) is not "a browser that attached": it is
 * released first, and its websocket's detach is waited for, or every task that looked at a box would
 * leave its document (and everything its boxes launched) alive for good.
 */
internal fun closeHeadlessDocument(info: SessionInformation) {
    val captured = runCatching { afield.ai.agent.BoxOutputCapture.isHeld(info) }.getOrDefault(false)
    if (captured) {
        info.boxes.values.forEach { box -> runCatching { Server.stop(box, entrypoint = "ai-agent.close-headless") } }
        runCatching { afield.ai.agent.BoxOutputCapture.release(info) }
        val deadline = System.currentTimeMillis() + 5_000
        while (info.sessions.isNotEmpty() && System.currentTimeMillis() < deadline) Thread.sleep(25)
    }
    if (info.sessions.isNotEmpty()) return
    if (!captured) info.boxes.values.forEach { box -> runCatching { Server.stop(box, entrypoint = "ai-agent.close-headless") } }
    // The capture socket's detach may already have retired it (cleanupDetachedSession on the last client).
    if (documents.values.none { it === info }) return
    cleanupDetachedSession(info)
}

/**
 * Run one [afield.ai.agent.AgentTaskRequest] in a live document named [documentName], or — when it is
 * blank — in a fresh headless scratch document that is discarded afterwards.
 */
internal fun runAgentTaskHeadless(
    request: afield.ai.agent.AgentTaskRequest,
    documentName: String? = null,
): afield.ai.agent.AgentTaskResult {
    val live = documentName?.trim()?.takeIf { it.isNotEmpty() }?.let { name ->
        documents.values.firstOrNull { it.documentName == name || it.filename == name }
            ?: throw IllegalArgumentException("No open document named '$name'. Open it first, or omit document for a scratch one.")
    }
    val info = live ?: openHeadlessScratchDocument("agent-task")
    try {
        return afield.ai.agent.AgentTaskRunner.run(request, info)
    } finally {
        if (live == null) closeHeadlessDocument(info)
    }
}

/**
 * The eval suite, one task per fresh headless scratch document, with the leak evidence filled in:
 * documents open before and after, and AI4 capture pages still open after (both should return to
 * where they started — every task document is closed, and its capture page with it).
 */
internal fun runAgentEvalHeadless(request: afield.ai.agent.AgentEvalRequest): afield.ai.agent.AgentEvalReport {
    val before = documents.size
    val report = afield.ai.agent.AgentEvalRunner.run(request) { task -> runAgentTaskHeadless(task) }
    return report.copy(documentsBefore = before, documentsAfter = documents.size,
        capturePagesOpenAfter = runCatching { afield.ai.agent.BoxOutputCapture.openPages() }.getOrDefault(-1))
}

internal fun attachDocumentSession(
    session: WebSocketSession,
    documentName: String?,
    username: String = "agent",
    scratch: Boolean = false,
    sessionKey: String? = null,
    agentManaged: Boolean = false,
    readOnly: Boolean = false
): SessionInformation {
    val target = resolveDocumentTarget(documentName, scratch, sessionKey, readOnly)
    File(home).mkdirs()
    if (agentManaged) {
        automationSockets.add(session)
        backdoorSockets.add(session)
    }

    if (!target.scratch && !isFieldAppRouteDocumentName(target.documentName)) {
        lastFn = target.documentName
        if (!target.documentName.isHttpUrl()) {
            recordRecentDocument(target.documentName)
        }
    }

    // Probed here and nowhere later: the load below calls `ensureDirectory`, so once it has run
    // the directory is there whether or not the document was. A scratch target is a freshly
    // synthesised uuid path and never existed. See `AgentDocumentSnapshot.documentExisted`.
    val existedOnDisk = !target.scratch && SavingContext.documentExistsOnDisk(target.sessionKey)

    val found = documents[target.sessionKey]
    if (found != null) {
        found.attachedToLiveDocument = true
        // A live document existed however its bytes got there -- it may have been created in this
        // Field and not saved yet, in which case the disk probe above says no and is not wrong.
        found.documentExisted = true
        // Once an agent backdoor has touched a live document, keep it agent-managed even if a
        // browser later attaches to the same session — never downgrade agent protection.
        if (agentManaged) found.agentManaged = true
        // `readOnly` is fixed when the session is built, so attaching to one that is already open
        // writable cannot make it read-only. Say so rather than accept the request and ignore it;
        // the snapshot this returns reports the real value, so a caller can check as well as read.
        if (target.readOnly && !found.readOnly) {
            lprintln(
                "warning,agent_backdoor",
                "read-only ignored for ${target.documentName}: already open and writable in this " +
                    "Field. Close it, or launch with --read-only."
            )
        }
        attachRootToMetaroot(found.root)
        registerDocumentSession(session, found)
        sendExpectedBoxCount(session, found)
        sendDocumentLoadStatus(
            session,
            phase = "attached",
            message = "attached to live document",
            count = countLoadableBoxes(found)
        )
        sendDocumentLoadStatus(
            session,
            phase = "resync-started",
            message = "queuing document state",
            count = countLoadableBoxes(found),
            completed = 0
        )
        queueStartupPriorityDocumentResync(found)
        refreshFileProxyBoxes(found, notifyMissing = true)
        sendDocumentLoadStatus(
            session,
            phase = "resync-queued",
            message = "document state queued",
            count = countLoadableBoxes(found),
            completed = countLoadableBoxes(found),
            terminal = true
        )
        queueStartupDeferredDocumentResync(found)
        doResync()
        scheduleStartupActionDocumentResync(found)
        found.topologyGeneration++
        found.scheduleAutorunBoxes()
        // Study cards and other retained panels reach this page through its own replay-output-areas request.
        return found
    }

    val info = createSessionInformation(target, agentManaged)
    info.documentExisted = existedOnDisk
    info.attachedToLiveDocument = false
    info.loading = !target.scratch
    documents[target.sessionKey] = info
    registerDocumentSession(session, info)
    var finishLoadingInFinally = true

    if (!target.scratch) {
        try {
            val initialFrames = previewInitialBoxFrames(target.sessionKey)
            if (initialFrames.isNotEmpty()) {
                sendExpectedBoxFrames(session, initialFrames, flushNow = true)
                lprintln(
                    "info,agent_backdoor",
                    "sent ${initialFrames.size} initial box frame previews for ${target.sessionKey}"
                )
                Thread.sleep(INITIAL_FRAME_PREVIEW_PAINT_PAUSE_MS)
            }

            sendDocumentLoadStatus(
                session,
                phase = "metadata-started",
                message = "loading metadata",
                completed = 0
            )

            // Phase 1: Load boxes without triggering KotlinInterface init.
            // Box creation and property deserialization is fast; the heavy
            // synchronous KotlinInterface2 construction is deferred so we can
            // report progress to the frontend between boxes.
            val boxes = SavingContext().load(target.sessionKey, initIfCreated = false)
            lprintln("info,agent_backdoor", "loaded boxes from ${target.sessionKey} for ${username}")
            boxes.forEach {
                it.children.removeIf { child -> child.getPropertyRaw("_tombstone").isTrue() }
                it.parents.removeIf { parent -> parent.getPropertyRaw("_tombstone").isTrue() }
            }
            refreshFileProxyBoxes(info, notifyMissing = true)

            info.root.children.removeIf { it.getPropertyRaw("_tombstone").isTrue() }
            attachRootToMetaroot(info.root)
            // What disk holds; anything box code changes from here, while still loading, differs from it.
            afield.document.persistence.PersistedFingerprint.record(info, runCatching { afield.document.persistence.PersistedFingerprint.entries(info) }.getOrNull())

            // Phase 2: Tell the frontend how many boxes to expect BEFORE the
            // slow initialization work begins.
            val startupBoxes = loadableBoxes(info)
            val count = startupBoxes.size
            sendExpectedBoxCount(session, info)
            sendDocumentLoadStatus(
                session,
                phase = "metadata-loaded",
                message = "metadata loaded",
                count = count,
                completed = 0
            )
            sendDocumentLoadStatus(
                session,
                phase = "stdlib-started",
                message = "initializing boxes",
                count = count,
                completed = 0
            )

            // Loading metadata sets many properties with normal resync flags.
            // Clear those immediately and send only first-paint state before
            // KotlinInterface startup gives the regular runloop a chance to
            // drain a full code/editor-state sync.
            queueStartupPriorityDocumentResync(info, startupBoxes)

            // Phase 3: Queue KotlinInterface creation for every box. Accessing
            // box.ki starts stdlib import work asynchronously; the box only
            // becomes truly online when that import clears box.offline.
            var queued = 0
            startupBoxes.forEach {
                it.ki
                queued++
                if (queued == 1 || queued % 10 == 0 || queued == count) {
                    sendDocumentLoadStatus(
                        session,
                        phase = "stdlib-queued",
                        message = "queued box Kotlin runtimes",
                        count = count,
                        completed = startupBoxes.count { !it.offline }
                    )
                }
            }
            // Shared Kotlin boxes' classes exist only once they have run, so run them now; compiles
            // elsewhere in the document, and autorun, wait for them (DocumentTypes.restoreAfterLoad).
            info.documentTypes.restoreAfterLoad()
            if (count > 0 && queued != count) {
                sendDocumentLoadStatus(
                    session,
                    phase = "stdlib-queued",
                    message = "queued box Kotlin runtimes",
                    count = count,
                    completed = startupBoxes.count { !it.offline }
                )
            }
            if (count == 0) {
                sendDocumentLoadStatus(
                    session,
                    phase = "empty",
                    message = "empty document",
                    count = 0,
                    completed = 0,
                    terminal = true
                )
            }

            // Phase 5: Report real completion based on boxes leaving offline.
            // This runs away from the websocket hello handler; large documents
            // must not keep the open handshake occupied while compilers finish.
            if (count > 0) {
                finishLoadingInFinally = false
                agentBackdoorScope.launch {
                    var lastOnline = -1
                    var attempts = 0
                    while (attempts < 1200) {
                        val online = startupBoxes.count { !it.offline }
                        discardStartupDeferredResync(info, startupBoxes)
                        if (online == count) {
                            doResync()
                        }
                        if (online != lastOnline || attempts % 10 == 0 || online == count) {
                            sendDocumentLoadStatus(
                                session,
                                phase = if (online == count) "stdlib-complete" else "stdlib-running",
                                message = if (online == count) "box Kotlin runtimes ready" else "compiling box stdlib imports",
                                count = count,
                                completed = online,
                                terminal = online == count
                            )
                            lastOnline = online
                        }
                        if (online != count) {
                            doResync()
                        }
                        if (online == count) break
                        Thread.sleep(100)
                        attempts++
                    }
                    if (lastOnline < count) {
                        sendDocumentLoadStatus(
                            session,
                            phase = "stdlib-timeout",
                            message = "still waiting for box Kotlin runtimes",
                            count = count,
                            completed = lastOnline,
                            terminal = true
                        )
                    }
                    info.loading = false
                    queueStartupDeferredDocumentResync(info, startupBoxes)
                    doResync()
                    scheduleStartupActionDocumentResync(info, startupBoxes)
                    info.topologyGeneration++
                    info.fileWatchManager
                    info.scheduleAutorunBoxes()
                }
            } else {
                info.topologyGeneration++
                info.fileWatchManager
                info.scheduleAutorunBoxes()
            }
        } catch (fnf: FileNotFoundException) {
            lprintln("warning,agent_backdoor", "file '${target.sessionKey}' not found; will be created on first save")
            sendExpectedBoxCount(session, info)
            sendDocumentLoadStatus(
                session,
                phase = "empty",
                message = "new document",
                count = 0,
                completed = 0,
                terminal = true
            )
        } finally {
            if (finishLoadingInFinally) {
                info.loading = false
            }
        }
    } else {
        info.loading = false
        sendExpectedBoxCount(session, info)
        sendDocumentLoadStatus(
            session,
            phase = "empty",
            message = "scratch document",
            count = 0,
            completed = 0,
            terminal = true
        )
    }

    return info
}

internal fun launchDocumentSessionAttach(
    session: WebSocketSession,
    documentName: String?,
    username: String = "agent",
    scratch: Boolean = false,
    sessionKey: String? = null,
    agentManaged: Boolean = false,
    readOnly: Boolean = false
) {
    agentBackdoorScope.launch {
        thisSession.set(session)
        try {
            attachDocumentSession(
                session = session,
                documentName = documentName,
                username = username,
                scratch = scratch,
                sessionKey = sessionKey,
                agentManaged = agentManaged,
                readOnly = readOnly
            )
        } catch (t: Throwable) {
            lprintln("error,agent_backdoor", "document attach failed for ${documentName ?: sessionKey ?: "<scratch>"}: ${t.message}")
            lprintln("error,agent_backdoor", t.stackTraceToString())
            _send(
                session,
                Message("notify").payload(
                    Notify("Could not load document: ${escapeHtmlText(t.message ?: t.javaClass.simpleName)}", "setup")
                )
            )
            _send(
                session,
                Message("document-load-status").payload(
                    DocumentLoadStatus(
                        phase = "error",
                        message = "document load failed",
                        terminal = true
                    )
                )
            )
        } finally {
            thisSession.remove()
            thisSessionInfo.remove()
        }
    }
}

private fun loadableBoxes(info: SessionInformation): List<Box> {
    val seen = linkedSetOf<Box>()
    val visited = linkedSetOf<Box>()

    fun include(box: Box) {
        if (box.id == "root") return
        if (box.getPropertyRaw("_tombstone").isTrue()) return
        seen.add(box)
    }

    fun visit(box: Box) {
        if (!visited.add(box)) return
        (box.children + box.nested).forEach { child ->
            include(child)
            visit(child)
        }
    }

    visit(info.root)
    info.boxes.values.forEach(::include)
    return seen.toList()
}

private fun countLoadableBoxes(info: SessionInformation): Int = loadableBoxes(info).size

private val startupPriorityResyncProperties = listOf(
    "frame",
    "name",
    "_tombstone",
    "visible",
    "layers",
    "layerFrames",
    "children",
    "parents",
    "nested",
    "nestedIn",
    "offline",
    "autorun",
    AI4_AUTO_NAME_PROPERTY
)

private val startupPriorityResyncPropertySet = startupPriorityResyncProperties.toSet()
private val startupDeferredResyncPropertySet = startupPriorityResyncPropertySet + "actions"

private fun queueStartupPriorityDocumentResync(info: SessionInformation, boxes: List<Box> = loadableBoxes(info)) {
    discardStartupResync(info, boxes)
    info.root.resyncOnly(startupPriorityResyncProperties)
    boxes.forEach { it.resyncOnly(startupPriorityResyncProperties) }
    doResync()
}

private fun queueStartupDeferredDocumentResync(info: SessionInformation, boxes: List<Box> = loadableBoxes(info)) {
    info.root.resyncAllExcept(startupDeferredResyncPropertySet)
    boxes.forEach { it.resyncAllExcept(startupDeferredResyncPropertySet) }
}

private fun scheduleStartupActionDocumentResync(info: SessionInformation, boxes: List<Box> = loadableBoxes(info)) {
    agentBackdoorScope.launch {
        delay(15_000)
        if (info.sessions.isEmpty()) return@launch
        info.root.resyncOnly(listOf("actions"))
        boxes.forEach { it.resyncOnly(listOf("actions")) }
        doResync()
    }
}

private fun discardStartupResync(info: SessionInformation, boxes: List<Box> = loadableBoxes(info)) {
    val startupSyncBoxes = (listOf(info.root) + boxes).toSet()
    needsResync.removeAll { (box, _) -> box in startupSyncBoxes }
}

private fun discardStartupDeferredResync(info: SessionInformation, boxes: List<Box> = loadableBoxes(info)) {
    val startupSyncBoxes = (listOf(info.root) + boxes).toSet()
    needsResync.removeAll { (box, name) -> box in startupSyncBoxes && name !in startupPriorityResyncPropertySet }
}

private fun previewInitialBoxFrames(sessionKey: String): List<InitialBoxFrame> =
    try {
        SavingContext().readInitialBoxFrames(sessionKey)
    } catch (fnf: FileNotFoundException) {
        emptyList()
    } catch (t: Throwable) {
        lprintln("warning,agent_backdoor", "unable to read initial box frame preview for $sessionKey: ${t.message}")
        emptyList()
    }

private fun sendExpectedBoxCount(session: WebSocketSession, info: SessionInformation) {
    val boxes = loadableBoxes(info)
    sendExpectedBoxFrames(
        session,
        boxes.map { InitialBoxFrame(it.id, it.frame) }
    )
}

private fun sendExpectedBoxFrames(session: WebSocketSession, frames: List<InitialBoxFrame>, flushNow: Boolean = false) {
    val message = Message("expected-box-count").payload(
        Expected_box_count(
            count = frames.size,
            frames = frames
        )
    )
    if (flushNow) {
        val encoded = Json.encodeToString(message)
        runBlocking {
            session.send(Frame.Text(encoded))
        }
    } else {
        _send(session, message)
    }
}

private fun sendDocumentLoadStatus(
    session: WebSocketSession,
    phase: String,
    message: String = "",
    count: Int = -1,
    completed: Int = -1,
    terminal: Boolean = false
) {
    _send(
        session,
        Message("document-load-status").payload(
            DocumentLoadStatus(
                phase = phase,
                message = message,
                count = count,
                completed = completed,
                terminal = terminal
            )
        )
    )
}

internal fun activeRunningStrands(box: Box): Map<String, Int> {
    val hasActiveJobs = box.jobs.any { !it.isCancelled && it.isActive }
    if (!hasActiveJobs) return emptyMap()
    return box.runGeneration
        .filterValues { it >= 0 }
        .toSortedMap()
}

private fun idsFor(boxes: Collection<Box>): List<String> =
    boxes
        .filter { !it.getPropertyRaw("_tombstone").isTrue() }
        .map { it.id }
        .sorted()

internal fun snapshotFor(box: Box): AgentBoxSnapshot {
    val nestedIn = box.nestedIn?.takeIf { !it.getPropertyRaw("_tombstone").isTrue() }?.id
    return AgentBoxSnapshot(
        uid = box.id,
        name = box.name,
        frame = box.frame,
        runningStrands = activeRunningStrands(box),
        code = box.getPropertyRaw("code") as? String,
        preamble = box.getPropertyRaw("preamble") as? String,
        fragment = box.getPropertyRaw("fragment") as? String,
        vertex = box.getPropertyRaw("vertex") as? String,
        vertex_fragment = box.getPropertyRaw("vertex_fragment") as? String,
        fragment_s = box.getPropertyRaw("fragment_s") as? String,
        vertex_s = box.getPropertyRaw("vertex_s") as? String,
        compute = box.getPropertyRaw("compute") as? String,
        compute_s = box.getPropertyRaw("compute_s") as? String,
        mesh = box.getPropertyRaw("mesh") as? String,
        mesh_s = box.getPropertyRaw("mesh_s") as? String,
        task = box.getPropertyRaw("task") as? String,
        task_s = box.getPropertyRaw("task_s") as? String,
        raygen = box.getPropertyRaw("raygen") as? String,
        raygen_s = box.getPropertyRaw("raygen_s") as? String,
        miss = box.getPropertyRaw("miss") as? String,
        miss_s = box.getPropertyRaw("miss_s") as? String,
        closesthit = box.getPropertyRaw("closesthit") as? String,
        closesthit_s = box.getPropertyRaw("closesthit_s") as? String,
        anyhit = box.getPropertyRaw("anyhit") as? String,
        anyhit_s = box.getPropertyRaw("anyhit_s") as? String,
        intersection = box.getPropertyRaw("intersection") as? String,
        intersection_s = box.getPropertyRaw("intersection_s") as? String,
        callable = box.getPropertyRaw("callable") as? String,
        callable_s = box.getPropertyRaw("callable_s") as? String,
        customization = box.getPropertyRaw("customization") as? String,
        metadata = box.getPropertyRaw("metadata") as? String,
        notes = box.getPropertyRaw("notes") as? String,
        code_language = box.getPropertyRaw("code_language") as? String,
        default_property = (box.getPropertyRaw("default_property") as? String)?.takeIf { it.isNotBlank() },
        autorun = box.getPropertyRaw("autorun").isTrue(),
        layers = box.getPropertyRaw("layers") as? String,
        visible = (box.getPropertyRaw("visible") as? Boolean) ?: true,
        offline = (box.getPropertyRaw("offline") as? Boolean) ?: true,
        _tombstone = box.getPropertyRaw("_tombstone").isTrue(),
        children = idsFor(box.children),
        nested = idsFor(box.nested),
        nestedIn = nestedIn
    )
}

internal fun buildAgentSnapshot(info: SessionInformation): AgentDocumentSnapshot {
    val boxes = info.boxes.values
        .sortedWith(compareBy<Box>({ it.name.lowercase() }, { it.id }))
        .map(::snapshotFor)
    return AgentDocumentSnapshot(
        documentName = info.documentName,
        scratch = info.ephemeral,
        sessionKey = info.filename,
        boxes = boxes,
        readOnly = info.readOnly,
        documentExisted = info.documentExisted,
        attachedToLiveDocument = info.attachedToLiveDocument,
        executionVerdicts = true,
        documentUrl = runCatching { buildPlaywrightDocumentUrl(info).replace("user=playwright", "user=agent-page") }.getOrNull()
    )
}

private fun applyAgentProperty(box: Box, property: String, value: JsonElement) {
    if (property == "frame") return
    if (value is JsonPrimitive) {
        when {
            value.isString -> {
                if (property == "name") box.name = value.content
                else box.setPropertyRaw(property, textPropertyValue(box, property, value.content), doResync = true)
                if (Box.ioSeparateProperties.containsKey(property) && box.inside.writesToDisk) {
                    box.inside.markSidecarPending(box.id, property)
                }
            }

            value.booleanOrNull != null -> box.setPropertyRaw(property, value.booleanOrNull!!, doResync = true)
            value.doubleOrNull != null -> box.setPropertyRaw(property, value.doubleOrNull!!, doResync = true)
            value.contentOrNull == null -> {}
        }
    }
}

/**
 * String form of a box property for transcript recording, mirroring the UI `set-string`
 * handler in [Server]: `name` reads from [Box.name], everything else from `getPropertyRaw`.
 */
private fun agentPropertyString(box: Box, property: String): String =
    if (property == "name") box.name else box.getPropertyRaw(property)?.toString().orEmpty()

/**
 * Apply a backdoor property mutation and record it into [OperationTranscript], so
 * backdoor-driven semantic edits land in the canonical transcript exactly like
 * interactive UI edits do (see `set-string` in Server.kt). Structural create/move/connect
 * are intentionally not recorded here — the UI does not record those either; the transcript
 * tracks property edits, moves, and execution, and this closes the property-edit gap.
 */
internal fun applyAgentPropertyRecorded(box: Box, property: String, value: JsonElement, origin: String = "") {
    if (property == "frame") {
        applyAgentProperty(box, property, value)
        return
    }
    val from = agentPropertyString(box, property)
    applyAgentProperty(box, property, value)
    val to = agentPropertyString(box, property)
    OperationTranscript.recordEdit(box, property, from, to, origin)
}

private fun ensureAgentGraphicsContext(info: SessionInformation): Pair<Box, Boolean> {
    val existing = info.root.children.firstOrNull {
        it.name == AGENT_GRAPHICS_CONTEXT_NAME && it.getPropertyRaw("renderer") is Renderer
    }
    val graphicsBox =
        existing ?: box(AGENT_GRAPHICS_CONTEXT_ID, createIfMissing = true, initIfCreated = true, root = info).also {
            it.name = AGENT_GRAPHICS_CONTEXT_NAME
            it.frame = Rect(0.0, 0.0, 120.0, 80.0)
        }

    val renderer = graphicsBox.getPropertyRaw("renderer") as? Renderer ?: Renderer(Window("Field")).also {
        graphicsBox.setPropertyRaw("window", it.window, doResync = true)
        graphicsBox.setPropertyRaw("renderer", it, doResync = true)
    }

    val hasActiveRendererJob = graphicsBox.jobs.any { it.isActive && !it.isCancelled }
    if (!hasActiveRendererJob) {
        val strand = "default"
        val generation = (graphicsBox.runGeneration[strand] ?: -1) + 1
        graphicsBox.runGeneration[strand] = generation
        graphicsBox.currentRunningStates[strand] = RunningState(generation, "graphics-context")
        sendToDocument(graphicsBox, Message("is-running").payload(IsRunning(graphicsBox.id, true, generation, strand, "graphics-context")))
        val epoch = graphicsBox.captureLaunchEpoch()
        val job = inMain {
            try {
                renderer.run()
            } catch (t: Throwable) {
                lprintln("error,agent_backdoor", "graphics context renderer failed: ${t.stackTraceToString()}")
            } finally {
                if (graphicsBox.currentRunningStates[strand]?.watermark == generation) {
                    graphicsBox.currentRunningStates.remove(strand)
                }
                sendToDocument(graphicsBox,
                    Message("is-running").payload(
                        IsRunning(
                            graphicsBox.id,
                            false,
                            generation,
                            strand,
                            "graphics-context"
                        )
                    )
                )
            }
        }
        // The stop fence, not `jobs +=`: a stop landing in between cannot miss the render job.
        graphicsBox.registerLaunchJob(job, epoch)
    }

    needsResync.add(info.root to "children")
    needsResync.add(graphicsBox to "parents")
    needsResync.add(graphicsBox to "actions")
    graphicsBox.resyncAll()
    info.topologyGeneration++
    doResync()

    return graphicsBox to (existing != null)
}

/**
 * Tear down a [Renderer] owned by [box] and its GLFW window(s), releasing the native
 * Vulkan/OpenXR surface and window that the agent graphics-context path otherwise leaks.
 *
 * Cancelling the render coroutine only stops the loop; it never reaches [Renderer.cleanup].
 * This cancels the box's jobs, then schedules the native teardown on the main render thread
 * (so it runs after the render loop has unwound). Returns true if a renderer was disposed.
 *
 * **Dependents stop first.** [Renderer.cleanup] frees every device-owned buffer, including ones a
 * *child* box is still writing from a launched `loop {}`. Freeing them under that loop was a
 * SIGSEGV in `VulkanBuffer.mapAndWrite` on the next runloop tick (reproduced 2/2 on 2026-09-26,
 * via stop-box on the renderer box and via the document's last session detaching). So the boxes
 * that can reach this renderer — [rendererDependents] — are stopped here, and the teardown waits
 * for their jobs to finish, bounded by [RENDERER_TEARDOWN_JOIN_MS], before touching the device.
 * See `dev_docs/renderer_teardown_order.md`.
 *
 * Idempotent: the renderer/window properties are removed up-front, so a second call — e.g.
 * stop-box followed by document detach — finds nothing and does not double-free.
 */
internal fun disposeBoxRenderer(box: Box): Boolean {
    val renderer = box.getPropertyRaw("renderer") as? Renderer ?: return false

    // Stop the render loop; its jobs are cancelled with the dependents' below.
    renderer.running = false

    // Drop the references before scheduling teardown so a concurrent dispose is a no-op.
    box.properties.remove("renderer")
    box.properties.remove("window")

    val stopped = beginRendererTeardown(box) {
        runCatching {
            val before = openWindowsSnapshot().size
            try {
                renderer.cleanup()
            } finally {
                renderer.windows.forEach { it.cleanup() }
            }
            val after = openWindowsSnapshot().size
            lprintln(
                "info,agent_backdoor",
                "disposed renderer for box ${box.id}; openWindows $before -> $after"
            )
        }.onFailure {
            lprintln("warning,agent_backdoor", "graphics context dispose failed: ${it.stackTraceToString()}")
        }
    }
    offerRelaunchOfStoppedDependents(box, stopped)
    return true
}

/**
 * The box action a renderer box carries after its teardown stopped dependents: one command-palette
 * entry (with that box selected) or `field_backdoor.py --command 'action <uid> relaunch-stopped-dependents'`.
 * See [relaunchRendererDependents].
 */
internal const val RELAUNCH_STOPPED_DEPENDENTS_ACTION = "relaunch-stopped-dependents"

/** By renderer box ([openKey]): the dependents its most recent teardown stopped, parents before children. */
private val rendererTeardownStopped = java.util.concurrent.ConcurrentHashMap<String, List<Box>>()

/** The dependents [owner]'s most recent renderer teardown stopped and has not relaunched yet. */
internal fun stoppedByRendererTeardown(owner: Box): List<Box> = rendererTeardownStopped[owner.openKey].orEmpty()

/**
 * Remember what teardown stopped under [owner], and offer to put it back. Stopping a renderer box
 * stops its dependents (they would otherwise write into freed GPU memory), so restarting only
 * the renderer used to strand them. The offer is the [RELAUNCH_STOPPED_DEPENDENTS_ACTION] action
 * on [owner]; a later teardown of the same box replaces it.
 */
internal fun offerRelaunchOfStoppedDependents(owner: Box, stopped: List<Box>) {
    if (stopped.isEmpty()) {
        rendererTeardownStopped.remove(owner.openKey)
        owner.actions.remove(RELAUNCH_STOPPED_DEPENDENTS_ACTION)
        return
    }
    rendererTeardownStopped[owner.openKey] = stopped
    val names = stopped.joinToString { it.name.ifBlank { it.id } }
    owner.actions[RELAUNCH_STOPPED_DEPENDENTS_ACTION] = Action(
        desc = "Relaunch the ${stopped.size} box(es) stopping this renderer stopped",
        detail = "Stopping this renderer also stopped $names. Relaunches this box first if it has no " +
            "renderer, then those boxes, parents before children."
    ) { relaunchRendererDependents(owner) }
    needsResync.add(owner to "actions")
    lprintln(
        "info,agent_backdoor",
        "renderer box ${owner.name.ifBlank { owner.id }}: to start the ${stopped.size} stopped box(es) again, " +
            "run its '$RELAUNCH_STOPPED_DEPENDENTS_ACTION' action (command palette with the box selected, " +
            "or backdoor `action ${owner.id} $RELAUNCH_STOPPED_DEPENDENTS_ACTION`)"
    )
}

/**
 * Launch again the boxes [owner]'s last renderer teardown stopped, in the order they were found
 * (parents before children), preceded by [owner] itself when it holds no renderer, so the
 * children find one. Consumes the record and withdraws the action. Returns the boxes launched.
 */
internal fun relaunchRendererDependents(
    owner: Box,
    launch: (List<Box>) -> Unit = ::launchBoxesInOrder,
): List<Box> {
    val stopped = rendererTeardownStopped.remove(owner.openKey).orEmpty()
    owner.actions.remove(RELAUNCH_STOPPED_DEPENDENTS_ACTION)
    needsResync.add(owner to "actions")
    val batch = buildList<Box> {
        if (owner.getPropertyRaw("renderer") !is Renderer) add(owner)
        stopped.filterTo(this) { it !== owner }
    }
    if (batch.isNotEmpty()) launch(batch)
    lprintln(
        "info,agent_backdoor",
        "relaunched ${batch.size} box(es) for renderer box ${owner.name.ifBlank { owner.id }}: " +
            batch.joinToString { it.name.ifBlank { it.id } }
    )
    return batch
}

/** Launch [boxes] as one ordered batch, the way `launch-batch` does, each on its default property. */
internal fun launchBoxesInOrder(boxes: List<Box>) {
    val reply: (Message) -> Unit = { send(it) }
    val requests = boxes.map { box ->
        val property = (box.getPropertyRaw("default_property") as? String)?.ifBlank { null } ?: "code"
        box to Execute(
            uid = box.id,
            type = "launch",
            line = 0,
            code = box.getPropertyRaw(property) as? String ?: "",
            singleLine = false,
            property = property,
        )
    }
    if (requests.all { it.first.ke is KotlinExecution }) {
        KotlinExecution.launchBatch(requests, reply)
    } else {
        requests.forEach { (box, exec) -> box.ke.launchAll(box, exec, exec.code, exec.strand, reply) }
    }
}

/** How long renderer teardown waits for stopped dependents to unwind before disposing anyway. */
internal const val RENDERER_TEARDOWN_JOIN_MS = 2_000L

/**
 * The boxes that can reach [owner]'s renderer: its transitive children. That is the population
 * `fromContext()` and inherited properties (`prop<Renderer>(renderer)`) search — both walk
 * *up* `parents` — so a box outside it can only hold the renderer through a global or a captured
 * reference, which teardown cannot see.
 */
internal fun rendererDependents(owner: Box): List<Box> {
    val seen = LinkedHashSet<Box>()
    val queue = ArrayDeque(owner.children.toList())
    while (queue.isNotEmpty()) {
        val next = queue.removeFirst()
        if (next === owner || !seen.add(next)) continue
        queue.addAll(next.children.toList())
    }
    return seen.toList()
}

/**
 * The ordering behind [disposeBoxRenderer], without the renderer, so it can be tested with no GPU:
 * stop [owner] and every running [rendererDependents] box *now* (on the caller's thread, the way
 * stop-box does), then on the render thread wait for all their jobs to complete — bounded by
 * [joinTimeoutMs] — and only then run [dispose].
 *
 * The wait suspends rather than blocks: the jobs being cancelled are usually dispatched on the
 * same main runloop that runs [dispose], so blocking it would wait for work that can never run.
 * A dependent that has not finished by the deadline is logged by name and [dispose] runs anyway;
 * device-owned resources then refuse use loudly (see `VulkanBuffer.map`) rather than fault.
 *
 * Returns the dependents it stopped, parents before children, so the caller can offer to launch
 * them again ([offerRelaunchOfStoppedDependents]).
 */
internal fun beginRendererTeardown(
    owner: Box,
    joinTimeoutMs: Long = RENDERER_TEARDOWN_JOIN_MS,
    onRenderThread: (suspend () -> Unit) -> Unit = { block -> inMain { block() } },
    stopBox: (Box) -> Unit = { Server.stop(it, "renderer-teardown") },
    dispose: () -> Unit,
): List<Box> {
    // The same test, and below the same stop, as everywhere else a box is stopped: a dependent whose
    // runs hold render modules on this renderer counts as running even with no job left.
    val dependents = rendererDependents(owner).filter { it.hasSomethingToStop() }
    val pending = (listOf(owner) + dependents).flatMap { b -> b.jobs.toList().map { b to it } }

    // The owner's own jobs (typically `start(renderer::run)`) are cancelled by the same barrier the
    // stop button uses. This cancelled them by hand, which skipped the launch-epoch bump and never
    // drained the owner's stop hooks, so a process or other resource registered there outlived it.
    owner.stopTrackedJobs()

    dependents.forEach { dependent ->
        runCatching { stopBox(dependent) }.onFailure {
            lprintln("warning,agent_backdoor", "stopping ${dependent.id} before renderer teardown threw: $it")
        }
    }
    if (dependents.isNotEmpty()) {
        lprintln(
            "info,agent_backdoor",
            "renderer teardown for box ${owner.id}: stopped ${dependents.size} dependent box(es) first: " +
                dependents.joinToString { it.name.ifBlank { it.id } }
        )
    }

    onRenderThread {
        withTimeoutOrNull(joinTimeoutMs) { pending.forEach { (_, job) -> job.join() } }
        val stragglers = pending.filter { (_, job) -> !job.isCompleted }.map { it.first }.distinct()
        if (stragglers.isNotEmpty()) {
            lprintln(
                "warning,agent_backdoor",
                "renderer teardown for box ${owner.id}: ${stragglers.size} box(es) still running after " +
                    "${joinTimeoutMs} ms, disposing anyway: " + stragglers.joinToString { it.name.ifBlank { it.id } }
            )
        }
        dispose()
    }
    return dependents
}

/**
 * Dispose the agent graphics-context box's renderer for [info], if one exists.
 * Returns the graphics box (if found) and whether a renderer was actually disposed.
 */
private fun disposeAgentGraphicsContext(info: SessionInformation): Pair<Box?, Boolean> {
    val graphicsBox = info.root.children.firstOrNull {
        it.name == AGENT_GRAPHICS_CONTEXT_NAME && it.getPropertyRaw("renderer") is Renderer
    } ?: return null to false

    val disposed = disposeBoxRenderer(graphicsBox)

    needsResync.add(info.root to "children")
    needsResync.add(graphicsBox to "parents")
    needsResync.add(graphicsBox to "actions")
    graphicsBox.resyncAll()
    info.topologyGeneration++
    doResync()

    return graphicsBox to disposed
}

private fun currentJavaExecutable(): String {
    val javaHome = System.getProperty("java.home") ?: error("java.home is not set")
    val executable = if (System.getProperty("os.name").startsWith("Windows", ignoreCase = true)) "java.exe" else "java"
    return File(File(javaHome, "bin"), executable).absolutePath
}

/**
 * The JVM args every `jvm-main` child gets, whatever it is.
 *
 * This is the subprocess mirror of `requiredRunJvmArgs()` in build.gradle.kts, and the two blocks
 * have to stay in step for the same reasons that one is commented: an arg that is load-bearing for
 * the app is load-bearing here too, because the child runs the same code.
 */
private fun requiredAgentJvmArgs(): List<String> {
    val os = (System.getProperty("os.name") ?: "").lowercase()
    val onWindowsOrLinux = os.contains("windows") || os.contains("linux")

    return buildList {
        add("--add-opens=java.base/java.net=ALL-UNNAMED")
        add("--enable-native-access=ALL-UNNAMED")
        // Child smoke JVMs need the same Steam Audio native tree (or explicit library override)
        // as Field itself. The bindings otherwise look for a separate natives resource jar.
        for (property in listOf("steamaudio.library.file", "steamaudio.library.path")) {
            System.getProperty(property)?.takeIf { it.isNotBlank() }?.let { add("-D$property=$it") }
        }
        add("--sun-misc-unsafe-memory-access=allow")
        add("-Dorg.lwjgl.system.stackSize=256")
        add("-Xlog:gc*,safepoint:file=build/gc-safepoint.log:time,uptime,level,tags")
        // Mandatory alongside -XstartOnFirstThread (below), and the reason it is unconditional
        // rather than inside the `if`: it must be a -D on the command line, since AWT reads it once
        // when the first AWT class initialises, and by then a gallery is already drawing.
        //
        // With -XstartOnFirstThread and non-headless AWT, `CFontManager.loadFonts` dispatches to
        // the process's first thread and waits — and a child that opens no window never pumps that
        // run loop, so the first `Font.createGlyphVector` never returns. `Typefaces.warm` refuses
        // to block and throws instead (see its KDoc), which is why the symptom was not a hang but
        // *figures with no text in them*: a caller that treats a missing font as "draw the diagram
        // without labels" produces a plausible, wordless picture and exits 0.
        //
        // Headless AWT keeps the entire font/glyph/raster stack — which afield.graphics.text.typography is
        // built on — and drops only the windowing toolkit, which nothing in Field uses: it renders
        // through GLFW/Vulkan and its UI is Electron. See requiredRunJvmArgs() in build.gradle.kts,
        // which has carried this arg for the app JVM all along.
        add("-Djava.awt.headless=true")
        if (!onWindowsOrLinux) {
            add("-XstartOnFirstThread")
            add("-Dorg.lwjgl.util.Debug=true")
            add("-Dorg.lwjgl.util.DebugLoader=true")
        }
        add("--add-modules")
        add("jdk.incubator.vector")
        codeUseDatabaseArg()?.let(::add)
    }
}

/**
 * Where a `jvm-main` child records the snippets it compiles (`CodeUseTelemetryService`).
 *
 * A smoke entrypoint builds throwaway documents, often `DemoTranscriptExecSmokeTest.freshSession`
 * folders under the temp directory, and a child launched from the user's own Field used to record
 * them in the user's `~/.afield/code-use` database: on 2026-11-20, 709,834 of its 1,042,011 snippets
 * came from `afield-demo-exec-*` folders, and the file had reached 4.1 GB. An explicit
 * `-Dafield.codeUse.path` on this server is passed down; an `AFIELD_CODE_USE_PATH` the server was
 * started with (as `automation_log_environment` in tools/verification_runtime.py sets) reaches the
 * child through its inherited environment, so needs nothing here. Otherwise the child writes under
 * this checkout's `build/field-automation-logs`, where automated servers already keep theirs.
 */
private fun codeUseDatabaseArg(): String? {
    System.getProperty("afield.codeUse.path")?.takeIf { it.isNotBlank() }?.let { return "-Dafield.codeUse.path=$it" }
    if (!System.getenv("AFIELD_CODE_USE_PATH").isNullOrBlank()) return null
    val database = File(app, "build/field-automation-logs/code-use/field-code-use.sqlite")
    return "-Dafield.codeUse.path=${database.absolutePath}"
}

private suspend fun gobbleProcessStream(reader: BufferedReader, sink: StringBuilder) {
    withContext(Dispatchers.IO) {
        reader.useLines { lines ->
            lines.forEach { line ->
                sink.appendLine(line)
            }
        }
    }
}

private suspend fun runCapturedProcess(
    command: List<String>,
    workingDirectory: File,
    timeoutMs: Long,
    charset: Charset = Charsets.UTF_8
): CapturedProcessResult = withContext(Dispatchers.IO) {
    val process = ProcessBuilder(command)
        .directory(workingDirectory)
        .start()

    val stdout = StringBuilder()
    val stderr = StringBuilder()

    coroutineScope {
        val stdoutJob = async(Dispatchers.IO) {
            gobbleProcessStream(process.inputStream.bufferedReader(charset), stdout)
        }
        val stderrJob = async(Dispatchers.IO) {
            gobbleProcessStream(process.errorStream.bufferedReader(charset), stderr)
        }

        val exitCode = withTimeoutOrNull(timeoutMs) {
            kotlinx.coroutines.suspendCancellableCoroutine<Int> { cont ->
                process.onExit().thenAccept { finished ->
                    cont.resume(finished.exitValue())
                }
                cont.invokeOnCancellation {
                    runCatching { process.destroy() }
                }
            }
        }

        val timedOut = exitCode == null
        if (timedOut) {
            runCatching { process.destroy() }
            if (process.isAlive) {
                runCatching { process.destroyForcibly() }
            }
        }

        awaitAll(stdoutJob, stderrJob)

        CapturedProcessResult(
            exitCode = exitCode,
            stdout = stdout.toString(),
            stderr = stderr.toString(),
            timedOut = timedOut
        )
    }
}

private suspend fun runJvmMainViaSubprocess(request: AgentRunJvmMainRequest): AgentRunJvmMainResponse {
    val inherited = System.getProperty("java.class.path")
        ?.takeIf { it.isNotBlank() }
        ?: error("java.class.path is blank")

    // The personal jar is deliberately OFF this server's `java.class.path` — PersonalLayer loads it into a
    // child classloader so it can be swapped without a restart (see PersonalLayer's docs). A subprocess
    // inheriting only `java.class.path` therefore cannot see personal code at all, and a `jvm-main`
    // entrypoint living in src/personal fails with ClassNotFoundException.
    //
    // A one-shot subprocess has nothing to gain from the swappable layer: it runs, it exits. So it gets
    // personal flat on its own `-cp`, which is the whole fix and is why an entrypoint under src/personal
    // is testable at all.
    val classpath = (listOf(inherited) + PersonalLayer.roots.map { it.absolutePath })
        .joinToString(File.pathSeparator)
    val timeoutMs = max(1_000L, (request.timeoutSec * 1000.0).roundToLong())
    val command = buildList {
        add(currentJavaExecutable())
        addAll(requiredAgentJvmArgs())
        add("-cp")
        add(classpath)
        add("afield.tools.automation.AgentJvmMainLauncher")
        add(request.entrypoint)
        addAll(request.args)
    }
    val startedAt = System.nanoTime()
    val result = runCapturedProcess(
        command = command,
        workingDirectory = File(app),
        timeoutMs = timeoutMs
    )
    val durationMs = (System.nanoTime() - startedAt) / 1_000_000L
    val ok = !result.timedOut && result.exitCode == 0
    val message = when {
        result.timedOut -> "Timed out after ${request.timeoutSec}s"
        result.exitCode != null && result.exitCode != 0 -> "Process exited with code ${result.exitCode}"
        else -> null
    }
    return AgentRunJvmMainResponse(
        ok = ok,
        entrypoint = request.entrypoint,
        args = request.args,
        exitCode = result.exitCode,
        stdout = result.stdout,
        stderr = result.stderr,
        durationMs = durationMs,
        timedOut = result.timedOut,
        message = message,
        command = command
    )
}

/**
 * The body of `agent-create-box`: a new box under [info]'s root, named, framed, with [properties]
 * applied through the recorded property path, and resynced to every attached client.
 *
 * Shared with Field's own agent (`NewBoxRequest`), so a box the in-Field agent makes is the same
 * object, persisted the same way, as one the backdoor makes. [initKi] exists for tests, which have
 * no Kotlin REPL to build.
 */
internal fun createAgentBox(
    info: SessionInformation,
    name: String,
    frame: Rect,
    properties: Map<String, JsonElement>,
    initKi: Boolean = true,
): Box {
    val uid = UUID.randomUUID().toString()
    val created = box(uid, createIfMissing = true, initIfCreated = initKi, root = info)

    created.name = name
    created.frame = frame
    properties.forEach { (property, value) ->
        applyAgentPropertyRecorded(created, property, value)
    }

    needsResync.add(info.root to "children")
    needsResync.add(created to "parents")
    needsResync.add(info.root to "actions")
    needsResync.add(created to "actions")
    created.resyncAll()
    info.topologyGeneration++
    doResync()
    return created
}

@RunsAt(installHandlers)
fun installAgentBackdoorHandlers() {
    handlers["agent-open-document"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<AgentOpenDocument>(message.payload!!)
        val info = attachDocumentSession(
            session = thisSession.get(),
            documentName = request.documentName,
            username = request.username,
            scratch = request.scratch,
            agentManaged = true,
            readOnly = request.readOnly
        )
        if (request.keepRunning && !info.ephemeral) info.keepRunningWhenDetached = true
        reply(Message("agent-open-document").payload(buildAgentSnapshot(info)))
        Handled.yes
    })

    handlers["agent-snapshot"] = mutableSetOf({ _, reply ->
        val info = thisSessionInfo.get()
        reply(Message("agent-snapshot").payload(buildAgentSnapshot(info)))
        Handled.yes
    })

    // What each box still holds after whatever the caller just did: jobs, running strands, stop hooks
    // and every lifecycle-ledger ownership (audio patches, feeders, control callbacks, Runloop hooks,
    // render modules), plus whether its engine is live. `uid` narrows it to one box; without it,
    // every box of the attached document.
    handlers["agent-lifecycle-census"] = mutableSetOf({ message, reply ->
        val info = thisSessionInfo.get()
        val uid = (message.payload as? kotlinx.serialization.json.JsonObject)?.get("uid")
            ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull }
            ?.takeIf { it.isNotBlank() }
        val boxes = if (uid != null) listOfNotNull(info.boxes[uid]) else info.boxes.values.toList()
        val census = lifecycleCensus(boxes)
        val payload = kotlinx.serialization.json.JsonObject(
            census + mapOf(
                "requestedUid" to kotlinx.serialization.json.JsonPrimitive(uid),
                "found" to kotlinx.serialization.json.JsonPrimitive(uid == null || boxes.isNotEmpty()),
            )
        )
        reply(Message("agent-lifecycle-census").payload(payload))
        Handled.yes
    })

    // Why box `uid` resolves `name` (or a value of `type`) where it does: ContextResolution.explain —
    // mechanism, supplier, path, match kind, shadowed and competing candidates, and the sourced
    // preamble line that declared the name. Reads; runs nothing.
    handlers["agent-why"] = mutableSetOf({ message, reply ->
        val info = thisSessionInfo.get()
        val request = message.payload as? kotlinx.serialization.json.JsonObject
        fun field(key: String) = request?.get(key)
            ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull }
            ?.takeIf { it.isNotBlank() }
        val uid = field("uid")
        val box = uid?.let { info.boxes[it] }
        fun failure(why: String) = kotlinx.serialization.json.JsonObject(mapOf(
            "error" to kotlinx.serialization.json.JsonPrimitive(why),
            "found" to kotlinx.serialization.json.JsonPrimitive(false),
        ))
        val payload = when {
            box == null -> failure("no box $uid in the attached document")
            field("name") == null && field("type") == null -> failure("why needs a name or a type")
            else -> runCatching { ContextResolution.explain(box, field("name"), field("type")).json }
                .getOrElse { failure(it.message ?: it.toString()) }
        }
        reply(Message("agent-why").payload(payload))
        Handled.yes
    })

    // Provider-neutral ai4 tool surface (Tier-1: Macro*/SemanticRetrieval*/agent memory).
    // Reuses the same ToolRegistry the OpenAI harness uses; gates hide any tool whose
    // provider is not wired for the backdoor context. Surfaced over MCP by field_mcp.py.
    handlers["agent-ai-tools-list"] = mutableSetOf({ message, reply ->
        val info = thisSessionInfo.get()
        val payload = message.payload as? kotlinx.serialization.json.JsonObject
        val focusBox = payload?.get("focusBox")
            ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull }
        // `suspendable` lists what the box chat's general turn is offered: the tools that end the turn to
        // wait. Listing only — agent-ai-tool-call never suspends, so those tools stay uncallable here.
        val suspendable = (payload?.get("suspendable") as? kotlinx.serialization.json.JsonPrimitive)?.booleanOrNull == true
        val ctx = Ai4BackdoorTools.buildContext(info, focusBox).copy(suspendable = suspendable)
        val tools = Ai4BackdoorTools.registry.describe(ctx, afield.ai.tools.ToolFace.MCP)
        reply(Message("agent-ai-tools-list").payload(AgentAiToolsListResponse(tools = tools)))
        Handled.yes
    })

    handlers["agent-ai-tool-call"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<AgentAiToolCallRequest>(message.payload!!)
        val session = thisSession.get()
        val info = thisSessionInfo.get()
        // Tools may run a transcript or hit an index; run off the socket thread with
        // the session thread-locals rebound (mirrors the macro-transcript-command path).
        agentBackdoorScope.launch {
            thisSession.set(session)
            thisSessionInfo.set(info)
            try {
                val ctx = Ai4BackdoorTools.buildContext(info, request.focusBox)
                val argsJson = request.arguments?.toString() ?: "{}"
                val result = Ai4BackdoorTools.registry.executeByName(ctx, request.name, argsJson, afield.ai.tools.CallOrigin.BACKDOOR)
                val resultJson = Json.parseToJsonElement(aiToolMapper.writeValueAsString(result))
                reply(
                    Message("agent-ai-tool-call").payload(
                        AgentAiToolCallResponse(name = request.name, ok = true, result = resultJson,
                            images = afield.ai.tools.imagesForModel(result)
                                .take(8).map { AgentToolImage(it.dataUrl, it.caption) })
                    )
                )
            } catch (t: Throwable) {
                lprintln("error,agent-backdoor", "ai tool '${request.name}' failed: ${t.message}")
                lprintln("error,agent-backdoor", t.stackTraceToString())
                reply(
                    Message("agent-ai-tool-call").payload(
                        AgentAiToolCallResponse(
                            name = request.name,
                            ok = false,
                            error = t.message ?: t.javaClass.simpleName
                        )
                    )
                )
            } finally {
                thisSession.remove()
                thisSessionInfo.remove()
            }
        }
        Handled.yes
    })

    // Hand a whole task to Field's own agent, in this session's document, and reply with its
    // AgentTaskResult. Runs off the socket thread: the turn blocks on the model and on box verdicts.
    handlers["agent-task"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<afield.ai.agent.AgentTaskRequest>(message.payload!!)
        val info: SessionInformation? = thisSessionInfo.get()
        agentBackdoorScope.launch {
            // No document on this socket: say so rather than let the coroutine die and the client time out.
            val result = if (info == null) afield.ai.agent.AgentTaskResult(
                taskId = request.taskId, goal = request.goal, mode = request.mode, provider = "", model = "",
                verdict = "error", checks = emptyList(), toolCalls = emptyList(), finalText = "", rounds = 0,
                maxToolRounds = request.maxToolRounds, hitToolRoundCap = false, elapsedMs = 0, documentName = "",
                error = "This connection has no open document. Open one (agent-open-document) before agent-task."
            ) else afield.ai.agent.AgentTaskRunner.run(request, info)
            reply(Message("agent-task").payload(result))
        }
        Handled.yes
    })

    // The eval suite, one task per fresh headless scratch document (task box names are fixed).
    handlers["agent-eval"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<afield.ai.agent.AgentEvalRequest>(message.payload!!)
        agentBackdoorScope.launch {
            val report = runCatching {
                runAgentEvalHeadless(request)
            }.getOrElse { t ->
                afield.ai.agent.AgentEvalReport(request.mode, "", request.model, 0, 0, emptyList(), 0, null, null,
                    error = "${t.javaClass.simpleName}: ${t.message}")
            }
            reply(Message("agent-eval").payload(report))
        }
        Handled.yes
    })

    // Does AI4's memory help? Scenarios of fresh sessions under each memory arm (afield.ai.agent.MemoryEval).
    handlers["memory-eval"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<afield.ai.agent.MemoryEvalRequest>(message.payload!!)
        agentBackdoorScope.launch {
            val report = runCatching {
                afield.ai.agent.MemoryEval.run(request, { task -> runAgentTaskHeadless(task) }, {
                    if (request.mode == "live") afield.ai.models.createIdeBridge()
                    else afield.ai.models.ScriptedLlmBridge(listOf(afield.ai.models.ScriptedLlmBridge.Step.Final("scripted run: no dream")), "scripted-dream")
                })
            }.getOrElse { t ->
                afield.ai.agent.MemoryEvalReport(request.mode, request.model, request.dir, emptyMap(), emptyMap(), emptyList(), emptyList(), 0,
                    error = "${t.javaClass.simpleName}: ${t.message}")
            }
            reply(Message("memory-eval").payload(report))
        }
        Handled.yes
    })

    handlers["agent-set-property"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<AgentSetPropertyRequest>(message.payload!!)
        val info = thisSessionInfo.get()
        val target = info.boxes[request.uid]
        if (target == null) {
            reply(
                Message("agent-set-property").payload(
                    AgentSetPropertyResponse(
                        ok = false, uid = request.uid, property = request.property,
                        message = "No box '${request.uid}' in ${info.documentName}."
                    )
                )
            )
            return@mutableSetOf Handled.yes
        }
        // Direct set (string), reusing the create-box property path: handles sidecar
        // persistence for ioSeparateProperties like `notes` (written as a .md sidecar).
        // Records the edit into OperationTranscript, mirroring the UI set-string handler.
        applyAgentPropertyRecorded(target, request.property, JsonPrimitive(request.value))
        needsResync.add(target to request.property)
        doResync()
        reply(
            Message("agent-set-property").payload(
                AgentSetPropertyResponse(
                    ok = true, uid = request.uid, property = request.property,
                    message = "Set ${request.property} on ${target.name.ifBlank { request.uid }} (${request.value.length} chars)."
                )
            )
        )
        Handled.yes
    })

    handlers["agent-get-property"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<AgentGetPropertyRequest>(message.payload!!)
        val info = thisSessionInfo.get()
        val target = info.boxes[request.uid]
        val response = if (target == null) {
            AgentGetPropertyResponse(
                ok = false, uid = request.uid, property = request.property,
                message = "No box '${request.uid}' in ${info.documentName}."
            )
        } else {
            val raw = if (request.property == "name") target.name else target.getPropertyRaw(request.property)
            if (raw is String) {
                AgentGetPropertyResponse(
                    ok = true, uid = request.uid, property = request.property, value = raw
                )
            } else {
                AgentGetPropertyResponse(
                    ok = false, uid = request.uid, property = request.property,
                    message = "${target.name.ifBlank { request.uid }} has no string property '${request.property}'."
                )
            }
        }
        reply(Message("agent-get-property").payload(response))
        Handled.yes
    })

    // Write the open document now, as the autosave loop would, whether or not it thinks anything is pending.
    // The loop saves only after a sidecar property changes; `tools/field_kit.py` sets plain properties too.
    handlers["agent-save-document"] = mutableSetOf({ _, reply ->
        val info = thisSessionInfo.get()
        val response = if (!info.writesToDisk) {
            AgentSaveDocumentResponse(false, info.documentName, info.filename,
                "${info.documentName} is ${if (info.readOnly) "read-only" else "a scratch document"}; nothing was written.")
        } else try {
            val pending = info.pendingSidecarSnapshot()
            SavingContext().save(info.filename, info.boxes.values.toMutableSet().apply { add(info.root) }, inline = true,
                onComplete = { info.clearSavedSidecars(pending) })
            AgentSaveDocumentResponse(true, info.documentName, info.filename, "Saved ${info.documentName}.")
        } catch (e: Exception) {
            AgentSaveDocumentResponse(false, info.documentName, info.filename, "Could not save ${info.documentName}: ${e.message}")
        }
        reply(Message("agent-save-document").payload(response))
        Handled.yes
    })

    handlers["agent-create-box"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<AgentCreateBox>(message.payload!!)
        val info = thisSessionInfo.get()
        val created = createAgentBox(info, request.name, request.frame, request.properties)

        reply(
            Message("agent-create-box").payload(
                AgentCreateBoxResponse(
                    documentName = info.documentName,
                    scratch = info.ephemeral,
                    box = snapshotFor(created)
                )
            )
        )
        Handled.yes
    })

    handlers["agent-wait-frames"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<AgentWaitFramesRequest>(message.payload!!)
        val frames = request.frames.coerceAtLeast(0L)
        val startFrame = Runloop.runLoop.frame
        val targetFrame = startFrame + frames
        agentBackdoorScope.launch {
            val timedOut = withTimeoutOrNull((request.timeoutSec * 1000.0).roundToLong().coerceAtLeast(1L)) {
                while (Runloop.runLoop.frame < targetFrame) {
                    delay(1)
                }
                false
            } ?: true
            val endFrame = Runloop.runLoop.frame
            reply(
                Message("agent-wait-frames").payload(
                    AgentWaitFramesResponse(
                        ok = !timedOut,
                        requestedFrames = frames,
                        startFrame = startFrame,
                        endFrame = endFrame,
                        elapsedFrames = (endFrame - startFrame).coerceAtLeast(0L),
                        timedOut = timedOut,
                        message = if (timedOut) "Timed out waiting for $frames Runloop frames" else ""
                    )
                )
            )
        }
        Handled.yes
    })

    handlers["agent-ensure-graphics-context"] = mutableSetOf({ _, reply ->
        val info = thisSessionInfo.get()
        inMain {
            val response = runCatching {
                val (graphicsBox, reused) = ensureAgentGraphicsContext(info)
                AgentGraphicsContextResponse(
                    ok = true,
                    documentName = info.documentName,
                    scratch = info.ephemeral,
                    box = snapshotFor(graphicsBox),
                    reused = reused
                )
            }.getOrElse { throwable ->
                lprintln("warning,agent_backdoor", "graphics context setup failed: ${throwable.message}")
                val fallback = info.root
                AgentGraphicsContextResponse(
                    ok = false,
                    error = throwable.message ?: throwable::class.simpleName ?: "Unknown graphics context error",
                    documentName = info.documentName,
                    scratch = info.ephemeral,
                    box = snapshotFor(fallback),
                    reused = false
                )
            }
            reply(Message("agent-ensure-graphics-context").payload(response))
        }
        Handled.yes
    })

    handlers["agent-dispose-graphics-context"] = mutableSetOf({ _, reply ->
        val info = thisSessionInfo.get()
        inMain {
            val response = runCatching {
                val (graphicsBox, disposed) = disposeAgentGraphicsContext(info)
                AgentGraphicsContextResponse(
                    ok = true,
                    documentName = info.documentName,
                    scratch = info.ephemeral,
                    box = snapshotFor(graphicsBox ?: info.root),
                    reused = disposed
                )
            }.getOrElse { throwable ->
                lprintln("warning,agent_backdoor", "graphics context dispose failed: ${throwable.message}")
                AgentGraphicsContextResponse(
                    ok = false,
                    error = throwable.message ?: throwable::class.simpleName ?: "Unknown graphics context error",
                    documentName = info.documentName,
                    scratch = info.ephemeral,
                    box = snapshotFor(info.root),
                    reused = false
                )
            }
            reply(Message("agent-dispose-graphics-context").payload(response))
        }
        Handled.yes
    })

    handlers["agent-open-playwright"] = mutableSetOf({ message, reply ->
        val info = thisSessionInfo.get()
        val electron = (message.payload as? JsonObject)?.get("electron")?.jsonPrimitive?.booleanOrNull == true
        playwrightScope.launch {
            playwrightUsesElectron = electron
            val response = runCatching {
                ensurePlaywrightForSession(info)
            }.getOrElse { throwable ->
                lprintln(
                    "warning,agent_backdoor",
                    "playwright open failed for ${info.documentName}: ${throwable.message}"
                )
                AgentOpenPlaywrightResponse(
                    ok = false,
                    error = throwable.message ?: throwable::class.simpleName ?: "Unknown Playwright error",
                    documentName = info.documentName,
                    scratch = info.ephemeral,
                    sessionKey = info.filename,
                    url = buildPlaywrightDocumentUrl(info),
                    ready = false
                )
            }
            reply(Message("agent-open-playwright").payload(response))
        }
        Handled.yes
    })

    handlers["agent-open-editor"] = mutableSetOf({ message, reply ->
        val info = thisSessionInfo.get()
        val request = Json.decodeFromJsonElement<AgentOpenEditorRequest>(message.payload!!)
        playwrightScope.launch {
            val response = runCatching {
                ensurePlaywrightForSessionIfNeeded(info)
                openEditorForCapture(info, request)
            }.getOrElse { throwable ->
                lprintln("warning,agent_backdoor", "editor open failed for ${request.uid}: ${throwable.message}")
                AgentOpenEditorResponse(
                    ok = false,
                    uid = request.uid,
                    property = request.property,
                    documentName = info.documentName,
                    scratch = info.ephemeral,
                    sessionKey = info.filename,
                    message = throwable.message ?: throwable::class.simpleName ?: "Unknown editor open error"
                )
            }
            reply(Message("agent-open-editor").payload(response))
        }
        Handled.yes
    })

    handlers["agent-playwright-input"] = mutableSetOf({ message, reply ->
        val info = thisSessionInfo.get()
        val request = Json.decodeFromJsonElement<AgentPlaywrightInputRequest>(message.payload!!)
        playwrightScope.launch {
            val response = runCatching {
                val currentPage = globalPlaywriteContext?.takeIf { !it.isClosed() }
                if (currentPage == null) {
                    ensurePlaywrightForSessionIfNeeded(info)
                }
                performPlaywrightInput(info, request)
            }.getOrElse { throwable ->
                lprintln(
                    "warning,agent_backdoor",
                    "playwright input failed for ${request.action}: ${throwable.message}"
                )
                AgentPlaywrightInputResponse(
                    ok = false,
                    action = request.action,
                    key = request.key,
                    uid = request.uid,
                    documentName = info.documentName,
                    scratch = info.ephemeral,
                    sessionKey = info.filename,
                    message = throwable.message ?: throwable::class.simpleName ?: "Unknown Playwright input error"
                )
            }
            reply(Message("agent-playwright-input").payload(response))
        }
        Handled.yes
    })

    handlers["agent-run-jvm-main"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<AgentRunJvmMainRequest>(message.payload!!)
        agentBackdoorScope.launch {
            val response = runCatching {
                runJvmMainViaSubprocess(request)
            }.getOrElse { throwable ->
                lprintln(
                    "warning,agent_backdoor",
                    "jvm-main run failed for ${request.entrypoint}: ${throwable.message}"
                )
                AgentRunJvmMainResponse(
                    ok = false,
                    entrypoint = request.entrypoint,
                    args = request.args,
                    stdout = "",
                    stderr = "",
                    durationMs = 0,
                    timedOut = false,
                    message = throwable.message ?: throwable::class.simpleName ?: "Unknown jvm-main error"
                )
            }
            reply(Message("agent-run-jvm-main").payload(response))
        }
        Handled.yes
    })

    handlers["agent-window-screenshot"] = mutableSetOf({ message, reply ->
        val info = thisSessionInfo.get()
        val request = Json.decodeFromJsonElement<AgentWindowScreenshot>(message.payload!!)
        playwrightScope.launch {
            val kind = if (request.editorOnly) "editor" else "window"
            val response = runCatching {
                ensurePlaywrightForSessionIfNeeded(info)
                captureWindowScreenshot(info, request)
            }.getOrElse { throwable ->
                lprintln("warning,agent_backdoor", "window screenshot failed for ${request.path}: ${throwable.message}")
                AgentScreenshotResponse(
                    ok = false,
                    kind = kind,
                    path = request.path,
                    uid = request.uid,
                    documentName = info.documentName,
                    scratch = info.ephemeral,
                    sessionKey = info.filename,
                    message = throwable.message ?: throwable::class.simpleName ?: "Unknown screenshot error"
                )
            }
            reply(Message("agent-window-screenshot").payload(response))
        }
        Handled.yes
    })

    handlers["agent-box-screenshot"] = mutableSetOf({ message, reply ->
        val info = thisSessionInfo.get()
        val request = Json.decodeFromJsonElement<AgentBoxScreenshot>(message.payload!!)
        playwrightScope.launch {
            val response = runCatching {
                ensurePlaywrightForSessionIfNeeded(info)
                captureBoxScreenshot(info, request)
            }.getOrElse { throwable ->
                lprintln("warning,agent_backdoor", "box screenshot failed for ${request.uid}: ${throwable.message}")
                AgentScreenshotResponse(
                    ok = false,
                    kind = "box",
                    path = request.path,
                    uid = request.uid,
                    documentName = info.documentName,
                    scratch = info.ephemeral,
                    sessionKey = info.filename,
                    message = throwable.message ?: throwable::class.simpleName ?: "Unknown screenshot error"
                )
            }
            reply(Message("agent-box-screenshot").payload(response))
        }
        Handled.yes
    })

    // The native window filmed by direct swapchain copies and encoded to MP4.
    handlers["agent-native-window-record"] = mutableSetOf({ message, reply ->
        val info = thisSessionInfo.get()
        val request = Json.decodeFromJsonElement<AgentNativeWindowRecord>(message.payload!!)
        val target = runCatching { nativeCaptureWindow(info, request.uid) }
        agentBackdoorScope.launch {
            val response = runCatching {
                val window = target.getOrThrow()
                File(request.path).parentFile?.mkdirs()
                window.recordDirect(request.durationSec.toDouble(), request.path, width = request.width ?: 1280, crf = request.crf)
                AgentScreenshotResponse(ok = true, kind = "native-window-video", path = request.path, uid = request.uid,
                    documentName = info.documentName, scratch = info.ephemeral, sessionKey = info.filename, message = "")
            }.getOrElse { throwable ->
                lprintln("warning,agent_backdoor", "native window recording failed for ${request.path}: ${throwable.message}")
                AgentScreenshotResponse(ok = false, kind = "native-window-video", path = request.path, uid = request.uid,
                    documentName = info.documentName, scratch = info.ephemeral, sessionKey = info.filename,
                    message = throwable.message ?: throwable::class.simpleName ?: "native window recording failed",
                    terminal = throwable is NativeCaptureTargetException)
            }
            reply(Message("agent-native-window-record").payload(response))
        }
        Handled.yes
    })

    handlers["agent-native-window-screenshot"] = mutableSetOf({ message, reply ->
        val info = thisSessionInfo.get()
        val request = Json.decodeFromJsonElement<AgentNativeWindowScreenshot>(message.payload!!)
        // Resolve before handing work to the IO scope, while we have the document context.
        val target = runCatching { nativeCaptureWindow(info, request.uid, request.windowTitle) }
        agentBackdoorScope.launch {
            val response = runCatching {
                val window = target.getOrThrow()
                File(request.path).parentFile?.mkdirs()
                window.raiseAndScreenshot(request.waitFrames, request.path, captureTimeoutMs = request.captureTimeoutMs)
                request.crop?.let { cropCapturedImage(request.path, it) }
                AgentScreenshotResponse(
                    ok = true,
                    kind = "native-window",
                    path = request.path,
                    uid = request.uid,
                    documentName = info.documentName,
                    scratch = info.ephemeral,
                    sessionKey = info.filename,
                    message = ""
                )
            }.getOrElse { throwable ->
                lprintln(
                    "warning,agent_backdoor",
                    "native window screenshot failed for ${request.path}: ${throwable.message}"
                )
                AgentScreenshotResponse(
                    ok = false,
                    kind = "native-window",
                    path = request.path,
                    uid = request.uid,
                    documentName = info.documentName,
                    scratch = info.ephemeral,
                    sessionKey = info.filename,
                    message = throwable.message ?: throwable::class.simpleName
                    ?: "Unknown native window screenshot error",
                    terminal = throwable is afield.graphics.vulkan.NativeWindowCaptureStalledException ||
                        throwable is NativeCaptureTargetException
                )
            }
            reply(Message("agent-native-window-screenshot").payload(response))
        }
        Handled.yes
    })

    handlers["agent-window-video"] = mutableSetOf({ message, reply ->
        val info = thisSessionInfo.get()
        val request = Json.decodeFromJsonElement<AgentWindowVideo>(message.payload!!)
        playwrightScope.launch {
            val kind = if (request.editorOnly) "editor" else "window"
            val response = runCatching {
                ensurePlaywrightForSessionIfNeeded(info)
                captureWindowVideo(info, request)
            }.getOrElse { throwable ->
                lprintln("warning,agent_backdoor", "window video failed for ${request.path}: ${throwable.message}")
                AgentVideoResponse(
                    ok = false,
                    kind = kind,
                    path = request.path,
                    uid = request.uid,
                    documentName = info.documentName,
                    scratch = info.ephemeral,
                    sessionKey = info.filename,
                    message = throwable.message ?: throwable::class.simpleName ?: "Unknown video error"
                )
            }
            reply(Message("agent-window-video").payload(response))
        }
        Handled.yes
    })

    // A canvas flight through the document's bookmarks: live in every window on it, or filmed to an
    // MP4 frame by frame in the capture page (afield.tools.docs.recordCanvasFlight).
    handlers["agent-canvas-flight"] = mutableSetOf({ message, reply ->
        val info = thisSessionInfo.get()
        val request = Json.decodeFromJsonElement<afield.app.protocol.AgentCanvasFlight>(message.payload!!)
        playwrightScope.launch {
            val response = runCatching {
                if (request.path == null) playCanvasFlight(info, request.spec)
                else afield.tools.docs.recordCanvasFlight(info, request)
            }.getOrElse { throwable ->
                lprintln("warning,agent_backdoor", "canvas flight failed: ${throwable.message}")
                afield.app.protocol.AgentCanvasFlightResponse(
                    ok = false, documentName = info.documentName, sessionKey = info.filename, path = request.path,
                    message = throwable.message ?: throwable::class.simpleName ?: "Unknown canvas flight error"
                )
            }
            reply(Message("agent-canvas-flight").payload(response))
        }
        Handled.yes
    })

    // Any web page filmed frame by frame in a capture context of its own (afield.tools.docs.filmPage).
    // With a timeline it films the requesting session's document (`@session`), and reports each frame as it goes.
    handlers["agent-film-page"] = mutableSetOf({ message, reply ->
        val request = Json.decodeFromJsonElement<afield.app.protocol.AgentPageFilm>(message.payload!!)
        val info = thisSessionInfo.get()
        playwrightScope.launch {
            val progress: (afield.app.protocol.AgentProgress) -> Unit = { p -> reply(Message("agent-progress").payload(p)) }
            val response = runCatching { afield.tools.docs.filmPage(request, info, progress) }.getOrElse { throwable ->
                afield.app.protocol.AgentPageFilmResponse(ok = false, url = request.url, path = request.path,
                    message = throwable.message ?: throwable::class.simpleName ?: "page film failed")
            }
            reply(Message("agent-film-page").payload(response))
        }
        Handled.yes
    })

    handlers["agent-box-video"] = mutableSetOf({ message, reply ->
        val info = thisSessionInfo.get()
        val request = Json.decodeFromJsonElement<AgentBoxVideo>(message.payload!!)
        playwrightScope.launch {
            val response = runCatching {
                ensurePlaywrightForSessionIfNeeded(info)
                captureBoxVideo(info, request)
            }.getOrElse { throwable ->
                lprintln("warning,agent_backdoor", "box video failed for ${request.uid}: ${throwable.message}")
                AgentVideoResponse(
                    ok = false,
                    kind = "box",
                    path = request.path,
                    uid = request.uid,
                    documentName = info.documentName,
                    scratch = info.ephemeral,
                    sessionKey = info.filename,
                    message = throwable.message ?: throwable::class.simpleName ?: "Unknown video error"
                )
            }
            reply(Message("agent-box-video").payload(response))
        }
        Handled.yes
    })
}

/** Launch a kit starting point's roles the first time its copy opens ([afield.document.workspace.KitFirstOpen]). */
@OptIn(kotlinx.coroutines.DelicateCoroutinesApi::class)
internal fun installKitFirstOpen() {
    documentReadyHooks += { info ->
        val packageMarker = java.io.File(info.filename, afield.document.workspace.KitInstances.FIRST_OPEN)
        val roles = if (java.io.File(info.filename, afield.document.workspace.KitInstances.RECORD).isFile) {
            val ordered = afield.document.workspace.KitRuntime.launchBoxes(info).orEmpty()
            packageMarker.delete()
            java.io.File(info.filename, afield.document.workspace.KitFirstOpen.MARKER).delete()
            ordered
        } else afield.document.workspace.KitFirstOpen.rolesToLaunch(java.io.File(info.filename), info.boxes.values)
        if (roles.isNotEmpty()) kotlinx.coroutines.GlobalScope.launch {
            // As autorun does: wait for the boxes to come online first.
            var attempts = 0
            while (roles.any { it.offline } && attempts < 100) {
                kotlinx.coroutines.delay(100)
                attempts++
            }
            lprintln("info,kits", "first open of ${info.documentName}: launching kit roles " + roles.joinToString { it.name.ifBlank { it.id } })
            launchBoxesInOrder(roles)
        }
    }
}

/**
 * Flies [spec] live in every window open on [info]'s document, and answers at once with how long it
 * will take. A bookmark the document lacks is refused here rather than in each window.
 */
internal fun playCanvasFlight(info: SessionInformation, spec: afield.app.canvas.CanvasFlightSpec): afield.app.protocol.AgentCanvasFlightResponse {
    afield.tools.docs.canvasFlightProblem(info, spec)?.let {
        return afield.app.protocol.AgentCanvasFlightResponse(ok = false, documentName = info.documentName, sessionKey = info.filename, message = it)
    }
    val message = Message("canvas-flight").payload(spec)
    info.sessions.forEach { _send(it, message) }
    return afield.app.protocol.AgentCanvasFlightResponse(
        ok = info.sessions.isNotEmpty(), documentName = info.documentName, sessionKey = info.filename,
        durationSec = afield.app.canvas.CanvasFlightTimeline(spec).duration,
        message = if (info.sessions.isEmpty()) "No window is open on ${info.documentName}" else "Flying in ${info.sessions.size} window(s)"
    )
}
