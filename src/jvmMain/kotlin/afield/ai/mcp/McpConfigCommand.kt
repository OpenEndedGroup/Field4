package afield.ai.mcp

import afield.app.protocol.Handled
import afield.app.protocol.Message
import afield.app.protocol.UserMcpConfigFile
import afield.app.protocol.handlers
import afield.app.protocol.payload
import afield.runtime.lifecycle.RunsAt
import afield.runtime.lifecycle.installHandlers
import java.io.File

/**
 * What Field writes to `~/.afield/mcp.json` when the "Open MCP Servers" command finds no file: two
 * disabled examples, one per transport, holding every key Field reads at its default. JSON has no
 * comments, so the `//` key carries the pointer to the docs; Field ignores keys it does not know.
 */
internal val MCP_CONFIG_STARTER = """
{
  "//": "AI4's MCP servers. Edit while Field runs: the next AI turn reads it. Remove \"disabled\" to start one. http://openendedgroup.com/Field4/aiFeatures/#tools-from-an-mcp-server",
  "mcpServers": {
    "example": {
      "disabled": true,
      "command": "/absolute/path/to/server",
      "args": [],
      "env": {},
      "cwd": "",
      "timeoutSec": 120,
      "startupTimeoutSec": 30,
      "exposure": "direct",
      "tools": [],
      "toolEffects": {}
    },
    "example-http": {
      "disabled": true,
      "url": "https://example.org/mcp",
      "headers": {},
      "timeoutSec": 120
    }
  }
}
""".trimStart()

/** The config file, written with [MCP_CONFIG_STARTER] first when there is none. True when it was just written. */
internal fun ensureMcpConfigFile(file: File = McpConfigFile.defaultPath().toFile()): Boolean {
    if (file.exists()) return false
    file.parentFile?.mkdirs()
    file.writeText(MCP_CONFIG_STARTER)
    return true
}

/** `open-user-mcp-config`: make sure the file exists and say where it is, so the page can open it as a file proxy. */
@RunsAt(installHandlers)
fun installMcpConfigHandlers() {
    handlers["open-user-mcp-config"] = mutableSetOf({ _, reply ->
        val file = McpConfigFile.defaultPath().toFile().absoluteFile
        val answer = runCatching { UserMcpConfigFile(file.path, created = ensureMcpConfigFile(file)) }
            .getOrElse { UserMcpConfigFile(file.path, error = "could not write ${file.path}: ${it.message}") }
        reply(Message("user-mcp-config").payload(answer))
        Handled.yes
    })
}
