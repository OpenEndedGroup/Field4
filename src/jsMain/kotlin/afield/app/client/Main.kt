@file:OptIn(ExperimentalJsExport::class, ExperimentalUuidApi::class)

package afield.app.client

import afield.app.protocol.GoJobs
import afield.app.protocol.StopPending

import afield.ai.conversation.images
import afield.app.canvas.animate
import afield.app.canvas.circle

import afield.app.canvas.CanvasCamera
import afield.app.canvas.CanvasPane
import afield.app.canvas.CanvasSplitPreview
import afield.app.canvas.Point
import afield.app.canvas.BoxLayout
import afield.app.canvas.boxSnappingSystem
import afield.app.canvas.registerBoxLayoutActions
import afield.app.canvas.drawingLayerViewportChanged
import afield.app.canvas.initializeBookmarkSystem
import afield.app.canvas.initializeDependencyLayer
import afield.app.canvas.initializeDrawingLayer
import afield.app.canvas.invoke
import afield.app.canvas.loadBookmarks
import afield.app.canvas.onRemoteDrawingScene
import afield.app.canvas.path
import afield.app.canvas.refreshLayersPanel
import afield.app.canvas.registerLayersPanelAction
import afield.app.editor.Keybindings
import afield.app.editor.ReadOnlyMode
import afield.app.editor.acknowledgeOutputRendered
import afield.app.editor.monacoFindLanguageForPropertyName
import afield.app.editor.monacoLaunchBatch
import afield.app.editor.monacoPropertyNames
import afield.app.editor.monacoRenderPropertyOverlay
import afield.app.editor.monacoRunOscEditorCommand
import afield.app.editor.notifyEmbeddedEditorOfRemoteUpdate
import afield.app.editor.notifyPotentialEditedPropertyHasBeenRemoteUpdated
import afield.app.editor.notifyPotentialEditedPropertyHasEditorStateRemoteUpdated
import afield.app.editor.notifyPotentialEditedPropertyHasHadLanguageChanged
import afield.app.editor.routeMonacoOutput
import afield.app.editor.shouldAutoDisplayEditor
import afield.app.notifications.notify
import afield.app.protocol.Action_Desc
import afield.app.protocol.AiChatAppend
import afield.app.protocol.ActorArc
import afield.app.protocol.BoxScreenshotRequest
import afield.app.protocol.BoxScreenshotResponse
import afield.app.protocol.ChatMessage
import afield.app.protocol.ChatMessagePosted
import afield.app.protocol.ChatMessagesLoaded
import afield.app.protocol.ClearEditorOutputs
import afield.app.protocol.ControllerSelectionState
import afield.app.protocol.CreateFileProxyBox
import afield.app.protocol.CreateFileProxyBoxResponse
import afield.app.protocol.Describe_actions
import afield.app.protocol.DocumentBoxNavigation
import afield.app.protocol.DocumentBoxNavigationResult
import afield.app.protocol.DocumentLoadStatus
import afield.app.protocol.Expected_box_count
import afield.app.protocol.Handled
import afield.app.protocol.Hello
import afield.app.protocol.HistoryChanged
import afield.app.protocol.HistoryScreenshotStoreRequest
import afield.app.protocol.ImportMetadata
import afield.app.protocol.ImportMetadataNested
import afield.app.protocol.ImportNotebook
import afield.app.protocol.InitialBoxFrame
import afield.app.protocol.IsRunning
import afield.app.protocol.LocalEval
import afield.app.protocol.Message
import afield.app.protocol.MessageBatch
import afield.app.protocol.Notify
import afield.app.protocol.OscEditorCommand
import afield.app.protocol.Output
import afield.app.protocol.OutputControl
import afield.app.protocol.PresentationShown
import afield.app.protocol.ProvisionalSet
import afield.app.protocol.Rect
import afield.app.protocol.SelectAndEditBox
import afield.app.protocol.GeometryReferenceAsk
import afield.app.protocol.SetActiveLayer
import afield.app.protocol.SetVisibleLayers
import afield.app.protocol.Set_animated_rect
import afield.app.protocol.Set_boolean
import afield.app.protocol.Set_null
import afield.app.protocol.Set_output
import afield.app.protocol.Set_rect
import afield.app.protocol.Set_rects
import afield.app.protocol.Set_string
import afield.app.protocol.Set_topology
import afield.app.protocol.SharedUiIntent
import afield.app.protocol.ShowDocsIframe
import afield.app.protocol.ShowSlideNote
import afield.app.protocol.StateTreeReveal
import afield.app.protocol.StateTreeRevealResult
import afield.app.protocol.Stop_box
import afield.app.protocol.SwitchToDocsIframe
import afield.app.protocol.UserMcpConfigFile
import afield.app.protocol.UserTheme
import afield.app.protocol.WindowScreenshotRequest
import afield.app.protocol.WindowScreenshotResponse
import afield.app.protocol.handle
import afield.app.protocol.handlers
import afield.app.protocol.payload
import afield.app.protocol.put
import afield.app.protocol.send
import afield.app.protocol.sendWithReply
import afield.runtime.lifecycle.forever

import CanvasGestures
import clipRay
import connectCenters
import getCenter
import doubleTap
import handleCustomizationRequest
import handleEvalRequest
import handleOutputAreaRequest
import handleOutputAreaControl
import clearOutputAreaContents
import teardownBoxOutputs
import kotlinext.js.asJsObject
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.css.*
import kotlinx.dom.hasClass
import kotlinx.html.*
import kotlinx.html.dom.append
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.encodeToString
import org.w3c.dom.*
import org.w3c.dom.events.KeyboardEvent
import org.w3c.dom.events.MouseEvent
import org.w3c.dom.events.WheelEvent
import org.w3c.dom.svg.SVGElement
import org.w3c.dom.svg.SVGSVGElement
import org.w3c.dom.url.URLSearchParams
import registerDoubleTap
import tripleTap
import web.cssom.important
import web.timers.clearTimeout
import web.timers.setTimeout
import kotlin.js.Date
import kotlin.js.json
import kotlin.js.jsTypeOf
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

external fun interact(selector: String): dynamic
external fun interact(selector: HTMLElement): dynamic

external fun setBoxRunning(uid: String, running: Boolean, watermark: Int, strand: String, mode: String)

external fun showMonaco(): dynamic
external fun hideMonaco(): dynamic
external fun showDocsIframe(): dynamic
external fun hideDocsIframe(): dynamic
external fun setDocsIframeContent(url: String?): dynamic
external fun switchToMonaco(): dynamic
external fun switchToDocsIframe(url: String?): dynamic
external fun switchToDefaultDocs(): dynamic
external fun initMenuSupport(): dynamic


external fun setDecorationsForEditor(uid: String, property: String, box: HTMLElement, decorSpec: dynamic)

external fun setActions(actions: dynamic): dynamic

external fun goMarkingMenu(x: Double, y: Double, menus: dynamic, event: dynamic, cancelCallback: dynamic): dynamic
external fun provideMissingMouseup(event: dynamic): dynamic

private const val AI4_AUTO_NAME_PROPERTY = "ai4_auto_name"

external object Provisional {
    fun clear()
    fun set(uid: String, property: String, contents: String)
}

/**
 * Tracks initial document loading progress. Backend load-status messages
 * keep the UI in a loading state while metadata and box initialization are
 * still being queued, and expected box counts keep the client from declaring
 * success before the first box frame has arrived.
 *
 * Tracking begins automatically on backend status, expected counts, or the
 * first [boxAdded] call. [start] only provides a watchdog for unusual cases.
 */
object LoadingTracker {
    private var expectedBoxes = -1   // -1 = server hasn't told us yet
    private val arrivedBoxIds = mutableSetOf<String>()
    private val previewedBoxIds = mutableSetOf<String>()
    private val createdBoxIds = mutableSetOf<String>()
    private val onlineBoxIds = mutableSetOf<String>()
    private var timeoutHandle: Int? = null
    private var finished = false
    private var backendLoading = true
    private var backendCompleted = -1
    private var sawBackendStatus = false
    private var statusText = "loading document"
    private var progressElement: HTMLElement? = null
    private val startedAt = window.performance.now()

    private fun diagnosticSnapshot(reason: String): dynamic = json(
        "reason" to reason,
        "elapsedMs" to (window.performance.now() - startedAt).roundToInt(),
        "expectedBoxes" to expectedBoxes,
        "previewedBoxes" to previewedBoxIds.size,
        "createdBoxes" to createdBoxIds.size,
        "arrivedBoxes" to arrivedBoxIds.size,
        "onlineBoxes" to onlineBoxIds.size,
        "backendCompleted" to backendCompleted,
        "backendLoading" to backendLoading,
        "sawBackendStatus" to sawBackendStatus,
        "finished" to finished,
        "statusText" to statusText,
        "previewedBoxSample" to previewedBoxIds.take(24).toTypedArray(),
        "createdBoxSample" to createdBoxIds.take(24).toTypedArray(),
        "onlineBoxSample" to onlineBoxIds.take(24).toTypedArray()
    )

    private fun publishDiagnostic(reason: String, details: dynamic = null) {
        val snapshot = diagnosticSnapshot(reason)
        snapshot.details = details
        window.asDynamic().fieldLoadingDiagnosticState = snapshot
        fieldDiagnostic("document-loading", snapshot)
    }

    /**
     * The server tells us how many non-tombstoned boxes to expect.
     * If count is 0, finish immediately (empty document).
     */
    fun setExpectedCount(count: Int) {
        if (finished) return
        expectedBoxes = count
        publishDiagnostic("expected-count", json("count" to count))
        if (isComplete()) {
            finish()
        } else {
            updateNotification()
            resetTimeout()
        }
    }

    fun boxFramesPreviewed(uids: List<String>) {
        if (finished) return
        previewedBoxIds.addAll(uids)
        arrivedBoxIds.addAll(uids)
        publishDiagnostic(
            "frames-previewed",
            json(
                "count" to uids.size,
                "uids" to uids.take(50).toTypedArray()
            )
        )
        if (isComplete()) {
            finish()
        } else {
            updateNotification()
            resetTimeout()
        }
    }

    /**
     * Kick off the watchdog. The watchdog refreshes the loading notice while
     * the backend is still active or while expected box frames are missing.
     */
    fun start() {
        if (finished) return
        publishDiagnostic("watchdog-started")
        resetTimeout()
    }

    fun documentLoadStatus(status: DocumentLoadStatus) {
        if (finished) return
        sawBackendStatus = true
        backendLoading = !status.terminal
        if (status.count >= 0) expectedBoxes = status.count
        if (status.completed >= 0) backendCompleted = status.completed
        statusText = when {
            status.message.isNotBlank() -> status.message
            status.phase.isNotBlank() -> status.phase.replace("-", " ")
            else -> "loading document"
        }
        publishDiagnostic(
            "backend-status",
            json(
                "phase" to status.phase,
                "message" to status.message,
                "count" to status.count,
                "completed" to status.completed,
                "terminal" to status.terminal
            )
        )
        if (isComplete()) {
            finish()
        } else {
            updateNotification()
            resetTimeout()
        }
    }

    /** A new box arrived from the server (set-rect). */
    fun boxAdded(uid: String) {
        if (finished) return
        createdBoxIds.add(uid)
        arrivedBoxIds.add(uid)
        publishDiagnostic("box-created", json("uid" to uid))
        updateNotification()
        resetTimeout()
    }

    /** A box transitioned from offline to online. */
    fun boxOnline(uid: String) {
        if (finished) return
        arrivedBoxIds.add(uid)
        onlineBoxIds.add(uid)
        publishDiagnostic("box-online", json("uid" to uid))
        if (isComplete()) {
            finish()
        } else {
            updateNotification()
            resetTimeout()
        }
    }

    private fun isComplete(): Boolean {
        if (expectedBoxes == 0) return true
        if (expectedBoxes > 0 && maxOf(onlineBoxIds.size, backendCompleted) >= expectedBoxes) return true
        if (expectedBoxes > 0 && arrivedBoxIds.size >= expectedBoxes && sawBackendStatus && !backendLoading) return true
        return false
    }

    private fun updateNotification() {
        val total = maxOf(if (expectedBoxes > 0) expectedBoxes else 0, arrivedBoxIds.size, onlineBoxIds.size)
        val received = arrivedBoxIds.size
        val online = maxOf(onlineBoxIds.size, backendCompleted)
        val detail = if (total > 0) "$statusText; $received/$total received, $online/$total online" else statusText
        updateStartupProgress(total, received, online, detail)
        if (detail == "loading document") {
            notify("loading document <<spinner>>", "setup")
        } else {
            notify("loading document \u2014 $detail <<spinner>>", "setup")
        }
    }

    private fun ensureStartupProgress(): HTMLElement {
        progressElement?.let { return it }
        document.body?.classList?.add("field-loading")
        val root = document.createElement("div") as HTMLElement
        root.classList.add("field-startup-progress")
        root.innerHTML = """
            <div class="field-startup-progress-title">Loading document</div>
            <div class="field-startup-progress-detail"></div>
            <div class="field-startup-progress-track"><div class="field-startup-progress-bar"></div></div>
        """.trimIndent()
        document.body?.appendChild(root)
        progressElement = root
        return root
    }

    private fun updateStartupProgress(total: Int, received: Int, online: Int, detail: String) {
        val root = ensureStartupProgress()
        val title = root.querySelector(".field-startup-progress-title") as? HTMLElement
        val detailNode = root.querySelector(".field-startup-progress-detail") as? HTMLElement
        val bar = root.querySelector(".field-startup-progress-bar") as? HTMLElement
        title?.textContent = statusText.replaceFirstChar { it.uppercase() }
        detailNode?.textContent = if (total > 0) "$received/$total received, $online/$total online" else detail
        val done = if (total > 0) maxOf(received, online).coerceAtMost(total).toDouble() / total.toDouble() else 0.0
        bar?.style?.width = "${(done * 100.0).roundToInt()}%"
    }

    private fun resetTimeout() {
        timeoutHandle?.let { kotlinx.browser.window.clearTimeout(it) }
        timeoutHandle = kotlinx.browser.window.setTimeout({ handleIdleTimeout() }, 4000)
    }

    private fun handleIdleTimeout() {
        if (finished) return
        if (isComplete()) {
            publishDiagnostic("watchdog-complete")
            finish()
            return
        }
        if (backendLoading) {
            publishDiagnostic("watchdog-backend-still-loading")
            updateNotification()
            resetTimeout()
            return
        }
        if (expectedBoxes > 0 && arrivedBoxIds.size < expectedBoxes) {
            publishDiagnostic("watchdog-missing-box-frames")
            updateNotification()
            resetTimeout()
            return
        }
        if (!sawBackendStatus && expectedBoxes < 0 && arrivedBoxIds.isEmpty()) {
            publishDiagnostic("watchdog-no-backend-messages")
            updateNotification()
            resetTimeout()
            return
        }
        publishDiagnostic("watchdog-fallback-finish")
        finish()
    }

    private fun finish() {
        if (finished) return
        finished = true
        publishDiagnostic("finished")
        timeoutHandle?.let { kotlinx.browser.window.clearTimeout(it) }
        timeoutHandle = null
        progressElement?.let { element ->
            element.classList.add("field-startup-progress-done")
            window.setTimeout({
                element.remove()
                if (progressElement == element) progressElement = null
                document.body?.classList?.remove("field-loading")
            }, 450)
        }
        notify("finished loading \u2014 press <b>?</b> for help", "setup")
        updateEmptyDocumentWelcome()
        send(Message("replay-output-areas"))
        // The start-up report can arrive before the server has the document; say it again now.
        sendViewportsToServer()
    }

    fun isFinished(): Boolean = finished
}

lateinit var mainViewport: HTMLElement
lateinit var mainCanvas: HTMLElement
lateinit var overlaySVGLayer: SVGSVGElement
lateinit var connectionSplineLayer: SVGSVGElement
external val monaco: dynamic

external val allActions: dynamic

external var originatingMouseDown: MouseEvent

lateinit var moveHandler: (dynamic) -> Set_rect?
lateinit var resizeHandler: (dynamic) -> Unit
lateinit var monacoResizeHandler: (dynamic) -> Unit
/**
 * The main pane's translation, in window pixels. Read-only: the camera moves through
 * [applyViewportTranslation] (or [moveCanvasCamera] from outside this file). See [CanvasCamera].
 */
val mainTranslation: List<Double> get() = listOf(CanvasCamera.main.tx, CanvasCamera.main.ty)

/**
 * The canvas zoom. The camera is `screen = world * mainZoom + mainTranslation`: translation stays
 * in screen pixels (so every pan delta, centring calculation and `set-viewport` is unchanged at
 * zoom 1) and the scale is applied about the canvas origin (`transform-origin: 0 0`).
 * Anything that turns a screen measurement into a world one has to divide by it.
 */
val mainZoom: Double get() = CanvasCamera.zoom

const val MIN_CANVAS_ZOOM = 0.1
const val MAX_CANVAS_ZOOM = 4.0
// A typical 100-pixel wheel notch changes zoom by about 10%.
private const val CANVAS_WHEEL_ZOOM_SENSITIVITY = 0.001

/** The viewBox for a window-sized SVG layer drawn in world coordinates. */
fun worldViewBox(width: Double, height: Double): String =
    "${-mainTranslation[0] / mainZoom} ${-mainTranslation[1] / mainZoom} ${width / mainZoom} ${height / mainZoom}"

private const val dotSpacingSmall = 25.0
private const val dotSpacingLarge = 100.0
private const val dotAlphaSmallIdle = 0.02
private const val dotAlphaLargeIdle = 0.04
private const val dotAlphaSmallActive = 0.16
private const val dotAlphaLargeActive = 0.24
private const val axisAlphaIdle = 0.0
private const val axisAlphaActive = 0.12
private const val monacoMinWidthPx = 420.0
private const val monacoViewportGutterPx = 10.0
private const val monacoMinHeightPx = 120.0
private const val editorLayoutStorageKey = "afield.editorOverlayLayouts.v1"
private const val editorLayoutStorageMaxEntries = 80

private var dotAlphaSmall = dotAlphaSmallIdle
private var dotAlphaLarge = dotAlphaLargeIdle
private var dotAlphaSmallTarget = dotAlphaSmallIdle
private var dotAlphaLargeTarget = dotAlphaLargeIdle
private var axisAlpha = axisAlphaIdle
private var axisAlphaTarget = axisAlphaIdle
private var backgroundFadeTimeoutHandle: Int? = null
private var backgroundLerpHandle: Int? = null

private var editorOpacity = 1.0
private var editorOpacityTarget = 1.0
private const val editorOpacityPanning = 0.5
private const val editorOpacityIdle = 1.0
private var navigationPanAnimationHandle: Int? = null
private var navigationPanAnimationGeneration = 0
private var emptyDocumentWelcome: HTMLElement? = null

private fun liveDocumentBoxCount(): Int {
    val boxes = document.body?.getElementsByClassName("box")?.asList().orEmpty()
    return boxes.count { element ->
        val box = element as? HTMLElement ?: return@count false
        val uid = (box.asDynamic().uid as? String)
            ?: box.getAttribute("uid")
            ?: box.getAttribute("data-uid")
        uid != "root" && !box.classList.contains("tombstoned") && box.asDynamic().tombstoned != true
    }
}

private fun ensureEmptyDocumentWelcome(): HTMLElement? {
    emptyDocumentWelcome?.let { return it }
    if (!::mainViewport.isInitialized) return null

    val root = document.createElement("div") as HTMLElement
    root.classList.add("field-empty-document-welcome")
    root.style.cssText = """
        position: fixed;
        left: 50%;
        top: 50%;
        transform: translate(-50%, -50%);
        z-index: 8;
        pointer-events: none;
        text-align: center;
        color: var(--field-fg);
        padding: 24px 28px;
        border-radius: 8px;
        background: rgba(var(--field-base-rgb), 0.42);
        backdrop-filter: blur(10px);
        opacity: 0;
        transition: opacity 180ms ease, transform 180ms ease;
        user-select: none;
        display: none;
    """.trimIndent()
    root.innerHTML = """
        <div style="font-size:28px;font-weight:650;line-height:1.15;margin-bottom:8px;">Welcome to Field</div>
        <div style="font-size:15px;line-height:1.45;color:var(--field-fg-soft);">Press <b style="color:var(--field-fg-bright);">n</b> to make a new box</div>
    """.trimIndent()
    mainViewport.appendChild(root)
    emptyDocumentWelcome = root
    return root
}

internal fun updateEmptyDocumentWelcome() {
    val welcome = ensureEmptyDocumentWelcome() ?: return
    val show = LoadingTracker.isFinished() && liveDocumentBoxCount() == 0
    if (show) {
        welcome.style.display = "block"
        window.requestAnimationFrame {
            welcome.style.opacity = "1"
            welcome.style.transform = "translate(-50%, -50%)"
        }
    } else {
        welcome.style.opacity = "0"
        welcome.style.transform = "translate(-50%, calc(-50% + 6px))"
        window.setTimeout({
            if (!LoadingTracker.isFinished() || liveDocumentBoxCount() != 0) {
                welcome.style.display = "none"
            }
        }, 200)
    }
}

@Serializable
private data class EditorOverlayLayoutRecord(
    val key: String,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double
)

@Serializable
private data class EditorOverlayLayoutStore(
    val entries: List<EditorOverlayLayoutRecord> = emptyList()
)

private var editorOverlayLayoutRecords: MutableList<EditorOverlayLayoutRecord>? = null

private fun editorOverlayViewportKey(): String =
    "${window.innerWidth.toDouble().roundToInt()}x${window.innerHeight.toDouble().roundToInt()}"

private fun EditorOverlayLayoutRecord.isUsable(): Boolean =
    x.isFinite() && y.isFinite() && w.isFinite() && h.isFinite() && w > 0.0 && h > 0.0

private fun readEditorOverlayLayoutRecords(): MutableList<EditorOverlayLayoutRecord> {
    editorOverlayLayoutRecords?.let { return it }
    val loaded = runCatching {
        val raw = window.localStorage.getItem(editorLayoutStorageKey)
        if (raw.isNullOrBlank()) {
            mutableListOf()
        } else {
            Json.decodeFromString<EditorOverlayLayoutStore>(raw)
                .entries
                .filter { it.isUsable() }
                .takeLast(editorLayoutStorageMaxEntries)
                .toMutableList()
        }
    }.getOrElse {
        mutableListOf()
    }
    editorOverlayLayoutRecords = loaded
    return loaded
}

private fun saveEditorOverlayLayoutRecords(records: List<EditorOverlayLayoutRecord>) {
    runCatching {
        window.localStorage.setItem(
            editorLayoutStorageKey,
            Json.encodeToString(EditorOverlayLayoutStore(records.takeLast(editorLayoutStorageMaxEntries)))
        )
    }
}

private fun findEditorOverlayLayoutRecord(key: String): EditorOverlayLayoutRecord? =
    readEditorOverlayLayoutRecords().lastOrNull { it.key == key && it.isUsable() }

private fun rememberEditorOverlayLayout(record: EditorOverlayLayoutRecord) {
    if (!record.isUsable()) return
    val records = readEditorOverlayLayoutRecords()
    val next = records.filterNot { it.key == record.key }.toMutableList()
    next.add(record)
    while (next.size > editorLayoutStorageMaxEntries) next.removeAt(0)
    records.clear()
    records.addAll(next)
    saveEditorOverlayLayoutRecords(records)
}

private fun editorOverlayLayoutFromElement(key: String, el: HTMLElement): EditorOverlayLayoutRecord {
    val rect = el.getBoundingClientRect()
    return EditorOverlayLayoutRecord(
        key = key,
        x = rect.left + window.scrollX,
        y = rect.top + window.scrollY,
        w = rect.width,
        h = rect.height
    )
}

private fun clampEditorOverlayLayout(layout: EditorOverlayLayoutRecord): Rect {
    val inset = monacoViewportGutterPx
    val availableWidth = max(1.0, window.innerWidth.toDouble() - inset * 2.0)
    val availableHeight = max(1.0, window.innerHeight.toDouble() - inset * 2.0)
    val minWidth = min(monacoMinWidthPx, availableWidth)
    val minHeight = min(monacoMinHeightPx, availableHeight)
    val width = min(max(layout.w, minWidth), availableWidth)
    val height = min(max(layout.h, minHeight), availableHeight)

    val minX = window.scrollX + inset
    val minY = window.scrollY + inset
    val maxX = max(minX, window.scrollX + window.innerWidth.toDouble() - inset - width)
    val maxY = max(minY, window.scrollY + window.innerHeight.toDouble() - inset - height)
    val x = min(max(layout.x, minX), maxX)
    val y = min(max(layout.y, minY), maxY)

    return Rect(x, y, width, height)
}

private fun applyEditorOverlayLayout(el: HTMLElement, layout: EditorOverlayLayoutRecord): Rect {
    val rect = clampEditorOverlayLayout(layout)
    val dyn = el.asDynamic()
    el.style.transform = "translate(0px, 0px)"
    el.style.left = "${rect.x}px"
    el.style.top = "${rect.y}px"
    el.style.right = "auto"
    el.style.bottom = "auto"
    el.style.position = "absolute"
    el.style.width = "${rect.w}px"
    el.style.height = "${rect.h}px"
    dyn.data_x = rect.x
    dyn.data_y = rect.y
    dyn.data_w = rect.w
    dyn.data_h = rect.h
    dyn.data_right_margin = max(0.0, window.scrollX + window.innerWidth.toDouble() - rect.right)
    dyn.data_initialized = true
    return rect
}

@JsExport
@JsName("launchNumber")
var launchNumber = 0

external fun launchAll(uid: String, code: String)
external fun continueAll(uid: String, code: String)

private fun breadthFirstExecutionOrder(root: HTMLElement): List<HTMLElement> {
    val ordered = mutableListOf<HTMLElement>()
    val seen = mutableSetOf<String>()
    val queue = mutableListOf(root)

    fun uidFor(box: HTMLElement): String? = box.asDynamic().uid as? String

    var index = 0
    while (index < queue.size) {
        val box = queue[index++]
        val uid = uidFor(box) ?: continue
        if (!seen.add(uid)) continue
        ordered.add(box)

        val children = box.asDynamic().box_children as? Array<String> ?: emptyArray()
        children.forEach { childUid ->
            val child = findBoxElementByUid(childUid)
            if (child != null) queue.add(child)
        }
    }

    return ordered
}

var canvasGestures = CanvasGestures(launcher = {
    if (it.size == 1) {
        launchAll(it[0].unsafeCast<dynamic>().uid as String, it[0].unsafeCast<dynamic>().code as String)
    } else if (it.isNotEmpty()) {
        val items = it.map { box ->
            val payload = js("{}")
            payload.uid = box.unsafeCast<dynamic>().uid as String
            payload.type = "launch"
            payload.line = 0
            payload.code = box.unsafeCast<dynamic>().code as String
            payload.singleLine = false
            payload.property = "code"
            payload.strand = "default"
            payload
        }.toTypedArray()
        monacoLaunchBatch(items)
    }
}, executionExpansionProvider = { box, breadthFirst ->
    if (breadthFirst) breadthFirstExecutionOrder(box) else listOf(box)
}).also {
    val w = window.asDynamic()
    w.canvasGestures = it
    w.rebuildConnectionGroup = { translationOnly: dynamic ->
        it.rebuildConnectionGroup((translationOnly as? Boolean) ?: false)
    }
    w.requestConnectionGroupRebuild = { translationOnly: dynamic ->
        it.requestConnectionGroupRebuild((translationOnly as? Boolean) ?: false)
    }
}

var selected = mutableSetOf<HTMLElement>()
var selectedList = eval("[]")
var selectedProperty = "code"

// Display mode from ?editorOnly / ?noeditor: "editor-only" | "no-editor" | "normal".
// Also mirrored onto window.fieldDisplayMode for the Monaco selection monitor to read.
internal var fieldDisplayMode: String = "normal"

// The server-mediated context shared by separate visionOS WKWebView projections. The URL/RPC
// name is retained for compatibility, but the context now carries ephemeral UI intents as well
// as selection.
internal var sharedUiContext: String? = null

// A boolean URL flag that may appear bare (?editorOnly) or valued (?editorOnly=1|true).
private fun flagParam(params: URLSearchParams, name: String): Boolean {
    val v = params.get(name) ?: return false
    return v.isEmpty() || v == "1" || v == "true"
}

// True while applying a selection received from a shared-selection peer, so the resulting
// selectBox/deselectBox churn doesn't echo the selection straight back out to the server.
private var applyingRemoteSelection = false
private const val editorPropertyStickinessStorageKey = "field4.editorPropertyStickiness"
private const val editorPropertyPerBoxStoragePrefix = "field4.editorPropertyPerBox."
private var explicitPropertySelectionInProgress = false

private val monacoRemoteTextProperties = monacoPropertyNames
    .filterNot { it == "code" || it == "contents" }
    .toSet()

var onSelectedChange = mutableMapOf<String, () -> Boolean>()

var events = HashMap<String, () -> Boolean>()

private enum class CardinalDirection(val label: String) {
    NORTH("↑"),
    SOUTH("↓"),
    EAST("→"),
    WEST("←")
}

private var spatialNavActive = false
private var spatialNavKey: String? = null
private var spatialNavAnchor: HTMLElement? = null
private var spatialNavTargets = mutableMapOf<CardinalDirection, HTMLElement>()
private var metaPressed = false
private var ctrlPressed = false
private var lastControllerSelectionSignature = ""

// Prevent duplicate Alt-click launches (e.g., nested boxes receiving duplicate events)
var lastAltDownUid: String? = null
var lastAltDownStamp = 0.0
var lastShiftDownUid: String? = null
var lastShiftDownStamp = 0.0
var pendingShiftToggleBox: HTMLElement? = null
var pendingShiftToggleDownX = 0.0
var pendingShiftToggleDownY = 0.0
var pendingShiftToggleHadDrag = false
private const val shiftToggleClickSlopPx = 4.0

// Layers system state
var visibleLayers = mutableSetOf("default")
var activeLayer: String? = null

/** How long boxes and the drawing fade when a layer is shown or hidden from the layers panel or palette. */
const val LAYER_FADE_MS = 450.0

private fun isLayerDebugEnabled(): Boolean {
    val raw = window.asDynamic().layerDebug
    return !(raw == false || raw == "false" || raw == "0")
}

fun layerDebugLog(event: String, payload: dynamic = null) {
    if (!isLayerDebugEnabled()) return
    if (payload == null || payload == js("undefined")) {
        console.info("[layers] $event")
    } else {
        console.info("[layers] $event", payload)
    }
}

fun selectionContextChanged() {
    js("window.dispatchEvent(new CustomEvent('field-selection-changed'))")
    if (!applyingRemoteSelection) SelectionHistory.noteChanged()
    syncControllerSelection()
    if (currentAnnotations.isNotEmpty()) {
        redrawSlideAnnotations()
        scheduleSlideAnnotationRedraw(10)
    }
    if (spatialNavActive) {
        refreshSpatialNavTargets()
    }
}

private fun syncControllerSelection() {
    if (applyingRemoteSelection) return
    val selectedIds = selected.mapNotNull { it.asDynamic().uid as? String }
    val signature = selectedIds.joinToString("\u0000") + "\u0001" + selectedProperty
    if (signature == lastControllerSelectionSignature) return
    lastControllerSelectionSignature = signature
    send(Message("controller-selection").payload(ControllerSelectionState(selectedIds, selectedProperty)))
}

// Apply a selection pushed from a shared-selection peer (?shaderSelectionContext). Drives the
// same selectBox/deselectBox path a local click would, so the editor + badges update normally,
// but suppresses the outbound echo and only touches boxes that exist in this document.
private fun applyRemoteSelection(state: ControllerSelectionState) {
    val targetUids = state.selectedUids.toSet()
    applyingRemoteSelection = true
    try {
        if (state.property.isNotBlank()) {
            selectedProperty = state.property
            window.unsafeCast<dynamic>().selectedProperty = state.property
        }
        // Drop boxes that are no longer part of the shared selection.
        selected.toList().forEach { el ->
            val uid = el.asDynamic().uid as? String
            if (uid == null || uid !in targetUids) deselectBox(el)
        }
        // Add newly-selected boxes that actually exist here.
        targetUids.forEach { uid ->
            val el = findBoxByUid(uid)
            if (el != null && !selected.contains(el)) selectBox(el)
        }
    } finally {
        applyingRemoteSelection = false
        // Record what we just applied so a genuine local change still diffs correctly and we
        // don't immediately re-broadcast this applied selection.
        val appliedIds = selected.mapNotNull { it.asDynamic().uid as? String }
        lastControllerSelectionSignature = appliedIds.joinToString("\u0000") + "\u0001" + selectedProperty
    }
}

internal fun setSelectedEditorProperty(property: String) {
    selectedProperty = property
    window.unsafeCast<dynamic>().selectedProperty = property
    syncControllerSelection()
}

private fun editorPropertyStickinessMode(): String {
    val raw = runCatching {
        window.localStorage.getItem(editorPropertyStickinessStorageKey)
    }.getOrNull()
        ?: (window.asDynamic().fieldEditorPropertyStickiness as? String)
        ?: "none"
    return when (raw.trim().lowercase()) {
        "per-box", "perbox" -> "per-box"
        "global" -> "global"
        else -> "none"
    }
}

private fun activeEditorProperty(): String {
    val w = window.asDynamic()
    val property = (w.selectedProperty as? String)
        ?: (w.currentSelectedProperty as? String)
        ?: selectedProperty
    return property.takeIf { monacoPropertyNames.contains(it) } ?: "code"
}

private fun boxHasPropertyContents(box: HTMLElement, property: String): Boolean {
    val value = box.asDynamic()[property]
    val exists = js("value !== undefined && value !== null") as Boolean
    if (!exists) return false
    return if (js("typeof value === 'string' || value instanceof String") as Boolean) {
        (value as String).trim().isNotEmpty()
    } else {
        js("Boolean(value)") as Boolean
    }
}

private fun rememberedEditorPropertyForBox(box: HTMLElement): String? {
    val uid = uidForBoxElement(box) ?: return null
    val property = runCatching {
        window.localStorage.getItem(editorPropertyPerBoxStoragePrefix + uid)
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null
    return property.takeIf { monacoPropertyNames.contains(it) }
}

internal fun rememberEditedPropertyForCurrentSelection(property: String) {
    if (editorPropertyStickinessMode() != "per-box") return
    if (!monacoPropertyNames.contains(property)) return
    val w = window.asDynamic()
    val next = w.selectedList ?: selectedList
    val len = (next?.length as? Number)?.toInt() ?: 0
    if (len != 1) return
    val box = next[0] as? HTMLElement ?: return
    val uid = uidForBoxElement(box) ?: return
    runCatching {
        window.localStorage.setItem(editorPropertyPerBoxStoragePrefix + uid, property)
    }
}

fun serviceEvents() {
    events.entries.retainAll { (k, v) ->
        v()
    }
}

private fun refreshDocumentGuideLauncherFor(property: String) {
    if (property != "notes") return
    val refresh = window.asDynamic().refreshDocumentGuideLauncher
    if (refresh != null) refresh()
}

private fun refreshTextFrameStyleInheritance() {
    val refresh = window.asDynamic().refreshTextFrameStyleInheritance
    if (refresh != null) refresh()
}

private fun findBoxElementByUid(uid: String): HTMLElement? {
    val boxes = document.body?.getElementsByClassName("box")?.asList() ?: return null
    return boxes.firstOrNull {
        val candidate = (it.asDynamic().uid as? String)
            ?: it.getAttribute("uid")
            ?: it.getAttribute("data-uid")
        candidate == uid
    } as? HTMLElement
}

private fun uidForBoxElement(box: HTMLElement): String? =
    (box.asDynamic().uid as? String)
        ?: box.getAttribute("uid")
        ?: box.getAttribute("data-uid")

private fun findAbsoluteFileProxyBox(path: String): HTMLElement? {
    val boxes = document.body?.getElementsByClassName("box")?.asList() ?: return null
    return boxes.firstOrNull {
        val box = it.asDynamic()
        (box.file_proxy_mode as? String) == "absolute" &&
                (box.file_proxy_path as? String) == path
    } as? HTMLElement
}

private var actorArcCounter = 0
private const val ACTOR_ARC_LAYER_ID = "actor-arc-layer"
private const val ACTOR_ARC_DURATION_MS = 150
private const val ACTOR_ARC_DOT_RADIUS = 3.25

// dedup: key → (SVG group, current timeout handle)
private val activeArcs = mutableMapOf<String, Pair<SVGElement, web.timers.Timeout>>()

private fun arcKey(arc: ActorArc): String =
    "${arc.senderUid}|${arc.handlerUid}|${arc.targetUid}|${arc.isReply}"

private fun ensureActorArcLayer(): SVGSVGElement {
    val existing = document.getElementById(ACTOR_ARC_LAYER_ID) as? SVGSVGElement
    if (existing != null) return existing

    val svgNs = "http://www.w3.org/2000/svg"
    val layer = document.createElementNS(svgNs, "svg") as SVGSVGElement
    layer.id = ACTOR_ARC_LAYER_ID
    layer.classList.add("actor-arc-layer")
    layer.setAttribute("height", "100%")
    layer.setAttribute("width", "100%")
    document.body?.appendChild(layer)
    console.log("[actor-arc] created SVG layer")
    return layer
}

/**
 * Get a box's world-space DOMRect (screen rect offset by mainTranslation).
 */
private fun boxWorldRect(uid: String): DOMRect? {
    val el = findBoxElementByUid(uid) ?: return null
    // The arc layer draws through the main pane's camera; map where the box is seen through it, so
    // an arc reaches a box in any pane (unsplit, this is the world rect).
    val r = el.getBoundingClientRect()
    return CanvasCamera.main.worldRect(CanvasCamera.visibleRect(el, r) ?: r)
}

private fun drawActorArc(arc: ActorArc) {
    console.log("[actor-arc] drawActorArc: sender=${arc.senderUid} target=${arc.targetUid} handler=${arc.handlerUid} reply=${arc.isReply}")

    val svgNs = "http://www.w3.org/2000/svg"
    val layer = ensureActorArcLayer()

    layer.setAttribute("viewBox", CanvasCamera.main.worldViewBox())

    val key = arcKey(arc)
    val existing = activeArcs[key]
    if (existing != null) {
        // same arc already on screen – cancel old timeout and schedule a fresh one
        clearTimeout(existing.second)
        val handle = setTimeout({ existing.first.remove(); activeArcs.remove(key) }, ACTOR_ARC_DURATION_MS)
        activeArcs[key] = existing.first to handle
        return
    }

    val group = document.createElementNS(svgNs, "g") as SVGElement
    group.id = "actor-arc-${actorArcCounter++}"
    val color = if (arc.isReply) "rgba(120, 220, 160, 0.85)" else "rgba(235, 150, 70, 0.85)"

    if (arc.isReply) {
        val senderUid = arc.senderUid
        if (senderUid == null) {
            console.log("[actor-arc] reply arc skipped: senderUid is null")
            return
        }
        val fromRect = boxWorldRect(arc.handlerUid)
        val toRect = boxWorldRect(senderUid)
        if (fromRect == null || toRect == null) return
        drawClippedLine(group, fromRect, toRect, color, svgNs)
    } else {
        val senderUid = arc.senderUid
        if (senderUid == null) {
            console.log("[actor-arc] send arc skipped: senderUid is null")
            return
        }
        val fromRect = boxWorldRect(senderUid)
        val handlerRect = boxWorldRect(arc.handlerUid)
        if (fromRect == null || handlerRect == null) return
        val (senderClip, handlerClip) = drawClippedLine(group, fromRect, handlerRect, color, svgNs)

        if (arc.handlerUid != arc.targetUid && senderClip != null && handlerClip != null) {
            val targetRect = boxWorldRect(arc.targetUid) ?: return
            // start 2/3 along the sender→handler line
            val branchPt = Point(
                senderClip.x + (handlerClip.x - senderClip.x) * 2.0 / 3.0,
                senderClip.y + (handlerClip.y - senderClip.y) * 2.0 / 3.0
            )
            val targetCenter = getCenter(targetRect)
            val dx = targetCenter.x - branchPt.x
            val dy = targetCenter.y - branchPt.y
            val toClip = clipRay(targetRect, -dx, -dy)
            drawLineBetweenPoints(group, branchPt, toClip.point, "rgba(180, 130, 255, 0.85)", svgNs)
        }
    }

    layer.appendChild(group)

    val handle = setTimeout({
        group.remove()
        activeArcs.remove(key)
    }, ACTOR_ARC_DURATION_MS)
    activeArcs[key] = group to handle
}

/**
 * Draw a straight line between two box rects, clipped to their edges
 * (matching parent→child connection placement), with a small dot at
 * the receiving (end) side. Returns the clipped start/end points.
 */
private fun drawClippedLine(
    parent: SVGElement,
    fromRect: DOMRect,
    toRect: DOMRect,
    color: String,
    svgNs: String
): Pair<Point?, Point?> {
    val (fromClip, toClip) = connectCenters(fromRect, toRect)
    val a = fromClip.point
    val b = toClip.point
    if (a.distance(b) < 1.0) return null to null

    drawLineBetweenPoints(parent, a, b, color, svgNs)
    return a to b
}

/**
 * Draw a straight line between two points with a small dot at the end.
 */
private fun drawLineBetweenPoints(parent: SVGElement, a: Point, b: Point, color: String, svgNs: String) {
    if (a.distance(b) < 1.0) return

    val line = document.createElementNS(svgNs, "line") as SVGElement
    line.setAttribute("x1", a.x.toString())
    line.setAttribute("y1", a.y.toString())
    line.setAttribute("x2", b.x.toString())
    line.setAttribute("y2", b.y.toString())
    line.setAttribute("stroke", color)
    line.setAttribute("stroke-width", "1")
    line.setAttribute("fill", "none")
    parent.appendChild(line)

    // dot at receiving end
    val dot = document.createElementNS(svgNs, "circle") as SVGElement
    dot.setAttribute("cx", b.x.toString())
    dot.setAttribute("cy", b.y.toString())
    dot.setAttribute("r", ACTOR_ARC_DOT_RADIUS.toString())
    dot.setAttribute("fill", color)
    parent.appendChild(dot)
}

private fun domRectToRect(r: dynamic): Rect {
    return Rect(
        (r.left as Number).toDouble(),
        (r.top as Number).toDouble(),
        (r.width as Number).toDouble(),
        (r.height as Number).toDouble()
    )
}

private fun Rect.expand(padding: Double) = Rect(x - padding, y - padding, w + padding * 2.0, h + padding * 2.0)
private fun Rect.translate(dx: Double, dy: Double) = Rect(x + dx, y + dy, w, h)

private fun unionRects(rects: List<Rect>): Rect? {
    if (rects.isEmpty()) return null
    return rects.drop(1).fold(rects.first()) { acc, r ->
        val nx = min(acc.x, r.x)
        val ny = min(acc.y, r.y)
        val nr = max(acc.right, r.right)
        val nb = max(acc.bottom, r.bottom)
        Rect(nx, ny, nr - nx, nb - ny)
    }
}

private fun collectScreenshotRects(box: HTMLElement): List<Rect> {
    val rects = mutableListOf(domRectToRect(box.getBoundingClientRect()))
    val outputArea = box.querySelector(".outputArea") as? HTMLElement
    outputArea?.let { oa ->
        if (oa.style.visibility != "hidden") {
            val disclosures = oa.querySelectorAll(".disclosure").asList()
            if (disclosures.isNotEmpty()) {
                disclosures.mapNotNull { it as? HTMLElement }
                    .forEach { rects.add(domRectToRect(it.getBoundingClientRect())) }
            } else {
                rects.add(domRectToRect(oa.getBoundingClientRect()))
            }
        }
    }
    return rects
}

private fun svgContentClientRect(svg: SVGElement): Rect? = runCatching {
    val bbox = svg.asDynamic().getBBox?.invoke() ?: return@runCatching null
    val ctm = svg.asDynamic().getScreenCTM?.invoke() ?: return@runCatching null
    val x = (bbox.x as? Number)?.toDouble() ?: return@runCatching null
    val y = (bbox.y as? Number)?.toDouble() ?: return@runCatching null
    val w = (bbox.width as? Number)?.toDouble() ?: return@runCatching null
    val h = (bbox.height as? Number)?.toDouble() ?: return@runCatching null
    if (w <= 0.0 || h <= 0.0) return@runCatching null

    fun point(px: Double, py: Double): Pair<Double, Double>? {
        val p = svg.asDynamic().createSVGPoint?.invoke() ?: return null
        p.x = px
        p.y = py
        val transformed = p.matrixTransform(ctm)
        val tx = (transformed.x as? Number)?.toDouble() ?: return null
        val ty = (transformed.y as? Number)?.toDouble() ?: return null
        return tx to ty
    }

    val corners = listOfNotNull(
        point(x, y),
        point(x + w, y),
        point(x, y + h),
        point(x + w, y + h)
    )
    if (corners.isEmpty()) return@runCatching null
    val left = corners.minOf { it.first }
    val top = corners.minOf { it.second }
    val right = corners.maxOf { it.first }
    val bottom = corners.maxOf { it.second }
    val width = right - left
    val height = bottom - top
    if (width <= 0.0 || height <= 0.0) return@runCatching null
    Rect(left, top, width, height).expand(8.0)
}.getOrNull()

private fun svgGraphicClientRect(element: SVGElement): Rect? = runCatching {
    val bbox = element.asDynamic().getBBox?.invoke() ?: return@runCatching null
    val ctm = element.asDynamic().getScreenCTM?.invoke() ?: return@runCatching null
    val pointFactory =
        (element.asDynamic().ownerSVGElement ?: element).asDynamic().createSVGPoint ?: return@runCatching null
    val x = (bbox.x as? Number)?.toDouble() ?: return@runCatching null
    val y = (bbox.y as? Number)?.toDouble() ?: return@runCatching null
    val w = (bbox.width as? Number)?.toDouble() ?: return@runCatching null
    val h = (bbox.height as? Number)?.toDouble() ?: return@runCatching null
    if (w <= 0.0 || h <= 0.0) return@runCatching null

    fun point(px: Double, py: Double): Pair<Double, Double>? {
        val p = pointFactory.invoke() ?: return null
        p.x = px
        p.y = py
        val transformed = p.matrixTransform(ctm)
        val tx = (transformed.x as? Number)?.toDouble() ?: return null
        val ty = (transformed.y as? Number)?.toDouble() ?: return null
        return tx to ty
    }

    val corners = listOfNotNull(
        point(x, y),
        point(x + w, y),
        point(x, y + h),
        point(x + w, y + h)
    )
    if (corners.isEmpty()) return@runCatching null
    val left = corners.minOf { it.first }
    val top = corners.minOf { it.second }
    val right = corners.maxOf { it.first }
    val bottom = corners.maxOf { it.second }
    val width = right - left
    val height = bottom - top
    if (width <= 0.0 || height <= 0.0) return@runCatching null
    Rect(left, top, width, height).expand(8.0)
}.getOrNull()

private fun svgIntrinsicWidth(svg: SVGElement): Double {
    val widthAttr = svg.getAttribute("width")
        ?.removeSuffix("px")
        ?.trim()
        ?.toDoubleOrNull()
        ?: 0.0
    val viewBoxWidth = svg.getAttribute("viewBox")
        ?.trim()
        ?.split(Regex("\\s+"))
        ?.takeIf { it.size == 4 }
        ?.getOrNull(2)
        ?.toDoubleOrNull()
        ?: 0.0
    return max(widthAttr, viewBoxWidth)
}

private fun disclosureTitleClientRect(disclosure: HTMLElement): Rect? {
    val disclosureRect = domRectToRect(disclosure.getBoundingClientRect())
    if (disclosureRect.w <= 2.0 || disclosureRect.h <= 2.0) return null
    val header = disclosure.querySelector(".disclosure-header") as? HTMLElement ?: return disclosureRect
    if (!isOverlayVisible(header)) return disclosureRect
    val headerRect = domRectToRect(header.getBoundingClientRect())
    val titleRect = (header.querySelector(".title") as? HTMLElement)
        ?.takeIf { isOverlayVisible(it) }
        ?.let { domRectToRect(it.getBoundingClientRect()) }

    val targetWidth = min(
        disclosureRect.w,
        max(
            108.0,
            max(titleRect?.w ?: 0.0, headerRect.w.coerceAtMost(180.0)) + 20.0
        )
    )
    val targetHeight = max(headerRect.h, titleRect?.h ?: 0.0)
    return Rect(disclosureRect.x, disclosureRect.y, targetWidth, targetHeight)
}

private fun cssPixelsOrZero(raw: String): Double =
    raw.removeSuffix("px").trim().toDoubleOrNull() ?: 0.0

private fun dataAttributePixelsOrZero(element: HTMLElement, attribute: String): Double =
    element.getAttribute(attribute)
        ?.removeSuffix("px")
        ?.trim()
        ?.toDoubleOrNull()
        ?.takeIf { it.isFinite() && it > 0.0 }
        ?: 0.0

private fun hasStyledBox(element: HTMLElement): Boolean {
    val style = window.getComputedStyle(element)
    val background = style.backgroundColor.trim().lowercase()
    val hasBackground =
        background != "transparent" &&
                background != "rgba(0, 0, 0, 0)" &&
                background != "rgba(0,0,0,0)"
    val borderWidth = cssPixelsOrZero(style.borderTopWidth) +
            cssPixelsOrZero(style.borderRightWidth) +
            cssPixelsOrZero(style.borderBottomWidth) +
            cssPixelsOrZero(style.borderLeftWidth)
    return hasBackground || borderWidth > 0.0
}

private fun directText(element: HTMLElement): String {
    val pieces = mutableListOf<String>()
    val children = element.childNodes
    for (index in 0 until children.length) {
        val node = children.item(index) ?: continue
        if (node.nodeType == Node.TEXT_NODE) {
            pieces.add(node.textContent.orEmpty())
        }
    }
    return pieces.joinToString("").trim()
}

private fun disclosureBodyClientRect(disclosure: HTMLElement): Rect? {
    val content = disclosure.querySelector(".disclosure-content") as? HTMLElement ?: return null
    if (!isOverlayVisible(content)) return null

    val rects = content.querySelectorAll("*").asList()
        .mapNotNull { node ->
            val element = node as? Element ?: return@mapNotNull null
            if (!isOverlayVisible(element)) return@mapNotNull null
            val rect = domRectToRect(element.getBoundingClientRect())
            if (rect.w <= 2.0 || rect.h <= 2.0) return@mapNotNull null

            when (element) {
                is SVGElement,
                is HTMLCanvasElement,
                is HTMLImageElement,
                is HTMLTableElement,
                is HTMLVideoElement -> rect

                is HTMLIFrameElement -> {
                    val intrinsicWidth = dataAttributePixelsOrZero(element, "data-afield-intrinsic-width")
                    val intrinsicHeight = dataAttributePixelsOrZero(element, "data-afield-intrinsic-height")
                    Rect(
                        rect.x,
                        rect.y,
                        max(rect.w, intrinsicWidth),
                        max(rect.h, intrinsicHeight)
                    )
                }

                is HTMLElement -> {
                    val text = directText(element)
                    val include = element.children.length == 0 ||
                            hasStyledBox(element) ||
                            text.isNotEmpty()
                    if (include) rect else null
                }

                else -> null
            }
        }

    return unionRects(rects)?.expand(6.0)
}

private fun collectOutputScreenshotRects(box: HTMLElement): List<Rect> {
    val outputArea = box.querySelector(".outputArea") as? HTMLElement ?: return emptyList()
    if (outputArea.style.visibility == "hidden") return emptyList()

    val disclosureElements = outputArea.querySelectorAll(".disclosure").asList()
        .mapNotNull { disclosure ->
            val element = disclosure as? HTMLElement ?: return@mapNotNull null
            if (!isOverlayVisible(element)) return@mapNotNull null
            val rect = domRectToRect(element.getBoundingClientRect())
            if (rect.w <= 2.0 || rect.h <= 2.0) return@mapNotNull null
            element
        }

    fun disclosureHasControls(disclosure: HTMLElement): Boolean {
        val content = disclosure.querySelector(".disclosure-content") as? HTMLElement ?: return false
        return content.querySelector(".field-control, input, textarea, select, button") != null
    }

    // A `.h` value view (`ValueVisualizer`, `.value-viz`) is text with SVG thumbnails inside it, so
    // cropping to its SVGs, which suits a plot, cuts away the tree, captions and statistics.
    fun holdsValueView(element: Element) = element.querySelector(".value-viz") != null

    fun disclosureScreenshotRect(disclosure: HTMLElement): Rect? {
        val disclosureRect = domRectToRect(disclosure.getBoundingClientRect())
        if (disclosureRect.w <= 2.0 || disclosureRect.h <= 2.0) return null
        val disclosureTitleRect = disclosureTitleClientRect(disclosure)
        if (disclosureHasControls(disclosure)) {
            val bodyRect = disclosureBodyClientRect(disclosure) ?: disclosureRect
            return if (disclosureTitleRect == null) bodyRect else unionRects(listOf(disclosureTitleRect, bodyRect))
                ?: bodyRect
        }
        val svgRects = if (holdsValueView(disclosure)) emptyList() else disclosure.querySelectorAll("svg").asList()
            .mapNotNull { node ->
                val svg = node as? SVGElement ?: return@mapNotNull null
                if (!isOverlayVisible(svg as Element)) return@mapNotNull null
                svgContentClientRect(svg) ?: domRectToRect(svg.getBoundingClientRect())
            }
        if (svgRects.isNotEmpty()) {
            val maxArea = svgRects.maxOf { it.w * it.h }
            val meaningful = svgRects.filter { rect ->
                val area = rect.w * rect.h
                area >= max(2500.0, maxArea * 0.15)
            }
            val bodyRect = unionRects(
                meaningful.ifEmpty {
                    listOf(svgRects.maxByOrNull { it.w * it.h } ?: svgRects.last())
                }
            ) ?: disclosureRect
            return if (disclosureTitleRect == null) bodyRect else unionRects(listOf(disclosureTitleRect, bodyRect))
                ?: bodyRect
        }
        val bodyRect = disclosureBodyClientRect(disclosure) ?: disclosureRect
        return if (disclosureTitleRect == null) bodyRect else unionRects(listOf(disclosureTitleRect, bodyRect))
            ?: bodyRect
    }

    if (disclosureElements.size > 1) {
        return disclosureElements.mapNotNull(::disclosureScreenshotRect)
    }

    val disclosureTitleRect = disclosureElements.firstOrNull()?.let(::disclosureTitleClientRect)
    disclosureElements.firstOrNull()
        ?.takeIf(::disclosureHasControls)
        ?.let(::disclosureScreenshotRect)
        ?.let { return listOf(it) }

    val svgRects = if (holdsValueView(outputArea)) emptyList() else outputArea.querySelectorAll("svg").asList()
        .mapNotNull { node ->
            val svg = node as? SVGElement ?: return@mapNotNull null
            if (!isOverlayVisible(svg as Element)) return@mapNotNull null
            svgContentClientRect(svg) ?: domRectToRect(svg.getBoundingClientRect())
        }
    if (svgRects.isNotEmpty()) {
        val maxArea = svgRects.maxOf { it.w * it.h }
        val meaningful = svgRects.filter { rect ->
            val area = rect.w * rect.h
            area >= max(2500.0, maxArea * 0.15)
        }
        val trimmed = meaningful.ifEmpty {
            listOf(svgRects.maxByOrNull { it.w * it.h } ?: svgRects.last())
        }
        if (disclosureTitleRect == null) return trimmed
        return trimmed.map { rect -> unionRects(listOf(disclosureTitleRect, rect)) ?: rect }
    }

    disclosureElements.firstOrNull()?.let(::disclosureScreenshotRect)?.let { return listOf(it) }
    return listOf(domRectToRect(outputArea.getBoundingClientRect()))
}

private fun visibleMonacoContainer(): HTMLElement? {
    val container = document.querySelector(".monaco-editor-container") as? HTMLElement ?: return null
    return if (isOverlayVisible(container)) container else null
}

/**
 * The rendered Markdown preview a `notes` (or Markdown `contents`) property shows in place of
 * Monaco (`bootstrapMonaco.js`, `syncNotesMarkdownPreview`), when that is what the editor pane is
 * showing; null otherwise. Monaco is hidden then, so a check for a visible `.monaco-editor` alone
 * can never pass for notes.
 */
private fun visibleNotesPreview(): HTMLElement? {
    val container = visibleMonacoContainer() ?: return null
    if (!container.classList.contains("afield-notes-preview-active")) return null
    val preview = container.querySelector(".afield-notes-preview") as? HTMLElement ?: return null
    return if (isOverlayVisible(preview)) preview else null
}

private fun currentViewportRect() = Rect(
    window.scrollX,
    window.scrollY,
    window.innerWidth.toDouble(),
    window.innerHeight.toDouble()
)

private fun clipForPageRect(pageRect: Rect): Rect? {
    val viewport = currentViewportRect()
    val left = max(pageRect.x, viewport.x)
    val top = max(pageRect.y, viewport.y)
    val right = min(pageRect.right, viewport.right)
    val bottom = min(pageRect.bottom, viewport.bottom)
    val width = right - left
    val height = bottom - top
    if (width <= 0.0 || height <= 0.0) return null
    return Rect(left, top, width, height)
}

private fun clipForVisibleElement(element: HTMLElement, padding: Double): Rect? {
    val pageRect = domRectToRect(element.getBoundingClientRect())
        .expand(max(0.0, padding))
        .translate(window.scrollX, window.scrollY)
    return clipForPageRect(pageRect)
}

private fun visibleDocsIframeElement(): HTMLElement? {
    val iframe = document.getElementById("docs-iframe") as? HTMLElement
    if (iframe != null && isOverlayVisible(iframe)) return iframe
    val container = document.querySelector(".docs-iframe-container") as? HTMLElement ?: return null
    return if (isOverlayVisible(container)) container else null
}

private fun clipForVisibleDocsIframe(padding: Double): Rect? {
    val element = visibleDocsIframeElement() ?: return null
    val maxHeight = 1120.0
    val pageRect = domRectToRect(element.getBoundingClientRect())
        .expand(max(0.0, padding))
        .translate(window.scrollX, window.scrollY)
    val clippedHeight = min(pageRect.h, maxHeight)
    return clipForPageRect(Rect(pageRect.x, pageRect.y, pageRect.w, clippedHeight))
}

private fun pageRectForElement(element: HTMLElement): Rect =
    domRectToRect(element.getBoundingClientRect())
        .translate(window.scrollX, window.scrollY)

private fun visibleSlideNoteOverlay(): HTMLElement? {
    val overlay = document.getElementById("slide-note-overlay") as? HTMLElement ?: return null
    if (!isOverlayVisible(overlay)) return null
    if (overlay.style.display == "none") return null
    return overlay
}

private fun guideAnnotationScreenshotRect(): Rect? {
    if (currentAnnotations.isEmpty()) return null
    val layer = document.getElementById("slide-annotation-layer") as? SVGSVGElement ?: return null
    if (!isOverlayVisible(layer)) return null
    val group = layer.querySelector("[data-name=\"slideAnnotations\"]") as? SVGElement ?: return null
    return svgGraphicClientRect(group)
}

private fun snapGuideScreenshotRect(): Rect? {
    val group = document.querySelector("#snap-guides") as? SVGElement ?: return null
    if (!isOverlayVisible(group)) return null
    return svgGraphicClientRect(group)
}

private fun activeSnapReferenceScreenshotRects(): List<Rect> =
    boxSnappingSystem.activeSnapReferenceBoxes().map { domRectToRect(it.getBoundingClientRect()) }

private fun spatialNavScreenshotRects(): List<Rect> {
    if (!spatialNavActive) return emptyList()
    val rects = mutableListOf<Rect>()
    val selectors = listOf(
        ".spatial-nav-highlight",
        ".spatial-nav-badge",
        ".spatial-nav-bookmark-badge",
        ".spatial-nav-lines"
    )
    selectors.forEach { selector ->
        document.querySelectorAll(selector).asList().forEach { node ->
            val element = node as? HTMLElement ?: return@forEach
            if (!isOverlayVisible(element)) return@forEach
            val rect = domRectToRect(element.getBoundingClientRect())
            if (rect.w > 0.0 && rect.h > 0.0) rects.add(rect)
        }
    }
    document.querySelectorAll("svg.spatial-nav-lines").asList().forEach { node ->
        val svg = node as? SVGElement ?: return@forEach
        if (!isOverlayVisible(svg)) return@forEach
        svgGraphicClientRect(svg)?.let { rects.add(it) }
    }
    return rects
}

private fun collectGuideScreenshotRects(box: HTMLElement): List<Rect> {
    val rects = mutableListOf<Rect>()
    visibleSlideNoteOverlay()?.let { rects.add(domRectToRect(it.getBoundingClientRect())) }
    guideAnnotationScreenshotRect()?.let { rects.add(it) }
    snapGuideScreenshotRect()?.let { rects.add(it) }
    rects.addAll(activeSnapReferenceScreenshotRects())
    rects.addAll(spatialNavScreenshotRects())
    return rects
}

private fun clipForWindowEditorCapture(box: HTMLElement, padding: Double): Rect? {
    val rects = mutableListOf(pageRectForElement(box))
    visibleSlideNoteOverlay()?.let { rects.add(pageRectForElement(it)) }
    clipForRenderedEditorContent(0.0)?.let { rects.add(it) }
    val union = unionRects(rects) ?: return null
    return clipForPageRect(union.expand(max(0.0, padding)))
}

/**
 * An editor-only capture with a line note showing: shorten the pane so the note sits under the text.
 *
 * Screenshot prep sizes the pane for a window capture (840–1200 CSS px, [prepareMonacoForScreenshotLayout]),
 * and a line note is drawn in the left overlay at the pane's *foot*. [clipForRenderedEditorContent] keeps
 * the note in the clip, because it is part of what the editor shows, so a four-line box with a note was a
 * whole pane tall — code at the top, the note 2000 device pixels below it, nothing between (lua.md's
 * captures, 2026-09-30; every language whose runs leave a note is the same). This is what
 * `ui.editorHeight(px)` does by hand in scripted capture="ui" fences, done here for every editor-only
 * capture: pane height = the rendered text and its inline output zones + the note's own height + a
 * margin, never taller than prep made it, then Monaco is laid out again before the clip is measured.
 *
 * Only `editorOnly` captures call this, and only when a note is visible; a window capture with the editor
 * open keeps the pane prep gave it, and so does an editor capture without a note. The pane stays this size
 * until the next screenshot prep re-sizes it, which every capture does first.
 */
private fun fitEditorPaneToContentAndNote(container: HTMLElement) {
    val overlay = (container.querySelector(".hoverlay-left") as? HTMLElement)
        ?.takeIf { it.querySelector(".afield-line-note") != null && isOverlayVisible(it) } ?: return
    val editor = window.asDynamic().globalEditor ?: return
    val containerRect = container.getBoundingClientRect()
    val headerHeight = runCatching {
        (container.querySelector(".hoverlay") as? HTMLElement)?.getBoundingClientRect()?.height ?: 0.0
    }.getOrDefault(0.0)
    val contentHeight = runCatching { (editor.getContentHeight?.invoke() as? Number)?.toDouble() ?: 0.0 }.getOrDefault(0.0)
    val textBottom = container.querySelectorAll(
        ".view-lines > div, .view-zones > div, .margin-view-zones > div, .execution_output"
    ).asList().mapNotNull {
        val element = it as? HTMLElement ?: return@mapNotNull null
        if (!isOverlayVisible(element)) return@mapNotNull null
        element.getBoundingClientRect().bottom - containerRect.top
    }.maxOrNull() ?: 0.0
    val noteHeight = overlay.getBoundingClientRect().height
    val wanted = max(textBottom, headerHeight + contentHeight) + noteHeight + 36.0
    if (wanted >= containerRect.height) return
    container.style.height = "${wanted}px"
    layoutGlobalEditor()
}

private fun clipForRenderedEditorContent(padding: Double): Rect? {
    val container = visibleMonacoContainer() ?: return null
    val editor = window.asDynamic().globalEditor ?: return clipForVisibleElement(container, padding)
    val containerRect = container.getBoundingClientRect()
    val headerHeight = runCatching {
        val hover = container.querySelector(".hoverlay") as? HTMLElement ?: return@runCatching 0.0
        hover.getBoundingClientRect().height
    }.getOrDefault(0.0)
    val contentHeight = runCatching {
        (editor.getContentHeight?.invoke() as? Number)?.toDouble() ?: 0.0
    }.getOrDefault(0.0)
    val domBottom = container.querySelectorAll(
        ".view-lines > div, .view-zones > div, .margin-view-zones > div, .view-overlays > div, .margin-view-overlays > div, .execution_output"
    ).asList().mapNotNull {
        val element = it as? HTMLElement ?: return@mapNotNull null
        if (!isOverlayVisible(element)) return@mapNotNull null
        element.getBoundingClientRect().bottom - containerRect.top
    }.maxOrNull() ?: 0.0
    // A line note beside the cursor (fieldSuggest.js#lineNoteHtml, drawn into the left overlay at the
    // foot of the pane) is part of what the editor shows about its text, so an editor capture that
    // trimmed to the text alone would cut off exactly the note being captured. Only a note: the
    // overlay's other contents (the word under the cursor) keep the clip they always had.
    val noteBottom = (container.querySelector(".hoverlay-left") as? HTMLElement)
        ?.takeIf { it.querySelector(".afield-line-note") != null && isOverlayVisible(it) }
        ?.let { it.getBoundingClientRect().bottom - containerRect.top }
        ?: 0.0
    val layoutInfo = runCatching { editor.getLayoutInfo?.invoke() }.getOrNull()
    val contentLeft = (layoutInfo?.contentLeft as? Number)?.toDouble() ?: 0.0
    val scrollWidth = runCatching {
        (editor.getContentWidth?.invoke() as? Number)?.toDouble()
            ?: (editor.getScrollWidth?.invoke() as? Number)?.toDouble()
            ?: 0.0
    }.getOrDefault(0.0)
    val scrollbarWidth = runCatching {
        (layoutInfo?.verticalScrollbarWidth as? Number)?.toDouble()
            ?: (layoutInfo?.scrollbarWidth as? Number)?.toDouble()
            ?: 0.0
    }.getOrDefault(0.0)
    val domRight = container.querySelectorAll(
        ".margin, .margin-view-overlays, .line-numbers, .view-lines > div, .view-zones > div, .margin-view-zones > div, .view-overlays > div, .execution_output"
    ).asList().mapNotNull {
        val element = it as? Element ?: return@mapNotNull null
        if (!isOverlayVisible(element)) return@mapNotNull null
        val right = element.getBoundingClientRect().right - containerRect.left
        if (right > 0.0) right else null
    }.maxOrNull() ?: 0.0
    val trimmedHeight = max(
        160.0,
        max(max(domBottom, noteBottom), headerHeight + contentHeight) + 20.0
    ).coerceAtMost(containerRect.height)
    val trimmedWidth = max(
        360.0,
        max(domRight, contentLeft + scrollWidth + scrollbarWidth) + 24.0
    ).coerceAtMost(containerRect.width)
    val pageRect = Rect(
        containerRect.left,
        containerRect.top,
        trimmedWidth,
        trimmedHeight
    ).expand(max(0.0, padding)).translate(window.scrollX, window.scrollY)
    return clipForPageRect(pageRect)
}

private fun clearSelectionForScreenshot() {
    selected.toList().forEach { deselectBox(it) }
}

private const val SHOT_ISOLATION_STYLE = "field-shot-isolation"
private const val SHOT_KEEP = "field-shot-keep"
private const val SHOT_EXCLUDED = "field-shot-excluded"

/**
 * Hide everything but [box] for a capture page's picture, or undo the last such hiding when
 * [isolate] is false and [excluded] is empty. Each box screenshot first undoes the previous one,
 * so a page that captures box after box never leaves one hidden for the next. The boxes [box]
 * sits inside, and those nested inside it, stay visible: they are part of the picture.
 */
private fun isolateBoxForScreenshot(box: HTMLElement, isolate: Boolean, excluded: Set<String>) {
    document.getElementById(SHOT_ISOLATION_STYLE)?.remove()
    document.querySelectorAll(".$SHOT_KEEP, .$SHOT_EXCLUDED").asList().forEach {
        (it as? HTMLElement)?.classList?.remove(SHOT_KEEP, SHOT_EXCLUDED)
    }
    if (!isolate && excluded.isEmpty()) return
    if (isolate) {
        box.classList.add(SHOT_KEEP)
        box.querySelectorAll(".box").asList().forEach { (it as? HTMLElement)?.classList?.add(SHOT_KEEP) }
        var up = box.parentElement
        while (up != null) {
            if (up.classList.contains("box")) up.classList.add(SHOT_KEEP)
            up = up.parentElement
        }
    }
    box.querySelector(".outputArea")?.querySelectorAll(".disclosure")?.asList()?.forEach { d ->
        if ((d.asDynamic().__disclosureId as? String) in excluded) (d as? HTMLElement)?.classList?.add(SHOT_EXCLUDED)
    }
    val style = document.createElement("style")
    style.id = SHOT_ISOLATION_STYLE
    style.textContent = buildString {
        // `*` too: a hidden parent does not hide a child whose own style says visible, and output areas do.
        if (isolate) append(".box:not(.$SHOT_KEEP), .box:not(.$SHOT_KEEP) * { visibility: hidden !important; }\n")
        append(".$SHOT_EXCLUDED { display: none !important; }\n")
    }
    document.head?.appendChild(style)
}

private fun hideNotificationsForScreenshot() {
    document.querySelectorAll(".bubble").asList()
        .mapNotNull { it as? HTMLElement }
        .forEach {
            it.style.visibility = "hidden"
            it.style.opacity = "0"
            it.style.setProperty("pointer-events", "none")
        }
}

private fun disclosureInterfaceFor(container: Element): dynamic {
    val factory = js("window.disclosureInterface")
    if (factory == null || factory == js("undefined")) return null
    return runCatching { factory(container) }.getOrNull()
}

private fun openAllOutputDisclosures(outputArea: HTMLElement) {
    outputArea.style.visibility = "visible"
    outputArea.style.height = "auto"
    val contain = outputArea.querySelector(".disclosure-group") ?: return
    val inter = disclosureInterfaceFor(contain) ?: return
    val ids = contain.querySelectorAll(".disclosure").asList().mapNotNull {
        it.asDynamic().__disclosureId as? String
    }
    ids.forEach { id ->
        runCatching {
            (inter.open as (String) -> Unit).invoke(id)
        }
    }
}

/** Whether [frame] states its own height: an inline pixel height, a `height` attribute, or one it reported. */
private fun declaresIframeHeight(frame: HTMLElement): Boolean {
    val inline = frame.style.height.trim().lowercase()
    if (inline.endsWith("px") && (inline.removeSuffix("px").toDoubleOrNull() ?: 0.0) > 0.0) return true
    if ((frame.getAttribute("height")?.trim()?.toDoubleOrNull() ?: 0.0) > 0.0) return true
    return dataAttributePixelsOrZero(frame, "data-afield-intrinsic-height") > 0.0
}

/**
 * The pixel width an iframe that opted out of self-measurement (`data-afield-autosize="off"`) states
 * inline, or 0. The live panel adopts that width (`adoptDeclaredSizeForFixedPanel`), but the capture
 * measured the iframe's rect, which `width:100% !important` makes the panel's pre-capture width, so a
 * sheet's figure came out a column and a half wide while the panel in Field showed all four.
 */
private fun declaredFixedIframeWidth(element: HTMLElement): Double {
    if (element.tagName.uppercase() != "IFRAME") return 0.0
    if (element.getAttribute("data-afield-autosize")?.trim()?.lowercase() != "off") return 0.0
    val inline = element.style.width.trim().lowercase()
    if (!inline.endsWith("px")) return 0.0
    return inline.removeSuffix("px").toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
}

private fun fitOutputDisclosuresForScreenshot(outputArea: HTMLElement) {
    outputArea.style.maxHeight = "none"
    val maxDisclosureHeight = max(680.0, min(1400.0, window.innerHeight.toDouble() * 0.82))
    outputArea.querySelectorAll(".disclosure-content").asList()
        .mapNotNull { it as? HTMLElement }
        .forEach { content ->
            // A panel the live sizer fits to its content is already the height the reader sees, and
            // the sizer puts that height back on its next pass. Flooring it here (120 px for a short
            // markdown card) lasted only for the measurement: every panel below was then measured
            // too low, and a figure of two one-line cards ended in 93 px of empty canvas.
            if (sizerOwnsPanelHeight(content)) return@forEach
            content.style.maxHeight = "none"
            content.style.setProperty("overflow", "visible")
            // A panel whose frames all state their height is sized by the panel sizer exactly as the
            // reader sees it in Field; flooring or padding it here would make the figure disagree.
            val frames = content.querySelectorAll("iframe").asList().mapNotNull { it as? HTMLElement }
            if (frames.isNotEmpty() && frames.all(::declaresIframeHeight)) return@forEach
            // Likewise a panel of Field controls (`controlGroup`, `slider`, ...), even one the sizer
            // does not own: its controls state their own size, and the 260 px floor below only ever
            // added empty canvas under them.
            if (isControlsOnlyPanel(content)) return@forEach
            val scrollHeight = (content.scrollHeight as? Number)?.toDouble() ?: 0.0
            val childHeights = content.children.asList()
                .mapNotNull { child ->
                    val element = child as? HTMLElement ?: return@mapNotNull null
                    val rect = element.getBoundingClientRect()
                    val intrinsicHeight = dataAttributePixelsOrZero(element, "data-afield-intrinsic-height")
                    max(
                        max(rect.height, (element.scrollHeight as? Number)?.toDouble() ?: 0.0),
                        intrinsicHeight
                    )
                }
            val svgHeights = content.querySelectorAll("svg").asList()
                .mapNotNull { node ->
                    val svg = node as? HTMLElement ?: return@mapNotNull null
                    val rectHeight = svg.getBoundingClientRect().height
                    val scrollHeightSvg = (svg.scrollHeight as? Number)?.toDouble() ?: 0.0
                    max(rectHeight, scrollHeightSvg)
                }
            val naturalHeight = max(
                scrollHeight,
                max(
                    childHeights.maxOrNull() ?: 0.0,
                    svgHeights.maxOrNull() ?: 0.0
                )
            )
            val minimumHeight = when {
                content.querySelector("iframe") != null -> 220.0
                content.querySelector("input, textarea, select, button") != null -> 260.0
                content.querySelector("svg") != null -> 260.0
                else -> 120.0
            }
            // Iframes that state a pixel height (`terminal`, `keyframeBrowser`) are the size they asked
            // for in the live panel. The floor and slack below would stretch them, since a panel's
            // iframe is `height:100%`, and the figure would show a panel nobody sees.
            val declaredIframeHeight = declaredIframeHeightOrNull(content)
            val targetHeight = if (declaredIframeHeight != null) {
                val style = window.getComputedStyle(content)
                declaredIframeHeight + parsePixelsOrZero(style.paddingTop) + parsePixelsOrZero(style.paddingBottom)
            } else max(minimumHeight, naturalHeight + 36.0)
                .coerceAtMost(maxDisclosureHeight)
            content.style.height = "${targetHeight}px"
        }
}

/**
 * Whether `outputareas2.js`'s content auto-size owns [content]'s height (`window.fieldSizerOwnsPanelHeight`):
 * the sizer's own answer, so the screenshot preparation never floors a panel the sizer will shrink back.
 */
private fun sizerOwnsPanelHeight(content: HTMLElement): Boolean {
    val test = window.asDynamic().fieldSizerOwnsPanelHeight ?: return false
    return test(content) == true
}

/** Whether [content] shows only Field controls: a `.control-group` and no frame, canvas, picture or drawing. */
private fun isControlsOnlyPanel(content: HTMLElement): Boolean =
    content.querySelector(".control-group") != null &&
        content.querySelector("iframe, canvas, img, video, .afield-lines-output-shell") == null

/** The tallest declared pixel height, when every element in [content] is an iframe that declares one. */
private fun declaredIframeHeightOrNull(content: HTMLElement): Double? {
    val children = content.children.asList().mapNotNull { it as? HTMLElement }
    if (children.isEmpty() || children.any { it.tagName.uppercase() != "IFRAME" }) return null
    val heights = children.map { child ->
        child.style.height.trim().takeIf { it.endsWith("px") }?.removeSuffix("px")?.toDoubleOrNull() ?: return null
    }
    return heights.maxOrNull()?.takeIf { it > 0.0 }
}

private fun parsePixelsOrZero(value: String): Double = value.trim().removeSuffix("px").toDoubleOrNull() ?: 0.0

// A `data-afield-autosize="off"` frame that declares no width of its own has no width to report and
// none to contribute here. `outputareas2.js` (`fillWidthForDisclosure`) deliberately gives such a
// frame the width of the box it is under, because measuring the frame only ever returns the panel
// width it already had. Measuring it *again* on this side and then widening the box to match closes
// that loop from the outside: the box chases the panel it just widened, and a `.h2` docs figure grew
// until it hit the window-width cap. A fill frame is as wide as it is told to be; only content with
// a width of its own gets to move the box.
/**
 * Whether [element] is an iframe that fills its panel's width: `outputareas2.js`'s own test, so the
 * panel sizer and the screenshot preparation can never disagree. No output area has been built when
 * it is missing, so there is no iframe to ask about.
 */
private fun isFillWidthIframe(element: Element): Boolean {
    val test = window.asDynamic().fieldIsFillWidthIframe ?: return false
    return test(element) == true
}

private fun containsFillWidthIframe(element: Element): Boolean =
    isFillWidthIframe(element) ||
        element.querySelectorAll("iframe").asList().any { it is Element && isFillWidthIframe(it) }

private fun fitBoxWidthToOutputsForScreenshot(box: HTMLElement, outputArea: HTMLElement) {
    val currentWidth = box.getBoundingClientRect().width
    // Measure at the width the panel had before any capture touched it. Block children fill
    // whatever width they are given, so measuring at the last pass's width (+56) made every repeated
    // `screenshot-box` of the same box 56 px per panel wider than the one before.
    (outputArea.querySelectorAll(".disclosure").asList() + outputArea.querySelectorAll(".disclosure-content").asList())
        .mapNotNull { it as? HTMLElement }
        .filterNot(::containsFillWidthIframe)
        .forEach { panel ->
            val original = panel.getAttribute("data-afield-precapture-width")
            if (original == null) {
                panel.setAttribute("data-afield-precapture-width", panel.style.width)
                panel.setAttribute("data-afield-precapture-max-width", panel.style.maxWidth)
            } else {
                panel.style.width = original
                panel.style.maxWidth = panel.getAttribute("data-afield-precapture-max-width") ?: ""
            }
        }
    val maxContentWidth = outputArea.querySelectorAll(".disclosure-content").asList()
        .mapNotNull { it as? HTMLElement }
        .map { content ->
            val contentIsFillWidth = containsFillWidthIframe(content)
            val scrollW = if (contentIsFillWidth) 0.0 else content.scrollWidth.toDouble()
            val contentRect = content.getBoundingClientRect()
            val childW = content.children.asList()
                .mapNotNull { child ->
                    val element = child
                    if (!isOverlayVisible(element)) return@mapNotNull null
                    if (containsFillWidthIframe(element)) return@mapNotNull null
                    val edgeW = element.getBoundingClientRect().right - contentRect.left
                    val html = element as? HTMLElement
                    val intrinsicWidth = max(
                        html?.let { dataAttributePixelsOrZero(it, "data-afield-intrinsic-width") } ?: 0.0,
                        html?.let(::declaredFixedIframeWidth) ?: 0.0
                    )
                    max(
                        edgeW,
                        max(
                            max(
                                html?.getBoundingClientRect()?.width ?: 0.0,
                                (html?.scrollWidth as? Number)?.toDouble() ?: 0.0
                            ),
                            intrinsicWidth
                        )
                    )
                }
                .maxOrNull() ?: 0.0
            val svgW = content.querySelectorAll("svg").asList()
                .mapNotNull { node ->
                    val svg = node as? SVGElement ?: return@mapNotNull null
                    if (!isOverlayVisible(svg as Element)) return@mapNotNull null
                    val contentRight = svgContentClientRect(svg)?.right?.minus(contentRect.left) ?: 0.0
                    max(
                        max(contentRight, svg.getBoundingClientRect().right - contentRect.left),
                        svgIntrinsicWidth(svg)
                    )
                }
                .maxOrNull() ?: 0.0
            max(scrollW, max(childW, svgW))
        }
        .maxOrNull() ?: 0.0

    if (maxContentWidth <= 0.0) return

    val disclosureWidth = (maxContentWidth + 56.0)
        .coerceAtMost(max(1040.0, window.innerWidth.toDouble() * 0.94))

    // A panel holding a fill frame is already exactly as wide as it should be -- the auto-sizer gave
    // it the width of its box. Overwriting that with the width the *other* panels needed shrinks it,
    // and because the auto-size passes keep running after this and put the box width back, the panel
    // ends up wider than the clip that was measured here: the `.h2` table spilled past the right edge
    // of the figure with its `value` column outside the frame. Leave those panels alone.
    outputArea.querySelectorAll(".disclosure").asList()
        .mapNotNull { it as? HTMLElement }
        .filterNot(::containsFillWidthIframe)
        .forEach { disclosure ->
            disclosure.style.width = "${disclosureWidth}px"
            disclosure.style.maxWidth = "none"
        }
    outputArea.querySelectorAll(".disclosure-content").asList()
        .mapNotNull { it as? HTMLElement }
        .filterNot(::containsFillWidthIframe)
        .forEach { content ->
            content.style.width = "${disclosureWidth}px"
            content.style.maxWidth = "none"
        }

    val desiredWidth = (disclosureWidth + 32.0)
        .coerceAtLeast(currentWidth)
        .coerceAtMost(max(920.0, window.innerWidth.toDouble() * 0.95))

    if (desiredWidth > currentWidth + 2.0) {
        box.style.width = "${desiredWidth}px"
    }
}

private fun openNestedDisclosuresForScreenshot(targetBox: HTMLElement) {
    fun openFor(box: HTMLElement) {
        val nestedIn = box.unsafeCast<dynamic>().box_nestedIn as? String ?: return
        val parentBox = document.body
            ?.getElementsByClassName("box")
            ?.asList()
            ?.firstOrNull { it.unsafeCast<dynamic>().uid == nestedIn } as? HTMLElement ?: return
        openFor(parentBox)
        val outputArea = parentBox.getElementsByClassName("outputArea").asList().firstOrNull() as? HTMLElement ?: return
        outputArea.style.visibility = "visible"
        outputArea.style.height = "auto"
        val contain = outputArea.querySelector(".disclosure-group") ?: return
        runCatching {
            val inter = disclosureInterfaceFor(contain) ?: return@runCatching
            (inter.open as (String) -> Unit).invoke("nested")
        }
    }

    openFor(targetBox)
}

private fun revealBoxForScreenshot(
    box: HTMLElement,
    openOutputs: Boolean,
    panIntoView: Boolean,
    padding: Double
): Rect? {
    openNestedDisclosuresForScreenshot(box)
    if (openOutputs) {
        val outputArea = box.querySelector(".outputArea") as? HTMLElement
        if (outputArea != null) {
            openAllOutputDisclosures(outputArea)
            val hasIframeOutputs = outputArea.querySelector("iframe") != null
            if (!hasIframeOutputs) {
                fitOutputDisclosuresForScreenshot(outputArea)
                fitBoxWidthToOutputsForScreenshot(box, outputArea)
            }
        }
    }

    var targetRect = unionRects(collectScreenshotRects(box)) ?: return null
    if (panIntoView) {
        ensureRectVisibleForScreenshot(targetRect.expand(padding))
        targetRect = unionRects(collectScreenshotRects(box)) ?: targetRect
    }
    return targetRect
}

private fun iframeOutputRectForScreenshot(
    box: HTMLElement,
    openOutputs: Boolean,
    panIntoView: Boolean,
    padding: Double
): Rect? {
    if (!openOutputs) return null
    val outputArea = box.querySelector(".outputArea") as? HTMLElement ?: return null
    if (outputArea.querySelector("iframe") == null) return null

    openNestedDisclosuresForScreenshot(box)
    openAllOutputDisclosures(outputArea)
    fitOutputDisclosuresForScreenshot(outputArea)
    fitBoxWidthToOutputsForScreenshot(box, outputArea)

    fun iframeAwareDisclosureRect(disclosure: HTMLElement): Rect? {
        val disclosureRect = domRectToRect(disclosure.getBoundingClientRect())
        if (disclosureRect.w <= 2.0 || disclosureRect.h <= 2.0) return null
        val titleRect = disclosureTitleClientRect(disclosure)
        val bodyRect = disclosureBodyClientRect(disclosure)
        return unionRects(listOfNotNull(titleRect, bodyRect)) ?: bodyRect ?: titleRect ?: disclosureRect
    }

    fun visibleDisclosureRects(): List<Rect> =
        outputArea.querySelectorAll(".disclosure").asList()
            .mapNotNull { it as? HTMLElement }
            .filter { isOverlayVisible(it) }
            .mapNotNull(::iframeAwareDisclosureRect)
            .filter { it.w > 2.0 && it.h > 2.0 }

    var targetRect = unionRects(visibleDisclosureRects())
        ?: domRectToRect(outputArea.getBoundingClientRect())

    if (panIntoView) {
        ensureRectVisibleForScreenshot(targetRect.expand(padding))
        targetRect = unionRects(visibleDisclosureRects())
            ?: domRectToRect(outputArea.getBoundingClientRect())
    }

    return targetRect
}

private fun ensureRectVisibleForScreenshot(rect: Rect) {
    if (rect.w <= 0.0 || rect.h <= 0.0) return

    val safe = navigationSafeViewportRect(padding = 12.0, occluderGap = 10.0)
    val inset = 10.0
    val leftBound = safe.x + inset
    val rightBound = safe.right - inset
    val topBound = safe.y + inset
    val bottomBound = safe.bottom - inset

    var dx = 0.0
    var dy = 0.0

    if (rect.w >= rightBound - leftBound) {
        dx = leftBound - rect.x
    } else if (rect.x < leftBound) {
        dx = leftBound - rect.x
    } else if (rect.right > rightBound) {
        dx = rightBound - rect.right
    }

    if (rect.h >= bottomBound - topBound) {
        dy = topBound - rect.y
    } else if (rect.y < topBound) {
        dy = topBound - rect.y
    } else if (rect.bottom > bottomBound) {
        dy = bottomBound - rect.bottom
    }

    if (abs(dx) < 0.5 && abs(dy) < 0.5) return
    applyViewportTranslation(
        nextX = mainTranslation[0] + dx,
        nextY = mainTranslation[1] + dy,
        panning = false,
        refreshSpatial = false,
        syncServer = true
    )
}

private fun globalEditorText(): String? = runCatching {
    val editor = window.asDynamic().globalEditor ?: return@runCatching null
    val model = editor.getModel?.invoke() ?: return@runCatching null
    model.getValue?.invoke() as? String
}.getOrNull()

private fun boxPropertyText(box: HTMLElement, property: String): String? = runCatching {
    box.asDynamic()[property] as? String
}.getOrNull()

private fun normalizeEditorSyncText(text: String?): String? =
    text?.replace("\r\n", "\n")?.trimEnd('\n')

private fun layoutGlobalEditor() {
    runCatching {
        val editor = window.asDynamic().globalEditor ?: return@runCatching
        editor.layout?.invoke()
    }
}

/**
 * A still of the editor must not land in the dark half of the caret's blink (Monaco's default
 * `cursorBlinking: "blink"`), which it did about half the time: hold the caret solid while a capture is
 * prepared and taken, and put the editor's own setting back afterwards ([restoreCaptureCursorBlinking],
 * which the JVM calls once the screenshot is written). Only the capture page's editor is touched.
 *
 * Held solid, Field's caret — a red *block* (`cursorStyle: "block"` in BootstrapMonacoInit) — covered the
 * character under it in every capture, and after a run the caret sits at line 1, column 1, so a figure's
 * first word lost its first letter (`box` read `ox`, `spawn` `pawn`, lua.md 2026-09-30). So a capture
 * also draws the caret as a thin line, which marks the line a note is about and hides nothing.
 */
private fun holdCaretSolidForCapture() {
    val w = window.asDynamic()
    val editor = w.globalEditor ?: return
    if (w.__afieldCaptureCursorBlinking == undefined) {
        val current = runCatching { editor.getRawOptions().cursorBlinking as? String }.getOrNull()
        w.__afieldCaptureCursorBlinking = current ?: "blink"
        val style = runCatching { editor.getRawOptions().cursorStyle as? String }.getOrNull()
        w.__afieldCaptureCursorStyle = style ?: "block"
    }
    runCatching { editor.updateOptions(js("({ cursorBlinking: 'solid', cursorStyle: 'line-thin' })")) }
}

@OptIn(ExperimentalJsExport::class)
@JsExport
fun restoreCaptureCursorBlinking() {
    val w = window.asDynamic()
    val previous = w.__afieldCaptureCursorBlinking as? String ?: return
    val editor = w.globalEditor
    if (editor != null) {
        val options = js("({})")
        options.cursorBlinking = previous
        options.cursorStyle = (w.__afieldCaptureCursorStyle as? String) ?: "block"
        runCatching { editor.updateOptions(options) }
    }
    w.__afieldCaptureCursorBlinking = undefined
    w.__afieldCaptureCursorStyle = undefined
}

@Suppress("unused")
private val installRestoreCaptureCursorBlinking = run {
    window.asDynamic().afieldRestoreCaptureCursorBlinking = ::restoreCaptureCursorBlinking
}

private fun prepareMonacoForScreenshotLayout() {
    holdCaretSolidForCapture()
    val container = document.querySelector(".monaco-editor-container") as? HTMLElement ?: return
    val targetWidth = min(860.0, max(760.0, window.innerWidth.toDouble() * 0.38))
    val targetHeight = min(1200.0, max(840.0, window.innerHeight.toDouble() * 0.72))
    container.style.top = "12px"
    container.style.right = "12px"
    container.style.width = "${targetWidth}px"
    container.style.height = "${targetHeight}px"
}

private fun syncEditorToBoxForScreenshot(box: HTMLElement, property: String): Boolean {
    val w = window.asDynamic()
    val editor = w.globalEditor ?: return false
    val monacoValue = w.globalMonaco
    val code = boxPropertyText(box, property) ?: ""

    val selectedArray = eval("[]")
    selectedArray.push(box)
    w.currentSelectedCode = selectedArray
    w.currentSelectedProperty = property
    w.selectedProperty = property

    val language = when (property) {
        "code" -> (box.asDynamic().code_language as? String) ?: monacoFindLanguageForPropertyName(property)
        "contents" -> (box.asDynamic().contents_language as? String) ?: monacoFindLanguageForPropertyName(property)
        else -> monacoFindLanguageForPropertyName(property)
    }

    runCatching { w.clear(editor) }
    runCatching { w.pauseLineTracking() }
    runCatching { editor.setValue(code.replace("\r\n", "\n")) }
    runCatching { editor.getModel()?.setEOL(0) }
    runCatching { monacoValue?.editor?.setModelLanguage(editor.getModel(), language.lowercase()) }
    runCatching { monacoRenderPropertyOverlay(editor, property, language) }
    runCatching { editor.setScrollTop(0) }
    runCatching { editor.setScrollLeft(0) }
    runCatching { editor.setPosition(js("{ lineNumber: 1, column: 1 }")) }
    runCatching { editor.revealLineNearTop(1) }
    runCatching { w.unpauseLineTracking() }
    layoutGlobalEditor()
    return true
}

/**
 * Replaces the selection with [boxes], in order, showing [property] in the editor rather than
 * whatever the property-stickiness rules would pick. [SelectionHistory] restores entries this way.
 */
internal fun restoreSelection(boxes: List<HTMLElement>, property: String) {
    selected.toList().forEach { deselectBox(it) }
    selectedProperty = property
    window.unsafeCast<dynamic>().selectedProperty = property
    explicitPropertySelectionInProgress = true
    try {
        boxes.forEach { selectBox(it) }
    } finally {
        explicitPropertySelectionInProgress = false
    }
}

private fun switchSelectionToProperty(
    uid: String,
    property: String,
    syncEditor: Boolean = false,
    applyScreenshotLayout: Boolean = false
): Boolean {
    val box = findBoxElementByUid(uid) ?: return false
    selected.toList().forEach {
        if (it != box) {
            deselectBox(it)
        }
    }
    selectedProperty = property
    window.unsafeCast<dynamic>().selectedProperty = selectedProperty
    if (!selected.contains(box)) {
        explicitPropertySelectionInProgress = true
        try {
            selectBox(box)
        } finally {
            explicitPropertySelectionInProgress = false
        }
    } else {
        window.unsafeCast<dynamic>().selectedList = selectedList
        selectionContextChanged()
    }
    if (!syncEditor) return true
    runCatching { switchToMonaco() }
    if (applyScreenshotLayout) {
        prepareMonacoForScreenshotLayout()
    }
    layoutGlobalEditor()
    return window.asDynamic().globalEditor != null
}

private fun openNestedDisclosuresForNavigation(targetBox: HTMLElement) {
    fun openFor(box: HTMLElement) {
        val nestedIn = box.unsafeCast<dynamic>().box_nestedIn as? String ?: return
        val parentBox = findBoxElementByUid(nestedIn) ?: return
        openFor(parentBox)

        val outputArea = parentBox.getElementsByClassName("outputArea").asList().firstOrNull() as? HTMLElement ?: return
        outputArea.style.visibility = "visible"
        outputArea.style.height = "auto"

        val contain = outputArea.querySelector(".disclosure-group") ?: return
        val inter = disclosureInterfaceFor(contain) ?: return
        runCatching {
            (inter.open as (String) -> Unit).invoke("nested")
        }.onFailure {
            console.info("[nav] failed to open nested disclosure", it)
        }
    }

    openFor(targetBox)
}

internal fun navigateToBoxProperty(
    uid: String,
    property: String = "code",
    scrollToLine: Int? = null,
    highlightLine: Int? = null,
    syncEditor: Boolean = true,
    center: Boolean = false,
    column: Int = -1,
    endColumn: Int = -1
): Boolean {
    val box = findBoxElementByUid(uid) ?: return false
    openNestedDisclosuresForNavigation(box)
    switchSelectionToProperty(uid, property, syncEditor = syncEditor)
    val targetLine = scrollToLine ?: highlightLine

    setTimeout({
        runCatching {
            if (center) centerBoxForMarkdownNavigation(box) else ensureBoxVisibleForNavigation(box)
        }.onFailure {
            console.info("[nav] failed to scroll to box", it)
        }
    }, 50)

    if (targetLine != null) {
        setTimeout({
            val w = window.unsafeCast<dynamic>()
            val editor = w.globalEditor
            val monaco = w.globalMonaco
            if (editor != null && editor != undefined && monaco != null && monaco != undefined) {
                runCatching {
                    editor.revealLineInCenter(targetLine)
                    val lineToHighlight = highlightLine ?: targetLine
                    // A column range selects that stretch of the line (a study card's number) and hands
                    // the keyboard to the editor, so typing replaces it.
                    val from = if (column > 0) column else 1
                    val to = if (column > 0 && endColumn > column) endColumn else from
                    val range = js("new monaco.Range(lineToHighlight, from, lineToHighlight, to)")
                    editor.setSelection(range)
                    editor.revealLineInCenter(lineToHighlight)
                    if (column > 0) editor.focus()
                }.onFailure {
                    console.info("[nav] failed to scroll to line", it)
                }
            }
        }, 100)
    }

    return true
}

/** Reveal a box's output without selecting its code or changing a viewer camera. */
private fun revealBoxOutputs(uid: String, requestedOutput: HTMLElement? = null): Boolean {
    val box = findBoxElementByUid(uid) ?: return false
    openNestedDisclosuresForNavigation(box)
    val area = box.querySelector(".outputArea") as? HTMLElement ?: return false
    openAllOutputDisclosures(area)
    setTimeout({
        // outputArea is a zero-width positioning anchor. Navigate to rendered
        // content, preferably the requested viewer, rather than that anchor.
        val target = requestedOutput?.takeIf { area.contains(it) }
            ?: area.querySelector(".disclosure-content") as? HTMLElement
            ?: box
        ensureBoxVisibleForNavigation(target)
    }, 50)
    return true
}

// Reuse the canvas/disclosure navigation used by links, without opening source for output review.
private fun navigateDocumentBox(req: DocumentBoxNavigation, done: (DocumentBoxNavigationResult) -> Unit) {
    fun fail(message: String, channels: List<String> = emptyList()) = done(DocumentBoxNavigationResult(
        false, req.uid, req.surface, req.channel, channels, message))
    val box = findBoxElementByUid(req.uid) ?: return fail("Box is not present in this document view.")
    var chosenChannel = req.channel
    val target: HTMLElement
    when (req.surface) {
        "editor" -> {
            navigateToBoxProperty(req.uid, req.property, req.line, req.line, center=true)
            target = box
        }
        "box" -> {
            openNestedDisclosuresForNavigation(box)
            centerBoxForMarkdownNavigation(box)
            target = box
        }
        "output" -> {
            val area = box.querySelector(".outputArea") as? HTMLElement
                ?: return fail("No output is displayed. Run its source box first.")
            val group = area.querySelector(".disclosure-group") ?: return fail("No output channels are available.")
            val disclosures = group.children.asList().filter { it.classList.contains("disclosure") }
            val channels = disclosures.mapNotNull { it.asDynamic().__disclosureId as? String }
            if (chosenChannel.isBlank()) {
                if (channels.size != 1) return fail("Specify an output channel.", channels)
                chosenChannel = channels.single()
            }
            val disclosure = disclosures.firstOrNull { it.asDynamic().__disclosureId == chosenChannel }
                ?: return fail("Output channel is unavailable. Choose a listed channel or run its source box first.", channels)
            target = disclosure.querySelector(".disclosure-content") as? HTMLElement
                ?: return fail("Output channel has no rendered content.", channels)
            val api = disclosureInterfaceFor(group) ?: return fail("Output controls are not ready.", channels)
            openNestedDisclosuresForNavigation(box)
            area.style.visibility = "visible"
            area.style.height = "auto"
            (api.open as (String) -> Unit).invoke(chosenChannel)

        }
        else -> return fail("surface must be editor, box, or output")
    }
    val began = window.performance.now()
    var lastWidth = -1.0
    var lastHeight = -1.0
    var changedAt = began
    fun finish() {
        val rect = target.getBoundingClientRect()
        val safe = navigationSafeViewportRect()
        val visible = rect.width > 0 && rect.height > 0 && rect.right > safe.x && rect.left < safe.right &&
            rect.bottom > safe.y && rect.top < safe.bottom && window.getComputedStyle(target).visibility != "hidden"
        done(DocumentBoxNavigationResult(visible, req.uid, req.surface, chosenChannel,
            message=if (visible) "Revealed in a connected Field document view." else "Target is not visible in this frontend.",
            visible=visible))
    }
    // Opening a disclosure can grow its initial 480px width after iframe load.
    // Centre its settled size, then verify it stayed stable throughout the pan.
    fun settle() {
        val rect = target.getBoundingClientRect()
        val now = window.performance.now()
        if (now - began > 4000) { fail("Output layout did not settle. Wait for it to load, then retry."); return }
        if (abs(rect.width-lastWidth) > 1 || abs(rect.height-lastHeight) > 1) {
            lastWidth=rect.width; lastHeight=rect.height; changedAt=now
        }
        val loading = target.querySelectorAll("iframe").asList().any { frame ->
            runCatching { frame.asDynamic().contentDocument?.readyState == "loading" }.getOrDefault(false)
        }
        if (now-changedAt < 300 || loading) { window.setTimeout({ settle() }, 100); return }
        centerBoxForMarkdownNavigation(target)
        window.setTimeout({
            val after = target.getBoundingClientRect()
            if (abs(after.width-lastWidth) > 1 || abs(after.height-lastHeight) > 1) settle() else finish()
        }, 480)
    }
    if (req.surface == "output") settle() else window.setTimeout({ finish() }, 600)
}

private fun editorIsSyncedFor(box: HTMLElement, property: String): Boolean {
    val expected = boxPropertyText(box, property)?.takeIf { it.isNotBlank() } ?: return true
    val actual = globalEditorText() ?: return false
    return normalizeEditorSyncText(actual) == normalizeEditorSyncText(expected)
}

private fun editorHasRenderableContentFor(box: HTMLElement, property: String): Boolean {
    val expected = normalizeEditorSyncText(boxPropertyText(box, property)) ?: return true
    val actual = normalizeEditorSyncText(globalEditorText())
    if (actual == expected) return true
    if (actual != null && actual.isBlank()) return false

    val expectedFirst = expected.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
    val actualFirst = actual?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
    if (expectedFirst != null && expectedFirst == actualFirst) return true

    val editorDomText = runCatching {
        val container = visibleMonacoContainer() ?: return@runCatching null
        val lines = container.querySelector(".view-lines") ?: return@runCatching null
        lines.textContent?.replace('\u00A0', ' ')
    }.getOrNull()
    val editorFirst = editorDomText
        ?.lineSequence()
        ?.firstOrNull { it.isNotBlank() }
        ?.trim()
    return editorFirst != null && expectedFirst != null && editorFirst.startsWith(expectedFirst)
}

private fun editorSyncDebug(box: HTMLElement, property: String): String {
    val expected = normalizeEditorSyncText(boxPropertyText(box, property))
    val actual = normalizeEditorSyncText(globalEditorText())
    val visible = visibleMonacoContainer() != null
    val editorExists = window.asDynamic().globalEditor != null
    val domText = runCatching {
        val container = document.querySelector(".monaco-editor-container") as? HTMLElement ?: return@runCatching null
        val lines = container.querySelector(".view-lines") ?: return@runCatching null
        lines.textContent?.replace('\u00A0', ' ')
    }.getOrNull()
    val expectedFirst = expected?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
    val actualFirst = actual?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
    val domFirst = domText?.lineSequence()?.firstOrNull { it.isNotBlank() }?.trim()
    return buildString {
        append("editor=")
        append(editorExists)
        append(" visible=")
        append(visible)
        append(" expectedLen=")
        append(expected?.length ?: -1)
        append(" actualLen=")
        append(actual?.length ?: -1)
        append(" expectedFirst=")
        append(expectedFirst ?: "<null>")
        append(" actualFirst=")
        append(actualFirst ?: "<null>")
        append(" domFirst=")
        append(domFirst ?: "<null>")
    }
}

/**
 * The one writer of the canvas camera: moves [pane]'s column and row to ([nextX], [nextY]) and
 * sets the shared zoom, then brings every layer that copies the camera along.
 */
private fun applyViewportTranslation(
    nextX: Double,
    nextY: Double,
    panning: Boolean = false,
    refreshSpatial: Boolean = true,
    syncServer: Boolean = true,
    zoom: Double = mainZoom,
    pane: CanvasPane = CanvasCamera.main
) {
    val previousZoom = mainZoom
    val zoomChanged = zoom != previousZoom
    CanvasCamera.zoom = zoom
    CanvasCamera.setTranslation(pane, nextX, nextY)
    CanvasCamera.constrain(pane, previousZoom)
    CanvasCamera.applyTransforms()
    syncInitialPlaceholderLayerTransform()

    updateBackgroundGrid(mainTranslation[0], mainTranslation[1], panning = panning)

    if (syncServer) {
        sendViewportsToServer()
    }

    drawingLayerViewportChanged()
    canvasGestures.requestConnectionGroupRebuild(translationOnly = !zoomChanged)
    repositionSlideNoteOverlayIfVisible()
    if (refreshSpatial && spatialNavActive) {
        refreshSpatialNavTargets()
    }
}

/**
 * Tell the server what the canvas shows. `viewport` keeps its meaning from before panes and zoom:
 * the main pane shows the world rect `(-x, -y, w, h)`, now in world units at any zoom. `viewports`
 * is every pane's visible world rect `(x, y, w, h)`, in pane order, the main (bottom-right) pane last.
 */
internal fun sendViewportsToServer() {
    // A presentation figure shows one box, not the canvas; Box.viewport stays the author's.
    if (figureModeActive) return
    val v = CanvasCamera.main.visibleWorldRect()
    send(
        Message("set-viewport").payload(
            Set_rect(uid = "root", property = "viewport", value = Rect(-v.x, -v.y, v.w, v.h))
        )
    )
    send(
        Message("set-viewports").payload(
            Set_rects(CanvasCamera.panes.map { Set_rect(uid = "root", property = "viewports", value = it.visibleWorldRect()) })
        )
    )
}

/** Moves the main pane's camera, for callers outside this file (bookmark restore). */
fun moveCanvasCamera(nextX: Double, nextY: Double, zoom: Double = mainZoom) {
    cancelNavigationPanAnimation()
    applyViewportTranslation(nextX, nextY, zoom = zoom.coerceIn(MIN_CANVAS_ZOOM, MAX_CANVAS_ZOOM))
}

/**
 * Moves the main pane's camera for a canvas flight ([afield.app.canvas.CanvasFlightClient]). Unlike
 * [moveCanvasCamera] it stops no flight, and it never dims the editor or brightens the grid as a pan
 * does, so a filmed frame depends on the flight's clock alone. The server hears of it when [settled].
 */
internal fun flyCanvasCamera(nextX: Double, nextY: Double, zoom: Double, settled: Boolean) {
    applyViewportTranslation(nextX, nextY, syncServer = settled, zoom = zoom.coerceIn(MIN_CANVAS_ZOOM, MAX_CANVAS_ZOOM))
}

/** Pans the pane under the pointer by a screen delta (wheel and middle-drag). */
private fun panCanvasBy(dx: Double, dy: Double, pane: CanvasPane) {
    cancelNavigationPanAnimation()
    applyViewportTranslation(pane.tx + dx, pane.ty + dy, panning = true, pane = pane)
}

/** The drawing layer was panned or zoomed from inside Excalidraw; move Field's canvas to match. */
fun panViewportForDrawingLayer(nextX: Double, nextY: Double, zoom: Double, pane: CanvasPane = CanvasCamera.main) {
    if (nextX == pane.tx && nextY == pane.ty && zoom == mainZoom) return
    cancelNavigationPanAnimation()
    val clamped = zoom.coerceIn(MIN_CANVAS_ZOOM, MAX_CANVAS_ZOOM)
    if (clamped == zoom) {
        applyViewportTranslation(nextX, nextY, zoom = zoom, pane = pane)
    } else {
        // Excalidraw's range is wider than Field's. Keep the world point at the pane centre
        // fixed while clamping, or the translation (computed for the unclamped zoom) would jump.
        val r = pane.rect
        val cx = r.x + r.w / 2.0
        val cy = r.y + r.h / 2.0
        val worldX = (cx - nextX) / zoom
        val worldY = (cy - nextY) / zoom
        applyViewportTranslation(cx - worldX * clamped, cy - worldY * clamped, zoom = clamped, pane = pane)
    }
}

/**
 * Zooms the canvas to [zoom], keeping the world point under screen point ([anchorX], [anchorY])
 * where it is.
 */
fun setCanvasZoom(zoom: Double, anchorX: Double, anchorY: Double) {
    val next = zoom.coerceIn(MIN_CANVAS_ZOOM, MAX_CANVAS_ZOOM)
    if (next == mainZoom) return
    val pane = CanvasCamera.paneAt(anchorX, anchorY)
    val worldX = pane.worldX(anchorX)
    val worldY = pane.worldY(anchorY)
    cancelNavigationPanAnimation()
    applyViewportTranslation(anchorX - worldX * next, anchorY - worldY * next, zoom = next, pane = pane)
    bumpBackgroundVisibility()
}

@OptIn(ExperimentalJsExport::class)
@JsExport
fun resetCanvasZoom() {
    val r = CanvasCamera.main.rect
    setCanvasZoom(1.0, r.x + r.w / 2.0, r.y + r.h / 2.0)
}

private fun registerCanvasZoomActions() {
    val reset: dynamic = js("({})")
    reset.id = "reset-canvas-zoom"
    reset.label = "Reset Canvas Zoom"
    reset.detail = "Return the canvas to 100%, keeping the centre of the window where it is"
    reset.run = { resetCanvasZoom() }
    val builtin = allActions.builtin ?: js("[]")
    builtin.push(reset)
    val interrupt: dynamic = js("({})")
    interrupt.id = "interrupt-box"
    interrupt.label = "Interrupt Running Box"
    interrupt.detail = "Throw out of box code that never returns (a runaway loop or recursion), so Field runs again"
    interrupt.run = { send("interrupt-box", js("({})")) }
    builtin.push(interrupt)
    val dream: dynamic = js("({})")
    dream.id = "consolidate-ai4-memory"
    dream.label = "Consolidate AI4 Memory"
    dream.detail = "Have AI4 check its memory notes against the chats since its last pass, and fix, merge or add notes"
    dream.run = { send("ai4-memory-dream", js("({})")) }
    builtin.push(dream)
    val frame: dynamic = js("({})")
    frame.id = "frame-selected"
    frame.label = "Frame Selected"
    frame.detail = "Bring the selected boxes and their open output panels into view, clear of the editor"
    frame.keys = "alt+f"
    frame.run = { frameSelected() }
    builtin.push(frame)
    val fit: dynamic = js("({})")
    fit.id = "fit-selected"
    fit.label = "Fit Selected"
    fit.detail = "Zoom in or out until the selected boxes and their open output panels fill the space beside the editor, open or not"
    fit.keys = "alt+shift+f"
    fit.run = { fitSelected() }
    builtin.push(fit)
    val snapping: dynamic = js("({})")
    snapping.id = "toggle-box-snapping"
    snapping.label = "Toggle Box Snapping"
    snapping.detail = "Snap boxes to each other while dragging and resizing, as Caps Lock does"
    snapping.run = { boxSnappingSystem.toggleFromCommand() }
    builtin.push(snapping)
    registerBoxLayoutActions(builtin)
    // Each split command's palette preview is a live thumbnail of what it will do (canvasSplitPreview.kt).
    val splitDocs = mutableMapOf<String, Pair<String, String>>()
    window.asDynamic().canvasSplitPreview = { id: String ->
        splitDocs[id]?.let { (label, detail) -> CanvasSplitPreview.html(id, label, detail) } ?: ""
    }
    fun splitAction(id: String, label: String, detail: String, run: () -> Unit) {
        val action: dynamic = js("({})")
        action.id = id
        action.label = label
        action.detail = detail
        action.docJs = "window.canvasSplitPreview('$id')"
        action.run = run
        splitDocs[id] = label to detail
        builtin.push(action)
    }
    // The pointer is where the divider goes, and the pane it is over is the one a pane command
    // acts on; from the palette that is where it was before opening it.
    fun pointer(): Pair<Double, Double> {
        val view = CanvasCamera.main.rect
        val px = CanvasCamera.lastPointerX.takeIf { !it.isNaN() } ?: (view.x + view.w * 0.3)
        val py = CanvasCamera.lastPointerY.takeIf { !it.isNaN() } ?: (view.y + view.h * 0.3)
        return px to py
    }
    fun addDividers(vertical: Boolean, horizontal: Boolean) {
        val (px, py) = pointer()
        val problems = listOfNotNull(
            if (vertical) CanvasCamera.addDivider(true, px) else null,
            if (horizontal) CanvasCamera.addDivider(false, py) else null
        )
        problems.firstOrNull()?.let { notify(it, "command") }
    }
    fun paneCommand(run: (CanvasPane) -> Unit) {
        if (!CanvasCamera.isSplit) {
            notify("The canvas is not split", "command")
            return
        }
        val (px, py) = pointer()
        run(CanvasCamera.paneAt(px, py))
    }
    splitAction("split-canvas-here", "Split Canvas Here",
        "Add a column divider and a row divider at the pointer. Panes in a row scroll up and down together, panes in a column side to side together") {
        addDividers(vertical = true, horizontal = true)
    }
    splitAction("split-canvas-columns-here", "Split Canvas Columns Here",
        "Add a column divider at the pointer (up to two); panes side by side scroll up and down together") {
        addDividers(vertical = true, horizontal = false)
    }
    splitAction("split-canvas-rows-here", "Split Canvas Rows Here",
        "Add a row divider at the pointer (up to two); panes one above the other scroll side to side together") {
        addDividers(vertical = false, horizontal = true)
    }
    splitAction("remove-canvas-split", "Remove Canvas Split", "Return the canvas to a single pane; every box stays where it is") {
        CanvasCamera.splitAt(null, null)
    }
    splitAction("unlink-pane", "Unlink Pane",
        "The pane under the pointer scrolls on its own, in both directions; its dividers turn dashed") {
        paneCommand { CanvasCamera.unlinkPane(it, horizontally = true, vertically = true) }
    }
    splitAction("unlink-pane-horizontally", "Unlink Pane Horizontally",
        "The pane under the pointer scrolls side to side on its own instead of with its column") {
        paneCommand { CanvasCamera.unlinkPane(it, horizontally = true, vertically = false) }
    }
    splitAction("unlink-pane-vertically", "Unlink Pane Vertically",
        "The pane under the pointer scrolls up and down on its own instead of with its row") {
        paneCommand { CanvasCamera.unlinkPane(it, horizontally = false, vertically = true) }
    }
    splitAction("relink-pane", "Relink Pane",
        "The pane under the pointer scrolls with its row and column again, jumping to where they are") {
        paneCommand { CanvasCamera.relinkPane(it) }
    }
    allActions.builtin = builtin
    updateActions()
    window.asDynamic().frameSelected = ::frameSelected
    window.asDynamic().frameControlElement = { element: HTMLElement ->
        val r = element.getBoundingClientRect()
        if (r.width > 0.0 && r.height > 0.0) {
            frameRectsInPane(listOf(Rect(r.left, r.top, r.width, r.height)), CanvasCamera.paneOf(element))
        }
    }
    window.asDynamic().setCanvasZoom = ::setCanvasZoom
    window.asDynamic().resetCanvasZoom = ::resetCanvasZoom
    window.asDynamic().moveCanvasCamera = { x: Double, y: Double, zoom: Double -> moveCanvasCamera(x, y, zoom) }
    window.asDynamic().canvasZoom = { mainZoom }
    window.asDynamic().splitCanvasAt = { cx: Double?, cy: Double? -> CanvasCamera.splitAt(cx, cy) }
    // For tests: what the palette commands do, at an explicit position or pane.
    window.asDynamic().addCanvasDivider = { vertical: Boolean, client: Double -> CanvasCamera.addDivider(vertical, client) }
    window.asDynamic().unlinkCanvasPane = { col: Int, row: Int, h: Boolean, v: Boolean ->
        CanvasCamera.panes.firstOrNull { it.col == col && it.row == row }?.let { CanvasCamera.unlinkPane(it, h, v) }
    }
    window.asDynamic().relinkCanvasPane = { col: Int, row: Int ->
        CanvasCamera.panes.firstOrNull { it.col == col && it.row == row }?.let { CanvasCamera.relinkPane(it) }
    }
    window.asDynamic().canvasPanesState = { CanvasCamera.state() }
    CanvasCamera.onCameraLayoutChanged = {
        applyViewportTranslation(mainTranslation[0], mainTranslation[1])
        canvasGestures.requestConnectionGroupRebuild(translationOnly = false)
    }
}

/** Overlays [frameSelected] keeps the selection out from under, in screen space. */
private val FRAME_OCCLUDERS = listOf(
    ".monaco-editor-container", ".docs-iframe-container", "#document-guide",
    ".field-panel.is-visible", ".macro-recorder-panel.is-visible"
)

/**
 * The screen rectangles of [box] and of each of its open output panels.
 */
private fun frameRectsFor(box: HTMLElement): List<Rect> {
    val rects = mutableListOf<Rect>()
    val r = box.getBoundingClientRect()
    if (r.width > 0.0 && r.height > 0.0) rects += Rect(r.left, r.top, r.width, r.height)
    val outputArea = box.getElementsByClassName("outputArea").asList().firstOrNull() as? HTMLElement
    if (outputArea != null && window.getComputedStyle(outputArea).visibility != "hidden") {
        outputArea.querySelectorAll(".disclosure").asList().forEach { node ->
            val d = (node as? HTMLElement)?.getBoundingClientRect() ?: return@forEach
            if (d.width > 0.0 && d.height > 0.0) rects += Rect(d.left, d.top, d.width, d.height)
        }
    }
    return rects
}

/**
 * Where the code editor is, or would be if it were open. A hidden editor keeps its last position
 * and size (it is only made invisible); before it has ever been laid out this is field.css's
 * default placement.
 */
private fun editorReservedRect(): Rect {
    val container = document.querySelector(".monaco-editor-container") as? HTMLElement
    val r = container?.getBoundingClientRect()
    if (r != null && r.width > 1.0 && r.height > 1.0) return Rect(r.left, r.top, r.width, r.height)
    val vw = window.innerWidth.toDouble()
    val vh = window.innerHeight.toDouble()
    val w = max(min(420.0, vw - 20.0), max(420.0, 0.4 * vw - 60.0)).coerceAtMost(vw - 20.0)
    return Rect(vw - 10.0 - w, 10.0, w, vh - 20.0)
}

/**
 * The parts of the window not covered by [FRAME_OCCLUDERS]: each overlay splits every free
 * rectangle it touches into the strips left, right, above and below it. With [reserveEditor] the
 * editor's space counts as covered even while the editor is closed.
 */
private fun frameFreeSpaces(
    pane: CanvasPane,
    padding: Double = 16.0,
    gap: Double = 14.0,
    reserveEditor: Boolean = false
): List<Rect> {
    val p = pane.rect
    var spaces = listOf(Rect(p.x + padding, p.y + padding, p.w - 2 * padding, p.h - 2 * padding))
    val overlays = FRAME_OCCLUDERS.flatMap { selector ->
        document.querySelectorAll(selector).asList().mapNotNull { node ->
            val overlay = node as? HTMLElement ?: return@mapNotNull null
            if (reserveEditor && overlay.classList.contains("monaco-editor-container")) return@mapNotNull null
            if (!isOverlayVisible(overlay)) return@mapNotNull null
            val r = overlay.getBoundingClientRect()
            if (r.width <= 0.0 || r.height <= 0.0) null else Rect(r.left, r.top, r.width, r.height)
        }
    } + listOfNotNull(if (reserveEditor) editorReservedRect() else null)
    for (r in overlays) {
        val o = Rect(r.x - gap, r.y - gap, r.w + 2 * gap, r.h + 2 * gap)
        spaces = spaces.flatMap { a ->
            if (o.x >= a.x + a.w || o.x + o.w <= a.x || o.y >= a.y + a.h || o.y + o.h <= a.y) listOf(a)
            else listOf(
                Rect(a.x, a.y, o.x - a.x, a.h),
                Rect(o.x + o.w, a.y, a.x + a.w - (o.x + o.w), a.h),
                Rect(a.x, a.y, a.w, o.y - a.y),
                Rect(a.x, o.y + o.h, a.w, a.y + a.h - (o.y + o.h))
            ).filter { it.w >= 120 && it.h >= 120 }
        }
    }
    return spaces
}

private var frameAnimationGeneration = 0

/**
 * Frames the selection: the selected boxes and their open output panels are moved into the
 * largest part of the window the editor, the docs overlay and Field's panels leave uncovered,
 * zooming out if they do not fit (and back towards 100% if the canvas was zoomed out further
 * than needed; never further in than that). When no uncovered part can show them at even half
 * the size the whole window could, the whole window is used and the editor is allowed to cover
 * some of it.
 */
@OptIn(ExperimentalJsExport::class)
@JsExport
fun frameSelected() {
    val boxes = selected.toList()
    if (boxes.isEmpty()) {
        notify("Select a box to frame", "command")
        return
    }
    val rects = boxes.flatMap { frameRectsFor(it) }
    if (rects.isEmpty()) return
    val pane = CanvasCamera.paneOf(boxes.first())
    frameRectsInPane(rects, pane)
}

/**
 * Fits the selection: like [frameSelected], but the zoom goes in as well as out, until the
 * selected boxes and their open output panels just fill the part of the window beside the editor.
 * That space is kept for the editor whether it is open or not, so opening it afterwards covers
 * nothing; the docs overlay and Field's panels are avoided only while they are showing.
 */
@OptIn(ExperimentalJsExport::class)
@JsExport
fun fitSelected() {
    val boxes = selected.toList()
    if (boxes.isEmpty()) {
        notify("Select a box to fit", "command")
        return
    }
    val rects = boxes.flatMap { frameRectsFor(it) }
    if (rects.isEmpty()) return
    frameRectsInPane(rects, CanvasCamera.paneOf(boxes.first()), fit = true)
}

/**
 * Centre a target in the same uncovered pane space used by Frame Selected. With [fit] the zoom is
 * whatever makes the target fill that space (within the canvas zoom limits), the editor's space is
 * reserved even while it is closed, and the whole window is used only when nothing else is left.
 */
private fun frameRectsInPane(rects: List<Rect>, pane: CanvasPane, fit: Boolean = false) {
    val z0 = pane.zoom
    val t0x = pane.tx
    val t0y = pane.ty
    // The target in world coordinates, so the fit does not depend on the zoom we start from.
    val wx = (rects.minOf { it.x } - t0x) / z0
    val wy = (rects.minOf { it.y } - t0y) / z0
    val ww = (rects.maxOf { it.x + it.w } - t0x) / z0 - wx
    val wh = (rects.maxOf { it.y + it.h } - t0y) / z0 - wy

    val ceiling = if (fit) MAX_CANVAS_ZOOM else max(z0, 1.0)
    val margin = if (fit) 0.9 else 0.94
    fun zoomFor(space: Rect) = min(ceiling, margin * min(space.w / ww, space.h / wh)).coerceIn(MIN_CANVAS_ZOOM, MAX_CANVAS_ZOOM)
    val p = pane.rect
    val whole = Rect(p.x + 16.0, p.y + 16.0, p.w - 32.0, p.h - 32.0)
    val free = frameFreeSpaces(pane, reserveEditor = fit).maxWithOrNull(compareBy<Rect>({ zoomFor(it) }, { it.w * it.h }))
    val space = when {
        free == null -> whole
        fit || zoomFor(free) >= 0.5 * zoomFor(whole) -> free
        else -> whole
    }
    val z1 = zoomFor(space)
    val t1x = space.x + space.w / 2 - (wx + ww / 2) * z1
    val t1y = space.y + space.h / 2 - (wy + wh / 2) * z1

    // The target's centre travels in a straight line on screen while zoom moves geometrically.
    animateCanvasCamera(pane, t1x, t1y, z1, wx + ww / 2, wy + wh / 2, 420.0)
}

/**
 * Glides the main pane's camera to translation ([nextX], [nextY]) at [zoom] over [durationMs]
 * (restoring a bookmark). The world point that ends up at the centre of the pane travels in a
 * straight line on screen while the zoom moves geometrically, eased in and out. Any other camera
 * move (a pan, a zoom, another bookmark) stops it where it is, and [onDone] is then not called.
 */
fun glideCanvasCamera(nextX: Double, nextY: Double, zoom: Double, durationMs: Double, onDone: () -> Unit = {}) {
    val pane = CanvasCamera.main
    val z1 = zoom.coerceIn(MIN_CANVAS_ZOOM, MAX_CANVAS_ZOOM)
    val r = pane.rect
    val cx = (r.x + r.w / 2 - nextX) / z1
    val cy = (r.y + r.h / 2 - nextY) / z1
    animateCanvasCamera(pane, nextX, nextY, z1, cx, cy, durationMs, onDone)
}

/**
 * Moves [pane]'s camera to ([t1x], [t1y]) at [z1] over [durationMs], keeping world point ([cx], [cy])
 * on a straight screen line with the zoom geometric. Frame Selected and [glideCanvasCamera] share it.
 */
private fun animateCanvasCamera(
    pane: CanvasPane,
    t1x: Double,
    t1y: Double,
    z1: Double,
    cx: Double,
    cy: Double,
    durationMs: Double,
    onDone: () -> Unit = {}
) {
    val z0 = pane.zoom
    val t0x = pane.tx
    val t0y = pane.ty
    cancelNavigationPanAnimation()
    val generation = ++frameAnimationGeneration
    val start = window.performance.now()
    val s0x = cx * z0 + t0x
    val s0y = cy * z0 + t0y
    val s1x = cx * z1 + t1x
    val s1y = cy * z1 + t1y
    fun step(now: Double) {
        if (generation != frameAnimationGeneration) return
        val u = if (durationMs <= 0.0) 1.0 else ((now - start) / durationMs).coerceIn(0.0, 1.0)
        val e = if (u < 0.5) 4 * u * u * u else 1 - (-2 * u + 2).let { it * it * it } / 2
        val z = z0 * (z1 / z0).pow(e)
        val sx = s0x + (s1x - s0x) * e
        val sy = s0y + (s1y - s0y) * e
        // The last step lands exactly, free of the easing's rounding.
        if (u >= 1.0) applyViewportTranslation(t1x, t1y, zoom = z1, pane = pane)
        else applyViewportTranslation(sx - cx * z, sy - cy * z, panning = true, syncServer = false, zoom = z, pane = pane)
        if (u < 1.0) window.requestAnimationFrame { step(it) } else {
            bumpBackgroundVisibility()
            onDone()
        }
    }
    window.requestAnimationFrame { step(it) }
}

private fun cancelNavigationPanAnimation() {
    // Any other move of the camera (a pan, a zoom, a bookmark, Frame Selected) ends a live flight,
    // and a glide or a Frame Selected still under way.
    afield.app.canvas.CanvasFlightClient.stopLive("the canvas was moved")
    frameAnimationGeneration += 1
    navigationPanAnimationGeneration += 1
    navigationPanAnimationHandle?.let { window.cancelAnimationFrame(it) }
    navigationPanAnimationHandle = null
}

/*
 * A canvas pan or zoom that starts on the canvas keeps the canvas until it ends, even when the
 * pointer then crosses an output area. Wheel gestures have no end event, so a wheel latch lasts
 * until the wheel has been idle for CANVAS_WHEEL_LATCH_MS (trackpad momentum keeps it alive); a
 * middle drag is latched from mousedown to mouseup. While latched, window capture-phase listeners
 * take the events before any output area can, and `canvas-pan-latched` on <body> turns off pointer
 * events inside output areas so iframes cannot swallow them (field.css). The latch also keeps the
 * pane the gesture started in, so a pan never jumps to another pane when the pointer crosses a
 * divider.
 */
private const val CANVAS_WHEEL_LATCH_MS = 250
private var canvasWheelLatchTimer: Int? = null
private var canvasDragLatched = false
private var canvasPanLatchPane: CanvasPane = CanvasCamera.main

private fun updateCanvasPanLatchClass() {
    document.body?.classList?.toggle("canvas-pan-latched", canvasWheelLatchTimer != null || canvasDragLatched)
}

/*
 * The reverse latch: a wheel gesture an output area took (something in it scrolled, or its content
 * handled the event) stays with that area until the wheel is idle. Without it, trackpad momentum
 * that carries a panel to the end of its scroll would hand the rest of the flick to the canvas and
 * pan the whole document.
 */
private var outputWheelLatchTimer: Int? = null

private fun latchOutputWheel() {
    outputWheelLatchTimer?.let { window.clearTimeout(it) }
    outputWheelLatchTimer = window.setTimeout({ outputWheelLatchTimer = null }, CANVAS_WHEEL_LATCH_MS)
}

private fun latchCanvasWheel(pane: CanvasPane) {
    outputWheelLatchTimer?.let { window.clearTimeout(it) }
    outputWheelLatchTimer = null
    canvasPanLatchPane = pane
    canvasWheelLatchTimer?.let { window.clearTimeout(it) }
    canvasWheelLatchTimer = window.setTimeout({
        canvasWheelLatchTimer = null
        updateCanvasPanLatchClass()
    }, CANVAS_WHEEL_LATCH_MS)
    updateCanvasPanLatchClass()
}

private fun releaseCanvasDragLatch() {
    if (!canvasDragLatched) return
    canvasDragLatched = false
    window.asDynamic().FieldRelativePointer?.end("canvas-pan")
    updateCanvasPanLatchClass()
}

/** Whether some element from [target] up to and including [area] can still scroll by (dx, dy). */
private fun canScrollWithin(target: HTMLElement, area: HTMLElement, dx: Double, dy: Double): Boolean {
    var node: HTMLElement? = target
    while (node != null) {
        val style = window.getComputedStyle(node)
        val scrollsY = style.overflowY == "auto" || style.overflowY == "scroll"
        val scrollsX = style.overflowX == "auto" || style.overflowX == "scroll"
        if (scrollsY && dy != 0.0) {
            val top = node.scrollTop
            val max = node.scrollHeight - node.clientHeight
            if ((dy < 0 && top > 0) || (dy > 0 && top < max - 1)) return true
        }
        if (scrollsX && dx != 0.0) {
            val left = node.scrollLeft
            val max = node.scrollWidth - node.clientWidth
            if ((dx < 0 && left > 0) || (dx > 0 && left < max - 1)) return true
        }
        if (node == area) break
        node = node.parentElement as? HTMLElement
    }
    return false
}

private fun installCanvasPanLatch() {
    val capture = json("capture" to true, "passive" to false)

    window.addEventListener("wheel", { e ->
        if (canvasWheelLatchTimer == null) return@addEventListener
        val event = e.unsafeCast<WheelEvent>()
        event.preventDefault()
        event.stopPropagation()
        if (event.ctrlKey || event.metaKey) {
            setCanvasZoom(mainZoom * exp(-event.deltaY * CANVAS_WHEEL_ZOOM_SENSITIVITY), event.clientX.toDouble(), event.clientY.toDouble())
        } else {
            panCanvasBy(-event.deltaX, -event.deltaY, canvasPanLatchPane)
        }
        latchCanvasWheel(canvasPanLatchPane)
    }, capture)

    window.addEventListener("mousedown", { e ->
        val event = e.unsafeCast<MouseEvent>()
        if (event.button.toInt() != 1) return@addEventListener
        val target = event.target as? Element ?: return@addEventListener
        if (!mainViewport.contains(target) || target.closest(".outputArea") != null) return@addEventListener
        canvasDragLatched = true
        canvasPanLatchPane = CanvasCamera.paneAt(event.clientX.toDouble(), event.clientY.toDouble())
        updateCanvasPanLatchClass()
        event.preventDefault() // no autoscroll
        window.asDynamic().FieldRelativePointer?.begin("canvas-pan", event, { releaseCanvasDragLatch() })
    }, capture)

    window.addEventListener("mousemove", { e ->
        if (!canvasDragLatched) return@addEventListener
        val event = e.unsafeCast<MouseEvent>()
        if (event.buttons.toInt() and 4 == 0) {
            // Capture/warp moves can have no buttons; mouse-up ends a locked drag.
            // Without capture, recover a release we missed outside the window.
            if (window.asDynamic().FieldRelativePointer?.locked("canvas-pan") != true) releaseCanvasDragLatch()
            return@addEventListener
        }
        event.preventDefault()
        event.stopPropagation()
        panCanvasBy(event.asDynamic().movementX as Double, event.asDynamic().movementY as Double, canvasPanLatchPane)
    }, capture)

    window.addEventListener("mouseup", { e ->
        if (e.unsafeCast<MouseEvent>().button.toInt() == 1) releaseCanvasDragLatch()
    }, capture)
    window.addEventListener("blur", { releaseCanvasDragLatch() })
}

private fun animateViewportTranslation(
    nextX: Double,
    nextY: Double,
    durationMs: Double = 220.0,
    refreshSpatialDuringAnimation: Boolean = spatialNavActive,
    pane: CanvasPane = CanvasCamera.main
) {
    val startX = pane.tx
    val startY = pane.ty
    val dx = nextX - startX
    val dy = nextY - startY
    val distance = kotlin.math.sqrt(dx * dx + dy * dy)
    if (distance < 1.0 || durationMs <= 0.0) {
        applyViewportTranslation(nextX, nextY, panning = false, refreshSpatial = refreshSpatialDuringAnimation, pane = pane)
        return
    }

    cancelNavigationPanAnimation()
    val generation = navigationPanAnimationGeneration
    val startAt = window.performance.now()

    fun easeInOutQuint(t: Double): Double {
        return if (t < 0.5) {
            16.0 * t * t * t * t * t
        } else {
            val x = -2.0 * t + 2.0
            1.0 - (x * x * x * x * x) / 2.0
        }
    }

    fun frame(now: Double) {
        if (generation != navigationPanAnimationGeneration) return

        val t = ((now - startAt) / durationMs).coerceIn(0.0, 1.0)
        val eased = easeInOutQuint(t)
        val x = startX + dx * eased
        val y = startY + dy * eased

        val done = t >= 0.999
        applyViewportTranslation(
            nextX = x,
            nextY = y,
            panning = false,
            refreshSpatial = refreshSpatialDuringAnimation,
            syncServer = done,
            pane = pane
        )

        if (done) {
            navigationPanAnimationHandle = null
        } else {
            navigationPanAnimationHandle = window.requestAnimationFrame { ts -> frame(ts) }
        }
    }

    navigationPanAnimationHandle = window.requestAnimationFrame { ts -> frame(ts) }
}

private fun isOverlayVisible(element: Element?): Boolean {
    if (element == null) return false
    val style = window.getComputedStyle(element)
    if (style.display == "none" || style.visibility == "hidden") return false
    val opacity = style.opacity.toDoubleOrNull() ?: 1.0
    if (opacity <= 0.05) return false
    val rect = element.getBoundingClientRect()
    return rect.width > 1.0 && rect.height > 1.0
}

private fun navigationSafeViewportRect(
    padding: Double = 16.0,
    occluderGap: Double = 14.0,
    pane: CanvasPane = CanvasCamera.main
): Rect {
    val p = pane.rect
    val viewportWidth = p.w
    val base = Rect(
        p.x + padding,
        p.y + padding,
        (p.w - padding * 2.0).coerceAtLeast(1.0),
        (p.h - padding * 2.0).coerceAtLeast(1.0)
    )

    val occluderRects = listOf(".docs-iframe-container", ".monaco-editor-container")
        .mapNotNull { selector ->
            val element = document.querySelector(selector) as? HTMLElement ?: return@mapNotNull null
            if (!isOverlayVisible(element)) return@mapNotNull null
            val rect = element.getBoundingClientRect()
            Rect(rect.left, rect.top, rect.width, rect.height)
        }

    val occluder = occluderRects.maxByOrNull { it.w * it.h } ?: return base
    val occluderRight = occluder.right
    val occluderBottom = occluder.bottom

    val overlapsBase = occluder.x < base.right &&
            occluderRight > base.x &&
            occluder.y < base.bottom &&
            occluderBottom > base.y
    if (!overlapsBase) return base

    // Monaco/docs panel is generally side-docked; carve it out horizontally.
    val leftSafeWidth = (occluder.x - occluderGap) - base.x
    val rightSafeX = max(base.x, occluderRight + occluderGap)
    val rightSafeWidth = base.right - rightSafeX
    val carved = if (leftSafeWidth >= rightSafeWidth) {
        Rect(base.x, base.y, leftSafeWidth.coerceAtLeast(0.0), base.h)
    } else {
        Rect(rightSafeX, base.y, rightSafeWidth.coerceAtLeast(0.0), base.h)
    }

    val minSafeWidth = viewportWidth * 0.22
    return if (carved.w >= minSafeWidth) carved else base
}

internal fun ensureBoxVisibleForNavigation(target: HTMLElement) {
    val rect = target.getBoundingClientRect()
    if (rect.width <= 0.0 || rect.height <= 0.0) return

    val pane = CanvasCamera.paneOf(target)
    val safe = navigationSafeViewportRect(pane = pane)
    val safeRight = safe.right
    val safeBottom = safe.bottom
    val marginX = min(48.0, safe.w * 0.2)
    val marginY = min(42.0, safe.h * 0.2)
    val leftBound = safe.x + marginX
    val rightBound = safeRight - marginX
    val topBound = safe.y + marginY
    val bottomBound = safeBottom - marginY

    val targetCenterX = rect.left + rect.width / 2.0
    val targetCenterY = rect.top + rect.height / 2.0
    val safeCenterX = safe.x + safe.w / 2.0
    val safeCenterY = safe.y + safe.h / 2.0

    var dx = 0.0
    var dy = 0.0

    if (rightBound <= leftBound || rect.width > rightBound - leftBound) {
        dx = safeCenterX - targetCenterX
    } else if (rect.left < leftBound) {
        dx = leftBound - rect.left
    } else if (rect.right > rightBound) {
        dx = rightBound - rect.right
    }

    if (bottomBound <= topBound || rect.height > bottomBound - topBound) {
        dy = safeCenterY - targetCenterY
    } else if (rect.top < topBound) {
        dy = topBound - rect.top
    } else if (rect.bottom > bottomBound) {
        dy = bottomBound - rect.bottom
    }

    if (abs(dx) < 0.5 && abs(dy) < 0.5) return
    animateViewportTranslation(
        nextX = pane.tx + dx,
        nextY = pane.ty + dy,
        durationMs = 420.0,
        refreshSpatialDuringAnimation = spatialNavActive,
        pane = pane
    )
}

private fun navigationCanvasSpaces(pane: CanvasPane, extraOverlay: HTMLElement? = null): List<Rect> {
    val p = pane.rect
    var spaces = listOf(Rect(p.x + 16.0, p.y + 16.0, p.w - 32.0, p.h - 32.0))
    val overlays = listOf(".docs-iframe-container", ".monaco-editor-container", "#document-guide")
        .mapNotNull(document::querySelector) + listOfNotNull(extraOverlay)
    for (overlay in overlays) {
        if (!isOverlayVisible(overlay)) continue
        val r = overlay.getBoundingClientRect()
        val obstacle = Rect(r.left - 14, r.top - 14, r.width + 28, r.height + 28)
        spaces = spaces.flatMap { area ->
            if (obstacle.x >= area.right || obstacle.right <= area.x || obstacle.y >= area.bottom || obstacle.bottom <= area.y) listOf(area)
            else listOf(
                Rect(area.x, area.y, (obstacle.x - area.x).coerceAtLeast(0.0), area.h),
                Rect(obstacle.right, area.y, (area.right - obstacle.right).coerceAtLeast(0.0), area.h),
                Rect(area.x, area.y, area.w, (obstacle.y - area.y).coerceAtLeast(0.0)),
                Rect(area.x, obstacle.bottom, area.w, (area.bottom - obstacle.bottom).coerceAtLeast(0.0))
            ).filter { it.w >= 96 && it.h >= 96 }
        }
    }
    return spaces
}

/** Center a linked box in the exposed canvas, accounting for the guide and editor together. */
private fun centerBoxForMarkdownNavigation(target: HTMLElement) {
    val rect = target.getBoundingClientRect()
    if (rect.width <= 0.0 || rect.height <= 0.0) return
    val pane = CanvasCamera.paneOf(target)
    val safe = navigationCanvasSpaces(pane).maxByOrNull { it.w * it.h } ?: navigationSafeViewportRect(pane = pane)
    animateViewportTranslation(
        nextX = pane.tx + safe.x + safe.w / 2 - rect.left - rect.width / 2,
        nextY = pane.ty + safe.y + safe.h / 2 - rect.top - rect.height / 2,
        durationMs = 420.0,
        refreshSpatialDuringAnimation = spatialNavActive,
        pane = pane
    )
}

private fun revealTextReviewPassage(box: HTMLElement, line: DOMRect, review: HTMLElement) {
    val pane = CanvasCamera.paneOf(box)
    val spaces = navigationCanvasSpaces(pane, review)
    if (spaces.isEmpty()) return
    cancelNavigationPanAnimation()
    fun shift(start: Double, end: Double, low: Double, high: Double): Double = when {
        end - start > high - low -> low - start
        start < low -> low - start
        end > high -> high - end
        else -> 0.0
    }
    val fitting = spaces.filter { line.width <= it.w && line.height <= it.h }
    val candidates = fitting.ifEmpty { spaces }
    val (dx, dy) = candidates.map { area ->
        shift(line.left, line.right, area.x, area.right) to
            shift(line.top, line.bottom, area.y, area.bottom)
    }.minBy { (x, y) -> x * x + y * y }
    if (abs(dx) < 0.5 && abs(dy) < 0.5) return
    animateViewportTranslation(
        nextX = pane.tx + dx,
        nextY = pane.ty + dy,
        durationMs = 220.0,
        refreshSpatialDuringAnimation = spatialNavActive,
        pane = pane,
    )
}

private fun prepareBoxScreenshot(req: BoxScreenshotRequest): BoxScreenshotResponse {
    if (window.asDynamic().fieldClientOpen != true || window.asDynamic().fieldBackdoorDisconnectedOverlayActive == true) {
        return BoxScreenshotResponse(uid = req.uid, success = false, message = "Field page is not connected")
    }
    val box = findBoxElementByUid(req.uid)
        ?: return BoxScreenshotResponse(uid = req.uid, success = false, message = "box ${req.uid} not found")

    if (!req.includeNotifications) hideNotificationsForScreenshot()
    // Before any measuring: what is hidden here is not in the clip, and the layout it leaves is.
    isolateBoxForScreenshot(box, req.isolate, req.excludeChannels.toSet())
    if (req.openDetails) {
        // Before any measuring, so the clip and the readiness checks see the opened layout.
        val details = box.querySelectorAll(".outputArea details")
        for (i in 0 until details.length) details.item(i).asDynamic().open = true
    }
    if (req.hideMonaco) {
        if (!req.preserveSelection) clearSelectionForScreenshot()
        runCatching { hideMonaco() }
    }

    val iframeOutputRect = iframeOutputRectForScreenshot(
        box,
        openOutputs = req.openOutputs,
        panIntoView = req.panIntoView,
        padding = req.padding
    )

    val targetRect = if (iframeOutputRect != null) {
        iframeOutputRect
    } else {
        val revealedRect = revealBoxForScreenshot(
            box,
            openOutputs = req.openOutputs,
            panIntoView = req.panIntoView,
            padding = req.padding
        ) ?: return BoxScreenshotResponse(
            uid = req.uid,
            success = false,
            message = "no geometry for ${req.uid}"
        )

        // For docs captures that open outputs, crop to the visible disclosures instead
        // of the whole box body to avoid large empty header/code regions.
        if (req.openOutputs) {
            unionRects(collectOutputScreenshotRects(box)) ?: revealedRect
        } else {
            revealedRect
        }
    }

    val guideAwareRect = unionRects(listOf(targetRect) + collectGuideScreenshotRects(box)) ?: targetRect

    val padded = guideAwareRect.expand(req.padding)
    val clip = padded.translate(window.scrollX, window.scrollY)
    val viewport = Rect(
        window.scrollX,
        window.scrollY,
        window.innerWidth.toDouble(),
        window.innerHeight.toDouble()
    )

    if (clip.w <= 0.0 || clip.h <= 0.0) {
        return BoxScreenshotResponse(
            uid = req.uid,
            success = false,
            message = "invalid clip for ${req.uid}"
        )
    }

    return BoxScreenshotResponse(
        uid = req.uid,
        success = true,
        clip = clip,
        viewport = viewport
    )
}

private fun prepareWindowScreenshot(req: WindowScreenshotRequest): WindowScreenshotResponse {
    if (window.asDynamic().fieldClientOpen != true || window.asDynamic().fieldBackdoorDisconnectedOverlayActive == true) {
        return WindowScreenshotResponse(uid = req.uid, success = false, message = "Field page is not connected")
    }
    val box = req.uid?.let(::findBoxElementByUid)
    if (req.uid != null && box == null) {
        return WindowScreenshotResponse(uid = req.uid, success = false, message = "box ${req.uid} not found")
    }
    if (req.showEditor && box == null) {
        return WindowScreenshotResponse(uid = req.uid, success = false, message = "showEditor requires a target box")
    }
    if (req.editorOnly && (!req.showEditor || box == null)) {
        return WindowScreenshotResponse(
            uid = req.uid,
            success = false,
            message = "editorOnly requires a target box and showEditor"
        )
    }

    selectedProperty = req.property
    window.unsafeCast<dynamic>().selectedProperty = selectedProperty
    if (!req.includeNotifications) hideNotificationsForScreenshot()

    if (req.showEditor && box != null) {
        if (!req.preserveSelection && !switchSelectionToProperty(req.uid, req.property, syncEditor = true, applyScreenshotLayout = true)) {
            // Distinguish "this box's text has not arrived yet" -- which retrying fixes -- from
            // "this page has no Monaco at all", which it never does: a bootstrap failure leaves a
            // connected page with a live websocket and no editor, and the undifferentiated message
            // sent everyone hunting timing problems that were not there.
            val reason = if (window.asDynamic().globalEditor == null) {
                "no Monaco editor exists on this page (window.globalEditor is unset -- " +
                    "the editor bootstrap failed, check the browser console)"
            } else {
                "selection did not switch to ${req.property}"
            }
            return WindowScreenshotResponse(uid = req.uid, success = false, message = "editor not synced yet; $reason")
        }
        if (req.preserveSelection) {
            prepareMonacoForScreenshotLayout()
            layoutGlobalEditor()
        }
    } else {
        if (!req.preserveSelection) clearSelectionForScreenshot()
        runCatching { hideMonaco() }
    }

    if (box != null) {
        revealBoxForScreenshot(
            box,
            openOutputs = req.openOutputs,
            panIntoView = req.panIntoView,
            padding = req.padding
        )
    }

    val notesPreview = if (req.showEditor) visibleNotesPreview() else null
    if (req.showEditor && notesPreview == null && !isOverlayVisible(visibleMonacoContainer()?.querySelector(".monaco-editor"))) {
        return WindowScreenshotResponse(uid = req.uid, success = false, message = "editor not visible yet")
    }

    if (req.showEditor && box != null && !editorHasRenderableContentFor(box, req.property)) {
        return WindowScreenshotResponse(
            uid = req.uid,
            success = false,
            message = "editor not synced yet; ${editorSyncDebug(box, req.property)}"
        )
    }

    val viewport = currentViewportRect()
    if (req.editorOnly) {
        val editor = visibleMonacoContainer()
            ?: return WindowScreenshotResponse(uid = req.uid, success = false, message = "editor not visible yet")
        // a notes preview is laid out by the page, not Monaco: clip to the pane it fills
        if (notesPreview == null) fitEditorPaneToContentAndNote(editor)
        val clip = (if (notesPreview != null) clipForVisibleElement(editor, req.padding) else clipForRenderedEditorContent(req.padding))
            ?: return WindowScreenshotResponse(uid = req.uid, success = false, message = "invalid editor clip")
        return WindowScreenshotResponse(
            uid = req.uid,
            success = true,
            clip = clip,
            viewport = viewport
        )
    }

    if (req.showEditor && box != null) {
        val clip = clipForWindowEditorCapture(box, req.padding)
            ?: return WindowScreenshotResponse(uid = req.uid, success = false, message = "invalid window-editor clip")
        return WindowScreenshotResponse(
            uid = req.uid,
            success = true,
            clip = clip,
            viewport = viewport
        )
    }

    visibleDocsIframeElement()?.let {
        val clip = clipForVisibleDocsIframe(req.padding)
            ?: return WindowScreenshotResponse(uid = req.uid, success = false, message = "invalid docs iframe clip")
        return WindowScreenshotResponse(
            uid = req.uid,
            success = true,
            clip = clip,
            viewport = viewport
        )
    }

    return WindowScreenshotResponse(
        uid = req.uid,
        success = true,
        viewport = viewport
    )
}

private fun dynamicString(value: dynamic): String? = value as? String

private fun dynamicDouble(value: dynamic, default: Double): Double =
    (value as? Number)?.toDouble() ?: default

private fun dynamicBoolean(value: dynamic, default: Boolean): Boolean =
    (value as? Boolean) ?: default

private fun rawToBoxScreenshotRequest(raw: dynamic) = BoxScreenshotRequest(
    uid = dynamicString(raw?.uid) ?: "",
    padding = dynamicDouble(raw?.padding, 12.0),
    panIntoView = dynamicBoolean(raw?.panIntoView, true),
    hideMonaco = dynamicBoolean(raw?.hideMonaco, true),
    openOutputs = dynamicBoolean(raw?.openOutputs, false),
    preserveSelection = dynamicBoolean(raw?.preserveSelection, false),
    includeNotifications = dynamicBoolean(raw?.includeNotifications, false),
    openDetails = dynamicBoolean(raw?.openDetails, false),
    isolate = dynamicBoolean(raw?.isolate, false),
    excludeChannels = (raw?.excludeChannels as? Array<*>)?.mapNotNull { it as? String }.orEmpty()
)

private fun rawToWindowScreenshotRequest(raw: dynamic) = WindowScreenshotRequest(
    uid = dynamicString(raw?.uid),
    property = dynamicString(raw?.property) ?: "code",
    panIntoView = dynamicBoolean(raw?.panIntoView, true),
    showEditor = dynamicBoolean(raw?.showEditor, false),
    openOutputs = dynamicBoolean(raw?.openOutputs, false),
    editorOnly = dynamicBoolean(raw?.editorOnly, false),
    padding = dynamicDouble(raw?.padding, 12.0),
    waitMs = dynamicDouble(raw?.waitMs, 0.0),
    preserveSelection = dynamicBoolean(raw?.preserveSelection, false),
    includeNotifications = dynamicBoolean(raw?.includeNotifications, false)
)

private fun prepareBoxScreenshotJson(raw: dynamic): String {
    val request = rawToBoxScreenshotRequest(raw)
    val response = runCatching { prepareBoxScreenshot(request) }.getOrElse { throwable ->
        BoxScreenshotResponse(
            uid = request.uid,
            success = false,
            message = throwable.message ?: "Unexpected box screenshot preparation failure"
        )
    }
    return Json.encodeToString(response)
}

private fun prepareWindowScreenshotJson(raw: dynamic): String {
    val request = rawToWindowScreenshotRequest(raw)
    val response = runCatching { prepareWindowScreenshot(request) }.getOrElse { throwable ->
        WindowScreenshotResponse(
            uid = request.uid,
            success = false,
            message = throwable.message ?: "Unexpected window screenshot preparation failure"
        )
    }
    return Json.encodeToString(response)
}

private fun attachPanToNestedArea(container: HTMLElement) {
    val content = container.querySelector(".nested-content") as? HTMLElement ?: run {
        val nc = document.createElement("div") as HTMLElement
        nc.classList.add("nested-content")
        container.appendChild(nc)
        nc
    }

    container.style.asDynamic().overflow = "hidden"
    container.style.asDynamic().touchAction = "none"
    container.style.asDynamic().width = "100%"
    container.style.asDynamic().height = "100%"

    fun applyTranslation(x: Double, y: Double) {
        content.style.transform = "translate(${x}px, ${y}px)"
        container.asDynamic().data_x = x
        container.asDynamic().data_y = y
        canvasGestures.rebuildConnectionGroup()
    }

    // Initialize stored offsets if missing
    val initX = (container.asDynamic().data_x as? Double) ?: 0.0
    val initY = (container.asDynamic().data_y as? Double) ?: 0.0
    applyTranslation(initX, initY)

    if (container.asDynamic().panHandlersAttached == true) return
    container.asDynamic().panHandlersAttached = true

    var panActive = false
    var startX = 0.0
    var startY = 0.0
    var baseX = 0.0
    var baseY = 0.0

    val wheelHandler: (dynamic) -> dynamic = { event: dynamic ->
        event.preventDefault()
        event.stopPropagation()

        val currentX = (container.asDynamic().data_x as? Double) ?: 0.0
        val currentY = (container.asDynamic().data_y as? Double) ?: 0.0
        val dx = -(event.deltaX as? Double ?: 0.0)
        val dy = -(event.deltaY as? Double ?: 0.0)
        applyTranslation(currentX + dx, currentY + dy)
        null
    }
    container.onwheel = wheelHandler
    (container.parentElement as? HTMLElement)?.onwheel = wheelHandler

    container.onmousedown = onmousedown@{ event ->
        val buttons = event.buttons.toInt()
        val isMiddleButton = buttons == 4 || event.button.toInt() == 1
        if (!isMiddleButton) {
            return@onmousedown null
        }
        panActive = true
        startX = event.clientX.toDouble()
        startY = event.clientY.toDouble()
        baseX = (container.asDynamic().data_x as? Double) ?: 0.0
        baseY = (container.asDynamic().data_y as? Double) ?: 0.0
        try {
            event.asDynamic().target?.setPointerCapture?.invoke(event.asDynamic().pointerId)
        } catch (_: dynamic) {
        }
        event.preventDefault()
        event.stopPropagation()
        null
    }

    container.onmousemove = onmousemove@{ event ->
        if (!panActive) return@onmousemove null
        val dx = event.clientX - startX
        val dy = event.clientY - startY
        applyTranslation(baseX + dx, baseY + dy)
        event.preventDefault()
        event.stopPropagation()
        null
    }

    val endPan: (dynamic) -> Unit = let@{ event: dynamic ->
        if (!panActive) return@let
        panActive = false
        event?.preventDefault()
        event?.stopPropagation()
    }

    container.onmouseup = endPan
    container.onmouseleave = endPan
    container.onpointerup = endPan
    container.onpointercancel = endPan
}

private fun normalizeOffset(value: Double, spacing: Double): Double {
    var mod = value % spacing
    if (mod < 0) mod += spacing
    return mod
}

private fun applyBackgroundAlphas() {
    if (!::mainViewport.isInitialized) return
    mainViewport.style.setProperty("--dot-alpha-25", dotAlphaSmall.toString())
    mainViewport.style.setProperty("--dot-alpha-100", dotAlphaLarge.toString())
    mainViewport.style.setProperty("--axis-alpha", axisAlpha.toString())
    renderWebGLBackground()
}

private fun applyEditorOpacity() {
    val container = document.querySelector(".monaco-editor-container") as? HTMLElement ?: return
    if (container.style.visibility == "hidden" || container.style.opacity == "0") return
    container.style.opacity = editorOpacity.toString()
}

private fun installWebGLBackground(host: HTMLElement) {
    val sharedBackground = window.asDynamic().FieldWebGLBackground
    if (sharedBackground != null && sharedBackground != js("undefined")) {
        val sharedInstaller = sharedBackground.install
        if (sharedInstaller != null && sharedInstaller != js("undefined")) {
            sharedInstaller(host)
            return
        }
    }

    val installer = js(
        """
        (function(host) {
            if (!host || host.__fieldWebglBackground) return;

            const canvas = document.createElement("canvas");
            canvas.className = "field-webgl-background";
            host.insertBefore(canvas, host.firstChild);

            const gl = canvas.getContext("webgl", {
                alpha: false,
                antialias: false,
                depth: false,
                stencil: false,
                preserveDrawingBuffer: true
            }) || canvas.getContext("experimental-webgl", {
                alpha: false,
                antialias: false,
                depth: false,
                stencil: false,
                preserveDrawingBuffer: true
            });

            if (!gl) {
                canvas.remove();
                host.__fieldWebglBackground = { ok: false };
                return;
            }

            const vertexSource = `
                attribute vec2 a_position;
                void main() {
                    gl_Position = vec4(a_position, 0.0, 1.0);
                }
            `;

            const fragmentSource = `
                precision highp float;

                uniform vec2 u_resolution;
                uniform vec2 u_translation;
                uniform float u_dotSmallAlpha;
                uniform float u_dotLargeAlpha;
                uniform float u_axisAlpha;
                uniform float u_dpr;
                uniform float u_zoom;

                float hash(vec2 p) {
                    p = fract(p * vec2(0.1031, 0.11369));
                    p += dot(p, p.yx + 19.19);
                    return fract((p.x + p.y) * p.x);
                }

                // world is in world units * dpr; the dot radii stay in screen pixels at any zoom.
                float dotMask(vec2 world, float spacing, float r0, float r1) {
                    vec2 q = mod(world - vec2(0.5 * u_dpr / u_zoom), spacing);
                    q = min(q, spacing - q);
                    float d = length(q) * u_zoom;
                    return 1.0 - smoothstep(r0, r1, d);
                }

                float roundedRectSdf(vec2 p, vec2 halfSize, float radius) {
                    vec2 q = abs(p) - halfSize + vec2(radius);
                    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
                }

                void main() {
                    vec2 frag = vec2(gl_FragCoord.x, u_resolution.y - gl_FragCoord.y);
                    vec2 halfResolution = u_resolution * 0.5;
                    float falloff = 450.0 * u_dpr;
                    vec2 edgeDistance = min(frag, u_resolution - frag);
                    vec2 edgeProximity = 1.0 - clamp(edgeDistance / falloff, 0.0, 1.0);
                    float shade = min(length(edgeProximity), 1.0) * 0.28;

                    vec3 centerColor = vec3(24.0 / 255.0);
                    vec3 edgeColor = vec3(2.0 / 255.0);
                    vec3 color = mix(centerColor, edgeColor, shade);

                    float dither = (hash(frag) - 0.5) * (2.4 / 255.0);
                    color += vec3(dither);

                    vec2 world = (frag - u_translation) / u_zoom;
                    // Zoomed out, the 25px dots would crowd into a haze; fade them first.
                    float smallFade = smoothstep(0.35, 0.7, u_zoom);
                    float largeFade = smoothstep(0.1, 0.2, u_zoom);
                    float smallDots = dotMask(world, 25.0 * u_dpr, 0.75 * u_dpr, 1.25 * u_dpr) * smallFade;
                    float largeDots = dotMask(world, 100.0 * u_dpr, 1.25 * u_dpr, 2.05 * u_dpr) * largeFade;
                    float dotAlpha = clamp(smallDots * u_dotSmallAlpha + largeDots * u_dotLargeAlpha, 0.0, 0.32);
                    color = mix(color, vec3(1.0), dotAlpha);

                    float axisX = 1.0 - smoothstep(0.45 * u_dpr, 1.05 * u_dpr, abs(frag.x - u_translation.x));
                    float axisY = 1.0 - smoothstep(0.45 * u_dpr, 1.05 * u_dpr, abs(frag.y - u_translation.y));
                    color = mix(color, vec3(1.0), max(axisX, axisY) * u_axisAlpha);

                    gl_FragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
                }
            `;

            function compile(type, source) {
                const shader = gl.createShader(type);
                gl.shaderSource(shader, source);
                gl.compileShader(shader);
                if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
                    const log = gl.getShaderInfoLog(shader);
                    gl.deleteShader(shader);
                    throw new Error(log || "shader compile failed");
                }
                return shader;
            }

            try {
                const program = gl.createProgram();
                gl.attachShader(program, compile(gl.VERTEX_SHADER, vertexSource));
                gl.attachShader(program, compile(gl.FRAGMENT_SHADER, fragmentSource));
                gl.linkProgram(program);
                if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
                    throw new Error(gl.getProgramInfoLog(program) || "shader link failed");
                }

                const buffer = gl.createBuffer();
                gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
                gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([
                    -1, -1,
                     1, -1,
                    -1,  1,
                     1,  1
                ]), gl.STATIC_DRAW);

                const locations = {
                    position: gl.getAttribLocation(program, "a_position"),
                    resolution: gl.getUniformLocation(program, "u_resolution"),
                    translation: gl.getUniformLocation(program, "u_translation"),
                    dotSmallAlpha: gl.getUniformLocation(program, "u_dotSmallAlpha"),
                    dotLargeAlpha: gl.getUniformLocation(program, "u_dotLargeAlpha"),
                    axisAlpha: gl.getUniformLocation(program, "u_axisAlpha"),
                    dpr: gl.getUniformLocation(program, "u_dpr"),
                    zoom: gl.getUniformLocation(program, "u_zoom")
                };

                const state = {
                    ok: true,
                    hasFrame: false,
                    width: 0,
                    height: 0,
                    dpr: 1,
                    tx: 0,
                    ty: 0,
                    dotSmall: 0.02,
                    dotLarge: 0.04,
                    axis: 0.0,
                    zoom: 1.0,
                    renderCount: 0,
                    skippedCount: 0,
                    render(tx, ty, dotSmall, dotLarge, axis, zoom) {
                        const dpr = Math.max(1, window.devicePixelRatio || 1);
                        const width = Math.max(1, Math.round(host.clientWidth * dpr));
                        const height = Math.max(1, Math.round(host.clientHeight * dpr));
                        const nextTx = Number(tx) || 0;
                        const nextTy = Number(ty) || 0;
                        const nextDotSmall = Number(dotSmall) || 0;
                        const nextDotLarge = Number(dotLarge) || 0;
                        const nextAxis = Number(axis) || 0;
                        const nextZoom = Number(zoom) || state.zoom;

                        if (
                            state.hasFrame &&
                            state.width === width &&
                            state.height === height &&
                            state.dpr === dpr &&
                            state.tx === nextTx &&
                            state.ty === nextTy &&
                            state.dotSmall === nextDotSmall &&
                            state.dotLarge === nextDotLarge &&
                            state.axis === nextAxis &&
                            state.zoom === nextZoom
                        ) {
                            state.skippedCount += 1;
                            return false;
                        }

                        state.tx = nextTx;
                        state.ty = nextTy;
                        state.dotSmall = nextDotSmall;
                        state.dotLarge = nextDotLarge;
                        state.axis = nextAxis;
                        state.zoom = nextZoom;
                        state.width = width;
                        state.height = height;
                        state.dpr = dpr;
                        if (canvas.width !== width || canvas.height !== height) {
                            canvas.width = width;
                            canvas.height = height;
                        }

                        gl.viewport(0, 0, width, height);
                        gl.useProgram(program);
                        gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
                        gl.enableVertexAttribArray(locations.position);
                        gl.vertexAttribPointer(locations.position, 2, gl.FLOAT, false, 0, 0);
                        gl.uniform2f(locations.resolution, width, height);
                        gl.uniform2f(locations.translation, state.tx * dpr, state.ty * dpr);
                        gl.uniform1f(locations.dotSmallAlpha, state.dotSmall);
                        gl.uniform1f(locations.dotLargeAlpha, state.dotLarge);
                        gl.uniform1f(locations.axisAlpha, state.axis);
                        gl.uniform1f(locations.dpr, dpr);
                        gl.uniform1f(locations.zoom, state.zoom);
                        gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
                        state.hasFrame = true;
                        state.renderCount += 1;
                        return true;
                    }
                };

                host.__fieldWebglBackground = state;
                window.__fieldRenderWebglBackground = function(tx, ty, dotSmall, dotLarge, axis, zoom) {
                    if (host.__fieldWebglBackground && host.__fieldWebglBackground.ok) {
                        return host.__fieldWebglBackground.render(tx, ty, dotSmall, dotLarge, axis, zoom);
                    }
                    return false;
                };

                if (window.ResizeObserver) {
                    new ResizeObserver(function() {
                        state.render(state.tx, state.ty, state.dotSmall, state.dotLarge, state.axis);
                    }).observe(host);
                }
                window.addEventListener("resize", function() {
                    state.render(state.tx, state.ty, state.dotSmall, state.dotLarge, state.axis);
                });
            } catch (error) {
                console.warn("[field-background] WebGL background disabled", error);
                canvas.remove();
                host.__fieldWebglBackground = { ok: false, error: String(error && error.message || error) };
            }
        })
        """
    )
    installer(host)
}

private fun renderWebGLBackground() {
    if (!::mainViewport.isInitialized) return
    val renderer = window.asDynamic().__fieldRenderWebglBackground
    if (renderer == null || renderer == js("undefined")) return
    // Split, each pane draws its own grid and vignette through its own camera.
    // Each with its world band, so the shader paints a middle band's far end flat grey.
    fun finite(v: Double) = if (v.isFinite()) v else if (v > 0) 1e9 else -1e9
    val panes = if (!CanvasCamera.isSplit) null else CanvasCamera.panes.map { pane ->
        val r = pane.rect
        val band = pane.band().map(::finite)
        arrayOf(r.x, r.y, r.w, r.h, pane.tx, pane.ty, band[0], band[1], band[2], band[3])
    }.toTypedArray()
    renderer(mainTranslation[0], mainTranslation[1], dotAlphaSmall, dotAlphaLarge, axisAlpha, mainZoom, panes)
}

private fun stepBackgroundLerp(): Boolean {
    val deltaSmall = dotAlphaSmallTarget - dotAlphaSmall
    val deltaLarge = dotAlphaLargeTarget - dotAlphaLarge
    val deltaAxis = axisAlphaTarget - axisAlpha
    val deltaEditor = editorOpacityTarget - editorOpacity
    val changed =
        abs(deltaSmall) > 0.0005 || abs(deltaLarge) > 0.0005 || abs(deltaAxis) > 0.0005 || abs(deltaEditor) > 0.005

    dotAlphaSmall += deltaSmall * 0.18
    dotAlphaLarge += deltaLarge * 0.18
    axisAlpha += deltaAxis * 0.18
    editorOpacity += deltaEditor * 0.15

    applyBackgroundAlphas()
    applyEditorOpacity()
    return changed
}

private fun scheduleBackgroundLerp() {
    if (backgroundLerpHandle != null) return
    backgroundLerpHandle = window.requestAnimationFrame {
        backgroundLerpHandle = null
        val needsMore = stepBackgroundLerp()
        if (needsMore) {
            scheduleBackgroundLerp()
        }
    }
}

private fun bumpBackgroundVisibility() {
    dotAlphaSmallTarget = dotAlphaSmallActive
    dotAlphaLargeTarget = dotAlphaLargeActive
    axisAlphaTarget = axisAlphaActive
    editorOpacityTarget = editorOpacityPanning
    scheduleBackgroundLerp()

    backgroundFadeTimeoutHandle?.let { window.clearTimeout(it) }
    backgroundFadeTimeoutHandle = window.setTimeout({
        dotAlphaSmallTarget = dotAlphaSmallIdle
        dotAlphaLargeTarget = dotAlphaLargeIdle
        axisAlphaTarget = axisAlphaIdle
        editorOpacityTarget = editorOpacityIdle
        scheduleBackgroundLerp()
    }, 420)
}

fun updateBackgroundGrid(translationX: Double, translationY: Double, panning: Boolean = false) {
    if (!::mainViewport.isInitialized) return

    // The dots are the visual unit for box frames, so their spacing is in world units and scales
    // with the canvas zoom. This CSS-gradient grid is the fallback for when WebGL is unavailable.
    val small = dotSpacingSmall * mainZoom
    val large = dotSpacingLarge * mainZoom
    val posSmall = "${normalizeOffset(translationX, small) - (small / 2) + 0.5}px ${
        normalizeOffset(
            translationY,
            small
        ) - (small / 2) + 0.5
    }px"
    val posLarge = "${normalizeOffset(translationX, large) - (large / 2) + 0.5}px ${
        normalizeOffset(
            translationY,
            large
        ) - (large / 2) + 0.5
    }px"
    val posAxisX = "${translationX}px 0px"
    val posAxisY = "0px ${translationY}px"

    mainViewport.style.backgroundSize = "1px 100%, 100% 1px, ${small}px ${small}px, ${large}px ${large}px, 100% 100%"
    mainViewport.style.backgroundPosition = "$posAxisX, $posAxisY, $posSmall, $posLarge, center center"
    renderWebGLBackground()

    if (panning) {
        bumpBackgroundVisibility()
    }
}

fun initializeBackgroundGrid(host: HTMLElement) {
    mainViewport = host
    // The theme's canvas colours (field.css --field-canvas-*), so this fallback agrees with the WebGL grid.
    host.style.backgroundColor = "rgb(var(--field-canvas-center-rgb))"
    host.style.backgroundImage =
        "linear-gradient(90deg, rgba(var(--field-canvas-ink-rgb),var(--axis-alpha)) 1px, rgba(var(--field-canvas-ink-rgb),0) 1px), " +
                "linear-gradient(0deg, rgba(var(--field-canvas-ink-rgb),var(--axis-alpha)) 1px, rgba(var(--field-canvas-ink-rgb),0) 1px), " +
                "radial-gradient(circle at 50% 50%, rgba(var(--field-canvas-ink-rgb),var(--dot-alpha-25)) 0.8px, rgba(var(--field-canvas-ink-rgb),0) 1.2px), " +
                "radial-gradient(circle at 50% 50%, rgba(var(--field-canvas-ink-rgb),var(--dot-alpha-100)) 1.3px, rgba(var(--field-canvas-ink-rgb),0) 2.0px), " +
                "var(--field-vignette-background)"
    host.style.backgroundRepeat = "no-repeat, no-repeat, repeat, repeat, no-repeat"
    host.style.backgroundSize =
        "1px 100%, 100% 1px, ${dotSpacingSmall}px ${dotSpacingSmall}px, ${dotSpacingLarge}px ${dotSpacingLarge}px, 100% 100%"
    host.style.backgroundPosition = "0px 0px, 0px 0px, 0px 0px, 0px 0px, center center"
    installWebGLBackground(host)
    applyBackgroundAlphas()
}

private fun isEditorFocused(): Boolean {
    val active = document.activeElement ?: return false
    val className = active.asDynamic().className?.toString() ?: ""
    val inMonacoTextArea = active.classList.contains("monaco-mouse-cursor-text")
    val closestMonaco = try {
        active.asDynamic().closest?.call(active, ".monaco-editor") != null
    } catch (e: dynamic) {
        false
    }
    val textInput = active is HTMLTextAreaElement || active is HTMLInputElement
    return inMonacoTextArea || closestMonaco || textInput || className.contains("monaco", ignoreCase = true)
}

var slideNoteAnchorUid: String? = null

fun findBoxByUid(uid: String?): HTMLElement? {
    if (uid.isNullOrBlank()) return null
    val boxes = document.body!!.getElementsByClassName("box").asList()
    return boxes.firstOrNull { it.unsafeCast<dynamic>().uid == uid } as? HTMLElement
}

fun positionSlideNoteOverlay(overlay: HTMLElement, anchorUid: String?) {
    val anchorBox = findBoxByUid(anchorUid) ?: selected.firstOrNull()

    overlay.setAttribute("data-anchor-uid", anchorUid ?: "")
    if (anchorBox != null) {
        overlay.classList.remove("fallback")
        overlay.style.visibility = "hidden"
        overlay.style.display = "block"

        val rect = anchorBox.getBoundingClientRect()
        val margin = 12.0
        val overlayWidth = overlay.offsetWidth.toDouble().coerceAtLeast(1.0)
        val overlayHeight = overlay.offsetHeight.toDouble().coerceAtLeast(1.0)
        val scrollX = window.scrollX
        val scrollY = window.scrollY
        val spaceRight = window.innerWidth - rect.right
        val spaceLeft = rect.left

        var left = rect.right + margin + scrollX
        if (spaceRight < overlayWidth + margin && spaceLeft > spaceRight) {
            left = rect.left - overlayWidth - margin + scrollX
        }

        val minTop = scrollY + margin
        val maxTop = scrollY + window.innerHeight - overlayHeight - margin
        var top = rect.top + scrollY
        top = top.coerceIn(minTop, maxTop)

        overlay.style.left = "${left}px"
        overlay.style.top = "${top}px"
        overlay.style.right = "auto"
        overlay.style.bottom = "auto"
        overlay.style.visibility = "visible"
    } else {
        overlay.classList.add("fallback")
        overlay.style.left = "auto"
        overlay.style.top = "20px"
        overlay.style.right = "20px"
        overlay.style.bottom = "auto"
        overlay.style.visibility = "visible"
    }
}

// Chat UI support
data class ChatWidget(
    val widgetId: String,
    val slideshowId: String,
    val slideNumber: Int,
    val container: HTMLElement,
    val content: HTMLElement,
    val messagesArea: HTMLElement,
    val messageInput: HTMLTextAreaElement
)

private val chatWidgets = mutableMapOf<String, ChatWidget>()

private fun cleanupChatWidgets() {
    val iterator = chatWidgets.iterator()
    while (iterator.hasNext()) {
        val entry = iterator.next()
        if (!entry.value.container.isConnected) {
            iterator.remove()
        }
    }
}

private fun widgetsFor(slideshowId: String, slideNumber: Int): List<ChatWidget> =
    chatWidgets.values.filter { it.slideshowId == slideshowId && it.slideNumber == slideNumber }

fun loadChatMessages(slideshowId: String, slideNumber: Int) {
    send("load-chat-messages", js("{slideshowId: slideshowId, slideNumber: slideNumber}"))
}

fun postChatMessage(slideshowId: String, slideNumber: Int, message: String) {
    val username = URLSearchParams(document.location?.search).get("username") ?: "anonymous"
    send(
        "post-chat-message",
        js("{slideshowId: slideshowId, slideNumber: slideNumber, username: username, message: message}")
    )
}

private fun createChatWidget(
    slideshowId: String,
    slideNumber: Int,
    expanded: Boolean = false,
    showHeader: Boolean = true
): ChatWidget {
    cleanupChatWidgets()
    val widgetId = "chat-${Uuid.random()}"

    val chatContainer = document.createElement("div") as HTMLElement
    chatContainer.id = "chat-container-$widgetId"
    chatContainer.setAttribute("data-chat-widget-id", widgetId)
    chatContainer.setAttribute("data-chat-slideshow", slideshowId)
    chatContainer.setAttribute("data-chat-slide", slideNumber.toString())
    chatContainer.classList.add("slide-chat-widget")
    if (!showHeader) chatContainer.classList.add("slide-chat-widget--embedded")

    val chatContent = document.createElement("div") as HTMLElement
    chatContent.id = "chat-content-$widgetId"
    chatContent.style.display = if (showHeader) {
        if (expanded) "block" else "none"
    } else {
        "block"
    }

    val messagesArea = document.createElement("div") as HTMLElement
    messagesArea.id = "chat-messages-$widgetId"
    messagesArea.classList.add("slide-chat-messages")

    val inputArea = document.createElement("div") as HTMLElement
    inputArea.classList.add("slide-chat-input-area")

    val messageInput = document.createElement("textarea") as HTMLTextAreaElement
    messageInput.id = "chat-input-$widgetId"
    messageInput.setAttribute("placeholder", "Add a comment + return")
    messageInput.classList.add("slide-chat-input")

    fun sendCurrentMessage() {
        val message = messageInput.value.trim()
        if (message.isNotBlank()) {
            postChatMessage(slideshowId, slideNumber, message)
            messageInput.value = ""
        }
    }

    messageInput.onkeydown = { event ->
        val keyboardEvent = event
        if (keyboardEvent.key == "Enter" && !keyboardEvent.shiftKey) {
            keyboardEvent.preventDefault()
            sendCurrentMessage()
        }
    }

    if (showHeader) {
        val chatHeader = document.createElement("div") as HTMLElement
        chatHeader.classList.add("slide-chat-header")
        chatHeader.innerHTML = if (expanded) "▾ Discussion" else "▸ Discussion"

        var isExpanded = expanded
        chatHeader.onclick = {
            isExpanded = !isExpanded
            chatContent.style.display = if (isExpanded) "block" else "none"
            chatHeader.innerHTML = if (isExpanded) "▾ Discussion" else "▸ Discussion"
        }

        chatContainer.appendChild(chatHeader)
    }

    inputArea.appendChild(messageInput)
    chatContent.appendChild(messagesArea)
    chatContent.appendChild(inputArea)
    chatContainer.appendChild(chatContent)

    val widget = ChatWidget(
        widgetId = widgetId,
        slideshowId = slideshowId,
        slideNumber = slideNumber,
        container = chatContainer,
        content = chatContent,
        messagesArea = messagesArea,
        messageInput = messageInput
    )
    chatWidgets[widgetId] = widget
    loadChatMessages(slideshowId, slideNumber)
    return widget
}

fun createChatUI(
    slideshowId: String,
    slideNumber: Int,
    expanded: Boolean = false,
    showHeader: Boolean = true
): HTMLElement {
    return createChatWidget(slideshowId, slideNumber, expanded, showHeader).container
}

@JsExport
fun mountSharedChat(
    containerId: String,
    slideshowId: String,
    slideNumber: Int = 0,
    expanded: Boolean = false,
    showHeader: Boolean = true
) {
    cleanupChatWidgets()
    val host = document.getElementById(containerId) as? HTMLElement ?: return
    val widget = createChatWidget(slideshowId, slideNumber, expanded, showHeader)
    host.innerHTML = ""
    host.appendChild(widget.container)
}

@Suppress("unused")
private val exposeChatMount = run {
    window.asDynamic().mountSharedChat = ::mountSharedChat
    true
}

fun displayChatMessages(target: HTMLElement, messages: List<ChatMessage>) {
    val messagesArea = target
    messagesArea.innerHTML = ""

    if (messages.isEmpty()) {
        val emptyMsg = document.createElement("div") as HTMLElement
        emptyMsg.classList.add("slide-chat-empty")
        emptyMsg.innerHTML = "No messages yet"
        messagesArea.appendChild(emptyMsg)
    } else {
        fun formatTimestamp(raw: String): String {
            fun isValidDate(date: dynamic): Boolean = js("!isNaN(date.getTime())") as Boolean

            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""

            val candidates = mutableListOf<dynamic>()

            trimmed.toDoubleOrNull()?.let { numeric ->
                val millis = when {
                    numeric > 1e12 -> numeric
                    numeric > 1e9 -> numeric * 1000
                    else -> numeric
                }
                candidates.add(eval("new Date($millis)"))
            }

            val normalized = trimmed
                .replace(" ", "T")
                .replace(Regex("(\\.\\d{3})\\d+")) { it.groupValues[1] }

            candidates.add(eval("new Date('$normalized')"))

            if (!normalized.endsWith("Z") && normalized.contains("T")) {
                candidates.add(eval("new Date('$normalized' + 'Z')"))
            }

            val date = candidates.firstOrNull { isValidDate(it) } ?: return ""
            return date.toLocaleTimeString("en-US", js("{hour: '2-digit', minute: '2-digit'}"))
        }

        messages.forEach { msg ->
            val msgDiv = document.createElement("div") as HTMLElement
            msgDiv.classList.add("slide-chat-message")

            val header = document.createElement("div") as HTMLElement
            header.classList.add("slide-chat-message-header")

            val timestamp = formatTimestamp(msg.timestamp)

            header.innerHTML = if (timestamp.isNotEmpty()) {
                "<strong>${msg.username}</strong> <span class='slide-chat-message-time'>$timestamp</span>"
            } else {
                "<strong>${msg.username}</strong>"
            }

            val content = document.createElement("div") as HTMLElement
            content.classList.add("slide-chat-message-content")
            content.textContent = msg.message

            msgDiv.appendChild(header)
            msgDiv.appendChild(content)
            messagesArea.appendChild(msgDiv)
        }

        // Scroll to bottom
        messagesArea.scrollTop = messagesArea.scrollHeight.toDouble()
    }
}

fun repositionSlideNoteOverlayIfVisible() {
    val overlay = document.getElementById("slide-note-overlay") as? HTMLElement ?: return
    if (overlay.style.display != "none") {
        positionSlideNoteOverlay(overlay, slideNoteAnchorUid)
        // Redraw annotations when the overlay moves
        if (currentAnnotations.isNotEmpty()) {
            redrawSlideAnnotations()
            scheduleSlideAnnotationRedraw(80)
        }
    }
}

/**
 * Creates HTML with text truncated to a certain length (DEPRECATED - kept for reference)
 */
private fun createTruncatedHTML(html: String, targetText: String): String {
    return html
}


@JsExport
@JsName("select")
fun select(selector: String): List<HTMLElement> {
    val s = document.querySelectorAll(selector)
    return (0 until s.length).mapNotNull {
        s.item(it) as? HTMLElement
    }
}

/**
 * Replace the browser's visible-layer set, mirror it to the session server, and recompute box,
 * output, and connection visibility. An empty set hides every layered box. [duration] is
 * milliseconds and matters only when [animated] is true.
 */
fun setVisibleLayers(layers: Set<String>, animated: Boolean = false, duration: Double = 300.0) {
    val before = visibleLayers.toList()
    visibleLayers.clear()
    visibleLayers.addAll(layers)
    layerDebugLog(
        "setVisibleLayers",
        json(
            "before" to before,
            "after" to visibleLayers.toList(),
            "animated" to animated,
            "duration" to duration
        )
    )
    send(Message("set-visible-layers").payload(SetVisibleLayers(layers.toList(), animated, duration)))
    refreshLayersPanel()
    if (animated) {
        updateAllBoxVisibility(animated = true, duration = duration)
        setTimeout({ canvasGestures.rebuildConnectionGroup() }, duration.toInt() + 30)
    } else {
        updateAllBoxVisibility()
        canvasGestures.rebuildConnectionGroup()
    }
}

/**
 * Ask the server to leave the current active layer and enter [layer]. The server snapshots frames
 * for boxes belonging to the old layer, then applies stored frames for the new layer. Passing null
 * deactivates frame capture but does not restore a pre-layer baseline.
 */
fun setActiveLayer(layer: String?, animated: Boolean = false, duration: Double = 500.0) {
    val before = activeLayer
    activeLayer = layer
    layerDebugLog(
        "setActiveLayer",
        json(
            "before" to before,
            "after" to activeLayer,
            "animated" to animated,
            "duration" to duration
        )
    )
    send(Message("set-active-layer").payload(SetActiveLayer(layer, animated, duration)))
    refreshLayersPanel()
}

/** Read layer names currently represented in browser box properties, returning `default` if empty. */
fun getAllLayers(): Set<String> {
    val allLayers = mutableSetOf<String>()
    select(".box").forEach { box ->
        val layers = box.asDynamic().box_layers as? String
        if (layers != null) {
            layers.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach {
                allLayers.add(it)
            }
        }
        // Extract layer names from layerFrames map
        val layerFrames = box.asDynamic().box_layerFrames
        if (layerFrames != null && layerFrames != undefined) {
            try {
                // Use for..in loop to iterate over object keys safely
                for (key in js("Object.keys(layerFrames)") as Array<String>) {
                    allLayers.add(key)
                }
            } catch (e: Exception) {
                console.warn("Failed to extract layer names from layerFrames for box " + box.asDynamic().uid, e)
            }
        }
    }
    if (allLayers.isEmpty()) {
        allLayers.add("default")
    }
    return allLayers
}

private const val FRAME_VISIBILITY_EPSILON = 1e-6
private const val OFFLINE_BOX_VISIBLE_OPACITY = 0.72
private const val OFFLINE_BOX_ARRIVAL_DURATION_MS = 180

fun hasRenderableFrame(box: HTMLElement): Boolean {
    val d = box.unsafeCast<dynamic>()
    val w = (d.data_w as? Number)?.toDouble() ?: 0.0
    val h = (d.data_h as? Number)?.toDouble() ?: 0.0
    return w > FRAME_VISIBILITY_EPSILON || h > FRAME_VISIBILITY_EPSILON
}

private fun boxVisibleOpacity(box: HTMLElement): String =
    if (box.classList.contains("offline") || box.asDynamic().offline == true) {
        OFFLINE_BOX_VISIBLE_OPACITY.toString()
    } else {
        "1"
    }

private fun animateOfflineBoxArrival(box: HTMLElement) {
    if (!box.classList.contains("offline") && box.asDynamic().offline != true) return
    if (!isBoxVisible(box) || !hasRenderableFrame(box)) return

    box.style.transition = "opacity ${OFFLINE_BOX_ARRIVAL_DURATION_MS}ms ease-out, filter 0.16s"
    box.style.opacity = "0.35"
    window.setTimeout({
        box.style.opacity = boxVisibleOpacity(box)
    }, 0)
    window.setTimeout({
        box.style.transition = ""
        if (isBoxVisible(box)) {
            box.style.opacity = boxVisibleOpacity(box)
        }
    }, OFFLINE_BOX_ARRIVAL_DURATION_MS)
}

private val initialBoxPlaceholders = mutableMapOf<String, HTMLElement>()
private var initialBoxPlaceholderLayer: HTMLElement? = null

private fun publishInitialPlaceholderCount(lastFrameCount: Int? = null) {
    val w = window.asDynamic()
    if (lastFrameCount != null) {
        w.__fieldInitialFrameCount = lastFrameCount
    }
    w.__fieldInitialPlaceholderCount = initialBoxPlaceholders.size
}

private fun removeBoxPlaceholder(uid: String) {
    val fromMap = initialBoxPlaceholders.remove(uid)
    val fromHtml = if (fromMap == null) {
        initialBoxPlaceholderLayer
            ?.getElementsByClassName("box-placeholder")
            ?.asList()
            ?.firstOrNull {
                val element = it as? HTMLElement
                element?.asDynamic()?.uid == uid || element?.getAttribute("data-uid") == uid
            } as? HTMLElement
    } else null
    (fromMap ?: fromHtml)?.remove()
    publishInitialPlaceholderCount()
}

private fun initialPlaceholderLayer(): HTMLElement {
    val existing = initialBoxPlaceholderLayer
    if (existing != null) return existing

    val layer = (document.querySelector(".box-placeholder-layer") as? HTMLElement)
        ?: (document.createElement("div") as HTMLElement).also {
            it.classList.add("box-placeholder-layer")
            it.setAttribute("aria-hidden", "true")
            document.body?.appendChild(it)
        }
    initialBoxPlaceholderLayer = layer
    layer.getElementsByClassName("box-placeholder").asList().forEach {
        val element = it as? HTMLElement ?: return@forEach
        val uid = (element.asDynamic().uid as? String)
            ?: element.getAttribute("data-uid")
            ?: return@forEach
        element.asDynamic().uid = uid
        initialBoxPlaceholders[uid] = element
    }
    syncInitialPlaceholderLayerTransform()
    return layer
}

private fun syncInitialPlaceholderLayerTransform() {
    val layer = initialBoxPlaceholderLayer ?: return
    layer.style.transform = CanvasCamera.main.canvasTransform()
}

private fun renderInitialBoxPlaceholders(frames: List<InitialBoxFrame>) {
    publishInitialPlaceholderCount(frames.size)
    if (frames.isNotEmpty()) {
        hideSplashScreenImmediately()
    }
    val layer = initialPlaceholderLayer()
    frames.forEach { initial ->
        val uid = initial.uid
        if (uid == "root") return@forEach
        val existingBox = document.body?.getElementsByClassName("box")?.asList()
            ?.firstOrNull { it.unsafeCast<dynamic>().uid == uid } as? HTMLElement
        if (existingBox != null && !existingBox.classList.contains("offline") && existingBox.asDynamic().offline != true) {
            removeBoxPlaceholder(uid)
            return@forEach
        }

        val frame = initial.frame
        var placeholder = initialBoxPlaceholders[uid]
            ?: layer.getElementsByClassName("box-placeholder").asList().firstOrNull {
                val element = it as? HTMLElement
                element?.asDynamic()?.uid == uid || element?.getAttribute("data-uid") == uid
            } as? HTMLElement
        if (placeholder == null) {
            placeholder = document.createElement("div") as HTMLElement
            placeholder.classList.add("box-placeholder")
            placeholder.setAttribute("aria-hidden", "true")
            placeholder.asDynamic().uid = uid
            placeholder.setAttribute("data-uid", uid)
            layer.appendChild(placeholder)
        }
        initialBoxPlaceholders[uid] = placeholder
        placeholder.style.transform = "translate(${frame.x}px, ${frame.y}px)"
        placeholder.style.width = "${frame.w}px"
        placeholder.style.height = "${frame.h}px"
        placeholder.style.display =
            if (frame.w > FRAME_VISIBILITY_EPSILON || frame.h > FRAME_VISIBILITY_EPSILON) "block" else "none"
    }
    publishInitialPlaceholderCount(frames.size)
}

internal fun applyFrameToBox(box: HTMLElement, frame: Rect) {
    box.style.transform = "translate(${frame.x}px, ${frame.y}px)"
    box.style.width = "${frame.w}px"
    box.style.height = "${frame.h}px"

    val d = box.unsafeCast<dynamic>()
    d.data_x = frame.x
    d.data_y = frame.y
    d.data_w = frame.w
    d.data_h = frame.h
    CanvasCamera.place(box)
}

private fun applyBoxVisibilityImmediate(box: HTMLElement, includeOutputArea: Boolean = false) {
    val visible = isBoxVisible(box)
    // A fade already heading where this would put the box finishes on its own; snapping it there
    // now is what made layer changes blink instead of fade.
    if (isFadingTo(box, visible)) return

    // Immediate state changes can race against prior fade-out timers; cancel those first.
    clearPendingVisibilityHide(box)

    val uid = box.asDynamic().uid as? String ?: "(unknown)"
    val boxLayers = (box.asDynamic().box_layers as? String) ?: "default"
    val serverVisible = box.asDynamic().server_visible as? Boolean

    layerDebugLog(
        "applyBoxVisibilityImmediate",
        json(
            "uid" to uid,
            "visible" to visible,
            "includeOutputArea" to includeOutputArea,
            "layers" to boxLayers,
            "server_visible" to serverVisible,
            "displayBefore" to box.style.display,
            "visibilityBefore" to box.style.visibility
        )
    )

    box.style.visibility = if (visible) "visible" else "hidden"
    box.style.opacity = if (visible) boxVisibleOpacity(box) else "0"
    box.style.asDynamic().pointerEvents = if (visible) "auto" else "none"
    if (visible) box.style.display = "flex" else box.style.display = "none"

    // Showing a box always shows its output area too. A box can be judged invisible for a moment
    // while it is being created, and a full updateAllBoxVisibility pass in that window hides the
    // output area; the per-box calls that later show the box pass includeOutputArea = false, so
    // its output stayed display:none behind a visible box (the funFeatures layers-panel capture).
    if (!includeOutputArea && !visible) return

    val outputArea = box.getElementsByClassName("outputArea").asList().firstOrNull() as? HTMLElement
    if (outputArea != null) {
        clearPendingVisibilityHide(outputArea)
        outputArea.style.visibility = if (visible) "visible" else "hidden"
        outputArea.style.opacity = if (visible) "1" else "0"
        outputArea.style.asDynamic().pointerEvents = if (visible) "auto" else "none"
        if (visible) {
            outputArea.style.removeProperty("display")
        } else {
            outputArea.style.display = "none"
        }
    }
}

/**
 * True only for a renderable, server-visible, non-tombstoned box whose comma-separated `layers`
 * property intersects [visibleLayers]. A missing `layers` property means `default`.
 */
fun isBoxVisible(box: HTMLElement): Boolean {
    if (!hasRenderableFrame(box)) return false
    if (((box.asDynamic().server_visible as? Boolean) ?: true).not()) return false
    if (box.classList.contains("tombstoned")) return false
    val boxLayers = (box.asDynamic().box_layers as? String) ?: "default"
    val layers = boxLayers.split(",").map { it.trim() }.filter { it.isNotEmpty() }
    return layers.any { layer -> visibleLayers.contains(layer) }
}

private fun clearPendingVisibilityHide(element: HTMLElement) {
    val pending = element.asDynamic().__visibilityHideTimeout
    if (pending != null && pending != js("undefined")) {
        val uid = element.asDynamic().uid as? String ?: element.className
        layerDebugLog("clearPendingVisibilityHide", json("id" to uid, "handle" to pending))
        window.clearTimeout((pending as Number).toInt())
        element.asDynamic().__visibilityHideTimeout = null
    }
}

/**
 * Fades [element] in or out over [duration] ms. An element already showing (or already hidden) stays
 * as it is rather than blinking, and while the fade runs [applyBoxVisibilityImmediate] leaves it
 * alone, so the server's echoes of the same change (`visible`, an animated frame) cannot cut it short.
 */
private fun applyFadeVisibility(element: HTMLElement, show: Boolean, duration: Double) {
    clearPendingVisibilityHide(element)
    val uid = element.asDynamic().uid as? String ?: element.className
    layerDebugLog(
        "applyFadeVisibility",
        json(
            "id" to uid,
            "show" to show,
            "duration" to duration,
            "displayBefore" to element.style.display,
            "visibilityBefore" to element.style.visibility
        )
    )
    val target = if (!show) "0" else if (element.classList.contains("box")) boxVisibleOpacity(element) else "1"
    val wasHidden = element.style.display == "none" || element.style.visibility == "hidden"
    val generation = ((element.asDynamic().__fadeGeneration as? Int) ?: 0) + 1
    element.asDynamic().__fadeGeneration = generation
    element.asDynamic().__fadeShow = show
    element.asDynamic().__fadeUntil = window.performance.now() + duration
    // Keep a frame transition (an active-layer switch moves boxes as they fade) alongside the fade.
    val others = element.style.transition.split(",").map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("opacity") && it != "none" && it != "all" }
    element.style.transition = (others + "opacity ${duration}ms ease").joinToString(", ")
    if (show) {
        if (element.classList.contains("box")) {
            element.style.display = "flex"
        } else {
            element.style.removeProperty("display")
        }
        element.style.visibility = "visible"
        element.style.asDynamic().pointerEvents = "auto"
        if (wasHidden) {
            // Start from transparent and let layout see it, or the browser never runs the transition.
            element.style.opacity = "0"
            element.getBoundingClientRect()
        }
        element.style.opacity = target
    } else {
        element.style.opacity = "0"
        element.style.asDynamic().pointerEvents = "none"
        val hideHandle = setTimeout({
            layerDebugLog("applyFadeVisibility hide timer fired", json("id" to uid, "duration" to duration))
            element.style.visibility = "hidden"
            element.style.display = "none"
            element.asDynamic().__visibilityHideTimeout = null
        }, duration.toInt())
        element.asDynamic().__visibilityHideTimeout = hideHandle
        layerDebugLog(
            "applyFadeVisibility scheduled hide timer",
            json("id" to uid, "handle" to hideHandle, "duration" to duration)
        )
    }
    // Drop the opacity transition afterwards, so later changes (an offline box dimming) are not slowed.
    window.setTimeout({
        if (element.asDynamic().__fadeGeneration == generation) {
            element.style.transition = element.style.transition.split(",").map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("opacity") }.joinToString(", ")
        }
    }, duration.toInt() + 20)
}

/** Whether [element] is part-way through [applyFadeVisibility] towards [show]. */
private fun isFadingTo(element: HTMLElement, show: Boolean): Boolean {
    val until = element.asDynamic().__fadeUntil as? Double ?: return false
    return window.performance.now() < until && element.asDynamic().__fadeShow == show
}

fun updateAllBoxVisibility(animated: Boolean = false, duration: Double = 250.0) {
    layerDebugLog(
        "updateAllBoxVisibility",
        json(
            "animated" to animated,
            "duration" to duration,
            "visibleLayers" to visibleLayers.toList()
        )
    )
    select(".box").forEach { box ->
        val visible = isBoxVisible(box)
        val outputArea = box.getElementsByClassName("outputArea").asList().firstOrNull() as? HTMLElement

        if (animated) {
            applyFadeVisibility(box, visible, duration)
            if (outputArea != null) {
                applyFadeVisibility(outputArea, visible, duration)
            }
        } else {
            applyBoxVisibilityImmediate(box, includeOutputArea = true)
        }
    }
}


fun showCheatsheet() {
    // Redraw the key legends from the live bindings: cheap, and it means the card can never show a
    // shortcut the user has since rebound.
    val render = window.asDynamic().renderCheatsheetKeys
    if (render != null && render != undefined) render()

    (document.getElementById("overlaycanvas") as HTMLElement).style.unsafeCast<dynamic>().backdropFilter =
        "blur(20px) brightness(0.0)"
    select("#cheatsheet").forEach {
        it.style.opacity = "1"
        it.style.unsafeCast<dynamic>().pointerEvents = "auto"
        it.onclick = { event ->
            hideCheatsheet()
        }
    }
}

fun hideCheatsheet() {
    println(select("#cheatsheet"))
    (document.getElementById("overlaycanvas") as HTMLElement).style.unsafeCast<dynamic>().backdropFilter = ""
    select("#cheatsheet").forEach {
        it.style.opacity = "0"
        it.style.unsafeCast<dynamic>().pointerEvents = "none"
    }
}

private fun ensureSelectionBadge(box: HTMLElement): HTMLElement {
    val existing = box.getElementsByClassName("selection-order-badge").asList().firstOrNull() as? HTMLElement
    if (existing != null) return existing

    val badge = document.createElement("div") as HTMLElement
    badge.classList.add("selection-order-badge")
    box.appendChild(badge)
    return badge
}

private fun normalizeSelection(): List<HTMLElement> {
    // Keep only elements that are still connected and visually selected
    val alive = selected.filter { element ->
        val connected = element.isConnected
        connected && element.classList.contains("selected")
    }
    if (alive.size != selected.size) {
        selected.clear()
        alive.forEach { selected.add(it) }

        selectedList = eval("[]")
        selected.forEach { selectedList.push(it) }
        window.unsafeCast<dynamic>().selectedList = selectedList
        window.unsafeCast<dynamic>().selectedProperty = selectedProperty
    }
    return alive
}

private fun updateSelectionBadges() {
    val normalized = normalizeSelection()
    val orderMap = if (normalized.size >= 2) {
        normalized.withIndex().associate { (idx, element) -> element to idx + 1 }
    } else emptyMap()
    val boxes = document.body?.getElementsByClassName("box")?.asList().orEmpty()

    boxes.forEach { element ->
        val box = element as HTMLElement
        val order = orderMap[box]
        if (order != null) {
            val badge = ensureSelectionBadge(box)
            badge.textContent = order.toString()
            badge.classList.add("visible")
            box.setAttribute("data-selection-order", order.toString())
        } else {
            box.removeAttribute("data-selection-order")
            val badges = box.getElementsByClassName("selection-order-badge").asList()
            badges.forEach { b ->
                val badge = b as? HTMLElement
                if (badge?.parentElement == box) {
                    box.removeChild(badge)
                }
            }
        }
    }
}

private const val spatialNavPadding = 12.0
private const val spatialNavDoubleTapThresholdMs = 360.0

private fun isSpatialNavCandidate(box: HTMLElement?): Boolean {
    if (box == null) return false
    if (!box.isConnected) return false
    if (box.classList.contains("tombstoned")) return false
    if (!isBoxVisible(box)) return false
    val rect = box.getBoundingClientRect()
    return rect.width > 0.0 && rect.height > 0.0
}

private fun rectCenter(rect: DOMRect): Pair<Double, Double> =
    Pair(rect.left + rect.width / 2.0, rect.top + rect.height / 2.0)

private fun inflateRect(rect: DOMRect, pad: Double): DOMRect {
    val left = rect.left - pad
    val top = rect.top - pad
    val width = rect.width + pad * 2.0
    val height = rect.height + pad * 2.0
    return js("new DOMRect(left, top, width, height)") as DOMRect
}

private fun bookmarkSlotsByBox(): Map<String, List<Int>> {
    return try {
        loadBookmarks().bookmarks.mapNotNull { bookmark ->
            val uid = bookmark.selectedBox ?: return@mapNotNull null
            val num = bookmark.id.removePrefix("bookmark_").toIntOrNull() ?: return@mapNotNull null
            uid to num
        }.groupBy({ it.first }, { it.second })
    } catch (_: dynamic) {
        emptyMap()
    }
}

private fun findDirectionalSpatialTargets(anchor: HTMLElement): Map<CardinalDirection, HTMLElement> {
    val anchorRect = anchor.getBoundingClientRect()
    val (ax, ay) = rectCenter(anchorRect)
    val boxes = document.body?.getElementsByClassName("box")?.asList().orEmpty()
        .mapNotNull { it as? HTMLElement }
        .filter { it != anchor && isSpatialNavCandidate(it) }

    val best = mutableMapOf<CardinalDirection, Pair<HTMLElement, Double>>()

    boxes.forEach { candidate ->
        val rect = candidate.getBoundingClientRect()
        val (cx, cy) = rectCenter(rect)
        val dx = cx - ax
        val dy = cy - ay
        if (abs(dx) < 1e-3 && abs(dy) < 1e-3) return@forEach

        val direction = if (abs(dx) > abs(dy)) {
            if (dx > 0) CardinalDirection.EAST else CardinalDirection.WEST
        } else {
            if (dy > 0) CardinalDirection.SOUTH else CardinalDirection.NORTH
        }

        val primary =
            if (direction == CardinalDirection.EAST || direction == CardinalDirection.WEST) abs(dx) else abs(dy)
        val secondary =
            if (direction == CardinalDirection.EAST || direction == CardinalDirection.WEST) abs(dy) else abs(dx)
        val score = primary + secondary * 0.2

        val existing = best[direction]
        if (existing == null || score < existing.second) {
            best[direction] = candidate to score
        }
    }

    return best.mapValues { it.value.first }
}

private fun ensureSpatialNavOverlay(): HTMLElement {
    val existing = document.getElementById("spatial-nav-overlay") as? HTMLElement
    if (existing != null) return existing
    val overlay = document.createElement("div") as HTMLElement
    overlay.id = "spatial-nav-overlay"
    overlay.classList.add("spatial-nav-overlay")
    document.body?.appendChild(overlay)
    return overlay
}

private fun clearSpatialNavOverlay() {
    val existing = document.getElementById("spatial-nav-overlay") as? HTMLElement
    existing?.parentElement?.removeChild(existing)
}

private fun renderSpatialNavOverlay(anchor: HTMLElement) {
    if (!spatialNavActive) {
        clearSpatialNavOverlay()
        return
    }

    val overlay = ensureSpatialNavOverlay()
    overlay.innerHTML = ""

    val svg = document.createElementNS("http://www.w3.org/2000/svg", "svg") as SVGSVGElement
    svg.setAttribute("class", "spatial-nav-lines")
    svg.setAttribute("width", "100%")
    svg.setAttribute("height", "100%")
    overlay.appendChild(svg)

    val anchorRect = anchor.getBoundingClientRect()
    val bookmarkMap = bookmarkSlotsByBox()

    fun appendHighlight(rect: DOMRect, isAnchor: Boolean) {
        val highlight = document.createElement("div") as HTMLElement
        highlight.classList.add("spatial-nav-highlight")
        if (isAnchor) highlight.classList.add("anchor")
        highlight.style.left = "${rect.left}px"
        highlight.style.top = "${rect.top}px"
        highlight.style.width = "${rect.width}px"
        highlight.style.height = "${rect.height}px"
        overlay.appendChild(highlight)
    }

    fun appendBadge(rect: DOMRect, direction: CardinalDirection) {
        val badge = document.createElement("div") as HTMLElement
        badge.classList.add("spatial-nav-badge")
        badge.textContent = direction.label
        val (left, top) = when (direction) {
            CardinalDirection.NORTH -> Pair(rect.left + rect.width / 2.0, rect.top - 16.0)
            CardinalDirection.SOUTH -> Pair(rect.left + rect.width / 2.0, rect.bottom + 16.0)
            CardinalDirection.EAST -> Pair(rect.right + 16.0, rect.top + rect.height / 2.0)
            CardinalDirection.WEST -> Pair(rect.left - 16.0, rect.top + rect.height / 2.0)
        }
        badge.style.left = "${left}px"
        badge.style.top = "${top}px"
        overlay.appendChild(badge)
    }

    fun appendBookmarkBadges(rect: DOMRect, labels: List<Int>, anchorLeft: Double? = null, anchorTop: Double? = null) {
        labels.forEachIndexed { index, num ->
            val badge = document.createElement("div") as HTMLElement
            badge.classList.add("spatial-nav-bookmark-badge")
            badge.textContent = "F$num"
            val defaultLeft: Double
            val defaultTop: Double
            if (anchorLeft != null && anchorTop != null) {
                defaultLeft = anchorLeft + index * 36.0
                defaultTop = anchorTop
            } else {
                // Spread along top edge, centered
                val spread = (index - (labels.size - 1) / 2.0) * 36.0
                defaultLeft = rect.left + rect.width / 2.0 + spread
                defaultTop = rect.top
            }
            badge.style.left = "${defaultLeft}px"
            badge.style.top = "${defaultTop}px"
            overlay.appendChild(badge)
        }
    }

    val anchorHighlight = inflateRect(anchorRect, spatialNavPadding)
    appendHighlight(anchorHighlight, true)
    val (ax, ay) = rectCenter(anchorHighlight)

    spatialNavTargets.forEach { (direction, target) ->
        if (!isSpatialNavCandidate(target)) return@forEach
        val rect = target.getBoundingClientRect()
        val targetHighlight = inflateRect(rect, spatialNavPadding)
        appendHighlight(targetHighlight, false)
        appendBadge(targetHighlight, direction)
        bookmarkMap[target.asDynamic().uid as? String ?: ""]?.let { slots ->
            val (arrowLeft, arrowTop) = when (direction) {
                CardinalDirection.NORTH -> Pair(targetHighlight.left + targetHighlight.width / 2.0, targetHighlight.top)
                CardinalDirection.SOUTH -> Pair(
                    targetHighlight.left + targetHighlight.width / 2.0,
                    targetHighlight.bottom
                )

                CardinalDirection.EAST -> Pair(
                    targetHighlight.right,
                    targetHighlight.top + targetHighlight.height / 2.0
                )

                CardinalDirection.WEST -> Pair(targetHighlight.left, targetHighlight.top + targetHighlight.height / 2.0)
            }
            appendBookmarkBadges(targetHighlight, slots, arrowLeft, arrowTop)
        }
        val (tx, ty) = rectCenter(targetHighlight)
        val dx = tx - ax
        val dy = ty - ay
        val start = clipRay(anchorHighlight, dx, dy).point
        val end = clipRay(targetHighlight, -dx, -dy).point
        val line = document.createElementNS(svg.namespaceURI, "line") as SVGElement
        line.setAttribute("x1", start.x.toString())
        line.setAttribute("y1", start.y.toString())
        line.setAttribute("x2", end.x.toString())
        line.setAttribute("y2", end.y.toString())
        line.setAttribute("class", "spatial-nav-line")
        svg.appendChild(line)
    }

    val targetedUids = spatialNavTargets.values.mapNotNull { it.asDynamic().uid as? String }.toSet()
    bookmarkMap.forEach { (uid, slots) ->
        if (targetedUids.contains(uid)) return@forEach
        val box = findBoxByUid(uid) ?: return@forEach
        if (!isSpatialNavCandidate(box)) return@forEach
        val rect = inflateRect(box.getBoundingClientRect(), spatialNavPadding)
        appendBookmarkBadges(rect, slots)
    }
}

private fun refreshSpatialNavTargets() {
    if (!spatialNavActive) return
    val anchor = selected.lastOrNull()?.takeIf { isSpatialNavCandidate(it) }
        ?: spatialNavAnchor?.takeIf { isSpatialNavCandidate(it) }
    if (anchor == null) {
        deactivateSpatialNavMode()
        return
    }
    spatialNavAnchor = anchor
    spatialNavTargets.clear()
    spatialNavTargets.putAll(findDirectionalSpatialTargets(anchor))
    renderSpatialNavOverlay(anchor)
}

private fun activateSpatialNav(triggerKey: String) {
    if (spatialNavActive && spatialNavKey == triggerKey) {
        refreshSpatialNavTargets()
        return
    }
    val anchor = selected.lastOrNull() ?: return
    spatialNavActive = true
    spatialNavKey = triggerKey
    spatialNavAnchor = anchor
    refreshSpatialNavTargets()
}

private fun deactivateSpatialNavMode() {
    spatialNavActive = false
    spatialNavKey = null
    spatialNavAnchor = null
    spatialNavTargets.clear()
    clearSpatialNavOverlay()
    if (!shouldAutoDisplayEditor()) return
    try {
        switchToMonaco()
    } catch (_: dynamic) {
    }
    try {
        val editor = window.asDynamic().globalEditor
        if (editor != null && editor.focus != undefined) {
            editor.focus()
        }
    } catch (_: dynamic) {
    }
}

private fun installSpatialNavigationShortcut() {
    var lastMetaDown = 0.0
    var lastCtrlDown = 0.0
    var lastMetaDownSerial = 0
    var lastCtrlDownSerial = 0
    var lastMetaWasPure = false
    var lastCtrlWasPure = false
    var keydownSerial = 0
    // Held Control snaps a drag in progress (BoxSnapping.kt), so tapping it twice mid-drag must
    // not also open spatial navigation.
    var pointerButtonsDown = 0
    window.addEventListener("pointerdown", { pointerButtonsDown = ((it as MouseEvent).buttons as Number).toInt() }, js("({capture: true})"))
    window.addEventListener("pointerup", { pointerButtonsDown = ((it as MouseEvent).buttons as Number).toInt() }, js("({capture: true})"))
    window.addEventListener("blur", { pointerButtonsDown = 0 })

    fun trackTrigger(key: String, event: KeyboardEvent) {
        val now = window.performance.now()
        val alreadyPressed = if (key == "Meta") metaPressed else ctrlPressed
        val lastDown = if (key == "Meta") lastMetaDown else lastCtrlDown
        val lastSerial = if (key == "Meta") lastMetaDownSerial else lastCtrlDownSerial
        val lastPure = if (key == "Meta") lastMetaWasPure else lastCtrlWasPure
        val isPure = when (key) {
            "Meta" -> !(event.shiftKey || event.altKey || event.ctrlKey)
            "Control" -> !(event.shiftKey || event.altKey || event.metaKey)
            else -> true
        }
        val noInterveningKey = lastSerial != 0 && lastSerial == keydownSerial - 1
        val shouldTrigger = !alreadyPressed &&
                pointerButtonsDown == 0 &&
                lastPure &&
                isPure &&
                noInterveningKey &&
                now - lastDown < spatialNavDoubleTapThresholdMs

        if (shouldTrigger) {
            event.preventDefault()
            activateSpatialNav(key)
        }

        if (key == "Meta") {
            metaPressed = true
            lastMetaDown = if (shouldTrigger) 0.0 else now
            lastMetaDownSerial = if (shouldTrigger) 0 else keydownSerial
            lastMetaWasPure = if (shouldTrigger) false else isPure
        } else {
            ctrlPressed = true
            lastCtrlDown = if (shouldTrigger) 0.0 else now
            lastCtrlDownSerial = if (shouldTrigger) 0 else keydownSerial
            lastCtrlWasPure = if (shouldTrigger) false else isPure
        }
    }

    window.addEventListener("keydown", { raw ->
        val event = raw as KeyboardEvent
        if (!event.repeat) {
            keydownSerial += 1
        }
        when (event.key) {
            "Meta" -> if (!event.repeat) trackTrigger("Meta", event)
            "Control" -> if (!event.repeat) trackTrigger("Control", event)
        }

        if (spatialNavActive && spatialNavKey != null) {
            val triggerHeld = when (spatialNavKey) {
                "Meta" -> metaPressed || event.metaKey
                "Control" -> ctrlPressed || event.ctrlKey
                else -> false
            }
            if (!triggerHeld) {
                deactivateSpatialNavMode()
                return@addEventListener
            }
            when (event.key) {
                "ArrowUp", "ArrowDown", "ArrowLeft", "ArrowRight" -> {
                    event.preventDefault()
                    event.stopPropagation()
                    val dir = when (event.key) {
                        "ArrowUp" -> CardinalDirection.NORTH
                        "ArrowDown" -> CardinalDirection.SOUTH
                        "ArrowLeft" -> CardinalDirection.WEST
                        else -> CardinalDirection.EAST
                    }
                    val target = spatialNavTargets[dir]
                    if (target != null) {
                        selected.toList().forEach { deselectBox(it) }
                        selectBox(target)
                        ensureBoxVisibleForNavigation(target)
                        spatialNavAnchor = target
                        refreshSpatialNavTargets()
                    } else {
                        spatialNavAnchor?.let { renderSpatialNavOverlay(it) }
                    }
                }

                "Enter" -> {
                    event.preventDefault()
                    event.stopPropagation()
                    deactivateSpatialNavMode()
                    val edit = window.asDynamic().editSelectedCanvasBox
                    if (edit != null && edit != undefined) edit()
                }

                "Escape" -> {
                    event.preventDefault()
                    event.stopPropagation()
                    deactivateSpatialNavMode()
                }
            }
        }
    }, true)

    window.addEventListener("keyup", { raw ->
        val event = raw as KeyboardEvent
        when (event.key) {
            "Meta" -> {
                metaPressed = false
                if (spatialNavActive && spatialNavKey == "Meta") {
                    deactivateSpatialNavMode()
                }
            }

            "Control" -> {
                ctrlPressed = false
                if (spatialNavActive && spatialNavKey == "Control") {
                    deactivateSpatialNavMode()
                }
            }
        }
    }, true)

    window.addEventListener("blur", {
        metaPressed = false
        ctrlPressed = false
        if (spatialNavActive) {
            deactivateSpatialNavMode()
        }
    })
}


fun deselectBox(it: HTMLElement) {
    it.classList.remove("selected")
    it.unsafeCast<dynamic>().selected = false
    if (selected.contains(it)) {
        selected.remove(it)

        selectedList = eval("[]")
        selected.forEach { selectedList.push(it) }
        window.unsafeCast<dynamic>().selectedList = selectedList
        window.unsafeCast<dynamic>().selectedProperty = selectedProperty

        events["selectionChanged"] = {
            onSelectedChange.entries.retainAll { (k, v) -> v() }
            false
        }
    }
    updateSelectionBadges()
    selectionContextChanged()

}

private fun bringBoxToFront(it: HTMLElement) {
    val boxes = document.body!!.getElementsByClassName("box").asList()
    if (boxes.isEmpty()) return
    var maxZ = Int.MIN_VALUE
    var maxCount = 0
    var maxBox: HTMLElement? = null
    boxes.forEach { box ->
        val z = box.unsafeCast<HTMLElement>().style.zIndex.toIntOrNull() ?: 0
        if (z > maxZ) {
            maxZ = z
            maxCount = 1
            maxBox = box.unsafeCast<HTMLElement>()
        } else if (z == maxZ) {
            maxCount++
        }
    }
    val selectedZ = it.style.zIndex.toIntOrNull() ?: 0
    if (maxBox == null) return
    if (maxCount == 1 && maxBox != it) {
        maxBox.style.zIndex = selectedZ.toString()
        it.style.zIndex = maxZ.toString()
    } else {
        it.style.zIndex = (maxZ + 1).toString()
    }
}

fun selectBox(it: HTMLElement) {
    it.classList.add("selected")
    it.unsafeCast<dynamic>().selected = true
    if (!selected.contains(it)) {
        selected.add(it)
        if (selected.size == 1) {
            val defaultProperty = it.unsafeCast<dynamic>().default_property as? String
            val editorProperty = activeEditorProperty()
            if (explicitPropertySelectionInProgress) {
                // Keep explicit property navigation from becoming a default for later box selections.
            } else if (editorPropertyStickinessMode() == "per-box") {
                setSelectedEditorProperty(
                    rememberedEditorPropertyForBox(it)
                        ?: defaultProperty?.takeIf { property -> property.isNotBlank() }
                        ?: "code")
            } else if (editorPropertyStickinessMode() == "global" && boxHasPropertyContents(it, editorProperty)) {
                setSelectedEditorProperty(editorProperty)
            } else if (!defaultProperty.isNullOrBlank()) {
                setSelectedEditorProperty(defaultProperty)
            } else {
                setSelectedEditorProperty("code")
            }
        }

//        val p = it.parentNode!!
//        if (p.lastChild != it) {
//            p.appendChild(it)
//        }
        bringBoxToFront(it)

        selectedList = eval("[]")
        selected.forEach { selectedList.push(it) }
        window.unsafeCast<dynamic>().selectedList = selectedList
        window.unsafeCast<dynamic>().selectedProperty = selectedProperty

        events["selectionChanged"] = {
            onSelectedChange.entries.retainAll { (k, v) -> v() }
            false
        }
    }
    updateSelectionBadges()
    selectionContextChanged()
}

private const val FILE_PROXY_MENU_BOX_OFFSET_X = 120.0
private const val FILE_PROXY_MENU_BOX_OFFSET_Y = 45.0
private const val DESKTOP_DROP_PATH_HINT =
    "Run Field in the full Desktop client to use drag-and-drop with full file paths."

private data class DroppedFileProxy(
    val file: dynamic,
    val fileName: String,
    val path: String?,
    val mimeType: String?,
    val directory: Boolean = false
)

// Be liberal in what we accept as a droppable transcript — match everything the
// server's loader (operation_transcript.kt loadMacroOperations) will actually run:
// a top-level `operations:` / `ops:` mapping, OR a bare YAML sequence whose first
// entry is a recognized operation verb. Indentation, inline values, and leading
// comment/blank lines are all tolerated.
private val OPERATION_TRANSCRIPT_MARKER = Regex("^\\s*(operations|ops)\\s*:", RegexOption.MULTILINE)

// A bare top-level sequence begins with e.g. "- create:" (see the verb vocabulary in
// operation_transcript.kt). Gating the bare-list form on a known verb keeps us from
// hijacking an arbitrary YAML list the user meant to drop as a file proxy.
private val BARE_OPERATION_ITEM = Regex("^-\\s+([\\w-]+)\\s*:")
private val OPERATION_VERBS = setOf(
    "create", "new-box", "box",
    "execute", "execute-fragment",
    "launch", "launch-all", "launch-fragment",
    "edit", "set", "set-string",
    "move", "frame", "set-rect",
    "connect", "delete", "tombstone",
    "wait", "marker"
)

internal fun looksLikeOperationTranscript(text: String): Boolean {
    if (OPERATION_TRANSCRIPT_MARKER.containsMatchIn(text)) return true
    val firstMeaningful = text.lineSequence()
        .map { it.trim() }
        .firstOrNull { it.isNotEmpty() && !it.startsWith("#") }
        ?: return false
    val verb = BARE_OPERATION_ITEM.find(firstMeaningful)?.groupValues?.getOrNull(1)?.lowercase()
    return verb != null && verb in OPERATION_VERBS
}

// Which dropped files are worth reading and sniffing as a transcript. Beyond the
// obvious .yaml/.yml, accept .txt, JSON (valid YAML), text-ish MIME types, and
// extensionless files — while leaving clearly-binary drops (images, video, .png …)
// to go straight to the file-proxy menu without a wasteful full read.
private fun isTranscriptCandidateFile(lowerName: String, mimeType: String?): Boolean {
    if (lowerName.endsWith(".yaml") || lowerName.endsWith(".yml") ||
        lowerName.endsWith(".txt") || lowerName.endsWith(".json")
    ) return true
    val mime = mimeType?.lowercase().orEmpty()
    if (mime.startsWith("text/") || mime.contains("yaml") || mime == "application/json") return true
    val base = lowerName.substringAfterLast('/').substringAfterLast('\\')
    return !base.contains('.')
}

private fun decodeFileUri(raw: String?): String? {
    val line = raw
        ?.lines()
        ?.map { it.trim() }
        ?.firstOrNull { it.isNotEmpty() && !it.startsWith("#") && it.startsWith("file://") }
        ?: return null
    var path = line.removePrefix("file://")
    if (path.startsWith("localhost/")) path = path.removePrefix("localhost")
    if (!path.startsWith("/")) path = "/$path"
    return runCatching { js("decodeURIComponent")(path) as String }.getOrElse { path }
}

private fun extractDroppedFilePath(file: dynamic, dataTransfer: dynamic): String? {
    val direct = file.path as? String
    if (!direct.isNullOrBlank()) return direct

    val uri = runCatching { dataTransfer.getData("text/uri-list") as? String }.getOrNull()
    decodeFileUri(uri)?.let { return it }

    val plain = runCatching { dataTransfer.getData("text/plain") as? String }.getOrNull()
    decodeFileUri(plain)?.let { return it }
    if (!plain.isNullOrBlank() && plain.startsWith("/")) return plain

    val webkit = file.webkitRelativePath as? String
    if (!webkit.isNullOrBlank() && webkit.startsWith("/")) return webkit
    return null
}

private fun readDroppedFileBase64(file: dynamic, callback: (String?) -> Unit) {
    val reader = js("new FileReader()")
    reader.onload = { loadEvent: dynamic ->
        val result = loadEvent.target.result as? String
        callback(result?.substringAfter(",", missingDelimiterValue = result))
    }
    reader.onerror = {
        callback(null)
    }
    reader.readAsDataURL(file)
}

private fun sendCreateFileProxyBox(request: CreateFileProxyBox) {
    val callbackName = "create-file-proxy-box-${Uuid.random()}"
    sendWithReply(
        Message("create-file-proxy-box").payload(request),
        callbackName
    ) { message, _ ->
        val response = Json.decodeFromJsonElement<CreateFileProxyBoxResponse>(message.payload!!)
        if (response.ok) {
            notify(response.message.ifBlank { "Created file proxy" }, "file")
            response.uid?.let { uid ->
                switchSelectionToProperty(uid, response.defaultProperty.ifBlank { "contents" }, syncEditor = true)
            }
        } else {
            notify(response.message.ifBlank { "Could not create file proxy" }, "error")
        }
        Handled.yes_remove
    }
}

private fun copyDroppedPathToClipboard(dropped: DroppedFileProxy) {
    val path = dropped.path?.takeIf { it.isNotBlank() } ?: dropped.fileName
    val clipboard = window.navigator.asDynamic().clipboard
    if (clipboard != null) {
        clipboard.writeText(path).then({
            val message = if (dropped.path.isNullOrBlank()) {
                "Copied file name only; this browser did not expose a full path. $DESKTOP_DROP_PATH_HINT"
            } else {
                "Copied path to clipboard"
            }
            notify(message, "file")
        }).catch({ _: dynamic ->
            val fallback = document.createElement("textarea") as HTMLTextAreaElement
            fallback.value = path
            fallback.setAttribute("readonly", "readonly")
            fallback.style.position = "fixed"
            fallback.style.left = "-10000px"
            document.body?.appendChild(fallback)
            fallback.select()
            val copied =
                runCatching { document.asDynamic().execCommand("copy") as? Boolean ?: false }.getOrDefault(false)
            fallback.parentElement?.removeChild(fallback)
            notify(
                if (copied) "Copied to clipboard" else "Could not write to clipboard. $DESKTOP_DROP_PATH_HINT",
                if (copied) "file" else "error"
            )
        })
    } else {
        val fallback = document.createElement("textarea") as HTMLTextAreaElement
        fallback.value = path
        fallback.setAttribute("readonly", "readonly")
        fallback.style.position = "fixed"
        fallback.style.left = "-10000px"
        document.body?.appendChild(fallback)
        fallback.select()
        val copied = runCatching { document.asDynamic().execCommand("copy") as? Boolean ?: false }.getOrDefault(false)
        fallback.parentElement?.removeChild(fallback)
        notify(
            if (copied) "Copied to clipboard" else "Clipboard API is unavailable. $DESKTOP_DROP_PATH_HINT",
            if (copied) "file" else "error"
        )
    }
}

private fun createAbsoluteProxyForDrop(dropped: DroppedFileProxy, x: Double, y: Double) {
    val defaultPath = dropped.path ?: ""
    val path = if (defaultPath.isNotBlank()) {
        defaultPath
    } else {
        (window.asDynamic().prompt("Absolute path to proxy", dropped.fileName) as? String)
            ?.trim()
            .orEmpty()
    }
    if (path.isBlank()) {
        notify("Absolute proxy needs a filesystem path. $DESKTOP_DROP_PATH_HINT", "error")
        return
    }
    sendCreateFileProxyBox(
        CreateFileProxyBox(
            mode = "absolute",
            path = path,
            fileName = dropped.fileName,
            mimeType = dropped.mimeType,
            x = x,
            y = y
        )
    )
}

/**
 * Reveals one of the live-reloaded files in `~/.afield` as an editable file-proxy box, reusing the
 * existing box for that path if there already is one.
 */
private fun openUserConfigProxyBox(path: String, fileName: String, mimeType: String, what: String) {
    if (path.isBlank()) {
        notify("$what path is not available yet", "error")
        return
    }

    findAbsoluteFileProxyBox(path)?.let { box ->
        val uid = uidForBoxElement(box)
        if (uid != null && switchSelectionToProperty(uid, "contents", syncEditor = true)) {
            notify("Opened $what", "file")
            return
        }
    }

    val pane = CanvasCamera.main
    val view = pane.rect
    val x = pane.worldX(view.x + view.w / 2.0) - FILE_PROXY_MENU_BOX_OFFSET_X
    val y = pane.worldY(view.y + view.h / 2.0) - FILE_PROXY_MENU_BOX_OFFSET_Y

    sendCreateFileProxyBox(
        CreateFileProxyBox(
            mode = "absolute",
            path = path,
            fileName = fileName,
            mimeType = mimeType,
            x = x,
            y = y
        )
    )
}

fun openUserThemeProxyBox() = openUserConfigProxyBox(
    path = (window.asDynamic().fieldUserThemePath as? String)?.trim().orEmpty(),
    fileName = "theme.css",
    mimeType = "text/css",
    what = "user theme"
)

fun openUserKeybindingsProxyBox() = openUserConfigProxyBox(
    path = (window.asDynamic().fieldUserKeybindingsPath as? String)?.trim().orEmpty(),
    fileName = "keybindings.yaml",
    mimeType = "text/yaml",
    what = "keybindings"
)

/**
 * Opens `~/.afield/mcp.json`, AI4's MCP servers, as a file-proxy box. The server says where it is and
 * writes a starter file of disabled examples first when there is none.
 */
fun openUserMcpConfigProxyBox() {
    sendWithReply(Message("open-user-mcp-config"), "open-user-mcp-config-${Uuid.random()}") { message, _ ->
        val file = Json.decodeFromJsonElement<UserMcpConfigFile>(message.payload!!)
        if (file.error.isNotBlank()) notify(file.error, "error")
        else openUserConfigProxyBox(file.path, "mcp.json", "application/json", "MCP servers")
        Handled.yes_remove
    }
}

private fun createDocumentCopyProxyForDrop(dropped: DroppedFileProxy, x: Double, y: Double) {
    readDroppedFileBase64(dropped.file) { contentsBase64 ->
        if (contentsBase64 == null) {
            notify("Could not read dropped file", "error")
            return@readDroppedFileBase64
        }
        sendCreateFileProxyBox(
            CreateFileProxyBox(
                mode = "document-copy",
                path = dropped.path,
                fileName = dropped.fileName,
                contentsBase64 = contentsBase64,
                mimeType = dropped.mimeType,
                x = x,
                y = y
            )
        )
    }
}

// --- Dropped-file marking menu ----------------------------------------------
//
// Every dropped file is classified into a DropKind (classifyDroppedFile) and then
// offered a small radial marking menu of actions for that kind. showDropMenu is the
// single menu presenter; per-kind option builders below supply the entries. The
// builders receive the drop point in canvas (document) space.

/** One entry in a dropped-file marking menu. [angle] is auto-distributed when null. */
private class DropMenuOption(
    val text: String,
    val angle: Double? = null,
    val action: () -> Unit,
)

/**
 * Present a radial marking menu for a dropped file at the event location. [build]
 * receives the drop point in canvas/document space and returns the menu entries; the
 * first entry selected fires exactly once (marking menus can fire on release + move).
 */
private fun showDropMenu(event: dynamic, build: (x: Double, y: Double) -> List<DropMenuOption>) {
    var fired = false
    fun once(action: () -> Unit) {
        if (fired) return
        fired = true
        action()
    }

    // A world point, so the drop lands under the pointer at any zoom.
    val pageX = (event.pageX as? Number)?.toDouble() ?: 0.0
    val pageY = (event.pageY as? Number)?.toDouble() ?: 0.0
    val pane = CanvasCamera.paneAt(pageX, pageY)
    val x = pane.worldX(pageX) - FILE_PROXY_MENU_BOX_OFFSET_X
    val y = pane.worldY(pageY) - FILE_PROXY_MENU_BOX_OFFSET_Y

    val options = build(x, y)
    val count = options.size.coerceAtLeast(1)
    val menus = options.mapIndexed { index, option ->
        // Evenly distribute around the circle (top-first, clockwise) unless the
        // option pins its own angle — the PLAIN proxy menu keeps its historical layout.
        val angle = option.angle ?: (90.0 - index * (360.0 / count))
        json(
            "text" to option.text,
            "callback" to { _: dynamic -> once { option.action() } },
            "radius" to 1.0,
            "angle" to angle
        )
    }.toTypedArray()
    goMarkingMenu(
        (event.clientX as? Number)?.toDouble() ?: 0.0,
        (event.clientY as? Number)?.toDouble() ?: 0.0,
        menus.asJsObject(),
        event,
        {}
    )
}

/** Plain-file options: the historical file-proxy menu (unchanged labels + angles). */
private fun plainDropOptions(dropped: DroppedFileProxy, x: Double, y: Double): List<DropMenuOption> = buildList {
    add(DropMenuOption("Copy path to clipboard", angle = 270.0) { copyDroppedPathToClipboard(dropped) })
    add(DropMenuOption(if (dropped.directory) "Create directory context proxy" else "Create absolute proxy box", angle = 90.0) {
        createAbsoluteProxyForDrop(dropped, x, y)
    })
    if (!dropped.directory) add(DropMenuOption("Create proxy for copy in document folder", angle = 0.0) {
        createDocumentCopyProxyForDrop(dropped, x, y)
    })
}

private fun showDroppedFileProxyMenu(event: dynamic, dropped: DroppedFileProxy) =
    showDropMenu(event) { x, y -> plainDropOptions(dropped, x, y) }

/** metadata.edn options: flat import (current), open as a new document, or nested import. */
private fun metadataDropOptions(
    dropped: DroppedFileProxy,
    ednText: String,
    x: Double,
    y: Double,
): List<DropMenuOption> = listOf(
    DropMenuOption("Import into this document") {
        send(Message("import-metadata-edn").payload(ImportMetadata(ednText)))
        notify("Importing ${dropped.fileName}...", "import")
    },
    DropMenuOption("Open as new document in a new tab") {
        openImportInNewTab("edn", dropped.fileName, ednText)
    },
    DropMenuOption("Import nested in a new box") {
        send(Message("import-metadata-edn-nested").payload(ImportMetadataNested(ednText, x, y)))
        notify("Importing ${dropped.fileName} into a new nest box...", "import")
    },
)

/**
 * .ipynb options: python-cell import (the sensible default) plus file-proxy fallbacks.
 * A notebook has no meaning as a standalone Field document, so there is deliberately no
 * "open as a new document" action here (unlike metadata.edn, which *is* a document).
 */
private fun notebookDropOptions(
    dropped: DroppedFileProxy,
    notebookJson: String,
    x: Double,
    y: Double,
): List<DropMenuOption> = listOf(
    DropMenuOption("Import as Python cells") {
        send(Message("import-ipynb").payload(ImportNotebook(dropped.fileName, notebookJson, x, y)))
        notify("Importing notebook ${dropped.fileName}...", "import")
    },
    DropMenuOption("Copy path to clipboard") { copyDroppedPathToClipboard(dropped) },
    DropMenuOption("Create absolute proxy box") { createAbsoluteProxyForDrop(dropped, x, y) },
    DropMenuOption("Create proxy for copy in document folder") { createDocumentCopyProxyForDrop(dropped, x, y) },
)

/**
 * Macro/transcript options: run on selection (current), or save into a macro folder
 * without running. The project entry is only present when [projectName] is non-blank
 * (the document belongs to a project — see queryMacroScopesForDrop).
 */
private fun transcriptDropOptions(
    dropped: DroppedFileProxy,
    content: String,
    projectName: String,
): List<DropMenuOption> = buildList {
    add(DropMenuOption("Run on selection") { runDroppedTranscript(dropped.fileName, content) })
    add(DropMenuOption("Add to document macros") {
        addDroppedTranscriptToScope(dropped.fileName, content, "document")
    })
    if (projectName.isNotBlank()) {
        add(DropMenuOption("Add to project macros") {
            addDroppedTranscriptToScope(dropped.fileName, content, "project", projectName)
        })
    }
    add(DropMenuOption("Add to workspace macros") {
        addDroppedTranscriptToScope(dropped.fileName, content, "workspace")
    })
}

/**
 * Open a new document in a new browser tab and replay [payloadText] there through the
 * existing import handler. A same-origin localStorage handoff carries the payload: the
 * new tab reads it via the ?pendingImport token on load (see replayPendingImport).
 * [type] is "edn" or "ipynb".
 */
private fun openImportInNewTab(type: String, fileName: String, payloadText: String) {
    val stamp = Date.now().toLong().toString()
    val baseName = fileName.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')
    val safeBase = baseName.replace(Regex("[^A-Za-z0-9_-]"), "-").trim('-').ifBlank { "imported" }
    val docName = "$safeBase-$stamp"
    val token = "field-pending-import-$stamp"
    val record = json(
        "type" to type,
        "fileName" to fileName,
        "payload" to payloadText
    )
    window.localStorage.setItem(token, JSON.stringify(record))
    val encode = { value: String -> js("encodeURIComponent")(value) as String }
    val url = "/index.html?file=${encode(docName)}&pendingImport=${encode(token)}"
    val opened = window.open(url, "_blank")
    if (opened == null) {
        window.localStorage.removeItem(token)
        notify("Could not open a new tab (popup blocked?)", "error")
    } else {
        notify("Opening $docName in a new tab...", "import")
    }
}

/**
 * On load, replay a pending import handed off from another tab (see openImportInNewTab).
 * The message is registered on the websocket open queue so it is sent right after the
 * `hello` handshake, once the fresh document's session exists server-side.
 */
private fun replayPendingImport(token: String) {
    val raw = window.localStorage.getItem(token) ?: return
    window.localStorage.removeItem(token)
    val record = runCatching { JSON.parse<dynamic>(raw) }.getOrNull() ?: return
    val type = record.type as? String ?: return
    val fileName = (record.fileName as? String) ?: "imported"
    val payload = (record.payload as? String) ?: return
    when (type) {
        "edn" -> registerOnOpen(Message("import-metadata-edn").payload(ImportMetadata(payload)))
        "ipynb" -> registerOnOpen(Message("import-ipynb").payload(ImportNotebook(fileName, payload, 40.0, 40.0)))
        else -> return
    }
    notify("Importing $fileName into this new document...", "import")
}

/** How a dropped file is handled. Owns identification order (ipynb before transcript, etc.). */
private enum class DropKind { METADATA_EDN, NOTEBOOK, TRANSCRIPT_CANDIDATE, PLAIN }

private fun classifyDroppedFile(fileName: String, lowerName: String, mimeType: String?): DropKind = when {
    fileName == "metadata.edn" -> DropKind.METADATA_EDN
    // .ipynb is JSON and would otherwise be sniffed as a transcript — classify it first.
    lowerName.endsWith(".ipynb") -> DropKind.NOTEBOOK
    isTranscriptCandidateFile(lowerName, mimeType) -> DropKind.TRANSCRIPT_CANDIDATE
    else -> DropKind.PLAIN
}

private fun applyFileProxyErrorStatus(box: HTMLElement, message: String) {
    val status = box.querySelector(".statusArea") as? HTMLElement ?: return
    val tooltip = box.querySelector(".tooltiptext") as? HTMLElement ?: return
    val clean = message.trim()
    box.unsafeCast<dynamic>().file_proxy_error = clean
    if (clean.isNotEmpty()) {
        status.setAttribute("data-file-proxy-error", "true")
        status.classList.remove("status-good")
        status.classList.add("status-error")
        status.classList.remove("flash-inverted")
        window.requestAnimationFrame {
            status.classList.add("flash-inverted")
        }
        tooltip.textContent = clean
    } else if (status.getAttribute("data-file-proxy-error") == "true") {
        status.removeAttribute("data-file-proxy-error")
        status.classList.remove("status-error")
        status.classList.remove("flash-inverted")
        tooltip.textContent = ""
    }
}

private fun fileProxyDisplayPath(box: HTMLElement): String {
    val mode = (box.unsafeCast<dynamic>().file_proxy_mode as? String).orEmpty()
    val path = (box.unsafeCast<dynamic>().file_proxy_path as? String).orEmpty()
    if (path.isBlank()) return ""
    return when (mode) {
        "absolute" -> path
        "workspace" -> "workspace:$path"
        "document" -> "document:$path"
        else -> path
    }
}

private fun applyFileProxyPresentation(box: HTMLElement) {
    val pathText = fileProxyDisplayPath(box)
    if (pathText.isBlank()) return
    box.classList.add("file-proxy-box")
    box.style.backgroundColor = "var(--field-bg)"

    val titleStack = box.querySelector(".box-title-stack") as? HTMLElement
        ?: (box.querySelector(".doubleClickToEdit")?.parentElement as? HTMLElement)
        ?: return
    val path = titleStack.querySelector(".file-proxy-path") as? HTMLElement ?: run {
        val created = document.createElement("div") as HTMLElement
        created.classList.add("file-proxy-path")
        titleStack.appendChild(created)
        created
    }
    // Truncate in the middle: the head ellipsizes, the tail (the last two segments) stays visible.
    val split = fileProxyPathTailStart(pathText)
    val head = document.createElement("span") as HTMLElement
    head.classList.add("file-proxy-path-head")
    head.textContent = pathText.substring(0, split)
    val tail = document.createElement("span") as HTMLElement
    tail.classList.add("file-proxy-path-tail")
    tail.textContent = pathText.substring(split)
    path.textContent = ""
    path.appendChild(head)
    path.appendChild(tail)
    path.title = pathText
}

/**
 * A shared Kotlin box (`box_kind` "shared-kotlin", whose classes every box in the document can use)
 * says so on the sheet: a tinted frame and a "shared Kotlin" line under its title. Called whenever
 * `box_kind` arrives or is cleared.
 */
private fun applySharedKotlinPresentation(box: HTMLElement) {
    val shared = box.unsafeCast<dynamic>().box_kind == "shared-kotlin"
    box.classList.toggle("shared-kotlin", shared)
    val titleStack = box.querySelector(".box-title-stack") as? HTMLElement
        ?: (box.querySelector(".doubleClickToEdit")?.parentElement as? HTMLElement)
        ?: return
    val existing = titleStack.querySelector(".shared-kotlin-tag") as? HTMLElement
    if (!shared) {
        existing?.remove()
        return
    }
    if (existing != null) return
    val tag = document.createElement("div") as HTMLElement
    tag.classList.add("shared-kotlin-tag")
    tag.textContent = "shared Kotlin"
    tag.title = "Every Kotlin box in this document can use the classes this box declares"
    titleStack.appendChild(tag)
}

private fun fileProxyPathTailStart(path: String): Int {
    val last = path.trimEnd('/').lastIndexOf('/')
    if (last <= 0) return 0
    val previous = path.lastIndexOf('/', last - 1)
    return if (previous > 0) previous else last
}

private fun applyAi4AutoNameStyle(box: HTMLElement, generated: Boolean) {
    box.asDynamic().ai4_auto_name = generated
    val title = box.getElementsByClassName("doubleClickToEdit").asList().firstOrNull() as? HTMLElement ?: return
    title.style.fontStyle = if (generated) "italic" else ""
}

var styles = CssBuilder().apply {
    body {
        maxWidth = 100.vw
        maxHeight = 100.vh
//        backgroundColor = Color.red
    }

    ".selected" {
        borderColor = important(Color("var(--field-box-selected-border)"))
    }

    ".doubleClickToEdit" {
        userSelect = UserSelect.none
    }

}

private fun normalizeUserThemeCss(css: String): String {
    val trimmed = css.trim()
    if (trimmed.isBlank()) return ""
    return if (trimmed.contains("{")) {
        trimmed
    } else {
        ".field-user-theme {\n$trimmed\n}\n"
    }
}

private fun applyUserTheme(theme: UserTheme) {
    val styleId = "field-user-theme"
    val existing = document.getElementById(styleId) as? HTMLStyleElement
    val style = existing ?: (document.createElement("style") as HTMLStyleElement).also {
        it.id = styleId
        document.head!!.appendChild(it)
    }
    document.documentElement?.classList?.add("field-user-theme")
    style.textContent = normalizeUserThemeCss(theme.css)
    style.setAttribute("data-path", theme.path)
    style.setAttribute("data-last-modified", theme.lastModified.toString())
    window.asDynamic().fieldUserThemePath = theme.path
}

// ── Canvas history capture ───────────────────────────────────────────────────
// Canvas (electron-window) history screenshots used to be captured only inside history.html, which
// runs in an on-demand iframe — so they silently stopped whenever the History panel was closed
// (the case since the 2026-06 in-editor-history refactor). We now capture from the always-loaded
// editor, driven by the "history-changed" message on the editor's own WebSocket, so it fires on
// every save regardless of the panel. Electron-only: needs window.fieldElectron.captureHistoryScreenshot
// to grab the window pixels (a plain browser can't).
//
// The capture is costly in the *wrong process*: capturePage() -> encode -> base64 all run on
// Electron's single browser/main thread, which is also the only thread that routes input to the
// renderers. While it is busy every keystroke and cursor move in Monaco queues behind it -- and the
// renderer itself stays idle, so CSS/compositor animations keep running and it doesn't read as a
// freeze. It never reproduces in a plain browser: there is no fieldElectron there, so this whole
// path is skipped. Full-res PNG cost 533-543ms per shot (a 2.3MB data URL), and since this moved
// out of the on-demand History panel into the always-loaded editor it fires forever -- at the old
// 10s floor, roughly once per typed line.
//
// screenshotPayload() in electron/main.js now downscales to logical pixels and encodes JPEG, which
// brings a shot to ~40ms / ~23kB. The 2-minute floor is deliberate headroom on top of that, and is
// plenty for a history filmstrip.
private const val CANVAS_CAPTURE_IDLE_MS = 1200
private const val CANVAS_CAPTURE_MIN_INTERVAL_MS = 120_000
private var canvasCaptureInFlight = false
private var canvasCapturePending: Int? = null
private var canvasCaptureTimer: Int? = null
private var canvasCaptureLastAt = 0.0

private fun fieldElectronCaptureApi(): dynamic {
    val fe = window.asDynamic().fieldElectron
    return if (fe != null && jsTypeOf(fe.captureHistoryScreenshot) == "function") fe else null
}

private fun scheduleCanvasHistoryCapture(versionIndex: Int) {
    canvasCapturePending = versionIndex
    if (canvasCaptureInFlight || canvasCaptureTimer != null) return
    val elapsed = Date().getTime() - canvasCaptureLastAt
    val wait = maxOf(CANVAS_CAPTURE_IDLE_MS.toDouble(), CANVAS_CAPTURE_MIN_INTERVAL_MS - elapsed)
    canvasCaptureTimer = window.setTimeout({
        canvasCaptureTimer = null
        val v = canvasCapturePending ?: -1
        canvasCapturePending = null
        captureCanvasHistoryNow(v)
    }, wait.toInt())
}

// A base64 data URL carries 4 characters per 3 bytes, after the "data:image/...;base64," prefix.
private fun dataUrlByteEstimate(dataUrl: String): Int {
    val payload = dataUrl.length - (dataUrl.indexOf(',') + 1)
    return if (payload <= 0) 0 else payload / 4 * 3
}

private fun formatByteEstimate(bytes: Int): String = when {
    bytes >= 1024 * 1024 -> "${((bytes * 10.0 / (1024 * 1024)).roundToInt()) / 10.0}MB"
    bytes >= 1024 -> "${(bytes + 512) / 1024}kB"
    else -> "${bytes}B"
}

private fun captureCanvasHistoryNow(versionIndex: Int) {
    val api = fieldElectronCaptureApi() ?: return
    if (canvasCaptureInFlight) {
        scheduleCanvasHistoryCapture(versionIndex)
        return
    }
    canvasCaptureInFlight = true
    canvasCaptureLastAt = Date().getTime()
    val startedAt = canvasCaptureLastAt
    // Announce the capture before awaiting it. It stalls Electron's browser/main thread (and so all
    // input) for around half a second, and an unexplained periodic hiccup is a genuinely nasty thing
    // to debug -- this turns it into a visible, attributable event. "*history" reuses one bubble.
    notify("canvas history snapshot <<spinner>>", "*history")
    val finish = {
        canvasCaptureInFlight = false
        val v = canvasCapturePending
        canvasCapturePending = null
        if (v != null) scheduleCanvasHistoryCapture(v)
    }
    api.captureHistoryScreenshot().then({ shot: dynamic ->
        val dataUrl = shot?.dataUrl as? String
        val elapsed = (Date().getTime() - startedAt).roundToInt()
        if (!dataUrl.isNullOrEmpty()) {
            val width = (shot.width as? Number)?.toInt() ?: 0
            val height = (shot.height as? Number)?.toInt() ?: 0
            send(
                Message("store-history-screenshot").payload(
                    HistoryScreenshotStoreRequest(
                        channel = "electron-window",
                        dataUrl = dataUrl,
                        versionIndex = versionIndex,
                        width = width,
                        height = height
                    )
                )
            )
            notify(
                "canvas history snapshot — ${width}×$height, " +
                    "${formatByteEstimate(dataUrlByteEstimate(dataUrl))} in ${elapsed}ms",
                "*history"
            )
        } else {
            // Electron hands back an empty image when the window has no pixels to read (hidden,
            // minimised, fully occluded). Nothing to store, and it costs nothing.
            notify("canvas history snapshot skipped — window not visible", "*history")
        }
        finish()
        Unit
    }, { err: dynamic ->
        console.warn("canvas history capture failed", err)
        notify("canvas history snapshot failed", "*history")
        finish()
        Unit
    })
}

@OptIn(DelicateCoroutinesApi::class)
suspend fun main() {
    // Standalone tool pages can import the Markdown renderer without starting the canvas client.
    if (document.documentElement?.hasAttribute("data-field-library-only") == true) return
    launchNumber++
    println(" -- welcome to Main.kt --")
    // Before anything registers an action or a global key listener, so they all resolve their
    // shortcuts through ~/.afield/keybindings.yaml from the very first registration.
    Keybindings.install()
    // Before the socket opens, so the server's per-attach `set-session-write-status` has a handler
    // waiting for it. A read-only session must be announced by the time the document appears, not
    // at some point after the user has started working in it.
    ReadOnlyMode.install()
    val searchParams = URLSearchParams(document.location?.search)
    val filename = searchParams.get("file") ?: "default"
    val username = searchParams.get("user") ?: "everybody"
    val sessionKey = searchParams.get("sessionKey")
    val scratch = searchParams.get("scratch") == "1" || searchParams.get("scratch") == "true"
    // Shared-selection channel + editor/canvas display modes (see dev docs / vision_frontend).
    val shaderSelectionContext = searchParams.get("shaderSelectionContext")?.takeIf { it.isNotBlank() }
    sharedUiContext = shaderSelectionContext
    window.asDynamic().fieldSharedUiContext = sharedUiContext
    fieldDisplayMode = when {
        flagParam(searchParams, "editorOnly") -> "editor-only"
        // A presentation figure (?figure=<uid>) is one box's output; it never shows the editor.
        flagParam(searchParams, "noeditor") || searchParams.get("figure") != null -> "no-editor"
        else -> "normal"
    }
    window.asDynamic().fieldDisplayMode = fieldDisplayMode
    document.body?.classList?.add(
        when (fieldDisplayMode) {
            "editor-only" -> "mode-editor-only"
            "no-editor" -> "mode-no-editor"
            else -> "mode-normal"
        }
    )
    // ?transparent — glass field backdrop, opaque boxes/outputs. Orthogonal to the display mode
    // (combine e.g. ?noeditor&transparent). Needs WebDock.isOpaque=false natively to see through.
    if (flagParam(searchParams, "transparent")) {
        document.body?.classList?.add("mode-transparent")
    }
    installFigureMode(searchParams)
    window.asDynamic().fieldBackdoorUiReady = false
    window.asDynamic().fieldBackdoorDisconnectedOverlayActive = false
    window.asDynamic().currentDocumentFilename = filename
    window.asDynamic().currentDocumentSessionKey = sessionKey
    window.asDynamic().currentDocumentScratch = scratch
    window.unsafeCast<dynamic>().selected = selected
    window.unsafeCast<dynamic>().selectedList = selectedList
    window.unsafeCast<dynamic>().selectedProperty = selectedProperty
    window.unsafeCast<dynamic>().selectionContextChanged = { selectionContextChanged() }
    window.unsafeCast<dynamic>().switchToProperty = { uid: String, property: String ->
        switchSelectionToProperty(uid, property, syncEditor = true)
    }
    window.unsafeCast<dynamic>().navigateToBoxProperty =
        { uid: String, property: String, scrollToLine: Int?, highlightLine: Int? ->
            navigateToBoxProperty(uid, property, scrollToLine, highlightLine)
        }
    window.unsafeCast<dynamic>().navigateToBoxFromLink =
        { uid: String, property: String, scrollToLine: Int?, highlightLine: Int? ->
            navigateToBoxProperty(uid, property, scrollToLine, highlightLine, center = true)
        }
    window.asDynamic().frameBoxFromGuide = { uid: String ->
        val box = findBoxElementByUid(uid)?.takeUnless { it.classList.contains("tombstoned") }
        if (box == null) false else {
            openNestedDisclosuresForNavigation(box)
            selected.toList().filter { it != box }.forEach(::deselectBox)
            selectBox(box)
            setTimeout({ if (selected.size == 1 && box in selected) frameSelected() }, 50)
            true
        }
    }
    window.asDynamic().revealTextReviewPassage = ::revealTextReviewPassage
    window.asDynamic().revealBoxOutputs = { uid: String, output: HTMLElement? -> revealBoxOutputs(uid, output) }
    window.unsafeCast<dynamic>().selectBox = ::selectBox
    window.unsafeCast<dynamic>().deselectBox = ::deselectBox
    window.asDynamic().fieldBackdoorPrepareBoxScreenshot = { raw: dynamic -> prepareBoxScreenshotJson(raw) }
    // True while a navigation pan is animating; screenshot prep waits for it before shooting.
    window.asDynamic().fieldCanvasMotionActive = { navigationPanAnimationHandle != null }
    window.asDynamic().fieldBackdoorPrepareWindowScreenshot = { raw: dynamic -> prepareWindowScreenshotJson(raw) }
    window.asDynamic().clearEditorOutputsForBox = { uid: String ->
        clearEditorOutputsForBox(uid)
        Unit
    }
    window.asDynamic().clearOutputAreasForBox = { uid: String ->
        findBoxElementByUid(uid)?.let { box ->
            handleOutputAreaControl(box, OutputControl(uid = uid, action = "clear-all"))
        }
        Unit
    }
    window.asDynamic().clearOutputAreaContentsForBox = { uid: String ->
        findBoxElementByUid(uid)?.let(::clearOutputAreaContents)
        Unit
    }

    window.unsafeCast<dynamic>().showCheatsheet = ::showCheatsheet

    // Intercept clicks on box-reference links anywhere in the document (Monaco view zones, output areas, etc.)
    document.addEventListener("click", { event ->
        val target = (event.target as? Element) ?: return@addEventListener
        val link = target.closest("a[data-box-uid], a[href^='#box:']") ?: return@addEventListener
        val uid = link.getAttribute("data-box-uid")?.trim()?.takeIf { it.isNotBlank() }
            ?: link.getAttribute("href")?.removePrefix("#box:")?.trim()?.takeIf { it.isNotBlank() }
            ?: return@addEventListener
        val property = link.getAttribute("data-box-property")?.trim()?.takeIf { it.isNotBlank() }
            ?: link.getAttribute("data-property")?.trim()?.takeIf { it.isNotBlank() }
        val scrollToLine = link.getAttribute("data-box-scroll-to-line")?.trim()?.toIntOrNull()
        val highlightLine = link.getAttribute("data-box-highlight-line")?.trim()?.toIntOrNull()
        event.preventDefault()
        event.stopPropagation()
        navigateToBoxProperty(uid, property ?: "code", scrollToLine, highlightLine)
    })

    // Initialize the box snapping system
    boxSnappingSystem.initialize()

    document.title = filename.substringAfterLast("/")

    registerDoubleTap()
    installSpatialNavigationShortcut()
    SelectionHistory.install()

    doubleTap["Escape"] = {
        removeNewestOutput()
    }
    tripleTap["Escape"] = {
        clearFocusedEditorOutputs()
    }

    fun requestConnectionGroupRebuild() {
        canvasGestures.requestConnectionGroupRebuild()
    }

    doubleTap["Shift"] = {
        val w = window.unsafeCast<dynamic>()
        val fn = w.openAnywherePalette
        if (fn != undefined && fn != null) {
            try {
                fn()
            } catch (e: Exception) {
                console.info("[palette] openAnywherePalette failed", e)
            }
        } else {
            console.info("[palette] openAnywherePalette not available")
        }
    }


    val batchedMessageDrain = object {
        private val deferred = mutableListOf<Message>()
        private var scheduled = false
        private val chunkSize = 20
        private val chunkMillis = 5.0

        private fun property(message: Message): String? =
            try {
                message.payload?.jsonObject?.get("property")?.jsonPrimitive?.contentOrNull
            } catch (_: Throwable) {
                null
            }

        fun hasPending(): Boolean = scheduled || deferred.isNotEmpty()

        fun shouldDefer(message: Message): Boolean {
            if (message.name == "message-batch") return true
            if (message.name == "describe-action") return true
            if (message.name == "set-string") {
                return property(message) !in setOf("name", "layers", "layerFrames", AI4_AUTO_NAME_PROPERTY)
            }
            return false
        }

        fun enqueue(messages: List<Message>) {
            if (messages.isEmpty()) return
            deferred.addAll(messages.filter { it.name != "message-batch" })
            schedule()
        }

        private fun schedule() {
            if (scheduled) return
            scheduled = true
            window.setTimeout({ drain() }, 0)
        }

        private fun drain() {
            scheduled = false
            val started = window.performance.now()
            var processed = 0
            while (deferred.isNotEmpty() && processed < chunkSize && window.performance.now() - started < chunkMillis) {
                val child = deferred.removeAt(0)
                handle(child)
                processed++
            }
            if (deferred.isNotEmpty()) {
                schedule()
            }
        }
    }

    window.asDynamic().fieldPropertySyncPending = { batchedMessageDrain.hasPending() }

    handlers.put("message-batch") { message, reply ->
        val batch = Json.decodeFromJsonElement<MessageBatch>(message.payload!!)
        if (!LoadingTracker.isFinished()) {
            fieldDiagnostic(
                "ws-message-batch",
                json(
                    "count" to batch.messages.size,
                    "names" to batch.messages.take(100).map { it.name }.toTypedArray()
                )
            )
        }
        val deferred = mutableListOf<Message>()
        batch.messages.forEach { child ->
            if (batchedMessageDrain.shouldDefer(child)) {
                deferred.add(child)
            } else {
                handle(child, reply)
            }
        }
        batchedMessageDrain.enqueue(deferred)
        Handled.yes
    }

    handlers.put("local-eval") { message, _ ->
        val le = Json.decodeFromJsonElement<LocalEval>(message.payload!!)
        val boxes = document.body!!.getElementsByClassName("box").asList()
        val found = boxes.firstOrNull { it.unsafeCast<dynamic>().uid == le.uid }

        found?.let {
            try {
                handleEvalRequest(found as HTMLElement, le.prompt)
            } catch (e: Exception) {
                println("exception thrown in local eval")
                e.printStackTrace()
            }
        }

        Handled.yes
    }

    fun applyIncomingRect(set: Set_rect): Boolean {
        if (set.property != "frame") return false

        val u = set.uid
        val boxes = document.body!!.getElementsByClassName("box").asList()
        val found = boxes.firstOrNull { it.unsafeCast<dynamic>().uid == u }

        if (found === null) {
            mainCanvas.append {
                createBox("", frame = set.value, uid = u, sendInitialSync = false)
            }
            LoadingTracker.boxAdded(u)
        } else {
            val box = found as HTMLElement
            val wasRenderable = hasRenderableFrame(box)
            BoxLayout.noteIncomingFrame(u, set.value.y)
            applyFrameToBox(box, set.value)
            applyBoxVisibilityImmediate(box)
            if (!wasRenderable && hasRenderableFrame(box)) {
                animateOfflineBoxArrival(box)
            }
        }
        hideSplashScreenAfterFontLoad()
        updateEmptyDocumentWelcome()
        return true
    }

    handlers.put("expected-box-count") { message, _ ->
        val ebc = Json.decodeFromJsonElement<Expected_box_count>(message.payload!!)
        LoadingTracker.setExpectedCount(ebc.count)
        LoadingTracker.boxFramesPreviewed(ebc.frames.map { it.uid })
        renderInitialBoxPlaceholders(ebc.frames)
        Handled.yes
    }

    handlers.put("document-load-status") { message, _ ->
        val status = Json.decodeFromJsonElement<DocumentLoadStatus>(message.payload!!)
        LoadingTracker.documentLoadStatus(status)
        if (status.terminal && status.count == 0) {
            hideSplashScreenAfterFontLoad()
        }
        Handled.yes
    }

    // Line heat (afield.runtime.bytecode.LineHeat): per-line counts of the watched box, painted by lineHeatmap.js.
    handlers.put("line-heat") { message, _ ->
        val w = window.asDynamic()
        if (w.LineHeatmap != null && w.LineHeatmap != undefined) {
            w.LineHeatmap.applyLiveHeat(JSON.parse<dynamic>(message.payload.toString()))
        }
        Handled.yes
    }

    handlers.put("set-user-theme") { message, _ ->
        val theme = Json.decodeFromJsonElement<UserTheme>(message.payload!!)
        applyUserTheme(theme)
        Handled.yes
    }

    handlers.put("set-rect") { message, _ ->
        val set = Json.decodeFromJsonElement<Set_rect>(message.payload!!)
        if (!applyIncomingRect(set)) return@put Handled.no
        requestConnectionGroupRebuild()
        repositionSlideNoteOverlayIfVisible()

        Handled.yes
    }

    handlers.put("set-rects") { message, _ ->
        val set = Json.decodeFromJsonElement<Set_rects>(message.payload!!)
        var changed = false
        set.values.forEach { entry ->
            if (applyIncomingRect(entry)) changed = true
        }
        if (changed) {
            requestConnectionGroupRebuild()
            repositionSlideNoteOverlayIfVisible()
            return@put Handled.yes
        }
        Handled.no
    }

    handlers.put("set-animated-rect") { message, _ ->
        val set = Json.decodeFromJsonElement<Set_animated_rect>(message.payload!!)
        if (set.property != "frame") return@put Handled.no

        val u = set.uid
        val boxes = document.body!!.getElementsByClassName("box").asList()
        val found = boxes.firstOrNull { it.unsafeCast<dynamic>().uid == u } as? HTMLElement

        if (found != null) {
            // Add transition CSS
            // Keeping any opacity fade the box is in (it moves as its layer fades in or out).
            val fade = found.style.transition.split(",").map { it.trim() }.filter { it.startsWith("opacity") }
            found.style.transition = (listOf(
                "transform ${set.duration}ms ease-in-out", "width ${set.duration}ms ease-in-out", "height ${set.duration}ms ease-in-out"
            ) + fade).joinToString(", ")

            // Apply new position and size
            applyFrameToBox(found, set.value)
            applyBoxVisibilityImmediate(found)

            // Remove transition after animation completes
            window.setTimeout({
                found.style.transition = found.style.transition.split(",").map { it.trim() }
                    .filter { it.startsWith("opacity") }.joinToString(", ")
                requestConnectionGroupRebuild()
            }, set.duration.toInt())
        }

        Handled.yes
    }

    handlers.put("set-visibility-animated") { message, _ ->
        // Read as a JsonObject: there is no serializer for Map<String, Any>.
        val payload = message.payload?.jsonObject ?: return@put Handled.no
        val uid = payload["uid"]?.jsonPrimitive?.contentOrNull ?: return@put Handled.no
        val visible = payload["visible"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: return@put Handled.no
        val duration = payload["duration"]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: 300.0
        layerDebugLog(
            "recv set-visibility-animated",
            json(
                "uid" to uid,
                "visible" to visible,
                "duration" to duration
            )
        )

        val boxes = document.body!!.getElementsByClassName("box").asList()
        val found = boxes.firstOrNull { it.unsafeCast<dynamic>().uid == uid } as? HTMLElement

        if (found != null) {
            found.asDynamic().server_visible = visible

            if (!hasRenderableFrame(found)) {
                applyBoxVisibilityImmediate(found)
                requestConnectionGroupRebuild()
                return@put Handled.yes
            }

            // The same fade the client starts itself for its own layer change, which this usually
            // echoes: one already under way is left to finish, and a box already in the state the
            // server names stays as it is.
            val show = isBoxVisible(found)
            if (!isFadingTo(found, show)) {
                applyFadeVisibility(found, show, duration)
                (found.getElementsByClassName("outputArea").asList().firstOrNull() as? HTMLElement)?.let {
                    applyFadeVisibility(it, show, duration)
                }
            }

            // Update connections after animation
            window.setTimeout({
                requestConnectionGroupRebuild()
            }, duration.toInt())
        }

        Handled.yes
    }

    handlers.put("set-boolean") { message, _ ->
        val set = Json.decodeFromJsonElement<Set_boolean>(message.payload!!)
        val u = set.uid

        val boxes = document.body!!.getElementsByClassName("box").asList()
        var found = boxes.firstOrNull { it.unsafeCast<dynamic>().uid == u }

        fun defaultCreate() {
            mainCanvas.append {
                found = createBox("untitled", frame = Rect(0.0, 0.0, 0.0, 0.0), uid = u, sendInitialSync = false)
            }
        }
        if (found == null) {
            defaultCreate()
        }


        when (set.property) {
            "visible" -> {
                if (found != null) {
                    val box = found as HTMLElement
                    layerDebugLog(
                        "recv set-boolean visible",
                        json(
                            "uid" to u,
                            "value" to set.number,
                            "box_layers" to ((box.asDynamic().box_layers as? String) ?: "default"),
                            "visibleLayers" to visibleLayers.toList()
                        )
                    )
                    box.asDynamic().server_visible = set.number
                    applyBoxVisibilityImmediate(box)
                    if (!isBoxVisible(box) && selected.contains(box)) deselectBox(box)
                    requestConnectionGroupRebuild()
                }
            }

            "offline" -> {
                if (found != null) {
                    if (set.number) {
                        found.unsafeCast<HTMLElement>().classList.add("offline")
                        found.asDynamic().offline = true
                        applyBoxVisibilityImmediate(found.unsafeCast<HTMLElement>())
                        requestConnectionGroupRebuild()
                    } else {
                        found.unsafeCast<HTMLElement>().classList.remove("offline")
                        found.asDynamic().offline = false
                        LoadingTracker.boxOnline(u)
                        applyBoxVisibilityImmediate(found.unsafeCast<HTMLElement>())
                        removeBoxPlaceholder(u)
                        requestConnectionGroupRebuild()
                    }
                }
            }

            AI4_AUTO_NAME_PROPERTY -> {
                found?.let {
                    applyAi4AutoNameStyle(it.unsafeCast<HTMLElement>(), set.number)
                }
            }

            "_tombstone" -> {
                var target = found
                if (target == null) {
                    mainCanvas.append {
                        target =
                            createBox("untitled", frame = Rect(0.0, 0.0, 0.0, 0.0), uid = u, sendInitialSync = false)
                    }
                }
                target?.let { boxEl ->
                    val box = boxEl.unsafeCast<HTMLElement>()
                    if (set.number) {
                        box.style.display = "none"
                        box.classList.add("tombstoned")
                        box.asDynamic().tombstoned = true
                        // Release the box's output areas (observers, iframes, render
                        // loops, editors). A hidden tombstoned box otherwise keeps them
                        // alive and running, so a long-lived page that deletes many boxes
                        // (docs capture runner) accumulates them and pins the browser.
                        teardownBoxOutputs(box)
                        if (selected.contains(box)) {
                            deselectBox(box)
                        }
                    } else {
                        box.classList.remove("tombstoned")
                        box.asDynamic().tombstoned = false
                        applyBoxVisibilityImmediate(box)
                    }
                    updateEmptyDocumentWelcome()
                    requestConnectionGroupRebuild()
                    refreshParentHints()
                    refreshTextFrameStyleInheritance()
                }
            }
        }
        Handled.yes
    }

    handlers.put("is-running") { message, _ ->
        println(" got is-running message ${message}")
        val isRunning = Json.decodeFromJsonElement<IsRunning>(message.payload!!)
        setBoxRunning(isRunning.uid, isRunning.isRunning, isRunning.watermark, isRunning.strand, isRunning.mode)

        Handled.yes
    }
    handlers.put("stop-pending") { message, _ ->
        val stop = Json.decodeFromJsonElement<StopPending>(message.payload!!)
        val setStopPending = window.asDynamic().setStopPending
        if (setStopPending != null) setStopPending(stop.uid, stop.pending)
        Handled.yes
    }
    handlers.put("go-jobs") { message, _ ->
        val goJobs = Json.decodeFromJsonElement<GoJobs>(message.payload!!)
        setGoJobsBadge(goJobs.uid, goJobs.count, goJobs.strands)
        Handled.yes
    }
    handlers.put("output") { message, _ ->
        val output = Json.decodeFromJsonElement<Output>(message.payload!!)
        routeMonacoOutput(output)
        acknowledgeOutputRendered("output-handler")
        Handled.yes
    }
    handlers.put("peer-output") { message, _ ->
        if (!window.location.search.contains("user=playwright")) {
            acknowledgeOutputRendered("peer-output-ignored")
            return@put Handled.no
        }
        val output = Json.decodeFromJsonElement<Output>(message.payload!!)
        routeMonacoOutput(output)
        acknowledgeOutputRendered("peer-output-handler")
        Handled.yes
    }
    handlers.put("describe-action") { message, _ ->
        val set = Json.decodeFromJsonElement<Describe_actions>(message.payload!!)
        val u = set.uid

        val boxes = document.body!!.getElementsByClassName("box").asList()
        var found = boxes.firstOrNull { it.unsafeCast<dynamic>().uid == u }

        if (found != null) {
            found.unsafeCast<dynamic>().injectedActions = set.value
            refreshCommandsFromSelection(
                selected.toList(),
                selected.mapNotNull { it.unsafeCast<dynamic>().injectedActions as List<Action_Desc>? }
                    .toList())
        }

        Handled.yes
    }

    fun defaultCreate(u: String): HTMLElement {
        val boxes = document.body!!.getElementsByClassName("box").asList()
        var found = boxes.firstOrNull { it.unsafeCast<dynamic>().uid == u } as HTMLElement?
        if (found != null) {
            if (u == "root") {
                found.style.display = "none"
                found.style.visibility = "hidden"
            }
            return found
        }

        mainCanvas.append {
            found = createBox("untitled", frame = Rect(0.0, 0.0, 0.0, 0.0), uid = u, sendInitialSync = false)
        }

        if (u == "root") {
            // keep the root transport box invisible to users but present for state sync
            found!!.style.display = "none"
            found!!.style.visibility = "hidden"
        }
        return found!!
    }

    fun ensureNestedOutputArea(box: HTMLElement): HTMLElement {
        val outputArea = box.getElementsByClassName("outputArea").asList().firstOrNull() as? HTMLElement
            ?: return box
        val contain = outputArea.querySelector(".disclosure-group")
        val di = js("window.disclosureInterface")
        if (di == null) {
            console.info("[nested] disclosureInterface not ready yet; skipping nested output area init")
            return outputArea
        }
        val inter = di(contain!!)
        val disclosureContent = (contain.querySelectorAll(".disclosure").asList().firstOrNull {
            (it.asDynamic().__disclosureId as? String) == "nested"
        } as? HTMLElement)?.querySelector(".disclosure-content") as? HTMLElement ?: (
                inter.upsertDisclosure as (String, String, String) -> HTMLElement
                ).invoke(
                "nested",
                "nested",
                ""
            )
        val nestedRoot = disclosureContent.querySelector(".nested-root") as? HTMLElement ?: run {
            val host = document.createElement("div") as HTMLElement
            host.classList.add("nested-root")
            disclosureContent.appendChild(host)
            host
        }
        nestedRoot.style.asDynamic().overflow = "hidden"
        nestedRoot.style.position = "relative"
        nestedRoot.style.width = "100%"
        nestedRoot.style.height = "100%"

        // Insert or reuse a dedicated nested canvas inside the disclosure content
        val canvas = nestedRoot.querySelector(".nested-canvas") as? HTMLElement ?: run {
            val nc = document.createElement("div") as HTMLElement
            nc.classList.add("nested-canvas")
            nestedRoot.appendChild(nc)
            nc
        }
        val content = canvas.querySelector(".nested-content") as? HTMLElement ?: run {
            val nc = document.createElement("div") as HTMLElement
            nc.classList.add("nested-content")
            canvas.appendChild(nc)
            nc
        }
        val directBoxes = mutableListOf<HTMLElement>()
        for (i in 0 until canvas.children.length) {
            val child = canvas.children.item(i) as? HTMLElement ?: continue
            if (child.classList.contains("box")) {
                directBoxes += child
            }
        }
        directBoxes.forEach { child ->
            content.appendChild(child)
        }
        attachPanToNestedArea(canvas)
        installNestListToggle(box, nestedRoot)
        outputArea.style.visibility = "visible"
        outputArea.style.height = "auto"
        return content
    }

    fun handleNestedTopology(parent: HTMLElement, nestedIds: List<String>) {
        val previous = (parent.unsafeCast<dynamic>().box_nested as? Array<String>)?.toSet() ?: emptySet()
        val newSet = nestedIds.toSet()
        val toRemove = previous - newSet

        fun removeChildrenFromNested(childIds: Set<String>) {
            childIds.forEach { childId ->
                val child = document.body!!.getElementsByClassName("box").asList()
                    .firstOrNull { it.unsafeCast<dynamic>().uid == childId } as? HTMLElement
                if (child != null && child != parent) {
                    mainCanvas.appendChild(child)
                }
            }
        }

        // Only create nested output area if there are actually nested boxes
        if (newSet.isEmpty()) {
            // If there were previously nested boxes, remove them back to main canvas
            removeChildrenFromNested(toRemove)
            parent.unsafeCast<dynamic>().box_nested = emptyArray<String>()
            return
        }

        val nestedRoot = ensureNestedOutputArea(parent)

        removeChildrenFromNested(toRemove)

        nestedIds.forEach { childId ->
            val child = defaultCreate(childId)
            if (child != parent) {
                nestedRoot.appendChild(child)
            }
        }

        parent.unsafeCast<dynamic>().box_nested = nestedIds.toTypedArray()
        refreshNestListIfShown(parent)
    }

    handlers.put("set-topology") { message, _ ->
        val set = Json.decodeFromJsonElement<Set_topology>(message.payload!!)
        val u = set.uid

        var found = defaultCreate(u)

        when (set.kind) {
            "box_children" -> {
                found.unsafeCast<dynamic>().box_children = set.value.toTypedArray()
            }

            "box_parents" -> {
                found.asDynamic().box_parents = set.value.toTypedArray()
                refreshTextFrameStyleInheritance()
            }

            "box_nested" -> {
                handleNestedTopology(found, set.value)
            }

            "box_nestedIn" -> {
                found.unsafeCast<dynamic>().box_nestedIn = set.value.firstOrNull()
            }
        }

        requestConnectionGroupRebuild()
        refreshParentHints()
        Handled.yes
    }

    handlers.put("notify") { message, _ ->
        val set = Json.decodeFromJsonElement<Notify>(message.payload!!)
        notify(set.text, set.category)
        Handled.yes
    }

    handlers.put("osc-editor") { message, _ ->
        val command = Json.decodeFromJsonElement<OscEditorCommand>(message.payload!!)
        monacoRunOscEditorCommand(command)
        Handled.yes
    }

    handlers.put("box-screenshot") { message, reply ->
        val req = Json.decodeFromJsonElement<BoxScreenshotRequest>(message.payload!!)
        val responseName = message.replyTo ?: "box-screenshot"
        window.setTimeout({
            val result = runCatching { prepareBoxScreenshot(req) }.getOrElse { throwable ->
                console.error("[screenshot] box prep failed", throwable)
                BoxScreenshotResponse(
                    uid = req.uid,
                    success = false,
                    message = throwable.message ?: "Unexpected box screenshot preparation failure"
                )
            }
            reply(Message(responseName).payload(result))
        }, 220)
        Handled.yes
    }

    handlers.put("window-screenshot") { message, reply ->
        val req = Json.decodeFromJsonElement<WindowScreenshotRequest>(message.payload!!)
        val responseName = message.replyTo ?: "window-screenshot"
        window.setTimeout({
            val result = runCatching { prepareWindowScreenshot(req) }.getOrElse { throwable ->
                console.error("[screenshot] window prep failed", throwable)
                WindowScreenshotResponse(
                    uid = req.uid,
                    success = false,
                    message = throwable.message ?: "Unexpected window screenshot preparation failure"
                )
            }
            reply(Message(responseName).payload(result))
        }, 220)
        Handled.yes
    }

    window.asDynamic().fieldBackdoorUiReady = true

    // Canvas history capture: on every save the server broadcasts "history-changed" to this
    // editor's WebSocket; grab the Electron window and store it under channel "electron-window".
    // Only in Electron (fieldElectron present). The flag tells history.html to skip its own
    // now-redundant trigger so the panel being open doesn't double-capture.
    if (fieldElectronCaptureApi() != null) {
        window.asDynamic().__canvasHistoryCaptureActive = true
        handlers.put("history-changed") { message, _ ->
            val versionIndex = message.payload
                ?.let { Json.decodeFromJsonElement<HistoryChanged>(it) }
                ?.versionIndex ?: -1
            scheduleCanvasHistoryCapture(versionIndex)
            Handled.yes
        }
    }

    // One change to a streaming AI4 reply. The panel's own scripts find the panel and apply it (outputareas2.js).
    handlers.put("ai-chat-append") { message, _ ->
        val change = Json.decodeFromJsonElement<AiChatAppend>(message.payload!!)
        window.asDynamic().aiChatAppend(change.uid, change.turn, change.seq, change.keep, change.text, change.done)
        Handled.yes
    }

    handlers.put("set-output") { message, _ ->
        val set = Json.decodeFromJsonElement<Set_output>(message.payload!!)
        val u = set.uid

        var found = defaultCreate(u)

        when (set.property) {
            "outputarea" -> {
                handleOutputAreaRequest(found, set)
            }
        }
        // Release back pressure only after disclosure content has crossed a browser paint boundary.
        acknowledgeOutputRendered("output-area")
        Handled.yes
    }

    handlers.put("output-control") { message, _ ->
        val control = Json.decodeFromJsonElement<OutputControl>(message.payload!!)
        val u = control.uid
        val found = defaultCreate(u)
        handleOutputAreaControl(found, control)
        acknowledgeOutputRendered("output-control")
        Handled.yes
    }

    handlers.put("clear-editor-outputs") { message, _ ->
        val clear = Json.decodeFromJsonElement<ClearEditorOutputs>(message.payload!!)
        clearEditorOutputsForBoxFromServer(clear.uid)
        Handled.yes
    }

    handlers.put("control-value-update") { message, _ ->
        val payload = message.payload ?: return@put Handled.no
        val fn = window.asDynamic().applyFieldControlUpdate
        if (jsTypeOf(fn) == "function") {
            fn(JSON.parse<dynamic>(payload.toString()))
            Handled.yes
        } else {
            Handled.no
        }
    }

    // A selection pushed from a peer sharing our ?shaderSelectionContext. The server only sends
    // this to context peers (never the originator), so applying it can't loop back on the sender.
    handlers.put("controller-selection") { message, _ ->
        val payload = message.payload ?: return@put Handled.no
        val state = runCatching { Json.decodeFromJsonElement<ControllerSelectionState>(payload) }.getOrNull()
            ?: return@put Handled.no
        applyRemoteSelection(state)
        Handled.yes
    }

    // Canvas-owned panels can be requested from a paired editor-only WKWebView. Only the canvas
    // projection consumes these intents; other editor projections deliberately ignore them.
    handlers.put("shared-ui-intent") { message, _ ->
        val payload = message.payload ?: return@put Handled.no
        val intent = runCatching { Json.decodeFromJsonElement<SharedUiIntent>(payload) }.getOrNull()
            ?: return@put Handled.no
        if (fieldDisplayMode == "no-editor") {
            when (intent.action) {
                "show-document-history" -> showDocumentHistoryLocally(intent.filename)
                else -> return@put Handled.no
            }
        }
        Handled.yes
    }

    handlers.put("set-provisional") { message, _ ->
        val set = Json.decodeFromJsonElement<ProvisionalSet>(message.payload!!)
        Provisional.clear()
        set.entries.forEach { entry ->
            Provisional.set(entry.uid, entry.property, entry.contents)
        }
        Handled.yes
    }

    handlers.put("history-restore-begin") { _, _ ->
        js("window.__historyRestoreAuthoritative = true")
        Handled.yes
    }

    handlers.put("history-restore-end") { _, _ ->
        window.setTimeout({
            js("window.__historyRestoreAuthoritative = false")
        }, 0)
        Handled.yes
    }

    handlers.put("actor-arc") { message, _ ->
        val arc = Json.decodeFromJsonElement<ActorArc>(message.payload!!)
        drawActorArc(arc)
        Handled.yes
    }

    handlers.put("set-null") { message, _ ->
        val set = Json.decodeFromJsonElement<Set_null>(message.payload!!)
        val u = set.uid
        val found = defaultCreate(u)

        found.unsafeCast<dynamic>()[set.property] = null
        if (set.property in setOf("box_kind", "contents", "textFrame", "textRunAnchor", "textRunSources", "textFrameReview")) {
            val sync = window.asDynamic().syncTextFrame
            if (sync != null) sync(found, set.property)
        }
        if (set.property == "box_kind") applySharedKotlinPresentation(found.unsafeCast<HTMLElement>())
        if (set.property == "name") {
            found.getElementsByClassName("doubleClickToEdit").asList().firstOrNull()?.innerHTML = ""
            applyAi4AutoNameStyle(found.unsafeCast<HTMLElement>(), found.asDynamic().ai4_auto_name == true)
        }
        if (set.property == "_needsRerun") {
            val element = found.unsafeCast<HTMLElement>()
            element.classList.remove("needs-rerun")
            element.title = ""
        }
        refreshDocumentGuideLauncherFor(set.property)
        if (set.property in monacoRemoteTextProperties) {
            notifyEmbeddedEditorOfRemoteUpdate(u, set.property, "")
            notifyPotentialEditedPropertyHasBeenRemoteUpdated(u, set.property, "")
        }

        Handled.yes
    }

    handlers.put("set-string") { message, _ ->
        val set = Json.decodeFromJsonElement<Set_string>(message.payload!!)
        if (!acceptSetStringSync(set)) return@put Handled.yes
        val u = set.uid

        var found = defaultCreate(u)

        when {
            set.property == "ai4_chat_panel" -> {
                found.asDynamic()[set.property] = set.value
                val restore = window.asDynamic().restoreAiChatPanel
                if (restore != null) restore(u)
            }

            set.property == "name" -> {
                found.getElementsByClassName("doubleClickToEdit").asList()[0].innerHTML = set.value
                found.unsafeCast<dynamic>().name = set.value
                applyAi4AutoNameStyle(found.unsafeCast<HTMLElement>(), found.asDynamic().ai4_auto_name == true)
            }

            // reloadPersonal dropped this box's Kotlin environment. It is deliberately not re-run for
            // you, so the box has to say so itself -- the value is the reason, which becomes the
            // tooltip. Cleared via set-null when the box is next executed.
            set.property == "_needsRerun" -> {
                val element = found.unsafeCast<HTMLElement>()
                element.classList.add("needs-rerun")
                element.title = set.value
            }

            set.property == "code" -> {
                found.unsafeCast<dynamic>().code = set.value
                notifyPotentialEditedPropertyHasBeenRemoteUpdated(u, "code", set.value)
                notifyEmbeddedEditorOfRemoteUpdate(u, "code", set.value)
            }

            set.property.endsWith("_editorState") -> {
                found.unsafeCast<dynamic>()[set.property] = set.value
                notifyPotentialEditedPropertyHasEditorStateRemoteUpdated(
                    u,
                    set.property.removeSuffix("_editorState"),
                    set.value
                )
            }

            set.property == "code_decorationState" -> {
                found.unsafeCast<dynamic>().decorSpec = set.value
                val sv = JSON.parse<dynamic>(set.value)
                setDecorationsForEditor(u, "code", found.unsafeCast<HTMLElement>(), sv)
            }

            set.property == "code_language" -> {
                if (set.value != found.unsafeCast<dynamic>().code_language) {
                    found.unsafeCast<dynamic>().code_language = set.value
                    notifyPotentialEditedPropertyHasHadLanguageChanged(u, "code", set.value)
                }
            }

            set.property == "contents" -> {
                found.unsafeCast<dynamic>().contents = set.value
                notifyPotentialEditedPropertyHasBeenRemoteUpdated(u, "contents", set.value)
                notifyEmbeddedEditorOfRemoteUpdate(u, "contents", set.value)
            }

            set.property == "contents_language" -> {
                if (set.value != found.unsafeCast<dynamic>().contents_language) {
                    found.unsafeCast<dynamic>().contents_language = set.value
                    notifyPotentialEditedPropertyHasHadLanguageChanged(u, "contents", set.value)
                }
            }

            set.property == "file_proxy_error" -> {
                applyFileProxyErrorStatus(found, set.value)
            }

            set.property == "file_proxy_mode" -> {
                found.unsafeCast<dynamic>().file_proxy_mode = set.value
                applyFileProxyPresentation(found)
            }

            set.property == "file_proxy_path" -> {
                found.unsafeCast<dynamic>().file_proxy_path = set.value
                applyFileProxyPresentation(found)
            }

            else -> when (set.property) {
                "fragment" -> {
                    found.unsafeCast<dynamic>().fragment = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "fragment", set.value)
                }

                "stackSL" -> {
                    found.unsafeCast<dynamic>().stackSL = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "stackSL", set.value)
                }

                "rectSL" -> {
                    found.unsafeCast<dynamic>().rectSL = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "rectSL", set.value)
                }

                "vertex_fragment" -> {
                    found.unsafeCast<dynamic>().vertex_fragment = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "vertex_fragment", set.value)
                }

                "fragment_s" -> {
                    found.unsafeCast<dynamic>().fragment_s = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "fragment_s", set.value)
                }

                "task" -> {
                    found.unsafeCast<dynamic>().task = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "task", set.value)
                }

                "task_s" -> {
                    found.unsafeCast<dynamic>().task_s = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "task_s", set.value)
                }

                "mesh" -> {
                    found.unsafeCast<dynamic>().mesh = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "mesh", set.value)
                }

                "mesh_s" -> {
                    found.unsafeCast<dynamic>().mesh_s = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "mesh_s", set.value)
                }

                "raygen" -> {
                    found.unsafeCast<dynamic>().raygen = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "raygen", set.value)
                }

                "raygen_s" -> {
                    found.unsafeCast<dynamic>().raygen_s = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "raygen_s", set.value)
                }

                "miss" -> {
                    found.unsafeCast<dynamic>().miss = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "miss", set.value)
                }

                "miss_s" -> {
                    found.unsafeCast<dynamic>().miss_s = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "miss_s", set.value)
                }

                "closesthit" -> {
                    found.unsafeCast<dynamic>().closesthit = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "closesthit", set.value)
                }

                "closesthit_s" -> {
                    found.unsafeCast<dynamic>().closesthit_s = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "closesthit_s", set.value)
                }

                "anyhit" -> {
                    found.unsafeCast<dynamic>().anyhit = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "anyhit", set.value)
                }

                "anyhit_s" -> {
                    found.unsafeCast<dynamic>().anyhit_s = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "anyhit_s", set.value)
                }

                "intersection" -> {
                    found.unsafeCast<dynamic>().intersection = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "intersection", set.value)
                }

                "intersection_s" -> {
                    found.unsafeCast<dynamic>().intersection_s = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "intersection_s", set.value)
                }

                "callable" -> {
                    found.unsafeCast<dynamic>().callable = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "callable", set.value)
                }

                "callable_s" -> {
                    found.unsafeCast<dynamic>().callable_s = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "callable_s", set.value)
                }

                "metadata" -> {
                    found.unsafeCast<dynamic>().metadata = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "metadata", set.value)
                }

                "compute" -> {
                    found.unsafeCast<dynamic>().compute = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "compute", set.value)
                }

                "compute_s" -> {
                    found.unsafeCast<dynamic>().compute_s = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "compute_s", set.value)
                }

                "preamble" -> {
                    found.unsafeCast<dynamic>().preamble = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "preamble", set.value)
                }

                "introduction" -> {
                    found.unsafeCast<dynamic>().introduction = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "introduction", set.value)
                }

                "attic" -> {
                    found.unsafeCast<dynamic>().attic = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "attic", set.value)
                }

                "notes" -> {
                    found.unsafeCast<dynamic>().notes = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "notes", set.value)
                }

                "vertex" -> {
                    found.unsafeCast<dynamic>().vertex = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "vertex", set.value)
                }

                "vertex_s" -> {
                    found.unsafeCast<dynamic>().vertex_s = set.value
                    notifyEmbeddedEditorOfRemoteUpdate(u, "vertex_s", set.value)
                }

                "customization" -> {
                    handleCustomizationRequest(found, set)
                }

                "tint" -> {
                    applyBoxTint(found, set.value)
                }

                "nest_view" -> {
                    found.unsafeCast<dynamic>().nest_view = set.value
                    applyPersistedNestView(found.unsafeCast<HTMLElement>())
                }

                "parentHint" -> {
                    applyParentHint(found, set.value)
                }

                "layers" -> {
                    layerDebugLog(
                        "recv set-string layers",
                        json(
                            "uid" to set.uid,
                            "value" to set.value,
                            "visibleLayers" to visibleLayers.toList()
                        )
                    )
                    found.unsafeCast<dynamic>().box_layers = set.value
                    updateAllBoxVisibility()
                    requestConnectionGroupRebuild()
                }

                "layerFrames" -> {
                    // layerFrames comes as a JSON string representation of Map<String, Rect>
                    try {
                        val parsed = JSON.parse<dynamic>(set.value)
                        found.unsafeCast<dynamic>().box_layerFrames = parsed
                    } catch (e: Exception) {
                        console.error(
                            "Failed to parse layerFrames for box " + set.uid + ". Value: '" + set.value.take(
                                100
                            ) + "...'", e
                        )
                    }
                }

                "drawing" -> {
                    found.unsafeCast<dynamic>().drawing = set.value
                    if (u == "root") onRemoteDrawingScene(set.value)
                }

                "panes" -> {
                    found.unsafeCast<dynamic>().panes = set.value
                    if (u == "root") CanvasCamera.loadSplit(set.value)
                }

                else -> {
                    found.unsafeCast<dynamic>()[set.property] = set.value
                }
            }
        }

        if (set.property in setOf("box_kind", "contents", "textFrame", "textRunAnchor", "textRunSources", "textFrameReview")) {
            val sync = window.asDynamic().syncTextFrame
            if (sync != null) sync(found, set.property)
        }
        if (set.property == "box_kind") applySharedKotlinPresentation(found.unsafeCast<HTMLElement>())
        refreshDocumentGuideLauncherFor(set.property)
        if (set.property in monacoRemoteTextProperties) {
            notifyPotentialEditedPropertyHasBeenRemoteUpdated(u, set.property, set.value)
        }

        Handled.yes
    }

    handlers.put("state-tree-reveal") { message, reply ->
        val req = Json.decodeFromJsonElement<StateTreeReveal>(message.payload!!)
        fun done(success: Boolean, text: String) {
            message.replyTo?.let { reply(Message(it).payload(StateTreeRevealResult(success, req.uid, text))) }
        }
        val open = window.asDynamic().openAiStateBrowser
        if (open == null) done(false, "State browser frontend is unavailable")
        else {
            val promise = open(req.uid, req.source, req.node, req.offset) as kotlin.js.Promise<Boolean>
            promise.then({ shown ->
                if (!shown) done(false, "State browser could not resolve the requested history/state")
                else navigateDocumentBox(DocumentBoxNavigation(req.uid, surface = "output", channel = "ai-chat")) {
                    done(it.success, if (it.success) "Saved state revealed in the state browser. Active state unchanged." else it.message)
                }
            }, { error -> done(false, error.message ?: "State browser failed") })
        }
        Handled.yes
    }

    handlers.put("navigate-document-box") { message, reply ->
        val req = Json.decodeFromJsonElement<DocumentBoxNavigation>(message.payload!!)
        navigateDocumentBox(req) { result ->
            message.replyTo?.let { reply(Message(it).payload(result)) }
        }
        Handled.yes
    }

    // Only a Field tab in Electron can open a native audience window. Browser clients keep guides local.
    // Saying so lets a talk presented before any Electron window was open stop waiting for one.
    handlers.put("presentation-state") { message, _ ->
        val bridge = window.asDynamic().fieldElectron
        if (bridge != null && bridge.presentGuide != null && !figureModeActive) {
            val state = JSON.parse<dynamic>(message.payload.toString())
            bridge.presentGuide(state)
            send(Message("presentation-shown").payload(PresentationShown(state.slideshowId as String)))
        }
        Handled.yes
    }

    // A three.js viewer's Ask AI: quote the pick in an AI4 chat composer (outputareas2.js), opening the owning
    // box's chat when none is open.
    window.asDynamic().fieldOpenBoxLine = { uid: String, property: String, line: Int ->
        navigateToBoxProperty(uid, property.ifBlank { "code" }, scrollToLine = line, highlightLine = line, center = true)
    }
    handlers.put("geometry-reference-ask") { message, _ ->
        val ask = Json.decodeFromJsonElement<GeometryReferenceAsk>(message.payload!!)
        val ref = JSON.parse<dynamic>(Json.encodeToString(GeometryReferenceAsk.serializer(), ask))
        ref.header = ask.header
        val deliver = window.asDynamic().fieldDeliverGeometryReference
        val delivered = deliver != null && deliver(ref) == true
        val owner = ask.sourceBox
        if (!delivered && owner != null) navigateDocumentBox(DocumentBoxNavigation(owner, surface = "output", channel = "ai-chat")) {
            if (!it.success) window.asDynamic().notify?.invoke("Open an AI chat on this box to ask about the geometry; the reference is waiting for it.", "AI4")
        }
        Handled.yes
    }

    // Slideshow handlers
    handlers.put("select-and-edit-box") { message, _ ->
        val sel = Json.decodeFromJsonElement<SelectAndEditBox>(message.payload!!)
        navigateToBoxProperty(sel.uid, sel.property, sel.scrollToLine, sel.highlightLine, center = sel.center,
            column = sel.column, endColumn = sel.endColumn)

        Handled.yes
    }

    handlers.put("show-slide-note") { message, _ ->
        val note = Json.decodeFromJsonElement<ShowSlideNote>(message.payload!!)
        slideNoteAnchorUid = note.uid.ifBlank { null }

        // Get or create the slide note overlay
        var overlay = document.getElementById("slide-note-overlay") as? HTMLElement
        if (overlay == null) {
            overlay = document.createElement("div") as HTMLElement
            overlay.id = "slide-note-overlay"
            overlay.classList.add("fallback")
            overlay.style.apply {
                position = "absolute"
                maxWidth = "400px"
                backgroundColor = "var(--field-overlay)"
                color = "var(--field-fg-body)"
                padding = "5px 20px 5px 20px"
                borderRadius = "8px"
                boxShadow = "var(--field-shadow-md)"
                zIndex = "10000"
                fontFamily =
                    "\"Iosevka\", \"Iosevka Term\", \"Iosevka Nerd Font\", \"Fira Code\", Menlo, Consolas, monospace"
                fontSize = "13px"
                lineHeight = "1.6"
                unsafeCast<dynamic>().backdropFilter = "blur(12px) brightness(1.04)"
            }
            document.body!!.appendChild(overlay)
        }

        // Clear previous content
        overlay.innerHTML = ""
        cleanupChatWidgets()

        // Add main content (animated typewriter reveal when requested)
        val contentDiv = document.createElement("div") as HTMLElement
        overlay.appendChild(contentDiv)
        if (note.animated) {
            animateSlideNoteText(contentDiv, note.html)
        } else {
            contentDiv.innerHTML = note.html
        }

        // Add chat UI if slideshow ID and slide number are present
        if (note.slideshowId.isNotBlank() && note.slideNumber >= 0) {
            val chatContainer = createChatUI(note.slideshowId, note.slideNumber)
            overlay.appendChild(chatContainer)
        }

        overlay.style.display = "block"

        if (note.persistent) {
            val closeBtn = document.createElement("button") as HTMLElement
            // The shared FieldPanel close (fieldPanelTokens.css); only its place is set here.
            closeBtn.classList.add("close-btn", "field-panel-icon")
            closeBtn.textContent = "×"
            closeBtn.setAttribute("type", "button")
            closeBtn.title = "Close"
            closeBtn.setAttribute("aria-label", "Close")
            closeBtn.style.apply {
                position = "absolute"
                top = "8px"
                right = "8px"
            }
            overlay.onkeydown = { event ->
                if (event.key == "Escape" && overlay.style.display != "none") {
                    event.stopPropagation()
                    overlay.style.display = "none"
                    clearSlideAnnotations()
                }
            }
            closeBtn.onclick = {
                overlay.style.display = "none"
                clearSlideAnnotations()
            }
            overlay.appendChild(closeBtn)
        }

        positionSlideNoteOverlay(overlay, slideNoteAnchorUid)

        // Setup link handlers for navigation
        val links = overlay.getElementsByTagName("a").asList()
        links.forEach { link ->
            val a = link as HTMLElement
            a.onclick = { event ->
                event.preventDefault()
                val href = a.getAttribute("href")
                if (href != null) {
                    when {
                        href.startsWith("#slideshow:") -> {
                            val command = href.substring(11) // Remove "#slideshow:" prefix
                            // Send command to server to control slideshow
                            send("slideshow-command", js("{command: command}"))
                        }

                        href.startsWith("#custom:") -> {
                            val callbackName = href.substring(8) // Remove "#custom:" prefix
                            // Send callback command to server
                            send("slideshow-command", js("{command: 'callback:' + callbackName}"))
                        }

                        // A page or PDF linked from a presentation's note opens inside the talk, on
                        // the audience display; Electron checks what it may open.
                        !href.startsWith("#") -> {
                            val bridge = window.asDynamic().fieldElectron
                            if (bridge?.openPresentationLink != null) bridge.openPresentationLink(a.asDynamic().href as String)
                        }
                    }
                }
                null
            }
        }

        // Draw annotation lines
        if (note.annotations.isNotEmpty()) {
            drawSlideAnnotations(note.annotations, overlay)
        } else {
            clearSlideAnnotations()
        }

        Handled.yes
    }

    handlers.put("hide-slide-note") { message, _ ->
        val overlay = document.getElementById("slide-note-overlay") as? HTMLElement
        if (overlay != null) {
            overlay.style.display = "none"
        }
        slideNoteAnchorUid = null
        clearSlideAnnotations()
        Handled.yes
    }

    handlers.put("chat-messages-loaded") { message, _ ->
        val loaded = Json.decodeFromJsonElement<ChatMessagesLoaded>(message.payload!!)
        cleanupChatWidgets()
        widgetsFor(loaded.slideshowId, loaded.slideNumber).forEach { widget ->
            displayChatMessages(widget.messagesArea, loaded.messages)
        }
        Handled.yes
    }

    handlers.put("chat-message-posted") { message, _ ->
        val posted = Json.decodeFromJsonElement<ChatMessagePosted>(message.payload!!)
        cleanupChatWidgets()
        if (widgetsFor(posted.slideshowId, posted.slideNumber).isNotEmpty()) {
            loadChatMessages(posted.slideshowId, posted.slideNumber)
        }
        Handled.yes
    }

    // Documentation iframe handlers
    handlers.put("show-docs-iframe") { message, _ ->
        val show = Json.decodeFromJsonElement<ShowDocsIframe>(message.payload!!)
        setDocsIframeContent(show.url)
        showDocsIframe()
        Handled.yes
    }

    handlers.put("hide-docs-iframe") { message, _ ->
        hideDocsIframe()
        Handled.yes
    }

    handlers.put("switch-to-docs-iframe") { message, _ ->
        val switch = Json.decodeFromJsonElement<SwitchToDocsIframe>(message.payload!!)
        switchToDocsIframe(switch.url)
        Handled.yes
    }

    handlers.put("switch-to-monaco-editor") { message, _ ->
        switchToMonaco()
        Handled.yes
    }

    val body = document.body ?: error("No body")
    body.append {
        style {
            unsafe {
                +styles.toString()
            }
        }
    }
    mainViewport = body.append {
        div(classes = "field-main-viewport") {
            style = CssBuilder().apply {
                width = 100.vw
                height = 100.vh
                backgroundColor = Color("var(--field-bg)")
                padding = Padding(0.px)
                margin = Margin(0.px)
            }.toString()
        }
    }.first()

    initializeBackgroundGrid(mainViewport)

    // Connection spline layer: lives *inside* the viewport, painted above the WebGL
    // background but below the box canvas, so each box's backdrop-filter: blur(3px)
    // picks up the splines passing behind it. The endpoint dots stay on the front
    // layer (see ensureFrontConnectionLayer) so they still sit above the box borders.
    connectionSplineLayer = (document.createElementNS("http://www.w3.org/2000/svg", "svg") as SVGSVGElement).also {
        it.id = "connectionsplinelayer"
        it.classList.add("connection-spline-layer")
        it.setAttribute("height", "100%")
        it.setAttribute("width", "100%")
        mainViewport.appendChild(it)
    }

    mainCanvas = mainViewport.append {
        div(classes = "field-main-canvas") {
            style = CssBuilder().apply {
                width = 0.px
                height = 0.px
                overflow = Overflow.visible
                backgroundColor = Color.green
                padding = Padding(0.px)
                margin = Margin(0.px)
            }.toString()
        }

    }.first()
    CanvasCamera.installOnce()

    registerOnOpen(
        Message("hello").payload(
            Hello(
                filename,
                username,
                sessionKey = sessionKey,
                scratch = scratch,
                shaderSelectionContext = shaderSelectionContext
            )
        )
    )
    installLiveOutputIframeClient()
    initializeClient()

    // Fresh tab opened by a drag-drop "open as new document" action? Replay the
    // handed-off import once the socket is up (queued after the hello handshake).
    searchParams.get("pendingImport")?.takeIf { it.isNotBlank() }?.let { replayPendingImport(it) }

    overlaySVGLayer = document.getElementById("overlaysvglayer") as SVGSVGElement
    ensureAnnotationLayer()

    mainViewport.oncontextmenu = {
        it.preventDefault()
    }

    mainViewport.onclick = { event ->
        // now handled in gestures.kt
//        if (event.target == mainViewport) {
//            selected.copy().forEach {
//                deselectBox(it)
//            }
//        }
    }

    mainViewport.onmousedown = { event ->
        if (event.buttons.toInt() == 4) {
        } else {
            if (CanvasCamera.isBackground(event.target)) {
                canvasGestures.down(event)
            } else {

            }
        }
    }
    mainViewport.onmouseup = { event ->
        if (event.buttons.toInt() == 4) {
        } else {
            canvasGestures.up(event)
        }
    }
    mainViewport.onmousemove = { event ->
        // A middle drag that started on the canvas is latched and handled by installCanvasPanLatch;
        // one that started in an output area belongs to that output area.
        if (event.buttons.toInt() and 4 == 0) canvasGestures.move(event)
    }


    mainViewport.onwheel = onwheel@{ event ->

        // Over an output panel the wheel belongs to the panel only if something there takes it: its
        // content handled the event, or an element between the target and the panel can still
        // scroll that way. Otherwise a panel that fills the window would trap pan and zoom.
        val zooming = event.ctrlKey || event.metaKey
        val target = event.target as? HTMLElement
        val area = target?.closest(".outputArea") as? HTMLElement
        if (area != null && (event.defaultPrevented || (!zooming && canScrollWithin(target, area, event.deltaX, event.deltaY)))) {
            if (!zooming) latchOutputWheel()
            return@onwheel null
        }
        // The rest of a gesture an output area took (its momentum past the end of the scroll) is
        // dropped rather than panning the canvas. A pinch is a new gesture and always zooms.
        if (outputWheelLatchTimer != null && !zooming) {
            event.preventDefault()
            latchOutputWheel()
            return@onwheel null
        }

        if (event.ctrlKey || event.metaKey) {
            // A trackpad pinch arrives as a ctrl+wheel; so does ctrl+scroll on a mouse.
            event.preventDefault()
            event.stopPropagation()
            setCanvasZoom(mainZoom * exp(-event.deltaY * CANVAS_WHEEL_ZOOM_SENSITIVITY), event.clientX.toDouble(), event.clientY.toDouble())
            latchCanvasWheel(CanvasCamera.paneAt(event.clientX.toDouble(), event.clientY.toDouble()))
        } else if (event.target is SVGElement) {
        } else {
            event.preventDefault()
            event.stopPropagation()
            val pane = CanvasCamera.paneAt(event.clientX.toDouble(), event.clientY.toDouble())
            panCanvasBy(-event.deltaX, -event.deltaY, pane)
            latchCanvasWheel(pane)
        }

        null
    }
    installCanvasPanLatch()


    syncInitialPlaceholderLayerTransform()
    updateBackgroundGrid(0.0, 0.0, panning = false)

    // File drop handler: metadata.edn imports boxes; transcript/macro YAML runs itself;
    // other files open a file-proxy marking menu.
    body.ondragover = { event ->
        event.preventDefault()
        null
    }

    body.ondrop = { event ->
        event.preventDefault()
        val dropEvent = event.asDynamic()
        val files = dropEvent.dataTransfer.files
        if (files.length > 0) {
            val file = files[0]
            val fileName = (file.name as? String)?.ifBlank { "dropped-file" } ?: "dropped-file"
            val lowerName = fileName.lowercase()
            val mimeType = file.type as? String
            val dropped = DroppedFileProxy(
                file = file,
                fileName = fileName,
                path = extractDroppedFilePath(file, dropEvent.dataTransfer),
                mimeType = mimeType,
                directory = runCatching { dropEvent.dataTransfer.items[0].webkitGetAsEntry()?.isDirectory == true }.getOrDefault(false)
            )
            val plainMenu = { showDroppedFileProxyMenu(dropEvent, dropped) }
            val readText = { onText: (String) -> Unit ->
                val reader = js("new FileReader()")
                reader.onload = { loadEvent: dynamic -> onText(loadEvent.target.result as String) }
                reader.readAsText(file)
            }

            // A folder must not enter the extensionless transcript FileReader path.
            if (dropped.directory) plainMenu()
            else when (classifyDroppedFile(fileName, lowerName, mimeType)) {
                DropKind.METADATA_EDN -> readText { ednText ->
                    console.info("[import] metadata.edn file: $fileName")
                    showDropMenu(dropEvent) { x, y -> metadataDropOptions(dropped, ednText, x, y) }
                }
                DropKind.NOTEBOOK -> readText { notebookJson ->
                    console.info("[import] notebook file: $fileName")
                    showDropMenu(dropEvent) { x, y -> notebookDropOptions(dropped, notebookJson, x, y) }
                }
                DropKind.TRANSCRIPT_CANDIDATE -> readText { text ->
                    if (looksLikeOperationTranscript(text)) {
                        console.info("[transcript] dropped transcript: $fileName")
                        // Resolve project availability before building the menu so the
                        // "Add to project macros" entry only shows when it applies.
                        queryMacroScopesForDrop { projectName ->
                            showDropMenu(dropEvent) { _, _ -> transcriptDropOptions(dropped, text, projectName) }
                        }
                    } else {
                        // Text file, but not an operation transcript — treat it as a plain file.
                        plainMenu()
                    }
                }
                DropKind.PLAIN -> plainMenu()
            }
        }
        null
    }

    // TODO!
//    val outputAreaResizing = interact(".outputArea")
//
//    val outputResizeHandler = { event: dynamic ->
//        val target: dynamic = event.target
//
//        val parent_w = target.parentElement.parentElement.data_w
//        target.style.width = event.rect.width + "px"
//        target.style.height = event.rect.height + "px"
//
//        target.data_w = event.rect.width
//        target.data_h = event.rect.height
//    }
//
//    outputAreaResizing.resizable(
//        json("edges" to json("top" to false, "bottom" to true, "left" to false, "right" to true))
//    ).on("resizemove") { event: dynamic ->
//        outputResizeHandler(event)
//    }

    val moncaoResizing = interact(".monaco-editor-container")
    var currentEditorOverlayViewportKey = editorOverlayViewportKey()

    fun ensureAbsolutePosition(el: HTMLElement) {
        val dyn = el.asDynamic()
        if (dyn.data_initialized == true) return
        val isEditorOverlay = el.classList.contains("monaco-editor-container") ||
                el.classList.contains("docs-iframe-container")
        if (isEditorOverlay) {
            applyEditorOverlayLayout(el, editorOverlayLayoutFromElement(currentEditorOverlayViewportKey, el))
            return
        }

        val rect = el.getBoundingClientRect()
        val left = rect.left + window.scrollX
        val top = rect.top + window.scrollY
        el.style.left = "${left}px"
        el.style.top = "${top}px"
        el.style.right = "auto"
        el.style.bottom = "auto"
        el.style.position = "absolute"
        el.style.transform = "translate(0px, 0px)"
        dyn.data_x = left
        dyn.data_y = top
        dyn.data_w = rect.width
        dyn.data_h = rect.height
        dyn.data_right_margin = max(0.0, window.innerWidth.toDouble() - rect.right)
        dyn.data_initialized = true
    }

    fun updateRightMarginData(el: HTMLElement) {
        val rect = el.getBoundingClientRect()
        el.asDynamic().data_right_margin = max(0.0, window.innerWidth.toDouble() - rect.right)
    }

    fun mirrorOverlayGeometry(source: HTMLElement, target: HTMLElement) {
        ensureAbsolutePosition(target)
        val sourceDyn = source.asDynamic()
        val targetDyn = target.asDynamic()
        target.style.transform = "translate(0px, 0px)"
        target.style.left = source.style.left
        target.style.top = source.style.top
        target.style.width = source.style.width
        target.style.height = source.style.height
        target.style.right = "auto"
        target.style.bottom = "auto"
        targetDyn.data_x = sourceDyn.data_x
        targetDyn.data_y = sourceDyn.data_y
        targetDyn.data_w = sourceDyn.data_w
        targetDyn.data_h = sourceDyn.data_h
        targetDyn.data_right_margin = sourceDyn.data_right_margin
        targetDyn.data_initialized = true
    }

    fun rightAnchoredEditorOverlayLayout(viewportKey: String, el: HTMLElement): EditorOverlayLayoutRecord {
        val dyn = el.asDynamic()
        val rect = el.getBoundingClientRect()
        val inset = monacoViewportGutterPx
        val availableWidth = max(1.0, window.innerWidth.toDouble() - inset * 2.0)
        val availableHeight = max(1.0, window.innerHeight.toDouble() - inset * 2.0)
        val minWidth = min(monacoMinWidthPx, availableWidth)
        val minHeight = min(monacoMinHeightPx, availableHeight)
        val maxRightMargin = max(inset, window.innerWidth.toDouble() - inset - minWidth)
        val storedRightMargin = (dyn.data_right_margin as? Number)?.toDouble()
            ?: max(0.0, window.innerWidth.toDouble() - rect.right)
        val rightMargin = min(max(storedRightMargin, inset), maxRightMargin)
        val maxWidth = max(minWidth, window.innerWidth.toDouble() - rightMargin - inset)
        val currentWidth = (dyn.data_w as? Number)?.toDouble() ?: rect.width
        val currentHeight = (dyn.data_h as? Number)?.toDouble() ?: rect.height
        val width = min(max(currentWidth, minWidth), maxWidth)
        val height = min(max(currentHeight, minHeight), availableHeight)
        val x = window.scrollX + window.innerWidth.toDouble() - rightMargin - width
        val y = run {
            val currentY = (dyn.data_y as? Number)?.toDouble() ?: (rect.top + window.scrollY)
            val minY = window.scrollY + inset
            val maxY = max(minY, window.scrollY + window.innerHeight.toDouble() - inset - height)
            min(max(currentY, minY), maxY)
        }

        return EditorOverlayLayoutRecord(viewportKey, x, y, width, height)
    }

    fun anchorEditorOverlayToRightEdge(el: HTMLElement, viewportKey: String) {
        ensureAbsolutePosition(el)
        applyEditorOverlayLayout(el, rightAnchoredEditorOverlayLayout(viewportKey, el))
    }

    fun rememberEditorOverlayForCurrentViewport() {
        val primary = (document.querySelector(".monaco-editor-container") as? HTMLElement)
            ?: (document.querySelector(".docs-iframe-container") as? HTMLElement)
            ?: return
        ensureAbsolutePosition(primary)
        rememberEditorOverlayLayout(editorOverlayLayoutFromElement(currentEditorOverlayViewportKey, primary))
    }

    fun restoreOrClampEditorOverlayForViewport(viewportKey: String) {
        val monacoContainer = document.querySelector(".monaco-editor-container") as? HTMLElement
        val docsContainer = document.querySelector(".docs-iframe-container") as? HTMLElement
        val primary = monacoContainer ?: docsContainer

        if (primary != null) {
            ensureAbsolutePosition(primary)
            val stored = findEditorOverlayLayoutRecord(viewportKey)
            if (stored != null) {
                applyEditorOverlayLayout(primary, stored)
            } else {
                anchorEditorOverlayToRightEdge(primary, viewportKey)
            }
        }

        if (monacoContainer != null && docsContainer != null) {
            mirrorOverlayGeometry(monacoContainer, docsContainer)
        }

        layoutGlobalEditor()
    }

    fun handleEditorOverlayViewportResize() {
        val nextViewportKey = editorOverlayViewportKey()
        rememberEditorOverlayForCurrentViewport()
        currentEditorOverlayViewportKey = nextViewportKey
        restoreOrClampEditorOverlayForViewport(nextViewportKey)
    }

    restoreOrClampEditorOverlayForViewport(currentEditorOverlayViewportKey)

    monacoResizeHandler = { event: dynamic ->

        val target: dynamic = event.target
        val targetElement = target as HTMLElement
        ensureAbsolutePosition(targetElement)
        val x = ((target.data_x ?: 0.0) as Number).toDouble() + (event.deltaRect.left as Number).toDouble()
        val y = ((target.data_y ?: 0.0) as Number).toDouble() + (event.deltaRect.top as Number).toDouble()
        val w = (event.rect.width as Number).toDouble()
        val h = (event.rect.height as Number).toDouble()

        applyEditorOverlayLayout(
            targetElement,
            EditorOverlayLayoutRecord(currentEditorOverlayViewportKey, x, y, w, h)
        )

        // Keep docs container in sync when Monaco is resized
        val docsContainer = document.querySelector(".docs-iframe-container") as? HTMLElement
        if (docsContainer != null) {
            mirrorOverlayGeometry(targetElement, docsContainer)
        }
        layoutGlobalEditor()
    }

    moncaoResizing.resizable(
        json("edges" to json("top" to true, "bottom" to true, "left" to true, "right" to true))
    ).on("resizemove") { event: dynamic ->
        monacoResizeHandler(event)
    }.on("resizeend") { _: dynamic ->
        rememberEditorOverlayForCurrentViewport()
    }

    // Capture from pointer-down, before a fast first move can cross into the iframe and steal the gesture.
    val docsResizeContainer = document.querySelector(".docs-iframe-container") as? HTMLElement
    var docsResizePointerId: Int? = null
    val clearDocsResizeShield = {
        docsResizeContainer?.classList?.remove("is-resizing")
        docsResizePointerId?.let { pointerId ->
            try {
                docsResizeContainer?.asDynamic()?.releasePointerCapture?.invoke(pointerId)
            } catch (_: dynamic) {
            }
        }
        docsResizePointerId = null
    }
    docsResizeContainer?.addEventListener("pointerdown", { rawEvent ->
        val event = rawEvent.asDynamic()
        if (event.target === docsResizeContainer) {
            docsResizePointerId = (event.pointerId as Number).toInt()
            docsResizeContainer.classList.add("is-resizing")
            try {
                docsResizeContainer.asDynamic().setPointerCapture(event.pointerId)
            } catch (_: dynamic) {
            }
        }
    }, true)
    window.addEventListener("pointerup", { clearDocsResizeShield() }, true)
    window.addEventListener("pointercancel", { clearDocsResizeShield() }, true)
    window.addEventListener("blur", { clearDocsResizeShield() })

    // Allow docs iframe container to be resized like Monaco, and propagate new size back to Monaco/editor
    val docsResizing = interact(".docs-iframe-container")
    docsResizing.resizable(
        json("edges" to json("top" to true, "bottom" to true, "left" to true, "right" to true))
    ).on("resizestart") { event: dynamic ->
        (event.target as? HTMLElement)?.classList?.add("is-resizing")
    }.on("resizemove") { event: dynamic ->
        val target: dynamic = event.target
        val targetElement = target as HTMLElement
        ensureAbsolutePosition(targetElement)
        val x = ((target.data_x ?: 0.0) as Number).toDouble() + (event.deltaRect.left as Number).toDouble()
        val y = ((target.data_y ?: 0.0) as Number).toDouble() + (event.deltaRect.top as Number).toDouble()
        val w = (event.rect.width as Number).toDouble()
        val h = (event.rect.height as Number).toDouble()

        val appliedRect = applyEditorOverlayLayout(
            targetElement,
            EditorOverlayLayoutRecord(currentEditorOverlayViewportKey, x, y, w, h)
        )

        // Mirror size back to Monaco container
        val monacoContainer = document.querySelector(".monaco-editor-container") as? HTMLElement
        if (monacoContainer != null) {
            mirrorOverlayGeometry(targetElement, monacoContainer)
        }

        // Notify Monaco editor about size change
        val editor = window.asDynamic().globalEditor
        if (editor != null && editor != undefined && editor.layout != undefined) {
            val dims = js("{}")
            dims.width = appliedRect.w
            dims.height = appliedRect.h
            editor.layout(dims)
        }
    }.on("resizeend") { _: dynamic ->
        clearDocsResizeShield()
        rememberEditorOverlayForCurrentViewport()
    }

    val historyResizing = interact(".history-iframe-container")
    historyResizing.resizable(
        json("edges" to json("top" to true, "bottom" to true, "left" to true, "right" to true))
    ).on("resizemove") { event: dynamic ->
        val target: dynamic = event.target
        val targetElement = target as HTMLElement
        ensureAbsolutePosition(targetElement)

        val minWidth = 760.0
        val minHeight = 220.0
        val viewportGutter = 10.0
        val maxWidth = max(minWidth, window.innerWidth.toDouble() - viewportGutter * 2)
        val maxHeight = max(minHeight, window.innerHeight.toDouble() - viewportGutter * 2)
        val width = min(max((event.rect.width as Number).toDouble(), minWidth), maxWidth)
        val height = min(max((event.rect.height as Number).toDouble(), minHeight), maxHeight)
        val x = min(
            max(
                ((target.data_x ?: 0.0) as Number).toDouble() + (event.deltaRect.left as Number).toDouble(),
                viewportGutter
            ),
            max(viewportGutter, window.innerWidth.toDouble() - width - viewportGutter)
        )
        val y = min(
            max(
                ((target.data_y ?: 0.0) as Number).toDouble() + (event.deltaRect.top as Number).toDouble(),
                viewportGutter
            ),
            max(viewportGutter, window.innerHeight.toDouble() - height - viewportGutter)
        )

        targetElement.style.transform = "translate(0px, 0px)"
        targetElement.style.left = "${x}px"
        targetElement.style.top = "${y}px"
        targetElement.style.right = "auto"
        targetElement.style.bottom = "auto"
        targetElement.style.width = "${width}px"
        targetElement.style.height = "${height}px"

        target.data_x = x
        target.data_y = y
        target.data_w = width
        target.data_h = height
        updateRightMarginData(targetElement)
    }

    val interactable = interact(".box")

    moveHandler = move@{ event: dynamic ->
        val target: dynamic = event.target
        val uid = target.uid as? String ?: return@move null

        // Client deltas are screen pixels; frames are world units.
        val tdx = ((event.clientX - originatingMouseDown.clientX) as Number).toDouble() / mainZoom
        val tdy = ((event.clientY - originatingMouseDown.clientY) as Number).toDouble() / mainZoom
        val odx = (target.originalFramePosition as List<Number>)[0].toDouble() + tdx
        val ody = (target.originalFramePosition as List<Number>)[1].toDouble() + tdy

        var t = window.getComputedStyle(event.target).borderWidth.split("px")[0].toDouble() * 0.0

        // Apply snapping if Caps Lock, held Control or the palette toggle enables it
        val targetElement = target as HTMLElement
        val width =
            ((target.data_w as? Number)?.toDouble() ?: (event.rect?.width as? Number)?.toDouble() ?: 0.0) - t * 2
        val height =
            ((target.data_h as? Number)?.toDouble() ?: (event.rect?.height as? Number)?.toDouble() ?: 0.0) - t * 2

        val (snappedX, snappedY) = boxSnappingSystem.applySnapping(
            targetElement,
            odx,
            ody,
            width,
            height
        )

        Set_rect(
            uid = uid,
            property = "frame",
            value = Rect(snappedX, snappedY, width, height)
        )
    }

    interactable.on("up") { event ->
        val pendingBox = pendingShiftToggleBox
        if (pendingBox != null) {
            val upX = (event.clientX as? Number)?.toDouble() ?: pendingShiftToggleDownX
            val upY = (event.clientY as? Number)?.toDouble() ?: pendingShiftToggleDownY
            val moved = abs(upX - pendingShiftToggleDownX) > shiftToggleClickSlopPx ||
                    abs(upY - pendingShiftToggleDownY) > shiftToggleClickSlopPx
            if (!pendingShiftToggleHadDrag && !moved && selected.contains(pendingBox)) {
                deselectBox(pendingBox)
            }
        }
        pendingShiftToggleBox = null
        pendingShiftToggleHadDrag = false
    }

    interactable.on("dragend") { event ->
        provideMissingMouseup(event)
        // Clear snap guides when drag ends
        boxSnappingSystem.clearSnapGuides()
        // A split canvas: a box dropped over another pane keeps its place on screen in that pane.
        val moved = CanvasCamera.endBoxDrag()
        if (moved.isNotEmpty()) {
            moved.forEach { (box, frame) -> applyFrameToBox(box, frame) }
            send(Message("set-rects").payload(Set_rects(moved.mapNotNull { (box, frame) ->
                (box.asDynamic().uid as? String)?.let { Set_rect(it, "frame", frame) }
            })))
        }
        selected.copy().forEach { CanvasCamera.place(it) }
        canvasGestures.requestConnectionGroupRebuild()
        BoxLayout.dragging = false
        BoxLayout.noteDropped(selected)
    }

    interactable.on("dragstart") { event ->
        BoxLayout.dragging = true
        if (pendingShiftToggleBox != null) {
            pendingShiftToggleHadDrag = true
        }
        CanvasCamera.beginBoxDrag(selected.copy())
        selected.copy().forEach {
            it.asDynamic().originalMouseLocation = listOf(event.clientX, event.clientY)
            it.asDynamic().originalFramePosition = listOf(it.asDynamic().data_x, it.asDynamic().data_y)
        }
    }

    interactable.on("down") { event ->
        pendingShiftToggleBox = null
        pendingShiftToggleHadDrag = false


        val originalTarget = event.target as? Element
        val outputArea = originalTarget?.closest(".outputArea")
        if (originalTarget?.closest(".text-frame-editor, .text-frame-controls, .text-frame-settings, .text-frame-conflict, .text-frame-overflow, .text-frame-preview a") != null) return@on
        val insideOutputArea = outputArea != null
        val clickedBox = originalTarget?.closest(".box")
        // Output controls (including their SVG tracks) must not select their host or
        // bring Monaco over the interaction. A real nested box still selects normally.
        if (outputArea != null && (clickedBox == null || clickedBox.asDynamic().uid == undefined || !outputArea.contains(clickedBox))) return@on

        val target: dynamic = reorient(event.target)
        if (event.altKey) {
            val uid = target.uid as? String ?: return@on
            val stamp = (event.timeStamp as? Double) ?: js("Date.now()") as Double
            val continueRequested = (event.shiftKey as? Boolean) == true
            if (target.box_kind == "text-frame") {
                requestCustomMarkingMenu(uid, event.x as Double, event.y as Double, event)
                return@on
            }

            // Shift+Alt+Click: custom marking menu
            if (continueRequested) {
                if (uid == lastAltDownUid && kotlin.math.abs(stamp - lastAltDownStamp) < 30.0) {
                    return@on
                }
                lastAltDownUid = uid
                lastAltDownStamp = stamp
                if (!target.classList.contains("box")) return@on
                requestCustomMarkingMenu(uid, event.x as Double, event.y as Double, event)
                return@on
            }

            if (uid == lastAltDownUid && kotlin.math.abs(stamp - lastAltDownStamp) < 30.0) {
                return@on
            }
            lastAltDownUid = uid
            lastAltDownStamp = stamp

            // Allow nested boxes to be launched even when they are inside an output area
            if (insideOutputArea && target?.classList?.contains("box") != true) {
                return@on
            }
            // Ignore clicks on nested container backgrounds (non-box elements inside nested output)
            if (!target.classList.contains("box")) return@on

            var already = false
            if (target.classList.contains("running")) {
                notify(" <i>${target.name}</i> is already running", "launch")
                already = true
            } else {
                if (continueRequested) {
                    notify("continuing <i>${target.name}</i>", "launch")
                    continueAll(target.uid, target["code"])
                } else {
                    notify("launched <i>${target.name}</i>", "launch")
                    launchAll(target.uid, target["code"])
                }
                already = false
            }

            val menus = mutableListOf(
                json("text" to "stop", "callback" to {
                    notify("<i>${target.name}</i> stopped", "launch")
                    stopBox(target.uid)
                }, "radius" to 1.0, "angle" to 0.0)
            )

            if (!already) {
                menus.add(json("text" to "continue", "callback" to {
                    notify("continuing <i>${target.name}</i>", "launch")
                    continueAll(target.uid, target["code"])
                }, "radius" to 1.0, "angle" to 180.0))
            }

            // needs to be a default for stopBox to also be called when the menu is cancelled

            goMarkingMenu(event.x, event.y, menus.toTypedArray().asJsObject(), event, {
                // Cancelled marking menu: do not stop by default; explicit stop is via menu item.
            });

            originatingMouseDown = event

//            event.preventDefault();
//            event.stopPropagation();

            selected.copy().forEach {
                it.asDynamic().originalMouseLocation = listOf(event.clientX, event.clientY)
                it.asDynamic().originalFramePosition = listOf(it.asDynamic().data_x, it.asDynamic().data_y)
            }
        } else {

            originatingMouseDown = event

            selected.copy().forEach {
                it.asDynamic().originalMouseLocation = listOf(event.clientX, event.clientY)
                it.asDynamic().originalFramePosition = listOf(it.asDynamic().data_x, it.asDynamic().data_y)
            }

            if (event.metaKey) {
                // no-op
            } else if (event.shiftKey) {
                val boxEl = target as? HTMLElement
                if (boxEl != null) {
                    val uid = boxEl.unsafeCast<dynamic>().uid as? String
                    val stamp = (event.timeStamp as? Double) ?: js("Date.now()") as Double
                    if (uid != null && uid == lastShiftDownUid && kotlin.math.abs(stamp - lastShiftDownStamp) < 50.0) {
                        return@on
                    }
                    lastShiftDownUid = uid
                    lastShiftDownStamp = stamp

                    if (selected.contains(boxEl)) {
                        pendingShiftToggleBox = boxEl
                        pendingShiftToggleDownX = (event.clientX as? Number)?.toDouble() ?: 0.0
                        pendingShiftToggleDownY = (event.clientY as? Number)?.toDouble() ?: 0.0
                    } else {
                        selectBox(boxEl)
                    }
                }
            } else {
                selected.copy().forEach {
                    deselectBox(it)
                }
                selectBox(target)
            }
        }
    }

    interactable.draggable(json("ignoreFrom" to ".outputArea, .text-frame-editor, .text-frame-controls, .text-frame-settings, .text-frame-conflict, .text-frame-overflow, .text-frame-preview a", "onmove" to { event: dynamic ->
        if (event.altKey) {
        } else if (originatingMouseDown.altKey) {
        } else {
            bumpBackgroundVisibility()
            val pending = mutableListOf<Set_rect>()
            selected.forEach {
                event.target = reorient(it)
                if (event.target) {
                    moveHandler(event)?.let { next ->
                        applyFrameToBox(event.target as HTMLElement, next.value)
                        pending.add(next)
                    }
                }
            }
            if (pending.isNotEmpty()) {
                send(Message("set-rects").payload(Set_rects(pending)))
                canvasGestures.requestConnectionGroupRebuild()
            }
        }
    }))



    resizeHandler = { event: dynamic ->

        val target: dynamic = event.target

        // interact.js measures the scaled element in screen pixels; frames are world units.
        var x: Double = (target.data_x ?: 0.0) + (event.deltaRect.left as Double) / mainZoom
        var y: Double = (target.data_y ?: 0.0) + (event.deltaRect.top as Double) / mainZoom

        var w = (event.rect.width as Double) / mainZoom
        var h = (event.rect.height as Double) / mainZoom

        if (target.lock_w) w = target.data_w ?: 100.0
        if (target.lock_h) h = target.data_h ?: 100.0

        if (target.lock_x) x = target.data_x ?: 0.0
        if (target.lock_y) y = target.data_y ?: 0.0

        if (target.lock_w && !target.lock_x) {
            x += (event.deltaRect.right as Double) / mainZoom
        }
        if (target.lock_h && !target.lock_y) {
            y += (event.deltaRect.bottom as Double) / mainZoom
            // why was this here?
//            if (!target.lock_x)
//                x += event.delta.x as Double
        }

//        (target as HTMLElement).style.transform = "translate(${x}px, ${y}px)" // round-trip to server?
        // renable this for serverless

        // Apply snapping if Caps Lock, held Control or the palette toggle enables it
        val targetElement = target as HTMLElement
        val snappedRect = boxSnappingSystem.applySnappingForResize(
            targetElement,
            x,
            y,
            w,
            h,
            resizeLeft = event.edges.left == true,
            resizeRight = event.edges.right == true,
            resizeTop = event.edges.top == true,
            resizeBottom = event.edges.bottom == true
        )

        target.data_x = snappedRect.x
        target.data_y = snappedRect.y
        target.data_w = snappedRect.w
        target.data_h = snappedRect.h

//        target.style.width = w + "px"
//        target.style.height = h + "px"

        val uid = target.uid
        send(
            Message("set-rect").payload(
                Set_rect(
                    uid = uid, property = "frame", Rect(target.data_x, target.data_y, target.data_w, target.data_h)
                )
            )
        )

    }

    interactable.resizable(
        json(
            "edges" to json("top" to true, "bottom" to true, "left" to true, "right" to true),
            "invert" to "reposition"
        )
    ).on("resizemove") { event: dynamic ->

        if (resizeStartBoxTarget(event._interaction.downEvent.target) == null) {
            return@on
        }

        if (originatingMouseDown.altKey) {
        } else if (event.altKey) {
        } else {
            selected.forEach {
                event.target = reorient(it)
                if (event.target) resizeHandler(event)
            }
        }
    }.on("resizeend") { event: dynamic ->
        // Clear snap guides when resize ends
        boxSnappingSystem.clearSnapGuides()
    }

    interact(".doubleClickToEdit").on("doubletap") { event ->
        val t = event.target.unsafeCast<HTMLElement>()
        val box = t.parentElement!!.parentElement.unsafeCast<HTMLElement>()

        if (t.contentEditable != "true") {
            t.contentEditable = "true"

            fun fireChange() {
                box.unsafeCast<dynamic>().name = t.textContent
                val uid = box.unsafeCast<dynamic>().uid as String
                val wasAi4AutoNamed = box.asDynamic().ai4_auto_name == true
                send(
                    Message("set-string").payload(
                        Set_string(
                            uid = uid, property = "name", value = t.textContent ?: ""
                        )
                    )
                )
                if (wasAi4AutoNamed) {
                    applyAi4AutoNameStyle(box, false)
                }
            }

            t.onblur = {
                t.contentEditable = "false"
                fireChange()
                null
            }

            setTimeout({
                t.contentEditable = "true"
                val range = document.createRange();
                val selection = (window.unsafeCast<dynamic>()).getSelection()
                range.selectNodeContents(t);
                selection?.removeAllRanges();
                selection?.addRange(range);
                t.focus();
            }, 0);

            setTimeout({
                t.contentEditable = "true"
                val range = document.createRange();
                val selection = (window.unsafeCast<dynamic>()).getSelection()
                range.selectNodeContents(t);
                selection?.removeAllRanges();
                selection?.addRange(range);
                t.focus();
            }, 300);

            t.onkeydown = { event ->
                if (event.keyCode == 13) {
                    event.preventDefault()
                    t.blur()
                    fireChange()
                }
            }
        }
    }

    later({
        initMenuSupport()
        registerBuiltinCommands()
        initializeBookmarkSystem()
        afield.app.canvas.CanvasFlightClient.install()
        afield.app.canvas.StrokeLayer.install()
        initializeDrawingLayer()
        initializeDependencyLayer()
        registerCanvasZoomActions()
        registerLayersPanelAction()
        initializeDocumentSearch()
        hideMonaco()

        later({
            LoadingTracker.start()
            (document.getElementById("overlaycanvas") as HTMLElement).style.unsafeCast<dynamic>().backdropFilter = ""
        }, 100)

    }, 0)
    forever(::serviceEvents, 30)

    onSelectedChange.put("server") {
        val ids = selected.map { it.id }
        true
    }

    sendViewportsToServer()

    registerMouseBug()

    window.addEventListener("resize", {
        handleEditorOverlayViewportResize()
        canvasGestures.rebuildConnectionGroup()
        repositionSlideNoteOverlayIfVisible()
        if (spatialNavActive) {
            refreshSpatialNavTargets()
        }
    })
    window.addEventListener("scroll", {
        repositionSlideNoteOverlayIfVisible()
        if (spatialNavActive) {
            refreshSpatialNavTargets()
        }
    })
}


// Exported to allow documentation iframe API to stop boxes programmatically
// Uses ExperimentalJsExport to make this Kotlin function directly callable from JavaScript
@OptIn(ExperimentalJsExport::class)
@JsExport
fun stopBox(uid: String) {
    send(Message("stop-box").payload(Stop_box(uid = uid)))

}

var retired = mutableSetOf<String>()

@OptIn(ExperimentalUuidApi::class)
fun TagConsumer<HTMLElement>.createBox(
    name: String, frame: Rect, uid: String = Uuid.random().toString(), sendInitialSync: Boolean = true
): HTMLElement {
    lateinit var oa: HTMLElement
    val d1 = div(classes = "box offline") {
        style = CssBuilder().apply {
            position = Position.absolute
            color = Color("var(--field-box-fg)")
            borderRadius = 5.px
            backdropFilter = "var(--field-box-backdrop)"
            border = Border(1.px, BorderStyle.solid, rgb(255, 255, 255, 0.0))
            backgroundColor = Color("var(--field-box-bg)")
            display = Display.flex
            flexDirection = FlexDirection.row
            flexWrap = FlexWrap.wrap
            justifyContent = JustifyContent.center
            alignItems = Align.center
            width = frame.w.px
            height = frame.h.px
            visible = frame.w > 0 || frame.h > 0
        }.toString()
        div(classes = "box-title-stack") {
            span(classes = "doubleClickToEdit") {
                +name
            }
        }
        div(classes = "statusArea") {
            div(classes = "tooltiptext") {
                +""
            }
        }
        div(classes = "outputArea") {
            style = CssBuilder().apply {
//                padding = Padding(5.px)
                position = Position.absolute
                left = 0.px;
                top = LinearDimension("calc( 100% + 5px )");
//                right = 0.px;
//                borderRadius = 5.px;
//                background = "rgba(0,0,0,0.5)";
                userSelect = UserSelect.none;
                overflow = Overflow.visible;
                visibility = Visibility.hidden;
                height = 0.px;
                width = 0.px;
            }.toString()
            div(classes = "disclosure-group") {
            }
        }
        // Lets a press just outside the box (on its border ring) start interact.js's edge resize.
        div(classes = "box-resize-halo") {}
    }
    d1.style.transform = "translate(${frame.x}px, ${frame.y}px)"
    d1.asDynamic().offline = true

    val d1d = d1.unsafeCast<dynamic>()
    d1d.data_x = frame.x
    d1d.data_y = frame.y
    d1d.data_w = frame.w
    d1d.data_h = frame.h
    d1d.uid = uid
    d1d.name = name
    d1d.ai4_auto_name = false
    d1d.server_visible = true

    oa = d1.getElementsByClassName("outputArea").asList()[0] as HTMLElement
    BoxLayout.watch(d1)
    applyBoxVisibilityImmediate(d1)
    if (!sendInitialSync) {
        animateOfflineBoxArrival(d1)
    }

    if (sendInitialSync) {
        send(
            Message("set-string").payload(
                Set_string(
                    uid = uid, property = "name", value = name
                )
            )
        )

        send(
            Message("set-rect").payload(
                Set_rect(
                    uid = uid, property = "frame", value = frame
                )
            )
        )
    }
    updateEmptyDocumentWelcome()
    return d1
}

fun later(f: () -> Unit, delay_ms: Int = 100) {
    setTimeout({
        f()
    }, delay_ms)
}

fun reorient(it: dynamic): dynamic {
    if (it == null) return null
    if (it.unsafeCast<HTMLElement>().hasClass("box")) return it
    return it.unsafeCast<HTMLElement>().parentElement?.let { parent ->
        reorient(parent)
    }
}

private fun resizeStartBoxTarget(it: dynamic): HTMLElement? {
    val target = it as? HTMLElement ?: return null
    val box = target.closest(".box") as? HTMLElement ?: return null
    val outputArea = target.closest(".outputArea") as? HTMLElement
    if (outputArea != null && !outputArea.contains(box)) return null
    return box
}


fun <E> MutableSet<E>.copy() = HashSet<E>(this)

/** A `go { }` that finishes this quickly never shows the badge, so ordinary runs do not flicker. */
private const val GO_JOBS_BADGE_DELAY_MS = 250

/**
 * The "semi-launched" badge: a small striped square in the box's upper-right corner, holding the
 * number of its `go { }` blocks still running ([GoJobs]). Stopping the box cancels them.
 */
private fun setGoJobsBadge(uid: String, count: Int, strands: List<String>) {
    val box = document.body!!.getElementsByClassName("box").asList()
        .firstOrNull { it.unsafeCast<dynamic>().uid == uid } as? HTMLElement ?: return
    val state = box.asDynamic()
    // The strands that still have go jobs keep their launch's margin marker on (bootstrapMonaco.js
    // setBoxRunning); one whose last job just ended is turned off here.
    val previous = (state.goJobStrandList as? Set<String>) ?: emptySet()
    val now = strands.toSet()
    state.goJobStrands = js("new Set()")
    now.forEach { state.goJobStrands.add(it) }
    val setMarker = window.asDynamic().setStatusForExecutionMarker
    if (setMarker != null) {
        now.forEach { setMarker(it, true, "go") }
        (previous - now).forEach { setMarker(it, false, "go") }
    }
    state.goJobStrandList = now
    state.goJobCount = count
    val existing = box.querySelector(":scope > .go-jobs-badge") as? HTMLElement
    if (count <= 0) {
        existing?.remove()
        if (existing != null) canvasGestures.requestConnectionGroupRebuild(translationOnly = true)
        return
    }
    if (existing != null) {
        (existing.firstElementChild as? HTMLElement)?.textContent = count.toString()
        return
    }
    if (state.goJobsBadgePending == true) return
    state.goJobsBadgePending = true
    window.setTimeout({
        state.goJobsBadgePending = false
        val now = (state.goJobCount as? Int) ?: 0
        if (now > 0 && box.querySelector(":scope > .go-jobs-badge") == null) {
            val badge = document.createElement("div") as HTMLElement
            badge.classList.add("go-jobs-badge")
            val number = document.createElement("span") as HTMLElement
            number.textContent = now.toString()
            badge.appendChild(number)
            box.appendChild(badge)
            canvasGestures.requestConnectionGroupRebuild(translationOnly = true)
        }
    }, GO_JOBS_BADGE_DELAY_MS)
}

/**
 * Show a box's `tint` (Box.tint on the JVM): a CSS colour washed over the box with a bright edge, or
 * none for a blank value. The look is `.box.tinted` in field.css.
 */
fun applyBoxTint(box: HTMLElement, value: String?) {
    if (value.isNullOrBlank()) {
        box.classList.remove("tinted")
        box.style.removeProperty("--box-tint")
    } else {
        box.style.setProperty("--box-tint", value)
        box.classList.add("tinted")
    }
}

/**
 * Record a box's `parentHint` (Box.parentHint on the JVM) and redraw every hint. The look is
 * `.box-parent-hint` in field.css.
 */
fun applyParentHint(box: HTMLElement, value: String?) {
    box.asDynamic().box_parentHint = value ?: ""
    refreshParentHints()
}

/**
 * Show each box's `parentHint` above it while no box but the document root lists it as a child,
 * and remove it otherwise. A deleted box is no parent. Called when a hint arrives and after every
 * topology change; it reads only what the canvas already holds, so it is cheap when no box has one.
 */
fun refreshParentHints() {
    val all = document.getElementsByClassName("box").asList().mapNotNull { it as? HTMLElement }
    val hinted = all.filter { !(it.asDynamic().box_parentHint as? String).isNullOrBlank() }
    if (hinted.isEmpty()) {
        document.querySelectorAll(".box > .box-parent-hint").asList().forEach { (it as? HTMLElement)?.remove() }
        return
    }
    val parented = HashSet<String>()
    for (b in all) {
        val uid = b.asDynamic().uid as? String ?: continue
        if (uid == "root" || uid in retired || b.classList.contains("tombstoned")) continue
        (b.asDynamic().box_children as? Array<String>)?.forEach { parented += it }
    }
    for (b in all) {
        val hint = b.asDynamic().box_parentHint as? String
        val existing = b.querySelector(":scope > .box-parent-hint") as? HTMLElement
        if (hint.isNullOrBlank() || (b.asDynamic().uid as? String) in parented) {
            existing?.remove()
            continue
        }
        val note = existing ?: (document.createElement("div") as HTMLElement).also {
            it.classList.add("box-parent-hint")
            b.appendChild(it)
        }
        if (note.textContent != hint) note.textContent = hint
    }
}

/** Fit a text frame to its formatted text and make room in the same column. */
@OptIn(ExperimentalJsExport::class)
@JsExport
fun growTextFrame(uid: String, height: Double, reflow: Boolean = true) {
    val box = findBoxByUid(uid) ?: return
    if (box.asDynamic().box_kind != "text-frame" || !height.isFinite() || height <= 0) return
    fun frameOf(element: HTMLElement): Rect {
        val d = element.asDynamic()
        return Rect((d.data_x as Number).toDouble(), (d.data_y as Number).toDouble(),
            (d.data_w as Number).toDouble(), (d.data_h as Number).toDouble())
    }
    val previous = frameOf(box)
    if (kotlin.math.abs(height - previous.h) <= 1.0) return
    val frame = Rect(previous.x, previous.y, previous.w, height)
    val moves = mutableListOf(box to frame)
    if (reflow) {
        data class Placement(val before: Rect, val after: Rect)
        val context = box.asDynamic().box_nestedIn as? String
        val items = document.getElementsByClassName("text-frame-box").asList().mapNotNull { it as? HTMLElement }
            .filter { isBoxVisible(it) && (it.asDynamic().box_nestedIn as? String) == context }
            .map { it to frameOf(it) }.sortedWith(compareBy({ it.second.y }, { it.second.x }, { it.first.asDynamic().uid as String }))
        val done = mutableListOf<Placement>()
        fun overlapsX(a: Rect, b: Rect) = a.x < b.right && b.x < a.right
        for ((other, old) in items) {
            if (other == box) { done += Placement(previous, frame); continue }
            var y = old.y
            if (old.y > previous.y + 1.0) {
                // Use original positions, so several paths through a column never pull a frame twice.
                for (placed in done) {
                    val delta = placed.after.bottom - placed.before.bottom
                    if (delta < -1 && old.y >= placed.before.bottom - 1 && overlapsX(old, placed.after)) {
                        y = min(y, old.y + delta)
                    }
                }
                val affected = y < old.y || done.any { placed ->
                    placed.after.bottom > placed.before.bottom + 1 && overlapsX(old, placed.after) &&
                        y < placed.after.bottom && y + old.h > min(placed.before.y, placed.after.y)
                }
                if (affected) {
                    // Bottom order makes every step clear all earlier obstacles, including adjacent columns.
                    for (placed in done.sortedBy { it.after.bottom }) {
                        val top = if (placed.after.bottom > placed.before.bottom + 1) min(placed.before.y, placed.after.y) else placed.after.y
                        if (overlapsX(old, placed.after) && y < placed.after.bottom && y + old.h > top) {
                            y = placed.after.bottom + 32.0
                        }
                    }
                    if (height < previous.h) y = min(y, old.y)
                }
            }
            val next = Rect(old.x, y, old.w, old.h)
            done += Placement(old, next)
            if (kotlin.math.abs(y - old.y) > 1) moves += other to next
        }
    }
    moves.forEach { (element, next) -> applyFrameToBox(element, next) }
    send(Message("set-rects").payload(Set_rects(moves.map { (element, next) ->
        Set_rect(element.asDynamic().uid as String, "frame", next)
    })))
    canvasGestures.requestConnectionGroupRebuild()
}

/** Publish a canvas edit to editor peers immediately, before the next Monaco polling tick. */
@OptIn(ExperimentalJsExport::class)
@JsExport
fun setTextFrameContents(uid: String, value: String, textRunClipboard: dynamic = null) {
    val box = findBoxByUid(uid) ?: return
    if (box.asDynamic().box_kind != "text-frame") return
    box.asDynamic().contents = value
    afield.app.editor.notifyCanvasTextFrameContents(uid, value)
    notifyEmbeddedEditorOfRemoteUpdate(uid, "contents", value)
    val edit = json("uid" to uid, "property" to "contents", "value" to value)
    if (textRunClipboard != null) edit["textRunClipboard"] = textRunClipboard
    afield.app.protocol.send("set-string", edit)
}
