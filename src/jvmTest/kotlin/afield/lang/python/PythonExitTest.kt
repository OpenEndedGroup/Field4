package afield.lang.python

import java.io.File
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * A Field that has started Python has to exit even when a native library's C++ static destructor
 * would wait forever in `exit()`, which is what libtorch_python's does when a frozen Python thread
 * holds the GIL ([PythonExit] has the whole story).
 *
 * No Python is needed to test that. The child JVM ([PythonExitTestChild]) puts a stand-in for that
 * destructor on the C exit-handler list before it arms the guard: `sleep(600)`, registered the way
 * a library's static destructors are, with `__cxa_atexit`. Then it exits. Without the guard
 * `exit()` reaches the stand-in and sleeps; with it the process ends with its own status, after
 * its shutdown hooks.
 *
 * The control case (not armed) is the premise: if it stops hanging, the stand-in no longer models
 * the destructor and the other tests prove nothing.
 */
class PythonExitTest {

    private val unix = !System.getProperty("os.name").lowercase().contains("windows")

    private class Child(val dir: File, val process: Process) {
        val output: String get() = File(dir, "out.txt").takeIf { it.exists() }?.readText().orEmpty()
        val hookRan: Boolean get() = File(dir, "hook-ran").exists()
        fun waitFor(millis: Long): Int? = if (process.waitFor(millis, TimeUnit.MILLISECONDS)) process.exitValue() else null
        fun cleanup() {
            if (process.isAlive) process.destroyForcibly().waitFor(10, TimeUnit.SECONDS)
            dir.deleteRecursively()
        }
    }

    private fun start(guard: String, ending: String): Child {
        val dir = Files.createTempDirectory("afield-python-exit").toFile()
        val java = ProcessHandle.current().info().command().orElse("java")
        val builder = ProcessBuilder(
            java, "--enable-native-access=ALL-UNNAMED", "-cp", System.getProperty("java.class.path"),
            PythonExitTestChild::class.java.name, guard, ending, dir.absolutePath,
        ).redirectErrorStream(true).redirectOutput(File(dir, "out.txt"))
        builder.environment().remove("AFIELD_PYTHON_EXIT_GUARD")
        return Child(dir, builder.start())
    }

    private fun Child.awaitReady() {
        val deadline = System.nanoTime() + 60_000_000_000L
        while (!output.contains("ready") && System.nanoTime() < deadline && process.isAlive) Thread.sleep(50)
        assertTrue(output.contains("ready"), "child never became ready:\n$output")
    }

    @Test
    fun premiseAWaitingDestructorHangsTheExit() {
        if (!unix) return
        val child = start("control", "exit")
        try {
            child.awaitReady()
            assertEquals(null, child.waitFor(3_000), "the JVM exited past the stand-in destructor — the premise is gone:\n${child.output}")
            assertTrue(child.hookRan, "the shutdown hook did not run before the hang")
        } finally {
            child.cleanup()
        }
    }

    @Test
    fun anArmedJvmExitsWithItsStatusPastTheDestructor() {
        if (!unix) return
        val child = start("armed", "exit")
        try {
            child.awaitReady()
            assertEquals(7, child.waitFor(15_000), "no exit 7 within 15 s:\n${child.output}")
            assertTrue(child.hookRan, "the shutdown hook did not run")
        } finally {
            child.cleanup()
        }
    }

    @Test
    fun anArmedJvmExitsOnSigtermPastTheDestructor() {
        if (!unix) return
        val child = start("armed", "wait")
        try {
            child.awaitReady()
            ProcessBuilder("kill", "-TERM", child.process.pid().toString()).start().waitFor(10, TimeUnit.SECONDS)
            assertEquals(143, child.waitFor(15_000), "no exit 143 within 15 s of SIGTERM:\n${child.output}")
            assertTrue(child.hookRan, "the shutdown hook did not run")
        } finally {
            child.cleanup()
        }
    }
}

/** The JVM [PythonExitTest] launches. Args: `armed|control exit|wait <dir>`. */
object PythonExitTestChild {
    @JvmStatic
    fun main(args: Array<String>) {
        val dir = File(args[2])
        // The stand-in for libtorch_python's destructor: registered before the guard, as a
        // library's static destructors are when it loads.
        val linker = Linker.nativeLinker()
        val libc = linker.defaultLookup()
        val cxaAtexit = linker.downcallHandle(
            libc.find("__cxa_atexit").orElseThrow(),
            FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS)
        )
        cxaAtexit.invokeWithArguments(libc.find("sleep").orElseThrow(), MemorySegment.ofAddress(600), MemorySegment.NULL)
        if (args[0] == "armed") PythonExit.arm()
        Runtime.getRuntime().addShutdownHook(Thread { File(dir, "hook-ran").writeText("yes") })
        println("ready")
        System.out.flush()
        if (args[1] == "exit") System.exit(7)
        Thread.sleep(120_000)
    }
}
