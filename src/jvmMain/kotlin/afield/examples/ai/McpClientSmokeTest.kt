package afield.examples.ai

import afield.ai.mcp.McpServers
import afield.ai.mcp.McpToolResult
import afield.ai.models.toolResultBlock
import afield.ai.tools.ToolEffect
import afield.ai.tools.ToolExecutionContext
import afield.ai.tools.ToolFace
import afield.ai.tools.ToolRegistry
import afield.ai.tools.aiToolMapper
import afield.ai.tools.registerBuiltInAgentTools
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.file.Files
import kotlin.system.exitProcess

/*
FIELD_TEST
id: ai.mcp.client
runner: jvm-main
entrypoint: afield.examples.ai.McpClientSmokeTest
tags: [smoke, ai, tools, mcp, regression]
timeoutSec: 120
expect:
  exitCode: 0
  stdoutContains:
    - "McpClientSmokeTest ok"
*/
/**
 * AI4's MCP client ([McpServers]) against a real stdio server, [FakeMcpServer], run in a child JVM from
 * this one's classpath. No model: it goes through [ToolRegistry] the way both bridges do, and checks
 *  - tools appear only where [ToolExecutionContext.mcp] is set, as `fake__echo` to a model and
 *    `fake.echo` on the MCP face, with the server's schema;
 *  - undeclared tools carry UNDECLARED and are not read-only, and an `mcp.json` declaration is honoured;
 *  - text comes back as text, an image block as an image the Anthropic bridge nests in its tool_result,
 *    and `isError` as `error: true`;
 *  - a call past `timeoutSec` fails without killing the server; a crash fails the call with the exit
 *    code and stderr, and the next call starts the server again;
 *  - a server that cannot start is reported in the instructions rather than missing in silence;
 *  - [McpServers.shutdown] ends the process;
 *  - the starter file the "Open MCP Servers" command writes parses with no problems and starts nothing.
 */
object McpClientSmokeTest {
    @JvmStatic
    fun main(args: Array<String>) {
        val failures = mutableListOf<String>()
        fun check(ok: Boolean, what: String) { if (!ok) failures += what }

        val dir = Files.createTempDirectory("field-mcp-smoke").toFile()
        val java = ProcessHandle.current().info().command().orElse("java")
        val config = File(dir, "mcp.json")
        config.writeText(aiToolMapper.writeValueAsString(mapOf("mcpServers" to mapOf(
            "fake" to mapOf(
                "command" to java,
                "args" to listOf("-Djava.awt.headless=true", FakeMcpServer::class.java.name),
                "env" to mapOf("CLASSPATH" to System.getProperty("java.class.path")),
                "timeoutSec" to 3,
                "toolEffects" to mapOf("picture" to listOf("CAPTURE_IMAGE")),
            ),
            "broken" to mapOf("command" to File(dir, "no-such-server").path),
        ))))
        System.setProperty("afield.mcp.config", config.path)

        try {
            // The starter "Open MCP Servers" writes: every key valid, nothing started.
            val starter = File(dir, "starter/mcp.json")
            check(afield.ai.mcp.ensureMcpConfigFile(starter) && !afield.ai.mcp.ensureMcpConfigFile(starter), "starter not written exactly once")
            val parsed = afield.ai.mcp.readMcpConfig(starter.readText())
            check(parsed.problems.isEmpty() && parsed.servers.size == 2 && parsed.servers.all { it.disabled },
                "starter mcp.json: ${parsed.problems} ${parsed.servers.map { it.name to it.disabled }}")

            val registry = ToolRegistry().also { registerBuiltInAgentTools(it) }
            val ctx = ToolExecutionContext(mcp = true)
            fun names(c: ToolExecutionContext, face: ToolFace) =
                registry.describe(c, face).map { it.jsonObject["name"]!!.jsonPrimitive.content }.toSet()

            check(names(ToolExecutionContext(), ToolFace.MODEL).none { it.startsWith("fake") }, "MCP tools offered without ctx.mcp")
            val model = names(ctx, ToolFace.MODEL)
            check(setOf("fake__echo", "fake__picture", "fake__fail", "fake__sleep", "fake__crash").all { it in model },
                "model face lacks the fake tools: ${model.filter { it.startsWith("fake") }}")
            check("fake.echo" in names(ctx, ToolFace.MCP), "MCP face lacks fake.echo")
            val schema = registry.describeOne(ctx, "fake__echo", ToolFace.MODEL)?.get("inputSchema")?.toString().orEmpty()
            check("\"text\"" in schema && "required" in schema, "echo schema lost: $schema")

            val echoMeta = registry.metaOf(ctx, "fake__echo")
            check(echoMeta?.effects == setOf(ToolEffect.UNDECLARED) && echoMeta.readOnly == false, "echo effects: ${echoMeta?.effects}")
            check(echoMeta?.namespace == "fake", "echo namespace: ${echoMeta?.namespace}")
            check(registry.metaOf(ctx, "fake__picture")?.readOnly == true, "declared CAPTURE_IMAGE not honoured")

            fun call(name: String, args: String = "{}") = registry.executeByName(ctx, name, args) as McpToolResult

            val echo = call("fake__echo", """{"text":"hello from Field"}""")
            check(!echo.error && echo.text == "hello from Field", "echo: $echo")
            check("hello from Field" in aiToolMapper.writeValueAsString(echo), "echo JSON lacks its text")

            val picture = call("fake__picture")
            check(picture.images == 1 && picture.toolImages.single().dataUrl.startsWith("data:image/png;base64,"), "picture: ${picture.images} images")
            check("base64" !in aiToolMapper.writeValueAsString(picture), "image data leaked into the result JSON")
            val block = toolResultBlock("call-1", aiToolMapper.writeValueAsString(picture), false, picture)
            check(block.content().get().asBlocks().any { it.isImage() }, "Anthropic tool_result has no image block")

            val fail = call("fake__fail")
            check(fail.error && "always fails" in fail.text, "isError not respected: $fail")

            val slow = call("fake__sleep", """{"ms":4000}""")
            check(slow.error && "timed out" in slow.text, "timeout: $slow")
            check(!call("fake__echo", """{"text":"still here"}""").error, "server did not survive a timeout")
            val pid = McpServers.status().first { it.name == "fake" }.pid

            val crash = call("fake__crash")
            check(crash.error && "code 3" in crash.text && "boom" in crash.text, "crash: ${crash.text}")
            Thread.sleep(2500)
            val again = call("fake__echo", """{"text":"restarted"}""")
            val newPid = McpServers.status().first { it.name == "fake" }.pid
            check(!again.error && again.text == "restarted" && newPid != null && newPid != pid, "no restart after a crash: $again pid $pid -> $newPid")

            val instructions = McpServers.instructions()
            check("broken: not available" in instructions, "broken server not reported: $instructions")
            check("Fake server for Field" in instructions, "server instructions missing: $instructions")

            McpServers.shutdown()
            val alive = newPid?.let { ProcessHandle.of(it).map { h -> h.isAlive }.orElse(false) } ?: false
            check(!alive, "server process $newPid still alive after shutdown")
        } catch (e: Throwable) {
            failures += "threw ${e::class.java.simpleName}: ${e.message}"
            e.printStackTrace()
        } finally {
            McpServers.shutdown()
            dir.deleteRecursively()
        }

        if (failures.isNotEmpty()) {
            System.err.println("McpClientSmokeTest FAILED with ${failures.size} problem(s):")
            failures.forEach { System.err.println("  - $it") }
            exitProcess(1)
        }
        println("McpClientSmokeTest ok")
        exitProcess(0)
    }
}
