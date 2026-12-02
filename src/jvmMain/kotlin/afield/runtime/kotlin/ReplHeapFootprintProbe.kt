package afield.runtime.kotlin

import java.lang.management.ManagementFactory
import javax.management.ObjectName
import kotlinx.coroutines.async
import kotlin.system.exitProcess

/*
FIELD_TEST
id: kotlin.repl-heap-footprint.probe
runner: jvm-main
entrypoint: afield.runtime.kotlin.ReplHeapFootprintProbe
tags: [probe, kotlin, k2, memory]
timeoutSec: 900
expect:
  exitCode: 0
  stdoutContains:
    - "ReplHeapFootprintProbe ok"
*/
/**
 * How much heap one box's Kotlin engine retains, measured at several engine counts.
 *
 * For each population N (from `-Dafield.replFootprint.n` or `AFIELD_REPL_FOOTPRINT_N`, default `1,10,50`), builds N
 * [KotlinInterface2] engines, the kind every code box gets, runs `val x = <i>; x + 1` in each and
 * keeps them all alive. Used heap after repeated `System.gc()` is compared with the baseline before
 * the first engine (one keeper engine already warmed the shared compiler application), and printed
 * as bytes per engine. `AFIELD_REPL_FOOTPRINT_COMPLETION=true` also warms each engine's completion
 * delegate, as opening a box's editor does. The class histogram of the largest population is
 * printed, top 25 by bytes, so what dominates is visible. Each engine also runs `x * 10` and checks
 * it sees its own `x`, and the first a type error that must come back as a compile diagnostic.
 * `AFIELD_SHARED_REPL_ENV=1` measures [SharedReplEnvironment]. After each population is disposed,
 * the heap is measured again (`leftPerEngine`). `AFIELD_REPL_FOOTPRINT_TRACE=1` records a JFR
 * old-object sample with reference chains to `AFIELD_REPL_FOOTPRINT_JFR` (read with `jfr print
 * --events OldObjectSample`), which is how the shared mode's retainers were found;
 * `AFIELD_REPL_FOOTPRINT_HPROF=<file>` dumps the live heap at the end, disposed engines included
 * if anything still reaches them. Results live in
 * `dev_docs/REPL_HEAP_FOOTPRINT.md`.
 */
object ReplHeapFootprintProbe {

    private fun usedAfterGc(): Long {
        val rt = Runtime.getRuntime()
        var last = Long.MAX_VALUE
        repeat(6) {
            System.gc(); Thread.sleep(150)
            last = minOf(last, rt.totalMemory() - rt.freeMemory())
        }
        return last
    }

    private fun histogram(top: Int): String {
        val out = ManagementFactory.getPlatformMBeanServer().invoke(
            ObjectName("com.sun.management:type=DiagnosticCommand"), "gcClassHistogram",
            arrayOf<Any>(arrayOf<String>()), arrayOf(Array<String>::class.java.name),
        ) as String
        return out.lines().take(top + 3).joinToString("\n")
    }

    private fun build(i: Int, completion: Boolean): KotlinScriptEngine {
        val e = KotlinInterface2()
        var failure: String? = null
        e.execAndWait("val x = $i; x + 1", { failure = "compile $it" }, { failure = "eval $it" }, { failure = "exception $it" }, emptyList())
        check(failure == null) { "engine $i failed: $failure" }
        // Each engine must see its own history, never another engine's `x` (the shared mode's risk).
        val r = e.execAndWait("x * 10", { failure = "compile $it" }, { failure = "eval $it" }, { failure = "exception $it" }, emptyList())
        val v = (r as? kotlin.script.experimental.api.ResultValue.Value)?.value
        check(failure == null && v == i * 10) { "engine $i read x*10 = $v ($failure)" }
        if (i == 0) {
            var compileError: String? = null
            e.execAndWait("val y: Int = \"no\"", { compileError = it.joinToString { d -> d.message } }, {}, {}, emptyList())
            check(compileError?.contains("mismatch", ignoreCase = true) == true) { "engine $i compile error not reported: $compileError" }
        }
        if (completion) kotlinx.coroutines.runBlocking { e.warmCompletion() }
        return e
    }

    // Its own function, so no engine stays on main's frame once disposed.
    private fun population(n: Int, base: Long, completion: Boolean, histogram: Boolean) {
        val t0 = System.nanoTime()
        // AFIELD_REPL_FOOTPRINT_PARALLEL=1: build and run every engine at once, as a document's boxes
        // all starting together do (the harness blocks IO threads; compiles go where they normally go).
        val engines = if (System.getenv("AFIELD_REPL_FOOTPRINT_PARALLEL") == "1") kotlinx.coroutines.runBlocking {
            val scope = this; (0 until n).map { i -> scope.async(kotlinx.coroutines.Dispatchers.IO) { build(i, completion) } }.map { it.await() }
        } else (0 until n).map { build(it, completion) }
        val ms = (System.nanoTime() - t0) / 1_000_000
        val used = usedAfterGc()
        val per = (used - base) / n
        println("ReplHeapFootprint N=$n base=${base shr 20} MiB used=${used shr 20} MiB perEngine=${per / 1024} KiB build=${ms / n} ms/engine")
        if (histogram) println(histogram(25))
        engines.forEach { it.dispose() }
    }

    @JvmStatic
    fun main(args: Array<String>) {
        val ns = ((System.getProperty("afield.replFootprint.n") ?: System.getenv("AFIELD_REPL_FOOTPRINT_N")) ?: "1,10,50").split(",").map { it.trim().toInt() }
        val completion = (System.getProperty("afield.replFootprint.completion") ?: System.getenv("AFIELD_REPL_FOOTPRINT_COMPLETION")) == "true"
        val keeper = build(-1, completion)
        val jfr = if (System.getenv("AFIELD_REPL_FOOTPRINT_TRACE") == "1") jdk.jfr.Recording().apply {
            enable("jdk.OldObjectSample").with("cutoff", "infinity")
            start()
        } else null
        println("ReplHeapFootprintProbe maxHeap=${Runtime.getRuntime().maxMemory() shr 20} MiB completion=$completion sharedReplEnvironment=${SharedReplEnvironment.enabled}")
        for ((index, n) in ns.withIndex()) {
            val base = usedAfterGc()
            population(n, base, completion, histogram = index == ns.lastIndex)
            // What disposed engines leave behind: a box's every run replaces its engine.
            val after = usedAfterGc()
            if (System.getenv("AFIELD_REPL_FOOTPRINT_TRACE") == "1") println(histogram(400).lines().joinToString("\n") { "AFTER$index $it" })
            println("ReplHeapFootprint N=$n afterDispose=${after shr 20} MiB leftPerEngine=${(after - base) / n / 1024} KiB")
        }
        System.getenv("AFIELD_REPL_FOOTPRINT_HPROF")?.let { out ->
            ManagementFactory.getPlatformMXBean(com.sun.management.HotSpotDiagnosticMXBean::class.java).dumpHeap(out, true)
            println("TRACE heap dumped to $out")
        }
        jfr?.let {
            val out = java.nio.file.Path.of(System.getenv("AFIELD_REPL_FOOTPRINT_JFR") ?: "build/repl-footprint.jfr")
            it.dump(out); it.close(); println("TRACE jfr dumped to ${out.toAbsolutePath()}")
        }
        keeper.dispose()
        println("ReplHeapFootprintProbe ok")
        exitProcess(0)
    }
}
