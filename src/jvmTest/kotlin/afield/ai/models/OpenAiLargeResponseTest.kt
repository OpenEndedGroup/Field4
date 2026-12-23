package afield.ai.models

import com.openai.core.jsonMapper
import com.openai.models.responses.ResponseCreateParams
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals

/** A compaction item is one encrypted string that grows with the conversation's images, past Jackson's default limit. */
class OpenAiLargeResponseTest {
    private val encryptedChars = 24_000_000

    private fun response(): String = """{"id":"resp_big","object":"response","created_at":1,"status":"completed",
        "model":"gpt-6.3-astra","parallel_tool_calls":true,"tool_choice":"auto","tools":[],"output":[
        {"type":"compaction","id":"cmp_1","encrypted_content":"${"A".repeat(encryptedChars)}"}]}""".replace("\n", "")

    @Test
    fun aCompactionLongerThanJacksonsStringLimitIsRead() {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/v1/responses") { exchange ->
            val stream = exchange.requestBody.readBytes().decodeToString().contains("\"stream\":true")
            val body = (if (stream) "data: {\"type\":\"response.completed\",\"sequence_number\":0,\"response\":${response()}}\n\n" else response()).toByteArray()
            exchange.responseHeaders.add("Content-Type", if (stream) "text/event-stream" else "application/json")
            exchange.sendResponseHeaders(200, body.size.toLong())
            exchange.responseBody.use { it.write(body) }
        }
        server.start()
        val client = openAiClientFromFieldConfig(AiProviderRuntimeConfig("openai", "test", "test",
            "http://127.0.0.1:${server.address.port}/v1", AiModelSettings()))
        try {
            val params = ResponseCreateParams.builder().model("gpt-6.3-astra").input("hello").build()
            val whole = client.responses().create(params)
            assertEquals(encryptedChars, whole.output().single().asCompaction().encryptedContent().length)
            val streamed = client.responses().createStreaming(params).use { events ->
                events.stream().toList().single().asCompleted().response()
            }
            assertEquals(encryptedChars, streamed.output().single().asCompaction().encryptedContent().length)
        } finally {
            client.close()
            server.stop(0)
        }
        assertEquals(20_000_000, jsonMapper().factory.streamReadConstraints().maxStringLength, "the SDK's shared mapper is left alone")
    }
}
