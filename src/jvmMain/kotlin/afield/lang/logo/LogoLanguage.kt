package afield.lang.logo

import afield.app.protocol.Completion
import afield.app.protocol.CompletionRequest
import afield.app.protocol.Execute
import afield.app.protocol.IsRunning
import afield.app.protocol.Message
import afield.app.protocol.Metadata
import afield.app.protocol.Output
import afield.app.protocol.payload
import afield.app.protocol.send
import afield.app.server.thisSession
import afield.document.graph.Box
import afield.document.properties.Delegation
import afield.document.properties.inheritedPropertyRaw
import afield.geometry.path.FLine
import afield.runtime.MainLanguageRuntime
import afield.runtime.TopologyWatcher
import afield.runtime.applyRuntimeToggle
import afield.runtime.execution.BoxExecution
import afield.runtime.execution.ExecutionTrace
import afield.document.graph.RunningState
import afield.runtime.execution.advanceRunGenerations
import afield.runtime.execution.clearErrorStatus
import afield.runtime.execution.configureOutputProxies
import afield.runtime.execution.dispatchExecutionOutput
import afield.runtime.isMainLanguage
import afield.runtime.lifecycle.AnimationClock
import afield.runtime.lifecycle.BoxRunScopes
import afield.runtime.lifecycle.RunsAt
import afield.runtime.lifecycle.RunScope
import afield.runtime.lifecycle.Runloop
import afield.runtime.lifecycle.early
import afield.runtime.lifecycle.inMain
import afield.runtime.lifecycle.plugins
import afield.runtime.registerMainLanguageRuntime
import afield.ui.escapeHtmlText
import afield.ui.output.SliderConfig
import afield.ui.output.sliders as showSliders
import afield.ui.visualization.LinesDragEvent
import afield.ui.visualization.LinesFraming
import afield.ui.visualization.lines
import kotlinx.coroutines.yield

/**
 * Logo as a Field box language: set a box's Main Language to Logo and its children hold Logo, run by
 * [LogoInterpreter].
 *
 * - **Run** starts from a clean sheet with one turtle at home, runs the box to its end and shows what was
 *   drawn in the `logo` panel. It works a few milliseconds of each frame, so a long program never holds
 *   Field up. One that has not ended after twenty million steps is stopped, and the box shows its first
 *   seconds with a note to launch it ([LogoRun]); recursion without a stop rule is an error.
 * - **Launch** runs the same program at the turtle's own speed, drawing every frame, until it ends or is
 *   stopped. `forever` and a procedure whose last act is to call itself go on until then.
 * - **A selection** runs in the same Logo without clearing anything, and shows the value of an expression.
 *   While a launched program is running that changes it as it goes: run a new `to … end`, or a new `make`,
 *   and the turtle takes it up the next time it gets there.
 * - Procedures and variables stay from run to run, as they do in Logo.
 */
class LogoExecution(val inside: Box) : BoxExecution {

    /** This box's Logo; its procedures and variables outlive each run. */
    val logo = LogoInterpreter()

    override val languageName: String get() = "logo"

    private class Shown(val from: Double, val to: Double)
    private val sliders = LinkedHashMap<String, Shown>()
    private var scope: RunScope? = null
    private var program = ""
    private var programLine = 1
    private var watching = false
    private var rerunning = false
    private var stackShown = false
    private var nextDraw = 0L

    init {
        logo.host = object : LogoHost {
            override fun slider(name: String, from: Double, to: Double, value: Double) {
                val shown = sliders[name]
                // A program that runs again keeps the slider being dragged.
                if (shown != null && shown.from == from && shown.to == to) return
                sliders[name] = Shown(from, to)
                RunScope.withCurrent(scope) { inside.showSliders("controls", *sliders.map { (n, s) ->
                    val at = if (n == name) value else (logo[n] as? Double ?: s.from).coerceIn(s.from, s.to)
                    n to SliderConfig(n, s.from, s.to, step = (s.to - s.from) / 1000, initialValue = at) { v -> inMain { moved(n, v) } }
                }.toTypedArray()) }
            }
            override fun property(name: String): Any? = inheritedPropertyRaw(inside, name)
            override fun setProperty(name: String, value: Any) = inside.setPropertyRaw(name, value)
        }
    }

    override fun executeAll(inside: Box, execute: Execute, reply: (Message) -> Unit) = begin(inside, execute, execute.code, "run", execute.strand, reply, launch = false)

    override fun launchAll(inside: Box, execute: Execute, code: String, strand: String, reply: (Message) -> Unit) =
        begin(inside, execute, code, "launch", strand, reply, launch = true)

    override fun executeFragment(inside: Box, execute: Execute, reply: (Message) -> Unit) {
        val originSession = thisSession.get()
        val trace = ExecutionTrace.forEngine(inside, execute, "fragment", reply)
        inMain {
            configureOutputProxies(inside, trace.reply, originSession)
            clearErrorStatus(inside, trace.reply, originSession)
            printTo(execute)
            logo.world.note = null
            val value = try {
                logo.runNow(execute.code, execute.line + 1, LogoBudget(FRAGMENT_STEPS))
            } catch (e: LogoError) {
                draw(Double.POSITIVE_INFINITY)
                fail(e, execute, trace)
                return@inMain
            }
            if (!watching) draw(Double.POSITIVE_INFINITY, always = false)
            ok(value, execute, execute.code, trace, originSession)
        }
    }

    private fun printTo(execute: Execute) {
        logo.onOutput = { text -> if (!rerunning) inside.output.proxy(text, text.endsWith("\n"), (logo.printing ?: execute.line).coerceAtLeast(0)) }
    }

    private fun fail(e: LogoError, execute: Execute, trace: ExecutionTrace?) {
        inside.displayError(e.full, "code", e.place?.line ?: (execute.line + 1))
        trace?.finish(false, e.full)
    }

    private fun ok(value: Any?, execute: Execute, code: String, trace: ExecutionTrace, originSession: io.ktor.websocket.WebSocketSession?, unfinished: Boolean = false) {
        dispatchExecutionOutput(inside, trace.reply,
            Output(uid = inside.id, line = execute.line + code.trimEnd('\n').split("\n").size, kind = "ok",
                html = if (unfinished) "This is how it begins. $LAUNCH_IT" else if (value == null) "ok" else "<b>${escapeHtmlText(logoShow(value))}</b>", frame = Runloop.runLoop.frame.toInt()),
            originSession = originSession)
        trace.finish(true)
    }

    private fun nextGeneration(strand: String) = (inside.runGeneration.getOrPut(strand) { -1 } + 1).also { inside.runGeneration[strand] = it }

    private fun begin(inside: Box, execute: Execute, code: String, mode: String, strand: String, reply: (Message) -> Unit, launch: Boolean) {
        val originSession = thisSession.get()
        val trace = ExecutionTrace.forEngine(inside, execute, mode, reply)
        inMain {
            configureOutputProxies(inside, trace.reply, originSession)
            val generation = nextGeneration(strand)
            clearErrorStatus(inside, trace.reply, originSession)
            sliders.clear()
            // The run owns its slider callbacks, so the next run retires them.
            scope = inside.runScopes.begin(BoxRunScopes.RUN_STRAND, "run").also { inside.runScopes.supersede(it) }
            program = code
            programLine = execute.line + 1
            rerunning = false
            logo.reset()
            printTo(execute)
            try { logo.start(code, programLine) } catch (e: LogoError) { fail(e, execute, trace); return@inMain }
            fun current() = inside.runGeneration[strand] == generation
            if (!launch) {
                watching = false
                val run = LogoRun(logo)
                val error = finish(run, ::current)
                if (error != null) fail(error, execute, trace) else ok(null, execute, code, trace, originSession, run.unfinished)
                return@inMain
            }
            send(Message("is-running").payload(IsRunning(execute.uid, true, generation, strand)))
            inside.currentRunningStates[strand] = RunningState(generation, "running")
            trace.finish(true)
            watching = true
            doing = null
            try {
                val error = play(::current)
                if (error != null) fail(error, execute, null)
            } finally {
                if (current()) watching = false
                if (inside.currentRunningStates[strand]?.watermark == generation) inside.currentRunningStates.remove(strand)
                send(Message("is-running").payload(IsRunning(execute.uid, false, generation, strand)))
            }
        }
    }

    /** Do [run], a slice of each frame at a time, and draw it. One that takes a while shows how it begins meanwhile. */
    private suspend fun finish(run: LogoRun, current: () -> Boolean): LogoError? {
        doing = run
        val began = System.nanoTime()
        var early: String? = null
        var shown = false
        var error: LogoError? = null
        while (doing === run && logo.running && current()) {
            try { run.slice(System.nanoTime() + SLICE_NS) } catch (e: LogoError) { error = e; break }
            val kept = run.kept
            // The calls and variables that go with the kept drawing, while they are still what they were.
            if (kept != null && early == null) early = if (logo.showStack) logoStackHtml(logo, program, programLine) else ""
            if (logo.running && kept != null && !shown && System.nanoTime() - began > EARLY_NS) {
                shown = true
                draw(Double.POSITIVE_INFINITY, world = kept, panel = early?.ifEmpty { null })
            }
            if (logo.running) yield()
        }
        // Another run has the sheet now.
        if (doing !== run) return null
        if (logo.running) run.giveUp()
        if (run.unfinished) logo.world.note = LAUNCH_IT
        draw(Double.POSITIVE_INFINITY, panel = early?.takeIf { run.unfinished && it.isNotEmpty() })
        return error
    }
    private var doing: LogoRun? = null

    /** Run what has been started against the clock, drawing as it goes. */
    private suspend fun play(current: () -> Boolean): LogoError? {
        val budget = LogoBudget(Long.MAX_VALUE)
        var last = AnimationClock.nowSeconds()
        while (current()) {
            val t = AnimationClock.nowSeconds()
            val dt = (t - last).coerceIn(0.0, 0.1)
            last = t
            try { logo.advance(logo.now + dt, System.nanoTime() + SLICE_NS, budget) } catch (e: LogoError) {
                draw(Double.POSITIVE_INFINITY)
                return e
            }
            if (!logo.running) {
                // The last turtle may still be on its way.
                if (logo.world.turtles.all { it.t1 <= logo.now }) break
                logo.now += dt
            }
            if (System.nanoTime() >= nextDraw || AnimationClock.isFrameIndexed()) draw(logo.now)
            yield()
        }
        if (current()) draw(Double.POSITIVE_INFINITY)
        return null
    }

    /** A slider moved: set its variable and, unless the program is running to see it, run the program again. */
    private suspend fun moved(name: String, value: Double) {
        logo.globals[name] = value
        if (watching || rerunning) { again = true; return }
        // Only a selection has been run, so there is no program to run again.
        if (program.isBlank()) return
        rerunning = true
        try {
            do {
                again = false
                logo.reset()
                val generation = inside.runGeneration["default"]
                logo.start(program, programLine)
                val run = LogoRun(logo)
                // A newer value need not wait for a long program to be given up on, once there is a picture of this one.
                val error = finish(run) { inside.runGeneration["default"] == generation && !(again && run.kept != null) }
                if (error != null) { inside.displayError(error.full, "code", error.place?.line ?: programLine); break }
            } while (again)
        } catch (e: LogoError) {
            inside.displayError(e.full, "code", e.place?.line ?: programLine)
        } finally { rerunning = false }
    }
    private var again = false

    /** Show [world] as it is at [now], and with it [panel], or the calls and variables as they are. */
    private fun draw(now: Double, always: Boolean = true, world: LogoWorld = logo.world, panel: String? = null) {
        val began = System.nanoTime()
        if (!always && world.strokes.isEmpty()) return
        // A program that only prints leaves no empty sheet behind.
        if (world.strokes.isEmpty() && !watching && !world.touched && !drew) { stack(panel); return }
        drew = true
        val v = world.view(if (watching) 0.25 else 0.06)
        val wide = world.panelWidth
        inside.lines(world.picture(now, v), channel = "logo", w = wide, h = wide * v[3] / v[2], fitToSize = true, sizePanel = true,
            framing = LinesFraming.Fixed(v[0], v[1], v[2], v[3]), onDrag = { e ->
                inMain { world.mouseX = e.x; world.mouseY = -e.y; world.mouseDown = e.phase != LinesDragEvent.Phase.END }
            })
        stack(panel)
        // Drawing never takes more than a third of the time, however much there is to draw.
        nextDraw = System.nanoTime() + 2 * (System.nanoTime() - began)
    }
    private var drew = false

    private fun stack(html: String? = null) {
        if (!logo.showStack && !stackShown) return
        stackShown = logo.showStack
        inside.display("program", html ?: logoStackHtml(logo, program, programLine))
    }

    override fun stop(inside: Box) {
        watching = false
        inside.advanceRunGenerations()
    }

    override fun complete(inside: Box, completionRequest: CompletionRequest, reply: (Message) -> Unit) {
        val code = completionRequest.allCode
        val cursor = completionRequest.position.coerceIn(0, code.length)
        var start = cursor
        while (start > 0 && !code[start - 1].isWhitespace() && code[start - 1] !in "[](){}\":+-*/=<>;") start--
        val found = logoCompletions(logo, code, code.substring(start, cursor), code.getOrNull(start - 1))
        if (found.isEmpty()) return
        reply(Message("complete").payload(Completion(boundsStart = start, boundsEnd = cursor,
            metadata = found.map { (name, tail, help) -> Metadata(icon = if (help.isEmpty()) "variable" else "function", tail = tail, documentation = help, text = name, displayText = name) })))
    }

    private companion object {
        const val SLICE_NS = 10_000_000L
        const val FRAGMENT_STEPS = 2_000_000L
        const val EARLY_NS = 250_000_000L
        const val LAUNCH_IT = "Launch it to watch it keep going"
    }
}

private val NAMED_IN_CODE = Regex("""(?:^|\s|\[):([^\s\[\](){}":+\-*/=<>;]+)|(?:make|local|localmake|slider)\s+"([^\s\[\](){}":;]+)""", RegexOption.IGNORE_CASE)
private val DEFINED_IN_CODE = Regex("""^[ \t]*to[ \t]+(\S+)([^\n]*)""", setOf(RegexOption.IGNORE_CASE, RegexOption.MULTILINE))

/** What to offer for [prefix], with the character [before] it: after a colon a variable, otherwise a procedure. Name, inputs, help. */
internal fun logoCompletions(logo: LogoInterpreter, code: String, prefix: String, before: Char?): List<Triple<String, String, String>> {
    val out = ArrayList<Triple<String, String, String>>()
    if (before == ':' || before == '"') {
        val named = NAMED_IN_CODE.findAll(code).map { m -> m.groupValues[1].ifEmpty { m.groupValues[2] }.lowercase() }
        (named + logo.globals.keys).distinct().forEach { n -> out += Triple(n, logo.globals[n]?.let { logoShow(it).take(40) } ?: "variable", "") }
    } else {
        DEFINED_IN_CODE.findAll(code).forEach { out += Triple(it.groupValues[1], it.groupValues[2].trim(), "Defined in this box.") }
        logo.procedures.values.forEach { p -> out += Triple(p.name, p.inputs.joinToString(" ") { ":$it" }, p.source ?: "Defined in this box.") }
        LogoPrimitives.rows.forEach { r -> r.names.forEach { out += Triple(it, r.primitive.inputs, r.primitive.help) } }
    }
    return out.filter { it.first.startsWith(prefix, ignoreCase = true) && it.first != prefix }.distinctBy { it.first.lowercase() }.sortedBy { it.first }
}

/** This Logo box's interpreter: its variables (`logo["angle"] = 30.0`), its [LogoInterpreter.lines], and `run`. */
val Box.logo: LogoInterpreter
    get() = (ke as? LogoExecution)?.logo ?: throw IllegalStateException(
        "'$name' is not a Logo box. To get one, run Set Main Language: Logo on a box, connect another box beneath it " +
            "and write Logo there. From Kotlin, ask for that box by name: named(\"dragon\").logo",
    )

/** Everything this Logo box's turtles have drawn, as FLines to change and draw again. */
val Box.logoLines: List<FLine> get() = logo.lines

/** Marks a box as a Logo root; persisted, and set alongside `mainLanguage` by Set Main Language. */
var Box.isLogoRoot by Delegation<Boolean?>()

/** Register Logo as a main language. */
@RunsAt(early)
fun installLogoLanguage() {
    Box.ioPersistentProperties.add("isLogoRoot")
    registerMainLanguageRuntime(
        MainLanguageRuntime(
            id = "logo",
            label = "Logo",
            runtimeClass = LogoExecution::class,
            setLegacyRoot = { box, enabled -> box.isLogoRoot = enabled },
            applyTopology = ::logoTopologyNeedsUpdating,
        ),
    )
}

/** Start the watcher that keeps Logo roots' children running Logo. */
@RunsAt(plugins)
fun installLogoLanguagePlugin() {
    TopologyWatcher("logo") { logoTopologyNeedsUpdating(it) }.start()
}

/** Give every child of a Logo root a [LogoExecution], and take it back when the root goes. */
fun logoTopologyNeedsUpdating(values: Collection<Box>) {
    applyRuntimeToggle(
        boxes = values,
        isRoot = { it.isLogoRoot == true || it.isMainLanguage("logo") },
        runtimeClass = LogoExecution::class,
        newExecution = { child -> LogoExecution(child) },
        language = "Logo",
        customization = "",
        notifyCategory = "logo",
    )
}
