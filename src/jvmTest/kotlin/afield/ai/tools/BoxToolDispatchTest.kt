package afield.ai.tools

import afield.document.graph.Box
import afield.runtime.lifecycle.Runloop
import afield.ai.tools.BoxTool
import afield.ai.tools.checkToolRunloopDispatch
import afield.ai.tools.ownerStaysBlocked
import afield.ai.tools.stackBlocksOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlin.test.*

class BoxToolDispatchTest {
    private fun tool() = BoxTool("dispatch.check", "Dispatch regression", "dispatch-test", Box("dispatch-test"), emptyList(), body = {
        fail("A blocked owner must be rejected before the body is dispatched")
    })

    private fun owningThread(body: () -> Unit) {
        val previous = Runloop.mainThread
        Runloop.mainThread = Thread.currentThread()
        try { body() } finally { Runloop.mainThread = previous }
    }

    @Test fun blockingOnOwnerFailsBeforeDispatch() = owningThread {
        val error = assertFailsWith<IllegalStateException> {
            runBlocking { withTimeout(2000) { tool().call("{}") } }
        }
        assertTrue(error.message.orEmpty().contains("would deadlock"))
    }

    @Test fun ioBodyStillHasABlockedOwner() = owningThread {
        val error = assertFailsWith<IllegalStateException> {
            runBlocking(Dispatchers.IO) { withTimeout(2000) { tool().call("{}") } }
        }
        assertTrue(error.message.orEmpty().contains("even with Dispatchers.IO"))
    }

    @Test fun ordinaryWorkerWithoutBlockedOwnerCanDispatch() {
        val previous = Runloop.mainThread
        Runloop.mainThread = null
        try { runBlocking(Dispatchers.IO) { checkToolRunloopDispatch() } }
        finally { Runloop.mainThread = previous }
    }

    private fun frame(cls: String, method: String) = StackTraceElement(cls, method, "x.kt", 1)

    @Test fun theRenderersPerFrameRunBlockingIsNotABlockedOwner() {
        val rendering = arrayOf(
            frame("kotlinx.coroutines.BlockingCoroutine", "joinBlocking"),
            frame("kotlinx.coroutines.BuildersKt__BuildersKt", "runBlocking"),
            frame("kotlinx.coroutines.BuildersKt", "runBlocking\$default"),
            frame("afield.graphics.vulkan.Renderer\$render\$3", "invoke"),
            frame("afield.runtime.lifecycle.Runloop", "loop"),
        )
        assertFalse(stackBlocksOwner(rendering), "a renderer frame's worker fan-out returns by itself")
        val boxCode = arrayOf(
            frame("kotlinx.coroutines.BuildersKt__BuildersKt", "runBlocking"),
            frame("kotlinx.coroutines.BuildersKt", "runBlocking\$default"),
            frame("Line_12\$Snippet", "invoke"),
        )
        assertTrue(stackBlocksOwner(boxCode))
        assertFalse(stackBlocksOwner(arrayOf(frame("afield.runtime.lifecycle.Runloop", "loop"))))
    }

    /** Scripted looks: with a real busy thread, four looks now and then all landed in its `runBlocking` (red 2026-12-26). */
    @Test fun anOwnerThatOnlyPassesThroughRunBlockingCanDispatch() = runBlocking {
        val inside = arrayOf(frame("kotlinx.coroutines.BuildersKt", "runBlocking"), frame("Line_12\$Snippet", "invoke"))
        val outside = arrayOf(frame("afield.runtime.lifecycle.Runloop", "loop"))
        for (freeAt in 0..3) {
            var looks = 0
            assertFalse(ownerStaysBlocked { if (looks++ == freeAt) outside else inside }, "free at look $freeAt")
            assertEquals(freeAt + 1, looks, "one free look settles it")
        }
        assertTrue(ownerStaysBlocked { inside }, "an owner blocked at every look is refused")
    }
}
