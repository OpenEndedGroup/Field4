package afield.ui

/**
 * [text] made safe for HTML or XML text and for a quoted attribute value: `& < > " '` become entities.
 *
 * Not for JavaScript, JSON, or the body of a `<script>` or `<style>` element, where entities are not decoded.
 */
internal fun escapeHtml(text: String): String = escapeHtmlText(text)
    .replace("\"", "&quot;")
    .replace("'", "&#39;")

/** [escapeHtml] for element text only: `& < >` become entities and quotes stay readable in the markup. */
internal fun escapeHtmlText(text: String): String = text
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
