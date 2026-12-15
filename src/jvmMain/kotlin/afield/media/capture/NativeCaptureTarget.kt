package afield.media.capture

import afield.data.table.div
import afield.data.table.get
import afield.data.table.minus
import afield.data.table.plus
import afield.data.table.rem
import afield.data.table.times
import afield.document.graph.box
import afield.runtime.execution.plus
import afield.runtime.lifecycle.plus
import afield.runtime.lifecycle.rem

import afield.audio.synth.*
import afield.graphics.vulkan.*
import afield.media.stream.*
import afield.media.video.*
import afield.ui.output.templates.filter
internal data class NativeCaptureBox<W : Any>(val parents: List<String>, val windows: List<W>, val name: String = "")

internal class NativeCaptureTargetException(message: String) : IllegalArgumentException(message)

/**
 * The boxes that hold a live window, as `name [uid]: "title"`, for an error that has to tell the
 * caller where the windows are. A document often keeps its window on one box (say `window`) and has
 * other boxes find it by name rather than as a parent, so `--uid` of the box an agent is thinking
 * about finds nothing.
 */
private fun <W : Any> windowHolders(boxes: Map<String, NativeCaptureBox<W>>, title: (W) -> String): String {
    val holders = boxes.filterValues { it.windows.isNotEmpty() }.entries.take(8).map { (uid, box) ->
        val label = if (box.name.isBlank() || box.name == uid) uid else "${box.name} [$uid]"
        "$label: " + box.windows.distinct().joinToString { "\"${title(it)}\"" }
    }
    return if (holders.isEmpty()) "no box in this document holds a live native window"
    else "boxes holding one: " + holders.joinToString("; ") + ". Pass --uid of one of these, or --window with part of its title"
}

/** Resolve only within one document snapshot, preferring the target's nearest parent layer. */
internal fun <W : Any> resolveNativeCaptureTarget(
    boxes: Map<String, NativeCaptureBox<W>>,
    uid: String?,
    title: (W) -> String = { it.toString() },
): W {
    if (uid != null && uid !in boxes) {
        throw NativeCaptureTargetException("No box '$uid' in this document for native capture")
    }
    var layer = if (uid == null) boxes.keys.toSet() else setOf(uid)
    val seen = mutableSetOf<String>()
    while (layer.isNotEmpty()) {
        seen.addAll(layer)
        val windows = layer.flatMap { boxes[it]?.windows.orEmpty() }.distinct()
        if (windows.size == 1) return windows.single()
        if (windows.size > 1) {
            throw NativeCaptureTargetException(
                "Ambiguous native capture: ${windows.size} windows " +
                    (if (uid == null) "in this document; specify --uid or --window" else "at the nearest parent layer of '$uid'; target a renderer box explicitly") +
                    " (${windows.joinToString { "\"${title(it)}\"" }})"
            )
        }
        if (uid == null) break
        layer = layer.flatMap { boxes[it]?.parents.orEmpty() }.filter { it in boxes && it !in seen }.toSet()
    }
    error("No live native window in this document" + (uid?.let { " for box '$it' and its parents" } ?: "") +
        "; " + windowHolders(boxes, title) + ". If none is listed, open and start the renderer before capturing")
}

/**
 * The one live window in this document whose title contains [titlePart], ignoring case — how to name
 * a window by what the screen shows (`PSW Five · wall`) rather than by which box holds it.
 */
internal fun <W : Any> resolveNativeCaptureByTitle(
    boxes: Map<String, NativeCaptureBox<W>>,
    titlePart: String,
    title: (W) -> String,
): W {
    require(titlePart.isNotBlank()) { "Name part of the window's title" }
    val all = boxes.values.flatMap { it.windows }.distinct()
    val matches = all.filter { title(it).contains(titlePart, ignoreCase = true) }
    return when (matches.size) {
        1 -> matches.single()
        0 -> throw NativeCaptureTargetException(
            "No live native window in this document has \"$titlePart\" in its title; " +
                (if (all.isEmpty()) "no box in this document holds a live native window" else "open ones: " + all.joinToString { "\"${title(it)}\"" })
        )
        else -> throw NativeCaptureTargetException(
            "${matches.size} windows have \"$titlePart\" in their title (${matches.joinToString { "\"${title(it)}\"" }}); be more specific"
        )
    }
}
