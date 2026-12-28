package afield.runtime.kotlin

import afield.document.graph.Box
import afield.document.graph.intro
import afield.document.graph.preamble
import afield.examples.DemoTranscriptExecSmokeTest
import afield.runtime.macros.gatherPreambleUpwardsReport
import afield.runtime.macros.standardExecutionPractice
import kotlinx.coroutines.runBlocking
import kotlin.script.experimental.api.KotlinType
import kotlin.script.experimental.api.ResultValue
import kotlin.system.exitProcess

/*
FIELD_TEST
id: kotlin.inferred-prop.smoke
runner: jvm-main
entrypoint: afield.runtime.kotlin.InferredPropSmokeTest
tags: [smoke, kotlin, k2, repl, prop]
timeoutSec: 600
expect:
  exitCode: 0
  stdoutContains:
    - "inferred prop smoke passed"
*/
/**
 * Smoke test of `prop(name) = value`, the form of `prop<T>(name)` that takes its type from its value.
 *
 * Each case runs box code through the real engine and [standardExecutionPractice], in the box that declares
 * the property, in later runs of it, and in a box beneath it.
 */
object InferredPropSmokeTest {

    private val failures = mutableListOf<String>()

    private fun box(name: String, parent: Box? = null): Box {
        val box = Box(name)
        parent?.let {
            it.children += box
            box.parents += it
        }
        val ki = KotlinInterface2(implicitReceivers = listOf(KotlinType(Box::class)), filePrefix = "INFERRED_${name}_")
        ki.associatedBox = box
        box.ki = ki
        runBlocking { ki.exec(intro, implicits = listOf(box)) }
        return box
    }

    /** What [code] evaluates to in [box], or the first problem it met. */
    private fun run(box: Box, code: String): String = runBlocking {
        val problems = mutableListOf<String>()
        val results = try {
            standardExecutionPractice(
                box.ki, code,
                onCompileError = { d -> d.forEach { problems += "compile: ${it.message}" } },
                onEvalError = { d -> d.forEach { problems += "eval: ${it.message}" } },
                onEvalException = { problems += "threw: $it" },
                implicits = listOf(box),
            )
        } catch (t: Throwable) {
            problems += "threw: $t"
            emptyList()
        }
        problems.firstOrNull() ?: when (val last = results.lastOrNull()) {
            is ResultValue.Value -> last.value.toString()
            else -> last.toString()
        }
    }

    private fun expect(label: String, actual: String, expected: String) {
        val ok = expected in actual
        println("  ${if (ok) "ok  " else "FAIL"} $label" + if (ok) "" else ": wanted \"$expected\", got \"$actual\"")
        if (!ok) failures += label
    }

    private fun declarationOf(box: Box, name: String) =
        box.preamble.lines().filter { "Box.$name by" in it }.joinToString(" & ")

    @JvmStatic
    fun main(args: Array<String>) {
        val routes = """
            val walks = listOf(listOf(1, 2, 3), listOf(4, 5))
            prop(routes) = walks.filter {
                it.size >= 3
            }
            fun total() = routes.sumOf { it.sum() }
            routes = routes + listOf(listOf(7, 8, 9, 10))
            "${'$'}{total()} ${'$'}{thisBox.routes.size}"
        """.trimIndent()
        val parent = box("parent")
        expect("the declaring box reads and writes it", run(parent, routes), "40 2")
        expect(
            "its type is published", declarationOf(parent, "routes"),
            "Inheritance<kotlin.collections.List<kotlin.collections.List<kotlin.Int>>>"
        )
        val first = parent.preamble
        expect("a second run agrees", run(parent, routes), "40 2")
        val second = parent.preamble
        run(parent, routes)
        expect("the declarations do not change", (first.lines().toSet() == second.lines().toSet()).toString(), "true")
        expect("and their order settles", if (parent.preamble == second) "settled" else "$second\n-- became --\n${parent.preamble}", "settled")
        expect("a later snippet sees it", run(parent, "routes[1][3] + 1"), "11")
        expect("why. knows it", run(parent, "why.routes.toString().isNotEmpty()"), "true")

        val child = box("child", parent)
        expect("a child reads it typed", run(child, "routes.map { it.size }.sum()"), "7")
        expect("a child's own assignment shadows it", run(child, "routes = listOf(listOf(1))\nroutes.size"), "1")
        expect("without touching the parent's", run(parent, "routes.size"), "2")

        println("-- changing the type --")
        val changing = box("changing")
        expect("inferred Int", run(changing, "prop(x) = 1\nx + 1"), "2")
        expect("inferred String", run(changing, "prop(x) = \"a\"\nx.length"), "1")
        expect("one declaration remains", declarationOf(changing, "x"), "var Box.x by Inheritance<kotlin.String>() /*from:self*/ /**/")
        expect("then typed", run(changing, "prop<List<Int>>(x) = listOf(4)\nx.first() + 1"), "5")
        expect("then inferred again", run(changing, "prop(x) = 2.5\nx + 1"), "3.5")
        expect("then the first typed form again", run(changing, "prop<List<Int>>(x) = listOf(6)\nx.first() + 1"), "7")

        println("-- a child that redeclares its parent's slot --")
        val typedParent = box("typedParent")
        run(typedParent, "prop<Int>(level) = 1")
        val redeclares = box("redeclares", typedParent)
        expect("inferred under typed", run(redeclares, "prop(level) = 5\nlevel + 1"), "6")
        expect("again", run(redeclares, "prop(level) = 6\nlevel + 1"), "7")
        expect("no conflict is reported", gatherPreambleUpwardsReport(redeclares).conflicts.size.toString(), "0")

        println("-- shapes of value --")
        val shapes = box("shapes")
        expect("across a fragment break, a box's own class keeps its type",
            run(shapes, "class Leaf(val n: Int)\nprop(leaves) = listOf(Leaf(3))\n//%-\nleaves[0].n"), "3")
        expect("a macro inside the value", run(shapes, "prop(f) = { n: Int -> println(n); n * 2 }\nf(4)"), "8")
        expect("a value on the next line", run(shapes, "prop(g) =\n    1 + 2 // three\ng"), "3")
        expect("a value that is a macro", run(shapes, "prop(block) = sourceBlock { 6 * 7 }\nblock.source.isNotEmpty()"), "true")

        expect("a collection literal", run(shapes, "prop(rows) = [[1, 2, 3], [4, 5]]\nrows[0].size + rows.size"), "5")
        expect("a filtered collection literal", run(shapes, "val w = [[1, 2, 3], [4, 5]]\nprop(long) = w.filter { it.size >= 3 }\nlong[0].sum()"), "6")

        println("-- compiled, never run --")
        val unrun = box("unrun")
        unrun.setPropertyRaw("code", "error(\"evaluated\")\nprop(paths) = listOf(listOf(1, 2))\nprop(label) = \"a\"")
        val beneath = box("beneath", unrun)
        beneath.setPropertyRaw("code", "paths[0][0] + label.length")
        fun compileOnly(box: Box) = DemoTranscriptExecSmokeTest.compileBoxOnly(box).toString()
        expect("the parent compiles", compileOnly(unrun), "[]")
        expect("its type is published", declarationOf(unrun, "paths"),
            "Inheritance<kotlin.collections.List<kotlin.collections.List<kotlin.Int>>>")
        expect("a box beneath compiles against it", compileOnly(beneath), "[]")
        beneath.setPropertyRaw("code", "paths[0][0].badMember")
        expect("with its real type", compileOnly(beneath), "badMember")

        println("-- errors --")
        val errors = box("errors")
        expect("no value", run(errors, "prop(y)"), "prop(y) needs a type")
        expect("not at the top level", run(errors, "run { prop(y) = 1 }"), "prop(y) needs a type")
        expect("a default", run(errors, "prop(y, 1) = 2"), "prop should be called like")
        expect("null", run(errors, "prop(z) = null as String?"), "cannot hold null")

        if (failures.isNotEmpty()) {
            println("inferred prop smoke FAILED: $failures")
            exitProcess(1)
        }
        println("inferred prop smoke passed")
        exitProcess(0)
    }
}
