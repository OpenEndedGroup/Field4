package afield.io.mqtt

import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Bugs found running against mosquitto 2.1.2, pinned without needing mosquitto installed. */
class MqttInteropRegressionTest {

    // Overlapping filters: MqttCoverScenarios, run against MqttBroker here and mosquitto in the interop test.
    private fun scenarios(block: MqttCoverScenarios.() -> Unit) = MqttBroker().use { b -> MqttCoverScenarios(b.url).use(block) }

    @Test fun overlappingHandlersGetOneCopyEach() = scenarios { overlappingHandlersGetOneCopyEach() }
    @Test fun identicalRepeatsAllArrive() = scenarios { identicalRepeatsAllArrive() }
    @Test fun retainedReplayToSubsumedLateSubscriber() = scenarios { retainedReplayToSubsumedLateSubscriber() }
    @Test fun coverSwapsWithoutLoss() = scenarios { coverSwapsWithoutLoss() }
    @Test fun qosUpgradeResubscribesCover() = scenarios { qosUpgradeResubscribesCover() }

    /** Nothing reaches the socket before CONNECT, nor between CONNECT and CONNACK; it is queued instead. */
    @Test
    fun nothingIsSentBeforeConnack() {
        // On loopback, not every interface: macOS can give a wildcard socket a port another process already
        // holds on 127.0.0.1, and the client then connects to that process (1 bind in 20,000, 2026-12-28).
        ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { server ->
            val seen = CopyOnWriteArrayList<MqttPacket>()
            val fake = thread(isDaemon = true) {
                server.accept().use { s ->
                    val input = s.getInputStream()
                    seen += Mqtt.read(input)!!
                    Thread.sleep(300) // the client publishes and subscribes during this window
                    s.soTimeout = 100
                    runCatching { while (true) seen += Mqtt.read(input) ?: break }
                    seen += MqttPacket.PingResp // marker: CONNACK goes out here
                    s.soTimeout = 0
                    s.getOutputStream().write(Mqtt.encode(MqttPacket.ConnAck(false, 0)))
                    s.soTimeout = 500
                    runCatching { while (true) seen += Mqtt.read(input) ?: break }
                }
            }
            MqttClient("tcp://127.0.0.1:${server.localPort}", autoReconnect = false).use { c ->
                Thread.sleep(100)
                c.publish("q", "1", QoS.AT_LEAST_ONCE)
                c.subscribe("t/#") {}
                fake.join(10_000)
                assertTrue(!fake.isAlive, "the fake broker is still waiting; saw $seen; client: ${c.lastError}")
            }
            assertTrue(seen[0] is MqttPacket.Connect, "$seen")
            assertEquals(MqttPacket.PingResp, seen[1], "sent before CONNACK: $seen")
            assertTrue(seen.drop(2).any { it is MqttPacket.Publish } && seen.drop(2).any { it is MqttPacket.Subscribe }, "$seen")
        }
    }

    /** An MQTT 5 CONNECT gets a v5-shaped CONNACK 0x84, which a v5 client can parse. */
    @Test
    fun mqtt5ConnectGetsV5Refusal() {
        MqttBroker().use { b ->
            Socket("127.0.0.1", b.port).use { s ->
                // CONNECT, "MQTT", level 5, clean start, keepalive 60, properties length 0, client id "v5"
                val body = byteArrayOf(0, 4, 'M'.code.toByte(), 'Q'.code.toByte(), 'T'.code.toByte(), 'T'.code.toByte(), 5, 2, 0, 60, 0, 0, 2, 'v'.code.toByte(), '5'.code.toByte())
                val out = ByteArrayOutputStream().apply { write(0x10); write(body.size); write(body) }
                s.getOutputStream().write(out.toByteArray())
                assertContentEquals(byteArrayOf(0x20, 3, 0, 0x84.toByte(), 0), s.getInputStream().readAllBytes())
            }
        }
    }
}
