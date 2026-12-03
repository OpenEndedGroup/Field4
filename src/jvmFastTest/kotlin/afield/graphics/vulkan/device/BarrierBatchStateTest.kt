package afield.graphics.vulkan.device

import kotlin.test.*

/** The ordering rules an image barrier batch relies on: nothing is recorded inside one, and a held one goes out first. */
class BarrierBatchStateTest {
    @AfterTest
    fun reset() {
        BarrierBatchState.close(1L)
        BarrierBatchState.close(2L)
        BarrierBatchState.flushCarried()
    }

    /** A command recorded into a buffer with an open batch would run ahead of its barriers, so it throws. */
    @Test
    fun noCommandInsideAnOpenBatch() {
        BarrierBatchState.open(1L)
        assertFailsWith<IllegalStateException> { BarrierBatchState.beforeCommand(1L, "vkCmdDispatch") }
        BarrierBatchState.beforeCommand(2L, "vkCmdDispatch")
        BarrierBatchState.close(1L)
        BarrierBatchState.beforeCommand(1L, "vkCmdDispatch")
    }

    /** A held batch is flushed by the next command on its buffer, once, and not by another buffer's. */
    @Test
    fun carriedBatchFlushesBeforeTheNextCommand() {
        var flushes = 0
        BarrierBatchState.carry(1L) { flushes++ }
        BarrierBatchState.beforeCommand(2L, "other buffer")
        assertEquals(0, flushes)
        BarrierBatchState.beforeCommand(1L, "vkCmdDraw")
        BarrierBatchState.beforeCommand(1L, "vkCmdDraw")
        assertEquals(1, flushes)
        assertFalse(BarrierBatchState.isCarried(1L))
    }

    /** The next pass's batch takes the held one back without issuing it. */
    @Test
    fun nextBatchJoinsTheCarriedOne() {
        var flushes = 0
        BarrierBatchState.carry(1L) { flushes++ }
        assertFalse(BarrierBatchState.takeCarried(2L))
        assertTrue(BarrierBatchState.takeCarried(1L))
        BarrierBatchState.beforeCommand(1L, "vkCmdBeginRendering")
        assertEquals(0, flushes)
    }

    /** Carrying a second batch issues the first. */
    @Test
    fun carryingAgainFlushesThePrevious() {
        var first = 0
        BarrierBatchState.carry(1L) { first++ }
        BarrierBatchState.carry(2L) { }
        assertEquals(1, first)
    }
}
