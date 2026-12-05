package afield.ui.output

import afield.app.protocol.put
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

import afield.app.protocol.Message
import afield.app.protocol.CLEAR_ALL_KEEPS
import afield.app.protocol.OutputControl
import afield.app.protocol.Set_output
import afield.app.protocol.payload
import afield.audio.synth.*
import afield.graphics.vulkan.*
import afield.media.stream.*
import afield.media.video.*

/**
 * The panels a live box has shown, kept so that a page attaching after the box ran still sees them.
 *
 * Every [DefaultOutput] holds one as `retainedAreas`: `display(...)` puts the rendered HTML in
 * under its channel name, `displayOpen` and `displayClose` record whether a panel was open, and
 * `snapshot` replays both as the `set-output` and `output-control` messages a client would have
 * received live. A client asks for them with `replay-output-areas` on attaching, which is also what
 * lets a capture run a box first and look at its output later.
 *
 * Only the latest HTML per channel is held, bounded at 128 channels and eight million characters
 * with the earliest channel dropped first, and none of it is written to disk.
 */

/** Latest rendered panels owned by a live box; never persisted or used to execute code. */
internal class OutputAreaReplay(private val maxCharacters: Int = 8_000_000) {
    private data class Panel(val html: String, var open: Boolean? = null)
    private val panels = linkedMapOf<String, Panel>()
    private val visibility = mutableMapOf<String, Boolean>()
    /** Each channel's [OutputAreaNote] source, and the text its panel must still contain for the note to hold. */
    private val notes = mutableMapOf<String, Pair<String, () -> OutputAreaNote?>>()

    @Synchronized fun put(channel: String, html: String) {
        val open = panels[channel]?.open ?: visibility[channel]
        panels[channel] = Panel(html, open)
        while (panels.values.sumOf { it.html.length.toLong() } > maxCharacters || panels.size > 128) {
            panels.remove(panels.keys.first())
        }
    }

    @Synchronized fun control(action: String, channel: String?, except: Collection<String> = emptyList()) {
        when (action) {
            "clear-all" -> {
                val kept = except.toSet() + CLEAR_ALL_KEEPS
                panels.keys.retainAll(kept); visibility.keys.retainAll(kept); notes.keys.retainAll(kept)
            }
            "clear" -> { panels.remove(channel); visibility.remove(channel); notes.remove(channel) }
            "open", "close" -> if (channel != null) {
                visibility[channel] = action == "open"
                panels[channel]?.open = action == "open"
            }
        }
    }

    /** Channels whose panel's HTML contains [text], in insertion order. */
    @Synchronized
    fun channelsContaining(text: String): List<String> = panels.filterValues { text in it.html }.keys.toList()

    /**
     * Let the panel in [channel] describe itself to the agent with [note], for as long as its HTML
     * contains [signature] (an id written into the panel). Whatever is displayed there next without
     * that signature retires the note by itself, whichever order the display and this call arrive in.
     */
    @Synchronized fun describe(channel: String, signature: String, note: () -> OutputAreaNote?) {
        require(signature.isNotBlank()) { "An output area note needs a signature from its panel's HTML" }
        notes[channel] = signature to note
    }

    /** The note sources of the panels showing now, by channel in panel order; see [describe]. */
    @Synchronized fun notes(): List<Pair<String, () -> OutputAreaNote?>> = panels.mapNotNull { (channel, panel) ->
        notes[channel]?.takeIf { (signature, _) -> signature in panel.html }?.let { channel to it.second }
    }

    /** Channels that currently hold a panel, in insertion order. */
    @Synchronized
    fun channels(): List<String> = panels.keys.toList()

    @Synchronized fun snapshot(uid: String): List<Message> = buildList {
        panels.forEach { (channel, panel) ->
            add(Message("set-output").payload(Set_output(uid, "outputarea", channel, panel.html)))
            panel.open?.let { open ->
                add(Message("output-control").payload(OutputControl(uid, if (open) "open" else "close", channel)))
            }
        }
    }
}
