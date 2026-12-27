@file:afield.runtime.completion.CompletionCategory("Internal")
package afield.app.server

import afield.app.diagnostics.logging.lprintln
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.ApplicationCallPipeline
import io.ktor.server.application.call
import io.ktor.server.request.path
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.Closeable
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

internal const val TAILSCALE_USER_LOGIN_HEADER = "Tailscale-User-Login"

/** What this machine's Tailscale client says about the tailnet it is on. */
internal data class TailnetIdentity(
    val dnsName: String,
    val login: String?,
    /** MagicDNS names of the online computers here, this one excluded. */
    val peers: List<String>,
)

/** Reads `tailscale status --json`; null unless Tailscale is running with a MagicDNS name. */
internal fun parseTailnetStatus(text: String): TailnetIdentity? = runCatching {
    val status = Json.parseToJsonElement(text).jsonObject
    if (status.text("BackendState") != "Running") return null
    val self = status["Self"]!!.jsonObject
    val dnsName = self.text("DNSName")?.removeSuffix(".")?.lowercase()
        ?.takeIf { it.endsWith(".ts.net") && validFieldDnsAuthority(it) } ?: return null
    // A tagged machine belongs to the pseudo-user `tagged-devices`, which is not a login.
    val login = (status["User"] as? JsonObject)?.get(self.text("UserID").orEmpty())?.jsonObject
        ?.text("LoginName")?.takeIf { '@' in it }
    val suffix = "." + dnsName.substringAfter('.')
    val peers = (status["Peer"] as? JsonObject)?.values.orEmpty().map { it.jsonObject }
        .filter { it["Online"]?.jsonPrimitive?.booleanOrNull == true && it.text("OS")?.lowercase() !in setOf("ios", "android", "tvos") }
        .mapNotNull { it.text("DNSName")?.removeSuffix(".")?.lowercase() }
        .filter { it.endsWith(suffix) && validFieldDnsAuthority(it) }
    TailnetIdentity(dnsName, login, peers.sorted())
}.getOrNull()

private fun JsonObject.text(key: String): String? = this[key]?.jsonPrimitive?.contentOrNull

/** Who may use this Field over the tailnet: this machine's own login, and any named in [extra]. */
internal fun tailnetLoginAllowed(login: String?, own: String?, extra: String?): Boolean {
    val presented = login?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
    return presented == own?.lowercase() || presented in extra.orEmpty().split(',').map { it.trim().lowercase() }
}

/**
 * The port a Field has on the tailnet: its own plus 20000, as its HTTP mirror is its own plus 10000.
 * Not the same port, because Tailscale would then be listening on it too, and every recipe that stops
 * a Field by asking `lsof` who has its port would stop Tailscale.
 */
internal fun tailnetPortFor(port: Int): Int? = (port + 20_000).takeIf { it <= 65535 }

/**
 * Publishes this Field on the tailnet through Tailscale Serve, and keeps the machine's directory of
 * running Fields.
 *
 * Serve is a proxy on this machine, so its requests arrive from loopback, with whatever `Host` the
 * caller chose. Neither can tell a tailnet caller from a local one. Serve therefore gets a listener
 * of its own ([port]): everything that arrives there is remote, must carry the login Serve
 * attests to, and is never treated as loopback by a route that is ([fieldPeerAddress]).
 *
 * Port 443 of the machine carries the directory. One Field holds it at a time; Tailscale refuses the
 * second claim, and the others keep trying, so another takes over when the holder exits.
 */
internal object FieldTailnet {
    private const val DIRECTORY_PORT = 443
    private const val RETRY_SECONDS = 60L

    val instances = FieldInstances()

    /** The loopback port that only Tailscale Serve is told about; null when nothing is published. */
    @Volatile var port: Int? = null

    @Volatile var identity: TailnetIdentity? = null

    val command: String? by lazy {
        if (System.getenv("AFIELD_TAILSCALE")?.trim()?.lowercase() in setOf("off", "0", "false", "none", "disabled")) null
        else (System.getenv("PATH").orEmpty().split(File.pathSeparator).flatMap { listOf("$it/tailscale", "$it/tailscale.exe") } +
            "/Applications/Tailscale.app/Contents/MacOS/Tailscale").firstOrNull { File(it).canExecute() && File(it).isFile }
    }

    fun admits(login: String?): Boolean =
        tailnetLoginAllowed(login, identity?.login, System.getenv("AFIELD_TAILSCALE_ALLOW"))

    /** Records this Field, and serves it on the tailnet for as long as the returned handle is open. */
    fun publish(instance: FieldInstance, listener: Int?): Closeable {
        port = listener
        runCatching { instances.publish(instance) }
            .onFailure { lprintln("warning,server", "Could not record this Field in ~/.afield/instances: ${it.message}") }
        val served = tailnetPortFor(instance.port)
        val worker = if (listener == null || served == null) null
        else thread(isDaemon = true, name = "field-tailnet") { serve(instance, served, listener) }
        return Closeable {
            worker?.interrupt()
            runCatching { instances.retract(instance.pid) }
        }
    }

    private fun serve(instance: FieldInstance, served: Int, listener: Int) {
        var own: Process? = null
        var directory: Process? = null
        var published = false
        var explained = false
        try {
            while (!Thread.currentThread().isInterrupted) {
                val current = run("status", "--json")?.let(::parseTailnetStatus)
                if (current != null) {
                    identity = current
                    if (own?.isAlive != true) {
                        val output = StringBuilder()
                        own = claim(served, "http://127.0.0.1:$listener", output)
                        if (own != null) {
                            lprintln("info,server", "on your tailnet: https://${current.dnsName}:$served")
                        } else if (!explained) {
                            explained = true
                            lprintln("warning,server", "Tailscale would not serve port $served: ${output.trim().take(300)}")
                        }
                    }
                    if (directory?.isAlive != true && own != null && !portServed(DIRECTORY_PORT)) {
                        directory = claim(DIRECTORY_PORT, "http://127.0.0.1:$listener/fields", StringBuilder())
                        if (directory != null) lprintln("info,server", "all Fields on this machine: https://${current.dnsName}/")
                    }
                }
                val live = own?.isAlive == true
                if (live != published) {
                    runCatching { instances.publish(instance.copy(tailnetPort = served.takeIf { live })) }.onSuccess { published = live }
                }
                Thread.sleep(RETRY_SECONDS * 1000)
            }
        } catch (_: InterruptedException) {
            // Field is stopping.
        } finally {
            directory?.let(::release)
            own?.let(::release)
            runCatching { instances.retract(instance.pid) }
        }
    }

    private fun portServed(port: Int): Boolean {
        val status = runCatching { Json.parseToJsonElement(run("serve", "status", "--json") ?: "{}").jsonObject }
            .getOrNull() ?: return true
        val foreground = (status["Foreground"] as? JsonObject)?.values.orEmpty()
        return (foreground + status).any { ((it as? JsonObject)?.get("TCP") as? JsonObject)?.containsKey("$port") == true }
    }

    /**
     * Runs a foreground `tailscale serve`, whose configuration Tailscale drops when it exits. Returns
     * null if it did not take the port. On Unix a small shell holds our end of its stdin, so the
     * serve ends with this JVM even when the JVM is killed outright.
     */
    private fun claim(servedPort: Int, target: String, output: StringBuilder): Process? {
        val serve = listOf(command!!, "serve", "--yes", "--https=$servedPort", target)
        val windows = System.getProperty("os.name").startsWith("Windows")
        val script = "exec 3<&0; \"\$@\" 3<&- & p=\$!; (cat <&3; kill \$p) >/dev/null 2>&1 & wait \$p"
        val process = runCatching {
            tailscale(if (windows) serve else listOf("/bin/sh", "-c", script, "field-tailnet") + serve).start()
        }.getOrElse { output.append(it.message); return null }
        val ready = java.util.concurrent.CountDownLatch(1)
        thread(isDaemon = true, name = "field-tailnet-$servedPort") {
            runCatching {
                process.inputStream.bufferedReader().forEachLine { line ->
                    synchronized(output) { if (output.length < 2000) output.appendLine(line) }
                    if ("Available within your tailnet" in line) ready.countDown()
                }
            }
            ready.countDown()
        }
        val answered = try {
            ready.await(20, TimeUnit.SECONDS)
        } catch (stopping: InterruptedException) {
            release(process)
            throw stopping
        }
        val took = answered && synchronized(output) { "Available within your tailnet" in output }
        if (took) return process
        release(process)
        return null
    }

    private fun release(process: Process) {
        runCatching { process.outputStream.close() }
        if (!runCatching { process.waitFor(2, TimeUnit.SECONDS) }.getOrDefault(false)) {
            process.descendants().forEach(ProcessHandle::destroy)
            process.destroy()
        }
    }

    private fun tailscale(arguments: List<String>) = ProcessBuilder(arguments).redirectErrorStream(true)
        .apply { environment()["TAILSCALE_BE_CLI"] = "1" }

    private fun run(vararg arguments: String): String? {
        val process = runCatching { tailscale(listOf(command!!) + arguments).start() }.getOrNull() ?: return null
        process.outputStream.close()
        val watchdog = thread(isDaemon = true) {
            runCatching { if (!process.waitFor(10, TimeUnit.SECONDS)) process.destroyForcibly() }
        }
        val text = runCatching { process.inputStream.bufferedReader().readText() }.getOrNull()
        watchdog.join()
        return text?.takeIf { process.exitValue() == 0 }
    }
}

/** True for a request that came through Tailscale Serve, whether Field set the Serve up or somebody did by hand. */
internal fun ApplicationCall.isTailnetCall(): Boolean =
    FieldTailnet.port == request.local.localPort || request.headers[TAILSCALE_USER_LOGIN_HEADER] != null

/**
 * The peer address for a "this machine only" check. A tailnet caller reaches us from loopback, by way
 * of Tailscale's proxy, and is reported as what it is instead: not an address, so not loopback.
 */
internal fun ApplicationCall.fieldPeerAddress(): String =
    if (isTailnetCall()) "tailnet" else request.local.remoteAddress

/** Refuses a tailnet request, WebSocket upgrades included, unless Tailscale attests to an admitted login. */
internal fun Application.installTailnetGuard(admits: (String?) -> Boolean = FieldTailnet::admits) {
    intercept(ApplicationCallPipeline.Setup) {
        if (!call.isTailnetCall()) return@intercept
        val login = call.request.headers[TAILSCALE_USER_LOGIN_HEADER]
        if (admits(login)) return@intercept
        lprintln("warning,server", "Refused ${call.request.path()} over the tailnet from ${login ?: "a device with no login"}")
        call.respondText(
            "This Field admits only its owner's Tailscale login. To admit another, start Field with " +
                "AFIELD_TAILSCALE_ALLOW=<login>[,<login>].",
            status = HttpStatusCode.Forbidden,
        )
        finish()
    }
}

/** The Fields of one computer, as its `/instances.json` lists them. */
@Serializable
internal data class FieldMachine(val machine: String, val fields: List<FieldInstance>)

private val machineJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** `/fields`: every Field on this machine and on the tailnet's other machines. */
internal fun Route.installFieldDirectoryRoutes() {
    get("/fields/instances.json") {
        if (call.refuseForeignDirectoryRequest()) return@get
        val listing = FieldMachine(FieldTailnet.identity?.dnsName ?: "localhost", call.listedInstances())
        call.respondText(machineJson.encodeToString(FieldMachine.serializer(), listing), ContentType.Application.Json)
    }
    // Serve maps the root of port 443 to one of these, and which one is Tailscale's business.
    get("/fields") {
        if (call.refuseForeignDirectoryRequest()) return@get
        call.respondFieldDirectory()
    }
    get("/fields/") {
        if (call.refuseForeignDirectoryRequest()) return@get
        call.respondFieldDirectory()
    }
}

private suspend fun ApplicationCall.respondFieldDirectory() {
    val here = FieldMachine(FieldTailnet.identity?.dnsName ?: "localhost", listedInstances())
    val others = fetchPeerDirectories(FieldTailnet.identity?.peers.orEmpty())
    response.header(HttpHeaders.CacheControl, "no-store")
    respondText(fieldDirectoryHtml(here, others, local = !isTailnetCall()), ContentType.Text.Html)
}

/** A caller on the tailnet is told only of the Fields it could open. */
private suspend fun ApplicationCall.listedInstances(): List<FieldInstance> =
    withContext(Dispatchers.IO) { FieldTailnet.instances.running() }.filter { it.tailnetPort != null || !isTailnetCall() }

private suspend fun ApplicationCall.refuseForeignDirectoryRequest(): Boolean {
    val local = isLoopbackDocsClient(fieldPeerAddress())
    val sameSite = request.headers["Sec-Fetch-Mode"] == "navigate" ||
        isSameSiteRequest(request.headers[SEC_FETCH_SITE_HEADER], request.headers[HttpHeaders.Origin], request.headers[HttpHeaders.Host])
    if ((local || isTailnetCall()) && sameSite) return false
    respondText("The Field directory answers this machine and its tailnet.", status = HttpStatusCode.Forbidden)
    return true
}

private val peerClient by lazy {
    HttpClient.newBuilder().connectTimeout(Duration.ofMillis(1500)).followRedirects(HttpClient.Redirect.NEVER).build()
}

/** Most peers have no Field, or are asleep: each gets two seconds, all at once, and silence means nothing to list. */
private suspend fun fetchPeerDirectories(peers: List<String>): List<FieldMachine> = coroutineScope {
    peers.map { peer ->
        async(Dispatchers.IO) {
            runCatching {
                val request = HttpRequest.newBuilder(URI("https://$peer/instances.json")).timeout(Duration.ofSeconds(2)).build()
                val response = peerClient.send(request, HttpResponse.BodyHandlers.ofString())
                if (response.statusCode() != 200) return@runCatching null
                // The name we asked, not the name it answers with, is what the links are built from.
                machineJson.decodeFromString(FieldMachine.serializer(), response.body()).copy(machine = peer)
            }.getOrNull()
        }
    }.awaitAll().filterNotNull()
}

internal fun fieldDirectoryHtml(here: FieldMachine, others: List<FieldMachine>, local: Boolean): String {
    fun String.escaped() = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    fun section(machine: FieldMachine, host: String, remote: Boolean): String {
        val linked = machine.fields.map { it to if (remote) it.tailnetPort else it.port }.filter { (_, port) -> port != null && port in 1..65535 }
        val rows = linked.joinToString("\n") { (field, port) ->
            val checkout = field.repoRoot.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\')
            val branch = field.branch?.let { " <span>${it.escaped()}</span>" }.orEmpty()
            """<li><a href="https://$host:$port/welcome"><b>${checkout.escaped()}</b>$branch<i>:$port</i>""" +
                """<small>${field.workspace.escaped()}</small></a></li>"""
        }
        return "<h2>${machine.machine.substringBefore('.').escaped()}</h2>\n" +
            if (rows.isEmpty()) "<p>No Fields running.</p>" else "<ul>\n$rows\n</ul>"
    }
    val sections = listOf(section(here, if (local) "localhost" else here.machine, remote = !local)) +
        others.filter { it.fields.isNotEmpty() }.map { section(it, it.machine, remote = true) }
    return """<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>Fields</title>
<style>
:root { color-scheme: light dark; }
body { font: 15px/1.45 system-ui, sans-serif; max-width: 44rem; margin: 2.5rem auto; padding: 0 1rem; }
h2 { font-size: 1rem; margin: 2rem 0 .5rem; }
ul { list-style: none; margin: 0; padding: 0; }
a { display: block; padding: .6rem .75rem; margin: .25rem 0; border: 1px solid color-mix(in srgb, currentColor 18%, transparent); border-radius: 6px; color: inherit; text-decoration: none; overflow-wrap: anywhere; }
a:hover, a:focus-visible { border-color: currentColor; }
i { float: right; font-style: normal; font-variant-numeric: tabular-nums; }
span, small, p { opacity: .65; } small { display: block; }
</style></head><body>
${sections.joinToString("\n")}
</body></html>
"""
}
