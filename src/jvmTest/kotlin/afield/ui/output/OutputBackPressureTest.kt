package afield.ui.output

import afield.data.table.div
import afield.data.table.get
import afield.data.table.minus
import afield.data.table.plus
import afield.data.table.rem
import afield.data.table.times
import afield.runtime.execution.plus
import afield.runtime.lifecycle.plus
import afield.runtime.lifecycle.rem

import afield.app.protocol.Message
import afield.app.server.OutputBackPressure
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OutputBackPressureTest {
    @Test
    fun drainedMeansNoPendingBufferedOrSkippedOutput() {
        val pressure = OutputBackPressure(maxPending = 1, bufferSize = 1)
        assertTrue(pressure.isDrained())

        assertTrue(pressure.tryAcquire() >= 0)
        assertFalse(pressure.isDrained())

        pressure.bufferMessage("newest")
        pressure.release()
        assertFalse(pressure.isDrained())

        pressure.drainBuffer()
        pressure.release()
        assertTrue(pressure.isDrained())
    }

    @Test
    fun panelsAreNeverEvictedAndANewerPanelReplacesItsOwnBufferedContent() {
        val pressure = OutputBackPressure(maxPending = 1, bufferSize = 2)
        assertTrue(pressure.tryAcquire() >= 0) // the one slot is taken; everything else buffers
        for (c in "abcdefgh") pressure.bufferMessage("panel $c", coalesceKey = "box/$c")
        pressure.bufferMessage("line 1"); pressure.bufferMessage("line 2"); pressure.bufferMessage("line 3")
        pressure.bufferMessage("panel c again", coalesceKey = "box/c")
        val out = mutableListOf<String>()
        repeat(20) { pressure.release(); out += pressure.drainBuffer() }
        kotlin.test.assertEquals(
            listOf("panel a", "panel b", "panel d", "panel e", "panel f", "panel g", "panel h", "line 2", "line 3", "panel c again"),
            out
        )
        kotlin.test.assertEquals(1, pressure.takeSkipped()) // only "line 1" was dropped
    }

    @Test
    fun aReplacedPanelDoesNotJumpAheadOfAFrameBufferedAfterIt() {
        val pressure = OutputBackPressure(maxPending = 1, bufferSize = 4)
        assertTrue(pressure.tryAcquire() >= 0)
        pressure.bufferMessage("panel old", coalesceKey = "box/main")
        pressure.bufferMessage("clear")
        pressure.bufferMessage("panel new", coalesceKey = "box/main")
        val out = mutableListOf<String>()
        repeat(5) { pressure.release(); out += pressure.drainBuffer() }
        // "panel new" was sent after "clear"; it must arrive after it, or the clear wipes it.
        kotlin.test.assertEquals(listOf("clear", "panel new"), out)
    }

    @Test
    fun anUnpressuredFrameWaitsBehindBufferedOutputWithoutTakingASlot() {
        val pressure = OutputBackPressure(maxPending = 1, bufferSize = 4)
        assertFalse(pressure.enqueueBehind("early clear")) // nothing buffered: the caller sends it now
        assertTrue(pressure.tryAcquire() >= 0)
        pressure.bufferMessage("panel", coalesceKey = "box/main")
        assertTrue(pressure.enqueueBehind("clear"))
        pressure.bufferMessage("panel 2", coalesceKey = "box/other")
        pressure.release()
        // "clear" was sent after "panel", so it leaves after it, and it does not use up the slot "panel" took.
        kotlin.test.assertEquals(listOf("panel", "clear"), pressure.drainBuffer())
        pressure.release()
        kotlin.test.assertEquals(listOf("panel 2"), pressure.drainBuffer())
    }

    /**
     * A figure that redraws a panel and opens it again on every picture, faster than the page can
     * paint: the page handles one message for every two the box sends. [acknowledges] is the page's rule.
     * Returns the most output there ever was on its way to the page.
     */
    private fun mostInFlight(acknowledges: (Message) -> Boolean): Int {
        val pressure = OutputBackPressure(maxPending = 8, bufferSize = 4)
        val wire = ArrayDeque<Message>()
        var most = 0
        fun send(m: Message) {
            if (m.takesOutputSlot()) {
                pressure.bufferMessage(m.name, coalesceKey = "box/panel")
                wire += pressure.drainBuffer().map { Message(it) }
            } else if (!pressure.enqueueBehind(m.name)) wire += m
        }
        repeat(2_000) {
            send(Message("set-output"))
            send(Message("output-control"))
            wire.removeFirstOrNull()?.let { m ->
                if (acknowledges(m)) { pressure.release(); wire += pressure.drainBuffer().map { Message(it) } }
            }
            most = maxOf(most, wire.count { it.takesOutputSlot() })
        }
        return most
    }

    @Test
    fun aPanelOpenedOnEveryPictureDoesNotLetOutputPileUp() {
        // The rule the page follows: an answer for each message that took a slot, and for no other.
        kotlin.test.assertEquals(8, mostInFlight { it.takesOutputSlot() })
        // What it did before: it also answered `output-control`, which had taken none.
        assertTrue(mostInFlight { true } > 100)
    }

    @Test
    fun outputControlTakesNoSlotAndEveryFormOfOutputDoes() {
        assertFalse(Message("output-control").takesOutputSlot())
        assertFalse(Message("presentation-state").takesOutputSlot())
        for (name in listOf("set-output", "output", "peer-output")) assertTrue(Message(name).takesOutputSlot(), name)
        assertTrue(Message("callback_7", originalName = "output").takesOutputSlot())
    }

    @Test
    fun lostAcknowledgementsDoNotHoldOutputForGood() {
        var time = 0L
        val pressure = OutputBackPressure(maxPending = 2, bufferSize = 4, stallMillis = 100, now = { time })
        assertTrue(pressure.tryAcquire() >= 0)
        assertTrue(pressure.tryAcquire() >= 0)
        pressure.bufferMessage("waiting")
        time = 99
        assertTrue(pressure.drainBuffer().isEmpty())
        time = 100 // neither slot came back in all that time
        kotlin.test.assertEquals(listOf("waiting"), pressure.drainBuffer())
        assertFalse(pressure.isDrained())
    }

    @Test
    fun aSlowPageThatStillAnswersIsNotTakenForAStalledOne() {
        var time = 0L
        val pressure = OutputBackPressure(maxPending = 2, bufferSize = 4, stallMillis = 100, now = { time })
        repeat(2) { pressure.tryAcquire() }
        repeat(20) {
            pressure.bufferMessage("next", coalesceKey = "box/panel")
            time += 90
            assertTrue(pressure.drainBuffer().isEmpty())
            pressure.release()
            kotlin.test.assertEquals(listOf("next"), pressure.drainBuffer())
        }
    }

    @Test
    fun moreAcknowledgementsThanOutputFreeNoMoreThanWasTaken() {
        val pressure = OutputBackPressure(maxPending = 2, bufferSize = 4)
        repeat(50) { pressure.release() }
        assertTrue(pressure.isDrained())
        for (i in 1..5) pressure.bufferMessage("panel $i", coalesceKey = "box/$i")
        kotlin.test.assertEquals(listOf("panel 1", "panel 2"), pressure.drainBuffer())
    }
}
