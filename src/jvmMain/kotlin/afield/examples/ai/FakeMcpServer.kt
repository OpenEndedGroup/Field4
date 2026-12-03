package afield.examples.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.Base64
import javax.imageio.ImageIO
import kotlin.system.exitProcess

/**
 * A stdio MCP server for [McpClientSmokeTest], written against the wire format rather than an SDK so the
 * client is tested against something it did not produce. Tools: `echo`, `picture` (a PNG image block),
 * `fail` (`isError`), `sleep` (for timeouts) and `crash` (exits with code 3 after a line on stderr).
 */
object FakeMcpServer {
    @JvmStatic
    fun main(args: Array<String>) {
        val out = System.out
        fun send(o: JsonObject) = synchronized(out) { out.println(o.toString()); out.flush() }
        while (true) {
            val line = readlnOrNull() ?: break
            if (line.isBlank()) continue
            val msg = Json.parseToJsonElement(line).jsonObject
            val id = msg["id"] ?: continue
            val method = msg["method"]?.jsonPrimitive?.contentOrNull ?: continue
            val params = msg["params"] as? JsonObject
            fun reply(result: JsonElement) = send(buildJsonObject { put("jsonrpc", "2.0"); put("id", id); put("result", result) })
            when (method) {
                "initialize" -> reply(buildJsonObject {
                    put("protocolVersion", params?.get("protocolVersion")?.jsonPrimitive?.contentOrNull ?: "2025-06-18")
                    putJsonObject("capabilities") { putJsonObject("tools") {} }
                    putJsonObject("serverInfo") { put("name", "fake"); put("version", "1") }
                    put("instructions", "Fake server for Field's MCP client smoke test.")
                })
                "ping" -> reply(JsonObject(emptyMap()))
                "tools/list" -> reply(buildJsonObject {
                    putJsonArray("tools") {
                        add(tool("echo", "Echo text back.", "text" to "string"))
                        add(tool("picture", "Return a small PNG."))
                        add(tool("fail", "Always fails with isError."))
                        add(tool("sleep", "Sleep for ms milliseconds.", "ms" to "integer"))
                        add(tool("crash", "Exit the server with code 3."))
                    }
                })
                "tools/call" -> {
                    val name = params?.get("name")?.jsonPrimitive?.content
                    val arguments = params?.get("arguments") as? JsonObject ?: JsonObject(emptyMap())
                    when (name) {
                        "echo" -> reply(content(text(arguments["text"]?.jsonPrimitive?.content.orEmpty())))
                        "picture" -> reply(content(text("a 32x16 orange rectangle"), image()))
                        "fail" -> reply(content(text("this tool always fails"), isError = true))
                        "sleep" -> { Thread.sleep(arguments["ms"]?.jsonPrimitive?.long ?: 0); reply(content(text("slept"))) }
                        "crash" -> { System.err.println("boom: crash requested"); System.err.flush(); exitProcess(3) }
                        else -> send(buildJsonObject {
                            put("jsonrpc", "2.0"); put("id", id)
                            putJsonObject("error") { put("code", -32602); put("message", "unknown tool $name") }
                        })
                    }
                }
                else -> send(buildJsonObject {
                    put("jsonrpc", "2.0"); put("id", id)
                    putJsonObject("error") { put("code", -32601); put("message", "method not found: $method") }
                })
            }
        }
    }

    private fun tool(name: String, description: String, vararg props: Pair<String, String>) = buildJsonObject {
        put("name", name)
        put("description", description)
        putJsonObject("inputSchema") {
            put("type", "object")
            putJsonObject("properties") { props.forEach { (k, t) -> putJsonObject(k) { put("type", t) } } }
            if (props.isNotEmpty()) put("required", buildJsonArray { props.forEach { add(JsonPrimitive(it.first)) } })
        }
    }

    private fun text(t: String) = buildJsonObject { put("type", "text"); put("text", t) }

    private fun image(): JsonObject {
        val img = BufferedImage(32, 16, BufferedImage.TYPE_INT_RGB)
        for (x in 0 until 32) for (y in 0 until 16) img.setRGB(x, y, 0xFF8800)
        val bytes = ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()
        return buildJsonObject { put("type", "image"); put("mimeType", "image/png"); put("data", Base64.getEncoder().encodeToString(bytes)) }
    }

    private fun content(vararg blocks: JsonObject, isError: Boolean = false) = buildJsonObject {
        put("content", buildJsonArray { blocks.forEach { add(it) } })
        if (isError) put("isError", true)
    }
}
