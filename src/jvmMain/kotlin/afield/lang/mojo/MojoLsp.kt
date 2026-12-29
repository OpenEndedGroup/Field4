package afield.lang.mojo

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.BufferedInputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Completion, hover, signature help, go to definition and as-you-type errors in Mojo boxes, from
 * Mojo's own language server,
 * `mojo-lsp-server`, which comes with the compiler.
 *
 * The server sees what the compiler sees: a box is translated ([MojoSource.translate]) before it is
 * sent, because Mojo refuses statements at file scope, and positions are moved between the box and
 * the module both ways. The prelude sits beside the documents as `field.mojo`: the server resolves a
 * sibling module for completion, where it does not resolve one found through `-I`.
 *
 * [MojoCatalog] stays the completion fallback, and supplies its documentation: the server's items
 * carry names and kinds only. Hover is the server's own, docstrings included.
 */
object MojoLsp {

    /** One completion the server offered. */
    data class Item(val label: String, val kind: Int?)

    /** One signature: its [label], its docstring as Markdown, and each parameter as a start and end offset into [label]. */
    data class Signature(val label: String, val documentation: String, val parameters: List<Pair<Int, Int>>)

    /** The signatures of the call around the cursor, which of them is meant, and which of its parameters the cursor is in. */
    data class Signatures(val signatures: List<Signature>, val active: Int, val activeParameter: Int)

    /**
     * Where a name is defined: in the box ([inBox], box line and columns, from 1) or in one of Field's
     * own modules ([file], `field.mojo` or `field_gpu.mojo`, its line and columns, from 1). The standard
     * library comes compiled, so names from it have no definition to go to.
     */
    data class Target(val inBox: Boolean, val line: Int, val column: Int, val endColumn: Int, val file: String? = null)

    /** Where completions, hovers, signatures, definitions and diagnostics are worked out, one at a time, away from the socket that asked. */
    val executor: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "mojo-completion").apply { isDaemon = true }
    }

    /** How long a completion may take before the catalog answers instead. A test on a busy machine raises it. */
    @Volatile
    internal var answerWithinMs = 1500L

    private var process: Process? = null
    private var out: OutputStream? = null
    private val nextId = AtomicInteger(1)
    private val pending = ConcurrentHashMap<Int, CompletableFuture<JsonElement?>>()
    /** The version last sent of each box's document, by URI. */
    private val versions = HashMap<String, Int>()

    /** The text last sent of each box's document, by URI, so asking again about unchanged code does not re-parse it. */
    private val sent = HashMap<String, String>()

    /** The latest document version the server has published diagnostics for — that is, finished parsing — by URI. */
    private val parsed = ConcurrentHashMap<String, Int>()

    /** The diagnostics the server published last for each URI, and the version they are for. */
    private val published = ConcurrentHashMap<String, Pair<Int, JsonArray>>()
    private val parsedLock = java.util.concurrent.locks.ReentrantLock()
    private val parsedSignal = parsedLock.newCondition()

    /** Where the prelude and the (never written) box documents live. */
    private val directory: Path get() = MojoCompiler.cacheRoot.resolve("lsp")

    /** Whether the server can be started at all. */
    val isAvailable: Boolean get() = MojoToolchain.lspServer != null

    /**
     * What the server offers at [cursor] in box [id]'s [code], or null when there is no server, it
     * did not answer in time, or the box could not be translated.
     */
    @Synchronized
    fun complete(id: String, code: String, cursor: Int): List<Item>? {
        val (module, line, column) = place(code, cursor) ?: return null
        val (out, uri) = sync(id, module) ?: return null
        val member = cursor > 0 && code.substring(0, cursor).trimEnd { it.isLetterOrDigit() || it == '_' }.endsWith(".")
        val result = request(out, "textDocument/completion", buildJsonObject {
            putJsonObject("textDocument") { put("uri", uri) }
            putJsonObject("position") { put("line", line); put("character", column) }
            putJsonObject("context") {
                put("triggerKind", if (member) 2 else 1)
                if (member) put("triggerCharacter", ".")
            }
        }) ?: return null
        val items = when (result) {
            is JsonObject -> result["items"]?.jsonArray
            is JsonArray -> result
            else -> null
        } ?: return emptyList()
        return items.map { it.jsonObject }.map { Item(it["label"]!!.jsonPrimitive.content, it["kind"]?.jsonPrimitive?.intOrNull) }
    }

    /**
     * The server's errors and warnings for box [id]'s [code], on the box's own lines, or null when there
     * is no server, it did not finish in time, or the box could not be translated. Those on generated
     * lines are left out: the compiler reports them when the box runs.
     */
    @Synchronized
    fun diagnose(id: String, code: String): List<MojoDiagnostic>? {
        val document = document(code) ?: return null
        val (_, uri) = sync(id, document.text) ?: return null
        val (version, diagnostics) = published[uri] ?: return null
        if (version != versions[uri]) return null
        val boxLines = code.split('\n')
        return diagnostics.mapNotNull { element ->
            val d = element.jsonObject
            val range = d["range"]?.jsonObject ?: return@mapNotNull null
            val (startLine, startChar) = position(range["start"]) ?: return@mapNotNull null
            val (endLine, endChar) = position(range["end"]) ?: return@mapNotNull null
            val (boxLine, column) = toBox(document, boxLines, startLine, startChar) ?: return@mapNotNull null
            val endColumn = if (endLine == startLine) toBox(document, boxLines, endLine, endChar)!!.second else boxLines[boxLine - 1].length + 1
            MojoDiagnostic(
                kind = when (d["severity"]?.jsonPrimitive?.intOrNull) { 1 -> "error"; 2 -> "warning"; else -> "note" },
                message = d["message"]?.jsonPrimitive?.content.orEmpty(),
                line = boxLine,
                column = column,
                endColumn = maxOf(endColumn, column + 1),
            )
        }
    }

    /**
     * The signatures of the call the [cursor] is in, in box [id]'s [code], or null when there is none.
     * The server answers only for a call whose parenthesis is closed; Monaco closes one as `(` is typed,
     * and a line left open is closed for the question.
     */
    @Synchronized
    fun signatureHelp(id: String, code: String, cursor: Int): Signatures? =
        signaturesAt(id, code, cursor) ?: closedLine(code, cursor)?.let { signaturesAt(id, it, cursor) }

    private fun signaturesAt(id: String, code: String, cursor: Int): Signatures? {
        val (module, line, column) = place(code, cursor) ?: return null
        val (out, uri) = sync(id, module) ?: return null
        val result = request(out, "textDocument/signatureHelp", buildJsonObject {
            putJsonObject("textDocument") { put("uri", uri) }
            putJsonObject("position") { put("line", line); put("character", column) }
        }) as? JsonObject ?: return null
        val signatures = result["signatures"]?.jsonArray?.map { it.jsonObject }?.map { signature ->
            val label = signature["label"]!!.jsonPrimitive.content
            Signature(
                label = label,
                documentation = docstring(text(signature["documentation"]).orEmpty()),
                parameters = signature["parameters"]?.jsonArray.orEmpty().mapNotNull { parameter ->
                    when (val at = parameter.jsonObject["label"]) {
                        is JsonArray -> at[0].jsonPrimitive.intOrNull!! to at[1].jsonPrimitive.intOrNull!!
                        is JsonPrimitive -> label.indexOf(at.content).takeIf { it >= 0 }?.let { it to it + at.content.length }
                        else -> null
                    }
                },
            )
        }.orEmpty()
        if (signatures.isEmpty()) return null
        return Signatures(signatures, result["activeSignature"]?.jsonPrimitive?.intOrNull ?: 0, result["activeParameter"]?.jsonPrimitive?.intOrNull ?: 0)
    }

    /** [code] with the cursor's line closed, when it opens more parentheses than it closes; otherwise null. */
    internal fun closedLine(code: String, cursor: Int): String? {
        val end = code.indexOf('\n', cursor).takeIf { it >= 0 } ?: code.length
        val lineText = code.substring(code.lastIndexOf('\n', cursor - 1) + 1, end)
        val open = lineText.count { it == '(' } - lineText.count { it == ')' }
        return if (open > 0) code.substring(0, end) + ")".repeat(open) + code.substring(end) else null
    }

    /** Where the name at [cursor] in box [id]'s [code] is defined: the box's own names and the prelude's. */
    @Synchronized
    fun definition(id: String, code: String, cursor: Int): List<Target>? {
        val document = document(code) ?: return null
        val (module, line, column) = place(code, cursor) ?: return null
        val (out, uri) = sync(id, module) ?: return null
        val result = request(out, "textDocument/definition", buildJsonObject {
            putJsonObject("textDocument") { put("uri", uri) }
            putJsonObject("position") { put("line", line); put("character", column) }
        }) ?: return emptyList()
        val locations = when (result) {
            is JsonArray -> result.map { it.jsonObject }
            is JsonObject -> listOf(result)
            else -> emptyList()
        }
        val boxLines = code.split('\n')
        return locations.mapNotNull { location ->
            val target = location["uri"]?.jsonPrimitive?.content ?: location["targetUri"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val range = (location["range"] ?: location["targetSelectionRange"])?.jsonObject ?: return@mapNotNull null
            val (startLine, startChar) = position(range["start"]) ?: return@mapNotNull null
            val (_, endChar) = position(range["end"]) ?: return@mapNotNull null
            when {
                target == uri -> {
                    val (boxLine, from) = toBox(document, boxLines, startLine, startChar) ?: return@mapNotNull null
                    Target(true, boxLine, from, toBox(document, boxLines, startLine, endChar)!!.second)
                }
                else -> target.substringAfterLast('/').takeIf { it in MojoCompiler.preludes }
                    ?.let { Target(false, startLine + 1, startChar + 1, endChar + 1, it) }
            }
        }
    }

    private fun position(e: JsonElement?): Pair<Int, Int>? {
        val o = e as? JsonObject ?: return null
        return (o["line"]?.jsonPrimitive?.intOrNull ?: return null) to (o["character"]?.jsonPrimitive?.intOrNull ?: return null)
    }

    /** Module line [line] and character [char] (both from 0) as a box line and column (both from 1), or null on a generated line. */
    private fun toBox(document: Document, boxLines: List<String>, line: Int, char: Int): Pair<Int, Int>? {
        val boxLine = document.module.lineMap.getOrNull(line)?.takeIf { it > 0 } ?: return null
        val boxText = boxLines.getOrNull(boxLine - 1) ?: return null
        val moduleText = document.lines.getOrNull(line) ?: return null
        // A box line becomes a module line with more indent in front (inside the generated main).
        val shift = (moduleText.length - boxText.length).coerceAtLeast(0)
        return boxLine to (char - shift).coerceIn(0, boxText.length) + 1
    }

    private fun text(e: JsonElement?): String? = when (e) {
        is JsonObject -> e["value"]?.jsonPrimitive?.content
        is JsonArray -> e.mapNotNull(::text).joinToString("\n\n")
        null, is JsonNull -> null
        else -> e.jsonPrimitive.content
    }

    /**
     * The docstring part of the server's Markdown for a signature: without its `### function` heading
     * and the code block that repeats the label, and without the empty `###` headings it puts before
     * each section.
     */
    internal fun docstring(markdown: String): String =
        markdown.split("\n---\n").map { it.trim() }
            .filterNot { it.startsWith("### function") || it.startsWith("### struct") || it.removePrefix("###").trim().startsWith("```") }
            .joinToString("\n\n") { it.lines().filterNot { line -> line.trim() == "###" }.joinToString("\n").trim() }
            .trim()

    /** The server's hover for the name at [cursor] in box [id]'s [code], as Markdown, or null when it has none. */
    @Synchronized
    fun hover(id: String, code: String, cursor: Int): String? {
        val (module, line, column) = place(code, cursor) ?: return null
        val (out, uri) = sync(id, module) ?: return null
        val result = request(out, "textDocument/hover", buildJsonObject {
            putJsonObject("textDocument") { put("uri", uri) }
            putJsonObject("position") { put("line", line); put("character", column) }
        }) as? JsonObject ?: return null
        return text(result["contents"])?.lines()?.filterNot { it.trim() == "###" }?.joinToString("\n")?.trim()?.takeIf { it.isNotEmpty() }
    }

    /**
     * Send [module] as box [id]'s document, unless the server has it already, and wait until it has
     * parsed it. The output stream and the document's URI, or null when there is no server.
     */
    private fun sync(id: String, module: String): Pair<OutputStream, String>? {
        val out = running() ?: return null
        val uri = directory.resolve("box_" + id.replace(Regex("[^A-Za-z0-9_-]"), "_") + ".mojo").toUri().toString()
        if (sent[uri] == module) {
            awaitParsed(uri, versions[uri] ?: 0)
            return out to uri
        }
        val version = (versions[uri] ?: 0) + 1
        versions[uri] = version
        sent[uri] = module
        if (version == 1) {
            notify(out, "textDocument/didOpen", buildJsonObject {
                putJsonObject("textDocument") { put("uri", uri); put("languageId", "mojo"); put("version", 1); put("text", module) }
            })
        } else {
            notify(out, "textDocument/didChange", buildJsonObject {
                putJsonObject("textDocument") { put("uri", uri); put("version", version) }
                put("contentChanges", JsonArray(listOf(buildJsonObject { put("text", module) })))
            })
        }
        // A request sent while the server re-parses comes back empty, so wait for this version's diagnostics.
        awaitParsed(uri, version)
        return out to uri
    }

    private fun awaitParsed(uri: String, version: Int) {
        val until = System.currentTimeMillis() + answerWithinMs
        parsedLock.lock()
        try {
            while ((parsed[uri] ?: 0) < version && process?.isAlive == true) {
                val left = until - System.currentTimeMillis()
                if (left <= 0) return
                parsedSignal.await(left, TimeUnit.MILLISECONDS)
            }
        } finally {
            parsedLock.unlock()
        }
    }

    private fun signalParsed() {
        parsedLock.lock()
        try {
            parsedSignal.signalAll()
        } finally {
            parsedLock.unlock()
        }
    }

    /** A box as the server gets it: its translation, and that module's lines without the generated entry points. */
    internal class Document(val module: MojoModule, val lines: List<String>) {
        val text: String get() = lines.joinToString("\n") + "\n"
    }

    internal fun document(code: String): Document? {
        val module = runCatching { MojoSource.translate(code) }.getOrNull() ?: return null
        val lines = module.text.split('\n')
        // Without the generated entry points, which come last; the server needs none of them to read
        // the box. With them, Mojo 1.3's server answered about half its completions with nothing, and
        // crashed ("Crash resolving decl body") re-parsing a changed document whose function body held
        // a half-typed name.
        val entries = lines.indexOfFirst { it.startsWith("@export(\"field_") }.takeIf { it >= 0 } ?: lines.size
        return Document(module, lines.take(entries))
    }

    /** The translated module and the cursor's line and column in it, both from 0. */
    internal fun place(code: String, cursor: Int): Triple<String, Int, Int>? {
        val at = cursor.coerceIn(0, code.length)
        val boxLine = code.substring(0, at).count { it == '\n' }
        val lineStart = code.lastIndexOf('\n', at - 1) + 1
        val lineText = code.substring(lineStart).substringBefore('\n')
        val document = document(code) ?: return null
        val moduleLine = document.module.lineMap.indexOfFirst { it == boxLine + 1 }.takeIf { it in document.lines.indices } ?: return null
        val moduleText = document.lines[moduleLine]
        if (!moduleText.endsWith(lineText)) return null
        return Triple(document.text, moduleLine, at - lineStart + (moduleText.length - lineText.length))
    }

    private fun running(): OutputStream? {
        process?.takeIf { it.isAlive }?.let { return out }
        val server = MojoToolchain.lspServer ?: return null
        Files.createDirectories(directory)
        for ((name, text) in MojoCompiler.preludes) {
            val prelude = directory.resolve(name)
            if (!Files.exists(prelude) || Files.readString(prelude) != text) Files.writeString(prelude, text)
        }
        versions.clear()
        sent.clear()
        parsed.clear()
        published.clear()
        pending.clear()
        val started = runCatching {
            ProcessBuilder(server.toString()).directory(directory.toFile())
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .apply { environment()["MODULAR_TELEMETRY_ENABLED"] = "false" }
                .start()
        }.getOrNull() ?: return null
        process = started
        out = started.outputStream
        Runtime.getRuntime().addShutdownHook(Thread { started.destroy() })
        Thread({ read(BufferedInputStream(started.inputStream)) }, "mojo-lsp-reader").apply { isDaemon = true }.start()
        val init = request(started.outputStream, "initialize", buildJsonObject {
            put("processId", ProcessHandle.current().pid())
            put("rootUri", directory.toUri().toString())
            putJsonObject("capabilities") {
                putJsonObject("textDocument") {
                    putJsonObject("completion") { putJsonObject("completionItem") { put("snippetSupport", false) } }
                    putJsonObject("hover") { put("contentFormat", JsonArray(listOf(JsonPrimitive("markdown")))) }
                }
            }
        }, timeoutMs = 20_000)
        if (init == null) {
            started.destroy()
            process = null
            return null
        }
        notify(started.outputStream, "initialized", JsonObject(emptyMap()))
        return started.outputStream
    }

    private fun request(out: OutputStream, method: String, params: JsonObject, timeoutMs: Long = answerWithinMs): JsonElement? {
        val id = nextId.getAndIncrement()
        val answer = CompletableFuture<JsonElement?>()
        pending[id] = answer
        send(out, buildJsonObject { put("jsonrpc", "2.0"); put("id", id); put("method", method); put("params", params) })
        return try {
            answer.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
            null
        } finally {
            pending.remove(id)
        }
    }

    private fun notify(out: OutputStream, method: String, params: JsonObject) =
        send(out, buildJsonObject { put("jsonrpc", "2.0"); put("method", method); put("params", params) })

    private fun send(out: OutputStream, message: JsonObject) {
        val body = message.toString().toByteArray()
        runCatching {
            out.write("Content-Length: ${body.size}\r\n\r\n".toByteArray())
            out.write(body)
            out.flush()
        }
    }

    /** Read the server's messages: complete the request each answers, and note each finished parse. */
    private fun read(input: BufferedInputStream) {
        try {
            while (true) {
                var length = -1
                while (true) {
                    val header = readLine(input) ?: return
                    if (header.isEmpty()) break
                    if (header.startsWith("Content-Length:", ignoreCase = true)) length = header.substringAfter(':').trim().toInt()
                }
                if (length < 0) continue
                val body = input.readNBytes(length)
                val message = runCatching { Json.parseToJsonElement(String(body)).jsonObject }.getOrNull() ?: continue
                if (message["method"]?.jsonPrimitive?.content == "textDocument/publishDiagnostics") {
                    val params = message["params"]?.jsonObject ?: continue
                    val uri = params["uri"]?.jsonPrimitive?.content ?: continue
                    val version = params["version"]?.jsonPrimitive?.intOrNull ?: continue
                    published.merge(uri, version to (params["diagnostics"] as? JsonArray ?: JsonArray(emptyList()))) { old, new ->
                        if (new.first >= old.first) new else old
                    }
                    parsed.merge(uri, version, ::maxOf)
                    signalParsed()
                    continue
                }
                val id = message["id"]?.jsonPrimitive?.intOrNull ?: continue
                if (message.containsKey("method")) continue
                pending[id]?.complete(message["result"]?.takeIf { it !is JsonNull })
            }
        } catch (_: Exception) {
            // Read failed: as if the server went away.
        } finally {
            // The server went away (it can crash on half-written code): answer what was waiting now, and
            // the next completion starts another.
            pending.values.forEach { it.complete(null) }
            signalParsed()
        }
    }

    private fun readLine(input: BufferedInputStream): String? {
        val line = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0) return null
            if (c == '\n'.code) return line.toString().trimEnd('\r')
            line.append(c.toChar())
        }
    }

    /** LSP's `CompletionItemKind`, in the words [MojoCatalog] uses. */
    internal fun kindName(kind: Int?): String = when (kind) {
        2 -> "method"
        3, 4 -> "function"
        5, 10 -> "field"
        6 -> "value"
        7, 22 -> "struct"
        8 -> "trait"
        9 -> "module"
        14 -> "keyword"
        21 -> "comptime"
        25 -> "type"
        else -> "name"
    }
}
