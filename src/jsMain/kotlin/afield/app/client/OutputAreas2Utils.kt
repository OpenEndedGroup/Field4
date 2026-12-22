package afield.app.client

import afield.app.canvas.invoke

import afield.ai.conversation.AiChatLiveParse
import afield.ai.conversation.AiChatParse
import afield.ai.conversation.AiChatUnitCache
import afield.ai.conversation.AiChatToolFamilies
import afield.ai.conversation.parseAiChatHistory
import afield.ai.conversation.aiChatHistoryHtml
import afield.ai.conversation.aiChatHistoryUnits
import afield.ai.conversation.aiChatMarkdownHtml
import afield.ai.conversation.aiChatMarkdownSourceHtml
// The renderer is shared with JVM-served pages: aiChatMarkdownHtml / aiChatHistoryHtml (commonMain, aiChatHtml.kt).

@OptIn(ExperimentalJsExport::class)
@JsExport
fun aiChatMarkdownToHtml(markdown: String?): String = aiChatMarkdownHtml(markdown)

@OptIn(ExperimentalJsExport::class)
@JsExport
fun textFrameMarkdownToHtml(markdown: String?): String = aiChatMarkdownSourceHtml(markdown, true)

private var toolFamilies: AiChatToolFamilies? = null

/**
 * Install the tool-family table (`ai4-chat-tool-families.json`) that round summaries count by family. Until it
 * is installed a round's summary gives calls, time and failures only.
 */
@OptIn(ExperimentalJsExport::class)
@JsExport
fun aiChatSetToolFamilies(json: String) {
    toolFamilies = AiChatToolFamilies.parse(json)
}

@OptIn(ExperimentalJsExport::class)
@JsExport
fun aiChatHistoryToHtml(history: String?): String = aiChatHistoryHtml(history, toolFamilies)

// Markdown → HTML for turns already seen. A long chat re-renders on every streamed chunk and all but the tail is
// unchanged, so each block's HTML is kept by its text; the cache is dropped whole when it grows past the limit.
private val markdownCache = HashMap<String, String>()
private const val MARKDOWN_CACHE_LIMIT = 4000

private fun cachedMarkdownHtml(markdown: String?): String {
    val key = markdown ?: return aiChatMarkdownHtml(null)
    markdownCache[key]?.let { return it }
    if (markdownCache.size >= MARKDOWN_CACHE_LIMIT) markdownCache.clear()
    return aiChatMarkdownHtml(key).also { markdownCache[key] = it }
}

/**
 * The transcript as one HTML string per top-level unit (aiChatHistoryUnits, commonMain), for the chat panel's
 * incremental render: it rebuilds only the units whose HTML differs from what it is already showing.
 */
@OptIn(ExperimentalJsExport::class)
@JsExport
fun aiChatHistoryToUnits(history: String?): Array<String> {
    // A streamed chat only grows at its end: resume the last parse instead of tokenizing megabytes again.
    val parse = parseAiChatHistory(history, lastParse)
    lastParse = parse
    return aiChatHistoryUnits(parse.blocks, toolFamilies, ::cachedMarkdownHtml, unitCache).toTypedArray()
}

/** What [aiChatLiveUnits] keeps between the updates of one streaming reply. */
private class LiveChatView(prefix: String) {
    val parse = AiChatLiveParse(prefix)
    val units = unitCache.copy()
    var rendered = false
}

/** Start showing a reply that streams after [prefix], the transcript before it. Pass the result to [aiChatLiveUnits]. */
@OptIn(ExperimentalJsExport::class)
@JsExport
fun aiChatLiveView(prefix: String): Any = LiveChatView(prefix)

/**
 * [aiChatHistoryToUnits] of the transcript with [reply] at its end. Only the reply is read, and within it only
 * from its last block marker, so an update costs the same however long the chat before it is.
 */
@OptIn(ExperimentalJsExport::class)
@JsExport
fun aiChatLiveUnits(view: Any, reply: String): Array<String> {
    view as LiveChatView
    // The shared Markdown cache has the earlier turns; the reply's every intermediate text would only fill it.
    val markdown: (String?) -> String = if (view.rendered) ::aiChatMarkdownHtml else ::cachedMarkdownHtml
    view.rendered = true
    return aiChatHistoryUnits(view.parse.blocks(reply), toolFamilies, markdown, view.units).toTypedArray()
}

private var lastParse: AiChatParse? = null
private val unitCache = AiChatUnitCache()
