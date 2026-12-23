package afield.ai.conversation

/** Offsets refer to UTF-16 in the LF-normalized Markdown, just like a textarea selection. */
internal data class MarkdownSourcePart(val text: String, val start: Int)

internal class MarkdownSource(raw: String, start: Int) {
    private val escapedOffsets = raw.flatMapIndexed { index, char ->
        List(when (char) { '&' -> 5; '<', '>' -> 4; '"' -> 6; '\'' -> 5; else -> 1 }) { start + index }
    }

    fun positions(parts: List<MarkdownSourcePart>): List<Int> = buildList {
        parts.forEachIndexed { index, part ->
            if (index > 0) {
                val previous = parts[index - 1]
                add(escapedOffsets.getOrElse(previous.start + previous.text.length) { escapedOffsets.lastOrNull() ?: 0 })
            }
            addAll(escapedOffsets.subList(part.start, part.start + part.text.length))
        }
    }
}

/** Wraps the source characters of [text] in `data-markdown-offsets` spans, leaving the markup of [edits] bare. */
internal fun mappedMarkdownInline(text: String, positions: List<Int>, edits: List<InlineEdit>): String {
    val entityPattern = Regex("&(?:amp|lt|gt|quot|#39);")
    return applyInlineEdits(text, edits) { start, end ->
        val offsets = mutableListOf<Int>()
        var index = start
        while (index < end) {
            offsets.add(positions[index])
            val entity = if (text[index] == '&') entityPattern.find(text, index) else null
            index = if (entity?.range?.first == index) entity.range.last + 1 else index + 1
        }
        // A run stays intact so shaping and ligatures survive.
        "<span data-markdown-offsets=\"${offsets.joinToString(",")}\">${text.substring(start, end)}</span>"
    }
}
