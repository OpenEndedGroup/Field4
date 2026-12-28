package afield.runtime.kotlin

import afield.app.server.SessionInformation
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
 * Smoke test of `prop(name) = value`, the form of `prop<T>(name)` that takes its type from its value, and the
 * same form of `rootProp` and the reactive macros.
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

    private fun compiledPreamble(box: Box) = box.getPropertyRaw("_preamble").toString()

    /** Runs [block] and says whether it left [box]'s preamble as it was. */
    private fun unchangedBy(box: Box, block: () -> Unit): String {
        val before = box.preamble
        block()
        return if (box.preamble == before) "unchanged" else "changed from\n$before\nto\n${box.preamble}"
    }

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

        println("-- the reactive forms --")
        val reactive = box("reactive")
        for ((macro, mode) in ["propUp" to "UP", "propDown" to "DOWN", "propUpDown" to "UP_DOWN"]) {
            expect("$macro infers", run(reactive, "$macro($macro$mode) = [1, 2]\n$macro$mode.sum()"), "3")
            expect("and publishes its mode", declarationOf(reactive, "$macro$mode"),
                "ReactiveInheritance<kotlin.collections.List<kotlin.Int>>(Reactive.$mode)")
        }
        expect("a type and default written out are kept", run(reactive, "propUp<Int>(runs, 0)\nprop(runs) = 3\nruns + 1"), "4")
        expect("in the declaration", declarationOf(reactive, "runs"), "ReactiveInheritance<Int>(Reactive.UP, 0)")

        expect("which stops changing", unchangedBy(reactive) { run(reactive, "propUp<Int>(runs, 0)\nprop(runs) = 3") }, "unchanged")
        expect("and is not compiled again", compiledPreamble(reactive), "ReactiveInheritance<Int>(Reactive.UP, 0)")

        println("-- on the root --")
        val session = SessionInformation("<inferred-root>", "inferred-root", root = box("root"), ephemeral = true)
        session.root.inside = session
        fun inDocument(name: String) = box(name, session.root).also {
            it.inside = session
            session.boxes[it.id] = it
        }
        val writer = inDocument("writer")
        val reader = inDocument("reader")
        val level = "rootProp(level) = listOf(1.5)\nroot.level[0] + level.size"
        expect("the declaring box reads it both ways", run(writer, level), "2.5")
        expect("the value is on the root", session.root.getPropertyRaw("level").toString(), "[1.5]")
        expect("so is the declaration", declarationOf(session.root, "level"), "Inheritance<kotlin.collections.List<kotlin.Double>>()")
        expect("and not in the box itself", writer.preamble.lines().count { "Box.level" in it && "from:self" in it }.toString(), "0")
        expect("another box reads it", run(reader, "root.level[0] + 1"), "2.5")
        expect("a second run agrees", run(writer, level), "2.5")
        expect("its own class keeps its type across a break",
            run(writer, "class Leaf(val n: Int)\nrootProp(leaf) = Leaf(3)\n//%-\nroot.leaf.n"), "3")
        expect("a reactive one", run(writer, "rootPropUpDown(tempo) = 90\nroot.tempo + 1"), "91")
        expect("with its mode", declarationOf(session.root, "tempo"), "ReactiveInheritance<kotlin.Int>(Reactive.UP_DOWN)")
        run(reader, "rootProp<Int>(shared, 7)")
        run(writer, "rootProp(shared) = 8")
        expect("two boxes writing one slot keep its default", declarationOf(session.root, "shared"), "Inheritance<Int>(7)")
        expect("and neither changes it", unchangedBy(session.root) { run(reader, "rootProp<Int>(shared, 7)") } +
            unchangedBy(session.root) { run(writer, "rootProp(shared) = 8") }, "unchangedunchanged")
        run(writer, "rootPropDown(shared) = 9")
        expect("one can make it reactive", declarationOf(session.root, "shared"), "ReactiveInheritance<Int>(Reactive.DOWN, 7)")
        expect("and the other leaves it so", unchangedBy(session.root) { run(reader, "rootProp<Int>(shared, 7)") }, "unchanged")
        val unrunRoot = inDocument("unrunRoot")
        unrunRoot.setPropertyRaw("code", "rootPropDown(pitch) = 440.0")
        expect("one compiled and never run", compileOnly(unrunRoot), "[]")
        expect("publishes to the root", declarationOf(session.root, "pitch"), "ReactiveInheritance<kotlin.Double>(Reactive.DOWN)")

        println("-- errors --")
        val errors = box("errors")
        expect("no value", run(errors, "prop(y)"), "prop(y) needs a type")
        expect("no value, by its own name", run(errors, "rootPropDown(y)"), "Write rootPropDown<Int>(y)")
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
