package afield.ui.output

import afield.audio.synth.NoteWindowSnapshot
import afield.audio.synth.ScheduledNote
import afield.audio.synth.pianoRollNote
import afield.document.graph.Box
import afield.document.graph.__m
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The chart markers (`histogram`, `history`, `stats`, `pianoRoll`) describe themselves to AI4 through
 * [describeMarker], from the values they draw, as `sparkline` and `bop` already did.
 */
class ChartMarkerNotesTest {

    private fun box(code: String) = Box("charts").apply { name = "charts"; this.code = code }

    private fun notes(box: Box) = markerNotes(box).map { it.first to it.second.text }

    @Test
    fun histogramSaysBinsRangeModeAndSkew() {
        val box = box("val x = __m(\"h\").histogram(v)")
        val m = box.__m("h")
        // A long right tail: mostly small values, a few large ones.
        (listOf(1.0, 1.0, 1.0, 1.0, 2.0, 2.0, 2.0, 3.0, 3.0, 10.0)).forEach { m.histogram(it) }
        val (line, text) = notes(box).single()
        assertEquals("line 1", line)
        assertEquals(
            "`__m(\"h\")` histogram: 10 samples in ${text.substringAfter(" in ").substringBefore(" bin")} bins, range 1..10, " +
                text.substringAfter("range 1..10, ").substringBefore(", median") + ", median 2, skewed right",
            text,
        )
        assert(text.contains(", mode 1..")) { text }
    }

    @Test
    fun historyAndStatsSayTheirOwnSummary() {
        val box = box("__m(\"a\").history(v)\n__m(\"b\").stats(v)")
        val a = box.__m("a")
        val b = box.__m("b")
        for (i in 1..5) { a.history(i.toDouble()); b.stats(i.toDouble()) }
        assertEquals(
            listOf(
                "line 1" to "`__m(\"a\")` history: 5 samples, latest 5, range 1..5, rising",
                "line 2" to "`__m(\"b\")` stats: 5 samples, mean 3, sd 1.581, median 3, range 1..5",
            ),
            notes(box),
        )
    }

    @Test
    fun pianoRollSaysNotesPitchSoundingAndNext() {
        val window = NoteWindowSnapshot(
            notes = listOf(
                ScheduledNote(start = 0.0, duration = 1.0, pitch = 60f),
                ScheduledNote(start = 0.5, duration = 1.0, pitch = 64f),
                ScheduledNote(start = 2.0, duration = 0.5, pitch = 67f),
            ),
            playheadSeconds = 0.75,
            windowStartSeconds = -0.25,
            windowEndSeconds = 6.75,
        )
        assertEquals(
            "piano roll: 3 notes in -1..+6s of the playhead, pitch C4..G4, sounding C4 E4, next in 1.25s",
            pianoRollNote(window),
        )
        assertNull(pianoRollNote(window.copy(notes = emptyList())))
    }
}
