package afield.runtime.lifecycle

import afield.ai.conversation.images
import afield.data.table.div
import afield.data.table.get
import afield.data.table.minus
import afield.data.table.plus
import afield.data.table.rem
import afield.data.table.times
import afield.document.graph.box
import afield.runtime.execution.plus

import afield.tools.docs.VideoOutputCaptureState
import afield.tools.docs.TimedFrame
import afield.tools.docs.framesAtPlaybackRate
import afield.tools.docs.videoFrameCount
import afield.tools.docs.relaunchedVideoTargetReady
import afield.document.graph.RunningState
import afield.tools.docs.videoOutputCaptureProblem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AnimationClockTest {
    @Test
    fun frameIndexedClockAdvancesByExactlyOnePlaybackFrame() {
        val token = AnimationClock.beginFrameIndexed(24)
        try {
            assertTrue(AnimationClock.isFrameIndexed())
            val start = AnimationClock.nowSeconds()
            assertEquals(0.0, start, 0.0)
            repeat(17) { AnimationClock.advance(token) }
            assertEquals(17.0 / 24.0, AnimationClock.nowSeconds() - start, 1e-9)
        } finally {
            AnimationClock.endFrameIndexed(token)
        }
        assertFalse(AnimationClock.isFrameIndexed())
    }

    @Test
    fun relaunchedVideoTargetIsReadyWhenRunningOrWhenAnExecutedBoxFinished() {
        // Not yet relaunched: nothing moved past the stop.
        assertFalse(relaunchedVideoTargetReady(stoppedGeneration = 0, runGeneration = 0, state = null, jobs = 0))
        // Launching is not yet a first frame.
        assertFalse(relaunchedVideoTargetReady(0, 1, RunningState(1, "launching"), jobs = 1))
        // A launched loop past its launch phase.
        assertTrue(relaunchedVideoTargetReady(0, 1, RunningState(1, "running"), jobs = 1))
        // An executed box (three { turntable() }) that ran to completion: the trace of the timeout
        // this fixes was launching at generation 1, then no state at generation 2.
        assertTrue(relaunchedVideoTargetReady(0, 2, state = null, jobs = 0))
        // Still holding jobs without a state is not finished.
        assertFalse(relaunchedVideoTargetReady(0, 2, state = null, jobs = 1))
    }

    @Test
    fun videoFrameCountIsDurationTimesPlaybackRate() {
        assertEquals(180, videoFrameCount(durationSec = 9.0, fps = 20))
        assertEquals(1, videoFrameCount(durationSec = 0.0, fps = 20))
        assertEquals(8, videoFrameCount(durationSec = 0.25, fps = 30))
    }

    @Test
    fun aRealTimeRecordingKeepsItsSpeedWhenScreenshotsAreSlow() {
        // Pictures 75 ms apart, for one second of a 20 fps movie.
        val taken = (0 until 14).map { TimedFrame(1_000L + it * 75_000_000L, byteArrayOf(it.toByte())) }
        val movie = framesAtPlaybackRate(taken, startNanos = 1_000L, fps = 20, count = 20).map { it[0].toInt() }
        assertEquals(20, movie.size)
        movie.forEachIndexed { k, picture ->
            assertTrue(kotlin.math.abs(picture * 0.075 - k / 20.0) <= 0.0376, "movie frame $k shows picture $picture")
        }
    }

    @Test
    fun rateLimiterPublishesSynchronouslyOnVirtualFrameBoundaries() {
        val token = AnimationClock.beginFrameIndexed(20)
        try {
            val published = mutableListOf<Int>()
            val limiter = RateLimiter(rate = 10.0, maxLatency = 0.2)
            limiter { published += 0 }
            limiter { published += 1 }
            AnimationClock.advance(token)
            limiter { published += 2 }
            AnimationClock.advance(token)
            limiter { published += 3 }

            assertEquals(listOf(0, 3), published)
        } finally {
            AnimationClock.endFrameIndexed(token)
        }
    }

    @Test
    fun videoOutputCaptureAcceptsVisibleDecodedContent() {
        assertNull(
            videoOutputCaptureProblem(
                VideoOutputCaptureState(
                    boxFound = true,
                    outputAreaFound = true,
                    disclosureCount = 1,
                    openDisclosureCount = 1,
                    nonEmptyContentCount = 1,
                    imageCount = 1,
                    failedImageCount = 0,
                )
            )
        )
    }

    @Test
    fun videoOutputCaptureExplainsMissingOrInvisibleContent() {
        val valid = VideoOutputCaptureState(
            boxFound = true,
            outputAreaFound = true,
            disclosureCount = 1,
            openDisclosureCount = 1,
            nonEmptyContentCount = 1,
            imageCount = 1,
            failedImageCount = 0,
        )

        assertEquals("the box is absent from the page", videoOutputCaptureProblem(valid.copy(boxFound = false)))
        assertEquals("the box has no output area", videoOutputCaptureProblem(valid.copy(outputAreaFound = false)))
        assertEquals("the output area has no disclosures", videoOutputCaptureProblem(valid.copy(disclosureCount = 0)))
        assertEquals("every output disclosure is closed", videoOutputCaptureProblem(valid.copy(openDisclosureCount = 0)))
        assertEquals("every open output disclosure is empty", videoOutputCaptureProblem(valid.copy(nonEmptyContentCount = 0)))
        assertEquals(
            "1 of 1 output images failed to decode",
            videoOutputCaptureProblem(valid.copy(failedImageCount = 1))
        )
    }
}
