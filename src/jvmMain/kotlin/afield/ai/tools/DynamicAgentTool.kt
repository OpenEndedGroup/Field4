package afield.ai.tools

import com.openai.core.JsonValue
import com.openai.models.responses.FunctionTool
import kotlinx.serialization.json.JsonObject

/**
 * A tool whose schema arrives at runtime as JSON Schema rather than as a request class: a box's
 * [aiTool] ([BoxTool]) or a tool listed by an MCP server ([afield.ai.mcp.McpTool]).
 *
 * [ToolRegistry] layers these over its built-ins on every face: the OpenAI path through
 * [toFunctionTool], the Anthropic path and the MCP face through [parametersSchema], dispatch through
 * [callFromToolLoop]. A built-in of the same name wins.
 */
interface DynamicAgentTool {
    /** The tool's Field name, such as `rectsl.run` or `novelty.rank`. */
    val name: String

    /** The name a model provider sees and calls back with (`^[A-Za-z0-9_-]{1,64}$`). */
    val wireName: String

    val description: String

    /** JSON Schema of the arguments: an object schema. */
    val parametersSchema: JsonObject

    val meta: ToolMeta

    /** Run one call from the synchronous agent tool loop, with [argsJson] as the model sent it. */
    fun callFromToolLoop(ctx: ToolExecutionContext, argsJson: String): Any

    /** The OpenAI Responses descriptor. Non-strict: a runtime schema may have optional arguments. */
    fun toFunctionTool(): FunctionTool {
        val parameters = FunctionTool.Parameters.builder()
        parametersSchema.forEach { (key, element) ->
            parameters.putAdditionalProperty(key, JsonValue.fromJsonNode(aiToolMapper.readTree(element.toString())))
        }
        val builder = FunctionTool.builder().name(wireName).parameters(parameters.build()).strict(false)
        val transportDescription = if (wireName != name) "Field tool: $name. $description" else description
        if (transportDescription.isNotBlank()) builder.description(transportDescription)
        return builder.build()
    }
}
