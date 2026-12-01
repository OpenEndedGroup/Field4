package afield.ai.mcp

import afield.ai.tools.CarriesToolImages
import afield.ai.tools.DynamicAgentTool
import afield.ai.tools.SummarisesForToolLog
import afield.ai.tools.ToolEffect
import afield.ai.tools.ToolExecutionContext
import afield.ai.tools.ToolImage
import afield.ai.tools.ToolMeta
import afield.ai.tools.aiToolMapper
import afield.ai.tools.wireToolName
import com.fasterxml.jackson.annotation.JsonIgnore
import com.fasterxml.jackson.annotation.JsonInclude
import com.fasterxml.jackson.databind.JsonNode
import io.modelcontextprotocol.kotlin.sdk.types.AudioContent
import io.modelcontextprotocol.kotlin.sdk.types.BlobResourceContents
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.EmbeddedResource
import io.modelcontextprotocol.kotlin.sdk.types.ImageContent
import io.modelcontextprotocol.kotlin.sdk.types.ResourceLink
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.TextResourceContents
import io.modelcontextprotocol.kotlin.sdk.types.Tool
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * One tool of an MCP server, as AI4 sees it: Field name `<server>.<tool>` (`novelty.rank`), wire name
 * `<server>__<tool>` where a provider's name rules allow it, the server's description and input schema.
 *
 * # Effects
 *
 * A server's annotations (`readOnlyHint` and the rest) are hints from a program Field did not write, so
 * they decide nothing here. Unless `mcp.json` declares a tool's effects, it is [ToolEffect.UNDECLARED]:
 * never read-only, and an eval asserting an effect is absent fails on it. An HTTP server's tools always
 * carry [ToolEffect.NETWORK]. What you declare is taken as said; a declared MUTATE_DOCUMENT makes Field
 * refuse the tool on a read-only document, as it does any tool.
 */
class McpTool internal constructor(private val config: McpServerConfig, val tool: Tool) : DynamicAgentTool {
    val server: String get() = config.name

    override val name: String = "${config.name}.${tool.name}"

    override val wireName: String = "${config.name}__${tool.name}".let {
        if (it.matches(Regex("[A-Za-z0-9_-]{1,64}"))) it else wireToolName(name)
    }

    override val description: String =
        listOfNotNull(tool.title?.takeIf { it.isNotBlank() && it != tool.name }, tool.description?.trim()?.takeIf { it.isNotBlank() })
            .joinToString(". ")

    override val parametersSchema: JsonObject = buildJsonObject {
        val s = tool.inputSchema
        put("type", "object")
        put("properties", s.properties ?: JsonObject(emptyMap()))
        s.required?.takeIf { it.isNotEmpty() }?.let { r -> put("required", JsonArray(r.map(::JsonPrimitive))) }
        s.defs?.let { put("\$defs", it) }
    }

    override val meta: ToolMeta = ToolMeta(
        namespace = config.name,
        exposure = config.exposure,
        effects = ((config.toolEffects[tool.name] ?: config.effects) ?: setOf(ToolEffect.UNDECLARED)) +
            (if (config.http) setOf(ToolEffect.NETWORK) else emptySet()),
    )

    override fun callFromToolLoop(ctx: ToolExecutionContext, argsJson: String): Any {
        val arguments = runCatching { Json.parseToJsonElement(argsJson.ifBlank { "{}" }) as JsonObject }
            .getOrElse { throw IllegalArgumentException("Arguments for $name must be a JSON object.") }
        val connection = McpServers.connection(server)
            ?: return McpToolResult.failed(name, "MCP server '$server' is no longer configured in mcp.json")
        val result = try {
            connection.call(tool.name, arguments)
        } catch (e: McpCallFailure) {
            return McpToolResult.failed(name, e.message.orEmpty())
        }
        return McpToolResult.of(name, result)
    }
}

/**
 * What an MCP tool answered. The model reads [text] (the server's text blocks, in order) and sees [toolImages]
 * as images, the way a capture tool's pictures reach it. [error] is the server's `isError`, or Field's own
 * verdict when the call never completed; both bridges count `error: true` as a failed call.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
data class McpToolResult(
    val tool: String,
    val error: Boolean,
    val text: String,
    /** The server's `structuredContent`, sent only when it gave no text to read instead. */
    val structuredContent: JsonNode? = null,
    val images: Int = 0,
    @get:JsonIgnore val imageUrls: List<String> = emptyList(),
) : CarriesToolImages, SummarisesForToolLog {

    @get:JsonIgnore
    override val toolImages: List<ToolImage>
        get() = imageUrls.mapIndexed { i, url ->
            ToolImage(url, "$tool image" + if (imageUrls.size > 1) " ${i + 1}/${imageUrls.size}" else "")
        }

    override fun toolLogSummary(): String =
        "error=$error chars=${text.length} images=$images" + if (error) " ${text.take(160)}" else ""

    companion object {
        fun failed(tool: String, message: String) = McpToolResult(tool, error = true, text = message)

        fun of(tool: String, result: CallToolResult): McpToolResult {
            val texts = mutableListOf<String>()
            val images = mutableListOf<String>()
            result.content.forEach { block ->
                when (block) {
                    is TextContent -> texts += block.text
                    is ImageContent -> images += "data:${block.mimeType};base64,${block.data}"
                    is AudioContent -> texts += "[audio ${block.mimeType}, ${block.data.length * 3 / 4} bytes, not shown]"
                    is ResourceLink -> texts += "[resource ${block.name}: ${block.uri}]"
                    is EmbeddedResource -> when (val r = block.resource) {
                        is TextResourceContents -> texts += r.text
                        is BlobResourceContents ->
                            if (r.mimeType?.startsWith("image/") == true) images += "data:${r.mimeType};base64,${r.blob}"
                            else texts += "[resource ${r.uri}, ${r.mimeType ?: "binary"}, not shown]"
                        else -> texts += "[resource ${r.uri}]"
                    }
                    else -> texts += "[${block.type.value} content, not shown]"
                }
            }
            val text = texts.joinToString("\n\n")
            return McpToolResult(
                tool = tool,
                error = result.isError == true,
                text = text,
                structuredContent = result.structuredContent?.takeIf { text.isBlank() }?.let { aiToolMapper.readTree(it.toString()) },
                images = images.size,
                imageUrls = images,
            )
        }
    }
}
