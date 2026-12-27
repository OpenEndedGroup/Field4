package afield.app.server

import io.ktor.server.application.install
import io.ktor.server.engine.connector
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.webSocket
import kotlinx.coroutines.runBlocking
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.WebSocket
import java.nio.file.Files
import java.util.concurrent.ExecutionException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FieldTailnetTest {
    private val status = """{"BackendState":"Running",
        "Self":{"DNSName":"studio.example.ts.net.","UserID":7},
        "User":{"7":{"LoginName":"me@example.com"},"8":{"LoginName":"tagged-devices"}},
        "Peer":{
          "a":{"Online":true,"OS":"linux","DNSName":"render.example.ts.net."},
          "b":{"Online":true,"OS":"iOS","DNSName":"tablet.example.ts.net."},
          "c":{"Online":false,"OS":"linux","DNSName":"asleep.example.ts.net."},
          "d":{"Online":true,"OS":"linux","DNSName":"hello.ts.net."}}}"""

    @Test
    fun statusNamesThisMachineItsLoginAndTheOnlineComputers() {
        assertEquals(
            TailnetIdentity("studio.example.ts.net", "me@example.com", listOf("render.example.ts.net")),
            parseTailnetStatus(status),
        )
        assertNull(parseTailnetStatus(status.replace("\"UserID\":7", "\"UserID\":8"))!!.login)
        assertNull(parseTailnetStatus(status.replace("Running", "Stopped")))
        assertNull(parseTailnetStatus("not json"))
    }

    @Test
    fun onlyTheOwnerAndNamedLoginsAreAdmitted() {
        assertTrue(tailnetLoginAllowed("Me@example.com", "me@example.com", null))
        assertTrue(tailnetLoginAllowed("you@example.com", "me@example.com", "x@example.com, you@example.com"))
        assertFalse(tailnetLoginAllowed("you@example.com", "me@example.com", null))
        assertFalse(tailnetLoginAllowed(null, null, null))
        assertFalse(tailnetLoginAllowed("", null, ","))
    }

    @Test
    fun theServeListenerIsRemoteWhateverItsRequestsClaim() {
        val server = embeddedServer(Netty, configure = {
            repeat(2) { connector { host = "127.0.0.1"; port = 0 } }
        }) {
            installTailnetGuard { it == "me@example.com" }
            install(WebSockets)
            routing {
                get("/peer") { call.respondText(isLoopbackDocsClient(call.fieldPeerAddress()).toString()) }
                webSocket("/ws") { }
            }
        }.start(wait = false)
        val before = FieldTailnet.port
        try {
            val (local, tailnet) = runBlocking { server.engine.resolvedConnectors() }.map { it.port }
            FieldTailnet.port = tailnet
            HttpClient.newHttpClient().use { client ->
                fun ask(port: Int, login: String? = null): Pair<Int, String> {
                    val request = HttpRequest.newBuilder(URI("http://127.0.0.1:$port/peer"))
                    if (login != null) request.header(TAILSCALE_USER_LOGIN_HEADER, login)
                    val response = client.send(request.build(), HttpResponse.BodyHandlers.ofString())
                    return response.statusCode() to response.body()
                }
                assertEquals(200 to "true", ask(local))
                // A tagged device: loopback peer, Host 127.0.0.1, and no login. Only the port gives it away.
                assertEquals(403, ask(tailnet).first)
                assertEquals(403, ask(tailnet, "you@example.com").first)
                assertEquals(200 to "false", ask(tailnet, "me@example.com"))
                // A Serve somebody pointed at the ordinary port by hand.
                assertEquals(403, ask(local, "you@example.com").first)
                assertEquals(200 to "false", ask(local, "me@example.com"))

                fun upgrade(port: Int) = client.newWebSocketBuilder()
                    .buildAsync(URI("ws://127.0.0.1:$port/ws"), object : WebSocket.Listener {}).get()
                upgrade(local).abort()
                assertFailsWith<ExecutionException> { upgrade(tailnet) }
            }
        } finally {
            FieldTailnet.port = before
            server.stop(0, 2000)
        }
    }

    @Test
    fun deadAndRecycledProcessesLeaveTheDirectory() {
        val directory = Files.createTempDirectory("field-instances")
        try {
            val instances = FieldInstances(directory)
            val self = ProcessHandle.current()
            val started = self.info().startInstant().get().toEpochMilli()
            val live = FieldInstance(self.pid(), 9092, "/w", "/r", "main", 1, started)
            instances.publish(live)
            instances.publish(live.copy(pid = Long.MAX_VALUE, port = 9093))
            assertEquals(listOf(live), instances.running())
            assertFalse(Files.exists(directory.resolve("${Long.MAX_VALUE}.json")))
            instances.publish(live.copy(processStartedAtEpochMs = started - 60_000))
            assertEquals(emptyList(), instances.running())
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun thePageEscapesWhatAPeerSaysAndLinksOnlyToThatPeer() {
        val hostile = FieldInstance(1, 9745, "<script>w</script>", "/r/<b>x", "\"><i>", 1, tailnetPort = 29745)
        val html = fieldDirectoryHtml(
            FieldMachine("studio.example.ts.net", emptyList()),
            listOf(FieldMachine("render.example.ts.net", listOf(hostile))),
            local = true,
        )
        assertFalse("<script>" in html || "<b>x" in html || "\"><i>" in html)
        assertTrue("https://render.example.ts.net:29745/welcome" in html)
        assertFalse(":9745" in html)
    }
}
