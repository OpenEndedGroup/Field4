package afield.ui.output

import afield.ai.tools.BoxTool
import afield.ai.tools.CarriesToolImages
import afield.ai.tools.SummarisesForToolLog
import afield.ai.tools.ToolEffect
import afield.ai.tools.ToolImage
import afield.ai.tools.aiTool
import afield.ai.tools.aiToolMapper
import afield.document.graph.Box
import com.fasterxml.jackson.annotation.JsonIgnore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.CompletableFuture

/**
 * The novelty image-corpus explorer (`optional/novelty`) in this box's output area, with its tools in
 * this document's AI4 chat.
 *
 * novelty runs as its own server, on this machine or on a GPU box reached through an SSH tunnel; [url]
 * is where Field finds it. The explorer appears embedded (`?embed=1`): slim chrome, and the axis rail
 * and the image/target/chat side fold away in a small panel. Its page is called `field-<box uid>`, and
 * every tool registered here drives that page and no other, so an AI4 chat in this document moves the
 * explorer you are looking at while you watch it.
 *
 * ```kotlin
 * novelty()                                       // http://127.0.0.1:8077, or $NOVELTY_URL
 * novelty("http://127.0.0.1:8078", view = "map")  // a GPU box through `ssh -L 8078:127.0.0.1:8077`
 * ```
 *
 * The tools are novelty's own, listed by the server when the box runs, named `novelty_<tool>`
 * (`novelty_rank`, `novelty_view`, `novelty_capture`, ...). `look` and `capture` answer with pictures.
 * Re-run the box after updating novelty to pick up new tools. Two explorers in one document need
 * different [tools] prefixes; `tools = null` shows the explorer and registers nothing.
 *
 * @param url the novelty server, `$NOVELTY_URL` or `http://127.0.0.1:8077` when not given
 * @param channel output-area channel, and its disclosure title
 * @param width panel width in CSS pixels
 * @param height panel height in CSS pixels
 * @param view the view to open on: `grid`, `map`, `xy`, `pcp` or `tree`
 * @param side the side tab to open: `inspect`, `target` or `chat`; `""` folds the side away
 * @param tools prefix of the AI4 tool names, or null for no tools
 */
fun Box.novelty(
    url: String = System.getenv("NOVELTY_URL")?.takeIf { it.isNotBlank() } ?: "http://127.0.0.1:8077",
    channel: String = "novelty",
    width: Int = 1100,
    height: Int = 680,
    view: String? = null,
    side: String? = null,
    tools: String? = "novelty",
): NoveltyExplorer {
    require(width in 320..4000 && height in 200..4000) { "novelty: width must be 320..4000 and height 200..4000" }
    require(view == null || view in setOf("grid", "map", "xy", "pcp", "tree")) { "novelty: view is grid, map, xy, pcp or tree" }
    require(side == null || side in setOf("", "inspect", "target", "chat")) { "novelty: side is inspect, target, chat or \"\"" }
    val client = NoveltyClient(url, "field-$id")
    val spec = runCatching { client.toolList() }
    spec.exceptionOrNull()?.let { failure ->
        display(channel, noveltyMissing(client.url, failure))
        displayOpen(channel)
        return NoveltyExplorer(client, channel, null, emptyList(), 0)
    }
    val (images, list) = spec.getOrThrow()
    val query = buildList {
        add("embed=1"); add("page=${client.page}")
        view?.let { add("view=$it") }
        side?.let { add(if (it.isEmpty()) "side=0" else "side=$it") }
    }.joinToString("&")
    val src = escapeAttribute("${client.url}/?$query")
    display(
        channel,
        """<iframe title="novelty" src="$src" data-afield-intrinsic-width="$width" data-afield-intrinsic-height="$height" """ +
            """data-afield-autosize="off" style="border:0;display:block;background:#000;width:${width}px;height:${height}px"></iframe>""",
    )
    displayOpen(channel)
    val registered = tools?.let { prefix -> registerNoveltyTools(client, prefix, list) }.orEmpty()
    describeOutputArea(channel, client.page) {
        OutputAreaNote(
            "the novelty image explorer at ${client.url}, $images images" +
                if (registered.isEmpty()) "" else "; the ${tools}_* tools drive this very page (the person watches it move)",
            tools = registered.map { it.name }.filter { n -> listOf("state", "view", "capture", "look", "rank", "select").any { n.endsWith("_$it") } },
        )
    }
    return NoveltyExplorer(client, channel, outputIframe(channel), registered, images)
}

/** What [novelty] returned: the explorer's page, the tools it registered, and calls of your own. */
class NoveltyExplorer internal constructor(
    private val client: NoveltyClient,
    /** The output area it is in. */
    val channel: String,
    /** The live page, for `evaluate` and the rest; null when the server was not reachable. */
    val page: LiveOutputIframe?,
    /** The AI4 tools registered for this page. */
    val tools: List<BoxTool>,
    /** How many images the corpus held when the box ran. */
    val images: Int,
) {
    /** The novelty server. */
    val url: String get() = client.url

    /** The page's name on the server, `field-<box uid>`. */
    val pageId: String get() = client.page

    /**
     * Call one of novelty's tools on this page, as AI4 would: `call("rank", "n" to 5)`. The future
     * completes off the runloop with the tool's text and pictures.
     */
    fun call(tool: String, vararg arguments: Pair<String, Any?>): CompletableFuture<NoveltyResult> =
        call(tool, arguments.toMap())

    fun call(tool: String, arguments: Map<String, Any?>): CompletableFuture<NoveltyResult> =
        CompletableFuture.supplyAsync { client.call(tool, aiToolMapper.writeValueAsString(arguments)) }

    override fun toString() = "novelty $url · page $pageId · $images images · ${tools.size} tools"
}

/**
 * One novelty tool's answer: its text blocks, in order, and its pictures (contact sheets, view
 * captures), which reach the model as images rather than as text.
 */
data class NoveltyResult(
    val tool: String,
    val error: Boolean,
    val text: String,
    val images: Int = 0,
    @get:JsonIgnore val imageUrls: List<String> = emptyList(),
) : CarriesToolImages, SummarisesForToolLog {
    @get:JsonIgnore
    override val toolImages: List<ToolImage>
        get() = imageUrls.mapIndexed { i, url -> ToolImage(url, "novelty $tool" + if (imageUrls.size > 1) " ${i + 1}/${imageUrls.size}" else "") }

    override fun toolLogSummary(): String = "error=$error chars=${text.length} images=$images" + if (error) " ${text.take(160)}" else ""

    override fun toString() = (if (error) "error · " else "") + text + if (images > 0) " · $images image(s)" else ""
}

/** HTTP to a novelty server, addressing one page: `/api/tools` and `/api/tool/<name>?page=`. */
internal class NoveltyClient(url: String, val page: String) {
    val url: String = url.trim().trimEnd('/').let { if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(it)) it else "http://$it" }

    private val http: HttpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build()

    /** (image count, tools) from `/api/health` and `/api/tools`; throws when the server is not there. */
    fun toolList(): Pair<Int, List<JsonObject>> {
        val health = get("/api/health", 4)
        val tools = get("/api/tools", 8)["tools"]?.jsonArray.orEmpty().map { it.jsonObject }
        return (health["images"]?.jsonPrimitive?.contentOrNull?.toIntOrNull() ?: 0) to tools
    }

    fun call(tool: String, argumentsJson: String): NoveltyResult {
        val request = HttpRequest.newBuilder(URI("$url/api/tool/${URLEncoder.encode(tool, Charsets.UTF_8)}?page=${URLEncoder.encode(page, Charsets.UTF_8)}"))
            .timeout(Duration.ofMinutes(15))
            .header("content-type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(argumentsJson.ifBlank { "{}" }))
            .build()
        val body = try {
            http.send(request, HttpResponse.BodyHandlers.ofString()).also {
                if (it.statusCode() != 200) return NoveltyResult(tool, true, "novelty answered HTTP ${it.statusCode()}: ${it.body().take(300)}")
            }.body()
        } catch (e: Exception) {
            return NoveltyResult(tool, true, "novelty is not reachable at $url (${e.message ?: e.javaClass.simpleName}); start it, then try again")
        }
        val reply = Json.parseToJsonElement(body).jsonObject
        val texts = mutableListOf<String>()
        val images = mutableListOf<String>()
        reply["content"]?.jsonArray.orEmpty().forEach { block ->
            val o = block.jsonObject
            when (o["type"]?.jsonPrimitive?.contentOrNull) {
                "image" -> images += "data:${o["mimeType"]?.jsonPrimitive?.contentOrNull ?: "image/jpeg"};base64,${o["data"]?.jsonPrimitive?.contentOrNull.orEmpty()}"
                else -> texts += o["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
            }
        }
        val error = (reply["is_error"] as? JsonPrimitive)?.contentOrNull == "true"
        return NoveltyResult(tool, error, texts.joinToString("\n\n"), images.size, images)
    }

    private fun get(path: String, seconds: Long): JsonObject {
        val request = HttpRequest.newBuilder(URI(url + path)).timeout(Duration.ofSeconds(seconds)).GET().build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        check(response.statusCode() == 200) { "HTTP ${response.statusCode()} from $url$path" }
        return Json.parseToJsonElement(response.body()).jsonObject
    }
}

/** novelty's tools as this box's AI4 tools, each sending its call to [client]'s page. */
private fun Box.registerNoveltyTools(client: NoveltyClient, prefix: String, specs: List<JsonObject>): List<BoxTool> {
    require(prefix.matches(Regex("[A-Za-z][A-Za-z0-9_]{0,23}"))) { "novelty: tools prefix must be a short identifier, such as novelty2" }
    val where = "the novelty explorer in box '${name.ifBlank { id }}'"
    return specs.mapNotNull { spec ->
        val tool = spec["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
        val kind = spec["kind"]?.jsonPrimitive?.contentOrNull ?: "server"
        val inputSchema = spec["inputSchema"] as? JsonObject ?: JsonObject(emptyMap())
        val toolEffects = buildSet {
            add(ToolEffect.NETWORK)
            if (kind == "ui") add(ToolEffect.CONTROL_RUNTIME)
            if (tool == "look" || tool == "capture") add(ToolEffect.CAPTURE_IMAGE)
            if (tool == "ingest" || tool == "export_target") add(ToolEffect.FILESYSTEM_WRITE)
        }
        val description = (spec["description"]?.jsonPrimitive?.contentOrNull.orEmpty()) +
            if (kind == "ui") " Acts on $where, which the person is watching." else " Runs on the novelty server behind $where."
        aiTool("${prefix}_$tool") {
            namespace(prefix)
            describe(description)
            effects(*toolEffects.toTypedArray())
            schema(inputSchema)
            action { withContext(Dispatchers.IO) { client.call(tool, arguments.toString()) } }
        }
    }
}

private fun noveltyMissing(url: String, failure: Throwable): String {
    val why = escapeAttribute(failure.message ?: failure.javaClass.simpleName)
    return """<div style="font:12px/1.5 'Iosevka Field',monospace;color:#ddd;background:#000;padding:10px 12px">""" +
        """<span style="color:rgb(255,214,120)">novelty</span> · nothing at ${escapeAttribute(url)}""" +
        """<div style="color:#777">$why</div></div>"""
}

private fun JsonArray?.orEmpty(): List<kotlinx.serialization.json.JsonElement> = this ?: emptyList()

private fun escapeAttribute(text: String) =
    text.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")
