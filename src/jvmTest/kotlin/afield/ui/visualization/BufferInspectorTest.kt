package afield.ui.visualization

import afield.app.server.Browsable
import java.nio.FloatBuffer
import java.nio.IntBuffer
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class BufferInspectorTest {
    @Test
    fun stridedPagesUseTheOriginalLimitAndReadLiveValues() {
        val ints = IntBuffer.wrap(intArrayOf(17, 23, 42, 7654321))
        ints.position(1).limit(3)
        val view = wrapForInspector(ints) as Browsable
        ints.clear()
        ints.put(2, 1234567)
        assertEquals("IntBuffer", view.heading())
        val entries = checkNotNull(view.dir())
        assertEquals(1, entries["position"])
        assertEquals(3, entries["limit"])
        assertEquals(4, entries["capacity"])
        val html = checkNotNull((entries.getValue("stride 2 (2 rows)") as Browsable).html())
        assertContains(html, "1234567")
        assertFalse("7654321" in html)
        assertEquals(0, ints.position())
    }

    @Test
    fun floatPagesKeepTheirOwnFormattingAndTitle() {
        val floats = FloatBuffer.wrap(floatArrayOf(Float.NaN, Float.POSITIVE_INFINITY))
        val view = wrapForInspector(floats, "measurements") as Browsable
        assertEquals("measurements", view.heading())
        val page = checkNotNull(view.dir()).getValue("stride 2 (1 rows)") as Browsable
        assertContains(checkNotNull(page.html()), "NaN")
        assertContains(checkNotNull(page.html()), "Infinity")
    }
}
