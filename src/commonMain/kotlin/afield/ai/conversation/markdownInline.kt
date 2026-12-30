package afield.ai.conversation

/*
 * Inline Markdown for the AI4 chat panel, box notes and the editable reader: code spans, math, emphasis, images
 * and links. The parse is a list of edits to the source rather than a rewritten string, so the reader that keeps
 * source positions and the one that does not share it.
 */

/**
 * A code span, or math: `$$…$$` and `\[…\]` display, `\(…\)` inline, and `$…$` inline only when the dollars
 * hug their content and the closing one is not followed by a digit (Pandoc's rule), so "$5 and $10" stays
 * prose. The first match wins, so a `$` inside a code span is code and a backtick inside math is TeX.
 */
private val literalSpan = Regex(
    "`([^`]+)`" +
        "|\\$\\$(.+?)\\$\\$" +
        "|\\\\\\[(.+?)\\\\\\]" +
        "|\\\\\\((.+?)\\\\\\)" +
        "|(?<![\\\\$])\\$([^\\s$](?:[^$]*[^\\s\\\\$])?)\\$(?![$0-9])"
)

private val linkSpan = Regex("""!?\[([^\]]*)\]\(([^)]+)\)""")

/** Stands in, one for one, for characters that hold no emphasis markers of their own. */
private const val SEALED = '\uFFFC'

// A `*` between a word and something sealed is multiplication (a*`b`), so it neither opens nor closes emphasis.
private const val ITALIC = "(?<!\\w(?=\\*$SEALED))\\*[^*\\s](?:[^*]*[^*\\s])?\\*(?!(?<=$SEALED\\*)\\w)"
private val italicSpan = Regex(ITALIC)
private val boldItalicSpan = Regex("\\*\\*\\*[^*]+\\*\\*\\*")
private val boldSpan = Regex("\\*\\*(?!\\*\\*)[^*]*(?:$ITALIC[^*]*)*\\*\\*")

/** Replace source characters [start] until [end] with [html]; an empty range inserts. */
internal class InlineEdit(val start: Int, val end: Int, val html: String)

/** [text] with [edits] applied, each run of source characters between them passed through [literal]. */
internal fun applyInlineEdits(text: String, edits: List<InlineEdit>, literal: (Int, Int) -> String): String = buildString {
    var cursor = 0
    for (edit in edits) {
        if (edit.start > cursor) append(literal(cursor, edit.start))
        append(edit.html)
        cursor = edit.end
    }
    if (cursor < text.length) append(literal(cursor, text.length))
}

/**
 * The HTML of one line or paragraph of already escaped [text]. With [positions], the source offset of each
 * character, the text also carries them for the editable reader.
 */
internal fun inlineFormat(text: String, positions: List<Int>? = null): String {
    val edits = inlineEdits(text, positions)
    return if (positions != null) mappedMarkdownInline(text, positions, edits)
    else applyInlineEdits(text, edits) { start, end -> text.substring(start, end) }
}

/**
 * Code and math are literal: the `*` in `` `sin(r * 3.6)` `` is multiplication. They are found first and sealed,
 * then links are found around them, then emphasis around both, so bold may contain any of them but never starts
 * or ends inside one. Math leaves as `<span class="ai-math">` holding its source, delimiters and all, with the
 * TeX in `data-tex`; the browser typesets it (aiChatMath.js), and anywhere that does not still reads the source.
 */
private fun inlineEdits(text: String, positions: List<Int>?): List<InlineEdit> {
    val edits = mutableListOf<InlineEdit>()
    val mask = text.toCharArray()
    fun seal(range: IntRange) { for (index in range) mask[index] = SEALED }
    fun sourceStart(index: Int) = if (positions == null) "" else " data-markdown-start=\"${positions[index]}\""

    for (span in literalSpan.findAll(text)) {
        val groups = span.groupValues
        val start = span.range.first
        val end = span.range.last + 1
        if (groups[1].isNotEmpty()) {
            edits.add(InlineEdit(start, start + 1, "<code>"))
            edits.add(InlineEdit(end - 1, end, "</code>"))
        } else {
            val display = groups[2].isNotEmpty() || groups[3].isNotEmpty()
            val tex = (2..5).map { groups[it] }.first { it.isNotEmpty() }.trim()
            val kind = if (display) "ai-math ai-math-display" else "ai-math"
            edits.add(InlineEdit(start, start, "<span class=\"$kind\"${sourceStart(start)} data-tex=\"$tex\">"))
            edits.add(InlineEdit(end, end, "</span>"))
        }
        seal(span.range)
    }

    for (link in linkSpan.findAll(mask.concatToString())) {
        val start = link.range.first
        val end = link.range.last + 1
        val image = link.value.startsWith("!")
        val labelStart = start + if (image) 2 else 1
        val labelEnd = labelStart + link.groupValues[1].length
        val url = text.substring(labelEnd + 2, end - 1)
        if (image) {
            val alt = text.substring(labelStart, labelEnd)
            // `loading="lazy"` earns nothing on a `data:` URL -- the bytes are already inline, so there is
            // no fetch to defer -- and it actively hurts: a screenshot below the fold stays unloaded, so it
            // contributes no height and never fires the `load` that `renderChatMessages` settles the scroll
            // on. Deferring stays worthwhile for a real URL.
            val lazy = if (url.startsWith("data:")) "" else " loading=\"lazy\""
            edits.removeAll { it.start > start && it.end < end }
            // A reference still here is a picture whose file in the document's ai4_blobs folder is gone or damaged: say which.
            if (url.startsWith("ai4img:")) edits.add(InlineEdit(start, end, "<span class=\"ai-chat-missing-image\"${sourceStart(start)}>" +
                "Picture missing or damaged: ${alt.ifBlank { "image" }} (<code>ai4_blobs/${url.removePrefix("ai4img:")}</code>)</span>"))
            else edits.add(InlineEdit(start, end, "<img class=\"ai-chat-inline-image\"${sourceStart(start)} src=\"$url\" alt=\"$alt\"$lazy />"))
        } else if (labelEnd > labelStart) {
            val target = if (url.startsWith("field:", ignoreCase = true)) "" else " target=\"_blank\" rel=\"noopener noreferrer\""
            edits.removeAll { it.start > labelEnd && it.end < end }
            edits.add(InlineEdit(start, labelStart, "<a href=\"$url\"$target>"))
            addEmphasis(mask, labelStart, labelEnd, edits)
            edits.add(InlineEdit(labelEnd, end, "</a>"))
        } else continue
        seal(link.range)
    }

    addEmphasis(mask, 0, mask.size, edits)
    // Stable, and an insertion sorts before a replacement at the same place: math ends before the bold around it does.
    return edits.sortedWith(compareBy({ it.start }, { it.end }))
}

/** Adds the emphasis tags of [mask] from [start] until [end], sealing each bold span once its inside is done. */
private fun addEmphasis(mask: CharArray, start: Int, end: Int, edits: MutableList<InlineEdit>) {
    fun mark(pattern: Regex, from: Int, until: Int, width: Int, open: String, close: String, inside: (Int, Int) -> Unit = { _, _ -> }) {
        for (match in pattern.findAll(mask.concatToString(from, until))) {
            val first = from + match.range.first
            val last = from + match.range.last + 1
            edits.add(InlineEdit(first, first + width, open))
            inside(first + width, last - width)
            edits.add(InlineEdit(last - width, last, close))
            for (index in first until last) mask[index] = SEALED
        }
    }
    fun italic(from: Int, until: Int) = mark(italicSpan, from, until, 1, "<em>", "</em>")
    mark(boldItalicSpan, start, end, 3, "<strong><em>", "</em></strong>")
    mark(boldSpan, start, end, 2, "<strong>", "</strong>", ::italic)
    italic(start, end)
}
