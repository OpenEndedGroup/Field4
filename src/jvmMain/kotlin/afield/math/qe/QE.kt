package afield.math.qe

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.graalvm.polyglot.Context
import org.graalvm.polyglot.Engine
import org.graalvm.polyglot.HostAccess
import org.graalvm.polyglot.Source
import org.graalvm.polyglot.Value
import org.graalvm.polyglot.proxy.ProxyExecutable

/** UTF-16 offsets in the original sentence, with an exclusive upper bound. */
data class QESpan(val start: Int, val end: Int) {
    operator fun contains(offset: Int) = offset in start until end
    fun text(source: String) = source.substring(start, end)
}

/** IDs start at one. Parent IDs always precede their child in the same trace. */
data class QEStep(
    val id: Int,
    val rule: String,
    val text: String,
    val parents: List<Int>,
    val span: QESpan?
)

enum class QEState { RUNNING, COMPLETE, FAILED, CANCELLED, TIMED_OUT }

/** A detached prefix of one execution, including partial work after a failure. */
class QETrace internal constructor(
    val source: String,
    val steps: List<QEStep>,
    val state: QEState,
    val result: String?,
    val error: String?
) {
    operator fun get(id: Int): QEStep = steps[id - 1]
    fun parents(id: Int) = this[id].parents.map(::get)
    val edges: Sequence<Pair<Int, Int>>
        get() = steps.asSequence().flatMap { child -> child.parents.map { it to child.id } }

    private val outgoing by lazy { edges.groupBy({ it.first }, { it.second }) }

    fun children(id: Int) = outgoing[this[id].id].orEmpty().map(::get)

    private fun walk(id: Int, forward: Boolean): List<QEStep> {
        val seen = BooleanArray(steps.size + 1)
        val pending = ArrayDeque<Int>()
        pending.add(this[id].id)
        while (pending.isNotEmpty()) {
            val current = pending.removeLast()
            if (seen[current]) continue
            seen[current] = true
            pending.addAll(if (forward) outgoing[current].orEmpty() else this[current].parents)
        }
        return steps.filter { seen[it.id] }
    }

    /** Both walks include the selected step, in emission order. */
    fun ancestry(id: Int) = walk(id, false)
    fun downstream(id: Int) = walk(id, true)
    fun spans(id: Int) = ancestry(id).mapNotNull { it.span }.distinct().sortedBy { it.start }
    fun origins(id: Int) = spans(id).map { it.text(source) }
    fun affectedBy(offset: Int): List<QEStep> {
        val affected = BooleanArray(steps.size + 1)
        return steps.filter { step ->
            val hit = step.span?.contains(offset) == true || step.parents.any { affected[it] }
            affected[step.id] = hit
            hit
        }
    }
}

/** Poll from Field's own frame loop. No guest values or worker callbacks escape. */
class QEJob internal constructor(private val source: String, timeoutMillis: Long) : AutoCloseable {
    private val lock = Any()
    private val steps = mutableListOf<QEStep>()
    private val finished = CountDownLatch(1)
    private var state = QEState.RUNNING
    private var result: String? = null
    private var error: String? = null
    private var active: Context? = null

    val done get() = finished.count == 0L

    fun snapshot() = synchronized(lock) { QETrace(source, steps.toList(), state, result, error) }

    /** Pass the last consumed ID, or zero before the first frame. */
    fun stepsAfter(id: Int) = synchronized(lock) { steps.subList(id, steps.size).toList() }

    fun await(): QETrace {
        finished.await()
        return snapshot()
    }

    private fun finish(status: QEState, answer: String?, message: String?): Context? =
        synchronized(lock) {
            if (state != QEState.RUNNING) return@synchronized null
            state = status
            result = answer
            error = message
            finished.countDown()
            active
        }

    private fun stop(status: QEState, message: String) {
        val context = finish(status, null, message) ?: return
        // Closing a guest can wait for a safepoint. Keep it off the caller's frame.
        Thread.startVirtualThread { context.close(true) }
    }

    fun cancel() = stop(QEState.CANCELLED, "Cancelled")
    override fun close() = cancel()

    private fun runGuest() {
        try {
            QE.context().use { ctx ->
                synchronized(lock) {
                    if (state != QEState.RUNNING) return
                    active = ctx
                }
                val entry = ctx.eval(QE.program)
                val emit = ProxyExecutable { args ->
                    val step = decode(args[0])
                    synchronized(lock) {
                        if (state == QEState.RUNNING) steps.add(step)
                    }
                    null
                }
                val answer = entry.execute(source, emit).asString()
                finish(QEState.COMPLETE, answer, null)
            }
        } catch (e: Exception) {
            finish(QEState.FAILED, null, e.message ?: e.javaClass.simpleName)
        } finally {
            synchronized(lock) { active = null }
            finish(QEState.FAILED, null, "Engine stopped unexpectedly")
        }
    }

    private fun decode(value: Value): QEStep {
        val parents = value.getMember("parents")
        val span = value.getMember("span")
        return QEStep(
            value.getMember("id").asInt(),
            value.getMember("rule").asString(),
            value.getMember("text").asString(),
            List(parents.arraySize.toInt()) { parents.getArrayElement(it.toLong()).asInt() },
            if (span.isNull) null else QESpan(span.getArrayElement(0).asInt(), span.getArrayElement(1).asInt())
        )
    }

    init {
        require(timeoutMillis > 0) { "Expected a positive timeout" }
        Thread.startVirtualThread {
            if (!finished.await(timeoutMillis, TimeUnit.MILLISECONDS)) {
                stop(QEState.TIMED_OUT, "Exceeded $timeoutMillis ms")
            }
        }
        Thread.startVirtualThread { runGuest() }
    }
}

/** Real quadratic virtual substitution using the same bundled engine as the Field panel. */
object QE {
    private val engine by lazy { Engine.newBuilder("js").build() }

    internal fun context(): Context =
        Context.newBuilder("js")
            .engine(engine)
            .allowHostAccess(HostAccess.NONE)
            .allowHostClassLookup { false }
            .build()

    internal val program: Source by lazy {
        val resource = checkNotNull(QE::class.java.getResourceAsStream("/qe-engine.js")) {
            "Missing qe-engine.js on the Field classpath"
        }
        val js = resource.bufferedReader().use { it.readText() }
        // Select the engine's CommonJS export. Sentence text only crosses as an argument.
        Source.newBuilder("js", "(function(module){\n$js\nreturn module.exports\n})({})", "qe-engine.js")
            .buildLiteral()
    }

    fun start(source: String, timeoutMillis: Long = 12_000) = QEJob(source, timeoutMillis)

    /** Blocking convenience for scripts. Use start on interactive render paths. */
    fun compile(source: String, timeoutMillis: Long = 12_000): QETrace =
        start(source, timeoutMillis).use { it.await() }
}
