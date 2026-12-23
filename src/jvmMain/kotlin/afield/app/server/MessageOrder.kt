package afield.app.server

import afield.app.protocol.Message
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/**
 * What a `/ws` message has to wait for before its handler runs. [MESSAGE_ORDER] gives every message name
 * one of these, [messagePlace] turns it into lanes and [EditLanes] keeps them.
 *
 * To choose for a new message, ask what goes wrong when it runs before the one sent just ahead of it, or
 * after the one sent just behind. The choices and their reasons are in `dev_docs/agents/WS_MESSAGE_ORDER.md`.
 *
 * @property ordered false for the messages nothing goes wrong with
 */
internal enum class MessageOrder(val ordered: Boolean = true) {
    /** Any order: replies and acknowledgements, and requests that carry all they need. These never wait. */
    Free(ordered = false),

    /** Changes the boxes it names: after earlier messages to the same boxes, and after a [Document] change. */
    Box,

    /** Changes any box or the graph (connect, delete, switch layer): after every edit and run, before all later ones. */
    Document,

    /** Runs a box, which may read any other: after every edit, and after earlier runs of the same box. */
    Run,

    /** Stops a box: after a run of it that is already waiting, but only for a moment. */
    Stop,

    /** Reads the document, or takes a long time over it: sees every edit sent before it, and nothing waits for it. */
    After,

    /** A control's value, or a press: one at a time over the whole socket, in the order the hand made them. */
    Control,

    /** A [Control] that acts on what was typed just before it: after every edit too. */
    Press,

    /** A stroke or a drag on one editable drawing: in order for that drawing. */
    Drawing,

    /** Its newest value replaces the last (a viewport, a selection): in order among messages of the same name. */
    Latest,
}

/** The order of every message name with a handler. `ServerSurfaceLedgerTest` fails for a name that is not here. */
internal val MESSAGE_ORDER: Map<String, MessageOrder> = buildMap {
    fun put(order: MessageOrder, vararg names: String) = names.forEach { name ->
        check(put(name, order) == null) { "$name has two orders" }
    }
    put(
        MessageOrder.Box,
        "set-string", "set-rect", "set-rects", "agent-set-property", "provisional-record-accepted-value",
        "notation-scene", "notation-anchor-selection", // the drawing is a property of the root box
    )
    put(
        MessageOrder.Document,
        "perform-action", "set-visible-layers", "set-active-layer",
        "restore-history-version", "cherry-pick-history-version", "ai-chat-rewind-world",
        // These wait for the Runloop, so they are here, where waiting for them is bounded, and not in the box's lane.
        "provisional-accept", "provisional-reject", "provisional-accept-all", "provisional-reject-all",
    )
    put(
        MessageOrder.Run,
        "execute-all", "execute-fragment", "execute-symbol", "launch-all", "launch-batch", "launch-fragment", "continue-all",
    )
    put(MessageOrder.Stop, "stop-box", "stop-all")
    put(
        MessageOrder.After,
        // What they make has an id the page learns from the reply, so no later message can name it yet.
        "paste-boxes", "insert-template", "import-ipynb", "import-metadata-edn", "import-metadata-edn-nested",
        "create-file-proxy-box", "agent-create-box",
        "copy-boxes", "export-document", "export-web-document", "export-ipynb", "save-as-template",
        "get-all-layers", "nest-list-request", "custom-marking-request", "arrange-by-presentation", "document-guide",
        "ai-assist", "ai-chat-command", "ai-chat-history", "ai-chat-screenshot", "ai-chat-suggest", "ai-garden",
        "ai-state-tree", "ai-text-frame-suggest", "chat_input",
        "blame-history-line", "diff-history-version", "history-box-story", "history-line-churn", "history-property-version",
        "history-selection-versions", "name-history-version", "search-history-versions", "store-history-screenshot",
        "macro-transcript-command", "dependency-graph",
        "agent-snapshot", "agent-get-property", "agent-save-document", "agent-lifecycle-census", "agent-why",
        "agent-task", "agent-eval", "agent-ai-tool-call", "agent-ai-tools-list", "agent-ensure-graphics-context",
        "agent-dispose-graphics-context", "agent-box-screenshot", "agent-window-screenshot", "agent-box-video",
        "agent-window-video", "agent-canvas-flight", "agent-film-page", "agent-native-window-record",
        "agent-native-window-screenshot", "agent-wait-frames",
    )
    put(
        MessageOrder.Control,
        "slider-update", "vec2-update", "checkbox-update", "string-update", "color-update", "array-update",
        "lines-drag", "file-upload-update",
        "fline-hover", // leaving one mark and entering the next arrive together
    )
    put(MessageOrder.Press, "button-update", "output-request", "text-frame-review")
    put(
        MessageOrder.Drawing,
        "fline-edit-begin-line", "fline-edit-append-line", "fline-edit-end-line", "fline-edit-add-line",
        "fline-edit-clear", "fline-edit-translate", "fline-edit-commit",
    )
    put(
        MessageOrder.Latest,
        "set-viewport", "set-viewports", "lines-view", "controller-selection", "shared-ui-intent", "notation-selection",
        "line-heat-watch", "report-command-inventory", "presentation-shown", "slideshow-command", "webrtc-sink-status",
        "webrtc-publishers-pick", "web-profile-event", "agent-playwright-input",
    )
    put(
        MessageOrder.Free,
        // Opening a socket's document. The page sends nothing else until it is answered.
        "hello", "initialize", "hello_chat", "agent-open-document", "agent-open-playwright", "agent-open-editor",
        // Has to get through whatever else is waiting.
        "interrupt-box", "output-ack", "stroke-layer-ack", "electron-rtt-release", "ai-chat-context",
        // Answers to something the server asked; the asker may be holding a lane.
        "live-output-iframe-ready", "live-output-iframe-reply", "arrange-boxes-result",
        // The request carries the text and position it asks about, or a number the page compares.
        "complete", "complete-kotlin-ai", "resolve-completion", "resolve-source", "completion-interaction",
        "symbol-context", "glsl-context", "stacksl-regions", "line-note", "file-complete",
        "mojo-diagnostics", "mojo-hover", "mojo-signature", "mojo-definition",
        // Asks for something no message of this socket changes, or whose callback runs on its own anyway.
        "request-templates", "list-history-versions", "history-rail-line-stats", "transcript-line-activity",
        "replay-output-areas", "box-cost", "coroutine-profile", "debug-probe", "debug-source-probe", "memory-eval",
        "agent-run-jvm-main", "ai-transcribe", "ai-transcribe-warm", "ai4-memory-dream", "chat_history", "docs_search_input",
        "load-chat-messages", "post-chat-message", "open-user-mcp-config", "reload-user-keybindings",
        "electron-rtt-subscribe", "webrtc-publishers-subscribe", "webrtc-aaaframe-signed-in",
        "fline-click", "custom-marking-fire",
    )
}

private const val DOCUMENT = "document"
private const val CONTROLS = "controls"
private const val EVERY_BOX = "box:"
private const val EVERY_RUN = "run:"

/** How long a stop waits for a run ahead of it. A stop that seems to do nothing is worse than one out of order. */
private const val STOP_WAIT_MILLIS = 250L

/** Where [message] stands among the messages of its socket, or null when it needs no place and can run at once. */
internal fun messagePlace(message: Message): LanePlace? {
    val payload = message.payload as? JsonObject
    // A name without a handler of its own is a reply the server is waiting for (`sendWithReply`): it never waits.
    return when (MESSAGE_ORDER[message.name] ?: MessageOrder.Free) {
        MessageOrder.Free -> null
        MessageOrder.Box -> LanePlace(boxesOf(message.name, payload).map { "$EVERY_BOX$it" }, after = listOf(DOCUMENT))
        MessageOrder.Document -> LanePlace(listOf(DOCUMENT), after = listOf(EVERY_BOX, EVERY_RUN))
        MessageOrder.Run -> LanePlace(boxesOf(message.name, payload).map { "$EVERY_RUN$it" }, after = listOf(EVERY_BOX, DOCUMENT))
        MessageOrder.Stop -> LanePlace(
            boxesOf(message.name, payload).map { "$EVERY_RUN$it" }, atMostMillis = STOP_WAIT_MILLIS,
        )
        MessageOrder.After -> LanePlace(emptyList(), after = listOf(EVERY_BOX, DOCUMENT))
        MessageOrder.Control -> LanePlace(listOf(CONTROLS))
        MessageOrder.Press -> LanePlace(listOf(CONTROLS), after = listOf(EVERY_BOX, DOCUMENT))
        MessageOrder.Drawing -> LanePlace(listOf("drawing:${payload?.text("sessionId")}"))
        MessageOrder.Latest -> LanePlace(listOf("latest:${message.name}"))
    }
}

private fun JsonObject.text(name: String): String? = (this[name] as? JsonPrimitive)?.contentOrNull

/** The boxes a [MessageOrder.Box], [MessageOrder.Run] or [MessageOrder.Stop] message names. */
private fun boxesOf(name: String, payload: JsonObject?): List<String> {
    fun each(list: JsonElement?) = (list as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.text("uid") }.distinct()
    return when (name) {
        "set-rects" -> each(payload?.get("values"))
        "launch-batch" -> each(payload?.get("executions"))
        "notation-scene", "notation-anchor-selection" -> listOf("root")
        else -> listOfNotNull(payload?.text("uid"))
    }
}

private val rawView = Regex(""""debug_uid"\s*:\s*"([^"]+)"""")
private val rawChannel = Regex(""""channel"\s*:\s*"([^"]+)"""")

/**
 * The place of a frame for `rawHandlers`: in order for the view that sent it, or for its channel when it
 * names no view, so keyframe edits, sheet edits and head poses land as they were sent. A frame that names
 * neither is one of RemoteJS's (`address`), whose callers block until the answer arrives: it never waits.
 */
internal fun rawPlace(text: String): LanePlace? {
    val key = rawView.find(text) ?: rawChannel.find(text) ?: return null
    return LanePlace(listOf("raw:${key.groupValues[1]}"))
}

/**
 * Runs [dispatch] at [place] among the messages of this socket. One that takes no place in a lane runs as a
 * child of the socket, after waiting for what [place] names, so a long request ends with its page.
 */
internal fun CoroutineScope.dispatchInOrder(lanes: EditLanes, place: LanePlace?, dispatch: suspend CoroutineScope.() -> Unit) {
    when {
        place == null -> launch(block = dispatch)
        place.lanes.isEmpty() -> {
            val turn = lanes.turn(place)
            launch {
                turn()
                dispatch()
            }
        }
        else -> lanes.submit(place) {
            // [dispatch] never suspends, and sets this thread's session. The lanes share their threads with
            // coroutines of every kind, which must not find this page's session there afterwards.
            val session = thisSession.get()
            val info = thisSessionInfo.get()
            try {
                dispatch()
            } finally {
                if (session == null) thisSession.remove() else thisSession.set(session)
                if (info == null) thisSessionInfo.remove() else thisSessionInfo.set(info)
            }
        }
    }
}
