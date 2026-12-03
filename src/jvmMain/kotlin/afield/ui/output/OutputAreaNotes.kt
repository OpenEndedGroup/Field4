package afield.ui.output

import afield.app.protocol.ControllerControl
import afield.app.server.SessionInformation
import afield.document.graph.Box

/**
 * What an output area tells the AI agent about itself: one sentence, written when a turn starts, so
 * it says what the panel holds *now* — the page a person browsed to, where a slider was dragged.
 *
 * A panel is described by the code that made it: [web] describes its page, [controlGroup] and
 * [slider] their controls. The agent gets the sentences of every described panel in the document at
 * the start of each turn (`afield.ai.conversation.outputAreaContext`), and in place of the panel's raw
 * HTML when a tool reports what a box displayed.
 *
 * [tools] names the agent tools that read or act on the panel, each a tool name optionally followed by
 * a few words on what to use it for (`"InspectGeometryViewRequest (sectionLoops reads the cut)"`); a turn
 * that is not offered one does not hear of it. [code] is a Kotlin expression, run in the box with `EvaluateKotlinExpressionRequest`,
 * that acts on the panel where no tool does.
 */
data class OutputAreaNote(val text: String, val tools: List<String> = emptyList(), val code: String = "")

/**
 * Describe this box's panel in [channel] to the agent with [note], computed each time it is asked,
 * while the panel's HTML still contains [signature]. A later display into the channel without it
 * retires the note.
 */
internal fun Box.describeOutputArea(channel: String, signature: String, note: () -> OutputAreaNote?) =
    output.retainedAreas.describe(channel, signature, note)

/** Every described panel of [box] showing now, by channel; a note that throws or says nothing is left out. */
internal fun outputAreaNotes(box: Box): List<Pair<String, OutputAreaNote>> =
    box.output.retainedAreas.notes().mapNotNull { (channel, note) ->
        runCatching { note() }.getOrNull()?.takeIf { it.text.isNotBlank() }?.let { channel to it }
    }

/** The note of a [web] page: the address and title it shows now, which the person may have browsed to. */
internal fun webPageNote(document: SessionInformation, box: Box, channel: String, firstUrl: String, profile: String?): OutputAreaNote {
    val (url, title) = WebHistoryWriter.current(document, box.id, channel) ?: (firstUrl to "")
    val quotedChannel = kotlinString(channel)
    return OutputAreaNote(
        "a web page at $url" + (if (title.isNotBlank()) " — \"${title.take(120)}\"" else "") +
            (if (profile != null) ", profile '$profile'" else "") +
            (if (!sameAddress(url, firstUrl)) " (the code opened $firstUrl; the person browsed on)" else ""),
        tools = listOf("ReadWebPageRequest", "ViewBoxOutputRequest"),
        code = "outputIframe($quotedChannel).navigate(\"https://…\")",
    )
}

/** The note of a [controlGroup]: each control's label and value now, sliders with their range. */
internal fun controlGroupNote(box: Box, channel: String): OutputAreaNote? {
    val controls = controllerControlsIn(box, channel)
    if (controls.isEmpty()) return null
    val shown = controls.take(MAX_CONTROLS_NOTED).joinToString(", ", transform = ::controlPhrase)
    val more = (controls.size - MAX_CONTROLS_NOTED).takeIf { it > 0 }?.let { ", and $it more" }.orEmpty()
    val example = controls.firstOrNull { it.type == "slider" }?.let { "setControl(${kotlinString(it.label)}, ${it.max}${channelArgument(channel)})" }
        ?: controls.firstOrNull { it.type == "checkbox" }?.let { "setControl(${kotlinString(it.label)}, true${channelArgument(channel)})" }
    return OutputAreaNote("controls: $shown$more", code = example.orEmpty())
}

/** The note of a standalone [slider]: its label, range and the value it was last moved to. */
internal fun standaloneSliderNote(label: String, min: Double, max: Double, value: Double) =
    OutputAreaNote("a slider '$label' at ${formatControl(value)} (${formatControl(min)} to ${formatControl(max)}); " +
        "it is not in a controlGroup, so only a person or a change to its code moves it")

/** Whether two addresses name the same page; a browser adds the `/` that `https://github.com` lacks. */
internal fun sameAddress(a: String, b: String) = a.trimEnd('/') == b.trimEnd('/')

private const val MAX_CONTROLS_NOTED = 12

private fun controlPhrase(c: ControllerControl): String = "'${c.label}' " + when (c.type) {
    "slider" -> "${c.value?.let(::formatControl) ?: "?"} (${formatControl(c.min)} to ${formatControl(c.max)})"
    "checkbox" -> if (c.checked == true) "on" else "off"
    "vec2" -> "(${c.x?.let(::formatControl) ?: "?"}, ${c.y?.let(::formatControl) ?: "?"})"
    "color" -> "rgba(${listOf(c.r, c.g, c.b, c.a).joinToString { it?.let(::formatControl) ?: "?" }})"
    "button" -> "(a button)"
    else -> c.text?.let { "\"${it.take(60)}\"" } ?: "(${c.type})"
}

private fun formatControl(v: Double): String =
    if (v == Math.rint(v) && kotlin.math.abs(v) < 1e9) v.toLong().toString()
    else "%.4g".format(java.util.Locale.ROOT, v).let { if ('e' in it) it else it.trimEnd('0').trimEnd('.') }

private fun channelArgument(channel: String) = if (channel == "controls") "" else ", channel = ${kotlinString(channel)}"

private fun kotlinString(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
