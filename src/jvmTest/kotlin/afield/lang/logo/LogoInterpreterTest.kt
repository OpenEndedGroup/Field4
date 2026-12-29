package afield.lang.logo

import afield.simulation.agents.LSYSTEM_DRAGON
import afield.simulation.agents.LSYSTEM_KOCH_SNOWFLAKE
import afield.simulation.agents.TurtleParams
import afield.simulation.agents.turtleDraw
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [LogoInterpreter] against behaviour written down elsewhere: the Berkeley Logo manual
 * (https://people.eecs.berkeley.edu/~bh/usermanual) for the language, the examples in "I'm in love with
 * the Logo" (https://hitogata.neocities.org/Logo), and Field's own L-system turtle for the drawing.
 */
class LogoInterpreterTest {

    private fun printed(src: String): String {
        val out = StringBuilder()
        val logo = LogoInterpreter()
        logo.onOutput = { out.append(it) }
        logo.run(src)
        return out.toString().trimEnd('\n')
    }

    private fun value(src: String): String = logoShow(LogoInterpreter().run(src)!!)
    private fun error(src: String): LogoError = assertFailsWith<LogoError> { LogoInterpreter().run(src) }

    // ---- the post's examples ----

    @Test
    fun `the examples in the post`() {
        assertEquals("12", printed("print sum 3 4 + 5 ; prefix, then infix"))
        assertEquals("w", printed("print first \"word"))
        assertEquals("3\n3", printed("make \"myvar 3\nprint thing \"myvar\nprint :myvar"))
        assertEquals("wugs", printed("to plural :word\n  output word :word \"s\nend\nprint plural \"wug"))
        assertEquals("6", printed("to increment :var\n  make :var (thing :var) + 1\nend\nmake \"x 5\nincrement \"x\nprint :x"))
        assertEquals("6\n6", printed("print sum 3 sum 2 1\nprint (sum 3 2 1)"))
        assertEquals("1 + 2", printed("print [1 + 2]"))
        assertEquals("1\n2\n3\n4", printed("make \"i 0\nrepeat 4 [ make \"i (:i + 1) print :i ]"))
    }

    @Test
    fun `scope is dynamic, so changezero changes its caller's zero`() {
        assertEquals("10", printed("""
            to myadd :a :b
              local "zero
              make "zero 0
              changezero 3
              output :a + :b + :zero
            end
            to changezero :n
              make "zero :n
            end
            print myadd 3 4
        """.trimIndent()))
        // The variable belonged to myadd, so it is gone afterwards.
        assertEquals("zero has no value", error("to f\n localmake \"zero 1\nend\nf\nprint :zero").message)
        assertEquals("x has no value", error("to f\nlocal \"x\nprint :x\nend\nmake \"x 5\nf").message)
    }

    // ---- reading ----

    @Test
    fun `how a line reads depends on how many inputs each procedure takes`() {
        assertEquals("[7 3]", value("list sum 3 4 3"))
        val def1 = "to f :a\noutput :a * 10\nend\n"
        val def2 = "to f :a :b\noutput :a * :b\nend\n"
        assertEquals("[10 2]", value(def1 + "(list f 1 2)"))
        assertEquals("[2]", value(def2 + "(list f 1 2)"))
        assertEquals("[2 3]", value(def2 + "list f 1 2 3"))
        // Redefining it changes how a list already run reads.
        assertEquals("[10 2] [2]", printed(def1 + "make \"l [show (list f 1 2)]\nmake \"out []\n" +
            "to go\nmake \"out lput (runresult [(list f 1 2)]) :out\nend\nmake \"body [(list f 1 2)]\n" +
            "make \"one run :body\ndefine \"f [[a b] [output :a * :b]]\nprint list :one run :body"))
    }

    @Test
    fun `infix precedence and the minus sign, as the manual gives them`() {
        assertEquals("14", value("2 + 3 * 4"))
        assertEquals("20", value("(2 + 3) * 4"))
        assertEquals("-7", value("minus 3 + 4"))
        assertEquals("1", value("- 3 + 4"))
        assertEquals("-4", value("5 - 6 - 3"))
        assertEquals("[3 -4]", value("list 3 -4"))
        assertEquals("-1", value("3 - 4"))
        assertEquals("-1", value("3-4"))
        assertEquals("-12", value("3*-4"))
        assertEquals("true", value("1 + 1 = 2"))
        assertEquals("true", value("not 1 = 2"))
        // Infix binds tighter than a prefix call's input: this is sqrt of 16, and first of (12 = 12).
        assertEquals("4", value("sqrt 4 * 4"))
        assertEquals("t", value("first 12 = 12"))
        assertEquals("true", value("(first 12) = 1"))
        assertEquals("[true false true]", value("(list 2 >= 2 2 <> 2 1 <= 2)"))
    }

    @Test
    fun `words, bars, comments, continuation and lists over several lines`() {
        assertEquals("hello world", printed("print \"|hello world|"))
        assertEquals("a(b", printed("print \"a\\(b"))
        assertEquals("[a [b c] d]", value("[a [b c] d] ; a list"))
        assertEquals("7", value("sum 3 ~\n 4"))
        assertEquals("2\n4", printed("repeat 2 [\n  print repcount * 2 ; twice\n]"))
        assertEquals("1\n2", printed("repeat 2\n[ print repcount ]"))
        assertEquals("007", printed("print \"007"))
        assertEquals("true", value("\"007 = 7"))
        assertEquals("true", value("\"Hello = \"hello"))
        assertEquals("5", value("PRODUCT 1 5"))
    }

    // ---- words, lists and numbers ----

    @Test
    fun `lists and words`() {
        assertEquals("[2 3]", value("bf [1 2 3]"))
        assertEquals("ell", value("bl bf \"hello"))
        assertEquals("[a b c d]", value("se [a b] [c d]"))
        assertEquals("[[a b] [c d]]", value("list [a b] [c d]"))
        assertEquals("[a [b]]", value("se \"a [[b]]"))
        assertEquals("[x a]", value("fput \"x [a]"))
        assertEquals("[a x]", value("lput \"x [a]"))
        assertEquals("b", value("item 2 [a b c]"))
        assertEquals("c", value("item 3 \"abc"))
        assertEquals("[3 4 5 6 7]", value("iseq 3 7"))
        assertEquals("[7 6 5 4 3]", value("iseq 7 3"))
        assertEquals("[3 3.5 4 4.5 5]", value("rseq 3 5 5"))
        assertEquals("[c b a]", value("reverse [a b c]"))
        assertEquals("[b c]", value("member \"b [a b c]"))
        assertEquals("[a b c]", value("remdup [a b a c b]"))
        assertEquals("{1 9 3}", value("make \"a {1 2 3}\nsetitem 2 :a 9\n:a"))
        assertEquals("[[] 5]", value("make \"a (array 2 0)\nsetitem 1 :a 5\narraytolist :a"))
        assertEquals("false", value("emptyp [[]]"))
    }

    @Test
    fun arithmetic() {
        assertEquals("2.5", value("quotient 5 2"))
        assertEquals("2", value("4 / 2"))
        assertEquals("0.5", value("(quotient 2)"))
        assertEquals("0.333333333333333", value("1 / 3"))
        assertEquals("-1", value("remainder -7 3"))
        assertEquals("2", value("modulo -7 3"))
        assertEquals("-3", value("int -3.7"))
        assertEquals("-4", value("round -3.7"))
        assertEquals("45", value("round arctan 1"))
        assertEquals("90", value("(arctan 0 1)"))
        assertEquals("0", value("cos 90"))
        assertEquals("0.1", value("0.1"))
    }

    // ---- control and templates ----

    @Test
    fun `templates, from the manual`() {
        assertEquals("[4 9 16 25]", value("map [? * ?] [2 3 4 5]"))
        assertEquals("[ada beb cfc]", value("(map [(word ?1 ?2 ?1)] [a b c] [d e f])"))
        assertEquals("[ad be cf]", value("(map \"word [a b c] [d e f])"))
        assertEquals("eea", value("to vowelp :l\noutput memberp :l [a e i o u]\nend\nfilter \"vowelp \"elephant"))
        assertEquals("8", value("apply [[x] :x+3] [5]"))
        assertEquals("8", value("apply [[x] [output :x+3]] [5]"))
        assertEquals("abc", value("(invoke \"word \"a \"b \"c)"))
        assertEquals("[1 2 3 4 5]", value("cascade 5 [lput # ?] []"))
        assertEquals("120", value("cascade 5 [# * ?] 1"))
        assertEquals("ing", value("to vowelp :l\noutput memberp :l [a e i o u]\nend\ncascade [vowelp first ?] [bf ?] \"spring"))
        assertEquals("15", value("reduce \"sum [1 2 3 4 5]"))
        assertEquals("a 1\nb 2", printed("foreach [a b] [print list ? #]"))
    }

    @Test
    fun control() {
        assertEquals("2\n3.5\n5\n6.5", printed("for [i 2 7 1.5] [print :i]"))
        assertEquals("", printed("for [i 1 0 1] [print :i]"))
        assertEquals("3\n2\n1", printed("for [i 3 1] [print :i]"))
        assertEquals("4", value("make \"n 5\nmake \"t 0\nfor [i 0 :n - 1] [make \"t :i]\n:t"))
        assertEquals("negative", printed("print ifelse -1 < 0 [\"negative] [\"positive]"))
        assertEquals("no", printed("if 1 = 2 [print \"yes] [print \"no]"))
        assertEquals("1\n2", printed("make \"i 0\nwhile [:i < 2] [make \"i :i + 1 print :i]"))
        assertEquals("1", printed("make \"i 0\ndo.until [make \"i :i + 1 print :i] [\"true]"))
        assertEquals("3", value("catch \"found [foreach [1 2 3 4] [if ? = 3 [(throw \"found ?)]]]"))
        assertEquals("[I don't know how to nosuch f 2]", value("to f\nnosuch\nend\ncatch \"error [f]\nerror"))
        assertEquals("yes", printed("test 1 = 1\niftrue [print \"yes]\niffalse [print \"no]"))
        assertEquals("[[x] [output :x * 2]]", value("to double :x\noutput :x * 2\nend\ntext \"double"))
        assertEquals("[5]", value("runresult [sum 2 3]"))
        assertEquals("1 2 [3 4]", printed("to f :a [:b 2] [:c]\nprint (list :a :b :c)\nend\n(f 1 2 3 4)"))
        assertEquals("1 11 []", printed("to f :a [:b :a + 10] [:c]\nprint (list :a :b :c)\nend\nf 1"))
    }

    @Test
    fun `output and stop leave the procedure from inside loops`() {
        assertEquals("3", value("to find3\nrepeat 10 [if repcount = 3 [output repcount]]\nend\nfind3"))
        assertEquals("1\n2\ndone", printed("to go\nforever [print repcount if repcount = 2 [stop]]\nend\ngo\nprint \"done"))
        assertEquals("120", value("to fact :n\nif :n = 0 [output 1]\noutput :n * fact :n - 1\nend\nfact 5"))
    }

    @Test
    fun `a last call takes no stack and still sees its caller's names`() {
        assertEquals("200000", value("to up :n\nif :n = 200000 [output :n]\noutput up :n + 1\nend\nup 0"))
        assertEquals("done", printed("to down :n\nif :n = 0 [print \"done stop]\ndown :n - 1\nend\ndown 200000"))
        assertEquals("5", printed("to a\nlocalmake \"x 5\nb\nend\nto b\nc\nend\nto c\nprint :x\nend\na"))
        assertEquals("You don't say what to do with 5", error("to a\nb\nend\nto b\noutput 5\nend\nprint a").message)
        assertEquals("b didn't output to output", error("to a\noutput b\nend\nto b\nend\nprint a").message)
    }

    // ---- errors ----

    @Test
    fun `errors name the word and where it is`() {
        val e = error("fd 10\n  foward 10")
        assertEquals("I don't know how to foward (did you mean forward?)", e.message)
        assertEquals(LogoPlace(2, 2, 6), e.place)
        val inside = error("to square :size\n  repeat 4 [fd :sise rt 90]\nend\nsquare 10")
        assertEquals("sise has no value  in square", inside.full)
        assertEquals(LogoPlace(2, 15, 5), inside.place)
        assertEquals("fd doesn't like hello as input", error("fd \"hello").message)
        assertEquals("not enough inputs to fd", error("fd").message)
        assertEquals("You don't say what to do with 7", error("sum 3 4\nprint 1").message)
        assertEquals("print didn't output to sum", error("print sum 1 print 2").message)
        assertEquals("too much inside ()'s", error("print (first [1] [2])").message)
        assertEquals("unexpected ')'", error("print 3)").message)
        assertEquals("no ] for the [ here", error("repeat 4 [fd 10").message)
        assertEquals("to square has no end", error("to square\nfd 10").message)
        assertEquals("fd is a primitive, and can't be redefined", error("to fd :x\nend").message)
        assertEquals("Can't find catch tag for nowhere", error("throw \"nowhere").message)
        assertTrue(error("make \"size 3\nfd size").message!!.contains("leave out the colon"))
        assertTrue(error("print 1 / 0").message!!.startsWith("/ doesn't like 0 as input"))
        assertTrue(error("if 3 [fd 1]").message!!.startsWith("if doesn't like 3 as input"))
    }

    @Test
    fun `a program with no end is stopped with a message`() {
        val deep = error("to f :n\nprint_nothing f :n + 1\nend\nto print_nothing :x\nend\nf 1")
        assertTrue(deep.message!!.startsWith("f has called itself 10,00"), deep.message)
        assertEquals("f", deep.procedure)
        assertTrue(deep.full.endsWith("like if :n < 1 [stop]"), deep.full)
        val logo = LogoInterpreter().also { it.stepLimit = 100_000 }
        assertTrue(assertFailsWith<LogoError> { logo.run("forever [rt 1]") }.message!!.startsWith("still going after 100,000 steps"))
        assertTrue(assertFailsWith<LogoError> { LogoInterpreter().also { it.stepLimit = 100_000 }.run("to spin\nrt 1\nspin\nend\nspin") }.message!!.contains("Launch"))
        assertTrue(error("forever [fd 1 bk 1]").message!!.contains("points"))
    }

    // ---- run, when a program has no end ----

    private fun ran(src: String, steps: Long = 20_000_000): Pair<LogoInterpreter, LogoRun> {
        val logo = LogoInterpreter().also { it.stepLimit = steps; it.onOutput = {} }
        logo.start(src)
        val run = LogoRun(logo)
        while (logo.running) run.slice(System.nanoTime() + 10_000_000L)
        return logo to run
    }

    private val spiral = "to spiral :length\nmake \"longest :length\nfd :length\nrt 89\nspiral :length + 1\nend\nsetspeed 3000\nspiral 1"

    @Test
    fun `a program that never ends leaves its first ten seconds`() {
        val (logo, run) = ran(spiral)
        assertTrue(run.unfinished)
        // Ten seconds at 3000 units a second, turning as it goes.
        val watched = LogoInterpreter().also { it.start(spiral) }
        watched.advance(LogoRun.SECONDS, Long.MAX_VALUE, LogoBudget(1_000_000))
        val points = logo.lines.single().nodes.map { it.to }
        assertEquals(watched.lines.single().nodes.map { it.to }, points, "Run and Launch drew different beginnings")
        assertTrue(points.size in 100..400, "${points.size} points")
        assertEquals(points.size - 1.0, logo["longest"], "the variables belong to another moment")
        assertTrue(!logo.running)
        // What is left can be drawn on.
        logo.run("fd 1000")
        assertTrue(logo.lines.sumOf { it.nodes.size } > points.size)
    }

    @Test
    fun `several turtles that never end, and a loop that takes no time, are not mistakes`() {
        val (logo, run) = ran("wrap tell [0 1]\neach [launch [forever [fd 3 rt 1]]]")
        assertTrue(run.unfinished)
        assertEquals(setOf(0, 1), logo.world.strokes.map { it.turtle.number }.toSet())
        assertTrue(logo.world.strokes.all { s -> s.turtle === logo.world.turtles[s.turtle.number] })
        assertTrue(ran("make \"n 0\nforever [make \"n :n + 1]").second.unfinished)
        val (crowded, crowdedRun) = ran("instant [forever [fd 1 bk 1]]")
        assertTrue(crowdedRun.unfinished)
        assertTrue(crowded.world.drawn in LogoRun.POINTS..LogoRun.POINTS + 1, "${crowded.world.drawn}")
    }

    @Test
    fun `a program that is only long is run to its end`() {
        val src = "to square\nrepeat 4 [fd 100 rt 90]\nend\nrepeat 360 [square rt 1]\nmake \"done \"yes"
        val (logo, run) = ran(src)
        assertTrue(!run.unfinished && run.kept != null)
        assertEquals("yes", logo["done"])
        assertEquals(LogoInterpreter().also { it.run(src) }.lines.map { l -> l.nodes.map { it.to } }, logo.lines.map { l -> l.nodes.map { it.to } })
    }

    @Test
    fun `mistakes are still errors when a program is run`() {
        fun wrong(src: String, steps: Long = 20_000_000) = assertFailsWith<LogoError> { ran(src, steps) }.message!!
        assertTrue("10,000 deep" in wrong("to tree :size\nfd :size\nlt 30 tree :size / 2\nbk :size\nend\ntree 100"))
        // Ten seconds of turtle time pass long before this one is deep.
        assertTrue("10,000 deep" in wrong("to f :n\nfd 100\nf :n + 1\nbk 100\nend\nf 1"))
        // Each call takes so long that the steps run out first.
        assertTrue(Regex("f has called itself [1-9],\\d{3} deep").containsMatchIn(wrong("to f :n\nrepeat 100 [fd 1 rt 1]\nf :n + 1\nbk 1\nend\nf 1", 2_000_000)))
        assertTrue("I don't know how to fdd" in wrong("setspeed 100\nrepeat 50 [fd 100]\nfdd 10"))
        assertTrue("400,000 points" in wrong("repeat 500000 [fd 1 bk 1]"))
    }

    // ---- the turtle ----

    @Test
    fun `closed figures come home`() {
        for (src in listOf("repeat 4 [fd 100 rt 90]", "repeat 5 [fd 100 rt 144]", "repeat 360 [fd 1 rt 1]", "repeat 36 [repeat 4 [fd 60 rt 90] rt 10]")) {
            val logo = LogoInterpreter()
            logo.run(src)
            val t = logo.world.turtles[0]
            assertTrue(hypot(t.x, t.y) < 1e-9, "$src ended ${hypot(t.x, t.y)} from home")
            assertEquals(0.0, minOf(t.heading, 360 - t.heading), 1e-9)
        }
        val square = LogoInterpreter()
        square.run("repeat 4 [fd 100 rt 90]")
        assertEquals(0.0, square.world.turtles[0].x)
        assertEquals(0.0, square.world.turtles[0].y)
    }

    @Test
    fun `where the turtle is, and which way it faces`() {
        assertEquals("[30 40]", value("setpos [30 40]\npos"))
        assertEquals("90", value("rt 90\nheading"))
        assertEquals("270", value("lt 90\nheading"))
        assertEquals("[-20 0]", value("lt 90 fd 20\npos"))
        assertEquals("45", value("towards [10 10]"))
        assertEquals("5", value("distance [3 4]"))
        assertEquals("[0 0]", value("fd 10 rt 20 home\npos"))
        assertEquals("[0 -140]", value("wrap fd 160\npos"))
        assertEquals("Turtle out of bounds", error("fence fd 200").message)
    }

    @Test
    fun `one run of the pen is one line`() {
        val logo = LogoInterpreter()
        logo.run("fd 10 rt 90 fd 10 pu fd 10 pd fd 10 setpc \"red fd 10")
        assertEquals(listOf(3, 2, 2), logo.lines.map { it.nodes.size })
        val first = logo.lines[0].nodes.map { it.to }
        // Up the page is down in y.
        assertEquals(-10.0, first[1].y.toDouble(), 1e-6)
        assertEquals(10.0, first[2].x.toDouble(), 1e-6)
    }

    /** The dragon curve and the Koch snowflake, drawn by Logo procedures and by Field's L-system turtle, point by point. */
    @Test
    fun `Logo draws the L-system turtle's curves`() {
        fun compare(src: String, system: String, angle: Double, step: Double) {
            val logo = LogoInterpreter()
            logo.run(src)
            val mine = logo.lines.single().nodes.map { it.to }
            val theirs = turtleDraw(system, TurtleParams(angle = angle, step = step)).lines.single().nodes.map { it.to }
            assertEquals(theirs.size, mine.size)
            val worst = theirs.zip(mine).maxOf { (a, b) -> hypot((a.x - b.x).toDouble(), (a.y - b.y).toDouble()) }
            assertTrue(worst < 1e-3, "worst point is $worst away")
        }
        val dragon = """
            to x :n
              if :n = 0 [stop]
              x :n - 1 lt 90 y :n - 1 fd 5 lt 90
            end
            to y :n
              if :n = 0 [stop]
              rt 90 fd 5 x :n - 1 rt 90 y :n - 1
            end
            fd 5 x 10
        """.trimIndent()
        compare(dragon, LSYSTEM_DRAGON.derive(10), PI / 2, 5.0)
        val koch = """
            to side :n
              if :n = 0 [fd 3 stop]
              side :n - 1 lt 60 side :n - 1 rt 120 side :n - 1 lt 60 side :n - 1
            end
            repeat 3 [side 4 rt 120]
        """.trimIndent()
        compare(koch, LSYSTEM_KOCH_SNOWFLAKE.derive(4), PI / 3, 3.0)
    }

    // ---- several turtles, and time ----

    @Test
    fun `turtles are told, asked and heard`() {
        assertEquals("[0 1 2]", value("tell [0 1 2]\nturtles"))
        assertEquals("[0 10 20]", value("tell [0 1 2]\neach [fd 10 * who]\nmap [ask ? [ycor]] [0 1 2]"))
        assertEquals("[0 1]", value("tell 1 rt 90 fd 50\ntell 0\nlist who first (list ask 1 [who])"))
        assertEquals("90", value("tell 1 rt 90 fd 50\ntell 0\ntowards 1"))
        assertEquals("hello from 1", printed("ask 1 [say \"hello]\nprint (se said 1 \"from 1)"))
    }

    @Test
    fun `launched programs share the clock`() {
        // Both walk at 100 units a second, so when the first has gone 100 the second has too.
        val logo = LogoInterpreter()
        logo.run("tell [0 1] setspeed 100\nask 0 [launch [repeat 10 [fd 10] make \"a ask 1 [ycor]]]\nask 1 [launch [repeat 20 [fd 10]]]")
        assertTrue((logo["a"] as Double) in 90.0..110.0, "the second turtle was at ${logo["a"]}")
        assertEquals("true", value("wait 60\ntimer > 0.99"))
        assertEquals("true", value("instant [fd 1000 wait 60]\ntimer < 0.01"))
    }

    @Test
    fun `played against the clock, a turtle is part of the way there`() {
        val logo = LogoInterpreter()
        logo.start("setspeed 100 fd 100 fd 100")
        logo.advance(0.5, Long.MAX_VALUE, LogoBudget(1000))
        val v = logo.world.view(0.0)
        val tip = logo.world.picture(logo.now, v).first().nodes.last().to
        assertEquals(-50.0, tip.y.toDouble(), 0.1)
        logo.advance(10.0, Long.MAX_VALUE, LogoBudget(1000))
        assertTrue(!logo.running)
        assertEquals(200.0, logo.world.turtles[0].y)
    }

    @Test
    fun `a running program can be changed`() {
        val logo = LogoInterpreter()
        logo.start("to stepper\nfd 10\nend\nsetspeed 100\nforever [stepper]")
        logo.advance(1.0, Long.MAX_VALUE, LogoBudget(100_000))
        logo.run("to stepper\nbk 10\nend")
        val before = logo.world.turtles[0].y
        logo.advance(2.0, Long.MAX_VALUE, LogoBudget(100_000))
        assertTrue(logo.world.turtles[0].y < before, "the turtle kept going forward")
        logo["speedy"] = listOf(1, 2.5, "x")
        assertEquals("[1 2.5 x]", logoShow(logo["speedy"]!!))
        assertNull(logo["never"])
    }

    @Test
    fun `the program panel shows the call stack and the word being run`() {
        val logo = LogoInterpreter()
        logo.start("to tree :size\n  if :size < 20 [stop]\n  fd :size\n  lt 30 tree :size / 2 rt 30\nend\nsetspeed 100\nmake \"k 3\ntree 80")
        logo.advance(1.0, Long.MAX_VALUE, LogoBudget(100_000))
        val html = logoStackHtml(logo, "", 1)
        assertTrue("80" in html && "40" in html, html)
        assertTrue(":k" in html)
        assertTrue(Regex("background:[^>]*>fd<").containsMatchIn(html), html)
    }

    @Test
    fun `completion offers procedures, and variables after a colon`() {
        val code = "to square :size\nrepeat 4 [fd :size rt 90]\nend\nmake \"angle 3\n"
        val logo = LogoInterpreter()
        assertEquals(listOf("sqrt", "square"), logoCompletions(logo, code, "sq", ' ').map { it.first })
        assertEquals(listOf("angle"), logoCompletions(logo, code, "a", ':').map { it.first })
    }
}
