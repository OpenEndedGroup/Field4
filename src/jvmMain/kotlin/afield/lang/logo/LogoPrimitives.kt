package afield.lang.logo

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sqrt
import kotlin.math.truncate
import kotlin.random.Random

/**
 * Logo's built-in procedures, under Berkeley Logo's names, and the ones Field adds: several turtles at
 * once (`tell`, `ask`, `each`, `launch`, `say`, `said`), and the way out to the rest of a document
 * (`slider`, `boxprop`, `setboxprop`).
 */
internal object LogoPrimitives {

    /** Every primitive by each of its names, lower case. */
    val table: Map<String, LogoPrimitive> get() = entries
    private val entries = LinkedHashMap<String, LogoPrimitive>()

    /** One row per primitive, its other names first in [Row.names] after the main one. */
    class Row(val names: List<String>, val primitive: LogoPrimitive)
    val rows = ArrayList<Row>()

    private var group = ""

    /** Define [names] taking [usual] inputs, or [min] to [max] of them inside parentheses. */
    private fun def(names: String, inputs: String, help: String, usual: Int = inputs.split(" ").count { it.isNotEmpty() },
                    min: Int = usual, max: Int = usual, fn: (LogoProcess, Array<Any>) -> Any?) {
        val all = names.split(" ")
        val p = LogoPrimitive(all[0], min, usual, max, inputs, help, group, fn)
        rows += Row(all, p)
        all.forEach { entries[it] = p }
    }

    // ---- reading inputs ----

    fun num(v: Any): Double = v as? Double ?: (v as? String)?.let(::logoParseNumber) ?: throw BadInput(v)
    private fun int(v: Any): Int = num(v).also { if (!isWhole(it) || abs(it) > 1e9) throw BadInput(v, "it needs a whole number") }.toInt()
    fun bool(v: Any): Boolean = when ((v as? String)?.lowercase()) { "true" -> true; "false" -> false; else -> throw BadInput(v, "it needs true or false") }
    private fun list(v: Any): LogoList = v as? LogoList ?: throw BadInput(v, "it needs a list")
    private fun name(v: Any): String = if (v is LogoList || v is LogoArray) throw BadInput(v, "it needs a word") else logoShow(v).lowercase()
    private fun text(v: Any): String = if (v is LogoList || v is LogoArray) throw BadInput(v, "it needs a word") else logoShow(v)
    private fun truth(b: Boolean): Any = if (b) "true" else "false"
    private fun members(v: Any): List<Any> = when (v) { is LogoList -> v.values; is LogoArray -> v.items.toList(); else -> logoShow(v).map { it.toString() } }
    /** [items] as the same kind of thing as [like]: a word from a word's letters, a list from a list's. */
    private fun like(like: Any, items: List<Any>): Any = if (like is LogoList) LogoList(items) else items.joinToString("") { logoShow(it) }

    fun same(a: Any, b: Any): Boolean {
        if (a === b) return true
        if (a is LogoList || b is LogoList) return a is LogoList && b is LogoList && a.size == b.size && a.values.zip(b.values).all { same(it.first, it.second) }
        if (a is LogoArray || b is LogoArray) return false
        val x = a as? Double ?: logoParseNumber(a.toString())
        val y = b as? Double ?: logoParseNumber(b.toString())
        if (x != null && y != null) return x == y
        return logoShow(a).equals(logoShow(b), ignoreCase = true)
    }

    private fun wordsOf(v: Any): List<String> = if (v is LogoList) v.values.map { name(it) } else listOf(name(v))

    /** The two numbers of a position. */
    private fun point(v: Any): Pair<Double, Double> { val l = list(v); if (l.size < 2) throw BadInput(v, "a position is [x y]"); return num(l[0]) to num(l[1]) }

    // ---- turtles ----

    private fun move(p: LogoProcess, cost: (LogoTurtle) -> Double, go: (LogoTurtle, Double, Double) -> Unit): Any? {
        val t0 = p.clock
        var longest = 0.0
        for (t in p.turtles) {
            val c = if (p.instantDepth > 0) 0.0 else cost(t)
            if (c > longest) longest = c
            go(t, t0, t0 + c)
        }
        p.spend(longest)
        return null
    }

    private fun travel(p: LogoProcess, x: (LogoTurtle) -> Double, y: (LogoTurtle) -> Double): Any? {
        val world = p.logo.world
        return move(p, { distance(x(it) - it.x, y(it) - it.y) / it.speed }) { t, a, b ->
            val nx = x(t); val ny = y(t)
            if (world.edge == LogoEdge.FENCE && (abs(nx) > world.width / 2 || abs(ny) > world.height / 2)) throw LogoError("Turtle out of bounds")
            world.move(t, nx, ny, a, b)
        }
    }

    /** A turtle turns three degrees in the time it walks one unit. */
    /** Ten degrees take as long as one step, so a turn can be seen without a curve of many turns crawling. */
    private fun turnTo(p: LogoProcess, heading: (LogoTurtle) -> Double) =
        move(p, { abs(heading(it) - it.heading) / (10 * it.speed) }) { t, a, b -> p.logo.world.turn(t, heading(t), a, b) }

    private fun turtlesNamed(p: LogoProcess, v: Any): List<LogoTurtle> =
        (if (v is LogoList) v.values else listOf(v)).map { val n = int(it); if (n !in 0..999) throw BadInput(it, "turtles are numbered from 0 to 999"); p.logo.world.turtle(n) }

    private fun me(p: LogoProcess): LogoTurtle = p.turtles.firstOrNull() ?: p.logo.world.turtle(0)

    /** Where `towards` and `distance` are looking: `[x y]`, or another turtle's number. */
    private fun target(p: LogoProcess, v: Any): Pair<Double, Double> =
        if (v is LogoList) point(v) else turtlesNamed(p, v).first().let { it.x to it.y }

    private fun withTurtles(p: LogoProcess, turtles: List<LogoTurtle>) {
        val before = p.turtles
        p.push(RestoreFrame { it.turtles = before })
        p.turtles = turtles
    }

    // ---- running lists ----

    private fun runList(p: LogoProcess, v: Any, valueOk: Boolean = true): Any {
        p.ret = null
        p.push(SeqFrame(v as? LogoList ?: LogoList(listOf(v)), valueOk))
        return PENDING
    }

    private fun loop(p: LogoProcess, finish: (LogoProcess) -> Any? = { null }, next: (LogoProcess, LoopFrame) -> Boolean): Any {
        p.ret = null
        p.push(LoopFrame(finish, next))
        return PENDING
    }

    /** Give each group of slots in turn to [template], keeping what [take] wants of the answers. */
    private fun over(p: LogoProcess, template: Any, groups: List<List<Any>>, take: (Int, Any) -> Unit, finish: () -> Any?, who: String): Any =
        loop(p, { finish() }) { q, frame ->
            if (frame.turn > groups.size) false else {
                val k = frame.turn - 1
                val at = q.place
                q.push(ThenFrame { r, v -> take(k, v ?: throw LogoError("${logoShow(template)} didn't output to $who", at, r.procedureName)); null })
                q.template(template, groups[k], k + 1)
                true
            }
        }

    private fun groups(a: List<Any>): List<List<Any>> {
        val columns = a.map(::members)
        val n = columns.maxOf { it.size }
        columns.forEachIndexed { k, c -> if (c.size != n) throw BadInput(a[k], "the lists must be the same length") }
        return (0 until n).map { i -> columns.map { it[i] } }
    }

    private fun forLoop(p: LogoProcess, control: Any, body: Any, from0: Boolean = false): Any {
        val l = list(control)
        val v = l.values.firstOrNull() as? String ?: throw BadInput(control, if (from0) "write [i 10]" else "write [i 1 10] or [i 1 10 2]")
        val limits = LogoParser(l.slice(1, l.size), p.logo::arity).parse()
        if (limits.size !in (if (from0) 1..1 else 2..3)) throw BadInput(control, if (from0) "write [i 10]" else "write [i 1 10] or [i 1 10 2]")
        p.push(ThenFrame { q, got ->
            val n = (got as LogoList).values.map(::num)
            val start = if (from0) 0.0 else n[0]
            val end = if (from0) n[0] - 1 else n[1]
            val step = n.getOrNull(2) ?: if (from0 || end >= start) 1.0 else -1.0
            if (step == 0.0) throw LogoError("a for with a step of 0 would never end", q.place)
            val count = floor((end - start) / step + 1e-9)
            val vars = HashMap<String, Any>()
            q.push(ScopeFrame(vars, q.scope()))
            q.push(LoopFrame({ null }) { r, frame ->
                if (frame.turn - 1 > count) false else {
                    vars[name(v)] = start + (frame.turn - 1) * step
                    r.ret = null
                    r.push(SeqFrame(list(body), valueOk = false))
                    true
                }
            })
            q.ret = null
            PENDING
        })
        p.eval(LogoCall("list", "for", limits, p.place))
        return PENDING
    }

    private fun whileLoop(p: LogoProcess, condition: Any, body: Any, wanted: Boolean, bodyFirst: Boolean): Any {
        var done = false
        var first = bodyFirst
        return loop(p) { q, _ ->
            if (done) return@loop false
            if (first) { first = false; q.ret = null; q.push(SeqFrame(list(body), valueOk = false)); return@loop true }
            q.push(ThenFrame { r, v ->
                if (v == null) throw LogoError("${logoShow(condition)} didn't output true or false", r.place, r.procedureName)
                if (bool(v) == wanted) { r.ret = null; r.push(SeqFrame(list(body), valueOk = false)); PENDING } else { done = true; null }
            })
            q.ret = null
            q.push(SeqFrame(condition as? LogoList ?: LogoList(listOf(condition)), valueOk = true))
            true
        }
    }

    private fun repcount(p: LogoProcess): Double =
        p.stack.lastOrNull { it is CountedLoop }?.let { (it as CountedLoop).count.toDouble() } ?: -1.0

    /** `repeat` and `forever`: [times] turns, or no end when negative. */
    private class CountedLoop(val times: Double, val body: LogoList) : LogoFrame() {
        var count = 0L
        override fun step(p: LogoProcess) {
            p.ret = null
            if (times >= 0 && count >= times) { p.pop(); return }
            count++
            p.push(SeqFrame(body, valueOk = false))
        }
    }

    private fun repeat(p: LogoProcess, times: Double, body: Any): Any { p.push(CountedLoop(times, list(body))); return PENDING }

    private fun out(p: LogoProcess, text: String) { p.logo.printing = p.place?.line; try { p.logo.onOutput(text) } finally { p.logo.printing = null } }

    private fun box(p: LogoProcess): LogoHost = p.logo.host ?: throw LogoError("that needs a box in Field", p.place)

    init {
        group = "Turtle motion"
        def("forward fd", "distance", "Move the turtle ahead, drawing if its pen is down.") { p, a -> val d = num(a[0]); move(p, { abs(d) / it.speed }) { t, s, e -> p.logo.world.forward(t, d, s, e) } }
        def("back bk backward", "distance", "Move the turtle backwards without turning it.") { p, a -> val d = num(a[0]); move(p, { abs(d) / it.speed }) { t, s, e -> p.logo.world.forward(t, -d, s, e) } }
        def("right rt", "degrees", "Turn the turtle clockwise.") { p, a -> val d = num(a[0]); turnTo(p) { it.heading + d } }
        def("left lt", "degrees", "Turn the turtle anticlockwise.") { p, a -> val d = num(a[0]); turnTo(p) { it.heading - d } }
        def("setpos", "[x y]", "Move to a position, drawing if the pen is down.", usual = 1) { p, a -> val (x, y) = point(a[0]); travel(p, { x }, { y }) }
        def("setxy", "x y", "Move to x and y.") { p, a -> val x = num(a[0]); val y = num(a[1]); travel(p, { x }, { y }) }
        def("setx", "x", "Move sideways to x.") { p, a -> val x = num(a[0]); travel(p, { x }, { it.y }) }
        def("sety", "y", "Move up or down to y.") { p, a -> val y = num(a[0]); travel(p, { it.x }, { y }) }
        def("setheading seth", "degrees", "Face a heading: 0 is up, 90 is right.") { p, a ->
            val d = num(a[0])
            // The short way round, since nobody said which.
            turnTo(p) { it.heading + ((d - it.heading + 180.0).mod(360.0) - 180.0) }
        }
        def("home", "", "Go back to the middle, facing up.") { p, _ ->
            move(p, { distance(it.x, it.y) / it.speed }) { t, s, e ->
                p.logo.world.move(t, 0.0, 0.0, s, e)
                t.h0 = (t.heading + 180.0).mod(360.0) - 180.0
                t.heading = 0.0
            }
        }
        def("arc", "angle radius", "Draw part of a circle around the turtle, clockwise from its heading. The turtle stays put.") { p, a ->
            val d = num(a[0]); val r = num(a[1]); p.turtles.forEach { p.logo.world.arc(it, d, r) }; null }
        def("circle", "radius", "Draw a circle around the turtle.") { p, a -> val r = num(a[0]); p.turtles.forEach { p.logo.world.arc(it, 360.0, r) }; null }

        group = "Where the turtle is"
        def("pos", "", "The turtle's position, [x y].") { p, _ -> me(p).let { LogoList(listOf(it.x, it.y)) } }
        def("xcor", "", "How far right of the middle the turtle is.") { p, _ -> me(p).x }
        def("ycor", "", "How far above the middle the turtle is.") { p, _ -> me(p).y }
        def("heading", "", "Which way the turtle faces, in degrees clockwise from up.") { p, _ -> me(p).heading }
        def("towards", "place", "The heading from the turtle to [x y], or to the turtle with that number.") { p, a ->
            val (x, y) = target(p, a[0]); val t = me(p); (atan2(x - t.x, y - t.y) * 180 / Math.PI).mod(360.0) }
        def("distance", "place", "How far the turtle is from [x y], or from the turtle with that number.") { p, a ->
            val (x, y) = target(p, a[0]); val t = me(p); distance(x - t.x, y - t.y) }
        def("mousepos", "", "Where the mouse last pressed or dragged on the drawing, [x y].") { p, _ -> p.logo.world.let { LogoList(listOf(it.mouseX, it.mouseY)) } }
        def("buttonp button?", "", "Whether the mouse is pressed on the drawing.") { p, _ -> truth(p.logo.world.mouseDown) }

        group = "Pen and screen"
        def("penup pu", "", "Lift the pen, so moving draws nothing.") { p, _ -> p.turtles.forEach { it.penDown = false }; null }
        def("pendown pd", "", "Lower the pen.") { p, _ -> p.turtles.forEach { it.penDown = true }; null }
        def("setpencolor setpc", "color", "Set the pen's color: a number from 0 to 15, a name such as \"red, or [red green blue] out of 100.") { p, a ->
            val c = LogoColors.of(a[0]); p.turtles.forEach { it.color = c; it.colorWritten = a[0] }; null }
        def("setpensize", "width", "Set how wide the pen draws.") { p, a ->
            val w = num((a[0] as? LogoList)?.values?.firstOrNull() ?: a[0]); if (w <= 0) throw BadInput(a[0]); p.turtles.forEach { it.penSize = w }; null }
        def("hue", "degrees", "The color that far round the color wheel, as [red green blue]: 0 is red, 120 green, 240 blue.") { _, a -> LogoColors.hue(num(a[0])) }
        def("pencolor pc", "", "The pen's color, as it was set.") { p, _ -> me(p).colorWritten }
        def("pensize", "", "How wide the pen draws.") { p, _ -> me(p).penSize }
        def("pendownp pendown?", "", "Whether the pen is down.") { p, _ -> truth(me(p).penDown) }
        def("filled", "color instructions", "Run the instructions and fill the shape the turtle walked round.") { p, a ->
            val c = LogoColors.of(a[0]); val world = p.logo.world
            val at = world.strokes.size
            val walked = p.turtles.map { t -> t to ArrayList<Pair<Double, Double>>().also { it += t.x to t.y; t.outline = it } }
            p.push(RestoreFrame { walked.forEach { (t, points) -> t.outline = null; world.fill(t, points, c, at) } })
            runList(p, list(a[1]), valueOk = false)
        }
        def("label", "thing", "Write a word or list beside the turtle.") { p, a -> val s = logoPrint(a[0]); p.turtles.forEach { p.logo.world.label(it, s) }; null }
        def("setlabelheight", "height", "Set the size label writes at.") { p, a -> p.logo.world.labelHeight = num(a[0]).also { if (it <= 0) throw BadInput(a[0]) }; null }
        def("showturtle st", "", "Show the turtle.") { p, _ -> p.turtles.forEach { it.visible = true }; null }
        def("hideturtle ht", "", "Hide the turtle.") { p, _ -> p.turtles.forEach { it.visible = false }; null }
        def("shownp shown?", "", "Whether the turtle is shown.") { p, _ -> truth(me(p).visible) }
        def("clean", "", "Erase the drawing and leave the turtles where they are.") { p, _ -> p.logo.world.clean(); null }
        def("clearscreen cs", "", "Erase the drawing and send the turtles home.") { p, _ ->
            p.logo.world.clean()
            for (t in p.turtles) { t.x = 0.0; t.y = 0.0; t.heading = 0.0; t.x0 = 0.0; t.y0 = 0.0; t.h0 = 0.0; t.t1 = t.t0 }
            null
        }
        def("setbackground setbg", "color", "Color the whole sheet.") { p, a -> p.logo.world.background = LogoColors.of(a[0]); p.logo.world.backgroundWritten = a[0]; null }
        def("background bg", "", "The sheet's color, as it was set.") { p, _ -> p.logo.world.backgroundWritten }
        def("setscreen", "width height", "Fix the sheet's size, which wrap and fence keep to. It is 400 by 300 until set.") { p, a ->
            val w = num(a[0]); val h = num(a[1]); if (w <= 0) throw BadInput(a[0]); if (h <= 0) throw BadInput(a[1]); p.logo.world.setScreen(w, h); null }
        def("window", "", "Let the turtle leave the sheet; the view grows to hold it. This is how Logo starts.") { p, _ -> p.logo.world.edge = LogoEdge.WINDOW; null }
        def("wrap", "", "Bring a turtle that leaves one edge back at the other.") { p, _ -> p.logo.world.edge = LogoEdge.WRAP; null }
        def("fence", "", "Stop with an error when a turtle would leave the sheet.") { p, _ -> p.logo.world.edge = LogoEdge.FENCE; null }

        group = "Time"
        def("setspeed", "speed", "Set how many units a second the turtle walks when the box is launched. It starts at 300.") { p, a ->
            val s = num(a[0]); if (!(s > 0)) throw BadInput(a[0], "a speed is more than 0"); p.turtles.forEach { it.speed = s }; null }
        def("speed", "", "How many units a second the turtle walks.") { p, _ -> me(p).speed }
        def("wait", "sixtieths", "Do nothing for that many sixtieths of a second.") { p, a -> p.spend(num(a[0]).coerceAtLeast(0.0) / 60.0); null }
        def("instant", "instructions", "Run the instructions without taking any time over them.") { p, a ->
            p.instantDepth++
            p.push(RestoreFrame { it.instantDepth-- })
            runList(p, list(a[0]))
        }
        def("timer", "", "Seconds since the program began.") { p, _ -> p.clock }

        group = "Several turtles"
        def("tell", "turtles", "Talk to the turtle with that number from now on, or to every turtle in a list. New ones hatch in the middle.") { p, a -> p.turtles = turtlesNamed(p, a[0]); null }
        def("ask", "turtles instructions", "Have other turtles run the instructions, then go back to the ones being talked to. Outputs what the list outputs.") { p, a ->
            val body = list(a[1]); withTurtles(p, turtlesNamed(p, a[0])); runList(p, body) }
        def("each", "instructions", "Have each of the turtles being talked to run the instructions by itself, all at the same moment.") { p, a ->
            val body = list(a[0])
            val mine = p.turtles
            val began = p.clock
            var latest = began
            withTurtles(p, mine)
            loop(p, { it.clock = maxOf(latest, it.clock); null }) { q, frame ->
                latest = maxOf(latest, q.clock)
                if (frame.turn > mine.size) false else {
                    q.clock = began
                    q.turtles = listOf(mine[frame.turn - 1])
                    q.push(SeqFrame(body, valueOk = false))
                    true
                }
            }
        }
        def("who", "", "The number of the turtle being talked to, or a list when there are several.") { p, _ ->
            p.turtles.singleOrNull()?.number?.toDouble() ?: LogoList(p.turtles.map { it.number.toDouble() }) }
        def("turtles", "", "The numbers of all the turtles.") { p, _ -> LogoList(p.logo.world.turtles.map { it.number.toDouble() }) }
        def("launch", "instructions", "Start the instructions running alongside everything else, with these turtles.") { p, a ->
            val q = LogoProcess(p.logo, p.scope(), p.clock)
            q.turtles = p.turtles
            q.push(SeqFrame(list(a[0]), valueOk = false))
            if (p.logo.processes.size >= 1000) throw LogoError("a thousand programs are already running", p.place)
            p.logo.processes += q
            null
        }
        def("stopall", "", "Stop every program that is running, this one too.") { p, _ -> p.logo.processes.forEach { it.unwindTo(0) }; p.unwindTo(0); PENDING }
        def("say", "thing", "Say something, in a bubble beside the turtle, that other turtles can hear with said. say \"|| goes quiet.") { p, a -> p.turtles.forEach { it.said = a[0] }; null }
        def("said", "turtle", "What the turtle with that number last said.") { p, a -> turtlesNamed(p, a[0]).first().said }

        group = "Field"
        def("slider", "name from to start", "Put a slider for a variable in the box's output. Moving it changes the variable.") { p, a ->
            val n = name(a[0]); val from = num(a[1]); val to = num(a[2]); val start = num(a[3])
            if (!(to > from)) throw BadInput(a[2], "the slider's end must be more than its start")
            val held = (p.logo.globals[n])?.let { it as? Double ?: logoParseNumber(it.toString()) }
            val value = (held ?: start).coerceIn(from, to)
            p.logo.globals[n] = value
            box(p).slider(n, from, to, value)
            null
        }
        def("boxprop", "name", "The value of one of the box's properties, looked for up through its parents.") { p, a ->
            val n = text(a[0]); p.logo.toLogo(box(p).property(n) ?: throw LogoError("no box here has a property called $n", p.place)) }
        def("setboxprop", "name value", "Set one of the box's properties, for other boxes to read.") { p, a ->
            fun out(v: Any): Any = if (v is LogoList) v.values.map(::out) else (v as? String)?.let { logoParseNumber(it) } ?: v
            box(p).setProperty(text(a[0]), out(a[1])); null }
        def("showstack", "", "Show the program, its call stack and its variables while it runs.") { p, _ -> p.logo.showStack = true; null }
        def("hidestack", "", "Stop showing them.") { p, _ -> p.logo.showStack = false; null }

        group = "Printing"
        def("print pr", "thing", "Print a value and end the line; a list goes without its outer brackets.", min = 0, max = -1) { p, a -> out(p, a.joinToString(" ") { logoPrint(it) } + "\n"); null }
        def("show", "thing", "Print a value and end the line, with a list's brackets.", min = 0, max = -1) { p, a -> out(p, a.joinToString(" ") { logoShow(it) } + "\n"); null }
        def("type", "thing", "Print a value and stay on the line.", min = 0, max = -1) { p, a -> out(p, a.joinToString("") { logoPrint(it) }); null }

        group = "Words and lists"
        def("word", "a b", "Join words into one.", min = 0, max = -1) { _, a -> a.joinToString("") { text(it) } }
        def("list", "a b", "A list of the inputs, as they are.", min = 0, max = -1) { _, a -> LogoList(a.toList()) }
        def("sentence se", "a b", "A list of the inputs, with the members of any that are lists.", min = 0, max = -1) { _, a -> LogoList(a.flatMap { if (it is LogoList) it.values else listOf(it) }) }
        def("fput", "thing list", "The list with one more member at the front.") { _, a -> if (a[1] is LogoList) LogoList(listOf(a[0]) + list(a[1]).values) else text(a[0]) + text(a[1]) }
        def("lput", "thing list", "The list with one more member at the end.") { _, a -> if (a[1] is LogoList) LogoList(list(a[1]).values + a[0]) else text(a[1]) + text(a[0]) }
        def("first", "thing", "The first member of a list, or letter of a word.") { _, a -> members(a[0]).firstOrNull() ?: throw BadInput(a[0]) }
        def("last", "thing", "The last member or letter.") { _, a -> members(a[0]).lastOrNull() ?: throw BadInput(a[0]) }
        def("butfirst bf", "thing", "All but the first member or letter.") { _, a -> val x = a[0]; if (x is LogoList) { if (x.size == 0) throw BadInput(x); x.slice(1, x.size) } else text(x).ifEmpty { throw BadInput(x) }.drop(1) }
        def("butlast bl", "thing", "All but the last member or letter.") { _, a -> val x = a[0]; if (x is LogoList) { if (x.size == 0) throw BadInput(x); x.slice(0, x.size - 1) } else text(x).ifEmpty { throw BadInput(x) }.dropLast(1) }
        def("item", "index thing", "The member or letter at that place, counting from 1.") { _, a ->
            val i = int(a[0]); val x = a[1]
            if (x is LogoArray) x.items.getOrNull(i - x.origin) ?: throw BadInput(a[0]) else members(x).getOrNull(i - 1) ?: throw BadInput(a[0]) }
        def("count", "thing", "How many members or letters.") { _, a -> (if (a[0] is LogoList) (a[0] as LogoList).size else members(a[0]).size).toDouble() }
        def("pick", "thing", "A member at random.") { p, a -> members(a[0]).ifEmpty { throw BadInput(a[0]) }.let { it[p.logo.random.nextInt(it.size)] } }
        def("reverse", "thing", "The members or letters back to front.") { _, a -> like(a[0], members(a[0]).reversed()) }
        def("remove", "thing list", "The list without the members equal to a thing.") { _, a -> like(a[1], members(a[1]).filterNot { same(it, a[0]) }) }
        def("remdup", "thing", "The list with each member once.") { _, a -> val out = ArrayList<Any>(); members(a[0]).forEach { m -> if (out.none { same(it, m) }) out += m }; like(a[0], out) }
        def("iseq", "from to", "The whole numbers between two.") { _, a -> val f = int(a[0]); val t = int(a[1]); if (abs(t - f) > 1_000_000) throw BadInput(a[1]); LogoList((if (f <= t) (f..t) else (f downTo t)).map { it.toDouble() }) }
        def("rseq", "from to count", "That many numbers spread evenly between two.") { _, a -> val f = num(a[0]); val t = num(a[1]); val n = int(a[2]); if (n !in 2..1_000_000) throw BadInput(a[2]); LogoList(List(n) { f + (t - f) * it / (n - 1) }) }
        def("member", "thing list", "The rest of a list or word from the first place a thing appears.") { _, a ->
            if (a[1] is LogoList) { val l = list(a[1]); val i = l.values.indexOfFirst { same(it, a[0]) }; if (i < 0) LogoList.EMPTY else l.slice(i, l.size) }
            else { val i = text(a[1]).indexOf(text(a[0]), ignoreCase = true); if (i < 0) "" else text(a[1]).substring(i) } }
        def("uppercase", "word", "The word in capitals.") { _, a -> text(a[0]).uppercase() }
        def("lowercase", "word", "The word in small letters.") { _, a -> text(a[0]).lowercase() }
        def("char", "number", "The letter with that Unicode number.") { _, a -> int(a[0]).let { if (it !in 0..0x10FFFF) throw BadInput(a[0]); String(Character.toChars(it)) } }
        def("ascii", "letter", "The Unicode number of a letter.") { _, a -> text(a[0]).ifEmpty { throw BadInput(a[0]) }.codePointAt(0).toDouble() }
        def("gensym", "", "A word that has not been used: g1, g2 and so on.") { p, _ -> "g${++p.logo.gensym}" }
        def("array", "size", "An array of that many empty lists. (array 5 0) counts from 0.", min = 1, max = 2) { _, a -> val n = int(a[0]); if (n !in 0..10_000_000) throw BadInput(a[0]); LogoArray(Array(n) { LogoList.EMPTY }, if (a.size > 1) int(a[1]) else 1) }
        def("setitem", "index array value", "Change one place in an array.") { _, a -> val x = a[1] as? LogoArray ?: throw BadInput(a[1], "it needs an array"); val i = int(a[0]) - x.origin; if (i !in x.items.indices) throw BadInput(a[0]); x.items[i] = a[2]; null }
        def("listtoarray", "list", "An array with a list's members.", min = 1, max = 2) { _, a -> LogoArray(list(a[0]).values.toTypedArray(), if (a.size > 1) int(a[1]) else 1) }
        def("arraytolist", "array", "A list with an array's members.") { _, a -> LogoList((a[0] as? LogoArray ?: throw BadInput(a[0], "it needs an array")).items.toList()) }

        group = "Tests"
        def("equalp equal?", "a b", "Whether two things are the same. Also a = b.") { _, a -> truth(same(a[0], a[1])) }
        def("notequalp notequal?", "a b", "Whether they differ. Also a <> b.") { _, a -> truth(!same(a[0], a[1])) }
        def("lessp less?", "a b", "Also a < b.") { _, a -> truth(num(a[0]) < num(a[1])) }
        def("greaterp greater?", "a b", "Also a > b.") { _, a -> truth(num(a[0]) > num(a[1])) }
        def("lessequalp lessequal?", "a b", "Also a <= b.") { _, a -> truth(num(a[0]) <= num(a[1])) }
        def("greaterequalp greaterequal?", "a b", "Also a >= b.") { _, a -> truth(num(a[0]) >= num(a[1])) }
        def("emptyp empty?", "thing", "Whether it is an empty list or word.") { _, a -> truth(if (a[0] is LogoArray) false else members(a[0]).isEmpty()) }
        def("wordp word?", "thing", "Whether it is a word; numbers are.") { _, a -> truth(a[0] is String || a[0] is Double) }
        def("listp list?", "thing", "Whether it is a list.") { _, a -> truth(a[0] is LogoList) }
        def("arrayp array?", "thing", "Whether it is an array.") { _, a -> truth(a[0] is LogoArray) }
        def("numberp number?", "thing", "Whether it is a number.") { _, a -> truth(a[0] is Double || (a[0] as? String)?.let(::logoParseNumber) != null) }
        def("memberp member?", "thing list", "Whether it is in the list, or its letters in the word.") { _, a -> truth(if (a[1] is LogoList) list(a[1]).values.any { same(it, a[0]) } else text(a[1]).contains(text(a[0]), ignoreCase = true)) }
        def("substringp substring?", "a b", "Whether the letters of a appear together in b.") { _, a -> truth(text(a[1]).contains(text(a[0]), ignoreCase = true)) }
        def("beforep before?", "a b", "Whether a comes before b in the dictionary.") { _, a -> truth(text(a[0]).compareTo(text(a[1]), ignoreCase = true) < 0) }
        def("and", "a b", "Whether all are true.", min = 0, max = -1) { _, a -> truth(a.map(::bool).all { it }) }
        def("or", "a b", "Whether any is true.", min = 0, max = -1) { _, a -> truth(a.map(::bool).any { it }) }
        def("not", "a", "Whether it is false.") { _, a -> truth(!bool(a[0])) }
        def("true", "", "The word true.") { _, _ -> "true" }
        def("false", "", "The word false.") { _, _ -> "false" }

        group = "Numbers"
        def("sum", "a b", "Also a + b.", min = 0, max = -1) { _, a -> a.sumOf(::num) }
        def("difference", "a b", "Also a - b.") { _, a -> num(a[0]) - num(a[1]) }
        def("product", "a b", "Also a * b.", min = 0, max = -1) { _, a -> a.fold(1.0) { x, y -> x * num(y) } }
        def("quotient", "a b", "Also a / b.", min = 1, max = 2) { _, a -> val d = num(a.last()); if (d == 0.0) throw BadInput(a.last(), "nothing can be divided by 0"); if (a.size == 1) 1.0 / d else num(a[0]) / d }
        def("minus", "a", "The number with its sign changed.") { _, a -> -num(a[0]) }
        def("remainder", "a b", "What is left when a is divided by b, with the sign of a.") { _, a -> val d = num(a[1]); if (d == 0.0) throw BadInput(a[1]); num(a[0]).rem(d) }
        def("modulo", "a b", "What is left when a is divided by b, with the sign of b.") { _, a -> val d = num(a[1]); if (d == 0.0) throw BadInput(a[1]); num(a[0]).mod(d) }
        def("int", "a", "The number without its fraction.") { _, a -> truncate(num(a[0])) }
        def("round", "a", "The nearest whole number.") { _, a -> num(a[0]).let { if (it < 0) -floor(-it + 0.5) else floor(it + 0.5) } }
        def("abs", "a", "The number without its sign.") { _, a -> abs(num(a[0])) }
        def("sqrt", "a", "The square root.") { _, a -> num(a[0]).let { if (it < 0) throw BadInput(a[0]); sqrt(it) } }
        def("power", "a b", "a to the power b.") { _, a -> num(a[0]).pow(num(a[1])).also { if (it.isNaN()) throw BadInput(a[1]) } }
        def("exp", "a", "e to the power a.") { _, a -> exp(num(a[0])) }
        def("ln", "a", "The natural logarithm.") { _, a -> num(a[0]).let { if (it <= 0) throw BadInput(a[0]); ln(it) } }
        def("log10", "a", "The logarithm to base 10.") { _, a -> num(a[0]).let { if (it <= 0) throw BadInput(a[0]); log10(it) } }
        def("sin", "degrees", "The sine.") { _, a -> sinDegrees(num(a[0])) }
        def("cos", "degrees", "The cosine.") { _, a -> cosDegrees(num(a[0])) }
        def("arctan", "a", "The angle whose tangent is a, in degrees. (arctan x y) is the angle of y over x.", min = 1, max = 2) { _, a -> (if (a.size > 1) atan2(num(a[1]), num(a[0])) else kotlin.math.atan(num(a[0]))) * 180 / Math.PI }
        def("pi", "", "3.14159…") { _, _ -> Math.PI }
        def("random", "n", "A whole number from 0 up to but not including n. (random 3 8) is from 3 to 8.", min = 1, max = 2) { p, a ->
            if (a.size > 1) { val lo = int(a[0]); val hi = int(a[1]); if (hi < lo) throw BadInput(a[1]); p.logo.random.nextInt(lo, hi + 1).toDouble() }
            else int(a[0]).let { if (it <= 0) throw BadInput(a[0]); p.logo.random.nextInt(it).toDouble() } }
        def("rerandom", "", "Make random give the same numbers every time; (rerandom 7) chooses which.", min = 0, max = 1) { p, a -> p.logo.random = Random(if (a.isEmpty()) 0 else int(a[0])); null }

        group = "Names and procedures"
        def("make", "name value", "Give a variable a value: the nearest one of that name, or a global.") { p, a -> p.assign(name(a[0]), a[1]); null }
        def("name", "value name", "make with its inputs the other way round.") { p, a -> p.assign(name(a[1]), a[0]); null }
        def("local", "name", "Make a variable that belongs to this procedure and whatever it calls.", min = 1, max = -1) { p, a ->
            val s = p.scope() ?: throw LogoError("local only works inside a procedure", p.place)
            a.flatMap(::wordsOf).forEach { s.vars[it] = UNBOUND }; null }
        def("localmake", "name value", "local and make in one.") { p, a -> (p.scope()?.vars ?: p.logo.globals)[name(a[0])] = a[1]; null }
        def("thing", "name", "The value of a variable. thing \"x is :x.") { p, a -> p.lookup(name(a[0])) ?: throw LogoError("${logoShow(a[0])} has no value", p.place, p.procedureName) }
        def("namep name?", "word", "Whether there is a variable called that.") { p, a -> truth(p.lookup(name(a[0])) != null) }
        def("names", "", "The names of the global variables.") { p, _ -> LogoList(p.logo.globals.keys.toList()) }
        def("procedures", "", "The names of the procedures you have defined.") { p, _ -> LogoList(p.logo.procedureNames) }
        def("procedurep procedure?", "word", "Whether there is a procedure called that, yours or Logo's.") { p, a -> truth(p.logo.arity(name(a[0])) != null) }
        def("definedp defined?", "word", "Whether you have defined a procedure called that.") { p, a -> truth(name(a[0]) in p.logo.procedures) }
        def("primitivep primitive?", "word", "Whether it is one of Logo's own.") { _, a -> truth(name(a[0]) in entries) }
        def("text", "name", "A procedure as a list: its inputs, then each line.") { p, a ->
            val d = p.logo.procedures[name(a[0])] ?: throw LogoError("I don't know how to ${logoShow(a[0])}", p.place, p.procedureName)
            LogoList(listOf<Any>(LogoList(d.inputs + d.optional.map { LogoList(listOf<Any>(it.first) + it.second.values) } + listOfNotNull(d.rest?.let { LogoList(listOf(it)) }))) + d.lines) }
        def("define", "name text", "Make a procedure from a list like the ones text gives.") { p, a ->
            val l = list(a[1]); if (l.size == 0 || l[0] !is LogoList) throw BadInput(a[1], "write [[inputs] [line] [line]]")
            val inputs = (l[0] as LogoList).values.map { if (it is LogoList && it.size > 0) LogoList(listOf<Any>(":" + logoShow(it[0]).removePrefix(":")) + it.values.drop(1)) else ":" + logoShow(it).removePrefix(":") }
            val lines = l.raw.drop(1).map { it as? LogoList ?: throw BadInput(a[1], "each line must be a list") }
            val title = LogoList(listOf<Any>(text(a[0])) + inputs)
            val source = "to ${logoPrint(title)}\n" + lines.joinToString("") { "  ${logoPrint(it)}\n" } + "end"
            p.logo.define(LogoDefinition(title, lines, p.place, source, 0)); null }
        def("copydef", "new old", "Give a procedure another name.") { p, a ->
            val d = p.logo.procedures[name(a[1])] ?: throw LogoError("I don't know how to ${logoShow(a[1])}", p.place, p.procedureName)
            if (name(a[0]) in entries) throw LogoError("${logoShow(a[0])} is a primitive, and can't be redefined", p.place)
            p.logo.procedures[name(a[0])] = LogoProcedure(text(a[0]), d.inputs, d.optional, d.rest, d.usual, d.lines, d.source, d.firstLine); p.logo.version++; null }
        def("erase er", "name", "Forget a procedure, or a list of them.") { p, a -> wordsOf(a[0]).forEach { p.logo.procedures.remove(it) }; p.logo.version++; null }
        def("ern", "name", "Forget a variable, or a list of them.") { p, a -> wordsOf(a[0]).forEach { p.logo.globals.remove(it) }; null }
        def("erall", "", "Forget every procedure, variable and property.") { p, _ -> p.logo.procedures.clear(); p.logo.globals.clear(); p.logo.propertyLists.clear(); p.logo.version++; null }
        def("pprop", "list property value", "Put a property on a property list.") { p, a -> p.logo.propertyLists.getOrPut(name(a[0])) { LinkedHashMap() }[name(a[1])] = a[2]; null }
        def("gprop", "list property", "A property's value, or [] when it has none.") { p, a -> p.logo.propertyLists[name(a[0])]?.get(name(a[1])) ?: LogoList.EMPTY }
        def("remprop", "list property", "Take a property off a property list.") { p, a -> p.logo.propertyLists[name(a[0])]?.remove(name(a[1])); null }
        def("plist", "list", "A whole property list: names and values in turn.") { p, a -> LogoList(p.logo.propertyLists[name(a[0])].orEmpty().flatMap { listOf(it.key, it.value) }) }

        group = "Control"
        def("run", "instructions", "Run a list as if it had been typed, and output what it outputs.") { p, a -> runList(p, a[0]) }
        def("runresult", "instructions", "Run a list; output [] if it had no value, or a list holding it.") { p, a -> p.push(ThenFrame { _, v -> if (v == null) LogoList.EMPTY else LogoList(listOf(v)) }); runList(p, a[0]) }
        def("repeat", "times instructions", "Run a list that many times.") { p, a -> repeat(p, num(a[0]).also { if (it < 0) throw BadInput(a[0]) }, a[1]) }
        def("forever", "instructions", "Run a list again and again until the box is stopped.") { p, a -> repeat(p, -1.0, a[0]) }
        def("repcount", "", "Which time round the repeat this is, from 1.") { p, _ -> repcount(p) }
        def("#", "", "Which member a template is on, or repcount outside one.") { p, _ ->
            val f = p.stack.lastOrNull { it is SlotFrame || it is CountedLoop }
            (f as? SlotFrame)?.index?.toDouble() ?: repcount(p) }
        def("?", "slot", "What a template is being run on; ?1 and ?2 when it has several.", usual = 0, min = 0, max = 1) { p, a ->
            val f = p.stack.lastOrNull { it is SlotFrame } as? SlotFrame ?: throw LogoError("? only means something in a template, as in map [? * ?] [1 2 3]", p.place)
            f.slots.getOrNull((if (a.isEmpty()) 1 else int(a[0])) - 1) ?: throw LogoError("this template has ${f.slots.size} input${if (f.slots.size == 1) "" else "s"}", p.place) }
        def("if", "test instructions", "Run a list if the test is true. With a second list, run that one if it is not.", max = 3) { p, a -> if (bool(a[0])) runList(p, list(a[1])) else if (a.size > 2) runList(p, list(a[2])) else null }
        def("ifelse", "test then otherwise", "Run one list or the other, and output what it outputs.") { p, a -> runList(p, list(if (bool(a[0])) a[1] else a[2])) }
        def("test", "value", "Remember true or false for iftrue and iffalse.") { p, a -> p.tested = bool(a[0]); null }
        def("iftrue ift", "instructions", "Run a list if the last test was true.") { p, a -> if (p.tested ?: throw LogoError("iftrue without test", p.place)) runList(p, list(a[0])) else null }
        def("iffalse iff", "instructions", "Run a list if the last test was false.") { p, a -> if (p.tested ?: throw LogoError("iffalse without test", p.place)) null else runList(p, list(a[0])) }
        def("for", "control instructions", "Count a variable: for [i 1 10] […], or [i 1 10 2] to go by twos.") { p, a -> forLoop(p, a[0], a[1]) }
        def("dotimes", "control instructions", "Count a variable from 0: dotimes [i 10] […] goes to 9.") { p, a -> forLoop(p, a[0], a[1], from0 = true) }
        def("while", "[test] instructions", "Run a list as long as the test stays true.", usual = 2) { p, a -> whileLoop(p, a[0], a[1], true, false) }
        def("until", "[test] instructions", "Run a list until the test is true.", usual = 2) { p, a -> whileLoop(p, a[0], a[1], false, false) }
        def("do.while", "instructions [test]", "while, but the list runs once before the first test.", usual = 2) { p, a -> whileLoop(p, a[1], a[0], true, true) }
        def("do.until", "instructions [test]", "until, but the list runs once before the first test.", usual = 2) { p, a -> whileLoop(p, a[1], a[0], false, true) }
        def("stop", "", "End this procedure. Outside one, end the program.") { p, _ -> if (p.procedure == null) p.unwindTo(0) else p.leaveProcedure(null, "stop"); PENDING }
        def("output op", "value", "End this procedure, giving a value to whatever called it.") { p, a -> p.leaveProcedure(a[0], "output"); PENDING }
        def("ignore", "value", "Do nothing with a value.") { _, _ -> null }
        def("catch", "tag instructions", "Run a list; a throw of the same tag comes back here. catch \"error catches errors.") { p, a -> p.push(CatchFrame(name(a[0]))); runList(p, list(a[1])) }
        def("throw", "tag", "Go back to the catch with this tag, with a value if there is one. throw \"toplevel ends the program.", min = 1, max = 2) { p, a ->
            val tag = name(a[0])
            if (tag == "toplevel") { p.unwindTo(0); return@def PENDING }
            if (tag == "error") throw LogoError(a.getOrNull(1)?.let(::logoPrint) ?: "Throw \"Error", p.place, p.procedureName)
            val at = p.stack.indexOfLast { it is CatchFrame && it.tag == tag }
            if (at < 0) throw LogoError("Can't find catch tag for ${logoShow(a[0])}", p.place, p.procedureName)
            p.unwindTo(at)
            p.ret = a.getOrNull(1)
            PENDING
        }
        def("error", "", "The last error caught: [message procedure line].") { p, _ -> p.logo.lastError.also { p.logo.lastError = LogoList.EMPTY } }

        group = "Templates"
        def("map", "template list", "The list of what a template makes of each member: map [? * ?] [1 2 3].", min = 2, max = -1) { p, a ->
            val out = ArrayList<Any>(); over(p, a[0], groups(a.drop(1)), { _, v -> out += v }, { like(a[1], out) }, "map") }
        def("map.se", "template list", "map, joining the lists it makes into one.", min = 2, max = -1) { p, a ->
            val out = ArrayList<Any>(); over(p, a[0], groups(a.drop(1)), { _, v -> if (v is LogoList) out.addAll(v.values) else out.add(v) }, { LogoList(out) }, "map.se") }
        def("filter", "template list", "The members a template says true of.") { p, a ->
            val m = members(a[1]); val out = ArrayList<Any>(); over(p, a[0], m.map { listOf(it) }, { k, v -> if (bool(v)) out += m[k] }, { like(a[1], out) }, "filter") }
        def("reduce", "template list", "Combine the members two at a time, from the right: reduce \"sum [1 2 3].") { p, a ->
            val m = members(a[1]); if (m.isEmpty()) throw BadInput(a[1])
            var held = m.last()
            loop(p, { held }) { q, frame ->
                val k = m.size - 1 - frame.turn
                if (k < 0) false else { val at = q.place; q.push(ThenFrame { r, v -> held = v ?: throw LogoError("${logoShow(a[0])} didn't output to reduce", at, r.procedureName); null }); q.template(a[0], listOf(m[k], held), frame.turn); true }
            } }
        def("foreach", "list template", "Run a template on each member.", min = 2, max = -1) { p, a ->
            val g = groups(a.dropLast(1)); val template = a.last()
            loop(p) { q, frame -> if (frame.turn > g.size) false else { q.template(template, g[frame.turn - 1], frame.turn, valueOk = false); true } } }
        def("cascade", "times template start", "Run a template on its own answer again and again: cascade 5 [# * ?] 1.") { p, a ->
            var held = a[2]
            val until = a[0] as? LogoList
            val times = if (until == null) num(a[0]) else 0.0
            var done = false
            loop(p, { held }) { q, frame ->
                // A list of a condition is asked before each round.
                val k = if (until == null) frame.turn else (frame.turn + 1) / 2
                if (done || (until == null && k > times)) return@loop false
                val asking = until != null && frame.turn % 2 == 1
                q.push(ThenFrame { r, v -> val got = v ?: throw LogoError("${logoShow(if (asking) until!! else a[1])} didn't output to cascade", r.place, r.procedureName); if (asking) done = bool(got) else held = got; null })
                q.template(if (asking) until!! else a[1], listOf(held), k)
                true
            } }
        def("apply", "template list", "Run a template on the members of a list, as its inputs.") { p, a -> p.template(a[0], list(a[1]).values); PENDING }
        def("invoke", "template thing", "Run a template on the inputs that follow it.", min = 2, max = -1) { p, a -> p.template(a[0], a.drop(1)); PENDING }
    }
}
