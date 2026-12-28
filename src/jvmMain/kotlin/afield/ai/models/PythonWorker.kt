package afield.ai.models

import afield.app.diagnostics.logging.lprintln
import afield.lang.python.PythonInterface
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.io.BufferedWriter
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * A Python process that answers one JSON object per line with one JSON object per line, kept alive so
 * that whatever it loads (a speech model) loads once: `python/fieldvoice/whisper_worker.py` behind
 * [VoiceTranscriber], and `word_worker.py` behind `hear(...)`.
 *
 * The process starts on the first [ask] and must print `{"ready": true, ...}` before anything else;
 * `{"ready": false, "error": ...}` is how it says a package is missing. A reply that does not come in
 * time, or a process that dies, ends the worker with its stderr in the error, and the next [ask]
 * starts another.
 *
 * Not thread safe: a caller asks one thing at a time.
 *
 * @param unavailable how an error begins when the worker cannot start
 * @param noun what the worker is called in an error or a log line
 * @param restarts when it will start again, for the error after it stops
 * @param command the command line, asked for at each start
 * @param startupMillis longest wait for the ready line, which can include downloading a model
 * @param replyMillis longest wait for one reply
 * @param starting called just before the process starts
 * @param ready called with the ready line and the executable
 */
internal class PythonWorker(
    private val unavailable: String,
    private val noun: String,
    private val restarts: String,
    private val command: () -> List<String>,
    private val startupMillis: () -> Long,
    private val replyMillis: () -> Long,
    private val starting: () -> Unit = {},
    private val ready: (JsonObject, String) -> Unit = { _, _ -> },
) {
    private var process: Process? = null
    private var input: BufferedWriter? = null
    private var replies: LinkedBlockingQueue<String>? = null
    private var stderrLog: File? = null
    private var nextId = 0

    /** Starts the process unless it is already running, and waits until it is ready. */
    fun ensure() {
        if (process?.isAlive == true) return
        stop()
        val command = command()
        starting()
        val log = File.createTempFile("field-voice-worker-", ".log").apply { deleteOnExit() }
        val started = ProcessBuilder(command)
            .redirectError(ProcessBuilder.Redirect.to(log))
            .start()
        // stdout is drained by its own thread so every read below can time out.
        val queue = LinkedBlockingQueue<String>()
        Thread({
            runCatching { started.inputStream.bufferedReader().forEachLine { queue.put(it) } }
            queue.put(EOF)
        }, "field-voice-worker-stdout").apply { isDaemon = true }.start()
        val hello = nextJson(queue, startupMillis())
        if (hello == null || hello["ready"]?.jsonPrimitive?.booleanOrNull != true) {
            started.destroyForcibly()
            started.waitFor(2, TimeUnit.SECONDS)
            val why = hello?.get("error")?.jsonPrimitive?.content
                ?: if (started.isAlive || queue.isEmpty()) "the worker did not report ready within ${startupMillis() / 1000} s"
                else "the worker exited during startup"
            val stderr = stderrTail(log)
            log.delete()
            error("$unavailable with ${command.first()}: $why$stderr")
        }
        process = started
        input = started.outputStream.bufferedWriter()
        replies = queue
        stderrLog = log
        ready(hello, command.first())
    }

    /** Sends [request] with an id added, and returns the reply that carries the same id. */
    fun ask(request: JsonObject): JsonObject {
        ensure()
        val id = ++nextId
        val line = JsonObject(mapOf("id" to JsonPrimitive(id)) + request).toString()
        val reply = try {
            input!!.apply { write(line); newLine(); flush() }
            awaitReply(id)
        } catch (t: Throwable) {
            null
        }
        if (reply != null) return reply
        // The stdout reader preserves EOF in the queue. It can see the closed pipe
        // before Process.isAlive observes the exit, especially under test load.
        val alive = process?.isAlive == true && replies?.peek() != EOF
        process?.destroyForcibly()
        process?.waitFor(2, TimeUnit.SECONDS)
        val stderr = stderrTail(stderrLog)
        stop()
        error(
            (if (alive) "The $noun did not answer within ${replyMillis() / 1000} s and was restarted"
            else "The $noun stopped") + "; $restarts.$stderr"
        )
    }

    /** Stops the process; the next [ask] starts a fresh one. */
    fun stop() {
        process?.destroyForcibly()
        process = null
        input = null
        replies = null
        stderrLog?.delete()
        stderrLog = null
    }

    /** The next JSON object line, skipping anything else the worker printed; null on EOF or timeout. */
    private fun nextJson(queue: LinkedBlockingQueue<String>, timeoutMillis: Long): JsonObject? {
        val deadline = System.nanoTime() + timeoutMillis * 1_000_000
        while (true) {
            val left = (deadline - System.nanoTime()) / 1_000_000
            if (left <= 0) return null
            val line = queue.poll(left, TimeUnit.MILLISECONDS) ?: return null
            if (line == EOF) { queue.put(EOF); return null }
            val parsed = runCatching { Json.parseToJsonElement(line) as? JsonObject }.getOrNull()
            if (parsed != null) return parsed
        }
    }

    /** The end of what the worker wrote to stderr (a Python traceback, usually), for an error message. */
    private fun stderrTail(log: File?): String {
        val text = runCatching { log?.readText().orEmpty() }.getOrDefault("")
        val tail = text.trim().takeLast(1500)
        return if (tail.isBlank()) "" else "\nWorker stderr:\n$tail"
    }

    /** The reply for request [id]. A reply to an earlier request (one that timed out) is dropped. */
    private fun awaitReply(id: Int): JsonObject? {
        val queue = replies ?: return null
        val deadline = System.nanoTime() + replyMillis() * 1_000_000
        while (true) {
            val left = (deadline - System.nanoTime()) / 1_000_000
            val reply = nextJson(queue, left) ?: return null
            if (reply["id"]?.jsonPrimitive?.intOrNull == id) return reply
            lprintln("warning,ai4", "The $noun: dropped a reply for request ${reply["id"]}, waiting for $id")
        }
    }

    companion object {
        private const val EOF = "\u0000eof"

        /** The error a reply carries when the worker could not do what it was asked, or null. */
        fun failure(reply: JsonObject): String? =
            if (reply["ok"]?.jsonPrimitive?.booleanOrNull == true) null
            else reply["error"]?.jsonPrimitive?.contentOrNull ?: ""

        /** A positive number of milliseconds from the environment, or [default]. */
        fun envMillis(name: String, default: Long) =
            System.getenv(name)?.toLongOrNull()?.takeIf { it > 0 } ?: default

        /**
         * The interpreter for the voice workers: `FIELD_VOICE_PYTHON`, else the one Field's Python boxes
         * resolved, else the checkout's `.venv`, else whatever `python3` is.
         */
        fun executable(): String {
            System.getenv("FIELD_VOICE_PYTHON")?.takeIf { it.isNotBlank() }?.let { return it }
            PythonInterface.resolvedPythonExecutable?.takeIf { File(it).canExecute() }?.let { return it }
            val windows = System.getProperty("os.name").lowercase().contains("windows")
            val venv = File(System.getProperty("user.dir"), ".venv")
            val candidates = if (windows) listOf("Scripts/python.exe") else listOf("bin/python3", "bin/python")
            candidates.map { File(venv, it) }.firstOrNull { it.canExecute() }?.let { return it.path }
            return if (windows) "python" else "python3"
        }

        /** The script [name] in `python/fieldvoice/`, beside Field or on `FIELD_PYTHONPATH`. */
        fun script(name: String): File {
            val candidates = listOf(File(System.getProperty("user.dir"), "python")) +
                (System.getenv("FIELD_PYTHONPATH")?.split(File.pathSeparator).orEmpty().map(::File))
            return candidates.map { File(it, "fieldvoice/$name") }.firstOrNull { it.isFile }
                ?: error("python/fieldvoice/$name not found beside Field.")
        }
    }
}
