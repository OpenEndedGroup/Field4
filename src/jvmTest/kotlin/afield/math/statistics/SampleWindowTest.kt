package afield.math.statistics

import afield.math.linalg.Vec3
import kotlin.test.Test
import kotlin.test.assertEquals

class SampleWindowTest {
    @Test
    fun resizingAndClearingKeepRefusalsSeparateFromEvictions() {
        val sample = Vec3(1f, 2f, 3f)
        val buffer = Vec3SummaryStatsBuffer(2).add(sample).add(null)
        sample.x = 4f
        buffer.add(sample).add(Vec3(0f, Float.NaN, 0f))
        val snapshot = buffer.values()
        assertEquals(listOf(1f, 4f), snapshot.map { it.x })
        snapshot.last().x = 9f
        buffer.maxSize = 0
        assertEquals(4f, buffer.values().single().x)
        buffer.clear()
        assertEquals(0, buffer.size)
        assertEquals(4L, buffer.samplesSeen)
        assertEquals(2L, buffer.droppedNonFinite)
        assertEquals(1L, buffer.droppedByCapacity)
        buffer.clear(resetCounters = true)
        assertEquals(0L, buffer.samplesSeen + buffer.droppedNonFinite + buffer.droppedByCapacity)
    }
}
