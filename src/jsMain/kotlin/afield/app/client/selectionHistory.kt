package afield.app.client

import kotlinx.browser.window
import org.w3c.dom.events.MouseEvent

/**
 * A browser-style back/forward history of box selections.
 *
 * Every settled selection is pushed onto a stack; [back] and [forward] walk it and restore the
 * boxes together with the editor property that was showing (so going back to a shader box
 * reopens its `fragment`, not its `code`). Selecting something new after going back drops the
 * forward entries, as a browser does.
 *
 * A selection is recorded once it has stopped changing for [SETTLE_MS], because one click is
 * several `deselectBox`/`selectBox` calls and a marquee drag is dozens; only where you landed
 * belongs in the history. Clearing the selection records nothing, so Escape followed by back
 * returns to the boxes you just left. Entries whose boxes have since been deleted are skipped.
 */
internal object SelectionHistory {
    private const val SETTLE_MS = 300
    private const val LIMIT = 200

    private class Entry(val uids: List<String>, var property: String)

    private val entries = mutableListOf<Entry>()
    private var index = -1
    private var restoring = false
    private var pendingTimer: Int? = null

    /** Called from [selectionContextChanged] on every selection change. */
    fun noteChanged() {
        if (restoring) return
        pendingTimer?.let { window.clearTimeout(it) }
        pendingTimer = window.setTimeout({ pendingTimer = null; record() }, SETTLE_MS)
    }

    private fun currentUids(): List<String> = selected.mapNotNull { it.asDynamic().uid as? String }

    private fun record() {
        val uids = currentUids()
        if (uids.isEmpty()) return
        val top = entries.getOrNull(index)
        if (top != null && top.uids == uids) {
            top.property = selectedProperty
            return
        }
        while (entries.size > index + 1) entries.removeAt(entries.size - 1)
        entries.add(Entry(uids, selectedProperty))
        if (entries.size > LIMIT) entries.removeAt(0)
        index = entries.size - 1
    }

    /** Records a selection that is still settling, so stepping never skips the newest one. */
    private fun flush() {
        val timer = pendingTimer ?: return
        window.clearTimeout(timer)
        pendingTimer = null
        record()
    }

    fun back(): Boolean = step(-1)

    fun forward(): Boolean = step(1)

    private fun step(direction: Int): Boolean {
        flush()
        val current = currentUids()
        val here = entries.getOrNull(index)
        // Remember which property you were looking at, so coming forward again restores it.
        if (here != null && here.uids == current) here.property = selectedProperty
        // With nothing selected (or a selection that never settled), "back" means the last entry itself.
        var i = if (direction < 0 && here != null && here.uids != current) index else index + direction
        while (i in entries.indices) {
            val entry = entries[i]
            val boxes = entry.uids.mapNotNull(::findBoxByUid)
            val uids = boxes.mapNotNull { it.asDynamic().uid as? String }
            if (boxes.isNotEmpty() && uids != current) {
                index = i
                restoring = true
                try {
                    restoreSelection(boxes, entry.property)
                } finally {
                    restoring = false
                }
                ensureBoxVisibleForNavigation(boxes.first())
                return true
            }
            i += direction
        }
        return false
    }

    /** Where we are in the stack, for the backdoor and tests. */
    fun describe(): dynamic {
        val result: dynamic = js("({})")
        result.index = index
        result.entries = entries.map { it.uids.toTypedArray() }.toTypedArray()
        result.properties = entries.map { it.property }.toTypedArray()
        return result
    }

    /** Installs the window hooks the palette commands call, and the mouse back/forward buttons. */
    fun install() {
        val w = window.asDynamic()
        w.selectionHistoryBack = { back() }
        w.selectionHistoryForward = { forward() }
        w.selectionHistoryState = { describe() }
        // Mouse buttons 3 and 4 are "back" and "forward". Cancelling mouseup also stops Chromium
        // from treating them as page navigation, which would leave the document.
        window.addEventListener("mouseup", { raw ->
            val event = raw as MouseEvent
            val handled = when (event.button.toInt()) {
                3 -> { back(); true }
                4 -> { forward(); true }
                else -> false
            }
            if (handled) {
                event.preventDefault()
                event.stopPropagation()
            }
        }, true)
    }
}

