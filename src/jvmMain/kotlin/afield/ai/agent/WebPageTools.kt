package afield.ai.agent

import afield.app.server.SessionInformation
import afield.document.graph.Box
import afield.ui.output.LiveOutputIframe
import afield.ui.output.OutputIframeTarget
import com.fasterxml.jackson.annotation.JsonClassDescription
import com.fasterxml.jackson.annotation.JsonPropertyDescription
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.util.Base64
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

/**
 * What AI4 can know about a web page a box shows with [afield.ui.output.web]: the page lives in
 * Field's Electron window, where the user browses it, so it is read and pictured there and nowhere
 * else. An independent capture browser loads the box's output afresh, from the address the box's
 * code gave rather than the one the user went on to, and paints a framed site as an empty rectangle.
 */

@JsonClassDescription("Read the web page a box shows with web(...) — the browser in its output area — as it is in the user's Field window right now. Returns its address and title (after any links the user followed), the text visible on screen, what the user has selected, and the page's full text, a window of it at a time (offset, maxChars). With find, also every place that text occurs, with the words around it. Use it whenever the user asks about what a box's web page says or shows: ViewBoxOutputRequest gives its picture, this gives its words. Needs Field's Electron window showing the document; it fails saying so otherwise. e.g. box = `Web Page`, find = `Indian`")
@afield.ai.tools.AgentToolMeta("graph", effects = [afield.ai.tools.ToolEffect.READ_DOCUMENT])
data class ReadWebPageRequest(
    @param:JsonPropertyDescription("Box uid or unique name, e.g. `Web Page`.") val box: String,
    @JsonPropertyDescription("Output area holding the page; empty = the box's only web page.")
    val channel: String = "",
    @JsonPropertyDescription("Text to locate in the page (case-insensitive); each occurrence comes back with its context.")
    val find: String = "",
    @JsonPropertyDescription("Where the window of full text starts, in characters; use nextOffset from a previous result to read on.")
    val offset: Int = 0,
    @JsonPropertyDescription("Characters of full text to return, 500..20000.")
    val maxChars: Int = 6000,
)

/** What [ReadWebPageRequest] returns. */
data class WebPageView(
    val success: Boolean,
    val message: String,
    val uid: String = "",
    val name: String = "",
    val channel: String = "",
    val url: String = "",
    val title: String = "",
    /** What the user has selected in the page, if anything. */
    val selection: String = "",
    /** The text of the elements on screen in the page's viewport, top to bottom. */
    val visibleText: String = "",
    /** [maxChars] of the page's whole text, from [offset]. */
    val text: String = "",
    val offset: Int = 0,
    /** Where to read on from, or -1 at the end. */
    val nextOffset: Int = -1,
    val totalChars: Int = 0,
    /** Each occurrence of `find`, with the text around it. */
    val matches: List<String> = emptyList(),
    /** Every output area of this box that holds a web page. */
    val pages: List<String> = emptyList(),
)

/** A web page found in a box's output during [FieldGraphTools.viewOutput], and what the live window said about it. */
data class WebPageFact(val channel: String, val url: String = "", val title: String = "", val live: Boolean = false, val problem: String = "")

/** Script run in the page by [readWebPage]: address, title, selection, on-screen text and all text. */
internal const val WEB_PAGE_READ_SCRIPT = """(() => {
  const root = document.body || document.documentElement;
  const text = root ? (root.innerText || root.textContent || '') : '';
  const seen = [];
  let visible = 0;
  try {
    const walker = document.createTreeWalker(root, NodeFilter.SHOW_TEXT);
    const range = document.createRange();
    for (let node = walker.nextNode(); node && visible < 6000; node = walker.nextNode()) {
      const value = node.nodeValue.replace(/\s+/g, ' ').trim();
      if (!value) continue;
      const parent = node.parentElement;
      if (parent && /^(SCRIPT|STYLE|NOSCRIPT|TEMPLATE)$/.test(parent.tagName)) continue;
      range.selectNodeContents(node);
      const r = range.getBoundingClientRect();
      if (r.width <= 0 || r.height <= 0 || r.bottom <= 0 || r.right <= 0 || r.top >= innerHeight || r.left >= innerWidth) continue;
      if (parent && getComputedStyle(parent).visibility === 'hidden') continue;
      seen.push(value);
      visible += value.length + 1;
    }
  } catch (_) {}
  return {
    url: location.href, title: document.title, readyState: document.readyState,
    selection: String((window.getSelection && window.getSelection()) || ''),
    visibleText: seen.join(' ').slice(0, 6000), text,
    scrollY: Math.round(scrollY), viewportHeight: innerHeight,
    pageHeight: document.documentElement ? document.documentElement.scrollHeight : 0
  };
})()"""

/** The output areas of [box] that hold a [afield.ui.output.web] page. */
internal fun webPageChannels(box: Box): List<String> = box.output.retainedAreas.channelsContaining("field-web-page")

/** The live page in [channel] of [box], reached through the document's Electron tab. */
internal fun liveWebPage(info: SessionInformation, box: Box, channel: String) = LiveOutputIframe(info, OutputIframeTarget(box.id, channel))

/** The cause a failed live-iframe future carries, without the wrapper. */
internal fun liveProblem(error: Throwable): String {
    val cause = if (error is ExecutionException || error is java.util.concurrent.CompletionException) error.cause ?: error else error
    return when (cause) {
        is java.util.concurrent.TimeoutException -> "Field's window did not answer in time"
        else -> cause.message ?: cause.toString()
    }
}

/** A `data:image/...;base64,` URL as an image, or null. */
internal fun decodeDataUrl(dataUrl: String): BufferedImage? = runCatching {
    val comma = dataUrl.indexOf(',')
    if (!dataUrl.startsWith("data:image/") || comma < 0) return null
    ImageIO.read(ByteArrayInputStream(Base64.getDecoder().decode(dataUrl.substring(comma + 1))))
}.getOrNull()

internal fun JsonElement?.field(key: String): String = ((this as? JsonObject)?.get(key) as? JsonPrimitive)?.contentOrNull ?: ""

/** Each case-insensitive occurrence of [find] in [text] with [radius] characters either side, at most [limit]. */
internal fun occurrences(text: String, find: String, radius: Int = 160, limit: Int = 20): List<String> {
    if (find.isBlank()) return emptyList()
    val out = mutableListOf<String>()
    var at = text.indexOf(find, ignoreCase = true)
    while (at >= 0 && out.size < limit) {
        val from = (at - radius).coerceAtLeast(0)
        val to = (at + find.length + radius).coerceAtMost(text.length)
        out += "@$at: " + (if (from > 0) "…" else "") + text.substring(from, to).replace(Regex("\\s+"), " ").trim() +
            (if (to < text.length) "…" else "")
        at = text.indexOf(find, at + find.length, ignoreCase = true)
    }
    return out
}

/** [ReadWebPageRequest], through [host]. */
internal fun FieldGraphTools.readWebPageWith(req: ReadWebPageRequest, host: FieldGraphHost): WebPageView {
    val (box, pages) = onOwner { resolve(req.box).let { it to webPageChannels(it) } }
    val channel = when {
        req.channel.isNotBlank() -> req.channel
        pages.size == 1 -> pages.single()
        pages.isEmpty() -> return WebPageView(false, "'${box.name}' shows no web page: none of its output areas was made by web(...). " +
            "To see what it displays, use ViewBoxOutputRequest.", uid = box.id, name = box.name)
        else -> return WebPageView(false, "'${box.name}' shows ${pages.size} web pages; pass channel = one of ${pages.joinToString()}.",
            uid = box.id, name = box.name, pages = pages)
    }
    if (channel !in pages) return WebPageView(false, "'${box.name}' has no web page in an output area called '$channel'" +
        (if (pages.isEmpty()) "." else "; its web pages are in ${pages.joinToString()}."), uid = box.id, name = box.name, pages = pages)
    val page = try {
        host.readWebPage(info, box, channel)
    } catch (error: Throwable) {
        return WebPageView(false, "Could not read the web page in '${box.name}' ($channel): ${liveProblem(error)}. " +
            "The page exists only in Field's Electron window, so it can be read only while that window shows this document.",
            uid = box.id, name = box.name, channel = channel, pages = pages)
    }
    val text = page.field("text")
    val start = req.offset.coerceIn(0, text.length)
    val end = (start + req.maxChars.coerceIn(500, 20_000)).coerceAtMost(text.length)
    val matches = occurrences(text, req.find)
    val url = page.field("url")
    val title = page.field("title")
    return WebPageView(
        success = true,
        message = "Read the web page in '${box.name}' ($channel) as the user's Field window has it: $url" +
            (if (title.isNotBlank()) " — \"$title\"" else "") + ", ${text.length} characters" +
            (if (end < text.length) "; this is $start..$end, read on with offset = $end" else "") +
            (if (req.find.isNotBlank()) "; '${req.find}' occurs ${matches.size}${if (matches.size == 20) "+" else ""} time(s)" else "") + ".",
        uid = box.id, name = box.name, channel = channel, url = url, title = title,
        selection = page.field("selection").take(4000), visibleText = page.field("visibleText"),
        text = text.substring(start, end), offset = start, nextOffset = if (end < text.length) end else -1,
        totalChars = text.length, matches = matches, pages = pages,
    )
}

/** How [LiveFieldGraphHost] reaches a page: JavaScript and a screenshot through the document's Electron tab. */
internal object LiveWebPages {
    fun read(info: SessionInformation, box: Box, channel: String): JsonElement =
        liveWebPage(info, box, channel).evaluate(WEB_PAGE_READ_SCRIPT, timeoutMillis = 8_000).get(11, TimeUnit.SECONDS)

    fun screenshot(info: SessionInformation, box: Box, channel: String): String =
        liveWebPage(info, box, channel).screenshot(timeoutMillis = 8_000).get(11, TimeUnit.SECONDS)
}
