package afield.lang.logo

import kotlin.math.floor
import kotlin.random.Random

/**
 * A Logo interpreter whose turtles leave [afield.geometry.path.FLine]s.
 *
 * The language is Berkeley Logo's: prefix calls without parentheses, read by how many inputs each
 * procedure takes; `"word` and `:variable`; lists that are data until `run`, `repeat` or `if` runs them;
 * and dynamic scope, where a procedure sees and can change its caller's local variables. Written from
 * the Berkeley Logo manual (https://people.eecs.berkeley.edu/~bh/usermanual) and from "I'm in love with
 * the Logo" (https://hitogata.neocities.org/Logo).
 *
 * **It keeps its own stack.** Each running program is a [LogoProcess] holding a list of frames, and
 * [LogoProcess.step] does one small piece of work. That is what lets a program be paused between any two
 * calls and drawn a frame at a time, shown with its call stack while it runs, and stopped with a message
 * when a recursion has no end. A procedure's last call replaces its frame, so `to spiral … spiral :n + 1`
 * can go on for ever.
 *
 * **Time is virtual.** Moving a turtle takes `distance / speed` seconds of its process's clock, `wait`
 * takes what it says, and the process whose clock is furthest behind always goes next. Run to the end at
 * once ([run]) or played against the wall clock ([advance]), several turtles therefore meet at the same places.
 */
class LogoInterpreter {

    /** Where `print`, `show` and `type` write. */
    var onOutput: (String) -> Unit = { print(it) }

    /** The turtles and what they have drawn. */
    var world = LogoWorld()
        internal set

    /** What a Logo box adds: a slider, the box's properties. Null outside a box, where those procedures say so. */
    var host: LogoHost? = null

    internal val procedures = HashMap<String, LogoProcedure>()
    internal val globals = java.util.TreeMap<String, Any>()
    internal val propertyLists = HashMap<String, LinkedHashMap<String, Any>>()
    internal var version = 0
    internal var random = Random(System.nanoTime())
    internal val processes = ArrayList<LogoProcess>()
    internal var lastError: LogoList = LogoList.EMPTY
    internal var showStack = false
    /** What was running when an error stopped it, its stack as it was. */
    internal var crashed: List<LogoProcess> = emptyList()
    /** The line `print` is on, while it is printing. */
    internal var printing: Int? = null
    internal var gensym = 0

    /** Frames a recursion may pile up before it is stopped. */
    var depthLimit = 10_000

    /** Steps [run] may take before it stops a program that has no end. */
    var stepLimit = 20_000_000L

    /** The clock the processes are being run towards, in seconds since the program started. */
    var now = 0.0
        internal set

    /** Whether any program is still running. */
    val running: Boolean get() = processes.isNotEmpty()

    // ---- the workspace, from Kotlin ----

    /** The value of global [name]: a `String`, a `Double`, a [LogoList], or null when it has none. */
    operator fun get(name: String): Any? = globals[name.lowercase()]

    /** Give global [name] a value: a number, a string, a boolean, a color, or a list of them. */
    operator fun set(name: String, value: Any) { globals[name.lowercase()] = toLogo(value) }

    /** Everything the turtles have drawn, as copies: FLines with y going down and the middle of the sheet at 0, 0. */
    val lines: List<afield.geometry.path.FLine> get() = world.lines()

    /** The names of the procedures defined with `to`. */
    val procedureNames: List<String> get() = procedures.keys.sorted()

    /** The text a procedure was defined with, or null when there is none by that name. */
    fun sourceOf(name: String): String? = procedures[name.lowercase()]?.source

    // ---- running ----

    /** Clear the drawing, send one turtle home, and stop whatever is running. Procedures and variables stay. */
    fun reset() {
        processes.clear()
        crashed = emptyList()
        now = 0.0
        world.reset()
        showStack = false
    }

    /**
     * Read [src] and leave it ready to run as a new process; its procedures are defined at once, so a program
     * may use one before the line that defines it. [firstLine] is the line of the box [src] starts on.
     */
    internal fun start(src: String, firstLine: Int = 1, valueOk: Boolean = false): LogoProcess {
        val source = LogoReader(src, firstLine).read()
        source.definitions.forEach { define(it) }
        val p = LogoProcess(this, null, now)
        p.push(SeqFrame(source.lines, valueOk))
        processes += p
        return p
    }

    /**
     * Run [src] to its end and return the value its last expression left, if any. Throws [LogoError]. When a
     * program is already running it waits while [src] runs, so a Kotlin box can speak to a moving turtle.
     */
    fun run(src: String, firstLine: Int = 1): Any? {
        if (running) return runNow(src, firstLine, LogoBudget(stepLimit))
        val p = start(src, firstLine, valueOk = true)
        val budget = LogoBudget(stepLimit)
        while (running) advance(Double.POSITIVE_INFINITY, Long.MAX_VALUE, budget)
        return p.result
    }

    /** Run [src] now, taking none of the clock, ahead of anything else that is running, which waits meanwhile. */
    internal fun runNow(src: String, firstLine: Int, budget: LogoBudget): Any? {
        val p = start(src, firstLine, valueOk = true)
        p.instantDepth = 1
        try {
            while (p.alive) { budget.spend(p); p.step() }
        } finally { processes.remove(p) }
        return p.result
    }

    /**
     * Run every process until its clock reaches [until] or [deadlineNs] of `System.nanoTime()` passes,
     * always moving the one furthest behind; or until [enough] says so. An error stops them all and is thrown.
     */
    internal fun advance(until: Double, deadlineNs: Long, budget: LogoBudget, enough: (() -> Boolean)? = null) {
        var sinceCheck = 0
        try {
            while (processes.isNotEmpty()) {
                var p = processes[0]
                var next = Double.POSITIVE_INFINITY
                for (k in 1 until processes.size) {
                    val q = processes[k]
                    if (q.clock < p.clock) { next = p.clock; p = q } else if (q.clock < next) next = q.clock
                }
                if (!p.alive) { processes.remove(p); continue }
                if (p.clock >= until) break
                val limit = minOf(until, next)
                val count = processes.size
                do {
                    budget.spend(p)
                    p.step()
                    if (enough != null && enough()) {
                        now = maxOf(now, minOf(until, p.clock))
                        if (!p.alive) processes.remove(p)
                        return
                    }
                    if (++sinceCheck >= 256) {
                        sinceCheck = 0
                        // A list run by `instant` is finished in one go, so a picture is not shown half drawn.
                        val grace = if (p.instantDepth > 0) INSTANT_GRACE_NS else 0L
                        if (deadlineNs != Long.MAX_VALUE && System.nanoTime() > deadlineNs + grace) {
                            now = maxOf(now, minOf(until, p.clock))
                            if (!p.alive) processes.remove(p)
                            return
                        }
                    }
                } while (p.alive && p.clock <= limit && processes.size == count)
                if (!p.alive) processes.remove(p)
            }
            if (until.isFinite()) now = until else processes.minOfOrNull { it.clock }?.let { now = maxOf(now, it) }
        } catch (e: LogoError) {
            crashed = processes.toList()
            processes.clear()
            throw e
        }
    }

    // ---- procedures ----

    internal fun define(d: LogoDefinition) {
        val name = d.title[0].toString().lowercase()
        if (name in LogoPrimitives.table) throw LogoError("${d.title[0]} is a primitive, and can't be redefined", d.place)
        val inputs = ArrayList<String>()
        val optional = ArrayList<Pair<String, LogoList>>()
        var rest: String? = null
        var usual = -1
        fun bare(v: Any) = v.toString().removePrefix(":").lowercase()
        for (k in 1 until d.title.size) {
            val place = d.title.places?.get(k)
            when (val t = d.title[k]) {
                is Double -> usual = t.toInt()
                is LogoList -> when {
                    t.size == 1 -> rest = bare(t[0])
                    t.size > 1 -> optional += bare(t[0]) to t.slice(1, t.size)
                }
                else -> {
                    if (!t.toString().startsWith(":")) throw LogoError("to ${d.title[0]}: inputs are written with a colon, :$t", place)
                    if (rest != null || optional.isNotEmpty()) throw LogoError("to ${d.title[0]}: :${bare(t)} must come before the optional inputs", place)
                    inputs += bare(t)
                }
            }
        }
        procedures[name] = LogoProcedure(d.title[0].toString(), inputs, optional, rest, if (usual >= 0) usual else inputs.size, d.lines, d.source, d.firstLine)
        version++
    }

    internal fun arity(name: String): LogoArity? = LogoPrimitives.table[name] ?: procedures[name]

    internal fun parse(line: LogoList): List<LogoExpr> {
        line.parsed?.let { if (line.parsedVersion == version) return it }
        val e = LogoParser(line, ::arity).parse()
        line.parsed = e
        line.parsedVersion = version
        return e
    }

    /** Kotlin's [v] as a Logo value; anything Logo has no word for becomes its text. */
    internal fun toLogo(v: Any): Any = when (v) {
        is LogoList, is LogoArray, is String -> v
        is Number -> v.toDouble()
        is Boolean -> v.toString()
        is Iterable<*> -> LogoList(v.filterNotNull().map(::toLogo))
        // A color, as setpc takes one: red, green and blue out of 100.
        is afield.math.linalg.Vector4f -> LogoList(listOf(v.x, v.y, v.z).map { it * 100.0 })
        is afield.math.linalg.Vector3f -> LogoList(listOf(v.x, v.y, v.z).map { it.toDouble() })
        is afield.math.linalg.Vector2f -> LogoList(listOf(v.x, v.y).map { it.toDouble() })
        else -> v.toString()
    }

    private companion object { const val INSTANT_GRACE_NS = 60_000_000L }
}

/** What a box gives its Logo beyond the language. */
interface LogoHost {
    /** Show a slider for the global [name], now at [value]; moving it changes the variable. */
    fun slider(name: String, from: Double, to: Double, value: Double)
    /** The box's property [name], looked for up its parents, or null. */
    fun property(name: String): Any?
    /** Set the box's own property [name]. */
    fun setProperty(name: String, value: Any)
}

/** Counts steps down, so a program with no end stops. */
internal class LogoBudget(private val limit: Long) {
    var spent = 0L
        private set
    fun spend(p: LogoProcess) {
        if (++spent > limit) throw LogoOutOfSteps("still going after ${"%,d".format(limit)} steps, so it was stopped. " +
            "Launch the box to let it run for ever, or give it a stop rule", p.place, p.procedureName)
    }
}

/**
 * Runs what has been started in [logo] to its end, a [slice] at a time, or to its beginning when it has none.
 *
 * Nothing tells a program that is meant to go on for ever from one that is only long, except running it. So
 * the sheet is kept as it was after [SECONDS] of turtle time (or [POINTS] drawn, or [STEPS] taken, if they
 * come first), and the program is run on. If it ends, its whole drawing stands. If it is still going when
 * its steps run out, the kept sheet and its variables are put back and [unfinished] is set.
 *
 * Recursion with no stop rule is still an error: it fills the stack before the steps run out, and one whose
 * calls each take so long that it can't is known by a stack a tenth of the way there. A tail call or
 * `forever` keeps the stack flat however long it goes on.
 */
internal class LogoRun(private val logo: LogoInterpreter) {
    private val budget = LogoBudget(logo.stepLimit)
    private val firstSteps = minOf(STEPS, logo.stepLimit / 10)
    private var variables: Map<String, Any> = emptyMap()

    /** The sheet as it was early on; null until the program has gone on that long. */
    var kept: LogoWorld? = null
        private set

    /** Whether the program was still going when it was stopped. */
    var unfinished = false
        private set

    private fun enough() = logo.world.drawn >= POINTS || budget.spent >= firstSteps

    /** Run until [deadlineNs]. There is more to do while [LogoInterpreter.running]. Throws [LogoError]. */
    fun slice(deadlineNs: Long) {
        try {
            if (kept == null) {
                logo.advance(SECONDS, deadlineNs, budget, ::enough)
                if (logo.running && (logo.now >= SECONDS || enough())) {
                    kept = logo.world.copy()
                    variables = logo.globals.toMap()
                    logo.world.quiet = true
                }
            } else logo.advance(Double.POSITIVE_INFINITY, deadlineNs, budget)
            if (!logo.running) {
                logo.world.quiet = false
                if (logo.world.overfull) throw logo.world.tooLarge()
            }
        } catch (e: LogoOutOfSteps) {
            logo.world.quiet = false
            logo.crashed.maxByOrNull { it.procedureDepth }?.let { p ->
                if (p.procedureDepth > logo.depthLimit / 10) throw p.tooDeep()
            }
            if (kept != null) {
                logo.globals.clear()
                logo.globals.putAll(variables)
            }
            giveUp()
        } catch (e: LogoError) {
            logo.world.quiet = false
            throw e
        }
    }

    /** Stop the program where it is and put the kept sheet back. */
    fun giveUp() {
        logo.processes.clear()
        logo.world.quiet = false
        kept?.let { logo.world = it }
        unfinished = true
    }

    companion object {
        const val SECONDS = 10.0
        const val POINTS = 20_000
        const val STEPS = 2_000_000L
    }
}

/** A procedure written in Logo. */
internal class LogoProcedure(
    val name: String, val inputs: List<String>, val optional: List<Pair<String, LogoList>>, val rest: String?,
    override val usual: Int, val lines: List<LogoList>, val source: String?, val firstLine: Int,
) : LogoArity {
    override val min: Int get() = inputs.size
    override val max: Int get() = if (rest != null) -1 else inputs.size + optional.size
}

/** A built-in procedure: [fn] returns its value, null when it has none, or [PENDING] having pushed frames that will. */
internal class LogoPrimitive(
    val name: String, override val min: Int, override val usual: Int, override val max: Int,
    val inputs: String, val help: String, val group: String, val fn: (LogoProcess, Array<Any>) -> Any?,
) : LogoArity

/** A primitive's answer when frames it pushed will produce the value. */
internal object PENDING

/** Stands for a `local` that has not been given a value. */
internal object UNBOUND

// ---- frames ----

/** One thing a [LogoProcess] is in the middle of. [step] is called when it is on top, with the last value in `p.ret`. */
internal abstract class LogoFrame {
    abstract fun step(p: LogoProcess)
    /** Undo what the frame changed; called when it finishes and when `stop`, `throw` or an error passes through it. */
    open fun leave(p: LogoProcess) {}
}

/** Runs [lines] one instruction at a time. With [valueOk], the last one's value is the list's own, as in `run [sum 1 2]`. */
internal class SeqFrame(val lines: List<LogoList>, val valueOk: Boolean) : LogoFrame() {
    constructor(line: LogoList, valueOk: Boolean) : this(listOf(line), valueOk)
    private var li = 0
    private var code: List<LogoExpr> = emptyList()
    private var i = 0
    private var running: LogoExpr? = null

    val finished: Boolean get() = i >= code.size && li >= lines.size

    override fun step(p: LogoProcess) {
        val r = p.ret
        if (running != null && r != null) {
            if (valueOk && finished) { p.pop(); return }
            throw LogoError("You don't say what to do with ${logoShow(r)}", running!!.place, p.procedureName)
        }
        while (i >= code.size) {
            if (li >= lines.size) { p.pop(); p.ret = null; return }
            code = p.logo.parse(lines[li++])
            i = 0
        }
        val e = code[i++]
        running = e
        p.eval(e)
    }
}

/** Collects the inputs of [call], evaluating those that are calls themselves. */
internal class ArgFrame(val call: LogoCall) : LogoFrame() {
    private val args = arrayOfNulls<Any>(call.args.size)
    private var i = 0
    private var waiting = false

    /** Whether this is `output` waiting on its one input: a call there is the procedure's last. */
    val outputting: Boolean get() = waiting && (call.name == "output" || call.name == "op")

    override fun step(p: LogoProcess) {
        if (waiting) {
            args[i] = p.ret ?: throw LogoError("${p.written(call.args[i])} didn't output to ${call.written}", call.args[i].place, p.procedureName)
            i++
            waiting = false
        }
        while (i < args.size) {
            val a = call.args[i]
            if (a is LogoCall) { waiting = true; p.eval(a); return }
            args[i++] = p.simple(a)
        }
        p.pop()
        @Suppress("UNCHECKED_CAST")
        p.apply(call, args as Array<Any>)
    }
}

/** A scope: names bound here are seen by everything run inside it, which is what dynamic scope means. */
internal open class ScopeFrame(val vars: HashMap<String, Any>, val outer: ScopeFrame?) : LogoFrame() {
    override fun step(p: LogoProcess) { p.pop() }
}

/** A procedure being run. [again] counts the last calls that have replaced one another here. */
internal class ProcFrame(
    val proc: LogoProcedure, vars: HashMap<String, Any>, outer: ScopeFrame?, val call: LogoCall?,
    val again: Int = 0, val asInstruction: Boolean = false, val mustOutput: Boolean = false,
) : ScopeFrame(vars, outer) {
    override fun step(p: LogoProcess) {
        p.pop()
        val r = p.ret
        if (r != null && asInstruction) throw LogoError("You don't say what to do with ${logoShow(r)}", call?.place, p.procedureName)
        if (r == null && mustOutput) throw LogoError("${call?.written ?: proc.name} didn't output to output", call?.place, p.procedureName)
    }
}

/** `repeat`, `forever`, `for`, `foreach` and the rest: [next] pushes the next turn's work or returns false when there is none. */
internal class LoopFrame(val finish: (LogoProcess) -> Any?, val next: (LogoProcess, LoopFrame) -> Boolean) : LogoFrame() {
    var turn = 0
    override fun step(p: LogoProcess) {
        turn++
        if (!next(p, this)) { p.pop(); p.ret = finish(p) }
    }
}

/** What `?` and `#` stand for while a template runs. */
internal class SlotFrame(val slots: List<Any>, val index: Int) : LogoFrame() {
    override fun step(p: LogoProcess) { p.pop() }
}

internal class CatchFrame(val tag: String) : LogoFrame() {
    override fun step(p: LogoProcess) { p.pop() }
}

/** Puts something back when the work above it is done, however it ends. */
internal class RestoreFrame(private val restore: (LogoProcess) -> Unit) : LogoFrame() {
    override fun step(p: LogoProcess) { p.pop() }
    override fun leave(p: LogoProcess) = restore(p)
}

/** Passes the value of what was pushed above it through [then]. */
internal class ThenFrame(private val then: (LogoProcess, Any?) -> Any?) : LogoFrame() {
    override fun step(p: LogoProcess) {
        p.pop()
        val r = then(p, p.ret)
        if (r !== PENDING) p.ret = r
    }
}

/** One running program: a stack of frames, the turtles it is talking to, and its own clock. */
internal class LogoProcess(val logo: LogoInterpreter, private val base: ScopeFrame?, var clock: Double) {
    val stack = ArrayList<LogoFrame>()
    var ret: Any? = null
    var result: Any? = null
        private set

    /** The turtles that hear `fd` and the rest. */
    var turtles: List<LogoTurtle> = listOf(logo.world.turtle(0))
    var instantDepth = 0

    /** The word being run. */
    var place: LogoPlace? = null
    /** `test`'s last answer. */
    var tested: Boolean? = null

    val alive: Boolean get() = stack.isNotEmpty()

    /** How many procedure calls are waiting for one above them to finish. */
    var procedureDepth = 0
        private set

    fun push(f: LogoFrame) {
        stack += f
        if (f is ProcFrame) procedureDepth++
        if (stack.size > logo.depthLimit * 6 || procedureDepth > logo.depthLimit) throw tooDeep(logo.depthLimit)
    }

    fun tooDeep(depth: Int = procedureDepth) = LogoError(
        "${procedureName ?: "this"} has called itself ${"%,d".format(depth)} deep without stopping, so it was stopped. " +
            "It needs a stop rule, like if :${procedure?.proc?.inputs?.firstOrNull() ?: "n"} < 1 [stop]", place, procedureName)

    fun pop() {
        val f = stack.removeAt(stack.size - 1)
        if (f is ProcFrame) procedureDepth--
        f.leave(this)
    }

    fun unwindTo(size: Int) { while (stack.size > size) pop() }

    /** The innermost scope, or the one the process was launched in. */
    fun scope(): ScopeFrame? {
        for (k in stack.indices.reversed()) (stack[k] as? ScopeFrame)?.let { return it }
        return base
    }

    val procedure: ProcFrame? get() {
        for (k in stack.indices.reversed()) (stack[k] as? ProcFrame)?.let { return it }
        return null
    }
    val procedureName: String? get() = procedure?.proc?.name

    fun lookup(name: String): Any? {
        var s = scope()
        while (s != null) {
            s.vars[name]?.let { return if (it === UNBOUND) null else it }
            s = s.outer
        }
        return logo.globals[name]
    }

    /** `make`: the nearest variable of that name, or a global when there is none. */
    fun assign(name: String, value: Any) {
        var s = scope()
        while (s != null) {
            if (name in s.vars) { s.vars[name] = value; return }
            s = s.outer
        }
        logo.globals[name] = value
    }

    fun written(e: LogoExpr): String = when (e) { is LogoCall -> e.written; is LogoVar -> ":" + e.written; is LogoConst -> logoShow(e.value) }

    fun simple(e: LogoExpr): Any = when (e) {
        is LogoConst -> e.value
        is LogoVar -> lookup(e.name) ?: throw LogoError("${e.written} has no value", e.place, procedureName)
        is LogoCall -> error("a call is not simple")
    }

    fun eval(e: LogoExpr) {
        if (e !is LogoCall) { ret = simple(e); return }
        for (a in e.args) if (a is LogoCall) { push(ArgFrame(e)); return }
        apply(e, Array(e.args.size) { simple(e.args[it]) })
    }

    /** One piece of work. An error inside `catch "error` is caught here; any other is thrown with its place. */
    fun step() {
        try {
            if (instantDepth == 0) clock += STEP_SECONDS
            stack[stack.size - 1].step(this)
            if (stack.isEmpty()) result = ret
        } catch (e: LogoError) {
            val placed = if (e.place != null) e else LogoError(e.message ?: "error", place, e.procedure ?: procedureName)
            val at = stack.indexOfLast { it is CatchFrame && it.tag == "error" }
            if (at < 0) throw placed
            logo.lastError = LogoList(listOf(placed.message ?: "error", placed.procedure ?: LogoList.EMPTY, (placed.place?.line ?: 0).toDouble()))
            unwindTo(at)
            ret = null
        }
    }

    fun apply(call: LogoCall, args: Array<Any>) {
        place = call.place ?: place
        val prim = LogoPrimitives.table[call.name]
        if (prim != null) {
            // A call read from a line has the right number already; one made by `map "sum` or `apply` may not.
            if (args.size < prim.min) throw LogoError("not enough inputs to ${call.written}", call.place, procedureName)
            if (prim.max in 0 until args.size) throw LogoError("too many inputs to ${call.written}", call.place, procedureName)
            ret = null
            val r = try { prim.fn(this, args) } catch (e: BadInput) {
                throw LogoError("${call.written} doesn't like ${logoShow(e.value)} as input" + (e.why?.let { ": $it" } ?: ""), call.place, procedureName)
            }
            if (r !== PENDING) ret = r
            return
        }
        val proc = logo.procedures[call.name]
            ?: throw LogoError("I don't know how to ${call.written}" + suggestion(call.name), call.place, procedureName)
        enter(proc, args, call)
    }

    private fun suggestion(name: String): String {
        if (lookup(name) != null) return " (:$name is a variable: did you leave out the colon?)"
        if (name.length < 3) return ""
        val near = (LogoPrimitives.table.keys + logo.procedures.keys).filter { it.length > 2 && oneSlip(it, name) }.minOrNull()
        return near?.let { " (did you mean $it?)" } ?: ""
    }

    fun enter(proc: LogoProcedure, args: Array<Any>, call: LogoCall?) {
        if (args.size < proc.min) throw LogoError("not enough inputs to ${proc.name}", call?.place, procedureName)
        if (proc.max in 0 until args.size) throw LogoError("too many inputs to ${proc.name}", call?.place, procedureName)
        val vars = HashMap<String, Any>()
        proc.inputs.forEachIndexed { k, n -> vars[n] = args[k] }
        var used = proc.inputs.size
        val defaults = ArrayList<Pair<String, LogoList>>()
        for ((n, default) in proc.optional) if (used < args.size) vars[n] = args[used++] else defaults += n to default
        proc.rest?.let { vars[it] = LogoList(args.drop(used)) }

        // A last call takes its caller's place. The caller's own names go with it unless they are bound again,
        // since the procedure being called can still see them.
        var top = stack.size
        val outputting = (stack.lastOrNull() as? ArgFrame)?.outputting == true
        if (outputting) top--
        while (top > 0 && (stack[top - 1] as? SeqFrame)?.let { it.finished || outputting } == true) top--
        val caller = stack.getOrNull(top - 1) as? ProcFrame
        val frame = if (caller != null) {
            for ((n, v) in caller.vars) vars.putIfAbsent(n, v)
            unwindTo(top - 1)
            ProcFrame(proc, vars, caller.outer, call, if (caller.proc === proc) caller.again + 1 else 0,
                !outputting || caller.asInstruction, outputting || caller.mustOutput)
        } else ProcFrame(proc, vars, scope(), call)
        push(frame)
        push(SeqFrame(proc.lines, valueOk = false))
        for ((n, default) in defaults.reversed()) {
            push(ThenFrame { _, v -> vars[n] = v ?: throw LogoError("the default for :$n has no value", call?.place, proc.name); null })
            push(SeqFrame(default, valueOk = true))
        }
        ret = null
    }

    /** `output` and `stop`: leave the procedure being run with [value]. */
    fun leaveProcedure(value: Any?, word: String) {
        val at = stack.indexOfLast { it is ProcFrame }
        if (at < 0) throw LogoError("$word only works inside a procedure", place)
        unwindTo(at + 1)
        ret = value
    }

    /** Run [template] on [slots]: a procedure's name, `[[x y] …]`, or a list with `?` in it. */
    fun template(template: Any, slots: List<Any>, index: Int = 1, valueOk: Boolean = true) {
        ret = null
        if (template !is LogoList) {
            val name = logoShow(template)
            if (!valueOk) push(DiscardFrame(place))
            apply(LogoCall(name.lowercase(), name, emptyList(), place), slots.toTypedArray())
            return
        }
        val names = template.raw.firstOrNull() as? LogoList
        when {
            names != null && template.size > 1 && template.raw.drop(1).all { it is LogoList } -> {
                val proc = LogoProcedure("[]", names.values.map { it.toString().removePrefix(":").lowercase() }, emptyList(), null, names.size,
                    template.raw.drop(1).map { it as LogoList }, null, 0)
                enter(proc, slots.toTypedArray(), null)
            }
            names != null -> {
                val vars = HashMap<String, Any>()
                names.values.forEachIndexed { k, n ->
                    vars[n.toString().removePrefix(":").lowercase()] = slots.getOrNull(k) ?: throw LogoError("not enough inputs to ${logoShow(template)}", place)
                }
                push(ScopeFrame(vars, scope()))
                push(SeqFrame(template.slice(1, template.size), valueOk))
            }
            else -> {
                push(SlotFrame(slots, index))
                push(SeqFrame(template, valueOk))
            }
        }
    }

    /** Take [seconds] of this process's time. */
    fun spend(seconds: Double) { if (instantDepth == 0) clock += seconds }

    private companion object {
        /** What a step costs, so a loop that never moves still lets the others have their turn. */
        const val STEP_SECONDS = 1e-7
    }
}

/** Says so when a procedure named as an instruction template leaves a value. */
internal class DiscardFrame(private val at: LogoPlace?) : LogoFrame() {
    override fun step(p: LogoProcess) {
        p.pop()
        p.ret?.let { throw LogoError("You don't say what to do with ${logoShow(it)}", at, p.procedureName) }
    }
}

/** Thrown by a primitive that can't use [value]; reported as `fd doesn't like hello as input`. */
internal class BadInput(val value: Any, val why: String? = null) : RuntimeException(null, null, false, false)

/** Whether [a] and [b] differ by one changed, missing, added or swapped letter. */
private fun oneSlip(a: String, b: String): Boolean {
    if (a.length == b.length) {
        val d = a.indices.filter { a[it] != b[it] }
        return d.size == 1 || (d.size == 2 && d[1] == d[0] + 1 && a[d[0]] == b[d[1]] && a[d[1]] == b[d[0]])
    }
    val (s, l) = if (a.length < b.length) a to b else b to a
    return l.length - s.length == 1 && l.indices.any { l.removeRange(it, it + 1) == s }
}

internal fun isWhole(v: Double) = v == floor(v)
