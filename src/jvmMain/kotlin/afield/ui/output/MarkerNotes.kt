package afield.ui.output

import afield.document.graph.Box
import afield.document.graph.Marker

/**
 * What an editor marker tells the AI agent about itself, the editor-side twin of [describeOutputArea]:
 * a `__m("lfo").sparkline(v)` says how many samples it holds, the latest, the range and the trend; a
 * `patHighlight` which atom is sounding; a `bop` string which characters carry a glyph. The agent
 * cannot see the editor, and a decoration is only CSS, so each marker kind describes itself from the
 * state it draws from.
 *
 * A note is computed when a turn starts, by `afield.ai.conversation.outputAreaContext`, under the
 * line the marker sits on. It retires when its marker's `__m("…")` text leaves the code, when [note]
 * returns null (the kind's state was cleared), or when the same [key] is described again.
 */
internal fun Marker.describeMarker(key: String, note: () -> String?) {
    @Suppress("UNCHECKED_CAST")
    val notes = properties.computeIfAbsent(MARKER_NOTES) { java.util.concurrent.ConcurrentHashMap<String, () -> String?>() }
        as MutableMap<String, () -> String?>
    notes[key] = note
}

/** Every marker of [box] that describes itself now, as (`line N`, note), in line order. */
internal fun markerNotes(box: Box): List<Pair<String, OutputAreaNote>> =
    box.markers.values.toList().flatMap { marker ->
        @Suppress("UNCHECKED_CAST")
        val notes = (marker.properties[MARKER_NOTES] as? Map<String, () -> String?>)?.values?.toList().orEmpty()
        if (notes.isEmpty()) return@flatMap emptyList()
        val at = marker.locationInSource() ?: return@flatMap emptyList()
        notes.mapNotNull { runCatching(it).getOrNull()?.takeIf(String::isNotBlank) }
            .map { at.line to ("line ${at.line}" to OutputAreaNote("`__m(\"${marker.name}\")` $it")) }
    }.sortedBy { it.first }.map { it.second }

private const val MARKER_NOTES = "__agentNotes__"
