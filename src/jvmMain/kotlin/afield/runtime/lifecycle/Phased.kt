package afield.runtime.lifecycle

import afield.data.table.div
import afield.data.table.minus
import afield.data.table.times
import afield.document.graph.nested
import afield.document.graph.sendToDocument
import afield.document.graph.stopTrackedJobs
import afield.runtime.execution.ReturnValueRegistry
import afield.runtime.execution.registerFramesReturnValue
import afield.ui.notation.with

import afield.app.diagnostics.CoroutineProfiles
import afield.app.diagnostics.ProfileOrigin
import afield.app.protocol.IsRunning
import afield.app.protocol.Message
import afield.app.protocol.payload
import afield.app.protocol.send
import afield.audio.synth.*
import afield.data.table.get
import afield.document.graph.Box
import afield.document.graph.RunningState
import afield.document.graph.box
import afield.document.graph.captureLaunchEpoch
import afield.document.graph.isLaunchEpochCurrent
import afield.document.graph.registerEndPhaseJob
import afield.document.graph.registerLaunchJob
import afield.graphics.vulkan.*
import afield.media.stream.*
import afield.media.video.*
import afield.runtime.lifecycle.Generator.Companion.isMain
import afield.app.diagnostics.logging.lprintln
import kotlinx.coroutines.*
import java.util.concurrent.LinkedTransferQueue
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.coroutines.*

/**
 * Frame-by-frame animation for box code: return a [Frames] and Field runs it once per Runloop frame.
 *
 * [frames], [eachFrame], [loop] and [forever] build a [Frames] from a suspending body that calls
 * `frame()` to wait for the next frame; [Box.launchFrames] runs one on the [Framer] dispatcher. The
 * file also holds [Generator], a small coroutine-based generator built with [generator] or
 * [generator2].
 */

/**
 * A frame-based animation. Returning a [Frames] from launched box code makes Field
 * run its [body] once per frame on the Runloop (see [Box.launchFrames] and the
 * `Frames` return-value handler in `ReturnValueRegistry.registerFramesReturnValue`).
 *
 * Inside a [body] lambda the receiver is this [Frames], so these members are in scope:
 * - [frameNumber]: current frame count, incremented by each [frame] call.
 * - [end]: requests that the animation stop; it cancels the running job the next time
 *   the loop reaches a frame boundary (or marks it stillborn if not yet launched).
 * - [delay]: suspends for `ms` milliseconds and then advances one frame.
 *
 * Build one with [frames] (manual `frame()` control), [eachFrame]/`animate`
 * (run body every frame while `frame()` is true), or [loop] (run body every pass,
 * auto-advancing a frame if the body didn't).
 */
class Frames {
    private companion object {
        /** A [delay] noticed later than this after it was due starts afresh: the body did something else between. */
        const val MAX_FILMED_DELAY_LATENESS = 0.25
    }

    var job: Job? = null
    private var stillborn = false

    var atEnd = suspend {}
    internal var onAtEndStart: (Job) -> Unit = {}
    internal var onAtEndFinish: (Job) -> Unit = {}
    internal var shouldCancelAtEnd = { false }
    internal var inEndPhase = false
    var body = suspend {}
    var shouldend = { false }

    var frameNumber = 0

    override fun toString(): String {
        return "(frames)"
    }

    suspend fun wait() {
        while (!coroutineContext[Job]!!.isCancelled) frame()
    }

    suspend fun end() {
        if (job != null) job?.cancel()
        else {
            stillborn = true
        }
    }

    /** When the last [delay] of a frame-synchronous capture was due, on [AnimationClock]. */
    private var filmedDelayDue = Double.NaN

    /**
     * Wait [ms] milliseconds, then advance one frame.
     *
     * Live, that is real time. While a frame-synchronous video capture steps [AnimationClock], it is
     * that clock's time, so a body paced by `delay` plays in the film at the speed it runs at: a wait
     * longer than a movie frame spans several, and several shorter waits share one.
     */
    suspend fun delay(ms: Int) {
        if (ms <= 0 || !AnimationClock.isFrameIndexed()) {
            filmedDelayDue = Double.NaN
            kotlinx.coroutines.delay(ms.toLong())
            frame()
            return
        }
        // Each wait starts where the last one was due, not at the movie frame it was noticed on, so
        // the rounding to whole movie frames does not add up.
        val now = AnimationClock.nowSeconds()
        val from = if (now - filmedDelayDue in 0.0..MAX_FILMED_DELAY_LATENESS) filmedDelayDue else now
        filmedDelayDue = from + ms / 1000.0
        val number = frameNumber
        while (AnimationClock.isFrameIndexed() && AnimationClock.nowSeconds() < filmedDelayDue - 1e-6) {
            frameNumber = number
            frame()
        }
        frameNumber = number + 1
    }

    @OptIn(ExperimentalStdlibApi::class)
    suspend fun frame(): Boolean {
        job = coroutineContext[Job]
        var r = true
        if (stillborn && job != null) {
            job?.cancel()
            stillborn = false
            r = false
        }

        val shouldCancel = if (inEndPhase) shouldCancelAtEnd() else shouldend()
        if (shouldCancel && job != null) {
            job?.cancel()
            r = false
        }

        try {
            yield()
            frameNumber++
            return r
        } catch (t: Throwable) {
            if (inEndPhase) {
                throw t
            }
            // Run the end phase outside the cancelled launch job, but preserve the
            // current dispatcher and other contextual data (such as box context).
            withContext(NonCancellable) {
                val endScope = CoroutineScope(coroutineContext.minusKey(Job) + Job())
                var endFailure: Throwable? = null
                val endJob = endScope.launch {
                    inEndPhase = true
                    try {
                        atEnd()
                    } catch (endThrowable: Throwable) {
                        endFailure = endThrowable
                    } finally {
                        inEndPhase = false
                    }
                }
                onAtEndStart(endJob)
                try {
                    endJob.join()
                } finally {
                    onAtEndFinish(endJob)
                }
                endFailure?.let { throw it }
            }
            throw t
        }
    }
}

/**
 * Lowest-level [Frames] builder: the body runs once and is responsible for calling
 * [Frames.frame] itself to advance/suspend frames (e.g. `while (frame()) { ... }`).
 */
fun frames(block: suspend Frames.() -> Unit): Frames {
    val v = Frames()

    v.body = suspend {
        block(v)
    }

    return v
}

fun forever(block: suspend Frames.() -> Boolean): Frames {
    val v = Frames()

    v.body = suspend {
        var f = v.frameNumber
        while (block(v)) {
            if (v.frameNumber == f) {
                v.frame()
            }
            f = v.frameNumber
        }
    }

    return v
}

/**
 * Runs [block] repeatedly. Unlike [eachFrame], it auto-advances one frame after each
 * pass only if the body did not itself advance the frame (via [Frames.frame]/[Frames.delay]).
 */
fun loop(block: suspend Frames.() -> Unit): Frames {
    val v = Frames()

    v.body = suspend {
        var f = v.frameNumber
        while (true) {
            block(v)
            if (v.frameNumber == f) {
                v.frame()
            }
            f = v.frameNumber
        }
    }

    return v
}

fun Frames.end(block: suspend Frames.() -> Unit): Frames {
    val original = atEnd
    atEnd = {
        original()
        this@end.block()
    }
    return this
}


/**
 * Runs [block] once per frame while [Frames.frame] returns true. This is what
 * `animate { }` (stdlib.kt) delegates to.
 */
fun eachFrame(block: suspend Frames.() -> Unit): Frames {
    return frames {
        while (frame()) {
            this.block()
        }
    }
}

/**
 * Run [frames] on Field's Runloop with this box as the active context.
 *
 * The launched coroutine is added to [Box.jobs], so `Box.stop(...)` cancels it.
 * Reusing [strand] advances the box generation for that strand, causing older
 * Frames launched through this helper to stop the next time they reach [Frames.frame].
 */
fun Box.launchFrames(
    frames: Frames,
    strand: String = "frames",
    mode: String = "frames",
    reportRunning: Boolean = true
): Job {
    val box = this
    val launchEpoch = box.captureLaunchEpoch()
    val generation = box.runGeneration.compute(strand) { _, current -> (current ?: -1) + 1 }!!

    val previousShouldEnd = frames.shouldend
    frames.shouldend = {
        previousShouldEnd() || box.runGeneration[strand] != generation
    }

    val previousAtEndStart = frames.onAtEndStart
    val previousAtEndFinish = frames.onAtEndFinish
    val previousShouldCancelAtEnd = frames.shouldCancelAtEnd

    // `a + b` forwards up to three end phases (both children and the parent) to these hooks. Count
    // them, so the box reports "ending" once per stop and the fence is restored when the last ends.
    val activeEndPhases = java.util.concurrent.ConcurrentHashMap.newKeySet<Job>()

    frames.onAtEndStart = onAtEndStart@{ endJob ->
        // The end phase registers against the epoch *now*, not `launchEpoch`: stop bumps the epoch
        // and it is stop's cancellation that creates this job. See Box.registerEndPhaseJob.
        if (!box.registerEndPhaseJob(endJob)) return@onAtEndStart
        previousAtEndStart(endJob)
        val first = synchronized(activeEndPhases) { activeEndPhases.isEmpty().also { activeEndPhases.add(endJob) } }
        if (!first) return@onAtEndStart
        val endingGeneration = box.runGeneration[strand] ?: generation
        frames.shouldCancelAtEnd = {
            previousShouldCancelAtEnd() || box.runGeneration[strand] != endingGeneration
        }
        // Only claim the running state if a newer launch has not already taken this strand; see the
        // same guard in registerFramesReturnValue.
        val holder = box.currentRunningStates[strand]
        if (holder == null || holder.watermark <= generation) {
            box.currentRunningStates[strand] = RunningState(generation, "ending")
            if (reportRunning) {
                sendToDocument(box, Message("is-running").payload(IsRunning(box.id, true, generation, strand, "ending")))
            }
        }
    }
    frames.onAtEndFinish = { endJob ->
        previousAtEndFinish(endJob)
        box.jobs.remove(endJob)
        val last = synchronized(activeEndPhases) { activeEndPhases.remove(endJob) && activeEndPhases.isEmpty() }
        if (last) frames.shouldCancelAtEnd = previousShouldCancelAtEnd
    }

    val launchJob = inMain(Box.boxContextElement(box) + ProfileOrigin(box, strand)) {
        Box.withBoxContext(box) {
            if (!box.isLaunchEpochCurrent(launchEpoch)) return@withBoxContext
            box.currentRunningStates[strand] = RunningState(generation, mode)
            if (reportRunning) {
                sendToDocument(box, Message("is-running").payload(IsRunning(box.id, true, generation, strand, mode)))
            }

            val job = coroutineContext[Job]
            frames.job = job

            try {
                frames.body()
            } catch (e: CancellationException) {
            } catch (t: Throwable) {
                lprintln("error,execution", t.stackTraceToString())
                box.displayError(t.message ?: t.javaClass.name)
            } finally {
                if (box.currentRunningStates[strand]?.watermark == generation) {
                    box.currentRunningStates.remove(strand)
                }
                if (reportRunning) {
                    sendToDocument(box, Message("is-running").payload(IsRunning(box.id, false, generation, strand, mode)))
                }
            }
        }
    }
    box.registerLaunchJob(launchJob, launchEpoch)
    launchJob.invokeOnCompletion {
        box.jobs.remove(launchJob)
    }
    return launchJob
}

fun Box.launchFrames(
    strand: String = "frames",
    mode: String = "frames",
    reportRunning: Boolean = true,
    block: suspend Frames.() -> Unit
): Job = launchFrames(frames(block), strand = strand, mode = mode, reportRunning = reportRunning)

/**
 * Run two Frame programs in parallel. Each child advances as the parent advances,
 * and cancellation of the parent stops both children.
 *
 * **The children run their own [body], so they need the parent's fences.** A launcher installs
 * [Frames.shouldend], [Frames.onAtEndStart], [Frames.onAtEndFinish] and [Frames.shouldCancelAtEnd]
 * on whatever `Frames` it was handed — here, the combined one. The children are reached only through
 * `body()`, so they used to keep the defaults, and the `onAtEndStart = {}` default is the one that
 * mattered: a child's end job was never registered with the box, so nothing could cancel it. A child
 * `.end { }` that looped on `frame()` ran on the Runloop forever, through any number of stops. This
 * forwards all four, so a child is fenced exactly as the parent is.
 *
 * The forwarding is deliberately *lazy* — each child reads the parent's current hook rather than a
 * copy — because a launcher installs those hooks after this function has returned.
 *
 * It also means `+` **writes to its operands**, so a `Frames` cannot be composed twice: in
 * `val c1 = a + b; val c2 = a + d`, `a`'s fences end up pointing at `c2`. Composing twice was already
 * wrong — both parents would drive the same `a.body()` and share its `frameNumber` — so this narrows
 * nothing, but it is now wrong in a second way.
 *
 * Up to three end phases (both children and the parent) forward to the same
 * `onAtEndStart`/`onAtEndFinish` pair. The launcher counts them, so the box reports `"ending"` once
 * per stop and restores `shouldCancelAtEnd` only when the last of them has finished.
 */
operator fun Frames.plus(other: Frames): Frames {
    val left = this
    val parent = frames combined@{
        coroutineScope {
            val a = launch(start = CoroutineStart.UNDISPATCHED) { left.body() }
            val b = launch(start = CoroutineStart.UNDISPATCHED) { other.body() }

            try {
                while (a.isActive || b.isActive) {
                    if (!this@combined.frame()) break
                }
            } finally {
                a.cancel()
                b.cancel()
            }
        }
    }

    listOf(left, other).forEach { child ->
        child.shouldend = { parent.shouldend() }
        child.shouldCancelAtEnd = { parent.shouldCancelAtEnd() }
        child.onAtEndStart = { endJob -> parent.onAtEndStart(endJob) }
        child.onAtEndFinish = { endJob -> parent.onAtEndFinish(endJob) }
    }

    return parent
}

@OptIn(InternalCoroutinesApi::class)
class Framer : CoroutineDispatcher() {

    private val queueLock = Any()
    private var nextList = LinkedTransferQueue<Pair<CoroutineContext, Runnable>>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        synchronized(queueLock) {
            nextList.add(context to block)
        }
//        println(" framer will dispatch $context $block $nextList ${nextList.size} ${System.identityHashCode(this)}")
    }


    /**
     * The lists the [frame] calls on this thread's stack have taken and not finished, outermost
     * first. Per thread: nesting is a property of one stack (the runloop's, nearly always; a
     * `run-jvm-main` smoke pumps from its own thread).
     */
    private val drainingHere = ThreadLocal.withInitial { ArrayList<LinkedTransferQueue<Pair<CoroutineContext, Runnable>>>() }

    /**
     * Runs what was dispatched before this call; what those blocks dispatch waits for the next.
     *
     * Re-entrant. Something that pumps the runloop from *inside* a block this is running — a
     * `propUp` pull (`ReactiveRuns.pull`), the docs UI driver's `idle` — calls [frame] again. That
     * nested call first finishes the lists the outer calls took, in order, and only then takes new
     * work. Without that, work already taken by the outer call (a supplier's launch queued just
     * behind the block now pumping) could never run inside the nested pump, and a pump waiting
     * for it waited forever. Measured 2026-10-09 by `reactive_props_scenarios.py
     * up_concurrent_join`: a 120 s hang, every time.
     */
    @OptIn(ExperimentalAtomicApi::class)
    fun frame(): Int {
        var c = 0
        val draining = drainingHere.get()
        // Outer lists first: they were taken earlier, so their blocks go first.
        for (outer in draining.toList()) c += drain(outer)
        val currentList = synchronized(queueLock) {
            val current = nextList
            nextList = LinkedTransferQueue()
            current
        }
        draining.add(currentList)
        try {
            c += drain(currentList)
        } finally {
            draining.removeAt(draining.lastIndex)
        }
//        if (c == 0) print(".") else print(":")
        return c
    }

    @OptIn(ExperimentalAtomicApi::class)
    private fun drain(list: LinkedTransferQueue<Pair<CoroutineContext, Runnable>>): Int {
        var c = 0
        var n = list.poll()
        while (n != null) {
            c++
            try {
                isMain.store(true)
                CoroutineProfiles.resume(n.first, n.second)
            } catch (ex: Throwable) {
                ex.printStackTrace()
            } finally {
                isMain.store(false)
            }
            n = list.poll()
        }
        return c
    }

}

fun (suspend () -> Unit).then(next: suspend () -> Unit): (suspend () -> Unit) {
    val first = this
    return suspend {
        first()
        next()
    }
}


/**
 * Scope available inside `generator { ... }`.
 *
 * - Call `yield(out)` to emit a value to the caller.
 * - `yield(out)` SUSPENDS and RETURNS the next input value that is sent in
 *   via `Generator.next(input)`.
 */
class GeneratorScope<In, Out>(
    private val onYield: (Out, Continuation<In>) -> Unit
) {
    suspend fun yield(value: Out): In =
        suspendCoroutine { cont: Continuation<In> ->
            onYield(value, cont)
        }

    /**
     * Convenience `yield()` without value — yields `true`.
     * Only valid for generators whose output type is `Boolean`;
     * any other output type will fail at runtime with a ClassCastException.
     */
    @Suppress("UNCHECKED_CAST")
    suspend fun yield(): In =
        suspendCoroutine { cont: Continuation<In> ->
            onYield(true as Out, cont)
        }
}

/**
 * Python-style generator that supports `yield(out)` / `send(input)`-like behavior.
 *
 * Usage:
 *   val gen = generator<Float, Boolean> { ... }
 *   val firstOut = gen.start()
 *   val nextOut  = gen.next(dt)
 */
class Generator<In, Out> internal constructor(
    private val block: suspend GeneratorScope<In, Out>.() -> Unit
) {
    private val scope = GeneratorScope<In, Out> { value, cont ->
        pendingOutput = value
        waitingContinuation = cont
    }

    private var started = false
    private var completed = false
    private var failure: Throwable? = null

    private var pendingOutput: Out? = null
    private var waitingContinuation: Continuation<In>? = null

    companion object {
        @OptIn(ExperimentalAtomicApi::class)
        val isMain: AtomicBoolean = AtomicBoolean(false)
    }

    /**
     * Starts the coroutine and runs until the first `yield`.
     * Returns the first yielded value, or null if the generator completed
     * without yielding anything.
     */
    fun start(): Out? {
//        check(!started) { "Generator already started" }
        started = true

        block.startCoroutine(scope, object : Continuation<Unit> {
            override val context: CoroutineContext = EmptyCoroutineContext

            override fun resumeWith(result: Result<Unit>) {
                completed = true
                failure = result.exceptionOrNull()
            }
        })

        return pollOutput()
    }

    /**
     * Resume after a `yield`, providing the next input.
     * Returns the next yielded value, or null if the generator has completed.
     */
    fun next(input: In): Out? {
        check(started) { "Call start() before next()" }
        if (completed) return null

        val cont = waitingContinuation
            ?: error("Generator is not currently suspended at yield()")

        waitingContinuation = null
        cont.resume(input)

        return pollOutput()
    }

    /** Resume a suspended generator with cancellation so its finally blocks can release resources. */
    internal fun cancel() {
        if (completed) return
        val continuation = waitingContinuation
        waitingContinuation = null
        continuation?.resumeWith(Result.failure(CancellationException("Generator cancelled")))
        completed = true
        pendingOutput = null
        val thrown = failure
        failure = null
        if (thrown != null && thrown !is CancellationException) throw thrown
    }

    val isCompleted: Boolean
        get() = completed && failure == null

    private fun pollOutput(): Out? {
        // Propagate any exception from inside the generator
        failure?.let { throw it }

        if (completed && pendingOutput == null) {
            return null
        }

        val out = pendingOutput
        pendingOutput = null
        return out
    }
}

/**
 * `sequence { ... }`-style helper.
 *
 * Inside the block you can:
 *   val input: In = yield(out)
 */
@JvmName("generator_2")
fun <In, Out> generator2(
    block: suspend GeneratorScope<In, Out>.() -> Unit
): Generator<In, Out> = Generator(block)

/**
 * Convenience overload when you don't need to send inputs.
 * Input type is `Unit`, so `yield(out)` just returns `Unit`.
 */
@JvmName("generator_1")
fun <Out> generator(
    block: suspend GeneratorScope<Unit, Out>.() -> Unit
): Generator<Unit, Out> = Generator(block)

/**
 * Convenience overload when you don't need to send outputs.
 * Input type is `Unit`, so `yield(out)` just returns `Unit`.
 */
fun <In> gather(
    block: suspend GeneratorScope<In, Boolean>.() -> Unit
): Generator<In, Boolean> = Generator(block)

/* -------------------------------------------------------------------------- */
/*                                COMBINATORS                                 */
/* -------------------------------------------------------------------------- */

/**
 * Sequential composition: (this + other)
 *
 * Drives `this` to completion, then `other`, sharing the same input/output
 * types.
 *
 * Both generators are assumed to be "fresh" (not yet started) when composed.
 */
operator fun <In, Out> Generator<In, Out>.plus(
    other: Generator<In, Out>
): Generator<In, Out> = generator2<In, Out> {
    // First, run the left generator
    var out = this@plus.start()
    while (out != null) {
        val input: In = yield(out)
        out = this@plus.next(input)
    }

    // Then, run the right generator
    out = other.start()
    while (out != null) {
        val input: In = yield(out)
        out = other.next(input)
    }
}

/**
 * Parallel / lockstep composition: (this % other)
 *
 * Both generators receive the same input `In` each step.
 * On each step, yields a Pair of their outputs (OutA, OutB).
 *
 * The combined generator stops when EITHER underlying generator completes
 * (zip-style semantics).
 */
operator fun <In, A, B> Generator<In, A>.rem(
    other: Generator<In, B>
): Generator<In, Pair<A, B>> = generator2<In, Pair<A, B>> {
    var outA = this@rem.start()
    var outB = other.start()

    // Zip-style: stop when either side finishes
    while (outA != null && outB != null) {
        val combined = outA to outB
        val input: In = yield(combined)

        outA = this@rem.next(input)
        outB = other.next(input)
    }
}

fun <In, Out, Out2> Generator<In, Out>.map(m: (Out) -> (Out2)) = generator2<In, Out2> {
    var a = this@map.start()
    while (a != null) {
        a = this@map.next(yield(m(a)))
    }
}

infix fun <In, Out, Out2> Generator<In, Out>.pipe(g: Generator<Out, Out2>) = generator2<In, Out2> {
    var a: Out? = this@pipe.start() ?: return@generator2
    val b: Out2 = g.start() ?: return@generator2

    while (a != null) {
        val o = g.next(a) ?: break

        val i = yield(o)
        a = this@pipe.next(i)
    }
}
