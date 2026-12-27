package afield.ui.output

import afield.document.graph.Box
import afield.ui.escapeHtml
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardOpenOption

/**
 * One UTF-8 HTML document, including its model and viewer. [showFigure] hosts it in a box,
 * so a presentation can place that box's channel with figure(name, channel). [writeHtml] writes
 * the same document for a docs iframe or a browser. Each instance starts with a fresh JS context.
 *
 * Supply trusted HTML. To work offline, inline scripts, styles, and any assets the viewer needs.
 * Viewers may use ordinary DOM events but cannot rely on a parent page or a running Field server.
 */
class PortableFigure(val title: String, val html: String) {
    init {
        require(title.isNotBlank() && html.isNotBlank()) { "A figure needs a title and an HTML document" }
    }

    /** Refuse accidental replacement, including when another writer creates the file concurrently. */
    fun writeHtml(file: File, overwrite: Boolean = false): File {
        require(file.extension.equals("html", ignoreCase = true)) { "Use an .html filename" }
        file.absoluteFile.parentFile.mkdirs()
        if (overwrite) file.writeText(html)
        else Files.writeString(file.toPath(), html, StandardOpenOption.CREATE_NEW)
        return file
    }

    internal fun frame(width: Int, height: Int): String {
        require(width > 0 && height > 0)
        val document = escapeHtml(html).replace("\r", "&#13;").replace("\n", "&#10;")
        return """<iframe data-field-figure="1" title="${escapeHtml(title)}" sandbox="allow-scripts allow-downloads" """ +
            """data-afield-autosize="off" data-afield-intrinsic-width="$width" data-afield-intrinsic-height="$height" """ +
            """style="display:block;border:0;width:${width}px;height:${height}px" srcdoc="$document"></iframe>"""
    }

    override fun toString() = "PortableFigure($title, ${html.length} characters)"
}

/**
 * Put [data] at the single FIELD_DATA marker in [template]. Place it in a script of type
 * application/json and read its textContent with JSON.parse. Escaping angle brackets keeps
 * a closing script tag in a data string from terminating the element. The template is trusted code.
 */
fun portableFigure(title: String, template: String, data: JsonElement): PortableFigure {
    val marker = "FIELD_DATA"
    val index = template.indexOf(marker)
    require(index >= 0 && index == template.lastIndexOf(marker)) { "Expected exactly one FIELD_DATA marker" }
    val model = Json.encodeToString(JsonElement.serializer(), data)
        .replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026")
    return PortableFigure(title, template.replaceRange(index, index + marker.length, model))
}

/** Display a portable figure in an isolated iframe, replacing the previous output on this channel. */
fun Box.showFigure(figure: PortableFigure, channel: String = "figure", width: Int = 960, height: Int = 680) {
    require(channel.isNotBlank())
    display(channel, figure.frame(width, height))
    displayOpen(channel)
}
