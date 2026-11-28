package afield.animation.keyframes

import afield.document.graph.Box
import afield.runtime.kotlin.KotlinScriptEngine
import afield.runtime.kotlin.PreparedSnippet
import afield.runtime.lifecycle.Runloop
import afield.runtime.lifecycle.inMain
import afield.study.source.SourceBackedBlock
import kotlinx.coroutines.CompletableDeferred
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.script.experimental.api.ResultValue
import kotlin.script.experimental.api.ScriptDiagnostic
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class KeyframeRecallTest {
    private class ColdEngine(private val valid: Boolean) : KotlinScriptEngine by unusedEngine() {
        val bootstrap = CompletableDeferred<Unit>()
        var started = 0
        var evaluated = 0
        var calls = 0

        override suspend fun awaitBootstrap() {
            started++
            bootstrap.await()
        }

        override fun applyMacros(box: Box, s: String, skipMacros: Set<String>, previewOnly: Boolean) = s

        override suspend fun compileSnippet(
            s: String,
            implicits: List<Any>,
            onCompileError: (List<ScriptDiagnostic>) -> Unit,
        ): PreparedSnippet? {
            if (!valid) return null
            return object : PreparedSnippet {
                override suspend fun eval(
                    updateContext: Boolean,
                    implicits: List<Any>,
                    onEvalError: (List<ScriptDiagnostic>) -> Unit,
                    onEvalException: (Throwable) -> Unit,
                ): ResultValue {
                    evaluated++
                    val block = { ++calls }
                    return ResultValue.Value("block", block, "() -> Int", null, null)
                }

                override fun evalAndWait(
                    updateContext: Boolean,
                    implicits: List<Any>,
                    onEvalError: (List<ScriptDiagnostic>) -> Unit,
                    onEvalException: (Throwable) -> Unit,
                ): ResultValue = error("The runloop must not block to evaluate a recall")
            }
        }

        override fun dispose() {}
    }

    private class Fixture(valid: Boolean = true) {
        val owner = Box("keyframe-recall")
        val engine = ColdEngine(valid)
        val scope = KeyframeScope()
        val saved = SourceBackedBlock<Int>(owner.id, "1")
        val errors = mutableListOf<String>()
        var callback: Any? = null
        var gain: Any? = 1
        var other: Any? = 0
        var batch: Any? = "before"

        init {
            owner.ki = engine
            owner.output.errorProxy = { message, _, _ -> errors += message.toString() }
            scope.target("callback", { callback }, { callback = it })
            scope.target("gain", { gain }, { gain = it })
            scope.target("other", { other }, { other = it })
            scope.applicationBatch("paired", setOf("batch", "batchSibling")) { values ->
                { batch = values["batch"] ?: values["batchSibling"] }
            }
        }

        fun request() = Box.withBoxContextNow(owner) {
            scope.Key("gain" to 2, "callback" to saved, "batch" to "after")()
        }

        fun frame() = Runloop.runLoop.main.frame()
    }

    @Test
    fun recallWaitsForTheRunloopToBootstrapAndPublishesTheWholeKeyWithoutCallingTheBody() {
        val f = Fixture()

        f.request()
        f.frame()
        assertEquals(1, f.engine.started)
        assertEquals(1, f.gain)
        assertEquals(null, f.callback)
        assertEquals("before", f.batch)

        // A disjoint edit takes effect during preparation without superseding it.
        f.scope.Key("other" to 42)()
        assertEquals(42, f.other)

        inMain { f.engine.bootstrap.complete(Unit) }
        f.frame()
        f.frame()

        assertEquals(2, f.gain)
        assertSame(f.saved, f.callback)
        assertEquals("after", f.batch)
        assertEquals(1, f.engine.evaluated)
        assertEquals(0, f.engine.calls)
        assertEquals(1, f.saved())
        assertTrue(f.errors.isEmpty())
    }

    @Test
    fun malformedSourceLeavesOrdinaryAndBatchTargetsAlone() {
        val f = Fixture(valid = false)
        f.request()
        f.frame()
        f.engine.bootstrap.complete(Unit)
        f.frame()

        assertEquals(1, f.gain)
        assertEquals(null, f.callback)
        assertEquals("before", f.batch)
        assertContains(f.errors.single(), "Could not compile source-backed block")
    }

    @Test
    fun newerRecallOnASiblingLaneSupersedesThePendingBatchAndKey() {
        val f = Fixture()
        f.request()
        f.frame()
        f.scope.Key("batchSibling" to "newer")()
        f.engine.bootstrap.complete(Unit)
        f.frame()

        assertEquals("newer", f.batch)
        assertEquals(1, f.gain)
        assertEquals(null, f.callback)
        assertTrue(f.errors.isEmpty())
    }

    @Test
    fun aTargetRegisteredDuringPreparationDoesNotReceiveAnUnpreparedCallback() {
        val f = Fixture()
        val key = f.scope.Key(
            "callback" to f.saved,
            "future" to SourceBackedBlock<Int>("unloaded", "uncompiled"),
        )
        Box.withBoxContextNow(f.owner) { key() }
        f.frame()
        f.scope.target("future", { f.other }, { f.other = it })
        f.engine.bootstrap.complete(Unit)
        f.frame()

        assertSame(f.saved, f.callback)
        assertEquals(0, f.other)
        assertTrue(f.errors.isEmpty())
    }

    @Test
    fun numericStackSLAndLiveCallbacksApplyImmediatelyAndMissingLanesAreSkipped() {
        val f = Fixture()
        val live = SourceBackedBlock<Int>(f.owner.id, "5") { 5 }
        val source = StackSLString("#stacksl\n1")
        f.scope.Key(
            "gain" to 12, "callback" to live, "batch" to source,
            "removed" to SourceBackedBlock<Int>("unloaded", "bad Kotlin"),
        )()

        assertEquals(12, f.gain)
        assertSame(live, f.callback)
        assertSame(source, f.batch)
        assertEquals(0, f.engine.started)
        assertFalse(f.saved.isPrepared)
    }

    @Test
    fun persistedCallbackCanRecallWithARealColdBoxEngine() {
        val owner = Box("keyframe-recall-real-engine")
        val scope = KeyframeScope()
        var callback: Any? = null
        scope.target("callback", { callback }, { callback = it })
        val saved = scope.Key("callback" to SourceBackedBlock<Int>(owner.id, "listOf(10, 20).sum()"))
        val file = Files.createTempFile("keyframe-recall", ".json")
        val key = try {
            Files.writeString(file, scope.encodeKeyJson(saved))
            scope.loadKey(file)
        } finally {
            Files.delete(file)
        }
        val done = CompletableFuture<Unit>()
        val runloop = Thread({
            try {
                Box.withBoxContextNow(owner) { key() }
                assertEquals(null, callback)
                val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
                while (callback == null && System.nanoTime() < deadline) {
                    Runloop.runLoop.main.frame()
                    Thread.sleep(5)
                }
                assertTrue(callback is SourceBackedBlock<*>, "The real cold engine did not finish preparing")
                assertEquals(30, (callback as SourceBackedBlock<*>)())
                done.complete(Unit)
            } catch (failure: Throwable) {
                done.completeExceptionally(failure)
            } finally {
                owner.disposeKi()
            }
        }, "model-runloop-real-keyframe-recall")
        runloop.isDaemon = true
        runloop.start()
        done.get(35, TimeUnit.SECONDS)
    }
}

private fun unusedEngine(): KotlinScriptEngine = Proxy.newProxyInstance(
    KotlinScriptEngine::class.java.classLoader,
    arrayOf(KotlinScriptEngine::class.java),
) { _, method, _ -> error("Unexpected engine method ${method.name}") } as KotlinScriptEngine
