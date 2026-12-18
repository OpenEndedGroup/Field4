package afield.ai.models

import afield.app.diagnostics.logging.lprintln
import kotlinx.serialization.Serializable
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.SecureRandom
import java.time.Duration
import java.util.Base64
import java.util.Properties
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Talking to AI4 out loud: the optional voice front end in `optional/voice`, started and supervised here.
 *
 * Two processes, both from that folder. `voice_helper.py` owns a microphone and speakers (stdlib Python
 * plus sox); `field-voice.ts` (Node 23.5+) is the bridge that attaches to this server's websocket like
 * `tools/field_backdoor.py` does, follows one box's AI4 chat, sends what you say as a dictated message,
 * and speaks the progress and the reply. Speech-to-text, the cleanup model and text-to-speech are
 * OpenAI's, with the key the AI panel already stores ([readOpenAiCredential]).
 *
 * The helper either runs here, on loopback, when the microphone is this machine's, or on the machine you
 * sit at ([VoiceSettings.helperUrl] and its token) when Field runs on another computer. The /welcome
 * Voice panel reads [status], saves [VoiceSettings] (`~/.afield/voice.properties`) and calls [start],
 * [stop], [testSpeaker] and [testMicrophone] through `voicePage.kt`.
 */
@Serializable
data class VoiceSettings(
    /** `local`: the microphone and speakers of the machine running Field. `remote`: a helper at [helperUrl]. */
    val audio: String = "local",
    val helperUrl: String = "",
    val helperToken: String = "",
    /** builtin, airpods, default, or a device name; local helper only (a remote helper takes `--mic`). */
    val mic: String = "builtin",
    val replyVoice: String = "marin",
    val asideVoice: String = "cedar",
    val speed: Double = 1.0,
    val handsFree: Boolean = true,
    val narrate: Boolean = true,
    val chimes: Boolean = true,
    /** Pin one box's chat by name or uid; blank follows the chat you last used. */
    val box: String = "",
)

@Serializable
data class VoiceTool(val found: Boolean, val path: String = "", val version: String = "", val ok: Boolean = found, val note: String = "")

@Serializable
data class VoiceHelperState(
    val url: String = "",
    val reachable: Boolean = false,
    val platform: String = "",
    val formats: List<String> = emptyList(),
    val inputs: List<String> = emptyList(),
    val error: String = "",
)

@Serializable
data class VoiceStatus(
    val installed: Boolean,
    val folder: String,
    val sox: VoiceTool,
    val node: VoiceTool,
    val python: VoiceTool,
    val openAiKey: Boolean,
    val settings: VoiceSettings,
    val running: Boolean,
    val document: String = "",
    val helper: VoiceHelperState = VoiceHelperState(),
    val documents: List<String> = emptyList(),
    val problems: List<String> = emptyList(),
    val log: List<String> = emptyList(),
)

@Serializable
data class VoiceActionResult(val success: Boolean, val message: String, val status: VoiceStatus? = null)

object VoiceFrontEnd {
    /** The newest Node whose type stripping and `module.registerHooks` the bridge relies on. */
    private val NODE_MINIMUM = listOf(23, 5)

    internal var folder: () -> File = {
        System.getenv("FIELD_VOICE_DIR")?.takeIf { it.isNotBlank() }?.let(::File)
            ?: File(System.getProperty("user.dir"), "optional/voice")
    }
    internal var settingsFile: () -> File = {
        (System.getProperty("afield.ai.configDir")?.let(::File) ?: File(System.getProperty("user.home"), ".afield"))
            .resolve("voice.properties")
    }

    private val http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(4)).build()
    private val log = ArrayDeque<String>()
    private var bridge: Process? = null
    private var localHelper: Process? = null
    private var localHelperUrl = ""
    private var localHelperToken = ""
    private var document = ""

    private val windows get() = System.getProperty("os.name").lowercase().contains("windows")

    // ---------------------------------------------------------------- settings

    fun settings(): VoiceSettings {
        val f = settingsFile()
        if (!f.isFile) return VoiceSettings()
        val p = Properties().apply { f.inputStream().use(::load) }
        val d = VoiceSettings()
        fun s(k: String, v: String) = p.getProperty(k)?.trim() ?: v
        fun b(k: String, v: Boolean) = p.getProperty(k)?.trim()?.toBooleanStrictOrNull() ?: v
        return VoiceSettings(
            audio = s("audio", d.audio).takeIf { it == "local" || it == "remote" } ?: d.audio,
            helperUrl = s("helperUrl", d.helperUrl),
            helperToken = s("helperToken", d.helperToken),
            mic = s("mic", d.mic),
            replyVoice = s("replyVoice", d.replyVoice),
            asideVoice = s("asideVoice", d.asideVoice),
            speed = p.getProperty("speed")?.toDoubleOrNull()?.coerceIn(0.5, 3.0) ?: d.speed,
            handsFree = b("handsFree", d.handsFree),
            narrate = b("narrate", d.narrate),
            chimes = b("chimes", d.chimes),
            box = s("box", d.box),
        )
    }

    fun save(next: VoiceSettings): VoiceActionResult {
        // the panel shows a stored token as dots; sending them back means "keep it"
        val clean = validated(if (next.helperToken == "••••") next.copy(helperToken = settings().helperToken) else next)
        val f = settingsFile()
        f.parentFile.mkdirs()
        val p = Properties()
        p["audio"] = clean.audio; p["helperUrl"] = clean.helperUrl; p["helperToken"] = clean.helperToken
        p["mic"] = clean.mic; p["replyVoice"] = clean.replyVoice; p["asideVoice"] = clean.asideVoice
        p["speed"] = clean.speed.toString(); p["handsFree"] = clean.handsFree.toString()
        p["narrate"] = clean.narrate.toString(); p["chimes"] = clean.chimes.toString(); p["box"] = clean.box
        f.outputStream().use { p.store(it, "Field voice (the /welcome Voice panel)") }
        if (!windows) runCatching { f.setReadable(false, false); f.setReadable(true, true) }
        // A running voice picks the new settings up by starting again.
        val restart = synchronized(this) { bridge?.isAlive == true }.takeIf { it }?.let { document }
        if (restart != null) { stop(); start(restart) }
        return VoiceActionResult(true, if (restart != null) "Saved; voice restarted" else "Saved", status())
    }

    private val VOICE = Regex("[a-z]{2,20}")
    private val MIC = Regex("[\\p{L}\\p{N} ._'’()&+-]{0,80}")

    internal fun validated(s: VoiceSettings): VoiceSettings {
        require(s.audio == "local" || s.audio == "remote") { "audio is local or remote" }
        require(s.helperUrl.isBlank() || Regex("https?://[A-Za-z0-9.\\-\\[\\]:]+(:\\d+)?/?").matches(s.helperUrl)) {
            "the helper address looks like http://my-laptop:7788"
        }
        require(s.helperToken.length < 200 && !s.helperToken.contains('\n')) { "that token doesn't look right" }
        require(MIC.matches(s.mic)) { "unexpected characters in the microphone name" }
        require(VOICE.matches(s.replyVoice) && VOICE.matches(s.asideVoice)) { "voices are names like marin or cedar" }
        require(s.box.length <= 200 && !s.box.contains('\n')) { "box name too long" }
        return s.copy(helperUrl = s.helperUrl.trimEnd('/'), speed = s.speed.coerceIn(0.5, 3.0))
    }

    // ---------------------------------------------------------------- tools

    private fun which(vararg names: String): File? {
        val dirs = System.getenv("PATH").orEmpty().split(File.pathSeparator) +
            listOf("/opt/homebrew/bin", "/usr/local/bin", "/usr/bin", System.getProperty("user.home") + "/.local/node/bin")
        for (n in names) for (d in dirs) {
            val f = File(d, if (windows && !n.endsWith(".exe")) "$n.exe" else n)
            if (f.canExecute()) return f
        }
        return null
    }

    private fun output(vararg cmd: String): String = runCatching {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        val text = p.inputStream.bufferedReader().readText()
        p.waitFor(5, TimeUnit.SECONDS)
        text.trim()
    }.getOrDefault("")

    internal fun nodeVersionOk(version: String): Boolean {
        val parts = version.removePrefix("v").split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size < 2) return false
        return parts[0] > NODE_MINIMUM[0] || (parts[0] == NODE_MINIMUM[0] && parts[1] >= NODE_MINIMUM[1])
    }

    private fun node(): VoiceTool {
        val f = System.getenv("FIELD_VOICE_NODE")?.let(::File)?.takeIf { it.canExecute() } ?: which("node")
            ?: return VoiceTool(false, note = "Node ${NODE_MINIMUM.joinToString(".")} or newer runs the voice bridge")
        val v = output(f.path, "--version")
        val ok = nodeVersionOk(v)
        return VoiceTool(true, f.path, v, ok, if (ok) "" else "the voice bridge needs Node ${NODE_MINIMUM.joinToString(".")} or newer")
    }

    private fun sox(): VoiceTool {
        val f = which("sox") ?: return VoiceTool(false, note = "sox records the microphone (and plays sound off macOS)")
        return VoiceTool(true, f.path, output(f.path, "--version").substringAfterLast(' ').take(20).takeIf { it.length > 1 } ?: "") // Homebrew's sox prints a bare "v"
    }

    private fun python(): VoiceTool {
        val f = (if (windows) which("python", "py") else which("python3")) ?: return VoiceTool(false, note = "the helper is a Python 3 script")
        return VoiceTool(true, f.path, output(f.path, "--version").removePrefix("Python ").take(20))
    }

    // ---------------------------------------------------------------- status

    fun status(openDocuments: List<String> = emptyList()): VoiceStatus {
        val s = settings()
        val sox = sox(); val node = node(); val python = python()
        val installed = File(folder(), "field-voice.ts").isFile && File(folder(), "voice_helper.py").isFile
        val key = readOpenAiCredential() != null
        val running = synchronized(this) { bridge?.isAlive == true }
        val (url, token) = helperAddress(s)
        val helper = if (url.isBlank()) VoiceHelperState() else probeHelper(url, token)
        val problems = buildList {
            if (!installed) add("optional/voice isn't in this checkout")
            if (!node.ok) add(node.note.ifBlank { "Node isn't installed" })
            if (!key) add("no OpenAI API key: add one in the AI panel above")
            if (s.audio == "local" && !sox.found) add("sox isn't installed")
            if (s.audio == "local" && !python.found) add("Python 3 isn't installed")
            if (s.audio == "remote" && s.helperUrl.isBlank()) add("set the helper address of the machine with the microphone")
            if (s.audio == "remote" && s.helperUrl.isNotBlank() && !helper.reachable) add("the helper at ${s.helperUrl} isn't answering${helper.error.let { if (it.isBlank()) "" else ": $it" }}")
            if (afield.app.server.globalLoopbackHttpPort == null) add("the voice bridge needs Field's loopback HTTP port (AFIELD_HTTP_PORT is off)")
        }
        return VoiceStatus(
            installed, folder().path, sox, node, python, key, s.copy(helperToken = if (s.helperToken.isBlank()) "" else "••••"),
            running, if (running) document else "", helper, openDocuments, problems, synchronized(log) { log.toList() }
        )
    }

    private fun helperAddress(s: VoiceSettings): Pair<String, String> = synchronized(this) {
        if (s.audio == "remote") s.helperUrl to s.helperToken
        else if (localHelper?.isAlive == true) localHelperUrl to localHelperToken else "" to ""
    }

    private fun request(url: String, token: String, path: String, timeout: Long = 4) =
        HttpRequest.newBuilder(URI.create(url + path)).timeout(Duration.ofSeconds(timeout)).header("Authorization", "Bearer $token")

    internal fun probeHelper(url: String, token: String): VoiceHelperState = runCatching {
        val health = http.send(request(url, token, "/health").GET().build(), HttpResponse.BodyHandlers.ofString())
        if (health.statusCode() == 401) return VoiceHelperState(url, false, error = "the token doesn't match")
        if (health.statusCode() != 200) return VoiceHelperState(url, false, error = "HTTP ${health.statusCode()}")
        val h = kotlinx.serialization.json.Json.parseToJsonElement(health.body()) as kotlinx.serialization.json.JsonObject
        val devices = runCatching {
            val r = http.send(request(url, token, "/devices").GET().build(), HttpResponse.BodyHandlers.ofString())
            (kotlinx.serialization.json.Json.parseToJsonElement(r.body()) as kotlinx.serialization.json.JsonObject)["inputs"]
                .toString().let { kotlinx.serialization.json.Json.decodeFromString<List<String>>(it) }
        }.getOrDefault(emptyList())
        VoiceHelperState(
            url, true,
            platform = h["platform"]?.toString()?.trim('"').orEmpty(),
            formats = runCatching { kotlinx.serialization.json.Json.decodeFromString<List<String>>(h["formats"].toString()) }.getOrDefault(emptyList()),
            inputs = devices,
        )
    }.getOrElse { VoiceHelperState(url, false, error = it.message ?: it.javaClass.simpleName) }

    // ---------------------------------------------------------------- processes

    /** Tokens handed to child processes; their banners print them, and the log goes to the browser. */
    private val secrets = java.util.concurrent.CopyOnWriteArraySet<String>()

    private fun note(line: String) = synchronized(log) {
        if ("PI_VOICE_TOKEN" in line || "OPENAI_API_KEY" in line) return@synchronized
        val clean = secrets.fold(line) { acc, t -> if (t.length >= 8) acc.replace(t, "••••") else acc }
        log.addLast(clean.take(400))
        while (log.size > 60) log.removeFirst()
    }

    private fun pipe(p: Process, prefix: String) = thread(isDaemon = true, name = "field-voice-$prefix") {
        runCatching {
            p.inputStream.bufferedReader().forEachLine { raw ->
                val line = raw.replace(Regex("\u001b\\[[0-9;]*[A-Za-z]"), "").replace("\r", "").trim()
                if (line.isNotEmpty()) note(if (prefix == "bridge") line else "$prefix: $line")
            }
        }
        note("$prefix stopped (exit ${runCatching { p.waitFor(); p.exitValue() }.getOrDefault(-1)})")
    }

    private fun token(): String = ByteArray(18).also(SecureRandom()::nextBytes).let { Base64.getUrlEncoder().withoutPadding().encodeToString(it) }

    private fun freePort(): Int = java.net.ServerSocket(0).use { it.localPort }

    /** A helper on loopback for this machine's microphone and speakers. */
    private fun ensureLocalHelper(s: VoiceSettings): Pair<String, String> = synchronized(this) {
        if (localHelper?.isAlive == true) return localHelperUrl to localHelperToken
        val py = python().takeIf { it.found } ?: error("Python 3 isn't installed")
        if (!sox().found) error("sox isn't installed")
        val port = freePort()
        val tok = token()
        val pb = ProcessBuilder(py.path, "-u", File(folder(), "voice_helper.py").path, "--host", "127.0.0.1", "--port", "$port", "--mic", s.mic.ifBlank { "builtin" })
            .redirectErrorStream(true)
        secrets += tok
        pb.environment()["PI_VOICE_TOKEN"] = tok
        val p = pb.start()
        pipe(p, "helper")
        localHelper = p; localHelperUrl = "http://127.0.0.1:$port"; localHelperToken = tok
        // wait until it answers
        val deadline = System.nanoTime() + 5_000_000_000L
        while (System.nanoTime() < deadline && p.isAlive && !probeHelper(localHelperUrl, tok).reachable) Thread.sleep(100)
        if (!p.isAlive) error("the voice helper exited at startup; see the log below")
        return localHelperUrl to localHelperToken
    }

    fun start(documentName: String): VoiceActionResult {
        val s = settings()
        val node = node()
        if (!node.ok) return VoiceActionResult(false, node.note.ifBlank { "Node isn't installed" }, status())
        val key = readOpenAiCredential()?.first ?: return VoiceActionResult(false, "Add an OpenAI API key in the AI panel first.", status())
        val port = afield.app.server.globalLoopbackHttpPort
            ?: return VoiceActionResult(false, "The voice bridge needs Field's loopback HTTP port; unset AFIELD_HTTP_PORT=off.", status())
        if (documentName.isBlank()) return VoiceActionResult(false, "Open the document you want to talk to first.", status())
        stop(keepHelper = true)
        return runCatching {
            val (url, tok) = if (s.audio == "remote") {
                if (s.helperUrl.isBlank()) error("Set the helper address first.")
                s.helperUrl to s.helperToken
            } else ensureLocalHelper(s)
            val args = mutableListOf(node.path, "--no-warnings", File(folder(), "field-voice.ts").path, "--document", documentName, "--port", "$port")
            if (s.handsFree) args += "--listen" else args += "--voice"
            if (s.box.isNotBlank()) { args += "--box"; args += s.box }
            val pb = ProcessBuilder(args).directory(folder()).redirectErrorStream(true)
            pb.environment().apply {
                put("OPENAI_API_KEY", key)
                put("PI_VOICE_AUDIO", url)
                secrets += tok
                secrets += key
                put("PI_VOICE_TOKEN", tok)
                put("PI_VOICE_TTS_VOICE", s.replyVoice)
                put("PI_VOICE_ASIDE_VOICE", s.asideVoice)
                put("PI_VOICE_SPEED", s.speed.toString())
                put("PI_VOICE_NARRATE", if (s.narrate) "on" else "off")
                put("PI_VOICE_CHIMES", if (s.chimes) "on" else "off")
            }
            val p = pb.start()
            p.outputStream.close()
            pipe(p, "bridge")
            synchronized(this) { bridge = p; document = documentName }
            note("voice started for \"$documentName\"")
            lprintln("info,ai4", "Voice started for $documentName (helper $url)")
            VoiceActionResult(true, "Voice is on for \"$documentName\"", status())
        }.getOrElse { VoiceActionResult(false, it.message ?: it.javaClass.simpleName, status()) }
    }

    fun stop(keepHelper: Boolean = false): VoiceActionResult {
        val (b, h) = synchronized(this) { bridge.also { bridge = null } to if (keepHelper) null else localHelper.also { localHelper = null } }
        for (p in listOfNotNull(b, h)) {
            p.destroy()
            if (!p.waitFor(2, TimeUnit.SECONDS)) p.destroyForcibly()
        }
        if (b != null) note("voice stopped")
        return VoiceActionResult(true, "Voice is off", status())
    }

    // ---------------------------------------------------------------- tests

    private fun testAddress(): Pair<String, String> {
        val s = settings()
        return if (s.audio == "remote") {
            require(s.helperUrl.isNotBlank()) { "Set the helper address first." }
            s.helperUrl to s.helperToken
        } else ensureLocalHelper(s)
    }

    /** Two soft rising notes through the helper's speakers. */
    fun testSpeaker(): VoiceActionResult = runCatching {
        val (url, tok) = testAddress()
        val r = http.send(request(url, tok, "/chime").POST(HttpRequest.BodyPublishers.ofByteArray(chime())).header("Content-Type", "audio/wav").build(),
            HttpResponse.BodyHandlers.ofString())
        if (r.statusCode() != 200) error("the helper said ${r.statusCode()}: ${r.body()}")
        VoiceActionResult(true, "Played a chime on ${if (url.contains("127.0.0.1")) "this machine" else url}. Did you hear it?", status())
    }.getOrElse { VoiceActionResult(false, it.message ?: it.javaClass.simpleName, status()) }

    /** Two seconds from the helper's microphone, reported as a level. */
    fun testMicrophone(): VoiceActionResult = runCatching {
        val (url, tok) = testAddress()
        val r = http.send(request(url, tok, "/mic", 6).POST(HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofInputStream())
        if (r.statusCode() != 200) error("the helper said ${r.statusCode()}")
        val pcm = r.body().use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(4800)
            val deadline = System.nanoTime() + 2_000_000_000L
            while (System.nanoTime() < deadline && out.size() < 96_000) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
            }
            out.toByteArray()
        }
        if (pcm.size < 4800) error("no audio came from the microphone (permission? device?)")
        var peak = 0.0; var sum = 0.0
        val n = pcm.size / 2
        for (i in 0 until n) {
            val v = ((pcm[2 * i].toInt() and 0xff) or (pcm[2 * i + 1].toInt() shl 8)).toShort() / 32768.0
            peak = maxOf(peak, kotlin.math.abs(v)); sum += v * v
        }
        val rms = sqrt(sum / n)
        val db = if (rms > 0) 20 * log10(rms) else -120.0
        val verdict = when {
            peak < 0.002 -> "silence: the microphone may be muted or blocked"
            db > -45 -> "it hears you"
            else -> "quiet room noise only; speak during the test to check it hears you"
        }
        VoiceActionResult(true, "Microphone level %.0f dB, peak %.2f: %s".format(db, peak, verdict), status())
    }.getOrElse { VoiceActionResult(false, it.message ?: it.javaClass.simpleName, status()) }

    internal fun chime(): ByteArray {
        val rate = 24000
        val notes = listOf(880.0 to 70, 1175.0 to 110)
        val total = (notes.sumOf { it.second } + 250) * rate / 1000
        val pcm = DoubleArray(total)
        var start = 0
        for ((f, ms) in notes) {
            val s0 = rate * start / 1000
            for (i in 0 until rate * (ms + 250) / 1000) {
                if (s0 + i >= total) break
                val t = i.toDouble() / rate
                val env = minOf(1.0, t / 0.006) * exp(-t / 0.09)
                pcm[s0 + i] += env * (sin(2 * PI * f * t) + 0.25 * sin(4 * PI * f * t))
            }
            start += ms
        }
        val out = java.nio.ByteBuffer.allocate(44 + total * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray()).putInt(36 + total * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(total * 2)
        for (v in pcm) out.putShort((v.coerceIn(-1.0, 1.0) * 0.16 * 32767).toInt().toShort())
        return out.array()
    }

    init {
        Runtime.getRuntime().addShutdownHook(Thread { runCatching { stop() } })
    }
}

/** Voice in the welcome page's Optional native libraries grid: sox and Node, and where to set it up. */
object VoiceCapability : afield.runtime.NativeCapability {
    override val name = "voice"
    override val title = "Talking to AI4 (voice)"
    override val area = afield.runtime.NativeArea.AUDIO
    override val docsPage = "voice.md"
    override val buildTask = ""
    override val install: Map<String, List<String>> = mapOf(
        "macos" to listOf("brew install sox node"),
        "linux" to listOf(
            "sudo apt install sox libsox-fmt-mp3    # or dnf/pacman: sox",
            "# Node 23.5 or newer: your distribution's nodejs if it is that new, else nodejs.org or nvm",
        ),
        "windows" to listOf(
            "winget install --id ChrisBagwell.SoX --exact",
            "winget install --id OpenJS.NodeJS.LTS --exact",
        ),
    )

    private val sox: java.io.File?
        get() = System.getenv("PATH").orEmpty().split(java.io.File.pathSeparator).plus(listOf("/opt/homebrew/bin", "/usr/local/bin", "/usr/bin"))
            .flatMap { listOf(java.io.File(it, "sox"), java.io.File(it, "sox.exe")) }.firstOrNull { it.canExecute() }

    override val isAvailable: Boolean
        get() = sox != null && java.io.File(VoiceFrontEnd.folder(), "field-voice.ts").isFile

    override val location: String? get() = sox?.parent?.takeIf { isAvailable }

    override fun describe(): String =
        if (isAvailable) "sox at ${sox?.path}; set it up in the Voice panel"
        else "needs sox and Node 23.5+; then the Voice panel on /welcome"
}
