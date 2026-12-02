/**
 * Process exit once embedded CPython is running: end the process before native libraries run their
 * C++ static destructors, which can wait forever for a GIL that a frozen thread holds.
 */

package afield.lang.python

import afield.app.diagnostics.logging.lprintln
import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.MemorySegment
import java.lang.foreign.ValueLayout
import java.util.concurrent.atomic.AtomicBoolean
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger

/**
 * Makes a Field that has started Python exit, instead of hanging at 0% CPU after its shutdown hooks.
 *
 * The hang, seen with PyTorch loaded (2026-12-02, eight leaked servers from one branch): the JVM
 * runs its shutdown hooks, then stops every Java thread at a final safepoint and calls libc
 * `exit()`. A Python `threading.Thread` that was inside a Java call at that moment is stopped
 * there, still holding the GIL, because Jep does not release the GIL around calls into Java.
 * `exit()` then runs the C++ static destructors of every loaded library. libtorch_python's
 * table of Python operator registrations is one of them; its destructor decrefs Python objects,
 * so it waits for the GIL, which the stopped thread never releases. The process keeps its
 * memory, and on macOS keeps a "java" entry in Cmd-Tab, until someone runs `kill -9`.
 *
 * Nothing is left to do once those destructors start: the shutdown hooks are done and the JVM has
 * finished its own teardown. So when Python has been started, [arm] puts libc `_exit(status)` on
 * the C exit-handler list, and `exit()` runs it before the destructors that were registered
 * earlier, when the libraries loaded (the list runs last-registered first). `fflush(NULL)` goes
 * on after it, so it runs first and buffered C `stdout` from native code still comes out.
 *
 * `_exit` needs the status, and the C exit handlers are not given it. JDK 21 and later report
 * every `Runtime.exit` through `System.Logger` "java.lang.Runtime" at DEBUG before any hook
 * runs, including the exit that SIGTERM and SIGINT start. Field has no `System.Logger` bridge, so
 * that logger is java.util.logging's, and [arm] listens on it. A direct [Runtime.halt] logs
 * nothing, so a caller that halts calls [beforeHalt] first.
 *
 * `AFIELD_PYTHON_EXIT_GUARD=off` leaves the normal exit in place. Nothing here runs on Windows,
 * which has no `__cxa_atexit`.
 */
object PythonExit {

    private val armed = AtomicBoolean(false)
    private val handlerInstalled = AtomicBoolean(false)

    /** Held because java.util.logging keeps loggers weakly; a collected one loses its handler. */
    private var runtimeLogger: Logger? = null

    private val statusPattern = Regex("""status: (-?\d+)""")

    private val enabled: Boolean
        get() = System.getenv("AFIELD_PYTHON_EXIT_GUARD")?.lowercase() !in setOf("off", "0", "false") &&
            !System.getProperty("os.name").lowercase().contains("windows")

    /** Called once Python is running: from then on, every exit ends the process before C++ teardown. */
    fun arm() {
        if (!enabled || !armed.compareAndSet(false, true)) return
        try {
            val logger = Logger.getLogger("java.lang.Runtime")
            logger.addHandler(object : Handler() {
                override fun publish(record: LogRecord) {
                    val status = statusPattern.find(record.message ?: return)?.groupValues?.get(1)?.toIntOrNull()
                    if (status != null) exitBeforeNativeTeardown(status)
                }

                override fun flush() {}
                override fun close() {}
            })
            // This logger carries only the exit record; it is not for the console.
            logger.useParentHandlers = false
            logger.level = Level.FINE
            runtimeLogger = logger
        } catch (t: Throwable) {
            lprintln("warning,python", "could not arm the Python exit guard: $t")
        }
    }

    /** For code about to call [Runtime.halt], which skips the exit logging that [arm] listens to. */
    fun beforeHalt(status: Int) {
        if (armed.get()) exitBeforeNativeTeardown(status)
    }

    private fun exitBeforeNativeTeardown(status: Int) {
        if (!handlerInstalled.compareAndSet(false, true)) return
        try {
            val linker = Linker.nativeLinker()
            val libc = linker.defaultLookup()
            val cxaAtexit = linker.downcallHandle(
                libc.find("__cxa_atexit").orElseThrow(),
                FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS)
            )
            // `__cxa_atexit(f, arg, dso)` later calls `f(arg)`. Passing the status as `arg` hands
            // `_exit` its int in the first argument register, where `void (*)(void*)` puts it.
            val code = MemorySegment.ofAddress((status and 0xFF).toLong())
            cxaAtexit.invokeWithArguments(libc.find("_exit").orElseThrow(), code, MemorySegment.NULL)
            cxaAtexit.invokeWithArguments(libc.find("fflush").orElseThrow(), MemorySegment.NULL, MemorySegment.NULL)
        } catch (t: Throwable) {
            System.err.println("afield: could not register the Python exit guard: $t")
        }
    }
}
