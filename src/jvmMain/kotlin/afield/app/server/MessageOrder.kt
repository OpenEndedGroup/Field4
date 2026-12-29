package afield.app.server

import afield.app.commands.Action
import afield.app.protocol.Message
import afield.app.protocol.Notify
import afield.document.graph.Box
import afield.document.graph.gather
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.util.concurrent.atomic.AtomicBoolean
import afield.ui.escapeHtmlText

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

    /** Stops a box: a launch of it that is still waiting never starts, and one that has begun is waited for, but only for a moment. */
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
        "line-heat-watch", "shader-line-pixels", "report-command-inventory", "presentation-shown", "slideshow-command", "webrtc-sink-status",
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
        "kotlin-diagnostics", "mojo-diagnostics", "mojo-hover", "mojo-signature", "mojo-definition",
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

/** The runs that leave something going, which a stop that overtakes them withdraws. The others end by themselves. */
private val LAUNCHES = setOf("launch-all", "launch-batch", "launch-fragment", "continue-all")

/** The [MessageOrder.Latest] messages that only say what the page shows now. The others can be commands, such as "next slide". */
private val VIEWS = setOf("set-viewport", "set-viewports", "lines-view")

/** How long a stop waits for a run ahead of it. A stop that seems to do nothing is worse than one out of order. */
private const val STOP_WAIT_MILLIS = 250L

/** Where [message] stands among the messages of its socket, or null when it needs no place and can run at once. */
internal fun messagePlace(message: Message): LanePlace? {
    val payload = message.payload as? JsonObject
    // A name without a handler of its own is a reply the server is waiting for (`sendWithReply`): it never waits.
    return when (MESSAGE_ORDER[message.name] ?: MessageOrder.Free) {
        MessageOrder.Free -> null
        MessageOrder.Box -> LanePlace(
            boxesOf(message.name, payload).map { "$EVERY_BOX$it" }, after = listOf(DOCUMENT),
            values = valuesOf(message.name, payload),
            // Pasting a passage moves it, and doing that twice is not the same as doing it once.
            repeatable = payload?.get("textRunClipboard").let { it == null || it is JsonNull },
        )
        MessageOrder.Document -> LanePlace(listOf(DOCUMENT), after = listOf(EVERY_BOX, EVERY_RUN))
        MessageOrder.Run -> LanePlace(
            boxesOf(message.name, payload).map { "$EVERY_RUN$it" }, after = listOf(EVERY_BOX, DOCUMENT),
            launches = message.name in LAUNCHES,
        )
        MessageOrder.Stop -> LanePlace(
            boxesOf(message.name, payload).map { "$EVERY_RUN$it" }, atMostMillis = STOP_WAIT_MILLIS, stops = true,
        )
        MessageOrder.After -> LanePlace(emptyList(), after = listOf(EVERY_BOX, DOCUMENT))
        MessageOrder.Control -> LanePlace(listOf(CONTROLS))
        MessageOrder.Press -> LanePlace(listOf(CONTROLS), after = listOf(EVERY_BOX, DOCUMENT))
        MessageOrder.Drawing -> LanePlace(listOf("drawing:${payload?.text("sessionId")}"))
        MessageOrder.Latest -> LanePlace(
            listOf("latest:${message.name}"),
            values = if (message.name in VIEWS) listOf(message.name) else emptyList(), repeatable = true,
        )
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

/** The values a [MessageOrder.Box] message replaces whole, as `<uid>/<property>`; empty for one that merges into what is there. */
private fun valuesOf(name: String, payload: JsonObject?): List<String> {
    fun value(set: JsonObject?) = set?.text("uid")?.let { "$it/${set.text("property")}" }
    return when (name) {
        "set-rects" -> (payload?.get("values") as? JsonArray).orEmpty().mapNotNull { value(it as? JsonObject) }.distinct()
        "set-string", "set-rect", "agent-set-property" -> listOfNotNull(value(payload))
        else -> emptyList()
    }
}

/**
 * What is left of [message] at this [turn], and the payloads (`Execute`) of the launches in it that were stopped
 * while they waited. The message is null when nothing is left of it.
 */
internal fun partFor(turn: LaneTurn, message: Message): Pair<Message?, List<JsonElement>> {
    val payload = message.payload as? JsonObject ?: return message to emptyList()
    fun with(list: String, kept: List<JsonElement>) =
        if (kept.isEmpty()) null else message.copy(payload = JsonObject(payload + (list to JsonArray(kept))))
    if (turn.only != null && message.name == "set-rects") return with("values", (payload["values"] as? JsonArray).orEmpty().filter {
        val set = it as? JsonObject
        "${set?.text("uid")}/${set?.text("property")}" in turn.only
    }) to emptyList()
    if (turn.stopped.isEmpty()) return message to emptyList()
    if (message.name != "launch-batch") return null to listOf(payload)
    val (out, left) = (payload["executions"] as? JsonArray).orEmpty().partition { "$EVERY_RUN${(it as? JsonObject)?.text("uid")}" in turn.stopped }
    return with("executions", left) to out
}

/** [message] for a log line: its name, the action or property, and its boxes. Never a value. */
internal fun described(message: Message): String {
    val payload = message.payload as? JsonObject
    val selection = (payload?.get("uid_currentSelection") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    val boxes = (boxesOf(message.name, payload) + selection).distinct()
    val shown = boxes.take(3).joinToString(", ") + if (boxes.size > 3) " and ${boxes.size - 3} more" else ""
    return listOfNotNull(message.name, payload?.text("uid_action") ?: payload?.text("property"), shown.takeIf { boxes.isNotEmpty() }?.let { "(box $it)" })
        .joinToString(" ")
}

/**
 * [message] for the person looking at the page, starting a sentence: "Action 'Tidy' on 'Sketch'".
 *
 * @param boxes the boxes of its document by id
 */
internal fun describedPlainly(message: Message, boxes: Map<String, Box>): String {
    val payload = message.payload as? JsonObject
    val selection = (payload?.get("uid_currentSelection") as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
    val uids = (boxesOf(message.name, payload) + selection).distinct()
    val names = uids.map { boxes[it]?.name.orEmpty().ifBlank { "a box" } }
    val named = names.take(2).joinToString(", ") { if (it == "a box") it else "'$it'" } + if (names.size > 2) " and ${names.size - 2} more" else ""
    return when (MESSAGE_ORDER[message.name]) {
        MessageOrder.Run -> (if (message.name.startsWith("execute")) "Running " else "Launching ") + named
        MessageOrder.Stop -> "Stopping $named"
        MessageOrder.Box -> payload?.text("property").let { if (it == null || it == "frame") "Moving $named" else "The edit to '$it' of $named" }
        else -> {
            val id = payload?.text("uid_action") ?: return "'${message.name}'" + if (names.isEmpty()) "" else " on $named"
            val custom = uids.firstNotNullOfOrNull { uid -> boxes[uid]?.gather<MutableMap<String, Action>>("actions")?.get(id)?.desc?.ifBlank { null } }
            "Action '${custom ?: id.removePrefix("-")}'" + if (names.isEmpty()) "" else " on $named"
        }
    }
}

/**
 * The notification for [stall]. It has a slot of its own in the page, so the message that it is over replaces
 * the one that it began, `<<timeago>>` keeps counting without anything more being sent, and `notify-ongoing` keeps later
 * notifications from pushing it out while the handler is still running.
 */
internal fun stallNotice(stall: Stall): Notify {
    val what = escapeHtmlText(stall.message.plainly())
    val text = when (val ran = stall.endedAfter) {
        null -> "<b class='notify-ongoing'>Stalled</b> $what has been running since <<timeago:${stall.startedAt}>>. Field has stopped waiting for it, and later changes go ahead."
        else -> "$what finished after ${ran / 1000} s. It may have changed things you edited meanwhile."
    }
    return Notify(text, "stall-${stall.id}")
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
 *
 * Neither runs on the thread that reads the socket: a handler that blocks would stop every message with it.
 */
internal fun CoroutineScope.dispatchInOrder(
    lanes: EditLanes, place: LanePlace?, what: LaneMessage, dispatch: suspend CoroutineScope.(LaneTurn) -> Unit,
) {
    // [dispatch] never suspends, and sets this thread's session. These threads are shared with coroutines of
    // every kind, which must not find this page's session there afterwards.
    val guarded: suspend CoroutineScope.(LaneTurn) -> Unit = { turn ->
        val session = thisSession.get()
        val info = thisSessionInfo.get()
        try {
            dispatch(turn)
        } finally {
            if (session == null) thisSession.remove() else thisSession.set(session)
            if (info == null) thisSessionInfo.remove() else thisSessionInfo.set(info)
        }
    }
    if (place != null && place.lanes.isNotEmpty()) return lanes.submit(place, what, guarded)
    val turn = place?.let { lanes.turn(it, what) }
    val began = AtomicBoolean(false)
    launch(SocketThreads.requests) {
        turn?.invoke()
        began.set(true)
        guarded(LaneTurn())
    }.invokeOnCompletion { if (!began.get()) lanes.dropped(what) }
}
