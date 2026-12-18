package afield.graphics.nile

import afield.geometry.path.FLine

/**
 * SVG read as it arrives: [feed] text in chunks of any size (a model decoding token by token, a
 * socket, a file read in pieces) and get back the FLines of every painted element the chunk
 * completed, in paint order, with the same paint attributes [GeziraSvg.parse] gives them.
 *
 * ```
 * val s = SvgStream()
 * for (chunk in tokens) lines(s.feed(chunk))
 * ```
 *
 * An element is read once its tag closes. The root `<svg>` tag supplies the view box, and open
 * `<g>` groups lend their `transform` and style to the elements inside them, exactly as in a whole
 * document; a group's own paint therefore reaches an element only if the group opened before it.
 * `<defs>`, comments and processing instructions are passed over; text after `</svg>` is ignored.
 * A shape written with children (`<path ...><title/></path>`) is read from its opening tag.
 */
class SvgStream {

    private val text = StringBuilder()
    private var cursor = 0
    private var header: String? = null
    private val groups = ArrayList<String>()
    private var skipping: String? = null
    private val all = ArrayList<FLine>()

    /** Every FLine read so far, in paint order. */
    val lines: List<FLine> get() = all

    /** Painted elements read so far. */
    var elements = 0
        private set

    /** True once `</svg>` has arrived. */
    var finished = false
        private set

    /** The root's view box `[x, y, w, h]`, once the `<svg>` tag has arrived. */
    var viewBox: DoubleArray? = null
        private set

    /** Append [chunk] and return the FLines of the elements it completed. */
    fun feed(chunk: CharSequence): List<FLine> {
        text.append(chunk)
        val out = ArrayList<FLine>()
        while (!finished) {
            val open = text.indexOf("<", cursor)
            if (open < 0) {
                cursor = text.length
                break
            }
            val close = tagEnd(open) ?: run { cursor = open; return out.also { all.addAll(it) } }
            val tag = text.substring(open, close + 1)
            cursor = close + 1
            handle(tag)?.let { out.addAll(it) }
        }
        all.addAll(out)
        return out
    }

    /** The index of the `>` closing the tag that opens at [open], honouring quoted attribute values and comments. */
    private fun tagEnd(open: Int): Int? {
        if (text.startsWith("<!--", open)) return text.indexOf("-->", open + 4).takeIf { it >= 0 }?.let { it + 2 }
        var quote = 0.toChar()
        for (i in open + 1 until text.length) {
            val c = text[i]
            if (quote != 0.toChar()) {
                if (c == quote) quote = 0.toChar()
            } else if (c == '"' || c == '\'') {
                quote = c
            } else if (c == '>') {
                return i
            }
        }
        return null
    }

    private fun handle(tag: String): List<FLine>? {
        if (tag.startsWith("<!") || tag.startsWith("<?")) return null
        val closing = tag.startsWith("</")
        val name = tag.drop(if (closing) 2 else 1).takeWhile { !it.isWhitespace() && it != '/' && it != '>' }.substringAfter(':')
        val selfClosing = tag.endsWith("/>")
        skipping?.let {
            if (closing && name == it) skipping = null
            return null
        }
        when {
            closing && name == "svg" -> finished = true
            closing && (name == "g" || name == "a") -> groups.removeLastOrNull()
            closing -> {}
            name == "svg" -> {
                header = if (selfClosing) tag.dropLast(2) + ">" else tag
                viewBox = GeziraSvg.parse(header + "</svg>").viewBox
            }
            name == "g" || name == "a" -> if (!selfClosing) groups.add(tag)
            name in SHAPES -> {
                val element = if (selfClosing) tag else tag.dropLast(1) + "/>"
                if (!selfClosing) skipping = name
                val doc = GeziraSvg.parse(
                    (header ?: "<svg xmlns=\"http://www.w3.org/2000/svg\">") + groups.joinToString("") + element +
                        groups.asReversed().joinToString("") { if (it.startsWith("<a")) "</a>" else "</g>" } + "</svg>",
                )
                elements += doc.elements
                return doc.lines
            }
            !selfClosing -> skipping = name
        }
        return null
    }

    private companion object {
        val SHAPES = setOf("path", "rect", "circle", "ellipse", "line", "polyline", "polygon")
    }
}
