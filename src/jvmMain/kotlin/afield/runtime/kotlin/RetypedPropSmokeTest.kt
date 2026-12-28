package afield.runtime.kotlin

import afield.app.server.SessionInformation
import afield.document.graph.Box
import afield.document.graph.intro
import afield.document.graph.preamble
import afield.runtime.macros.standardExecutionPractice
import kotlinx.coroutines.runBlocking
import java.io.ByteArrayOutputStream
import java.io.PrintStream
import kotlin.script.experimental.api.KotlinType
import kotlin.script.experimental.api.ResultValue
import kotlin.system.exitProcess

/*
FIELD_TEST
id: kotlin.retyped-prop.smoke
runner: jvm-main
entrypoint: afield.runtime.kotlin.RetypedPropSmokeTest
tags: [smoke, kotlin, k2, repl, prop]
timeoutSec: 600
expect:
  exitCode: 0
  stdoutContains:
    - "retyped prop smoke passed"
*/
/**
 * Smoke test of editing the type in `prop<T>(name)`, `propUp`, `propDown` and `rootProp`, and running again.
 *
 * Each case runs box code through the real engine and [standardExecutionPractice]. A run also reports whether
 * it executed any preamble, because replacing declarations must not make an unchanged box compile its own again.
 */
object RetypedPropSmokeTest {

    private val failures = mutableListOf<String>()

    private val root = Box("root")
    private val session = SessionInformation(filename = "<retyped-prop>", documentName = "retyped", root = root, ephemeral = true)
        .also { it.loading = false }

    private fun engineFor(box: Box): Box {
        box.inside = session
        session.boxes[box.id] = box
        val ki = KotlinInterface2(implicitReceivers = listOf(KotlinType(Box::class)), filePrefix = "RETYPED_${box.id}_")
        ki.associatedBox = box
        box.ki = ki
        runBlocking { ki.exec(intro, implicits = listOf(box)) }
        return box
    }

    private fun box(name: String, parent: Box = root): Box {
        val box = Box(name)
        parent.children += box
        box.parents += parent
        return engineFor(box)
    }

    /** What a run evaluated to, or the first problem it met, and whether it executed any preamble. */
    private class Ran(val result: String, val compiledPreamble: Boolean)

    private fun run(box: Box, code: String): Ran {
        val problems = mutableListOf<String>()
        val console = System.out
        val captured = ByteArrayOutputStream()
        System.setOut(PrintStream(captured, true))
        val results = try {
            runBlocking {
                standardExecutionPractice(
                    box.ki, code,
                    onCompileError = { d -> d.forEach { problems += "compile: ${it.message}" } },
                    onEvalError = { d -> d.forEach { problems += "eval: ${it.message}" } },
                    onEvalException = { problems += "threw: $it" },
                    implicits = listOf(box),
                )
            }
        } catch (t: Throwable) {
            problems += "threw: $t"
            emptyList()
        } finally {
            System.setOut(console)
        }
        val result = problems.firstOrNull() ?: when (val last = results.lastOrNull()) {
            is ResultValue.Value -> last.value.toString()
            else -> last.toString()
        }
        return Ran(result, "preamble, extra lines are" in captured.toString())
    }

    private fun expect(label: String, actual: Any?, expected: Any?) {
        val ok = actual == expected
        println("  ${if (ok) "ok  " else "FAIL"} $label" + if (ok) "" else ": wanted \"$expected\", got \"$actual\"")
        if (!ok) failures += label
    }

    private fun declarationOf(box: Box, name: String) =
        box.preamble.lines().filter { "Box.$name by" in it }.joinToString(" & ") { it.substringBefore(" /*") }

    /** Runs [code] again in [box]: the same answer, no preamble compiled, and the preamble text of [holder] unchanged. */
    private fun expectSettled(label: String, box: Box, code: String, answer: String, holder: Box = box) {
        val before = holder.preamble
        val again = run(box, code)
        expect("$label: again", again.result, answer)
        expect("$label: nothing recompiled", again.compiledPreamble, false)
        expect("$label: same preamble", holder.preamble, before)
    }

    @JvmStatic
    fun main(args: Array<String>) {
        engineFor(root)

        println("-- one box changes its mind --")
        val a = box("a")
        expect("Int", run(a, "prop<Int>(v) = 1\nv + 1").result, "2")
        expect("then String", run(a, "prop<String>(v) = \"abc\"\nv.length").result, "3")
        expect("one declaration remains", declarationOf(a, "v"), "var Box.v by Inheritance<String>()")
        expectSettled("String", a, "prop<String>(v) = \"abc\"\nv.length", "3")
        expect("then Int again", run(a, "prop<Int>(v) = 4\nv + 1").result, "5")
        expect("then a function type", run(a, "prop<(Int) -> Int>(v) = { it * 2 }\nv(4)").result, "8")

        println("-- a default given once --")
        val b = box("b")
        val counts = "prop<Int>(runs, 7)\nval first = runs\nprop<Int>(runs) = first + 1\nfirst"
        expect("reads the default", run(b, counts).result, "7")
        expectSettled("default", b, counts, "8")
        expect("a later run without it keeps it", run(b, "prop<Int>(runs) = 3\nruns").result, "3")
        expect("the declaration", declarationOf(b, "runs"), "var Box.runs by Inheritance<Int>(7)")
        val pieces = "prop<Int>(n, 7)\n//%-\nprop<Int>(n) = 3\n//%-\nn"
        run(b, pieces)
        expectSettled("across fragments", b, pieces, "3")
        expect("a new type drops the old default", run(b, "prop<String>(runs) = \"x\"\nruns").result, "x")
        expect("its declaration", declarationOf(b, "runs"), "var Box.runs by Inheritance<String>()")

        println("-- propUp and propDown --")
        for (family in listOf("propUp", "propDown", "propUpDown")) {
            val c = box("c$family")
            expect("$family Int", run(c, "$family<Int>(v, 5) = 1\nv + 1").result, "2")
            expect("$family String", run(c, "$family<String>(v) = \"abc\"\nv.length").result, "3")
            expectSettled(family, c, "$family<String>(v) = \"abc\"\nv.length", "3")
            val mixed = "$family<String>(v)\n//%-\nprop<String>(v) = \"abcd\"\nv.length"
            run(c, mixed)
            expectSettled("$family beside prop", c, mixed, "4")
            expect("stays reactive", "ReactiveInheritance<String>" in declarationOf(c, "v"), true)
        }

        println("-- a child --")
        val parent = box("parent")
        val child = box("child", parent)
        run(parent, "prop<Int>(level) = 1")
        expect("reads Int", run(child, "level + 1").result, "2")
        run(parent, "prop<String>(level) = \"abc\"")
        expect("reads String", run(child, "level.length").result, "3")
        run(parent, "prop<Int>(level) = 6")
        expect("reads Int again", run(child, "level + 1").result, "7")
        expectSettled("child", child, "level + 1", "7")

        println("-- several boxes write the root's --")
        val one = box("one")
        val two = box("two")
        val reader = box("reader")
        val declares = "rootProp<Int>(shared, 9)\nroot.shared"
        val writes = "rootProp<Int>(shared) = 3\nroot.shared"
        expect("the default", run(one, declares).result, "9")
        expect("a writer without it", run(two, writes).result, "3")
        expect("a reader", run(reader, "root.shared").result, "3")
        run(one, declares)
        expectSettled("the declarer", one, declares, "3", holder = root)
        expectSettled("the writer", two, writes, "3", holder = root)
        expectSettled("the reader", reader, "root.shared", "3", holder = root)
        expect("the declarer changes type", run(one, "rootProp<String>(shared) = \"abc\"\nroot.shared.length").result, "3")
        expect("one declaration on the root", declarationOf(root, "shared"), "var Box.shared by Inheritance<String>()")
        expect("the reader follows", run(reader, "root.shared.length").result, "3")
        expect("and back", run(one, "rootProp<Int>(shared) = 5\nroot.shared + 1").result, "6")
        expect("the reader follows back", run(reader, "root.shared + 1").result, "6")
        for (family in listOf("rootPropUp", "rootPropDown", "rootPropUpDown")) {
            expect("$family Int", run(one, "$family<Int>(r$family) = 1\nroot.r$family + 1").result, "2")
            expect("$family String", run(one, "$family<String>(r$family) = \"abc\"\nroot.r$family.length").result, "3")
        }

        if (failures.isNotEmpty()) {
            println("retyped prop smoke FAILED: $failures")
            exitProcess(1)
        }
        println("retyped prop smoke passed")
        exitProcess(0)
    }
}
